package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraZoom;
import org.jetbrains.annotations.NotNull;

/**
 * Gives the game's plugins the zoom of a {@link ClientCamera} relative to its native scale ({@link ClientCamera#getNativeZoom}). A zoom goes about
 * the middle of the game screen, as {@code /zoom} does, and an animated one eases over its duration ({@link ClientCamera#zoomTo}).
 */
public final class ClientCameraZoom implements ScrCameraZoom {
    private static final double MILLISECONDS_PER_SECOND = 1000;
    /**
     * The factor that takes the middle of a length.
     */
    private static final float HALF = 0.5f;

    private final @NotNull ClientCamera camera;

    /**
     * Creates a {@link ClientCameraZoom} instance over a camera.
     *
     * @param camera the camera of the shown game
     */
    public ClientCameraZoom(@NotNull ClientCamera camera) {
        this.camera = camera;
    }

    /**
     * @return {@code true} if the game view has a size, so that the zoom and its limits are known, {@code false} otherwise
     */
    @Override
    public boolean isKnown() {
        return this.camera.getViewportWidth() > 0 && this.camera.getViewportHeight() > 0;
    }

    /**
     * @return the current zoom relative to the native scale, which an animated zoom changes on every drawn frame
     */
    @Override
    public float getZoom() {
        return this.camera.getZoom() / this.camera.getNativeZoom();
    }

    /**
     * @return the smallest zoom relative to the native scale: the game view then still shows only the map; at most {@code 1}
     */
    @Override
    public float getMinimumZoom() {
        return this.camera.getViewport().getMinimumZoom(this.camera.getMapWidth(), this.camera.getMapHeight()) / this.camera.getNativeZoom();
    }

    /**
     * @return the largest zoom relative to the native scale
     */
    @Override
    public float getMaximumZoom() {
        return GameViewport.MAXIMUM_ZOOM / this.camera.getNativeZoom();
    }

    /**
     * Sets the zoom about the middle of the game screen, clamped to the zoom limits: at once for no duration, otherwise eased over the duration in
     * real time. The call replaces a running animated zoom; the player's own zoom stops it. Nothing happens while the zoom is unknown.
     *
     * @param zoom                 the zoom relative to the native scale
     * @param durationMilliseconds the duration of the animated zoom in milliseconds, {@code 0} for at once
     * @throws IllegalArgumentException if the zoom is not positive or not finite, or the duration is negative
     */
    @Override
    public void setZoom(float zoom, long durationMilliseconds) {
        if (!Float.isFinite(zoom) || zoom <= 0 || durationMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("The zoom {0} over {1} ms is not valid.", zoom, durationMilliseconds);
        }

        if (!this.isKnown()) {
            return;
        }

        GameViewport viewport = this.camera.getViewport();

        this.camera.zoomTo(zoom * this.camera.getNativeZoom(),
                           (viewport.getGameLeft() + viewport.getGameRight()) * HALF, viewport.getWindowHeight() * HALF,
                           durationMilliseconds / MILLISECONDS_PER_SECOND);
    }
}
