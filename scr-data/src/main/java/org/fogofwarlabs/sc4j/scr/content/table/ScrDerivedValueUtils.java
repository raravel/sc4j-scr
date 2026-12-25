package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.WeaponTargetFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Derives the engine values that a native field determines but does not hold as such: the race of a unit type from its group flags, the unit tags and
 * the movement layer from the special ability flags, the footprint from the placement size, the weapon target filter from the target flags, the
 * weapon mounts from the ground and air weapons, the splash profile from the splash radii, the upgrade level costs and times from their base values
 * and factors and a boolean from a native byte. The importer derives the initial values with these rules, and an SC:R table writes the derived
 * value each time it writes the native field. The weapon mounts, the target filter, the splash profile and the upgrade level costs and times are
 * per-game value properties of the engine; an SC:R table writes them per game.
 */
public final class ScrDerivedValueUtils {
    /**
     * The native race number of no race.
     */
    public static final int NO_RACE = -1;

    /**
     * The width in pixels of a footprint cell: the footprint of a unit type is its placement size in these cells, rounded up.
     */
    public static final int PLACEMENT_CELL_SIZE = 32;

    /**
     * The number of bits of a tag word.
     */
    private static final int WORD_BITS = Integer.SIZE;

    /**
     * The share of the damage in percent of the inner, middle and outer splash ring.
     */
    private static final int INNER_SPLASH_PERCENT = 100;
    private static final int MIDDLE_SPLASH_PERCENT = 50;
    private static final int OUTER_SPLASH_PERCENT = 25;

    /**
     * Returns the race of a unit type: Zerg, then Terran, then Protoss by the first race group flag set.
     *
     * @param groupFlags the group flags of the unit type
     * @return the native race number, or {@link #NO_RACE} if no race flag is set
     */
    public static int getUnitRace(int groupFlags) {
        if ((groupFlags & UnitGroupFlags.ZERG) != 0) {
            return ScrRaceIds.ZERG;
        }

        if ((groupFlags & UnitGroupFlags.TERRAN) != 0) {
            return ScrRaceIds.TERRAN;
        }

        return (groupFlags & UnitGroupFlags.PROTOSS) != 0 ? ScrRaceIds.PROTOSS : NO_RACE;
    }

    /**
     * Returns the unit tag words of a unit type: the bit of the tag of each set special ability flag ({@link ScrUnitTags#getTag(int)}), at the
     * tag's content index.
     *
     * @param flags      the special ability flags
     * @param tagIndices the content index of the tag of each flag bit
     * @param wordCount  the number of tag words of the content
     * @return the created tag words
     */
    public static int @NotNull [] getTagWords(int flags, int @NotNull [] tagIndices, int wordCount) {
        int[] words = new int[wordCount];

        for (int bit = 0; bit < ScrUnitTags.FLAG_COUNT; bit++) {
            if ((flags & 1 << bit) != 0) {
                int tagIndex = tagIndices[bit];

                words[tagIndex / WORD_BITS] |= 1 << tagIndex % WORD_BITS;
            }
        }

        return words;
    }

    /**
     * @param flags the special ability flags of a unit type
     * @return {@code true} if the flyer flag is set, which moves the type on {@link MovementLayer#AIR}, {@code false} otherwise
     */
    public static boolean isFlyer(int flags) {
        return (flags & UnitTypeFlags.FLYER) != 0;
    }

    /**
     * Returns the movement layer of a unit type.
     *
     * @param flags the special ability flags of the unit type
     * @return {@link MovementLayer#AIR} for a flyer, {@link MovementLayer#GROUND} otherwise
     */
    public static @NotNull MovementLayer getMovementLayer(int flags) {
        return isFlyer(flags) ? MovementLayer.AIR : MovementLayer.GROUND;
    }

    /**
     * Converts a placement size in pixels to footprint cells.
     *
     * @param pixels the placement width or height in pixels
     * @return the size in cells of {@link #PLACEMENT_CELL_SIZE} pixels, rounded up
     */
    public static int getPlacementCells(int pixels) {
        return Math.max(0, (pixels + PLACEMENT_CELL_SIZE - 1) / PLACEMENT_CELL_SIZE);
    }

    /**
     * Returns the footprint of a unit type.
     *
     * @param placementWidth  the placement width in pixels
     * @param placementHeight the placement height in pixels
     * @return the footprint in cells, rounded up
     */
    public static @NotNull Footprint getFootprint(int placementWidth, int placementHeight) {
        return Footprint.of(getPlacementCells(placementWidth), getPlacementCells(placementHeight));
    }

