package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonDefinition;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonSetTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Retains the game's button set overrides installed by EUD emulation or by a game plugin. An aborted commit or the end of the game restores the
 * default sets. Button conditions and actions are held as their native function addresses. Every replacement, restoration and snapshot read
 * increases the revision ({@link #getRevision()}).
 */
public final class HostButtonSets {
    /**
     * The number of button sets.
     */
    public static final int SET_COUNT = 250;

    /**
     * The mask of a WORD value.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The mask of a BYTE value.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The state snapshot value of a set without buttons, or of a set whose button array no earlier set shares.
     */
    private static final int NO_SET = -1;
    /**
     * The largest button array a state snapshot may hold.
     */
    private static final int MAXIMUM_SNAPSHOT_LENGTH = 0x10000;

    /**
     * Holds a host button's placement, condition, action and tooltip strings. A button may carry its own texts instead of its {@code stat_txt}
     * strings: the enabled text in the {@code stat_txt} button string format (hotkey character, button kind character, then the text) and the
     * disabled text as plain text; both may hold line breaks and the text colour control characters.
     */
    public static final class Button {
        private final int position;
        private final int icon;

        private final long condition;
        private final int conditionValue;

        private final long action;
        private final int actionValue;

        private final int enabledString;
        private final int disabledString;
        private final @Nullable String enabledText;
        private final @Nullable String disabledText;

        /**
         * Creates a {@link Button} instance with truncated WORD and BYTE values and the {@code stat_txt} strings.
         *
         * @param position       the position WORD
         * @param icon           the icon WORD
         * @param condition      the condition function address, {@code 0} for none
         * @param conditionValue the condition value BYTE
         * @param action         the action function address, {@code 0} for none
         * @param actionValue    the action value WORD
         * @param enabledString  the enabled string WORD
         * @param disabledString the disabled string WORD
         */
        public Button(int position, int icon,
                      long condition, int conditionValue,
                      long action, int actionValue,
                      int enabledString, int disabledString) {
            this(position, icon, condition, conditionValue, action, actionValue, enabledString, disabledString, null, null);
        }

        /**
         * Creates a {@link Button} instance with truncated WORD and BYTE values and texts that replace its {@code stat_txt} strings.
         *
         * @param position       the position WORD
         * @param icon           the icon WORD
         * @param condition      the condition function address, {@code 0} for none
         * @param conditionValue the condition value BYTE
         * @param action         the action function address, {@code 0} for none
         * @param actionValue    the action value WORD
         * @param enabledString  the enabled string WORD
         * @param disabledString the disabled string WORD
         * @param enabledText    the enabled button string (hotkey, kind, text), or {@code null} for the enabled string
         * @param disabledText   the disabled text, or {@code null} for the disabled string
         */
        public Button(int position, int icon,
                      long condition, int conditionValue,
                      long action, int actionValue,
                      int enabledString, int disabledString,
                      @Nullable String enabledText, @Nullable String disabledText) {
            this.position = position & WORD_MASK;
            this.icon     = icon & WORD_MASK;

            this.condition      = condition;
            this.conditionValue = conditionValue & BYTE_MASK;

            this.action      = action;
            this.actionValue = actionValue & WORD_MASK;

            this.enabledString  = enabledString & WORD_MASK;
            this.disabledString = disabledString & WORD_MASK;
            this.enabledText    = enabledText;
            this.disabledText   = disabledText;
        }

        /**
         * @return the position WORD
         */
        public int getPosition() {
            return this.position;
        }

        /**
         * @return the icon WORD
         */
        public int getIcon() {
            return this.icon;
        }

        /**
         * @return the condition function address, {@code 0} for none
         */
        public long getCondition() {
            return this.condition;
        }

        /**
         * @return the condition value BYTE
         */
        public int getConditionValue() {
            return this.conditionValue;
        }

        /**
         * @return the action function address, {@code 0} for none
         */
        public long getAction() {
            return this.action;
        }

        /**
         * @return the action value WORD
         */
        public int getActionValue() {
            return this.actionValue;
        }

        /**
         * @return the enabled string WORD
         */
        public int getEnabledString() {
            return this.enabledString;
        }

        /**
         * @return the disabled string WORD
         */
        public int getDisabledString() {
            return this.disabledString;
        }

        /**
         * @return the enabled button string (hotkey, kind, text) that replaces the enabled string, or {@code null} for the enabled string
         */
        public @Nullable String getEnabledText() {
            return this.enabledText;
        }

        /**
         * @return the disabled text that replaces the disabled string, or {@code null} for the disabled string
         */
        public @Nullable String getDisabledText() {
            return this.disabledText;
        }
    }

    /**
     * Converts the default button set table ({@link ButtonSetTable}) to the buttons of a game's table: the condition and action functions as
     * their addresses, the strings as their ids. The sets that share an array there share one converted array.
     *
     * @return the converted arrays by set, each new
     */
    public static @NotNull Button @NotNull [] @NotNull [] createDefaultButtons() {
        Button[][] converted = new Button[SET_COUNT][];
        Map<ButtonDefinition[], Button[]> arrays = new IdentityHashMap<>();

        for (int set = 0; set < SET_COUNT; set++) {
            converted[set] = arrays.computeIfAbsent(ButtonSetTable.getButtons(set), buttons -> {
                Button[] array = new Button[buttons.length];

                for (int index = 0; index < buttons.length; index++) {
                    ButtonDefinition button = buttons[index];

                    array[index] = new Button(button.getPosition(), button.getIcon(),
                                              button.getCondition().getNativeAddress(), button.getConditionValue(),
                                              button.getAction().getNativeAddress(), button.getActionValue(),
                                              button.getEnabledString(), button.getDisabledString());
                }

                return array;
            });
        }

        return converted;
    }


    private final int @NotNull [] counts;
    private final @NotNull Button @NotNull [] @Nullable [] buttons;
    private final int @NotNull [] connected;

    private boolean replaced;
    private int revision;

    /**
     * Creates a {@link HostButtonSets} instance with empty override storage.
     */
    public HostButtonSets() {
        this.counts    = new int[SET_COUNT];
        this.buttons   = new Button[SET_COUNT][];
        this.connected = new int[SET_COUNT];

        this.replaced = false;
        this.revision = 0;
    }

    /**
     * @return {@code true} if a commit replaced the default sets, {@code false} otherwise
     */
    public boolean isReplaced() {
        return this.replaced;
    }

    /**
     * @return the revision, which grows with every replacement, restoration and snapshot read
     */
    public int getRevision() {
        return this.revision;
    }

    /**
     * @param set the button set from {@code 0} through {@code 249}
     * @return the button count WORD of a replaced table
     * @throws IndexOutOfBoundsException if {@code set} is outside {@code 0} through {@code 249}
     */
    public int getCount(int set) {
        return this.counts[Objects.checkIndex(set, SET_COUNT)];
    }

    /**
     * @param set the button set from {@code 0} through {@code 249}
     * @return the button array of a replaced table (its length is the classic DWORD count), or {@code null} for none
     * @throws IndexOutOfBoundsException if {@code set} is outside {@code 0} through {@code 249}
     */
    public @NotNull Button @Nullable [] getButtons(int set) {
        return this.buttons[Objects.checkIndex(set, SET_COUNT)];
    }

    /**
     * @param set the button set from {@code 0} through {@code 249}
     * @return the connected set WORD of a replaced table
     * @throws IndexOutOfBoundsException if {@code set} is outside {@code 0} through {@code 249}
     */
    public int getConnectedSet(int set) {
        return this.connected[Objects.checkIndex(set, SET_COUNT)];
    }


    /**
     * Replaces one entry; the table counts as replaced from then on.
     *
     * @param set       the button set from {@code 0} through {@code 249}
     * @param count     the button count WORD
     * @param buttons   the button array, or {@code null} for none
     * @param connected the connected set WORD
     * @throws IndexOutOfBoundsException if {@code set} is outside {@code 0} through {@code 249}
     */
    public void replace(int set, int count, @NotNull Button @Nullable [] buttons, int connected) {
        Objects.checkIndex(set, SET_COUNT);

        this.counts[set]    = count & WORD_MASK;
        this.buttons[set]   = buttons;
        this.connected[set] = connected & WORD_MASK;

        this.replaced = true;
        this.revision++;
    }

    /**
     * Restores the default sets: drops every replaced entry and counts as a new revision.
     */
    public void restoreDefaults() {
        this.replaced = false;
        this.revision++;

        Arrays.fill(this.counts, 0);
        Arrays.fill(this.buttons, null);
        Arrays.fill(this.connected, 0);
    }

    /**
     * Writes the table: whether it is replaced, then the count WORD, the connected set WORD and the buttons of every set. A set whose button
     * array an earlier set shares names that set instead of its buttons.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.replaced);
        writer.writeInts(this.counts);
        writer.writeInts(this.connected);

        for (int set = 0; set < SET_COUNT; set++) {
            Button[] setButtons = this.buttons[set];

            if (!writer.writePresence(setButtons)) {
                continue;
            }

            int shared = this.findSharingSet(set);

            writer.writeInt(shared);

            if (shared == NO_SET) {
                writeButtons(writer, setButtons);
            }
        }
    }

    /**
     * Reads the table written by {@link #writeSnapshot} back, replacing the current entries; the restore counts as a new revision.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends, names a set that is not an earlier set with buttons or holds an invalid button array or text
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.replaced = reader.readBoolean();
        reader.readInts(this.counts);
        reader.readInts(this.connected);

        for (int set = 0; set < SET_COUNT; set++) {
            if (!reader.readBoolean()) {
                this.buttons[set] = null;

                continue;
            }

            int shared = reader.readInt();

            if (shared == NO_SET) {
                this.buttons[set] = readButtons(reader);
            } else if (shared >= 0 && shared < set && this.buttons[shared] != null) {
                this.buttons[set] = this.buttons[shared];
            } else {
                throw Exceptions.newIOException("The state snapshot shares the buttons of set {0} with set {1}.", set, shared);
            }
        }

        this.revision++;
    }

    /**
     * Finds the first earlier set that holds the same button array as a set.
     *
     * @param set the set with buttons
     * @return the earlier set, or {@link #NO_SET} for none
     */
    private int findSharingSet(int set) {
        for (int earlier = 0; earlier < set; earlier++) {
            if (this.buttons[earlier] == this.buttons[set]) {
                return earlier;
            }
        }

        return NO_SET;
    }

    /**
     * Writes a button array: its length, then the values and the texts of each button.
     *
     * @param writer  the writer of the snapshot
     * @param buttons the buttons
     */
    private static void writeButtons(@NotNull StateSnapshotWriter writer, @NotNull Button @NotNull [] buttons) {
        writer.writeInt(buttons.length);

        for (Button button : buttons) {
            writer.writeInt(button.position);
            writer.writeInt(button.icon);
            writer.writeLong(button.condition);
            writer.writeInt(button.conditionValue);
            writer.writeLong(button.action);
            writer.writeInt(button.actionValue);
            writer.writeInt(button.enabledString);
            writer.writeInt(button.disabledString);

            if (writer.writePresence(button.enabledText)) {
                writer.writeBytes(button.enabledText.getBytes(StandardCharsets.UTF_8));
            }

            if (writer.writePresence(button.disabledText)) {
                writer.writeBytes(button.disabledText.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * Reads a button array written by {@link #writeButtons}.
     *
     * @param reader the reader of the snapshot
     * @return the created buttons
     * @throws IOException if the snapshot ends or holds an invalid button count or text length
     */
    private static @NotNull Button @NotNull [] readButtons(@NotNull StateSnapshotReader reader) throws IOException {
        int count = reader.readInt();

        if (count < 0 || count > MAXIMUM_SNAPSHOT_LENGTH) {
            throw Exceptions.newIOException("Invalid button count {0} in the state snapshot.", count);
        }

        Button[] buttons = new Button[count];

        for (int index = 0; index < count; index++) {
            int position = reader.readInt();
            int icon = reader.readInt();
            long condition = reader.readLong();
            int conditionValue = reader.readInt();
            long action = reader.readLong();
            int actionValue = reader.readInt();
            int enabledString = reader.readInt();
            int disabledString = reader.readInt();
            byte[] enabledText = reader.readBoolean() ? reader.readByteArray() : null;
            byte[] disabledText = reader.readBoolean() ? reader.readByteArray() : null;

            buttons[index] = new Button(position, icon,
                                        condition, conditionValue,
                                        action, actionValue,
                                        enabledString, disabledString,
                                        enabledText == null ? null : new String(enabledText, StandardCharsets.UTF_8),
                                        disabledText == null ? null : new String(disabledText, StandardCharsets.UTF_8));
        }

        return buttons;
    }
}
