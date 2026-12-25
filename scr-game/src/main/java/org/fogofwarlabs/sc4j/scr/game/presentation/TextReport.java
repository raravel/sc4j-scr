package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents one notification of the message lines ({@link MessageLines.ChatListener}, {@link MessageLines.TextListener}) with the values it
 * reports, taken when the lines were written: a chat or whisper line, a trigger text, a written line or a line that an EUD write changed. A
 * write inside a run of a tick reports through a text report that a presentation effect of the tick delivers ({@link PresentationEffects}).
 * <p>
 * The pieces of the report are the lines the write left in the line memory: every piece of a chat line or trigger text that the rotation still
 * holds after the write, in writing order, and the one line of a written or changed line, with their bytes, style, colour and expiry.
 */
public final class TextReport {
    /**
     * The kinds of notifications.
     */
    public enum Kind {
        /**
         * A chat or whisper line ({@link MessageLines.ChatListener#onChatWritten}), followed by its text
         * ({@link MessageLines.TextListener#onTextWritten}) when it has a text source and wrote a line.
         */
        CHAT,
        /**
         * A trigger text ({@link MessageLines.TextListener#onTextWritten}).
         */
        TEXT,
        /**
         * A written rotating line or system line ({@link MessageLines.TextListener#onLineWritten}).
         */
        LINE,
        /**
         * A rotating line or the system line that an EUD write changed ({@link MessageLines.TextListener#onLineMemoryWritten}).
         */
        LINE_MEMORY
    }


    private final @NotNull Kind kind;
    private final MessageLines.@Nullable TextSource source;
    private final int sender;

    private final byte @NotNull [] text;
    private final int style;
    private final int color;
    private final int textStart;
    private final int firstLine;
    private final int lineCount;

    private final int @NotNull [] pieceLines;
    private final byte @NotNull [] @NotNull [] pieceBytes;
    private final int @NotNull [] pieceStyles;
    private final int @NotNull [] pieceColors;
    private final int @NotNull [] pieceDeadlines;

    /**
     * Creates a {@link TextReport} instance. Only the message lines create reports.
     *
     * @param kind           the kind of the notification
     * @param source         the kind of the text of a {@link Kind#CHAT} or {@link Kind#TEXT} report, or {@code null}
     * @param sender         the sender slot, or {@link MessageLines#NO_SENDER_SLOT}
     * @param text           the formatted line of a {@link Kind#CHAT} or {@link Kind#TEXT} report, the line bytes of the other kinds
     * @param style          the colour code of a chat line, or {@code 0}
     * @param color          the packed {@code 0xRRGGBBAA} starting colour of a chat line, or {@code 0}
     * @param textStart      the index of the text in the formatted line
     * @param firstLine      the rotating line of the first piece, or the line of a {@link Kind#LINE} or {@link Kind#LINE_MEMORY} report
     * @param lineCount      the number of pieces written
     * @param pieceLines     the lines of the reported pieces
     * @param pieceBytes     the bytes of each reported piece up to its first zero
     * @param pieceStyles    the style code of each reported piece
     * @param pieceColors    the starting colour of each reported piece
     * @param pieceDeadlines the host tick at which each reported piece expires
     */
    TextReport(@NotNull Kind kind, MessageLines.@Nullable TextSource source, int sender,
               byte @NotNull [] text, int style, int color, int textStart, int firstLine, int lineCount,
               int @NotNull [] pieceLines, byte @NotNull [] @NotNull [] pieceBytes, int @NotNull [] pieceStyles, int @NotNull [] pieceColors,
               int @NotNull [] pieceDeadlines) {
        this.kind   = kind;
        this.source = source;
        this.sender = sender;

        this.text      = text;
        this.style     = style;
        this.color     = color;
        this.textStart = textStart;
        this.firstLine = firstLine;
        this.lineCount = lineCount;

        this.pieceLines     = pieceLines;
        this.pieceBytes     = pieceBytes;
        this.pieceStyles    = pieceStyles;
        this.pieceColors    = pieceColors;
        this.pieceDeadlines = pieceDeadlines;
    }

    /**
     * @return the kind of the notification
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the kind of the text of a {@link Kind#CHAT} or {@link Kind#TEXT} report, or {@code null} for a chat line without one and other kinds
     */
    public MessageLines.@Nullable TextSource getSource() {
        return this.source;
    }

    /**
     * @return the sender slot, or {@link MessageLines#NO_SENDER_SLOT}
     */
    public int getSender() {
        return this.sender;
    }

