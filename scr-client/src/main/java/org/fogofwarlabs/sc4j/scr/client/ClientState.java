package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.InputListener;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.jetbrains.annotations.NotNull;

/**
 * Owns the window's input while it is the client's active state, the menus or the game: the steps the native order runs before the dialogs
 * ({@link #handleLeadingInput}), the input the layer stack hands an open dialog ({@link #handleDialogInput}, {@link #hoverDialog}) and the input
 * no layer takes ({@link #onInput}). Pointer positions are in framebuffer pixels at the client's pointer.
 */
interface ClientState extends InputListener {
    /**
     * Runs the steps the native order puts before the dialogs, after the client's hotkeys.
     *
     * @param event the event, pointer positions in framebuffer pixels
     * @return {@code true} if a step took the event, so neither the layers nor the state's other steps see it, {@code false} otherwise
     */
    boolean handleLeadingInput(@NotNull InputEvent event);

    /**
     * Handles an input event the layer stack hands an open dialog, its procedures acting on that dialog.
     *
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack hands the event to
     * @param dialogEvent the event in the dialog's space
     */
    void handleDialogInput(@NotNull InputEvent event, @NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent);

    /**
     * Hovers the control under a pointer move the layer stack hands an open dialog.
     *
     * @param dialog      the dialog the layer stack hands the move to
     * @param dialogEvent the move in the dialog's space
     */
    void hoverDialog(@NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent);
}
