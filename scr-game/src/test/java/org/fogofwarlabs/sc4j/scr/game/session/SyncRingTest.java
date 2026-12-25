package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the snapshot of the Sync records of a game outside a network game.
 */
final class SyncRingTest {
    /**
     * The width and height of the map whose tile rows the records hash, its tileset and the random seed of the game.
     */
    private static final int MAP_SIZE = 4;
    private static final int TILESET_INDEX = 0;
    private static final int RANDOM_SEED = 0;

    /**
     * The local slot of the rings and the records the source ring makes before its snapshot.
     */
    private static final int LOCAL_SLOT = 0;
    private static final int RECORDS_BEFORE_CAPTURE = 5;

    /**
     * Creates a {@link Game} instance whose tile rows have different flags and so different tile row hashes.
     *
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createGame() {
        int[] tileFlags = new int[MAP_SIZE * MAP_SIZE];

        for (int index = 0; index < tileFlags.length; index++) {
            tileFlags[index] = index;
        }

        return Game.create(null, new GameMap(MAP_SIZE, MAP_SIZE, TILESET_INDEX, new int[tileFlags.length], tileFlags), RANDOM_SEED);
    }


    @Test
    void read_snapshot_should_restore_the_records_and_the_sampled_next_record() throws IOException {
        Game game = createGame();
        SyncRing source = new SyncRing(LOCAL_SLOT, false);
        SyncRing target = new SyncRing(LOCAL_SLOT, false);

        for (int record = 0; record < RECORDS_BEFORE_CAPTURE; record++) {
            source.sampleDrawing(game);
            source.update(game);
        }

        source.sampleDrawing(game);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(RECORDS_BEFORE_CAPTURE, target.getUpdates());
        Assertions.assertTrue(target.isSampled());
        Assertions.assertArrayEquals(source.createCommand(), target.createCommand());

        source.update(game);
        target.update(game);

        Assertions.assertArrayEquals(source.createCommand(), target.createCommand(), "The next record follows the restored records.");
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(source), SystemSnapshotScenario.captureSnapshot(target));
    }
}
