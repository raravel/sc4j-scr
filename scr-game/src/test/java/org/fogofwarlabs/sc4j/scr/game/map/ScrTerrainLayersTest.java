package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks that the engine terrain of an SC:R game reads its creep, buildability and terrain flags from the game's tile flags, its ground
 * passability and elevation from the native terrain predicates, and hears the game's writes of them and of the creep graphics they read.
 */
@RequiresInstallation
final class ScrTerrainLayersTest {
    /**
     * The ticks of the replay the test plays, long enough for the creep of the hatcheries to spread.
     */
    private static final int PLAYED_TICKS = 2000;

    /**
     * The passability layer of the ground units.
     */
    private static final @NotNull TerrainLayerKey GROUND_PASSABILITY = TerrainLayerKey.ofPassability(MovementLayer.GROUND);

    private static @NotNull ReplayPlayer createPlayer(@NotNull InstallationTestResources resources) throws IOException {
        GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        return playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
    }

    /**
     * Finds a tile whose walkability reads the creep graphics: partially walkable and without creep.
     */
    private static int findPartiallyWalkableTile(@NotNull GameMap map) {
        for (int tileIndex = 0; tileIndex < map.getTileCount(); tileIndex++) {
            if ((map.getTileFlags(tileIndex) & (MapTileFlags.PARTIALLY_WALKABLE | MapTileFlags.HAS_CREEP)) == MapTileFlags.PARTIALLY_WALKABLE) {
                return tileIndex;
            }
        }

        return Assertions.fail("The map has no partially walkable tile without creep.");
    }

    /**
     * Finds the megatile ID ({@link CreepField#GRAPHICS_MEGATILE_MASK}) of another tile that differs from the megatile of the given tile.
     */
    private static int findOtherGraphics(@NotNull GameMap map, @NotNull CreepField creep, int tileIndex) {
        int megatile = creep.getGraphicsCache(tileIndex) & CreepField.GRAPHICS_MEGATILE_MASK;

        for (int otherIndex = 0; otherIndex < map.getTileCount(); otherIndex++) {
            int graphics = creep.getGraphicsCache(otherIndex) & CreepField.GRAPHICS_MEGATILE_MASK;

            if (graphics != megatile) {
                return graphics;
            }
        }

        return Assertions.fail("The map shows one megatile only.");
    }

    private static void assertLayersFollowTileFlags(@NotNull GameMap map, @NotNull GameTerrain terrain) {
        for (int row = 0; row < map.getHeight(); row++) {
            for (int column = 0; column < map.getWidth(); column++) {
                int flags = map.getTileFlags(column, row);
                String tile = column + ", " + row;

                Assertions.assertEquals((flags & MapTileFlags.HAS_CREEP) != 0 ? 1 : 0, terrain.get(ScrTerrainLayers.CREEP, column, row), tile);
                Assertions.assertEquals((flags & MapTileFlags.UNBUILDABLE) == 0, terrain.isBuildable(column, row), tile);
                Assertions.assertEquals(flags >>> Short.SIZE, terrain.get(ScrTerrainLayers.TILE_FLAGS, column, row), tile);
            }
        }
    }

    private static void assertWalkCellsFollowTerrain(@NotNull ScrTerrainGrid scrTerrain, @NotNull GameTerrain terrain) {
        GridTopology walkGrid = terrain.getWalkGrid();

        for (int row = 0; row < walkGrid.getRowCount(); row++) {
            for (int column = 0; column < walkGrid.getColumnCount(); column++) {
                String cell = column + ", " + row;

                Assertions.assertEquals(scrTerrain.isWalkable(column, row), terrain.isPassable(MovementLayer.GROUND, column, row), cell);
                Assertions.assertEquals(scrTerrain.getElevation(column, row), terrain.getElevation(column, row), cell);
            }
        }
    }


