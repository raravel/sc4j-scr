package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.HudHitShape;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the console plate role of SC:R's HUD: its area is the strip of the window below the play view ({@link ScrHudLayout}), where
 * {@link ConsoleView} draws the console art from its own layout; the HUD hides the plate of a hidden console under a play view of the whole
 * window height. The area's hit shape ({@link HudHitShape}) is the art's alpha mask ({@link ConsoleView#isConsoleHit}), the art that reaches
 * above the play view included, so the HUD takes every press there from the map. The areas of the panel roles take no point
 * ({@link #PANEL_HIT_SHAPE}) and the minimap's area its bitmap ({@link ScrMinimapDisplay}): the plate's mask is the console's hit.
 */
public final class ScrConsolePlate implements HudPart {
    /**
     * The hit shape of the areas of SC:R's resource, selection and command displays and replay controls: no point. The plate's art mask takes the
     * points of the console, the panels on it included, and the resource counters over the map take none.
     */
    public static final @NotNull HudHitShape PANEL_HIT_SHAPE = (area, x, y) -> false;

    /**
     * Tests whether the console art covers a point of the window, as {@link ConsoleView#isConsoleHit} does.
     */
    @FunctionalInterface
    public interface ArtMask {
        /**
         * Tests whether the console art covers a point of the window.
         *
         * @param screenX the window x in framebuffer pixels
         * @param screenY the window y in framebuffer pixels
         * @return {@code true} if the console art covers the point, {@code false} otherwise
         */
        boolean isConsoleHit(float screenX, float screenY);
    }


    private final @NotNull HudArea area;

    /**
     * Creates a {@link ScrConsolePlate} instance with an empty area that takes the points of the console art.
     *
     * @param mask the console art's alpha mask, for example {@link ConsoleView#isConsoleHit}
     */
    public ScrConsolePlate(@NotNull ArtMask mask) {
        this.area = new HudArea((area, x, y) -> mask.isConsoleHit(area.getLeft() + x, area.getTop() + y));
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }
}
