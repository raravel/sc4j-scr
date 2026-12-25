package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitTraits;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UnitsDat;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ArrayDatColumn;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.presentation.CommandErrorEvents;
import org.fogofwarlabs.sc4j.scr.game.production.PlacementResult;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMapScenario;
import org.fogofwarlabs.sc4j.scr.game.test.CampaignMissionScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;

/**
 * Checks the unit creation of the trigger actions, the trigger building sites of campaign missions, the creation position search and the
 * building-flight exclusion of Move Unit for types past {@code units.dat}.
 */
@RequiresInstallation
final class TriggerUnitActionsTest {
    /**
     * The X position of a created Marine in the running game.
     */
    private static final int MARINE_X = 3560;
    /**
     * The Y position of a created Marine in the running game.
     */
    private static final int MARINE_Y = 2160;

    /**
     * The divisor from a placement box extent to the distance between its edge and its center.
     */
    private static final int POSITION_CENTER_DIVISOR = 2;

    /**
     * The tiles around a Hatchery site that must be inside the map and free of creep before the creation: the reach of a
     * full creep fill.
     */
    private static final int CREEP_FREE_TILES = 10;
    /**
     * The horizontal tile distance from the Hatchery center that a full creep fill reaches but the creep under the building
     * does not.
     */
    private static final int OUTSIDE_FOOTPRINT_TILES = 6;

    /**
     * The value of the building power refresh gate after a refresh request.
     */
    private static final int POWER_REFRESH_REQUESTED = 1;
    /**
     * The owner of a created add-on type without the building flag: the neutral player.
     */
    private static final int NEUTRAL_PLAYER = 11;

    /**
     * The campaign mission whose first trigger creates a Terran base for the human player in frame 1, on tiles the player has not explored.
     */
    private static final @NotNull String PROTOSS_TEN_MISSION = "protoss-10";
    /**
     * The frames stepped in Protoss 10, past the frame of its first trigger.
     */
    private static final int PROTOSS_TEN_FRAMES = 3;
    /**
     * The Supply Depots and the Bunkers the first trigger of Protoss 10 creates; it creates one building of each other type.
     */
    private static final int PROTOSS_TEN_SUPPLY_DEPOTS = 3;
    private static final int PROTOSS_TEN_BUNKERS = 2;
    /**
     * The campaign mission whose trigger creates Terran Beacons for the human player on tiles the player has not explored.
     */
    private static final @NotNull String BROOD_WAR_TERRAN_TWO_MISSION = "bw-terran-2";
    /**
     * The frames stepped in Brood War Terran 2, past the frame of its first Terran Beacon trigger.
     */
    private static final int BROOD_WAR_TERRAN_TWO_FRAMES = 600;
    /**
     * The Terran Beacons the first Terran Beacon trigger of Brood War Terran 2 creates.
     */
    private static final int BROOD_WAR_TERRAN_TWO_BEACONS = 3;


    /**
     * Finds the first open Hatchery site, in row order, whose surroundings are inside the map and have no creep.
     *
     * @param game the running game
     * @return the site center X and Y
     * @throws NullPointerException if the game was built without game data
     */
    private static int @NotNull [] findHatcherySite(@NotNull Game game) {
        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        GameMap map = game.getMap();
        int type = ScrUnitIds.ZERG_HATCHERY;
        int halfWidth = units.getPlacementWidth(type) / POSITION_CENTER_DIVISOR;
        int halfHeight = units.getPlacementHeight(type) / POSITION_CENTER_DIVISOR;
        int endTileX = map.getWidth() - CREEP_FREE_TILES - units.getPlacementWidth(type) / TerrainTileset.TILE_SIZE;
        int endTileY = map.getHeight() - CREEP_FREE_TILES - units.getPlacementHeight(type) / TerrainTileset.TILE_SIZE;

        for (int tileY = CREEP_FREE_TILES; tileY < endTileY; tileY++) {
            for (int tileX = CREEP_FREE_TILES; tileX < endTileX; tileX++) {
                int positionX = tileX * TerrainTileset.TILE_SIZE + halfWidth;
                int positionY = tileY * TerrainTileset.TILE_SIZE + halfHeight;

                if (game.getUnitPlacement().evaluateTriggerSite(RunningGameScenario.HUMAN, type, tileX, tileY) == PlacementResult.VALID &&
                    !hasCreepAround(map, positionX / TerrainTileset.TILE_SIZE, positionY / TerrainTileset.TILE_SIZE)) {
                    return new int[]{positionX, positionY};
                }
            }
        }

        return Assertions.fail("The running game has an open Hatchery site.");
    }