    @ExtendWith(GameResourcesExtension.class)
    @Test
    void the_engine_terrain_reads_the_tile_flags_and_hears_the_spread_of_the_creep(@NotNull InstallationTestResources resources) throws Exception {
        ReplayPlayer player = createPlayer(resources);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = player.getSimulation().getGame();
        GameTerrain terrain = engineGame.getTerrain();
        Game game = engineGame.getSystem(Game.SYSTEM_KEY);
        GameMap map = game.getMap();
        Set<TerrainLayerKey> changedLayers = new HashSet<>();
        int changeCount = terrain.getChangeCount();

        Assertions.assertTrue(terrain.isInGameStorage(ScrTerrainLayers.CREEP));
        Assertions.assertTrue(terrain.isInGameStorage(ScrTerrainLayers.TILE_FLAGS));
        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.BUILDABILITY));
        Assertions.assertTrue(terrain.isInGameStorage(GROUND_PASSABILITY));
        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.ELEVATION));
        assertLayersFollowTileFlags(map, terrain);
        assertWalkCellsFollowTerrain(game.getTerrain(), terrain);

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changedLayers.add(key));

        for (int tick = 0; tick < PLAYED_TICKS && player.runTick(); tick++) {
            Assertions.assertEquals(0, player.getMismatchCount());
        }

        Assertions.assertTrue(changedLayers.contains(ScrTerrainLayers.CREEP), "The spread of the creep is heard.");
        Assertions.assertTrue(changedLayers.contains(ScrTerrainLayers.TILE_FLAGS), "The writes of the terrain flags are heard.");
        Assertions.assertTrue(changedLayers.contains(GROUND_PASSABILITY), "The walkability of the creep is heard.");
        Assertions.assertTrue(terrain.getChangeCount() > changeCount, "The reported writes count as changes of the terrain.");
        assertLayersFollowTileFlags(map, terrain);
        assertWalkCellsFollowTerrain(game.getTerrain(), terrain);
    }

    @ExtendWith(GameResourcesExtension.class)
    @Test
    void the_engine_terrain_hears_the_creep_graphics_of_a_partially_walkable_tile(@NotNull InstallationTestResources resources) throws Exception {
        ReplayPlayer player = createPlayer(resources);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = player.getSimulation().getGame();
        GameTerrain terrain = engineGame.getTerrain();
        Game game = engineGame.getSystem(Game.SYSTEM_KEY);
        GameMap map = game.getMap();
        CreepField creep = game.getCreepField();
        List<int[]> reports = new ArrayList<>();

        Assertions.assertNotNull(creep);

        int tileIndex = findPartiallyWalkableTile(map);
        int graphics = creep.getGraphicsCache(tileIndex);
        int otherGraphics = findOtherGraphics(map, creep, tileIndex);
        int flags = map.getTileFlags(tileIndex);
        int firstColumn = tileIndex % map.getWidth() * TerrainTileset.MINI_TILES_PER_ROW;
        int firstRow = tileIndex / map.getWidth() * TerrainTileset.MINI_TILES_PER_ROW;
        int lastColumn = firstColumn + TerrainTileset.MINI_TILES_PER_ROW - 1;
        int lastRow = firstRow + TerrainTileset.MINI_TILES_PER_ROW - 1;

        terrain.addListener((key, changedFirstColumn, changedFirstRow, changedLastColumn, changedLastRow) -> {
            if (key.equals(GROUND_PASSABILITY)) {
                reports.add(new int[]{changedFirstColumn, changedFirstRow, changedLastColumn, changedLastRow});
            }
        });

        creep.updateGraphicsCache(tileIndex, graphics | CreepField.GRAPHICS_REFRESH_FLAG);

        Assertions.assertTrue(reports.isEmpty(), "The redraw flag of the creep graphics is not heard.");

        creep.updateGraphicsCache(tileIndex, otherGraphics);

        Assertions.assertEquals(flags, map.getTileFlags(tileIndex));
        Assertions.assertEquals(1, reports.size());
        Assertions.assertArrayEquals(new int[]{firstColumn, firstRow, lastColumn, lastRow}, reports.getFirst());
        assertWalkCellsFollowTerrain(game.getTerrain(), terrain);
    }
}
