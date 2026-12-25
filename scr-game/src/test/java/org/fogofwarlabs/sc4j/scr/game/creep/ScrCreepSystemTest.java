package org.fogofwarlabs.sc4j.scr.game.creep;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the creep system of an SC:R game: the creep recession it installs once, the state hash of the installed creep parts and their snapshot.
 */
final class ScrCreepSystemTest {
    private static final int COUNTDOWN = 3;
    private static final int OTHER_COUNTDOWN = 4;

    /**
     * The tile groups of the empty fixture tileset.
     */
    private static final int TERRAIN_GROUP_COUNT = 3;
    /**
     * The bytes of one fixture megatile: its minitile words.
     */
    private static final int TERRAIN_MEGATILE_BYTES = TerrainTileset.MINI_TILES_PER_ROW * TerrainTileset.MINI_TILES_PER_ROW * Short.BYTES;

    /**
     * The width and height of the fixture map in tiles.
     */
    private static final int MAP_DIMENSION = 1;
    private static final int MAP_TILE_COUNT = MAP_DIMENSION * MAP_DIMENSION;

    private static long computeStateHash(@NotNull ScrCreepSystem system) {
        StateHash hash = new StateHash();

        system.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }

    private static @NotNull CreepRecession createRecession(int countdown) {
        return new CreepRecession(countdown, CreepRecession.RECORD_COUNT, new int[CreepRecession.LIST_COUNT]);
    }

    private static @NotNull CreepField createField() throws IOException {
        GameMap map = new GameMap(MAP_DIMENSION, MAP_DIMENSION, 0, new int[MAP_TILE_COUNT]);
        TerrainTileset terrain = TerrainTileset.parse(new byte[TERRAIN_GROUP_COUNT * TerrainTileset.CV5_RECORD_SIZE],
                                                      new byte[TERRAIN_MEGATILE_BYTES]);

        map.initializeOverlayTiles();

        return new CreepField(map, terrain, new int[MAP_TILE_COUNT]);
    }


    @Test
    void set_recession_should_install_the_creep_recession_once() {
        ScrCreepSystem system = new ScrCreepSystem();
        CreepRecession recession = createRecession(COUNTDOWN);

        Assertions.assertNull(system.getField());
        Assertions.assertNull(system.getRecession());

        system.setRecession(recession);

        Assertions.assertSame(recession, system.getRecession());
        Assertions.assertThrows(IllegalStateException.class, () -> system.setRecession(createRecession(COUNTDOWN)));
    }

    @Test
    void contribute_state_hash_should_mix_the_installed_recession_state() {
        ScrCreepSystem emptySystem = new ScrCreepSystem();
        ScrCreepSystem system = new ScrCreepSystem();
        ScrCreepSystem otherSystem = new ScrCreepSystem();

        system.setRecession(createRecession(COUNTDOWN));
        otherSystem.setRecession(createRecession(OTHER_COUNTDOWN));

        Assertions.assertNotEquals(computeStateHash(emptySystem), computeStateHash(system));
        Assertions.assertNotEquals(computeStateHash(system), computeStateHash(otherSystem));
    }

    @Test
    void read_snapshot_should_restore_the_creep_field_and_recession_state() throws IOException {
        ScrCreepSystem source = new ScrCreepSystem();
        ScrCreepSystem target = new ScrCreepSystem();
        CreepField sourceField = createField();
        CreepRecession targetRecession = createRecession(OTHER_COUNTDOWN);

        source.setField(sourceField);
        source.setRecession(createRecession(COUNTDOWN));
        target.setField(createField());
        target.setRecession(targetRecession);
        sourceField.finishInitialization();

        Assertions.assertNotEquals(computeStateHash(source), computeStateHash(target));

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(COUNTDOWN, targetRecession.getCountdown());
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
    }

    @Test
    void read_snapshot_should_reject_a_snapshot_without_creep_recession() {
        ScrCreepSystem source = new ScrCreepSystem();
        ScrCreepSystem target = new ScrCreepSystem();

        target.setRecession(createRecession(COUNTDOWN));

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }
}
