package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.GroupOrder;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrOrderTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.OrderDecision;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameRulesVersion;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitOrderState;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Issues, queues and activates the orders of units: the untargeted orders that replace a queue, the runtime orders that replace or extend a queue,
 * and the activation of the queue head. This is the SC:R {@link OrderSystem} of the game ({@link Game#register} registers it under
 * {@link OrderSystem#KEY}); the SC:R rules call its native forms, which name orders by their {@code orders.dat} BYTE, carry the target unit type
 * and the queue flag, and keep the queue in the native order pool ({@link OrderPool}). The engine operations run the same native routines.
 * <p>
 * The order state is the order state of the SC:R unit: the primary order BYTE names the order type ({@link Unit#getOrderType()}); the order
 * target point and the target unit type are unit pool columns ({@link UnitOrderState}); the target unit and the queue of {@link OrderPool.Order}
 * entries are links of the unit. The target unit type is the operand of the engine orders: a unit type operand of a target
 * ({@link OrderTarget#findOperand}) becomes the target unit type of the order, and the target unit type of the current order is its operand
 * ({@link #findOrderOperand}). The engine operations without an instruction limit run the native routines with the limit of the current frame;
 * the orders run in the unit phase of the SC:R frame sequence, so this system is not a tick phase of the game.
 * <p>
 * The orders of a native selection command that gives its units their orders through the player actions ({@link UnitCommands}) are given in
 * the command's own form: the command tests each unit when it resolves the unit's order, and the group form of the order system
 * ({@link #issue(GroupOrder, org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType)}) gives the order as the command does.
 * <p>
 * The SC:R game hashes the order pool; the engine game snapshots its orders and links with the pool, and this system's snapshot writes the rest
 * of the order pool, its native capacity and the units of the orders ({@link #writeSnapshot}).
 */
public final class ScrOrderSystem implements OrderSystem, SnapshotContributor {
    /**
     * The {@code stat_txt} id of the full-queue text.
     */
    private static final int TEXT_QUEUE_FULL = 0x367;
    /**
     * The {@code stat_txt} id of the order-allocation failure text.
     */
    private static final int TEXT_ORDER_ALLOCATION_FAILED = 0x368;
    /**
     * The {@code stat_txt} id of the exhausted-order-pool text.
     */
    private static final int TEXT_ORDER_POOL_FULL = 0x369;

    /**
     * The greatest existing highlighted order count at which a unit with a computer record inserts before a queued order.
     */
    private static final int MAXIMUM_COMPUTER_INSERTION_COUNT = 8;

    /**
     * The mask of an unsigned BYTE: the requested order ID and the user action flags.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Returns the SC:R order system of an engine game.
     *
     * @param game the engine game of an SC:R game
     * @return the order system
     * @throws IllegalStateException if the game's order system is not the SC:R one
     */
    public static @NotNull ScrOrderSystem of(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        if (!(game.getSystem(OrderSystem.KEY) instanceof ScrOrderSystem orders)) {
            throw Exceptions.newIllegalStateException("The game has no SC:R order system.");
        }

        return orders;
    }


    /**
     * Sets the secondary order and clears its state when it changes.
     *
     * @param unit    the unit
     * @param orderId the secondary order
     */
    public static void setSecondaryOrder(@NotNull Unit unit, int orderId) {
        if (unit.getSecondaryOrder() != orderId) {
            restartSecondaryOrder(unit, orderId);
        }
    }

    /**
     * Replaces the secondary order and clears its state, also when the order is unchanged.
     *
     * @param unit    the unit
     * @param orderId the secondary order
     */
    public static void restartSecondaryOrder(@NotNull Unit unit, int orderId) {
        unit.setSecondaryOrder(orderId);
        unit.setSecondaryOrderState(0);
        unit.setCurrentBuildUnit(null);
    }


    /**
     * Returns the target unit of an order target as an SC:R unit.
     *
     * @param target the order target
     * @return the target unit, or {@code null} for a target without unit
     * @throws IllegalArgumentException if the target unit is not an SC:R unit
     */
    static @Nullable Unit toUnit(@NotNull OrderTarget target) {
        org.fogofwarlabs.sc4j.engine.entity.Unit unit = target.getUnit();

        return unit != null ? Unit.of(unit) : null;
    }

    /**
     * Checks the computer-unit prelude of the queue activation: whether a burrowed unit with a computer record must unburrow before the queued
     * order. Die, Burrowed, Unburrowing and ComputerAI orders, Spider Mines and a Lurker's Guard or AttackFixedRange keep the unit burrowed.
     *
     * @param baseType the base type of the burrowed unit with a computer record ({@link Game#getBaseType(Unit)})
     * @param orderId  the order of the queue head
     * @return {@code true} if the unit must unburrow before the queued order, {@code false} otherwise
     */
    private static boolean isUnburrowRequired(int baseType, int orderId) {
        if (orderId == ScrOrderIds.DIE || orderId == ScrOrderIds.BURROWED || orderId == ScrOrderIds.UNBURROWING ||
            orderId == ScrOrderIds.COMPUTER_AI || baseType == ScrUnitIds.TERRAN_VULTURE_SPIDER_MINE) {
            return false;
        }

        return baseType != ScrUnitIds.ZERG_LURKER ||
               orderId != ScrOrderIds.GUARD && orderId != ScrOrderIds.ATTACK_FIXED_RANGE;
    }

    /**
     * Checks whether a queued runtime order is appended after a unit's orders under its primary order: Guard, Player Guard, Nothing, Pickup Idle,
     * Patrol and Medic Idle are replaced by the order instead.
     *
     * @param primaryOrder the primary order of the unit
     * @return {@code true} if the queued order is appended, {@code false} if it replaces the unit's orders
     * @throws IllegalArgumentException if the primary order is not a valid order
     */
    private static boolean isAppendedAfter(int primaryOrder) {
        return switch (ScrOrderIds.requireValid(primaryOrder)) {
            case ScrOrderIds.GUARD, ScrOrderIds.PLAYER_GUARD, ScrOrderIds.NOTHING, ScrOrderIds.PICKUP_IDLE, ScrOrderIds.PATROL,
                 ScrOrderIds.MEDIC_IDLE -> false;
            default -> true;
        };
    }


    private @Nullable Game game;
    private @Nullable ScrOrderValidator validator;

    /**
     * Creates a {@link ScrOrderSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrOrderSystem() {
        this.game      = null;
        this.validator = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        Game attached = game.getSystem(Game.SYSTEM_KEY);

        this.game      = attached;
        this.validator = new ScrOrderValidator(attached);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the game has its order pool, and with it the pool's snapshot side ({@link OrderPool#writeSnapshot}): the native capacity and
     * the owner and target unit of every order. The orders and their links are the engine order pool's part.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        OrderPool orders = this.requireGame().getOrderPool();

        if (writer.writePresence(orders)) {
            orders.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the units of the orders, after the engine game read the orders and the units.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        Game attached = this.requireGame();
        OrderPool orders = attached.getOrderPool();

        if (reader.readPresence(orders, "order pool")) {
            orders.readSnapshot(reader, attached.getUnitSystem().getUnitPool());
        }
    }

    /**
     * Returns the idle order a unit returns to: ComputerAI for a unit with a computer record, otherwise its {@code units.dat} Return to Idle order.
     *
     * @param unit the unit
     * @return the idle order
     * @throws NullPointerException if the world was built without game data
     */
    public int getIdleOrder(@NotNull Unit unit) {
        return unit.getComputerRecord() != null
               ? ScrOrderIds.COMPUTER_AI
               : this.requireGame().requireGameData().getUnitTypes().getReturnToIdleOrder(unit.getUnitId());
    }

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return the order type, or {@code null} if the unit has no order
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public @Nullable OrderType getOrderType(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getOrderType();
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the target point
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getOrderTargetX(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getOrderTargetX();
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the target point
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getOrderTargetY(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getOrderTargetY();
    }

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return the target unit, or {@code null} for a point target or a removed target unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit getOrderTargetUnit(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getOrderTargetUnit();
    }

    /**
     * Finds the content operand of a unit's current order ({@link OrderTarget#getOperand()}).
     * <p>
     * The default returns {@code null}.
     * <p>
     * The operand is the target unit type of the order ({@link Unit#getOrderTargetUnitType()}); a value that names no unit type of the
     * content gives no operand.
     *
     * @param unit the unit
     * @return the operand, or {@code null} if the current order has none or the system keeps no operand
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable ContentType findOrderOperand(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        TypeRegistry<UnitType> unitTypes = this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND);

        return UnitTypeIdUtils.findUnitType(unitTypes, Unit.of(unit).getOrderTargetUnitType());
    }

    /**
     * Moves the target point of a unit's current order.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public void setOrderTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int targetX, int targetY) {
        Unit scrUnit = Unit.of(unit);

        scrUnit.setOrderTargetX(targetX);
        scrUnit.setOrderTargetY(targetY);
    }

    /**
     * Sets the target unit of a unit's current order.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     */
    @Override
    public void setOrderTargetUnit(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                   org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit targetUnit) {
        Unit.of(unit).setOrderTargetUnit(targetUnit != null ? Unit.of(targetUnit) : null);
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return the number of queued orders
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getQueuedOrderCount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        int count = 0;

        for (OrderPool.Order order = Unit.of(unit).getFirstOrder(); order != null; order = order.getNext()) {
            count++;
        }

        return count;
    }

    /**
     * Checks whether a unit may take an order by the system's {@link OrderValidator}, without giving it.
     * <p>
     * The validator applies the native order rules ({@link ScrOrderValidator}).
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, else why not
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                             @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return this.requireValidator().check(request, unit, orderType, target, queued);
    }

    /**
     * Checks the native order rules of an order for a unit ({@link ScrOrderValidator#checkNative}) without giving it, whatever player or command
     * requests it: the check of a routine without a request, such as the rally point of a producer.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, else why not
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    public @NotNull ActionVerdict checkNativeOrder(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                                   @NotNull OrderTarget target, boolean queued) {
        return this.requireValidator().checkNative(unit, orderType, target, queued);
    }

    /**
     * Gives a unit an order after checking it ({@link #checkOrder}). The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * A queued order for a full queue or order pool ({@link #isQueueFull}) shows its native status text and gives no order; a preview shows
     * nothing.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     * @throws IllegalArgumentException      if a unit is not an SC:R unit, the operand is not registered in the game content or, for a queued order, the primary order of the unit is not a valid order
     * @throws IllegalStateException         if the system is not attached or the target unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented, the order pool is not initialized or no frame runs
     */
    @Override
    public @NotNull ActionVerdict issue(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                        @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        ActionVerdict verdict = this.checkOrder(request, unit, orderType, target, queued);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        if (request.isPreview()) {
            return this.checkAssignment(unit, orderType, target, queued);
        }

        return this.assignOrder(unit, orderType, target, queued);
    }

    /**
     * Gives a unit of a group order the order chosen for it ({@link PlayerActions#issueGroupOrder}) in the group's form. The group order
     * ({@link GroupOrder}) holds the request, the requested order type, the target, the queueing, the units and the group state. The caller has
     * checked that the request's player owns the unit. A preview request is only checked and changes nothing.
     * <p>
     * The default calls {@link #issue(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType, OrderTarget, boolean)} with the group's
     * request, target and queueing.
     * <p>
     * The group order of a native selection command ({@link UnitCommands.CommandState}) gives the order in the command's form
     * ({@link UnitCommands#giveCommandOrder}) without a second check; the command's state records the formation and the units that accepted
     * the command.
     *
     * @param group     the group order
     * @param unit      the unit of the group
     * @param orderType the order type chosen for the unit
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order (or would take it, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     * @throws IllegalArgumentException      if a unit is not an SC:R unit or the operand is not registered in the game content
     * @throws IllegalStateException         if the system is not attached, the group order does not run or a target unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented, the order pool is not initialized or no frame runs
     */
    @Override
    public @NotNull ActionVerdict issue(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                        @NotNull OrderType orderType) {
        UnitCommands.CommandState command = group.findState(UnitCommands.CommandState.class);

        if (command == null) {
            return OrderSystem.super.issue(group, unit, orderType);
        }

        return this.requireGame().getUnitCommands().giveCommandOrder(group, command, Unit.of(unit), this.toOrderId(orderType));
    }

    /**
     * Checks whether a unit would take an order chosen by the game's rules
     * ({@link #assignOrder(org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType, OrderTarget, boolean)}), without giving it and without the
     * validator. It answers a preview of
     * {@link PlayerActions#assignOrder(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType, OrderTarget, boolean)}.
     * <p>
     * The default allows every order.
     * <p>
     * A queued order that would be appended to a full queue or order pool ({@link #isQueueFull}) is refused; every other order is allowed.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     * @throws IllegalArgumentException      if the unit is not an SC:R unit, the order type is not registered in the game content or the primary order of the unit is not a valid order
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    @Override
    public @NotNull ActionVerdict checkAssignment(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                                  @NotNull OrderTarget target, boolean queued) {
        return queued && this.isQueueFull(Unit.of(unit), this.toOrderId(orderType)) ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
    }

    /**
     * Gives a unit an order chosen by the game's rules, without checking it. The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     * @throws IllegalArgumentException      if a unit is not an SC:R unit, the operand is not registered in the game content or, for a queued order, the primary order of the unit is not a valid order
     * @throws IllegalStateException         if the system is not attached or the target unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented, the order pool is not initialized or no frame runs
     */
    @Override
    public @NotNull ActionVerdict assignOrder(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                              @NotNull OrderTarget target, boolean queued) {
        Game attached = this.requireGame();

        return this.assignOrder(Unit.of(unit), orderType, target, queued, attached.requireFrame().getInstructionLimit());
    }

    /**
     * Gives a unit an order the game's rules chose, without checking it
     * ({@link OrderSystem#assignOrder(org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType, OrderTarget, boolean)}), with the instruction limit of
     * the routine that chose it: a computer player's routine passes the limit it runs with.
     * <p>
     * It is the native queued or replacing issue {@link #issue(Unit, int, Unit, int, int, int, boolean, int)} with the {@code orders.dat} entry of
     * the type and the unit type operand of the target as the target unit type. A queued order that would be appended to a full queue or order
     * pool ({@link #isQueueFull}) shows its native status text and gives no order.
     *
     * @param unit             the unit
     * @param orderType        the order type
     * @param target           what the order is aimed at, with its operand
     * @param queued           whether the order is appended after the unit's orders instead of replacing them
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left
     * @throws IllegalArgumentException      if the operand is not registered in the game content or, for a queued order, the primary order of the unit is not a valid order
     * @throws IllegalStateException         if the system is not attached or the target unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    public @NotNull ActionVerdict assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                              boolean queued, int instructionLimit) {
        int orderId = this.toOrderId(orderType);
        boolean full = queued && this.isQueueFull(unit, orderId);
        OrderPool.Order last = unit.getLastOrder();

        this.issue(unit, orderId, toUnit(target), target.getX(), target.getY(), this.toTargetUnitType(target), queued, instructionLimit);

        return full && unit.getLastOrder() == last ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
    }

    /**
     * Issues a runtime order ({@link #issue(Unit, int, Unit, int, int, int, int, int, boolean, int)}) that requests its target position.
     *
     * @param unit             the receiving unit
     * @param orderId          the requested order BYTE
     * @param targetUnit       the target unit, or {@code null} for a position target
     * @param positionX        the target X coordinate
     * @param positionY        the target Y coordinate
     * @param targetUnitType   the target type, or {@link ScrUnitIds#NONE} for none
     * @param queue            whether to append a queueable order
     * @param instructionLimit the instruction limit of each iscript run
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target unit has no sprite
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    public void issue(@NotNull Unit unit,
                      int orderId,
                      @Nullable Unit targetUnit,
                      int positionX, int positionY,
                      int targetUnitType,
                      boolean queue,
                      int instructionLimit) {
        this.issue(unit, orderId, targetUnit, positionX, positionY, positionX, positionY, targetUnitType, queue, instructionLimit);
    }

    /**
     * Issues a runtime order using the pooled queue. A queued order is appended unless the queue or the order pool is full, which only shows a status
     * text. Any other order records the user action, then, unless the unit is dying, removes the interruptible trailing orders and appends the order
     * when the capacity test allows it; the queue head activates in every case, also for a dying unit. The simulation plugins decide the order
     * first ({@link ScrSimulationPlugins#decideOrder}): a rejected order changes nothing, and the order continues with the decided values. The
     * requested position is the position the order was asked for, which a player command keeps when it moves the target position; the order
     * itself only goes to the target position.
     *
     * @param unit               the receiving unit
     * @param orderId            the requested order BYTE
     * @param targetUnit         the target unit, or {@code null} for a position target
     * @param positionX          the target X coordinate
     * @param positionY          the target Y coordinate
     * @param requestedPositionX the X coordinate the order was asked for
     * @param requestedPositionY the Y coordinate the order was asked for
     * @param targetUnitType     the target type, or {@link ScrUnitIds#NONE} for none
     * @param queue              whether to append a queueable order
     * @param instructionLimit   the instruction limit of each iscript run
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target unit has no sprite
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    public void issue(@NotNull Unit unit,
                      int orderId,
                      @Nullable Unit targetUnit,
                      int positionX, int positionY,
                      int requestedPositionX, int requestedPositionY,
                      int targetUnitType,
                      boolean queue,
                      int instructionLimit) {
        OrderPool pool = this.requireGame().requireOrderPool();

        orderId &= BYTE_MASK;

        ScrSimulationPlugins simulation = this.requireGame().getSimulationPlugins();

        if (simulation != null) {
            OrderDecision decision = simulation.decideOrder(unit,
                                                            orderId,
                                                            targetUnit,
                                                            positionX, positionY,
                                                            requestedPositionX, requestedPositionY,
                                                            targetUnitType,
                                                            queue);

            if (decision.isRejected()) {
                return;
            }

            orderId    = decision.getOrderId() & BYTE_MASK;
            targetUnit = decision.getTargetUnit();
            positionX  = decision.getPositionX();
            positionY  = decision.getPositionY();
        }

        if (orderId >= ScrOrderIds.NONE || orderId == ScrOrderIds.CLOAK) {
            throw Exceptions.newUnsupportedOperationException("Unrepresented runtime order branch: {0}", orderId);
        }

        ScrOrderTypeView orderTypes = this.requireGame().requireGameData().getOrderTypes();

        if (targetUnit != null) {
            if (targetUnit.getSpriteOrNull() == null) {
                throw Exceptions.newIllegalStateException("Runtime order target requires a retained sprite.");
            }

            positionX = targetUnit.getSpriteOrNull().getX();
            positionY = targetUnit.getSpriteOrNull().getY();
        }

        if (queue && orderTypes.getCanBeQueued(orderId) == 0) {
            queue = false;
        }

        if (queue) {
            queue = isAppendedAfter(unit.getPrimaryOrder());
        }

        if (queue) {
            // A full queue and a nearly exhausted order pool only show a status text.
            if (unit.getHighlightedOrderCount() >= GameRulesVersion.HIGHLIGHTED_ORDER_CAPACITY) {
                this.requireGame().getInterfaceLink().getCommandErrorEvents().raiseStatusText(unit.getOwnerIndex(), TEXT_QUEUE_FULL);

                return;
            }

            if (pool.isNearlyFull()) {
                this.requireGame().getInterfaceLink().getCommandErrorEvents().raiseStatusText(unit.getOwnerIndex(), TEXT_ORDER_POOL_FULL);

                return;
            }

            this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, null, true);
        } else {
            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_ORDER_DONE);

            // A dying unit keeps its queue. An exhausted pool reports the allocation failure text and appends nothing.
            if (unit.getPrimaryOrder() != ScrOrderIds.DIE) {
                this.queueReplacingOrders(unit, orderId, targetUnit, positionX, positionY, targetUnitType, true, true);
            }

            this.activateNext(unit, instructionLimit);
        }
    }

    /**
     * Checks whether a queued runtime order ({@link #issue(Unit, int, Unit, int, int, int, int, int, boolean, int)}) finds no room after a unit's
     * orders: the order is appended there ({@code orders.dat} lets it queue and the unit's primary order keeps the queue), and the unit's
     * highlighted orders or the order pool are full. The issue then only shows a status text.
     *
     * @param unit    the receiving unit
     * @param orderId the requested order BYTE
     * @return {@code true} if the queued order finds no room, {@code false} otherwise
     * @throws IllegalArgumentException      if the primary order of the unit is not a valid order
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    boolean isQueueFull(@NotNull Unit unit, int orderId) {
        Game attached = this.requireGame();

        return (unit.getHighlightedOrderCount() >= GameRulesVersion.HIGHLIGHTED_ORDER_CAPACITY || attached.requireOrderPool().isNearlyFull()) &&
               attached.requireGameData().getOrderTypes().getCanBeQueued(orderId & BYTE_MASK) != 0 && isAppendedAfter(unit.getPrimaryOrder());
    }

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     *
     * @param unit the unit
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void finishOrder(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        this.finishOrder(Unit.of(unit), this.requireGame().requireFrame().getInstructionLimit());
    }

    /**
     * Completes an order by activating its pending successor or returning to idle ({@link #returnToIdle}).
     * <p>
     * A nonempty queue records user action before activation. An empty queue selects the idle order before issuing it.
     *
     * @param unit             the receiving unit
     * @param instructionLimit the instruction limit of each iscript run
     */
    public void finishOrder(@NotNull Unit unit, int instructionLimit) {
        if (unit.getFirstOrder() != null) {
            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_ORDER_DONE);
            this.activateNext(unit, instructionLimit);
        } else {
            this.returnToIdle(unit, instructionLimit);
        }
    }

    /**
     * Runs the current order of one unit for one tick.
     *
     * @param unit the unit
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached or the game runs no frame
     * @throws UnsupportedOperationException if the main order is not represented in the registry
     */
    @Override
    public void update(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Game attached = this.requireGame();
        Unit scrUnit = Unit.of(unit);
        GameFrame frame = attached.requireFrame();
        int ownerPlayerType = frame.getOwnerPlayerTypes()[scrUnit.getOwnerIndex()] & BYTE_MASK;

        attached.getUnitOrders().updatePrimary(scrUnit, ownerPlayerType, frame.getInstructionLimit());
    }

    /**
     * Removes the current and the queued orders of a unit; the queued orders return to the order pool.
     * <p>
     * The current order stays; only the queued orders are removed.
     *
     * @param unit the unit
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    @Override
    public void removeOrders(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Game attached = this.requireGame();
        Unit scrUnit = Unit.of(unit);

        for (OrderPool.Order order = scrUnit.getFirstOrder(); order != null; ) {
            OrderPool.Order next = order.getNext();

            attached.requireOrderPool().remove(scrUnit, order, attached.requireGameData().getOrderTypes());

            order = next;
        }
    }


    /**
     * Issues an untargeted runtime order ({@link #issue(Unit, int, Unit, int, int, int, boolean, int)}) with no target unit, position {@code 0, 0},
     * no target type and no queueing.
     *
     * @param unit             the receiving unit
     * @param orderId          the requested order BYTE
     * @param instructionLimit the instruction limit of each iscript run
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    public void issueUntargeted(@NotNull Unit unit, int orderId, int instructionLimit) {
        this.issue(unit, orderId, null, 0, 0, ScrUnitIds.NONE, false, instructionLimit);
    }

    /**
     * Returns a unit to its idle order ({@link #getIdleOrder}) as an untargeted runtime order.
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each iscript run
     */
    public void returnToIdle(@NotNull Unit unit, int instructionLimit) {
        this.issueUntargeted(unit, this.getIdleOrder(unit), instructionLimit);
    }

    /**
     * Adds an internal order before the pending queue head, or appends it when the queue is empty. A unit with a computer record, more than eight
     * highlighted orders and a nonempty queue gets no order; an exhausted pool only shows the allocation failure text. The simulation plugins
     * decide the order first ({@link ScrSimulationPlugins#decideInsertedOrder}): a rejected order is not inserted.
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if an allowed insertion has no order pool
     */
    public void queueFront(@NotNull Unit unit, int orderId, @Nullable Unit targetUnit, int positionX, int positionY, int targetUnitType) {
        OrderPool.Order first = unit.getFirstOrder();

        if (first == null) {
            this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, null);
        } else {
            this.queueBefore(unit, orderId, targetUnit, positionX, positionY, targetUnitType, first);
        }
    }

    /**
     * Appends an internal order after the pending queue without activating it; an exhausted pool only shows the allocation failure text. The
     * simulation plugins decide the order first ({@link ScrSimulationPlugins#decideInsertedOrder}): a rejected order is not appended.
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void queueBack(@NotNull Unit unit, int orderId, @Nullable Unit targetUnit, int positionX, int positionY, int targetUnitType) {
        this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, null);
    }

    /**
     * Appends an internal order or inserts it after a queued predecessor without activating it. No computer queue-count guard is applied; an
     * exhausted pool only shows the allocation failure text. The simulation plugins decide the order first
     * ({@link ScrSimulationPlugins#decideInsertedOrder}): a rejected order is not inserted.
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @param after          the predecessor in this unit's queue, or {@code null} to append
     * @throws IllegalStateException         if the predecessor belongs to another queue
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void queueAfter(@NotNull Unit unit,
                           int orderId,
                           @Nullable Unit targetUnit,
                           int positionX, int positionY,
                           int targetUnitType,
                           @Nullable OrderPool.Order after) {
        this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, after, false);
    }

    /**
     * Appends an internal order or inserts it after a queued predecessor ({@link #queueAfter(Unit, int, Unit, int, int, int, OrderPool.Order)});
     * an order that is already decided offers no decision.
     */
    private void queueAfter(@NotNull Unit unit,
                            int orderId,
                            @Nullable Unit targetUnit,
                            int positionX, int positionY,
                            int targetUnitType,
                            @Nullable OrderPool.Order after,
                            boolean decided) {
        OrderPool pool = this.requireGame().requireOrderPool();

        OrderPool.Order order = this.allocateOrder(pool, unit, orderId, targetUnit, positionX, positionY, targetUnitType, decided);

        if (order == null) {
            return;
        }

        pool.enqueue(unit, order, after, this.requireGame().requireGameData().getOrderTypes());
    }

    /**
     * Inserts an internal order before a successor already queued by this unit. A unit with a computer record and more than eight highlighted orders
     * receives no insertion or status text; otherwise, an exhausted pool only shows the allocation failure text. The simulation plugins decide the
     * order first ({@link ScrSimulationPlugins#decideInsertedOrder}): a rejected order is not inserted.
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @param before         the nonnull successor in this unit's queue
     * @throws IllegalStateException         if a queue link is rejected
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void queueBefore(@NotNull Unit unit,
                            int orderId,
                            @Nullable Unit targetUnit,
                            int positionX, int positionY,
                            int targetUnitType,
                            @NotNull OrderPool.Order before) {
        this.queueBefore(unit, orderId, targetUnit, positionX, positionY, targetUnitType, before, false);
    }

    /**
     * Inserts an internal order before a queued successor ({@link #queueBefore(Unit, int, Unit, int, int, int, OrderPool.Order)}); an order that
     * is already decided offers no decision.
     */
    private void queueBefore(@NotNull Unit unit,
                             int orderId,
                             @Nullable Unit targetUnit,
                             int positionX, int positionY,
                             int targetUnitType,
                             @NotNull OrderPool.Order before,
                             boolean decided) {
        if (unit.getComputerRecord() != null && unit.getHighlightedOrderCount() > MAXIMUM_COMPUTER_INSERTION_COUNT) {
            return;
        }

        OrderPool pool = this.requireGame().requireOrderPool();

        OrderPool.Order order = this.allocateOrder(pool, unit, orderId, targetUnit, positionX, positionY, targetUnitType, decided);

        if (order == null) {
            return;
        }

        OrderPool.Order previous = before.getPrevious();

        if (previous == null) {
            pool.enqueueFront(unit, order, this.requireGame().requireGameData().getOrderTypes());
        } else {
            pool.enqueue(unit, order, previous, this.requireGame().requireGameData().getOrderTypes());
        }
    }

    /**
     * Allocates the detached order of an internal queue insertion. Unless the order is already decided, the simulation plugins decide it first: a
     * rejected order allocates nothing and shows no text, and a changed order is allocated with the decided values. An exhausted pool allocates
     * nothing and shows the allocation failure text to the unit's owner.
     *
     * @param pool           the order pool
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @param decided        whether the order is already decided, as the order of an issue is
     * @return the allocated order, or {@code null} when the order is rejected or the pool is exhausted
     */
    private @Nullable OrderPool.Order allocateOrder(@NotNull OrderPool pool,
                                                    @NotNull Unit unit,
                                                    int orderId,
                                                    @Nullable Unit targetUnit,
                                                    int positionX, int positionY,
                                                    int targetUnitType,
                                                    boolean decided) {
        ScrSimulationPlugins simulation = decided ? null : this.requireGame().getSimulationPlugins();

        if (simulation != null) {
            OrderDecision decision = simulation.decideInsertedOrder(unit, orderId, targetUnit, positionX, positionY, targetUnitType);

            if (decision != null) {
                if (decision.isRejected()) {
                    return null;
                }

                orderId    = decision.getOrderId() & BYTE_MASK;
                targetUnit = decision.getTargetUnit();
                positionX  = decision.getPositionX();
                positionY  = decision.getPositionY();
            }
        }

        OrderPool.Order order = pool.allocate(orderId, targetUnitType, positionX, positionY, targetUnit);

        if (order == null) {
            this.requireGame().getInterfaceLink().getCommandErrorEvents().raiseStatusText(unit.getOwnerIndex(), TEXT_ORDER_ALLOCATION_FAILED);
        }

        return order;
    }

    /**
     * Replaces only trailing orders of the same type before appending, without interruption. The simulation plugins decide the appended order
     * ({@link ScrSimulationPlugins#decideInsertedOrder}).
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void queueReplacingSameOrders(@NotNull Unit unit,
                                         int orderId,
                                         @Nullable Unit targetUnit,
                                         int positionX, int positionY,
                                         int targetUnitType) {
        this.queueReplacingOrders(unit, orderId, targetUnit, positionX, positionY, targetUnitType, false);
    }

    /**
     * Replaces matching trailing orders and optionally other interruptible trailing orders, then appends when the capacity test allows it. A dying
     * unit keeps its queue. The operation neither records user action nor activates the queue. The simulation plugins decide the appended order
     * ({@link ScrSimulationPlugins#decideInsertedOrder}): a rejected order is not appended, and the trailing orders stay removed.
     * <p>
     * Rejected capacity leaves the remaining queue intact and reports no allocation failure.
     *
     * @param unit                the receiving unit
     * @param orderId             the order BYTE
     * @param targetUnit          the target unit, or {@code null}
     * @param positionX           the target X coordinate
     * @param positionY           the target Y coordinate
     * @param targetUnitType      the target unit type, or {@link ScrUnitIds#NONE} for none
     * @param removeInterruptible whether to remove other interruptible trailing orders
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void queueReplacingOrders(@NotNull Unit unit,
                                     int orderId,
                                     @Nullable Unit targetUnit,
                                     int positionX, int positionY,
                                     int targetUnitType,
                                     boolean removeInterruptible) {
        this.queueReplacingOrders(unit, orderId, targetUnit, positionX, positionY, targetUnitType, removeInterruptible, false);
    }

    /**
     * Replaces trailing orders and appends an order ({@link #queueReplacingOrders(Unit, int, Unit, int, int, int, boolean)}); an order that is
     * already decided offers no decision.
     */
    private void queueReplacingOrders(@NotNull Unit unit,
                                      int orderId,
                                      @Nullable Unit targetUnit,
                                      int positionX, int positionY,
                                      int targetUnitType,
                                      boolean removeInterruptible,
                                      boolean decided) {
        if (unit.getPrimaryOrder() == ScrOrderIds.DIE) {
            return;
        }

        OrderPool pool = this.requireGame().requireOrderPool();

        ScrOrderTypeView orderTypes = removeInterruptible ? this.requireGame().requireGameData().getOrderTypes() : null;
        OrderPool.Order last;

        while ((last = unit.getLastOrder()) != null) {
            if ((orderTypes == null || orderTypes.getCanBeInterrupted(last.getOrderId()) == 0) && last.getOrderId() != orderId) {
                break;
            }

            pool.remove(unit, last, orderTypes == null ? this.requireGame().requireGameData().getOrderTypes() : orderTypes);
        }

        if (this.applyQueuedOrderCapacity(unit, orderId, targetUnit, positionX, positionY, targetUnitType, decided)) {
            this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, null, decided);
        }
    }

    /**
     * Removes the first pending order of a type.
     * <p>
     * Only a matching queue member reaches pool and data access.
     *
     * @param unit    the queue owner
     * @param orderId the order BYTE to remove
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public void removeQueued(@NotNull Unit unit, int orderId) {
        for (OrderPool.Order order = unit.getFirstOrder(); order != null; order = order.getNext()) {
            if (order.getOrderId() == orderId) {
                this.requireGame().requireOrderPool().remove(unit, order, this.requireGame().requireGameData().getOrderTypes());

                return;
            }
        }
    }

    /**
     * Completes the current order: clears {@link UnitStatusFlags#ORDER_NOT_INTERRUPTIBLE}, then finishes the order ({@link #finishOrder}).
     *
     * @param unit             the receiving unit
     * @param instructionLimit the instruction limit of each iscript run
     */
    public void completeOrder(@NotNull Unit unit, int instructionLimit) {
        unit.setStatus(unit.getStatus() & ~UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE);
        this.finishOrder(unit, instructionLimit);
    }

    /**
     * Completes the current order through the {@code units.dat} Return to Idle order: an empty queue first queues that order
     * ({@link #queueReplacingSameOrders}), then the order completes ({@link #completeOrder}).
     *
     * @param unit             the receiving unit
     * @param instructionLimit the instruction limit of each iscript run
     * @throws NullPointerException if the world was built without game data
     */
    public void completeOrderToIdle(@NotNull Unit unit, int instructionLimit) {
        if (unit.getFirstOrder() == null) {
            int idleOrder = this.requireGame().requireGameData().getUnitTypes().getReturnToIdleOrder(unit.getUnitId());

            this.queueReplacingSameOrders(unit, idleOrder, null, 0, 0, ScrUnitIds.NONE);
        }

        this.completeOrder(unit, instructionLimit);
    }

    /**
     * Activates the queue head when the current order and script allow interruption: the head leaves the queue and becomes the main order with its
     * target, the sprite returns to idle, and a subunit inherits the order. A burrowed computer unit first queues Unburrowing in front of the head.
     *
     * @param unit             the receiving unit
     * @param instructionLimit the instruction limit of each iscript run
     * @throws UnsupportedOperationException if a burrowed computer unit cannot insert Unburrowing
     * @throws IllegalStateException         if the retained main image, the pool or a live target is missing, or the unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     */
    public void activateNext(@NotNull Unit unit, int instructionLimit) {
        OrderPool.Order order = unit.getFirstOrder();

        if (order != null && unit.getComputerRecord() != null && (unit.getStatus() & UnitStatusFlags.BURROWED) != 0 &&
            isUnburrowRequired(this.requireGame().getBaseType(unit), order.getOrderId())) {
            // A burrowed computer unit first unburrows at its position, then the activation runs again.
            Sprite sprite = unit.requireSprite();

            this.queueBefore(unit, ScrOrderIds.UNBURROWING, null, sprite.getX(), sprite.getY(), ScrUnitIds.NONE, order, true);

            // Queuing must replace the head before activation reenters; fail if allocation left the head unchanged.
            if (unit.getFirstOrder() == order) {
                throw Exceptions.newUnsupportedOperationException("A burrowed computer unit {0} cannot insert Unburrowing before its pending order.",
                                                                  unit.getIndex());
            }

            this.completeOrder(unit, instructionLimit);

            return;
        }

        if (order == null ||
            (unit.getStatus() & (UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE | UnitStatusFlags.ISCRIPT_NO_BREAK)) != 0 &&
            order.getOrderId() != ScrOrderIds.DIE) {
            return;
        }

        Sprite sprite = unit.getSpriteOrNull();

        if (sprite == null || sprite.getMainImage() == null) {
            throw Exceptions.newIllegalStateException("Order activation requires the retained main image.");
        }

        OrderPool pool = this.requireGame().getOrderPool();

        if (pool == null) {
            throw Exceptions.newIllegalStateException("Order activation requires an established pool.");
        }

        ScrUnitTypeView unitTypes = this.requireGame().requireGameData().getUnitTypes();
        ScrOrderTypeView orderTypes = this.requireGame().requireGameData().getOrderTypes();
        Unit subunit = unit.getSubunit();
        int orderId = order.getOrderId();
        Unit targetUnit = order.getTargetUnit();
        int targetUnitType = order.getUnitType();
        int positionX = order.getTargetX();
        int positionY = order.getTargetY();

        pool.remove(unit, order, orderTypes);

        int status = unit.getStatus() & ~UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE;

        if (orderTypes.getCanBeInterrupted(orderId) == 0) {
            status |= UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE;
        }

        unit.setStatus(status & ~(UnitStatusFlags.READY_TO_ATTACK | UnitStatusFlags.AUTOMATIC_ATTACK_STARTED));
        unit.setUserActionFlags(unit.getUserActionFlags() & (~Unit.USER_ACTION_ORDER_DONE & BYTE_MASK));
        unit.setPrimaryOrderCountdown(0);
        unit.setMovementDestinationCountdown(0);
        unit.setPrimaryOrder(orderId);

        if (targetUnit != null) {
            if (targetUnit.getSpriteOrNull() == null || targetUnit.isDestroyed()) {
                throw Exceptions.newIllegalStateException("Cannot activate an order with a dead target.");
            }

            positionX      = targetUnit.getSpriteOrNull().getX();
            positionY      = targetUnit.getSpriteOrNull().getY();
            targetUnitType = ScrUnitIds.NONE;
        }

        unit.setOrderTargetUnitType(targetUnitType);
        unit.setOrderTargetUnit(targetUnit);
        unit.setOrderTargetX(positionX);
        unit.setOrderTargetY(positionY);
        unit.setPrimaryOrderState(0);

        // The activation clears the automatic target only for units without a computer record.
        if (unit.getComputerRecord() == null) {
            unit.setAutomaticTargetUnit(null);
        }

        this.requireGame().getIscriptExecutor().runToIdle(unit, instructionLimit);

        if ((unitTypes.getFlags(unit.getUnitId()) & UnitTypeFlags.SUBUNIT) == 0 && subunit != null &&
            (unitTypes.getFlags(subunit.getUnitId()) & UnitTypeFlags.SUBUNIT) != 0) {
            int inheritedOrder = orderId;

            if (orderId == unitTypes.getReturnToIdleOrder(unit.getUnitId())) {
                inheritedOrder = unitTypes.getReturnToIdleOrder(subunit.getUnitId());
            } else if (orderId == unitTypes.getAttackUnitOrder(unit.getUnitId())) {
                inheritedOrder = unitTypes.getAttackUnitOrder(subunit.getUnitId());
            } else if (orderId == unitTypes.getAttackMoveOrder(unit.getUnitId())) {
                inheritedOrder = unitTypes.getAttackMoveOrder(subunit.getUnitId());
            } else if (orderTypes.getSubunitInheritance(orderId) == 0) {
                return;
            }

            this.issue(subunit, inheritedOrder, targetUnit, positionX, positionY, targetUnitType, false, instructionLimit);
        }
    }

    /**
     * Applies the queued-order capacity test through {@link GameRulesVersion#appendsOrder}; a legacy replay
     * ({@link GameRulesVersion#isLegacyReplay()}) skips the test and appends. A ConstructingBuilding unit requesting ResetCollision with a full
     * queue first appends it and then still runs the capacity test, which appends a second copy only when the test passes.
     *
     * @param unit           the receiving unit
     * @param orderId        the order BYTE
     * @param targetUnit     the target unit, or {@code null}
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @param decided        whether the order is already decided, as the order of an issue is
     * @return {@code true} if the capacity test allows the order to be appended, {@code false} otherwise
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    private boolean applyQueuedOrderCapacity(@NotNull Unit unit,
                                             int orderId,
                                             @Nullable Unit targetUnit,
                                             int positionX, int positionY,
                                             int targetUnitType,
                                             boolean decided) {
        GameRulesVersion rules = this.requireGame().getRulesVersion();

        if (rules.isLegacyReplay()) {
            return true;
        }

        OrderPool pool = this.requireGame().requireOrderPool();

        if (unit.getPrimaryOrder() == ScrOrderIds.CONSTRUCTING_BUILDING && orderId == ScrOrderIds.RESET_COLLISION &&
            unit.getHighlightedOrderCount() >= GameRulesVersion.HIGHLIGHTED_ORDER_CAPACITY) {
            this.queueAfter(unit, orderId, targetUnit, positionX, positionY, targetUnitType, null, decided);
        }

        return rules.appendsOrder(pool.isNearlyFull(), unit.getHighlightedOrderCount(), unit.getPrimaryOrder());
    }

    /**
     * Returns the {@code orders.dat} entry of an order type: its index in the game's content.
     *
     * @param orderType the order type
     * @return the order id
     */
    private int toOrderId(@NotNull OrderType orderType) {
        return ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), orderType);
    }

    /**
     * Returns the target unit type of an order for its target: the SC:R unit type id of the target's unit type operand.
     *
     * @param target what the order is aimed at, with its operand
     * @return the unit type id of the operand, or {@link ScrUnitIds#NONE} if the target carries no unit type
     * @throws IllegalArgumentException if the operand is not registered in the game content
     */
    private int toTargetUnitType(@NotNull OrderTarget target) {
        UnitType operand = target.findOperand(UnitType.KIND);

        return operand != null
               ? UnitTypeIdUtils.toUnitTypeId(this.requireGame().getEngineGame().getContent().getDefinition(), operand)
               : ScrUnitIds.NONE;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R order system is not attached.");
        }

        return attached;
    }

    private @NotNull ScrOrderValidator requireValidator() {
        ScrOrderValidator attached = this.validator;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R order system is not attached.");
        }

        return attached;
    }
}
