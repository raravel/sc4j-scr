package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Creates and reads the {@link ControlDefinition} of an SC:R interface control. Its kind is the SC:R kind of its native type
 * ({@link ScrControlKinds}); the native parts of a control are the SC:R control properties:
 * <ul>
 *     <li>{@link ScrControlProperties#FLAGS}: the flag names, such as {@code WS_VISIBLE};</li>
 *     <li>{@link ScrControlProperties#FLAG_BITS}: the OR of the flag bits of {@link #toBits}.</li>
 * </ul>
 * A control a mod adds to a dialog may also have the property {@link ScrControlProperties#MOD_TEXT}: the key of a text the mod gives in every
 * language, which the control shows in place of its content ({@link #getModTextKey}).
 * <p>
 * The native content (a string key, an image or video path) is the control's text. The text alignment follows from the native type and the
 * flags.
 */
public final class ScrDialogControlUtils {
    /**
     * Maps control flag names to their bit values.
     */
    private static final @NotNull Map<String, Integer> FLAG_BITS = Map.ofEntries(Map.entry("WS_VISIBLE", 0x2),
                                                                                 Map.entry("WS_TABSTOP", 0x4),
                                                                                 Map.entry("CTRL_ESCAPE", 0x8),
                                                                                 Map.entry("CTRL_ENTER", 0x10),
                                                                                 Map.entry("WS_HOTVKEY", 0x20),
                                                                                 Map.entry("WS_HOTKEY", 0x40),
                                                                                 Map.entry("RC_SMALLTEXT", 0x80),
                                                                                 Map.entry("RC_BIGTEXT", 0x100),
                                                                                 Map.entry("RC_BIGGERTEXT", 0x200),
                                                                                 Map.entry("WS_EX_TRANSPARENT", 0x800),
                                                                                 Map.entry("CTRL_TRANSLUCENT", 0x1000),
                                                                                 Map.entry("RC_NO_TEXTKERN", 0x2000),
                                                                                 Map.entry("RC_ANCHOR_TOPRIGHT", 0x4000),
                                                                                 Map.entry("RC_ANCHOR_CENTER", 0x8000),
                                                                                 Map.entry("RC_POPUP_BACKGROUND", 0x10000),
                                                                                 Map.entry("RC_FLC_HD", 0x40),
                                                                                 Map.entry("FB_HTEXTLEFT", 0x1000000),
                                                                                 Map.entry("FB_HTEXTCENTER", 0x2000000),
                                                                                 Map.entry("FB_HTEXTRIGHT", 0x4000000),
                                                                                 Map.entry("FB_VTEXTTOP", 0x8000000),
                                                                                 Map.entry("FB_VTEXTCENTER", 0x10000000),
                                                                                 Map.entry("FB_VTEXTBOTTOM", 0x20000000),
                                                                                 Map.entry("FLC_FADEIN", 0x1),
                                                                                 Map.entry("FLC_FADED", 0x2),
                                                                                 Map.entry("FLC_LOOP", 0x4),
                                                                                 Map.entry("FLC_MOUSEOVER", 0x8));

    private static final @NotNull String CENTER_TEXT_FLAG = "FB_HTEXTCENTER";
    private static final @NotNull String RIGHT_TEXT_FLAG = "FB_HTEXTRIGHT";

    /**
     * Combines the named control flags.
     *
     * @param names flag names
     * @return the OR of their bits; unknown names and {@code WS_CHILD}, {@code WS_GROUP}, {@code WS_BORDER} and {@code SBS_HORZ} add nothing
     */
    public static int toBits(@NotNull Set<@NotNull String> names) {
        int bits = 0;

        for (String name : names) {
            bits |= FLAG_BITS.getOrDefault(name, 0);
        }

        return bits;
    }

    /**
     * Creates a {@link ControlDefinition} instance of an SC:R interface control.
     *
     * @param kind     the SC:R kind of the control's native type ({@link ScrControlKinds#of})
     * @param id       the control id
     * @param x        the left edge
     * @param y        the top edge
     * @param width    the width, at least {@code 0}
     * @param height   the height, at least {@code 0}
     * @param flags    the flag names
     * @param content  the content: a string key, an image or video path, or an empty string
     * @param children the child elements in drawing order
     * @return the created {@link ControlDefinition} instance
     * @throws IllegalArgumentException if a size is negative or the kind does not declare the SC:R control properties
     */
    public static @NotNull ControlDefinition createControl(@NotNull ControlKind kind, int id,
                                                           int x, int y, int width, int height,
                                                           @NotNull Set<@NotNull String> flags, @NotNull String content,
                                                           @NotNull List<@NotNull ControlDefinition> children) {
        return createControl(kind, id, x, y, width, height, flags, content, null, children);
    }

    /**
     * Creates a {@link ControlDefinition} instance of an SC:R interface control that may show a mod text.
     *
     * @param kind       the SC:R kind of the control's native type ({@link ScrControlKinds#of})
     * @param id         the control id
     * @param x          the left edge
     * @param y          the top edge
     * @param width      the width, at least {@code 0}
     * @param height     the height, at least {@code 0}
     * @param flags      the flag names
     * @param content    the content: a string key, an image or video path, or an empty string
     * @param modTextKey the key of the mod text the control shows in place of its content, or {@code null} for none
     * @param children   the child elements in drawing order
     * @return the created {@link ControlDefinition} instance
     * @throws IllegalArgumentException if a size is negative or the kind does not declare the SC:R control properties
     */
    public static @NotNull ControlDefinition createControl(@NotNull ControlKind kind, int id,
                                                           int x, int y, int width, int height,
                                                           @NotNull Set<@NotNull String> flags, @NotNull String content, @Nullable String modTextKey,
                                                           @NotNull List<@NotNull ControlDefinition> children) {
        TextAlignment alignment = switch (ScrControlKinds.getType(kind)) {
            case CTEXT -> TextAlignment.CENTER;
            case RTEXT -> TextAlignment.RIGHT;
            case LTEXT -> TextAlignment.LEFT;
            default -> flags.contains(CENTER_TEXT_FLAG) ? TextAlignment.CENTER
                                                        : flags.contains(RIGHT_TEXT_FLAG) ? TextAlignment.RIGHT : TextAlignment.LEFT;
        };
        ControlDefinition.Builder control = ControlDefinition.builder(kind).setId(id).setBounds(x, y, width, height)
                                                             .setText(content.isEmpty() ? null : content).setTextAlignment(alignment)
                                                             .set(ScrControlProperties.FLAGS, ScrControlFlags.of(flags))
                                                             .set(ScrControlProperties.FLAG_BITS, toBits(flags));

        if (modTextKey != null) {
            control.set(ScrControlProperties.MOD_TEXT, modTextKey);
        }

        for (ControlDefinition child : children) {
            control.addChild(child);
        }

        return control.build();
    }

    /**
     * Returns the native type of a control.
     *
     * @param control the control
     * @return the native type of its kind, {@link ScrControlType#OTHER} for a control of another kind
     */
    public static @NotNull ScrControlType getType(@NotNull ControlDefinition control) {
        return ScrControlKinds.getType(control.getKind());
    }

    /**
     * Tells whether a control has a flag.
     *
     * @param control the control
     * @param flag    a flag name, for example {@code WS_VISIBLE}
     * @return {@code true} if the control has the flag, {@code false} otherwise
     */
    public static boolean hasFlag(@NotNull ControlDefinition control, @NotNull String flag) {
        return control.get(ScrControlProperties.FLAGS, ScrControlFlags.NONE).contains(flag);
    }

    /**
     * Returns the flag names of a control.
     *
     * @param control the control
     * @return the flag names in the order of the file, unmodifiable
     */
    public static @NotNull Set<@NotNull String> getFlags(@NotNull ControlDefinition control) {
        return control.get(ScrControlProperties.FLAGS, ScrControlFlags.NONE).getNames();
    }

    /**
     * Returns the flag bits of a control.
     *
     * @param control the control
     * @return the flag bits of the name map (the control word), {@code 0} for a control without flags
     */
    public static int getFlagBits(@NotNull ControlDefinition control) {
        return control.get(ScrControlProperties.FLAG_BITS, 0);
    }

    /**
     * Returns the native content of a control.
     *
     * @param control the control
     * @return the content: a string key, an image or video path, or an empty string
     */
    public static @NotNull String getContent(@NotNull ControlDefinition control) {
        String text = control.getText();

        return text == null ? "" : text;
    }

    /**
     * Returns the key of the mod text a control shows in place of its content.
     *
     * @param control the control
     * @return the key, or {@code null} for a control that shows its content
     */
    public static @Nullable String getModTextKey(@NotNull ControlDefinition control) {
        return control.find(ScrControlProperties.MOD_TEXT);
    }

    /**
     * Finds a child element by native type.
     *
     * @param control the control
     * @param type    the child type
     * @return the first child of that type, or {@code null}
     */
    public static @Nullable ControlDefinition findChild(@NotNull ControlDefinition control, @NotNull ScrControlType type) {
        for (ControlDefinition child : control.getChildren()) {
            if (getType(child) == type) {
                return child;
            }
        }

        return null;
    }

    /**
     * Finds a top-level control of a dialog by id; child elements are not searched.
     *
     * @param definition the dialog
     * @param id         the control id
     * @return the first top-level control with that id, or {@code null}
     */
    public static @Nullable ControlDefinition findControl(@NotNull DialogDefinition definition, int id) {
        for (ControlDefinition control : definition.getControls()) {
            if (control.getId() == id) {
                return control;
            }
        }

        return null;
    }

    private ScrDialogControlUtils() {
    }
}
