package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrders;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTechnology;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that the engine order checks apply the refusals of the explicit order command and the rules of the command that carries a request.
 */
@RequiresInstallation
final class ScrOrderValidatorTest {
    /**
     * A coordinate inside the {@code 32} by {@code 32} tile map of the scenario.
     */
    private static final int INSIDE_COORDINATE = 500;
    /**
     * A coordinate past the right and bottom edges of the scenario's map.
     */
    private static final int OUTSIDE_COORDINATE = 2000;

    private static <C> @NotNull ScrCommandType<C> createCommandType(int id, @NotNull ReplayCommandCodec<C> codec) {
        return ScrCommandType.ofRequest(id, codec, ScrCommandType.Dispatch.SELECTION, (game, request, command) -> {
        });
    }


    @Test
    void check_should_refuse_an_own_unit_target_unless_the_order_may_target_its_unit() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType darkSwarm = ScrOrders.get(ScrOrderIds.CAST_DARK_SWARM);

            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(zergling), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(defiler), false));
            Assertions.assertNotSame(ActionVerdict.INVALID_TARGET,
                                     orders.checkOrder(preview, defiler, darkSwarm, OrderTarget.ofUnit(defiler), false));
        }
    }

    @Test
    void check_should_refuse_target_points_outside_the_map_and_excluded_orders() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType miningMinerals = ScrOrders.get(ScrOrderIds.MINING_MINERALS);

            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(INSIDE_COORDINATE, INSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(OUTSIDE_COORDINATE, INSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(INSIDE_COORDINATE, OUTSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  orders.checkOrder(preview, defiler, ScrOrders.get(ScrOrderIds.DIE), OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  orders.checkOrder(preview, defiler, miningMinerals, OrderTarget.ofUnit(zergling), false));
        }
    }

    @Test
    void check_should_apply_the_technology_use_script_the_nuke_launch_and_the_queueable_flag() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType nothing = ScrOrders.get(ScrOrderIds.NOTHING);
            OrderType lockdownOrder = ScrOrders.get(ScrOrderIds.CAST_LOCKDOWN);
            ActionVerdict lockdown = orders.checkOrder(preview, defiler, lockdownOrder, OrderTarget.ofUnit(zergling), false);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, lockdown.getReason());
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, defiler, nothing, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.checkOrder(preview, defiler, nothing, OrderTarget.NONE, true));

            defiler.setPrimaryOrder(ScrOrderIds.NUKE_LAUNCH);

            Assertions.assertSame(ActionVerdict.BUSY, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(zergling), false));
        }
    }

    @Test
    void check_should_give_a_unit_without_a_right_click_action_only_the_rally_recharge_and_pickup_orders() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_SPAWNING_POOL, ScrUnitIds.ZERG_ZERGLING);
            Unit spawningPool = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType stop = ScrOrders.get(ScrOrderIds.STOP);
            OrderType rallyPoint = ScrOrders.get(ScrOrderIds.RALLY_POINT_TILE);
            OrderTarget point = OrderTarget.ofPoint(INSIDE_COORDINATE, INSIDE_COORDINATE);

            Assertions.assertSame(ActionVerdict.UNSUPPORTED, orders.checkOrder(preview, spawningPool, stop, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, spawningPool, rallyPoint, point, false));
        }
    }

    @Test
    void check_should_apply_the_rules_of_the_native_command_that_carries_the_request() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            Unit defiler = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            Player player = game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER);
            Player otherPlayer = game.getEngineGame().getPlayer(TwoUnitGameScenario.OTHER_PLAYER);

            ScrCommandType<ReplayTargetCommand> orderCommandType = createCommandType(ReplayCommandIds.TARGETED_ORDER,
                                                                                     ReplayCommandCodecs.TARGETED_ORDER);
            ScrCommandType<ReplayValueCommand> stopCommandType = createCommandType(ReplayCommandIds.STOP, ReplayCommandCodecs.STOP);
            ScrCommandType<ReplayValueCommand> holdPositionCommandType = createCommandType(ReplayCommandIds.HOLD_POSITION,
                                                                                           ReplayCommandCodecs.HOLD_POSITION);
            ScrCommandType<ReplayValueCommand> returnCargoCommandType = createCommandType(ReplayCommandIds.RETURN_CARGO,
                                                                                          ReplayCommandCodecs.RETURN_CARGO);

            ActionRequest preview = ActionRequest.of(player).getPreview();
            ActionRequest orderPreview = ActionRequest.ofCommand(player, orderCommandType).getPreview();
            ActionRequest stopPreview = ActionRequest.ofCommand(player, stopCommandType).getPreview();
            ActionRequest otherStopPreview = ActionRequest.ofCommand(otherPlayer, stopCommandType).getPreview();
            ActionRequest holdPositionPreview = ActionRequest.ofCommand(player, holdPositionCommandType).getPreview();
            ActionRequest returnCargoPreview = ActionRequest.ofCommand(player, returnCargoCommandType).getPreview();

            OrderType nothing = ScrOrders.get(ScrOrderIds.NOTHING);
            OrderType stop = ScrOrders.get(ScrOrderIds.STOP);
            OrderType holdPosition = ScrOrders.get(ScrOrderIds.HOLD_POSITION);
            OrderType returnMinerals = ScrOrders.get(ScrOrderIds.RETURN_MINERALS);

            // The explicit order command gives an order that cannot be queued without queueing it.
            Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.checkOrder(preview, defiler, nothing, OrderTarget.NONE, true));
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(orderPreview, defiler, nothing, OrderTarget.NONE, true));

            // Hold Position and Return Cargo test the order they give the unit; a unit without load gets no return order.
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(holdPositionPreview, defiler, holdPosition, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, orders.checkOrder(returnCargoPreview, defiler, returnMinerals, OrderTarget.NONE, false));

            // The command player decides the owner test.
            Assertions.assertSame(ActionVerdict.NOT_OWNED, orders.checkOrder(otherStopPreview, defiler, stop, OrderTarget.NONE, false));

            defiler.setStatus(defiler.getStatus() & ~UnitStatusFlags.COMPLETED);

            // Stop runs no requirement script.
            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT,
                                  orders.checkOrder(preview, defiler, stop, OrderTarget.NONE, false).getReason());
            Assertions.assertSame(ActionVerdict.NOT_COMPLETE, orders.checkOrder(stopPreview, defiler, stop, OrderTarget.NONE, false));
        }
    }

    @Test
    void check_should_apply_the_rules_of_the_siege_and_burrow_commands() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            Unit defiler = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            Player player = game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER);
            Player otherPlayer = game.getEngineGame().getPlayer(TwoUnitGameScenario.OTHER_PLAYER);
            PlayerTechnology technology = game.getPlayerTable().requirePlayerTechnology();

            ScrCommandType<ReplayValueCommand> siegeCommandType = createCommandType(ReplayCommandIds.SIEGE, ReplayCommandCodecs.SIEGE);
            ScrCommandType<ReplayValueCommand> burrowCommandType = createCommandType(ReplayCommandIds.BURROW, ReplayCommandCodecs.BURROW);
            ScrCommandType<ReplayValueCommand> unburrowCommandType = createCommandType(ReplayCommandIds.UNBURROW, ReplayCommandCodecs.UNBURROW);

            ActionRequest siegePreview = ActionRequest.ofCommand(player, siegeCommandType).getPreview();
            ActionRequest burrowPreview = ActionRequest.ofCommand(player, burrowCommandType).getPreview();
            ActionRequest otherBurrowPreview = ActionRequest.ofCommand(otherPlayer, burrowCommandType).getPreview();
            ActionRequest unburrowPreview = ActionRequest.ofCommand(player, unburrowCommandType).getPreview();

            OrderType sieging = ScrOrders.get(ScrOrderIds.SIEGING);
            OrderType burrowing = ScrOrders.get(ScrOrderIds.BURROWING);
            OrderType unburrowing = ScrOrders.get(ScrOrderIds.UNBURROWING);

            // Siege Mode takes only a tank in Tank Mode.
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, orders.checkOrder(siegePreview, defiler, sieging, OrderTarget.NONE, false));

            // Burrow needs the research, then refuses a unit of another player and a unit that burrows already.
            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT,
                                  orders.checkOrder(burrowPreview, defiler, burrowing, OrderTarget.NONE, false).getReason());

            technology.setResearched(TwoUnitGameScenario.PLAYER, ScrTechIds.BURROWING, true);

            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(burrowPreview, defiler, burrowing, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.NOT_OWNED, orders.checkOrder(otherBurrowPreview, defiler, burrowing, OrderTarget.NONE, false));

            // Unburrow takes only a burrowing or burrowed unit.
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, orders.checkOrder(unburrowPreview, defiler, unburrowing, OrderTarget.NONE, false));

            defiler.setStatus(defiler.getStatus() | UnitStatusFlags.BURROWED);

            Assertions.assertSame(ActionVerdict.BUSY, orders.checkOrder(burrowPreview, defiler, burrowing, OrderTarget.NONE, false));
        }
    }

    @Test
    void check_should_refuse_a_lift_off_position_outside_the_map_before_the_building() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_BARRACKS, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit barracks = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            Player player = game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER);

            ScrCommandType<ReplayPositionCommand> liftOffCommandType = createCommandType(ReplayCommandIds.LIFT_OFF, ReplayCommandCodecs.LIFT_OFF);
            ActionRequest liftOffPreview = ActionRequest.ofCommand(player, liftOffCommandType).getPreview();
            OrderType liftOff = ScrOrders.get(ScrOrderIds.BUILDING_LIFTOFF);
            OrderTarget inside = OrderTarget.ofPoint(INSIDE_COORDINATE, INSIDE_COORDINATE);
            OrderTarget outside = OrderTarget.ofPoint(OUTSIDE_COORDINATE, INSIDE_COORDINATE);

            // A new native unit has an empty build queue.
            barracks.setBuildQueueUnitType(barracks.getBuildQueueIndex(), ScrUnitIds.NONE);

            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(liftOffPreview, barracks, liftOff, inside, false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, orders.checkOrder(liftOffPreview, barracks, liftOff, outside, false));

            // The position is refused before the unit is tested.
            Assertions.assertNotSame(ActionVerdict.ALLOWED, orders.checkOrder(liftOffPreview, zergling, liftOff, inside, false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, orders.checkOrder(liftOffPreview, zergling, liftOff, outside, false));
        }
    }
}
