package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.RepeatTriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks the engine running trigger of a CHK trigger record: its engine trigger records, execution state, waits and snapshot.
 */
final class ScrRunningTriggerTest {
    private static final int OWNER = 0;
    private static final int OTHER_PLAYER = 1;
    private static final int MINERALS = 50;

    private static final int SET_RESOURCES_ACTION = 0;
    private static final int WAIT_ACTION = 1;
    private static final int SET_DEATHS_ACTION = 1;

    private static final int DEATHS_MASK = 0xFF00;
    /**
     * A marker WORD that differs from the mask marker in its high byte only; its low byte is also the high byte of the extension WORD.
     */
    private static final int UNMASKED_MARKER = TriggerRecordCodec.MASK_MARKER & 0xFF;

    private static final int WAIT_TIME = 3 * GameSpeed.NORMAL_DURATION;
    private static final int SHORT_WAIT = GameSpeed.NORMAL_DURATION + 1;
    private static final int HIGH_WAIT_TIMER = 0x80000000;

    private static final int DISABLED_NEVER_CONDITION = 0;
    private static final int DISABLED_NO_CONDITION = 1;
    private static final int ALWAYS_CONDITION = 2;
    private static final int LAST_CONDITION = 3;
    private static final int DISABLED_NO_ACTION = 0;
    private static final int LISTED_SET_RESOURCES_ACTION = 1;
    private static final int LAST_ACTION = 2;
    private static final int UNLISTED_PRESERVE_ACTION = 3;

    /**
     * The snapshot part of one execution, whose written snapshot keeps record bytes of a given length.
     */
    private static final class KeptRecordBytesPart implements SnapshotContributor {
        private final @NotNull ScrRunningTrigger running;
        private final int keptLength;

        private KeptRecordBytesPart(@NotNull ScrRunningTrigger running, int keptLength) {
            this.running    = running;
            this.keptLength = keptLength;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(OWNER);
            writer.writeInt(this.running.executionFlags);
            writer.writeInt(this.running.currentActionIndex);
            writer.writeLong(this.running.startedActions);
            writer.writeBoolean(true);
            writer.writeBytes(new byte[this.keptLength]);
            writer.writeBoolean(false);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.running.readSnapshot(reader, new byte[TriggerRecordCodec.RECORD_SIZE]);
        }
    }

    /**
     * The snapshot part of one execution ({@link ScrRunningTrigger#writeSnapshot}).
     */
    private static final class ExecutionPart implements SnapshotContributor {
        private final @NotNull ScrRunningTrigger running;

        private ExecutionPart(@NotNull ScrRunningTrigger running) {
            this.running = running;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.running.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.running.readSnapshot(reader, new byte[TriggerRecordCodec.RECORD_SIZE]);
        }
    }

    private static @NotNull Player @NotNull [] createPlayers() {
        Player[] players = new Player[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int index = 0; index < players.length; index++) {
            int type = index == OWNER || index == OTHER_PLAYER ? PlayerTypes.HUMAN : PlayerTypes.NONE;

            players[index] = new Player(index, index, type, 0, 0);
        }

        return players;
    }

