package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.fogofwarlabs.sc4j.scr.render.ui.LineMeasure;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A dialog painter for control tests: it records the drawn texts, colour codes, colours and filled rectangles, gives every sheet frame the same
 * fixed size and measures text with a fixed character advance or a supplied line measure.
 */
final class RecordingDialogPainter implements DialogPainter {
    /**
     * The height of every sheet frame, the height of a list or combo box bar.
     */
    static final float BAR_HEIGHT = 16;

    /**
     * The line height of every font slot.
     */
    static final float LINE_HEIGHT = 15;
    /**
     * The screen pixels per interface unit.
     */
    static final float SCALE = 2;

    private static final float FRAME_WIDTH = 8;
    private static final int CHARACTER_ADVANCE = 6;
    private static final int FONT_SLOT = 0;

    /**
     * The first printable character.
     */
    private static final char FIRST_PRINTABLE = 0x20;
    /**
     * The last character of the narrow glyph path; a line with a later character takes the wide path.
     */
    private static final char LAST_NARROW_CHARACTER = 0xFF;
    /**
     * The advance of a glyph without its own advance and the advances of glyphs that have one, on the narrow path.
     */
    private static final float GLYPH_ADVANCE = 10;
    private static final @NotNull Map<Character, Float> GLYPH_ADVANCES = Map.of('A', 9f, 'V', 9f);
    /**
     * The kerning of glyph pairs, added to the advance of the first glyph.
     */
    private static final @NotNull Map<String, Float> KERNING_PAIRS = Map.of("AV", -1.5f);
    /**
     * The advance every glyph gains on the wide path.
     */
    private static final float WIDE_PATH_GAIN = 2;
    /**
     * Measures a line as a font draws it: codes advance nothing, each glyph is kerned with the next glyph of the line past the codes, and a line
     * holding a character after {@link #LAST_NARROW_CHARACTER} advances every glyph {@link #WIDE_PATH_GAIN} more.
     */
    static final @NotNull LineMeasure KERNED_MEASURE = (line, end) -> {
        float gain = line.chars().anyMatch(character -> character > LAST_NARROW_CHARACTER) ? WIDE_PATH_GAIN : 0;
        float width = 0;

        for (int index = 0; index < end; index++) {
            char character = line.charAt(index);

            if (character < FIRST_PRINTABLE) {
                continue;
            }

            width += GLYPH_ADVANCES.getOrDefault(character, GLYPH_ADVANCE) + gain;

            for (int next = index + 1; next < line.length(); next++) {
                if (line.charAt(next) >= FIRST_PRINTABLE) {
                    width += KERNING_PAIRS.getOrDefault("" + character + line.charAt(next), 0f);

                    break;
                }
            }
        }

        return width;
    };

    private final @NotNull LineMeasure measure;

    private final @NotNull List<String> texts;
    private final @NotNull List<Float> widths;
    private final @NotNull List<String> codeTexts;
    private final @NotNull List<Integer> codes;
    private final @NotNull List<Integer> colors;
    private final @NotNull List<float[]> fills;

    /**
     * Creates a {@link RecordingDialogPainter} instance that has recorded nothing and measures {@value #CHARACTER_ADVANCE} interface units per
     * character.
     */
    RecordingDialogPainter() {
        this((line, end) -> end * CHARACTER_ADVANCE);
    }

    /**
     * Creates a {@link RecordingDialogPainter} instance that has recorded nothing and measures with a line measure.
     *
     * @param measure the advance of a line's characters before an index as the line is drawn
     */
    RecordingDialogPainter(@NotNull LineMeasure measure) {
        this.measure = measure;

        this.texts     = new ArrayList<>();
        this.widths    = new ArrayList<>();
        this.codeTexts = new ArrayList<>();
        this.codes     = new ArrayList<>();
        this.colors    = new ArrayList<>();
        this.fills     = new ArrayList<>();
    }

    /**
     * @return the texts of both text draws, in drawing order
     */
    @NotNull List<String> getTexts() {
        return this.texts;
    }

    /**
     * @return the rectangle widths of both text draws, in drawing order
     */
    @NotNull List<Float> getWidths() {
        return this.widths;
    }

    /**
     * @return the texts drawn in a colour code, in drawing order
     */
    @NotNull List<String> getCodeTexts() {
        return this.codeTexts;
    }

    /**
     * @return the colour codes of the code text draws, in drawing order
     */
    @NotNull List<Integer> getCodes() {
        return this.codes;
    }

    /**
     * @return the colours of the colour text draws, in drawing order
     */
    @NotNull List<Integer> getColors() {
        return this.colors;
    }

    /**
     * @return the filled rectangles as {@code {left, top, width, height}}, in drawing order
     */
    @NotNull List<float[]> getFills() {
        return this.fills;
    }

    /**
     * The recording painter gives every sheet and index the same fixed-size frame.
     *
     * @param sheet the sheet path, for example {@code glue/palnl/dlg.dds.grp}
     * @param frame the frame index
     * @return the frame
     */
    @Override
    public @NotNull Frame getSheetFrame(@NotNull String sheet, int frame) {
        return new Frame() {
            /**
             * @return the width in interface units
             */
            @Override
            public float getWidth() {
                return FRAME_WIDTH;
            }

            /**
             * @return the height in interface units
             */
            @Override
            public float getHeight() {
                return BAR_HEIGHT;
            }
        };
    }

