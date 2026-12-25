package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.NoTextInputMethod;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessTextInputMethod;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.CompositionState;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.EditText;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the chat box mode selected when it opens, the route of a typed line and the keys the open line takes.
 */
final class ChatPromptTest {
    private static final int SHIFT = KeyModifier.SHIFT.getMask();
    private static final int CONTROL = KeyModifier.CONTROL.getMask();
    private static final int ALT = KeyModifier.ALT.getMask();
    private static final int NO_MODIFIERS = 0;

    /**
     * The recipient byte for chat to every player.
     */
    private static final int RECIPIENT_ALL = 8;
    /**
     * The recipient byte for chat to the allies.
     */
    private static final int RECIPIENT_ALLIES = 9;
    /**
     * A recipient byte that selects one player's slot.
     */
    private static final int RECIPIENT_PLAYER = 3;
    /**
     * Another recipient byte that selects one player's slot.
     */
    private static final int RECIPIENT_OTHER_PLAYER = 2;

    /**
     * The chat modes: single-player game, every player, the allies, the chosen recipient and the observers.
     */
    private static final int MODE_SINGLE_PLAYER = 1;
    private static final int MODE_ALL = 2;
    private static final int MODE_ALLIES = 3;
    private static final int MODE_RECIPIENT = 4;
    private static final int MODE_OBSERVERS = 5;

    private static final @NotNull String LINE = "hello";
    private static final long TIME = 0;

    /**
     * Two kana in one clause, as a Japanese input method composes them.
     */
    private static final @NotNull String KANA = "かな";

    /**
     * The composition state of a chat line without an input method: no composition is shown.
     */
    private static final @NotNull CompositionState NO_COMPOSITION = () -> false;

    /**
     * The composition state of the input method a test binds after the chat line it types into exists.
     */
    private static final class BoundComposition implements CompositionState {
        private @Nullable InputMethod method;

        /**
         * Creates a {@link BoundComposition} instance without a bound input method.
         */
        private BoundComposition() {
            this.method = null;
        }

        /**
         * Binds the input method whose composition state the chat line reads.
         *
         * @param method the bound input method
         */
        private void bind(@NotNull InputMethod method) {
            this.method = method;
        }

        /**
         * Tells whether a composition is shown in the focused text input. The window's input method then takes the caret keys that move within
         * the composition.
         *
         * @return {@code true} if a composition is shown, {@code false} otherwise
         */
        @Override
        public boolean isComposing() {
            InputMethod bound = this.method;

            return bound != null && bound.isComposing();
        }
    }

    /**
     * Sends the key presses, releases and characters of an input method's composition to a chat line.
     */
    private static final class PromptSink implements InputMethod.Sink {
        private final @NotNull ChatPrompt prompt;

        /**
         * Creates a {@link PromptSink} instance for a chat line.
         *
         * @param prompt the chat line that takes the events
         */
        private PromptSink(@NotNull ChatPrompt prompt) {
            this.prompt = prompt;
        }

        /**
         * Sends a keyboard event.
         *
         * @param event the key press or release
         */
        @Override
        public void onKeyEvent(@NotNull InputEvent event) {
            if (event.getType() == InputEvent.Type.KEY_PRESSED) {
                this.prompt.pressKey(event.getKey(), event.getModifiers(), TIME);
            } else {
                this.prompt.releaseKey(event.getKey());
            }
        }

        /**
         * Sends a typed code point.
         *
         * @param codePoint the typed code point
         */
        @Override
        public void onCharacterTyped(int codePoint) {
            this.prompt.type(codePoint, TIME);
        }
    }

    private static @NotNull EditText requireLine(@NotNull ChatPrompt prompt) {
        EditText line = prompt.getText();

        if (line == null) {
            return Assertions.fail("The chat line is closed.");
        }

        return line;
    }

    @Test
    void choose_mode_should_return_single_player_mode_in_single_player_game() {
        Assertions.assertEquals(MODE_SINGLE_PLAYER, ChatPrompt.chooseMode(false, false, SHIFT, true, RECIPIENT_ALLIES));
    }

    @Test
    void choose_mode_should_return_observers_mode_for_observer() {
        Assertions.assertEquals(MODE_OBSERVERS, ChatPrompt.chooseMode(true, true, NO_MODIFIERS, true, RECIPIENT_ALL));
    }

    @Test
    void choose_mode_should_send_to_everyone_with_shift_or_control() {
        Assertions.assertEquals(MODE_ALL, ChatPrompt.chooseMode(true, false, SHIFT, true, RECIPIENT_ALLIES));
        Assertions.assertEquals(MODE_ALL, ChatPrompt.chooseMode(true, false, CONTROL, true, RECIPIENT_PLAYER));
    }

