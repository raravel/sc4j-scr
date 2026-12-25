package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * The SC:R order validator ({@link OrderValidator}): the refusals of the native command that carries an order, in the order the command tests
 * them. The native commands test their units by different rules, so the validator tells them apart by the command of the request
 * ({@link ActionRequest#findCommand()}, an {@link ScrCommandType}) and applies the command's rules for one unit ({@link UnitCommands}), for the
 * request's player.
 * <p>
 * A command request carries the order the command requests, and the validator chooses each unit's order from it as the command does, so a preview
 * of the command with its requested order ({@link OrderResolver#REQUESTED}) gets the verdict the command gives the unit:
 * <ul>
 *     <li>The explicit order command refuses a target point outside the map and an order the command excludes for every unit
 *     ({@link UnitCommands#checkCommandTarget}), then tests the unit for the requested order ({@link UnitCommands#checkExplicitOrder}): a
 *     destroyed unit, the requirement or technology-use script, an own unit target, a nuke launch, a unit without a right-click action, and
 *     {@code AttackDefault} for a unit type without attack order. The command gives an order that {@code orders.dat} does not let queue without
 *     queueing it.</li>
 *     <li>Stop runs no requirement script ({@link UnitCommands#checkStop}).</li>
 *     <li>Hold Position and Return Cargo test the order the command gives the unit for the requested one: the hold-position order of its base type
 *     ({@link UnitCommands#checkHoldPosition}) and the return order of its load ({@link UnitCommands#checkReturnCargo}). Nothing runs the
 *     requirement script alone ({@link UnitCommands#checkNothing}).</li>
 *     <li>Siege Mode and Tank Mode test the tank's type and mode, its order and the technology-use script ({@link UnitCommands#checkSiege}); Burrow
 *     and Unburrow the technology-use script and the burrow state ({@link UnitCommands#checkBurrow}, {@link UnitCommands#checkUnburrow}); Unload
 *     All, the Carrier and Reaver stops and the lift-off the requirement script of their order, with a loaded transport for Unload All and a
 *     building that does not produce, research or upgrade for the lift-off, whose target point outside the map is refused first
 *     ({@link UnitCommands#checkUnloadAll}, {@link UnitCommands#checkStopHangar}, {@link UnitCommands#checkLiftOff}).</li>
 *     <li>The right click chooses each unit's order from its right-click class before it tests the unit, so its check takes the order given as
 *     the unit's order ({@link UnitCommands#checkRightClickOrder}).</li>
 *     <li>Any other request, such as a computer player's action without command, gets the native order rules ({@link #checkNative}).</li>
 * </ul>
 * <p>
 * An order target's operand must be a unit type: the target unit type of the order ({@link ScrOrderSystem#findOrderOperand}). The group
 * destination of a point order is the command's choice, not a check of this validator.
 */
public final class ScrOrderValidator implements OrderValidator {
    private final @NotNull Game game;

    /**
     * Creates a {@link ScrOrderValidator} instance for one game.
     *
     * @param game the SC:R game whose orders it checks
     */
    public ScrOrderValidator(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Checks whether a unit may take an order.
     * <p>
     * The rules of the native command that carries the request decide; a request without a native command gets the native order rules
     * ({@link #checkNative}). An operand that is not a unit type is refused with {@link ActionVerdict#INVALID_TARGET}.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, else why not
     * @throws IllegalArgumentException if a unit is not an SC:R unit or the base type of a unit is no unit type
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict check(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                        @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        ContentType operand = target.getOperand();

        if (operand != null && operand.getKind() != UnitType.KIND) {
            return ActionVerdict.INVALID_TARGET;
        }

        UnitCommands commands = this.game.getUnitCommands();
        Unit scrUnit = Unit.of(unit);
        int owner = request.getPlayer().getIndex();
        int orderId = ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), orderType);

        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.TARGETED_ORDER, ReplayCommandIds.TARGETED_ORDER_121 -> this.checkOrderCommand(scrUnit, orderId, owner, target);
            case ReplayCommandIds.STOP -> commands.checkStop(scrUnit, owner);
            case ReplayCommandIds.HOLD_POSITION -> commands.checkHoldPosition(scrUnit, owner);
            case ReplayCommandIds.ORDER_NOTHING -> commands.checkNothing(scrUnit, owner);
            case ReplayCommandIds.RETURN_CARGO -> commands.checkReturnCargo(scrUnit, owner);
            case ReplayCommandIds.SIEGE -> commands.checkSiege(scrUnit, owner, true);
            case ReplayCommandIds.UNSIEGE -> commands.checkSiege(scrUnit, owner, false);
            case ReplayCommandIds.BURROW -> commands.checkBurrow(scrUnit, owner);
            case ReplayCommandIds.UNBURROW -> commands.checkUnburrow(scrUnit, owner);
            case ReplayCommandIds.UNLOAD_ALL -> commands.checkUnloadAll(scrUnit, owner);
            case ReplayCommandIds.CARRIER_STOP -> commands.checkStopHangar(scrUnit, owner, ScrOrderIds.CARRIER_STOP);
            case ReplayCommandIds.REAVER_STOP -> commands.checkStopHangar(scrUnit, owner, ScrOrderIds.REAVER_STOP);
            case ReplayCommandIds.LIFT_OFF -> commands.checkLiftOff(scrUnit, owner, target);
            case ReplayCommandIds.RIGHT_CLICK,
                 ReplayCommandIds.RIGHT_CLICK_121 -> commands.checkRightClickOrder(scrUnit, orderId, owner, target.getUnit());
            default -> this.checkNative(unit, orderType, target, queued);
        };
    }

    /**
     * Checks the native order rules of an order for a unit, whatever player or command requests it: the refusals of the native explicit order
     * command for every unit ({@link UnitCommands#checkCommandTarget}), its order rules for the unit's owner ({@link UnitCommands#checkOrderRules}),
     * and the queueable flag of a queued order.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, {@link ActionVerdict#INVALID_TARGET} for a target point outside the map or a refused own unit target, {@link ActionVerdict#UNSUPPORTED} for an excluded order or an order a unit without a right-click action does not take, the requirement result of a failed requirement script, {@link ActionVerdict#BUSY} for a unit that launches a nuke or {@link ActionVerdict#NOT_QUEUEABLE} for a queued order {@code orders.dat} does not let queue
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     */
    public @NotNull ActionVerdict checkNative(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                              @NotNull OrderTarget target, boolean queued) {
        UnitCommands commands = this.game.getUnitCommands();
        int orderId = ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), orderType);
        ActionVerdict verdict = commands.checkCommandTarget(orderId, target);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        Unit scrUnit = Unit.of(unit);

        verdict = commands.checkOrderRules(scrUnit, orderId, scrUnit.getOwnerIndex(), target.getUnit());

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        if (queued && this.game.requireGameData().getOrderTypes().getCanBeQueued(orderId) == 0) {
            return ActionVerdict.NOT_QUEUEABLE;
        }

        return ActionVerdict.ALLOWED;
    }


    /**
     * Checks a unit for the explicit order command and the requested order: the refusals for every unit ({@link UnitCommands#checkCommandTarget}),
     * then the command's rules for the unit ({@link UnitCommands#checkExplicitOrder}). The command gives an order {@code orders.dat} does not let
     * queue without queueing it, so the queue flag is not checked.
     *
     * @param unit    the unit
     * @param orderId the requested order
     * @param owner   the command player
     * @param target  what the order is aimed at
     * @return {@link ActionVerdict#ALLOWED} if the command gives the unit an order for the requested one, else why not
     * @throws NullPointerException if the world was built without game data
     */
    private @NotNull ActionVerdict checkOrderCommand(@NotNull Unit unit, int orderId, int owner, @NotNull OrderTarget target) {
        UnitCommands commands = this.game.getUnitCommands();
        ActionVerdict verdict = commands.checkCommandTarget(orderId, target);

        return verdict != ActionVerdict.ALLOWED ? verdict : commands.checkExplicitOrder(unit, orderId, owner, target.getUnit());
    }
}
