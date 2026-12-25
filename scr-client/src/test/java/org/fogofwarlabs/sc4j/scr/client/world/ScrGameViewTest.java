package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.scr.client.ClientReplayScenario;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSessionScenario;
import org.fogofwarlabs.sc4j.scr.client.ui.input.PlacementPreview;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.production.PlacementResult;
import org.fogofwarlabs.sc4j.scr.game.production.ScrPlacementRules;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Verifies that the SC:R game view reports the units, players, visibility, resources, terrain tiles and placement rules of the game it shows.
 */
@RequiresInstallation
final class ScrGameViewTest {
    private static final int FRAME = 6000;
    private static final int PLAYER = 0;

    private static final int BLUE_COLOR_INDEX = 1;
    private static final int BLUE = 0x0C48CC;

    /**
     * The installed melee map of the placement checks.
     */
    private static final @NotNull String MAP = "(2)Bottleneck.scm";
    private static final int START_SLOT = 0;
    private static final int FRAMES = 2;

    private static final int CENTER_DIVISOR = 2;
    /**
     * The distance of the preview's pointer from the corner of the footprint's first tile.
     */
    private static final int TILE_INSET = 4;

    /**
     * Starts a melee game of a Terran local player against a Zerg computer player on Bottleneck and runs its first frames.
     *
     * @return the started client session, which the caller closes
     * @throws IOException if the game cannot be started
     */
    private static @NotNull ClientSession startMelee() throws IOException {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP);
        MeleeGameSetup setup = MeleeGameSetup.load(map, "tester", "terran", "zerg", START_SLOT, GameSpeed.FASTEST);
        ClientSession session = ClientSession.startMelee(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), map, setup,
                                                         ClientSessionScenario.GAME_SEED, null);

        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.startReplay();

        for (int frame = 0; frame < FRAMES; frame++) {
            session.stepFrame(false);
        }

        return session;
    }

    /**
     * Reads every tile ID of a game's map through the tile reader of its view and checks it against the map.
     *
     * @param game the game
     * @param view the view of the game
     */
    private static void checkTileReader(@NotNull Game game, @NotNull ScrGameView view) {
        IntUnaryOperator reader = view.createTileReader();
        int[] expected = new int[game.getMap().getWidth() * game.getMap().getHeight()];
        int[] actual = new int[expected.length];

        for (int tile = 0; tile < expected.length; tile++) {
            expected[tile] = game.getMap().getTileId(tile);
            actual[tile]   = reader.applyAsInt(tile);
        }

        Assertions.assertArrayEquals(expected, actual);
    }

    /**
     * Judges a Barracks site with the view's placement rules and with the placement preview, and checks that both agree on the site and on each
     * cell of its footprint.
     *
     * @param game   the game
     * @param view   the view of the game
     * @param player the player who places the Barracks
     * @param tileX  the column of the footprint's first tile
     * @param tileY  the row of the footprint's first tile
     * @return the preview's code of the site
     */
    private static int checkAgainstPreview(@NotNull Game game, @NotNull ScrGameView view, int player, int tileX, int tileY) {
        ScrUnitTypeView units = view.requireGameData().getUnitTypes();
        PlacementRules rules = view.findPlacementRules();
        Player viewer = game.getEngineGame().getPlayer(player);
        int type = ScrUnitIds.TERRAN_BARRACKS;
        UnitType barracks = ScrUnits.get(type);
        int centerX = tileX * TerrainTileset.TILE_SIZE + units.getPlacementWidth(type) / CENTER_DIVISOR;
        int centerY = tileY * TerrainTileset.TILE_SIZE + units.getPlacementHeight(type) / CENTER_DIVISOR;
        PlacementPreview preview = new PlacementPreview();

        preview.update(view, null, player, type, tileX * TerrainTileset.TILE_SIZE + TILE_INSET, tileY * TerrainTileset.TILE_SIZE + TILE_INSET,
                       0, 0, game.getMap().getWidth() * TerrainTileset.TILE_SIZE, game.getMap().getHeight() * TerrainTileset.TILE_SIZE);

        Assertions.assertEquals(preview.getCode() == PlacementResult.VALID, rules.checkSite(barracks, centerX, centerY, viewer).isPlaceable(),
                                "site " + tileX + "," + tileY);

        for (int row = 0; row < units.getPlacementHeight(type) / TerrainTileset.TILE_SIZE; row++) {
            for (int column = 0; column < units.getPlacementWidth(type) / TerrainTileset.TILE_SIZE; column++) {
                Assertions.assertEquals(preview.getTileCode(row, column) == PlacementResult.VALID,
                                        rules.checkCell(barracks, centerX, centerY, tileX + column, tileY + row, viewer).isPlaceable(),
                                        "site " + tileX + "," + tileY + " cell " + row + "," + column);
            }
        }

        return preview.getCode();
    }

    @Test
    void view_shows_the_units_players_visibility_and_resources_of_the_game() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, FRAME)) {
            Game game = session.getGame();
            ScrGameView view = new ScrGameView(game);
            Unit worker = ClientReplayScenario.findCompletedUnits(game, PLAYER, ScrUnitIds.TERRAN_SCV).getFirst();
            Sprite sprite = worker.requireSprite();
            Player owner = game.getEngineGame().getPlayer(PLAYER);

            Assertions.assertTrue(view.shows(game));
            Assertions.assertNull(view.getLocalPlayer());

            view.setLocalPlayerIndex(PLAYER);

            Assertions.assertSame(owner, view.getLocalPlayer());
            Assertions.assertEquals(game.getCurrentFrame(), view.getGameTime());
            Assertions.assertEquals(game.getEngineGame().getPlayerCount(), view.getPlayers().size());
            Assertions.assertEquals(game.getTerrain().getWidth(), view.getTerrain().getTileGrid().getColumnCount());
            Assertions.assertTrue(view.getUnits().contains(worker));

            ScrGameView.ScrUnitView workerView = view.getUnitView(worker);

            Assertions.assertSame(workerView, view.getUnitView(worker), "one view per unit");
            Assertions.assertSame(owner, workerView.getOwner());
            Assertions.assertEquals((short) sprite.getX(), workerView.getX());
            Assertions.assertEquals((short) sprite.getY(), workerView.getY());
            Assertions.assertTrue(workerView.isPlaced());
            Assertions.assertTrue(workerView.getLeft() < workerView.getX() && workerView.getRight() > workerView.getX());
            Assertions.assertEquals(UnitQueries.getHitPoints(worker), workerView.getHitPoints());
            Assertions.assertEquals(game.getUnitQueries().getMaximumHitPoints(worker), workerView.getMaximumHitPoints());

            List<org.fogofwarlabs.sc4j.engine.entity.Unit> found = new ArrayList<>();

            view.findUnits(workerView.getX(), workerView.getY(), workerView.getX(), workerView.getY(), found);

            Assertions.assertTrue(found.contains(worker));
            Assertions.assertNotNull(view.findUnitAt(workerView.getX(), workerView.getY()));
            Assertions.assertTrue(view.isVisible(owner, workerView.getX(), workerView.getY()));
            Assertions.assertTrue(view.isExplored(owner, workerView.getX(), workerView.getY()));
            Assertions.assertTrue(view.isUnitVisible(owner, worker));
            Assertions.assertEquals(List.of(ScrResources.MINERALS, ScrResources.GAS), view.getResourceKinds());
            Assertions.assertEquals(game.getEngineGame().getSystem(EconomySystem.KEY).getAmount(owner, ScrResources.MINERALS),
                                    view.getResourceAmount(owner, ScrResources.MINERALS));

            org.fogofwarlabs.sc4j.scr.game.player.Player slot = game.getPlayerTable().getPlayer(PLAYER);

            Assertions.assertNotNull(slot);

            slot.setColor(BLUE_COLOR_INDEX);

            Assertions.assertEquals(BLUE, view.getPlayerView(owner).getColor(), "the colour chosen for the game");
            Assertions.assertEquals(BLUE_COLOR_INDEX, view.getPlayerView(owner).getColorIndex());
        }
    }

    @Test
    void create_tile_reader_should_read_the_tiles_of_the_game_terrain() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, FRAME)) {
            Game game = session.getGame();

            Assertions.assertNotNull(game.getEngineGame().findTerrain());
            checkTileReader(game, new ScrGameView(game));
        }
    }

    @Test
    void create_tile_reader_should_read_the_tiles_of_a_replay_that_is_not_started() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), replay)) {
            Game game = session.getGame();

            Assertions.assertNull(game.getEngineGame().findTerrain(), "the game of a replay that is not started has no map model");
            Assertions.assertNull(game.getCreepField(), "nor the creep graphics of its world");
            checkTileReader(game, session.getView());
        }
    }

    @Test
    void find_placement_rules_should_judge_sites_as_the_placement_preview() throws IOException {
        try (ClientSession session = startMelee()) {
            Game game = session.getGame();
            int player = session.getLocalPlayer();
            ScrGameView view = new ScrGameView(game);
            ScrUnitTypeView units = view.requireGameData().getUnitTypes();
            Unit commandCenter = ClientReplayScenario.findCompletedUnits(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER).getFirst();
            int width = units.getPlacementWidth(ScrUnitIds.TERRAN_COMMAND_CENTER);
            int height = units.getPlacementHeight(ScrUnitIds.TERRAN_COMMAND_CENTER);
            int left = (commandCenter.getPositionX() - width / CENTER_DIVISOR) / TerrainTileset.TILE_SIZE;
            int right = (commandCenter.getPositionX() + width / CENTER_DIVISOR) / TerrainTileset.TILE_SIZE;
            int top = (commandCenter.getPositionY() - height / CENTER_DIVISOR) / TerrainTileset.TILE_SIZE;

            Assertions.assertInstanceOf(ScrPlacementRules.class, view.findPlacementRules());
            Assertions.assertEquals(PlacementResult.VALID, checkAgainstPreview(game, view, player, right, top), "the site beside the Command Center");
            Assertions.assertEquals(PlacementResult.BLOCKED, checkAgainstPreview(game, view, player, left, top), "the site on the Command Center");
        }
    }

    @Test
    void find_placement_rules_should_give_the_tile_grid_when_the_game_has_no_map_model() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), replay)) {
            Game game = session.getGame();
            GridTopology grid = session.getView().findPlacementRules().findSiteGrid();

            Assertions.assertNull(game.getEngineGame().findTerrain(), "the game of a replay that is not started has no map model");
            Assertions.assertNotNull(grid);
            Assertions.assertEquals(TerrainTileset.TILE_SIZE, grid.getCellWidth());
            Assertions.assertEquals(TerrainTileset.TILE_SIZE, grid.getCellHeight());
            Assertions.assertEquals(game.getMap().getWidth(), grid.getColumnCount());
            Assertions.assertEquals(game.getMap().getHeight(), grid.getRowCount());
        }
    }
}