    @Test
    void choose_mode_should_send_alt_to_allies_only_when_alliances_are_allowed() {
        Assertions.assertEquals(MODE_ALLIES, ChatPrompt.chooseMode(true, false, ALT, true, RECIPIENT_ALL));
        Assertions.assertEquals(MODE_ALL, ChatPrompt.chooseMode(true, false, ALT, false, RECIPIENT_ALL));
    }

    @Test
    void choose_mode_should_follow_recipient_byte_without_modifiers() {
        Assertions.assertEquals(MODE_ALL, ChatPrompt.chooseMode(true, false, NO_MODIFIERS, true, RECIPIENT_ALL));
        Assertions.assertEquals(MODE_ALLIES, ChatPrompt.chooseMode(true, false, NO_MODIFIERS, true, RECIPIENT_ALLIES));

        // Allies without alliances, and a player's slot, open the recipient's label ("To %s:").
        Assertions.assertEquals(MODE_RECIPIENT, ChatPrompt.chooseMode(true, false, NO_MODIFIERS, false, RECIPIENT_ALLIES));
        Assertions.assertEquals(MODE_RECIPIENT, ChatPrompt.chooseMode(true, false, NO_MODIFIERS, true, RECIPIENT_OTHER_PLAYER));
    }

    /**
     * Checks that a {@code /} line is a local command in a single-player game, a multiplayer game and the replay viewer alike; it never becomes
     * chat.
     */
    @Test
    void route_should_keep_slash_lines_local_in_every_mode_and_route_other_text() {
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/help", true, false));
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/debug", false, false));
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/nonsense", true, false), "An unknown command stays local too.");
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/cheat", true, false), "The cheat switch is local.");
        Assertions.assertEquals(ChatPrompt.Route.GAME_TEXT, ChatPrompt.route("show me the money", true, false), "A typed code is game text.");
        Assertions.assertEquals(ChatPrompt.Route.GAME_TEXT, ChatPrompt.route("gg", true, false));
        Assertions.assertEquals(ChatPrompt.Route.DROPPED, ChatPrompt.route("gg", false, false));
        Assertions.assertEquals(ChatPrompt.Route.DROPPED, ChatPrompt.route("  ", true, false));
    }

    /**
     * Checks that the community commands go to the channel chat while the game has one, and that the client's commands stay local.
     */
    @Test
    void route_should_send_community_commands_to_the_channel_chat_only_with_one() {
        Assertions.assertEquals(ChatPrompt.Route.COMMUNITY, ChatPrompt.route("/w Zeratul#abcd12 gg", true, true));
        Assertions.assertEquals(ChatPrompt.Route.COMMUNITY, ChatPrompt.route("/R thanks", true, true));
        Assertions.assertEquals(ChatPrompt.Route.COMMUNITY, ChatPrompt.route("/whois Zeratul", true, true));
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/w Zeratul gg", true, false), "Without the channel chat it is local.");
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/help", true, true), "The client's help stays local.");
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/join SC4J", true, true), "Channel commands stay out of the game.");
        Assertions.assertEquals(ChatPrompt.Route.COMMAND, ChatPrompt.route("/wx", true, true));
        Assertions.assertEquals(ChatPrompt.Route.GAME_TEXT, ChatPrompt.route("gg", true, true));
    }

    @Test
    void press_key_should_move_the_caret_and_extend_the_selection_with_the_caret_keys_on() {
        ChatPrompt prompt = new ChatPrompt(true, NO_COMPOSITION);

        prompt.open(LINE, MODE_SINGLE_PLAYER, false);

        EditText line = requireLine(prompt);

        Assertions.assertTrue(prompt.pressKey(Key.LEFT, NO_MODIFIERS, TIME));
        Assertions.assertEquals(4, line.getCaret());

        // Shift extends the selection from the caret; Right without Shift ends it at its end.
        Assertions.assertTrue(prompt.pressKey(Key.HOME, SHIFT, TIME));
        Assertions.assertEquals(0, line.getSelectionStart());
        Assertions.assertEquals(4, line.getSelectionEnd());
        Assertions.assertTrue(prompt.pressKey(Key.RIGHT, NO_MODIFIERS, TIME));
        Assertions.assertEquals(4, line.getCaret());
        Assertions.assertEquals(line.getSelectionStart(), line.getSelectionEnd());
        Assertions.assertTrue(prompt.pressKey(Key.END, SHIFT, TIME));
        Assertions.assertEquals(4, line.getSelectionStart());
        Assertions.assertEquals(5, line.getSelectionEnd());
        Assertions.assertTrue(prompt.pressKey(Key.HOME, NO_MODIFIERS, TIME));
        Assertions.assertEquals(0, line.getCaret());
        Assertions.assertTrue(prompt.pressKey(Key.END, NO_MODIFIERS, TIME));
        Assertions.assertEquals(5, line.getCaret());
        Assertions.assertEquals(LINE, line.getText());
        Assertions.assertEquals(EditText.ScrollMode.CARET, prompt.getScrollMode());

        prompt.close();
    }

