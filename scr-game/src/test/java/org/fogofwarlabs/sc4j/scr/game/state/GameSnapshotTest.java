package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemSet;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotPartListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestResourceUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Checks that a restored state snapshot of a game reruns the frames of a replay with the state hashes and snapshot bytes of the first run, and
 * that a buffer capture holds the bytes of a capture by a single writer: also one that copies unchanged parts from an earlier capture, and
 * either of them with its batches of parts through a pooled compute lane.
 */
final class GameSnapshotTest {
    /**
     * The checks of a replay, spread evenly over its recorded frames.
     */
    private static final int CHECK_COUNT = 12;

    /**
     * The checks of the EUD replay and the first frames they are spread over.
     */
    private static final int EUD_CHECK_COUNT = 4;
    private static final long EUD_FRAMES = 2000;

    /**
     * The frames a check runs after its capture, and again after the restore.
     */
    private static final int RERUN_TICKS = 96;

    /**
     * The threads of the compute pool of the captures through a compute lane.
     */
    private static final int COMPUTE_THREADS = 4;

    private static final @NotNull String REPLAY_SUFFIX = ".rep";
    private static final char PATH_SEPARATOR = '/';

    /**
     * The largest batch of a capture: the most parts in a row that are copied from the reference capture or can be written concurrently.
     */
    private static final class LargestBatch implements SnapshotPartListener {
        private int batch;
        private int largest;

        private LargestBatch() {
            this.batch   = 0;
            this.largest = 0;
        }

        private int getLargest() {
            return this.largest;
        }

