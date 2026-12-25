package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the base state of a unit as unit pool columns ({@link #COLUMNS}): the native unit type, the owner, the status flags and the path
 * collision flags, which every simulation part reads. Every column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}),
 * as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its accessors.
 */
public final class UnitBaseState {
    /**
     * The native unit type WORD ({@link Unit#getUnitId()}).
     */
    public static final @NotNull ColumnKey<IntColumn> UNIT_TYPE_COLUMN = ColumnKey.ofInt("unitType", 0, ColumnReset.KEEP);
    /**
     * The native owner BYTE ({@link Unit#getOwnerIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> OWNER_COLUMN = ColumnKey.ofInt("owner", 0, ColumnReset.KEEP);
    /**
     * The status flags DWORD ({@link Unit#getStatus()}).
     */
    public static final @NotNull ColumnKey<IntColumn> STATUS_COLUMN = ColumnKey.ofInt("status", 0, ColumnReset.KEEP);
    /**
     * The path collision flags BYTE ({@link Unit#getPathCollisionFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PATH_COLLISION_FLAGS_COLUMN = ColumnKey.ofInt("pathCollisionFlags", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the base state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            UNIT_TYPE_COLUMN, OWNER_COLUMN, STATUS_COLUMN, PATH_COLLISION_FLAGS_COLUMN
    );

    private UnitBaseState() {
    }
}
