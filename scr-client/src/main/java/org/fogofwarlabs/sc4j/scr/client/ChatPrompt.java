package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.CompositionState;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.EditText;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Set;

/**
 * Keeps the chat edit control and routes client commands locally before live game text. The line takes Backspace and Delete; with the caret
 * keys on ({@link #ChatPrompt(boolean, CompositionState)}) it also takes Left, Right, Home and End as an edit control does, else it leaves them
 * to the map's key scroll. A key the line took stays held by the line until its release or its next press ({@link #isHoldingKey}).
 */
public final class ChatPrompt {
    /**
     * Chat in a single-player game.
     */
    public static final int MODE_SINGLE_PLAYER = 1;
    /**
     * Chat to every player.
     */
    public static final int MODE_ALL = 2;
    /**
     * Chat to allied players.
     */
    public static final int MODE_ALLIES = 3;
    /**
     * Chat to the selected player or force.
     */
    public static final int MODE_RECIPIENT = 4;
    /**
     * Chat as an observer or replay viewer.
     */
    public static final int MODE_OBSERVERS = 5;

    /**
     * The recipient byte for chat to every player.
     */
    static final int RECIPIENT_ALL = 8;
    /**
     * The recipient byte for chat to the allies.
     */
    static final int RECIPIENT_ALLIES = 9;

    /**
     * The live chat byte limit.
     */
    private static final int CHAT_MAXIMUM_BYTES = 78;
    /**
     * The maximum client command length.
     */
    private static final int COMMAND_MAXIMUM_LENGTH = 120;
    /**
     * The mode reported while the prompt is closed.
     */
    private static final int CLOSED_MODE = 0;
    /**
     * The combined Shift and Control modifier mask.
     */
    private static final int MODIFIERS_SHIFT_CONTROL = KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask();
    /**
     * The lowest code point the prompt accepts; control characters below it are ignored.
     */
    private static final int MINIMUM_INPUT_CODE_POINT = 32;

    /**
     * The route of a typed line: a local command, live game text or no action.
     */
    enum Route {
        /**
         * A Beacon.Link community command ({@link GameCommunityChat#isCommand}): run by the channel chat.
         */
        COMMUNITY,
        /**
         * A client command: run locally, never sent.
         */
        COMMAND,
        /**
         * Game text: the cheat parser, then chat in a network game.
         */
        GAME_TEXT,
        /**
         * Nothing: a blank line, or text outside a live game.
         */
        DROPPED
    }

    /**
     * Chooses the chat mode from network state, observer state, key modifiers and recipient.
     *
     * @param network          whether the game is a network game
     * @param observer         whether the local player observes
     * @param modifiers        the modifier mask ({@link KeyModifier#getMask()} bits)
     * @param alliancesAllowed whether the game allows alliances
     * @param recipient        the recipient byte
     * @return the chat mode
     */
    static int chooseMode(boolean network, boolean observer, int modifiers, boolean alliancesAllowed, int recipient) {
        if (!network) {
            return MODE_SINGLE_PLAYER;
        }

        if (observer) {
            return MODE_OBSERVERS;
        }

        if ((modifiers & MODIFIERS_SHIFT_CONTROL) != 0) {
            return MODE_ALL;
        }

        if (alliancesAllowed && KeyModifier.ALT.isIn(modifiers)) {
            return MODE_ALLIES;
        }

        if (recipient == RECIPIENT_ALL) {
            return MODE_ALL;
        }

        if (alliancesAllowed && recipient == RECIPIENT_ALLIES) {
            return MODE_ALLIES;
        }

        return MODE_RECIPIENT;
    }

    /**
     * Chooses the route of a typed line. A community command goes to the channel chat while the game has one; any other {@code /} line is a local
     * command.
     *
     * @param line      the typed line
     * @param live      whether a live game runs
     * @param community whether the game has the Beacon.Link community ({@link ClientSession#hasCommunityChat})
     * @return the line's route
     */
    static @NotNull Route route(@NotNull String line, boolean live, boolean community) {
        if (community && GameCommunityChat.isCommand(line)) {
            return Route.COMMUNITY;
        }

        if (ConsoleCommandRegistry.isCommand(line)) {
            return Route.COMMAND;
        }

        return live && !line.isBlank() ? Route.GAME_TEXT : Route.DROPPED;
    }

    /**
     * Whether the open line takes Left, Right, Home and End.
     */
    private final boolean caretKeys;
    /**
     * Tells whether the window's input method shows a composition in the line.
     */
    private final @NotNull CompositionState composition;

    /**
     * The keys whose last press or repeat the line took, until their release or their next press.
     */
    private final @NotNull Set<Key> heldKeys;

    private @Nullable EditText text;

    /**
     * The mode used at the most recent opening.
     */
    private int mode;

    /**
     * Creates a {@link ChatPrompt} instance with no open line.
     *
     * @param caretKeys   whether the open line takes Left, Right, Home and End ({@link ScrClientExtensionUtils#allowsChatCaretKeys()})
     * @param composition tells whether the window's input method shows a composition in the line
     */
    ChatPrompt(boolean caretKeys, @NotNull CompositionState composition) {
        this.caretKeys   = caretKeys;
        this.composition = composition;

        this.heldKeys = EnumSet.noneOf(Key.class);

        this.text = null;

        this.mode = CLOSED_MODE;
    }

