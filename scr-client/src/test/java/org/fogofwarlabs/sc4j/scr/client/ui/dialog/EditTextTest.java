package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.scr.render.ui.LineMeasure;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies the first visible character of the caret-following and end-following scroll modes, the drawn line and caret, the pointer index
 * within the drawn line, and pointer and key selection of an edit text.
 */
final class EditTextTest {
    private static final int TYPED_MAXIMUM_LENGTH = 78;
    private static final long TIME = 0;

    /**
     * The fixed advance of every character in interface units.
     */
    private static final float CHARACTER_ADVANCE = 10;

    /**
     * The advance of a line's characters before an index at ten pixels per character.
     */
    private static final @NotNull LineMeasure MEASURE = (line, end) -> end * CHARACTER_ADVANCE;

    /**
     * The interface x where the visible text was drawn and the width of its box: twelve characters.
     */
    private static final float TEXT_LEFT = 100;
    private static final float TEXT_WIDTH = 120;
    /**
     * The width of a text box whose character wrap moves a character after {@code AVAV} below the box.
     */
    private static final float KERNED_TEXT_WIDTH = 40;

    /**
     * The text room in interface units: four and a half characters.
     */
    private static final float ROOM = 45;
    /**
     * The text room of the kerned cases.
     */
    private static final float KERNED_ROOM = 34;

    /**
     * The highlighted caret glyph followed by the normal text colour code.
     */
    private static final @NotNull String CARET = "\u0004¦\u0001";

    /**
     * Types the supplied characters into an empty fixture text input.
     *
     * @param text the characters to type
     * @return the populated text input
     */
    private static @NotNull EditText createTypedEditText(@NotNull String text) {
        EditText edit = new EditText("", TYPED_MAXIMUM_LENGTH, "");

        for (char character : text.toCharArray()) {
            edit.type(character, TIME);
        }

        return edit;
    }

    @Test
    void end_mode_keeps_end_of_text_visible() {
        EditText edit = createTypedEditText("abcdefghij");

        // Room 45: going back from the end takes characters while the line from them to the end is narrower than the room: 10, 20, 30, 40.
        edit.updateScroll(EditText.ScrollMode.END, ROOM, MEASURE);

        Assertions.assertEquals(6, edit.getScroll());
        Assertions.assertEquals("ghij", edit.getDrawnText(false));
        Assertions.assertEquals("ghij" + CARET, edit.getDrawnText(true));
    }

    @Test
    void end_mode_shows_short_text_from_its_start() {
        EditText edit = createTypedEditText("abc");

        edit.updateScroll(EditText.ScrollMode.END, ROOM, MEASURE);

        Assertions.assertEquals(0, edit.getScroll());
        Assertions.assertEquals("abc", edit.getDrawnText(false));
    }

    @Test
    void caret_mode_scrolls_only_when_text_before_caret_fills_room() {
        EditText edit = createTypedEditText("abcd");

        // 40 < 45: no change.
        edit.updateScroll(EditText.ScrollMode.CARET, ROOM, MEASURE);

        Assertions.assertEquals(0, edit.getScroll());

        edit.type('e', TIME);
        // 50 >= 45: the first visible character steps back from the caret (5) while the characters up to it stay narrower: 10, 20, 30, 40.
        edit.updateScroll(EditText.ScrollMode.CARET, ROOM, MEASURE);

        Assertions.assertEquals(1, edit.getScroll());

        // A caret before the first visible character becomes it.
        edit.press(TextEditKey.HOME, TIME);
        edit.updateScroll(EditText.ScrollMode.CARET, ROOM, MEASURE);

        Assertions.assertEquals(0, edit.getScroll());
    }

    @Test
    void get_drawn_text_should_omit_caret_before_first_visible_character() {
        EditText edit = createTypedEditText("abcdefghij");

        edit.updateScroll(EditText.ScrollMode.END, ROOM, MEASURE);
        edit.press(TextEditKey.HOME, TIME);

        Assertions.assertEquals("ghij", edit.getDrawnText(true));
        Assertions.assertEquals(-1, edit.findDrawnCaret(true));
    }

    @Test
    void find_drawn_caret_should_count_from_the_first_visible_character_while_focused() {
        EditText edit = createTypedEditText("abcdefghij");

        edit.updateScroll(EditText.ScrollMode.END, ROOM, MEASURE);
        edit.press(TextEditKey.LEFT, TIME);

        // The first visible character is g; the caret before j is the fourth boundary of ghij.
        Assertions.assertEquals(3, edit.findDrawnCaret(true));
        Assertions.assertEquals(-1, edit.findDrawnCaret(false));
        Assertions.assertEquals("ghi" + CARET + "j", edit.getDrawnText(true));
    }

