package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that the owner change of a unit is finished ({@link ScrHookPoints#UNIT_OWNER_CHANGED}).
 */
@FunctionalInterface
public interface UnitOwnerChangedHook {
    /**
     * Called when the owner change of a unit is finished.
     *
     * @param unit             the unit with its new owner
     * @param instructionLimit the instruction limit of each animation program run the hook starts
     */
    void onUnitOwnerChanged(@NotNull Unit unit, int instructionLimit);
}
