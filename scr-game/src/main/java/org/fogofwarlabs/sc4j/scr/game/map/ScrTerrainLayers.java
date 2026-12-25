package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainStorage;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Puts layers of the engine terrain of an SC:R game into the tiles and tile flags of its map ({@link GameMap}), the game memory that creep,
 * building placement, terrain replacement and saved games write: the tile IDs ({@link TerrainLayerKey#TILE}), the terrain bits of the tile
 * flags ({@link #TILE_FLAGS}), the creep ({@link #CREEP}) and the buildability ({@link TerrainLayerKey#BUILDABILITY}), and over the walk cells
 * the ground passability ({@link TerrainLayerKey#ofPassability} of {@link MovementLayer#GROUND}) and the elevation
 * ({@link TerrainLayerKey#ELEVATION}) that the terrain predicates give ({@link ScrTerrainGrid#isWalkable},
 * {@link ScrTerrainGrid#getElevation}). The engine terrain reads them at every query, so it never goes stale, and the game reports every write of
 * its own that changes them ({@link #reportChanges}).
 * <p>
 * The tiles and tile flags are SC:R state that the game hashes itself and writes into its saved games, so the engine terrain leaves every layer
 * out of its state hash and snapshot. The temporary creep bit of the tile flags ({@link MapTileFlags#TEMPORARY_CREEP}) and the creep graphics
 * follow the local view, so they can differ between machines and the game's hash leaves them out. The elevation follows the tiles. The ground
 * passability follows the tile flags and, on a partially walkable tile, the creep graphics, as the predicate reads them: there the
 * passability and its change reports can differ between machines, and no state hash covers them. The passability and the elevation take no writes.
 */
public final class ScrTerrainLayers {
    /**
     * The layer over the tiles that holds the terrain bits of each tile's flags ({@link GameMap#TERRAIN_FLAGS}): the high WORD of the flag DWORD.
     */
    public static final @NotNull TerrainLayerKey TILE_FLAGS = new TerrainLayerKey("scr.tile-flags", TerrainLayerKey.Grid.TILES,
                                                                                  TerrainLayerKey.LARGEST_MAXIMUM_VALUE);
    /**
     * The layer over the tiles that is {@code 1} where a tile has creep ({@link MapTileFlags#HAS_CREEP}).
     */
    public static final @NotNull TerrainLayerKey CREEP = new TerrainLayerKey("scr.creep", TerrainLayerKey.Grid.TILES, 1);

    /**
     * The passability layer of the ground units.
     */
    private static final @NotNull TerrainLayerKey GROUND_PASSABILITY = TerrainLayerKey.ofPassability(MovementLayer.GROUND);
    /**
     * The tile flags whose change changes the walkability of a tile's walk cells: the creep and the walkability bits it reads.
     */
    private static final int WALKABILITY_FLAGS = MapTileFlags.HAS_CREEP | MapTileFlags.WALKABLE | MapTileFlags.PARTIALLY_WALKABLE;
    /**
     * The tile flags that make the walkability of a tile's walk cells read the creep graphics: a partially walkable tile without creep.
     */
    private static final int GRAPHICS_WALKABILITY_FLAGS = MapTileFlags.HAS_CREEP | MapTileFlags.PARTIALLY_WALKABLE;

    /**
     * Reads and writes the tile IDs of a game's map as the cells of a terrain layer: a cell is a tile, its row-major index on the tile
     * grid.
     */
    private static final class TileStorage implements TerrainStorage {
        private final @NotNull Game game;

        private TileStorage(@NotNull Game game) {
            this.game = game;
        }

        /**
         * Reads the value of a cell.
         *
         * @param cell the cell index, inside the layer's grid
         * @return the value
         * @implSpec The tile's ID ({@link GameMap#getTileId(int)}).
         */
        @Override
        public int read(int cell) {
            return this.game.getMap().getTileId(cell);
        }

        /**
         * Writes the value of a cell.
         *
         * @param cell  the cell index, inside the layer's grid
         * @param value the value, {@code 0} up to the largest value of the layer
         * @implSpec Replaces the tile's ID ({@link GameMap#setTileId}).
         */
        @Override
        public void write(int cell, int value) {
            this.game.getMap().setTileId(cell, value);
        }

        /**
         * Checks whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
         *
         * @return {@code true} if the terrain leaves the layer out of its state hash and snapshot, {@code false} otherwise
         * @implSpec Returns {@code true}.
         */
        @Override
        public boolean isGameState() {
            return true;
        }
    }

    /**
     * Reads and writes one bit field of the tile flags of a game's map as the cells of a terrain layer: a cell is a tile, its row-major index on
     * the tile grid.
     */
    private static final class FlagStorage implements TerrainStorage {
        private final @NotNull Game game;

        private final int mask;
        private final int shift;
        /**
         * The value bits that read as set where the flags hold them clear, such as the buildability of a tile without
         * {@link MapTileFlags#UNBUILDABLE}.
         */
        private final int inversion;

        private FlagStorage(@NotNull Game game, int mask, boolean inverted) {
            this.game = game;

            this.mask      = mask;
            this.shift     = Integer.numberOfTrailingZeros(mask);
            this.inversion = inverted ? mask >>> this.shift : 0;
        }

        /**
         * Reads the value of a cell.
         *
         * @param cell the cell index, inside the layer's grid
         * @return the value
         * @implSpec The field's bits of the tile's flags.
         */
        @Override
        public int read(int cell) {
            return (this.game.getMap().getTileFlags(cell) & this.mask) >>> this.shift ^ this.inversion;
        }

        /**
         * Writes the value of a cell.
         *
         * @param cell  the cell index, inside the layer's grid
         * @param value the value, {@code 0} up to the largest value of the layer
         * @implSpec Replaces the field's bits of the tile's flags, keeping the others ({@link GameMap#setTileFlags}).
         */
        @Override
        public void write(int cell, int value) {
            GameMap map = this.game.getMap();

            map.setTileFlags(cell, map.getTileFlags(cell) & ~this.mask | (value ^ this.inversion) << this.shift & this.mask);
        }

        /**
         * Checks whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
         *
         * @return {@code true} if the terrain leaves the layer out of its state hash and snapshot, {@code false} otherwise
         * @implSpec Returns {@code true}.
         */
        @Override
        public boolean isGameState() {
            return true;
        }
    }

    /**
     * Reads a value of the terrain of a game's map at each walk cell as the cells of a terrain layer: a cell is a walk cell, its
     * row-major index on the walk grid. The values follow the map, so the storage takes no writes.
     */
    private abstract static class WalkCellStorage implements TerrainStorage {
        private final @NotNull Game game;

        private final int columnCount;

        private WalkCellStorage(@NotNull Game game, int columnCount) {
            this.game = game;

            this.columnCount = columnCount;
        }

        /**
         * Reads the value of a cell.
         *
         * @param cell the cell index, inside the layer's grid
         * @return the value
         * @implSpec The value of the walk cell in the game's terrain ({@link #readWalkCell}).
         */
        @Override
        public int read(int cell) {
            return this.readWalkCell(this.game.getTerrain(), cell % this.columnCount, cell / this.columnCount);
        }

        /**
         * Writes the value of a cell.
         *
         * @param cell  the cell index, inside the layer's grid
         * @param value the value, {@code 0} up to the largest value of the layer
         * @throws UnsupportedOperationException always: the values follow the tiles, the tile flags and the creep graphics of the map
         */
        @Override
        public void write(int cell, int value) {
            throw Exceptions.newUnsupportedOperationException("The SC:R walk cell values follow the map and take no write: cell {0}", cell);
        }

        /**
         * Checks whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
         *
         * @return {@code true} if the terrain leaves the layer out of its state hash and snapshot, {@code false} otherwise
         * @implSpec Returns {@code true}.
         */
        @Override
        public boolean isGameState() {
            return true;
        }


        /**
         * Reads the value of a walk cell.
         *
         * @param terrain the terrain of the game
         * @param column  the column of the walk cell
         * @param row     the row of the walk cell
         * @return the value
         */
        protected abstract int readWalkCell(@NotNull ScrTerrainGrid terrain, int column, int row);
    }

    /**
     * Reads the ground walkability of a game's map ({@link ScrTerrainGrid#isWalkable}): {@code 1} at a walkable walk cell. On a partially
     * walkable tile it follows the creep graphics of the local view, which can differ between machines.
     */
    private static final class WalkabilityStorage extends WalkCellStorage {
        private WalkabilityStorage(@NotNull Game game, int columnCount) {
            super(game, columnCount);
        }

        /**
         * Reads the value of a walk cell.
         *
         * @param terrain the terrain of the game
         * @param column  the column of the walk cell
         * @param row     the row of the walk cell
         * @return the value
         * @implSpec {@code 1} where the walk cell is walkable, {@code 0} elsewhere.
         */
        @Override
        protected int readWalkCell(@NotNull ScrTerrainGrid terrain, int column, int row) {
            return terrain.isWalkable(column, row) ? 1 : 0;
        }
    }

    /**
     * Reads the elevation of a game's map ({@link ScrTerrainGrid#getElevation}).
     */
    private static final class ElevationStorage extends WalkCellStorage {
        private ElevationStorage(@NotNull Game game, int columnCount) {
            super(game, columnCount);
        }

        /**
         * Reads the value of a walk cell.
         *
         * @param terrain the terrain of the game
         * @param column  the column of the walk cell
         * @param row     the row of the walk cell
         * @return the value
         * @implSpec The walk cell's elevation.
         */
        @Override
        protected int readWalkCell(@NotNull ScrTerrainGrid terrain, int column, int row) {
            return terrain.getElevation(column, row);
        }
    }


    /**
     * Registers the layers in the tiles and tile flags on a game definition: the tiles and the buildability as the map's layers, the terrain bits
     * and the creep as layers of SC:R's own, each in a storage over the tiles or tile flags of the game's map, and the ground passability and the
     * elevation as the map's layers in storages over the terrain predicates.
     *
     * @param definition the open definition builder
     * @return the definition builder, for chaining
     * @throws IllegalStateException if the definition builder is closed
     */
    public static GameDefinition.@NotNull Builder register(GameDefinition.@NotNull Builder definition) {
        return definition.setTerrainStorage(TerrainLayerKey.TILE, (context, grid) -> new TileStorage(context.require(Game.SYSTEM_KEY)))
                         .setTerrainStorage(TILE_FLAGS,
                                            (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY), GameMap.TERRAIN_FLAGS, false))
                         .setTerrainStorage(CREEP,
                                            (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY), MapTileFlags.HAS_CREEP, false))
                         .setTerrainStorage(TerrainLayerKey.BUILDABILITY,
                                            (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY), MapTileFlags.UNBUILDABLE, true))
                         .setTerrainStorage(GROUND_PASSABILITY,
                                            (context, grid) -> new WalkabilityStorage(context.require(Game.SYSTEM_KEY), grid.getColumnCount()))
                         .setTerrainStorage(TerrainLayerKey.ELEVATION,
                                            (context, grid) -> new ElevationStorage(context.require(Game.SYSTEM_KEY), grid.getColumnCount()));
    }

    /**
     * Reports the game's writes of its tiles, of the terrain bits of its tile flags and of the creep graphics to the engine terrain of its
     * attached map ({@link GameTerrain#reportChange}): a changed tile ID changes the {@link TerrainLayerKey#TILE} layer and the elevation
     * of the tile's walk cells, changed terrain bits change the {@link #TILE_FLAGS} layer, the {@link #CREEP} and buildability layers when their
     * bit changed and the ground passability of the tile's walk cells when a bit the walkability reads changed, and changed creep graphics of a
     * partially walkable tile without creep change the ground passability of its walk cells. The creep graphics are heard on the creep field the
     * game has then ({@link CreepField#setGraphicsCacheListener}).
     *
     * @param game the game, whose map is attached
     * @throws IllegalStateException if the game has no attached map
     */
    public static void reportChanges(@NotNull Game game) {
        GameTerrain terrain = game.getEngineGame().getTerrain();
        int width = game.getMap().getWidth();

        game.getMap().setTerrainFlagsListener((tileIndex, previousFlags, flags) -> {
            int column = tileIndex % width;
            int row = tileIndex / width;
            int changed = previousFlags ^ flags;

            terrain.reportChange(TILE_FLAGS, column, row, column, row);

            if ((changed & MapTileFlags.HAS_CREEP) != 0) {
                terrain.reportChange(CREEP, column, row, column, row);
            }

            if ((changed & MapTileFlags.UNBUILDABLE) != 0) {
                terrain.reportChange(TerrainLayerKey.BUILDABILITY, column, row, column, row);
            }

            if ((changed & WALKABILITY_FLAGS) != 0) {
                reportWalkCells(terrain, GROUND_PASSABILITY, column, row);
            }
        });

        game.getMap().setTileListener((tileIndex, previousId, id) -> {
            int column = tileIndex % width;
            int row = tileIndex / width;

            terrain.reportChange(TerrainLayerKey.TILE, column, row, column, row);
            reportWalkCells(terrain, TerrainLayerKey.ELEVATION, column, row);
        });

        CreepField creep = game.getCreepField();

        if (creep != null) {
            creep.setGraphicsCacheListener((tileIndex, previousValue, value) -> {
                if ((game.getMap().getTileFlags(tileIndex) & GRAPHICS_WALKABILITY_FLAGS) == MapTileFlags.PARTIALLY_WALKABLE) {
                    reportWalkCells(terrain, GROUND_PASSABILITY, tileIndex % width, tileIndex / width);
                }
            });
        }
    }


    /**
     * Reports a change of a layer over the walk cells in the walk cells of one tile.
     *
     * @param terrain the engine terrain
     * @param key     the layer over the walk cells
     * @param column  the column of the tile
     * @param row     the row of the tile
     */
    private static void reportWalkCells(@NotNull GameTerrain terrain, @NotNull TerrainLayerKey key, int column, int row) {
        int firstColumn = column * TerrainTileset.MINI_TILES_PER_ROW;
        int firstRow = row * TerrainTileset.MINI_TILES_PER_ROW;
        int lastColumn = firstColumn + TerrainTileset.MINI_TILES_PER_ROW - 1;
        int lastRow = firstRow + TerrainTileset.MINI_TILES_PER_ROW - 1;

        terrain.reportChange(key, firstColumn, firstRow, lastColumn, lastRow);
    }


    private ScrTerrainLayers() {
    }
}
