package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the vitals of a unit as unit pool columns ({@link #COLUMNS}): the hit points, shield points and energy, the damage overlays, the
 * removal timer, the last attacking player, the wireframe randomizer, the previous hit points and the kill count, which combat, the spells, the
 * computer players, the triggers and the display read. The wireframe randomizer and the kill count are of the machine's scope
 * ({@link StateScope#MACHINE}): the simulation reads the kill count only to update it and the wireframe randomizer not at all, so the shared
 * state hash leaves them out, and the full state hash and the snapshot hold them. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its
 * accessors.
 */
public final class UnitVitals {
    /**
     * The hit points DWORD in units of {@code 1/256} ({@link Unit#getHitPoints()}).
     */
    public static final @NotNull ColumnKey<IntColumn> HIT_POINTS_COLUMN = ColumnKey.ofInt("hitPoints", 0, ColumnReset.KEEP);
    /**
     * The shield points DWORD in units of {@code 1/256} ({@link Unit#getShieldPoints()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SHIELD_POINTS_COLUMN = ColumnKey.ofInt("shieldPoints", 0, ColumnReset.KEEP);
    /**
     * The energy WORD in units of {@code 1/256} ({@link Unit#getEnergy()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ENERGY_COLUMN = ColumnKey.ofInt("energy", 0, ColumnReset.KEEP);
    /**
     * The number of damage overlays shown on the unit, a BYTE ({@link Unit#getDamageOverlayCount()}).
     */
    public static final @NotNull ColumnKey<IntColumn> DAMAGE_OVERLAY_COUNT_COLUMN = ColumnKey.ofInt("damageOverlayCount", 0, ColumnReset.KEEP);
    /**
     * The removal timer WORD of a timed unit ({@link Unit#getRemainingLifetime()}).
     */
    public static final @NotNull ColumnKey<IntColumn> REMAINING_LIFETIME_COLUMN = ColumnKey.ofInt("remainingLifetime", 0, ColumnReset.KEEP);
    /**
     * The player that last attacked the unit, a BYTE ({@link Unit#getLastAttackingPlayer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LAST_ATTACKING_PLAYER_COLUMN = ColumnKey.ofInt("lastAttackingPlayer", 0, ColumnReset.KEEP);
    /**
     * The wireframe randomizer BYTE ({@link Unit#getWireframeRandomizer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> WIREFRAME_RANDOMIZER_COLUMN = ColumnKey.ofInt("wireframeRandomizer", 0, ColumnReset.KEEP)
                                                                                             .withScope(StateScope.MACHINE);
    /**
     * The previous hit points WORD ({@link Unit#getPreviousVisibleHitPoints()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_VISIBLE_HIT_POINTS_COLUMN = ColumnKey.ofInt("previousVisibleHitPoints", 0,
                                                                                                           ColumnReset.KEEP);
    /**
     * The kill count ({@link Unit#getKillCount()}).
     */
    public static final @NotNull ColumnKey<IntColumn> KILL_COUNT_COLUMN = ColumnKey.ofInt("killCount", 0, ColumnReset.KEEP)
                                                                                   .withScope(StateScope.MACHINE);
    /**
     * The unit pool columns of the vitals, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}); that hash leaves out
     * the wireframe randomizer and the kill count.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            HIT_POINTS_COLUMN, SHIELD_POINTS_COLUMN, ENERGY_COLUMN, DAMAGE_OVERLAY_COUNT_COLUMN, REMAINING_LIFETIME_COLUMN,
            LAST_ATTACKING_PLAYER_COLUMN, WIREFRAME_RANDOMIZER_COLUMN, PREVIOUS_VISIBLE_HIT_POINTS_COLUMN, KILL_COUNT_COLUMN
    );

    private UnitVitals() {
    }
}
