package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.jetbrains.annotations.NotNull;

/**
 * The look of an edit text drawn by {@link ControlPainterUtils#drawEditText}. The classic look of a dialog's edit control draws in the text colour
 * code with the caret glyph within its text. The web-panel look of a page's text input draws in a packed colour with the page's caret
 * ({@link WebPanelStyleUtils#drawCaret}) after its text, hidden while text is selected.
 */
public abstract class EditTextStyle {
    /**
     * The classic look of a dialog's edit control: the text colour code {@link DialogPainter#CODE_TEXT} and the caret glyph within the text.
     */
    public static final @NotNull EditTextStyle CLASSIC = new Classic();

    /**
     * The classic look of a dialog's edit control.
     */
    private static final class Classic extends EditTextStyle {
        /**
         * Draws a text of the edit text in the look's colour.
         *
         * @param painter the painter
         * @param slot    the font slot
         * @param text    the text
         * @param left    the rectangle left
         * @param top     the rectangle top
         * @param width   the rectangle width
         * @param height  the rectangle height
         * @param format  the {@link InterfaceText} format
         */
        @Override
        void drawText(@NotNull DialogPainter painter, int slot, @NotNull String text, float left, float top, float width, float height, int format) {
            painter.drawCodeText(slot, text, left, top, width, height, format, DialogPainter.CODE_TEXT);
        }

        /**
         * Returns the visible text of an edit text as the look draws it.
         *
         * @param edit    the edit text
         * @param focused whether the control has the keyboard focus
         * @return the drawn text
         */
        @Override
        @NotNull String getDrawnText(@NotNull EditText edit, boolean focused) {
            return edit.getDrawnText(focused);
        }

        /**
         * Draws the caret of an edit text after its text, if the look draws one there.
         *
         * @param painter the painter
         * @param slot    the font slot
         * @param edit    the edit text
         * @param line    the drawn line
         * @param left    the line's left edge
         * @param top     the line's top edge
         * @param focused whether the control has the keyboard focus
         */
        @Override
        void drawCaret(@NotNull DialogPainter painter, int slot,
                       @NotNull EditText edit, @NotNull String line,
                       float left, float top,
                       boolean focused) {
        }
    }

    /**
     * The web-panel look of a page's text input.
     */
    private static final class WebPanel extends EditTextStyle {
        private final int color;

        /**
         * Creates a {@link WebPanel} instance.
         *
         * @param color the packed {@code 0xRRGGBBAA} text colour
         */
        private WebPanel(int color) {
            this.color = color;
        }

        /**
         * Draws a text of the edit text in the look's colour.
         *
         * @param painter the painter
         * @param slot    the font slot
         * @param text    the text
         * @param left    the rectangle left
         * @param top     the rectangle top
         * @param width   the rectangle width
         * @param height  the rectangle height
         * @param format  the {@link InterfaceText} format
         */
        @Override
        void drawText(@NotNull DialogPainter painter, int slot, @NotNull String text, float left, float top, float width, float height, int format) {
            WebPanelStyleUtils.drawText(painter, slot, text, left, top, width, height, format, this.color);
        }

        /**
         * Returns the visible text of an edit text as the look draws it.
         *
         * @param edit    the edit text
         * @param focused whether the control has the keyboard focus
         * @return the drawn text
         */
        @Override
        @NotNull String getDrawnText(@NotNull EditText edit, boolean focused) {
            return edit.getDrawnText(false);
        }

        /**
         * Draws the caret of an edit text after its text, if the look draws one there.
         *
         * @param painter the painter
         * @param slot    the font slot
         * @param edit    the edit text
         * @param line    the drawn line
         * @param left    the line's left edge
         * @param top     the line's top edge
         * @param focused whether the control has the keyboard focus
         */
        @Override
        void drawCaret(@NotNull DialogPainter painter, int slot,
                       @NotNull EditText edit, @NotNull String line,
                       float left, float top,
                       boolean focused) {
            int caret = edit.findDrawnCaret(focused);

            if (caret >= 0 && caret <= line.length() && edit.getSelectionStart() == edit.getSelectionEnd()) {
                WebPanelStyleUtils.drawCaret(painter, slot, line, caret, left, top, this.color);
            }
        }
    }

    /**
     * Creates an {@link EditTextStyle} instance of the web-panel look of a page's text input.
     *
     * @param color the packed {@code 0xRRGGBBAA} text colour
     * @return the created {@link EditTextStyle} instance
     */
    public static @NotNull EditTextStyle createWebPanel(int color) {
        return new WebPanel(color);
    }


    /**
     * Creates an {@link EditTextStyle} instance.
     */
    private EditTextStyle() {
    }

    /**
     * Draws a text of the edit text in the look's colour.
     *
     * @param painter the painter
     * @param slot    the font slot
     * @param text    the text
     * @param left    the rectangle left
     * @param top     the rectangle top
     * @param width   the rectangle width
     * @param height  the rectangle height
     * @param format  the {@link InterfaceText} format
     */
    abstract void drawText(@NotNull DialogPainter painter, int slot, @NotNull String text,
                           float left, float top, float width, float height,
                           int format);

    /**
     * Returns the visible text of an edit text as the look draws it.
     *
     * @param edit    the edit text
     * @param focused whether the control has the keyboard focus
     * @return the drawn text
     */
    abstract @NotNull String getDrawnText(@NotNull EditText edit, boolean focused);

    /**
     * Draws the caret of an edit text after its text, if the look draws one there.
     *
     * @param painter the painter
     * @param slot    the font slot
     * @param edit    the edit text
     * @param line    the drawn line
     * @param left    the line's left edge
     * @param top     the line's top edge
     * @param focused whether the control has the keyboard focus
     */
    abstract void drawCaret(@NotNull DialogPainter painter, int slot,
                            @NotNull EditText edit, @NotNull String line,
                            float left, float top,
                            boolean focused);
}
