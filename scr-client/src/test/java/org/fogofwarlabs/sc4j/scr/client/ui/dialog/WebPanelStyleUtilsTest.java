package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Verifies the shadow of web panel text.
 */
final class WebPanelStyleUtilsTest {
    private static final int FONT_SLOT = 0;
    private static final float TEXT_WIDTH = 200;
    private static final float TEXT_HEIGHT = 20;
    private static final int TEXT_COLOR = 0xFFFFFFFF;

    /**
     * Draws a line of web panel text with its shadow.
     *
     * @param text the line
     * @return the drawn shadow and text, in drawing order
     */
    private static @NotNull List<String> drawText(@NotNull String text) {
        RecordingDialogPainter painter = new RecordingDialogPainter();

        WebPanelStyleUtils.drawText(painter, FONT_SLOT, text, 0, 0, TEXT_WIDTH, TEXT_HEIGHT, InterfaceText.LEFT | InterfaceText.TOP, TEXT_COLOR);

        return painter.getTexts();
    }

    @Test
    void draw_text_should_leave_the_edit_caret_out_of_the_shadow() {
        // The caret advances nothing in the text; in the shadow it would be a glyph and move the shadow of the text after it.
        Assertions.assertEquals(List.of("ab한글", "ab" + EditText.CARET + "한글"), drawText("ab" + EditText.CARET + "한글"));
    }

    @Test
    void draw_text_should_drop_the_color_codes_of_the_shadow_only() {
        Assertions.assertEquals(List.of("ab", "\u0003a\u0001b"), drawText("\u0003a\u0001b"));
    }
}
