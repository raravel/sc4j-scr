package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.fogofwarlabs.sc4j.scr.game.presentation.PaletteAnimation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Verifies that the colour cycle layer advances and shows the display palette at most once per palette period of host ticks while the window is
 * not minimized, the ColorCycle option is on and the game is not paused.
 */
final class ScrColorCycleLayerTest {
    /**
     * The cycle of the test palette.
     */
    private static final int ROTATING_CYCLE = 0;
    /**
     * The activation flag of an enabled cycle.
     */
    private static final int CYCLE_ENABLED = 1;
    /**
     * The palette steps between two rotations of the test cycle: every step rotates the colours.
     */
    private static final int ROTATION_PERIOD = 1;
    /**
     * The first colour of the rotated range.
     */
    private static final int FIRST_ROTATED_COLOR = 1;
    /**
     * The last colour of the rotated range.
     */
    private static final int LAST_ROTATED_COLOR = 6;
    /**
     * The palette steps of a test that follows the shown colours.
     */
    private static final int STEP_COUNT = 3;

    /**
     * The host tick of the first update of a test.
     */
    private static final int FIRST_HOST_TICK = 100;
    /**
     * The frame time an update passes, which the cycle does not read.
     */
    private static final long FRAME_MILLISECONDS = 16L;
    /**
     * The interface ticks an update passes, which the cycle does not read.
     */
    private static final int INTERFACE_TICKS = 1;

    /**
     * A client whose host clock, palette, option, window and pause a test sets, and which records the colours the layer shows.
     */
    private static final class TestContext implements ScrColorCycleLayer.Context {
        private final @NotNull PaletteAnimation palette;

        private final @NotNull List<int @NotNull []> shownColors;

        private int hostTicks;
        private boolean paletteCycling;
        private boolean colorCycling;
        private boolean minimized;
        private boolean gamePaused;

        private TestContext(@NotNull PaletteAnimation palette) {
            this.palette = palette;

            this.shownColors = new ArrayList<>();

            this.hostTicks      = 0;
            this.paletteCycling = true;
            this.colorCycling   = true;
            this.minimized      = false;
            this.gamePaused     = false;
        }

        @Override
        public @Nullable PaletteAnimation findCyclingPalette() {
            return this.paletteCycling ? this.palette : null;
        }

        @Override
        public boolean isColorCycling() {
            return this.colorCycling;
        }

        @Override
        public boolean isMinimized() {
            return this.minimized;
        }

        @Override
        public boolean isGamePaused() {
            return this.gamePaused;
        }

        @Override
        public void showPaletteColors() {
            this.shownColors.add(copyColors(this.palette));
        }
    }

    private static @NotNull PaletteAnimation createRotatingPalette() {
        int[] colors = new int[PaletteAnimation.COLOR_COUNT];

        for (int index = 0; index < colors.length; index++) {
            colors[index] = index;
        }

        PaletteAnimation palette = new PaletteAnimation(colors, 0);

        palette.setCycle(ROTATING_CYCLE, CYCLE_ENABLED, ROTATION_PERIOD, ROTATION_PERIOD, FIRST_ROTATED_COLOR, LAST_ROTATED_COLOR, 0, 0, null);

        return palette;
    }

    private static @NotNull ScrColorCycleLayer createLayer(@NotNull TestContext context) {
        return new ScrColorCycleLayer(() -> context.hostTicks, context);
    }

    private static int @NotNull [] copyColors(@NotNull PaletteAnimation palette) {
        int[] colors = new int[PaletteAnimation.COLOR_COUNT];

        for (int index = 0; index < colors.length; index++) {
            colors[index] = palette.getColor(index);
        }

        return colors;
    }

    private static void updateAt(@NotNull ScrColorCycleLayer layer, @NotNull TestContext context, int hostTicks) {
        context.hostTicks = hostTicks;
        layer.update(FRAME_MILLISECONDS, INTERFACE_TICKS);
    }

    @Test
    void update_should_advance_the_palette_at_most_once_per_palette_period() {
        TestContext context = new TestContext(createRotatingPalette());
        ScrColorCycleLayer layer = createLayer(context);

        updateAt(layer, context, FIRST_HOST_TICK);
        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD - 1);

        Assertions.assertEquals(1, context.shownColors.size(), "The second update comes before the period passed.");

        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD);
        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD * 2 - 1);

        Assertions.assertEquals(2, context.shownColors.size(), "The period counts from the last step.");

        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD * 4);

        Assertions.assertEquals(3, context.shownColors.size(), "A late update takes one step, not the steps it missed.");
    }

    @Test
    void update_should_show_the_cycled_colors_of_each_step() {
        TestContext context = new TestContext(createRotatingPalette());
        ScrColorCycleLayer layer = createLayer(context);
        PaletteAnimation expected = createRotatingPalette();

        for (int step = 0; step < STEP_COUNT; step++) {
            updateAt(layer, context, FIRST_HOST_TICK + step * ScrColorCycleLayer.PALETTE_PERIOD);
            expected.update();

            Assertions.assertEquals(step + 1, context.shownColors.size());
            Assertions.assertArrayEquals(copyColors(expected), context.shownColors.getLast(), "step " + step);
        }
    }

    @Test
    void update_should_hold_the_palette_while_minimized_paused_or_color_cycling_off() {
        TestContext context = new TestContext(createRotatingPalette());
        ScrColorCycleLayer layer = createLayer(context);

        context.minimized = true;
        updateAt(layer, context, FIRST_HOST_TICK);

        context.minimized    = false;
        context.colorCycling = false;
        updateAt(layer, context, FIRST_HOST_TICK);

        context.colorCycling = true;
        context.gamePaused   = true;
        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertTrue(context.shownColors.isEmpty());

        context.gamePaused = false;
        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertEquals(1, context.shownColors.size(), "A held update leaves the timer alone.");
    }

    @Test
    void update_should_advance_nothing_without_a_cycling_palette() {
        TestContext context = new TestContext(createRotatingPalette());
        ScrColorCycleLayer layer = createLayer(context);

        context.paletteCycling = false;
        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertTrue(context.shownColors.isEmpty());
    }

    @Test
    void update_should_count_the_period_across_the_host_clock_wraparound() {
        TestContext context = new TestContext(createRotatingPalette());
        ScrColorCycleLayer layer = createLayer(context);
        int wrappingTick = -ScrColorCycleLayer.PALETTE_PERIOD / 2;

        updateAt(layer, context, wrappingTick);
        updateAt(layer, context, wrappingTick + ScrColorCycleLayer.PALETTE_PERIOD - 1);

        Assertions.assertEquals(1, context.shownColors.size());

        updateAt(layer, context, wrappingTick + ScrColorCycleLayer.PALETTE_PERIOD);

        Assertions.assertEquals(2, context.shownColors.size());
    }

    @Test
    void world_view_update_cycles_the_palette() {
        TestContext context = new TestContext(createRotatingPalette());
        WorldView view = new WorldView(List.of(createLayer(context)));

        context.hostTicks = FIRST_HOST_TICK;
        view.update(FRAME_MILLISECONDS, INTERFACE_TICKS);

        Assertions.assertEquals(1, context.shownColors.size());
    }
}
