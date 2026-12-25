package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the movement state of a unit as unit pool columns ({@link #COLUMNS}): the speed increase and decrease bytes, the flingy type, the
 * movement state, the movement destination and path recalculation countdowns, the terrain collision box, the flyer repulsion state, the edge
 * indices of the unit finder and the path index, which movement, the path finder, the unit finder, combat, the spells and production read. Every
 * column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized;
 * {@link Unit} reads and writes the columns through its accessors.
 */
public final class UnitMovementState {
    /**
     * The speed increase BYTE, nonzero under a speed bonus ({@link Unit#getSpeedIncreaseByte()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SPEED_INCREASE_COLUMN = ColumnKey.ofInt("speedIncrease", 0, ColumnReset.KEEP);
    /**
     * The speed decrease BYTE, nonzero under a slowing effect ({@link Unit#getSpeedDecreaseByte()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SPEED_DECREASE_COLUMN = ColumnKey.ofInt("speedDecrease", 0, ColumnReset.KEEP);
    /**
     * The flingy type WORD that drives the unit's movement ({@link Unit#getFlingyType()}).
     */
    public static final @NotNull ColumnKey<IntColumn> FLINGY_TYPE_COLUMN = ColumnKey.ofInt("flingyType", 0, ColumnReset.KEEP);
    /**
     * The movement state BYTE ({@link Unit#getMovementState()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MOVEMENT_STATE_COLUMN = ColumnKey.ofInt("movementState", 0, ColumnReset.KEEP);
    /**
     * The frames until the movement destination is refreshed, a BYTE ({@link Unit#getMovementDestinationCountdown()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MOVEMENT_DESTINATION_COUNTDOWN_COLUMN = ColumnKey.ofInt("movementDestinationCountdown", 0,
                                                                                                              ColumnReset.KEEP);
    /**
     * The frames until the path is recalculated, a BYTE ({@link Unit#getPathRecalculationCountdown()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PATH_RECALCULATION_COUNTDOWN_COLUMN = ColumnKey.ofInt("pathRecalculationCountdown", 0,
                                                                                                            ColumnReset.KEEP);
    /**
     * The left edge WORD of the terrain collision box ({@link Unit#getTerrainCollisionLeft()}).
     */
    public static final @NotNull ColumnKey<IntColumn> TERRAIN_COLLISION_LEFT_COLUMN = ColumnKey.ofInt("terrainCollisionLeft", 0, ColumnReset.KEEP);
    /**
     * The top edge WORD of the terrain collision box ({@link Unit#getTerrainCollisionTop()}).
     */
    public static final @NotNull ColumnKey<IntColumn> TERRAIN_COLLISION_TOP_COLUMN = ColumnKey.ofInt("terrainCollisionTop", 0, ColumnReset.KEEP);
    /**
     * The right edge WORD of the terrain collision box ({@link Unit#getTerrainCollisionRight()}).
     */
    public static final @NotNull ColumnKey<IntColumn> TERRAIN_COLLISION_RIGHT_COLUMN = ColumnKey.ofInt("terrainCollisionRight", 0, ColumnReset.KEEP);
    /**
     * The bottom edge WORD of the terrain collision box ({@link Unit#getTerrainCollisionBottom()}).
     */
    public static final @NotNull ColumnKey<IntColumn> TERRAIN_COLLISION_BOTTOM_COLUMN = ColumnKey.ofInt("terrainCollisionBottom", 0,
                                                                                                        ColumnReset.KEEP);
    /**
     * The flyer repulsion flags BYTE ({@link Unit#getRepulsionFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REPULSION_FLAGS_COLUMN = ColumnKey.ofInt("repulsionFlags", 0, ColumnReset.KEEP);
    /**
     * The flyer repulsion direction BYTE ({@link Unit#getRepulsionDirection()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REPULSION_DIRECTION_COLUMN = ColumnKey.ofInt("repulsionDirection", 0, ColumnReset.KEEP);
    /**
     * The horizontal cell BYTE of the flyer repulsion grid ({@link Unit#getRepulsionCellX()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REPULSION_CELL_X_COLUMN = ColumnKey.ofInt("repulsionCellX", 0, ColumnReset.KEEP);
    /**
     * The vertical cell BYTE of the flyer repulsion grid ({@link Unit#getRepulsionCellY()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REPULSION_CELL_Y_COLUMN = ColumnKey.ofInt("repulsionCellY", 0, ColumnReset.KEEP);
    /**
     * The index of the left edge in the horizontal sorted edge list of the unit finder ({@link Unit#getMinimumHorizontalEdgeIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MINIMUM_HORIZONTAL_EDGE_COLUMN = ColumnKey.ofInt("minimumHorizontalEdge", 0, ColumnReset.KEEP);
    /**
     * The index of the right edge in the horizontal sorted edge list of the unit finder ({@link Unit#getMaximumHorizontalEdgeIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MAXIMUM_HORIZONTAL_EDGE_COLUMN = ColumnKey.ofInt("maximumHorizontalEdge", 0, ColumnReset.KEEP);
    /**
     * The index of the top edge in the vertical sorted edge list of the unit finder ({@link Unit#getMinimumVerticalEdgeIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MINIMUM_VERTICAL_EDGE_COLUMN = ColumnKey.ofInt("minimumVerticalEdge", 0, ColumnReset.KEEP);
    /**
     * The index of the bottom edge in the vertical sorted edge list of the unit finder ({@link Unit#getMaximumVerticalEdgeIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MAXIMUM_VERTICAL_EDGE_COLUMN = ColumnKey.ofInt("maximumVerticalEdge", 0, ColumnReset.KEEP);
    /**
     * The zero-based index of the unit's path, {@code -1} for no path ({@link Unit#getPathIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PATH_INDEX_COLUMN = ColumnKey.ofInt("pathIndex", -1, ColumnReset.KEEP);
    /**
     * The unit pool columns of the movement state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            SPEED_INCREASE_COLUMN, SPEED_DECREASE_COLUMN, FLINGY_TYPE_COLUMN, MOVEMENT_STATE_COLUMN, MOVEMENT_DESTINATION_COUNTDOWN_COLUMN,
            PATH_RECALCULATION_COUNTDOWN_COLUMN,
            TERRAIN_COLLISION_LEFT_COLUMN, TERRAIN_COLLISION_TOP_COLUMN, TERRAIN_COLLISION_RIGHT_COLUMN, TERRAIN_COLLISION_BOTTOM_COLUMN,
            REPULSION_FLAGS_COLUMN, REPULSION_DIRECTION_COLUMN, REPULSION_CELL_X_COLUMN, REPULSION_CELL_Y_COLUMN,
            MINIMUM_HORIZONTAL_EDGE_COLUMN, MAXIMUM_HORIZONTAL_EDGE_COLUMN, MINIMUM_VERTICAL_EDGE_COLUMN, MAXIMUM_VERTICAL_EDGE_COLUMN,
            PATH_INDEX_COLUMN
    );

    private UnitMovementState() {
    }
}
