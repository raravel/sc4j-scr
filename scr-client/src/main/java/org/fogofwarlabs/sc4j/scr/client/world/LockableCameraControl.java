package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.CameraControl;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Moves a {@link CameraControl} only while its lock is open: the camera of the player's camera jumps, which leave the camera where it is while
 * the game blocks them. The position, the range and the shown area are those of the camera it moves.
 */
public final class LockableCameraControl implements CameraControl {
    private final @NotNull CameraControl camera;
    private final @NotNull BooleanSupplier locked;

    /**
     * Creates a {@link LockableCameraControl} instance.
     *
     * @param camera the camera it moves
     * @param locked whether the camera stays where it is, asked at every move
     */
    public LockableCameraControl(@NotNull CameraControl camera, @NotNull BooleanSupplier locked) {
        this.camera = camera;
        this.locked = locked;
    }

    /**
     * @return the projected x shown at the left edge
     */
    @Override
    public float getX() {
        return this.camera.getX();
    }

    /**
     * @return the projected y shown at the top edge
     */
    @Override
    public float getY() {
        return this.camera.getY();
    }

    /**
     * @return the smallest x of the position
     */
    @Override
    public float getMinimumX() {
        return this.camera.getMinimumX();
    }

    /**
     * @return the largest x of the position; at or below {@link #getMinimumX} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumX() {
        return this.camera.getMaximumX();
    }

    /**
     * @return the smallest y of the position
     */
    @Override
    public float getMinimumY() {
        return this.camera.getMinimumY();
    }

    /**
     * @return the largest y of the position; at or below {@link #getMinimumY} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumY() {
        return this.camera.getMaximumY();
    }

    /**
     * @return the width of the shown area in projected pixels
     */
    @Override
    public float getViewWidth() {
        return this.camera.getViewWidth();
    }

    /**
     * @return the height of the shown area in projected pixels
     */
    @Override
    public float getViewHeight() {
        return this.camera.getViewHeight();
    }

    /**
     * @return the screen pixels per projected pixel
     */
    @Override
    public float getZoom() {
        return this.camera.getZoom();
    }


    /**
     * Moves the top-left corner of the camera to a position, kept inside the map.
     * <p>
     * Does nothing while the lock holds the camera.
     *
     * @param x the projected x shown at the left edge
     * @param y the projected y shown at the top edge
     */
    @Override
    public void moveTo(float x, float y) {
        if (!this.locked.getAsBoolean()) {
            this.camera.moveTo(x, y);
        }
    }
}
