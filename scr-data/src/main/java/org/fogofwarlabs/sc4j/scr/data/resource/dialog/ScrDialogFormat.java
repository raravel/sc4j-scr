package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.*;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Reads the SC:R interface files ({@code SD/rez/<name>.ui.json}) as {@link DialogDefinition}s and applies the running mod's overlay to each.
 * <p>
 * The dialog {@code rect} is the left, top, width and height of the dialog. Top-level controls use the width and height of their {@code rect};
 * child elements turn the right and bottom edges of their {@code rect} into a width and height of at least {@code 0}. An animation element
 * ({@code FLC}) has right and bottom {@code 0} and gives only its position. Every control is created by
 * {@link ScrDialogControlUtils#createControl} with the kind of its native type, which the registry given to {@link #read} resolves by name
 * ({@link ScrControlKinds#getName}).
 * <p>
 * A mod changes an installed dialog with an overlay file of the same name in its jar, {@code rez/<name>.ui.json}
 * ({@link ScrDialogImportUtils#getOverlayPath}), in the same format: the overlay's {@code rect}, when it has one, replaces the dialog's; each
 * overlay control takes the place of the installed control with its id, and the others follow the installed controls in the overlay's order. A
 * control of a mod may name a text of the mod in its field {@code modText} ({@link ScrDialogControlUtils#getModTextKey}).
 */
public final class ScrDialogFormat implements DialogFormat {
    /**
     * The name of the format.
     */
    public static final @NotNull String NAME = "scr-ui";
    /**
     * The file name suffix of an interface file.
     */
    public static final @NotNull String FILE_SUFFIX = ".ui.json";

    private static final int HORIZONTAL_EXTENT_INDEX = 2;
    private static final int VERTICAL_EXTENT_INDEX = 3;
    private static final int RECTANGLE_SIZE = 4;

    /**
     * The control field that names a mod text.
     */
    private static final @NotNull String MOD_TEXT_FIELD = "modText";

    /**
     * Creates a {@link DialogDefinition} instance of the contents of an interface file held in an array, without an overlay.
     *
     * @param contents the file contents
     * @param name     the name used when the file has none
     * @param kinds    the control kinds the file may name
     * @return the created {@link DialogDefinition} instance
     * @throws IOException if the contents are not a dialog definition or name a kind the registry does not hold
     */
    public static @NotNull DialogDefinition parse(byte @NotNull [] contents, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        return parse(ByteBuffer.wrap(contents), name, kinds);
    }

    /**
     * Creates a {@link DialogDefinition} instance of the contents of an interface file, without an overlay: the bytes from the buffer's
     * position up to its limit, read without a copy. The buffer's position, limit and contents are not changed; a read-only view such as
     * {@link RawFile#getContentBuffer()} is accepted.
     *
     * @param contents the buffer whose remaining bytes are the file contents
     * @param name     the name used when the file has none
     * @param kinds    the control kinds the file may name
     * @return the created {@link DialogDefinition} instance
     * @throws IOException if the contents are not a dialog definition or name a kind the registry does not hold
     */
    public static @NotNull DialogDefinition parse(@NotNull ByteBuffer contents, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        if (!(JsonReader.parse(contents) instanceof Map<?, ?> dialog)) {
            throw Exceptions.newIOException("{0}: not a dialog object.", name);
        }

        int[] rectangle = readRectangle(dialog.get("rect"));
        List<ControlDefinition> controls = new ArrayList<>();

        readControls(dialog.get("children"), false, kinds, controls);

        Object dialogName = dialog.get("name");

        try {
            return new DialogDefinition(dialogName instanceof String text ? text : name,
                                        rectangle[0], rectangle[1], rectangle[HORIZONTAL_EXTENT_INDEX], rectangle[VERTICAL_EXTENT_INDEX],
                                        controls);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", name, exception.getMessage());
        }
    }

    /**
     * Merges the contents of an overlay file into a dialog: the overlay's {@code rect}, when it has one, replaces the dialog's; each overlay
     * control takes the place of the dialog's first control with its id, and the others follow the dialog's controls in the overlay's order.
     *
     * @param installed the installed dialog
     * @param contents  the overlay file contents
     * @param name      the file name without {@code .ui.json}, for the messages
     * @param kinds     the control kinds the overlay may name
     * @return the merged dialog, with the installed dialog's name
     * @throws IOException if the contents are not a dialog overlay or name a kind the registry does not hold
     */
    public static @NotNull DialogDefinition overlay(@NotNull DialogDefinition installed, byte @NotNull [] contents, @NotNull String name,
                                                    @NotNull ControlKindRegistry kinds) throws IOException {
        if (!(JsonReader.parse(contents) instanceof Map<?, ?> dialog)) {
            throw Exceptions.newIOException("{0}: not a dialog overlay object.", name);
        }

        int[] rectangle = dialog.containsKey("rect")
                          ? readRectangle(dialog.get("rect"))
                          : new int[]{installed.getX(), installed.getY(), installed.getWidth(), installed.getHeight()};
        List<ControlDefinition> overlayControls = new ArrayList<>();
        List<ControlDefinition> controls = new ArrayList<>(installed.getControls());

        readControls(dialog.get("children"), false, kinds, overlayControls);

        for (ControlDefinition control : overlayControls) {
            int index = findControlIndex(controls, control.getId());

            if (index < 0) {
                controls.add(control);
            } else {
                controls.set(index, control);
            }
        }

        try {
            return new DialogDefinition(installed.getName(),
                                        rectangle[0], rectangle[1], rectangle[HORIZONTAL_EXTENT_INDEX], rectangle[VERTICAL_EXTENT_INDEX],
                                        controls);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", name, exception.getMessage());
        }
    }

    private static int findControlIndex(@NotNull List<@NotNull ControlDefinition> controls, int id) {
        for (int index = 0; index < controls.size(); index++) {
            if (controls.get(index).getId() == id) {
                return index;
            }
        }

        return -1;
    }

    private static int @NotNull [] readRectangle(@Nullable Object value) throws IOException {
        if (!(value instanceof List<?> numbers) || numbers.size() != RECTANGLE_SIZE) {
            throw Exceptions.newIOException("A rectangle is not four numbers.");
        }

        int[] rectangle = new int[RECTANGLE_SIZE];

        for (int index = 0; index < RECTANGLE_SIZE; index++) {
            rectangle[index] = numbers.get(index) instanceof Number number ? number.intValue() : 0;
        }

        return rectangle;
    }

    private static void readControls(@Nullable Object list, boolean children, @NotNull ControlKindRegistry kinds,
                                     @NotNull List<ControlDefinition> output) throws IOException {
        if (!(list instanceof List<?> entries)) {
            return;
        }

        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> control)) {
                throw Exceptions.newIOException("A control is not an object.");
            }

            int[] rectangle = readRectangle(control.get("rect"));
            int left = rectangle[0];
            int top = rectangle[1];
            int width = children ? Math.max(0, rectangle[HORIZONTAL_EXTENT_INDEX] - rectangle[0]) : rectangle[HORIZONTAL_EXTENT_INDEX];
            int height = children ? Math.max(0, rectangle[VERTICAL_EXTENT_INDEX] - rectangle[1]) : rectangle[VERTICAL_EXTENT_INDEX];
            Set<String> flags = new LinkedHashSet<>();

            if (control.get("flags") instanceof List<?> names) {
                for (Object flag : names) {
                    if (flag instanceof String text) {
                        flags.add(text);
                    }
                }
            }

            List<ControlDefinition> parts = new ArrayList<>();

            readControls(control.get("children"), true, kinds, parts);

            String type = control.get("type") instanceof String text ? text : "";
            String content = control.get("content") instanceof String text ? text : "";
            String modTextKey = control.get(MOD_TEXT_FIELD) instanceof String text ? text : null;
            int id = control.get("id") instanceof Number number ? number.intValue() : 0;
            String kindName = ScrControlKinds.getName(ScrControlType.of(type));
            ControlKind kind = kinds.find(kindName);

            if (kind == null) {
                throw Exceptions.newIOException("Control {0} names the control kind {1}, which the registry does not hold.", id, kindName);
            }

            try {
                output.add(ScrDialogControlUtils.createControl(kind, id, left, top, width, height, flags, content, modTextKey, parts));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "Invalid control {0}: {1}", id, exception.getMessage());
            }
        }
    }


    /**
     * The class loader whose resources hold the overlay files: the one of the mod's jar.
     */
    private final @NotNull ClassLoader overlayLoader;

    /**
     * Creates a {@link ScrDialogFormat} instance that applies the overlays of the running mod, the resources of the SC:R jar.
     */
    public ScrDialogFormat() {
        this(ScrDialogFormat.class.getClassLoader());
    }

    /**
     * Creates a {@link ScrDialogFormat} instance that applies the overlays a class loader's resources hold.
     *
     * @param overlayLoader the class loader of the mod's jar
     */
    public ScrDialogFormat(@NotNull ClassLoader overlayLoader) {
        this.overlayLoader = overlayLoader;
    }

    /**
     * @return the format name, for an explicit choice and for diagnostics: {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the name suffix of the format's files, {@value #FILE_SUFFIX}
     */
    @Override
    public @NotNull String getFileSuffix() {
        return FILE_SUFFIX;
    }


    /**
     * Reads a dialog file.
     * <p>
     * The installed dialog gets the overlay of the same name that the format's class loader holds ({@link #applyOverlay}).
     *
     * @param file  the dialog file
     * @param name  the dialog id, used as its name in diagnostics
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if the file is not a dialog of the format, or names a kind or property the registry does not hold
     */
    @Override
    public @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        return this.applyOverlay(parse(file.getContentBuffer(), name, kinds), name, kinds);
    }

    /**
     * Applies the overlay of a dialog that the format's class loader holds ({@link ScrDialogImportUtils#getOverlayPath}).
     *
     * @param installed the installed dialog
     * @param name      the file name without {@code .ui.json}
     * @param kinds     the control kinds the overlay may name
     * @return the dialog with the overlay, or the installed dialog when the resources have no overlay of it
     * @throws IOException if the overlay cannot be read or is malformed
     */
    public @NotNull DialogDefinition applyOverlay(@NotNull DialogDefinition installed, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        byte[] contents;

        try (InputStream input = this.overlayLoader.getResourceAsStream(ScrDialogImportUtils.getOverlayPath(name))) {
            if (input == null) {
                return installed;
            }

            contents = input.readAllBytes();
        }

        return overlay(installed, contents, name, kinds);
    }
}
