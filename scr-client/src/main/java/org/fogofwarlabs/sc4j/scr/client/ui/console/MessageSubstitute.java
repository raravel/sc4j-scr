package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.jetbrains.annotations.NotNull;

/**
 * The text a message line shows in place of its bytes ({@link MessageAreaTexts#findSubstitute}), with the style and colour it starts with.
 */
final class MessageSubstitute {
    private final @NotNull String text;
    private final int style;
    private final int color;

    /**
     * Creates a {@link MessageSubstitute} instance.
     *
     * @param text  the text, empty for a line that shows nothing
     * @param style the style code the text starts with
     * @param color the packed {@code 0xRRGGBBAA} starting colour, or {@code 0} when the text starts with its style code
     */
    MessageSubstitute(@NotNull String text, int style, int color) {
        this.text  = text;
        this.style = style;
        this.color = color;
    }

    /**
     * @return the text, empty for a line that shows nothing
     */
    @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the style code the text starts with
     */
    int getStyle() {
        return this.style;
    }

    /**
     * @return the packed {@code 0xRRGGBBAA} starting colour, or {@code 0} when the text starts with its style code
     */
    int getColor() {
        return this.color;
    }
}
