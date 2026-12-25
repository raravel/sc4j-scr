package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Converts between engine unit types and SC:R unit type ids: a native type's content index is its {@code units.dat} entry, and an index after the
 * native types names an added type, whose id is from {@link ScrAddedUnitTypes#FIRST_ID} on ({@link ScrAddedUnitTypes#toContentIndex}).
 */
public final class UnitTypeIdUtils {
    /**
     * Converts the content index of a unit type to its SC:R unit type id.
     *
     * @param contentIndex the content index
     * @return the SC:R unit type id
     */
    public static int toUnitTypeId(int contentIndex) {
        return contentIndex >= ScrUnits.COUNT ? contentIndex + ScrAddedUnitTypes.CONTENT_INDEX_SHIFT : contentIndex;
    }

    /**
     * Converts a unit type of a content to its SC:R unit type id.
     *
     * @param content the content that registered the type
     * @param type    the unit type
     * @return the SC:R unit type id
     * @throws IllegalArgumentException if the content did not register the type
     */
    public static int toUnitTypeId(@NotNull TypeResolver content, @NotNull UnitType type) {
        return toUnitTypeId(ScrNativeIds.toNative(content, type));
    }

    /**
     * Finds the content type of an SC:R unit type id: a native entry, or an added type's id from {@link ScrAddedUnitTypes#FIRST_ID} on.
     *
     * @param unitTypes  the unit types of the content
     * @param unitTypeId the SC:R unit type id or any other value
     * @return the content type, or {@code null} for an id without one, such as the none entry and the trigger group ids
     */
    public static @Nullable UnitType findUnitType(@NotNull TypeRegistry<UnitType> unitTypes, int unitTypeId) {
        int index;

        if (unitTypeId >= 0 && unitTypeId < ScrUnits.COUNT) {
            index = unitTypeId;
        } else if (unitTypeId >= ScrAddedUnitTypes.FIRST_ID) {
            index = ScrAddedUnitTypes.toContentIndex(unitTypeId);
        } else {
            return null;
        }

        return index < unitTypes.getCount() ? unitTypes.get(index) : null;
    }


    private UnitTypeIdUtils() {
    }
}
