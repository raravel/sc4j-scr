package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the combat state of a unit as unit pool columns ({@link #COLUMNS}): the order timer and weapon cooldowns, the computer spell target
 * bits, the offset index of attack-position bullets and the air and ground strengths, which combat, the orders and the computer players read.
 * Every column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is
 * initialized; {@link Unit} reads and writes the columns through its accessors.
 */
public final class UnitCombatState {
    /**
     * The four timer bytes as a DWORD: the order timer, the ground and air weapon cooldowns and the spell cooldown
     * ({@link Unit#getCooldownTimers()}).
     */
    public static final @NotNull ColumnKey<IntColumn> COOLDOWN_TIMERS_COLUMN = ColumnKey.ofInt("cooldownTimers", 0, ColumnReset.KEEP);
    /**
     * The computer spell target bits, a BYTE ({@link Unit#getSpellTargetFlags()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SPELL_TARGET_FLAGS_COLUMN = ColumnKey.ofInt("spellTargetFlags", 0, ColumnReset.KEEP);
    /**
     * The next offset index of the unit's attack-position bullets ({@link Unit#getNextHitNearTargetIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NEXT_HIT_NEAR_TARGET_INDEX_COLUMN = ColumnKey.ofInt("nextHitNearTargetIndex", 0,
                                                                                                          ColumnReset.KEEP);
    /**
     * The air strength WORD for the computer players ({@link Unit#getAirStrength()}).
     */
    public static final @NotNull ColumnKey<IntColumn> AIR_STRENGTH_COLUMN = ColumnKey.ofInt("airStrength", 0, ColumnReset.KEEP);
    /**
     * The ground strength WORD for the computer players ({@link Unit#getGroundStrength()}).
     */
    public static final @NotNull ColumnKey<IntColumn> GROUND_STRENGTH_COLUMN = ColumnKey.ofInt("groundStrength", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the combat state, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            COOLDOWN_TIMERS_COLUMN, SPELL_TARGET_FLAGS_COLUMN, NEXT_HIT_NEAR_TARGET_INDEX_COLUMN, AIR_STRENGTH_COLUMN, GROUND_STRENGTH_COLUMN
    );

    private UnitCombatState() {
    }
}
