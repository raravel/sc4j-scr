package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the maximum energy of a unit, which the status panel and the energy bars show.
 */
public interface UnitEnergyLimits {
    /**
     * Returns the maximum energy of a unit, in {@code 1/256} units.
     *
     * @param unit  the unit
     * @param units the unit type table
     * @return {@code 0xFA00} for heroes, otherwise {@code 0xC800} after the maximum energy modifiers, which give an upgraded caster {@code 0xFA00}
     * @throws IllegalStateException if the unit type has an energy upgrade and the player upgrade tables are not loaded
     */
    int getMaximumEnergy(@NotNull Unit unit, @NotNull ScrUnitTypeView units);
}
