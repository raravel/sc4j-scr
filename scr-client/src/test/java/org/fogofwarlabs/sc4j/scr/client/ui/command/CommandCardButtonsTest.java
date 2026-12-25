package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.scr.client.ClientReplayScenario;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ScrCommandDisplay;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonAction;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonCondition;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonDefinition;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonSetTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostButtonSets;
import org.fogofwarlabs.sc4j.scr.game.presentation.ScrButtonStates;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Verifies that the command card's engine buttons take the hotkey of a button string's first character and show the cells, labels, states,
 * hotkeys and actions of plugin and installed buttons, with no button in a slot whose control is hidden.
 */
final class CommandCardButtonsTest {
    private static final char ESCAPE_CHARACTER = 27;

    /**
     * The replay, its frame and the player whose card shows, and the replay control inputs of the card updates: paused, the fastest speed
     * setting and no multiplier.
     */
    private static final long TVT_FRAME = 6000;
    private static final int FIRST_PLAYER = 0;
    private static final boolean REPLAY_PAUSED = true;
    private static final int GAME_SPEED_SETTING = 4;
    private static final int REPLAY_SPEED = 1;
    private static final @NotNull String GAME_LOCALE = "enUS";

    /**
     * The plugin buttons of the shown set: their slots, a slot without a button, their icon and button strings, and the set the Escape button
     * shows.
     */
    private static final int DISABLED_ZAP_SLOT = 0;
    private static final int FIRST_ZAP_SLOT = 1;
    private static final int SECOND_ZAP_SLOT = 2;
    private static final int EMPTY_SLOT = 3;
    private static final int MARK_SLOT = 4;
    private static final int BACK_SLOT = 8;
    private static final int PLUGIN_ICON = 236;
    private static final @NotNull String DISABLED_ZAP_TEXT = "z\0Zap later";
    private static final @NotNull String FIRST_ZAP_TEXT = "z\0Zap";
    private static final @NotNull String SECOND_ZAP_TEXT = "Z\0Zap again";
    private static final @NotNull String MARK_TEXT = ";\0Mark";
    private static final @NotNull String BACK_TEXT = ESCAPE_CHARACTER + "\0Back";
    private static final int CHANGED_SET = 0;

    private static final @NotNull Hotkey ZAP_HOTKEY = Hotkey.of(Key.Z);
    private static final @NotNull Hotkey MARK_HOTKEY = Hotkey.ofCharacter(';', 0);
    private static final @NotNull Hotkey BACK_HOTKEY = Hotkey.of(Key.ESCAPE);

    private static final @NotNull IntPredicate ALL_SLOTS_SHOWN = slot -> true;

    /**
     * Creates a plugin button of a slot whose plugin state value is its position.
     *
     * @param slot        the command card slot
     * @param action      the button action
     * @param actionValue the value of the action
     * @param text        the button string
     * @return the created button
     */
    private static @NotNull HostButtonSets.Button createButton(int slot, @NotNull ButtonAction action, int actionValue, @NotNull String text) {
        int position = slot + 1;

        return new HostButtonSets.Button(position, PLUGIN_ICON,
                                         ButtonCondition.PLUGIN.getNativeAddress(), position,
                                         action.getNativeAddress(), actionValue,
                                         0, 0,
                                         text, null);
    }

    private static void setState(@NotNull ScrButtonStates states, int slot, int state) {
        states.setState(slot + 1, state);
    }

    /**
     * Copies the installed table into the game's table and puts the buttons in place of a set's buttons.
     *
     * @param host    the game's button sets
     * @param set     the set whose buttons are replaced
     * @param buttons the buttons of the set
     */
    private static void installButtons(@NotNull HostButtonSets host, int set, @NotNull HostButtonSets.Button @NotNull ... buttons) {
        HostButtonSets.Button[][] installed = HostButtonSets.createDefaultButtons();

        for (int index = 0; index < HostButtonSets.SET_COUNT; index++) {
            host.replace(index, installed[index].length, installed[index], ButtonSetTable.getConnectedSet(index));
        }

        host.replace(set, buttons.length, buttons, ButtonSetTable.getConnectedSet(set));
    }

    private static void refresh(@NotNull ConsoleModel model) {
        model.update(FIRST_PLAYER, CommandCard.Perspective.PLAYER, REPLAY_PAUSED, GAME_SPEED_SETTING, REPLAY_SPEED);
    }

    private static int findSlot(@NotNull CommandButton button) {
        return button.getRow() * CommandCard.COLUMNS + button.getColumn();
    }

    private static boolean hasControlCharacter(@NotNull String label) {
        return label.chars().anyMatch(character -> character < ' ' && character != '\n');
    }

    @Test
    void find_hotkey_should_map_a_letter_to_its_key_in_either_case() {
        Assertions.assertEquals(Hotkey.of(Key.A), CommandCardButtons.findHotkey('a'));
        Assertions.assertEquals(Hotkey.of(Key.A), CommandCardButtons.findHotkey('A'));
    }

