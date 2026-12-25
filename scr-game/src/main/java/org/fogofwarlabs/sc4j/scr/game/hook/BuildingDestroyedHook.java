package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that a building is destroyed ({@link ScrHookPoints#BUILDING_DESTROYED}).
 */
@FunctionalInterface
public interface BuildingDestroyedHook {
    /**
     * Called when a building dies.
     *
     * @param unit the destroyed building
     */
    void onBuildingDestroyed(@NotNull Unit unit);
}
