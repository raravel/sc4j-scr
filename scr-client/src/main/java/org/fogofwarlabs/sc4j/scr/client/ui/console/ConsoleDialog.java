package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;

/**
 * One in-game console dialog ({@code statbtn}, {@code statdata}, {@code statres}, {@code statport}, {@code minimap},
 * {@code stat_f10}): its runtime state, an open dialog of the client's dialog stack placed at its layout, and its controls in interface
 * coordinates. The console dialogs are not modal; what none of them takes goes to the game view.
 */
public final class ConsoleDialog {
    private final @NotNull DialogLayout layout;

    private final @NotNull ScrDialog dialog;

    /**
     * Creates a {@link ConsoleDialog} instance.
     *
     * @param layout the dialog's controls in interface coordinates
     */
    public ConsoleDialog(@NotNull DialogLayout layout) {
        this.layout = layout;

        this.dialog = new ScrDialog(layout.getDefinition());

        this.dialog.setAnchor(placed -> placed.setPosition(layout.getX(), layout.getY()));
    }

    /**
     * @return the dialog's controls in interface coordinates
     */
    public @NotNull DialogLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the dialog's runtime state, the layer of the client's dialog stack
     */
    public @NotNull ScrDialog getDialog() {
        return this.dialog;
    }


    /**
     * Hides in the runtime state the controls of this dialog that a placement hides ({@link ScrConsolePlacement#hideControl}): a hidden control
     * is neither hit nor hovered and takes no hotkey ({@link ScrDialog#findControlAt}, {@link ScrDialog#findKeyControl}). It overrides the
     * visibility the dialog procedures wrote before it.
     *
     * @param placement the placement
     * @param placed    the dialog's name in the placement
     */
    public void hideControls(@NotNull ScrConsolePlacement placement, ScrConsolePlacement.@NotNull Dialog placed) {
        if (!placement.hasPlacedControls(placed)) {
            return;
        }

        for (DialogLayout.Control layoutControl : this.layout.getControls()) {
            if (!placement.isControlHidden(placed, layoutControl.getId())) {
                continue;
            }

            ScrControl control = this.dialog.findControl(layoutControl.getId());

            if (control != null) {
                control.setVisible(false);
            }
        }
    }
}
