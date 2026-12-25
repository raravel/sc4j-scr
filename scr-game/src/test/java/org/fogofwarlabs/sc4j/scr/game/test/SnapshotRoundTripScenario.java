package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.game.system.SystemSet;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.Function;

/**
 * Checks the state snapshot side of one part of a running game (the game of {@link RunningGameScenario}, or one a {@link GameStarter} starts), as a
 * restore uses it: two equal games start, a change replaces the state of the part in the second one, the part of the second game reads the snapshot
 * of the part of the first one back, and then both games hash equal, also after each of the following frames.
 * <p>
 * It also checks that a capture of every snapshot side of a running game changes nothing ({@link #checkCapture}).
 */
public final class SnapshotRoundTripScenario {
    /**
     * The frames a later game runs past the start frame.
     */
    private static final int LATER_FRAMES = 240;
    /**
     * The frames both games run after the restore, each checked.
     */
    private static final int CHECKED_FRAMES = 48;

    /**
     * Starts a running game.
     */
    @FunctionalInterface
    public interface GameStarter {
        /**
         * Starts a running game.
         *
         * @return the runtime of the started game
         * @throws IOException if the replay of the game cannot be read
         */
        @NotNull ReplayRuntime start() throws IOException;
    }

    /**
     * Changes the state of a part of a running game.
     */
    @FunctionalInterface
    public interface Change {
        /**
         * Changes the state of the part of a running game.
         *
         * @param runtime the runtime of the game
         * @throws IOException if the change reads a state snapshot that does not fit
         */
        void apply(@NotNull ReplayRuntime runtime) throws IOException;
    }

    /**
     * Creates a {@link Change} instance that gives the part of a game the state of the part of a game that ran {@link #LATER_FRAMES} further.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param part     selects the part of a game
     * @return the created {@link Change} instance
     */
    public static @NotNull Change copyFromLaterGame(@NotNull GameData gameData, @NotNull Function<Game, ? extends SnapshotContributor> part) {
        return copyFromLaterGame(() -> startFromFirstSearch(gameData), part);
    }

    /**
     * Creates a {@link Change} instance that gives the part of a game the state of the part of a game that a starter started and that ran
     * {@link #LATER_FRAMES} further.
     *
     * @param starter starts the later game
     * @param part    selects the part of a game
     * @return the created {@link Change} instance
     */
    public static @NotNull Change copyFromLaterGame(@NotNull GameStarter starter, @NotNull Function<Game, ? extends SnapshotContributor> part) {
        return runtime -> {
            ReplayRuntime later = starter.start();

            for (int frame = 0; frame < LATER_FRAMES; frame++) {
                step(later);
            }

            SystemSnapshotScenario.copySnapshot(part.apply(later.getGame()), part.apply(runtime.getGame()));
        };
    }

    /**
     * Checks the snapshot side of a part: no capture changes the engine state hash; after the change the snapshots of the two parts differ; after
     * the part of the changed game read the snapshot of the other part, the two snapshots and the engine state hashes are equal, and so are the
     * hashes after each of the following frames.
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @param part     selects the part of a game
     * @param change   changes the state of the part
     * @throws IOException if the replay cannot be read or a snapshot does not fit
     */
    public static void checkRoundTrip(@NotNull GameData gameData, @NotNull Function<Game, ? extends SnapshotContributor> part, @NotNull Change change) throws IOException {
        checkRoundTrip(() -> startFromFirstSearch(gameData), part, change);
    }

    /**
     * Checks the snapshot side of a part as {@link #checkRoundTrip(GameData, Function, Change)} does, on two games a starter started.
     *
     * @param starter starts each game
     * @param part    selects the part of a game
     * @param change  changes the state of the part
     * @throws IOException if the replay cannot be read or a snapshot does not fit
     */
    public static void checkRoundTrip(@NotNull GameStarter starter, @NotNull Function<Game, ? extends SnapshotContributor> part, @NotNull Change change) throws IOException {
        ReplayRuntime source = starter.start();
        ReplayRuntime target = starter.start();

        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
        Assertions.assertArrayEquals(capture(source, part), capture(target, part));

        change.apply(target);

        Assertions.assertFalse(Arrays.equals(capture(source, part), capture(target, part)), "the change leaves the part as it was");

        SystemSnapshotScenario.copySnapshot(part.apply(source.getGame()), part.apply(target.getGame()));

        Assertions.assertArrayEquals(capture(source, part), capture(target, part));
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));

        for (int frame = 0; frame < CHECKED_FRAMES; frame++) {
            step(source);
            step(target);

            Assertions.assertEquals(computeStateHash(source), computeStateHash(target), "frame " + frame + " after the restore");
        }
    }

    /**
     * Checks that a capture of every snapshot side of a game changes nothing: every system of the first of two games a starter started that is a
     * snapshot side writes its snapshot, and then the engine state hash and the described local state of the first game are as before, and the two
     * games hash equal after each of the following frames.
     *
     * @param starter     starts each game
     * @param description describes the state of a game that the engine state hash leaves out, compared with {@link Object#equals}
     * @throws IOException if the replay cannot be read or a snapshot cannot be written
     */
    public static void checkCapture(@NotNull GameStarter starter, @NotNull Function<Game, ?> description) throws IOException {
        ReplayRuntime captured = starter.start();
        ReplayRuntime uncaptured = starter.start();

        SystemSet systems = captured.getGame().getEngineGame().getSystems();
        Object described = description.apply(captured.getGame());

        for (int index = 0; index < systems.getCount(); index++) {
            if (systems.get(index) instanceof SnapshotContributor contributor) {
                capture(captured, game -> contributor);
            }
        }

        Assertions.assertEquals(described, description.apply(captured.getGame()), "the capture changes the state the hash leaves out");
        Assertions.assertEquals(computeStateHash(uncaptured), computeStateHash(captured));

        for (int frame = 0; frame < CHECKED_FRAMES; frame++) {
            step(captured);
            step(uncaptured);

            Assertions.assertEquals(computeStateHash(uncaptured), computeStateHash(captured), "frame " + frame + " after the capture");
        }
    }

    /**
     * Starts the running game of {@link RunningGameScenario} with the unit finder search counter of the data at {@code 0}, as the first game of a
     * process starts. Two games started this way hold equal query markers.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the started runtime
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayRuntime startFromFirstSearch(@NotNull GameData gameData) throws IOException {
        gameData.getUnitFinderSearchCounter().setValue(0);

        return RunningGameScenario.start(gameData);
    }

    /**
     * Runs one frame of a game.
     *
     * @param runtime the runtime of the game
     */
    private static void step(@NotNull ReplayRuntime runtime) {
        Assertions.assertTrue(runtime.step(0));
    }

    /**
     * Captures the snapshot of the part of a game and checks that the capture leaves the engine state hash as it was.
     *
     * @param runtime the runtime of the game
     * @param part    selects the part of a game
     * @return the bytes of the snapshot
     * @throws IOException if the snapshot cannot be written
     */
    private static byte @NotNull [] capture(@NotNull ReplayRuntime runtime, @NotNull Function<Game, ? extends SnapshotContributor> part) throws IOException {
        long hash = computeStateHash(runtime);
        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(part.apply(runtime.getGame()));

        Assertions.assertEquals(hash, computeStateHash(runtime), "the capture changes the state");

        return snapshot;
    }

    /**
     * Computes the engine state hash of a game.
     *
     * @param runtime the runtime of the game
     * @return the state hash
     */
    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeStateHash();
    }


    /**
     * Creates a {@link SnapshotRoundTripScenario} instance.
     */
    private SnapshotRoundTripScenario() {
    }
}