    @Test
    void find_index_at_should_map_the_pointer_from_the_first_visible_character() {
        EditText edit = createTypedEditText("abcdefghij");

        // The first visible character is g (6), drawn at x 100.
        edit.updateScroll(EditText.ScrollMode.END, ROOM, MEASURE);
        edit.setTextBox(TEXT_LEFT, TEXT_WIDTH);

        Assertions.assertEquals(6, edit.findIndexAt(TEXT_LEFT - CHARACTER_ADVANCE, MEASURE));
        Assertions.assertEquals(7, edit.findIndexAt(TEXT_LEFT + 14, MEASURE));
        Assertions.assertEquals(8, edit.findIndexAt(TEXT_LEFT + 15, MEASURE));
        Assertions.assertEquals(10, edit.findIndexAt(TEXT_LEFT + ROOM * 2, MEASURE));
    }

    @Test
    void pointer_press_and_drag_select_text() {
        EditText edit = createTypedEditText("hello world");

        edit.setTextBox(TEXT_LEFT, TEXT_WIDTH);
        // A press at the second l, a drag past the o of world.
        edit.moveCaret(edit.findIndexAt(TEXT_LEFT + 31, MEASURE), false, TIME);
        edit.moveCaret(edit.findIndexAt(TEXT_LEFT + 78, MEASURE), true, TIME);

        Assertions.assertEquals(3, edit.getSelectionStart());
        Assertions.assertEquals(8, edit.getSelectionEnd());

        // A Shift press extends from the press.
        edit.moveCaret(edit.findIndexAt(TEXT_LEFT, MEASURE), true, TIME);

        Assertions.assertEquals(0, edit.getSelectionStart());
        Assertions.assertEquals(3, edit.getSelectionEnd());

        edit.selectWord(edit.findIndexAt(TEXT_LEFT + 72, MEASURE), TIME);

        Assertions.assertEquals(6, edit.getSelectionStart());
        Assertions.assertEquals(11, edit.getSelectionEnd());
    }

    @Test
    void press_should_extend_the_selection_with_shift() {
        EditText edit = createTypedEditText("gg wp");

        edit.press(TextEditKey.LEFT, true, TIME);
        edit.press(TextEditKey.LEFT, true, TIME);

        Assertions.assertEquals(3, edit.getSelectionStart());
        Assertions.assertEquals(5, edit.getSelectionEnd());
        Assertions.assertTrue(edit.type('x', TIME));
        Assertions.assertEquals("gg x", edit.getText());
    }

    @Test
    void update_scroll_should_measure_the_line_drawn_from_the_first_visible_character() {
        // AVAV is 33 wide with A kerned 1.5 closer to V, less than the room: the caret stays in view from the start.
        EditText edit = createTypedEditText("AVAV");

        edit.updateScroll(EditText.ScrollMode.CARET, KERNED_ROOM, RecordingDialogPainter.KERNED_MEASURE);

        Assertions.assertEquals(0, edit.getScroll());

        // From the end of AVAVAV: VAV 25.5 and AVAV 33 fit, VAVAV 42 does not.
        EditText end = createTypedEditText("AVAVAV");

        end.updateScroll(EditText.ScrollMode.END, KERNED_ROOM, RecordingDialogPainter.KERNED_MEASURE);

        Assertions.assertEquals(2, end.getScroll());
    }

    @Test
    void find_index_at_should_measure_within_the_drawn_line() {
        EditText edit = createTypedEditText("AVAV");

        edit.setTextBox(TEXT_LEFT, TEXT_WIDTH);

        // A kerned with V ends at 7.5, so 4 pixels in is past its middle.
        Assertions.assertEquals(1, edit.findIndexAt(TEXT_LEFT + 4, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(0, edit.findIndexAt(TEXT_LEFT + 3, RecordingDialogPainter.KERNED_MEASURE));
    }

    @Test
    void drawn_line_ends_where_the_character_wrap_moves_a_character_below_the_box() {
        // AVAV is 33 wide on the narrow path; AVAV with Hangul takes the wide path and is 53 wide, past the wrap width 39.
        EditText edit = createTypedEditText("AVAV한");

        edit.press(TextEditKey.LEFT, TIME);
        edit.setTextBox(TEXT_LEFT, KERNED_TEXT_WIDTH);

        Assertions.assertEquals("AVAV", edit.getDrawnLine(RecordingDialogPainter.KERNED_MEASURE));

        // The caret after AVAV is measured on the drawn narrow line, 33 < 34; measured with the Hangul below the box it would be 41.
        edit.updateScroll(EditText.ScrollMode.CARET, KERNED_ROOM, RecordingDialogPainter.KERNED_MEASURE);

        Assertions.assertEquals(0, edit.getScroll());

        // A on the narrow path ends at 7.5, so 4 pixels in is past its middle; on the wide path it would end at 9.5.
        Assertions.assertEquals(1, edit.findIndexAt(TEXT_LEFT + 4, RecordingDialogPainter.KERNED_MEASURE));
    }
}
