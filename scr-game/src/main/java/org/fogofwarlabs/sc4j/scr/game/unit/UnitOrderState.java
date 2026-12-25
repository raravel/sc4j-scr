package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the order state of a unit as unit pool columns ({@link #COLUMNS}): the order signal, the primary and secondary orders with their
 * states, the order target type and position, the order countdown, the secondary-order position, the classic event bytes and the rally position,
 * which the orders, the iscript, the computer players, the triggers and the display read. The secondary-order position and the classic
 * event bytes are of the machine's scope ({@link StateScope#MACHINE}): only EUD, the saved games, the display and the unit speech read them, so
 * the shared state hash leaves them out, and the full state hash and the snapshot hold them. Every column keeps its value when its slot is
 * allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the
 * columns through its accessors.
 */
public final class UnitOrderState {
    /**
     * The order signal BYTE ({@link Unit#getOrderSignal()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ORDER_SIGNAL_COLUMN = ColumnKey.ofInt("orderSignal", 0, ColumnReset.KEEP);
    /**
     * The {@code orders.dat} ID BYTE of the primary order ({@link Unit#getPrimaryOrder()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PRIMARY_ORDER_COLUMN = ColumnKey.ofInt("primaryOrder", 0, ColumnReset.KEEP);
    /**
     * The state BYTE of the primary order ({@link Unit#getPrimaryOrderState()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PRIMARY_ORDER_STATE_COLUMN = ColumnKey.ofInt("primaryOrderState", 0, ColumnReset.KEEP);
    /**
     * The unit type WORD of the order target ({@link Unit#getOrderTargetUnitType()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_UNIT_TYPE_COLUMN = ColumnKey.ofInt("orderTargetUnitType", 0, ColumnReset.KEEP);
    /**
     * The horizontal order target position WORD ({@link Unit#getOrderTargetX()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_X_COLUMN = ColumnKey.ofInt("orderTargetX", 0, ColumnReset.KEEP);
    /**
     * The vertical order target position WORD ({@link Unit#getOrderTargetY()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_Y_COLUMN = ColumnKey.ofInt("orderTargetY", 0, ColumnReset.KEEP);
    /**
     * The frames until the primary order runs again, a BYTE ({@link Unit#getPrimaryOrderCountdown()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PRIMARY_ORDER_COUNTDOWN_COLUMN = ColumnKey.ofInt("primaryOrderCountdown", 0, ColumnReset.KEEP);
    /**
     * The {@code orders.dat} ID BYTE of the secondary order ({@link Unit#getSecondaryOrder()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SECONDARY_ORDER_COLUMN = ColumnKey.ofInt("secondaryOrder", 0, ColumnReset.KEEP);
    /**
     * The state BYTE of the secondary order ({@link Unit#getSecondaryOrderState()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SECONDARY_ORDER_STATE_COLUMN = ColumnKey.ofInt("secondaryOrderState", 0, ColumnReset.KEEP);
    /**
     * The secondary-order position DWORD ({@link Unit#getSecondaryOrderPosition()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SECONDARY_ORDER_POSITION_COLUMN = ColumnKey.ofInt("secondaryOrderPosition", 0, ColumnReset.KEEP)
                                                                                                 .withScope(StateScope.MACHINE);
    /**
     * The four classic event bytes as a DWORD ({@link Unit#getClassicEventBytes()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CLASSIC_EVENT_BYTES_COLUMN = ColumnKey.ofInt("classicEventBytes", 0, ColumnReset.KEEP)
                                                                                            .withScope(StateScope.MACHINE);
    /**
     * The horizontal rally position WORD ({@link Unit#getRallyPositionX()}).
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POSITION_X_COLUMN = ColumnKey.ofInt("rallyPositionX", 0, ColumnReset.KEEP);
    /**
     * The vertical rally position WORD ({@link Unit#getRallyPositionY()}).
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POSITION_Y_COLUMN = ColumnKey.ofInt("rallyPositionY", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the order state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}), which leaves out
     * the secondary-order position and the classic event bytes.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            ORDER_SIGNAL_COLUMN, PRIMARY_ORDER_COLUMN, PRIMARY_ORDER_STATE_COLUMN, ORDER_TARGET_UNIT_TYPE_COLUMN, ORDER_TARGET_X_COLUMN,
            ORDER_TARGET_Y_COLUMN, PRIMARY_ORDER_COUNTDOWN_COLUMN, SECONDARY_ORDER_COLUMN, SECONDARY_ORDER_STATE_COLUMN,
            SECONDARY_ORDER_POSITION_COLUMN, CLASSIC_EVENT_BYTES_COLUMN, RALLY_POSITION_X_COLUMN, RALLY_POSITION_Y_COLUMN
    );

    private UnitOrderState() {
    }
}