    /**
     * Returns the target filter of a weapon type: the air and ground layers by their target flags, the mechanical and organic tags the weapon
     * requires, the structure and robotic tags it excludes, a ground position for the terrain flag, the organic or mechanical tag for the
     * organic-or-mechanical flag and the own units for the own-unit flag. The SC:R combat reads the native flags.
     *
     * @param targetFlags the target flags of the weapon
     * @return the created filter
     */
    public static @NotNull TargetFilter getWeaponTargets(int targetFlags) {
        TargetFilter.Builder filter = new TargetFilter.Builder();

        if ((targetFlags & WeaponTargetFlags.AIR) != 0) {
            filter.addLayer(MovementLayer.AIR);
        }

        if ((targetFlags & WeaponTargetFlags.GROUND) != 0) {
            filter.addLayer(MovementLayer.GROUND);
        }

        if ((targetFlags & WeaponTargetFlags.MECHANICAL) != 0) {
            filter.requireTag(ScrUnitTags.MECHANICAL);
        }

        if ((targetFlags & WeaponTargetFlags.ORGANIC) != 0) {
            filter.requireTag(ScrUnitTags.ORGANIC);
        }

        if ((targetFlags & WeaponTargetFlags.NON_BUILDING) != 0) {
            filter.excludeTag(UnitTag.STRUCTURE);
        }

        if ((targetFlags & WeaponTargetFlags.NON_ROBOTIC) != 0) {
            filter.excludeTag(ScrUnitTags.ROBOTIC);
        }

        if ((targetFlags & WeaponTargetFlags.TERRAIN) != 0) {
            filter.setPositionTarget(true);
        }

        if ((targetFlags & WeaponTargetFlags.ORGANIC_OR_MECHANICAL) != 0) {
            filter.requireAnyTag(ScrUnitTags.ORGANIC).requireAnyTag(ScrUnitTags.MECHANICAL);
        }

        if ((targetFlags & WeaponTargetFlags.OWN) != 0) {
            filter.addRelation(TargetRelation.OWN);
        }

        return filter.build();
    }

    /**
     * Returns the splash profile of a weapon from its three native radii: the inner ring takes the full damage, the middle ring half and the
     * outer ring a quarter. A ring whose radius is not above the radius of the ring before it adds no ring, so a weapon without splash radii
     * has no splash.
     *
     * @param innerRadius  the inner splash radius
     * @param middleRadius the medium splash radius
     * @param outerRadius  the outer splash radius
     * @return the created {@link SplashProfile} instance
     */
    public static @NotNull SplashProfile getSplash(int innerRadius, int middleRadius, int outerRadius) {
        SplashProfile.Builder splash = new SplashProfile.Builder();
        int[] radii = {innerRadius, middleRadius, outerRadius};
        int[] percents = {INNER_SPLASH_PERCENT, MIDDLE_SPLASH_PERCENT, OUTER_SPLASH_PERCENT};
        int previousRadius = 0;

        for (int ring = 0; ring < radii.length; ring++) {
            if (radii[ring] > previousRadius) {
                splash.addRing(radii[ring], percents[ring]);

                previousRadius = radii[ring];
            }
        }

        return splash.build();
    }

    /**
     * Returns the content index of the weapon a {@code units.dat} weapon value names: none, a native weapon or an added one
     * ({@link ScrAddedUnitTypes#FIRST_WEAPON_ID}).
     *
     * @param value the weapon value
     * @return the content index, or {@link TypeRegistry#NO_INDEX} for none
     */
    public static int getWeaponIndex(int value) {
        if (value == ScrWeapons.NATIVE_NONE) {
            return TypeRegistry.NO_INDEX;
        }

        return value > ScrWeapons.NATIVE_NONE ? value - ScrAddedUnitTypes.WEAPON_CONTENT_INDEX_SHIFT : value;
    }

    /**
     * Returns the weapon mounts of a unit type: its ground weapon against the ground layer, then its air weapon against the air layer.
     *
     * @param groundWeapon the ground weapon, or {@code null} for none
     * @param airWeapon    the air weapon, or {@code null} for none
     * @return the mounts, at most two
     */
    public static @NotNull List<@NotNull WeaponMount> getWeaponMounts(@Nullable WeaponType groundWeapon, @Nullable WeaponType airWeapon) {
        List<WeaponMount> mounts = new ArrayList<>();

        if (groundWeapon != null) {
            mounts.add(WeaponMount.of(groundWeapon, new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build()));
        }

        if (airWeapon != null) {
            mounts.add(WeaponMount.of(airWeapon, new TargetFilter.Builder().addLayer(MovementLayer.AIR).build()));
        }

        return List.copyOf(mounts);
    }

    /**
     * Returns the level costs of an upgrade: the mineral and gas cost of the first level, each later level the factor more.
     *
     * @param mineralCost       the mineral cost of the first level
     * @param mineralCostFactor the mineral cost added per level
     * @param gasCost           the gas cost of the first level
     * @param gasCostFactor     the gas cost added per level
     * @return the created {@link LevelCost} instance
     */
    public static @NotNull LevelCost getUpgradeCost(int mineralCost, int mineralCostFactor, int gasCost, int gasCostFactor) {
        return new LevelCost.Builder().set(ScrResources.MINERALS, LevelCurve.linear(mineralCost, mineralCostFactor))
                                      .set(ScrResources.GAS, LevelCurve.linear(gasCost, gasCostFactor))
                                      .build();
    }

    /**
     * Returns the research time per level of an upgrade: the time of the first level, each later level the factor more.
     *
     * @param researchTime       the research time of the first level
     * @param researchTimeFactor the research time added per level
     * @return the created {@link LevelCurve} instance
     */
    public static @NotNull LevelCurve getUpgradeTime(int researchTime, int researchTimeFactor) {
        return LevelCurve.linear(researchTime, researchTimeFactor);
    }

    /**
     * @param value a native byte that the game reads as a condition
     * @return {@code true} if the byte is not zero, {@code false} otherwise
     */
    public static boolean isSet(int value) {
        return value != 0;
    }


    private ScrDerivedValueUtils() {
    }
}
