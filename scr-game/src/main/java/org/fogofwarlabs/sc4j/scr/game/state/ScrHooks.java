package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.order.FollowTargetHook;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.QueueSlotClearedHook;
import org.fogofwarlabs.sc4j.engine.production.QueueSlotMovedHook;
import org.fogofwarlabs.sc4j.scr.game.ability.*;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerHooks;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepProviderHook;
import org.fogofwarlabs.sc4j.scr.game.creep.ExtractorCreepHook;
import org.fogofwarlabs.sc4j.scr.game.hook.*;
import org.fogofwarlabs.sc4j.scr.game.movement.LarvaAndGatheringBlockingHook;
import org.fogofwarlabs.sc4j.scr.game.resource.GeyserRestoreHook;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.ProducerAirPlacementHook;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitCollisionRules;
import org.fogofwarlabs.sc4j.scr.game.visibility.BurrowedTimerHook;
import org.fogofwarlabs.sc4j.scr.game.visibility.TrapCompletionHook;
import org.jetbrains.annotations.NotNull;

/**
 * Registers the SC:R hooks and calls the hook points the SC:R systems own. The SC:R systems run the generic places of the simulation (movement
 * destinations, order updates, production queues, the unit lifecycle) and call the hooks registered there; they hold no branch for the SC:R
 * computer players or the psi providers.
 * <p>
 * {@link #register} adds the SC:R hooks, in native call order per point: the computer player hooks ({@link ComputerHooks}), the trap cloaking
 * of a completed trap ({@link TrapCompletionHook}), the Flag drop after an owner change ({@link FlagDropHook}), the psi provider removal of a
 * dying Pylon ({@link PsiProviderHook}), the Extractor creep removal and the geyser restore of a dying gas structure
 * ({@link ExtractorCreepHook}, {@link GeyserRestoreHook}), the creep provider removal of a dying Zerg building ({@link CreepProviderHook}), the
 * Follow branches of a Nydus Canal and a Shield Battery ({@link NydusFollowHook}, {@link ShieldBatteryFollowHook}), the transport upgrade test
 * ({@link TransportUpgradeHook}), the Larva and gathering branches of the movement blocking rule ({@link LarvaAndGatheringBlockingHook}) and
 * the producer branch of the placement blocking rule ({@link ProducerAirPlacementHook}); the collision rules over the last two points are
 * {@link #getCollisionRules}. A mod adds further hooks after them. The SC:R points ({@link ScrHookPoints}, the native unit lifecycle among them)
 * are fired through this class; an instance resolves the lists of the points once, when the SC:R game attaches.
 * <p>
 * Determinism contract: the hooks of a point run in registration order inside the frame, at the caller's point; with no hook a
 * notification does nothing, a transport pickup test answers {@code false}, a transport capacity stays the space the type provides, two
 * colliding units block each other and units on the same layer block a placement.
 */
public final class ScrHooks {
    /**
     * The point a unit is loaded into a transport at, before it is hidden in the transport.
     */
    public static final @NotNull HookPoint<TransportLoadedHook> TRANSPORT_LOADED = HookPoint.of("scr.transport-loaded", TransportLoadedHook.class,
                                                                                                HookComposition.EVERY_IN_ORDER);
    /**
     * The point the order timer of a burrowed unit with a computer record elapses at.
     */
    public static final @NotNull HookPoint<BurrowedTimerHook> BURROWED_TIMER = HookPoint.of("scr.burrowed-timer", BurrowedTimerHook.class,
                                                                                            HookComposition.EVERY_IN_ORDER);
    /**
     * The point the transport capacity of a unit is decided at: each hook adjusts the capacity of the hook before it, the first the space the
     * unit type provides ({@link HookComposition#CHAINED}).
     */
    public static final @NotNull HookPoint<TransportCapacityHook> TRANSPORT_CAPACITY = HookPoint.of("scr.transport-capacity",
                                                                                                    TransportCapacityHook.class,
                                                                                                    HookComposition.CHAINED);

