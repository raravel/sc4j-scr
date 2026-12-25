package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocation;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocations;
import org.fogofwarlabs.sc4j.scr.game.map.ScrMapModelUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMapScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks the ground and air elevation filters of completed units and the map locations as the trigger regions of the game.
 */
@RequiresInstallation
final class TriggerLocationsTest {
    private static final int CREATION_POSITION_X = 3560;
    private static final int CREATION_POSITION_Y = 2160;
    private static final int POSITION_DISTANCE_TILES = 3;
    private static final int LOW_GROUND_HEIGHT = 0;

    private static final int LOCATION_INDEX = 7;
    private static final int LOCATION_LEFT = 100;
    private static final int LOCATION_TOP = 100;
    private static final int LOCATION_RIGHT = 163;
    private static final int LOCATION_BOTTOM = 131;
    private static final int OUTSIDE_CENTER = -50;
    /**
     * A left bound whose every byte differs from {@link #LOCATION_LEFT}.
     */
    private static final int WRITTEN_LEFT = 0x01010101;


    /**
     * Asserts that the elevation filter reads the tile under the sprite rather than the unit position storage.
     *
     * @param unitType      the ground or flying unit type
     * @param elevationFlag the low-ground elevation flag of the unit type
     * @throws IOException if the installation or replay cannot be loaded
     */
    private static void assertSpriteElevation(int unitType, int elevationFlag) throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            TerrainTileset terrain = data.getTerrainTileset(runtime.getGame().getMap().getTileset());

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit unit = RunningGameScenario.createUnit(game, unitType, CREATION_POSITION_X, CREATION_POSITION_Y, RunningGameScenario.HUMAN);
                Sprite sprite = unit.getSpriteOrNull();

                Assertions.assertNotNull(sprite);
                Assertions.assertNotEquals(0, unit.getStatus() & UnitStatusFlags.COMPLETED);
                Assertions.assertEquals(unitType == ScrUnitIds.TERRAN_WRAITH, (unit.getStatus() & UnitStatusFlags.FLYING) != 0);

                GameMap map = game.getMap();
                int destinationX = sprite.getX() + POSITION_DISTANCE_TILES * TerrainTileset.TILE_SIZE;
                int lowIndex = sprite.getY() / TerrainTileset.TILE_SIZE * map.getWidth() + sprite.getX() / TerrainTileset.TILE_SIZE;
                int highIndex = sprite.getY() / TerrainTileset.TILE_SIZE * map.getWidth() + destinationX / TerrainTileset.TILE_SIZE;
                int lowTile = GameMapScenario.findTileAtHeight(terrain, sprite.getX(), sprite.getY(), LOW_GROUND_HEIGHT);
                int highTile = GameMapScenario.findTileAtHeight(terrain, destinationX, sprite.getY(), TerrainTileset.HIGH_GROUND_HEIGHT);

                Assertions.assertNotEquals(lowIndex, highIndex);
                Assertions.assertTrue(highIndex < map.getTileCount());
                Assertions.assertTrue(lowTile >= 0 && highTile >= 0, "Installed terrain must represent both required heights.");
                Assertions.assertTrue(map.hasOverlayTiles());

                map.restoreTileId(lowIndex, lowTile);
                map.restoreTileId(highIndex, highTile);
                map.restoreOverlayTileId(lowIndex, 0);
                map.restoreOverlayTileId(highIndex, 0);

                Assertions.assertTrue(game.getTriggerLocations().isExcludedByElevation(terrain, unit, elevationFlag));

                unit.setPositionX(destinationX);
                unit.setPositionY(sprite.getY());

