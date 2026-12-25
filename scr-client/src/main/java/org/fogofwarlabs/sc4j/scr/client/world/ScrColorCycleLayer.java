package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.scr.game.presentation.PaletteAnimation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cycles the display palette of the shown game as a layer of the game screen's world view, live and in replays alike: at the screen's frame
 * update ({@link #update}) the palette advances at most once per {@value #PALETTE_PERIOD} ticks of the host clock while the host window is not
 * minimized, the ColorCycle option is on and the game is not paused, and the client shows the cycled colours. The layer draws nothing; the world
 * draws with the shown colours.
 */
public final class ScrColorCycleLayer implements WorldLayer {
    /**
     * The host ticks between two palette steps.
     */
    public static final int PALETTE_PERIOD = 10;

    /**
     * What the layer reads from the client and where it shows the cycled colours.
     */
    public interface Context {
        /**
         * @return the display palette of the shown game, or {@code null} while no palette cycles
         */
        @Nullable PaletteAnimation findCyclingPalette();

        /**
         * @return {@code true} if the ColorCycle option is on, {@code false} otherwise
         */
        boolean isColorCycling();

        /**
         * @return {@code true} if the host window is minimized, {@code false} otherwise
         */
        boolean isMinimized();

        /**
         * @return {@code true} if a trigger phase gate pauses the game, {@code false} otherwise
         */
        boolean isGamePaused();

        /**
         * Shows the current colours of the cycled palette.
         */
        void showPaletteColors();
    }

    private final @NotNull HostTickClock clock;
    private final @NotNull Context context;

    private int lastPaletteTick;

    /**
     * Creates a {@link ScrColorCycleLayer} instance whose first update may advance the palette.
     *
     * @param clock   the host clock that times the colour cycle
     * @param context what the layer reads from the client and where it shows the cycled colours
     */
    public ScrColorCycleLayer(@NotNull HostTickClock clock, @NotNull Context context) {
        this.clock   = clock;
        this.context = context;

        this.lastPaletteTick = 0;
    }

    /**
     * Updates the layer's timed visuals before the frame draws.
     * <p>
     * Advances the palette at most once per {@value #PALETTE_PERIOD} host ticks and shows its colours.
     *
     * @param milliseconds   the time since the last frame in milliseconds
     * @param interfaceTicks the number of interface ticks due since the last frame
     */
    @Override
    public void update(long milliseconds, int interfaceTicks) {
        PaletteAnimation palette = this.context.findCyclingPalette();

        if (palette == null || this.context.isMinimized() || !this.context.isColorCycling() || this.context.isGamePaused()) {
            return;
        }

        int hostTicks = this.clock.readTicks();

        if (Integer.compareUnsigned(hostTicks - this.lastPaletteTick, PALETTE_PERIOD) < 0) {
            return;
        }

        this.lastPaletteTick = hostTicks;
        palette.update();

        this.context.showPaletteColors();
    }

    /**
     * Draws the layer for a frame.
     * <p>
     * Does nothing.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        // The world draws with the shown colours.
    }
}
