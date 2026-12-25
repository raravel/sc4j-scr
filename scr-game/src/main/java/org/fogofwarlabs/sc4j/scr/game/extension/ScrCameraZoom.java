package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;

/**
 * Reads and sets the zoom of the local game view, which only the client that shows the game has. The zoom is local display state: no game state,
 * no machine input and no replay holds it, and it differs between machines. The zoom is relative to the native scale, the scale at which the game
 * view shows the native {@code 480} game rows: {@code 1} the native scale, {@code 2} twice as near, {@code 0.5} twice as far. The client supplies
 * it while it shows a game, live or replayed ({@link InterfaceLink#getCameraZoom()}). The methods run on the thread that runs and draws the game.
 * <p>
 * A plugin's zoom is not the local player's zoom input: the camera lock of the zoom ({@link ScrCameraInput#ZOOM}) does not block it, and the
 * player's own zoom stops an animated zoom of a plugin.
 */
public interface ScrCameraZoom {
    /**
     * @return {@code true} if the game view has a size, so that the zoom and its limits are known, {@code false} otherwise
     */
    boolean isKnown();

    /**
     * @return the current zoom relative to the native scale, which an animated zoom changes on every drawn frame
     */
    float getZoom();

    /**
     * @return the smallest zoom relative to the native scale: the game view then still shows only the map; at most {@code 1}
     */
    float getMinimumZoom();

    /**
     * @return the largest zoom relative to the native scale
     */
    float getMaximumZoom();

    /**
     * Sets the zoom about the middle of the game screen, clamped to the zoom limits: at once for no duration, otherwise eased over the duration in
     * real time. The call replaces a running animated zoom; the player's own zoom stops it. Nothing happens while the zoom is unknown.
     *
     * @param zoom                 the zoom relative to the native scale
     * @param durationMilliseconds the duration of the animated zoom in milliseconds, {@code 0} for at once
     * @throws IllegalArgumentException if the zoom is not positive or not finite, or the duration is negative
     */
    void setZoom(float zoom, long durationMilliseconds);
}