                Assertions.assertNotEquals(unit.getPositionX(), sprite.getX(), "Public unit position storage must differ from the sprite.");
                Assertions.assertTrue(game.getTriggerLocations().isExcludedByElevation(terrain, unit, elevationFlag));
                Assertions.assertFalse(game.getTriggerLocations().isExcludedByElevation(terrain, unit,
                                                                                        elevationFlag << TerrainTileset.HIGH_GROUND_HEIGHT));
            });
        }
    }


    @Test
    void ground_elevation_should_read_the_sprite_before_unit_position_storage() throws IOException {
        assertSpriteElevation(ScrUnitIds.TERRAN_MARINE, TriggerLocations.GROUND_ELEVATION_FLAG);
    }

    @Test
    void air_elevation_should_still_read_the_ground_under_the_sprite() throws IOException {
        assertSpriteElevation(ScrUnitIds.TERRAN_WRAITH, TriggerLocations.AIR_ELEVATION_FLAG);
    }

    @Test
    void trigger_regions_resolve_the_game_locations_and_move_them_with_the_native_clamp() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            ScrTriggerContext context = runtime.getGame().getTriggerContext();

            Assertions.assertNotNull(context);

            TriggerRegions regions = context.requireRegions();
            TriggerLocation location = context.getLocation(LOCATION_INDEX);
            MapLocation named = runtime.getGame().getEngineGame().getMap().get(ScrMapModelUtils.LOCATIONS).getLocation(LOCATION_INDEX);
            MapLocation foreign = MapLocations.read(ChkFile.parseTolerant(new byte[0])).getLocation(LOCATION_INDEX);
            RectangleRegion other = new RectangleRegion("other", LOCATION_LEFT, LOCATION_TOP, LOCATION_RIGHT, LOCATION_BOTTOM);
            int namedLeft = named.getLeft();
            List<WorldRegion> changes = new ArrayList<>();

            location.setBounds(LOCATION_LEFT, LOCATION_TOP, LOCATION_RIGHT, LOCATION_BOTTOM);
            regions.addChangeListener((region, current) -> {
                changes.add(region);
                changes.add(current);
            });

            Assertions.assertSame(location, regions.resolve(named));
            Assertions.assertSame(other, regions.resolve(other));
            Assertions.assertSame(location, regions.resolve(location), "The game's location is no region the map names.");
            Assertions.assertSame(foreign, regions.resolve(foreign));
            Assertions.assertTrue(regions.isMovable(named));
            Assertions.assertFalse(regions.isMovable(other));
            Assertions.assertFalse(regions.isMovable(location));
            Assertions.assertFalse(regions.isMovable(foreign), "A location of another map is no location of the game's map.");
            Assertions.assertTrue(location.contains(LOCATION_LEFT, LOCATION_BOTTOM));
            Assertions.assertFalse(location.contains(LOCATION_RIGHT + 1, LOCATION_TOP));

            regions.move(named, OUTSIDE_CENTER, OUTSIDE_CENTER);

            Assertions.assertEquals(0, location.getLeft());
            Assertions.assertEquals(0, location.getTop());
            Assertions.assertEquals(LOCATION_RIGHT - LOCATION_LEFT, location.getRight());
            Assertions.assertEquals(LOCATION_BOTTOM - LOCATION_TOP, location.getBottom());
            Assertions.assertEquals(List.of(named, location), changes);
            Assertions.assertEquals(namedLeft, named.getLeft(), "The map's location never moves.");

            regions.move(named, location.getCenterX(), location.getCenterY());

            Assertions.assertEquals(List.of(named, location), changes);
            Assertions.assertThrows(IllegalArgumentException.class, () -> regions.move(other, 0, 0));
            Assertions.assertThrows(IllegalArgumentException.class, () -> regions.move(location, 0, 0));
        }
    }

    @Test
    void location_bound_dword_write_moves_the_location_once() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Game game = runtime.getGame();
            ScrTriggerContext context = game.getTriggerContext();

            Assertions.assertNotNull(context);

            TriggerLocation location = context.getLocation(LOCATION_INDEX);
            ClassicAddressSpace space = ClassicAddressSpace.create(context, game);
            int leftOffset = ScrTriggerContext.LOCATIONS_OFFSET + LOCATION_INDEX * ScrTriggerContext.LOCATION_RECORD_SIZE;
            int address = ClassicAddressSpace.GAME_DATA_ADDRESS + leftOffset;
            MapLocation named = game.getEngineGame().getMap().get(ScrMapModelUtils.LOCATIONS).getLocation(LOCATION_INDEX);
            List<WorldRegion> changes = new ArrayList<>();

            location.setBounds(LOCATION_LEFT, LOCATION_TOP, LOCATION_RIGHT, LOCATION_BOTTOM);
            context.requireRegions().addChangeListener((region, current) -> {
                changes.add(region);
                changes.add(current);
            });

            space.writeDword(address, WRITTEN_LEFT);

            Assertions.assertEquals(WRITTEN_LEFT, location.getLeft());
            Assertions.assertEquals(WRITTEN_LEFT, space.readDword(address));
            Assertions.assertEquals(List.of(named, location), changes, "The listeners hear the map's location and the game's location.");
        }
    }
}
