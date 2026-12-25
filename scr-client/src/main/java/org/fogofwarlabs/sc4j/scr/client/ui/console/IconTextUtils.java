package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFont;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;

/**
 * Places the number of an icon button, a stat icon's level or count or a queue slot's number: right-aligned on the control's inclusive right
 * edge and bottom-aligned on its inclusive bottom edge. In HD the number moves down by a digit nudge from one of two sets: the larger set in
 * windowed mode or HD2 while the TrueType glyphs are below the full render scale, the smaller set otherwise.
 */
final class IconTextUtils {
    /**
     * The larger digit nudge of {@code "0 "}, {@code "3 "} and {@code "5 "}.
     */
    private static final int WIDE_DIGIT_NUDGE = 3;
    /**
     * The larger digit nudge of every other number.
     */
    private static final int DEFAULT_DIGIT_NUDGE = 2;
    /**
     * The smaller digit nudge of {@code "3 "}, {@code "4 "} and {@code "5 "}.
     */
    private static final int RAISED_DIGIT_NUDGE = 1;
    /**
     * The smaller digit nudge of every other number.
     */
    private static final int FLAT_DIGIT_NUDGE = 0;

    private static final float HALF = 0.5f;

    /**
     * Returns the HD digit nudge of an icon number by an exact match of its two-character text. The larger set applies in windowed mode or HD2
     * when the glyphs are measured below the full render scale ({@link TrueTypeText#MAXIMUM_RENDER_SCALE}); glyphs at the full render scale take
     * the smaller set.
     *
     * @param value         the icon number's text
     * @param windowedOrHd2 whether the window is not full screen or the shown asset set is HD2
     * @param renderScale   the render scale of the text's glyphs ({@link InterfaceFont#getRenderScale})
     * @return the digit nudge in interface pixels
     */
    static int getDigitNudge(@NotNull String value, boolean windowedOrHd2, int renderScale) {
        boolean larger = windowedOrHd2 && renderScale < TrueTypeText.MAXIMUM_RENDER_SCALE;

        return switch (value) {
            case "3 ", "5 " -> larger ? WIDE_DIGIT_NUDGE : RAISED_DIGIT_NUDGE;
            case "0 " -> larger ? WIDE_DIGIT_NUDGE : FLAT_DIGIT_NUDGE;
            case "4 " -> larger ? DEFAULT_DIGIT_NUDGE : RAISED_DIGIT_NUDGE;
            default -> larger ? DEFAULT_DIGIT_NUDGE : FLAT_DIGIT_NUDGE;
        };
    }

    /**
     * Calculates the pen top of an icon number: {@code B + r - 1 - h} from the control's inclusive bottom {@code B}, the digit nudge {@code r} and
     * the measured text height {@code h}. TrueType text then moves up by half its smallest glyph quad top, rounded to a whole interface pixel.
     *
     * @param bottom         the control's inclusive bottom edge
     * @param nudge          the digit nudge ({@link #getDigitNudge}), {@code 0} outside HD
     * @param measuredHeight the measured height of the text ({@link InterfaceFont#getMeasuredHeight})
     * @param trueType       whether the text takes the TrueType path ({@link InterfaceFont#isTrueType})
     * @param minimumTop     the smallest glyph quad top of the text ({@link InterfaceFont#getMinimumTop})
     * @return the pen top in interface pixels
     */
    static float calculateTop(int bottom, int nudge, int measuredHeight, boolean trueType, float minimumTop) {
        float top = bottom + nudge - 1 - measuredHeight;

        return trueType ? Math.round(top - minimumTop * HALF) : top;
    }

    private IconTextUtils() {
    }
}