    /**
     * Registers the SC:R hooks on a game definition, in native call order per point.
     *
     * @param definition the open definition builder
     * @return the definition builder
     * @throws IllegalStateException if the definition is built
     */
    public static GameDefinition.@NotNull Builder register(GameDefinition.@NotNull Builder definition) {
        return definition.addHook(ScrHookPoints.UNIT_COMPLETED, context -> new TrapCompletionHook())
                         .addHook(ScrHookPoints.UNIT_REMOVED, context -> new ComputerHooks())
                         .addHook(ScrHookPoints.UNIT_ADOPTED, context -> new ComputerHooks())
                         .addHook(ScrHookPoints.UNIT_OWNER_CHANGED, context -> new FlagDropHook())
                         .addHook(ScrHookPoints.BUILDING_DESTROYED, context -> new ComputerHooks())
                         .addHook(ScrHookPoints.UNIT_DYING, context -> new PsiProviderHook())
                         .addHook(ScrHookPoints.UNIT_REMAINS, context -> new ExtractorCreepHook())
                         .addHook(ScrHookPoints.UNIT_REMAINS, context -> new GeyserRestoreHook())
                         .addHook(ScrHookPoints.TERRAIN_RELEASE, context -> new CreepProviderHook())
                         .addHook(ProductionSystem.QUEUE_SLOT_MOVED, context -> new ComputerHooks())
                         .addHook(ProductionSystem.QUEUE_SLOT_CLEARED, context -> new ComputerHooks())
                         .addHook(ScrHookPoints.DISABLED_ORDER, context -> new ComputerHooks())
                         .addHook(ScrHookPoints.ORDER_TIMER, context -> new ComputerHooks())
                         .addHook(OrderSystem.FOLLOW_TARGET, context -> new NydusFollowHook())
                         .addHook(OrderSystem.FOLLOW_TARGET, context -> new ShieldBatteryFollowHook())
                         .addHook(ScrHookPoints.TRANSPORT_PICKUP, context -> new ComputerHooks())
                         .addHook(TRANSPORT_LOADED, context -> new ComputerHooks())
                         .addHook(BURROWED_TIMER, context -> new ComputerHooks())
                         .addHook(TRANSPORT_CAPACITY, context -> new TransportUpgradeHook())
                         .addHook(CollisionSystem.BLOCKING, context -> new LarvaAndGatheringBlockingHook())
                         .addHook(ScrHookPoints.PLACEMENT_EXEMPTION, context -> new ProducerAirPlacementHook());
    }

    private final @NotNull HookList<UnitCompletedHook> completedHooks;
    private final @NotNull HookList<UnitRemovedHook> removedHooks;
    private final @NotNull HookList<UnitAdoptedHook> adoptedHooks;
    private final @NotNull HookList<UnitOwnerChangedHook> ownerChangedHooks;
    private final @NotNull HookList<UnitDyingHook> dyingHooks;
    private final @NotNull HookList<UnitRemainsHook> remainsHooks;
    private final @NotNull HookList<TerrainReleaseHook> terrainReleaseHooks;
    private final @NotNull HookList<BuildingDestroyedHook> buildingDestroyedHooks;

    private final @NotNull HookList<TransportPickupHook> transportPickupHooks;
    private final @NotNull HookList<DisabledOrderHook> disabledOrderHooks;
    private final @NotNull HookList<OrderTimerHook> orderTimerHooks;
    private final @NotNull HookList<FollowTargetHook> followTargetHooks;

    private final @NotNull HookList<QueueSlotMovedHook> queueSlotMovedHooks;
    private final @NotNull HookList<QueueSlotClearedHook> queueSlotClearedHooks;

    private final @NotNull HookList<TransportLoadedHook> transportLoadedHooks;
    private final @NotNull HookList<BurrowedTimerHook> burrowedTimerHooks;
    private final @NotNull HookList<TransportCapacityHook> transportCapacityHooks;

    private final @NotNull UnitCollisionRules collisionRules;

    /**
     * Creates a {@link ScrHooks} instance over the hooks of a game.
     *
     * @param game the engine game
     */
    ScrHooks(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.completedHooks         = game.getHooks(ScrHookPoints.UNIT_COMPLETED);
        this.removedHooks           = game.getHooks(ScrHookPoints.UNIT_REMOVED);
        this.adoptedHooks           = game.getHooks(ScrHookPoints.UNIT_ADOPTED);
        this.ownerChangedHooks      = game.getHooks(ScrHookPoints.UNIT_OWNER_CHANGED);
        this.dyingHooks             = game.getHooks(ScrHookPoints.UNIT_DYING);
        this.remainsHooks           = game.getHooks(ScrHookPoints.UNIT_REMAINS);
        this.terrainReleaseHooks    = game.getHooks(ScrHookPoints.TERRAIN_RELEASE);
        this.buildingDestroyedHooks = game.getHooks(ScrHookPoints.BUILDING_DESTROYED);

        this.transportPickupHooks = game.getHooks(ScrHookPoints.TRANSPORT_PICKUP);
        this.disabledOrderHooks   = game.getHooks(ScrHookPoints.DISABLED_ORDER);
        this.orderTimerHooks      = game.getHooks(ScrHookPoints.ORDER_TIMER);
        this.followTargetHooks    = game.getHooks(OrderSystem.FOLLOW_TARGET);

        this.queueSlotMovedHooks   = game.getHooks(ProductionSystem.QUEUE_SLOT_MOVED);
        this.queueSlotClearedHooks = game.getHooks(ProductionSystem.QUEUE_SLOT_CLEARED);

        this.transportLoadedHooks   = game.getHooks(TRANSPORT_LOADED);
        this.burrowedTimerHooks     = game.getHooks(BURROWED_TIMER);
        this.transportCapacityHooks = game.getHooks(TRANSPORT_CAPACITY);

        this.collisionRules = new UnitCollisionRules(game.getHooks(CollisionSystem.BLOCKING),
                                                     game.getHooks(ScrHookPoints.PLACEMENT_EXEMPTION));
    }

