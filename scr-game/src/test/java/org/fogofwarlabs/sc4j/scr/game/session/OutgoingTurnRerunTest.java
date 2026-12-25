package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RecordingSimulationPluginSource;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Checks that a rollback session game sends each command queued into its outgoing turn once, whether queued inside a tick (a turn buffer
 * write, a local Select or a plugin mod command) or between ticks.
 */
@RequiresInstallation
final class OutgoingTurnRerunTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    /**
     * A game name with a speed override of 21 milliseconds a frame, which runs a turn step about every second game loop.
     */
    private static final @NotNull String GAME_NAME = "rerun #X3";
    private static final int SEED = 0x7E7E5;

    /**
     * The network ids of the peers: the second peer runs ahead and runs ticks again when the commands of the first peer arrive.
     */
    private static final int[] PLAYER_IDS = {0, 1};
    private static final int LEADING_PEER = 1;
    private static final int COMMANDING_PEER = 0;

    /**
     * The ticks during which the first peer sends a command every round, which the leading peer did not predict.
     */
    private static final int FIRST_COMMANDING_TICK = 30;
    private static final int LAST_COMMANDING_TICK = 90;

    /**
     * The frames whose start queues a command of the leading peer inside the tick.
     */
    private static final int FIRST_QUEUING_FRAME = 40;
    private static final int LAST_QUEUING_FRAME = 80;

    private static final int AHEAD_TICKS = 100;
    private static final int LAST_TICK = 220;

    /**
     * The right-click command: x, y, target handle, target unit type, queued flag.
     */
    private static final int RIGHT_CLICK_SIZE = 11;
    private static final int COMMANDING_X = 1200;
    private static final int TURN_BUFFER_X = 1300;
    private static final int CLIENT_X = 1400;
    private static final int RIGHT_CLICK_Y = 1000;

    private static final byte @NotNull [] MOD_DATA = {0x4D, 0x4F, 0x44};

    /**
     * Queues a command of the leading peer's local player inside a tick.
     */
    @FunctionalInterface
    private interface InTickCommand {
        /**
         * @param live the leading peer's live game
         * @param game the leading peer's game
         */
        void queue(@NotNull LiveGame live, @NotNull Game game);
    }

    /**
     * The frame probe of the leading peer's game: queues a command at the start of every frame of the queuing range and keeps the frames it saw
     * in start order, each run again included.
     */
    private static final class QueuingProbe implements ToIntFunction<Game> {
        private final @NotNull InTickCommand command;
        private final @NotNull List<@NotNull Integer> frames;

        private @Nullable LiveGame live;
        private @Nullable Game game;

        /**
         * Creates a {@link QueuingProbe} instance without its peer.
         *
         * @param command the command it queues
         */
        private QueuingProbe(@NotNull InTickCommand command) {
            this.command = command;
            this.frames  = new ArrayList<>();

            this.live = null;
            this.game = null;
        }

        /**
         * Queues the command if the game is the leading peer's and its frame lies in the queuing range.
         *
         * @param started the game whose frame started
         * @return the started frame
         */
        @Override
        public int applyAsInt(@NotNull Game started) {
            int frame = started.getCurrentFrame();
            LiveGame current = this.live;

            if (current != null && started == this.game && frame >= FIRST_QUEUING_FRAME && frame < LAST_QUEUING_FRAME) {
                this.frames.add(frame);
                this.command.queue(current, started);
            }

            return frame;
        }
    }

    private static @NotNull SessionMapGameScenario start(@NotNull GameData gameData) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);

        return SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, InputMode.ROLLBACK);
    }

    /**
     * Queues a right click of the commanding peer while its tick count lies in the commanding range.
     *
     * @param scenario the scenario
     * @param round    the round, which moves the click's target
     */
    private static void sendCommandingClick(@NotNull SessionMapGameScenario scenario, int round) {
        int ticks = scenario.getSharedHashes(COMMANDING_PEER).size();

        if (ticks >= FIRST_COMMANDING_TICK && ticks < LAST_COMMANDING_TICK) {
            byte[] command = encodeRightClick(COMMANDING_X + round);

            scenario.getLiveGame(COMMANDING_PEER).submit(ReplayCommandIds.RIGHT_CLICK_121, Arrays.copyOfRange(command, 1, command.length));
        }
    }

    /**
     * @param x the target's horizontal position
     * @return a right click to a point without a target, type byte first
     */
    private static byte @NotNull [] encodeRightClick(int x) {
        ByteBuffer command = ByteBuffer.allocate(1 + RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        command.put((byte) ReplayCommandIds.RIGHT_CLICK_121).putShort((short) x).putShort((short) RIGHT_CLICK_Y).putInt(0)
               .putShort((short) ScrUnitIds.NONE).put((byte) 0);

        return command.array();
    }

    private static int readRightClickX(@NotNull ReplayCommand command) {
        return ByteBuffer.wrap(command.getPayload()).order(ByteOrder.LITTLE_ENDIAN).getShort() & 0xFFFF;
    }

    private static boolean isTurnBufferCommand(@NotNull ReplayCommand command) {
        return command.getTypeId() == ReplayCommandIds.RIGHT_CLICK_121 && readRightClickX(command) == TURN_BUFFER_X;
    }

    /**
     * @return {@code true} if the turn holds the right click to the target at the offset, {@code false} otherwise
     */
    private static boolean holdsRightClick(@NotNull OutgoingTurnBuffer turn, int offset, int x) {
        byte[] command = encodeRightClick(x);

        if (turn.getLength() < offset + command.length) {
            return false;
        }

        for (int index = 0; index < command.length; index++) {
            if (turn.readByte(offset + index) != (command[index] & 0xFF)) {
                return false;
            }
        }

        return true;
    }

    /**
     * @return a Select of the first unit of the local player, as the hatch of an egg selects its offspring
     */
    private static byte @NotNull [] encodeSelect(@NotNull LiveGame live, @NotNull Game game) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0; index = pool.getNextCreatedIndex(index)) {
            if (pool.getUnit(index).getOwnerIndex() == live.getLocalPlayer()) {
                return ByteBuffer.allocate(Byte.BYTES + Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).put((byte) 1).putInt(pool.getHandle(index))
                                 .array();
            }
        }

        return Assertions.fail("The local player has no unit.");
    }


    @Test
    void rerun_sends_no_turn_buffer_command_twice() throws Throwable {
        this.checkInTickCommand((live, game) -> {
            OutgoingTurnBuffer turn = game.getInterfaceLink().getOutgoingTurn();
            byte[] command = encodeRightClick(TURN_BUFFER_X);
            int length = turn.getLength();

            Assertions.assertTrue(length + command.length <= OutgoingTurnBuffer.SIZE, "the turn buffer has room");

            for (int index = 0; index < command.length; index++) {
                turn.writeByte(length + index, command[index]);
            }

            turn.setLength(length + command.length);
        }, OutgoingTurnRerunTest::isTurnBufferCommand);
    }

    @Test
    void rerun_sends_no_hatch_select_twice() throws Throwable {
        this.checkInTickCommand((live, game) -> Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, encodeSelect(live, game))),
                                command -> command.getTypeId() == ReplayCommandIds.SELECT_121);
    }

    @Test
    void rerun_sends_no_plugin_mod_command_twice() throws Throwable {
        this.checkInTickCommand((live, game) -> Assertions.assertTrue(live.submitModCommand(MOD_DATA)),
                                command -> command.getTypeId() == ReplayCommandIds.MOD_COMMAND);
    }

    @Test
    void client_commands_queued_during_a_rerun_go_out_at_the_next_first_run() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData);
            LiveGame leading = scenario.getLiveGame(LEADING_PEER);
            OutgoingTurnBuffer turn = leading.getOutgoingTurn();
            Set<Integer> queued = new HashSet<>();
            int kept = 0;

            for (int round = 0; scenario.getSharedHashes(COMMANDING_PEER).size() < AHEAD_TICKS; round++) {
                sendCommandingClick(scenario, round);
                scenario.step(COMMANDING_PEER);

                for (int attempt = 0; attempt <= LEADING_PEER; attempt++) {
                    int x = CLIENT_X + queued.size();
                    int offset = turn.getLength();
                    long rollbacks = scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount();

                    if (leading.submit(ReplayCommandIds.RIGHT_CLICK_121, Arrays.copyOfRange(encodeRightClick(x), 1, 1 + RIGHT_CLICK_SIZE))) {
                        queued.add(x);
                    }

                    scenario.step(LEADING_PEER);

                    if (scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount() > rollbacks && holdsRightClick(turn, offset, x)) {
                        kept++;
                    }
                }
            }

            scenario.runTicks(LAST_TICK);

            Assertions.assertTrue(kept > 0, "a queued command stayed queued through ticks that ran again");

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                Map<Integer, Integer> sent = new HashMap<>();

                for (ReplayCommand command : scenario.getLiveGame(peer).getHistory()) {
                    if (command.getPlayerId() == leading.getLocalPlayerId() && command.getTypeId() == ReplayCommandIds.RIGHT_CLICK_121) {
                        sent.merge(readRightClickX(command), 1, Integer::sum);
                    }
                }

                for (int x : queued) {
                    Assertions.assertEquals(1, sent.getOrDefault(x, 0), "peer " + peer + " command " + x);
                }
            }

            scenario.assertSameEnd();
        }
    }


    /**
     * Plays a game in which the leading peer queues a command inside the tick at the start of every frame of the queuing range while the
     * commanding peer's commands make it run ticks again, then checks that some queuing frames ran again and that every peer executed one
     * command per queuing frame.
     *
     * @param command the command the leading peer queues inside the tick
     * @param sent    whether a command of the history is one the leading peer queued
     * @throws Throwable if the installation cannot be read or a check fails
     */
    private void checkInTickCommand(@NotNull InTickCommand command, @NotNull Predicate<@NotNull ReplayCommand> sent) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        QueuingProbe probe = new QueuingProbe(command);

        recording.setSnapshotForm(true);
        recording.setFrameProbe(probe);

        RecordingSimulationPluginSource.record(recording, () -> {
            try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
                SessionMapGameScenario scenario = start(gameData);
                LiveGame leading = scenario.getLiveGame(LEADING_PEER);

                probe.live = leading;
                probe.game = scenario.getGame(LEADING_PEER);

                scenario.runAhead(AHEAD_TICKS, round -> sendCommandingClick(scenario, round));
                scenario.runTicks(LAST_TICK);

                Set<Integer> firstRuns = new HashSet<>(probe.frames);

                Assertions.assertEquals(LAST_QUEUING_FRAME - FIRST_QUEUING_FRAME, firstRuns.size(), "every queuing frame started");
                Assertions.assertTrue(probe.frames.size() > firstRuns.size(), "some queuing frames ran again");

                for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                    int count = 0;

                    for (ReplayCommand executed : scenario.getLiveGame(peer).getHistory()) {
                        if (executed.getPlayerId() == leading.getLocalPlayerId() && sent.test(executed)) {
                            count++;
                        }
                    }

                    Assertions.assertEquals(firstRuns.size(), count, "peer " + peer + " executes one command per queuing frame");
                }

                scenario.assertSameEnd();
            }
        });
    }
}
