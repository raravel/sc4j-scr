package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrShownText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Chooses what a game's message area draws in place of the bytes of its lines, as the text listener of the game's message lines: the shown
 * texts of other players' chat and of the map's texts ({@link ScrTextPresenter}).
 * <p>
 * A chat or whisper line of another player shows the shown text of its line ({@link GameChatTexts#takeLine}), which the chat history shares,
 * as one unit: once the shown text comes, the message's rotating lines show the sender prefix and the shown text, wrapped and coloured as the
 * message area wraps and colours a written message. Trigger text is presented by paragraph ({@link ScrTextPresenter#presentLineMapText}): its
 * text up to and including a line feed, so a text laid out in lines keeps its rows, its blank lines and the alignment and colour codes each
 * line starts with. A rotating line shows its own bytes until the shown text of its unit comes; pieces beyond the unit's rotating lines are
 * not shown, and a rotating line of the unit without a piece shows nothing. Of a message that takes more pieces than the rotating lines,
 * the pieces still shown are presented.
 * <p>
 * While the presenter presents map texts ({@link ScrTextPresenter#presentsMapTexts}), a rotating line or the system line whose bytes an EUD
 * write changed is presented by itself once its bytes stayed the same for {@value #SETTLED_LINE_MILLISECONDS} milliseconds, and shows its
 * shown text only while its bytes stay the same; changed bytes whose shown text the presenter already has
 * ({@link ScrTextPresenter#findPresentedMapText}) show it at once. A text the game writes to the system line shows its bytes, and the system
 * line stays watched. A rotating line or the system line that already shows a text when this instance is created is watched the same way.
 * <p>
 * While the presenter shows the original texts ({@link ScrTextPresenter#showsOriginalTexts}), every line shows its bytes, and the shown texts
 * show again after.
 * <p>
 * The substitution is for drawing only: the message lines keep their bytes, styles and deadlines. A rotating line whose bytes or deadline
 * differ from the ones written with the message, such as after a later message or a map's write to the line, shows its bytes from then on.
 * <p>
 * Every method runs on the thread that owns the message lines.
 */
final class MessageAreaTexts implements MessageLines.TextListener {
    /**
     * The time in milliseconds that the bytes of a line changed by an EUD write stay the same before the line is presented.
     */
    static final int SETTLED_LINE_MILLISECONDS = 250;

    /**
     * The most text bytes a rotating line keeps, its terminator excluded.
     */
    private static final int LINE_TEXT_LIMIT = MessageLines.LINE_SIZE - 1;
    private static final char TERMINATOR = '\0';
    private static final byte LINE_FEED = '\n';

    /**
     * One presented unit of a message, a chat message or a paragraph of trigger text: the part of the sender prefix in it, the shown text
     * of its text and the style and colour of its first shown piece.
     */
    private static final class Unit {
        private final @NotNull String prefix;
        private final @NotNull ScrShownText shown;

        private final int style;
        private final int color;

        private @Nullable List<@NotNull MessageSubstitute> pieces;

        private Unit(@NotNull String prefix, @NotNull ScrShownText shown, int style, int color) {
            this.prefix = prefix;
            this.shown  = shown;

            this.style = style;
            this.color = color;

            this.pieces = null;
        }

        /**
         * Returns the pieces of the unit's shown text, wrapped on the first call after the shown text came.
         *
         * @param layout the message area's layout
         * @return the pieces, or {@code null} while the shown text has not come
         */
        private @Nullable List<@NotNull MessageSubstitute> findPieces(MessageLines.@NotNull TextLayout layout) {
            if (this.pieces != null) {
                return this.pieces;
            }

            String text = this.shown.findShownText();

            if (text == null) {
                return null;
            }

            String shownLine = this.prefix + text;
            int terminator = shownLine.indexOf(TERMINATOR);
            byte[] bytes = (terminator < 0 ? shownLine : shownLine.substring(0, terminator)).getBytes(StandardCharsets.UTF_8);
            List<MessageSubstitute> wrapped = new ArrayList<>();

            if (bytes.length > 0) {
                int pieceStyle = this.style;
                int pieceColor = this.color;
                int start = 0;

                for (int end : layout.breakLines(bytes)) {
                    String piece = LegacyTextUtils.decode(bytes, start, Math.min(end - start, LINE_TEXT_LIMIT));

                    wrapped.add(new MessageSubstitute(piece, pieceStyle, pieceColor));

                    int nextStyle = MessageLines.findNextPieceStyle(bytes, start, end, pieceStyle);

                    if (nextStyle != pieceStyle) {
                        pieceColor = 0;
                    }

                    pieceStyle = nextStyle;
                    start      = end;
                }
            }

            this.pieces = wrapped;

            return wrapped;
        }
    }

    /**
     * A rotating line that shows a piece of a presented unit: the unit, the piece's index in it and the line's bytes and deadline as the
     * message wrote them.
     */
    private static final class Line {
        private final @NotNull Unit unit;
        private final int piece;

        private final byte @NotNull [] bytes;
        private final int deadline;

        private Line(@NotNull Unit unit, int piece, byte @NotNull [] bytes, int deadline) {
            this.unit  = unit;
            this.piece = piece;

            this.bytes    = bytes;
            this.deadline = deadline;
        }
    }

    /**
     * A rotating line or the system line whose bytes an EUD write changed: its bytes as last drawn, the time they were first drawn, the
     * shown text for them once they settled and the substitute once the shown text came.
     */
    private static final class MemoryLine {
        private byte @Nullable [] bytes;
        private int changeTime;

        private @Nullable ScrShownText shown;
        private @Nullable MessageSubstitute substitute;

        private MemoryLine() {
            this.bytes      = null;
            this.changeTime = 0;

            this.shown      = null;
            this.substitute = null;
        }
    }

    private final @NotNull MessageLines lines;
    private final MessageLines.@NotNull TextLayout layout;
    private final @NotNull ScrTextPresenter presenter;
    private final @NotNull Locale target;
    private final @NotNull GameChatTexts chatTexts;

    private final @Nullable Line @NotNull [] shownLines;
    private final @Nullable MemoryLine @NotNull [] memoryLines;
    private byte @NotNull [] systemLineText;

    /**
     * Creates a {@link MessageAreaTexts} instance without presented lines; while the presenter presents map texts, the lines that already
     * show a text are watched.
     *
     * @param lines     the message lines
     * @param layout    the message area's layout, which wraps the shown texts
     * @param presenter how the client shows map texts and the texts of other players
     * @param target    the text language of the client
     * @param chatTexts the shown texts of the game's chat lines
     */
    MessageAreaTexts(@NotNull MessageLines lines, MessageLines.@NotNull TextLayout layout,
                     @NotNull ScrTextPresenter presenter, @NotNull Locale target,
                     @NotNull GameChatTexts chatTexts) {
        this.lines     = lines;
        this.layout    = layout;
        this.presenter = presenter;
        this.target    = target;
        this.chatTexts = chatTexts;

        this.shownLines     = new Line[MessageLines.LINE_COUNT];
        this.memoryLines    = new MemoryLine[MessageLines.LINE_COUNT];
        this.systemLineText = new byte[0];

        this.watchShownLines();
    }

    /**
     * Draws the lines again from the line memory of the message lines, as a new instance does, after the lines changed without notifying this
     * listener, such as by a restore of the game or a seek: forgets every presented line and, while the presenter presents map texts, watches
     * the lines that show a text.
     */
    void redraw() {
        Arrays.fill(this.shownLines, null);
        Arrays.fill(this.memoryLines, null);

        this.systemLineText = new byte[0];

        this.watchShownLines();
    }

    /**
     * Watches each rotating line and the system line that shows a text while the presenter presents map texts.
     */
    private void watchShownLines() {
        if (!this.presenter.presentsMapTexts()) {
            return;
        }

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            if ((line < MessageLines.ROTATING_LINES || line == MessageLines.SYSTEM_LINE) && this.lines.getLine(line).length > 0) {
                this.memoryLines[line] = new MemoryLine();
            }
        }
    }

    /**
     * Finds the text a rotating line or the system line shows in place of its bytes. A line whose bytes or deadline changed since its message
     * was written shows its bytes from then on; a line changed by an EUD write shows its shown text only while its bytes stay the same.
     * Every line shows its bytes while the presenter shows the original texts.
     *
     * @param line     the rotating line or {@link MessageLines#SYSTEM_LINE}
     * @param bytes    the line's bytes up to the first zero ({@link MessageLines#getLine}), not empty
     * @param hostTime the host clock of the client frame in milliseconds
     * @return the substitute, or {@code null} when the line shows its bytes
     */
    @Nullable MessageSubstitute findSubstitute(int line, byte @NotNull [] bytes, int hostTime) {
        if (this.presenter.showsOriginalTexts()) {
            return null;
        }

        Line entry = this.shownLines[line];

        if (entry != null) {
            if (!Arrays.equals(bytes, entry.bytes) || this.lines.getDeadline(line) != entry.deadline) {
                this.shownLines[line] = null;

                return null;
            }

            List<MessageSubstitute> pieces = entry.unit.findPieces(this.layout);

            if (pieces == null) {
                return null;
            }

            return entry.piece < pieces.size() ? pieces.get(entry.piece) : new MessageSubstitute("", entry.unit.style, 0);
        }

        MemoryLine memory = this.memoryLines[line];

        if (memory == null || (line == MessageLines.SYSTEM_LINE && Arrays.equals(bytes, this.systemLineText))) {
            return null;
        }

        if (!Arrays.equals(bytes, memory.bytes)) {
            String known = this.presenter.findPresentedMapText(LegacyTextUtils.decode(bytes, 0, bytes.length), this.target);

            memory.bytes      = bytes;
            memory.changeTime = hostTime;
            memory.shown      = null;
            memory.substitute = known == null ? null : new MessageSubstitute(known, this.lines.getStyle(line), this.lines.getColor(line));

            return memory.substitute;
        }

        if (memory.substitute != null) {
            return memory.substitute;
        }

        if (memory.shown == null) {
            if (hostTime - memory.changeTime < SETTLED_LINE_MILLISECONDS) {
                return null;
            }

            memory.shown = this.presenter.presentLineMapText(LegacyTextUtils.decode(bytes, 0, bytes.length), this.target);

            if (memory.shown == null) {
                return null;
            }
        }

        String text = memory.shown.findShownText();

        memory.substitute = text == null ? null : new MessageSubstitute(text, this.lines.getStyle(line), this.lines.getColor(line));

        return memory.substitute;
    }

    /**
     * Called when a line with the text of another player or of the map is written.
     *
     * @param source    the kind of the text
     * @param sender    the sender slot, or {@link MessageLines#NO_SENDER_SLOT} for a whisper from a player outside the game and for trigger
     *                  text
     * @param line      the formatted line bytes
     * @param textStart the index of the text in the line, after the sender prefix
     * @param firstLine the rotating line of the first piece; each next piece is on the next rotating line
     * @param lineCount the number of pieces
     * @implSpec Takes the line's shown chat text, or asks for the shown text of each paragraph of trigger text with a piece still shown, and
     *         remembers the unit's shown rotating lines with their bytes and deadlines. A paragraph ends after a piece that ends with a line
     *         feed.
     */
    @Override
    public void onTextWritten(MessageLines.@NotNull TextSource source, int sender,
                              byte @NotNull [] line, int textStart,
                              int firstLine, int lineCount) {
        boolean triggerText = source == MessageLines.TextSource.TRIGGER_TEXT;
        ShownChatText chat = triggerText ? null : this.chatTexts.takeLine(line);

        // A chat line the presenter does not present (no shown text and none to come) keeps its bytes.
        if (textStart >= line.length || !triggerText && (chat == null || !chat.isPending() && chat.findShownText() == null)) {
            return;
        }

        int[] ends = this.layout.breakLines(line);

        if (ends.length != lineCount) {
            return;
        }

        int firstShownPiece = Math.max(0, lineCount - MessageLines.ROTATING_LINES);

        if (chat != null) {
            ScrShownText shown = () -> {
                chat.update();

                return chat.findShownText();
            };

            this.showUnit(shown, line, 0, textStart, firstLine, 0, firstShownPiece, lineCount);

            return;
        }

        int paragraphStart = 0;
        int paragraphPiece = 0;

        for (int piece = 0; piece < lineCount; piece++) {
            int end = ends[piece];

            if (piece + 1 < lineCount && (end == 0 || line[end - 1] != LINE_FEED)) {
                continue;
            }

            if (piece >= firstShownPiece) {
                this.showParagraph(line, textStart, paragraphStart, end, firstLine, paragraphPiece, Math.max(paragraphPiece, firstShownPiece), piece + 1);
            }

            paragraphStart = end;
            paragraphPiece = piece + 1;
        }
    }

    /**
     * Asks for the shown text of one paragraph of trigger text and remembers its shown rotating lines. A paragraph without text, or with white
     * space only, keeps its bytes.
     *
     * @param line           the formatted line bytes
     * @param textStart      the index of the text in the line
     * @param start          the index of the paragraph's first byte
     * @param end            the index after the paragraph's last byte
     * @param firstLine      the rotating line of the message's first piece
     * @param paragraphPiece the index of the paragraph's first piece in the message
     * @param shownPiece     the index of the paragraph's first piece that is still shown
     * @param endPiece       the index after the paragraph's last piece
     */
    private void showParagraph(byte @NotNull [] line, int textStart, int start, int end,
                               int firstLine, int paragraphPiece, int shownPiece, int endPiece) {
        int paragraphTextStart = Math.max(start, Math.min(end, textStart));

        if (paragraphTextStart >= end) {
            return;
        }

        String text = LegacyTextUtils.decode(line, paragraphTextStart, end - paragraphTextStart);

        if (text.isBlank()) {
            return;
        }

        ScrShownText shown = this.presenter.presentLineMapText(text, this.target);

        if (shown != null) {
            this.showUnit(shown, line, start, paragraphTextStart, firstLine, paragraphPiece, shownPiece, endPiece);
        }
    }

    /**
     * Remembers the shown rotating lines of one presented unit of a written message.
     *
     * @param shown      the shown text of the unit's text
     * @param line       the formatted line bytes
     * @param start      the index of the unit's first byte
     * @param textStart  the index of the unit's text, after its part of the sender prefix
     * @param firstLine  the rotating line of the message's first piece
     * @param unitPiece  the index of the unit's first piece in the message
     * @param shownPiece the index of the unit's first piece that is still shown
     * @param endPiece   the index after the unit's last piece
     */
    private void showUnit(@NotNull ScrShownText shown, byte @NotNull [] line, int start, int textStart,
                          int firstLine, int unitPiece, int shownPiece, int endPiece) {
        int firstShownLine = (firstLine + shownPiece) % MessageLines.ROTATING_LINES;
        String prefix = LegacyTextUtils.decode(line, start, textStart - start);
        Unit unit = new Unit(prefix, shown, this.lines.getStyle(firstShownLine), this.lines.getColor(firstShownLine));

        for (int piece = shownPiece; piece < endPiece; piece++) {
            int shownLine = (firstLine + piece) % MessageLines.ROTATING_LINES;

            this.shownLines[shownLine] = new Line(unit, piece - unitPiece, this.lines.getLine(shownLine), this.lines.getDeadline(shownLine));
        }
    }

    /**
     * Called when a piece of any message is written to a rotating line, before {@link #onTextWritten} reports the message, and when a text
     * is written to the system line.
     *
     * @param line the rotating line or {@link MessageLines#SYSTEM_LINE}
     * @implSpec Forgets what a rotating line showed in place of its bytes; of the system line, keeps the text the game wrote, which shows its
     *         bytes, and keeps watching the line.
     */
    @Override
    public void onLineWritten(int line) {
        if (line == MessageLines.SYSTEM_LINE) {
            this.systemLineText = this.lines.getLine(line);

            return;
        }

        this.shownLines[line]  = null;
        this.memoryLines[line] = null;
    }

    /**
     * Called when an EUD write ({@link MessageLines#writeByte}) changes a byte of a rotating line or of the system line.
     *
     * @param line the rotating line or {@link MessageLines#SYSTEM_LINE}
     * @implSpec Forgets the message the line showed and, while the presenter presents map texts, watches the line's bytes from then on.
     */
    @Override
    public void onLineMemoryWritten(int line) {
        this.shownLines[line] = null;

        if (this.memoryLines[line] == null && this.presenter.presentsMapTexts()) {
            this.memoryLines[line] = new MemoryLine();
        }
    }
}
