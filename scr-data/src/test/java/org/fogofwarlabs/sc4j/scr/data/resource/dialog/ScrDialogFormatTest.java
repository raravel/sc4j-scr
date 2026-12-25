package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormatRegistry;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Checks the dialog reading of {@link ScrDialogFormat}: rectangles, control kinds, native flags and content, and the overlay of a mod.
 */
final class ScrDialogFormatTest {
    private static final byte @NotNull [] DIALOG = """
                                                   {"name": "gluTest", "rect": [10, 20, 300, 200], "children": [
                                                     {"type": "CTEXT", "id": 3, "rect": [5, 6, 40, 12], "flags": ["WS_VISIBLE", "RC_SMALLTEXT", 7], "content": "title"},
                                                     {"type": "PushButton", "id": 4, "rect": [1, 2, 30, 20], "children": [
                                                       {"type": "HOTBOX", "id": 3, "rect": [4, 5, 14, 25]},
                                                       {"type": "TEXTBOX", "rect": [0, 0, 8, 8], "content": "label"}
                                                     ]},
                                                     {"type": "frobnicator", "id": 9, "rect": [0, 0, 1, 1]}
                                                   ]}
                                                   """.getBytes(StandardCharsets.UTF_8);
    /**
     * An overlay that moves and grows the dialog, replaces the button {@code 4} and adds a button {@code 5} with a mod text.
     */
    private static final byte @NotNull [] OVERLAY = """
                                                    {"type": "DIALOG", "name": "Overlay", "rect": [12, 22, 310, 240], "children": [
                                                      {"type": "PUSHBUTTON", "id": 5, "rect": [20, 200, 100, 28], "flags": ["WS_VISIBLE"], "modText": "leave"},
                                                      {"type": "PUSHBUTTON", "id": 4, "rect": [1, 2, 60, 20], "flags": ["WS_VISIBLE"], "content": "other"}
                                                    ]}
                                                    """.getBytes(StandardCharsets.UTF_8);
    /**
     * An overlay without a rectangle that adds one text.
     */
    private static final byte @NotNull [] CONTROLS_OVERLAY = """
                                                             {"children": [{"type": "LTEXT", "id": 6, "rect": [0, 0, 50, 10], "content": "note"}]}
                                                             """.getBytes(StandardCharsets.UTF_8);
    /**
     * Bytes before a dialog in a buffer, which a parse of the buffer's remaining bytes does not read.
     */
    private static final byte @NotNull [] BUFFER_PREFIX = "not a dialog".getBytes(StandardCharsets.UTF_8);
    private static final @NotNull String DIALOG_NAME = "gluTest";

    private static final @NotNull ControlKindRegistry REGISTRY = ScrControlKinds.createRegistry();

    @Test
    void parse_should_keep_rectangles_and_give_each_native_type_its_kind() throws IOException {
        DialogDefinition definition = ScrDialogFormat.parse(DIALOG, "fallback", REGISTRY);
        ControlDefinition title = definition.getControls().getFirst();
        ControlDefinition button = definition.getControls().get(1);
        ControlDefinition hotBox = button.getChildren().getFirst();
        ControlDefinition label = ScrDialogControlUtils.findChild(button, ScrControlType.TEXTBOX);

        Assertions.assertEquals("gluTest", definition.getName());
        Assertions.assertEquals(10, definition.getX());
        Assertions.assertEquals(300, definition.getWidth());
        Assertions.assertSame(ScrControlKinds.of(ScrControlType.CTEXT), title.getKind());
        Assertions.assertEquals("scr:ctext", title.getKind().getName());
        Assertions.assertEquals(TextAlignment.CENTER, title.getTextAlignment());
        Assertions.assertEquals(40, title.getWidth());
        Assertions.assertEquals("title", title.getText());
        Assertions.assertEquals(ScrControlType.PUSHBUTTON, ScrDialogControlUtils.getType(button));
        Assertions.assertSame(ScrControlKinds.of(ScrControlType.HOTBOX), hotBox.getKind());
        Assertions.assertEquals(10, hotBox.getWidth());
        Assertions.assertEquals(20, hotBox.getHeight());
        Assertions.assertEquals(ScrControlType.OTHER, ScrDialogControlUtils.getType(definition.getControls().get(2)));
        Assertions.assertEquals("", ScrDialogControlUtils.getContent(button));
        Assertions.assertNotNull(label);
        Assertions.assertEquals("label", ScrDialogControlUtils.getContent(label));
    }