    /**
     * @return the movement and placement blocking rules over the hooks of {@link CollisionSystem#BLOCKING} and {@link ScrHookPoints#PLACEMENT_EXEMPTION}
     */
    public @NotNull UnitCollisionRules getCollisionRules() {
        return this.collisionRules;
    }

    /**
     * Asks the follow target hooks ({@link OrderSystem#FOLLOW_TARGET}) in registration order until one answers.
     *
     * @param unit   the following unit
     * @param target the followed unit
     * @return {@code true} if a hook gave the unit the order that uses its target, {@code false} otherwise
     */
    public boolean useFollowTarget(@NotNull Unit unit, @NotNull Unit target) {
        HookList<FollowTargetHook> hooks = this.followTargetHooks;

        for (int index = 0; index < hooks.size(); index++) {
            if (hooks.get(index).useTarget(unit, target)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Asks the transport pickup hooks ({@link ScrHookPoints#TRANSPORT_PICKUP}) in registration order until one answers.
     *
     * @param unit      the unit about to move
     * @param positionX the x coordinate of the destination
     * @param positionY the y coordinate of the destination
     * @return {@code true} if a hook arranged a pickup and the unit does not move by itself, {@code false} otherwise
     */
    public boolean requiresPickup(@NotNull Unit unit, int positionX, int positionY) {
        HookList<TransportPickupHook> hooks = this.transportPickupHooks;

        for (int index = 0; index < hooks.size(); index++) {
            if (hooks.get(index).requiresPickup(unit, positionX, positionY)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Announces that a disabled or immobile unarmed unit runs its main order ({@link ScrHookPoints#DISABLED_ORDER}).
     *
     * @param unit the unit
     */
    public void notifyDisabledOrder(@NotNull Unit unit) {
        HookList<DisabledOrderHook> hooks = this.disabledOrderHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onDisabledOrder(unit);
        }
    }

    /**
     * Announces that the timed order of a unit is about to run ({@link ScrHookPoints#ORDER_TIMER}).
     *
     * @param unit the unit
     */
    public void notifyOrderTimer(@NotNull Unit unit) {
        HookList<OrderTimerHook> hooks = this.orderTimerHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onOrderTimer(unit);
        }
    }

    /**
     * Announces that a queue entry of a producer moves ({@link ProductionSystem#QUEUE_SLOT_MOVED}).
     *
     * @param producer   the producing unit
     * @param slot       the slot that receives the entry
     * @param sourceSlot the slot the entry leaves
     */
    public void notifyQueueSlotMoved(@NotNull Unit producer, int slot, int sourceSlot) {
        HookList<QueueSlotMovedHook> hooks = this.queueSlotMovedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onQueueSlotMoved(producer, slot, sourceSlot);
        }
    }

    /**
     * Announces that a queue slot of a producer becomes empty ({@link ProductionSystem#QUEUE_SLOT_CLEARED}).
     *
     * @param producer the producing unit
     * @param slot     the emptied slot
     */
    public void notifyQueueSlotCleared(@NotNull Unit producer, int slot) {
        HookList<QueueSlotClearedHook> hooks = this.queueSlotClearedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onQueueSlotCleared(producer, slot);
        }
    }

    /**
     * Announces that a unit is loaded into a transport ({@link #TRANSPORT_LOADED}).
     *
     * @param unit the loaded unit
     */
    public void notifyTransportLoaded(@NotNull Unit unit) {
        HookList<TransportLoadedHook> hooks = this.transportLoadedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onTransportLoaded(unit);
        }
    }

    /**
     * Announces that the order timer of a burrowed unit with a computer record elapsed ({@link #BURROWED_TIMER}).
     *
     * @param unit             the burrowed unit
     * @param instructionLimit the instruction limit of each iscript run a hook starts
     */
    public void notifyBurrowedTimer(@NotNull Unit unit, int instructionLimit) {
        HookList<BurrowedTimerHook> hooks = this.burrowedTimerHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onBurrowedTimer(unit, instructionLimit);
        }
    }

    /**
     * Passes the transport capacity of a unit through the transport capacity hooks ({@link #TRANSPORT_CAPACITY}) in registration order.
     *
     * @param unit     the unit
     * @param capacity the space the unit type provides
     * @return the capacity the last hook returned, or the given capacity without a hook
     */
    public int getTransportCapacity(@NotNull Unit unit, int capacity) {
        HookList<TransportCapacityHook> hooks = this.transportCapacityHooks;

        for (int index = 0; index < hooks.size(); index++) {
            capacity = hooks.get(index).getTransportCapacity(unit, capacity);
        }

        return capacity;
    }

    /**
     * Announces that a unit is completed ({@link ScrHookPoints#UNIT_COMPLETED}).
     *
     * @param unit the completed unit
     */
    public void notifyCompleted(@NotNull Unit unit) {
        HookList<UnitCompletedHook> hooks = this.completedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onUnitCompleted(unit);
        }
    }

    /**
     * Announces that a unit leaves its owner ({@link ScrHookPoints#UNIT_REMOVED}).
     *
     * @param unit  the unit
     * @param death {@code true} if the unit dies, {@code false} if it changes owner
     */
    public void notifyRemoved(@NotNull Unit unit, boolean death) {
        HookList<UnitRemovedHook> hooks = this.removedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onUnitRemoved(unit, death);
        }
    }

    /**
     * Announces that a unit has a new owner ({@link ScrHookPoints#UNIT_ADOPTED}).
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each iscript run a hook starts
     */
    public void notifyAdopted(@NotNull Unit unit, int instructionLimit) {
        HookList<UnitAdoptedHook> hooks = this.adoptedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onUnitAdopted(unit, instructionLimit);
        }
    }

    /**
     * Announces that the owner change of a unit is finished ({@link ScrHookPoints#UNIT_OWNER_CHANGED}).
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each iscript run a hook starts
     */
    public void notifyOwnerChanged(@NotNull Unit unit, int instructionLimit) {
        HookList<UnitOwnerChangedHook> hooks = this.ownerChangedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onUnitOwnerChanged(unit, instructionLimit);
        }
    }