    @Test
    void find_hotkey_should_map_the_escape_character_to_escape() {
        Assertions.assertEquals(Hotkey.of(Key.ESCAPE), CommandCardButtons.findHotkey(ESCAPE_CHARACTER));
    }

    @Test
    void find_hotkey_should_keep_another_character_as_the_typed_character() {
        Assertions.assertEquals(Hotkey.ofCharacter(';', 0), CommandCardButtons.findHotkey(';'));
        Assertions.assertEquals(Hotkey.ofCharacter('é', 0), CommandCardButtons.findHotkey('É'));
    }

    @Test
    void find_hotkey_should_return_null_for_another_control_character() {
        Assertions.assertNull(CommandCardButtons.findHotkey('\t'));
        Assertions.assertNull(CommandCardButtons.findHotkey('\0'));
    }

    @Test
    @RequiresInstallation
    void buttons_show_the_slots_and_bind_the_first_enabled_slot_of_each_hotkey() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, TVT_FRAME)) {
            Game game = session.getGame();
            ConsoleModel model = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));
            RecordingCommandSink sink = new RecordingCommandSink();
            ScrCommandIssuer issuer = sink.createIssuer(model);
            CommandInput input = new CommandInput(model, issuer);
            ScrButtonStates states = game.getInterfaceLink().getButtonStates();
            HotkeyProfile profile = new HotkeyProfile(StatText.load(session.getResources(), GAME_LOCALE), HotkeyProfile.DEVICE, Map.of());
            CommandCardButtons buttons = new CommandCardButtons(model, issuer, input);
            CommandCard card = model.getCommandCard();

            refresh(model);

            installButtons(game.getGameContext().getHostButtonSets(), card.getDisplayedSet(),
                           createButton(DISABLED_ZAP_SLOT, ButtonAction.PLUGIN, 0, DISABLED_ZAP_TEXT),
                           createButton(FIRST_ZAP_SLOT, ButtonAction.PLUGIN, 0, FIRST_ZAP_TEXT),
                           createButton(SECOND_ZAP_SLOT, ButtonAction.PLUGIN, 0, SECOND_ZAP_TEXT),
                           createButton(MARK_SLOT, ButtonAction.PLUGIN, 0, MARK_TEXT),
                           createButton(BACK_SLOT, ButtonAction.CHANGE_BUTTONS, CHANGED_SET, BACK_TEXT));
            setState(states, DISABLED_ZAP_SLOT, ScrButtonStates.DISABLED);
            setState(states, FIRST_ZAP_SLOT, ScrButtonStates.ENABLED);
            setState(states, SECOND_ZAP_SLOT, ScrButtonStates.ENABLED);
            setState(states, MARK_SLOT, ScrButtonStates.ENABLED);
            setState(states, BACK_SLOT, ScrButtonStates.ENABLED);

            refresh(model);
            buttons.update(profile, ALL_SLOTS_SHOWN, null);

            List<CommandButton> shown = buttons.getButtons();

            Assertions.assertEquals(List.of(DISABLED_ZAP_SLOT, FIRST_ZAP_SLOT, SECOND_ZAP_SLOT, MARK_SLOT, BACK_SLOT),
                                    shown.stream().map(CommandCardButtonsTest::findSlot).toList());
            Assertions.assertEquals(List.of("Zap later", "Zap", "Zap again", "Mark", "Back"), shown.stream().map(CommandButton::getLabel).toList());
            Assertions.assertEquals(List.of(false, true, true, true, true), shown.stream().map(CommandButton::isEnabled).toList());
            Assertions.assertEquals(List.of(ZAP_HOTKEY, ZAP_HOTKEY, ZAP_HOTKEY, MARK_HOTKEY, BACK_HOTKEY),
                                    shown.stream().map(CommandButton::getHotkey).toList());

            Assertions.assertEquals(FIRST_ZAP_SLOT, buttons.findSlot(ZAP_HOTKEY), "the first enabled slot of a hotkey wins");
            Assertions.assertEquals(FIRST_ZAP_SLOT, buttons.findSlot(ZAP_HOTKEY.withModifiers(KeyModifier.SHIFT.getMask())));
            Assertions.assertEquals(CommandCardButtons.NO_SLOT, buttons.findSlot(ZAP_HOTKEY.withModifiers(KeyModifier.CONTROL.getMask())));
            Assertions.assertEquals(CommandCardButtons.NO_SLOT, buttons.findSlot(ZAP_HOTKEY.withModifiers(KeyModifier.ALT.getMask())));
            Assertions.assertEquals(MARK_SLOT, buttons.findSlot(MARK_HOTKEY));
            Assertions.assertEquals(BACK_SLOT, buttons.findSlot(BACK_HOTKEY));
            Assertions.assertEquals(CommandCardButtons.NO_SLOT, buttons.findSlot(Hotkey.of(Key.X)));

            buttons.update(profile, slot -> slot != FIRST_ZAP_SLOT, null);

            Assertions.assertEquals(List.of(DISABLED_ZAP_SLOT, SECOND_ZAP_SLOT, MARK_SLOT, BACK_SLOT),
                                    buttons.getButtons().stream().map(CommandCardButtonsTest::findSlot).toList(), "a hidden slot shows no button");
            Assertions.assertEquals(SECOND_ZAP_SLOT, buttons.findSlot(ZAP_HOTKEY), "a hidden slot leaves its hotkey to the next one");
            Assertions.assertFalse(buttons.pressButton(FIRST_ZAP_SLOT, false), "a hidden slot does not run");

            setState(states, FIRST_ZAP_SLOT, ScrButtonStates.DISABLED);
            refresh(model);
            buttons.update(profile, ALL_SLOTS_SHOWN, null);

            Assertions.assertEquals(SECOND_ZAP_SLOT, buttons.findSlot(ZAP_HOTKEY), "a disabled slot leaves its hotkey to the next one");
            Assertions.assertEquals(List.of(false, false, true, true, true), buttons.getButtons().stream().map(CommandButton::isEnabled).toList());

            Assertions.assertFalse(buttons.pressButton(DISABLED_ZAP_SLOT, false), "a disabled button does not run");
            Assertions.assertFalse(buttons.pressButton(EMPTY_SLOT, false), "a slot without a button runs nothing");
            Assertions.assertTrue(buttons.pressButton(BACK_SLOT, false));
            Assertions.assertEquals(CHANGED_SET, card.getInterfaceSet(), "the button action presses its slot");

            card.changeButtons(ButtonSetTable.SET_COUNT);

            Assertions.assertEquals(ButtonSetTable.NO_SET, card.getInterfaceSet());
            Assertions.assertEquals(CommandInput.Result.INTERFACE, input.pressSlot(buttons.findSlot(BACK_HOTKEY), false, true));
            Assertions.assertEquals(CHANGED_SET, card.getInterfaceSet(), "Escape presses the slot of the escape character");
            Assertions.assertEquals(List.of(), sink.getCommands());
        }
    }

    @Test
    @RequiresInstallation
    void update_should_label_the_buttons_with_the_visible_text_of_their_strings() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, TVT_FRAME)) {
            Game game = session.getGame();
            ConsoleModel model = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));
            ScrCommandIssuer issuer = new RecordingCommandSink().createIssuer(model);
            CommandCardButtons buttons = new CommandCardButtons(model, issuer, new CommandInput(model, issuer));
            StatText text = StatText.load(session.getResources(), GAME_LOCALE);
            CommandCard card = model.getCommandCard();

            refresh(model);
            buttons.update(new HotkeyProfile(text, HotkeyProfile.DEVICE, Map.of()), ALL_SLOTS_SHOWN, null);

            Assertions.assertFalse(buttons.getButtons().isEmpty());

            for (CommandButton button : buttons.getButtons()) {
                Assertions.assertFalse(hasControlCharacter(button.getLabel()), "the label of a string with its key appended: " + button.getLabel());
            }

            buttons.update(new HotkeyProfile(text, HotkeyProfile.NO_HOTKEYS, Map.of()), ALL_SLOTS_SHOWN, null);

            for (CommandButton button : buttons.getButtons()) {
                ButtonDefinition definition = card.getButton(findSlot(button));

                Assertions.assertNotNull(definition);
                Assertions.assertFalse(hasControlCharacter(button.getLabel()), "the label of a plain string: " + button.getLabel());
                Assertions.assertEquals(text.getButtonText(definition.getEnabledString()), button.getLabel());
            }
        }
    }

    @Test
    @RequiresInstallation
    void update_should_show_the_buttons_on_a_display_and_on_a_display_that_takes_its_place() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, TVT_FRAME)) {
            Game game = session.getGame();
            ConsoleModel model = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));
            ScrCommandIssuer issuer = new RecordingCommandSink().createIssuer(model);
            HotkeyProfile profile = new HotkeyProfile(StatText.load(session.getResources(), GAME_LOCALE), HotkeyProfile.DEVICE, Map.of());
            CommandCardButtons buttons = new CommandCardButtons(model, issuer, new CommandInput(model, issuer));
            ScrCommandDisplay display = new ScrCommandDisplay();
            ScrCommandDisplay replacing = new ScrCommandDisplay();

            refresh(model);
            buttons.update(profile, ALL_SLOTS_SHOWN, display);

            Assertions.assertFalse(buttons.getButtons().isEmpty());
            Assertions.assertEquals(buttons.getButtons(), display.getButtons());

            buttons.update(profile, ALL_SLOTS_SHOWN, replacing);

            Assertions.assertEquals(buttons.getButtons(), replacing.getButtons());
        }
    }
}
