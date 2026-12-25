package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyMovementFlags;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R targeting rules ({@link UnitTargeting}) as the engine {@link CombatSystem}: attack gates, weapon range, the weapon of a target
 * kind, target acquisition, the pursuit of an attack target ({@link UnitAttack#tryFollowTarget}), weapon fire ({@link UnitAttack#fireWeapon}) and
 * damage after armor and shields ({@link UnitDamage#dealUnitDamage}). The system holds no state and contributes nothing to the state hash.
 * <p>
 * The weapon mounts of a unit are its {@code units.dat} ground weapon and air weapon, in that order, each present only if the unit has it; a
 * flying target takes the air weapon, any other target the ground weapon. The hit points are the unit's hit points DWORD. The engine
 * operations without an instruction limit run the SC:R routines with the limit of the current frame.
 * <p>
 * A weapon hit (armor, shields, the hit count and the facing of the attacker) stays inside the SC:R weapon rules of {@link UnitDamage}.
 */
public final class ScrCombatSystem implements CombatSystem {
    /**
     * The mask of a cooldown byte of the cooldown timers.
     */
    private static final int BYTE_MASK = 0xFF;

    private static boolean isFlying(@NotNull Unit unit) {
        return (unit.getStatus() & UnitStatusFlags.FLYING) != 0;
    }

    private static int getCooldown(@NotNull Unit unit, boolean air) {
        return unit.getCooldownTimers() >>> (air ? Unit.AIR_COOLDOWN_SHIFT : Unit.GROUND_COOLDOWN_SHIFT) & BYTE_MASK;
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrCombatSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrCombatSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Returns the hit points of a unit. {@link StandardCombatSystem} keeps
     * {@link FixedPointUtils#FRACTION_BITS} fraction bits.
     *
     * @param unit the unit
     * @return the hit points in this system's fixed-point unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getHitPoints();
    }

    /**
     * Returns the hit points of a unit at full health: those of its type after its owner's modifiers.
     *
     * @param unit the unit
     * @return the full hit points in this system's fixed-point unit, {@code 0} for a unit without type or owner
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getMaximumHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        if (unit.getType() == null || unit.getOwner() == null) {
            return 0;
        }

        return this.requireGame().requireGameData().getUnitTypes().getHitPoints(Unit.of(unit).getUnitId());
    }

    /**
     * Sets the hit points of a unit. Damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points in this system's fixed-point unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public void setHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int hitPoints) {
        Unit.of(unit).setHitPoints(hitPoints);
    }

    /**
     * Returns how many units a unit killed since it was spawned.
     *
     * @param unit the unit
     * @return the kill count
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getKillCount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getKillCount();
    }

    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean canAttack(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit targetUnit) {
        return this.requireGame().getUnitTargeting().canAttackTarget(Unit.of(unit), targetUnit == null ? null : Unit.of(targetUnit));
    }

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isInRange(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();
        Unit attacker = Unit.of(unit);
        Unit target = Unit.of(targetUnit);
        int weapon = targeting.getTargetWeapon(attacker, target);

        return weapon != ScrWeaponIds.NONE && targeting.isInRange(attacker, target, targeting.getWeaponMaximumRange(attacker, weapon));
    }

    /**
     * Returns the weapon mount a unit attacks a target with.
     * <p>
     * A flying target takes the mount of the air weapon, any other target the mount of the ground weapon.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@code -1} if the unit has no mount for the target
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getTargetMount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        return this.getMountIndex(Unit.of(unit), isFlying(Unit.of(targetUnit)));
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if the unit acquires none
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.requireGame().getUnitTargeting().findAcquireTarget(Unit.of(unit));
    }

    /**
     * Returns the number of weapon mounts of a unit.
     *
     * @param unit the unit
     * @return the mount count, {@code 0} for a unit without weapons
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getMountCount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();
        Unit scrUnit = Unit.of(unit);

        return (targeting.getGroundWeapon(scrUnit) != ScrWeaponIds.NONE ? 1 : 0) + (targeting.getAirWeapon(scrUnit) != ScrWeaponIds.NONE ? 1 : 0);
    }

    /**
     * Returns the weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the weapon, or {@code null} if the unit has no mount of the index
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable WeaponType getWeapon(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int mountIndex) {
        int weapon = this.getMountWeapon(Unit.of(unit), mountIndex);

        if (weapon == ScrWeaponIds.NONE) {
            return null;
        }

        return this.requireGame().getEngineGame().getContent().getDefinition().getTypes(WeaponType.KIND)
                   .resolve(ScrNativeIds.fromNativeWeapon(weapon));
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingCooldown(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int mountIndex) {
        Unit scrUnit = Unit.of(unit);

        if (this.getMountWeapon(scrUnit, mountIndex) == ScrWeaponIds.NONE) {
            return 0;
        }

        return getCooldown(scrUnit, mountIndex == this.getMountIndex(scrUnit, true));
    }

    /**
     * Fires the mount a unit attacks a target with if the mount is ready and the target can be attacked and is in range; the mount then waits
     * for its weapon's cooldown.
     * <p>
     * Fires only at the unit's order target ({@link UnitAttack#fireWeapon}). The fire starts the attack animation and both weapon cooldowns.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean fireWeapon(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        Unit attacker = Unit.of(unit);
        Unit target = Unit.of(targetUnit);

        if (attacker.getOrderTargetUnit() != target || !this.canAttack(attacker, target) || !this.isInRange(attacker, target)) {
            return false;
        }

        Game game = this.requireGame();
        boolean starting = (attacker.getMovementFlags() & FlingyMovementFlags.STARTING_ATTACK) != 0;

        game.getUnitAttack().fireWeapon(attacker, game.requireFrame().getInstructionLimit());

        return !starting && (attacker.getMovementFlags() & FlingyMovementFlags.STARTING_ATTACK) != 0;
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown.
     * <p>
     * The mount must be the one the target kind takes ({@link #getTargetMount}); the fire is then the fire of the order target.
     *
     * @param unit       the attacking unit
     * @param mountIndex the mount index
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount index the unit does not have
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean fireWeapon(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int mountIndex,
                              org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        if (mountIndex < 0 || mountIndex != this.getTargetMount(unit, targetUnit)) {
            return false;
        }

        return this.fireWeapon(unit, targetUnit);
    }

    /**
     * Keeps a unit after the target of its attack: it moves towards the target until the target is in range. The pursuit ends when the unit
     * arrives without reaching the target or another system takes the unit over.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the pursuit goes on, {@code false} if it ended
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean pursueTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        Game game = this.requireGame();

        return game.getUnitAttack().tryFollowTarget(Unit.of(unit), Unit.of(targetUnit), game.requireFrame().getInstructionLimit());
    }

    /**
     * Deals damage to a unit, ignoring armor and damage layers; a unit whose hit points run out dies.
     *
     * @param targetUnit   the damaged unit
     * @param amount       the damage, in the implementation's fixed-point unit
     * @param attackerUnit the attacking unit, or {@code null} without attacker
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void dealDamage(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit, int amount,
                           org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit attackerUnit) {
        Game game = this.requireGame();
        Unit attacker = attackerUnit == null ? null : Unit.of(attackerUnit);

        game.getUnitDamage().dealUnitDamage(Unit.of(targetUnit), amount, attacker, true, game.requireFrame().getInstructionLimit());
    }

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}.
     * <p>
     * The attacking unit must not be {@code null}.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     * @throws IllegalArgumentException      if the attacking unit is {@code null} or a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void dealWeaponDamage(@NotNull WeaponType weapon, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit attackerUnit,
                                 org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        if (attackerUnit == null) {
            throw Exceptions.newIllegalArgumentException("An SC:R weapon hit of {0} needs its attacking unit.", weapon);
        }

        Game game = this.requireGame();
        int weaponIndex = ScrNativeIds.toNative(game.getEngineGame().getContent().getDefinition(), weapon);

        game.getUnitDamage().dealWeaponHit(ScrNativeIds.toNativeWeapon(weaponIndex), Unit.of(attackerUnit), Unit.of(targetUnit),
                                           game.requireFrame().getInstructionLimit());
    }

    /**
     * Returns the mount of the ground or air weapon of a unit.
     *
     * @param unit the unit
     * @param air  {@code true} for the air weapon, {@code false} for the ground weapon
     * @return the mount index, or {@code -1} if the unit has no such weapon
     */
    private int getMountIndex(@NotNull Unit unit, boolean air) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();
        boolean ground = targeting.getGroundWeapon(unit) != ScrWeaponIds.NONE;

        if (!air) {
            return ground ? 0 : -1;
        }

        if (targeting.getAirWeapon(unit) == ScrWeaponIds.NONE) {
            return -1;
        }

        return ground ? 1 : 0;
    }

    /**
     * Returns the native weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the {@code weapons.dat} entry, or {@link ScrWeaponIds#NONE} if the unit has no mount of the index
     */
    private int getMountWeapon(@NotNull Unit unit, int mountIndex) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();

        if (mountIndex == this.getMountIndex(unit, false)) {
            return targeting.getGroundWeapon(unit);
        }

        return mountIndex == this.getMountIndex(unit, true) ? targeting.getAirWeapon(unit) : ScrWeaponIds.NONE;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R combat system is not attached.");
        }

        return attached;
    }
}
