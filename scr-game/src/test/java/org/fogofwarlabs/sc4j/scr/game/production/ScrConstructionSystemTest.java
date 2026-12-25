package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.production.AttachedFootprint;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.replay.NativeCommandScenario;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the construction checks, construction orders, construction state and cancel routing of the SC:R construction system.
 */
@RequiresInstallation
final class ScrConstructionSystemTest {
    /**
     * Minerals and gas enough for any building.
     */
    private static final int RICH_AMOUNT = 1000;

    /**
     * A coordinate inside the {@code 32} by {@code 32} tile map of the scenario.
     */
    private static final int INSIDE_COORDINATE = 500;
    /**
     * A coordinate past the right and bottom edges of the scenario's map.
     */
    private static final int OUTSIDE_COORDINATE = 2000;

    /**
     * The remaining build time of the building under construction.
     */
    private static final int REMAINING_TIME = 100;

    /**
     * The first tile, on both axes, of the Factory's footprint in the add-on checks.
     */
    private static final int FACTORY_TILE = 4;
    /**
     * The divisor of a placement box size that gives the distance from the box's center to its first edge.
     */
    private static final int CENTER_DIVISOR = 2;
    /**
     * The first tile of the Factory's footprint in the running game: a free site, with a free add-on site, that the human player explored above its
     * Command Center.
     */
    private static final int RUNNING_FACTORY_TILE_X = 8;
    private static final int RUNNING_FACTORY_TILE_Y = 64;
    /**
     * The most frames the running game runs until the Factory places its add-on.
     */
    private static final int PLACEMENT_FRAMES = 30;

    /**
     * The recorded slot of the cancel commands.
     */
    private static final int CANCEL_SLOT = 0;

    /**
     * Empties the build queue of a scenario unit, as a new native unit has it.
     *
     * @param unit the unit
     */
    private static void emptyBuildQueue(@NotNull Unit unit) {
        for (int slot = 0; slot < Unit.BUILD_QUEUE_SLOTS; slot++) {
            unit.setBuildQueueUnitType(slot, ScrUnitIds.NONE);
        }
    }

    /**
     * Creates the game of the add-on checks: a Factory of the first player at {@link TwoUnitGameScenario#CASTER_INDEX}, its footprint starting at
     * {@link #FACTORY_TILE} and its build queue empty, and a Zergling at {@link TwoUnitGameScenario#TARGET_INDEX}.
     *
     * @param data the installed game data
     * @return the created game
     */
    private static @NotNull Game createFactoryGame(@NotNull GameData data) {
        ScrUnitTypeView units = data.getUnitTypes();
        int factoryX = FACTORY_TILE * TerrainTileset.TILE_SIZE + units.getPlacementWidth(ScrUnitIds.TERRAN_FACTORY) / CENTER_DIVISOR;
        int factoryY = FACTORY_TILE * TerrainTileset.TILE_SIZE + units.getPlacementHeight(ScrUnitIds.TERRAN_FACTORY) / CENTER_DIVISOR;
        Game game = TwoUnitGameScenario.createGame(data);

        TwoUnitGameScenario.initializeUnit(game, TwoUnitGameScenario.CASTER_INDEX, ScrUnitIds.TERRAN_FACTORY, factoryX, factoryY,
                                           ScrOrderIds.PLAYER_GUARD);
        TwoUnitGameScenario.initializeUnit(game, TwoUnitGameScenario.TARGET_INDEX, ScrUnitIds.ZERG_ZERGLING, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                           ScrOrderIds.PLAYER_GUARD);
        emptyBuildQueue(game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX));

