package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.EditableSelection;
import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;
import org.fogofwarlabs.sc4j.engine.client.game.ScreenSelection;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Keeps the local player's selection of SC:R's game screen, SC:R's {@link ScreenSelection}. Its selection shows the console's native selection
 * ({@link InterfaceSelection}) and submits the requests to change it as native selection commands through the world interface: a selection as a
 * selection panel click makes it, a removal as a Shift click on a selected unit. Its picker converts a screen position to map pixels for the native
 * unit picker ({@link UnitPicker}), and its drag shows the native selection box on the screen. The native selection presses run in the client's
 * button steps, so the part takes no input event, and the console updates the native selection at each frame.
 */
public final class ScrScreenSelection implements ScreenSelection {
    /**
     * Shows the console's native selection and submits the requested changes as native selection commands.
     */
    private final class NativeSelection implements EditableSelection {
        /**
         * @return the most units the selection holds
         */
        @Override
        public int getCapacity() {
            return ScrScreenSelection.this.shown.getCapacity();
        }

        /**
         * @return the selected units in selection order, a read-only list
         */
        @Override
        public @NotNull List<org.fogofwarlabs.sc4j.engine.entity.Unit> getUnits() {
            return ScrScreenSelection.this.shown.getUnits();
        }

        /**
         * @return the number of selected units
         */
        @Override
        public int getSize() {
            return ScrScreenSelection.this.shown.getSize();
        }

        /**
         * @return {@code true} if no unit is selected, {@code false} otherwise
         */
        @Override
        public boolean isEmpty() {
            return ScrScreenSelection.this.shown.isEmpty();
        }

        /**
         * @return {@code true} if the selection holds {@link #getCapacity} units, {@code false} otherwise
         */
        @Override
        public boolean isFull() {
            return ScrScreenSelection.this.shown.isFull();
        }

        /**
         * Returns how often the selection changed. A change that left the units as they were may count as well.
         *
         * @return the number of changes since the selection was created
         */
        @Override
        public int getChangeCount() {
            return ScrScreenSelection.this.shown.getChangeCount();
        }

        /**
         * Tells whether a unit is selected.
         *
         * @param unit the unit
         * @return {@code true} if the unit is selected, {@code false} otherwise
         */
        @Override
        public boolean contains(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
            return ScrScreenSelection.this.shown.contains(unit);
        }


        /**
         * Selects one unit alone.
         *
         * @param unit the unit
         */
        @Override
        public void select(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
            this.select(List.of(unit));
        }

        /**
         * Selects the supplied units alone, in their order, up to the capacity; a unit listed twice is selected once.
         *
         * @param selected the units
         */
        @Override
        public void select(@NotNull Collection<? extends org.fogofwarlabs.sc4j.engine.entity.Unit> selected) {
            List<Unit> units = new ArrayList<>();

            for (org.fogofwarlabs.sc4j.engine.entity.Unit unit : selected) {
                if (unit instanceof Unit scrUnit) {
                    units.add(scrUnit);
                }
            }

            ScrScreenSelection.this.world.selectUnits(units);
        }

        /**
         * Removes a unit.
         *
         * @param unit the unit
         * @return {@code true} if the unit was selected, {@code false} otherwise
         */
        @Override
        public boolean remove(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
            return unit instanceof Unit scrUnit && ScrScreenSelection.this.world.deselectUnit(scrUnit);
        }
    }

    /**
     * Picks the target under a screen position with the native unit picker, at the map pixel under the position.
     */
    private final class ScreenPicker implements TargetPicker {
        /**
         * Picks the target at a framebuffer position.
         * <p>
         * Every position gives a target: the map pixel under the position, with the unit the native picker finds there.
         *
         * @param x the framebuffer column
         * @param y the framebuffer row
         * @return the target
         */
        @Override
        public @NotNull CommandTarget pick(float x, float y) {
            ClientCamera shownCamera = ScrScreenSelection.this.camera;

            return ScrScreenSelection.this.world.getPicker().pick(shownCamera.getMapPixelX(x), shownCamera.getMapPixelY(y));
        }
    }

    /**
     * Shows the native selection box on the screen.
     */
    private final class NativeDrag implements SelectionDrag {
        /**
         * @return {@code true} if a box is being dragged, {@code false} otherwise
         */
        @Override
        public boolean isDragging() {
            return ScrScreenSelection.this.world.isDragSelecting();
        }

        /**
         * @return the column of the box's left edge
         */
        @Override
        public float getLeft() {
            return ScrScreenSelection.this.camera.worldToScreenX(ScrScreenSelection.this.world.getDragLeft());
        }

        /**
         * @return the row of the box's top edge
         */
        @Override
        public float getTop() {
            return ScrScreenSelection.this.camera.worldToScreenY(ScrScreenSelection.this.world.getDragTop());
        }

        /**
         * @return the column of the box's right edge
         */
        @Override
        public float getRight() {
            return ScrScreenSelection.this.camera.worldToScreenX(ScrScreenSelection.this.world.getDragRight());
        }

        /**
         * @return the row of the box's bottom edge
         */
        @Override
        public float getBottom() {
            return ScrScreenSelection.this.camera.worldToScreenY(ScrScreenSelection.this.world.getDragBottom());
        }
    }

    private final @NotNull WorldInterface world;
    private final @NotNull InterfaceSelection shown;
    private final @NotNull ClientCamera camera;
    private final @NotNull Runnable dragCancel;

    private final @NotNull NativeSelection selection;
    private final @NotNull ScreenPicker picker;
    private final @NotNull NativeDrag drag;

    /**
     * Creates a {@link ScrScreenSelection} instance over a world interface.
     *
     * @param world      the world interface, which submits the selection commands and holds the native selection box
     * @param shown      the console's native selection
     * @param camera     the camera of the shown game, which converts between the screen and the map
     * @param dragCancel ends the running selection box without a selection
     */
    public ScrScreenSelection(@NotNull WorldInterface world,
                              @NotNull InterfaceSelection shown,
                              @NotNull ClientCamera camera,
                              @NotNull Runnable dragCancel) {
        this.world      = world;
        this.shown      = shown;
        this.camera     = camera;
        this.dragCancel = dragCancel;

        this.selection = new NativeSelection();
        this.picker    = new ScreenPicker();
        this.drag      = new NativeDrag();
    }

    /**
     * @return the local player's selection
     */
    @Override
    public @NotNull EditableSelection getSelection() {
        return this.selection;
    }

    /**
     * @return the picker of units and targets under the pointer
     */
    @Override
    public @NotNull TargetPicker getPicker() {
        return this.picker;
    }

    /**
     * @return the selection drag, during which the edge scroll runs on
     */
    @Override
    public @NotNull SelectionDrag getDrag() {
        return this.drag;
    }


    /**
     * Handles an input event of the screen's input route.
     * <p>
     * Uses no event.
     *
     * @param event the event
     * @return {@code false}
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Ends the running selection press or drag without selecting.
     */
    @Override
    public void cancelDrag() {
        this.dragCancel.run();
    }

    /**
     * Updates the selection at a frame.
     * <p>
     * Does nothing.
     */
    @Override
    public void update() {
    }
}
