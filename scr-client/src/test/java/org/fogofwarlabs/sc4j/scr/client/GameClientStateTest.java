package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.game.ScreenInput;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the input route of the game interface: a step takes the events it used and leaves the others to the handlers after it, and the chat
 * line holds a key it took until the key's release or next press.
 */
final class GameClientStateTest {
    private static final int NO_MODIFIERS = 0;
    private static final double WHEEL_OFFSET = 1;
    private static final long TIME = 0;

    /**
     * The launch options of a hidden replay client that never finds its replay.
     */
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--frames", "1"};

    @Test
    void input_route_leaves_unused_events_to_later_handlers() throws SettingValuesException {
        Main client = new Main(new HeadlessPlatform(), ClientLaunchScenario.createOptions(HIDDEN_CLIENT_ARGUMENTS), null);
        ScreenInput route = client.gameClientState.getInputRoute();
        List<InputEvent> followed = new ArrayList<>();
        InputEvent unboundKey = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.F7, NO_MODIFIERS);
        InputEvent wheel = InputEvent.createWheelScrolled(0, WHEEL_OFFSET, 0, 0);
        InputEvent enter = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, NO_MODIFIERS);

        route.addHandler(event -> {
            followed.add(event);

            return false;
        });

        Assertions.assertFalse(route.handleInput(unboundKey), "a key without action goes on along the route");
        Assertions.assertFalse(route.handleInput(wheel), "a wheel movement that neither scrolls nor zooms goes on along the route");
        Assertions.assertTrue(route.handleInput(enter), "Enter opens the typed line");
        Assertions.assertTrue(client.gameClientState.getChatPrompt().isOpen());
        Assertions.assertEquals(List.of(unboundKey, wheel), followed);
    }

    @Test
    void chat_line_holds_a_caret_key_until_its_release_or_next_press() throws SettingValuesException {
        Main client = new Main(new HeadlessPlatform(), ClientLaunchScenario.createOptions(HIDDEN_CLIENT_ARGUMENTS), null);
        GameClientState state = new GameClientState(client, true);
        ChatPrompt prompt = state.getChatPrompt();

        prompt.open("hello", ChatPrompt.MODE_SINGLE_PLAYER, false);
        prompt.pressKey(Key.LEFT, NO_MODIFIERS, TIME);
        prompt.pressKey(Key.RIGHT, NO_MODIFIERS, TIME);
        prompt.close();

        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_REPEATED, Key.LEFT, NO_MODIFIERS));

        Assertions.assertTrue(prompt.isHoldingKey(Key.LEFT), "a repeat after the line closed keeps the hold");

        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.LEFT, NO_MODIFIERS));
        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, NO_MODIFIERS));

        Assertions.assertFalse(prompt.isHoldingKey(Key.LEFT), "the release ends the hold");
        Assertions.assertFalse(prompt.isHoldingKey(Key.RIGHT), "a press the closed line does not take ends the hold");
    }
}
