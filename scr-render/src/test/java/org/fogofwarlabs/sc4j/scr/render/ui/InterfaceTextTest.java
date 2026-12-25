package org.fogofwarlabs.sc4j.scr.render.ui;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Checks the alignment, wrapping and end-of-text rules of {@link InterfaceText}, the colour it carries across lines and the pen of the edit caret.
 */
final class InterfaceTextTest {
    /**
     * The first printable character and the advance of every printable character.
     */
    private static final char FIRST_PRINTABLE = 0x20;
    private static final int CHARACTER_WIDTH = 10;

    /**
     * The message area row: the pen and the inclusive right edge {@code W - 10} of the {@code 640}-wide interface.
     */
    private static final int MESSAGE_ROW_PEN = 10;
    private static final int MESSAGE_ROW_RIGHT = 630;
    /**
     * The inclusive right edge of the wrapping cases.
     */
    private static final int WRAP_RIGHT = 55;
    /**
     * The carriage returns after the line, more than a message line holds in bytes.
     */
    private static final int PADDING_LENGTH = 300;

    /**
     * Ten pixels per printable character; control codes advance nothing.
     */
    private static final @NotNull ToDoubleFunction<String> MEASURE = text -> {
        int width = 0;

        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) >= FIRST_PRINTABLE) {
                width += CHARACTER_WIDTH;
            }
        }

        return width;
    };
    /**
     * The pen colour a text starts in: the game's code 2.
     */
    private static final int START_COLOR = InterfaceFont.getCodeColor(2);

    /**
     * The edit caret as the edit control inserts it: code {@code 0x04}, the caret glyph and code {@code 0x01}.
     */
    private static final @NotNull String CARET = "\u0004¦\u0001";
    /**
     * The right-alignment code of the caret cases.
     */
    private static final char RIGHT_ALIGN_CODE = 0x12;
    /**
     * The pen x where the caret cases start and the jump of their alignment code.
     */
    private static final float CARET_LINE_PEN = 20;
    private static final int CARET_LINE_SHIFT = 100;
    /**
     * The advances of narrow, wide and Hangul glyphs; every other printable character advances {@link #CHARACTER_WIDTH}.
     */
    private static final @NotNull Map<Character, Integer> GLYPH_WIDTHS = Map.of('i', 3, 'W', 13, 'A', 9, 'V', 9, '한', 14, '글', 15);
    /**
     * The kerning of glyph pairs, added to the advance of the first glyph.
     */
    private static final @NotNull Map<String, Integer> KERNING_PAIRS = Map.of("AV", -2, "Wi", -1, "한글", -3);
    /**
     * The advance of a text's characters before an end index as the whole text draws them: codes advance nothing, and each glyph is kerned
     * with the next glyph of the text past the codes between them.
     */
    private static final @NotNull LineMeasure KERNED_MEASURE = (text, end) -> {
        int width = 0;

        for (int index = 0; index < end; index++) {
            char character = text.charAt(index);

            if (character < FIRST_PRINTABLE) {
                continue;
            }

            width += GLYPH_WIDTHS.getOrDefault(character, CHARACTER_WIDTH);

            for (int next = index + 1; next < text.length(); next++) {
                if (text.charAt(next) >= FIRST_PRINTABLE) {
                    width += KERNING_PAIRS.getOrDefault("" + character + text.charAt(next), 0);

                    break;
                }
            }
        }

        return width;
    };

    /**
     * Finds the pen colour of a line's first glyph as a font draws it: each code changes the pen through the game's code colours, and the colour
     * before a code becomes the one code {@code 1} switches back to.
     *
     * @param line the drawn line
     * @return the packed {@code 0xRRGGBBAA} colour
     */
    private static int findStartColor(@NotNull String line) {
        InterfaceCodeColors colors = new InterfaceCodeColors(InterfaceText.GAME_CODE_COLORS);
        int color = START_COLOR;
        int previous = START_COLOR;

        for (int index = 0; index < line.length() && colors.isColorCode(line.charAt(index)); index++) {
            int next = colors.getColor(line.charAt(index), START_COLOR, color, previous);

            previous = color;
            color    = next;
        }

        return color;
    }

    /**
     * Finds the caret glyph pen of an edit line on the bitmap glyph path ({@link #findCaretPen(String, boolean)}).
     *
     * @param line the edit line with {@link #CARET}
     * @return the caret glyph pen
     */
    private static float findCaretPen(@NotNull String line) {
        return findCaretPen(line, false);
    }

    /**
     * Finds the caret glyph pen of an edit line as it is drawn from {@link #CARET_LINE_PEN}, its alignment code jumping {@link #CARET_LINE_SHIFT}.
     *
     * @param line     the edit line with {@link #CARET}
     * @param trueType whether the caret glyph takes the TrueType glyph path
     * @return the caret glyph pen
     */
    private static float findCaretPen(@NotNull String line, boolean trueType) {
        String drawn = InterfaceText.removeCaretGlyph(line);
        int[] shifts = {CARET_LINE_SHIFT};

        return InterfaceText.findCaretPen(drawn, drawn.indexOf(CARET.charAt(0)), CARET_LINE_PEN, shifts, KERNED_MEASURE, trueType);
    }


    @Test
    void compute_alignment_shifts_should_be_empty_without_alignment_codes() {
        Assertions.assertArrayEquals(new int[0], InterfaceText.computeAlignmentShifts("\u0004plain", MESSAGE_ROW_PEN, MESSAGE_ROW_RIGHT, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_center_the_rest_between_pen_and_right() {
        // The message area row: pen 10, inclusive right W - 10 = 630; "\x13\x07" then 50 px of text:
        // shift = (630 - (int) (10 + 50)) >> 1 = 285, so the text spans 295 .. 345 around the row center 320.
        Assertions.assertArrayEquals(new int[]{285},
                                     InterfaceText.computeAlignmentShifts("\u0013\u000712345", MESSAGE_ROW_PEN, MESSAGE_ROW_RIGHT, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_end_the_rest_at_the_inclusive_right_for_the_right_code() {
        // "ab" stays at the pen, "\x12" moves the rest "cd" to end at 630: shift = 630 - (int) (10 + 20 + 20) = 580.
        Assertions.assertArrayEquals(new int[]{580}, InterfaceText.computeAlignmentShifts("ab\u0012cd", MESSAGE_ROW_PEN, MESSAGE_ROW_RIGHT, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_measure_a_later_code_from_the_moved_pen() {
        // First "\x13": rest 40 px, shift = (100 - 40) >> 1 = 30, pen 30; then "ab" moves the pen to 50 and "\x12" puts
        // "cd" at the right: 100 - (int) (50 + 20) = 30.
        Assertions.assertArrayEquals(new int[]{30, 30}, InterfaceText.computeAlignmentShifts("\u0013ab\u0012cd", 0, 100, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_truncate_fractional_pens() {
        // (int) 100 - (int) (0.5 + 25.25 + 20) = 55, halved by the arithmetic shift to 27.
        ToDoubleFunction<String> fractional = text -> text.equals("ab") ? 25.25 : text.isEmpty() ? 0 : 20;

        Assertions.assertArrayEquals(new int[]{27}, InterfaceText.computeAlignmentShifts("ab\u0013cd", 0.5f, 100, fractional));
    }

    @Test
    void find_wrap_pen_should_measure_the_rest_only_up_to_the_word_wrap_point() {
        // From pen 0 with right 55: "aaa" ends at 30, the spaces at 50, "bbb" would end at 80 > 55, so the pass stops
        // before it with the spaces included.
        Assertions.assertEquals(50f, InterfaceText.findWrapPen("aaa  bbb", 0, 0, WRAP_RIGHT, MEASURE));
        // Spaces that already pass the right edge end the pass with them.
        Assertions.assertEquals(60f, InterfaceText.findWrapPen("aaa   bbb", 0, 0, WRAP_RIGHT, MEASURE));
        // A line feed ends it where it is; colour codes and 0x12/0x13 advance nothing and do not start a word.
        Assertions.assertEquals(30f, InterfaceText.findWrapPen("\u0013\u0004aaa\nbbb", 0, 0, 100, MEASURE));
        // 0x0B belongs to its word.
        Assertions.assertEquals(0f, InterfaceText.findWrapPen("aa\u000Bbbbbbbbbb", 0, 0, WRAP_RIGHT, MEASURE));
        // The floored pen is compared: a word ending at 55.9 still fits right 55.
        Assertions.assertEquals(55.9f, InterfaceText.findWrapPen("ab", 0, 35.9f, WRAP_RIGHT, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_center_on_the_wrap_point_when_the_rest_overflows() {
        // "\x13" at pen 0, right 55: the rest "aaa  bbb" stops at 50 (see above): shift = (55 - 50) >> 1 = 2.
        Assertions.assertArrayEquals(new int[]{2}, InterfaceText.computeAlignmentShifts("\u0013aaa  bbb", 0, WRAP_RIGHT, MEASURE));
    }

    @Test
    void compute_alignment_shifts_should_center_a_line_padded_with_carriage_returns() {
        // Carriage returns advance nothing: "\x13\x05ab cd" and its padding center like "ab cd" alone, (630 - (int) (10 + 50)) >> 1 = 285.
        String line = "\u0013\u0005ab cd" + "\r".repeat(PADDING_LENGTH);

        Assertions.assertArrayEquals(new int[]{285}, InterfaceText.computeAlignmentShifts(line, MESSAGE_ROW_PEN, MESSAGE_ROW_RIGHT, MEASURE));
    }

    @Test
    void wrap_breaks_should_keep_a_padded_line_in_one_piece() {
        // No length limit breaks a piece: the padding stays with its line and the next piece starts after the line feed.
        String line = "\u0013\u0005ab cd" + "\r".repeat(PADDING_LENGTH) + "\n";
        String text = line + "\u0013ef";

        Assertions.assertArrayEquals(new int[]{line.length(), text.length()},
                                     InterfaceText.wrapBreaks(text, MESSAGE_ROW_RIGHT - MESSAGE_ROW_PEN, MEASURE));
    }

    @Test
    void wrap_breaks_should_end_a_piece_after_the_codes_before_the_word_that_passes_the_right_edge() {
        // Right 55: "aaa " fits and "bbb" would end at 70, so the piece ends at the word with the alignment and colour codes before it.
        Assertions.assertArrayEquals(new int[]{6, 9}, InterfaceText.wrapBreaks("aaa \u0013\u0005bbb", WRAP_RIGHT, MEASURE));
    }

    @Test
    void truncate_lines_should_stop_at_an_unknown_control_byte_and_fill_with_empty_lines() {
        List<String> lines = List.of("ab\u000Bcd", "ef");

        Assertions.assertEquals(List.of("ab", "", ""), InterfaceText.truncateLines("ab\u000Bcd\nef", lines, 2));
        Assertions.assertEquals(List.of("ab"), InterfaceText.truncateLines("ab\u0014cd\nef", List.of("ab\u0014cd", "ef"), 0));

        // Colour, alignment, tab, carriage return and 0x1A codes do not end drawing.
        List<String> kept = List.of("\u0004a\u0012b\tc\rd\u001Ae");

        Assertions.assertEquals(kept, InterfaceText.truncateLines(kept.getFirst(), kept, 3));
    }

    @Test
    void truncate_lines_should_end_the_layout_after_the_form_feed_line() {
        Assertions.assertEquals(List.of("ab"), InterfaceText.truncateLines("ab\fcd", List.of("ab", "cd"), 3));
        Assertions.assertEquals(List.of("ab", "cd"), InterfaceText.truncateLines("ab\ncd", List.of("ab", "cd"), 3));
    }

    @Test
    void find_line_end_should_end_between_words_and_keep_the_start_on_a_long_first_word() {
        // Right 55: "aaa bbb" would end at 70, so the piece ends at the word start 4 (the space stays on it).
        Assertions.assertEquals(4, InterfaceText.findLineEnd("aaa bbb", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.WORD, MEASURE));
        // A line feed ends the piece after itself.
        Assertions.assertEquals(3, InterfaceText.findLineEnd("ab\ncd", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.WORD, MEASURE));
        // The first word does not fit, so the starting offset is retained.
        Assertions.assertEquals(0, InterfaceText.findLineEnd("abcdefgh ij", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.WORD, MEASURE));
        // Leading spaces are taken before a first word that does not fit.
        Assertions.assertEquals(2, InterfaceText.findLineEnd("  abcdefgh", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.WORD, MEASURE));
    }

    @Test
    void find_line_end_should_stop_before_the_character_that_passes_the_right_edge_in_character_mode() {
        // Right 55: the sixth character ends at 60 > 55; spaces advance untested, so the second space (to 60) stays.
        Assertions.assertEquals(5, InterfaceText.findLineEnd("abcdefgh", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
        Assertions.assertEquals(6, InterfaceText.findLineEnd("ab cd efgh", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
        // No floor: "b" ending at 55.5 does not fit right 55.
        Assertions.assertEquals(1, InterfaceText.findLineEnd("ab", 0, 35.5f, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
        Assertions.assertEquals(3, InterfaceText.findLineEnd("ab\ncd", 0, 0, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
    }

    @Test
    void find_piece_end_should_end_a_piece_as_the_wrap_does_from_any_start() {
        // Width 55: "abcdef" ends at 60 > 55 from index 0; from index 2 "cdefgh" does.
        Assertions.assertEquals(5, InterfaceText.findPieceEnd("abcdefgh", 0, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
        Assertions.assertEquals(7, InterfaceText.findPieceEnd("abcdefgh", 2, WRAP_RIGHT, InterfaceText.WrapMode.CHARACTER, MEASURE));
        // A first word that does not fit is cut by characters; a character wider than the width still makes a piece.
        Assertions.assertEquals(5, InterfaceText.findPieceEnd("abcdefgh ij", 0, WRAP_RIGHT, InterfaceText.WrapMode.WORD, MEASURE));
        Assertions.assertEquals(1, InterfaceText.findPieceEnd("abc", 0, 5, InterfaceText.WrapMode.CHARACTER, MEASURE));
        // No width breaks only at line feeds.
        Assertions.assertEquals(3, InterfaceText.findPieceEnd("ab\ncd", 0, 0, InterfaceText.WrapMode.CHARACTER, MEASURE));
    }

    @Test
    void remove_caret_glyph_should_drop_only_the_edit_caret_glyph() {
        // The caret string 04 A6 01 keeps its colour codes but loses the glyph for measuring and wrapping.
        Assertions.assertEquals("ab\u0004\u0001cd", InterfaceText.removeCaretGlyph("ab\u0004¦\u0001cd"));
        // A U+00A6 not preceded by code 0x04 is an ordinary glyph.
        Assertions.assertEquals("a¦b", InterfaceText.removeCaretGlyph("a¦b"));
    }

    @Test
    void find_caret_pen_should_be_the_pen_the_glyph_after_the_caret_is_drawn_at() {
        // The glyph before the caret keeps its kerning with the glyph after it: V at 20 + 9 - 2, i at 20 + 13 - 1 and 20 + 3 + 13 - 1.
        Assertions.assertEquals(27, findCaretPen("A" + CARET + "V"));
        Assertions.assertEquals(32, findCaretPen("W" + CARET + "i"));
        Assertions.assertEquals(35, findCaretPen("iW" + CARET + "i"));
        // Hangul glyphs: 글 at 20 + 14 - 3.
        Assertions.assertEquals(31, findCaretPen("한" + CARET + "글"));
        // At the end the caret follows the whole text; at the start it stays at the pen.
        Assertions.assertEquals(40, findCaretPen("ab" + CARET));
        Assertions.assertEquals(20, findCaretPen(CARET + "한"));
        // Colour codes advance nothing.
        Assertions.assertEquals(27, findCaretPen("\u0003A\u0006" + CARET + "V"));
        // After an alignment code: 20 + 10 for "x", the jump 100, then 9 - 2 for the kerned A.
        Assertions.assertEquals(137, findCaretPen("x" + RIGHT_ALIGN_CODE + "A" + CARET + "V"));
    }

    @Test
    void find_caret_pen_should_shift_the_true_type_caret_glyph_left_of_its_pen() {
        // The TrueType caret glyph stands 3.25 left of the pen of the glyph after it: 27 - 3.25, 31 - 3.25, 40 - 3.25 and 20 - 3.25.
        Assertions.assertEquals(23.75f, findCaretPen("A" + CARET + "V", true));
        Assertions.assertEquals(27.75f, findCaretPen("한" + CARET + "글", true));
        Assertions.assertEquals(36.75f, findCaretPen("ab" + CARET, true));
        Assertions.assertEquals(16.75f, findCaretPen(CARET + "한", true));
        // After an alignment code the shift adds to the jump: 137 - 3.25.
        Assertions.assertEquals(133.75f, findCaretPen("x" + RIGHT_ALIGN_CODE + "A" + CARET + "V", true));
    }

    @Test
    void find_caret_pen_should_truncate_only_the_bitmap_caret_glyph_pen_to_a_whole_pixel() {
        String drawn = InterfaceText.removeCaretGlyph("A" + CARET + "V");
        int caret = drawn.indexOf(CARET.charAt(0));

        // A fractional line pen 20.5 puts the glyph after the caret at 27.5: the bitmap caret glyph at 27, the TrueType one at 27.5 - 3.25.
        Assertions.assertEquals(27, InterfaceText.findCaretPen(drawn, caret, 20.5f, new int[0], KERNED_MEASURE, false));
        Assertions.assertEquals(24.25f, InterfaceText.findCaretPen(drawn, caret, 20.5f, new int[0], KERNED_MEASURE, true));
    }

    @Test
    void carry_color_codes_should_start_each_line_with_the_codes_of_the_lines_before() {
        List<String> lines = List.of("a\u0003b", "c\u0006d\u0001", "", "e");

        Assertions.assertEquals(List.of("a\u0003b", "\u0003c\u0006d\u0001", "\u0003\u0006\u0001", "\u0003\u0006\u0001e"),
                                InterfaceText.carryColorCodes(lines));
        Assertions.assertEquals(List.of("a", "b"), InterfaceText.carryColorCodes(List.of("a", "b")));
    }

    @Test
    void carried_color_codes_should_give_each_line_the_pen_color_of_the_end_of_the_line_before() {
        // Line 1 ends in code 3; line 2 starts in it, switches to 6 and back to 3 with code 1; line 3 starts in 3 again.
        List<String> drawnLines = InterfaceText.carryColorCodes(List.of("a\u0003b", "c\u0006d\u0001", "e"));

        Assertions.assertEquals(START_COLOR, findStartColor(drawnLines.get(0)));
        Assertions.assertEquals(InterfaceFont.getCodeColor(3), findStartColor(drawnLines.get(1)));
        Assertions.assertEquals(InterfaceFont.getCodeColor(3), findStartColor(drawnLines.get(2)));
    }

    @Test
    void is_hotkey_string_should_find_the_marked_hotkey_letter_in_any_label() {
        Assertions.assertTrue(InterfaceText.isHotkeyString("l\u0004L\u0001ow"));
        Assertions.assertTrue(InterfaceText.isHotkeyString("pS\u0004p\u0001eed"));
        // A translated label marks the hotkey after its text.
        Assertions.assertTrue(InterfaceText.isHotkeyString("l낮음 (\u0004L\u0001)"));
        // A highlighted word that is not the first character, plain text and an empty string carry no hotkey.
        Assertions.assertFalse(InterfaceText.isHotkeyString("WARNING: a \u0004permanent\u0002 operation"));
        Assertions.assertFalse(InterfaceText.isHotkeyString("Latency"));
        Assertions.assertFalse(InterfaceText.isHotkeyString("l\u0004"));
        Assertions.assertFalse(InterfaceText.isHotkeyString(""));
    }
}
