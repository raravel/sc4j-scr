package org.fogofwarlabs.sc4j.scr.game.hook;

import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the hook points that only the SC:R simulation fires: the steps of the native unit lifecycle (completion, removal, adoption, owner
 * change, death, remains, terrain release, building destruction) and the native order, movement and placement points. The SC:R systems
 * fire each where the native routine runs the step; the SC:R hooks are registered on them ({@link org.fogofwarlabs.sc4j.scr.game.state.ScrHooks}).
 * The follow target point is the engine's ({@link org.fogofwarlabs.sc4j.engine.order.OrderSystem#FOLLOW_TARGET}).
 * <p>
 * The unit lifecycle points are not the places the engine unit lifecycle announces
 * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener}), which the SC:R unit pool announces as well: each fires at another step
 * of the native routine, so their hooks stay on these points. The point of each names the engine place it differs from.
 */
public final class ScrHookPoints {
    /**
     * A unit is completed: the last step of completing a placed unit, after its unit counts, its cloaking and its visibility. The engine
     * {@code onCompleted} comes earlier, when the unit's status gains the completed flag, and for every completion.
     */
    public static final @NotNull HookPoint<UnitCompletedHook> UNIT_COMPLETED = HookPoint.of("scr.unit-completed", UnitCompletedHook.class,
                                                                                            HookComposition.EVERY_IN_ORDER);
    /**
     * A unit leaves its owner, by death or by an owner change: when its death is requested, again in its death after its gatherers and
     * transported units are released, and first in an owner change. The engine {@code onRemoved} comes once, when the dead unit is moved to the
     * dead units, and not for an owner change.
     */
    public static final @NotNull HookPoint<UnitRemovedHook> UNIT_REMOVED = HookPoint.of("scr.unit-removed", UnitRemovedHook.class,
                                                                                        HookComposition.EVERY_IN_ORDER);
    /**
     * A unit has a new owner: after its new owner's unit counts, the order targets that became allied are cleared and the building power is
     * refreshed, before its turret follows. The engine {@code onOwnerChanged} comes earlier, when the owner BYTE changes.
     */
    public static final @NotNull HookPoint<UnitAdoptedHook> UNIT_ADOPTED = HookPoint.of("scr.unit-adopted", UnitAdoptedHook.class,
                                                                                        HookComposition.EVERY_IN_ORDER);
    /**
     * The owner change of a unit is finished: after its turret and its speed upgrade flags followed. The engine {@code onOwnerChanged} comes
     * earlier, when the owner BYTE changes.
     */
    public static final @NotNull HookPoint<UnitOwnerChangedHook> UNIT_OWNER_CHANGED = HookPoint.of("scr.unit-owner-changed",
                                                                                                   UnitOwnerChangedHook.class,
                                                                                                   HookComposition.EVERY_IN_ORDER);
    /**
     * A unit dies and leaves the systems it provides for: in its death, before it leaves its gatherers, transported units, the unit finder and its
     * production. The engine {@code onRemoved} comes later, when the dead unit is moved to the dead units.
     */
    public static final @NotNull HookPoint<UnitDyingHook> UNIT_DYING = HookPoint.of("scr.unit-dying", UnitDyingHook.class,
                                                                                    HookComposition.EVERY_IN_ORDER);
    /**
     * Decides whether a dying unit remains as another unit; the first hook that keeps the unit ends its death.
     */
    public static final @NotNull HookPoint<UnitRemainsHook> UNIT_REMAINS = HookPoint.of("scr.unit-remains", UnitRemainsHook.class,
                                                                                        HookComposition.FIRST_ANSWER);
    /**
     * A removed unit releases the terrain it changed, each hook with the answer of the hooks before it.
     */
    public static final @NotNull HookPoint<TerrainReleaseHook> TERRAIN_RELEASE = HookPoint.of("scr.unit-terrain-release", TerrainReleaseHook.class,
                                                                                              HookComposition.CHAINED);
    /**
     * A building is destroyed.
     */
    public static final @NotNull HookPoint<BuildingDestroyedHook> BUILDING_DESTROYED = HookPoint.of("scr.building-destroyed",
                                                                                                    BuildingDestroyedHook.class,
                                                                                                    HookComposition.EVERY_IN_ORDER);
    /**
     * A disabled unit, or an immobile unit that cannot attack, runs its main order.
     */
    public static final @NotNull HookPoint<DisabledOrderHook> DISABLED_ORDER = HookPoint.of("scr.order-disabled", DisabledOrderHook.class,
                                                                                            HookComposition.EVERY_IN_ORDER);
    /**
     * The order timer of a unit runs its timed order.
     */
    public static final @NotNull HookPoint<OrderTimerHook> ORDER_TIMER = HookPoint.of("scr.order-timer", OrderTimerHook.class,
                                                                                      HookComposition.EVERY_IN_ORDER);
    /**
     * Decides that a transport picks a unit up instead of the unit moving to a point by itself.
     */
    public static final @NotNull HookPoint<TransportPickupHook> TRANSPORT_PICKUP = HookPoint.of("scr.transport-pickup", TransportPickupHook.class,
                                                                                                HookComposition.FIRST_ANSWER);
    /**
     * Decides whether one unit blocks the placement of another where a pair of unit kinds is exempt from the layer rule of placement.
     */
    public static final @NotNull HookPoint<PlacementExemptionHook> PLACEMENT_EXEMPTION = HookPoint.of("scr.placement-exemption",
                                                                                                      PlacementExemptionHook.class,
                                                                                                      HookComposition.FIRST_ANSWER);


    private ScrHookPoints() {
    }
}
