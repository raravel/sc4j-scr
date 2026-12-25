package org.fogofwarlabs.sc4j.scr.game.path;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainRegionLookupUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the request changes a failed local path search retains, the bounds of the route slots of a {@link PathRequest} and its snapshot.
 */
final class PathRequestTest {
    /**
     * The width and height of the test map in tiles.
     */
    private static final int MAP_SIDE_TILES = 8;
    private static final int TILE_COUNT = MAP_SIDE_TILES * MAP_SIDE_TILES;
    /**
     * The number of terrain tile groups and minitile flag bytes of the parsed tileset.
     */
    private static final int TILE_GROUP_COUNT = 3;
    private static final int MINIATURE_FLAG_BYTES = 32;
    /**
     * The destination position of the failed search.
     */
    private static final int DESTINATION_POSITION = 0x10001;

    /**
     * The last route slot of a request and the route slot count, the first index past the slots.
     */
    private static final int LAST_ROUTE_SLOT = 49;
    private static final int ROUTE_SLOT_COUNT = 50;
    /**
     * The region WORD and the waypoint written into the last route slot.
     */
    private static final int REGION_WORD = 0xFFFF;
    private static final int WAYPOINT = 0x87654321;
    /**
     * The target unit slot and the packed exclusion rectangle of the target that a former search left in the request.
     */
    private static final int TARGET_UNIT = 7;
    private static final long EXCLUSION_RECTANGLE = 0x0040_0030_0020_0010L;
    /**
     * The signed full region count and the local maximum heap count of the snapshot request.
     */
    private static final byte FULL_REGION_COUNT = -1;
    private static final short LOCAL_MAXIMUM_HEAP_COUNT = 150;

    /**
     * The snapshot part of one request.
     */
    private static final class RequestPart implements SnapshotContributor {
        private final @NotNull PathRequest request;

        private RequestPart(@NotNull PathRequest request) {
            this.request = request;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.request.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.request.readSnapshot(reader);
        }
    }

    /**
     * The search writes the looked-up regions and resets the request flags before it reads the unit dimensions, which fail here because the game has
     * no data.
     */
    @Test
    void search_should_retain_partial_request_changes_when_it_fails() throws IOException {
        GameMap map = new GameMap(MAP_SIDE_TILES, MAP_SIDE_TILES, 0, new int[TILE_COUNT], new int[TILE_COUNT]);
        TerrainTileset tileset = TerrainTileset.parse(new byte[TILE_GROUP_COUNT * TerrainTileset.CV5_RECORD_SIZE], new byte[MINIATURE_FLAG_BYTES]);
        TerrainContours contours = TerrainContours.createWithoutBoundaries(map, tileset);
        int region = TerrainRegionLookupUtils.lookup(contours.getRegions(), 0, 0);
        Game game = Game.create(null, map, 0);

        game.getPathSystem().setTerrainContours(contours);

        PathRequest request = new PathRequest();

        request.sourcePosition      = 0;
        request.destinationPosition = DESTINATION_POSITION;
        request.adjustedDestination = -1;
        request.destinationAdjusted = 1;
        request.sourceRegion        = -1;
        request.destinationRegion   = -1;

        Assertions.assertThrows(NullPointerException.class, () -> new LocalPathSearch().search(game, UnitTestUtils.createUnit(1), request, false));

        Assertions.assertEquals(region, request.sourceRegion);
        Assertions.assertEquals(region, request.destinationRegion);
        Assertions.assertEquals(DESTINATION_POSITION, request.adjustedDestination);
        Assertions.assertEquals(0, request.destinationAdjusted);

        Game absentTerrain = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);

        Assertions.assertThrows(UnsupportedOperationException.class,
                                () -> new LocalPathSearch().search(absentTerrain, UnitTestUtils.createUnit(1), (PathRequest) null, false));
    }

    @Test
    void route_slots_store_signed_regions_and_reject_out_of_bounds_indices() {
        PathRequest request = new PathRequest();

        request.setRegion(LAST_ROUTE_SLOT, REGION_WORD);
        request.setWaypoint(LAST_ROUTE_SLOT, WAYPOINT);

        Assertions.assertEquals(-1, request.getRegion(LAST_ROUTE_SLOT));
        Assertions.assertEquals(WAYPOINT, request.getWaypoint(LAST_ROUTE_SLOT));

        for (int index : new int[]{-1, ROUTE_SLOT_COUNT, Integer.MIN_VALUE, Integer.MAX_VALUE, 1 << 30}) {
            Assertions.assertThrows(ArrayIndexOutOfBoundsException.class, () -> request.getRegion(index));
            Assertions.assertThrows(ArrayIndexOutOfBoundsException.class, () -> request.setRegion(index, 0));
            Assertions.assertThrows(ArrayIndexOutOfBoundsException.class, () -> request.getWaypoint(index));
            Assertions.assertThrows(ArrayIndexOutOfBoundsException.class, () -> request.setWaypoint(index, 0));
        }

        Assertions.assertEquals(-1, request.getRegion(LAST_ROUTE_SLOT));
        Assertions.assertEquals(WAYPOINT, request.getWaypoint(LAST_ROUTE_SLOT));
    }

    /**
     * A search reads the exclusion rectangle a former search of a target unit left in the request, so the snapshot holds every field of the request.
     */
    @Test
    void snapshot_should_restore_every_field_of_the_request() throws IOException {
        PathRequest source = new PathRequest();
        PathRequest target = new PathRequest();

        source.targetUnitIndex       = TARGET_UNIT;
        source.exclusionRectangle    = EXCLUSION_RECTANGLE;
        source.fullRegionCount       = FULL_REGION_COUNT;
        source.localMaximumHeapCount = LOCAL_MAXIMUM_HEAP_COUNT;

        source.setRegion(LAST_ROUTE_SLOT, REGION_WORD);
        source.setWaypoint(LAST_ROUTE_SLOT, WAYPOINT);

        Assertions.assertNotEquals(target.computeStateHash(0), source.computeStateHash(0));

        SystemSnapshotScenario.copySnapshot(new RequestPart(source), new RequestPart(target));

        Assertions.assertEquals(EXCLUSION_RECTANGLE, target.exclusionRectangle);
        Assertions.assertEquals(FULL_REGION_COUNT, target.fullRegionCount);
        Assertions.assertEquals(source.computeStateHash(0), target.computeStateHash(0));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(new RequestPart(source)),
                                     SystemSnapshotScenario.captureSnapshot(new RequestPart(target)));
    }
}
