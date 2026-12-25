package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the cargo of a unit as unit pool columns ({@link #COLUMNS}): the extension bits of the loaded unit handles, the carrying flags and
 * the base handles of the loaded units, which transport, harvesting, the power-ups, the orders and the computer players read. Every column keeps
 * its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit}
 * reads and writes the columns through its accessors.
 */
public final class UnitCargoState {
    /**
     * The extension bits WORD of the loaded unit handles, two bits per slot ({@link Unit#getLoadedUnitHandleExtensionBits()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LOADED_HANDLE_EXTENSION_BITS_COLUMN = ColumnKey.ofInt("loadedHandleExtensionBits", 0,
                                                                                                            ColumnReset.KEEP);
    /**
     * The carrying flags BYTE of a worker ({@link Unit#getCarryingFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CARRYING_FLAGS_COLUMN = ColumnKey.ofInt("carryingFlags", 0, ColumnReset.KEEP);
    /**
     * The base handle WORDs of the loaded unit slots, {@link Unit#LOADED_UNIT_SLOTS} values per unit ({@link Unit#getLoadedUnitHandle(int)}).
     */
    public static final @NotNull ColumnKey<IntColumn> LOADED_HANDLES_COLUMN = ColumnKey.ofInts("loadedHandles", Unit.LOADED_UNIT_SLOTS, 0,
                                                                                               ColumnReset.KEEP);
    /**
     * The unit pool columns of the cargo, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            LOADED_HANDLE_EXTENSION_BITS_COLUMN, CARRYING_FLAGS_COLUMN, LOADED_HANDLES_COLUMN
    );

    private UnitCargoState() {
    }
}
