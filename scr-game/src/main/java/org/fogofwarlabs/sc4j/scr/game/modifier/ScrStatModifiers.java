package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The SC:R upgrade effects of a game's stats and the route of the simulation's stat values ({@link #apply}). A value for a player slot of the
 * engine game whose unit and weapon entries name content types goes through the engine rules ({@link ContentRules#apply}), whose SC:R
 * modifiers apply these effects ({@link ScrStatModifierUtils}), so the simulation sees every modifier of the content; a weapon stat without a
 * weapon, such as the weapon cooldown factor of a unit type, is asked for the unit type with no subject. Any other value, such as an owner past
 * the player slots or an entry past the content (values EUD wrote), or a weapon stat with neither weapon nor unit type, gets the effect on the
 * native values alone ({@link #applyNative}).
 */
public final class ScrStatModifiers {
    private final @NotNull Map<Stat<?>, @NotNull ScrStatModifier> effects;

    private final org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame;
    private final @NotNull ContentRules rules;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeRegistry<WeaponType> weaponTypes;

    private final @NotNull StatQuery<UnitType> unitQuery;
    private final @NotNull StatQuery<WeaponType> weaponQuery;

    /**
     * Creates a {@link ScrStatModifiers} instance: the effects of a game over its engine game's content.
     *
     * @param game       the SC:R game whose storages the effects read
     * @param engineGame the engine game of the SC:R game
     */
    public ScrStatModifiers(@NotNull Game game, org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame) {
        ContentDefinition content = engineGame.getContentDefinition();

        this.effects = new IdentityHashMap<>();

        this.engineGame  = engineGame;
        this.rules       = content.getRules();
        this.unitTypes   = content.getTypes(UnitType.KIND);
        this.weaponTypes = content.getTypes(WeaponType.KIND);

        this.unitQuery   = new StatQuery<>(engineGame);
        this.weaponQuery = new StatQuery<>(engineGame);

        this.effects.put(Stat.ARMOR, new ScrArmorModifier(game));
        this.effects.put(ScrStats.SHIELD_ARMOR, new ScrShieldArmorModifier(game));
        this.effects.put(Stat.WEAPON_DAMAGE, new ScrWeaponDamageModifier(game));
        this.effects.put(Stat.WEAPON_RANGE, new ScrWeaponRangeModifier(game));
        this.effects.put(Stat.TARGET_ACQUISITION_RANGE, new ScrTargetAcquisitionRangeModifier(game));
        this.effects.put(Stat.SIGHT_RANGE, new ScrSightRangeModifier(game));
        this.effects.put(Stat.TOP_SPEED, new ScrSpeedModifier(game));
        this.effects.put(ScrStats.MAXIMUM_ENERGY, new ScrMaximumEnergyModifier(game));
        this.effects.put(Stat.WEAPON_COOLDOWN, new ScrWeaponCooldownModifier(game));
        this.effects.put(ScrStats.HANGAR_CAPACITY, new ScrHangarCapacityModifier(game));
    }


    /**
     * Applies the modifiers of a stat to a value: through the engine rules for a player slot and entries that name content types, a weapon stat
     * without a weapon through the engine rules for its unit type with no subject, otherwise the SC:R effect on the native values
     * ({@link #applyNative}). A stat without an SC:R effect keeps the value.
     *
     * @param stat            the stat
     * @param player          the player DWORD of the owner
     * @param unitTypeIndex   the units.dat entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the weapons.dat entry of the weapon, or {@link TypeRegistry#NO_INDEX} for a unit stat or a weapon stat without a weapon
     * @param value           the table value
     * @return the modified value
     */
    @SuppressWarnings("unchecked")
    public int apply(@NotNull Stat<?> stat, int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        ScrStatModifier effect = this.effects.get(stat);

        if (effect == null) {
            return value;
        }

        if (player < 0 || player >= this.engineGame.getPlayerCount()) {
            return effect.applyNative(player, unitTypeIndex, weaponTypeIndex, value);
        }

        UnitType unitType = UnitTypeIdUtils.findUnitType(this.unitTypes, unitTypeIndex);

        if (stat.getSubjectKind() == UnitType.KIND) {
            if (unitType == null) {
                return effect.applyNative(player, unitTypeIndex, weaponTypeIndex, value);
            }

            // The subject kind names the stat's subject type.
            StatQuery<UnitType> query = this.unitQuery.set(this.engineGame.getPlayer(player), unitType, unitType, null);

            return this.rules.apply((Stat<UnitType>) stat, query, value);
        }

        WeaponType weaponType = this.findWeaponType(weaponTypeIndex);

        if (weaponType == null && (weaponTypeIndex != TypeRegistry.NO_INDEX || unitType == null) ||
            unitType == null && unitTypeIndex != TypeRegistry.NO_INDEX) {
            return effect.applyNative(player, unitTypeIndex, weaponTypeIndex, value);
        }

        // Every stat with an SC:R effect is a unit or a weapon stat; a weapon stat without a weapon has no subject.
        StatQuery<WeaponType> query = this.weaponQuery.set(this.engineGame.getPlayer(player), weaponType, unitType, null);

        return this.rules.apply((Stat<WeaponType>) stat, query, value);
    }

    /**
     * Applies the SC:R effect of a stat to a value on the native values, without the engine rules: the owner and the entries as the native
     * layout addresses them, any of which may lie past its table.
     *
     * @param stat            the stat
     * @param player          the player DWORD of the owner
     * @param unitTypeIndex   the units.dat entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the weapons.dat entry of the weapon, or {@link TypeRegistry#NO_INDEX} for a unit stat or a weapon stat without a weapon
     * @param value           the value before the effect
     * @return the value after the effect, or the value for a stat without an SC:R effect
     */
    public int applyNative(@NotNull Stat<?> stat, int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        ScrStatModifier effect = this.effects.get(stat);

        return effect != null ? effect.applyNative(player, unitTypeIndex, weaponTypeIndex, value) : value;
    }


    /**
     * Finds the content type of a weapons.dat entry: a native entry, or an added weapon's entry from {@link ScrAddedUnitTypes#FIRST_WEAPON_ID}
     * on.
     *
     * @param weaponTypeIndex the weapons.dat entry or any other value
     * @return the content type, or {@code null} for an entry without one
     */
    private @Nullable WeaponType findWeaponType(int weaponTypeIndex) {
        int index = ScrNativeIds.fromNativeWeapon(weaponTypeIndex);

        return index >= 0 && index < this.weaponTypes.getCount() ? this.weaponTypes.get(index) : null;
    }
}
