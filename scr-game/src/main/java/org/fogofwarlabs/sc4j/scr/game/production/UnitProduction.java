package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the native Train, Unit Morph and Building Morph commands and pushes unit types into a producer's build queue.
 * <p>
 * The commands pick their units from the selection of the request's player and queue the type through the player actions
 * ({@link PlayerActions#train}) with the command's request: the player actions test the owner, and the production system's form of the command
 * tests and queues the entry ({@link ScrProductionSystem#enqueueUnit(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}).
 * {@link ScrRequirementSystem#checkBuild} tests production requirements. Accepted entries of a type that is no building and no added building
 * morph result are charged at once.
 */
public final class UnitProduction {
    /**
     * Tests whether the producer is producing, researching or upgrading.
     *
     * @param producer the producing unit
     * @return {@code true} if the producer is producing, researching or upgrading (the busy test of the requirement scripts), {@code false} otherwise
     */
    public static boolean isBusy(@NotNull Unit producer) {
        return UnitQueries.isProducing(producer) || producer.getResearchType() != ScrTechIds.NONE || producer.getUpgradeType() != ScrUpgradeIds.NONE;
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link UnitProduction} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitProduction(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Applies the production requirement script ({@link ScrRequirementSystem#checkBuild}) for the producer's owner.
     *
     * @param producer the producing unit
     * @param unitType the requested {@code units.dat} type
     * @return {@code true} if the production requirements are satisfied, {@code false} otherwise
     */
    public boolean canBuild(@NotNull Unit producer, int unitType) {
        return this.game.getRequirements().checkBuild(producer, unitType, producer.getOwnerIndex()) == 0;
    }


    /**
     * Applies the Train command: queues a unit type at the single selected unit of the request's player unless it is destroyed. An id without
     * content type, such as the none entry, queues nothing.
     *
     * @param request  the request of the command
     * @param unitType the requested {@code units.dat} type
     * @return {@code true} if training was accepted, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent
     */
    public boolean train(@NotNull ActionRequest request, int unitType) {
        ScrCommandType.requireExecution(request);

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        Unit producer = selection.getSelectedUnit(owner, 0);

        if (producer == null || selection.getSelectedUnit(owner, 1) != null || producer.isDestroyed()) {
            return false;
        }

        return this.enqueue(request, producer, unitType);
    }

    /**
     * Applies the Unit Morph and Building Morph commands: queues the morph into a type at every selected unit of the request's player that is not
     * destroyed, in selection order. The production system's form of the request's command decides which units morph. An id without content
     * type queues nothing.
     *
     * @param request  the request of the command
     * @param unitType the requested type
     * @return {@code true} if any selected unit accepted the morph, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent or no frame runs
     */
    public boolean morph(@NotNull ActionRequest request, int unitType) {
        ScrCommandType.requireExecution(request);

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        boolean accepted = false;

        for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
            Unit producer = selection.getSelectedUnit(owner, position);

            if (producer == null) {
                break;
            }

            if (!producer.isDestroyed() && this.enqueue(request, producer, unitType)) {
                accepted = true;
            }
        }

        return accepted;
    }

    /**
     * Pushes a unit type into a producer's build queue: the first empty slot from the current queue index receives the type, supply is checked only
     * when that slot is the current one, and the cost is charged immediately unless the type is a building or an added building morph result, whose
     * cost the start of the construction or morph charges. Used by the production system and the computer players, which bypass selection.
     *
     * @param producer the producing unit
     * @param unitType the queued {@code units.dat} type
     * @return the queue slot that received the type, or {@code -1} when the queue is full or the cost or supply is not available
     * @throws UnsupportedOperationException if the queue index is outside the queue
     * @throws NullPointerException          if the world was built without game data
     */
    public int pushBuildQueue(@NotNull Unit producer, int unitType) {
        int owner = producer.getOwnerIndex();
        int firstSlot = producer.getBuildQueueIndex();

        if (firstSlot >= Unit.BUILD_QUEUE_SLOTS) {
            throw Exceptions.newUnsupportedOperationException("Training queue index is outside native storage: {0}", firstSlot);
        }

        int queueSize = 0;

        while (queueSize < Unit.BUILD_QUEUE_SLOTS &&
               producer.getBuildQueueUnitType((firstSlot + queueSize) % Unit.BUILD_QUEUE_SLOTS) != ScrUnitIds.NONE) {
            queueSize++;
        }

        if (queueSize == Unit.BUILD_QUEUE_SLOTS) {
            return -1;
        }

        ScrUnitTypeView units = this.game.requireGameData().getUnitTypes();
        CostTests costs = this.game.getCostTests();

        // Supply is tested only when the slot is the current one; a failure shows its error (display on).
        if (!costs.testUnit(this.game, owner, unitType, queueSize == 0, true)) {
            return -1;
        }

        producer.setBuildQueueUnitType((firstSlot + queueSize) % Unit.BUILD_QUEUE_SLOTS, unitType);

        // The spend charges the tested costs unless the type is a building or an added building morph result.
        if ((units.getFlags(unitType) & UnitTypeFlags.BUILDING) == 0 && !this.isAddedBuildingMorphType(unitType)) {
            costs.spend(this.game, owner);
        }

        return (firstSlot + queueSize) % Unit.BUILD_QUEUE_SLOTS;
    }

    /**
     * Checks whether a type is an added unit type that a Zerg building morphs into.
     *
     * @param unitType the requested type
     * @return {@code true} if the type is an added unit type that a Zerg building morphs into, {@code false} otherwise
     * @throws NullPointerException if the world was built without game data
     */
    boolean isAddedBuildingMorphType(int unitType) {
        ScrUnitTypeView units = this.game.requireGameData().getUnitTypes();

        return units.isAddedType(unitType) && units.isBuildingMorphType(unitType);
    }

    /**
     * Queues a type at a selected unit through the player actions ({@link PlayerActions#train}), which test the owner and hand the command's
     * request to the production system. An id without content type, such as the none entry, queues nothing.
     *
     * @param request  the request of the command
     * @param producer the selected unit
     * @param unitType the requested type
     * @return {@code true} if the type was queued, {@code false} otherwise
     */
    private boolean enqueue(@NotNull ActionRequest request, @NotNull Unit producer, int unitType) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.game.getEngineGame();
        UnitType type = UnitTypeIdUtils.findUnitType(engineGame.getContent().getDefinition().getTypes(UnitType.KIND), unitType);

        return type != null && engineGame.getPlayerActions().train(request, producer, type).isAllowed();
    }
}
