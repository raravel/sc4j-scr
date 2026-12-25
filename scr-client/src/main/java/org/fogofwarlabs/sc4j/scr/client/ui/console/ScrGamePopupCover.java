package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Fills a part of SC:R's HUD with the cover of a game popup: while the game menu or the outcome box is open over the game, its area takes every
 * point of the window, so the HUD keeps every button from the replay side bar, the console and the map. The popup's own controls are dialogs of
 * the client's layers, which take their buttons before the game screen. The area's hit test does not depend on its bounds, so the layout gives it
 * none.
 */
public final class ScrGamePopupCover implements HudPart {
    private final @NotNull HudArea area;

    /**
     * Creates a {@link ScrGamePopupCover} instance with an area at the layer's origin that takes every point while a game popup is open.
     *
     * @param popupOpen whether a game popup is open over the game
     */
    public ScrGamePopupCover(@NotNull BooleanSupplier popupOpen) {
        this.area = new HudArea((area, x, y) -> popupOpen.getAsBoolean());
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }
}
