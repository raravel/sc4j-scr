package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindings;
import org.fogofwarlabs.sc4j.manifest.settings.KeyStroke;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSessionScenario;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCardButtons;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.command.EncodedCommandSink;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatTextScenario;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifies the hotkey bindings' table order, their reading rules, and the custom command card strings and keys that train a unit in a live game.
 */
final class HotkeyBindingsUtilsTest {
    private static final int RESEARCH_STIM = 324;
    private static final int MOVE = 664;
    private static final int STOP = 665;
    private static final int TRAIN_SCV = 592;
    private static final int BURROW = 372;
    private static final int LAST_RECORD = 1293;

    private static final int NATIVE_RECORD_COUNT = 230;
    private static final int LETTER_COUNT = 26;

    /**
     * A key above the ASCII range ({@code U+00C9}), stored as it is.
     */
    private static final int NON_ASCII_KEY = 0x00C9;

    private static final int FASTEST_SPEED = 6;
    private static final int GAME_SPEED_SETTING = 4;
    private static final int REPLAY_SPEED = 1;
    private static final int TRAINING_MINERALS = 1000;

    private static final int COMMAND_FRAMES = 3;
    private static final int TRAINING_FRAMES = 2;
    private static final int SETTLE_FRAMES = 60;

    private static final int SCV_TYPE = 7;
    /**
     * The default hotkey of the SCV button, and the character the test binds instead.
     */
    private static final @NotNull Hotkey DEFAULT_SCV_HOTKEY = Hotkey.of(Key.S);
    private static final @NotNull Hotkey BOUND_SCV_HOTKEY = Hotkey.ofCharacter(';', 0);

    private static void stepFrames(@NotNull ClientSession session, int frames) {
        for (int frame = 0; frame < frames; frame++) {
            session.stepFrame(false);
        }
    }

