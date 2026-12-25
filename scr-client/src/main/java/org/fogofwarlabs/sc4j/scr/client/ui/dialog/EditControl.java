package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the text of an SC:R {@code EDITTEXT} control: the {@link EditText} its screen types into. A screen attaches the edit control
 * once ({@link ScrDialog#attach}) and replaces its text with {@link #setEditText}; the screen's procedure painter draws it.
 * <p>
 * The edit control with the keyboard focus is its dialog's text input ({@link ScrDialog#setTextInput}): it takes the composition of the
 * input method, which {@link InputMethod} types into the focused edit.
 */
public final class EditControl extends ScrControl {
    private @NotNull EditText editText;

    /**
     * Creates a {@link EditControl} instance.
     *
     * @param definition the {@code EDITTEXT} definition
     * @param editText   the text the control edits
     */
    public EditControl(@NotNull ControlDefinition definition, @NotNull EditText editText) {
        super(definition);

        this.editText = editText;
    }

    /**
     * @return the text the control edits
     */
    public @NotNull EditText getEditText() {
        return this.editText;
    }

    /**
     * Sets the text the control edits.
     *
     * @param editText the new text
     * @return the text the control edited before, which its owner detaches
     */
    public @NotNull EditText setEditText(@NotNull EditText editText) {
        EditText replaced = this.editText;

        this.editText = editText;

        return replaced;
    }

    /**
     * Returns whether the widget edits text. The client enables input method composition while such a widget has the focus. The default is
     * {@code false}.
     *
     * @return {@code true}
     */
    @Override
    public boolean isTextInput() {
        return true;
    }

    /**
     * Takes a changed input method composition while the widget has the focus. The client cancels a composition no widget takes.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if the widget shows or ended the composition, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCompositionChanged(@NotNull TextComposition composition) {
        return InputMethod.showComposition(composition);
    }

    /**
     * Takes final composed text while the widget has the focus, as typed text in place of its composition.
     *
     * @param text the final text, possibly empty
     * @return {@code true} if the widget took the text, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCompositionCommitted(@NotNull String text) {
        return InputMethod.commitComposition(text);
    }

    /**
     * Takes the end of a composition without text while the widget has the focus.
     *
     * @return {@code true} if the widget used the cancel, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCompositionCanceled() {
        return InputMethod.cancelComposition();
    }
}
