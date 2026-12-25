package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.ResourceDisplay;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the resource display role of SC:R's HUD: its area takes the screen rectangle where {@link ConsoleView} draws the console's resource
 * counters for the console player from its own layout ({@link ScrHudLayout}). The viewed player the screen sets is kept; the console player of a
 * replay follows the client's own player choice.
 */
public final class ScrResourceDisplay implements ResourceDisplay {
    private final @NotNull HudArea area;

    private @Nullable Player viewedPlayer;

    /**
     * Creates a {@link ScrResourceDisplay} instance with an empty area that takes no point and no viewed player.
     */
    public ScrResourceDisplay() {
        this.area = new HudArea(ScrConsolePlate.PANEL_HIT_SHAPE);

        this.viewedPlayer = null;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * @return the player whose resources a session without local player shows, or {@code null} for none
     */
    @Override
    public @Nullable Player getViewedPlayer() {
        return this.viewedPlayer;
    }

    /**
     * Sets the player whose resources a session without local player shows, for example the player a replay's viewer follows.
     *
     * @param player the player, or {@code null} to show none
     * @param name   the player's shown name
     */
    @Override
    public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
        this.viewedPlayer = player;
    }
}
