package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the minimap role of SC:R's HUD: its area takes the screen rectangle where {@link ConsoleView} draws the console's minimap from its own
 * layout ({@link ScrHudLayout}) and animates it on its own timers, and holds the points on the minimap bitmap. As a target picker it gives the map
 * pixel under a screen position on the minimap bitmap, as a minimap press targets it. Its pings are the console's
 * ({@link ConsoleView#addMinimapPing}): a ping of a kind shows in the {@code tblink} row of the kind, the engine's {@link MinimapPingKind#ALERT} in
 * the alert row, and a player's ping in the player's colour.
 */
public final class ScrMinimapDisplay implements MinimapDisplay {
    private final @NotNull HudArea area;
    private final @NotNull ConsoleView console;
    private final float mapAspect;

    /**
     * Creates a {@link ScrMinimapDisplay} instance over a console with an empty area that takes the points on the console's minimap bitmap.
     *
     * @param console   the console that draws the minimap
     * @param mapWidth  the map width in map pixels, positive
     * @param mapHeight the map height in map pixels, positive
     */
    public ScrMinimapDisplay(@NotNull ConsoleView console, int mapWidth, int mapHeight) {
        this.area      = new HudArea((area, x, y) -> ConsoleView.isInsideMinimap(console.getMinimapGeometry(area.getLeft() + x, area.getTop() + y)));
        this.console   = console;
        this.mapAspect = (float) mapWidth / mapHeight;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * @return the width-to-height ratio of the map as the minimap shows it, positive
     */
    @Override
    public float getMapAspect() {
        return this.mapAspect;
    }


    /**
     * Picks the target at a framebuffer position.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     * @return the target, or {@code null} if the position shows no map (for example the HUD)
     */
    @Override
    public @Nullable CommandTarget pick(float x, float y) {
        int[] minimap = this.console.getMinimapGeometry(x, y);

        if (minimap == null || !ConsoleView.isInsideMinimap(minimap)) {
            return null;
        }

        return CommandTarget.at(ConsoleView.toMinimapTargetX(minimap), ConsoleView.toMinimapTargetY(minimap));
    }

    /**
     * Lets time pass for what the minimap animates, for example its pings.
     * <p>
     * Does nothing.
     *
     * @param milliseconds the time since the last frame
     */
    @Override
    public void update(long milliseconds) {
    }

    /**
     * Marks a world position for a while with a ping of a kind, for example where a unit of the local player is attacked.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param kind   the kind of the ping, for example {@link MinimapPingKind#ALERT}
     */
    @Override
    public void addPing(int worldX, int worldY, @NotNull MinimapPingKind kind) {
        this.console.addMinimapPing(worldX, worldY, kind);
    }

    /**
     * Marks a world position for a while with a ping in a player's colour, for example where an ally points.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param player the player whose colour the ping shows
     */
    @Override
    public void addPing(int worldX, int worldY, @NotNull Player player) {
        this.console.addMinimapPing(worldX, worldY, player);
    }
}
