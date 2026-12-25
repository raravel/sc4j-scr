package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.*;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitBuildingFlight;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitHangar;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitNuclear;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordPools;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyMotion;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.production.*;
import org.fogofwarlabs.sc4j.scr.game.resource.UnitHarvesting;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Holds the unit slots of a game: their allocation, the native unit lists and their recycling.
 * <p>
 * The callers set the capacity and handle the storage initialization, the sprite and selection effects, the death timing and the final
 * recycling.
 * <p>
 * The slots, their allocation flags, generations and the free list are the engine unit pool of the game
 * ({@link org.fogofwarlabs.sc4j.engine.entity.Unit#KIND}, laid out by {@link UnitPoolLayout}), or outside a game an {@link EntityPool} of its own,
 * with the native slot policy ({@link UnitSlotPolicy}); this pool adds the native owner, creation, dead and map-revealer lists and the creation
 * metadata, and keeps the native checks of every operation. The type, owner, status and path collision flags, the vitals, the order, combat,
 * status, build, movement and cargo state, the flingy motion, the spare fields and skin, the links to other units and the links to the sprites,
 * sprite effects and orders of a unit are columns of the entity pool ({@link UnitBaseState#COLUMNS}, {@link UnitVitals#COLUMNS},
 * {@link UnitOrderState#COLUMNS}, {@link UnitCombatState#COLUMNS}, {@link UnitStatusState#COLUMNS}, {@link UnitBuildState#COLUMNS},
 * {@link UnitMovementState#COLUMNS}, {@link UnitCargoState#COLUMNS}, {@link FlingyMotion#COLUMNS}, {@link UnitSpareState#COLUMNS},
 * {@link UnitLinks#COLUMNS}, a link as the slot index of the linked unit, {@link UnitObjectLinks#COLUMNS}, a link as the entity index of the
 * linked object in the pool the unit pool is bound to, and {@link ComputerUnitRecord#UNIT_COLUMNS}, the computer record as its kind and index in
 * the record pools the unit pool is bound to), and so are the scalar unit fields of the native union, registered by their SC:R systems
 * ({@link LarvaSpawner#COLUMNS}, {@link UnitHarvesting#RESOURCE_COLUMNS}, {@link UnitResearch#RESEARCH_COLUMNS}, {@link UnitAddons#ADDON_COLUMNS},
 * {@link UnitBuildingFlight#LANDING_COLUMNS}, {@link UnitHarvesting#WORKER_COLUMNS}, {@link UnitTerranConstruction#REPAIR_COLUMNS},
 * {@link UnitHangar#HANGAR_COLUMNS} and {@link UnitNuclear#SILO_COLUMNS}), and so are the status timers of the spells
 * ({@link UnitStatusTimers#COLUMNS}). The local interface bytes, which follow the local player, are local columns of the entity pool
 * ({@link UnitInterfaceState#COLUMNS}), which it leaves out of its state hash and its snapshot. {@link Unit} reads and writes the columns through its
 * accessors.
 * <p>
 * The engine pool has a scratch slot ({@link EntityPool#acquireScratch()}): the stand-in unit under index {@code 0} ({@link #acquireScratch()}),
 * which a question about a new unit of a type fills ({@link UnitInitializer#prepareStandIn}) and releases when it ends ({@link #releaseScratch}).
 * The pool never allocates, lists or indexes it, the engine pool resets its columns to their defaults when it is released, and the state hash and
 * the snapshot leave it out. Its position, the native unit field outside the columns, keeps what an earlier use wrote;
 * {@link UnitInitializer#prepareStandIn} zeroes it.
 * <p>
 * In a game with game data the units also live in the engine unit lifecycle ({@link #setLifecycle}): a committed unit whose type WORD has a
 * content type, a {@code units.dat} entry or a unit type added after them, is announced with that type and the player of its owner BYTE
 * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#announceSpawn}) and completed or put under construction by its completed status;
 * it follows its owner, type and completed status changes ({@link Unit#setOwnerIndex}, {@link Unit#setUnitId}, {@link Unit#setStatus}); when it
 * joins the dead list it is removed until released and its slot is retired, and recycling releases it. A unit the lifecycle does not hold stays
 * allocated until it is recycled. A retired slot counts as allocated here ({@link #isAllocated}, {@link #getAllocatedCount()}).
 */
public final class UnitPool {
    /**
     * The unit capacity of the classic resource limits; a larger capacity is the extended unit limit, whose unit handles use the wider index field.
     */
    public static final int CLASSIC_UNIT_CAPACITY = 1700;
    /**
     * The largest supported capacity, which keeps the pool indices inside the thirteen-bit handle index field; the capacity of the engine unit
     * pool of a game whose setup has no pool limits.
     */
    public static final int MAXIMUM_CAPACITY = 8191;

    /**
     * The number of live creation lists: the active list and the hidden list.
     */
    static final int CREATED_LIST_COUNT = 2;

    /**
     * The entity index of the first unit: the one-based native pool index; the stand-in unit of the scratch slot is index {@code 0} below it.
     */
    private static final int INDEX_BASE = 1;

    /**
     * The mask of the WORD creation metadata.
     */
    private static final int CREATION_TAG_MASK = 0xFFFF;
    /**
     * The mask of the generation BYTE.
     */
    private static final int GENERATION_BYTE_MASK = 0xFF;

    /**
     * The unit pool columns, in registration order: the base state (type, owner, status and path collision flags), the vitals, the order, combat,
     * status, build, movement and cargo state, the flingy motion, the spare fields and skin, the links to other units, the links to sprites,
     * sprite effects and orders, the computer record, the columns of the native union, the status timers, then the local interface bytes.
     */
    private static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = Stream.of(
            UnitBaseState.COLUMNS,
            UnitVitals.COLUMNS, UnitOrderState.COLUMNS, UnitCombatState.COLUMNS, UnitStatusState.COLUMNS, UnitBuildState.COLUMNS,
            UnitMovementState.COLUMNS, UnitCargoState.COLUMNS, FlingyMotion.COLUMNS, UnitSpareState.COLUMNS,
            UnitLinks.COLUMNS,
            UnitObjectLinks.COLUMNS,
            ComputerUnitRecord.UNIT_COLUMNS,
            LarvaSpawner.COLUMNS,
            UnitHarvesting.RESOURCE_COLUMNS,
            UnitResearch.RESEARCH_COLUMNS, UnitAddons.ADDON_COLUMNS, UnitBuildingFlight.LANDING_COLUMNS,
            UnitHarvesting.WORKER_COLUMNS, UnitTerranConstruction.REPAIR_COLUMNS,
            UnitHangar.HANGAR_COLUMNS,
            UnitNuclear.SILO_COLUMNS,
            UnitStatusTimers.COLUMNS,
            UnitInterfaceState.COLUMNS
    ).flatMap(List::stream).toList();

    /**
     * The positions of the unit list heads and tails in the saved order.
     */
    private static final int SAVED_FIRST_ACTIVE = 0;
    private static final int SAVED_FIRST_HIDDEN = 1;
    private static final int SAVED_FIRST_DEAD = 2;
    private static final int SAVED_FIRST_REVEALER = 3;
    private static final int SAVED_LAST_ACTIVE = 4;
    private static final int SAVED_LAST_HIDDEN = 5;
    private static final int SAVED_LAST_DEAD = 6;
    private static final int SAVED_LAST_REVEALER = 7;

    /**
     * The unit-list heads that EUD writes can replace.
     */
    public enum ListHead {
        /**
         * The first hidden unit.
         */
        FIRST_HIDDEN,
        /**
         * The last dying unit.
         */
        LAST_DEAD,
        /**
         * The first active unit.
         */
        FIRST_ACTIVE,
        /**
         * The first map revealer.
         */
        FIRST_REVEALER,
        /**
         * The first free slot.
         */
        FIRST_FREE,
        /**
         * The last free slot.
         */
        LAST_FREE
    }

    /**
     * The slots of a pool on its engine allocator: the allocator, the read view and free list of its pool and the unit pool columns.
     */
    private static final class Slots {
        private final @NotNull EntityAllocator<org.fogofwarlabs.sc4j.engine.entity.Unit> allocator;
        private final @NotNull EntityPool<org.fogofwarlabs.sc4j.engine.entity.Unit> pool;
        private final @NotNull SlotList freeSlots;

        private final @NotNull IntColumn unitTypes;
        private final @NotNull IntColumn owners;
        private final @NotNull IntColumn statuses;
        private final @NotNull IntColumn pathCollisionFlags;
        private final @NotNull FlingyMotion flingyMotion;

        private final @NotNull IntColumn hitPoints;
        private final @NotNull IntColumn shieldPoints;
        private final @NotNull IntColumn energies;
        private final @NotNull IntColumn damageOverlayCounts;
        private final @NotNull IntColumn remainingLifetimes;
        private final @NotNull IntColumn lastAttackingPlayers;
        private final @NotNull IntColumn wireframeRandomizers;
        private final @NotNull IntColumn previousVisibleHitPoints;
        private final @NotNull IntColumn killCounts;

        private final @NotNull IntColumn orderSignals;
        private final @NotNull IntColumn primaryOrders;
        private final @NotNull IntColumn primaryOrderStates;
        private final @NotNull IntColumn orderTargetUnitTypes;
        private final @NotNull IntColumn orderTargetXs;
        private final @NotNull IntColumn orderTargetYs;
        private final @NotNull IntColumn primaryOrderCountdowns;
        private final @NotNull IntColumn secondaryOrders;
        private final @NotNull IntColumn secondaryOrderStates;
        private final @NotNull IntColumn secondaryOrderPositions;
        private final @NotNull IntColumn classicEventBytes;
        private final @NotNull IntColumn rallyPositionXs;
        private final @NotNull IntColumn rallyPositionYs;

        private final @NotNull IntColumn cooldownTimers;
        private final @NotNull IntColumn spellTargetFlags;
        private final @NotNull IntColumn nextHitNearTargetIndices;
        private final @NotNull IntColumn airStrengths;
        private final @NotNull IntColumn groundStrengths;

        private final @NotNull IntColumn visibilityUpdateCountdowns;
        private final @NotNull IntColumn statusCycleElapsedFrames;
        private final @NotNull IntColumn cloakCounters;
        private final @NotNull IntColumn parasiteFlags;
        private final @NotNull IntColumn blindnessStates;
        private final @NotNull IntColumn detectionFlags;
        private final @NotNull IntColumn currentButtonSets;
        private final @NotNull IntColumn highlightedOrderCounts;
        private final @NotNull IntColumn userActionFlags;
        private final @NotNull IntColumn healingStates;
        private final @NotNull BooleanColumn cloakedLinkedFlags;

        private final @NotNull IntColumn buildQueueTypes;
        private final @NotNull IntColumn buildQueueIndices;
        private final @NotNull IntColumn constructionHitPointIncrements;
        private final @NotNull IntColumn constructionShieldIncrements;
        private final @NotNull IntColumn remainingBuildTimes;
        private final @NotNull IntColumn previousUnitTypes;

        private final @NotNull IntColumn speedIncreaseBytes;
        private final @NotNull IntColumn speedDecreaseBytes;
        private final @NotNull IntColumn flingyTypes;
        private final @NotNull IntColumn movementStates;
        private final @NotNull IntColumn movementDestinationCountdowns;
        private final @NotNull IntColumn pathRecalculationCountdowns;
        private final @NotNull IntColumn terrainCollisionLefts;
        private final @NotNull IntColumn terrainCollisionTops;
        private final @NotNull IntColumn terrainCollisionRights;
        private final @NotNull IntColumn terrainCollisionBottoms;
        private final @NotNull IntColumn repulsionFlags;
        private final @NotNull IntColumn repulsionDirections;
        private final @NotNull IntColumn repulsionCellXs;
        private final @NotNull IntColumn repulsionCellYs;
        private final @NotNull IntColumn minimumHorizontalEdgeIndices;
        private final @NotNull IntColumn maximumHorizontalEdgeIndices;
        private final @NotNull IntColumn minimumVerticalEdgeIndices;
        private final @NotNull IntColumn maximumVerticalEdgeIndices;
        private final @NotNull IntColumn pathIndices;

        private final @NotNull IntColumn loadedUnitHandleExtensionBits;
        private final @NotNull IntColumn carryingFlags;
        private final @NotNull IntColumn loadedUnitHandles;

        private final @NotNull IntColumn spareWords;
        private final @NotNull IntColumn classicUnusedBytes;
        private final @NotNull IntColumn skins;

        private final @NotNull IntColumn previousPsiProviders;
        private final @NotNull IntColumn nextPsiProviders;
        private final @NotNull IntColumn targetResourceUnits;
        private final @NotNull IntColumn gatherTargets;
        private final @NotNull IntColumn firstGatheringWorkers;
        private final @NotNull IntColumn lastGatheringWorkers;
        private final @NotNull IntColumn previousGatheringWorkers;
        private final @NotNull IntColumn nextGatheringWorkers;
        private final @NotNull IntColumn rallyTargetUnits;
        private final @NotNull IntColumn irradiatingUnits;
        private final @NotNull IntColumn siloNukes;
        private final @NotNull IntColumn nydusExits;
        private final @NotNull IntColumn firstInsideHangarUnits;
        private final @NotNull IntColumn firstOutsideHangarUnits;
        private final @NotNull IntColumn hangarParents;
        private final @NotNull IntColumn nextHangarUnits;
        private final @NotNull IntColumn nextCloakedUnits;
        private final @NotNull IntColumn subunits;
        private final @NotNull IntColumn orderTargetUnits;
        private final @NotNull IntColumn parentUnits;
        private final @NotNull IntColumn movementTargetUnits;
        private final @NotNull IntColumn automaticTargetUnits;
        private final @NotNull IntColumn currentBuildUnits;
        private final @NotNull IntColumn carriedPowerups;
        private final @NotNull IntColumn powerupCarriers;
        private final @NotNull IntColumn addons;
        private final @NotNull IntColumn previousHangarUnits;
        private final @NotNull IntColumn previousCloakedUnits;

        private final @NotNull IntColumn psiFieldSprites;
        private final @NotNull IntColumn nukeDots;
        private final @NotNull IntColumn sprites;
        private final @NotNull IntColumn firstOrders;
        private final @NotNull IntColumn lastOrders;

        private final @NotNull IntColumn computerRecords;

        private final @NotNull IntColumn larvaSpawnCountdowns;
        private final @NotNull IntColumn secondLarvaSideCounts;
        private final @NotNull IntColumn thirdLarvaSideCounts;
        private final @NotNull IntColumn fourthLarvaSideCounts;
        private final @NotNull IntColumn creepTimers;

        private final @NotNull IntColumn resourceAmounts;
        private final @NotNull IntColumn resourceAreaIndices;
        private final @NotNull IntColumn resourceClaimBytes;
        private final @NotNull IntColumn resourceBeingGatheredBytes;

        private final @NotNull IntColumn researchTypes;
        private final @NotNull IntColumn upgradeTypes;
        private final @NotNull IntColumn upgradeResearchTimes;
        private final @NotNull IntColumn upgradeLevels;
        private final @NotNull IntColumn addonBuildTypes;
        private final @NotNull IntColumn landingBytes;

        private final @NotNull IntColumn targetResourceXs;
        private final @NotNull IntColumn targetResourceYs;
        private final @NotNull IntColumn gatheringResourceBytes;
        private final @NotNull IntColumn carriedResourceAmounts;
        private final @NotNull IntColumn repairTimers;

        private final @NotNull IntColumn spiderMineCounts;
        private final @NotNull IntColumn insideHangarCounts;
        private final @NotNull IntColumn outsideHangarCounts;
        private final @NotNull IntColumn hangarOutsideBytes;
        private final @NotNull IntColumn hangarSpareBytes;

        private final @NotNull IntColumn siloReadyDwords;

        private final @NotNull IntColumn defensiveMatrixHealths;
        private final @NotNull IntColumn defensiveMatrixTimers;
        private final @NotNull IntColumn lockdownTimers;
        private final @NotNull IntColumn irradiateTimers;
        private final @NotNull IntColumn irradiateOwners;
        private final @NotNull IntColumn stasisTimers;
        private final @NotNull IntColumn plagueTimers;
        private final @NotNull IntColumn stormTimers;
        private final @NotNull IntColumn maelstromTimers;
        private final @NotNull IntColumn acidSporeCounts;
        private final @NotNull IntColumn acidSporeTimers;

        private final @NotNull IntColumn alertMarks;
        private final @NotNull IntColumn localEventBytes;

        /**
         * Creates a {@link Slots} instance over an allocator whose pool holds the unit pool columns ({@link #getColumns()}).
         *
         * @param allocator the allocator of the pool
         * @param freeSlots the free list of the pool, kept by the pool's slot policy
         * @throws IllegalArgumentException if the pool lacks a unit pool column
         */
        private Slots(@NotNull EntityAllocator<org.fogofwarlabs.sc4j.engine.entity.Unit> allocator, @NotNull SlotList freeSlots) {
            this.allocator = allocator;
            this.pool      = allocator.getPool();
            this.freeSlots = freeSlots;

            this.unitTypes          = this.pool.getColumn(UnitBaseState.UNIT_TYPE_COLUMN);
            this.owners             = this.pool.getColumn(UnitBaseState.OWNER_COLUMN);
            this.statuses           = this.pool.getColumn(UnitBaseState.STATUS_COLUMN);
            this.pathCollisionFlags = this.pool.getColumn(UnitBaseState.PATH_COLLISION_FLAGS_COLUMN);
            this.flingyMotion       = new FlingyMotion(this.pool);

            this.hitPoints                = this.pool.getColumn(UnitVitals.HIT_POINTS_COLUMN);
            this.shieldPoints             = this.pool.getColumn(UnitVitals.SHIELD_POINTS_COLUMN);
            this.energies                 = this.pool.getColumn(UnitVitals.ENERGY_COLUMN);
            this.damageOverlayCounts      = this.pool.getColumn(UnitVitals.DAMAGE_OVERLAY_COUNT_COLUMN);
            this.remainingLifetimes       = this.pool.getColumn(UnitVitals.REMAINING_LIFETIME_COLUMN);
            this.lastAttackingPlayers     = this.pool.getColumn(UnitVitals.LAST_ATTACKING_PLAYER_COLUMN);
            this.wireframeRandomizers     = this.pool.getColumn(UnitVitals.WIREFRAME_RANDOMIZER_COLUMN);
            this.previousVisibleHitPoints = this.pool.getColumn(UnitVitals.PREVIOUS_VISIBLE_HIT_POINTS_COLUMN);
            this.killCounts               = this.pool.getColumn(UnitVitals.KILL_COUNT_COLUMN);

            this.orderSignals            = this.pool.getColumn(UnitOrderState.ORDER_SIGNAL_COLUMN);
            this.primaryOrders           = this.pool.getColumn(UnitOrderState.PRIMARY_ORDER_COLUMN);
            this.primaryOrderStates      = this.pool.getColumn(UnitOrderState.PRIMARY_ORDER_STATE_COLUMN);
            this.orderTargetUnitTypes    = this.pool.getColumn(UnitOrderState.ORDER_TARGET_UNIT_TYPE_COLUMN);
            this.orderTargetXs           = this.pool.getColumn(UnitOrderState.ORDER_TARGET_X_COLUMN);
            this.orderTargetYs           = this.pool.getColumn(UnitOrderState.ORDER_TARGET_Y_COLUMN);
            this.primaryOrderCountdowns  = this.pool.getColumn(UnitOrderState.PRIMARY_ORDER_COUNTDOWN_COLUMN);
            this.secondaryOrders         = this.pool.getColumn(UnitOrderState.SECONDARY_ORDER_COLUMN);
            this.secondaryOrderStates    = this.pool.getColumn(UnitOrderState.SECONDARY_ORDER_STATE_COLUMN);
            this.secondaryOrderPositions = this.pool.getColumn(UnitOrderState.SECONDARY_ORDER_POSITION_COLUMN);
            this.classicEventBytes       = this.pool.getColumn(UnitOrderState.CLASSIC_EVENT_BYTES_COLUMN);
            this.rallyPositionXs         = this.pool.getColumn(UnitOrderState.RALLY_POSITION_X_COLUMN);
            this.rallyPositionYs         = this.pool.getColumn(UnitOrderState.RALLY_POSITION_Y_COLUMN);

            this.cooldownTimers           = this.pool.getColumn(UnitCombatState.COOLDOWN_TIMERS_COLUMN);
            this.spellTargetFlags         = this.pool.getColumn(UnitCombatState.SPELL_TARGET_FLAGS_COLUMN);
            this.nextHitNearTargetIndices = this.pool.getColumn(UnitCombatState.NEXT_HIT_NEAR_TARGET_INDEX_COLUMN);
            this.airStrengths             = this.pool.getColumn(UnitCombatState.AIR_STRENGTH_COLUMN);
            this.groundStrengths          = this.pool.getColumn(UnitCombatState.GROUND_STRENGTH_COLUMN);

            this.visibilityUpdateCountdowns = this.pool.getColumn(UnitStatusState.VISIBILITY_UPDATE_COUNTDOWN_COLUMN);
            this.statusCycleElapsedFrames   = this.pool.getColumn(UnitStatusState.STATUS_CYCLE_ELAPSED_COLUMN);
            this.cloakCounters              = this.pool.getColumn(UnitStatusState.CLOAK_COUNTER_COLUMN);
            this.parasiteFlags              = this.pool.getColumn(UnitStatusState.PARASITE_FLAGS_COLUMN);
            this.blindnessStates            = this.pool.getColumn(UnitStatusState.BLINDNESS_STATE_COLUMN);
            this.detectionFlags             = this.pool.getColumn(UnitStatusState.DETECTION_FLAGS_COLUMN);
            this.currentButtonSets          = this.pool.getColumn(UnitStatusState.CURRENT_BUTTON_SET_COLUMN);
            this.highlightedOrderCounts     = this.pool.getColumn(UnitStatusState.HIGHLIGHTED_ORDER_COUNT_COLUMN);
            this.userActionFlags            = this.pool.getColumn(UnitStatusState.USER_ACTION_FLAGS_COLUMN);
            this.healingStates              = this.pool.getColumn(UnitStatusState.HEALING_STATE_COLUMN);
            this.cloakedLinkedFlags         = this.pool.getColumn(UnitStatusState.CLOAKED_LINKED_COLUMN);

            this.buildQueueTypes                = this.pool.getColumn(UnitBuildState.BUILD_QUEUE_TYPES_COLUMN);
            this.buildQueueIndices              = this.pool.getColumn(UnitBuildState.BUILD_QUEUE_INDEX_COLUMN);
            this.constructionHitPointIncrements = this.pool.getColumn(UnitBuildState.CONSTRUCTION_HIT_POINT_INCREMENT_COLUMN);
            this.constructionShieldIncrements   = this.pool.getColumn(UnitBuildState.CONSTRUCTION_SHIELD_INCREMENT_COLUMN);
            this.remainingBuildTimes            = this.pool.getColumn(UnitBuildState.REMAINING_BUILD_TIME_COLUMN);
            this.previousUnitTypes              = this.pool.getColumn(UnitBuildState.PREVIOUS_UNIT_TYPE_COLUMN);

            this.speedIncreaseBytes            = this.pool.getColumn(UnitMovementState.SPEED_INCREASE_COLUMN);
            this.speedDecreaseBytes            = this.pool.getColumn(UnitMovementState.SPEED_DECREASE_COLUMN);
            this.flingyTypes                   = this.pool.getColumn(UnitMovementState.FLINGY_TYPE_COLUMN);
            this.movementStates                = this.pool.getColumn(UnitMovementState.MOVEMENT_STATE_COLUMN);
            this.movementDestinationCountdowns = this.pool.getColumn(UnitMovementState.MOVEMENT_DESTINATION_COUNTDOWN_COLUMN);
            this.pathRecalculationCountdowns   = this.pool.getColumn(UnitMovementState.PATH_RECALCULATION_COUNTDOWN_COLUMN);
            this.terrainCollisionLefts         = this.pool.getColumn(UnitMovementState.TERRAIN_COLLISION_LEFT_COLUMN);
            this.terrainCollisionTops          = this.pool.getColumn(UnitMovementState.TERRAIN_COLLISION_TOP_COLUMN);
            this.terrainCollisionRights        = this.pool.getColumn(UnitMovementState.TERRAIN_COLLISION_RIGHT_COLUMN);
            this.terrainCollisionBottoms       = this.pool.getColumn(UnitMovementState.TERRAIN_COLLISION_BOTTOM_COLUMN);
            this.repulsionFlags                = this.pool.getColumn(UnitMovementState.REPULSION_FLAGS_COLUMN);
            this.repulsionDirections           = this.pool.getColumn(UnitMovementState.REPULSION_DIRECTION_COLUMN);
            this.repulsionCellXs               = this.pool.getColumn(UnitMovementState.REPULSION_CELL_X_COLUMN);
            this.repulsionCellYs               = this.pool.getColumn(UnitMovementState.REPULSION_CELL_Y_COLUMN);
            this.minimumHorizontalEdgeIndices  = this.pool.getColumn(UnitMovementState.MINIMUM_HORIZONTAL_EDGE_COLUMN);
            this.maximumHorizontalEdgeIndices  = this.pool.getColumn(UnitMovementState.MAXIMUM_HORIZONTAL_EDGE_COLUMN);
            this.minimumVerticalEdgeIndices    = this.pool.getColumn(UnitMovementState.MINIMUM_VERTICAL_EDGE_COLUMN);
            this.maximumVerticalEdgeIndices    = this.pool.getColumn(UnitMovementState.MAXIMUM_VERTICAL_EDGE_COLUMN);
            this.pathIndices                   = this.pool.getColumn(UnitMovementState.PATH_INDEX_COLUMN);

            this.loadedUnitHandleExtensionBits = this.pool.getColumn(UnitCargoState.LOADED_HANDLE_EXTENSION_BITS_COLUMN);
            this.carryingFlags                 = this.pool.getColumn(UnitCargoState.CARRYING_FLAGS_COLUMN);
            this.loadedUnitHandles             = this.pool.getColumn(UnitCargoState.LOADED_HANDLES_COLUMN);

            this.spareWords         = this.pool.getColumn(UnitSpareState.SPARE_WORD_COLUMN);
            this.classicUnusedBytes = this.pool.getColumn(UnitSpareState.CLASSIC_UNUSED_BYTE_COLUMN);
            this.skins              = this.pool.getColumn(UnitSpareState.SKIN_COLUMN);

            this.previousPsiProviders     = this.pool.getColumn(UnitLinks.PREVIOUS_PSI_PROVIDER_COLUMN);
            this.nextPsiProviders         = this.pool.getColumn(UnitLinks.NEXT_PSI_PROVIDER_COLUMN);
            this.targetResourceUnits      = this.pool.getColumn(UnitLinks.TARGET_RESOURCE_UNIT_COLUMN);
            this.gatherTargets            = this.pool.getColumn(UnitLinks.GATHER_TARGET_COLUMN);
            this.firstGatheringWorkers    = this.pool.getColumn(UnitLinks.FIRST_GATHERING_WORKER_COLUMN);
            this.lastGatheringWorkers     = this.pool.getColumn(UnitLinks.LAST_GATHERING_WORKER_COLUMN);
            this.previousGatheringWorkers = this.pool.getColumn(UnitLinks.PREVIOUS_GATHERING_WORKER_COLUMN);
            this.nextGatheringWorkers     = this.pool.getColumn(UnitLinks.NEXT_GATHERING_WORKER_COLUMN);
            this.rallyTargetUnits         = this.pool.getColumn(UnitLinks.RALLY_TARGET_UNIT_COLUMN);
            this.irradiatingUnits         = this.pool.getColumn(UnitLinks.IRRADIATED_BY_COLUMN);
            this.siloNukes                = this.pool.getColumn(UnitLinks.SILO_NUKE_COLUMN);
            this.nydusExits               = this.pool.getColumn(UnitLinks.NYDUS_EXIT_COLUMN);
            this.firstInsideHangarUnits   = this.pool.getColumn(UnitLinks.FIRST_INSIDE_HANGAR_UNIT_COLUMN);
            this.firstOutsideHangarUnits  = this.pool.getColumn(UnitLinks.FIRST_OUTSIDE_HANGAR_UNIT_COLUMN);
            this.hangarParents            = this.pool.getColumn(UnitLinks.HANGAR_PARENT_COLUMN);
            this.nextHangarUnits          = this.pool.getColumn(UnitLinks.NEXT_HANGAR_UNIT_COLUMN);
            this.nextCloakedUnits         = this.pool.getColumn(UnitLinks.NEXT_CLOAKED_UNIT_COLUMN);
            this.subunits                 = this.pool.getColumn(UnitLinks.SUBUNIT_COLUMN);
            this.orderTargetUnits         = this.pool.getColumn(UnitLinks.ORDER_TARGET_UNIT_COLUMN);
            this.parentUnits              = this.pool.getColumn(UnitLinks.PARENT_UNIT_COLUMN);
            this.movementTargetUnits      = this.pool.getColumn(UnitLinks.MOVEMENT_TARGET_UNIT_COLUMN);
            this.automaticTargetUnits     = this.pool.getColumn(UnitLinks.AUTOMATIC_TARGET_UNIT_COLUMN);
            this.currentBuildUnits        = this.pool.getColumn(UnitLinks.CURRENT_BUILD_UNIT_COLUMN);
            this.carriedPowerups          = this.pool.getColumn(UnitLinks.CARRIED_POWERUP_COLUMN);
            this.powerupCarriers          = this.pool.getColumn(UnitLinks.POWERUP_CARRIER_COLUMN);
            this.addons                   = this.pool.getColumn(UnitLinks.ADDON_COLUMN);
            this.previousHangarUnits      = this.pool.getColumn(UnitLinks.PREVIOUS_HANGAR_UNIT_COLUMN);
            this.previousCloakedUnits     = this.pool.getColumn(UnitLinks.PREVIOUS_CLOAKED_UNIT_COLUMN);

            this.psiFieldSprites = this.pool.getColumn(UnitObjectLinks.PSI_FIELD_SPRITE_COLUMN);
            this.nukeDots        = this.pool.getColumn(UnitObjectLinks.NUKE_DOT_COLUMN);
            this.sprites         = this.pool.getColumn(UnitObjectLinks.SPRITE_COLUMN);
            this.firstOrders     = this.pool.getColumn(UnitObjectLinks.FIRST_ORDER_COLUMN);
            this.lastOrders      = this.pool.getColumn(UnitObjectLinks.LAST_ORDER_COLUMN);

            this.computerRecords = this.pool.getColumn(ComputerUnitRecord.UNIT_COLUMN);

            this.larvaSpawnCountdowns  = this.pool.getColumn(LarvaSpawner.SPAWN_COUNTDOWN_COLUMN);
            this.secondLarvaSideCounts = this.pool.getColumn(LarvaSpawner.SECOND_SIDE_COUNT_COLUMN);
            this.thirdLarvaSideCounts  = this.pool.getColumn(LarvaSpawner.THIRD_SIDE_COUNT_COLUMN);
            this.fourthLarvaSideCounts = this.pool.getColumn(LarvaSpawner.FOURTH_SIDE_COUNT_COLUMN);
            this.creepTimers           = this.pool.getColumn(LarvaSpawner.CREEP_TIMER_COLUMN);

            this.resourceAmounts            = this.pool.getColumn(UnitHarvesting.RESOURCE_AMOUNT_COLUMN);
            this.resourceAreaIndices        = this.pool.getColumn(UnitHarvesting.RESOURCE_AREA_COLUMN);
            this.resourceClaimBytes         = this.pool.getColumn(UnitHarvesting.RESOURCE_CLAIM_COLUMN);
            this.resourceBeingGatheredBytes = this.pool.getColumn(UnitHarvesting.RESOURCE_BEING_GATHERED_COLUMN);

            this.researchTypes        = this.pool.getColumn(UnitResearch.RESEARCH_TYPE_COLUMN);
            this.upgradeTypes         = this.pool.getColumn(UnitResearch.UPGRADE_TYPE_COLUMN);
            this.upgradeResearchTimes = this.pool.getColumn(UnitResearch.RESEARCH_TIME_COLUMN);
            this.upgradeLevels        = this.pool.getColumn(UnitResearch.UPGRADE_LEVEL_COLUMN);
            this.addonBuildTypes      = this.pool.getColumn(UnitAddons.ADDON_BUILD_TYPE_COLUMN);
            this.landingBytes         = this.pool.getColumn(UnitBuildingFlight.LANDING_COLUMN);

            this.targetResourceXs       = this.pool.getColumn(UnitHarvesting.TARGET_RESOURCE_X_COLUMN);
            this.targetResourceYs       = this.pool.getColumn(UnitHarvesting.TARGET_RESOURCE_Y_COLUMN);
            this.gatheringResourceBytes = this.pool.getColumn(UnitHarvesting.GATHERING_COLUMN);
            this.carriedResourceAmounts = this.pool.getColumn(UnitHarvesting.CARRIED_AMOUNT_COLUMN);
            this.repairTimers           = this.pool.getColumn(UnitTerranConstruction.REPAIR_TIMER_COLUMN);

            this.spiderMineCounts    = this.pool.getColumn(UnitHangar.SPIDER_MINE_COUNT_COLUMN);
            this.insideHangarCounts  = this.pool.getColumn(UnitHangar.INSIDE_COUNT_COLUMN);
            this.outsideHangarCounts = this.pool.getColumn(UnitHangar.OUTSIDE_COUNT_COLUMN);
            this.hangarOutsideBytes  = this.pool.getColumn(UnitHangar.OUTSIDE_COLUMN);
            this.hangarSpareBytes    = this.pool.getColumn(UnitHangar.SPARE_BYTE_COLUMN);

            this.siloReadyDwords = this.pool.getColumn(UnitNuclear.SILO_READY_COLUMN);

            this.defensiveMatrixHealths = this.pool.getColumn(UnitStatusTimers.DEFENSIVE_MATRIX_HEALTH_COLUMN);
            this.defensiveMatrixTimers  = this.pool.getColumn(UnitStatusTimers.DEFENSIVE_MATRIX_TIMER_COLUMN);
            this.lockdownTimers         = this.pool.getColumn(UnitStatusTimers.LOCKDOWN_TIMER_COLUMN);
            this.irradiateTimers        = this.pool.getColumn(UnitStatusTimers.IRRADIATE_TIMER_COLUMN);
            this.irradiateOwners        = this.pool.getColumn(UnitStatusTimers.IRRADIATE_OWNER_COLUMN);
            this.stasisTimers           = this.pool.getColumn(UnitStatusTimers.STASIS_TIMER_COLUMN);
            this.plagueTimers           = this.pool.getColumn(UnitStatusTimers.PLAGUE_TIMER_COLUMN);
            this.stormTimers            = this.pool.getColumn(UnitStatusTimers.STORM_TIMER_COLUMN);
            this.maelstromTimers        = this.pool.getColumn(UnitStatusTimers.MAELSTROM_TIMER_COLUMN);
            this.acidSporeCounts        = this.pool.getColumn(UnitStatusTimers.ACID_SPORE_COUNT_COLUMN);
            this.acidSporeTimers        = this.pool.getColumn(UnitStatusTimers.ACID_SPORE_TIMERS_COLUMN);

            this.alertMarks      = this.pool.getColumn(UnitInterfaceState.ALERT_MARK_COLUMN);
            this.localEventBytes = this.pool.getColumn(UnitInterfaceState.LOCAL_EVENT_BYTES_COLUMN);
        }
    }

    /**
     * Returns the unit pool columns, in registration order: the base state ({@link UnitBaseState}), the vitals ({@link UnitVitals}), the order,
     * combat, status, build, movement and cargo state ({@link UnitOrderState}, {@link UnitCombatState}, {@link UnitStatusState},
     * {@link UnitBuildState}, {@link UnitMovementState}, {@link UnitCargoState}), the flingy motion ({@link FlingyMotion}), the spare fields and
     * skin ({@link UnitSpareState}), the links to other units ({@link UnitLinks}), the links to sprites, sprite effects and orders
     * ({@link UnitObjectLinks}), the computer record ({@link ComputerUnitRecord#UNIT_COLUMNS}), the columns of the native union, the status timers
     * ({@link UnitStatusTimers}), then the local interface bytes ({@link UnitInterfaceState}), which a game declares for its engine unit pool.
     *
     * @return the column keys
     */
    public static @NotNull List<@NotNull ColumnKey<?>> getColumns() {
        return COLUMNS;
    }


    /**
     * The slots of the engine pool ({@link #bind}); a native capacity below it leaves the slots above the native capacity outside the free list.
     */
    private final int slotCapacity;
    /**
     * The native capacity, at most the slot capacity ({@link #establishCapacity}).
     */
    private int capacity;

    /**
     * The players of the game by slot index, the engine owners of the native owner BYTEs ({@link #getPlayer(int)}); empty until the game
     * attaches.
     */
    private @NotNull Player @NotNull [] players;

    /**
     * The slots with their allocation flags, generations and the doubly linked free list, once the pool is bound to its allocator.
     */
    private final @NotNull UnitSlotPolicy slotPolicy;
    private @Nullable Slots slots;

    /**
     * The engine unit lifecycle of the game that announces its units and the unit types of the game's content that give them their engine types
     * ({@link #setLifecycle}), {@code null} outside a game with game data.
     */
    private org.fogofwarlabs.sc4j.engine.lifecycle.@Nullable UnitLifecycle lifecycle;
    private @Nullable TypeRegistry<UnitType> unitTypes;

    /**
     * The retired slots: the dying units the engine lifecycle removed until their release.
     */
    private int retiredCount;

    private final int @NotNull [] creationTags;

    /**
     * The pools the object links of the units resolve through ({@link UnitObjectLinks}): the sprites, the sprite effects and the orders the pool
     * is bound to ({@link #bindSprites}, {@link #bindSpriteEffects}, {@link #bindOrders}), and the record pools the computer records of the units
     * resolve through ({@link ComputerUnitRecord#UNIT_COLUMN}, {@link #bindComputerRecords}).
     */
    private final @NotNull LinkTargetPool<Sprite> spriteLinkTargets;
    private final @NotNull LinkTargetPool<SpriteEffect> spriteEffectLinkTargets;
    private final @NotNull LinkTargetPool<OrderPool.Order> orderLinkTargets;
    private final @NotNull ComputerRecordLinkTargets computerRecordLinkTargets;

    private final int @NotNull [] firstOwnerIndices;
    private final int @NotNull [] previousOwnerIndices;
    private final int @NotNull [] nextOwnerIndices;

    private final int @NotNull [] nextCreatedIndices;
    private final int @NotNull [] previousCreatedIndices;
    private int firstGroundedIndex;
    private int lastGroundedIndex;
    private int firstHiddenIndex;
    private int lastHiddenIndex;
    private int firstDeadIndex;
    private int lastDeadIndex;

    private final boolean @NotNull [] revealers;
    private int firstRevealerIndex;
    private int lastRevealerIndex;

    /**
     * Creates a {@link UnitPool} instance outside an engine game, on an allocator of its own with a scratch slot, with zeroed generations.
     * <p>
     * The initial free traversal is {@code 1, capacity, capacity - 1, ..., 2}; slot {@code 2} is the tail when it exists.
     * The supported capacity keeps indices within the thirteen-bit handle field.
     *
     * @param capacity the runtime capacity
     * @throws IllegalArgumentException if capacity is outside the supported {@code 0..8191} range
     */
    public UnitPool(int capacity) {
        this(capacity, capacity);

        this.bind(new EntityAllocator<>(capacity, INDEX_BASE, true, this.createFactory(), this.slotPolicy, PoolGrowth.FIXED, COLUMNS));
    }

    /**
     * Creates a {@link UnitPool} instance for an engine unit pool that does not exist yet: the pool's factory ({@link #createFactory()}) and
     * slot policy ({@link #getSlotPolicy()}) create its slots, then the pool is bound to its allocator ({@link #bind}).
     *
     * @param slotCapacity the unit slots of the engine unit pool
     * @param capacity     the native capacity, at most the slot capacity
     * @throws IllegalArgumentException if a capacity is outside {@code 0..8191} or the native capacity exceeds the slot capacity
     */
    UnitPool(int slotCapacity, int capacity) {
        if (slotCapacity < 0 || slotCapacity > MAXIMUM_CAPACITY || capacity < 0 || capacity > slotCapacity) {
            throw Exceptions.newIllegalArgumentException("Unsupported native unit pool capacity: {0} of {1} slots", capacity, slotCapacity);
        }

        this.slotCapacity = slotCapacity;
        this.capacity     = capacity;

        this.players = new Player[0];

        this.slotPolicy = new UnitSlotPolicy();
        this.slots      = null;

        this.lifecycle = null;
        this.unitTypes = null;

        this.retiredCount = 0;

        this.creationTags = new int[slotCapacity + 1];

        this.spriteLinkTargets         = new LinkTargetPool<>(Sprite.KIND);
        this.spriteEffectLinkTargets   = new LinkTargetPool<>(SpriteEffect.KIND);
        this.orderLinkTargets          = new LinkTargetPool<>(OrderPool.Order.KIND);
        this.computerRecordLinkTargets = new ComputerRecordLinkTargets();

        this.firstOwnerIndices    = new int[PlayerTable.PLAYER_SLOTS];
        this.previousOwnerIndices = new int[slotCapacity + 1];
        this.nextOwnerIndices     = new int[slotCapacity + 1];

        this.nextCreatedIndices     = new int[slotCapacity + 1];
        this.previousCreatedIndices = new int[slotCapacity + 1];
        this.firstGroundedIndex     = 0;
        this.lastGroundedIndex      = 0;
        this.firstHiddenIndex       = 0;
        this.lastHiddenIndex        = 0;
        this.firstDeadIndex         = 0;
        this.lastDeadIndex          = 0;

        this.revealers          = new boolean[slotCapacity + 1];
        this.firstRevealerIndex = 0;
        this.lastRevealerIndex  = 0;
    }

    /**
     * Creates an {@link EntityFactory} instance of the units of the pool's slots, each a unit of this pool.
     *
     * @return the created {@link EntityFactory} instance
     */
    @NotNull EntityFactory<Unit> createFactory() {
        return index -> new Unit(this, index);
    }

    /**
     * @return the native slot policy of this pool, which keeps the free list of the pool it initializes
     */
    @NotNull SlotPolicy getSlotPolicy() {
        return this.slotPolicy;
    }

    /**
     * Binds this pool to the allocator of its slots, created with this pool's factory and slot policy. The free list starts over with the
     * native capacity ({@link #establishCapacity}).
     *
     * @param allocator the allocator, whose pool holds the unit pool columns ({@link #getColumns()}) and a scratch slot for the stand-in unit
     * @throws IllegalStateException    if the pool is already bound
     * @throws IllegalArgumentException if the allocator's capacity is not the slot capacity or its pool lacks the scratch slot or a unit pool column
     */
    void bind(@NotNull EntityAllocator<org.fogofwarlabs.sc4j.engine.entity.Unit> allocator) {
        if (this.slots != null) {
            throw Exceptions.newIllegalStateException("The unit pool is already bound to its slots.");
        }

        if (allocator.getPool().getCapacity() != this.slotCapacity) {
            throw Exceptions.newIllegalArgumentException("The unit slots hold {0} units, not {1}.", allocator.getPool().getCapacity(),
                                                         this.slotCapacity);
        }

        if (!allocator.getPool().hasScratchSlot()) {
            throw Exceptions.newIllegalArgumentException("The unit slots have no scratch slot for the stand-in unit.");
        }

        Slots bound = new Slots(allocator, this.slotPolicy.getFreeSlots());

        this.slots = bound;

        this.relinkFreeSlots(bound);
    }

    /**
     * Establishes the native capacity of a pool before any of its slots is used: the free list starts over as
     * {@code 1, capacity, capacity - 1, ..., 2} and the slots above the capacity stay outside it.
     *
     * @param capacity the native capacity, at most the slot capacity
     * @throws IllegalArgumentException if the capacity is negative or exceeds the slot capacity
     * @throws IllegalStateException    if a slot is allocated
     */
    void establishCapacity(int capacity) {
        if (capacity < 0 || capacity > this.slotCapacity) {
            throw Exceptions.newIllegalArgumentException("Unsupported native unit pool capacity: {0} of {1} slots", capacity, this.slotCapacity);
        }

        Slots bound = this.slots;

        if (bound != null && bound.pool.getAllocatedCount() != 0) {
            throw Exceptions.newIllegalStateException("The native unit capacity is established before any unit is allocated.");
        }

        this.capacity = capacity;

        if (bound != null) {
            this.relinkFreeSlots(bound);
        }
    }

    private void relinkFreeSlots(@NotNull Slots bound) {
        for (int poolIndex = 1; poolIndex <= this.slotCapacity; poolIndex++) {
            bound.freeSlots.setNext(poolIndex, SlotList.NONE);
            bound.freeSlots.setPrevious(poolIndex, SlotList.NONE);
        }

        this.slotPolicy.initialize(bound.freeSlots, this.capacity);
    }

    /**
     * @return the native pool capacity
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * Returns the engine owner of a native owner BYTE: the game's player of that slot index.
     *
     * @param ownerIndex the native owner BYTE
     * @return the player, or {@code null} if the game has no player of the index or the pool has no players yet
     */
    public @Nullable Player getPlayer(int ownerIndex) {
        return ownerIndex >= 0 && ownerIndex < this.players.length ? this.players[ownerIndex] : null;
    }

    /**
     * Sets the players of the game and the engine owner of every unit in the engine unit lifecycle from its native owner BYTE.
     *
     * @param players the players of the game by slot index, kept
     */
    public void setPlayers(@NotNull Player @NotNull [] players) {
        this.players = players;

        for (int poolIndex = 1; poolIndex <= this.capacity; poolIndex++) {
            Unit unit = this.getSlot(poolIndex);

            unit.setOwnerIndex(unit.getOwnerIndex());
        }
    }

    /**
     * Sets the engine unit lifecycle of the game, which announces the units committed after this call, and the unit types of the game's content,
     * which give a unit the engine type of its native type WORD ({@link UnitTypeIdUtils#findUnitType}): a {@code units.dat} entry or a
     * unit type added after them. The game sets both when it attaches, before any unit is allocated.
     *
     * @param lifecycle the unit lifecycle of the game
     * @param unitTypes the unit types of the game's content
     */
    public void setLifecycle(org.fogofwarlabs.sc4j.engine.lifecycle.@NotNull UnitLifecycle lifecycle, @NotNull TypeRegistry<UnitType> unitTypes) {
        this.lifecycle = lifecycle;
        this.unitTypes = unitTypes;
    }

    /**
     * Binds the sprite links of the units, the sprite and the psi field sprite ({@link UnitObjectLinks}), to the pool they resolve through. The unit
     * system binds the pool of a game to the game's sprite pool when the game attaches ({@link UnitSystem#attach}); a unit of a pool that is not
     * bound takes no sprite.
     *
     * @param sprites the sprite pool
     * @throws IllegalStateException if the sprite links are bound to another pool
     */
    void bindSprites(@NotNull EntityPool<Sprite> sprites) {
        this.spriteLinkTargets.bind(sprites);
    }

    /**
     * Binds the sprite effect link of the units, the nuclear target dot ({@link UnitObjectLinks}), to the pool it resolves through, as
     * {@link #bindSprites} binds the sprite links.
     *
     * @param spriteEffects the sprite effect pool
     * @throws IllegalStateException if the sprite effect links are bound to another pool
     */
    void bindSpriteEffects(@NotNull EntityPool<SpriteEffect> spriteEffects) {
        this.spriteEffectLinkTargets.bind(spriteEffects);
    }

    /**
     * Binds the order links of the units, the first and the last order of the queue ({@link UnitObjectLinks}), to the pool they resolve through, as
     * {@link #bindSprites} binds the sprite links.
     *
     * @param orders the order pool
     * @throws IllegalStateException if the order links are bound to another pool
     */
    void bindOrders(@NotNull EntityPool<OrderPool.Order> orders) {
        this.orderLinkTargets.bind(orders);
    }

    /**
     * Binds the computer records of the units ({@link ComputerUnitRecord#UNIT_COLUMN}) to the record pools they resolve through, as
     * {@link #bindSprites} binds the sprite links. A unit of a pool that is not bound takes no computer record.
     *
     * @param pools the record pools
     * @throws IllegalStateException if the computer records are bound to other record pools
     */
    void bindComputerRecords(@NotNull ComputerUnitRecordPools pools) {
        this.computerRecordLinkTargets.bind(pools);
    }

    /**
     * @return the number of slots not yet returned by finalized recycling
     */
    public int getAllocatedCount() {
        return this.requireSlots().pool.getAllocatedCount() + this.retiredCount;
    }

    /**
     * Finds the unit of a slot that a link names ({@link UnitLinks}).
     *
     * @param poolIndex the one-based slot index, or {@code 0} for none
     * @return the unit of the slot, or {@code null} for {@code 0}
     */
    @Nullable Unit findSlot(int poolIndex) {
        return poolIndex == 0 ? null : this.getSlot(poolIndex);
    }

    /**
     * @return the next one-based allocation index, or {@code 0} when the pool is exhausted
     */
    public int getFirstFreeIndex() {
        return this.requireSlots().freeSlots.getFirst();
    }

    /**
     * Takes the stand-in unit, the unit of the engine pool's scratch slot under index {@code 0} ({@link EntityPool#acquireScratch()}), for one
     * question about a new unit of a type that does not exist yet: the pool never allocates, lists or indexes it, it has no sprite, and every
     * column of it is at its default. Its position, the native unit field outside the columns, keeps what an earlier use wrote, also across a
     * restore. The question gives it the position and the type ({@link UnitInitializer#prepareStandIn}) and releases it when it ends
     * ({@link #releaseScratch}).
     *
     * @return the stand-in unit, the same instance for the pool's lifetime
     * @throws IllegalStateException if the pool is not bound to its slots or the stand-in unit is held
     */
    public @NotNull Unit acquireScratch() {
        // The pool's factory creates only units of this pool.
        return (Unit) this.requireSlots().pool.acquireScratch();
    }

    /**
     * Releases the stand-in unit ({@link #acquireScratch()}): the engine pool resets every column of it to its default.
     *
     * @param unit the stand-in unit
     * @throws IllegalArgumentException if the unit is not the stand-in unit of this pool
     * @throws IllegalStateException    if the pool is not bound to its slots or the stand-in unit is not held
     */
    public void releaseScratch(@NotNull Unit unit) {
        this.requireSlots().pool.releaseScratch(unit);
    }

    /**
     * Returns the unit of a slot, also of a free slot, which keeps its fields.
     *
     * @param poolIndex the one-based pool index
     * @return the unit of the slot
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public @NotNull Unit getUnit(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        return this.getSlot(poolIndex);
    }

    /**
     * @return the last free slot, or {@code 0} when the pool is exhausted
     */
    public int getLastFreeIndex() {
        return this.requireSlots().freeSlots.getLast();
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the next free slot, or {@code 0} at the end
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public int getNextFreeIndex(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        return this.requireSlots().freeSlots.getNext(poolIndex);
    }

    /**
     * @param poolIndex the one-based pool index of a free slot
     * @return the previous free slot, or {@code 0} at the head
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public int getPreviousFreeIndex(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        return this.requireSlots().freeSlots.getPrevious(poolIndex);
    }

    /**
     * @param owner the native owner index, any value
     * @return the first owner-list index, or {@code 0} when empty or for an owner outside {@code 0..11}
     */
    public int getFirstOwnerIndex(int owner) {
        return Integer.compareUnsigned(owner, PlayerTable.PLAYER_SLOTS) < 0 ? this.firstOwnerIndices[owner] : 0;
    }

    /**
     * Sets one owner-list head as an EUD write to its host pointer does: the list links are not changed.
     *
     * @param owner     the native owner index in {@code 0..11}
     * @param poolIndex the new head, or {@code 0} for a null pointer
     * @throws ArrayIndexOutOfBoundsException if the owner is outside the owner-head storage
     */
    public void setFirstOwnerIndexRaw(int owner, int poolIndex) {
        this.firstOwnerIndices[owner] = poolIndex;
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the previous owner-list index
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned previous-owner storage
     */
    public int getPreviousOwnerIndex(int poolIndex) {
        return this.previousOwnerIndices[poolIndex];
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the next owner-list index
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned next-owner storage
     */
    public int getNextOwnerIndex(int poolIndex) {
        return this.nextOwnerIndices[poolIndex];
    }

    /**
     * @param grounded {@code true} for the active list, which a grounded building joins at creation, {@code false} for the hidden list
     * @return the first index in the selected native creation list, or {@code 0}
     */
    public int getFirstCreatedIndex(boolean grounded) {
        return grounded ? this.firstGroundedIndex : this.firstHiddenIndex;
    }

    /**
     * @param grounded {@code true} for the active list, which a grounded building joins at creation, {@code false} for the hidden list
     * @return the tail of the selected creation list, or {@code 0}
     */
    public int getLastCreatedIndex(boolean grounded) {
        return grounded ? this.lastGroundedIndex : this.lastHiddenIndex;
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the next index in the native creation list
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned next-created storage
     */
    public int getNextCreatedIndex(int poolIndex) {
        return this.nextCreatedIndices[poolIndex];
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the previous index in the native creation list
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned previous-created storage
     */
    public int getPreviousCreatedIndex(int poolIndex) {
        return this.previousCreatedIndices[poolIndex];
    }

    /**
     * Sets a list head without relinking the list, as an EUD write of the unit-list heads does.
     *
     * @param head      the list head
     * @param poolIndex the new head, {@code 0} for none
     */
    public void setListHeadRaw(@NotNull ListHead head, int poolIndex) {
        switch (head) {
            case FIRST_HIDDEN -> this.firstHiddenIndex = poolIndex;
            case LAST_DEAD -> this.lastDeadIndex = poolIndex;
            case FIRST_ACTIVE -> this.firstGroundedIndex = poolIndex;
            case FIRST_REVEALER -> this.firstRevealerIndex = poolIndex;
            case FIRST_FREE -> this.requireSlots().freeSlots.setFirst(poolIndex);
            case LAST_FREE -> this.requireSlots().freeSlots.setLast(poolIndex);
        }
    }

    /**
     * Sets a unit's previous creation-list link without relinking its neighbors, as an EUD write of the native unit pointers does.
     *
     * @param poolIndex the one-based pool index
     * @param value     the new previous creation-list index, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned previous-created storage
     */
    public void setPreviousCreatedIndexRaw(int poolIndex, int value) {
        this.previousCreatedIndices[poolIndex] = value;
    }

    /**
     * Sets a unit's next creation-list link without relinking its neighbors.
     *
     * @param poolIndex the one-based pool index
     * @param value     the new next creation-list index, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned next-created storage
     * @see #setPreviousCreatedIndexRaw(int, int)
     */
    public void setNextCreatedIndexRaw(int poolIndex, int value) {
        this.nextCreatedIndices[poolIndex] = value;
    }

    /**
     * Sets a free slot's previous link without relinking its neighbors.
     *
     * @param poolIndex the one-based pool index of a free slot
     * @param value     the new previous free slot, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned previous-free storage
     * @see #setPreviousCreatedIndexRaw(int, int)
     */
    public void setPreviousFreeIndexRaw(int poolIndex, int value) {
        this.requireSlots().freeSlots.setPrevious(poolIndex, value);
    }

    /**
     * Sets a free slot's next link without relinking its neighbors.
     *
     * @param poolIndex the one-based pool index of a free slot
     * @param value     the new next free slot, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned next-free storage
     * @see #setPreviousCreatedIndexRaw(int, int)
     */
    public void setNextFreeIndexRaw(int poolIndex, int value) {
        this.requireSlots().freeSlots.setNext(poolIndex, value);
    }

    /**
     * Sets a unit's previous owner-list link without relinking its neighbors.
     *
     * @param poolIndex the one-based pool index
     * @param value     the new previous owner-list index, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned previous-owner storage
     * @see #setPreviousCreatedIndexRaw(int, int)
     */
    public void setPreviousOwnerIndexRaw(int poolIndex, int value) {
        this.previousOwnerIndices[poolIndex] = value;
    }

    /**
     * Sets a unit's next owner-list link without relinking its neighbors.
     *
     * @param poolIndex the one-based pool index
     * @param value     the new next owner-list index, {@code 0} for none
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned next-owner storage
     * @see #setPreviousCreatedIndexRaw(int, int)
     */
    public void setNextOwnerIndexRaw(int poolIndex, int value) {
        this.nextOwnerIndices[poolIndex] = value;
    }

    /**
     * @return the native unit type WORD of every slot ({@link Unit#getUnitId()})
     */
    @NotNull IntColumn getUnitTypes() {
        return this.requireSlots().unitTypes;
    }

    /**
     * @return the native owner BYTE of every slot ({@link Unit#getOwnerIndex()})
     */
    @NotNull IntColumn getOwners() {
        return this.requireSlots().owners;
    }

    /**
     * @return the status flags of every slot ({@link Unit#getStatus()})
     */
    @NotNull IntColumn getStatuses() {
        return this.requireSlots().statuses;
    }

    /**
     * @return the path collision flags BYTE of every slot ({@link Unit#getPathCollisionFlags()})
     */
    @NotNull IntColumn getPathCollisionFlags() {
        return this.requireSlots().pathCollisionFlags;
    }

    /**
     * @return the flingy motion columns of the slots ({@link Unit#getFlingyMotion()})
     */
    @NotNull FlingyMotion getFlingyMotion() {
        return this.requireSlots().flingyMotion;
    }

    /**
     * @return the hit points DWORD of every slot ({@link Unit#getHitPoints()})
     */
    @NotNull IntColumn getHitPoints() {
        return this.requireSlots().hitPoints;
    }

    /**
     * @return the shield points DWORD of every slot ({@link Unit#getShieldPoints()})
     */
    @NotNull IntColumn getShieldPoints() {
        return this.requireSlots().shieldPoints;
    }

    /**
     * @return the energy WORD of every slot ({@link Unit#getEnergy()})
     */
    @NotNull IntColumn getEnergies() {
        return this.requireSlots().energies;
    }

    /**
     * @return the damage overlay count BYTE of every slot ({@link Unit#getDamageOverlayCount()})
     */
    @NotNull IntColumn getDamageOverlayCounts() {
        return this.requireSlots().damageOverlayCounts;
    }

    /**
     * @return the removal timer WORD of every slot ({@link Unit#getRemainingLifetime()})
     */
    @NotNull IntColumn getRemainingLifetimes() {
        return this.requireSlots().remainingLifetimes;
    }

    /**
     * @return the last attacking player BYTE of every slot ({@link Unit#getLastAttackingPlayer()})
     */
    @NotNull IntColumn getLastAttackingPlayers() {
        return this.requireSlots().lastAttackingPlayers;
    }

    /**
     * @return the wireframe randomizer BYTE of every slot ({@link Unit#getWireframeRandomizer()})
     */
    @NotNull IntColumn getWireframeRandomizers() {
        return this.requireSlots().wireframeRandomizers;
    }

    /**
     * @return the previous hit points WORD of every slot ({@link Unit#getPreviousVisibleHitPoints()})
     */
    @NotNull IntColumn getPreviousVisibleHitPoints() {
        return this.requireSlots().previousVisibleHitPoints;
    }

    /**
     * @return the kill count of every slot ({@link Unit#getKillCount()})
     */
    @NotNull IntColumn getKillCounts() {
        return this.requireSlots().killCounts;
    }

    /**
     * @return the order signal BYTE of every slot ({@link Unit#getOrderSignal()})
     */
    @NotNull IntColumn getOrderSignals() {
        return this.requireSlots().orderSignals;
    }

    /**
     * @return the primary order BYTE of every slot ({@link Unit#getPrimaryOrder()})
     */
    @NotNull IntColumn getPrimaryOrders() {
        return this.requireSlots().primaryOrders;
    }

    /**
     * @return the primary order state BYTE of every slot ({@link Unit#getPrimaryOrderState()})
     */
    @NotNull IntColumn getPrimaryOrderStates() {
        return this.requireSlots().primaryOrderStates;
    }

    /**
     * @return the order target unit type WORD of every slot ({@link Unit#getOrderTargetUnitType()})
     */
    @NotNull IntColumn getOrderTargetUnitTypes() {
        return this.requireSlots().orderTargetUnitTypes;
    }

    /**
     * @return the horizontal order target position WORD of every slot ({@link Unit#getOrderTargetX()})
     */
    @NotNull IntColumn getOrderTargetXs() {
        return this.requireSlots().orderTargetXs;
    }

    /**
     * @return the vertical order target position WORD of every slot ({@link Unit#getOrderTargetY()})
     */
    @NotNull IntColumn getOrderTargetYs() {
        return this.requireSlots().orderTargetYs;
    }

    /**
     * @return the primary order countdown BYTE of every slot ({@link Unit#getPrimaryOrderCountdown()})
     */
    @NotNull IntColumn getPrimaryOrderCountdowns() {
        return this.requireSlots().primaryOrderCountdowns;
    }

    /**
     * @return the secondary order BYTE of every slot ({@link Unit#getSecondaryOrder()})
     */
    @NotNull IntColumn getSecondaryOrders() {
        return this.requireSlots().secondaryOrders;
    }

    /**
     * @return the secondary order state BYTE of every slot ({@link Unit#getSecondaryOrderState()})
     */
    @NotNull IntColumn getSecondaryOrderStates() {
        return this.requireSlots().secondaryOrderStates;
    }

    /**
     * @return the secondary-order position DWORD of every slot ({@link Unit#getSecondaryOrderPosition()})
     */
    @NotNull IntColumn getSecondaryOrderPositions() {
        return this.requireSlots().secondaryOrderPositions;
    }

    /**
     * @return the classic event bytes DWORD of every slot ({@link Unit#getClassicEventBytes()})
     */
    @NotNull IntColumn getClassicEventBytes() {
        return this.requireSlots().classicEventBytes;
    }

    /**
     * @return the horizontal rally position WORD of every slot ({@link Unit#getRallyPositionX()})
     */
    @NotNull IntColumn getRallyPositionXs() {
        return this.requireSlots().rallyPositionXs;
    }

    /**
     * @return the vertical rally position WORD of every slot ({@link Unit#getRallyPositionY()})
     */
    @NotNull IntColumn getRallyPositionYs() {
        return this.requireSlots().rallyPositionYs;
    }

    /**
     * @return the four timer bytes DWORD of every slot ({@link Unit#getCooldownTimers()})
     */
    @NotNull IntColumn getCooldownTimers() {
        return this.requireSlots().cooldownTimers;
    }

    /**
     * @return the computer spell target BYTE of every slot ({@link Unit#getSpellTargetFlags()})
     */
    @NotNull IntColumn getSpellTargetFlags() {
        return this.requireSlots().spellTargetFlags;
    }

    /**
     * @return the next attack-position bullet offset index of every slot ({@link Unit#getNextHitNearTargetIndex()})
     */
    @NotNull IntColumn getNextHitNearTargetIndices() {
        return this.requireSlots().nextHitNearTargetIndices;
    }

    /**
     * @return the air strength WORD of every slot ({@link Unit#getAirStrength()})
     */
    @NotNull IntColumn getAirStrengths() {
        return this.requireSlots().airStrengths;
    }

    /**
     * @return the ground strength WORD of every slot ({@link Unit#getGroundStrength()})
     */
    @NotNull IntColumn getGroundStrengths() {
        return this.requireSlots().groundStrengths;
    }

    /**
     * @return the visibility update countdown BYTE of every slot ({@link Unit#getVisibilityUpdateCountdown()})
     */
    @NotNull IntColumn getVisibilityUpdateCountdowns() {
        return this.requireSlots().visibilityUpdateCountdowns;
    }

    /**
     * @return the status timer cycle frame BYTE of every slot ({@link Unit#getStatusCycleElapsed()})
     */
    @NotNull IntColumn getStatusCycleElapsedFrames() {
        return this.requireSlots().statusCycleElapsedFrames;
    }

    /**
     * @return the cloaking counter BYTE of every slot ({@link Unit#getCloakCounter()})
     */
    @NotNull IntColumn getCloakCounters() {
        return this.requireSlots().cloakCounters;
    }

    /**
     * @return the Parasite player BYTE of every slot ({@link Unit#getParasiteFlags()})
     */
    @NotNull IntColumn getParasiteFlags() {
        return this.requireSlots().parasiteFlags;
    }

    /**
     * @return the blindness state BYTE of every slot ({@link Unit#getBlindnessState()})
     */
    @NotNull IntColumn getBlindnessStates() {
        return this.requireSlots().blindnessStates;
    }

    /**
     * @return the detecting player DWORD of every slot ({@link Unit#getDetectionFlags()})
     */
    @NotNull IntColumn getDetectionFlags() {
        return this.requireSlots().detectionFlags;
    }

    /**
     * @return the button set WORD of every slot ({@link Unit#getCurrentButtonSet()})
     */
    @NotNull IntColumn getCurrentButtonSets() {
        return this.requireSlots().currentButtonSets;
    }

    /**
     * @return the highlighted order count BYTE of every slot ({@link Unit#getHighlightedOrderCount()})
     */
    @NotNull IntColumn getHighlightedOrderCounts() {
        return this.requireSlots().highlightedOrderCounts;
    }

    /**
     * @return the user action flags BYTE of every slot ({@link Unit#getUserActionFlags()})
     */
    @NotNull IntColumn getUserActionFlags() {
        return this.requireSlots().userActionFlags;
    }

    /**
     * @return the Medic healing state BYTE of every slot ({@link Unit#getHealingState()})
     */
    @NotNull IntColumn getHealingStates() {
        return this.requireSlots().healingStates;
    }

    /**
     * @return whether each slot is in the cloaked unit list ({@link Unit#isCloakedLinked()})
     */
    @NotNull BooleanColumn getCloakedLinkedFlags() {
        return this.requireSlots().cloakedLinkedFlags;
    }

    /**
     * @return the build queue unit type WORDs, {@link Unit#BUILD_QUEUE_SLOTS} per slot, of every slot ({@link Unit#getBuildQueueUnitType(int)})
     */
    @NotNull IntColumn getBuildQueueTypes() {
        return this.requireSlots().buildQueueTypes;
    }

    /**
     * @return the build queue slot BYTE of every slot ({@link Unit#getBuildQueueIndex()})
     */
    @NotNull IntColumn getBuildQueueIndices() {
        return this.requireSlots().buildQueueIndices;
    }

    /**
     * @return the construction hit point increment WORD of every slot ({@link Unit#getConstructionHitPointIncrement()})
     */
    @NotNull IntColumn getConstructionHitPointIncrements() {
        return this.requireSlots().constructionHitPointIncrements;
    }

    /**
     * @return the construction shield increment WORD of every slot ({@link Unit#getConstructionShieldIncrement()})
     */
    @NotNull IntColumn getConstructionShieldIncrements() {
        return this.requireSlots().constructionShieldIncrements;
    }

    /**
     * @return the remaining build time WORD of every slot ({@link Unit#getRemainingBuildTime()})
     */
    @NotNull IntColumn getRemainingBuildTimes() {
        return this.requireSlots().remainingBuildTimes;
    }

    /**
     * @return the unit type before the last morph of every slot ({@link Unit#getPreviousUnitType()})
     */
    @NotNull IntColumn getPreviousUnitTypes() {
        return this.requireSlots().previousUnitTypes;
    }

    /**
     * @return the speed increase BYTE of every slot ({@link Unit#getSpeedIncreaseByte()})
     */
    @NotNull IntColumn getSpeedIncreaseBytes() {
        return this.requireSlots().speedIncreaseBytes;
    }

    /**
     * @return the speed decrease BYTE of every slot ({@link Unit#getSpeedDecreaseByte()})
     */
    @NotNull IntColumn getSpeedDecreaseBytes() {
        return this.requireSlots().speedDecreaseBytes;
    }

    /**
     * @return the flingy type WORD of every slot ({@link Unit#getFlingyType()})
     */
    @NotNull IntColumn getFlingyTypes() {
        return this.requireSlots().flingyTypes;
    }

    /**
     * @return the movement state BYTE of every slot ({@link Unit#getMovementState()})
     */
    @NotNull IntColumn getMovementStates() {
        return this.requireSlots().movementStates;
    }

    /**
     * @return the movement destination countdown BYTE of every slot ({@link Unit#getMovementDestinationCountdown()})
     */
    @NotNull IntColumn getMovementDestinationCountdowns() {
        return this.requireSlots().movementDestinationCountdowns;
    }

    /**
     * @return the path recalculation countdown BYTE of every slot ({@link Unit#getPathRecalculationCountdown()})
     */
    @NotNull IntColumn getPathRecalculationCountdowns() {
        return this.requireSlots().pathRecalculationCountdowns;
    }

    /**
     * @return the left terrain collision edge WORD of every slot ({@link Unit#getTerrainCollisionLeft()})
     */
    @NotNull IntColumn getTerrainCollisionLefts() {
        return this.requireSlots().terrainCollisionLefts;
    }

    /**
     * @return the top terrain collision edge WORD of every slot ({@link Unit#getTerrainCollisionTop()})
     */
    @NotNull IntColumn getTerrainCollisionTops() {
        return this.requireSlots().terrainCollisionTops;
    }

    /**
     * @return the right terrain collision edge WORD of every slot ({@link Unit#getTerrainCollisionRight()})
     */
    @NotNull IntColumn getTerrainCollisionRights() {
        return this.requireSlots().terrainCollisionRights;
    }

    /**
     * @return the bottom terrain collision edge WORD of every slot ({@link Unit#getTerrainCollisionBottom()})
     */
    @NotNull IntColumn getTerrainCollisionBottoms() {
        return this.requireSlots().terrainCollisionBottoms;
    }

    /**
     * @return the flyer repulsion flags BYTE of every slot ({@link Unit#getRepulsionFlags()})
     */
    @NotNull IntColumn getRepulsionFlags() {
        return this.requireSlots().repulsionFlags;
    }

    /**
     * @return the flyer repulsion direction BYTE of every slot ({@link Unit#getRepulsionDirection()})
     */
    @NotNull IntColumn getRepulsionDirections() {
        return this.requireSlots().repulsionDirections;
    }

    /**
     * @return the horizontal flyer repulsion cell BYTE of every slot ({@link Unit#getRepulsionCellX()})
     */
    @NotNull IntColumn getRepulsionCellXs() {
        return this.requireSlots().repulsionCellXs;
    }

    /**
     * @return the vertical flyer repulsion cell BYTE of every slot ({@link Unit#getRepulsionCellY()})
     */
    @NotNull IntColumn getRepulsionCellYs() {
        return this.requireSlots().repulsionCellYs;
    }

    /**
     * @return the left edge index in the horizontal unit finder list of every slot ({@link Unit#getMinimumHorizontalEdgeIndex()})
     */
    @NotNull IntColumn getMinimumHorizontalEdgeIndices() {
        return this.requireSlots().minimumHorizontalEdgeIndices;
    }

    /**
     * @return the right edge index in the horizontal unit finder list of every slot ({@link Unit#getMaximumHorizontalEdgeIndex()})
     */
    @NotNull IntColumn getMaximumHorizontalEdgeIndices() {
        return this.requireSlots().maximumHorizontalEdgeIndices;
    }

    /**
     * @return the top edge index in the vertical unit finder list of every slot ({@link Unit#getMinimumVerticalEdgeIndex()})
     */
    @NotNull IntColumn getMinimumVerticalEdgeIndices() {
        return this.requireSlots().minimumVerticalEdgeIndices;
    }

    /**
     * @return the bottom edge index in the vertical unit finder list of every slot ({@link Unit#getMaximumVerticalEdgeIndex()})
     */
    @NotNull IntColumn getMaximumVerticalEdgeIndices() {
        return this.requireSlots().maximumVerticalEdgeIndices;
    }

    /**
     * @return the path index of every slot, {@code -1} for no path ({@link Unit#getPathIndex()})
     */
    @NotNull IntColumn getPathIndices() {
        return this.requireSlots().pathIndices;
    }

    /**
     * @return the loaded unit handle extension bits WORD of every slot ({@link Unit#getLoadedUnitHandleExtensionBits()})
     */
    @NotNull IntColumn getLoadedUnitHandleExtensionBits() {
        return this.requireSlots().loadedUnitHandleExtensionBits;
    }

    /**
     * @return the carrying flags BYTE of every slot ({@link Unit#getCarryingFlags()})
     */
    @NotNull IntColumn getCarryingFlags() {
        return this.requireSlots().carryingFlags;
    }

    /**
     * @return the loaded unit base handle WORDs of every slot, {@link Unit#LOADED_UNIT_SLOTS} per slot ({@link Unit#getLoadedUnitHandle(int)})
     */
    @NotNull IntColumn getLoadedUnitHandles() {
        return this.requireSlots().loadedUnitHandles;
    }

    /**
     * @return the spare WORD of every slot ({@link Unit#getSpareWord()})
     */
    @NotNull IntColumn getSpareWords() {
        return this.requireSlots().spareWords;
    }

    /**
     * @return the unused classic BYTE of every slot ({@link Unit#getClassicUnusedByte()})
     */
    @NotNull IntColumn getClassicUnusedBytes() {
        return this.requireSlots().classicUnusedBytes;
    }

    /**
     * @return the skin WORD of every slot ({@link Unit#getSkin()})
     */
    @NotNull IntColumn getSkins() {
        return this.requireSlots().skins;
    }

    /**
     * @return the slot index of the previous psi provider of every slot, {@code 0} for none ({@link Unit#getPreviousPsiProvider()})
     */
    @NotNull IntColumn getPreviousPsiProviders() {
        return this.requireSlots().previousPsiProviders;
    }

    /**
     * @return the slot index of the next psi provider of every slot, {@code 0} for none ({@link Unit#getNextPsiProvider()})
     */
    @NotNull IntColumn getNextPsiProviders() {
        return this.requireSlots().nextPsiProviders;
    }

    /**
     * @return the slot index of the target resource of every slot, {@code 0} for none ({@link Unit#getTargetResourceUnit()})
     */
    @NotNull IntColumn getTargetResourceUnits() {
        return this.requireSlots().targetResourceUnits;
    }

    /**
     * @return the slot index of the gather target of every slot, {@code 0} for none ({@link Unit#getGatherTarget()})
     */
    @NotNull IntColumn getGatherTargets() {
        return this.requireSlots().gatherTargets;
    }

    /**
     * @return the slot index of the first gathering worker of every slot, {@code 0} for none ({@link Unit#getFirstGatheringWorker()})
     */
    @NotNull IntColumn getFirstGatheringWorkers() {
        return this.requireSlots().firstGatheringWorkers;
    }

    /**
     * @return the slot index of the last gathering worker of every slot, {@code 0} for none ({@link Unit#getLastGatheringWorker()})
     */
    @NotNull IntColumn getLastGatheringWorkers() {
        return this.requireSlots().lastGatheringWorkers;
    }

    /**
     * @return the slot index of the previous gathering worker of every slot, {@code 0} for none ({@link Unit#getPreviousGatheringWorker()})
     */
    @NotNull IntColumn getPreviousGatheringWorkers() {
        return this.requireSlots().previousGatheringWorkers;
    }

    /**
     * @return the slot index of the next gathering worker of every slot, {@code 0} for none ({@link Unit#getNextGatheringWorker()})
     */
    @NotNull IntColumn getNextGatheringWorkers() {
        return this.requireSlots().nextGatheringWorkers;
    }

    /**
     * @return the slot index of the rally target of every slot, {@code 0} for none ({@link Unit#getRallyTargetUnit()})
     */
    @NotNull IntColumn getRallyTargetUnits() {
        return this.requireSlots().rallyTargetUnits;
    }

    /**
     * @return the slot index of the irradiating unit of every slot, {@code 0} for none ({@link Unit#getIrradiatedBy()})
     */
    @NotNull IntColumn getIrradiatingUnits() {
        return this.requireSlots().irradiatingUnits;
    }

    /**
     * @return the slot index of the Nuclear Silo missile of every slot, {@code 0} for none ({@link Unit#getSiloNuke()})
     */
    @NotNull IntColumn getSiloNukes() {
        return this.requireSlots().siloNukes;
    }

    /**
     * @return the slot index of the Nydus exit of every slot, {@code 0} for none ({@link Unit#getNydusExit()})
     */
    @NotNull IntColumn getNydusExits() {
        return this.requireSlots().nydusExits;
    }

    /**
     * @return the slot index of the first hangar unit inside of every slot, {@code 0} for none ({@link Unit#getFirstHangarUnit(boolean)})
     */
    @NotNull IntColumn getFirstInsideHangarUnits() {
        return this.requireSlots().firstInsideHangarUnits;
    }

    /**
     * @return the slot index of the first hangar unit outside of every slot, {@code 0} for none ({@link Unit#getFirstHangarUnit(boolean)})
     */
    @NotNull IntColumn getFirstOutsideHangarUnits() {
        return this.requireSlots().firstOutsideHangarUnits;
    }

    /**
     * @return the slot index of the hangar parent of every slot, {@code 0} for none ({@link Unit#getHangarParent()})
     */
    @NotNull IntColumn getHangarParents() {
        return this.requireSlots().hangarParents;
    }

    /**
     * @return the slot index of the next hangar unit of every slot, {@code 0} for none ({@link Unit#getNextHangarUnit()})
     */
    @NotNull IntColumn getNextHangarUnits() {
        return this.requireSlots().nextHangarUnits;
    }

    /**
     * @return the slot index of the next cloaked unit of every slot, {@code 0} for none ({@link Unit#getNextCloakedUnit()})
     */
    @NotNull IntColumn getNextCloakedUnits() {
        return this.requireSlots().nextCloakedUnits;
    }

    /**
     * @return the slot index of the subunit of every slot, {@code 0} for none ({@link Unit#getSubunit()})
     */
    @NotNull IntColumn getSubunits() {
        return this.requireSlots().subunits;
    }

    /**
     * @return the slot index of the order target of every slot, {@code 0} for none ({@link Unit#getOrderTargetUnit()})
     */
    @NotNull IntColumn getOrderTargetUnits() {
        return this.requireSlots().orderTargetUnits;
    }

    /**
     * @return the slot index of the parent unit of every slot, {@code 0} for none ({@link Unit#getParentUnit()})
     */
    @NotNull IntColumn getParentUnits() {
        return this.requireSlots().parentUnits;
    }

    /**
     * @return the slot index of the movement target of every slot, {@code 0} for none ({@link Unit#getMovementTargetUnit()})
     */
    @NotNull IntColumn getMovementTargetUnits() {
        return this.requireSlots().movementTargetUnits;
    }

    /**
     * @return the slot index of the automatic target of every slot, {@code 0} for none ({@link Unit#getAutomaticTargetUnit()})
     */
    @NotNull IntColumn getAutomaticTargetUnits() {
        return this.requireSlots().automaticTargetUnits;
    }

    /**
     * @return the slot index of the unit being built of every slot, {@code 0} for none ({@link Unit#getCurrentBuildUnit()})
     */
    @NotNull IntColumn getCurrentBuildUnits() {
        return this.requireSlots().currentBuildUnits;
    }

    /**
     * @return the slot index of the carried powerup of every slot, {@code 0} for none ({@link Unit#getCarriedPowerup()})
     */
    @NotNull IntColumn getCarriedPowerups() {
        return this.requireSlots().carriedPowerups;
    }

    /**
     * @return the slot index of the powerup carrier of every slot, {@code 0} for none ({@link Unit#getPowerupCarrier()})
     */
    @NotNull IntColumn getPowerupCarriers() {
        return this.requireSlots().powerupCarriers;
    }

    /**
     * @return the slot index of the add-on of every slot, {@code 0} for none ({@link Unit#getAddon()})
     */
    @NotNull IntColumn getAddons() {
        return this.requireSlots().addons;
    }

    /**
     * @return the slot index of the previous hangar unit of every slot, {@code 0} for none ({@link Unit#getPreviousHangarUnit()})
     */
    @NotNull IntColumn getPreviousHangarUnits() {
        return this.requireSlots().previousHangarUnits;
    }

    /**
     * @return the slot index of the previous cloaked unit of every slot, {@code 0} for none ({@link Unit#getPreviousCloakedUnit()})
     */
    @NotNull IntColumn getPreviousCloakedUnits() {
        return this.requireSlots().previousCloakedUnits;
    }

    /**
     * @return the entity index of the psi field sprite of every slot, {@link UnitObjectLinks#NONE} for none ({@link Unit#getPsiFieldSprite()})
     */
    @NotNull IntColumn getPsiFieldSprites() {
        return this.requireSlots().psiFieldSprites;
    }

    /**
     * @return the entity index of the nuclear target dot of every slot, {@link UnitObjectLinks#NONE} for none ({@link Unit#getNukeDot()})
     */
    @NotNull IntColumn getNukeDots() {
        return this.requireSlots().nukeDots;
    }

    /**
     * @return the entity index of the sprite of every slot, {@link UnitObjectLinks#NONE} for none ({@link Unit#getSpriteOrNull()})
     */
    @NotNull IntColumn getSprites() {
        return this.requireSlots().sprites;
    }

    /**
     * @return the entity index of the first queued order of every slot, {@link UnitObjectLinks#NONE} for none ({@link Unit#getFirstOrder()})
     */
    @NotNull IntColumn getFirstOrders() {
        return this.requireSlots().firstOrders;
    }

    /**
     * @return the entity index of the last queued order of every slot, {@link UnitObjectLinks#NONE} for none ({@link Unit#getLastOrder()})
     */
    @NotNull IntColumn getLastOrders() {
        return this.requireSlots().lastOrders;
    }

    /**
     * @return the resolver of the sprite links, bound by {@link #bindSprites}
     */
    @NotNull LinkTargetPool<Sprite> getSpriteLinkTargets() {
        return this.spriteLinkTargets;
    }

    /**
     * @return the resolver of the nuclear target dot links, bound by {@link #bindSpriteEffects}
     */
    @NotNull LinkTargetPool<SpriteEffect> getSpriteEffectLinkTargets() {
        return this.spriteEffectLinkTargets;
    }

    /**
     * @return the resolver of the order links, bound by {@link #bindOrders}
     */
    @NotNull LinkTargetPool<OrderPool.Order> getOrderLinkTargets() {
        return this.orderLinkTargets;
    }

    /**
     * @return the resolver of the computer record links, bound by {@link #bindComputerRecords}
     */
    @NotNull ComputerRecordLinkTargets getComputerRecordLinkTargets() {
        return this.computerRecordLinkTargets;
    }

    /**
     * @return the computer record reference of every slot, {@code 0} for none ({@link Unit#getComputerRecord()})
     */
    @NotNull IntColumn getComputerRecords() {
        return this.requireSlots().computerRecords;
    }

    /**
     * @return the Larva spawn countdown BYTE of every slot ({@link Unit#getLarvaSpawnCountdown()})
     */
    @NotNull IntColumn getLarvaSpawnCountdowns() {
        return this.requireSlots().larvaSpawnCountdowns;
    }

    /**
     * @return the upper Larva side count WORD of every slot ({@link Unit#getSecondLarvaSideCount()})
     */
    @NotNull IntColumn getSecondLarvaSideCounts() {
        return this.requireSlots().secondLarvaSideCounts;
    }

    /**
     * @return the right Larva side count WORD of every slot ({@link Unit#getThirdLarvaSideCount()})
     */
    @NotNull IntColumn getThirdLarvaSideCounts() {
        return this.requireSlots().thirdLarvaSideCounts;
    }

    /**
     * @return the lower Larva side count WORD of every slot ({@link Unit#getFourthLarvaSideCount()})
     */
    @NotNull IntColumn getFourthLarvaSideCounts() {
        return this.requireSlots().fourthLarvaSideCounts;
    }

    /**
     * @return the creep timer BYTE of every slot ({@link Unit#getCreepTimer()})
     */
    @NotNull IntColumn getCreepTimers() {
        return this.requireSlots().creepTimers;
    }

    /**
     * @return the resource amount WORD of every slot ({@link Unit#getResources()})
     */
    @NotNull IntColumn getResourceAmounts() {
        return this.requireSlots().resourceAmounts;
    }

    /**
     * @return the resource area BYTE of every slot ({@link Unit#getResourceAreaIndex()})
     */
    @NotNull IntColumn getResourceAreaIndices() {
        return this.requireSlots().resourceAreaIndices;
    }

    /**
     * @return the computer claim BYTE of every slot ({@link Unit#getResourceClaimByte()})
     */
    @NotNull IntColumn getResourceClaimBytes() {
        return this.requireSlots().resourceClaimBytes;
    }

    /**
     * @return the being-gathered BYTE of every slot ({@link Unit#getResourceBeingGatheredByte()})
     */
    @NotNull IntColumn getResourceBeingGatheredBytes() {
        return this.requireSlots().resourceBeingGatheredBytes;
    }

    /**
     * @return the research type BYTE of every slot ({@link Unit#getResearchType()})
     */
    @NotNull IntColumn getResearchTypes() {
        return this.requireSlots().researchTypes;
    }

    /**
     * @return the upgrade type BYTE of every slot ({@link Unit#getUpgradeType()})
     */
    @NotNull IntColumn getUpgradeTypes() {
        return this.requireSlots().upgradeTypes;
    }

    /**
     * @return the research or upgrade time WORD of every slot ({@link Unit#getUpgradeResearchTime()})
     */
    @NotNull IntColumn getUpgradeResearchTimes() {
        return this.requireSlots().upgradeResearchTimes;
    }

    /**
     * @return the upgrade level BYTE of every slot ({@link Unit#getUpgradeLevel()})
     */
    @NotNull IntColumn getUpgradeLevels() {
        return this.requireSlots().upgradeLevels;
    }

    /**
     * @return the add-on build type of every slot ({@link Unit#getAddonBuildType()})
     */
    @NotNull IntColumn getAddonBuildTypes() {
        return this.requireSlots().addonBuildTypes;
    }

    /**
     * @return the landing BYTE of every slot ({@link Unit#getLandingByte()})
     */
    @NotNull IntColumn getLandingBytes() {
        return this.requireSlots().landingBytes;
    }

    /**
     * @return the horizontal target resource position of every slot ({@link Unit#getTargetResourceX()})
     */
    @NotNull IntColumn getTargetResourceXs() {
        return this.requireSlots().targetResourceXs;
    }

    /**
     * @return the vertical target resource position of every slot ({@link Unit#getTargetResourceY()})
     */
    @NotNull IntColumn getTargetResourceYs() {
        return this.requireSlots().targetResourceYs;
    }

    /**
     * @return the gathering BYTE of every slot ({@link Unit#getGatheringResourceByte()})
     */
    @NotNull IntColumn getGatheringResourceBytes() {
        return this.requireSlots().gatheringResourceBytes;
    }

    /**
     * @return the carried resource amount of every slot ({@link Unit#getCarriedResourceAmount()})
     */
    @NotNull IntColumn getCarriedResourceAmounts() {
        return this.requireSlots().carriedResourceAmounts;
    }

    /**
     * @return the repair timer WORD of every slot ({@link Unit#getRepairTimer()})
     */
    @NotNull IntColumn getRepairTimers() {
        return this.requireSlots().repairTimers;
    }

    /**
     * @return the Spider Mine count BYTE of every slot ({@link Unit#getSpiderMineCount()})
     */
    @NotNull IntColumn getSpiderMineCounts() {
        return this.requireSlots().spiderMineCounts;
    }

    /**
     * @return the inside hangar count BYTE of every slot ({@link Unit#getHangarCount(boolean)})
     */
    @NotNull IntColumn getInsideHangarCounts() {
        return this.requireSlots().insideHangarCounts;
    }

    /**
     * @return the outside hangar count BYTE of every slot ({@link Unit#getHangarCount(boolean)})
     */
    @NotNull IntColumn getOutsideHangarCounts() {
        return this.requireSlots().outsideHangarCounts;
    }

    /**
     * @return the outside BYTE of every slot ({@link Unit#getHangarOutsideByte()})
     */
    @NotNull IntColumn getHangarOutsideBytes() {
        return this.requireSlots().hangarOutsideBytes;
    }

    /**
     * @return the stored hangar BYTE of every slot ({@link Unit#getHangarSpareByte()})
     */
    @NotNull IntColumn getHangarSpareBytes() {
        return this.requireSlots().hangarSpareBytes;
    }

    /**
     * @return the Nuclear Silo ready DWORD of every slot ({@link Unit#getSiloReadyDword()})
     */
    @NotNull IntColumn getSiloReadyDwords() {
        return this.requireSlots().siloReadyDwords;
    }

    /**
     * @return the Defensive Matrix hit points WORD of every slot ({@link Unit#getDefensiveMatrixHealth()})
     */
    @NotNull IntColumn getDefensiveMatrixHealths() {
        return this.requireSlots().defensiveMatrixHealths;
    }

    /**
     * @return the Defensive Matrix timer BYTE of every slot ({@link Unit#getDefensiveMatrixTimer()})
     */
    @NotNull IntColumn getDefensiveMatrixTimers() {
        return this.requireSlots().defensiveMatrixTimers;
    }

    /**
     * @return the Lockdown timer BYTE of every slot ({@link Unit#getLockdownTimer()})
     */
    @NotNull IntColumn getLockdownTimers() {
        return this.requireSlots().lockdownTimers;
    }

    /**
     * @return the Irradiate timer BYTE of every slot ({@link Unit#getIrradiateTimer()})
     */
    @NotNull IntColumn getIrradiateTimers() {
        return this.requireSlots().irradiateTimers;
    }

    /**
     * @return the player credited with irradiation damage of every slot ({@link Unit#getIrradiateOwner()})
     */
    @NotNull IntColumn getIrradiateOwners() {
        return this.requireSlots().irradiateOwners;
    }

    /**
     * @return the Stasis Field timer BYTE of every slot ({@link Unit#getStasisTimer()})
     */
    @NotNull IntColumn getStasisTimers() {
        return this.requireSlots().stasisTimers;
    }

    /**
     * @return the Plague timer BYTE of every slot ({@link Unit#getPlagueTimer()})
     */
    @NotNull IntColumn getPlagueTimers() {
        return this.requireSlots().plagueTimers;
    }

    /**
     * @return the Psionic Storm timer BYTE of every slot ({@link Unit#getStormTimer()})
     */
    @NotNull IntColumn getStormTimers() {
        return this.requireSlots().stormTimers;
    }

    /**
     * @return the Maelstrom timer BYTE of every slot ({@link Unit#getMaelstromTimer()})
     */
    @NotNull IntColumn getMaelstromTimers() {
        return this.requireSlots().maelstromTimers;
    }

    /**
     * @return the Acid Spore count BYTE of every slot ({@link Unit#getAcidSporeCount()})
     */
    @NotNull IntColumn getAcidSporeCounts() {
        return this.requireSlots().acidSporeCounts;
    }

    /**
     * @return the timer BYTEs of the Acid Spore slots of every slot, {@link Unit#ACID_SPORE_SLOTS} per slot ({@link Unit#getAcidSporeTimer(int)})
     */
    @NotNull IntColumn getAcidSporeTimers() {
        return this.requireSlots().acidSporeTimers;
    }

    /**
     * @return the under-attack area mark of every slot ({@link Unit#getAlertMark()})
     */
    @NotNull IntColumn getAlertMarks() {
        return this.requireSlots().alertMarks;
    }

    /**
     * @return the local event bytes of every slot ({@link Unit#getLocalEventBytes()})
     */
    @NotNull IntColumn getLocalEventBytes() {
        return this.requireSlots().localEventBytes;
    }

    /**
     * @param poolIndex the one-based pool index
     * @return the WORD the unit storage constructor recorded
     * @throws ArrayIndexOutOfBoundsException if the pool index is outside the owned creation-tag storage
     */
    public int getCreationTag(int poolIndex) {
        return this.creationTags[poolIndex];
    }

    /**
     * Sets the constructor's WORD metadata after its free-list removal.
     *
     * @param poolIndex the allocated one-based pool index
     * @param tag       the supplied metadata; only the low WORD is stored
     * @throws IllegalStateException     if the slot is not allocated
     * @throws IndexOutOfBoundsException if the pool index does not identify a pool slot
     */
    public void setCreationTag(int poolIndex, int tag) {
        if (!this.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Creation metadata requires allocated storage.");
        }

        this.creationTags[poolIndex] = tag & CREATION_TAG_MASK;
    }

    /**
     * Returns the generation of a slot, which recycling keeps.
     *
     * @param poolIndex the one-based pool index
     * @return the unsigned generation BYTE
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public int getGeneration(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        return this.requireSlots().pool.getGeneration(poolIndex);
    }

    /**
     * Sets a slot's generation BYTE, as an EUD write of the classic generation BYTE does: the handles of the slot then resolve against the new value.
     *
     * @param poolIndex the one-based pool index
     * @param value     the BYTE in the low eight bits
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public void setGeneration(int poolIndex, int value) {
        this.checkPoolIndex(poolIndex);

        this.requireSlots().allocator.setGeneration(poolIndex, value & GENERATION_BYTE_MASK);
    }

    /**
     * Tests whether a slot is allocated: committed and not yet recycled, retired slots included.
     *
     * @param poolIndex the one-based pool index
     * @return {@code true} if the slot remains allocated, {@code false} otherwise
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public boolean isAllocated(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        EntityPool<org.fogofwarlabs.sc4j.engine.entity.Unit> pool = this.requireSlots().pool;

        return pool.isAllocated(poolIndex) || pool.isRetired(poolIndex);
    }

    /**
     * Encodes the handle of a pool slot without checking that the slot is live.
     * <p>
     * A freed slot keeps its generation until it is initialized again.
     *
     * @param poolIndex the one-based pool index
     * @return the encoded handle DWORD
     */
    public int getHandle(int poolIndex) {
        return UnitHandle.encode(poolIndex, this.getGeneration(poolIndex), this.capacity);
    }

    /**
     * @return the first map revealer (Scanner Sweep or Map Revealer), or {@code 0}
     */
    public int getFirstRevealerIndex() {
        return this.firstRevealerIndex;
    }

    /**
     * @return the first dying unit, which stays allocated through its death animation
     */
    public int getFirstDeadIndex() {
        return this.firstDeadIndex;
    }

    /**
     * @return the last dying unit
     */
    public int getLastDeadIndex() {
        return this.lastDeadIndex;
    }

    /**
     * Returns the unit-list heads and tails in saved record order.
     *
     * @return the one-based first active, hidden, dying and map-revealer units, then the last active, hidden, dying and map-revealer units
     */
    public int @NotNull [] getListHeads() {
        return new int[]{
                this.firstGroundedIndex, this.firstHiddenIndex, this.firstDeadIndex, this.firstRevealerIndex,
                this.lastGroundedIndex, this.lastHiddenIndex, this.lastDeadIndex, this.lastRevealerIndex
        };
    }


    /**
     * Resolves a handle: the unit must have a sprite, must not be destroyed and must have the handle's generation; the allocation is not tested.
     * <p>
     * The index field is not bounded by the capacity: an index of zero or past the capacity addresses storage outside this
     * pool, which holds no unit, so such a handle resolves to no unit.
     *
     * @param handle the complete encoded handle DWORD
     * @return the unit, or {@code null} for a null, dead or stale handle, or for an index outside this pool
     */
    public @Nullable Unit resolveHandle(int handle) {
        if (handle == 0) {
            return null;
        }

        int poolIndex = UnitHandle.getPoolIndex(handle, this.capacity);

        if (poolIndex == 0 || poolIndex > this.capacity) {
            return null;
        }

        Unit unit = this.getSlot(poolIndex);

        if (unit.getSpriteOrNull() == null ||
            unit.isDestroyed() ||
            this.getGeneration(poolIndex) != UnitHandle.getGeneration(handle, this.capacity)) {
            return null;
        }

        return unit;
    }

    /**
     * Advances the generation of the free head after a successful {@link UnitInitializer#initialize}. A later creation failure keeps the
     * generation and leaves the slot uncommitted.
     *
     * @param unit the unit of the free head
     * @throws IllegalStateException if the unit is not this pool's available head
     */
    public void advanceGeneration(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();
        Slots bound = this.requireSlots();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit ||
            poolIndex != bound.freeSlots.getFirst() || bound.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Generation advancement requires the available unit pool head.");
        }

        bound.allocator.advanceGeneration(unit);
    }

    /**
     * Removes the free head after storage initialization succeeds, relinking both neighbors and clearing the slot's links, then announces the
     * unit to the engine unit lifecycle when its type WORD has a content type (a {@code units.dat} entry or an added type), with that type and
     * the player of its owner BYTE (none for a BYTE without a player): complete with the completed status, otherwise under construction.
     * <p>
     * The generation is not advanced here; {@link #advanceGeneration} advances it before.
     *
     * @param unit the initialized unit of the free head
     * @throws IllegalStateException if the unit is not this pool's available head
     */
    public void commitInitializedUnit(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();
        Slots bound = this.requireSlots();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit ||
            poolIndex != bound.freeSlots.getFirst() || bound.pool.isAllocated(poolIndex) || this.getAllocatedCount() == this.capacity) {
            throw Exceptions.newIllegalStateException("The initialized unit is not the available native free head.");
        }

        bound.allocator.commit(unit);

        this.announceSpawn(unit);
    }

    /**
     * Completes a unit under construction in the engine unit lifecycle; its status gained the completed flag ({@link Unit#setStatus}).
     *
     * @param unit the unit, under construction in the engine lifecycle
     */
    void completeConstruction(@NotNull Unit unit) {
        this.requireLifecycle().complete(unit);
    }

    /**
     * Returns a complete unit to construction in the engine unit lifecycle; its status lost the completed flag ({@link Unit#setStatus}).
     *
     * @param unit the unit, complete in the engine lifecycle
     */
    void restartConstruction(@NotNull Unit unit) {
        this.requireLifecycle().restartConstruction(unit);
    }

    /**
     * Gives a unit in the engine unit lifecycle another owner there ({@link Unit#setOwnerIndex}).
     *
     * @param unit  the unit, in the game
     * @param owner the new owner, or {@code null} for an owner BYTE the game has no player for
     */
    void transferOwner(@NotNull Unit unit, @Nullable Player owner) {
        this.requireLifecycle().transfer(unit, owner);
    }

    /**
     * Gives a unit in the engine unit lifecycle the engine type of its new native type WORD there ({@link Unit#setUnitId}): the content type of
     * the WORD, or no type for a WORD without one.
     *
     * @param unit   the unit, in the game
     * @param unitId the new native type WORD
     */
    void changeType(@NotNull Unit unit, int unitId) {
        this.requireLifecycle().setType(unit, this.findUnitType(unitId));
    }

    /**
     * Prepends a unit to its owner list before the global creation accounting and resets its edge indices.
     * <p>
     * Unit storage creation calls it before the slot leaves the free list; the links hold pool indices.
     *
     * @param unit  the unit being initialized
     * @param owner the normalized owner supplied to the native constructor
     * @throws IllegalArgumentException if the unit or owner is outside this pool
     */
    public void prependToOwnerList(@NotNull Unit unit, int owner) {
        int poolIndex = unit.getIndex();

        if (owner < 0 || owner >= PlayerTable.PLAYER_SLOTS || poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit) {
            throw Exceptions.newIllegalArgumentException("The native owner registration is outside this pool.");
        }

        unit.setMinimumHorizontalEdgeIndex(-1);
        unit.setMaximumHorizontalEdgeIndex(-1);
        unit.setMinimumVerticalEdgeIndex(-1);
        unit.setMaximumVerticalEdgeIndex(-1);

        int previousFirst = this.firstOwnerIndices[owner];

        this.previousOwnerIndices[poolIndex] = 0;
        this.nextOwnerIndices[poolIndex]     = previousFirst;

        if (previousFirst != 0) {
            this.previousOwnerIndices[previousFirst] = poolIndex;
        }

        this.firstOwnerIndices[owner] = poolIndex;
    }

    /**
     * Moves a unit from its current owner's list to the front of another owner's list without changing its owner field.
     *
     * @param unit  the allocated unit, still recorded under its previous owner
     * @param owner the new owner from {@code 0} through {@code 11}
     * @throws IllegalArgumentException if the unit or owner is outside this pool
     * @throws IllegalStateException    if the unit is not linked in its owner's list
     */
    public void moveToOwnerList(@NotNull Unit unit, int owner) {
        int poolIndex = unit.getIndex();

        if (owner < 0 || owner >= PlayerTable.PLAYER_SLOTS || poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit) {
            throw Exceptions.newIllegalArgumentException("The native owner transfer is outside this pool.");
        }

        int previous = this.previousOwnerIndices[poolIndex];
        int next = this.nextOwnerIndices[poolIndex];

        if (previous == 0) {
            if (this.firstOwnerIndices[unit.getOwnerIndex()] != poolIndex) {
                throw Exceptions.newIllegalStateException("The unit is not linked in its owner's list.");
            }

            this.firstOwnerIndices[unit.getOwnerIndex()] = next;
        } else {
            this.nextOwnerIndices[previous] = next;
        }

        if (next != 0) {
            this.previousOwnerIndices[next] = previous;
        }

        int previousFirst = this.firstOwnerIndices[owner];

        this.previousOwnerIndices[poolIndex] = 0;
        this.nextOwnerIndices[poolIndex]     = previousFirst;

        if (previousFirst != 0) {
            this.previousOwnerIndices[previousFirst] = poolIndex;
        }

        this.firstOwnerIndices[owner] = poolIndex;
    }

    /**
     * Inserts a created primary unit into its creation list.
     * <p>
     * The head stays; every later unit goes right after it. Subunits do not join a creation list.
     *
     * @param unit the allocated primary unit
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    public void insertCreatedUnit(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit || !this.requireSlots().pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Creation-list insertion requires allocated storage.");
        }

        boolean grounded = UnitQueries.isGroundedBuilding(unit);
        int first = grounded ? this.firstGroundedIndex : this.firstHiddenIndex;

        if (first == 0) {
            this.nextCreatedIndices[poolIndex]     = 0;
            this.previousCreatedIndices[poolIndex] = 0;

            if (grounded) {
                this.firstGroundedIndex = poolIndex;
                this.lastGroundedIndex  = poolIndex;
            } else {
                this.firstHiddenIndex = poolIndex;
                this.lastHiddenIndex  = poolIndex;
            }
        } else {
            int following = this.nextCreatedIndices[first];

            this.nextCreatedIndices[poolIndex]     = following;
            this.previousCreatedIndices[poolIndex] = first;
            this.nextCreatedIndices[first]         = poolIndex;

            if (following != 0) {
                this.previousCreatedIndices[following] = poolIndex;
            } else if (grounded) {
                this.lastGroundedIndex = poolIndex;
            } else {
                this.lastHiddenIndex = poolIndex;
            }
        }
    }

    /**
     * Removes a revealed unit from the hidden list and inserts it into the active list.
     *
     * @param unit the allocated hidden-list member after its reveal effects
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    public void transferCreatedUnitToActive(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit || !this.requireSlots().pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Reveal requires allocated unit storage.");
        }

        int previous = this.previousCreatedIndices[poolIndex];
        int next = this.nextCreatedIndices[poolIndex];

        if (this.firstHiddenIndex == poolIndex) {
            this.firstHiddenIndex = next;
        }

        if (this.lastHiddenIndex == poolIndex) {
            this.lastHiddenIndex = previous;
        }

        if (previous != 0) {
            this.nextCreatedIndices[previous] = next;
        }

        if (next != 0) {
            this.previousCreatedIndices[next] = previous;
        }

        int first = this.firstGroundedIndex;

        if (first == 0) {
            this.firstGroundedIndex                = poolIndex;
            this.lastGroundedIndex                 = poolIndex;
            this.previousCreatedIndices[poolIndex] = 0;
            this.nextCreatedIndices[poolIndex]     = 0;
        } else {
            int following = this.nextCreatedIndices[first];

            this.previousCreatedIndices[poolIndex] = first;
            this.nextCreatedIndices[poolIndex]     = following;
            this.nextCreatedIndices[first]         = poolIndex;

            if (following != 0) {
                this.previousCreatedIndices[following] = poolIndex;
            } else {
                this.lastGroundedIndex = poolIndex;
            }
        }
    }

    /**
     * Moves a completed map revealer from the hidden list to the map-revealer list.
     *
     * @param unit the allocated hidden map revealer
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    void transferHiddenUnitToRevealers(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit || !this.requireSlots().pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Map revealer completion requires allocated unit storage.");
        }

        int previous = this.previousCreatedIndices[poolIndex];
        int next = this.nextCreatedIndices[poolIndex];

        if (this.firstHiddenIndex == poolIndex) {
            this.firstHiddenIndex = next;
        }

        if (this.lastHiddenIndex == poolIndex) {
            this.lastHiddenIndex = previous;
        }

        if (previous != 0) {
            this.nextCreatedIndices[previous] = next;
        }

        if (next != 0) {
            this.previousCreatedIndices[next] = previous;
        }

        int first = this.firstRevealerIndex;

        if (first == 0) {
            this.firstRevealerIndex                = poolIndex;
            this.lastRevealerIndex                 = poolIndex;
            this.previousCreatedIndices[poolIndex] = 0;
            this.nextCreatedIndices[poolIndex]     = 0;
        } else {
            int following = this.nextCreatedIndices[first];

            this.previousCreatedIndices[poolIndex] = first;
            this.nextCreatedIndices[poolIndex]     = following;
            this.nextCreatedIndices[first]         = poolIndex;

            if (following != 0) {
                this.previousCreatedIndices[following] = poolIndex;
            } else {
                this.lastRevealerIndex = poolIndex;
            }
        }

        this.revealers[poolIndex] = true;
    }

    /**
     * Moves a visible unit to the hidden list; the unit stays allocated and in its owner list.
     *
     * @param unit the allocated visible unit
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    void transferCreatedUnitToHidden(@NotNull Unit unit) {
        int poolIndex = unit.getIndex();

        if (poolIndex < 1 || poolIndex > this.capacity || this.getSlot(poolIndex) != unit || !this.requireSlots().pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Unit hiding requires allocated unit storage.");
        }

        int previous = this.previousCreatedIndices[poolIndex];
        int next = this.nextCreatedIndices[poolIndex];

        if (this.firstGroundedIndex == poolIndex) {
            this.firstGroundedIndex = next;
        }

        if (this.lastGroundedIndex == poolIndex) {
            this.lastGroundedIndex = previous;
        }

        if (previous != 0) {
            this.nextCreatedIndices[previous] = next;
        }

        if (next != 0) {
            this.previousCreatedIndices[next] = previous;
        }

        int first = this.firstHiddenIndex;

        if (first == 0) {
            this.firstHiddenIndex                  = poolIndex;
            this.lastHiddenIndex                   = poolIndex;
            this.previousCreatedIndices[poolIndex] = 0;
            this.nextCreatedIndices[poolIndex]     = 0;
        } else {
            int following = this.nextCreatedIndices[first];

            this.previousCreatedIndices[poolIndex] = first;
            this.nextCreatedIndices[poolIndex]     = following;
            this.nextCreatedIndices[first]         = poolIndex;

            if (following != 0) {
                this.previousCreatedIndices[following] = poolIndex;
            } else {
                this.lastHiddenIndex = poolIndex;
            }
        }
    }

    /**
     * Moves a dying unit from its creation list (map revealer, hidden or active) and its owner list to the dead list.
     *
     * @param unit   the allocated dying unit
     * @param hidden whether the unit is on the hidden list rather than the active list
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    void transferUnitToDead(@NotNull Unit unit, boolean hidden) {
        int index = unit.getIndex();

        if (!this.isAllocated(index) || this.getSlot(index) != unit) {
            throw Exceptions.newIllegalStateException("Unit death requires allocated storage.");
        }

        int previous = this.previousCreatedIndices[index];
        int next = this.nextCreatedIndices[index];

        if (this.revealers[index]) {
            this.revealers[index] = false;

            if (this.firstRevealerIndex == index) {
                this.firstRevealerIndex = next;
            }

            if (this.lastRevealerIndex == index) {
                this.lastRevealerIndex = previous;
            }
        } else if (hidden) {
            if (this.firstHiddenIndex == index) {
                this.firstHiddenIndex = next;
            }

            if (this.lastHiddenIndex == index) {
                this.lastHiddenIndex = previous;
            }
        } else {
            if (this.firstGroundedIndex == index) {
                this.firstGroundedIndex = next;
            }

            if (this.lastGroundedIndex == index) {
                this.lastGroundedIndex = previous;
            }
        }

        if (previous != 0) {
            this.nextCreatedIndices[previous] = next;
        }

        if (next != 0) {
            this.previousCreatedIndices[next] = previous;
        }

        previous = this.previousOwnerIndices[index];
        next     = this.nextOwnerIndices[index];

        if (previous == 0) {
            this.firstOwnerIndices[unit.getOwnerIndex()] = next;
        } else {
            this.nextOwnerIndices[previous] = next;
        }

        if (next != 0) {
            this.previousOwnerIndices[next] = previous;
        }

        this.previousOwnerIndices[index] = 0;
        this.nextOwnerIndices[index]     = 0;

        int first = this.firstDeadIndex;

        if (first == 0) {
            this.firstDeadIndex                = index;
            this.lastDeadIndex                 = index;
            this.previousCreatedIndices[index] = 0;
            this.nextCreatedIndices[index]     = 0;
        } else {
            int following = this.nextCreatedIndices[first];

            this.previousCreatedIndices[index] = first;
            this.nextCreatedIndices[index]     = following;
            this.nextCreatedIndices[first]     = index;

            if (following != 0) {
                this.previousCreatedIndices[following] = index;
            } else {
                this.lastDeadIndex = index;
            }
        }

        this.retire(unit);
    }

    /**
     * Moves a turret, which never joins the created lists, from its owner list to the dead list.
     *
     * @param unit the allocated turret
     * @throws IllegalStateException if the unit does not identify allocated storage here
     */
    public void transferDetachedUnitToDead(@NotNull Unit unit) {
        int index = unit.getIndex();

        if (!this.isAllocated(index) || this.getSlot(index) != unit) {
            throw Exceptions.newIllegalStateException("Turret death requires allocated storage.");
        }

        this.previousCreatedIndices[index] = 0;
        this.nextCreatedIndices[index]     = 0;

        this.transferUnitToDead(unit, false);
    }

    /**
     * Removes a unit whose death animation ended from the dead list and clears its list links.
     *
     * @param unit the dead-list member
     */
    void unlinkDeadUnit(@NotNull Unit unit) {
        int index = unit.getIndex();
        int previous = this.previousCreatedIndices[index];
        int next = this.nextCreatedIndices[index];

        if (this.firstDeadIndex == index) {
            this.firstDeadIndex = next;
        }

        if (this.lastDeadIndex == index) {
            this.lastDeadIndex = previous;
        }

        if (previous != 0) {
            this.nextCreatedIndices[previous] = next;
        }

        if (next != 0) {
            this.previousCreatedIndices[next] = previous;
        }

        this.previousCreatedIndices[index] = 0;
        this.nextCreatedIndices[index]     = 0;
    }

    /**
     * Clears every slot before loading saved units. The units in the engine unit lifecycle leave it first (removed, the dying ones released);
     * allocation, lists, generations, the unit pool columns and unsaved creation metadata are reset, and the engine pool releases the stand-in unit
     * with its columns at their defaults ({@link #releaseScratch}).
     */
    public void clear() {
        org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle units = this.lifecycle;

        for (int poolIndex = 1; units != null && poolIndex <= this.capacity; poolIndex++) {
            Unit unit = this.getSlot(poolIndex);

            if (unit.isInGame()) {
                units.remove(unit, RemovalCause.CANCELLED, 0);
            } else if (unit.getLifecycleState() == UnitLifecycleState.DYING) {
                units.release(unit);
            }
        }

        for (int poolIndex = 1; poolIndex <= this.capacity; poolIndex++) {
            this.getSlot(poolIndex).clearStorage();
        }

        ColumnTable columns = this.requireSlots().pool.getColumns();

        for (int columnIndex = 0; columnIndex < columns.getCount(); columnIndex++) {
            Column column = columns.get(columns.getKey(columnIndex));

            for (int poolIndex = 1; poolIndex <= this.capacity; poolIndex++) {
                column.reset(poolIndex);
            }
        }

        this.lastRevealerIndex  = 0;
        this.firstRevealerIndex = 0;

        Arrays.fill(this.revealers, false);

        this.lastDeadIndex      = 0;
        this.firstDeadIndex     = 0;
        this.lastHiddenIndex    = 0;
        this.firstHiddenIndex   = 0;
        this.lastGroundedIndex  = 0;
        this.firstGroundedIndex = 0;

        Arrays.fill(this.previousCreatedIndices, 0);
        Arrays.fill(this.nextCreatedIndices, 0);

        Arrays.fill(this.nextOwnerIndices, 0);
        Arrays.fill(this.previousOwnerIndices, 0);
        Arrays.fill(this.firstOwnerIndices, 0);

        Arrays.fill(this.creationTags, 0);

        this.retiredCount = 0;

        this.requireSlots().allocator.clear();
    }

    /**
     * Writes the state of the pool that is not the engine unit pool to a state snapshot: the native capacity, the retired slots, the creation
     * tags, the owner lists, the creation lists with their grounded, hidden and dead heads and tails, and the map-revealer list. The slots, their
     * columns, allocation flags, generations and the free list are the engine unit pool, which the engine game writes.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.capacity);
        writer.writeInt(this.retiredCount);
        writer.writeInts(this.creationTags);

        writer.writeInts(this.firstOwnerIndices);
        writer.writeInts(this.previousOwnerIndices);
        writer.writeInts(this.nextOwnerIndices);

        writer.writeInts(this.nextCreatedIndices);
        writer.writeInts(this.previousCreatedIndices);
        writer.writeInt(this.firstGroundedIndex);
        writer.writeInt(this.lastGroundedIndex);
        writer.writeInt(this.firstHiddenIndex);
        writer.writeInt(this.lastHiddenIndex);
        writer.writeInt(this.firstDeadIndex);
        writer.writeInt(this.lastDeadIndex);

        writer.writeBooleans(this.revealers);
        writer.writeInt(this.firstRevealerIndex);
        writer.writeInt(this.lastRevealerIndex);
    }

    /**
     * Reads the state of the pool that is not the engine unit pool back from a state snapshot ({@link #writeSnapshot}), replacing the current
     * values, then checks that the computer record reference of every slot ({@link ComputerUnitRecord#UNIT_COLUMN}), which the engine unit pool
     * holds, names a record of the bound record pools.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds another capacity or retired count, a link outside the pool or an unknown computer record
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int snapshotCapacity = reader.readInt();

        if (snapshotCapacity != this.capacity) {
            throw Exceptions.newIOException("The state snapshot holds a unit pool of {0} units where the game holds {1}.",
                                            snapshotCapacity, this.capacity);
        }

        int snapshotRetiredCount = reader.readInt();

        if (snapshotRetiredCount < 0 || snapshotRetiredCount > this.capacity) {
            throw Exceptions.newIOException("The state snapshot holds {0} retired units of a pool of {1} units.",
                                            snapshotRetiredCount, this.capacity);
        }

        this.retiredCount = snapshotRetiredCount;

        reader.readInts(this.creationTags);

        this.readSnapshotSlots(reader, this.firstOwnerIndices);
        this.readSnapshotSlots(reader, this.previousOwnerIndices);
        this.readSnapshotSlots(reader, this.nextOwnerIndices);

        this.readSnapshotSlots(reader, this.nextCreatedIndices);
        this.readSnapshotSlots(reader, this.previousCreatedIndices);
        this.firstGroundedIndex = this.readSnapshotSlot(reader);
        this.lastGroundedIndex  = this.readSnapshotSlot(reader);
        this.firstHiddenIndex   = this.readSnapshotSlot(reader);
        this.lastHiddenIndex    = this.readSnapshotSlot(reader);
        this.firstDeadIndex     = this.readSnapshotSlot(reader);
        this.lastDeadIndex      = this.readSnapshotSlot(reader);

        reader.readBooleans(this.revealers);
        this.firstRevealerIndex = this.readSnapshotSlot(reader);
        this.lastRevealerIndex  = this.readSnapshotSlot(reader);

        this.checkSnapshotComputerRecords();
    }

    private void readSnapshotSlots(@NotNull StateSnapshotReader reader, int @NotNull [] slots) throws IOException {
        reader.readInts(slots);

        for (int poolIndex : slots) {
            this.checkSnapshotSlot(poolIndex);
        }
    }

    private int readSnapshotSlot(@NotNull StateSnapshotReader reader) throws IOException {
        int poolIndex = reader.readInt();

        this.checkSnapshotSlot(poolIndex);

        return poolIndex;
    }

    private void checkSnapshotSlot(int poolIndex) throws IOException {
        if (poolIndex < 0 || poolIndex > this.capacity) {
            throw Exceptions.newIOException("The state snapshot links unit slot {0} of a pool of {1} units.", poolIndex, this.capacity);
        }
    }

    private void checkSnapshotComputerRecords() throws IOException {
        IntColumn computerRecords = this.requireSlots().computerRecords;

        for (int poolIndex = 1; poolIndex < computerRecords.getLength(); poolIndex++) {
            int reference = computerRecords.get(poolIndex);

            if (!this.computerRecordLinkTargets.canResolve(reference)) {
                throw Exceptions.newIOException("The computer record reference 0x{0} of unit slot {1} in the state snapshot names no record.",
                                                Integer.toHexString(reference), poolIndex);
            }
        }
    }

    /**
     * Marks a slot that a saved game's unit was read into as allocated, with the pool fields of its record.
     *
     * @param poolIndex          the one-based pool index
     * @param generation         the generation BYTE
     * @param previousIndex      the previous unit of its list, or {@code 0}
     * @param nextIndex          the next unit of its list, or {@code 0}
     * @param previousOwnerIndex the previous unit of its owner's list, or {@code 0}
     * @param nextOwnerIndex     the next unit of its owner's list, or {@code 0}
     * @throws IllegalStateException if the slot is already loaded
     */
    public void markLoaded(int poolIndex, int generation, int previousIndex, int nextIndex, int previousOwnerIndex, int nextOwnerIndex) {
        if (this.requireSlots().pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("The saved unit slot {0} is loaded twice.", poolIndex);
        }

        this.requireSlots().allocator.restoreAllocated(poolIndex);
        this.requireSlots().allocator.setGeneration(poolIndex, generation & GENERATION_BYTE_MASK);

        this.previousCreatedIndices[poolIndex] = previousIndex;
        this.nextCreatedIndices[poolIndex]     = nextIndex;
        this.previousOwnerIndices[poolIndex]   = previousOwnerIndex;
        this.nextOwnerIndices[poolIndex]       = nextOwnerIndex;
    }

    /**
     * Restores the saved unit-list heads and tails and marks the map-revealer list, stopping at a repeated member.
     *
     * @param heads the one-based first active, hidden, dying and map-revealer units, then the last active, hidden, dying and map-revealer units
     */
    public void restoreListHeads(int @NotNull [] heads) {
        this.firstGroundedIndex = heads[SAVED_FIRST_ACTIVE];
        this.firstHiddenIndex   = heads[SAVED_FIRST_HIDDEN];
        this.firstDeadIndex     = heads[SAVED_FIRST_DEAD];
        this.firstRevealerIndex = heads[SAVED_FIRST_REVEALER];
        this.lastGroundedIndex  = heads[SAVED_LAST_ACTIVE];
        this.lastHiddenIndex    = heads[SAVED_LAST_HIDDEN];
        this.lastDeadIndex      = heads[SAVED_LAST_DEAD];
        this.lastRevealerIndex  = heads[SAVED_LAST_REVEALER];

        for (int poolIndex = this.firstRevealerIndex; poolIndex != 0 && !this.revealers[poolIndex]; poolIndex = this.nextCreatedIndices[poolIndex]) {
            this.revealers[poolIndex] = true;
        }
    }

    /**
     * Links unloaded slots into the free list in ascending slot order. The first becomes head and tail and every later
     * slot is inserted right after the head, giving {@code first, last, ..., second}.
     */
    public void rebuildFreeList() {
        for (int poolIndex = 1; poolIndex <= this.capacity; poolIndex++) {
            if (this.requireSlots().pool.isAllocated(poolIndex)) {
                continue;
            }

            this.slotPolicy.release(this.requireSlots().freeSlots, poolIndex);
        }
    }

    /**
     * Announces the loaded units of a saved game to the engine unit lifecycle, in ascending slot order: every loaded unit outside the dead list
     * as {@link #commitInitializedUnit} announces a unit; the dying units stay allocated until they are recycled.
     */
    public void announceLoadedUnits() {
        if (this.lifecycle == null) {
            return;
        }

        boolean[] dead = new boolean[this.capacity + 1];

        for (int poolIndex = this.firstDeadIndex; poolIndex != 0 && !dead[poolIndex]; poolIndex = this.nextCreatedIndices[poolIndex]) {
            dead[poolIndex] = true;
        }

        for (int poolIndex = 1; poolIndex <= this.capacity; poolIndex++) {
            if (this.requireSlots().pool.isAllocated(poolIndex) && !dead[poolIndex]) {
                this.announceSpawn(this.getSlot(poolIndex));
            }
        }
    }

    /**
     * Returns an allocated slot to the free list after its death cleanup and unlinking.
     * <p>
     * The slot goes right after the first free slot, becoming the tail when the head was the tail; into an empty list it becomes head and tail
     * with its links unchanged. The generation is not changed.
     * <p>
     * In the engine unit lifecycle a dying unit is released; a unit still in the game (recycled without dying) is removed without dying time.
     *
     * @param poolIndex the one-based index of the slot
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     * @throws IllegalStateException     if the slot is already free
     */
    public void recycleFinalized(int poolIndex) {
        this.checkPoolIndex(poolIndex);

        Slots bound = this.requireSlots();
        Unit unit = this.getSlot(poolIndex);

        if (bound.pool.isRetired(poolIndex)) {
            this.requireLifecycle().release(unit);
            this.retiredCount--;

            return;
        }

        if (!bound.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("Pool slot is already free: {0}", poolIndex);
        }

        if (unit.isInGame()) {
            this.requireLifecycle().remove(unit, RemovalCause.CANCELLED, 0);
        } else {
            bound.allocator.free(unit);
        }
    }

    /**
     * Announces a committed unit to the engine unit lifecycle when the pool has one and the unit's type WORD has a content type (a
     * {@code units.dat} entry or an added unit type): with that type and the player of its owner BYTE, or without owner for a BYTE the game has
     * no player for, then completes it with the completed status or begins its construction.
     *
     * @param unit the committed unit
     */
    private void announceSpawn(@NotNull Unit unit) {
        org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle units = this.lifecycle;
        UnitType type = this.findUnitType(unit.getUnitId());

        if (units == null || type == null) {
            return;
        }

        units.announceSpawn(unit, this.getPlayer(unit.getOwnerIndex()), type);

        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) != 0) {
            units.complete(unit);
        } else {
            units.beginConstruction(unit);
        }
    }

    /**
     * Removes a unit that joined the dead list from the engine unit lifecycle until its release and retires its slot; a unit the lifecycle does
     * not hold stays allocated.
     *
     * @param unit the unit on the dead list
     */
    private void retire(@NotNull Unit unit) {
        if (!unit.isInGame()) {
            return;
        }

        this.requireLifecycle().removeUntilReleased(unit, RemovalCause.DEATH);
        this.retiredCount++;
    }

    /**
     * Finds the content type of a native type WORD ({@link UnitTypeIdUtils#findUnitType}).
     *
     * @param unitId the native type WORD
     * @return the content type, or {@code null} for a WORD without one or a pool without content unit types
     */
    private @Nullable UnitType findUnitType(int unitId) {
        TypeRegistry<UnitType> types = this.unitTypes;

        return types != null ? UnitTypeIdUtils.findUnitType(types, unitId) : null;
    }

    private org.fogofwarlabs.sc4j.engine.lifecycle.@NotNull UnitLifecycle requireLifecycle() {
        org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle units = this.lifecycle;

        if (units == null) {
            throw Exceptions.newIllegalStateException("The unit pool has no engine unit lifecycle.");
        }

        return units;
    }

    private void checkPoolIndex(int poolIndex) {
        if (poolIndex < 1 || poolIndex > this.capacity) {
            throw Exceptions.newIndexOutOfBoundsException("Pool index: {0}", poolIndex);
        }
    }

    private @NotNull Slots requireSlots() {
        Slots bound = this.slots;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The unit pool is not bound to its slots yet.");
        }

        return bound;
    }

    private @NotNull Unit getSlot(int poolIndex) {
        // The pool's factory creates only units of this pool.
        return (Unit) this.requireSlots().pool.get(poolIndex);
    }
}
