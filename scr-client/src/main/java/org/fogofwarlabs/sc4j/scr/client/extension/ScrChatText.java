package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * One chat text of another player as a chat surface shows it ({@link ScrTextPresenter#presentChat}). The client asks its presenter once per
 * written line; every view of the same line, such as the logs of one channel entry or the message area and the chat history of one game
 * line, shares the answer.
 */
public final class ScrChatText {
    private final @NotNull String text;
    private final int protectedLength;
    private final @NotNull ScrChatKind kind;

    private final @NotNull ScrChatSurface surface;
    private final @NotNull Locale target;

    /**
     * Creates a {@link ScrChatText} instance.
     *
     * @param text            the text
     * @param protectedLength the length of the start of the text that stays as it is, such as the name an emote starts with, or {@code 0}
     * @param kind            the kind of the text
     * @param surface         the place that shows the text
     * @param target          the text language of the client
     */
    public ScrChatText(@NotNull String text, int protectedLength, @NotNull ScrChatKind kind, @NotNull ScrChatSurface surface,
                       @NotNull Locale target) {
        this.text            = text;
        this.protectedLength = protectedLength;
        this.kind            = kind;

        this.surface = surface;
        this.target  = target;
    }

    /**
     * @return the text
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the length of the start of the text that stays as it is, such as the name an emote starts with, or {@code 0}
     */
    public int getProtectedLength() {
        return this.protectedLength;
    }

    /**
     * @return the kind of the text
     */
    public @NotNull ScrChatKind getKind() {
        return this.kind;
    }

    /**
     * @return the place that shows the text
     */
    public @NotNull ScrChatSurface getSurface() {
        return this.surface;
    }

    /**
     * @return the text language of the client
     */
    public @NotNull Locale getTarget() {
        return this.target;
    }
}
