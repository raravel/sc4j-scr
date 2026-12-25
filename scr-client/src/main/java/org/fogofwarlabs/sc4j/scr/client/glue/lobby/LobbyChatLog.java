package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.text.LogSelectionModel;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkAccount;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChannelChat;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntry;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntryKind;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueContext;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueTooltip;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.*;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Shows the log of a chat page: wrapped sender and message paragraphs, oldest first, with the page's scroll bar, and lays out the page's
 * input. The game lobby, the Beacon.Link channel chat, the room list and the game creation share it; the Beacon.Link pages also share the
 * input's prefix (the channel, or the whisper target) and its keys.
 * <p>
 * The log is read-only but selectable ({@link LogSelectionModel}): a press and drag on its text selects across messages, Shift with a press
 * extends the selection, a double press selects a word, a press elsewhere ends it, and a copy ({@link #copy}) takes the selected text, one
 * message (sender and text) per line. The pointer maps to the rows as they were last drawn.
 * <p>
 * The lines and emotes other players say in a channel, the whispers they send and the room chat of other players show their text until the
 * text presenter's shown text for it comes ({@link ScrTextPresenter#presentChat}, {@link ShownChatText}), then that text in its place,
 * without a mark; the selection and the copy take the text as it shows, and the screen's tooltip shows the original text while the pointer
 * rests on the line. The logs of one channel chat share the shown text of each entry ({@link ChannelChatTexts}).
 */
final class LobbyChatLog {
    /**
     * {@code .textArea p span}, {@code .chatInput}: {@code Arial} (and the Hangul face) at {@code 8} px.
     */
    private static final float TEXT_SIZE = 8;
    static final int TEXT = WebPanelStyleUtils.getFontSlot(TrueTypeText.WEB_ARIAL_FAMILY, TEXT_SIZE, WebPanelStyleUtils.NORMAL_LINE_HEIGHT);

    /**
     * {@code .message_prepend} and {@code .joinLeave}; {@code .message} and the input.
     */
    static final int NAME_COLOR = 0x4CC428FF;
    static final int MESSAGE_COLOR = 0x89F85CFF;
    /**
     * The look of the chat input: the web-panel look in {@link #MESSAGE_COLOR}.
     */
    static final @NotNull EditTextStyle INPUT_STYLE = EditTextStyle.createWebPanel(MESSAGE_COLOR);

    /**
     * The chat page ({@code .chatPanel}): the log ({@code .textAreaContainer.chatArea}) {@code 3} below the top and {@code 30} above the input
     * form, without padding ({@code .chatArea{padding:0}}); the form ({@code margin-bottom: 4px}) holds the one-line input at the page's left.
     */
    private static final float TOP = 3;
    private static final float LOG_BOTTOM = 30;
    private static final int FORM_BOTTOM = 4;
    /**
     * {@code .textArea p}: margin-bottom {@code 2}.
     */
    private static final float PARAGRAPH_GAP = 2;
    private static final int TEXT_WIDTH_PADDING = 1;

    /**
     * The text whose line box gives the height of an input line.
     */
    private static final @NotNull String LINE_SAMPLE = "A";

    /**
     * The input of a page with a text field ({@link Page}): the screens' framed text field ({@link GlueScreen#FRAMED_FLAG}).
     */
    static final int FIELD_HEIGHT = GlueScreen.FRAMED_CONTROL_HEIGHT;
    /**
     * The gap between the log of a page with a text field and the field.
     */
    private static final float FIELD_GAP = 4;

    private static final @NotNull String VISIBLE_FLAG = "WS_VISIBLE";
    private static final @NotNull String TAB_STOP_FLAG = "WS_TABSTOP";
    private static final @NotNull String NO_SCROLL_BAR_MESSAGE = "The chat log has no scroll bar yet.";

    /**
     * A chat page whose input is the screens' framed text field: where its log starts inside the page and how far the field stands above the
     * page's bottom.
     */
    enum Page {
        /**
         * The channel chat's page ({@code ChatPanel}): the log {@code 8} in from the page's left and {@code 3} below its top margin, the
         * field at the page's bottom.
         */
        CHANNEL(8, 3, 0),
        /**
         * The chat under the room list, the game creation and its map browser ({@code GlobalChatPanel}): the log {@code 7} in and {@code 2}
         * below its top margin, the field {@code 3} above the page's bottom.
         */
        GLOBAL(7, 2, 3);

        private final float paddingLeft;
        private final float paddingTop;
        private final int fieldBottom;

        Page(float paddingLeft, float paddingTop, int fieldBottom) {
            this.paddingLeft = paddingLeft;
            this.paddingTop  = paddingTop;
            this.fieldBottom = fieldBottom;
        }
    }

    /**
     * The log's rectangle ({@code .chatArea}) in interface pixels.
     */
    static final class Bounds {
        private final float left;
        private final float top;
        private final float right;
        private final float bottom;

        private Bounds(float left, float top, float right, float bottom) {
            this.left   = left;
            this.top    = top;
            this.right  = right;
            this.bottom = bottom;
        }

        /**
         * @return the left edge
         */
        float getLeft() {
            return this.left;
        }

        /**
         * @return the top edge
         */
        float getTop() {
            return this.top;
        }

        /**
         * @return the right edge
         */
        float getRight() {
            return this.right;
        }

        /**
         * @return the bottom edge
         */
        float getBottom() {
            return this.bottom;
        }
    }

    /**
     * One paragraph of the log: the sender's prefix (empty for a line without a sender), the shown text and their colours.
     */
    private static final class Line {
        private final @NotNull String prefix;
        private final @NotNull ShownChatText text;

        private final int prefixColor;
        private final int textColor;

        private Line(@NotNull String prefix, @NotNull ShownChatText text, int prefixColor, int textColor) {
            this.prefix = prefix;
            this.text   = text;

            this.prefixColor = prefixColor;
            this.textColor   = textColor;
        }

        /**
         * @return the text as it shows
         */
        private @NotNull String getText() {
            return this.text.getText();
        }

        /**
         * @return the line as copied: the prefix and the text as it shows
         */
        private @NotNull String getCopiedText() {
            return this.prefix + this.getText();
        }
    }

    /**
     * The characters {@code [start, end)} of a text that one wrapped line shows.
     */
    private static final class Span {
        private final int start;
        private final int end;

        private Span(int start, int end) {
            this.start = start;
            this.end   = end;
        }
    }

    /**
     * A piece of the log as last drawn: a part of one line's copied text ({@link Line#getCopiedText}) drawn as one line, and where it stands. The
     * first row of a line with a prefix has two pieces at the same top, the prefix and the text after it.
     */
    private static final class Piece {
        private final int line;
        /**
         * The UTF-16 index of the piece's first character in the line's copied text.
         */
        private final int start;
        private final @NotNull String text;

        private final float left;
        private final float top;

        private Piece(int line, int start, @NotNull String text, float left, float top) {
            this.line  = line;
            this.start = start;
            this.text  = text;

            this.left = left;
            this.top  = top;
        }
    }

    /**
     * Returns the log's rectangle in the chat page: from the page's left to its right edge (the log has no padding), from the log's top margin
     * below the page's top to its bottom margin above the input form, which holds one input line above the form's bottom margin.
     *
     * @param left            the page's left
     * @param top             the page's top
     * @param width           the page's width
     * @param height          the page's height
     * @param inputLineHeight the line height of the input
     * @return the log's rectangle
     */
    static @NotNull Bounds getBounds(float left, float top, float width, float height, float inputLineHeight) {
        float logBottom = top + height - FORM_BOTTOM - inputLineHeight - LOG_BOTTOM;

        return new Bounds(left, top + TOP, left + width, logBottom);
    }

    /**
     * Returns the log's text area in a chat page with a text field input ({@link #createFieldInputDefinition}): inside the page's paddings, from
     * the log's top margin down to the field, {@link #FIELD_GAP} above the field's top.
     *
     * @param kind   the kind of the chat page
     * @param left   the page's left
     * @param top    the page's top
     * @param width  the page's width
     * @param height the page's height
     * @return the log's text area
     */
    static @NotNull Bounds getBounds(@NotNull Page kind, float left, float top, float width, float height) {
        float fieldTop = top + height - kind.fieldBottom - FIELD_HEIGHT;

        return new Bounds(left + kind.paddingLeft, top + TOP + kind.paddingTop, left + width, fieldTop - FIELD_GAP);
    }

    /**
     * Creates the definition of a chat page's input: the page's one-line input at the page's left, {@code 4} above its bottom, one {@code 8} px
     * Arial line high.
     *
     * @param canvas the glue canvas
     * @param page   the chat page
     * @param id     the input's control id, one the page's dialog does not use
     * @return the created {@link ControlDefinition} instance
     */
    static @NotNull ControlDefinition createInputDefinition(@NotNull GlueCanvas canvas, @NotNull ControlDefinition page, int id) {
        int inputHeight = Math.round(canvas.getLineHeight(TEXT, LINE_SAMPLE));

        return ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.EDITTEXT),
                                                   id,
                                                   page.getX(), page.getY() + page.getHeight() - FORM_BOTTOM - inputHeight,
                                                   page.getWidth(), inputHeight,
                                                   Set.of(VISIBLE_FLAG, TAB_STOP_FLAG, WebPanelStyleUtils.FLAG),
                                                   "",
                                                   List.of());
    }

    /**
     * Creates the definition of a chat page's text field input: the screens' framed text field over the page's width at its bottom, above
     * it by the page's field margin.
     *
     * @param kind the kind of the chat page
     * @param page the chat page
     * @param id   the input's control id, one the page's dialog does not use
     * @return the created {@link ControlDefinition} instance
     */
    static @NotNull ControlDefinition createFieldInputDefinition(@NotNull Page kind, @NotNull ControlDefinition page, int id) {
        return ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.EDITTEXT),
                                                   id,
                                                   page.getX(), page.getY() + page.getHeight() - kind.fieldBottom - FIELD_HEIGHT,
                                                   page.getWidth(), FIELD_HEIGHT,
                                                   Set.of(VISIBLE_FLAG, TAB_STOP_FLAG, GlueScreen.FRAMED_FLAG),
                                                   "",
                                                   List.of());
    }

    /**
     * Creates a {@link LobbyChatLog} instance of a chat page with a text field input, whose log fills the page inside its paddings down to
     * the field ({@link #createFieldInputDefinition}, {@link #getBounds(Page, float, float, float, float)}). The log keeps the last
     * {@link ChannelChat#HISTORY} lines; the oldest go first.
     *
     * @param kind the kind of the chat page
     * @return the created {@link LobbyChatLog} instance
     */
    static @NotNull LobbyChatLog createChatPageLog(@NotNull Page kind) {
        return new LobbyChatLog(ChannelChat.HISTORY, kind);
    }

    /**
     * Returns the prefix of a Beacon.Link chat page's input: the channel the typed lines go to, or the player they are whispered to.
     *
     * @param chat the chat, or {@code null} before it opens
     * @return the prefix, empty for none
     */
    static @NotNull String getInputPrefix(@Nullable ChannelChat chat) {
        return chat == null ? "" : chat.getInputPrefix();
    }

    /**
     * Returns the colour of a Beacon.Link chat page's input prefix: the whispers' colour while the input whispers, the senders' colour otherwise.
     *
     * @param chat the chat, or {@code null} before it opens
     * @return the packed {@code 0xRRGGBBAA} colour
     */
    static int getInputPrefixColor(@Nullable ChannelChat chat) {
        boolean whispering = chat != null && chat.getWhisperTarget() != null;

        return ChannelChatScreen.getEntryColor(whispering ? ChatEntryKind.WHISPER : ChatEntryKind.SAY, true);
    }

    /**
     * Takes a typed whisper start out of a Beacon.Link chat page's input ({@link ChannelChat#takeWhisperStart}).
     *
     * @param chat  the chat, or {@code null} before it opens
     * @param input the input, or {@code null} before the screen opens
     * @return the input's new text, or {@code null} if the text stays
     */
    static @Nullable String takeWhisperStart(@Nullable ChannelChat chat, @Nullable EditControl input) {
        if (chat == null || input == null) {
            return null;
        }

        String typed = input.getEditText().getText();
        String rest = chat.takeWhisperStart(typed);

        return rest.equals(typed) ? null : rest;
    }

    /**
     * Takes a key of a Beacon.Link chat page's input while it has the focus: Enter runs the typed line or command, Backspace in the empty
     * input says lines in the channel again after a whisper.
     *
     * @param chat    the chat, or {@code null} before it opens
     * @param input   the input, or {@code null} before the screen opens
     * @param focused whether the input has the keyboard focus
     * @param key     the key
     * @return the input's new text (empty), or {@code null} if the key is not taken
     */
    static @Nullable String takeInputKey(@Nullable ChannelChat chat, @Nullable EditControl input, boolean focused, char key) {
        if (chat == null || input == null || !focused) {
            return null;
        }

        String typed = input.getEditText().getText();

        if (key == GlueScreen.KEY_ENTER && !typed.isEmpty()) {
            chat.submit(typed);

            return "";
        }

        if (key == GlueScreen.KEY_BACKSPACE && typed.isEmpty() && chat.getWhisperTarget() != null) {
            chat.setWhisperTarget(null);

            return "";
        }

        return null;
    }

    /**
     * Breaks a text into lines, the first one narrower (it follows the prefix), at spaces where possible and between
     * characters otherwise ({@code word-wrap: break-word}); the space at a break shows on neither line.
     *
     * @param canvas     the glue canvas
     * @param text       the text
     * @param firstWidth the width of the first line
     * @param width      the width of the following lines
     * @return the characters of each line, in order
     */
    private static @NotNull List<Span> wrapAfter(@NotNull GlueCanvas canvas, @NotNull String text, float firstWidth, float width) {
        List<Span> wrapped = new ArrayList<>();
        int offset = 0;
        String rest = text;
        float room = firstWidth;

        while (canvas.measure(TEXT, rest) > room && rest.length() > 1) {
            int end = rest.length();

            while (end > 1 && canvas.measure(TEXT, rest.substring(0, end)) > room) {
                end--;
            }

            int space = rest.lastIndexOf(' ', end);
            int cut = space > 0 ? space : end;
            int next = space > 0 ? cut + 1 : cut;

            wrapped.add(new Span(offset, offset + cut));
            rest = rest.substring(next);
            offset += next;
            room = width;
        }

        wrapped.add(new Span(offset, text.length()));

        return wrapped;
    }

    /**
     * Returns a paragraph's height: its wrapped lines at the line box of its text.
     *
     * @param canvas the glue canvas
     * @param line   the line
     * @param width  the text width
     * @return the paragraph's height
     */
    private static float getParagraphHeight(@NotNull GlueCanvas canvas, @NotNull Line line, float width) {
        float prefixWidth = line.prefix.isEmpty() ? 0 : canvas.measure(TEXT, line.prefix);
        String text = line.getText();
        int count = wrapAfter(canvas, text, width - prefixWidth, width).size();

        return count * canvas.getLineHeight(TEXT, line.prefix + text);
    }

    /**
     * Finds the index of a piece's text under an interface x ({@link ControlPainterUtils#findIndexAt}), measured as the piece is drawn.
     *
     * @param canvas the glue canvas
     * @param piece  the piece
     * @param x      the interface x
     * @return the UTF-16 index of the piece's text
     */
    private static int findIndexAt(@NotNull GlueCanvas canvas, @NotNull Piece piece, float x) {
        return ControlPainterUtils.findIndexAt(piece.text, x - piece.left, canvas.getLineMeasure(TEXT));
    }

    private final int history;
    private final @Nullable Page page;

    private final @NotNull List<Line> lines;
    private @Nullable WebScrollBar scroll;

    /**
     * The log the chat hands its entries to while this log listens ({@link #listen}), or {@code null}.
     */
    private @Nullable Consumer<@NotNull ChatEntry> listener;

    private final @NotNull LogSelectionModel selection;
    /**
     * The pieces of the last draw that show in the log, top first.
     */
    private final @NotNull List<Piece> pieces;
    /**
     * The log's text area at the last draw, or {@code null} before the first draw.
     */
    private @Nullable Bounds textArea;
    /**
     * Whether the left button is held on the log ({@link #press} took it and {@link #release} has not come yet).
     */
    private boolean pressed;

    /**
     * Creates a {@link LobbyChatLog} instance without lines and without a scroll bar, for a page whose log has no padding over a one-line
     * input ({@link #createInputDefinition}).
     *
     * @param history the most lines the log keeps; the oldest go first
     */
    LobbyChatLog(int history) {
        this(history, null);
    }

    /**
     * Creates a {@link LobbyChatLog} instance without lines and without a scroll bar.
     *
     * @param history the most lines the log keeps; the oldest go first
     * @param page    the kind of the chat page with a text field input, or {@code null} for a page with a one-line input
     */
    private LobbyChatLog(int history, @Nullable Page page) {
        this.history = history;
        this.page    = page;

        this.lines  = new ArrayList<>();
        this.scroll = null;

        this.listener = null;

        this.selection = new LogSelectionModel();
        this.pieces    = new ArrayList<>();
        this.textArea  = null;
        this.pressed   = false;
    }

    /**
     * @return the number of lines the log holds
     */
    int getLineCount() {
        return this.lines.size();
    }

    /**
     * Sets the log's scroll bar, which the screen attached to its dialog at open; it starts at the end of the log.
     *
     * @param scroll the scroll bar
     */
    void setScrollBar(@NotNull WebScrollBar scroll) {
        this.scroll = scroll;
    }


    /**
     * Adds a line in the page's sender and message colours.
     *
     * @param prefix the sender's prefix, empty for a line without a sender
     * @param text   the text
     */
    void add(@NotNull String prefix, @NotNull String text) {
        this.add(prefix, ShownChatText.of(text));
    }

    /**
     * Adds a line in the page's sender and message colours whose text shows as its shown text does.
     *
     * @param prefix the sender's prefix, empty for a line without a sender
     * @param text   the shown text
     */
    void add(@NotNull String prefix, @NotNull ShownChatText text) {
        this.add(prefix, text, NAME_COLOR, MESSAGE_COLOR);
    }

    /**
     * Adds a line whose text shows as its shown text does; the oldest line goes once the log is full.
     *
     * @param prefix      the sender's prefix, empty for a line without a sender
     * @param text        the shown text
     * @param prefixColor the packed {@code 0xRRGGBBAA} colour of the prefix
     * @param textColor   the packed {@code 0xRRGGBBAA} colour of the text
     */
    void add(@NotNull String prefix, @NotNull ShownChatText text, int prefixColor, int textColor) {
        this.add(new Line(prefix, text, prefixColor, textColor));
    }

    private void add(@NotNull Line line) {
        this.lines.add(line);

        while (this.lines.size() > this.history) {
            this.lines.removeFirst();
            this.selection.removeFirstLines(1);
        }

        // A new line scrolls the log to its end; before the open there is no bar yet, and the open's bar starts at the end.
        WebScrollBar bar = this.scroll;

        if (bar != null) {
            bar.scrollToEnd();
        }
    }

    /**
     * Adds this log to the chat's logs with the shown texts of the chat and the account's player of the glue context
     * ({@link #listen(ChannelChat, ChannelChatTexts, LinkPlayer)}).
     *
     * @param chat    the chat
     * @param context the glue context
     */
    void listen(@NotNull ChannelChat chat, @NotNull GlueContext context) {
        LinkAccount account = context.getBeaconLink().getAccount();

        this.listen(chat, context.getChannelChatTexts(), account == null ? null : account.getPlayer());
    }

    /**
     * Adds this log to the chat's logs: the chat's recent entries and then each new entry are added in their kind's colours, each with its
     * shown text ({@link ChannelChatTexts#find}), which every log of the chat shares.
     *
     * @param chat  the chat
     * @param texts the shown texts of the chat's entries
     * @param self  the run's player, or {@code null} for a run without one
     */
    void listen(@NotNull ChannelChat chat, @NotNull ChannelChatTexts texts, @Nullable LinkPlayer self) {
        Consumer<ChatEntry> log = entry -> this.add(entry.getPrefix(),
                                                    texts.find(entry, self),
                                                    ChannelChatScreen.getEntryColor(entry.getKind(), true),
                                                    ChannelChatScreen.getEntryColor(entry.getKind(), false));

        this.listener = log;
        chat.addLog(log, true);
    }

    /**
     * Stops this log taking the chat's entries; the chat's other logs keep taking them.
     *
     * @param chat the chat
     */
    void stopListening(@NotNull ChannelChat chat) {
        Consumer<ChatEntry> log = this.listener;

        if (log != null) {
            chat.removeLog(log);
            this.listener = null;
        }
    }

    /**
     * Draws wrapped sender/message paragraphs with a shared baseline, clip rectangle, the selection and the scroll bar in the log of a chat
     * page, and keeps the drawn pieces for the pointer ({@link #press}, {@link #drag}).
     * <p>
     * While the pointer rests on a line that shows a presented text ({@link ShownChatText#isPresented}) and the left button is not held on
     * the log, the screen's tooltip shows the line's original text in the log's font, wrapped at the log's text width, at the line's drawn
     * rows.
     *
     * @param canvas  the glue canvas
     * @param left    the page's left edge in interface pixels
     * @param top     the page's top edge in interface pixels
     * @param width   the page's width
     * @param height  the page's height
     * @param tooltip the screen's tooltip
     * @throws IOException           if the scroll bar image cannot be read
     * @throws IllegalStateException if the log has no scroll bar yet
     */
    void draw(@NotNull GlueCanvas canvas, float left, float top, float width, float height, @NotNull GlueTooltip tooltip) throws IOException {
        Page kind = this.page;
        Bounds bounds = kind == null ? getBounds(left, top, width, height, canvas.getLineHeight(TEXT, LINE_SAMPLE))
                                     : getBounds(kind, left, top, width, height);
        float logTop = bounds.getTop();
        float logBottom = bounds.getBottom();
        float logLeft = bounds.getLeft();
        float logRight = bounds.getRight();
        float logHeight = logBottom - logTop;

        for (Line line : this.lines) {
            line.text.update();
        }

        // The paragraphs' heights at the full width, then with the scroll bar when they do not fit.
        float textWidth = logRight - logLeft;
        float total = this.getHeight(canvas, textWidth);

        if (total > logHeight) {
            textWidth -= WebScrollBar.WIDTH;
            total = this.getHeight(canvas, textWidth);
        }

        WebScrollBar bar = this.requireScrollBar();

        bar.setContent(total, logHeight);
        canvas.setClip(logLeft, logTop, logRight - logLeft, logHeight);

        this.pieces.clear();
        this.textArea = new Bounds(logLeft, logTop, logLeft + textWidth, logBottom);

        float y = logTop - bar.getOffset();

        for (int index = 0; index < this.lines.size(); index++) {
            Line line = this.lines.get(index);
            String text = line.getText();
            float lineHeight = canvas.getLineHeight(TEXT, line.prefix + text);
            float paragraph = getParagraphHeight(canvas, line, textWidth);

            if (y + paragraph > logTop && y < logBottom) {
                float prefixWidth = line.prefix.isEmpty() ? 0 : canvas.measure(TEXT, line.prefix);

                // The text continues after the prefix on the first line and wraps below it (an inline span); the two spans
                // share the first line's baseline (one line box for both).
                List<Span> spans = wrapAfter(canvas, text, textWidth - prefixWidth, textWidth);
                StringBuilder following = new StringBuilder();

                for (int row = 0; row < spans.size(); row++) {
                    Span span = spans.get(row);
                    String part = text.substring(span.start, span.end);

                    if (row == 0) {
                        if (!line.prefix.isEmpty()) {
                            this.pieces.add(new Piece(index, 0, line.prefix, logLeft, y));
                        }

                        this.pieces.add(new Piece(index, line.prefix.length() + span.start, part, logLeft + prefixWidth, y));
                    } else {
                        this.pieces.add(new Piece(index, line.prefix.length() + span.start, part, logLeft, y + row * lineHeight));
                        following.append(row > 1 ? "\n" : "").append(part);
                    }
                }

                Span firstSpan = spans.getFirst();
                String first = text.substring(firstSpan.start, firstSpan.end);
                float baseline = canvas.getBaseline(TEXT, line.prefix + first);

                if (!line.prefix.isEmpty()) {
                    WebPanelStyleUtils.drawText(canvas,
                                                TEXT,
                                                line.prefix,
                                                logLeft, y + baseline - canvas.getBaseline(TEXT, line.prefix),
                                                prefixWidth + TEXT_WIDTH_PADDING, lineHeight,
                                                GlueCanvas.FORMAT_LEFT | GlueCanvas.FORMAT_TOP,
                                                line.prefixColor);
                }

                WebPanelStyleUtils.drawText(canvas,
                                            TEXT,
                                            first,
                                            logLeft + prefixWidth, y + baseline - canvas.getBaseline(TEXT, first),
                                            textWidth - prefixWidth + TEXT_WIDTH_PADDING, lineHeight,
                                            GlueCanvas.FORMAT_LEFT | GlueCanvas.FORMAT_TOP,
                                            line.textColor);

                if (spans.size() > 1) {
                    WebPanelStyleUtils.drawText(canvas,
                                                TEXT,
                                                following.toString(),
                                                logLeft, y + lineHeight,
                                                textWidth + TEXT_WIDTH_PADDING, paragraph - lineHeight,
                                                GlueCanvas.FORMAT_LEFT | GlueCanvas.FORMAT_TOP,
                                                line.textColor);
                }

                // The paragraph's gap belongs to the paragraph above it, as for the rows.
                float shownTop = Math.max(y, logTop);
                float shownBottom = Math.min(y + paragraph, logBottom);
                float hoverBottom = Math.min(y + paragraph + PARAGRAPH_GAP, logBottom);

                if (!this.pressed && line.text.isPresented() && tooltip.isPointerIn(logLeft, shownTop, textWidth, hoverBottom - shownTop)) {
                    tooltip.show(line.text.getOriginalText(), TEXT, logLeft, shownTop, shownBottom, textWidth);
                }
            }

            y += paragraph + PARAGRAPH_GAP;
        }

        // The selection is marked over the text as a text input's is (ControlPainterUtils.fillTextRange).
        for (Piece piece : this.pieces) {
            if (this.selection.isSelected(piece.line)) {
                int length = this.lines.get(piece.line).getCopiedText().length();

                ControlPainterUtils.fillTextRange(canvas,
                                                  TEXT,
                                                  piece.text,
                                                  this.selection.getSelectionStart(piece.line) - piece.start,
                                                  this.selection.getSelectionEnd(piece.line, length) - piece.start,
                                                  piece.left,
                                                  piece.top);
            }
        }

        canvas.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, 0);
        bar.draw(canvas, logRight - WebScrollBar.WIDTH, logTop, logHeight);
    }

    /**
     * Returns the height of all paragraphs at a width.
     *
     * @param canvas the glue canvas
     * @param width  the text width
     * @return the paragraphs' heights, each with its gap
     */
    private float getHeight(@NotNull GlueCanvas canvas, float width) {
        float total = 0;

        for (Line line : this.lines) {
            total += getParagraphHeight(canvas, line, width) + PARAGRAPH_GAP;
        }

        return total;
    }

    /**
     * Presses the log: the scroll bar, or the text, where the press starts a selection ({@link LogSelectionModel#press}) or selects a word
     * on a double press; a press elsewhere ends the selection.
     *
     * @param canvas      the glue canvas
     * @param x           the interface x
     * @param y           the interface y
     * @param extend      whether the press extends the selection (Shift held)
     * @param doublePress whether the press is a double press
     * @return {@code true} if the press hit the scroll bar or the text area, {@code false} otherwise
     * @throws IllegalStateException if the log has no scroll bar yet
     */
    boolean press(@NotNull GlueCanvas canvas, float x, float y, boolean extend, boolean doublePress) {
        if (this.requireScrollBar().press(x, y)) {
            this.pressed = true;

            return true;
        }

        Bounds area = this.textArea;

        if (area == null ||
            !GlueCanvas.contains(x, y, area.getLeft(), area.getTop(), area.getRight() - area.getLeft(), area.getBottom() - area.getTop())) {
            this.selection.clear();

            return false;
        }

        this.pressed = true;

        Piece piece = this.findPiece(x, y);

        if (piece == null) {
            this.selection.clear();

            return true;
        }

        int index = piece.start + findIndexAt(canvas, piece, x);

        if (doublePress) {
            this.selection.selectWord(piece.line, this.lines.get(piece.line).getCopiedText(), index);
        } else {
            this.selection.press(piece.line, index, extend);
        }

        return true;
    }

    /**
     * Drags the pressed scroll bar, or the end of a selection the press started; above or below the log the end goes to the start of the
     * top row or the end of the bottom row.
     *
     * @param canvas the glue canvas
     * @param x      the interface x
     * @param y      the interface y
     * @throws IllegalStateException if the log has no scroll bar yet
     */
    void drag(@NotNull GlueCanvas canvas, float x, float y) {
        this.requireScrollBar().drag(y);

        Bounds area = this.textArea;

        if (!this.selection.isDragging() || area == null) {
            return;
        }

        boolean above = y < area.getTop();
        boolean below = y >= area.getBottom();
        // Above the log the top row's first piece, below it the bottom row's last piece.
        Piece piece = this.findPiece(above ? Float.NEGATIVE_INFINITY : below ? Float.POSITIVE_INFINITY : x, y);

        if (piece == null) {
            return;
        }

        int index;

        if (above) {
            index = piece.start;
        } else if (below) {
            index = piece.start + piece.text.length();
        } else {
            index = piece.start + findIndexAt(canvas, piece, x);
        }

        this.selection.drag(piece.line, index);
    }

    /**
     * Releases the scroll bar and the selection's press; the selection stays.
     *
     * @throws IllegalStateException if the log has no scroll bar yet
     */
    void release() {
        this.requireScrollBar().release();
        this.selection.release();

        this.pressed = false;
    }

    /**
     * Copies the selected text, one message per line ({@link LogSelectionModel#getSelectedText}).
     *
     * @param clipboard the clipboard
     * @return {@code true} if text was selected and copied, {@code false} otherwise
     */
    boolean copy(@NotNull TextClipboard clipboard) {
        if (!this.selection.hasSelection()) {
            return false;
        }

        List<String> copied = new ArrayList<>(this.lines.size());

        for (Line line : this.lines) {
            copied.add(line.getCopiedText());
        }

        clipboard.write(this.selection.getSelectedText(copied));

        return true;
    }

    /**
     * Finds the piece of the last draw at an interface position: in the last row that starts at or above its y (a paragraph gap belongs to the
     * row above; the top row above the log, the bottom row below it), the last piece that starts at or left of its x, else the row's first piece.
     *
     * @param x the interface x
     * @param y the interface y
     * @return the piece, or {@code null} if no piece was drawn
     */
    private @Nullable Piece findPiece(float x, float y) {
        if (this.pieces.isEmpty()) {
            return null;
        }

        Bounds area = this.textArea;
        // The bottom edge itself belongs to the row above it.
        float clamped = area == null ? y : Math.clamp(y, area.getTop(), Math.max(area.getTop(), area.getBottom() - 1));
        Piece found = this.pieces.getFirst();

        for (Piece piece : this.pieces) {
            if (piece.top > clamped) {
                break;
            }

            if (piece.top > found.top || piece.left <= x) {
                found = piece;
            }
        }

        return found;
    }

    /**
     * Scrolls the log by a wheel notch.
     *
     * @param down {@code true} for a notch toward the user
     * @throws IllegalStateException if the log has no scroll bar yet
     */
    void scrollByWheel(boolean down) {
        this.requireScrollBar().scrollByWheel(down);
    }

    private @NotNull WebScrollBar requireScrollBar() {
        WebScrollBar bar = this.scroll;

        if (bar == null) {
            throw Exceptions.newIllegalStateException(NO_SCROLL_BAR_MESSAGE);
        }

        return bar;
    }
}
