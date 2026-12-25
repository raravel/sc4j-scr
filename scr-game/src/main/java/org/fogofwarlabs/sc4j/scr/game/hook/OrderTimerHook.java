package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that the order timer of a unit runs its timed order ({@link ScrHookPoints#ORDER_TIMER}).
 */
@FunctionalInterface
public interface OrderTimerHook {
    /**
     * Called before the timed order of a unit runs.
     *
     * @param unit the unit
     */
    void onOrderTimer(@NotNull Unit unit);
}
