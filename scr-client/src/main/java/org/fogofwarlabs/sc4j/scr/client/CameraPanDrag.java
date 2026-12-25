package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the camera of {@code /pan} against the client's pointer while the button that started the drag is held; that button's release ends it.
 * <p>
 * The capture's moves only signal a pointer movement; the drag reads the client's pointer in framebuffer pixels.
 */
final class CameraPanDrag implements PointerDrag {
    /**
     * Moves the camera by a screen distance.
     */
    @FunctionalInterface
    interface Pan {
        /**
         * Moves the camera.
         *
         * @param horizontal the horizontal distance in framebuffer pixels
         * @param vertical   the vertical distance in framebuffer pixels
         */
        void pan(float horizontal, float vertical);
    }

    /**
     * Reads the client's pointer.
     */
    interface Pointer {
        /**
         * @return the pointer column in framebuffer pixels
         */
        float getX();

        /**
         * @return the pointer row in framebuffer pixels
         */
        float getY();
    }

    private final @NotNull Pan pan;
    private final @NotNull Pointer pointer;

    private @NotNull PointerButton button;
    /**
     * The pointer column the camera last moved from, in framebuffer pixels.
     */
    private float lastX;
    /**
     * The pointer row the camera last moved from, in framebuffer pixels.
     */
    private float lastY;

    /**
     * Creates a {@link CameraPanDrag} instance.
     *
     * @param pan     moves the camera
     * @param pointer reads the client's pointer
     */
    CameraPanDrag(@NotNull Pan pan, @NotNull Pointer pointer) {
        this.pan     = pan;
        this.pointer = pointer;

        this.button = PointerButton.MIDDLE;
        this.lastX  = 0.0f;
        this.lastY  = 0.0f;
    }


    /**
     * Prepares a drag of a button press at the client's pointer.
     *
     * @param button the pressed button
     */
    void start(@NotNull PointerButton button) {
        this.button = button;
        this.lastX  = this.pointer.getX();
        this.lastY  = this.pointer.getY();
    }

    /**
     * Follows a pointer move while the drag runs.
     * <p>
     * Moves the camera against the client's pointer movement since the last position; {@code x} and {@code y} are not used.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
        float pointerX = this.pointer.getX();
        float pointerY = this.pointer.getY();

        if (pointerX != this.lastX || pointerY != this.lastY) {
            this.pan.pan(this.lastX - pointerX, this.lastY - pointerY);
        }

        this.lastX = pointerX;
        this.lastY = pointerY;
    }

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        return event.getButton() == this.button;
    }

    /**
     * Drops the drag without its release action.
     * <p>
     * The camera stays where it is.
     */
    @Override
    public void cancel() {
    }
}
