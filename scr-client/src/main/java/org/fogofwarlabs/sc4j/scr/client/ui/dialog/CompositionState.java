package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

/**
 * Tells whether the window's input method shows a composition in the text input that takes text ({@link InputMethod}).
 */
@FunctionalInterface
public interface CompositionState {
    /**
     * Tells whether a composition is shown in the focused text input. The window's input method then takes the caret keys that move within the
     * composition.
     *
     * @return {@code true} if a composition is shown, {@code false} otherwise
     */
    boolean isComposing();
}
