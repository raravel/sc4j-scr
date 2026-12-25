package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that a unit is completed ({@link ScrHookPoints#UNIT_COMPLETED}).
 */
@FunctionalInterface
public interface UnitCompletedHook {
    /**
     * Called when a unit is completed.
     *
     * @param unit the completed unit
     */
    void onUnitCompleted(@NotNull Unit unit);
}
