package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Checks that a console dialog's runtime state hides the controls its placement hides: they are neither hit nor hovered and take no hotkey.
 */
final class ConsoleDialogTest {
    private static final int HIDDEN = 1;
    private static final int MOVED = 2;
    private static final int CONTROL_SIZE = 20;
    private static final int HIDDEN_LEFT = 5;
    private static final int MOVED_LEFT = 40;
    private static final int CONTROL_TOP = 10;
    private static final int DIALOG_SIZE = 80;
    private static final int PLACED_LEFT = 300;
    private static final int PLACED_TOP = 50;

    private static final @NotNull String HIDDEN_CONTENT = "statbtn-1";
    private static final @NotNull String MOVED_CONTENT = "statbtn-2";
    private static final char HIDDEN_HOTKEY = 'z';
    private static final char MOVED_HOTKEY = 'x';
    private static final @NotNull Function<String, String> CONTROL_TEXTS = key -> key.equals(HIDDEN_CONTENT) ? HIDDEN_HOTKEY + "Zap"
                                                                                                             : MOVED_HOTKEY + "Mark";

    private static @NotNull ControlDefinition createButton(int id, int left, @NotNull String content) {
        return ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.PUSHBUTTON), id,
                                                   left, CONTROL_TOP, CONTROL_SIZE, CONTROL_SIZE,
                                                   Set.of("WS_VISIBLE", "WS_HOTKEY"), content, List.of());
    }

    private static @NotNull ConsoleDialog createDialog() {
        DialogLayout layout = DialogLayout.of(new DialogDefinition("statbtn", 0, 0, DIALOG_SIZE, DIALOG_SIZE,
                                                                   List.of(createButton(HIDDEN, HIDDEN_LEFT, HIDDEN_CONTENT),
                                                                           createButton(MOVED, MOVED_LEFT, MOVED_CONTENT))));

        return new ConsoleDialog(layout);
    }

    private static int findControlId(@NotNull ScrDialog dialog, int left) {
        ScrControl control = dialog.findControlAt(left + 1, CONTROL_TOP + 1);

        return control == null ? ScrDialog.NONE : control.getDefinition().getId();
    }

    @Test
    void hide_controls_should_keep_a_hidden_control_from_hits_hovers_and_hotkeys() {
        ConsoleDialog dialog = createDialog();
        ScrDialog state = dialog.getDialog();
        ScrConsolePlacement placement = new ScrConsolePlacement(DIALOG_SIZE, DIALOG_SIZE);

        Assertions.assertEquals(HIDDEN, findControlId(state, HIDDEN_LEFT));
        Assertions.assertNotNull(state.findKeyControl(HIDDEN_HOTKEY, false, false, CONTROL_TEXTS));

        placement.hideControl(ScrConsolePlacement.Dialog.COMMAND_CARD, HIDDEN);
        placement.moveControl(ScrConsolePlacement.Dialog.COMMAND_CARD, MOVED, PLACED_LEFT, PLACED_TOP);
        dialog.hideControls(placement, ScrConsolePlacement.Dialog.COMMAND_CARD);

        Assertions.assertEquals(ScrDialog.NONE, findControlId(state, HIDDEN_LEFT), "a hidden control is not hit");
        Assertions.assertNull(state.findHoverAt(HIDDEN_LEFT + 1, CONTROL_TOP + 1), "a hidden control is not hovered");
        Assertions.assertNull(state.findKeyControl(HIDDEN_HOTKEY, false, false, CONTROL_TEXTS), "a hidden control takes no hotkey");
        Assertions.assertEquals(MOVED, findControlId(state, MOVED_LEFT), "a moved control stays shown");
        Assertions.assertNotNull(state.findKeyControl(MOVED_HOTKEY, false, false, CONTROL_TEXTS));
    }

    @Test
    void hide_controls_should_hide_no_control_of_another_dialog() {
        ConsoleDialog dialog = createDialog();
        ScrConsolePlacement placement = new ScrConsolePlacement(DIALOG_SIZE, DIALOG_SIZE);

        placement.hideControl(ScrConsolePlacement.Dialog.MINIMAP, HIDDEN);
        dialog.hideControls(placement, ScrConsolePlacement.Dialog.COMMAND_CARD);

        Assertions.assertEquals(HIDDEN, findControlId(dialog.getDialog(), HIDDEN_LEFT));
    }
}
