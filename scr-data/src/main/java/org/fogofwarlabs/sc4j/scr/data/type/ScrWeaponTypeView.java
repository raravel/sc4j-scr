package org.fogofwarlabs.sc4j.scr.data.type;

import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

/**
 * Holds the {@code weapons.dat} data of every weapon, indexed by its {@code int} id (the constants of {@link ScrWeaponIds}).
 * <p>
 * Each accessor reads one value of a column ({@link DatColumn}) that a loader supplies. A game's columns are its own DAT memory, held by its engine
 * content: values keep the width and sign of the column, and EUD and map-setting writes to the columns are visible. An id outside a column has no
 * bound check: it reads the DAT memory around the column through the loader's {@link ColumnOverrunReader}, and a unit without a weapon ({@code 130})
 * reads those values. Reads allocate nothing.
 */
public final class ScrWeaponTypeView {
    /**
     * Names the columns a loader supplies to {@link ScrWeaponTypeView#ScrWeaponTypeView(Function, ColumnOverrunReader)}.
     */
    public enum Column {
        /**
         * The column of {@link ScrWeaponTypeView#getLabel(int)}.
         */
        LABEL,
        /**
         * The column of {@link ScrWeaponTypeView#getFlingyType(int)}.
         */
        FLINGY_TYPE,
        /**
         * The column of {@link ScrWeaponTypeView#getSpecialAttack(int)}.
         */
        SPECIAL_ATTACK,
        /**
         * The column of {@link ScrWeaponTypeView#getTargetFlags(int)}.
         */
        TARGET_FLAGS,
        /**
         * The column of {@link ScrWeaponTypeView#getMinimumRange(int)}.
         */
        MINIMUM_RANGE,
        /**
         * The column of {@link ScrWeaponTypeView#getMaximumRange(int)}.
         */
        MAXIMUM_RANGE,
        /**
         * The column of {@link ScrWeaponTypeView#getDamageUpgrade(int)}.
         */
        DAMAGE_UPGRADE,
        /**
         * The column of {@link ScrWeaponTypeView#getDamageType(int)}.
         */
        DAMAGE_TYPE,
        /**
         * The column of {@link ScrWeaponTypeView#getBehavior(int)}.
         */
        BEHAVIOR,
        /**
         * The column of {@link ScrWeaponTypeView#getLifetime(int)}.
         */
        LIFETIME,
        /**
         * The column of {@link ScrWeaponTypeView#getExplosionType(int)}.
         */
        EXPLOSION_TYPE,
        /**
         * The column of {@link ScrWeaponTypeView#getInnerSplashRadius(int)}.
         */
        INNER_SPLASH_RADIUS,
        /**
         * The column of {@link ScrWeaponTypeView#getMediumSplashRadius(int)}.
         */
        MEDIUM_SPLASH_RADIUS,
        /**
         * The column of {@link ScrWeaponTypeView#getOuterSplashRadius(int)}.
         */
        OUTER_SPLASH_RADIUS,
        /**
         * The column of {@link ScrWeaponTypeView#getDamageAmount(int)}.
         */
        DAMAGE_AMOUNT,
        /**
         * The column of {@link ScrWeaponTypeView#getDamageBonus(int)}.
         */
        DAMAGE_BONUS,
        /**
         * The column of {@link ScrWeaponTypeView#getCooldown(int)}.
         */
        COOLDOWN,
        /**
         * The column of {@link ScrWeaponTypeView#getDamageFactor(int)}.
         */
        DAMAGE_FACTOR,
        /**
         * The column of {@link ScrWeaponTypeView#getAttackAngle(int)}.
         */
        ATTACK_ANGLE,
        /**
         * The column of {@link ScrWeaponTypeView#getLaunchSpin(int)}.
         */
        LAUNCH_SPIN,
        /**
         * The column of {@link ScrWeaponTypeView#getForwardOffset(int)}.
         */
        FORWARD_OFFSET,
        /**
         * The column of {@link ScrWeaponTypeView#getUpwardOffset(int)}.
         */
        UPWARD_OFFSET,
        /**
         * The column of {@link ScrWeaponTypeView#getTargetErrorMessage(int)}.
         */
        TARGET_ERROR_MESSAGE,
        /**
         * The column of {@link ScrWeaponTypeView#getIcon(int)}.
         */
        ICON
    }

