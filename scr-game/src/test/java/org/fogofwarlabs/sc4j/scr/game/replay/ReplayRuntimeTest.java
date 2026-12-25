package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.core.test.golden.GoldenValues;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.ProductionStatistics;
import org.fogofwarlabs.sc4j.scr.game.presentation.DisplayRefreshListener;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Verifies how {@link ReplayRuntime} starts, times, runs, displays, seeks and ends recorded replays.
 */
final class ReplayRuntimeTest {
    private static final int BROOD_WAR_ENGINE = 1;
    /**
     * The header frame count of the encoded replay with a skipped command block.
     */
    private static final int ENCODED_REPLAY_FRAMES = 10;
    /**
     * An opcode no command block parser knows.
     */
    private static final int UNKNOWN_OPCODE = 0xFF;

    /**
     * An elapsed host tick count at startup that the host-timing diagnostics reject.
     */
    private static final int DIAGNOSTIC_ELAPSED_HOST_TICKS = 7501;
    /**
     * The frame phase index a completed startup leaves.
     */
    private static final int STARTED_FRAME_PHASE_INDEX = 2;

    /**
     * The frame duration of the fast game speed, in milliseconds, which paces the replay.
     */
    private static final int FAST_FRAME_DURATION = 56;
    /**
     * The fastest game speed, which the replay header records.
     */
    private static final int FASTEST_SPEED = 6;
    /**
     * The production statistics sample field the first frame of {@link GameTestResources#REPLAY_ZVP_FIGHTING_SPIRIT} records.
     */
    private static final int FIRST_FRAME_SAMPLE_FIELD = 42;

    /**
     * The least frames and commands a complete run of {@link GameTestResources#REPLAY_ZVP_FIGHTING_SPIRIT} completes.
     */
    private static final int MINIMUM_COMPLETED_FRAMES = 20;
    private static final int MINIMUM_EXECUTED_COMMANDS = 9;

    private static final @NotNull String NO_FAILURE = "none";

    /**
     * The frame at which the civilization defense and the EUD computer replays read a classic address outside every classic region.
     */
    private static final int EUD_FAILURE_FRAME = 2;
    /**
     * The value the native EUD error notice shows for the civilization defense access: the bitwise complement of the accessed classic address.
     */
    private static final int EUD_FAILURE_CODE = 0xD7279F57;
    private static final @NotNull String EUD_FAILURE_END = "native EUD error at frame 2, address 0x28D860A8 (EUD ERROR: 0xD7279F57)";
    /**
     * The value the native EUD error notice shows for the EUD computer access: the bitwise complement of the accessed classic address.
     */
    private static final int EUD_COMPUTER_FAILURE_CODE = 0xAB8B929F;
    private static final @NotNull String EUD_COMPUTER_FAILURE_END = "native EUD error at frame 2, address 0x54746D60 (EUD ERROR: 0xAB8B929F)";

    /**
     * The frame of the stale Restart Game command that ends the playback of {@link GameTestResources#REPLAY_STALE_RESTART_GAME}, and the random state
     * DWORD and random count the native game keeps after that end.
     */
    private static final int STALE_RESTART_GAME_FRAME = 14988;
    private static final @NotNull String STALE_RESTART_GAME_RANDOM_STATE = "441254477";
    private static final @NotNull String STALE_RESTART_GAME_RANDOM_TOTAL = "54809";
    private static final @NotNull String STALE_RESTART_GAME_END = "native Restart Game at frame 14988 (replay playback ends)";

    /**
     * The character set of the map source path that the replay records.
     */
    private static final @NotNull Charset SOURCE_PATH_CHARSET = Charset.forName("x-windows-949");

    private static final int CHECKPOINT_FRAME_INTERVAL = 500;
    /**
     * A host spacing of no elapsed host ticks between frames.
     */
    private static final int NO_ELAPSED_HOST_TICKS = 0;
    /**
     * A host spacing far above any frame duration.
     */
    private static final int WIDE_HOST_TICKS_PER_FRAME = 5000;

    /**
     * The text of the expiring game message, the duration that asks for the default duration, and the message's deadline when written at
     * host clock {@code 0}.
     */
    private static final @NotNull String EXPIRING_MESSAGE = "expiring message";
    private static final int DEFAULT_MESSAGE_DURATION = 0;
    private static final int EXPIRING_MESSAGE_DEADLINE = 7000;

    /**
     * The player colours the replay records for the first eight slots.
     */
    private static final int @NotNull [] RECORDED_COLORS = {3, 7, 1, 5, 4, 6, 2, 0};
    /**
     * A colour written into the returned copy of the recorded colours.
     */
    private static final int OVERWRITTEN_COLOR = 15;

    /**
     * The screen positions native replay playback of a 640 x 480 game screen starts on: {@link GameTestResources#REPLAY_TOP_RIGHT_START} at the
     * largest screen X, {@link GameTestResources#REPLAY_EUD_WORM_GROWING} inside the map.
     */
    private static final int TOP_RIGHT_START_SCREEN_X = 3456;
    private static final int TOP_RIGHT_START_SCREEN_Y = 81;
    private static final int WORM_START_SCREEN_X = 1024;
    private static final int WORM_START_SCREEN_Y = 673;
    /**
     * A 1280 x 960 game screen and the screen position {@link GameTestResources#REPLAY_EUD_WORM_GROWING} starts on with it: the start location
     * (1344,864) less half the width and half the 766 play view rows.
     */
    private static final int LARGE_SCREEN_WIDTH = 1280;
    private static final int LARGE_SCREEN_HEIGHT = 960;
    private static final int WORM_LARGE_START_SCREEN_X = 704;
    private static final int WORM_LARGE_START_SCREEN_Y = 481;