        /**
         * Called for each part once every part is in the capture.
         *
         * @param index  the index of the part in the capture's part order
         * @param part   the part
         * @param bytes  the bytes the part took in the capture
         * @param nanos  the time the part took to write its values or to be copied, in nanoseconds
         * @param copied {@code true} if the part was copied from the reference capture, {@code false} if it wrote its values
         */
        @Override
        public void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, long nanos, boolean copied) {
            if (index == 0) {
                this.batch   = 0;
                this.largest = 0;
            }

            this.batch   = copied || part.canCaptureConcurrently() ? this.batch + 1 : 0;
            this.largest = Math.max(this.largest, this.batch);
        }
    }

    /**
     * Plays a replay as a client plays it back, forward only, and checks the snapshot at {@link #CHECK_COUNT} frames spread over the replay
     * ({@link #checkRerun}) until the replay ends.
     *
     * @param gameData           the installed game data, which must stay open while the runtime is used
     * @param replay             the replay file, a replay that contains its map
     * @param skipFailedPlayback whether a playback failure skips the test instead of failing it, unless it comes in a run after a restore
     * @throws IOException if the replay cannot be read or a snapshot does not fit the game
     */
    private static void checkReplay(@NotNull GameData gameData, @NotNull Path replay, boolean skipFailedPlayback) throws IOException {
        checkReplay(gameData, replay, CHECK_COUNT, Long.MAX_VALUE, skipFailedPlayback);
    }

    /**
     * Plays a replay as a client plays it back, forward only, and checks the snapshot at frames spread over its first frames ({@link #checkRerun})
     * until the replay ends or reaches the last of these frames.
     *
     * @param gameData           the installed game data, which must stay open while the runtime is used
     * @param replay             the replay file, a replay that contains its map
     * @param checkCount         the checks, spread evenly over the frames
     * @param frameLimit         the frames to play at most
     * @param skipFailedPlayback whether a playback failure skips the test instead of failing it, unless it comes in a run after a restore
     * @throws IOException if the replay cannot be read or a snapshot does not fit the game
     */
    private static void checkReplay(@NotNull GameData gameData, @NotNull Path replay, int checkCount, long frameLimit, boolean skipFailedPlayback) throws IOException {
        long frames = Math.min(frameLimit, ReplayFile.parse(Files.readAllBytes(replay)).getHeader().getFrames());
        ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, replay, false);
        org.fogofwarlabs.sc4j.engine.game.Game game = runtime.getSimulation().getGame();
        StateSnapshotBuffer capture = new StateSnapshotBuffer();
        StateSnapshotBuffer copy = new StateSnapshotBuffer();
        StateSnapshotBuffer parallel = new StateSnapshotBuffer();
        StateSnapshotBuffer parallelCopy = new StateSnapshotBuffer();
        int interval = (int) Math.max(RERUN_TICKS, frames / checkCount);
        int firstTick = game.getTick();
        int checks = 0;
        boolean running = true;

        Assertions.assertTrue(game.canSnapshot());

        try (WorkService service = WorkService.create(WorkSettings.builder().setComputeThreads(COMPUTE_THREADS).build())) {
            ComputeLane compute = service.getRoot().getCompute();

            while (running && game.getTick() < frames) {
                if ((game.getTick() - firstTick) % interval == 0) {
                    running = checkRerun(runtime, capture, copy, parallel, parallelCopy, compute, skipFailedPlayback);
                    checks++;
                }

                if (running) {
                    running = runTick(runtime, skipFailedPlayback);
                }
            }
        }

        Assertions.assertTrue(checks > 1, "The replay ended before its second check.");
    }

    /**
     * Captures the game of a runtime, runs up to {@link #RERUN_TICKS} frames, restores the capture through the runtime's simulation and runs the
     * same frames again. The capture holds the snapshot bytes of a single writer, and so does a capture whose batches of parts run through a
     * pooled compute lane, each with a batch of two or more parts. After the first run, a capture that copies the unchanged parts from the first
     * capture holds the snapshot bytes of a single writer, also through the lane. The restored game has the captured state hash and snapshot
     * bytes, each frame of the second run has the frame number and the state hash of the first run, and both runs end with equal snapshot
     * bytes of every snapshot-contributing system and of the whole game.
     *
     * @param runtime            the runtime of a running replay
     * @param capture            the buffer of the capture
     * @param copy               the buffer of the capture after the first run
     * @param parallel           the buffer of the capture through the compute lane
     * @param parallelCopy       the buffer of the capture after the first run through the compute lane
     * @param compute            the pooled compute lane
     * @param skipFailedPlayback whether a playback failure of the first run skips the test instead of failing it
     * @return {@code true} if the replay goes on after the checked frames, {@code false} if it ended
     * @throws IOException if the snapshot does not fit the game
     */
    private static boolean checkRerun(@NotNull ReplayRuntime runtime,
                                      @NotNull StateSnapshotBuffer capture, @NotNull StateSnapshotBuffer copy,
                                      @NotNull StateSnapshotBuffer parallel, @NotNull StateSnapshotBuffer parallelCopy, @NotNull ComputeLane compute,
                                      boolean skipFailedPlayback) throws IOException {
        Simulation simulation = runtime.getSimulation();
        org.fogofwarlabs.sc4j.engine.game.Game game = simulation.getGame();
        int tick = game.getTick();
        LargestBatch batches = new LargestBatch();

        capture.capture(game, true);
        parallel.capture(game, true, null, batches, compute);

        Assertions.assertTrue(batches.getLargest() >= 2, "the pooled capture at tick " + tick + " has a batch of two or more parts");

        byte[] captured = SystemSnapshotScenario.writeSnapshot(capture.toSnapshot());
        byte[] single = SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game));

        assertSnapshotEquals(single, captured, "the capture at tick " + tick);
        assertSnapshotEquals(single, SystemSnapshotScenario.writeSnapshot(parallel.toSnapshot()), "the pooled capture at tick " + tick);

        List<long[]> firstRun = runTicks(runtime, skipFailedPlayback);
        Map<String, byte[]> firstParts = captureParts(game);
        byte[] firstSnapshot = SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game));

        copy.capture(game, true, capture, null);

        Assertions.assertEquals(game.computeStateHash(), copy.getStateHash());
        assertSnapshotEquals(firstSnapshot, SystemSnapshotScenario.writeSnapshot(copy.toSnapshot()),
                             "the capture that copies from the capture at tick " + tick);

        parallelCopy.capture(game, true, parallel, batches, compute);

        Assertions.assertTrue(batches.getLargest() >= 2, "the pooled capture that copies at tick " + tick + " has a batch of two or more parts");
        Assertions.assertEquals(game.computeStateHash(), parallelCopy.getStateHash());
        assertSnapshotEquals(firstSnapshot, SystemSnapshotScenario.writeSnapshot(parallelCopy.toSnapshot()),
                             "the pooled capture that copies from the pooled capture at tick " + tick);

        simulation.restore(capture, false);

        Assertions.assertEquals(tick, game.getTick());
        Assertions.assertEquals(capture.getStateHash(), game.computeStateHash(), "the restored game at tick " + tick);
        assertSnapshotEquals(captured, SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game)), "the restored game at tick " + tick);

        List<long[]> secondRun = runTicks(runtime, false);

        for (int index = 0; index < Math.min(firstRun.size(), secondRun.size()); index++) {
            long[] first = firstRun.get(index);
            long[] second = secondRun.get(index);

            Assertions.assertEquals(first[0], second[0], "the tick of the run after the restore at tick " + tick);
            Assertions.assertArrayEquals(first, second, () -> "the state hash at tick " + first[0] + " after the restore at tick " + tick +
                                                              " in the systems " + findDifferentSystems(game, first, second));
        }

        Assertions.assertEquals(firstRun.size(), secondRun.size(), "the ticks of the run after the restore at tick " + tick);
        Assertions.assertEquals(Set.of(), findDifferentParts(firstParts, captureParts(game)),
                                "the systems whose snapshot differs after the run after the restore at tick " + tick);
        assertSnapshotEquals(firstSnapshot, SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game)),
                             "the run after the restore at tick " + tick);

        return firstRun.size() == RERUN_TICKS;
    }

    /**
     * Runs up to {@link #RERUN_TICKS} frames of a replay and notes after each of them the frame number, the engine state hash and the hash each
     * system of the game contributes.
     *
     * @param runtime            the runtime of a running replay
     * @param skipFailedPlayback whether a playback failure skips the test instead of failing it
     * @return the noted values of each frame that ran before the replay ended
     */
    private static @NotNull List<long[]> runTicks(@NotNull ReplayRuntime runtime, boolean skipFailedPlayback) {
        org.fogofwarlabs.sc4j.engine.game.Game game = runtime.getSimulation().getGame();
        SystemSet systems = game.getSystems();
        List<long[]> run = new ArrayList<>();
        boolean running = true;

        while (running && run.size() < RERUN_TICKS) {
            running = runTick(runtime, skipFailedPlayback);

            long[] values = new long[systems.getCount() + 2];

            values[0] = game.getTick();
            values[1] = game.computeStateHash();

            for (int index = 0; index < systems.getCount(); index++) {
                if (systems.get(index) instanceof StateHashContributor contributor) {
                    StateHash hash = new StateHash();

                    contributor.contributeStateHash(hash, StateScope.MACHINE);
                    values[index + 2] = hash.getValue();
                }
            }

            run.add(values);
        }

        return run;
    }

    /**
     * Finds the systems whose state hash differs between two runs of a frame.
     *
     * @param game   the game
     * @param first  the values a frame noted ({@link #runTicks})
     * @param second the values the same frame noted in another run
     * @return the systems whose hash differs, or the engine's own state if no system hash differs
     */
    private static @NotNull List<String> findDifferentSystems(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game,
                                                              long @NotNull [] first, long @NotNull [] second) {
        List<String> systems = new ArrayList<>();

        for (int index = 0; index < game.getSystems().getCount(); index++) {
            if (first[index + 2] != second[index + 2]) {
                systems.add(index + " " + game.getSystems().get(index).getClass().getSimpleName());
            }
        }

        if (systems.isEmpty()) {
            return List.of("the clock, the random generator, the content, the relations, the outcome, the terrain or the pools");
        }

        return systems;
    }

    /**
     * Runs the next frame of a replay ({@link ReplayRuntime#runTick()}).
     *
     * @param runtime            the runtime of a running replay
     * @param skipFailedPlayback whether a playback failure skips the test instead of failing it
     * @return {@code true} if the replay goes on, {@code false} if it ended
     */
    private static boolean runTick(@NotNull ReplayRuntime runtime, boolean skipFailedPlayback) {
        try {
            return runtime.runTick();
        } catch (RuntimeException exception) {
            if (!skipFailedPlayback || exception != runtime.getFailure()) {
                throw exception;
            }

            return Assumptions.abort("The playback fails at tick " + runtime.getSimulation().getTick() + ": " + exception);
        }
    }

    /**
     * Captures the snapshot of each system of a game that writes one, by its index and class.
     *
     * @param game the game
     * @return the snapshot bytes of each system, in system order
     * @throws IOException if a snapshot cannot be written
     */
    private static @NotNull Map<String, byte[]> captureParts(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) throws IOException {
        SystemSet systems = game.getSystems();
        Map<String, byte[]> parts = new LinkedHashMap<>();

        for (int index = 0; index < systems.getCount(); index++) {
            GameSystem system = systems.get(index);

            if (system instanceof SnapshotContributor contributor) {
                parts.put(index + " " + system.getClass().getSimpleName(), SystemSnapshotScenario.captureSnapshot(contributor));
            }
        }

        return parts;
    }

    /**
     * Finds the systems whose snapshot bytes differ between two games.
     *
     * @param first  the snapshot bytes of the systems of a game
     * @param second the snapshot bytes of the systems of a game
     * @return the systems whose bytes differ, or that only one of the games has
     */
    private static @NotNull Set<String> findDifferentParts(@NotNull Map<String, byte[]> first, @NotNull Map<String, byte[]> second) {
        Set<String> parts = new TreeSet<>(first.keySet());

        parts.addAll(second.keySet());
        parts.removeIf(part -> first.containsKey(part) && second.containsKey(part) && Arrays.equals(first.get(part), second.get(part)));

        return parts;
    }

    /**
     * Checks that two snapshots are equal, naming the first differing byte.
     *
     * @param expected the expected wire form
     * @param actual   the actual wire form
     * @param subject  the subject of the failure message
     */
    private static void assertSnapshotEquals(byte @NotNull [] expected, byte @NotNull [] actual, @NotNull String subject) {
        int mismatch = Arrays.mismatch(expected, actual);

        Assertions.assertEquals(-1, mismatch, () -> String.format("The snapshot of %s differs at byte %d of %d and %d.",
                                                                  subject, mismatch, expected.length, actual.length));
    }


    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void restore_reruns_the_ticks_of_a_melee_game(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS), false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void restore_reruns_the_ticks_of_a_melee_game_against_computers(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_TERRAN_VS_COMPUTER), false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void restore_reruns_the_ticks_of_a_use_map_settings_game_with_triggers(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_UMS_SURVIVAL), false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void restore_reruns_the_ticks_of_an_eud_game(@NotNull InstallationTestResources resources) throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_EUD_WORM_GROWING);

        checkReplay(resources.getGameData(), replay, EUD_CHECK_COUNT, EUD_FRAMES, false);
    }

    /**
     * Creates one test per replay below the corpus folder ({@link ExternalInput#CORPUS}). A replay whose playback fails is skipped from the
     * failure on, unless the failure comes in a run after a restore.
     *
     * @param resources the installed game resources
     * @return one test per corpus replay
     * @throws IOException if the corpus folder cannot be read
     */
    @CorpusTest({ExternalInput.INSTALLATION, ExternalInput.CORPUS})
    @ExtendWith(GameResourcesExtension.class)
    @TestFactory
    @NotNull Stream<DynamicTest> restore_reruns_the_ticks_of_every_corpus_replay(@NotNull InstallationTestResources resources) throws IOException {
        Path folder = ExternalInput.CORPUS.getPath();

        return TestResourceUtils.listFiles(folder, REPLAY_SUFFIX).stream().map(replay -> {
            String name = folder.relativize(replay).toString().replace(File.separatorChar, PATH_SEPARATOR);

            return DynamicTest.dynamicTest(name, replay.toUri(), () -> checkReplay(resources.getGameData(), replay, true));
        });
    }
}
