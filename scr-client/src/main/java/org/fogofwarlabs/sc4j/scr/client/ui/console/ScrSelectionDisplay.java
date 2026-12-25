package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderTexts;
import org.fogofwarlabs.sc4j.engine.client.hud.SelectionDisplay;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the selection panel role of SC:R's HUD: its area takes the screen rectangle where {@link ConsoleView} draws the console's selection panel
 * with the native status texts of the selected units from its own layout ({@link ScrHudLayout}). The order texts and the overview player the
 * screen sets are kept; the panel shows its own texts.
 */
public final class ScrSelectionDisplay implements SelectionDisplay {
    private final @NotNull HudArea area;

    private @Nullable OrderTexts orderTexts;
    private @Nullable Player overviewPlayer;

    /**
     * Creates a {@link ScrSelectionDisplay} instance with an empty area that takes no point, no order texts and the local player's overview.
     */
    public ScrSelectionDisplay() {
        this.area = new HudArea(ScrConsolePlate.PANEL_HIT_SHAPE);

        this.orderTexts     = null;
        this.overviewPlayer = null;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * @return the texts of the current orders, or {@code null} if the display shows no order text of the engine
     */
    @Override
    public @Nullable OrderTexts getOrderTexts() {
        return this.orderTexts;
    }

    /**
     * Sets the texts of the current orders of the selected units; a display with texts of its own may ignore them.
     *
     * @param orderTexts the order texts, or {@code null} to show none
     */
    @Override
    public void setOrderTexts(@Nullable OrderTexts orderTexts) {
        this.orderTexts = orderTexts;
    }

    /**
     * @return the player whose forces the display shows while nothing is selected, or {@code null} for the local player
     */
    @Override
    public @Nullable Player getOverviewPlayer() {
        return this.overviewPlayer;
    }

    /**
     * Sets the player whose forces the display shows while nothing is selected, for example the viewed player of a replay.
     *
     * @param player the player, or {@code null} for the local player
     */
    @Override
    public void setOverviewPlayer(@Nullable Player player) {
        this.overviewPlayer = player;
    }
}
