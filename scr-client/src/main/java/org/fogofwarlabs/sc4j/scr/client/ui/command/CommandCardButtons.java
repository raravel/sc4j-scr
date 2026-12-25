package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.TargetingMode;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandDisplay;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonDefinition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntPredicate;

/**
 * Shows the native command card as engine {@link CommandButton}s. {@link #update} reads the card's slots after its refresh and, when a slot shows
 * another button, state or button string ({@link HotkeyProfile#getButtonString}), creates the button of each shown slot again: in the cell of the
 * slot ({@link CommandCard#COLUMNS} to a row), with the visible text of its button string as label ({@link StatText#toButtonText}), the hotkey of
 * the string's first character ({@link #findHotkey}) and enabled while the slot is enabled; its action presses the slot through the command
 * input ({@link CommandInput#pressSlot}), and a mouse press of a slot runs it ({@link #pressButton}). A slot whose control is not shown has no
 * button.
 * <p>
 * The hotkeys of the enabled buttons are bound in slot order, so a key finds the first enabled slot with its hotkey ({@link #findSlot}): the same
 * letter key or Escape, or the same character in either case. Shift queues the command; a key with Control or Alt finds none.
 */
public final class CommandCardButtons {
    /**
     * The slot of a hotkey that presses no button.
     */
    public static final int NO_SLOT = -1;

    /**
     * The first character of the button string of a button that Escape presses.
     */
    private static final char ESCAPE_CHARACTER = 27;
    /**
     * The modifiers a hotkey compares: with Control or Alt held a key presses no button.
     */
    private static final int COMPARED_MODIFIERS = KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask();

    /**
     * Presses one slot of the card through the command input, as a mouse press of the slot's button.
     */
    private static final class SlotAction implements CommandAction {
        private final @NotNull CommandInput input;
        private final int slot;

        /**
         * Creates a {@link SlotAction} instance.
         *
         * @param input the command input that presses the slot
         * @param slot  the slot from {@code 0} through {@code 8}
         */
        private SlotAction(@NotNull CommandInput input, int slot) {
            this.input = input;
            this.slot  = slot;
        }

        /**
         * A slot action needs no target.
         *
         * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
         */
        @Override
        public boolean isTargeted() {
            return false;
        }

        /**
         * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
         * refuses the target, it keeps waiting for another.
         * <p>
         * A slot action presses its slot through the command input and always returns {@code true}.
         *
         * @param issuer the issuer with the local player, the selection and the command sink
         * @param target the target the player pointed at, or {@code null} for an action without a target
         * @param queued whether the commands queue after the units' current orders
         * @return {@code true} if the action took the target or ran without one, {@code false} if it refused the target
         */
        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            this.input.pressSlot(this.slot, queued);