    @Test
    void controls_should_answer_flags_bits_and_top_level_ids() throws IOException {
        DialogDefinition definition = ScrDialogFormat.parse(DIALOG, "fallback", REGISTRY);
        ControlDefinition title = definition.getControls().getFirst();

        Assertions.assertTrue(ScrDialogControlUtils.hasFlag(title, "WS_VISIBLE"));
        Assertions.assertFalse(ScrDialogControlUtils.hasFlag(title, "WS_TABSTOP"));
        Assertions.assertEquals(List.of("WS_VISIBLE", "RC_SMALLTEXT"), List.copyOf(ScrDialogControlUtils.getFlags(title)));
        Assertions.assertEquals(0x82, ScrDialogControlUtils.getFlagBits(title));
        Assertions.assertSame(title, ScrDialogControlUtils.findControl(definition, 3));
        Assertions.assertNull(ScrDialogControlUtils.findControl(definition, 0));
        Assertions.assertThrows(IOException.class, () -> ScrDialogFormat.parse("[]".getBytes(StandardCharsets.UTF_8), "list", REGISTRY));
    }

    @Test
    void parse_should_read_the_remaining_bytes_of_a_read_only_buffer_and_leave_the_buffer_as_it_was() throws IOException {
        int length = BUFFER_PREFIX.length + DIALOG.length;
        ByteBuffer view = ByteBuffer.allocate(length).put(BUFFER_PREFIX).put(DIALOG).position(BUFFER_PREFIX.length).asReadOnlyBuffer();
        DialogDefinition fromArray = ScrDialogFormat.parse(DIALOG, "fallback", REGISTRY);
        DialogDefinition fromBuffer = ScrDialogFormat.parse(view, "fallback", REGISTRY);

        Assertions.assertEquals(fromArray.getName(), fromBuffer.getName());
        Assertions.assertEquals(fromArray.getWidth(), fromBuffer.getWidth());
        Assertions.assertEquals(fromArray.getControls().stream().map(ControlDefinition::getId).toList(),
                                fromBuffer.getControls().stream().map(ControlDefinition::getId).toList());
        Assertions.assertEquals(BUFFER_PREFIX.length, view.position());
        Assertions.assertEquals(length, view.limit());
    }

    @Test
    void parse_should_refuse_a_registry_without_the_sc_r_kinds() {
        Assertions.assertThrows(IOException.class, () -> ScrDialogFormat.parse(DIALOG, DIALOG_NAME, ControlKindRegistry.createStandard()));
    }

    @Test
    void overlay_should_replace_the_rectangle_and_add_its_controls_after_the_installed_ones() throws IOException {
        DialogDefinition installed = ScrDialogFormat.parse(DIALOG, DIALOG_NAME, REGISTRY);
        DialogDefinition merged = ScrDialogFormat.overlay(installed, OVERLAY, DIALOG_NAME, REGISTRY);
        List<ControlDefinition> controls = merged.getControls();

        Assertions.assertEquals(DIALOG_NAME, merged.getName());
        Assertions.assertEquals(12, merged.getX());
        Assertions.assertEquals(22, merged.getY());
        Assertions.assertEquals(310, merged.getWidth());
        Assertions.assertEquals(240, merged.getHeight());
        Assertions.assertEquals(List.of(3, 4, 9, 5), controls.stream().map(ControlDefinition::getId).toList());
        Assertions.assertSame(installed.getControls().getFirst(), controls.getFirst(), "an installed control the overlay does not name stays");
        Assertions.assertEquals(200, controls.getLast().getY());
    }

