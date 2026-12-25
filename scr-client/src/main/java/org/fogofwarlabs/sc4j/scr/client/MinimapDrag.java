package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the minimap navigation drag: while it holds the pointer capture, the camera follows the minimap pointer, and a left or right release ends it.
 */
final class MinimapDrag implements PointerDrag {
    private final @NotNull Runnable follow;

    /**
     * Creates a {@link MinimapDrag} instance.
     *
     * @param follow moves the camera to the minimap pointer
     */
    MinimapDrag(@NotNull Runnable follow) {
        this.follow = follow;
    }


    /**
     * Follows a pointer move while the drag runs: moves the camera to the minimap pointer.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
        this.follow.run();
    }

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        return event.getButton() == PointerButton.LEFT || event.getButton() == PointerButton.RIGHT;
    }

    /**
     * Drops the drag without its release action.
     */
    @Override
    public void cancel() {
    }
}
