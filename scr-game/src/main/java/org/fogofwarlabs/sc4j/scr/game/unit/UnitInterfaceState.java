package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the local interface bytes of a unit as unit pool columns ({@link #COLUMNS}): the under-attack area mark and the local event bytes, which
 * follow the local player. The under-attack area mark is of the machine's scope ({@link StateScope#MACHINE}): the shared state hash leaves it out,
 * the full state hash and the snapshot hold it, and a restore reads it back. The local event bytes are local ({@link StateScope#LOCAL}): the state
 * hash and the snapshot leave them out, and a read of a snapshot keeps their values. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its
 * accessors.
 */
public final class UnitInterfaceState {
    /**
     * The under-attack area mark BYTE ({@link Unit#getAlertMark()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ALERT_MARK_COLUMN = ColumnKey.ofInt("alertMark", 0, ColumnReset.KEEP)
                                                                                   .withScope(StateScope.MACHINE);
    /**
     * The local event bytes of the classic unit as a little-endian WORD ({@link Unit#getLocalEventBytes()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LOCAL_EVENT_BYTES_COLUMN = ColumnKey.ofInt("localEventBytes", 0, ColumnReset.KEEP)
                                                                                          .withScope(StateScope.LOCAL);
    /**
     * The unit pool columns of the local interface bytes.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            ALERT_MARK_COLUMN, LOCAL_EVENT_BYTES_COLUMN
    );

    private UnitInterfaceState() {
    }
}