    private static boolean hasCreepAround(@NotNull GameMap map, int tileX, int tileY) {
        for (int row = tileY - CREEP_FREE_TILES; row <= tileY + CREEP_FREE_TILES; row++) {
            for (int column = tileX - CREEP_FREE_TILES; column <= tileX + CREEP_FREE_TILES; column++) {
                if (hasCreep(map, column, row)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean hasCreep(@NotNull GameMap map, int tileX, int tileY) {
        return TerrainTileset.isCreepTile(map.getTileId(tileX, tileY));
    }

    /**
     * Steps a started campaign mission frame by frame with the interface inputs a player gives: Center View completes at once and each
     * transmission completes when its duration has passed at Fastest.
     *
     * @param game   the live game of the mission
     * @param live   the started runtime of the mission
     * @param frames the number of frames
     * @return the number of error-message events raised while stepping
     */
    private static int stepWithPlayerInput(@NotNull LiveGame game, @NotNull ReplayRuntime live, int frames) {
        Game state = live.getGame();
        ScrTriggerContext triggers = state.getTriggerContext();

        Assertions.assertNotNull(triggers);

        CommandErrorEvents errors = state.getInterfaceLink().getCommandErrorEvents();
        int transmissionEnd = -1;
        int errorMessages = 0;

        for (int frame = 0; frame < frames; frame++) {
            CampaignMissionScenario.exchangeTurnsAndStep(game, live, 1);

            for (int index = 0; index < errors.getCount(); index++) {
                if (errors.get(index).getSound() == CommandErrorEvents.Sound.ERROR_MESSAGE) {
                    errorMessages++;
                }
            }

            TriggerEvents events = triggers.getEvents();

            for (int event = 0; event < events.getCount(); event++) {
                if (events.getKind(event) == TriggerEvents.CENTER_VIEW) {
                    triggers.completeCenterView();
                }

                if (events.getKind(event) == TriggerEvents.TRANSMISSION) {
                    transmissionEnd = frame + events.getFourth(event) / GameSpeed.FASTEST_DURATION + 1;
                }
            }

            if (frame == transmissionEnd) {
                triggers.completeTransmission();
            }
        }

        return errorMessages;
    }

    private static int countUnits(@NotNull Game game, int owner, int unitType) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        int count = 0;

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == owner && pool.getUnit(index).getUnitId() == unitType) {
                count++;
            }
        }

        return count;
    }


    @ParameterizedTest
    @ValueSource(ints = {ScrOrderIds.BUILDING_LAND, ScrOrderIds.BUILDING_LIFTOFF})
    void accepts_move_unit_should_keep_a_type_past_units_dat_during_building_flight(int order) throws IOException {
        int[] flags = new int[UnitsDat.UNIT_COUNT];
        ScrUnitTypeView units = new ScrUnitTypeView(column -> new ArrayDatColumn(flags), ScrUnitTraits.createColumns(), UnitsDat.REQUIREMENT_INDEX,
                                                    (column, index) -> UnitTypeFlags.BUILDING);

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameMap map = new GameMap(1, 1, 0, new int[1]);

            GameMapScenario.setOverlays(map, new int[1]);

            Game game = Game.create(gameData, map, 0);
            Unit unit = SpriteScenario.createUnitWithSprite(1, 0, 0, 0, 0);

            unit.setUnitId(ScrUnitIds.NONE);
            unit.setPrimaryOrder(order);

            Assertions.assertTrue(game.getTriggerUnitActions().acceptsMoveUnit(new ScrTriggerContext(), units, gameData.getTerrainTileset(0),
                                                                               unit, 0, TriggerUnitGroups.ANY_UNIT, 0));
        }
    }

    @Test
    void find_create_position_should_give_the_position_create_unit_places_the_unit_at() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                TriggerUnitActions actions = game.getTriggerUnitActions();
                int[] position = new int[UnitPositioning.POSITION_COORDINATES];

                Assertions.assertNotNull(actions.createUnit(ScrUnitIds.TERRAN_MARINE, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN,
                                                            RunningGameScenario.INSTRUCTION_LIMIT));

                long hash = game.getEngineGame().computeStateHash();

                Assertions.assertTrue(actions.findCreatePosition(ScrUnitIds.TERRAN_MARINE, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN, position));
                Assertions.assertEquals(hash, game.getEngineGame().computeStateHash(), "the search changes no game state");