    /**
     * Encodes a record of one owner with a Never condition and a Set Resources action for the current player.
     *
     * @param records            the record bytes
     * @param index              the index of the record
     * @param owner              the player slot that owns the record
     * @param setResourcesAction the action index of Set Resources
     * @return the buffer over the encoded record
     */
    private static @NotNull ByteBuffer putRecord(byte @NotNull [] records, int index, int owner, int setResourcesAction) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);
        int setResources = TriggerRecordCodec.ACTIONS_OFFSET + setResourcesAction * TriggerRecordCodec.ACTION_SIZE;

        record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.NEVER);
        record.put(setResources + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_RESOURCES);
        record.put(setResources + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);
        record.putInt(setResources + TriggerRecordCodec.ACTION_PLAYER_FIELD, TriggerPlayerSelectors.CURRENT_PLAYER);
        record.putInt(setResources + TriggerRecordCodec.ACTION_SECONDARY_FIELD, MINERALS);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + owner, (byte) 1);

        return record;
    }

    /**
     * Creates a {@link ScrTriggerContext} instance whose trigger lists hold one record per owner, in owner order ({@link #putRecord}, Set
     * Resources at action {@code 0}).
     *
     * @param players the player slots
     * @param owners  the owner of each record, in record order
     * @return the created {@link ScrTriggerContext} instance
     */
    private static @NotNull ScrTriggerContext createContext(@NotNull Player @NotNull [] players, int @NotNull ... owners) {
        byte[] records = new byte[owners.length * TriggerRecordCodec.RECORD_SIZE];

        for (int index = 0; index < owners.length; index++) {
            putRecord(records, index, owners[index], SET_RESOURCES_ACTION);
        }

        return createContext(players, records);
    }

    private static @NotNull ScrTriggerContext createContext(@NotNull Player @NotNull [] players, byte @NotNull [] records) {
        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(players);
        context.loadRecords(records);
        context.writeCurrentPlayerDword(OWNER);

        return context;
    }

    private static void putCondition(@NotNull ByteBuffer record, int condition, int type, int flags) {
        int offset = condition * TriggerRecordCodec.CONDITION_SIZE;

        record.put(offset + TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) type);
        record.put(offset + TriggerRecordCodec.CONDITION_FLAGS_FIELD, (byte) flags);
    }

    private static void putAction(@NotNull ByteBuffer record, int action, int type, int flags) {
        int offset = TriggerRecordCodec.ACTIONS_OFFSET + action * TriggerRecordCodec.ACTION_SIZE;

        record.put(offset + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) type);
        record.put(offset + TriggerRecordCodec.ACTION_FLAGS_FIELD, (byte) flags);
    }

    private static int readExecutionFlags(@NotNull ScrRunningTrigger running) {
        int flags = 0;

        for (int index = 0; index < Integer.BYTES; index++) {
            flags |= running.readByte(TriggerRecordCodec.FLAGS_OFFSET + index) << (index * Byte.SIZE);
        }

        return flags;
    }

    private static int readActionFlags(@NotNull ScrRunningTrigger running, int action) {
        return running.readByte(TriggerRecordCodec.ACTIONS_OFFSET + action * TriggerRecordCodec.ACTION_SIZE + TriggerRecordCodec.ACTION_FLAGS_FIELD);
    }

    /**
     * Creates the execution of a record of the owner whose second action is a Set Deaths with a mask in its location DWORD ({@link #putRecord}).
     *
     * @param marker the mask marker WORD of the Set Deaths
     * @return the execution of the owner
     */
    private static @NotNull ScrRunningTrigger createSetDeathsExecution(int marker) {
        byte[] bytes = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = putRecord(bytes, 0, OWNER, SET_RESOURCES_ACTION);
        int setDeaths = TriggerRecordCodec.ACTIONS_OFFSET + SET_DEATHS_ACTION * TriggerRecordCodec.ACTION_SIZE;

        putAction(record, SET_DEATHS_ACTION, TriggerActionIds.SET_DEATHS, 0);
        record.putInt(setDeaths + TriggerRecordCodec.ACTION_LOCATION_FIELD, DEATHS_MASK);
        record.putShort(setDeaths + TriggerRecordCodec.ACTION_MARKER_FIELD, (short) marker);

        return createContext(createPlayers(), bytes).playerRecords[OWNER][0];
    }


    @Test
    void the_engine_trigger_of_an_execution_reads_the_record_writes_of_its_definition() {
        ScrTriggerContext context = createContext(createPlayers(), OWNER);
        ScrRunningTrigger running = context.playerRecords[OWNER][0];
        Trigger trigger = running.getTrigger();
        TriggerRecords records = trigger.getRecords();

        Assertions.assertThrows(IllegalStateException.class, () -> new ScrRunningTrigger(running.definition, 0, 0).getTrigger());
        Assertions.assertEquals(List.of(OWNER), trigger.getPlayerSlots());
        Assertions.assertFalse(trigger.isRepeating());
        Assertions.assertSame(trigger, running.getTrigger());
        Assertions.assertEquals(TriggerActionIds.SET_RESOURCES, ((TriggerDefinition.Action) records.getAction(0)).getType());

        running.writeByte(TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_TYPE_FIELD, TriggerActionIds.PRESERVE_TRIGGER);

        Assertions.assertEquals(TriggerActionIds.PRESERVE_TRIGGER, ((TriggerDefinition.Action) records.getAction(0)).getType());
    }

    @Test
    void the_engine_records_end_at_the_first_enabled_no_entry_and_pass_disabled_entries() {
        Player[] players = createPlayers();
        byte[] bytes = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = putRecord(bytes, 0, OWNER, LISTED_SET_RESOURCES_ACTION);

        putCondition(record, DISABLED_NEVER_CONDITION, TriggerConditionIds.NEVER, TriggerFlags.CONDITION_DISABLED);
        putCondition(record, DISABLED_NO_CONDITION, TriggerConditionIds.NO_CONDITION, TriggerFlags.CONDITION_DISABLED);
        putCondition(record, ALWAYS_CONDITION, TriggerConditionIds.ALWAYS, 0);
        putAction(record, DISABLED_NO_ACTION, TriggerActionIds.NO_ACTION, TriggerFlags.ACTION_DISABLED);
        putAction(record, UNLISTED_PRESERVE_ACTION, TriggerActionIds.PRESERVE_TRIGGER, 0);

        ScrTriggerContext context = createContext(players, bytes);
        ScrRunningTrigger running = context.playerRecords[OWNER][0];
        TriggerRecords records = running.getTrigger().getRecords();

        Assertions.assertEquals(LAST_CONDITION, records.getConditionCount());
        Assertions.assertEquals(LAST_ACTION, records.getActionCount());
        Assertions.assertTrue(TriggerConditions.testConditions(context, running.definition));

        for (int index = 0; index < records.getConditionCount(); index++) {
            Assertions.assertTrue(records.getCondition(index).test(context));
        }

        for (int index = 0; index < records.getActionCount(); index++) {
            Assertions.assertTrue(records.getAction(index).execute(context, running));
        }

        Assertions.assertEquals(MINERALS, players[OWNER].getMinerals());
        Assertions.assertFalse(running.isRepeating());
    }

    @Test
    void engine_actions_change_the_native_execution_state() {
        ScrTriggerContext context = createContext(createPlayers(), OWNER);
        ScrRunningTrigger running = context.playerRecords[OWNER][0];
        WaitAction wait = new WaitAction(WAIT_TIME);

        running.setActionIndex(WAIT_ACTION);
        running.setRunningActions(true);

        Assertions.assertTrue(running.isRunningActions());
        Assertions.assertNotEquals(0, readExecutionFlags(running) & TriggerFlags.EXECUTION_ACTIONS_RUNNING);

        Assertions.assertTrue(RepeatTriggerAction.INSTANCE.execute(context, running));
        Assertions.assertTrue(running.isRepeating());
        Assertions.assertNotEquals(0, readExecutionFlags(running) & TriggerFlags.EXECUTION_PRESERVE);

        Assertions.assertFalse(wait.execute(context, running));
        Assertions.assertTrue(running.isWaiting());
        Assertions.assertTrue(context.isWaiting(OWNER));
        Assertions.assertEquals(WAIT_TIME, context.getWaitTimer(OWNER));
        Assertions.assertEquals(WAIT_TIME, running.getWait().getRemaining());
        Assertions.assertNotEquals(0, readActionFlags(running, WAIT_ACTION) & TriggerFlags.ACTION_STARTED);

        context.endWait(OWNER);

        Assertions.assertTrue(wait.execute(context, running));
        Assertions.assertFalse(running.isWaiting());
        Assertions.assertFalse(context.isWaiting(OWNER));
        Assertions.assertEquals(0, readActionFlags(running, WAIT_ACTION) & TriggerFlags.ACTION_STARTED);

        running.setDone(true);
        running.setRunningActions(false);

        Assertions.assertTrue(running.isDone());
        Assertions.assertNotEquals(0, readExecutionFlags(running) & TriggerFlags.EXECUTION_DISABLED);
        Assertions.assertEquals(0, readExecutionFlags(running) & TriggerFlags.EXECUTION_ACTIONS_RUNNING);
    }

    @Test
    void the_wait_of_an_execution_is_the_wait_of_its_player_in_the_trigger_globals() {
        ScrTriggerContext context = createContext(createPlayers(), OWNER, OWNER, OTHER_PLAYER);
        TriggerWait wait = context.playerRecords[OWNER][0].getWait();

        context.waitFrameDuration = GameSpeed.NORMAL_DURATION;

        Assertions.assertSame(wait, context.playerRecords[OWNER][1].getWait());
        Assertions.assertNotSame(wait, context.playerRecords[OTHER_PLAYER][0].getWait());
        Assertions.assertEquals(GameSpeed.NORMAL_DURATION, context.getWaitCountdown());
        Assertions.assertFalse(wait.isRunning());
        Assertions.assertEquals(0, wait.getRemaining());

        context.setWait(OWNER, true, SHORT_WAIT);

        Assertions.assertTrue(wait.isRunning());
        Assertions.assertEquals(SHORT_WAIT, wait.getRemaining());

        wait.countDown(context.getWaitCountdown());

        Assertions.assertEquals(SHORT_WAIT - GameSpeed.NORMAL_DURATION, context.getWaitTimer(OWNER));

        context.setCycleCountdown(0);
        wait.countDown(context.getWaitCountdown());

        Assertions.assertFalse(context.isWaiting(OWNER));
        Assertions.assertEquals(0, context.getWaitTimer(OWNER));
        Assertions.assertEquals(1, context.getCycleCountdown());

        context.setWait(OWNER, true, HIGH_WAIT_TIMER);

        Assertions.assertEquals(TriggerWait.WITHOUT_EXPIRY, wait.getRemaining());

        wait.start(TriggerWait.WITHOUT_EXPIRY);
        wait.countDown(context.getWaitCountdown());

        Assertions.assertEquals(TriggerActionsUtils.WAIT_WITHOUT_EXPIRY, context.getWaitTimer(OWNER));
        Assertions.assertEquals(TriggerWait.WITHOUT_EXPIRY, wait.getRemaining());

        wait.end();
        wait.start(0);

        Assertions.assertFalse(context.isWaiting(OWNER));
        Assertions.assertEquals(0, context.getWaitTimer(OWNER));

        wait.start(SHORT_WAIT);

        Assertions.assertTrue(context.isWaiting(OWNER));
        Assertions.assertEquals(SHORT_WAIT, context.getWaitTimer(OWNER));
        Assertions.assertFalse(context.isWaiting(OTHER_PLAYER));
    }

    @Test
    void an_engine_wait_waits_while_another_action_of_the_player_waits() {
        ScrTriggerContext context = createContext(createPlayers(), OWNER, OWNER);
        ScrRunningTrigger first = context.playerRecords[OWNER][0];
        ScrRunningTrigger second = context.playerRecords[OWNER][1];
        WaitAction wait = new WaitAction(WAIT_TIME);

        first.setActionIndex(WAIT_ACTION);
        second.setActionIndex(WAIT_ACTION);

        Assertions.assertFalse(wait.execute(context, first));
        Assertions.assertFalse(second.canStartWait());
        Assertions.assertFalse(wait.execute(context, second));
        Assertions.assertFalse(second.isWaiting());
        Assertions.assertEquals(WAIT_TIME, context.getWaitTimer(OWNER));

        context.setWait(OWNER, true, TriggerActionsUtils.WAIT_WITHOUT_EXPIRY);

        Assertions.assertFalse(wait.execute(context, second));
        Assertions.assertFalse(wait.execute(context, first));
        Assertions.assertEquals(TriggerActionsUtils.WAIT_WITHOUT_EXPIRY, context.getWaitTimer(OWNER));

        context.endWait(OWNER);

        Assertions.assertTrue(wait.execute(context, first));
        Assertions.assertFalse(wait.execute(context, second));
        Assertions.assertTrue(second.isWaiting());
        Assertions.assertEquals(WAIT_TIME, second.getWait().getRemaining());
    }

    @Test
    void the_engine_triggers_of_the_lists_create_their_executions_by_their_index_in_the_trigger_list() {
        ScrTriggerContext context = createContext(createPlayers(), OWNER, OWNER, OTHER_PLAYER);
        List<Trigger> triggers = context.getTriggers();
        org.fogofwarlabs.sc4j.engine.player.Player owner = new org.fogofwarlabs.sc4j.engine.player.Player(OWNER);
        org.fogofwarlabs.sc4j.engine.player.Player other = new org.fogofwarlabs.sc4j.engine.player.Player(OTHER_PLAYER);
        List<RunningTrigger> created = new ArrayList<>();

        for (org.fogofwarlabs.sc4j.engine.player.Player player : List.of(owner, other)) {
            for (int index = 0; index < triggers.size(); index++) {
                Trigger trigger = triggers.get(index);

                if (trigger.getPlayerSlots().contains(player.getIndex())) {
                    created.add(context.create(trigger, index, player));
                }
            }
        }

        Assertions.assertEquals(List.of(context.playerRecords[OWNER][0], context.playerRecords[OWNER][1], context.playerRecords[OTHER_PLAYER][0]),
                                created);
        Assertions.assertEquals(List.of(OTHER_PLAYER), triggers.get(2).getPlayerSlots());
        Assertions.assertThrows(IllegalArgumentException.class, () -> context.create(triggers.get(2), 2, owner));
        Assertions.assertThrows(IllegalArgumentException.class, () -> context.create(triggers.get(0), 1, owner));
        Assertions.assertThrows(IllegalArgumentException.class, () -> context.create(triggers.get(2), triggers.size(), other));
    }

    @Test
    void a_chk_action_runs_on_the_scr_running_triggers_only() {
        Player[] players = createPlayers();
        ScrTriggerContext context = createContext(players, OWNER);
        ScrRunningTrigger running = context.playerRecords[OWNER][0];
        RunningTrigger other = new StandardRunningTrigger(new Trigger.Builder().addPlayer(OWNER).build(),
                                                          new org.fogofwarlabs.sc4j.engine.player.Player(OWNER));
        TriggerAction setResources = running.getTrigger().getRecords().getAction(SET_RESOURCES_ACTION);

        Assertions.assertTrue(setResources.execute(context, running));
        Assertions.assertEquals(MINERALS, players[OWNER].getMinerals());
        Assertions.assertThrows(IllegalArgumentException.class, () -> setResources.execute(context, other));
    }

    @Test
    void read_snapshot_should_reject_kept_record_bytes_of_another_length() throws IOException {
        ScrRunningTrigger running = createContext(createPlayers(), OWNER).playerRecords[OWNER][0];
        KeptRecordBytesPart whole = new KeptRecordBytesPart(running, TriggerRecordCodec.RECORD_SIZE);
        KeptRecordBytesPart shorter = new KeptRecordBytesPart(running, TriggerRecordCodec.RECORD_SIZE - 1);
        KeptRecordBytesPart longer = new KeptRecordBytesPart(running, TriggerRecordCodec.RECORD_SIZE + 1);

        SystemSnapshotScenario.copySnapshot(whole, whole);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(shorter, shorter));
        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(longer, longer));
    }

    /**
     * Checks the state hash after a snapshot read of a started action.
     * <p>
     * The snapshot writes the started bits of an execution apart from the record bytes, whose action flags may carry other started bits.
     */
    @Test
    void compute_state_hash_should_be_equal_after_a_snapshot_read_of_a_started_action() throws IOException {
        ScrRunningTrigger running = createContext(createPlayers(), OWNER).playerRecords[OWNER][0];

        running.startedActions = 1L << WAIT_ACTION;

        int hash = running.computeStateHash(0);

        SystemSnapshotScenario.copySnapshot(new ExecutionPart(running), new ExecutionPart(running));

        Assertions.assertEquals(1L << WAIT_ACTION, running.startedActions);
        Assertions.assertEquals(hash, running.computeStateHash(0));
    }

    @Test
    void read_snapshot_should_keep_the_mask_marker_of_a_masked_set_deaths_action() throws IOException {
        ScrRunningTrigger masked = createSetDeathsExecution(TriggerRecordCodec.MASK_MARKER);
        ScrRunningTrigger unmasked = createSetDeathsExecution(UNMASKED_MARKER);

        Assertions.assertTrue(masked.definition.getAction(SET_DEATHS_ACTION).isMasked());
        Assertions.assertFalse(unmasked.definition.getAction(SET_DEATHS_ACTION).isMasked());
        Assertions.assertNotEquals(masked.computeStateHash(0), unmasked.computeStateHash(0));

        int hash = masked.computeStateHash(0);

        SystemSnapshotScenario.copySnapshot(new ExecutionPart(masked), new ExecutionPart(masked));

        Assertions.assertTrue(masked.definition.getAction(SET_DEATHS_ACTION).isMasked());
        Assertions.assertEquals(hash, masked.computeStateHash(0));
    }

    @Test
    void compute_state_hash_should_follow_the_written_record_bytes_and_the_player() throws IOException {
        ScrTriggerContext context = createContext(createPlayers(), OWNER);
        ScrRunningTrigger running = context.playerRecords[OWNER][0];

        running.writeByte(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_DISABLED);
        running.setDone(false);

        int written = running.computeStateHash(0);

        running.writeByte(TriggerRecordCodec.FLAGS_OFFSET, 0);

        int writtenBack = running.computeStateHash(0);

        Assertions.assertNotEquals(written, writtenBack);

        running.bind(context, OTHER_PLAYER);

        Assertions.assertNotEquals(writtenBack, running.computeStateHash(0));

        ScrRunningTrigger other = createContext(createPlayers(), OWNER).playerRecords[OWNER][0];

        other.writeByte(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_DISABLED);
        other.setDone(false);

        SystemSnapshotScenario.copySnapshot(new ExecutionPart(other), new ExecutionPart(running));

        Assertions.assertEquals(other.computeStateHash(0), running.computeStateHash(0));
    }

    @Test
    void read_snapshot_should_restore_written_record_bytes_into_an_execution_of_another_record() throws IOException {
        ScrTriggerContext context = createContext(createPlayers(), OWNER);
        ScrRunningTrigger written = context.playerRecords[OWNER][0];
        ScrRunningTrigger target = createSetDeathsExecution(TriggerRecordCodec.MASK_MARKER);
        int setResources = TriggerRecordCodec.ACTIONS_OFFSET + SET_RESOURCES_ACTION * TriggerRecordCodec.ACTION_SIZE;

        written.writeDword(setResources + TriggerRecordCodec.ACTION_SECONDARY_FIELD, MINERALS + 1);
        written.writeByte(TriggerRecordCodec.OWNERS_OFFSET + OTHER_PLAYER, 1);
        written.startedActions     = 1L << WAIT_ACTION;
        written.currentActionIndex = WAIT_ACTION;
        written.setRepeating(true);
        written.bind(context, OTHER_PLAYER);

        SystemSnapshotScenario.copySnapshot(new ExecutionPart(written), new ExecutionPart(target));

        Assertions.assertArrayEquals(TriggerRecordCodec.exportRecord(written), TriggerRecordCodec.exportRecord(target));
        Assertions.assertTrue(target.isRecordBytesWritten());
        Assertions.assertTrue(target.isWaiting());
        Assertions.assertEquals(MINERALS + 1, target.definition.getAction(SET_RESOURCES_ACTION).getSecondaryOperand());
        Assertions.assertEquals(written.computeStateHash(0), target.computeStateHash(0));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(new ExecutionPart(written)),
                                     SystemSnapshotScenario.captureSnapshot(new ExecutionPart(target)));
    }

    @Test
    void read_snapshot_should_restore_an_execution_without_kept_record_bytes() throws IOException {
        ScrRunningTrigger source = createSetDeathsExecution(TriggerRecordCodec.MASK_MARKER);
        ScrRunningTrigger target = createContext(createPlayers(), OWNER).playerRecords[OWNER][0];

        source.reset(source.definition, TriggerFlags.EXECUTION_PRESERVE, SET_DEATHS_ACTION, 1L << SET_DEATHS_ACTION);

        SystemSnapshotScenario.copySnapshot(new ExecutionPart(source), new ExecutionPart(target));

        Assertions.assertArrayEquals(TriggerRecordCodec.exportRecord(source), TriggerRecordCodec.exportRecord(target));
        Assertions.assertFalse(target.isRecordBytesWritten());
        Assertions.assertTrue(target.definition.getAction(SET_DEATHS_ACTION).isMasked());
        Assertions.assertEquals(source.computeStateHash(0), target.computeStateHash(0));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(new ExecutionPart(source)),
                                     SystemSnapshotScenario.captureSnapshot(new ExecutionPart(target)));
    }
}
