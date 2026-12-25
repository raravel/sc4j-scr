package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Verifies the SC:R dialog runtime on the engine dialog: button activation on release, cancelled presses, check box toggles, the native hit
 * tests, attached widgets, the procedure painter of the plain controls and the input the layer stack hands the dialog's input procedure.
 */
final class ScrDialogTest {
    private static final int BUTTON = 1;
    private static final int CHECK_BOX = 2;
    private static final int LIST = 3;

    private static final int LIST_TOP = 60;
    private static final int SHIFT = 5;
    private static final int CHECK_BOX_TOP = 40;
    private static final int BUTTON_LEFT = 10;
    private static final int BUTTON_TOP = 10;
    private static final int BUTTON_WIDTH = 40;
    private static final int BUTTON_HEIGHT = 20;
    private static final int DIALOG_SIZE = 100;

    /**
     * A dialog-relative coordinate inside the button on both axes.
     */
    private static final float INSIDE_BUTTON = 20;

    /**
     * A dialog-relative coordinate outside the button and the dialog on both axes.
     */
    private static final float OUTSIDE_BUTTON = 200;

    private static final int NO_MODIFIERS = 0;
    private static final @NotNull Path REPLAY = Path.of("game.rep");

    /**
     * A Hangul syllable, as a Korean input method composes it.
     */
    private static final @NotNull String HANGUL_SYLLABLE = "한";

    /**
     * Records the types of the events a dialog hands its input procedure, the moves of a held press apart, and the dialogs that handed them, and
     * takes them all; its text route takes text while set so.
     */
    private static final class RecordingProcedure implements ScrDialog.InputProcedure {
        private final @NotNull List<InputEvent.@NotNull Type> types;
        private final @NotNull List<InputEvent.@NotNull Type> heldMoves;
        private final @NotNull List<@NotNull ScrDialog> dialogs;

        private boolean takingText;

        private RecordingProcedure() {
            this.types     = new ArrayList<>();
            this.heldMoves = new ArrayList<>();
            this.dialogs   = new ArrayList<>();

            this.takingText = false;
        }

        private @NotNull List<InputEvent.@NotNull Type> getTypes() {
            return this.types;
        }

        private @NotNull List<InputEvent.@NotNull Type> getHeldMoves() {
            return this.heldMoves;
        }

        private @NotNull List<@NotNull ScrDialog> getDialogs() {
            return this.dialogs;
        }

        @Override
        public boolean isTakingText() {
            return this.takingText;
        }

        private void setTakingText(boolean takingText) {
            this.takingText = takingText;
        }

        @Override
        public boolean handleInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            this.types.add(event.getType());
            this.dialogs.add(dialog);

            return true;
        }