    @Test
    void overlay_control_should_replace_the_installed_control_with_its_id() throws IOException {
        DialogDefinition merged = ScrDialogFormat.overlay(ScrDialogFormat.parse(DIALOG, DIALOG_NAME, REGISTRY), OVERLAY, DIALOG_NAME, REGISTRY);
        ControlDefinition button = ScrDialogControlUtils.findControl(merged, 4);

        Assertions.assertNotNull(button);
        Assertions.assertEquals(60, button.getWidth());
        Assertions.assertEquals("other", ScrDialogControlUtils.getContent(button));
        Assertions.assertTrue(button.getChildren().isEmpty());
    }

    @Test
    void overlay_control_should_keep_its_mod_text_key() throws IOException {
        DialogDefinition merged = ScrDialogFormat.overlay(ScrDialogFormat.parse(DIALOG, DIALOG_NAME, REGISTRY), OVERLAY, DIALOG_NAME, REGISTRY);
        ControlDefinition leave = ScrDialogControlUtils.findControl(merged, 5);
        ControlDefinition title = ScrDialogControlUtils.findControl(merged, 3);

        Assertions.assertNotNull(leave);
        Assertions.assertNotNull(title);
        Assertions.assertEquals("leave", ScrDialogControlUtils.getModTextKey(leave));
        Assertions.assertEquals("", ScrDialogControlUtils.getContent(leave));
        Assertions.assertNull(ScrDialogControlUtils.getModTextKey(title), "an installed control shows its content");
    }

    @Test
    void overlay_without_a_rectangle_should_keep_the_installed_rectangle() throws IOException {
        DialogDefinition installed = ScrDialogFormat.parse(DIALOG, DIALOG_NAME, REGISTRY);
        DialogDefinition merged = ScrDialogFormat.overlay(installed, CONTROLS_OVERLAY, DIALOG_NAME, REGISTRY);

        Assertions.assertEquals(installed.getX(), merged.getX());
        Assertions.assertEquals(installed.getY(), merged.getY());
        Assertions.assertEquals(installed.getWidth(), merged.getWidth());
        Assertions.assertEquals(installed.getHeight(), merged.getHeight());
        Assertions.assertEquals(List.of(3, 4, 9, 6), merged.getControls().stream().map(ControlDefinition::getId).toList());
    }

    @Test
    void read_should_apply_the_overlay_of_the_mod_jar_or_keep_the_installed_dialog(@TempDir @NotNull Path jarRoot) throws IOException {
        RawFile file = new RawFile(ScrDialogImportUtils.getPath(DIALOG_NAME), DIALOG);
        Path overlayFile = jarRoot.resolve(ScrDialogImportUtils.getOverlayPath(DIALOG_NAME));

        try (URLClassLoader empty = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            DialogDefinition installed = new ScrDialogFormat(empty).read(file, DIALOG_NAME, REGISTRY);

            Assertions.assertEquals(300, installed.getWidth(), "no overlay keeps the installed dialog");
            Assertions.assertNull(ScrDialogControlUtils.findControl(installed, 5));
        }

        Files.createDirectories(overlayFile.getParent());
        Files.write(overlayFile, OVERLAY);

        try (URLClassLoader loader = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            DialogDefinition merged = new ScrDialogFormat(loader).read(file, DIALOG_NAME, REGISTRY);

            Assertions.assertEquals(310, merged.getWidth());
            Assertions.assertNotNull(ScrDialogControlUtils.findControl(merged, 5));
        }
    }

    @Test
    void format_registry_should_choose_the_format_for_interface_files() {
        DialogFormatRegistry formats = DialogFormatRegistry.createStandard();
        ScrDialogFormat format = new ScrDialogFormat();

        formats.register(format);

        Assertions.assertSame(format, formats.findForFile(ScrDialogImportUtils.getPath(DIALOG_NAME)));
        Assertions.assertSame(format, formats.find(ScrDialogFormat.NAME));
    }
}
