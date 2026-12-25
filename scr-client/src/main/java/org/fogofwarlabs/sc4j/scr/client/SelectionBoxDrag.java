package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * The selection box drag of the map view: the left release selects with the box, and a cancel closes the box without a selection or a command.
 * The box follows the pointer through the map view's pointer moves.
 */
final class SelectionBoxDrag implements PointerDrag {
    private final @NotNull Consumer<InputEvent> select;
    private final @NotNull Runnable close;

    /**
     * Creates a {@link SelectionBoxDrag} instance.
     *
     * @param select selects with the box at a left release
     * @param close  closes the box without a selection
     */
    SelectionBoxDrag(@NotNull Consumer<InputEvent> select, @NotNull Runnable close) {
        this.select = select;
        this.close  = close;
    }


    /**
     * Follows a pointer move while the drag runs.
     * <p>
     * Does nothing.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
    }

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     * <p>
     * A left release ends the drag and selects with the box.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        if (event.getButton() != PointerButton.LEFT) {
            return false;
        }

        this.select.accept(event);

        return true;
    }

    /**
     * Drops the drag without its release action.
     */
    @Override
    public void cancel() {
        this.close.run();
    }
}
