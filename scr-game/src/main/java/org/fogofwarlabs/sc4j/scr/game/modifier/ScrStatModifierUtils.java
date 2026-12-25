package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Registers the SC:R upgrade effects as engine stat modifiers of a content ({@link #register}): the modifier of a stat finds the SC:R game
 * system of the query's game and applies the effect that game created for the stat ({@link ScrStatModifiers#applyNative}) on the entries of the
 * query's unit type and weapon type and on its player slot; a content index after the native types names an added type or weapon. Every engine
 * rule query, such as the client views and the simulation's values of valid players and types ({@link ScrStatModifiers#apply}), sees the SC:R
 * upgrades.
 */
public final class ScrStatModifierUtils {
    /**
     * The unit stats with an SC:R upgrade effect.
     */
    private static final @NotNull List<@NotNull Stat<UnitType>> UNIT_STATS = List.of(
            Stat.ARMOR, ScrStats.SHIELD_ARMOR, Stat.TARGET_ACQUISITION_RANGE, Stat.SIGHT_RANGE, Stat.TOP_SPEED, ScrStats.MAXIMUM_ENERGY,
            ScrStats.HANGAR_CAPACITY
    );
    /**
     * The weapon stats with an SC:R upgrade effect.
     */
    private static final @NotNull List<@NotNull Stat<WeaponType>> WEAPON_STATS = List.of(
            Stat.WEAPON_DAMAGE, Stat.WEAPON_RANGE, Stat.WEAPON_COOLDOWN
    );

    /**
     * Registers the engine modifier of every stat with an SC:R upgrade effect.
     *
     * @param content the open content registry, which holds the stats
     * @throws IllegalStateException if the registry is frozen
     */
    public static void register(@NotNull ContentRegistry content) {
        for (Stat<UnitType> stat : UNIT_STATS) {
            content.addModifier(stat, (query, value) -> applyUnitStat(stat, query, value));
        }

        for (Stat<WeaponType> stat : WEAPON_STATS) {
            content.addModifier(stat, (query, value) -> applyWeaponStat(stat, query, value));
        }
    }

    /**
     * Applies the SC:R effect of a unit stat: the unit type is the subject of the query, or the unit type of a query without subject.
     *
     * @param stat  the stat
     * @param query the query
     * @param value the value before the effect
     * @return the value after the effect, or the value for a query that names no unit type
     */
    private static int applyUnitStat(@NotNull Stat<UnitType> stat, @NotNull StatQuery<UnitType> query, int value) {
        UnitType subject = query.findSubject();
        UnitType unitType = subject != null ? subject : query.getUnitType();

        if (unitType == null) {
            return value;
        }

        Game game = query.getGame().getSystem(Game.SYSTEM_KEY);
        int unitTypeIndex = UnitTypeIdUtils.toUnitTypeId(query.getContent().getDefinition(), unitType);

        return game.getStatModifiers().applyNative(stat, query.getPlayer().getIndex(), unitTypeIndex, TypeRegistry.NO_INDEX, value);
    }

    /**
     * Applies the SC:R effect of a weapon stat: the weapon type is the subject of the query, or no weapon ({@link TypeRegistry#NO_INDEX}) for a
     * query without subject, such as a weapon factor of a unit type; the unit type is that of the query if it names one. The damage effect
     * selects its weapons by their damage upgrade, so it does not apply to a query without subject.
     *
     * @param stat  the stat
     * @param query the query
     * @param value the value before the effect
     * @return the value after the effect, or the value for a damage query without subject
     */
    private static int applyWeaponStat(@NotNull Stat<WeaponType> stat, @NotNull StatQuery<WeaponType> query, int value) {
        WeaponType weaponType = query.findSubject();

        if (weaponType == null && stat == Stat.WEAPON_DAMAGE) {
            return value;
        }

        Game game = query.getGame().getSystem(Game.SYSTEM_KEY);
        UnitType unitType = query.getUnitType();
        int unitTypeIndex = unitType != null ? UnitTypeIdUtils.toUnitTypeId(query.getContent().getDefinition(), unitType)
                                             : TypeRegistry.NO_INDEX;
        int weaponTypeIndex = weaponType != null ? ScrNativeIds.toNativeWeapon(query.getContent().getDefinition().requireIndex(weaponType))
                                                 : TypeRegistry.NO_INDEX;

        return game.getStatModifiers().applyNative(stat, query.getPlayer().getIndex(), unitTypeIndex, weaponTypeIndex, value);
    }


    private ScrStatModifierUtils() {
    }
}