    @Test
    void press_key_should_leave_the_caret_keys_to_the_map_with_the_caret_keys_off() {
        ChatPrompt prompt = new ChatPrompt(false, NO_COMPOSITION);

        prompt.open(LINE, MODE_SINGLE_PLAYER, false);

        EditText line = requireLine(prompt);

        for (Key key : new Key[]{Key.LEFT, Key.RIGHT, Key.HOME, Key.END}) {
            Assertions.assertFalse(prompt.pressKey(key, SHIFT, TIME));
            Assertions.assertFalse(prompt.isHoldingKey(key), "the key scrolls the map");
        }

        Assertions.assertEquals(5, line.getCaret());
        Assertions.assertEquals(line.getSelectionStart(), line.getSelectionEnd());
        Assertions.assertTrue(prompt.pressKey(Key.BACKSPACE, NO_MODIFIERS, TIME));
        Assertions.assertEquals("hell", line.getText());
        Assertions.assertEquals(EditText.ScrollMode.END, prompt.getScrollMode());

        prompt.close();
    }

    @Test
    void chat_line_holds_a_key_it_took_until_its_release_also_after_closing() {
        ChatPrompt prompt = new ChatPrompt(true, NO_COMPOSITION);

        prompt.open(LINE, MODE_SINGLE_PLAYER, false);

        Assertions.assertTrue(prompt.pressKey(Key.LEFT, NO_MODIFIERS, TIME));
        Assertions.assertTrue(prompt.isHoldingKey(Key.LEFT));
        Assertions.assertFalse(prompt.isHoldingKey(Key.RIGHT));

        prompt.close();

        Assertions.assertTrue(prompt.isHoldingKey(Key.LEFT), "the key held over the closing does not scroll the map");
        Assertions.assertFalse(prompt.pressKey(Key.RIGHT, NO_MODIFIERS, TIME), "a closed line takes no key");
        Assertions.assertFalse(prompt.isHoldingKey(Key.RIGHT));

        prompt.releaseKey(Key.LEFT);

        Assertions.assertFalse(prompt.isHoldingKey(Key.LEFT));
    }

    /**
     * Checks that the caret keys of a composition update move the caret, and that a caret key pressed while a composition is shown goes to the
     * input method: the line holds it and keeps its caret.
     */
    @Test
    void press_key_should_leave_the_caret_to_the_input_method_while_a_composition_is_shown() {
        BoundComposition composition = new BoundComposition();
        ChatPrompt prompt = new ChatPrompt(true, composition);
        PromptSink sink = new PromptSink(prompt);

        composition.bind(InputMethod.install(new HeadlessTextInputMethod(), sink));

        try {
            prompt.open("ab", MODE_SINGLE_PLAYER, false);

            EditText line = requireLine(prompt);

            // The update moves the caret back to the composition's cursor with a Left press of its own.
            Assertions.assertTrue(InputMethod.showComposition(new TextComposition(KANA, 0, KANA.length(), 1)));
            Assertions.assertEquals("ab" + KANA, line.getText());
            Assertions.assertEquals(3, line.getCaret());
            Assertions.assertFalse(prompt.isHoldingKey(Key.LEFT));

            Assertions.assertTrue(prompt.pressKey(Key.LEFT, NO_MODIFIERS, TIME));
            Assertions.assertEquals(3, line.getCaret());
            Assertions.assertTrue(prompt.isHoldingKey(Key.LEFT));

            prompt.releaseKey(Key.LEFT);

            Assertions.assertTrue(InputMethod.commitComposition(KANA));
            Assertions.assertEquals("ab" + KANA, line.getText());
            Assertions.assertEquals(4, line.getCaret());
            Assertions.assertTrue(prompt.pressKey(Key.LEFT, NO_MODIFIERS, TIME));
            Assertions.assertEquals(3, line.getCaret());
        } finally {
            prompt.close();
            InputMethod.install(new NoTextInputMethod(), sink);
        }
    }
}
