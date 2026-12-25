package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the status timers of a unit as unit pool columns ({@link #COLUMNS}): the Defensive Matrix hit points, the timers and counts of the
 * spell effects and the player credited with irradiation damage, which the spells set and advance and which orders, combat, the computer players
 * and the display read. Every column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its
 * fields until it is initialized; {@link Unit} reads and writes the columns through its accessors.
 */
public final class UnitStatusTimers {
    /**
     * The Defensive Matrix hit points WORD ({@link Unit#getDefensiveMatrixHealth()}).
     */
    public static final @NotNull ColumnKey<IntColumn> DEFENSIVE_MATRIX_HEALTH_COLUMN = ColumnKey.ofInt("defensiveMatrixHealth", 0, ColumnReset.KEEP);
    /**
     * The Defensive Matrix timer BYTE ({@link Unit#getDefensiveMatrixTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> DEFENSIVE_MATRIX_TIMER_COLUMN = ColumnKey.ofInt("defensiveMatrixTimer", 0, ColumnReset.KEEP);
    /**
     * The Lockdown timer BYTE ({@link Unit#getLockdownTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LOCKDOWN_TIMER_COLUMN = ColumnKey.ofInt("lockdownTimer", 0, ColumnReset.KEEP);
    /**
     * The Irradiate timer BYTE ({@link Unit#getIrradiateTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> IRRADIATE_TIMER_COLUMN = ColumnKey.ofInt("irradiateTimer", 0, ColumnReset.KEEP);
    /**
     * The player credited with irradiation damage, a BYTE ({@link Unit#getIrradiateOwner()}).
     */
    public static final @NotNull ColumnKey<IntColumn> IRRADIATE_OWNER_COLUMN = ColumnKey.ofInt("irradiateOwner", 0, ColumnReset.KEEP);
    /**
     * The Stasis Field timer BYTE ({@link Unit#getStasisTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> STASIS_TIMER_COLUMN = ColumnKey.ofInt("stasisTimer", 0, ColumnReset.KEEP);
    /**
     * The Plague timer BYTE ({@link Unit#getPlagueTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PLAGUE_TIMER_COLUMN = ColumnKey.ofInt("plagueTimer", 0, ColumnReset.KEEP);
    /**
     * The Psionic Storm timer BYTE ({@link Unit#getStormTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> STORM_TIMER_COLUMN = ColumnKey.ofInt("stormTimer", 0, ColumnReset.KEEP);
    /**
     * The Maelstrom timer BYTE ({@link Unit#getMaelstromTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MAELSTROM_TIMER_COLUMN = ColumnKey.ofInt("maelstromTimer", 0, ColumnReset.KEEP);
    /**
     * The Acid Spore count BYTE ({@link Unit#getAcidSporeCount()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ACID_SPORE_COUNT_COLUMN = ColumnKey.ofInt("acidSporeCount", 0, ColumnReset.KEEP);
    /**
     * The timer BYTEs of the Acid Spore slots, {@link Unit#ACID_SPORE_SLOTS} values per unit ({@link Unit#getAcidSporeTimer(int)}).
     */
    public static final @NotNull ColumnKey<IntColumn> ACID_SPORE_TIMERS_COLUMN = ColumnKey.ofInts("acidSporeTimers", Unit.ACID_SPORE_SLOTS, 0,
                                                                                                  ColumnReset.KEEP);
    /**
     * The unit pool columns of the status timers, in registration order.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            DEFENSIVE_MATRIX_HEALTH_COLUMN, DEFENSIVE_MATRIX_TIMER_COLUMN, LOCKDOWN_TIMER_COLUMN, IRRADIATE_TIMER_COLUMN, IRRADIATE_OWNER_COLUMN,
            STASIS_TIMER_COLUMN, PLAGUE_TIMER_COLUMN, STORM_TIMER_COLUMN, MAELSTROM_TIMER_COLUMN, ACID_SPORE_COUNT_COLUMN, ACID_SPORE_TIMERS_COLUMN
    );

    private UnitStatusTimers() {
    }
}