    /**
     * Announces that a unit dies and leaves the systems it provides for ({@link ScrHookPoints#UNIT_DYING}).
     *
     * @param unit the dying unit
     */
    public void notifyDying(@NotNull Unit unit) {
        HookList<UnitDyingHook> hooks = this.dyingHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onUnitDying(unit);
        }
    }

    /**
     * Asks the remains hooks ({@link ScrHookPoints#UNIT_REMAINS}) in registration order until one keeps the unit.
     *
     * @param unit             the dying unit
     * @param instructionLimit the instruction limit of each iscript run a hook starts
     * @return {@code true} if a hook keeps the unit, which ends its death, {@code false} otherwise
     */
    public boolean notifyRemains(@NotNull Unit unit, int instructionLimit) {
        HookList<UnitRemainsHook> hooks = this.remainsHooks;

        for (int index = 0; index < hooks.size(); index++) {
            if (hooks.get(index).keepsUnit(unit, instructionLimit)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Passes the terrain release of a removed unit through the terrain release hooks ({@link ScrHookPoints#TERRAIN_RELEASE}) in registration order.
     *
     * @param unit the removed unit
     * @return the answer of the last hook, {@code true} without a hook: {@code true} if the terrain is released
     */
    public boolean notifyTerrainRelease(@NotNull Unit unit) {
        HookList<TerrainReleaseHook> hooks = this.terrainReleaseHooks;
        boolean released = true;

        for (int index = 0; index < hooks.size(); index++) {
            released = hooks.get(index).releaseTerrain(unit, released);
        }

        return released;
    }

    /**
     * Announces that a building is destroyed ({@link ScrHookPoints#BUILDING_DESTROYED}).
     *
     * @param unit the destroyed building
     */
    public void notifyBuildingDestroyed(@NotNull Unit unit) {
        HookList<BuildingDestroyedHook> hooks = this.buildingDestroyedHooks;

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onBuildingDestroyed(unit);
        }
    }
}