                Unit second = actions.createUnit(ScrUnitIds.TERRAN_MARINE, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN,
                                                 RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNotNull(second);
                Assertions.assertTrue(position[UnitPositioning.X_INDEX] != MARINE_X || position[UnitPositioning.Y_INDEX] != MARINE_Y,
                                      "the first Marine blocks the requested position");
                Assertions.assertEquals(position[UnitPositioning.X_INDEX], second.getPositionX());
                Assertions.assertEquals(position[UnitPositioning.Y_INDEX], second.getPositionY());
                Assertions.assertFalse(actions.findCreatePosition(ScrUnitIds.SPECIAL_FLOOR_GUN_TRAP, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN,
                                                                  position), "a type without the unit listing flag is not created");
            });
        }
    }

    @Test
    void create_unit_without_failure_messages_should_fail_without_the_placement_warning() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                int[] site = findHatcherySite(game);
                CommandErrorEvents errors = game.getInterfaceLink().getCommandErrorEvents();

                Assertions.assertNotNull(game.getTriggerUnitActions().createUnit(ScrUnitIds.ZERG_HATCHERY, site[0], site[1], RunningGameScenario.HUMAN,
                                                                                 RunningGameScenario.INSTRUCTION_LIMIT));

                int errorCount = errors.getCount();

                Assertions.assertNull(game.getTriggerUnitActions().createUnit(ScrUnitIds.ZERG_HATCHERY, site[0], site[1], RunningGameScenario.HUMAN,
                                                                              false, RunningGameScenario.INSTRUCTION_LIMIT));
                Assertions.assertEquals(errorCount, errors.getCount(), "a quiet failure raises no error message");

                Assertions.assertNull(game.getTriggerUnitActions().createUnit(ScrUnitIds.ZERG_HATCHERY, site[0], site[1], RunningGameScenario.HUMAN,
                                                                              RunningGameScenario.INSTRUCTION_LIMIT));
                Assertions.assertEquals(errorCount + 1, errors.getCount(), "Create Unit shows the placement warning");
            });
        }
    }

    @Test
    void create_unit_should_spread_creep_only_under_a_created_hatchery() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                int[] site = findHatcherySite(game);
                int tileX = site[0] / TerrainTileset.TILE_SIZE;
                int tileY = site[1] / TerrainTileset.TILE_SIZE;
                Unit hatchery = game.getTriggerUnitActions().createUnit(ScrUnitIds.ZERG_HATCHERY, site[0], site[1], RunningGameScenario.HUMAN,
                                                                        RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNotNull(hatchery);
                Assertions.assertTrue(hasCreep(game.getMap(), tileX, tileY));
                Assertions.assertFalse(hasCreep(game.getMap(), tileX - OUTSIDE_FOOTPRINT_TILES, tileY));
                Assertions.assertFalse(hasCreep(game.getMap(), tileX + OUTSIDE_FOOTPRINT_TILES, tileY));
            });
        }
    }

    @Test
    void create_unit_should_give_a_created_add_on_type_without_the_building_flag_to_the_neutral_player() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                GameData gameData = game.requireGameData();
                int marine = ScrUnitIds.TERRAN_MARINE;

                gameData.getUnits().set(UnitsDat.FLAGS, marine, gameData.getUnitTypes().getFlags(marine) | UnitTypeFlags.ADDON);

                Unit created = game.getTriggerUnitActions().createUnit(marine, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN,
                                                                       RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNotNull(created);
                Assertions.assertEquals(NEUTRAL_PLAYER, created.getOwnerIndex());
            });
        }
    }

    @Test
    void create_unit_should_request_the_building_power_refresh_for_a_created_unit_that_is_no_building() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();

                game.setBuildingPowerRefresh(0);

                Unit created = game.getTriggerUnitActions().createUnit(ScrUnitIds.TERRAN_MARINE, MARINE_X, MARINE_Y, RunningGameScenario.HUMAN,
                                                                       RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNotNull(created);
                Assertions.assertEquals(POWER_REFRESH_REQUESTED, game.getBuildingPowerRefresh());
            });
        }
    }

    @Test
    void create_unit_should_create_the_terran_base_of_protoss_ten_on_unexplored_tiles() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), PROTOSS_TEN_MISSION, false, (game, live) -> {
            Game state = live.getGame();
            int human = game.getLocalPlayer();

            Assertions.assertEquals(0, stepWithPlayerInput(game, live, PROTOSS_TEN_FRAMES), "no building site fails");
            Assertions.assertEquals(1, countUnits(state, human, ScrUnitIds.TERRAN_COMMAND_CENTER));
            Assertions.assertEquals(PROTOSS_TEN_SUPPLY_DEPOTS, countUnits(state, human, ScrUnitIds.TERRAN_SUPPLY_DEPOT));
            Assertions.assertEquals(1, countUnits(state, human, ScrUnitIds.TERRAN_BARRACKS));
            Assertions.assertEquals(PROTOSS_TEN_BUNKERS, countUnits(state, human, ScrUnitIds.TERRAN_BUNKER));
            Assertions.assertEquals(1, countUnits(state, human, ScrUnitIds.TERRAN_ENGINEERING_BAY));
            Assertions.assertEquals(1, countUnits(state, human, ScrUnitIds.TERRAN_MISSILE_TURRET));
        });
    }

    @Test
    void create_unit_should_create_the_terran_beacons_of_brood_war_terran_two_on_unexplored_tiles() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), BROOD_WAR_TERRAN_TWO_MISSION, true, (game, live) -> {
            Game state = live.getGame();
            int human = game.getLocalPlayer();
            int beacons = countUnits(state, human, ScrUnitIds.SPECIAL_TERRAN_BEACON);

            Assertions.assertEquals(0, stepWithPlayerInput(game, live, BROOD_WAR_TERRAN_TWO_FRAMES), "no building site fails");
            Assertions.assertEquals(beacons + BROOD_WAR_TERRAN_TWO_BEACONS, countUnits(state, human, ScrUnitIds.SPECIAL_TERRAN_BEACON));
        });
    }
}