    /**
     * @return the open line, or {@code null} while the prompt is closed
     */
    @Nullable EditText getText() {
        return this.text;
    }

    /**
     * @return {@code true} if the prompt is open, {@code false} otherwise
     */
    boolean isOpen() {
        return this.text != null;
    }

    /**
     * @return the open prompt's chat mode, or {@code 0} while closed
     */
    int getMode() {
        return this.text == null ? CLOSED_MODE : this.mode;
    }

    /**
     * @return the mode the prompt last opened with, also after it closed (the line taken at Enter goes to these recipients)
     */
    int getLastMode() {
        return this.mode;
    }

    /**
     * Tells whether the line holds a key: its last press or repeat went to the open line ({@link #pressKey}) and it was not released or pressed
     * again since ({@link #releaseKey}), also after the line closed. A scroll key the line holds does not scroll the map.
     *
     * @param key the key
     * @return {@code true} if the line holds the key, {@code false} otherwise
     */
    boolean isHoldingKey(@NotNull Key key) {
        return this.heldKeys.contains(key);
    }

    /**
     * @return the scroll mode of the drawn line: {@link EditText.ScrollMode#CARET} while the line takes the caret keys, else {@link EditText.ScrollMode#END}
     */
    @NotNull EditText.ScrollMode getScrollMode() {
        return this.caretKeys ? EditText.ScrollMode.CARET : EditText.ScrollMode.END;
    }


    /**
     * Opens the prompt and enables text input. Live chat is limited to {@code 78} UTF-8 bytes; client commands and text outside
     * a live game use the command limit.
     *
     * @param initial the initial text
     * @param mode    the chat mode
     * @param live    whether a live game runs
     */
    void open(@NotNull String initial, int mode, boolean live) {
        this.mode = mode;
        this.text = new EditText(initial, COMMAND_MAXIMUM_LENGTH, "");
        this.text.setAcceptance(next -> !live || ConsoleCommandRegistry.isCommand(next) ||
                                        next.getBytes(StandardCharsets.UTF_8).length <= CHAT_MAXIMUM_BYTES);

        InputMethod.setTextInput(true);
    }

    /**
     * Closes the prompt and returns its line.
     *
     * @return the typed line, empty while closed
     */
    @NotNull String take() {
        EditText line = this.text;

        this.text = null;

        InputMethod.setTextInput(false);

        return line == null ? "" : line.getText();
    }

    /**
     * Types a character under the limits of {@link #open}.
     *
     * @param codePoint            the Unicode code point
     * @param hostTimeMilliseconds the interface clock in milliseconds
     */
    void type(int codePoint, long hostTimeMilliseconds) {
        EditText line = this.text;

        if (line == null || codePoint < MINIMUM_INPUT_CODE_POINT) {
            return;
        }

        // A refused character rejects the pending IME insertion.
        if (!line.type(codePoint, hostTimeMilliseconds)) {
            InputMethod.rejectInsertion();
        }
    }

    /**
     * Applies a key press or repeat to the open line: Backspace and Delete, and with the caret keys on Left, Right, Home and End, which extend
     * the selection while Shift is held. While the input method shows a composition ({@link CompositionState#isComposing}), the caret keys go to
     * the input method: the line takes them and leaves its caret. The line holds a key it takes ({@link #isHoldingKey}).
     *
     * @param key                  the key
     * @param modifiers            the modifier mask ({@link KeyModifier#getMask()} bits)
     * @param hostTimeMilliseconds the interface clock in milliseconds
     * @return {@code true} if the open line took the key, {@code false} otherwise
     */
    boolean pressKey(@NotNull Key key, int modifiers, long hostTimeMilliseconds) {
        EditText line = this.text;
        TextEditKey editing = switch (key) {
            case BACKSPACE -> TextEditKey.BACKSPACE;
            case DELETE -> TextEditKey.DELETE;
            case LEFT -> TextEditKey.LEFT;
            case RIGHT -> TextEditKey.RIGHT;
            case HOME -> TextEditKey.HOME;
            case END -> TextEditKey.END;
            default -> null;
        };

        if (line == null || editing == null) {
            return false;
        }

        boolean caretKey = editing != TextEditKey.BACKSPACE && editing != TextEditKey.DELETE;

        if (caretKey && !this.caretKeys) {
            return false;
        }

        if (!caretKey || !this.composition.isComposing()) {
            line.press(editing, KeyModifier.SHIFT.isIn(modifiers), hostTimeMilliseconds);
        }

        this.heldKeys.add(key);

        return true;
    }

    /**
     * Ends the line's hold of a key ({@link #isHoldingKey}), at the key's release or its next press.
     *
     * @param key the key
     */
    void releaseKey(@NotNull Key key) {
        this.heldKeys.remove(key);
    }

    /**
     * Applies an edit operation (select all, cut, copy, paste, undo, redo) with a clipboard.
     *
     * @param operation            the operation
     * @param clipboard            the clipboard (the window's system clipboard in the client)
     * @param hostTimeMilliseconds the interface clock in milliseconds
     */
    void apply(@NotNull TextEditOperation operation, @NotNull TextClipboard clipboard, long hostTimeMilliseconds) {
        if (this.text != null) {
            this.text.apply(operation, clipboard, hostTimeMilliseconds);
        }
    }

    /**
     * Closes the prompt without taking its line.
     */
    void close() {
        this.text = null;

        InputMethod.setTextInput(false);
    }
}
