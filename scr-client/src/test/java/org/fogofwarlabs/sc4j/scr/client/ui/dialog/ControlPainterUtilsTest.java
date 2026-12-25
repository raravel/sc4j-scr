package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * Verifies the font selection of a dialog control by its text size flags, the text range fill and pointer index measured within a drawn line, and
 * the caret of a drawn edit text.
 */
final class ControlPainterUtilsTest {
    /**
     * The interface font slots from the smallest to the biggest font.
     */
    private static final int SMALL_FONT = 0;
    private static final int NORMAL_FONT = 1;
    private static final int BIG_FONT = 2;
    private static final int BIGGER_FONT = 3;

    /**
     * The left and top edges of the filled line and the height of its fill: the line height less the line gap.
     */
    private static final float LINE_LEFT = 100;
    private static final float LINE_TOP = 50;
    private static final float FILL_HEIGHT = 12;

    /**
     * The right edge of a drawn edit control less its pad and the control height.
     */
    private static final float EDIT_RIGHT = 300;
    private static final float EDIT_HEIGHT = 20;
    /**
     * The text colour of a page's text input.
     */
    private static final int PAGE_TEXT_COLOR = 0x89F85CFF;
    /**
     * The look of a page's text input.
     */
    private static final @NotNull EditTextStyle PAGE_INPUT_STYLE = EditTextStyle.createWebPanel(PAGE_TEXT_COLOR);
    private static final int MAXIMUM_LENGTH = 78;
    private static final long TIME = 0;

    /**
     * Fills a range of a line with the kerned measure.
     *
     * @param line  the drawn line
     * @param start the first filled index
     * @param end   the index after the filled characters
     * @return the fills as {@code {left, top, width, height}}
     */
    private static @NotNull List<float[]> fillTextRange(@NotNull String line, int start, int end) {
        RecordingDialogPainter painter = new RecordingDialogPainter(RecordingDialogPainter.KERNED_MEASURE);

        ControlPainterUtils.fillTextRange(painter, NORMAL_FONT, line, start, end, LINE_LEFT, LINE_TOP);

        return painter.getFills();
    }

    /**
     * Types the supplied characters into an empty edit text, the caret at its end.
     *
     * @param text the characters to type
     * @return the edit text
     */
    private static @NotNull EditText createTypedEditText(@NotNull String text) {
        EditText edit = new EditText("", MAXIMUM_LENGTH, "");

        for (char character : text.toCharArray()) {
            edit.type(character, TIME);
        }

        return edit;
    }

    /**
     * Draws an edit text with the shared edit draw and the kerned measure.
     *
     * @param edit    the edit text
     * @param focused whether the control has the keyboard focus
     * @param style   the look of the edit text
     * @return the painter that recorded the draw
     */
    private static @NotNull RecordingDialogPainter drawEditText(@NotNull EditText edit, boolean focused, @NotNull EditTextStyle style) {
        RecordingDialogPainter painter = new RecordingDialogPainter(RecordingDialogPainter.KERNED_MEASURE);

        ControlPainterUtils.drawEditText(painter,
                                         NORMAL_FONT,
                                         edit,
                                         EditText.ScrollMode.CARET,
                                         LINE_LEFT, LINE_TOP,
                                         EDIT_RIGHT, EDIT_HEIGHT,
                                         EDIT_RIGHT,
                                         focused,
                                         style);

        return painter;
    }