    private final @NotNull DatColumn label;
    private final @NotNull DatColumn flingyType;
    private final @NotNull DatColumn specialAttack;

    private final @NotNull DatColumn targetFlags;
    private final @NotNull DatColumn minimumRange;
    private final @NotNull DatColumn maximumRange;

    private final @NotNull DatColumn damageUpgrade;
    private final @NotNull DatColumn damageType;

    private final @NotNull DatColumn behavior;
    private final @NotNull DatColumn lifetime;
    private final @NotNull DatColumn explosionType;

    private final @NotNull DatColumn innerSplashRadius;
    private final @NotNull DatColumn mediumSplashRadius;
    private final @NotNull DatColumn outerSplashRadius;

    private final @NotNull DatColumn damageAmount;
    private final @NotNull DatColumn damageBonus;
    private final @NotNull DatColumn cooldown;
    private final @NotNull DatColumn damageFactor;

    private final @NotNull DatColumn attackAngle;
    private final @NotNull DatColumn launchSpin;
    private final @NotNull DatColumn forwardOffset;
    private final @NotNull DatColumn upwardOffset;

    private final @NotNull DatColumn targetErrorMessage;
    private final @NotNull DatColumn icon;

    private final @NotNull ColumnOverrunReader<Column> overrunReader;

    /**
     * Creates a {@link ScrWeaponTypeView} instance over the columns of a loader.
     *
     * @param columns       the column of each {@link Column}, shared and not copied
     * @param overrunReader the reader of an element outside a column
     */
    public ScrWeaponTypeView(@NotNull Function<Column, @NotNull DatColumn> columns, @NotNull ColumnOverrunReader<Column> overrunReader) {
        this.label         = columns.apply(Column.LABEL);
        this.flingyType    = columns.apply(Column.FLINGY_TYPE);
        this.specialAttack = columns.apply(Column.SPECIAL_ATTACK);

        this.targetFlags  = columns.apply(Column.TARGET_FLAGS);
        this.minimumRange = columns.apply(Column.MINIMUM_RANGE);
        this.maximumRange = columns.apply(Column.MAXIMUM_RANGE);

        this.damageUpgrade = columns.apply(Column.DAMAGE_UPGRADE);
        this.damageType    = columns.apply(Column.DAMAGE_TYPE);

        this.behavior      = columns.apply(Column.BEHAVIOR);
        this.lifetime      = columns.apply(Column.LIFETIME);
        this.explosionType = columns.apply(Column.EXPLOSION_TYPE);

        this.innerSplashRadius  = columns.apply(Column.INNER_SPLASH_RADIUS);
        this.mediumSplashRadius = columns.apply(Column.MEDIUM_SPLASH_RADIUS);
        this.outerSplashRadius  = columns.apply(Column.OUTER_SPLASH_RADIUS);

        this.damageAmount = columns.apply(Column.DAMAGE_AMOUNT);
        this.damageBonus  = columns.apply(Column.DAMAGE_BONUS);
        this.cooldown     = columns.apply(Column.COOLDOWN);
        this.damageFactor = columns.apply(Column.DAMAGE_FACTOR);

        this.attackAngle   = columns.apply(Column.ATTACK_ANGLE);
        this.launchSpin    = columns.apply(Column.LAUNCH_SPIN);
        this.forwardOffset = columns.apply(Column.FORWARD_OFFSET);
        this.upwardOffset  = columns.apply(Column.UPWARD_OFFSET);

        this.targetErrorMessage = columns.apply(Column.TARGET_ERROR_MESSAGE);
        this.icon               = columns.apply(Column.ICON);

        this.overrunReader = overrunReader;
    }

