package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the status state of a unit as unit pool columns ({@link #COLUMNS}): the visibility update countdown, the status timer cycle, the
 * cloak counter, the Parasite players, the blindness state, the detecting players, the button set, the highlighted order count, the user action
 * flags, the Medic healing state and the cloaked-list flag, which visibility, the spells, the orders, the computer players and the display read.
 * The button set is of the machine's scope ({@link StateScope#MACHINE}): only the command card, EUD and the saved games read it, so the shared
 * state hash leaves it out, and the full state hash and the snapshot hold it. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its
 * accessors.
 */
public final class UnitStatusState {
    /**
     * The frames until the next visibility update of the unit, a BYTE ({@link Unit#getVisibilityUpdateCountdown()}).
     */
    public static final @NotNull ColumnKey<IntColumn> VISIBILITY_UPDATE_COUNTDOWN_COLUMN = ColumnKey.ofInt("visibilityUpdateCountdown", 0,
                                                                                                           ColumnReset.KEEP);
    /**
     * The frames elapsed in the current status timer cycle, a BYTE ({@link Unit#getStatusCycleElapsed()}).
     */
    public static final @NotNull ColumnKey<IntColumn> STATUS_CYCLE_ELAPSED_COLUMN = ColumnKey.ofInt("statusCycleElapsed", 0, ColumnReset.KEEP);
    /**
     * The cloaking counter BYTE ({@link Unit#getCloakCounter()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CLOAK_COUNTER_COLUMN = ColumnKey.ofInt("cloakCounter", 0, ColumnReset.KEEP);
    /**
     * The players whose Parasite is on the unit, a BYTE ({@link Unit#getParasiteFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PARASITE_FLAGS_COLUMN = ColumnKey.ofInt("parasiteFlags", 0, ColumnReset.KEEP);
    /**
     * The blindness state BYTE ({@link Unit#getBlindnessState()}).
     */
    public static final @NotNull ColumnKey<IntColumn> BLINDNESS_STATE_COLUMN = ColumnKey.ofInt("blindnessState", 0, ColumnReset.KEEP);
    /**
     * The players that detect the cloaked unit, a DWORD ({@link Unit#getDetectionFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> DETECTION_FLAGS_COLUMN = ColumnKey.ofInt("detectionFlags", 0, ColumnReset.KEEP);
    /**
     * The command-panel button set WORD ({@link Unit#getCurrentButtonSet()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CURRENT_BUTTON_SET_COLUMN = ColumnKey.ofInt("currentButtonSet", 0, ColumnReset.KEEP)
                                                                                           .withScope(StateScope.MACHINE);
    /**
     * The number of queued orders shown with a highlighted target, a BYTE ({@link Unit#getHighlightedOrderCount()}).
     */
    public static final @NotNull ColumnKey<IntColumn> HIGHLIGHTED_ORDER_COUNT_COLUMN = ColumnKey.ofInt("highlightedOrderCount", 0, ColumnReset.KEEP);
    /**
     * The user action flags BYTE ({@link Unit#getUserActionFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> USER_ACTION_FLAGS_COLUMN = ColumnKey.ofInt("userActionFlags", 0, ColumnReset.KEEP);
    /**
     * The Medic healing state BYTE ({@link Unit#getHealingState()}).
     */
    public static final @NotNull ColumnKey<IntColumn> HEALING_STATE_COLUMN = ColumnKey.ofInt("healingState", 0, ColumnReset.KEEP);
    /**
     * Whether the unit is in the cloaked unit list ({@link Unit#isCloakedLinked()}).
     */
    public static final @NotNull ColumnKey<BooleanColumn> CLOAKED_LINKED_COLUMN = ColumnKey.ofBoolean("cloakedLinked", false, ColumnReset.KEEP);
    /**
     * The unit pool columns of the status state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}), which leaves out
     * the button set.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            VISIBILITY_UPDATE_COUNTDOWN_COLUMN, STATUS_CYCLE_ELAPSED_COLUMN, CLOAK_COUNTER_COLUMN, PARASITE_FLAGS_COLUMN, BLINDNESS_STATE_COLUMN,
            DETECTION_FLAGS_COLUMN, CURRENT_BUTTON_SET_COLUMN, HIGHLIGHTED_ORDER_COUNT_COLUMN, USER_ACTION_FLAGS_COLUMN, HEALING_STATE_COLUMN,
            CLOAKED_LINKED_COLUMN
    );

    private UnitStatusState() {
    }
}