        return game;
    }


    @Test
    void check_construction_should_apply_the_tests_of_the_native_build_command() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER));

            emptyBuildQueue(drone);

            Assertions.assertInstanceOf(ScrConstructionSystem.class, construction);
            Assertions.assertInstanceOf(ScrPlacementRules.class, construction.getPlacementRules());
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(zergling, ScrUnits.ZERG_HATCHERY));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(drone, ScrUnits.TERRAN_MACHINE_SHOP));
            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_SPAWNING_POOL).getReason());
            Assertions.assertSame(ScrResources.MINERALS, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY).getResourceKind());

            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);

            Assertions.assertSame(ActionVerdict.ALLOWED, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, OUTSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, OUTSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, zergling.getPositionX(), zergling.getPositionY()));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  construction.orderConstruction(request, zergling, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));

            drone.setPrimaryOrder(ScrOrderIds.DRONE_BUILD);

            Assertions.assertSame(ActionVerdict.BUSY, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY));
        }
    }

    @Test
    void order_construction_should_only_check_when_the_request_is_a_preview_with_or_without_a_requested_order() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType startBuild = ScrOrders.get(ScrOrderIds.DRONE_START_BUILD);

            emptyBuildQueue(drone);
            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);

            int primaryOrder = drone.getPrimaryOrder();

            Assertions.assertTrue(construction.isSiteCheckedOnOrder());
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY,
                                                                 zergling.getPositionX(), zergling.getPositionY()));
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 startBuild));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY,
                                                                 zergling.getPositionX(), zergling.getPositionY(), startBuild));
            Assertions.assertEquals(primaryOrder, drone.getPrimaryOrder());
            Assertions.assertEquals(ScrUnitIds.NONE, drone.getBuildQueueUnitType(0));
            Assertions.assertEquals(RICH_AMOUNT, player.getMinerals());
        }
    }

    @Test
    void order_construction_should_take_a_requested_order_without_command_only_as_the_worker_build_order() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            Unit drone = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER));
            OrderType startBuild = ScrOrders.get(ScrOrderIds.DRONE_START_BUILD);

            emptyBuildQueue(drone);

            int primaryOrder = drone.getPrimaryOrder();

            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  construction.orderConstruction(request, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 ScrOrders.get(ScrOrderIds.PLACE_BUILDING)),
                                  "the build order of another worker");
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  construction.orderConstruction(request, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 ScrOrders.get(ScrOrderIds.MOVE)),
                                  "an order that is no construction order");
            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT,
                                  construction.orderConstruction(request, drone, ScrUnits.ZERG_SPAWNING_POOL, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 startBuild).getReason());
            Assertions.assertSame(ScrResources.MINERALS,
                                  construction.orderConstruction(request, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 startBuild).getResourceKind());
            Assertions.assertEquals(primaryOrder, drone.getPrimaryOrder());
            Assertions.assertEquals(ScrUnitIds.NONE, drone.getBuildQueueUnitType(0));

            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);
            game.setFrame(GameFrameScenario.createFrame(game, data));

            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(request, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE,
                                                                 startBuild));
            Assertions.assertEquals(ScrOrderIds.DRONE_START_BUILD, drone.getPrimaryOrder());
            Assertions.assertSame(ScrUnits.ZERG_HATCHERY, construction.getConstructionType(drone));
        }
    }

    @Test
    void check_construction_should_check_an_add_on_and_the_site_of_its_building_as_the_native_build_command() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = createFactoryGame(data);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit factory = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            AttachedFootprint attached = construction.getPlacementRules().findAttachedFootprint(factory, ScrUnits.TERRAN_MACHINE_SHOP);

            Assertions.assertNotNull(attached);

            int addonX = factory.getPositionX() - attached.getOffsetX();
            int addonY = factory.getPositionY() - attached.getOffsetY();
            int primaryOrder = factory.getPrimaryOrder();

            Assertions.assertSame(ScrResources.MINERALS, construction.checkConstruction(factory, ScrUnits.TERRAN_MACHINE_SHOP).getResourceKind());

            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);

            Assertions.assertSame(ActionVerdict.ALLOWED, construction.checkConstruction(factory, ScrUnits.TERRAN_MACHINE_SHOP));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(factory, ScrUnits.TERRAN_SUPPLY_DEPOT));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(zergling, ScrUnits.TERRAN_MACHINE_SHOP));
            Assertions.assertSame(ActionVerdict.ALLOWED, construction.checkConstruction(factory, ScrUnits.TERRAN_MACHINE_SHOP, addonX, addonY));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.checkConstruction(factory, ScrUnits.TERRAN_MACHINE_SHOP,
                                                                 zergling.getPositionX() - attached.getOffsetX(),
                                                                 zergling.getPositionY() - attached.getOffsetY()),
                                  "the Zergling under the factory's footprint");
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  construction.checkConstruction(factory, ScrUnits.TERRAN_MACHINE_SHOP, OUTSIDE_COORDINATE, addonY));
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(preview, factory, ScrUnits.TERRAN_MACHINE_SHOP, addonX, addonY));
            Assertions.assertEquals(primaryOrder, factory.getPrimaryOrder());
            Assertions.assertEquals(RICH_AMOUNT, player.getMinerals());
        }
    }

    @Test
    void order_construction_should_order_place_add_on_at_the_center_of_the_building_footprint() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = createFactoryGame(data);
            Unit factory = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER));
            AttachedFootprint attached = construction.getPlacementRules().findAttachedFootprint(factory, ScrUnits.TERRAN_MACHINE_SHOP);

            Assertions.assertNotNull(attached);

            int factoryX = factory.getPositionX();
            int factoryY = factory.getPositionY();
            int addonX = factoryX - attached.getOffsetX();
            int addonY = factoryY - attached.getOffsetY();

            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);
            game.setFrame(GameFrameScenario.createFrame(game, data));

            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(request, factory, ScrUnits.TERRAN_MACHINE_SHOP, addonX, addonY));
            Assertions.assertEquals(ScrOrderIds.PLACE_ADDON, factory.getPrimaryOrder());
            Assertions.assertEquals(factoryX, factory.getOrderTargetX(), "the order goes to the center of the factory's footprint");
            Assertions.assertEquals(factoryY, factory.getOrderTargetY());
            Assertions.assertSame(ScrUnits.TERRAN_MACHINE_SHOP, construction.getConstructionType(factory));
            Assertions.assertEquals(RICH_AMOUNT, player.getMinerals(), "the cost is spent when the add-on is placed");
        }
    }

    @Test
    void order_construction_should_have_the_building_place_its_add_on_when_the_frames_run() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Game game = runtime.getGame();
            ScrUnitTypeView units = data.getUnitTypes();
            int factoryX = RUNNING_FACTORY_TILE_X * TerrainTileset.TILE_SIZE + units.getPlacementWidth(ScrUnitIds.TERRAN_FACTORY) / CENTER_DIVISOR;
            int factoryY = RUNNING_FACTORY_TILE_Y * TerrainTileset.TILE_SIZE + units.getPlacementHeight(ScrUnitIds.TERRAN_FACTORY) / CENTER_DIVISOR;
            Unit[] created = new Unit[1];

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                created[0] = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_FACTORY, factoryX, factoryY, RunningGameScenario.HUMAN);
            });

            Unit factory = created[0];
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(RunningGameScenario.HUMAN);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(RunningGameScenario.HUMAN));
            AttachedFootprint attached = construction.getPlacementRules().findAttachedFootprint(factory, ScrUnits.TERRAN_MACHINE_SHOP);
            ActionVerdict[] verdict = new ActionVerdict[1];

            Assertions.assertNotNull(attached);
            Assertions.assertEquals(factoryX, factory.getPositionX());
            Assertions.assertEquals(factoryY, factory.getPositionY());

            int addonX = factoryX - attached.getOffsetX();
            int addonY = factoryY - attached.getOffsetY();

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                player.setMinerals(RICH_AMOUNT);
                player.setGas(RICH_AMOUNT);
                verdict[0] = construction.orderConstruction(request, factory, ScrUnits.TERRAN_MACHINE_SHOP, addonX, addonY);
            });

            Assertions.assertSame(ActionVerdict.ALLOWED, verdict[0]);
            Assertions.assertEquals(ScrOrderIds.PLACE_ADDON, factory.getPrimaryOrder());

            for (int frame = 0; frame < PLACEMENT_FRAMES && factory.getSecondaryOrder() != ScrOrderIds.BUILD_ADDON; frame++) {
                Assertions.assertTrue(runtime.step(0));
            }

            Unit addon = factory.getCurrentBuildUnit();

            Assertions.assertEquals(ScrOrderIds.BUILD_ADDON, factory.getSecondaryOrder(), "the Factory places its add-on");
            Assertions.assertNotNull(addon);
            Assertions.assertEquals(ScrUnitIds.TERRAN_MACHINE_SHOP, addon.getUnitId());
            Assertions.assertEquals(addonX, addon.getPositionX());
            Assertions.assertEquals(addonY, addon.getPositionY());
            Assertions.assertEquals(0, addon.getStatus() & UnitStatusFlags.COMPLETED);
            Assertions.assertSame(addon, construction.getConstructedBuilding(factory));
            Assertions.assertSame(ScrUnits.TERRAN_MACHINE_SHOP, construction.getConstructionType(factory));
            Assertions.assertEquals(RICH_AMOUNT - units.getGasCost(ScrUnitIds.TERRAN_MACHINE_SHOP), player.getGas(),
                                    "the cost is spent when the add-on is placed");
        }
    }

    @Test
    void get_construction_type_should_read_the_add_on_order_and_the_add_on_under_construction() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_FACTORY, ScrUnitIds.ZERG_ZERGLING, ScrUnitIds.TERRAN_MACHINE_SHOP);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit factory = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit machineShop = pool.getUnit(TwoUnitGameScenario.THIRD_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);

            Assertions.assertNull(construction.getConstructionType(factory));

            factory.setPrimaryOrder(ScrOrderIds.PLACE_ADDON);
            factory.setAddonBuildType(ScrUnitIds.TERRAN_MACHINE_SHOP);

            Assertions.assertSame(ScrUnits.TERRAN_MACHINE_SHOP, construction.getConstructionType(factory));
            Assertions.assertNull(construction.getConstructedBuilding(factory));

            factory.setPrimaryOrder(ScrOrderIds.PLAYER_GUARD);
            factory.setSecondaryOrder(ScrOrderIds.BUILD_ADDON);
            factory.setCurrentBuildUnit(machineShop);

            Assertions.assertSame(ScrUnits.TERRAN_MACHINE_SHOP, construction.getConstructionType(factory));
            Assertions.assertSame(machineShop, construction.getConstructedBuilding(factory));
        }
    }

    @Test
    void get_construction_type_should_read_the_queued_type_and_the_constructed_building() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_SCV, ScrUnitIds.TERRAN_SUPPLY_DEPOT);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit scv = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit depot = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);

            Assertions.assertNull(construction.getConstructionType(scv));
            Assertions.assertNull(construction.getConstructedBuilding(scv));

            scv.setPrimaryOrder(ScrOrderIds.PLACE_BUILDING);
            scv.setBuildQueueUnitType(scv.getBuildQueueIndex(), ScrUnitIds.TERRAN_SUPPLY_DEPOT);

            Assertions.assertSame(ScrUnits.TERRAN_SUPPLY_DEPOT, construction.getConstructionType(scv));
            Assertions.assertNull(construction.getConstructedBuilding(scv));

            scv.setPrimaryOrder(ScrOrderIds.CONSTRUCTING_BUILDING);
            scv.setOrderTargetUnit(depot);

            Assertions.assertSame(ScrUnits.TERRAN_SUPPLY_DEPOT, construction.getConstructionType(scv));
            Assertions.assertSame(depot, construction.getConstructedBuilding(scv));
        }
    }

    @Test
    void get_construction_remaining_time_should_count_only_buildings_under_construction() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_SCV, ScrUnitIds.TERRAN_SUPPLY_DEPOT);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit scv = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit depot = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);

            depot.setRemainingBuildTime(REMAINING_TIME);

            Assertions.assertEquals(0, construction.getConstructionRemainingTime(depot));
            Assertions.assertEquals(0, construction.getConstructionTotalTime(depot));
            Assertions.assertFalse(construction.cancelConstruction(depot));

            depot.setStatus(depot.getStatus() & ~UnitStatusFlags.COMPLETED);
            scv.setStatus(scv.getStatus() & ~UnitStatusFlags.COMPLETED);

            Assertions.assertEquals(REMAINING_TIME, construction.getConstructionRemainingTime(depot));
            Assertions.assertEquals(data.getUnitTypes().getBuildTime(ScrUnitIds.TERRAN_SUPPLY_DEPOT), construction.getConstructionTotalTime(depot));
            Assertions.assertEquals(0, construction.getConstructionTotalTime(scv));
            Assertions.assertFalse(construction.cancelConstruction(scv));
        }
    }

    @Test
    void cancel_should_route_the_native_cancel_commands_by_the_completed_status_of_the_building() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_HATCHERY, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit hatchery = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            PlayerActions actions = game.getEngineGame().getPlayerActions();
            ActionRequest otherRequest = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.OTHER_PLAYER, ReplayCommandIds.CANCEL_BUILD);
            ActionRequest cancelBuild = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.CANCEL_BUILD);
            ActionRequest cancelMorph = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.CANCEL_MORPH);
            ActionRequest cancelTrain = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.CANCEL_TRAIN);

            UnitPoolScenario.commitInitializedUnits(pool, TwoUnitGameScenario.TARGET_INDEX);
            game.setFrame(GameFrameScenario.createFrame(game, data));

            Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancel(otherRequest, hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancel(cancelBuild.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancel(cancelBuild, hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancel(cancelMorph.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancel(cancelMorph, hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.cancel(cancelTrain.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.cancel(cancelTrain, hatchery, CANCEL_SLOT));
            Assertions.assertEquals(ScrUnitIds.ZERG_HATCHERY, hatchery.getUnitId());
            Assertions.assertNotEquals(ScrOrderIds.DIE, hatchery.getPrimaryOrder());

            hatchery.setStatus(hatchery.getStatus() & ~UnitStatusFlags.COMPLETED);

            Assertions.assertSame(ActionVerdict.NOT_COMPLETE, actions.cancel(cancelTrain.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.NOT_COMPLETE, actions.cancel(cancelTrain, hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancel(cancelBuild.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancel(cancelMorph.getPreview(), hatchery, CANCEL_SLOT));
            Assertions.assertEquals(ScrUnitIds.ZERG_HATCHERY, hatchery.getUnitId());
            Assertions.assertNotEquals(ScrOrderIds.DIE, hatchery.getPrimaryOrder());
        }
    }

    @Test
    void is_near_site_should_measure_from_the_worker_to_the_snapped_footprint() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            Unit drone = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            int width = data.getUnitTypes().getPlacementWidth(ScrUnitIds.ZERG_HATCHERY);
            int farX = drone.getPositionX() + INSIDE_COORDINATE;
            int distance = ScrPlacementRules.toFootprintTile(farX, width) * TerrainTileset.TILE_SIZE - drone.getPositionX();

            Assertions.assertTrue(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, drone.getPositionX(), drone.getPositionY(), 0));
            Assertions.assertFalse(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, farX, drone.getPositionY(), distance - 1));
            Assertions.assertTrue(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, farX, drone.getPositionY(), distance));
        }
    }
}
