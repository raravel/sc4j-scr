package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.ui.ScaledUiSpace;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.DialogLayout;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Verifies that the client's layer stack routes a press to the console's dialog and control that the console's own hit test finds, once the
 * dialog's space is placed at the console's interface transform ({@link DialogSpaceUtils#place}), at display scales other than one and with a
 * letterboxed interface.
 */
final class DialogSpaceUtilsTest {
    private static final @NotNull String STATUS_BUTTONS = """
                                                          {
                                                            "type": "DIALOG",
                                                            "name": "StatBtn",
                                                            "rect": [496,354,144,126],
                                                            "style": [],
                                                            "children": [
                                                              {"type": "PUSHBUTTON", "content": "statbtnt-1", "id": 1, "rect": [9,4,36,34], "flags": ["WS_VISIBLE","WS_TABSTOP"], "children": null},
                                                              {"type": "PUSHBUTTON", "content": "statbtnt-9", "id": 9, "rect": [101,84,36,34], "flags": [], "children": null}
                                                            ]
                                                          }
                                                          """;

    /**
     * Control {@code 1} of {@link #STATUS_BUTTONS} in interface coordinates: the dialog origin {@code (496, 354)} plus the control origin
     * {@code (9, 4)}, {@code 36} by {@code 34} pixels.
     */
    private static final int FIRST_BUTTON = 1;
    private static final int FIRST_BUTTON_X = 505;
    private static final int FIRST_BUTTON_Y = 358;
    private static final int BUTTON_WIDTH = 36;
    private static final int BUTTON_HEIGHT = 34;

    /**
     * The offset of an interface pixel's center from its corner.
     */
    private static final float PIXEL_CENTER = 0.5f;

    /**
     * A {@code 1920x1080} window at the display scale {@code 1.5}: the interface letterboxed at a fractional scale.
     */
    private static final int FULL_HD_WIDTH = 1920;
    private static final int FULL_HD_HEIGHT = 1080;
    private static final float THREE_HALVES_SCALE = 1.5f;

    /**
     * A {@code 1280x960} window at the display scale {@code 2}: twice the interface space.
     */
    private static final int DOUBLE_WIDTH = 1280;
    private static final int DOUBLE_HEIGHT = 960;
    private static final float DOUBLE_SCALE = 2;

    /**
     * A {@code 1600x480} window at one pixel per logical unit: the interface centered horizontally.
     */
    private static final int WIDE_WIDTH = 1600;
    private static final int WIDE_HEIGHT = 480;

    /**
     * The user's interface scale of every window.
     */
    private static final float USER_SCALE = 1;

    private static final int NO_MODIFIERS = 0;

    private static final @NotNull List<@NotNull UiSurface> SURFACES = List.of(
            UiSurface.of(FULL_HD_WIDTH, FULL_HD_HEIGHT, DisplayScale.of(THREE_HALVES_SCALE, USER_SCALE)),
            UiSurface.of(DOUBLE_WIDTH, DOUBLE_HEIGHT, DisplayScale.of(DOUBLE_SCALE, USER_SCALE)),
            UiSurface.of(WIDE_WIDTH, WIDE_HEIGHT, DisplayScale.ONE)
    );

    /**
     * Presses the control under the presses the layer stack hands a dialog, notes its id and cancels the press.
     */
    private static final class PressingProcedure implements ScrDialog.InputProcedure {
        private int pressed;

        private PressingProcedure() {
            this.pressed = ScrDialog.NONE;
        }

        private int takePressed() {
            int taken = this.pressed;

            this.pressed = ScrDialog.NONE;

            return taken;
        }

        @Override
        public boolean handleInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            if (event.getType() == InputEvent.Type.BUTTON_PRESSED) {
                ScrControl control = dialog.pressControl(event);

                this.pressed = control == null ? ScrDialog.NONE : control.getId();

                dialog.cancelPress();
            }

            return true;
        }

        @Override
        public void handleHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            // The procedure cancels every press at once, so no press is held.
        }

        @Override
        public boolean isTakingText() {
            return false;
        }
    }

    /**
     * Finds the control that the layer stack routes a press at a framebuffer point to.
     *
     * @param stack     the layer stack
     * @param procedure the input procedure of the stack's dialog
     * @param surface   the client's surface
     * @param x         the framebuffer x
     * @param y         the framebuffer y
     * @return the control id, or {@link ScrDialog#NONE}
     */
    private static int findRoutedControl(@NotNull UiLayerStack stack, @NotNull PressingProcedure procedure, @NotNull UiSurface surface,
                                         float x, float y) {
        float surfaceX = DialogSpaceUtils.toSurfaceX(x, surface);
        float surfaceY = DialogSpaceUtils.toSurfaceY(y, surface);

        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, surfaceX, surfaceY, false));

        return procedure.takePressed();
    }

    @Test
    void place_should_route_a_press_to_the_control_of_the_console_hit_test() throws IOException {
        DialogLayout buttons = DialogLayout.parse(STATUS_BUTTONS.getBytes(StandardCharsets.UTF_8));
        ConsoleLayout layout = new ConsoleLayout(buttons, buttons, buttons, buttons, buttons, buttons);
        ScrDialog dialog = layout.getDialog(buttons).getDialog();
        GameViewport viewport = new GameViewport();
        ScaledUiSpace space = new ScaledUiSpace(InterfaceTransform.ORIGINAL_WIDTH, InterfaceTransform.INTERFACE_HEIGHT);
        UiLayerStack stack = new UiLayerStack();
        PressingProcedure procedure = new PressingProcedure();

        dialog.setSpace(space);
        dialog.setInputProcedure(procedure);
        stack.push(dialog);
        dialog.moveToAnchor();

        // Interface pixels inside the button at two corners, and inside the dialog left of and above the button.
        int[][] points = {{FIRST_BUTTON_X + 1, FIRST_BUTTON_Y + 1, FIRST_BUTTON},
                          {FIRST_BUTTON_X + BUTTON_WIDTH - 1, FIRST_BUTTON_Y + BUTTON_HEIGHT - 1, FIRST_BUTTON},
                          {FIRST_BUTTON_X - 1, FIRST_BUTTON_Y + 1, ScrDialog.NONE},
                          {FIRST_BUTTON_X + 1, FIRST_BUTTON_Y - 1, ScrDialog.NONE}};

        for (UiSurface surface : SURFACES) {
            viewport.setSurface(surface);
            layout.setViewport(viewport);
            DialogSpaceUtils.place(space, layout, surface);

            for (int[] point : points) {
                float x = layout.toScreenX(point[0] + PIXEL_CENTER);
                float y = layout.toScreenY(point[1] + PIXEL_CENTER);
                String description = surface + " at " + point[0] + "," + point[1];

                Assertions.assertEquals(point[2], layout.findControl(dialog, buttons, x, y), description);
                Assertions.assertEquals(point[2], findRoutedControl(stack, procedure, surface, x, y), description);
            }
        }
    }
}
