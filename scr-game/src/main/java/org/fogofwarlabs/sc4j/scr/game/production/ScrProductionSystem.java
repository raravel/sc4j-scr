package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitLifecycle;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitTypeTraitsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R production as the engine {@link ProductionSystem}: the five unit type slots of a producer's build queue, read from its current
 * queue index ({@link Unit#getBuildQueueIndex()}, wrapping at {@link Unit#BUILD_QUEUE_SLOTS}), where {@link ScrUnits#NATIVE_NONE} marks an empty
 * slot; the queue push of the computer players and abilities ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost, and the
 * entry cancellation ({@link UnitLifecycle#cancelBuildQueueEntry}). The system holds no state and contributes nothing to the state hash.
 * <p>
 * The checks are the native tests without their side effects: the production requirements ({@link ScrRequirementSystem#checkBuild}), whether the
 * type is a queue type, the free queue slot, the minerals and gas of the owner and, for an entry that would start at once, the supply
 * ({@link SupplyCheck}). The front entry has started once its unit exists ({@link Unit#getCurrentBuildUnit()}). Every unit has the native queue of
 * {@link Unit#BUILD_QUEUE_SLOTS} entries. The queues advance in the unit phase of the SC:R frame sequence, so this system is not a tick phase of
 * the game.
 * <p>
 * The native Train, Unit Morph, Building Morph and Cancel Train commands reach this system through the player actions with their request, which
 * the request forms tell apart by the command's type byte ({@link ScrCommandType#findId}): a request of one of them gets the form of the command
 * for the unit ({@link #enqueueUnit(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)},
 * {@link #cancel(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, int)}), with the instruction limit of the current frame; its preview
 * runs the tests of the form without their side effects, so it gets the verdict of the execution. Cancel Build and Cancel Morph are cancellations
 * of the construction system ({@link ConstructionSystem#cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}). A request
 * without native command gets the forms of the engine.
 */
public final class ScrProductionSystem implements ProductionSystem {
    /**
     * The slot of the Cancel Train command that names the last occupied entry of the queue.
     */
    private static final int LAST_OCCUPIED_SLOT = 254;
    /**
     * The mask of the unsigned WORD slot of the Cancel Train command.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Checks whether Cancel Train leaves the queue of a base type alone: the Zerg types whose queue holds their morph.
     */
    private static boolean isMorphQueue(int baseType) {
        return switch (baseType) {
            case ScrUnitIds.ZERG_LARVA, ScrUnitIds.ZERG_MUTALISK, ScrUnitIds.ZERG_HYDRALISK, ScrUnitIds.ZERG_HATCHERY, ScrUnitIds.ZERG_LAIR,
                 ScrUnitIds.ZERG_SPIRE, ScrUnitIds.ZERG_CREEP_COLONY -> true;
            default -> false;
        };
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrProductionSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrProductionSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity, {@code 0} for a unit that trains nothing
     */
    @Override
    public int getQueueCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return Unit.BUILD_QUEUE_SLOTS;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueLength(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        int first = unit.getBuildQueueIndex();
        int length = 0;

        if (first >= Unit.BUILD_QUEUE_SLOTS) {
            return 0;
        }

        while (length < Unit.BUILD_QUEUE_SLOTS && unit.getBuildQueueUnitType((first + length) % Unit.BUILD_QUEUE_SLOTS) != ScrUnits.NATIVE_NONE) {
            length++;
        }

        return length;
    }

    /**
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     * @throws IllegalArgumentException  if the producer is not an SC:R unit
     * @throws IllegalStateException     if the system is not attached
     */
    @Override
    public @NotNull UnitType getQueuedType(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No build queue entry {0}; the queue holds {1}.", slot, length);
        }

        Unit unit = Unit.of(producer);
        int unitType = unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS);
        int index = unitType >= ScrAddedUnitTypes.FIRST_ID ? ScrAddedUnitTypes.toContentIndex(unitType) : unitType;

        return this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND).get(index);
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public boolean isQueueStarted(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.getQueueLength(producer) > 0 && Unit.of(producer).getCurrentBuildUnit() != null;
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit built = this.isQueueStarted(producer) ? Unit.of(producer).getCurrentBuildUnit() : null;

        return built != null ? built.getRemainingBuildTime() : 0;
    }

    /**
     * Returns the total ticks of the front entry of a producer's queue.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getQueueTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0) {
            return 0;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().requireGameData().getUnitTypes().getBuildTime(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()));
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isWaitingForCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0 || this.isQueueStarted(producer)) {
            return false;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().getSupplyCheck().check(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()), unit.getOwnerIndex()) !=
               SupplyCheck.PASSED;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        ScrUnitTypeView units = this.requireGame().requireGameData().getUnitTypes();
        int unitType = this.toUnitType(type);

        return new ResourceCost.Builder().add(ScrResources.MINERALS, units.getMineralCost(unitType))
                                         .add(ScrResources.GAS, units.getGasCost(unitType))
                                         .build();
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        int supply = this.requireGame().getSupplyCheck().getRequiredSupply(this.toUnitType(type));

        return supply != 0 ? TypeAmounts.of(ScrCapacityKinds.SUPPLY, supply) : TypeAmounts.empty();
    }


    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueueUnit} applies.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkTraining(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        return this.checkEntry(Unit.of(producer), this.toUnitType(type));
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        return this.checkSupply(Unit.of(producer), this.toUnitType(type));
    }

    /**
     * Adds a unit type to make at the end of a producer's queue after checking it ({@link #checkTraining}); its cost is spent at once.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added at the end of the queue, else why not, and nothing changed
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict enqueueUnit(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        Unit unit = Unit.of(producer);
        int unitType = this.toUnitType(type);
        ActionVerdict verdict = this.checkEntry(unit, unitType);

        return verdict.isAllowed() ? this.pushEntry(unit, unitType) : verdict;
    }

    /**
     * Adds a unit type to make at the end of a producer's queue for the request of an action
     * ({@link PlayerActions#train}), which has checked that the request's player owns the producer. A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose production rules depend on the command that
     * carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkTraining}) and adds the entry of an executing request ({@link #enqueueUnit(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}).
     * <p>
     * A request of the native Train, Unit Morph or Building Morph command is checked by the rules of the command; an executing one pushes the
     * type ({@link UnitProduction#pushBuildQueue}) and gives the producer the order of the command, and a refused push shows the text of its
     * failed cost test. The cost of a Building Morph is spent when the morph starts ({@link UnitConstruction#startZergBuildingMorph}). A request
     * without a native command is handled as the default does.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added (or would be, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing morph command
     */
    @Override
    public @NotNull ActionVerdict enqueueUnit(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                              @NotNull UnitType type) {
        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.TRAIN -> this.train(request, Unit.of(producer), this.toUnitType(type));
            case ReplayCommandIds.UNIT_MORPH -> this.morph(request, Unit.of(producer), this.toUnitType(type));
            case ReplayCommandIds.BUILDING_MORPH -> this.morphBuilding(request, Unit.of(producer), this.toUnitType(type));
            default -> ProductionSystem.super.enqueueUnit(request, producer, type);
        };
    }

    /**
     * Cancels one entry of a producer's queue; the later entries move up.
     *
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@code true} if an entry was cancelled, {@code false} if the slot is empty
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancel(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int slot) {
        Unit unit = Unit.of(producer);

        if (slot < 0 || slot >= Unit.BUILD_QUEUE_SLOTS ||
            unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS) == ScrUnits.NATIVE_NONE) {
            return false;
        }

        Game game = this.requireGame();

        game.getUnitLifecycle().cancelBuildQueueEntry(unit, slot, game.requireFrame().getInstructionLimit());

        return true;
    }

    /**
     * Cancels one entry of a producer's queue for the request of an action ({@link PlayerActions#cancel}
     * for a producer that is not under construction), which has checked that the request's player owns the producer; the later entries move up.
     * A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose production rules depend on the
     * command that carries the request overrides this method.
     * <p>
     * The default answers a preview by whether the slot holds an entry ({@link #getQueueLength}) and cancels the entry of an executing request
     * ({@link #cancel(org.fogofwarlabs.sc4j.engine.entity.Unit, int)}).
     * <p>
     * A request of the native Cancel Train command is checked by the rules of the command, whose slot {@code 254} names the last occupied entry;
     * a slot outside the queue or an empty one cancels nothing. Cancel Build and Cancel Morph go to the construction system
     * ({@link ConstructionSystem#cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}). A request without a native command is
     * handled as the default does.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} for an empty slot, else why not
     * @throws IllegalArgumentException      if the producer is not an SC:R unit or the base type of a Cancel Train unit is no unit type
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict cancel(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int slot) {
        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.CANCEL_TRAIN -> this.cancelEntry(request, Unit.of(producer), slot);
            case ReplayCommandIds.CANCEL_BUILD,
                 ReplayCommandIds.CANCEL_MORPH -> this.requireGame().getEngineGame().getSystem(ConstructionSystem.KEY).cancelConstruction(request, producer);
            default -> ProductionSystem.super.cancel(request, producer, slot);
        };
    }


    /**
     * Queues a unit type in the form of the native Train command
     * ({@link #enqueueUnit(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}); a preview only checks.
     */
    private @NotNull ActionVerdict train(@NotNull ActionRequest request, @NotNull Unit producer, int unitType) {
        if (request.isPreview()) {
            return this.checkEntry(producer, unitType);
        }

        ActionVerdict verdict = this.checkTrainingRules(producer, unitType);

        if (verdict.isAllowed()) {
            verdict = this.pushEntry(producer, unitType);
        }

        if (verdict.isAllowed()) {
            ScrOrderSystem.setSecondaryOrder(producer, ScrOrderIds.TRAIN);
        }

        return verdict;
    }

    /**
     * Queues a unit type in the form of the native Unit Morph command
     * ({@link #enqueueUnit(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}); a preview only checks.
     */
    private @NotNull ActionVerdict morph(@NotNull ActionRequest request, @NotNull Unit producer, int unitType) {
        Game game = this.requireGame();
        int owner = producer.getOwnerIndex();
        int producerType = game.getBaseType(producer);
        int requirement;

        if (producerType == ScrUnitIds.ZERG_HYDRALISK && game.getBaseType(unitType) == ScrUnitIds.ZERG_LURKER) {
            requirement = game.getRequirements().checkTechnologyUse(producer, ScrTechIds.LURKER_ASPECT, owner);
        } else if (producerType == ScrUnitIds.ZERG_LARVA || producerType == ScrUnitIds.ZERG_MUTALISK) {
            requirement = game.getRequirements().checkBuild(producer, unitType, owner);
        } else {
            return ActionVerdict.UNSUPPORTED;
        }

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (producer.getPrimaryOrder() == ScrOrderIds.ZERG_UNIT_MORPH) {
            return ActionVerdict.BUSY;
        }

        if (request.isPreview()) {
            return this.checkQueueEntry(producer, unitType);
        }

        ActionVerdict verdict = this.pushEntry(producer, unitType);

        if (verdict.isAllowed()) {
            game.getOrders().issueUntargeted(producer, ScrOrderIds.ZERG_UNIT_MORPH, game.requireFrame().getInstructionLimit());
        }

        return verdict;
    }

    /**
     * Queues a building type in the form of the native Building Morph command
     * ({@link #enqueueUnit(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}); a preview only checks.
     */
    private @NotNull ActionVerdict morphBuilding(@NotNull ActionRequest request, @NotNull Unit building, int unitType) {
        Game game = this.requireGame();
        boolean nativeType = unitType >= ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER && unitType <= ScrUnitIds.SPECIAL_CEREBRATE_DAGGOTH;

        if (!nativeType && !game.getUnitProduction().isAddedBuildingMorphType(unitType)) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (building.getUnitId() < ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER || building.getUnitId() > ScrUnitIds.SPECIAL_CEREBRATE_DAGGOTH) {
            return ActionVerdict.UNSUPPORTED;
        }

        int requirement = game.getRequirements().checkBuild(building, unitType, building.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (request.isPreview()) {
            return this.checkQueueEntry(building, unitType);
        }

        ActionVerdict verdict = this.pushEntry(building, unitType);

        if (verdict.isAllowed() && building.getPrimaryOrder() != ScrOrderIds.ZERG_BUILDING_MORPH) {
            game.getOrders().issueUntargeted(building, ScrOrderIds.ZERG_BUILDING_MORPH, game.requireFrame().getInstructionLimit());
        }

        return verdict;
    }

    /**
     * Cancels a queue entry in the form of the native Cancel Train command
     * ({@link #cancel(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, int)}); a preview only checks.
     */
    private @NotNull ActionVerdict cancelEntry(@NotNull ActionRequest request, @NotNull Unit unit, int slot) {
        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) == 0) {
            return ActionVerdict.NOT_COMPLETE;
        }

        Game game = this.requireGame();

        if (isMorphQueue(ScrUnitIds.requireValidOrAdded(game.getBaseType(unit)))) {
            return ActionVerdict.UNSUPPORTED;
        }

        int index = slot & WORD_MASK;

        if (index == LAST_OCCUPIED_SLOT) {
            // The last occupied circular slot, searched from the last entry down.
            index = Unit.BUILD_QUEUE_SLOTS - 1;

            while (index >= 0 && unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + index) % Unit.BUILD_QUEUE_SLOTS) == ScrUnitIds.NONE) {
                index--;
            }
        }

        // The native cancellation leaves the queue alone for an entry outside it or an empty one.
        if (index < 0 || index >= Unit.BUILD_QUEUE_SLOTS ||
            unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + index) % Unit.BUILD_QUEUE_SLOTS) == ScrUnitIds.NONE) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (request.isPreview()) {
            return ActionVerdict.ALLOWED;
        }

        game.getUnitLifecycle().cancelBuildQueueEntry(unit, index, game.requireFrame().getInstructionLimit());

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a producer may queue a type now: the rules of the type ({@link #checkTrainingRules}), then the queue entry
     * ({@link #checkQueueEntry}).
     */
    private @NotNull ActionVerdict checkEntry(@NotNull Unit unit, int unitType) {
        ActionVerdict verdict = this.checkTrainingRules(unit, unitType);

        return verdict.isAllowed() ? this.checkQueueEntry(unit, unitType) : verdict;
    }

    /**
     * Checks the rules of a type for a producer before its queue: the production requirements of the producer's owner and whether the type is a
     * queue type.
     */
    private @NotNull ActionVerdict checkTrainingRules(@NotNull Unit unit, int unitType) {
        Game game = this.requireGame();
        int requirement = game.getRequirements().checkBuild(unit, unitType, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        boolean queueType = UnitTypeTraitsUtils.isQueueUnitType(game.requireGameData().getUnitTypes(), unitType);

        return queueType ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a producer's queue takes a type: a free slot, the minerals and gas of the owner and, for an entry that would start at once,
     * the supply.
     */
    private @NotNull ActionVerdict checkQueueEntry(@NotNull Unit unit, int unitType) {
        Game game = this.requireGame();
        int length = this.getQueueLength(unit);

        if (length == Unit.BUILD_QUEUE_SLOTS) {
            return ActionVerdict.QUEUE_FULL;
        }

        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        Player player = game.getPlayerTable().getPlayer(unit.getOwnerIndex());

        if (player != null && player.getMinerals() < units.getMineralCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player != null && player.getGas() < units.getGasCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return length == 0 ? this.checkSupply(unit, unitType) : ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether the owner of a producer has the supply of a type.
     */
    private @NotNull ActionVerdict checkSupply(@NotNull Unit unit, int unitType) {
        int result = this.requireGame().getSupplyCheck().check(unitType, unit.getOwnerIndex());

        return result == SupplyCheck.PASSED ? ActionVerdict.ALLOWED : ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
    }

    /**
     * Pushes a type into a producer's queue ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost; a refused push gives the
     * verdict of the queue's check, or else the missing supply.
     */
    private @NotNull ActionVerdict pushEntry(@NotNull Unit unit, int unitType) {
        if (this.requireGame().getUnitProduction().pushBuildQueue(unit, unitType) >= 0) {
            return ActionVerdict.ALLOWED;
        }

        ActionVerdict verdict = this.checkQueueEntry(unit, unitType);

        return verdict.isAllowed() ? ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY) : verdict;
    }

    /**
     * Returns the SC:R unit type id of a unit type: its content index for a native type, the added type id for an added one.
     *
     * @param type the unit type
     * @return the SC:R unit type id
     */
    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdUtils.toUnitTypeId(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R production system is not attached.");
        }

        return attached;
    }
}
