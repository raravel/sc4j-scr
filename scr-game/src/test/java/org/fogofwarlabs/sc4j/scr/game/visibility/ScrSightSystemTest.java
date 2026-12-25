package org.fogofwarlabs.sc4j.scr.game.visibility;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

/**
 * Checks the sight system of an SC:R game: the sight coverage it installs once, the state hash of the coverage and its shared vision masks and the
 * snapshot of the masks and of the cached flags of the sight records.
 */
final class ScrSightSystemTest {
    private static final int MAP_WIDTH = 64;
    private static final int PLAYER_INDEX = 3;
    private static final int SHARED_VISION_MASK = 0x0F;

    /**
     * The tileset index of the reveal map.
     */
    private static final int TILESET_INDEX = 0;
    /**
     * The not-visible and not-explored bits of every player, which every tile of the reveal map has.
     */
    private static final int UNSEEN_AND_UNEXPLORED = 0xFFFF;
    /**
     * The tile row and column of the ground reveal, in the middle of the map.
     */
    private static final int REVEAL_TILE = MAP_WIDTH / 2;
    /**
     * The player mask and the sight descriptor of the ground reveal.
     */
    private static final int REVEAL_MASK = 0x01;
    private static final int REVEAL_RADIUS_INDEX = 7;
    /**
     * The terrain height of low ground.
     */
    private static final int LOW_GROUND_HEIGHT = 0;

    private static long computeStateHash(@NotNull ScrSightSystem system) {
        StateHash hash = new StateHash();

        system.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }


    @Test
    void set_coverage_should_install_the_sight_coverage_once() {
        ScrSightSystem system = new ScrSightSystem();
        SightCoverage coverage = new SightCoverage(MAP_WIDTH);

        Assertions.assertNull(system.getCoverage());

        system.setCoverage(coverage);

        Assertions.assertSame(coverage, system.getCoverage());
        Assertions.assertThrows(IllegalStateException.class, () -> system.setCoverage(new SightCoverage(MAP_WIDTH)));
    }

    @Test
    void contribute_state_hash_should_mix_the_installed_coverage_and_its_shared_vision_masks() {
        ScrSightSystem system = new ScrSightSystem();
        SightCoverage coverage = new SightCoverage(MAP_WIDTH);
        long emptyHash = computeStateHash(system);

        system.setCoverage(coverage);

        long installedHash = computeStateHash(system);

        coverage.setSharedVisionMask(PLAYER_INDEX, SHARED_VISION_MASK);

        Assertions.assertNotEquals(emptyHash, installedHash);
        Assertions.assertNotEquals(installedHash, computeStateHash(system));
    }

    @Test
    void read_snapshot_should_restore_the_shared_vision_masks() throws IOException {
        ScrSightSystem source = new ScrSightSystem();
        ScrSightSystem target = new ScrSightSystem();
        SightCoverage sourceCoverage = new SightCoverage(MAP_WIDTH);
        SightCoverage targetCoverage = new SightCoverage(MAP_WIDTH);

        source.setCoverage(sourceCoverage);
        target.setCoverage(targetCoverage);
        sourceCoverage.setSharedVisionMask(PLAYER_INDEX, SHARED_VISION_MASK);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(SHARED_VISION_MASK, targetCoverage.getSharedVisionMask(PLAYER_INDEX));
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
    }

    @Test
    void read_snapshot_should_reject_a_snapshot_without_sight_coverage() {
        ScrSightSystem source = new ScrSightSystem();
        ScrSightSystem target = new ScrSightSystem();

        target.setCoverage(new SightCoverage(MAP_WIDTH));

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }

    @Test
    void read_snapshot_should_restore_the_cached_flags_of_the_sight_records() throws IOException {
        ScrSightSystem source = new ScrSightSystem();
        ScrSightSystem target = new ScrSightSystem();
        SightCoverage sourceCoverage = new SightCoverage(MAP_WIDTH);
        SightCoverage targetCoverage = new SightCoverage(MAP_WIDTH);
        int[] tileFlags = new int[MAP_WIDTH * MAP_WIDTH];

        Arrays.fill(tileFlags, UNSEEN_AND_UNEXPLORED);

        GameMap map = new GameMap(MAP_WIDTH, MAP_WIDTH, TILESET_INDEX, new int[tileFlags.length], tileFlags);
        int position = REVEAL_TILE * TerrainTileset.TILE_SIZE;

        source.setCoverage(sourceCoverage);
        target.setCoverage(targetCoverage);
        sourceCoverage.reveal(map, position, position, false, REVEAL_MASK, REVEAL_RADIUS_INDEX, LOW_GROUND_HEIGHT);

        long targetHash = computeStateHash(target);

        SystemSnapshotScenario.copySnapshot(source, target);

        for (int recordIndex = 0; recordIndex < sourceCoverage.getRecordCount(REVEAL_RADIUS_INDEX); recordIndex++) {
            Assertions.assertEquals(sourceCoverage.getRecordField(REVEAL_RADIUS_INDEX, recordIndex, SightCoverage.RECORD_FIELD_CACHED_FLAGS),
                                    targetCoverage.getRecordField(REVEAL_RADIUS_INDEX, recordIndex, SightCoverage.RECORD_FIELD_CACHED_FLAGS),
                                    "record " + recordIndex);
        }

        Assertions.assertNotEquals(targetHash, computeStateHash(target), "The ground reveal changed the cached flags.");
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
    }
}