    /**
     * @return the number of entries
     */
    public int getCount() {
        return this.label.getLength();
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the stat_txt.tbl string of the weapon name
     */
    public int getLabel(int weaponTypeId) {
        DatColumn values = this.label;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.LABEL, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the flingy.dat entry of the projectile
     */
    public int getFlingyType(int weaponTypeId) {
        DatColumn values = this.flingyType;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.FLINGY_TYPE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the unused special attack byte
     */
    public int getSpecialAttack(int weaponTypeId) {
        DatColumn values = this.specialAttack;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.SPECIAL_ATTACK, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the target flags
     */
    public int getTargetFlags(int weaponTypeId) {
        DatColumn values = this.targetFlags;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.TARGET_FLAGS, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the minimum range in pixels
     */
    public int getMinimumRange(int weaponTypeId) {
        DatColumn values = this.minimumRange;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.MINIMUM_RANGE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the maximum range in pixels
     */
    public int getMaximumRange(int weaponTypeId) {
        DatColumn values = this.maximumRange;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.MAXIMUM_RANGE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the upgrades.dat entry that raises the damage
     */
    public int getDamageUpgrade(int weaponTypeId) {
        DatColumn values = this.damageUpgrade;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.DAMAGE_UPGRADE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the damage type (independent, explosive, concussive, normal, ignore armor)
     */
    public int getDamageType(int weaponTypeId) {
        DatColumn values = this.damageType;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.DAMAGE_TYPE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the projectile behavior
     */
    public int getBehavior(int weaponTypeId) {
        DatColumn values = this.behavior;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.BEHAVIOR, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the projectile lifetime in frames
     */
    public int getLifetime(int weaponTypeId) {
        DatColumn values = this.lifetime;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.LIFETIME, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the explosion (hit) type
     */
    public int getExplosionType(int weaponTypeId) {
        DatColumn values = this.explosionType;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.EXPLOSION_TYPE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the inner splash radius in pixels
     */
    public int getInnerSplashRadius(int weaponTypeId) {
        DatColumn values = this.innerSplashRadius;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.INNER_SPLASH_RADIUS, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the medium splash radius in pixels
     */
    public int getMediumSplashRadius(int weaponTypeId) {
        DatColumn values = this.mediumSplashRadius;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.MEDIUM_SPLASH_RADIUS, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the outer splash radius in pixels
     */
    public int getOuterSplashRadius(int weaponTypeId) {
        DatColumn values = this.outerSplashRadius;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.OUTER_SPLASH_RADIUS, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the base damage
     */
    public int getDamageAmount(int weaponTypeId) {
        DatColumn values = this.damageAmount;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.DAMAGE_AMOUNT, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the damage added per upgrade level
     */
    public int getDamageBonus(int weaponTypeId) {
        DatColumn values = this.damageBonus;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.DAMAGE_BONUS, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the cooldown in frames
     */
    public int getCooldown(int weaponTypeId) {
        DatColumn values = this.cooldown;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.COOLDOWN, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the number of projectiles (damage multiplier)
     */
    public int getDamageFactor(int weaponTypeId) {
        DatColumn values = this.damageFactor;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.DAMAGE_FACTOR, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the attack angle in 1/256 turns
     */
    public int getAttackAngle(int weaponTypeId) {
        DatColumn values = this.attackAngle;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.ATTACK_ANGLE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the launch spin (projectile heading offset) as an unsigned byte
     */
    public int getLaunchSpin(int weaponTypeId) {
        DatColumn values = this.launchSpin;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.LAUNCH_SPIN, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the forward launch offset in pixels as an unsigned byte
     */
    public int getForwardOffset(int weaponTypeId) {
        DatColumn values = this.forwardOffset;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.FORWARD_OFFSET, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the upward launch offset in pixels as an unsigned byte
     */
    public int getUpwardOffset(int weaponTypeId) {
        DatColumn values = this.upwardOffset;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.UPWARD_OFFSET, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the stat_txt.tbl string shown for an invalid target
     */
    public int getTargetErrorMessage(int weaponTypeId) {
        DatColumn values = this.targetErrorMessage;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.TARGET_ERROR_MESSAGE, weaponTypeId);
    }

    /**
     * @param weaponTypeId the weapons.dat entry
     * @return the icon frame
     */
    public int getIcon(int weaponTypeId) {
        DatColumn values = this.icon;

        return weaponTypeId >= 0 && weaponTypeId < values.getLength()
               ? values.get(weaponTypeId)
               : this.overrunReader.read(Column.ICON, weaponTypeId);
    }
}