            return true;
        }
    }

    /**
     * Finds the hotkey of a button string's first character, or of a typed character: Escape for the escape character, the letter key for a
     * character whose lower case is a Latin letter, so that letters go by key position whatever the keyboard layout types, else the character
     * the key types (a letter in either case).
     *
     * @param character the character
     * @return the hotkey without modifiers, or {@code null} for another control character or a surrogate
     */
    public static @Nullable Hotkey findHotkey(char character) {
        if (character == ESCAPE_CHARACTER) {
            return Hotkey.of(Key.ESCAPE);
        }

        char lowerCase = Character.toLowerCase(character);

        if (lowerCase >= 'a' && lowerCase <= 'z') {
            return Hotkey.of(Key.ofLetter(lowerCase));
        }

        if (Character.isISOControl(character) || Character.isSurrogate(character)) {
            return null;
        }

        return Hotkey.ofCharacter(character, 0);
    }

    /**
     * Returns the slot of a button's cell.
     *
     * @param button a button of the card
     * @return the slot from {@code 0} through {@code 8}
     */
    private static int getSlot(@NotNull CommandButton button) {
        return button.getRow() * CommandCard.COLUMNS + button.getColumn();
    }


    private final @NotNull ConsoleModel console;
    private final @NotNull CommandIssuer issuer;

    private final @NotNull SlotAction @NotNull [] actions;

    private final @Nullable ButtonDefinition @NotNull [] slotButtons;
    private final int @NotNull [] slotStates;
    private final @Nullable String @NotNull [] slotStrings;

    private final @NotNull KeyBindingTable<CommandButton> hotkeys;
    private @NotNull List<@NotNull CommandButton> buttons;
    private @Nullable CommandDisplay display;

    /**
     * Creates a {@link CommandCardButtons} instance without buttons.
     *
     * @param console the console whose command card the buttons show
     * @param issuer  the issuer the button actions run with: the local player, the selection and the command sink
     * @param input   the command input that presses the slots
     */
    public CommandCardButtons(@NotNull ConsoleModel console, @NotNull CommandIssuer issuer, @NotNull CommandInput input) {
        this.console = console;
        this.issuer  = issuer;

        this.actions = new SlotAction[CommandCard.SLOT_COUNT];

        this.slotButtons = new ButtonDefinition[CommandCard.SLOT_COUNT];
        this.slotStates  = new int[CommandCard.SLOT_COUNT];
        this.slotStrings = new String[CommandCard.SLOT_COUNT];

        this.hotkeys = new KeyBindingTable<>(COMPARED_MODIFIERS);
        this.buttons = List.of();
        this.display = null;

        for (int slot = 0; slot < this.actions.length; slot++) {
            this.actions[slot] = new SlotAction(input, slot);
        }
    }

    /**
     * @return the buttons of the shown slots in slot order, as of the last update
     */
    public @NotNull List<@NotNull CommandButton> getButtons() {
        return this.buttons;
    }

    /**
     * Reads the slots of the card as its last refresh left them, creates the buttons again when a slot shows another button, state or button
     * string, and shows them on a command display when they changed or the display is another than the last one. A slot whose control is not
     * shown, as a console placement hides it, shows no button: it is not pressed and its hotkey is left to the next slot that has it.
     *
     * @param profile    the active hotkey profile, which supplies the button strings
     * @param shownSlots whether the control of a slot, from {@code 0} through {@code 8}, is shown
     * @param display    the display that shows the buttons, or {@code null} for none
     */
    public void update(@NotNull HotkeyProfile profile, @NotNull IntPredicate shownSlots, @Nullable CommandDisplay display) {
        boolean changed = this.readSlots(profile, shownSlots);

        if (changed) {
            this.createButtons();
        }

        if (display != null && (changed || display != this.display)) {
            display.setButtons(this.buttons);
        }

        this.display = display;
    }

    /**
     * Presses the button of a slot with the mouse: runs the action of the enabled button of the last update in the slot's cell, which presses
     * the slot through the command input ({@link CommandInput#pressSlot(int, boolean)}).
     *
     * @param slot   the slot from {@code 0} through {@code 8}
     * @param queued whether the command is queued (Shift)
     * @return {@code true} if the slot shows an enabled button, which ran, {@code false} otherwise
     */
    public boolean pressButton(int slot, boolean queued) {
        for (CommandButton button : this.buttons) {
            if (getSlot(button) == slot) {
                return button.isEnabled() && button.getAction().issue(this.issuer, null, queued);
            }
        }

        return false;
    }

    /**
     * Finds the slot a hotkey presses: the first enabled slot of the last update whose button has the hotkey, Shift aside.
     *
     * @param hotkey the pressed key or the typed character, with the held modifiers
     * @return the slot, or {@link #NO_SLOT} if no enabled button has the hotkey or Control or Alt is held
     */
    public int findSlot(@NotNull Hotkey hotkey) {
        KeyBinding<CommandButton> binding = this.hotkeys.find(hotkey);

        return binding != null ? getSlot(binding.getAction()) : NO_SLOT;
    }

    /**
     * Reads the button, the state and the button string of each slot of the card; a slot whose control is not shown reads as a slot without a
     * button.
     *
     * @param profile    the active hotkey profile, which supplies the button strings
     * @param shownSlots whether the control of a slot is shown
     * @return {@code true} if a slot changed since the last read, {@code false} otherwise
     */
    private boolean readSlots(@NotNull HotkeyProfile profile, @NotNull IntPredicate shownSlots) {
        CommandCard card = this.console.getCommandCard();
        ScrGameView view = this.console.getView();
        boolean changed = false;

        for (int slot = 0; slot < CommandCard.SLOT_COUNT; slot++) {
            ButtonDefinition button = shownSlots.test(slot) ? card.getButton(slot) : null;
            int state = card.getState(slot);
            String string = button != null ? profile.getButtonString(view, button) : null;

            if (button == this.slotButtons[slot] && state == this.slotStates[slot] && Objects.equals(string, this.slotStrings[slot])) {
                continue;
            }

            this.slotButtons[slot] = button;
            this.slotStates[slot]  = state;
            this.slotStrings[slot] = string;

            changed = true;
        }

        return changed;
    }

    /**
     * Creates the buttons of the shown slots and binds the hotkeys of the enabled ones in slot order in place of the bindings of the replaced
     * buttons.
     */
    private void createButtons() {
        List<CommandButton> created = new ArrayList<>(CommandCard.SLOT_COUNT);

        for (KeyBinding<CommandButton> replaced : List.copyOf(this.hotkeys.getBindings())) {
            this.hotkeys.unbind(replaced.getHotkey());
        }

        for (int slot = 0; slot < CommandCard.SLOT_COUNT; slot++) {
            String string = this.slotStrings[slot];

            if (string == null) {
                continue;
            }

            boolean enabled = this.slotStates[slot] == CommandCard.ENABLED;
            Hotkey hotkey = string.isEmpty() ? null : findHotkey(string.charAt(0));
            CommandButton shown = CommandButton.builder(StatText.toButtonText(string), this.actions[slot])
                                               .setHotkey(hotkey)
                                               .setCell(slot % CommandCard.COLUMNS, slot / CommandCard.COLUMNS)
                                               .setEnabled(enabled)
                                               .build();

            // A later slot with the same hotkey leaves the first one bound.
            if (hotkey != null && enabled && this.hotkeys.find(hotkey) == null) {
                this.hotkeys.bind(hotkey, shown, false);
            }

            created.add(shown);
        }

        this.buttons = List.copyOf(created);
    }
}
