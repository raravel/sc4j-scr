package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlProperty;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the control properties of the SC:R interface controls, which every SC:R control kind declares ({@link ScrControlKinds}).
 */
public final class ScrControlProperties {
    /**
     * The flag names of a control, such as {@code WS_VISIBLE}.
     */
    public static final @NotNull ControlProperty<ScrControlFlags> FLAGS = ControlProperty.of("flags", ScrControlFlags.class, ScrControlFlags::read);
    /**
     * The OR of the flag bits of a control ({@link ScrDialogControlUtils#toBits}), its control word.
     */
    public static final @NotNull ControlProperty<Integer> FLAG_BITS = ControlProperty.ofInt("flagBits");
    /**
     * The key of the mod text a control shows in place of its content.
     */
    public static final @NotNull ControlProperty<String> MOD_TEXT = ControlProperty.ofText("modText");

    /**
     * The properties of every SC:R control kind, in declaration order.
     */
    public static final @NotNull List<@NotNull ControlProperty<?>> ALL = List.of(FLAGS, FLAG_BITS, MOD_TEXT);

    private ScrControlProperties() {
    }
}