    @Test
    void get_font_slot_should_select_font_by_text_size_flags() {
        Assertions.assertEquals(NORMAL_FONT, ControlPainterUtils.getFontSlot(Set.of()));
        Assertions.assertEquals(SMALL_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_SMALLTEXT", "RC_BIGTEXT")));
        Assertions.assertEquals(BIG_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGTEXT")));
        Assertions.assertEquals(BIG_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGTEXT", "RC_BIGGERTEXT")));
        Assertions.assertEquals(BIGGER_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGGERTEXT")));
    }

    @Test
    void fill_text_range_should_measure_the_range_within_the_drawn_line() {
        // A before V advances 9 - 1.5: the range [1, 3) starts at floor(7.5) and is ceil(24 - 7.5) wide.
        Assertions.assertArrayEquals(new float[]{107, LINE_TOP, 17, FILL_HEIGHT}, fillTextRange("AVAV", 1, 3).getFirst());
        // A line with Hangul takes the wide path for every glyph: A 11, B 12.
        Assertions.assertArrayEquals(new float[]{111, LINE_TOP, 12, FILL_HEIGHT}, fillTextRange("AB한", 1, 2).getFirst());
        // The range is clamped to the line; an empty range fills nothing.
        Assertions.assertArrayEquals(new float[]{LINE_LEFT, LINE_TOP, 17, FILL_HEIGHT}, fillTextRange("AV", -2, 9).getFirst());
        Assertions.assertTrue(fillTextRange("AVAV", 2, 2).isEmpty());
    }

    @Test
    void find_index_at_should_measure_each_leading_part_within_the_line() {
        // The boundaries of AVAV stand at 0, 7.5, 16.5, 24 and 33; a position before a character's middle falls before it.
        Assertions.assertEquals(0, ControlPainterUtils.findIndexAt("AVAV", 3.5f, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(1, ControlPainterUtils.findIndexAt("AVAV", 4, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(2, ControlPainterUtils.findIndexAt("AVAV", 12, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(3, ControlPainterUtils.findIndexAt("AVAV", 28, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(4, ControlPainterUtils.findIndexAt("AVAV", 28.5f, RecordingDialogPainter.KERNED_MEASURE));
        // On the wide path Hangul advances 12.
        Assertions.assertEquals(1, ControlPainterUtils.findIndexAt("한A", 6, RecordingDialogPainter.KERNED_MEASURE));
    }

    @Test
    void draw_edit_text_should_draw_a_page_input_caret_at_the_pen_of_the_character_after_it() {
        EditText edit = createTypedEditText("AVAV");

        edit.moveCaret(1, false, TIME);

        RecordingDialogPainter painter = drawEditText(edit, true, PAGE_INPUT_STYLE);
        float caretWidth = 1 / RecordingDialogPainter.SCALE;

        // The text is drawn without the caret glyph; A advances 9 - 1.5 before V, so the caret stands at 7.5, one screen pixel wide, one line tall.
        Assertions.assertEquals("AVAV", painter.getTexts().getLast());
        Assertions.assertEquals(1, painter.getFills().size());
        Assertions.assertArrayEquals(new float[]{107.5f, LINE_TOP, caretWidth, RecordingDialogPainter.LINE_HEIGHT}, painter.getFills().getFirst());

        // At the end of the line the caret stands after 7.5 + 9 + 7.5 + 9.
        edit.moveCaret(4, false, TIME);

        Assertions.assertArrayEquals(new float[]{133, LINE_TOP, caretWidth, RecordingDialogPainter.LINE_HEIGHT},
                                     drawEditText(edit, true, PAGE_INPUT_STYLE).getFills().getFirst());
    }

    @Test
    void draw_edit_text_should_hide_a_page_input_caret_without_focus_or_with_a_selection() {
        EditText edit = createTypedEditText("AVAV");

        Assertions.assertTrue(drawEditText(edit, false, PAGE_INPUT_STYLE).getFills().isEmpty());

        // The selection [1, 3) is filled from floor(7.5) over ceil(24 - 7.5); no caret is drawn with it.
        edit.moveCaret(1, false, TIME);
        edit.moveCaret(3, true, TIME);

        List<float[]> fills = drawEditText(edit, true, PAGE_INPUT_STYLE).getFills();

        Assertions.assertEquals(1, fills.size());
        Assertions.assertArrayEquals(new float[]{107, LINE_TOP, 17, FILL_HEIGHT}, fills.getFirst());
    }

    @Test
    void draw_edit_text_should_draw_the_caret_glyph_within_a_dialog_edit_text() {
        EditText edit = createTypedEditText("AVAV");

        edit.moveCaret(1, false, TIME);

        RecordingDialogPainter painter = drawEditText(edit, true, EditTextStyle.CLASSIC);

        Assertions.assertEquals("A" + EditText.CARET + "VAV", painter.getCodeTexts().getLast());
        Assertions.assertTrue(painter.getFills().isEmpty());
    }
}
