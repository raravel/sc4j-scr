package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayControls;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Fills the replay controls role of SC:R's HUD: its area takes the screen rectangle of the replay pane of the observer console, where
 * {@link ConsoleView} draws the replay panel from its own layout ({@link ScrHudLayout}); the client's input route takes the presses on the panel.
 * The controls show the player that runs the replay at the time, which a seek back can replace.
 */
public final class ScrReplayControls implements ReplayControls {
    private final @NotNull HudArea area;
    private final @NotNull Supplier<@Nullable ReplayPlayer> player;

    /**
     * Creates a {@link ScrReplayControls} instance with an empty area that takes no point.
     *
     * @param player gives the player that runs the replay, or {@code null} before the replay started
     */
    public ScrReplayControls(@NotNull Supplier<@Nullable ReplayPlayer> player) {
        this.area   = new HudArea(ScrConsolePlate.PANEL_HIT_SHAPE);
        this.player = player;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * @return the replay player the controls show and control
     * @throws IllegalStateException if the replay has not started
     */
    @Override
    public @NotNull ReplayPlayer getPlayer() {
        ReplayPlayer shown = this.player.get();

        if (shown == null) {
            throw Exceptions.newIllegalStateException("The replay has not started.");
        }

        return shown;
    }
}
