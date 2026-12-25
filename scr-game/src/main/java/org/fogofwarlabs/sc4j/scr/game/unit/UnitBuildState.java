package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the build state of a unit as unit pool columns ({@link #COLUMNS}): the build queue, the queue slot of the current entry, the hit
 * points and shields added per construction frame, the remaining build time and the unit type before the last morph, which production,
 * construction, the computer players, the triggers and the display read. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its
 * accessors.
 */
public final class UnitBuildState {
    /**
     * The unit type WORDs of the build queue slots, {@link Unit#BUILD_QUEUE_SLOTS} values per unit ({@link Unit#getBuildQueueUnitType(int)}).
     */
    public static final @NotNull ColumnKey<IntColumn> BUILD_QUEUE_TYPES_COLUMN = ColumnKey.ofInts("buildQueueTypes", Unit.BUILD_QUEUE_SLOTS, 0,
                                                                                                  ColumnReset.KEEP);
    /**
     * The queue slot BYTE of the current production entry ({@link Unit#getBuildQueueIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> BUILD_QUEUE_INDEX_COLUMN = ColumnKey.ofInt("buildQueueIndex", 0, ColumnReset.KEEP);
    /**
     * The hit points WORD added per construction frame ({@link Unit#getConstructionHitPointIncrement()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_HIT_POINT_INCREMENT_COLUMN = ColumnKey.ofInt("constructionHitPointIncrement", 0,
                                                                                                                ColumnReset.KEEP);
    /**
     * The shield points WORD added per construction frame ({@link Unit#getConstructionShieldIncrement()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_SHIELD_INCREMENT_COLUMN = ColumnKey.ofInt("constructionShieldIncrement", 0,
                                                                                                             ColumnReset.KEEP);
    /**
     * The remaining construction or training time WORD in frames ({@link Unit#getRemainingBuildTime()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REMAINING_BUILD_TIME_COLUMN = ColumnKey.ofInt("remainingBuildTime", 0, ColumnReset.KEEP);
    /**
     * The unit type before the last morph or transformation ({@link Unit#getPreviousUnitType()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_UNIT_TYPE_COLUMN = ColumnKey.ofInt("previousUnitType", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the build state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            BUILD_QUEUE_TYPES_COLUMN, BUILD_QUEUE_INDEX_COLUMN, CONSTRUCTION_HIT_POINT_INCREMENT_COLUMN, CONSTRUCTION_SHIELD_INCREMENT_COLUMN,
            REMAINING_BUILD_TIME_COLUMN, PREVIOUS_UNIT_TYPE_COLUMN
    );

    private UnitBuildState() {
    }
}