    /**
     * The frame a seek brings the replay to, the game loops of the seek before Unpause Game (the first runs its frame and Pause Game, the others
     * run none), and the most game loops the seek may run.
     */
    private static final int SEEK_FRAME = 48;
    private static final int PAUSED_SEEK_LOOPS = 24;
    private static final int MAXIMUM_SEEK_LOOPS = 1000;
    /**
     * The frame the replay plays to before a seek back, past two snapshots of the replay player's timeline, and the frame of the seek back,
     * after the first of them.
     */
    private static final int SEEK_BACK_FROM_FRAME = 2400;
    private static final int SEEK_BACK_FRAME = 1200;
    /**
     * A frame phase index left open in the running game, which fails its next game loop part way.
     */
    private static final int OPEN_PHASE_INDEX = 100;

    /**
     * The startup phases, the game loops the display test runs through the runtime, the frame durations the replay player then plays by
     * itself, and the frame the display test seeks back to.
     */
    private static final int STARTUP_PHASE_COUNT = 2;
    private static final int DISPLAY_RUNTIME_LOOPS = 3;
    private static final int DISPLAY_PLAYER_FRAMES = 8;
    private static final int DISPLAY_SEEK_FRAME = 5;
    /**
     * The ticks the engine playback display test seeks to, and the tick it then seeks back to.
     */
    private static final int DISPLAY_PLAYBACK_TICKS = 40;
    private static final int DISPLAY_PLAYBACK_SEEK_TICKS = 10;

    /**
     * Records the frame of every display frame a game finishes ({@link DisplayRefreshListener#onDisplayFrame}).
     */
    private static final class DisplayFrameRecorder implements DisplayRefreshListener {
        private final @NotNull List<Integer> frames;

        private DisplayFrameRecorder() {
            this.frames = new ArrayList<>();
        }

        private @NotNull List<Integer> getFrames() {
            return this.frames;
        }

        /**
         * Starts the display panels fresh, after the game's startup resources loaded and before its startup phases: the replay status buttons right
         * of the classic console, the statistics panel and the replay controls of the local player at the game speed.
         *
         * @param panelOffset the columns the viewport reaches right of the classic console
         * @param localPlayer the local player
         * @param speedIndex  the index of the game speed
         */
        @Override
        public void onDisplayStart(int panelOffset, int localPlayer, int speedIndex) {
        }

        /**
         * Refreshes the display state: the panels redraw, the portrait and the statistics refresh, and the tooltip clears.
         */
        @Override
        public void onDisplayRefresh() {
        }

        /**
         * Finishes the host display frame of a game loop: the statistics of the empty selection refresh and the replay panel shows the frame.
         *
         * @param frame       the game's current frame
         * @param totalFrames the recorded frame count of the replay
         * @param framePeriod the frame duration of the recorded speed
         */
        @Override
        public void onDisplayFrame(int frame, int totalFrames, int framePeriod) {
            this.frames.add(frame);
        }
    }

    /**
     * Runs a replay with the given host spacing and records state checkpoints.
     *
     * @param gameData          the installed game resources
     * @param replay            the parsed replay
     * @param hostTicksPerFrame the elapsed host ticks passed per step
     * @return the ordered completed-frame state checkpoints
     * @throws Exception if resources cannot be read or replay execution fails
     */
    private static @NotNull List<String> runReplayAndReadCheckpoints(@NotNull GameData gameData, @NotNull ReplayFile replay, int hostTicksPerFrame) throws Exception {
        List<String> checkpoints = new ArrayList<>();
        ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);

        runtime.start(0);

        while (true) {
            ReplaySession sessionBeforeStep = runtime.getSession();

            Assertions.assertNotNull(sessionBeforeStep);

            if (sessionBeforeStep.isFinished()) {
                break;
            }

            runtime.step(hostTicksPerFrame);

            ReplaySession sessionAfterStep = runtime.getSession();

            Assertions.assertNotNull(sessionAfterStep);

            long completed = sessionAfterStep.getLastCompletedFrame();

            if (completed % CHECKPOINT_FRAME_INTERVAL == 0 || sessionAfterStep.isFinished()) {
                checkpoints.add(completed + " " + runtime.getGame().getRandom().getState() + "/" +
                                runtime.getGame().getRandom().getTotalRandomCounts() + " " + runtime.getGame().getEngineGame().computeStateHash());
            }
        }

