package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that a unit has a new owner ({@link ScrHookPoints#UNIT_ADOPTED}).
 */
@FunctionalInterface
public interface UnitAdoptedHook {
    /**
     * Called when a unit has its new owner.
     *
     * @param unit             the unit with its new owner
     * @param instructionLimit the instruction limit of each animation program run the hook starts
     */
    void onUnitAdopted(@NotNull Unit unit, int instructionLimit);
}