        @Override
        public void handleHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            this.heldMoves.add(event.getType());
            this.dialogs.add(dialog);
        }
    }

    /**
     * Creates a left press without modifiers at a point.
     *
     * @param x the x in the dialog's space
     * @param y the y in the dialog's space
     * @return the created {@link InputEvent} instance
     */
    private static @NotNull InputEvent press(float x, float y) {
        return InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, x, y, false);
    }

    /**
     * Creates a left release without modifiers at a point.
     *
     * @param x the x in the dialog's space
     * @param y the y in the dialog's space
     * @return the created {@link InputEvent} instance
     */
    private static @NotNull InputEvent release(float x, float y) {
        return InputEvent.createButtonReleased(PointerButton.LEFT, NO_MODIFIERS, x, y);
    }

    /**
     * Creates a dialog that is not modal, holding a visible push button, check box and list.
     *
     * @return the dialog
     */
    private static @NotNull ScrDialog createDialog() {
        return createDialog(false);
    }

    /**
     * Creates a dialog holding a visible push button, check box and list.
     *
     * @param modal whether the dialog takes all input while it is open
     * @return the dialog
     */
    private static @NotNull ScrDialog createDialog(boolean modal) {
        ControlDefinition button = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.PUSHBUTTON), BUTTON,
                                                                       BUTTON_LEFT, BUTTON_TOP, BUTTON_WIDTH, BUTTON_HEIGHT,
                                                                       Set.of("WS_VISIBLE"), "", List.of());
        ControlDefinition checkBox = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.CHECKBOX), CHECK_BOX,
                                                                         BUTTON_LEFT, CHECK_BOX_TOP, BUTTON_WIDTH, BUTTON_HEIGHT,
                                                                         Set.of("WS_VISIBLE"), "", List.of());
        ControlDefinition list = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.LISTBOX), LIST,
                                                                     BUTTON_LEFT, LIST_TOP, BUTTON_WIDTH, BUTTON_HEIGHT,
                                                                     Set.of("WS_VISIBLE"), "", List.of());

        return new ScrDialog(new DialogDefinition("test", 0, 0, DIALOG_SIZE, DIALOG_SIZE, List.of(button, checkBox, list)), modal);
    }

    /**
     * Opens a dialog with a recording input procedure on a new layer stack.
     *
     * @param dialog    the dialog
     * @param procedure the input procedure
     * @return the stack
     */
    private static @NotNull UiLayerStack open(@NotNull ScrDialog dialog, @NotNull RecordingProcedure procedure) {
        UiLayerStack stack = new UiLayerStack();

        dialog.setInputProcedure(procedure);
        stack.push(dialog);

        return stack;
    }

    @Test
    void release_control_should_activate_pressed_button_when_over_it() {
        ScrDialog dialog = createDialog();

        Assertions.assertSame(dialog.requireControl(BUTTON), dialog.pressControl(press(INSIDE_BUTTON, INSIDE_BUTTON)));

        Widget released = dialog.releaseControl(release(INSIDE_BUTTON, INSIDE_BUTTON));

        Assertions.assertSame(dialog.requireControl(BUTTON), released);
        Assertions.assertNull(dialog.getFocused(), "a press does not move the focus");
    }

    @Test
    void release_control_should_activate_nothing_away_from_pressed_button() {
        ScrDialog dialog = createDialog();

        dialog.pressControl(press(INSIDE_BUTTON, INSIDE_BUTTON));

        Assertions.assertNull(dialog.releaseControl(release(OUTSIDE_BUTTON, OUTSIDE_BUTTON)));
    }

    @Test
    void release_control_should_activate_nothing_when_pressed_button_was_hidden() {
        ScrDialog dialog = createDialog();

        dialog.pressControl(press(INSIDE_BUTTON, INSIDE_BUTTON));
        dialog.requireControl(BUTTON).setVisible(false);
        dialog.requireControl(BUTTON).setVisible(true);

        Assertions.assertNull(dialog.releaseControl(release(INSIDE_BUTTON, INSIDE_BUTTON)));
    }

    @Test
    void release_control_should_activate_nothing_after_a_cancelled_press() {
        ScrDialog dialog = createDialog();

        dialog.pressControl(press(INSIDE_BUTTON, INSIDE_BUTTON));
        dialog.cancelPress();

        Assertions.assertFalse(dialog.hasPressedWidget());
        Assertions.assertNull(dialog.releaseControl(release(INSIDE_BUTTON, INSIDE_BUTTON)));
    }

    @Test
    void release_control_should_toggle_a_check_box_released_over_it() {
        ScrDialog dialog = createDialog();
        ScrControl checkBox = dialog.requireControl(CHECK_BOX);

        dialog.pressControl(press(INSIDE_BUTTON, CHECK_BOX_TOP));
        dialog.releaseControl(release(INSIDE_BUTTON, CHECK_BOX_TOP));

        Assertions.assertTrue(checkBox.isChecked());
    }

    @Test
    void hover_control_should_hover_a_disabled_control_under_the_pointer() {
        ScrDialog dialog = createDialog();
        ScrControl button = dialog.requireControl(BUTTON);

        button.setEnabled(false);
        dialog.hoverControl(InputEvent.createPointerMoved(INSIDE_BUTTON, INSIDE_BUTTON));

        Assertions.assertSame(button, dialog.getHovered());

        dialog.hoverControl(InputEvent.createPointerMoved(OUTSIDE_BUTTON, OUTSIDE_BUTTON));

        Assertions.assertNull(dialog.getHovered());
    }

    @Test
    void hit_tests_should_skip_disabled_controls_for_presses_only() {
        ScrDialog dialog = createDialog();
        ScrControl button = dialog.requireControl(BUTTON);

        button.setEnabled(false);

        Assertions.assertNull(dialog.findControlAt(INSIDE_BUTTON, INSIDE_BUTTON));
        Assertions.assertSame(button, dialog.findHoverAt(INSIDE_BUTTON, INSIDE_BUTTON));
    }

    @Test
    void attach_should_put_a_widget_in_place_of_the_built_control_with_its_native_state() {
        ScrDialog dialog = createDialog();
        ScrControl built = dialog.requireControl(LIST);

        built.setHighlighted(true);
        built.setShift(SHIFT);
        dialog.setHovered(built);

        ListBox list = dialog.attach(new ListBox(built.getDefinition(), "dlg"));

        Assertions.assertSame(list, dialog.requireControl(LIST));
        Assertions.assertSame(list, dialog.getHovered());
        Assertions.assertTrue(list.isHighlighted());
        Assertions.assertEquals(SHIFT, list.getShift());
        Assertions.assertSame(list, dialog.findControlAt(INSIDE_BUTTON + SHIFT, LIST_TOP));
        Assertions.assertNull(built.getLayer());
    }

    @Test
    void draw_at_should_draw_a_plain_control_through_the_procedure_painter() throws IOException {
        ScrDialog dialog = createDialog();
        ScrControl button = dialog.requireControl(BUTTON);
        List<ScrControl> drawn = new ArrayList<>();

        button.drawAt(new RecordingDialogPainter(), BUTTON_LEFT, BUTTON_TOP);
        dialog.setPainter((control, x, y) -> drawn.add(control));
        button.drawAt(new RecordingDialogPainter(), BUTTON_LEFT, BUTTON_TOP);

        Assertions.assertEquals(List.of(button), drawn);
    }

    @Test
    void handle_input_should_hand_a_press_on_a_control_to_the_input_procedure() {
        ScrDialog dialog = createDialog();
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, INSIDE_BUTTON, INSIDE_BUTTON, false);

        Assertions.assertTrue(stack.handleInput(press));
        Assertions.assertEquals(List.of(InputEvent.Type.BUTTON_PRESSED), procedure.getTypes());
        Assertions.assertEquals(List.of(dialog), procedure.getDialogs(), "the stack hands the procedure the dialog");
        Assertions.assertFalse(dialog.hasPressedWidget(), "the procedure presses the control, not the layer");
    }

    @Test
    void handle_input_should_leave_a_press_outside_a_dialog_that_is_not_modal_to_what_lies_under_it() {
        ScrDialog dialog = createDialog();
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, OUTSIDE_BUTTON, OUTSIDE_BUTTON, false);

        Assertions.assertFalse(stack.handleInput(press));
        Assertions.assertEquals(List.of(), procedure.getTypes());
    }

    @Test
    void handle_input_should_hand_every_key_and_press_to_the_input_procedure_of_a_modal_dialog() {
        ScrDialog dialog = createDialog(true);
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, OUTSIDE_BUTTON, OUTSIDE_BUTTON, false);

        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, NO_MODIFIERS)));
        Assertions.assertTrue(stack.handleInput(InputEvent.createCharacterTyped('a')));
        Assertions.assertTrue(stack.handleInput(press));
        Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.CHARACTER_TYPED, InputEvent.Type.BUTTON_PRESSED),
                                procedure.getTypes());
    }

    @Test
    void handle_input_should_hand_the_moves_of_a_held_press_to_the_input_procedure() {
        ScrDialog dialog = createDialog();
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);

        dialog.pressControl(press(INSIDE_BUTTON, INSIDE_BUTTON));

        Assertions.assertTrue(stack.handleInput(InputEvent.createPointerMoved(OUTSIDE_BUTTON, OUTSIDE_BUTTON)));
        Assertions.assertEquals(List.of(InputEvent.Type.POINTER_MOVED), procedure.getHeldMoves());
        Assertions.assertEquals(List.of(), procedure.getTypes(), "the move hovers no other layer");
        Assertions.assertEquals(List.of(dialog), procedure.getDialogs());
    }

    @Test
    void handle_input_should_hand_dropped_files_no_control_takes_to_the_input_procedure() {
        ScrDialog dialog = createDialog();
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);

        Assertions.assertTrue(stack.handleInput(InputEvent.createFilesDropped(List.of(REPLAY), INSIDE_BUTTON, INSIDE_BUTTON)));
        Assertions.assertEquals(List.of(InputEvent.Type.FILES_DROPPED), procedure.getTypes());
    }

    @Test
    void handle_input_should_hand_a_composition_to_the_input_procedure_while_the_client_takes_text() {
        ScrDialog dialog = createDialog(true);
        RecordingProcedure procedure = new RecordingProcedure();
        UiLayerStack stack = open(dialog, procedure);
        InputEvent composition = InputEvent.createCompositionChanged(new TextComposition(HANGUL_SYLLABLE, 0, 0, 0));

        Assertions.assertFalse(stack.isTakingText());
        Assertions.assertFalse(stack.handleInput(composition));

        procedure.setTakingText(true);

        Assertions.assertTrue(stack.isTakingText());
        Assertions.assertTrue(stack.handleInput(composition));
        Assertions.assertEquals(List.of(InputEvent.Type.COMPOSITION_CHANGED), procedure.getTypes());
    }

    @Test
    void handle_input_should_leave_the_input_to_what_lies_under_a_dialog_without_input_procedure() {
        ScrDialog dialog = createDialog();
        UiLayerStack stack = new UiLayerStack();
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, INSIDE_BUTTON, INSIDE_BUTTON, false);

        stack.push(dialog);

        Assertions.assertFalse(stack.handleInput(press));
        Assertions.assertFalse(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, NO_MODIFIERS)));
    }
}