    /**
     * @return the screen pixels per interface unit
     */
    @Override
    public float getScale() {
        return SCALE;
    }

    /**
     * @param slot the font slot
     * @return the line height of the slot's font
     */
    @Override
    public float getLineHeight(int slot) {
        return LINE_HEIGHT;
    }

    /**
     * Measures the first characters of a line as the line is drawn: the whole line selects the glyph path and face, and the last measured
     * glyph is kerned with the glyph after it in the line. Text ranges, pointer indexes and edit scrolling measure through it.
     * <p>
     * The recording painter measures with its fixed character advance or its line measure.
     *
     * @param slot the font slot
     * @param line one line
     * @param end  the UTF-16 index after the measured characters
     * @return the advance of the characters in interface units
     */
    @Override
    public float measure(int slot, @NotNull String line, int end) {
        return this.measure.measure(line, end);
    }

    /**
     * Selects the font slot of a control.
     * <p>
     * The recording painter selects one fixed slot for every control.
     *
     * @param control a control
     * @return its font slot by its {@code RC_*TEXT} flags
     */
    @Override
    public int getControlFontSlot(@NotNull ControlDefinition control) {
        return FONT_SLOT;
    }

    /**
     * Draws a frame at its size, at the position plus the frame's offset of the sheet's classic {@code .grp} header, as the dialog frame draw does in
     * every asset set.
     * <p>
     * The recording painter draws nothing.
     *
     * @param frame     a frame of {@link #getSheetFrame}
     * @param positionX the interface left
     * @param positionY the interface top
     */
    @Override
    public void drawFrame(@NotNull Frame frame, float positionX, float positionY) {
    }

    /**
     * Draws a frame into a rectangle, moved by the frame's classic offset as {@link #drawFrame(Frame, float, float)}.
     * <p>
     * The recording painter draws nothing.
     *
     * @param frame     a frame of {@link #getSheetFrame}
     * @param positionX the interface left
     * @param positionY the interface top
     * @param width     the interface width
     * @param height    the interface height
     */
    @Override
    public void drawFrame(@NotNull Frame frame, float positionX, float positionY, float width, float height) {
    }

    /**
     * Draws a frame at its size exactly at a position, without the classic frame offset: the plain image draw that the list item painters use for
     * their icons.
     * <p>
     * The recording painter draws nothing.
     *
     * @param frame     a frame of {@link #getSheetFrame}
     * @param positionX the interface left
     * @param positionY the interface top
     */
    @Override
    public void drawImageFrame(@NotNull Frame frame, float positionX, float positionY) {
    }

    /**
     * Draws a frame at its classic offset, clipped to the half-open horizontal range from {@code clipLeft} to {@code clipRight}.
     * <p>
     * The recording painter draws nothing.
     *
     * @param frame     a frame of {@link #getSheetFrame}
     * @param positionX the interface left, before the offset
     * @param positionY the interface top, before the offset
     * @param clipLeft  the first visible column
     * @param clipRight the column after the last visible one
     */
    @Override
    public void drawFrameColumns(@NotNull Frame frame, float positionX, float positionY, float clipLeft, float clipRight) {
    }

    /**
     * Draws text through the shared layout in a colour code of the current palette.
     * <p>
     * The recording painter records the text and the colour code instead.
     *
     * @param slot   the font slot
     * @param text   the text
     * @param left   the rectangle left
     * @param top    the rectangle top
     * @param width  the rectangle width
     * @param height the rectangle height
     * @param format the {@link InterfaceText} format
     * @param code   the colour code, for example {@link #CODE_BUTTON}
     */
    @Override
    public void drawCodeText(int slot, @NotNull String text, float left, float top, float width, float height, int format, int code) {
        this.texts.add(text);
        this.widths.add(width);
        this.codeTexts.add(text);
        this.codes.add(code);
    }

    /**
     * Draws text in a colour of its own rather than a colour code (the web panels' named colours, such as the lobby's colour picker). Painters
     * without free colours draw it in the button code.
     * <p>
     * The recording painter records the text and the colour instead.
     *
     * @param slot   the font slot
     * @param text   the text
     * @param left   the rectangle left
     * @param top    the rectangle top
     * @param width  the rectangle width
     * @param height the rectangle height
     * @param format the {@link InterfaceText} format
     * @param color  the packed {@code 0xRRGGBBAA} colour
     */
    @Override
    public void drawColorText(int slot, @NotNull String text, float left, float top, float width, float height, int format, int color) {
        this.texts.add(text);
        this.widths.add(width);
        this.colors.add(color);
    }

    /**
     * Fills an interface rectangle with a colour.
     * <p>
     * The recording painter records the rectangle.
     *
     * @param positionX the interface left
     * @param positionY the interface top
     * @param width     the interface width
     * @param height    the interface height
     * @param color     the packed {@code 0xRRGGBBAA} colour
     */
    @Override
    public void fillRectangle(float positionX, float positionY, float width, float height, int color) {
        this.fills.add(new float[]{positionX, positionY, width, height});
    }
}