    /**
     * @return the formatted line of a {@link Kind#CHAT} or {@link Kind#TEXT} report, shared by every delivery, else the line bytes up to the first zero
     */
    public byte @NotNull [] getText() {
        return this.text;
    }

    /**
     * @return the colour code of a chat line, {@code 0} for the other kinds
     */
    public int getStyle() {
        return this.style;
    }

    /**
     * @return the packed {@code 0xRRGGBBAA} starting colour of a chat line, or {@code 0}
     */
    public int getColor() {
        return this.color;
    }

    /**
     * @return the index of the text in the formatted line, after the sender prefix
     */
    public int getTextStart() {
        return this.textStart;
    }

    /**
     * @return the rotating line of the first piece, or the line of a {@link Kind#LINE} or {@link Kind#LINE_MEMORY} report
     */
    public int getFirstLine() {
        return this.firstLine;
    }

    /**
     * @return the number of pieces the write placed
     */
    public int getLineCount() {
        return this.lineCount;
    }

    /**
     * @return the number of reported pieces
     */
    public int getPieceCount() {
        return this.pieceLines.length;
    }

    /**
     * @param piece the piece position
     * @return the line of the piece
     * @throws IndexOutOfBoundsException if the position is negative or not below {@link #getPieceCount()}
     */
    public int getPieceLine(int piece) {
        return this.pieceLines[piece];
    }

    /**
     * @param piece the piece position
     * @return a copy of the bytes of the piece up to its first zero
     * @throws IndexOutOfBoundsException if the position is negative or not below {@link #getPieceCount()}
     */
    public byte @NotNull [] getPieceBytes(int piece) {
        return this.pieceBytes[piece].clone();
    }

    /**
     * @param piece the piece position
     * @return the style code of the piece
     * @throws IndexOutOfBoundsException if the position is negative or not below {@link #getPieceCount()}
     */
    public int getPieceStyle(int piece) {
        return this.pieceStyles[piece];
    }

    /**
     * @param piece the piece position
     * @return the packed {@code 0xRRGGBBAA} starting colour of the piece, or {@code 0}
     * @throws IndexOutOfBoundsException if the position is negative or not below {@link #getPieceCount()}
     */
    public int getPieceColor(int piece) {
        return this.pieceColors[piece];
    }

    /**
     * @param piece the piece position
     * @return the host tick at which the piece expires
     * @throws IndexOutOfBoundsException if the position is negative or not below {@link #getPieceCount()}
     */
    public int getPieceDeadline(int piece) {
        return this.pieceDeadlines[piece];
    }


    /**
     * Delivers the notification to the listeners of the message lines, as the write that made it would have: a chat line to the chat listener and
     * then, with a text source and a written line, to the text listener; the other kinds to the text listener.
     *
     * @param chatListener the receiver of chat lines, or {@code null}
     * @param textListener the receiver of texts and line writes, or {@code null}
     */
    public void deliver(MessageLines.@Nullable ChatListener chatListener, MessageLines.@Nullable TextListener textListener) {
        switch (this.kind) {
            case CHAT -> {
                if (chatListener != null) {
                    chatListener.onChatWritten(this.text, this.style, this.color, this.sender, this.textStart, this.source);
                }

                if (textListener != null && this.source != null && this.lineCount > 0) {
                    textListener.onTextWritten(this.source, this.sender, this.text, this.textStart, this.firstLine, this.lineCount);
                }
            }
            case TEXT -> {
                if (textListener != null && this.source != null) {
                    textListener.onTextWritten(this.source, this.sender, this.text, this.textStart, this.firstLine, this.lineCount);
                }
            }
            case LINE -> {
                if (textListener != null) {
                    textListener.onLineWritten(this.firstLine);
                }
            }
            case LINE_MEMORY -> {
                if (textListener != null) {
                    textListener.onLineMemoryWritten(this.firstLine);
                }
            }
        }
    }

    /**
     * Creates the key of the presentation effect of this report by its content: its kind, text source and sender, with its text, and for a line
     * that an EUD write changed the written line. The rotating line positions of a written text are not part of the key; equal texts of one
     * run differ by their occurrence ({@link EffectKey#getOccurrence()}).
     *
     * @return the created {@link EffectKey} instance, the first of its content
     */
    @NotNull EffectKey createKey() {
        int line = this.kind == Kind.LINE_MEMORY ? this.firstLine : -1;
        int[] operands = {this.kind.ordinal(), this.source == null ? -1 : this.source.ordinal(), this.sender, line};

        return new EffectKey(EffectKey.Kind.TEXT_REPORT, operands, this.text, 0);
    }
}
