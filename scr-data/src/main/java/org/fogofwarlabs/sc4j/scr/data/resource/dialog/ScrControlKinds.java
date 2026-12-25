package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Holds one control kind per control type of the SC:R interface files ({@link ScrControlType}), named {@code scr:<type>} in lower case
 * (for example {@code scr:pushbutton}), and creates the kind registries that {@link ScrDialogFormat} resolves them by.
 * <p>
 * Each kind declares the SC:R control properties ({@link ScrControlProperties#ALL}) and no widget factory; the SC:R client binds the
 * factories. The control type of a definition follows from the name of its kind ({@link #getType}).
 */
public final class ScrControlKinds {
    /**
     * The prefix of the name of every SC:R control kind.
     */
    public static final @NotNull String NAME_PREFIX = "scr:";

    private static final @NotNull ControlKind @NotNull [] KINDS = createKinds();

    /**
     * Creates a {@link ControlKindRegistry} instance of the SC:R kinds, one per native type and no engine kind.
     *
     * @return the created {@link ControlKindRegistry} instance
     */
    public static @NotNull ControlKindRegistry createRegistry() {
        ControlKindRegistry registry = new ControlKindRegistry();

        for (ControlKind kind : KINDS) {
            registry.register(kind);
        }

        return registry;
    }

    /**
     * Returns the kind name of a native control type.
     *
     * @param type the native type
     * @return the name, {@value #NAME_PREFIX} and the type name in lower case
     */
    public static @NotNull String getName(@NotNull ScrControlType type) {
        return NAME_PREFIX + type.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the native control type of a kind, by its name.
     *
     * @param kind the control kind
     * @return the native type, {@link ScrControlType#OTHER} for a kind that is not an SC:R kind
     */
    public static @NotNull ScrControlType getType(@NotNull ControlKind kind) {
        String name = kind.getName();

        return name.startsWith(NAME_PREFIX) ? ScrControlType.of(name.substring(NAME_PREFIX.length())) : ScrControlType.OTHER;
    }

    /**
     * Returns the kind of a native control type.
     *
     * @param type the native type
     * @return the kind
     */
    public static @NotNull ControlKind of(@NotNull ScrControlType type) {
        return KINDS[type.ordinal()];
    }

    private static @NotNull ControlKind @NotNull [] createKinds() {
        ScrControlType[] types = ScrControlType.values();
        ControlKind[] kinds = new ControlKind[types.length];

        for (ScrControlType type : types) {
            kinds[type.ordinal()] = new ControlKind(getName(type), ScrControlProperties.ALL);
        }

        return kinds;
    }


    private ScrControlKinds() {
    }
}
