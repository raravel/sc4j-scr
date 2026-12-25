package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Verifies that a control shows the text of its mod text key in place of its content, with a hotkey only when the text marks one, while a
 * native {@code WS_HOTKEY} control keeps its native hotkey.
 */
final class ScrControlModTextTest {
    private static final @NotNull String MOD_TEXT_KEY = "mod.leave";
    private static final @NotNull String NATIVE_KEY = "quit2mnu-1";

    private static final @NotNull Set<String> HOTKEY_FLAGS = Set.of("WS_VISIBLE", "WS_HOTKEY");
    private static final int CONTROL_ID = 3;
    private static final int CONTROL_WIDTH = 224;
    private static final int CONTROL_HEIGHT = 28;

    private static @NotNull ScrControl createButton(@NotNull String content, @Nullable String modTextKey) {
        ControlDefinition definition = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.PUSHBUTTON), CONTROL_ID,
                                                                           0, 0, CONTROL_WIDTH, CONTROL_HEIGHT,
                                                                           HOTKEY_FLAGS, content, modTextKey, List.of());

        return new ScrControl(definition);
    }

    @Test
    void mod_text_should_replace_the_content_and_have_no_hotkey_without_a_mark() {
        Function<String, String> controlTexts = Map.of(MOD_TEXT_KEY, "Leave", NATIVE_KEY, "qQuit Mission")::get;
        ScrControl button = createButton(NATIVE_KEY, MOD_TEXT_KEY);

        Assertions.assertEquals("Leave", button.getControlString(controlTexts));
        Assertions.assertEquals("Leave", button.getDrawnString(controlTexts), "an unmarked mod text is shown whole");
        Assertions.assertFalse(button.isHotkey('l', controlTexts));
        Assertions.assertFalse(button.isHotkey('q', controlTexts));
    }

    @Test
    void mod_text_should_take_the_hotkey_it_marks() {
        Function<String, String> controlTexts = Map.of(MOD_TEXT_KEY, "l\u0004L\u0001eave")::get;
        ScrControl button = createButton("", MOD_TEXT_KEY);

        Assertions.assertEquals("\u0004L\u0001eave", button.getDrawnString(controlTexts));
        Assertions.assertTrue(button.isHotkey('L', controlTexts));
    }

    @Test
    void native_hotkey_control_should_keep_its_native_hotkey() {
        Function<String, String> controlTexts = Map.of(NATIVE_KEY, "qQuit Mission")::get;
        ScrControl button = createButton(NATIVE_KEY, null);

        Assertions.assertEquals("Quit Mission", button.getDrawnString(controlTexts));
        Assertions.assertTrue(button.isHotkey('q', controlTexts));
    }
}
