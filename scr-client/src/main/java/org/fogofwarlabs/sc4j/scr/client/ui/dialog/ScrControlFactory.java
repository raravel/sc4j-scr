package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.*;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the widget of every native control kind ({@link ScrControlKinds}): a {@link ScrControl} over its loaded record, which keeps the
 * record's content text, flags and part records (the hot box) itself and is shown by the record's {@code WS_VISIBLE} flag, so the dialog builder
 * applies no text, builds no children and sets no shown or enabled state.
 */
public final class ScrControlFactory implements WidgetFactory {
    /**
     * The factory of the native controls.
     */
    public static final @NotNull ScrControlFactory INSTANCE = new ScrControlFactory();

    /**
     * Creates a registry that binds this factory to every native control kind.
     *
     * @return the created {@link WidgetFactoryRegistry} instance
     */
    public static @NotNull WidgetFactoryRegistry createRegistry() {
        WidgetFactoryRegistry registry = new WidgetFactoryRegistry();

        for (ScrControlType type : ScrControlType.values()) {
            registry.bind(ScrControlKinds.of(type), INSTANCE);
        }

        return registry;
    }


    private ScrControlFactory() {
    }

    /**
     * Creates the widget of a definition without its children.
     *
     * @param definition the control definition
     * @param builder    the dialog builder, for its context and pictures
     * @return the created {@link Widget} instance
     * @implSpec Creates a {@link ScrControl} over the definition, the control's loaded record.
     */
    @Override
    public @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        return new ScrControl(definition);
    }

    /**
     * Checks whether the factory applies the definition's text, alignment, hotkey, default and cancel flags in {@link #createWidget}. The
     * builder then applies none of them, and the widget need not be a text widget. The default is {@code false}.
     *
     * @return {@code true} if the factory applies the text and its flags, {@code false} otherwise
     * @implSpec {@code true}: a native control shows its record's content text by its own flags.
     */
    @Override
    public boolean appliesText() {
        return true;
    }

    /**
     * Checks whether the factory builds the definition's children in {@link #createWidget}. The builder then adds no child, and the widget need
     * not be a container. The default is {@code false}.
     *
     * @return {@code true} if the factory builds the children, {@code false} otherwise
     * @implSpec {@code true}: a native control keeps its part records, the hot box, in its record.
     */
    @Override
    public boolean buildsChildren() {
        return true;
    }

    /**
     * Checks whether the factory sets the shown and enabled state of its widgets in {@link #createWidget}. The builder then ignores the
     * definition's {@link ControlProperties#HIDDEN} and {@link ControlProperties#DISABLED} properties. The default is {@code false}.
     *
     * @return {@code true} if the factory sets the shown and enabled state, {@code false} otherwise
     * @implSpec {@code true}: a native control is shown by its record's {@code WS_VISIBLE} flag and starts enabled.
     */
    @Override
    public boolean appliesState() {
        return true;
    }
}
