package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.display.LetterboxFit;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the digit nudge set and the pen top of an icon number for full screen, a maximized window with bars beside the interface, windows
 * without bars and HD2, with the render scale of each output.
 */
final class IconTextUtilsTest {
    /**
     * A full screen of the widest interface aspect, a maximized window on it whose interface has bars on its left and right, a window of the
     * widest aspect as high as the maximized one, and a smaller output of that aspect.
     */
    private static final int SCREEN_WIDTH = 1920;
    private static final int SCREEN_HEIGHT = 1080;
    private static final int MAXIMIZED_HEIGHT = 1009;
    private static final int MATCHING_WIDTH = 1794;
    private static final int SMALL_WIDTH = 1280;
    private static final int SMALL_HEIGHT = 720;

    /**
     * The inclusive bottom edge of a stat icon control.
     */
    private static final int ICON_BOTTOM = 440;

    /**
     * Icon numbers and their digit nudges in the larger and the smaller set.
     */
    private static final @NotNull String @NotNull [] LEVELS = {"0 ", "1 ", "2 ", "3 ", "4 ", "5 ", "12 "};
    private static final int @NotNull [] LARGER_NUDGES = {3, 2, 2, 3, 2, 3, 2};
    private static final int @NotNull [] SMALLER_NUDGES = {0, 0, 0, 1, 1, 1, 0};

    /**
     * The icon number whose metrics follow: the lowest glyph quad bottom and the smallest glyph quad top of {@code "0 "} in the HD small font at
     * render scales {@code 2} and {@code 4}, and the distance field padding of a glyph quad around its ink in device pixels.
     */
    private static final @NotNull String LEVEL = "0 ";
    private static final int REDUCED_RENDER_SCALE = 2;
    private static final int FULL_RENDER_SCALE = 4;
    private static final float REDUCED_QUAD_BOTTOM = 15.3208333f;
    private static final float REDUCED_MINIMUM_TOP = -4.6791667f;
    private static final float FULL_QUAD_BOTTOM = 11.8208333f;
    private static final float FULL_MINIMUM_TOP = -1.1791667f;
    private static final float FIELD_PADDING = 13;
    /**
     * The pen top of {@link #LEVEL} below the icon's inclusive bottom edge with the smaller set at the full render scale.
     */
    private static final int FULL_TOP_OFFSET = -11;

    private static int calculateRenderScale(int width, int height, AssetResolver.@NotNull AssetSet set) {
        return TrueTypeText.calculateRenderScale(width, height, set.getScale());
    }

    private static @NotNull LetterboxFit placeInterface(int width, int height) {
        int interfaceWidth = InterfaceTransform.getInterfaceWidth(true, width, height);

        return LetterboxFit.of(width, height, interfaceWidth, InterfaceTransform.INTERFACE_HEIGHT, LetterboxFit.CENTER, LetterboxFit.END);
    }

    private static float getQuadBottom(int renderScale) {
        return renderScale == REDUCED_RENDER_SCALE ? REDUCED_QUAD_BOTTOM : FULL_QUAD_BOTTOM;
    }

    private static float getMinimumTop(int renderScale) {
        return renderScale == REDUCED_RENDER_SCALE ? REDUCED_MINIMUM_TOP : FULL_MINIMUM_TOP;
    }

    private static float calculateTop(boolean windowedOrHd2, int renderScale) {
        int nudge = IconTextUtils.getDigitNudge(LEVEL, windowedOrHd2, renderScale);

        return IconTextUtils.calculateTop(ICON_BOTTOM, nudge, (int) getQuadBottom(renderScale), true, getMinimumTop(renderScale));
    }

    private static float calculateInkTop(boolean windowedOrHd2, int renderScale) {
        return calculateTop(windowedOrHd2, renderScale) + getMinimumTop(renderScale) + FIELD_PADDING / renderScale;
    }

    private static float calculateInkBottom(boolean windowedOrHd2, int renderScale) {
        return calculateTop(windowedOrHd2, renderScale) + getQuadBottom(renderScale) - FIELD_PADDING / renderScale;
    }

