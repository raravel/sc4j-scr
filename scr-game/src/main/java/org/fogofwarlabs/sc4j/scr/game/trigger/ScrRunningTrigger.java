package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Retains one player's mutable execution flags and action cursor independently of its definition.
 * <p>
 * An action's started bit ({@link TriggerFlags#ACTION_STARTED}), which the Wait action sets when it starts a wait and clears when it resumes,
 * belongs to this execution. Bit {@code index} of {@link #startedActions} holds that bit of action {@code index}, initialized from the record.
 * <p>
 * The 2400 record bytes are also the memory of the classic trigger node that the EUD emulation shows for this execution, so {@link #readByte} and
 * {@link #writeByte} serve them: the execution flags DWORD, the action cursor and the started bits come from the execution state,
 * every other byte from the record, and a write replaces the affected condition, action or owner selector of this execution only.
 * <p>
 * The execution is the engine {@link RunningTrigger} of its record over the native state, for the player it is bound to ({@link #bind}): the
 * owner of the trigger list that holds it, or the player whose trigger walk runs it. Running actions is
 * {@link TriggerFlags#EXECUTION_ACTIONS_RUNNING}, the action index is the action cursor, waiting is the started bit of the action at the cursor,
 * the wait is that player's wait in the trigger globals ({@link ScrTriggerContext#getWait(int)}: its waiting byte and its wait DWORD in
 * milliseconds, which the trigger updates count down by their frame duration), shared by every execution of the player, repeating is
 * {@link TriggerFlags#EXECUTION_PRESERVE} and done is {@link TriggerFlags#EXECUTION_DISABLED}, the flag with which the trigger walk skips an
 * executed record that does not preserve. Its trigger ({@link #getTrigger()}) reads the conditions and actions of the execution's current
 * definition on every run, so the record writes of the EUD emulation take effect. The engine hashes and snapshots nothing of it; its hash and
 * save are SC:R's own.
 */
public final class ScrRunningTrigger implements RunningTrigger {
    /**
     * The mask of the low BYTE.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The multiplier that combines the fields of {@link #computeStateHash(int)}.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Holds the conditions and actions of an execution: those of its current definition, read on every call.
     */
    private final class ExecutionRecords implements TriggerRecords {
        /**
         * @return the number of conditions
         */
        @Override
        public int getConditionCount() {
            return ScrRunningTrigger.this.definition.getConditionCount();
        }

        /**
         * Returns a condition.
         * <p>
         * Serves each of the {@code 16} conditions of the record, also those from the count on.
         *
         * @param index the condition index, {@code 0} up to {@code 15}
         * @return the condition
         * @throws IndexOutOfBoundsException if the index is out of range
         */
        @Override
        public @NotNull TriggerCondition getCondition(int index) {
            return ScrRunningTrigger.this.definition.getCondition(index);
        }

        /**
         * @return the number of actions
         */
        @Override
        public int getActionCount() {
            return ScrRunningTrigger.this.definition.getActionCount();
        }

        /**
         * Returns an action.
         * <p>
         * Serves each of the {@code 64} actions of the record, also those from the count on.
         *
         * @param index the action index, {@code 0} up to {@code 63}
         * @return the action
         * @throws IndexOutOfBoundsException if the index is out of range
         */
        @Override
        public @NotNull TriggerAction getAction(int index) {
            return ScrRunningTrigger.this.definition.getAction(index);
        }
    }

    /**
     * Collects the started bits of a definition's actions.
     *
     * @param definition the record definition
     * @return bit {@code index} set for every action whose started bit is set
     */
    static long collectStartedActions(@NotNull TriggerDefinition definition) {
        long startedActions = 0;

        for (int index = 0; index < TriggerRecordCodec.ACTION_COUNT; index++) {
            if ((definition.getAction(index).getFlags() & TriggerFlags.ACTION_STARTED) != 0) {
                startedActions |= 1L << index;
            }
        }

        return startedActions;
    }

    /**
     * Takes the started bit of one action from its flags byte.
     *
     * @param startedActions the started bits
     * @param index          the action index
     * @param flags          the action flags byte
     * @return the started bits with bit {@code index} set if the flags hold {@link TriggerFlags#ACTION_STARTED}, cleared otherwise
     */
    static long updateStartedAction(long startedActions, int index, int flags) {
        return (flags & TriggerFlags.ACTION_STARTED) != 0 ? startedActions | 1L << index : startedActions & ~(1L << index);
    }

    /**
     * Tests whether a record offset is the flags byte of an action, which holds the action's started bit.
     *
     * @param offset the record offset
     * @return {@code true} if the offset is the flags byte of an action, {@code false} otherwise
     */
    private static boolean isActionFlagsByte(int offset) {
        return offset >= TriggerRecordCodec.ACTIONS_OFFSET && offset < TriggerRecordCodec.FLAGS_OFFSET &&
               (offset - TriggerRecordCodec.ACTIONS_OFFSET) % TriggerRecordCodec.ACTION_SIZE == TriggerRecordCodec.ACTION_FLAGS_FIELD;
    }

    /**
     * Tests whether a record offset holds execution state: a byte of the execution flags DWORD, the action cursor or the flags byte of an action,
     * which holds the action's started bit.
     *
     * @param offset the record offset
     * @return {@code true} if the byte holds execution state, {@code false} otherwise
     */
    private static boolean isExecutionStateByte(int offset) {
        return offset >= TriggerRecordCodec.FLAGS_OFFSET && offset < TriggerRecordCodec.OWNERS_OFFSET ||
               offset == TriggerRecordCodec.ACTION_INDEX_OFFSET || isActionFlagsByte(offset);
    }

    @NotNull TriggerDefinition definition;
    int executionFlags;
    int currentActionIndex;
    long startedActions;

    /**
     * The trigger context the execution is bound to ({@link #bind}), {@code null} before.
     */
    private @Nullable ScrTriggerContext context;
    /**
     * The player the execution runs for: the owner of the trigger list that holds it, or the player whose trigger walk ran it last.
     */
    private int player;
    /**
     * The engine trigger of the execution for {@link #player}, created at the first {@link #getTrigger()} after the player changed.
     */
    private @Nullable Trigger trigger;

    /**
     * The record bytes, or {@code null} for an execution created without them (exported on the first write).
     */
    private byte @Nullable [] recordBytes;
    /**
     * Whether a write changed {@link #recordBytes}, which the caller may have supplied ({@link #setRecordBytes}).
     */
    private boolean recordBytesWritten;

    /**
     * The hash of the written {@link #recordBytes} ({@link #computeStateHash}), current while {@link #recordHashCurrent} is set.
     */
    private int recordHash;
    /**
     * Whether {@link #recordHash} holds the hash of {@link #recordBytes}, until the next write or snapshot read.
     */
    private boolean recordHashCurrent;

    /**
     * Creates a {@link ScrRunningTrigger} instance whose started bits come from the definition's action flags.
     *
     * @param definition         the record definition
     * @param executionFlags     the execution flags DWORD
     * @param currentActionIndex the action cursor
     */
    ScrRunningTrigger(@NotNull TriggerDefinition definition, int executionFlags, int currentActionIndex) {
        this(definition, executionFlags, currentActionIndex, collectStartedActions(definition));
    }

    /**
     * Creates a {@link ScrRunningTrigger} instance.
     *
     * @param definition         the record definition
     * @param executionFlags     the execution flags DWORD
     * @param currentActionIndex the action cursor
     * @param startedActions     the started bits, bit {@code index} for action {@code index}
     */
    ScrRunningTrigger(@NotNull TriggerDefinition definition, int executionFlags, int currentActionIndex, long startedActions) {
        this.definition         = definition;
        this.executionFlags     = executionFlags;
        this.currentActionIndex = currentActionIndex;
        this.startedActions     = startedActions;

        this.context = null;
        this.player  = 0;
        this.trigger = null;

        this.recordBytes        = null;
        this.recordBytesWritten = false;

        this.recordHash        = 0;
        this.recordHashCurrent = false;
    }

    /**
     * @return the trigger
     * @throws IllegalStateException if the execution is bound to no trigger context
     */
    @Override
    public @NotNull Trigger getTrigger() {
        this.requireContext();

        Trigger current = this.trigger;

        if (current == null) {
            current      = new Trigger.Builder().addPlayer(this.player).setRecords(new ExecutionRecords()).build();
            this.trigger = current;
        }

        return current;
    }

    /**
     * @return the player the trigger runs for
     * @throws IllegalStateException if the execution is bound to no trigger context or the game has no such player
     */
    @Override
    public @NotNull Player getPlayer() {
        Game game = this.requireContext().getGame();

        if (this.player >= game.getPlayerCount()) {
            throw Exceptions.newIllegalStateException("The game has no trigger player {0}.", this.player);
        }

        return game.getPlayer(this.player);
    }

    /**
     * @return {@code true} if the actions run and the next run resumes at the action index, {@code false} if the next run tests the conditions
     */
    @Override
    public boolean isRunningActions() {
        return (this.executionFlags & TriggerFlags.EXECUTION_ACTIONS_RUNNING) != 0;
    }

    /**
     * Sets whether the conditions of the trigger held and its actions run until the last one finished.
     *
     * @param runningActions whether the actions run
     */
    @Override
    public void setRunningActions(boolean runningActions) {
        this.executionFlags = runningActions ? this.executionFlags | TriggerFlags.EXECUTION_ACTIONS_RUNNING
                                             : this.executionFlags & ~TriggerFlags.EXECUTION_ACTIONS_RUNNING;
    }

    /**
     * @return the index of the action the next run resumes at, {@code 0} while the actions do not run
     */
    @Override
    public int getActionIndex() {
        return this.currentActionIndex;
    }

    /**
     * Sets the index of the action the next run resumes at.
     *
     * @param actionIndex the action index, {@code 0} while the actions do not run
     */
    @Override
    public void setActionIndex(int actionIndex) {
        this.currentActionIndex = actionIndex & BYTE_MASK;
    }

    /**
     * @return {@code true} if a wait action of the trigger started a wait and waits for it to end, {@code false} otherwise
     */
    @Override
    public boolean isWaiting() {
        int cursor = this.currentActionIndex;

        return cursor < TriggerRecordCodec.ACTION_COUNT && (this.startedActions & 1L << cursor) != 0;
    }

    /**
     * Sets whether a wait action of the trigger started a wait and waits for it to end.
     *
     * @param waiting whether the wait action waits
     */
    @Override
    public void setWaiting(boolean waiting) {
        int cursor = this.currentActionIndex;

        if (cursor < TriggerRecordCodec.ACTION_COUNT) {
            this.startedActions = updateStartedAction(this.startedActions, cursor, waiting ? TriggerFlags.ACTION_STARTED : 0);
        }
    }

    /**
     * Returns the wait the wait actions of the trigger start and wait for: the trigger's own or one shared by a wider owner. The same wait is
     * returned on every call.
     *
     * @return the wait
     * @throws IllegalStateException if the execution is bound to no trigger context
     */
    @Override
    public @NotNull TriggerWait getWait() {
        return this.requireContext().getWait(this.player);
    }

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if it is done after one run
     */
    @Override
    public boolean isRepeating() {
        return (this.executionFlags & TriggerFlags.EXECUTION_PRESERVE) != 0;
    }

    /**
     * Sets whether the trigger runs again each time its conditions hold.
     *
     * @param repeating whether the trigger repeats
     */
    @Override
    public void setRepeating(boolean repeating) {
        this.executionFlags = repeating ? this.executionFlags | TriggerFlags.EXECUTION_PRESERVE
                                        : this.executionFlags & ~TriggerFlags.EXECUTION_PRESERVE;
    }

    /**
     * @return {@code true} if the trigger ran and does not repeat, {@code false} otherwise
     */
    @Override
    public boolean isDone() {
        return (this.executionFlags & TriggerFlags.EXECUTION_DISABLED) != 0;
    }

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    @Override
    public void setDone(boolean done) {
        this.executionFlags = done ? this.executionFlags | TriggerFlags.EXECUTION_DISABLED
                                   : this.executionFlags & ~TriggerFlags.EXECUTION_DISABLED;
    }

    /**
     * Sets the record bytes this execution shows and changes in place.
     *
     * @param recordBytes the 2400 record bytes, matching {@link #definition}
     */
    void setRecordBytes(byte @NotNull [] recordBytes) {
        this.recordBytes       = recordBytes;
        this.recordHashCurrent = false;
    }

    /**
     * @return {@code true} if a write changed the record bytes, so {@link #definition} is decoded from the changed bytes, {@code false} otherwise
     */
    boolean isRecordBytesWritten() {
        return this.recordBytesWritten;
    }


    /**
     * Binds the execution to the trigger context of its game and the player it runs for: the owner of the trigger list that holds it when the
     * list is built, and the player whose trigger walk runs it each time a walk runs it. Bound to another player, it has a new engine trigger
     * ({@link #getTrigger()}).
     *
     * @param context the trigger context
     * @param player  the player the execution runs for
     */
    void bind(@NotNull ScrTriggerContext context, int player) {
        this.context = context;

        if (this.player != player) {
            this.player  = player;
            this.trigger = null;
        }
    }

    /**
     * Starts this execution over for another record, as a new execution with these values would be.
     *
     * @param definition         the record definition
     * @param executionFlags     the execution flags DWORD
     * @param currentActionIndex the action cursor
     * @param startedActions     the started bits, bit {@code index} for action {@code index}
     */
    void reset(@NotNull TriggerDefinition definition, int executionFlags, int currentActionIndex, long startedActions) {
        this.definition         = definition;
        this.executionFlags     = executionFlags;
        this.currentActionIndex = currentActionIndex;
        this.startedActions     = startedActions;

        this.recordBytes        = null;
        this.recordBytesWritten = false;

        this.recordHashCurrent = false;
    }

    /**
     * Reads a byte of the node memory.
     *
     * @param offset the record offset, below {@link TriggerRecordCodec#RECORD_SIZE}
     * @return the unsigned byte the node memory shows
     */
    int readByte(int offset) {
        if (this.recordBytes == null || isExecutionStateByte(offset)) {
            return TriggerRecordCodec.readByte(this, offset);
        }

        return this.recordBytes[offset] & BYTE_MASK;
    }

    /**
     * Stores a byte of the node memory into this execution.
     *
     * @param offset the record offset, below {@link TriggerRecordCodec#RECORD_SIZE}
     * @param value  the byte in the low eight bits
     */
    void writeByte(int offset, int value) {
        byte[] bytes = this.getWritableRecordBytes();

        bytes[offset] = (byte) value;

        if (offset < TriggerRecordCodec.ACTIONS_OFFSET) {
            int index = offset / TriggerRecordCodec.CONDITION_SIZE;
            int position = index * TriggerRecordCodec.CONDITION_SIZE;

            this.definition = this.definition.withCondition(index, TriggerRecordCodec.decodeCondition(bytes, position));
        } else if (offset < TriggerRecordCodec.FLAGS_OFFSET) {
            int index = (offset - TriggerRecordCodec.ACTIONS_OFFSET) / TriggerRecordCodec.ACTION_SIZE;
            int position = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

            this.definition = this.definition.withAction(index, TriggerRecordCodec.decodeAction(bytes, position));

            if (isActionFlagsByte(offset)) {
                this.startedActions = updateStartedAction(this.startedActions, index, value);
            }
        } else if (offset < TriggerRecordCodec.OWNERS_OFFSET) {
            int shift = (offset - TriggerRecordCodec.FLAGS_OFFSET) * Byte.SIZE;

            this.executionFlags = LittleEndianUtils.replaceByte(this.executionFlags, shift, value);
        } else if (offset < TriggerRecordCodec.ACTION_INDEX_OFFSET) {
            this.definition = this.definition.withOwnerSelector(offset - TriggerRecordCodec.OWNERS_OFFSET, value);
        } else {
            this.currentActionIndex = value & BYTE_MASK;
        }
    }

    /**
     * Stores four consecutive bytes of the node memory with the effect of four {@link #writeByte} calls in address order:
     * the bytes are stored first and each condition and action they touch is decoded once from the final bytes.
     *
     * @param offset the record offset of the first byte, with four bytes inside the record
     * @param value  the bytes, little-endian
     */
    void writeDword(int offset, int value) {
        byte[] bytes = this.getWritableRecordBytes();
        int changedConditions = 0;
        long changedActions = 0;

        for (int index = 0; index < Integer.BYTES; index++) {
            int position = offset + index;
            int part = value >>> (index * Byte.SIZE);

            bytes[position] = (byte) part;

            if (position < TriggerRecordCodec.ACTIONS_OFFSET) {
                changedConditions |= 1 << (position / TriggerRecordCodec.CONDITION_SIZE);
            } else if (position < TriggerRecordCodec.FLAGS_OFFSET) {
                int action = (position - TriggerRecordCodec.ACTIONS_OFFSET) / TriggerRecordCodec.ACTION_SIZE;

                changedActions |= 1L << action;

                if (isActionFlagsByte(position)) {
                    this.startedActions = updateStartedAction(this.startedActions, action, part);
                }
            } else if (position < TriggerRecordCodec.OWNERS_OFFSET) {
                int shift = (position - TriggerRecordCodec.FLAGS_OFFSET) * Byte.SIZE;

                this.executionFlags = LittleEndianUtils.replaceByte(this.executionFlags, shift, part);
            } else if (position < TriggerRecordCodec.ACTION_INDEX_OFFSET) {
                this.definition = this.definition.withOwnerSelector(position - TriggerRecordCodec.OWNERS_OFFSET, part);
            } else {
                this.currentActionIndex = part & BYTE_MASK;
            }
        }

        for (int changed = changedConditions; changed != 0; changed &= changed - 1) {
            int index = Integer.numberOfTrailingZeros(changed);
            int position = index * TriggerRecordCodec.CONDITION_SIZE;

            this.definition = this.definition.withCondition(index, TriggerRecordCodec.decodeCondition(bytes, position));
        }

        for (long changed = changedActions; changed != 0; changed &= changed - 1) {
            int index = Long.numberOfTrailingZeros(changed);
            int position = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

            this.definition = this.definition.withAction(index, TriggerRecordCodec.decodeAction(bytes, position));
        }
    }

    /**
     * Writes the execution: the player it runs for, the execution flags, the cursor, the started bits, whether it keeps record bytes, then the
     * kept record bytes, from which its definition is decoded, or else its record bytes with the execution state
     * ({@link TriggerRecordCodec#exportRecord}), and whether a write changed the kept record bytes.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.player);
        writer.writeInt(this.executionFlags);
        writer.writeInt(this.currentActionIndex);
        writer.writeLong(this.startedActions);

        if (writer.writePresence(this.recordBytes)) {
            writer.writeBytes(this.recordBytes);
        } else {
            writer.writeBytes(TriggerRecordCodec.exportRecord(this));
        }

        writer.writeBoolean(this.recordBytesWritten);
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back into this execution, which stays the execution its trigger list and the classic
     * trigger lists hold. Kept record bytes equal to the written ones stay with the definition decoded from them; other written bytes are
     * decoded again.
     *
     * @param reader  the reader of the snapshot
     * @param scratch the array of {@link TriggerRecordCodec#RECORD_SIZE} bytes that takes the written record bytes, overwritten
     * @throws IOException if the snapshot ends early or holds record bytes of another size
     */
    void readSnapshot(@NotNull StateSnapshotReader reader, byte @NotNull [] scratch) throws IOException {
        int restoredPlayer = reader.readInt();
        int restoredFlags = reader.readInt();
        int restoredActionIndex = reader.readInt();
        long restoredStartedActions = reader.readLong();
        boolean kept = reader.readBoolean();

        reader.readBytes(scratch);

        byte[] keptBytes = null;
        TriggerDefinition restoredDefinition;

        if (kept && this.recordBytes != null && Arrays.equals(this.recordBytes, scratch)) {
            keptBytes          = this.recordBytes;
            restoredDefinition = this.definition;
        } else {
            restoredDefinition = TriggerRecordCodec.decodeDefinition(scratch, 0);

            if (kept) {
                keptBytes = scratch.clone();
            }
        }

        this.reset(restoredDefinition, restoredFlags, restoredActionIndex, restoredStartedActions);

        if (this.player != restoredPlayer) {
            this.player  = restoredPlayer;
            this.trigger = null;
        }

        this.recordBytes        = keptBytes;
        this.recordBytesWritten = reader.readBoolean();
    }

    /**
     * Adds what {@link #writeSnapshot} writes to a diagnostic hash: the definition of this execution, its execution state, the player it runs for,
     * whether it keeps record bytes, whether a write changed them and the written record bytes. Kept record bytes that no write changed are the
     * bytes the definition was decoded from and add only their presence. The hash of the written record bytes is kept until the next write or
     * snapshot read.
     *
     * @param hash the preceding hash
     * @return the hash including this execution
     */
    int computeStateHash(int hash) {
        byte[] bytes = this.recordBytes;

        hash = this.definition.computeStateHash(hash);
        hash = HASH_MULTIPLIER * hash + this.executionFlags;
        hash = HASH_MULTIPLIER * hash + this.currentActionIndex;
        hash = HASH_MULTIPLIER * hash + Long.hashCode(this.startedActions);
        hash = HASH_MULTIPLIER * hash + this.player;
        hash = HASH_MULTIPLIER * hash + (bytes == null ? 0 : 1);
        hash = HASH_MULTIPLIER * hash + (this.recordBytesWritten ? 1 : 0);

        if (bytes == null || !this.recordBytesWritten) {
            return hash;
        }

        if (!this.recordHashCurrent) {
            this.recordHash        = Arrays.hashCode(bytes);
            this.recordHashCurrent = true;
        }

        return HASH_MULTIPLIER * hash + this.recordHash;
    }

    /**
     * Returns the trigger context the execution is bound to.
     *
     * @return the trigger context
     * @throws IllegalStateException if the execution is bound to no trigger context
     */
    private @NotNull ScrTriggerContext requireContext() {
        ScrTriggerContext context = this.context;

        if (context == null) {
            throw Exceptions.newIllegalStateException("The running trigger is bound to no trigger context.");
        }

        return context;
    }

    /**
     * Returns the record bytes a write changes, exported on the first write of an execution created without them.
     *
     * @return the record bytes
     */
    private byte @NotNull [] getWritableRecordBytes() {
        byte[] bytes = this.recordBytes;

        if (bytes == null) {
            bytes            = TriggerRecordCodec.exportRecord(this);
            this.recordBytes = bytes;
        }

        this.recordBytesWritten = true;
        this.recordHashCurrent  = false;

        return bytes;
    }
}