    private static @Nullable Unit findCommandCenter(@NotNull Game game, int player) {
        UnitPool pool = game.getUnitSystem().requireUnitPool();

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == player &&
                pool.getUnit(index).getUnitId() == ScrUnitIds.TERRAN_COMMAND_CENTER) {
                return pool.getUnit(index);
            }
        }

        return null;
    }

    @Test
    void binding_table_holds_native_names_in_order() {
        Assertions.assertEquals(NATIVE_RECORD_COUNT, HotkeyBindingsUtils.COUNT);
        Assertions.assertEquals(RESEARCH_STIM, HotkeyBindingsUtils.getId(0));
        Assertions.assertEquals("STR_RSRCH_STIM", HotkeyBindingsUtils.getName(0));
        Assertions.assertEquals(LAST_RECORD, HotkeyBindingsUtils.getId(HotkeyBindingsUtils.COUNT - 1));
        Assertions.assertEquals("STR_MAKE_P_DTEMPLAR", HotkeyBindingsUtils.getName(HotkeyBindingsUtils.COUNT - 1));
    }

    @Test
    void to_bindings_should_bind_table_order_and_skip_missing_and_unprintable_keys() {
        Map<Integer, Integer> keys = new HashMap<>();

        keys.put(STOP, (int) 's');
        keys.put(MOVE, (int) 'm');
        keys.put(RESEARCH_STIM, 0);
        keys.put(TRAIN_SCV, (int) 'ㅅ');
        keys.put(BURROW, (int) '\t');

        KeyBindings bindings = HotkeyBindingsUtils.toBindings(keys);

        Assertions.assertEquals(List.of("STR_MAKE_T_SCV", "STR_MOVE", "STR_STOP"), List.copyOf(bindings.getBindings().keySet()));
        Assertions.assertEquals(KeyStroke.ofCharacter('ㅅ', 0), bindings.find("STR_MAKE_T_SCV"));
        Assertions.assertEquals("'s'", String.valueOf(bindings.find("STR_STOP")));
    }

    @Test
    void from_bindings_should_round_trip_every_bound_record() {
        Map<Integer, Integer> keys = new HashMap<>();

        for (int index = 0; index < HotkeyBindingsUtils.COUNT; index++) {
            keys.put(HotkeyBindingsUtils.getId(index), (int) 'a' + index % LETTER_COUNT);
        }

        keys.put(MOVE, (int) ';');
        keys.put(STOP, (int) 'é');

        KeyBindings bindings = HotkeyBindingsUtils.toBindings(keys);

        Assertions.assertEquals(NATIVE_RECORD_COUNT, bindings.getBindings().size());
        Assertions.assertEquals(HotkeyBindingsUtils.getNames(), List.copyOf(bindings.getBindings().keySet()));
        Assertions.assertEquals(keys, HotkeyBindingsUtils.fromBindings(bindings));
    }

    @Test
    void from_bindings_should_lower_case_ascii_and_skip_unknown_names_and_other_keys() {
        Map<String, KeyStroke> strokes = new LinkedHashMap<>();

        strokes.put("STR_MOVE", KeyStroke.ofCharacter('Q', 0));
        strokes.put("STR_STOP", KeyStroke.of("LEFT", 0));
        strokes.put("STR_UNKNOWN", KeyStroke.ofCharacter('x', 0));
        strokes.put("STR_HOLD", KeyStroke.ofCharacter('h', KeyStroke.CONTROL));
        strokes.put("STR_MAKE_T_SCV", KeyStroke.ofCharacter(0xFFFD, 0));
        strokes.put("STR_RSRCH_STIM", KeyStroke.ofCharacter('k', 0));

        // Upper-case ASCII is stored lower-cased; a named key, an unknown name, a stroke with modifiers and U+FFFD are skipped.
        Assertions.assertEquals(Map.of(MOVE, (int) 'q', RESEARCH_STIM, (int) 'k'), HotkeyBindingsUtils.fromBindings(KeyBindings.of(strokes)));
        Assertions.assertEquals(NON_ASCII_KEY, HotkeyBindingsUtils.normalize(NON_ASCII_KEY));
        Assertions.assertEquals('a', HotkeyBindingsUtils.normalize('A'));
    }

    @Test
    void custom_binding_changes_command_card_hotkey_and_tooltip() throws IOException {
        StatText text = StatTextScenario.createStatText(STOP, id -> switch (id) {
            case MOVE -> "m\\u0007\\u0003M\\u0001ove";
            case STOP -> "s\\u0007\\u0003S\\u0001top";
            default -> "";
        });
        Map<Integer, Integer> overrides = HotkeyBindingsUtils.fromBindings(HotkeyBindingsUtils.toBindings(Map.of(MOVE, (int) ';')));
        HotkeyProfile profile = new HotkeyProfile(text, HotkeyProfile.DEVICE, overrides);

        Assertions.assertEquals(';', profile.getString(MOVE).charAt(0));
        Assertions.assertEquals(";\u0007Move [\u0003;\u0001]", profile.getString(MOVE));
        // The stop button keeps its default key.
        Assertions.assertEquals('s', profile.getString(STOP).charAt(0));
        Assertions.assertEquals((int) ';', profile.getKey(MOVE));
        Assertions.assertEquals("Move", profile.getNameText(MOVE));
        Assertions.assertFalse(profile.getNameText(RESEARCH_STIM).isEmpty());
        Assertions.assertTrue(profile.getNameText(RESEARCH_STIM).startsWith("## STR 324 TOO SHORT"));
    }

    @RequiresInstallation
    @Test
    void custom_binding_trains_scv_with_bound_key_instead_of_default() throws IOException {
        try (ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(),
                                                                 "bw-terran-1", "Tester", FASTEST_SPEED, ClientSessionScenario.GAME_SEED,
                                                                 "enUS")) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();
            stepFrames(session, SETTLE_FRAMES);

            Game game = session.getGame();
            int player = session.getLocalPlayer();

            game.getPlayerTable().requirePlayer(player).setMinerals(TRAINING_MINERALS);

            ConsoleModel console = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));
            CommandSink sink = new EncodedCommandSink(session::submitLocalCommand);
            WorldInterface world = new WorldInterface(console, sink, new ReplayCommandExecutor().getCommandTypes(), true, () -> 0L);
            CommandInput input = world.getCommandInput();
            CommandCardButtons buttons = world.getCommandButtons();
            KeyBindings bindings = KeyBindings.of(Map.of("STR_MAKE_T_SCV", KeyStroke.ofCharacter(';', 0)));
            Map<Integer, Integer> overrides = HotkeyBindingsUtils.fromBindings(bindings);
            HotkeyProfile profile = new HotkeyProfile(StatText.load(session.getResources(), "enUS"), HotkeyProfile.DEVICE, overrides);

            console.update(player, CommandCard.Perspective.PLAYER, true, GAME_SPEED_SETTING, REPLAY_SPEED);

            Unit commandCenter = findCommandCenter(game, player);

            Assertions.assertNotNull(commandCenter);

            input.select(commandCenter);
            stepFrames(session, COMMAND_FRAMES);
            console.update(player, CommandCard.Perspective.PLAYER, true, GAME_SPEED_SETTING, REPLAY_SPEED);
            buttons.update(profile, slot -> true, null);

            Assertions.assertEquals(CommandCardButtons.NO_SLOT, buttons.findSlot(DEFAULT_SCV_HOTKEY), "the default key no longer trains an SCV");
            Assertions.assertNotEquals(CommandCardButtons.NO_SLOT, buttons.findSlot(BOUND_SCV_HOTKEY), "the bound key finds the SCV button");
            Assertions.assertTrue(profile.getString(TRAIN_SCV).endsWith(" [\u0003;\u0001]"), "the tooltip names the bound key");
            Assertions.assertEquals(CommandInput.Result.COMMAND, input.pressSlot(buttons.findSlot(BOUND_SCV_HOTKEY), false, true));

            stepFrames(session, TRAINING_FRAMES);

            Assertions.assertEquals(SCV_TYPE, commandCenter.getBuildQueueUnitType(commandCenter.getBuildQueueIndex()), "an SCV trains");
        }
    }
}