    @Test
    void get_digit_nudge_should_take_the_smaller_set_in_a_maximized_window_with_bars_like_full_screen() {
        int fullScreen = calculateRenderScale(SCREEN_WIDTH, SCREEN_HEIGHT, AssetResolver.AssetSet.HD);
        int maximized = calculateRenderScale(SCREEN_WIDTH, MAXIMIZED_HEIGHT, AssetResolver.AssetSet.HD);
        int matching = calculateRenderScale(MATCHING_WIDTH, MAXIMIZED_HEIGHT, AssetResolver.AssetSet.HD);

        Assertions.assertTrue(placeInterface(SCREEN_WIDTH, MAXIMIZED_HEIGHT).getLeft() >= 1);
        Assertions.assertTrue(placeInterface(MATCHING_WIDTH, MAXIMIZED_HEIGHT).getLeft() < 1);
        Assertions.assertEquals(FULL_RENDER_SCALE, fullScreen);
        Assertions.assertEquals(FULL_RENDER_SCALE, maximized);
        Assertions.assertEquals(FULL_RENDER_SCALE, matching);

        for (int index = 0; index < LEVELS.length; index++) {
            String level = LEVELS[index];

            Assertions.assertEquals(SMALLER_NUDGES[index], IconTextUtils.getDigitNudge(level, false, fullScreen), level);
            Assertions.assertEquals(SMALLER_NUDGES[index], IconTextUtils.getDigitNudge(level, true, maximized), level);
            Assertions.assertEquals(SMALLER_NUDGES[index], IconTextUtils.getDigitNudge(level, true, matching), level);
        }
    }

    @Test
    void get_digit_nudge_should_take_the_larger_set_in_a_window_or_hd2_below_the_full_render_scale() {
        int window = calculateRenderScale(SMALL_WIDTH, SMALL_HEIGHT, AssetResolver.AssetSet.HD);
        int hd2 = calculateRenderScale(SCREEN_WIDTH, SCREEN_HEIGHT, AssetResolver.AssetSet.HD2);

        Assertions.assertEquals(REDUCED_RENDER_SCALE, window);
        Assertions.assertEquals(REDUCED_RENDER_SCALE, hd2);

        for (int index = 0; index < LEVELS.length; index++) {
            Assertions.assertEquals(LARGER_NUDGES[index], IconTextUtils.getDigitNudge(LEVELS[index], true, window), LEVELS[index]);
            Assertions.assertEquals(LARGER_NUDGES[index], IconTextUtils.getDigitNudge(LEVELS[index], true, hd2), LEVELS[index]);
        }
    }

    @Test
    void get_digit_nudge_should_take_the_smaller_set_in_full_screen_below_the_full_render_scale() {
        int fullScreen = calculateRenderScale(SMALL_WIDTH, SMALL_HEIGHT, AssetResolver.AssetSet.HD);

        Assertions.assertEquals(REDUCED_RENDER_SCALE, fullScreen);

        for (int index = 0; index < LEVELS.length; index++) {
            Assertions.assertEquals(SMALLER_NUDGES[index], IconTextUtils.getDigitNudge(LEVELS[index], false, fullScreen), LEVELS[index]);
        }
    }

    @Test
    void calculate_top_should_place_the_number_in_a_maximized_window_with_bars_where_full_screen_places_it() {
        int fullScreen = calculateRenderScale(SCREEN_WIDTH, SCREEN_HEIGHT, AssetResolver.AssetSet.HD);
        int maximized = calculateRenderScale(SCREEN_WIDTH, MAXIMIZED_HEIGHT, AssetResolver.AssetSet.HD);

        Assertions.assertEquals(ICON_BOTTOM + FULL_TOP_OFFSET, calculateTop(false, fullScreen));
        Assertions.assertEquals(ICON_BOTTOM + FULL_TOP_OFFSET, calculateTop(true, maximized));
    }

    @Test
    void calculate_top_should_keep_the_ink_on_the_icon_within_a_pixel_in_a_small_window_and_in_full_screen() {
        int window = calculateRenderScale(SMALL_WIDTH, SMALL_HEIGHT, AssetResolver.AssetSet.HD);
        int fullScreen = calculateRenderScale(SCREEN_WIDTH, SCREEN_HEIGHT, AssetResolver.AssetSet.HD);

        Assertions.assertEquals(calculateInkTop(false, fullScreen), calculateInkTop(true, window), 1);
        Assertions.assertEquals(calculateInkBottom(false, fullScreen), calculateInkBottom(true, window), 1);
        Assertions.assertTrue(calculateInkBottom(false, fullScreen) <= ICON_BOTTOM);
        Assertions.assertTrue(calculateInkBottom(true, window) <= ICON_BOTTOM);
    }
}