        return checkpoints;
    }

    /**
     * Reads a replay resource.
     *
     * @param resource the replay resource
     * @return the parsed replay
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayFile readReplay(@NotNull String resource) throws IOException {
        return ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(resource)));
    }

    /**
     * Starts a runtime without a display and reads the screen position of its local view.
     *
     * @param runtime the runtime
     * @return the screen {@code {x, y}} after startup
     */
    private static int @NotNull [] readStartScreen(@NotNull ReplayRuntime runtime) {
        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        LocalView view = runtime.getGame().getInterfaceLink().getLocalView();

        Assertions.assertTrue(view.isKnown());

        return new int[]{view.getScreenX(), view.getScreenY()};
    }

    /**
     * Sets a recorder on a simulation that collects the ticks it records.
     *
     * @param simulation the simulation
     * @return the recorded ticks, in the order the simulation records them
     */
    private static @NotNull List<Integer> recordTicks(@NotNull Simulation simulation) {
        List<Integer> ticks = new ArrayList<>();

        simulation.setRecorder(new TickRecorder() {
            /**
             * Called once per recorded tick, before the tick's commands.
             *
             * @param tick     the tick
             * @param tickHash supplies the shared state hash before the tick's commands ({@link Simulation#computeSharedTickHash()})
             */
            @Override
            public void recordTick(int tick, @NotNull LongSupplier tickHash) {
                ticks.add(tick);
            }

            /**
             * Submits one command of a player.
             *
             * @param <C>     the command class
             * @param player  the issuing player
             * @param type    the command type
             * @param command the command
             */
            @Override
            public <C> void submit(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            }
        });

        return ticks;
    }


    @Test
    void replay_runtime_rejects_invalid_execution_bounds_before_reading_dependencies() {
        int[][] invalidControls = {{0, RunningGameScenario.VIEWPORT_HEIGHT, RunningGameScenario.INSTRUCTION_LIMIT},
                                   {RunningGameScenario.VIEWPORT_WIDTH, -1, RunningGameScenario.INSTRUCTION_LIMIT},
                                   {RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT, 0},
                                   {RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT, -1}};

        for (int[] controls : invalidControls) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> new ReplayRuntime(null, null, null, controls[0], controls[1], controls[2]));
        }
    }

    @Test
    void replay_runtime_rejects_skipped_command_blocks_before_reading_map_or_resources() throws IOException {
        byte[] header = new byte[ReplayHeaderBuilder.HEADER_SIZE];

        ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                  .put(ReplayHeaderBuilder.ENGINE_OFFSET, (byte) BROOD_WAR_ENGINE).putInt(ReplayHeaderBuilder.FRAMES_OFFSET, ENCODED_REPLAY_FRAMES);

        byte[] unknownCommand = {0, (byte) UNKNOWN_OPCODE};
        byte[] commands = ByteBuffer.allocate(Integer.BYTES + 1 + unknownCommand.length).order(ByteOrder.LITTLE_ENDIAN)
                                    .putInt(0).put((byte) unknownCommand.length).put(unknownCommand).array();
        ReplayFile replay = ReplayFile.parse(ReplayFileScenario.encode(header, commands));

        Assertions.assertEquals(1, replay.getUnknownTypeCount());
        Assertions.assertTrue(replay.getCommands().isEmpty());

        UnsupportedOperationException failure = Assertions.assertThrows(UnsupportedOperationException.class,
                                                                        () -> new ReplayRuntime(replay, null, null,
                                                                                                RunningGameScenario.VIEWPORT_WIDTH,
                                                                                                RunningGameScenario.VIEWPORT_HEIGHT,
                                                                                                RunningGameScenario.INSTRUCTION_LIMIT));

        Assertions.assertTrue(failure.getMessage().contains("skipped unknown command blocks"));
    }

    @RequiresInstallation
    @Test
    void start_should_retain_partial_startup_and_close_random_scope_on_host_diagnostic_failure() throws Exception {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT)));

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            byte[] mapData = replay.getMapData();

            Assertions.assertNotNull(mapData);

            ReplayRuntime runtime = new ReplayRuntime(replay, ChkFile.parseTolerant(mapData), gameData,
                                                      RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                      RunningGameScenario.INSTRUCTION_LIMIT);
            Game state = runtime.getGame();

            Assertions.assertThrows(IllegalStateException.class, () -> runtime.step(0));

            runtime.start(DIAGNOSTIC_ELAPSED_HOST_TICKS);

            Assertions.assertInstanceOf(UnsupportedOperationException.class, runtime.getFailure());

            Throwable diagnosticFailure = runtime.getFailure();

            Assertions.assertNotNull(diagnosticFailure);
            Assertions.assertTrue(diagnosticFailure.getMessage().contains("host-timing diagnostics"));
            Assertions.assertEquals("startup game phase 0", runtime.getPhase());
            Assertions.assertSame(state, runtime.getGame());
            Assertions.assertEquals(0, state.getCurrentFrame());

            GameFrame frame = state.getFrame();

            Assertions.assertNotNull(frame);
            Assertions.assertEquals(0, frame.getPhaseIndex());
            Assertions.assertEquals(0, state.getRandom().getEnabled());

            GameExecutionScope scope = state.getExecutionScope();

            Assertions.assertNotNull(scope);
            Assertions.assertEquals(-1, scope.getFramePhase());
            Assertions.assertFalse(scope.isInitializationActive());
            Assertions.assertFalse(state.hasInitializedWorldState());
            Assertions.assertNull(runtime.getSession());

            long interruptedHash = state.getEngineGame().computeStateHash();

            Assertions.assertThrows(IllegalStateException.class, () -> runtime.start(0));
            Assertions.assertThrows(IllegalStateException.class, () -> runtime.step(0));
            Assertions.assertEquals(interruptedHash, state.getEngineGame().computeStateHash());
        }
    }

    @RequiresInstallation
    @Test
    void replay_runtime_keeps_profile_pacing_separate_from_recorded_accounting_duration() throws Exception {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT)));

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            byte[] mapData = replay.getMapData();

            Assertions.assertNotNull(mapData);

            ReplayRuntime runtime = new ReplayRuntime(replay, ChkFile.parseTolerant(mapData), gameData,
                                                      RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                      RunningGameScenario.INSTRUCTION_LIMIT);

            runtime.start(0);

            Assertions.assertNull(runtime.getFailure());
            Assertions.assertNotNull(runtime.getSession());

            Game state = runtime.getGame();

            Assertions.assertTrue(state.hasInitializedWorldState());

            GameFrame frame = state.getFrame();

            Assertions.assertNotNull(frame);
            Assertions.assertEquals(STARTED_FRAME_PHASE_INDEX, frame.getPhaseIndex());
            Assertions.assertEquals(0, state.getCurrentFrame());

            ProductionStatistics initialStatistics = state.getPlayerTable().getProductionStatistics();

            Assertions.assertNotNull(initialStatistics);
            Assertions.assertEquals(1, initialStatistics.getSampleCount());
            Assertions.assertEquals(FAST_FRAME_DURATION, runtime.getFrameDuration());
            Assertions.assertEquals(FASTEST_SPEED, replay.getHeader().getSpeed());
            Assertions.assertTrue(runtime.step(0));

            ReplaySession advancedSession = runtime.getSession();

            Assertions.assertNotNull(advancedSession);
            Assertions.assertEquals(1, advancedSession.getLastCompletedFrame());

            ProductionStatistics advancedStatistics = state.getPlayerTable().getProductionStatistics();

            Assertions.assertNotNull(advancedStatistics);
            Assertions.assertEquals(FIRST_FRAME_SAMPLE_FIELD, advancedStatistics.getSampleField(1, 1));
            Assertions.assertEquals(0, state.getRandom().getEnabled());
        }
    }

    /**
     * Checks that a complete run executes every recorded command through the common command path and reaches the header frame count.
     */
    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void shared_replay_run_completes_every_frame_and_command(@NotNull InstallationTestResources resources) throws Exception {
        SharedReplayRunScenario run = resources.getReplayRun(GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS));
        GoldenValues values = run.getEndValues();

        Assertions.assertEquals(NO_FAILURE, values.get("failure"));
        Assertions.assertEquals(Long.toString(run.getReplay().getHeader().getFrames()), values.get("frames.completed"));
        Assertions.assertEquals(Integer.toString(run.getReplay().getCommands().size()), values.get("commands.executed"));
    }

    /**
     * Checks that a replay on the civilization defense map keeps the replay file's path in the game, shows the EUD error notice at the failing
     * frame and ends the session there.
     */
    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void eud_map_replay_ends_at_its_native_eud_failure(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE);
        SharedReplayRunScenario run = resources.getReplayRun(source);

        run.inspect(EUD_FAILURE_FRAME, game -> {
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);
            Assertions.assertArrayEquals(source.toAbsolutePath().normalize().toString().getBytes(SOURCE_PATH_CHARSET),
                                         game.getGameContext().getMapArchivePath(),
                                         "the game context keeps the replay file's path");
            TriggerEventsAssert.assertEudFailureNotices(triggers.getEvents(), EUD_FAILURE_CODE);
        });

        GoldenValues values = run.getEndValues();

        Assertions.assertEquals(NO_FAILURE, values.get("failure"));
        Assertions.assertEquals(Integer.toString(EUD_FAILURE_FRAME), values.get("frames.completed"));
        Assertions.assertEquals(EUD_FAILURE_END, values.get("end"));
    }

    /**
     * Checks that a replay on the EUD computer map reads a classic address outside every classic region at frame 2, shows the EUD error notice
     * there and ends the session.
     */
    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void eud_computer_map_replay_ends_at_its_native_eud_failure(@NotNull InstallationTestResources resources) throws Exception {
        SharedReplayRunScenario run = resources.getReplayRun(GameTestResources.getPath(GameTestResources.REPLAY_EUD_COMPUTER_SHIELD_REPAIR_DESYNC));

        run.inspect(EUD_FAILURE_FRAME, game -> {
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);
            TriggerEventsAssert.assertEudFailureNotices(triggers.getEvents(), EUD_COMPUTER_FAILURE_CODE);
        });

        GoldenValues values = run.getEndValues();

        Assertions.assertEquals(NO_FAILURE, values.get("failure"));
        Assertions.assertEquals(Integer.toString(EUD_FAILURE_FRAME), values.get("frames.completed"));
        Assertions.assertEquals(EUD_COMPUTER_FAILURE_END, values.get("end"));
    }

    /**
     * Checks that the replay command buffer runs a stale Restart Game command at frame 14988, which ends the playback with the random state and
     * count of the native game.
     */
    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void stale_restart_game_replay_ends_at_its_native_restart_frame(@NotNull InstallationTestResources resources) throws Exception {
        GoldenValues values = resources.getReplayRun(GameTestResources.getPath(GameTestResources.REPLAY_STALE_RESTART_GAME)).getEndValues();

        Assertions.assertEquals(NO_FAILURE, values.get("failure"));
        Assertions.assertEquals(Integer.toString(STALE_RESTART_GAME_FRAME), values.get("frames.completed"));
        Assertions.assertEquals(STALE_RESTART_GAME_END, values.get("end"));
        Assertions.assertEquals(STALE_RESTART_GAME_RANDOM_STATE, values.get("rng.state"));
        Assertions.assertEquals(STALE_RESTART_GAME_RANDOM_TOTAL, values.get("rng.total"));
    }

    @RequiresInstallation
    @Test
    void replay_runtime_runs_recorded_replay_and_rejects_a_second_start() throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT);
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(source));

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            byte[] mapData = replay.getMapData();

            Assertions.assertNotNull(mapData);

            ReplayRuntime runtime = new ReplayRuntime(replay, ChkFile.parseTolerant(mapData), gameData,
                                                      RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                      RunningGameScenario.INSTRUCTION_LIMIT);

            runtime.start(0);

            Game state = runtime.getGame();
            Exception executionFailure = runtime.getFailure();
            ReplaySession session = runtime.getSession();

            if (session != null) {
                try {
                    while (!session.isFinished()) {
                        runtime.step(0);
                    }
                } catch (RuntimeException exception) {
                    executionFailure = exception;
                }
            }

            StringBuilder result = new StringBuilder();

            result.append("replay=").append(source).append('\n');
            result.append("totalFrames=").append(replay.getHeader().getFrames()).append('\n');
            result.append("phase=").append(runtime.getPhase()).append('\n');
            result.append("stateFrame=").append(state.getCurrentFrame()).append('\n');
            result.append("completedFrame=").append(session == null ? -1 : session.getLastCompletedFrame()).append('\n');
            result.append("randomState=").append(state.getRandom().getState()).append('\n');
            result.append("randomCount=").append(state.getRandom().getTotalRandomCounts()).append('\n');
            result.append("units=");

            UnitPool unitPool = state.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(unitPool);

            result.append(unitPool.getAllocatedCount()).append('\n');

            for (int poolIndex = 1; poolIndex <= unitPool.getCapacity(); poolIndex++) {
                if (!unitPool.isAllocated(poolIndex)) {
                    continue;
                }

                Unit unit = unitPool.getUnit(poolIndex);

                if (unit.getOwnerIndex() >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                    continue;
                }

                result.append("unit=").append(poolIndex).append(" generation=").append(unitPool.getGeneration(poolIndex))
                      .append(" type=").append(unit.getUnitId()).append(" owner=").append(unit.getOwnerIndex())
                      .append(" path=").append(unit.getPathIndex())
                      .append(" status=").append(Integer.toHexString(unit.getStatus())).append('\n');
            }

            if (session != null) {
                int commandIndex = session.getNextCommandIndex();

                result.append("nextCommandIndex=").append(commandIndex).append('\n');

                if (commandIndex < replay.getCommands().size()) {
                    ReplayCommand command = replay.getCommands().get(commandIndex);

                    result.append("nextCommandFrame=").append(command.getFrame()).append('\n');
                    result.append("nextCommandOpcode=").append(command.getTypeId()).append('\n');
                }
            }

            if (executionFailure != null) {
                StringWriter stackTrace = new StringWriter();

                executionFailure.printStackTrace(new PrintWriter(stackTrace));
                result.append(stackTrace);
            }

            Path report = Path.of("build", "test-output", "native-replay-integration", "replay-startup-current.txt");

            Files.createDirectories(report.getParent());
            Files.writeString(report, result);

            Assertions.assertTrue(state.hasInitializedWorldState(), result.toString());
            Assertions.assertNotNull(session, result.toString());
            Assertions.assertTrue(session.getLastCompletedFrame() >= MINIMUM_COMPLETED_FRAMES, result.toString());
            Assertions.assertTrue(session.getNextCommandIndex() >= MINIMUM_EXECUTED_COMMANDS, result.toString());
            Assertions.assertEquals(0, state.getRandom().getEnabled());
            Assertions.assertThrows(IllegalStateException.class, () -> runtime.start(0));
        }
    }

    @RequiresInstallation
    @Test
    void replay_produces_identical_state_for_any_host_tick_spacing() throws Exception {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS)));

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            List<String> checkpoints = runReplayAndReadCheckpoints(gameData, replay, NO_ELAPSED_HOST_TICKS);

            Assertions.assertEquals(checkpoints, runReplayAndReadCheckpoints(gameData, replay, 1));
            Assertions.assertEquals(checkpoints, runReplayAndReadCheckpoints(gameData, replay, WIDE_HOST_TICKS_PER_FRAME));
        }
    }

    @RequiresInstallation
    @Test
    void display_path_expires_the_message_lines_on_the_host_clock_after_each_frame() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            MessageLines lines = runtime.getGame().getInterfaceLink().getMessageLines();
            int offset = lines.getNextLine() % MessageLines.ROTATING_LINES * MessageLines.LINE_SIZE;

            lines.setLayout(text -> new int[]{text.length});
            lines.setHostClock(() -> 0);
            lines.writeGameMessage(EXPIRING_MESSAGE.getBytes(StandardCharsets.US_ASCII), DEFAULT_MESSAGE_DURATION);
            lines.setHostClock(() -> EXPIRING_MESSAGE_DEADLINE - 1);

            Assertions.assertTrue(runtime.step(0));
            Assertions.assertEquals(EXPIRING_MESSAGE.charAt(0), lines.readByte(offset), "A line stays before its deadline.");

            lines.setHostClock(() -> EXPIRING_MESSAGE_DEADLINE);

            Assertions.assertTrue(runtime.step(0));
            Assertions.assertEquals(0, lines.readByte(offset), "The display path after the frame expires the line.");
        }
    }

    /**
     * Checks that the host display finishes one frame after each startup phase, after each game loop with a frame that the runtime, the replay
     * player or a seek runs, and after a restore, and none after a held paused game loop. A restore keeps the restored message lines, and the next
     * game loop expires them on the host clock.
     */
    @RequiresInstallation
    @Test
    void display_finishes_a_frame_after_each_startup_phase_game_loop_with_a_frame_and_restore() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.createRuntime(readReplay(GameTestResources.REPLAY_PVP_FORTRESS), gameData);
            Game game = runtime.getGame();
            DisplayFrameRecorder display = new DisplayFrameRecorder();
            List<Integer> frames = display.getFrames();

            game.getInterfaceLink().setDisplayRefreshListener(display);
            runtime.setSeekBack(true);
            runtime.start(0);

            ReplayPlayer player = runtime.getPlayer();
            ReplaySession session = runtime.getSession();

            Assertions.assertNotNull(player);
            Assertions.assertNotNull(session);
            Assertions.assertEquals(Collections.nCopies(STARTUP_PHASE_COUNT, game.getCurrentFrame()), frames,
                                    "Each startup phase finishes a display frame.");

            MessageLines lines = game.getInterfaceLink().getMessageLines();
            int offset = lines.getNextLine() % MessageLines.ROTATING_LINES * MessageLines.LINE_SIZE;

            lines.setLayout(text -> new int[]{text.length});
            lines.setHostClock(() -> 0);
            lines.writeGameMessage(EXPIRING_MESSAGE.getBytes(StandardCharsets.US_ASCII), DEFAULT_MESSAGE_DURATION);

            for (int loop = 0; loop < DISPLAY_RUNTIME_LOOPS; loop++) {
                Assertions.assertTrue(runtime.runTick());
                Assertions.assertEquals(STARTUP_PHASE_COUNT + loop + 1, frames.size(), "Each game loop of the runtime finishes one display frame.");
                Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());
            }

            long frameDuration = player.getPacer().getTickRate().getMilliseconds();
            int displayed = frames.size();
            int played = player.update(DISPLAY_PLAYER_FRAMES * frameDuration);

            Assertions.assertTrue(played > 0);
            Assertions.assertEquals(displayed + played, frames.size(), "Each game loop the replay player runs by itself finishes one display frame.");
            Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());

            displayed = frames.size();
            player.setPaused(true);

            Assertions.assertTrue(runtime.update(DISPLAY_PLAYER_FRAMES * frameDuration, () -> true) > 0);
            Assertions.assertEquals(displayed, frames.size(), "A held paused game loop finishes no display frame.");

            player.setPaused(false);
            lines.setHostClock(() -> EXPIRING_MESSAGE_DEADLINE);
            runtime.requestSeek(DISPLAY_SEEK_FRAME);

            Assertions.assertEquals(displayed + 1, frames.size(), "A restore finishes a display frame of the restored game.");
            Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());
            Assertions.assertEquals(EXPIRING_MESSAGE.charAt(0), lines.readByte(offset), "A restore keeps the restored message lines.");

            int seekLoops = 0;

            for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
                seekLoops += runtime.update(0, () -> true);
            }

            Assertions.assertNull(runtime.getFailure());
            Assertions.assertEquals(DISPLAY_SEEK_FRAME, session.getLastCompletedFrame());
            Assertions.assertEquals(displayed + 1 + seekLoops, frames.size(), "Each game loop of a seek finishes one display frame.");
            Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());
            Assertions.assertEquals(0, lines.readByte(offset), "The display after a game loop expires the line.");
        }
    }

    /**
     * Checks that the start of the engine's replay player over a runtime ({@link ReplayRuntime#createStart}) lets the host display follow the
     * game loops and restores of the engine's player, seeks included.
     */
    @RequiresInstallation
    @Test
    void create_start_should_let_the_display_follow_the_game_loops_and_restores_of_the_engine_player() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            GamePlayback playback = RunningGameScenario.readPlayback(gameData, GameTestResources.REPLAY_PVP_FORTRESS);
            ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
            Game game = player.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);
            int startFrame = game.getCurrentFrame();
            DisplayFrameRecorder display = new DisplayFrameRecorder();
            List<Integer> frames = display.getFrames();

            game.getInterfaceLink().setDisplayRefreshListener(display);
            player.seek(player.getStartTick() + DISPLAY_PLAYBACK_TICKS);

            Assertions.assertEquals(DISPLAY_PLAYBACK_TICKS, frames.size(), "Each game loop of a seek finishes one display frame.");

            Assertions.assertTrue(player.runTick());
            Assertions.assertEquals(DISPLAY_PLAYBACK_TICKS + 1, frames.size(), "Each game loop of the player finishes one display frame.");
            Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());

            frames.clear();
            player.seek(player.getStartTick() + DISPLAY_PLAYBACK_SEEK_TICKS);

            Assertions.assertEquals(1 + DISPLAY_PLAYBACK_SEEK_TICKS, frames.size(), "A restore and each later game loop finish one display frame.");
            Assertions.assertEquals(startFrame, frames.getFirst());
            Assertions.assertEquals(game.getCurrentFrame(), frames.getLast());
        }
    }

    /**
     * Checks that a game loop that Pause Game holds completes no frame and that the seek asks the replay player again for the missing frames
     * once its ticks ran.
     */
    @RequiresInstallation
    @Test
    void request_seek_should_reach_the_frame_across_loops_that_pause_game_holds() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.createRuntime(readReplay(GameTestResources.REPLAY_PVP_FORTRESS), gameData);

            runtime.start(0);

            ReplayPlayer player = runtime.getPlayer();
            ReplaySession session = runtime.getSession();
            ScrTriggerContext triggers = runtime.getGame().getTriggerContext();

            Assertions.assertNotNull(player);
            Assertions.assertNotNull(session);
            Assertions.assertNotNull(triggers);

            player.setSeekBudget(0);
            triggers.requestPauseGame();
            runtime.requestSeek(SEEK_FRAME);

            for (int loop = 0; loop < PAUSED_SEEK_LOOPS; loop++) {
                Assertions.assertEquals(1, runtime.update(0, () -> true));
            }

            Assertions.assertEquals(1, session.getLastCompletedFrame());
            Assertions.assertTrue(runtime.isSeeking());

            triggers.requestUnpauseGame();

            for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
                runtime.update(0, () -> true);
            }

            Assertions.assertFalse(runtime.isSeeking());
            Assertions.assertNull(runtime.getFailure());
            Assertions.assertEquals(SEEK_FRAME, session.getLastCompletedFrame());
        }
    }

    /**
     * Checks that a seek back restores the nearest snapshot of the replay player's timeline on the same game and reaches the state of a straight
     * playback, computer players included. The timeline keeps the default snapshot byte limit and runs the ticks unrecorded. A forward-only
     * runtime keeps no timeline, lets the simulation record every tick and starts no seek back.
     */
    @RequiresInstallation
    @Test
    void request_seek_should_restore_the_same_game_from_a_snapshot_when_seeking_back() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayFile replay = readReplay(GameTestResources.REPLAY_TERRAN_VS_COMPUTER);
            ReplayRuntime straight = RunningGameScenario.createRuntime(replay, gameData);
            ReplayRuntime forward = RunningGameScenario.createRuntime(replay, gameData);
            ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);

            straight.start(0);
            forward.start(0);
            runtime.setSeekBack(true);
            runtime.start(0);

            ReplayPlayer forwardPlayer = forward.getPlayer();
            ReplayPlayer player = runtime.getPlayer();
            ReplaySession straightSession = straight.getSession();
            ReplaySession forwardSession = forward.getSession();
            ReplaySession session = runtime.getSession();
            Game game = runtime.getGame();

            Assertions.assertNotNull(forwardPlayer);
            Assertions.assertNotNull(player);
            Assertions.assertNotNull(straightSession);
            Assertions.assertNotNull(forwardSession);
            Assertions.assertNotNull(session);

            List<Integer> forwardRecorded = recordTicks(forward.getSimulation());
            List<Integer> recorded = recordTicks(runtime.getSimulation());

            for (int frame = 0; frame < SEEK_BACK_FROM_FRAME; frame++) {
                Assertions.assertTrue(forward.runTick(), forward.getPhase());
                Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
            }

            Timeline timeline = player.findTimeline();

            Assertions.assertNull(forwardPlayer.findTimeline(), "A forward-only player keeps no timeline.");
            Assertions.assertFalse(forwardPlayer.canSeekBack());
            Assertions.assertEquals(forward.getSimulation().getTick() - forwardPlayer.getStartTick(), forwardRecorded.size(),
                                    "A forward-only player lets the simulation record every tick.");
            Assertions.assertEquals(List.of(), recorded, "A seeking player's timeline runs its ticks unrecorded.");
            Assertions.assertNotNull(timeline);
            Assertions.assertEquals(ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT, timeline.getSnapshotByteLimit());

            forward.requestSeek(SEEK_BACK_FRAME);

            Assertions.assertFalse(forward.isSeeking());
            Assertions.assertEquals(SEEK_BACK_FROM_FRAME, forwardSession.getLastCompletedFrame());

            runtime.requestSeek(SEEK_BACK_FRAME);

            Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
            Assertions.assertSame(game, runtime.getGame());
            Assertions.assertSame(player, runtime.getPlayer());

            for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
                runtime.update(0, () -> true);
            }

            Assertions.assertFalse(runtime.isSeeking());
            Assertions.assertNull(runtime.getFailure());
            Assertions.assertEquals(SEEK_BACK_FRAME, session.getLastCompletedFrame());

            while (straightSession.getLastCompletedFrame() < SEEK_BACK_FRAME) {
                Assertions.assertTrue(straight.runTick(), straight.getPhase());
            }

            Assertions.assertEquals(straight.getSimulation().getTick(), runtime.getSimulation().getTick());
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), runtime.getSimulation().getGame().computeStateHash());
        }
    }

    /**
     * Checks that a game loop that fails part way fails the engine tick runner. A seek back restores a snapshot before the failed loop, ends the
     * failure and plays on to the state of a straight playback. A seek forward after the failure and any seek of a forward-only runtime are rejected.
     */
    @RequiresInstallation
    @Test
    void request_seek_should_end_a_failed_game_loop_when_seeking_back_past_it() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayFile replay = readReplay(GameTestResources.REPLAY_TERRAN_VS_COMPUTER);
            ReplayRuntime forward = RunningGameScenario.createRuntime(replay, gameData);
            ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);

            forward.start(0);
            runtime.setSeekBack(true);
            runtime.start(0);

            ReplaySession forwardSession = forward.getSession();
            ReplaySession session = runtime.getSession();

            Assertions.assertNotNull(forwardSession);
            Assertions.assertNotNull(session);

            while (forwardSession.getLastCompletedFrame() < SEEK_BACK_FROM_FRAME) {
                Assertions.assertTrue(forward.runTick(), forward.getPhase());
                Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
            }

            Assertions.assertTrue(forward.runTick(), forward.getPhase());

            int straightTick = forward.getSimulation().getTick();
            long straightHash = forward.getSimulation().getGame().computeStateHash();

            forward.getGame().requireExecutionScope().beginFramePhase(OPEN_PHASE_INDEX);
            runtime.getGame().requireExecutionScope().beginFramePhase(OPEN_PHASE_INDEX);

            Assertions.assertThrows(IllegalStateException.class, forward::runTick);
            Assertions.assertThrows(IllegalStateException.class, runtime::runTick);
            Assertions.assertTrue(forward.getSimulation().isFailed());
            Assertions.assertTrue(runtime.getSimulation().isFailed());
            Assertions.assertFalse(forward.canSeekBackPastFailure(), "A forward-only runtime has no snapshot to restore.");
            Assertions.assertTrue(runtime.canSeekBackPastFailure());
            Assertions.assertThrows(IllegalStateException.class, () -> forward.requestSeek(SEEK_BACK_FRAME));
            Assertions.assertThrows(IllegalStateException.class, () -> runtime.requestSeek(SEEK_BACK_FROM_FRAME + 1));

            runtime.requestSeek(SEEK_BACK_FRAME);

            Assertions.assertNull(runtime.getFailure());
            Assertions.assertFalse(runtime.getSimulation().isFailed());
            Assertions.assertFalse(runtime.canSeekBackPastFailure());

            for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
                runtime.update(0, () -> true);
            }

            Assertions.assertFalse(runtime.isSeeking());
            Assertions.assertEquals(SEEK_BACK_FRAME, session.getLastCompletedFrame());

            while (session.getLastCompletedFrame() <= SEEK_BACK_FROM_FRAME) {
                Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
            }

            Assertions.assertEquals(straightTick, runtime.getSimulation().getTick());
            Assertions.assertEquals(straightHash, runtime.getSimulation().getGame().computeStateHash());
        }
    }

    @RequiresInstallation
    @Test
    void start_should_place_the_screen_on_the_first_human_start_location_without_a_display() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime topRight = RunningGameScenario.createRuntime(readReplay(GameTestResources.REPLAY_TOP_RIGHT_START), gameData);
            ReplayRuntime worm = RunningGameScenario.createRuntime(readReplay(GameTestResources.REPLAY_EUD_WORM_GROWING), gameData);

            Assertions.assertArrayEquals(new int[]{TOP_RIGHT_START_SCREEN_X, TOP_RIGHT_START_SCREEN_Y}, readStartScreen(topRight));
            Assertions.assertArrayEquals(new int[]{WORM_START_SCREEN_X, WORM_START_SCREEN_Y}, readStartScreen(worm));
        }
    }

    @RequiresInstallation
    @Test
    void start_should_place_the_screen_of_the_set_screen_size() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.createRuntime(readReplay(GameTestResources.REPLAY_EUD_WORM_GROWING), gameData);

            runtime.setScreenSize(LARGE_SCREEN_WIDTH, LARGE_SCREEN_HEIGHT);

            Assertions.assertArrayEquals(new int[]{WORM_LARGE_START_SCREEN_X, WORM_LARGE_START_SCREEN_Y}, readStartScreen(runtime));
            Assertions.assertThrows(IllegalStateException.class, () -> runtime.setScreenSize(LARGE_SCREEN_WIDTH, LARGE_SCREEN_HEIGHT));
        }
    }

    @RequiresInstallation
    @Test
    void observer_starts_on_the_first_human_start_location_with_every_player_vision() throws IOException {
        ReplayFile replay = readReplay(GameTestResources.REPLAY_TOP_RIGHT_START);
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(mapData);

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime observer = ReplayRuntime.createLiveGame(replay, ChkFile.parseTolerant(mapData), gameData,
                                                                  PlayerTable.FIRST_OBSERVER_SLOT, true,
                                                                  RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                                  RunningGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertArrayEquals(new int[]{TOP_RIGHT_START_SCREEN_X, TOP_RIGHT_START_SCREEN_Y}, readStartScreen(observer));

            LocalVision vision = observer.getGame().getLocalVision();

            Assertions.assertFalse(observer.getGame().isReplayPlayback());
            Assertions.assertTrue(vision.isReplayOrObserver());
            Assertions.assertEquals(LocalVision.ALL_PLAYERS, vision.getViewMask());
        }
    }

    @RequiresInstallation
    @Test
    void replay_runtime_assigns_recorded_colors_to_first_eight_slots_and_slot_index_to_rest() throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT)));
        int[] recorded = replay.getHeader().getColors();

        Assertions.assertArrayEquals(RECORDED_COLORS, recorded);

        recorded[0] = OVERWRITTEN_COLOR;

        Assertions.assertEquals(RECORDED_COLORS[0], replay.getHeader().getColors()[0], "The header returns independent copies.");

        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);
            Game state = runtime.getGame();
            int[] expected = {3, 7, 1, 5, 4, 6, 2, 0, 8, 9, 10, 11};

            for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
                Player player = state.getPlayerTable().getPlayer(slot);

                Assertions.assertNotNull(player);
                Assertions.assertEquals(expected[slot], player.getColor(), "Player slot " + slot);
            }
        }
    }
}
