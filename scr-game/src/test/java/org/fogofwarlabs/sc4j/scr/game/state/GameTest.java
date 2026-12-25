package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayWriter;
import org.fogofwarlabs.sc4j.scr.data.type.constant.ImageIds;
import org.fogofwarlabs.sc4j.scr.game.combat.ScrCombatSystem;
import org.fogofwarlabs.sc4j.scr.game.combat.ScrProjectileSystem;
import org.fogofwarlabs.sc4j.scr.game.creep.ScrCreepSystem;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.movement.ScrCollisionSystem;
import org.fogofwarlabs.sc4j.scr.game.movement.ScrMovementSystem;
import org.fogofwarlabs.sc4j.scr.game.path.PathSystem;
import org.fogofwarlabs.sc4j.scr.game.path.ScrPathfindingSystem;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.ProductionStatistics;
import org.fogofwarlabs.sc4j.scr.game.player.ScrEconomySystem;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.production.ScrProductionSystem;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRallyPoints;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.resource.ScrHarvestSystem;
import org.fogofwarlabs.sc4j.scr.game.resource.ScrResourceAreaSystem;
import org.fogofwarlabs.sc4j.scr.game.sprite.*;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContextSystem;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.ScrSpatialIndex;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.fogofwarlabs.sc4j.scr.game.visibility.ScrSightSystem;
import org.fogofwarlabs.sc4j.scr.game.visibility.ScrVisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/**
 * Checks the SC:R game as the game system of an engine game: its setup, systems, state hash, state snapshot and local state rebuild.
 */
final class GameTest {
    private static final int FRAME = 5;
    private static final int RANDOM_SEED = 1;
    private static final int FRAME_STEP_COUNT = 14;

    private static final int IMAGES = 5000;
    private static final int SPRITES = 2500;
    private static final int SPRITE_EFFECTS = 500;
    private static final int UNITS = 1700;
    private static final int BULLETS = 100;
    private static final int ORDERS = 2000;

    private static final @NotNull String REPLAY_SECTION_TAG = "TEST";
    private static final byte @NotNull [] REPLAY_SECTION_DATA = {1, 2, 3, 4, 5};
    private static final int NAME_COUNT = 12;
    private static final int SYNTHETIC_BUILD_NUMBER = 13515;

    private static final int @NotNull [] SMALL_LIMITS = {16, 8, 4, 8, 4, 8, 3};

    private static final int FOG_UNIT_TYPE = 0x9A;
    private static final int FOG_CREATION_TAG = 5;
    private static final int STALE_LIFE = 0x3C;

    private static final int FLASH_TIMER = 0x2D;
    private static final int SELECTION_INDEX = 3;
    private static final int ALERT_MARK = 100;
    private static final int LOCAL_EVENT_BYTES = 0x1234;

    /**
     * The value the machine state tests write into a part that starts at zero.
     */
    private static final int MACHINE_VALUE = 1;
    /**
     * The size of the string section payload of the registered map string test, which holds no strings.
     */
    private static final int STRING_SECTION_SIZE = 0x40;

    /**
     * The unit slot the cloaked-unit list test puts at the head of the list.
     */
    private static final int CLOAKED_UNIT = 1;

    /**
     * The status and horizontal position the stand-in unit test writes.
     */
    private static final int STAND_IN_STATUS = 0x40000;
    private static final int STAND_IN_POSITION = 96;

    /**
     * Two creep variants, and a tile of the CV5 group {@code 2}.
     */
    private static final int CREEP_VARIANT = 2;
    private static final int OTHER_CREEP_VARIANT = 7;
    private static final int GROUP_TWO_TILE = 0x22;

    /**
     * The frames the whole-game round trip runs before the newest snapshot it restores, past a snapshot of the replay player's timeline, and the
     * frames it runs after them.
     */
    private static final int ROUND_TRIP_START_TICKS = 1500;
    private static final int ROUND_TRIP_TICKS = 240;

    private static @NotNull GameMap createMap() {
        return new GameMap(1, 1, 0, new int[1]);
    }

    /**
     * Creates a {@link Game} instance whose pools the small limits establish.
     *
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createSmallGame() {
        return Game.create(new GameSetup.Builder(null, createMap(), RANDOM_SEED).setLimits(SMALL_LIMITS).build());
    }

    /**
     * Asserts that a change of machine state keeps the shared state hash of a game and changes its full state hash. The game is a small game
     * with a player in slot {@code 0}, a unit accounting and production statistics.
     *
     * @param part   the changed part, for the messages
     * @param change the change
     */
    private static void assertMachineState(@NotNull String part, @NotNull Consumer<Game> change) {
        Game game = createSmallGame();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        PlayerTable players = game.getPlayerTable();

        players.setPlayer(0, new Player(0, 0, 0, 0, 0));
        players.setUnitAccounting(PlayerProgressTestUtils.createUnitAccounting());
        players.setProductionStatistics(new ProductionStatistics(true, new int[ProductionStatistics.VALUE_COUNT],
                                                                 new float[ProductionStatistics.VALUE_COUNT]));

        long sharedHash = engineGame.computeSharedStateHash();
        long hash = engineGame.computeStateHash();

        change.accept(game);

        Assertions.assertEquals(sharedHash, engineGame.computeSharedStateHash(), "The " + part + " stays out of the shared state hash.");
        Assertions.assertNotEquals(hash, engineGame.computeStateHash(), "The " + part + " is in the full state hash.");
    }

    /**
     * @param game the game
     * @return the unit of slot {@code 1} of the game's unit pool
     */
    private static @NotNull Unit getFirstUnit(@NotNull Game game) {
        return game.getUnitSystem().requireUnitPool().getUnit(1);
    }

    /**
     * Allocates a sprite of the game's sprite pool.
     *
     * @param sprites the sprite pool
     * @return the allocated sprite
     */
    private static @NotNull Sprite allocateSprite(@NotNull SpritePool sprites) {
        Sprite sprite = sprites.allocate();

        Assertions.assertNotNull(sprite);

        return sprite;
    }

    /**
     * Rebuilds the local state of a game as a restore does, with the current state hash of the game.
     *
     * @param game the game
     */
    private static void rebuildLocalState(@NotNull Game game) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();

        engineGame.rebuildLocalState(engineGame.computeStateHash());
    }

    private static @NotNull ReplayFile createReplay(@NotNull Map<String, byte[]> sections) throws IOException {
        ReplayWriter writer = new ReplayWriter(new ReplayHeaderBuilder().build(), new byte[0], new byte[]{1},
                                               ReplayWriter.encodeNames(new byte[NAME_COUNT][0]), new byte[ReplayWriter.SKIN_SIZE],
                                               ReplayWriter.CURRENT_LIMITS, ReplayWriter.CURRENT_FIX_FLAGS,
                                               new byte[ReplayWriter.CUSTOM_COLORS_SIZE], ReplayWriter.encodeVersionBlock(SYNTHETIC_BUILD_NUMBER, 0));

        for (Map.Entry<String, byte[]> section : sections.entrySet()) {
            writer.addModSection(section.getKey(), section.getValue());
        }

        return ReplayFile.parse(writer.write());
    }

    /**
     * Starts the running game of {@link RunningGameScenario}, gives both of its players a psi provider and selects the units of the human player in
     * the shared and the local selection, with their circles and health bars.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the started runtime
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayRuntime startWithProvidersAndSelection(@NotNull GameData gameData) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.start(gameData);
        Game game = runtime.getGame();

        RunningGameScenario.createPsiProviders(runtime);

        Unit[] units = RunningGameScenario.findSelectableUnits(game, RunningGameScenario.HUMAN);

        game.requireSelection().select(game, RunningGameScenario.HUMAN, units);
        game.getInterfaceLink().getLocalSelection().showSelection(units);
        game.getSelectionImages().changeLocalSelection(new Unit[LocalSelection.CAPACITY], units);

        Assertions.assertNotEquals(0, game.getSelectionImages().getCirclePool().getAllocatedCount());
        Assertions.assertNotEquals(0, game.getSelectionImages().getHealthBarPool().getAllocatedCount());

        return runtime;
    }

    /**
     * Describes the psi providers and the selection images of a game: the providers in list order with their psi field sprites, the numbers of
     * allocated circles and health bars, and the flags, selection index, flash timer and image list of every sprite slot.
     *
     * @param game the game
     * @return the description, compared with {@link Object#equals}
     */
    private static @NotNull List<Object> describeProvidersAndSelectionImages(@NotNull Game game) {
        List<Object> description = new ArrayList<>();
        UnitPool units = game.getUnitSystem().requireUnitPool();
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        int firstProviderIndex = game.getPsi().getFirstProviderIndex();
        Unit provider = firstProviderIndex == 0 ? null : units.getUnit(firstProviderIndex);

        while (provider != null) {
            description.add(provider);
            description.add(provider.getPsiFieldSprite());

            provider = provider.getNextPsiProvider();
        }

        description.add(game.getSelectionImages().getCirclePool().getAllocatedCount());
        description.add(game.getSelectionImages().getHealthBarPool().getAllocatedCount());

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            Sprite sprite = sprites.getSprite(poolIndex);

            description.add(sprite.getFlags());
            description.add(sprite.getSelectionIndex());
            description.add(sprite.getFlashTimer());
            description.add(List.copyOf(sprite.getImages()));
        }

        return description;
    }

    /**
     * Describes the local state of a game that a restore brings back: the psi providers and the selection images
     * ({@link #describeProvidersAndSelectionImages}), the sprite and life of every active secondary sprite effect ordered by sprite, the masks
     * and the reveal of the local vision, and the next line and the bytes, style, colour, trigger flag and deadline of every message line.
     *
     * @param game the game
     * @return the description, compared with {@link Object#equals}
     */
    private static @NotNull List<Object> describeLocalState(@NotNull Game game) {
        List<Object> description = describeProvidersAndSelectionImages(game);
        SpriteEffectPool secondaryPool = game.getSpriteSystem().requireSecondarySpriteEffectPool();
        LocalVision vision = game.getLocalVision();
        MessageLines messageLines = game.getInterfaceLink().getMessageLines();
        List<String> shownEffects = new ArrayList<>();

        for (int poolIndex = 0; poolIndex < secondaryPool.getCapacity(); poolIndex++) {
            SpriteEffect effect = secondaryPool.getSpriteEffect(poolIndex);
            Sprite sprite = effect.getSpriteOrNull();

            if (secondaryPool.isActive(poolIndex) && sprite != null) {
                shownEffects.add(sprite.getPoolIndex() + " " + effect.getLife());
            }
        }

        shownEffects.sort(null);

        description.add(shownEffects);
        description.add(vision.getReplayMask());
        description.add(vision.getComparisonMask());
        description.add(vision.isRevealed());
        description.add(messageLines.getNextLine());

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            description.add(Arrays.toString(messageLines.getLine(line)));
            description.add(messageLines.getStyle(line));
            description.add(messageLines.getColor(line));
            description.add(messageLines.isTriggerText(line));
            description.add(messageLines.getDeadline(line));
        }

        return description;
    }

    /**
     * Plays a replay with a player that seeks back, restores the newest timeline snapshot before the played frames and checks that the restored
     * game has the captured frame, state hash and local state ({@link #describeLocalState}) and reruns the played frames with the same state
     * hashes.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param replay   the replay resource
     * @throws IOException if the replay cannot be read or the snapshot does not fit the game
     */
    private static void checkWholeGameRoundTrip(@NotNull GameData gameData, @NotNull String replay) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, replay, true);
        ReplayPlayer player = runtime.getPlayer();

        Assertions.assertNotNull(player);

        Timeline timeline = player.findTimeline();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = player.getSimulation().getGame();
        int firstTick = engineGame.getTick();
        long[] hashes = new long[ROUND_TRIP_START_TICKS + ROUND_TRIP_TICKS + 1];
        Map<Integer, List<Object>> localStates = new HashMap<>();

        Assertions.assertNotNull(timeline);

        hashes[0] = engineGame.computeStateHash();

        for (int index = 1; index < hashes.length; index++) {
            // The timeline captures the game between frames at every snapshot interval.
            if (engineGame.getTick() % timeline.getSnapshotInterval() == 0) {
                localStates.put(engineGame.getTick(), describeLocalState(runtime.getGame()));
            }

            Assertions.assertTrue(runtime.runTick(), runtime.getPhase());

            hashes[index] = engineGame.computeStateHash();
        }

        int lastTick = engineGame.getTick();
        int capturedTick = timeline.findSnapshotTick(firstTick + ROUND_TRIP_START_TICKS);

        Assertions.assertTrue(capturedTick > firstTick, "The timeline captured the game after its first tick.");

        player.seek(capturedTick);

        List<Object> capturedLocalState = localStates.get(capturedTick);

        Assertions.assertNotNull(capturedLocalState, "The timeline captured the game at a snapshot interval.");
        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertEquals(capturedTick, engineGame.getTick());
        Assertions.assertEquals(hashes[capturedTick - firstTick], engineGame.computeStateHash());
        Assertions.assertEquals(capturedLocalState, describeLocalState(runtime.getGame()));

        while (engineGame.getTick() < lastTick) {
            Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
            Assertions.assertEquals(hashes[engineGame.getTick() - firstTick], engineGame.computeStateHash(), "tick " + engineGame.getTick());
        }
    }


    @Test
    void create_should_attach_the_game_system_to_an_engine_game_with_the_random_generator_of_the_setup_seed() {
        Game game = Game.create(null, createMap(), RANDOM_SEED);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();

        game.setCurrentFrame(FRAME);

        Assertions.assertSame(game, engineGame.getSystem(Game.SYSTEM_KEY));
        Assertions.assertSame(game.getRandom(), engineGame.getRandom());
        Assertions.assertEquals(RANDOM_SEED, game.getRandom().getState());
        Assertions.assertEquals(FRAME, game.getCurrentFrame());
        Assertions.assertEquals(0, engineGame.getClock().getTick());
        Assertions.assertEquals(GameSpeed.FASTEST_DURATION, engineGame.getDefinition().getTickRate().getMilliseconds());
        Assertions.assertEquals(FRAME_STEP_COUNT, engineGame.getTickRunner().getPhases().getCount());
        Assertions.assertEquals(UnitPool.MAXIMUM_CAPACITY, engineGame.getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).getCapacity());
        Assertions.assertTrue(engineGame.getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).hasScratchSlot());
        Assertions.assertNull(game.getUnitSystem().getUnitPool());
    }

    @Test
    void create_should_size_the_scr_pools_by_the_native_limits() {
        int[] limits = {IMAGES, SPRITES, SPRITE_EFFECTS, UNITS, BULLETS, ORDERS, SPRITE_EFFECTS};
        Game game = Game.create(new GameSetup.Builder(null, createMap(), 1).setLimits(limits).build());

        Assertions.assertEquals(UNITS, game.getUnitSystem().requireUnitPool().getCapacity());
        Assertions.assertEquals(UNITS, game.getEngineGame().getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).getCapacity());
        Assertions.assertSame(game.getUnitSystem().requireUnitPool().getUnit(1),
                              game.getEngineGame().getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).get(1));
        Assertions.assertTrue(game.getEngineGame().getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).hasScratchSlot());
        Assertions.assertEquals(0, game.getEngineGame().getPool(Projectile.KIND).getCapacity());
    }

    @Test
    void create_should_offer_the_setup_scenario_when_the_simulation_plugins_are_created() throws Throwable {
        ChkFile scenario = ChkFile.parseTolerant(new byte[0]);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[2];

        RecordingSimulationPluginSource.record(recording, () -> {
            games[0] = Game.create(new GameSetup.Builder(null, createMap(), 1).setScenario(scenario).build());
            games[1] = Game.create(null, createMap(), 1);
        });

        Assertions.assertSame(scenario, games[0].getSetup().getScenario());
        Assertions.assertNull(games[1].getSetup().getScenario());
        Assertions.assertEquals(2, recording.getScenarios().size());
        Assertions.assertSame(scenario, recording.getScenarios().get(0));
        Assertions.assertNull(recording.getScenarios().get(1));
    }

    @Test
    void create_should_serve_the_engine_systems_with_views_of_the_scr_systems() {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = Game.create(null, createMap(), 1).getEngineGame();

        Assertions.assertInstanceOf(ScrEconomySystem.class, engineGame.getSystem(EconomySystem.KEY));
        Assertions.assertInstanceOf(ScrHarvestSystem.class, engineGame.getSystem(HarvestSystem.KEY));
        Assertions.assertInstanceOf(ScrRallyPoints.class, engineGame.getSystem(RallyPoints.KEY));
        Assertions.assertInstanceOf(ScrSpatialIndex.class, engineGame.getSystem(SpatialIndex.KEY));
        Assertions.assertInstanceOf(ScrVisibilitySystem.class, engineGame.getSystem(VisibilitySystem.KEY));
        Assertions.assertInstanceOf(ScrCollisionSystem.class, engineGame.getSystem(CollisionSystem.KEY));
        Assertions.assertInstanceOf(ScrPathfindingSystem.class, engineGame.getSystem(PathfindingSystem.KEY));
        Assertions.assertInstanceOf(ScrMovementSystem.class, engineGame.getSystem(MovementSystem.KEY));
        Assertions.assertInstanceOf(ScrCombatSystem.class, engineGame.getSystem(CombatSystem.KEY));
        Assertions.assertInstanceOf(ScrProjectileSystem.class, engineGame.getSystem(ProjectileSystem.KEY));
        Assertions.assertInstanceOf(ScrProductionSystem.class, engineGame.getSystem(ProductionSystem.KEY));
        Assertions.assertEquals(0, engineGame.getSystem(ProjectileSystem.KEY).getActiveCount(), "no bullet flies before the first frame");
    }

    @Test
    void create_should_register_the_data_owning_systems_of_the_game_as_engine_systems() {
        Game game = Game.create(null, createMap(), 1);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();

        Assertions.assertSame(game.getPlayerTable(), engineGame.getSystem(PlayerTable.KEY));
        Assertions.assertSame(game.getPathSystem(), engineGame.getSystem(PathSystem.KEY));
        Assertions.assertSame(game.getUnitRegistrySystem(), engineGame.getSystem(ScrUnitRegistrySystem.KEY));
        Assertions.assertSame(game.getUnitSystem(), engineGame.getSystem(UnitSystem.KEY));
        Assertions.assertSame(game.getGameContext(), engineGame.getSystem(GameContext.KEY));
        Assertions.assertSame(game.getSpriteSystem(), engineGame.getSystem(SpriteSystem.KEY));
        Assertions.assertSame(game.getCreepSystem(), engineGame.getSystem(ScrCreepSystem.KEY));
        Assertions.assertSame(game.getSightSystem(), engineGame.getSystem(ScrSightSystem.KEY));
        Assertions.assertNull(engineGame.getSystem(ScrTriggerContextSystem.KEY).getContext());
        Assertions.assertNull(engineGame.getSystem(ScrResourceAreaSystem.KEY).getAreas());
    }

    @Test
    void engine_state_hash_changes_with_the_state_of_the_game_system() {
        Game game = Game.create(null, createMap(), 1);
        long hash = game.getEngineGame().computeStateHash();

        game.incrementTurnCount();

        Assertions.assertNotEquals(hash, game.getEngineGame().computeStateHash());
    }

    @Test
    void engine_state_hash_changes_with_the_state_of_a_data_owning_system() {
        Game game = Game.create(null, createMap(), 1);
        long hash = game.getEngineGame().computeStateHash();

        game.getGameContext().setLastErrorBytes(new byte[]{1});

        Assertions.assertNotEquals(hash, game.getEngineGame().computeStateHash());
    }

    @Test
    void state_hashes_leave_out_the_local_event_bytes_and_the_shared_one_the_view_marks() {
        Game game = createSmallGame();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        Sprite sprite = allocateSprite(game.getSpriteSystem().requireSpritePool());
        Unit unit = getFirstUnit(game);
        long hash = engineGame.computeStateHash();
        long sharedHash = engineGame.computeSharedStateHash();

        unit.setLocalEventBytes(LOCAL_EVENT_BYTES);

        Assertions.assertEquals(LOCAL_EVENT_BYTES, unit.getLocalEventBytes());
        Assertions.assertEquals(hash, engineGame.computeStateHash(), "The local event bytes stay out of the engine state hash.");

        sprite.setFlags(Sprite.FLAG_SELECTED | Sprite.FLAG_SELECTION_CIRCLE | Sprite.FLAG_TEAM_SELECTION_CIRCLE_1);
        sprite.setFlashTimer(FLASH_TIMER);
        sprite.setSelectionIndex(SELECTION_INDEX);
        unit.setAlertMark(ALERT_MARK);

        Assertions.assertEquals(FLASH_TIMER, sprite.getFlashTimer());
        Assertions.assertEquals(SELECTION_INDEX, sprite.getSelectionIndex());
        Assertions.assertEquals(ALERT_MARK, unit.getAlertMark());
        Assertions.assertEquals(0, sprite.getSharedFlags());
        Assertions.assertEquals(sharedHash, engineGame.computeSharedStateHash(), "The view marks stay out of the shared state hash.");
        Assertions.assertNotEquals(hash, engineGame.computeStateHash(), "The view marks are in the engine state hash.");

        hash = engineGame.computeStateHash();

        sprite.setFlags(sprite.getFlags() | Sprite.FLAG_HIDDEN);

        Assertions.assertEquals(Sprite.FLAG_HIDDEN, sprite.getSharedFlags());
        Assertions.assertNotEquals(hash, engineGame.computeStateHash(), "The other sprite flags are in the engine state hash.");
    }

    @Test
    void shared_state_hash_leaves_out_the_unit_fields_only_the_display_eud_and_the_saved_games_read() {
        assertMachineState("button set", game -> getFirstUnit(game).setCurrentButtonSet(MACHINE_VALUE));
        assertMachineState("wireframe randomizer", game -> getFirstUnit(game).setWireframeRandomizer(MACHINE_VALUE));
        assertMachineState("classic event bytes", game -> getFirstUnit(game).setClassicEventBytes(MACHINE_VALUE));
        assertMachineState("secondary-order position", game -> getFirstUnit(game).setSecondaryOrderPosition(MACHINE_VALUE));
        assertMachineState("kill count", game -> getFirstUnit(game).setKillCount(MACHINE_VALUE));
        assertMachineState("spare word", game -> getFirstUnit(game).setSpareWord(MACHINE_VALUE));
        assertMachineState("unused classic byte", game -> getFirstUnit(game).setClassicUnusedByte(MACHINE_VALUE));
        assertMachineState("hangar spare byte", game -> getFirstUnit(game).setHangarSpareByte(MACHINE_VALUE));
        assertMachineState("skin", game -> getFirstUnit(game).setSkin(MACHINE_VALUE));
    }

    @Test
    void shared_state_hash_leaves_out_the_statistics_scores_and_diagnostic_counters() {
        assertMachineState("production statistics", game -> game.getPlayerTable().requireProductionStatistics().record(0, 0, MACHINE_VALUE));
        assertMachineState("gathered minerals", game -> game.getPlayerTable().requirePlayer(0).setGatheredMinerals(MACHINE_VALUE));
        assertMachineState("gathered gas", game -> game.getPlayerTable().requirePlayer(0).setGatheredGas(MACHINE_VALUE));
        assertMachineState("unit production score", game -> game.getPlayerTable().requireUnitAccounting().setUnitProductionScore(0, MACHINE_VALUE));
        assertMachineState("custom score", game -> game.getPlayerTable().requireUnitAccounting().getScores().setCustomScore(0, MACHINE_VALUE));
        assertMachineState("command dispatch marker count", game -> game.setCommandDispatchMarkerCount(MACHINE_VALUE));
        assertMachineState("random call counts", game -> {
            LcgRandom random = game.getRandom();
            int state = random.getState();

            random.next(0);
            random.writeState(state);
        });
        assertMachineState("last error string", game -> game.getGameContext().setLastErrorBytes(new byte[]{MACHINE_VALUE}));
        assertMachineState("unit registry", game -> {
            UnitRegistry registry = new UnitRegistry(game.getUnitSystem().requireUnitPool());

            game.getUnitRegistrySystem().setRegistry(registry);
        });
    }

    @Test
    void shared_state_hash_leaves_out_the_registered_map_strings() {
        assertMachineState("registered map string", game -> {
            MapStringSection strings = new MapStringSection(new byte[STRING_SECTION_SIZE], false);

            game.getInterfaceLink().getMessageLines().setMapStringSection(strings);
            strings.registerString(new byte[]{MACHINE_VALUE});
        });
    }

    @Test
    void read_snapshot_should_restore_the_head_of_the_cloaked_unit_list() throws IOException {
        Game source = createSmallGame();
        Game target = createSmallGame();
        long hash = source.getEngineGame().computeStateHash();

        source.getUnitCloaking().setFirstCloakedUnit(source.getUnitSystem().requireUnitPool().getUnit(CLOAKED_UNIT));

        Assertions.assertNotEquals(hash, source.getEngineGame().computeStateHash(), "The head of the cloaked-unit list is in the engine state hash.");

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertSame(target.getUnitSystem().requireUnitPool().getUnit(CLOAKED_UNIT), target.getUnitCloaking().getFirstCloakedUnit());
    }

    @Test
    void engine_state_hash_should_leave_out_the_stand_in_unit() {
        Game game = createSmallGame();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        long hash = engineGame.computeStateHash();
        Unit standIn = pool.acquireScratch();

        standIn.setUnitId(ScrUnitIds.TERRAN_SCV);
        standIn.setStatus(STAND_IN_STATUS);
        standIn.setPositionX(STAND_IN_POSITION);

        Assertions.assertEquals(0, standIn.getIndex());
        Assertions.assertTrue(engineGame.getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND).isScratchHeld());
        Assertions.assertEquals(hash, engineGame.computeStateHash(), "The stand-in unit stays out of the engine state hash.");

        pool.releaseScratch(standIn);

        Assertions.assertEquals(hash, engineGame.computeStateHash());
    }

    @Test
    void engine_state_hash_should_leave_out_the_variant_of_a_creep_tile() {
        Game game = Game.create(null, createMap(), 1);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        GameMap map = game.getMap();

        map.setCreepVariant(0, CREEP_VARIANT);

        long hash = engineGame.computeStateHash();

        map.setCreepVariant(0, OTHER_CREEP_VARIANT);

        Assertions.assertEquals(hash, engineGame.computeStateHash(), "The creep variant stays out of the engine state hash.");

        map.setTileId(0, GROUP_TWO_TILE);

        Assertions.assertNotEquals(hash, engineGame.computeStateHash(), "The tile identifiers of the other groups are in the engine state hash.");
    }

    @Test
    void rebuild_local_state_should_rebuild_the_secondary_sprite_effects_from_the_fog_sprites() {
        Game game = createSmallGame();
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        SpriteEffectPool secondaryPool = game.getSpriteSystem().requireSecondarySpriteEffectPool();
        Sprite staleSprite = allocateSprite(sprites);
        Sprite fogSprite = allocateSprite(sprites);
        SpriteEffect staleEffect = secondaryPool.allocate(false);

        Assertions.assertNotNull(staleEffect);

        staleEffect.setLife(STALE_LIFE);
        secondaryPool.finishInitialization(staleEffect, staleSprite);
        sprites.registerFogMetadata(fogSprite, FOG_UNIT_TYPE, FOG_CREATION_TAG);

        rebuildLocalState(game);

        int activeIndex = secondaryPool.getFirstActiveIndex();
        SpriteEffect fogEffect = secondaryPool.getSpriteEffect(activeIndex);

        Assertions.assertEquals(1, secondaryPool.getAllocatedCount());
        Assertions.assertEquals(activeIndex, secondaryPool.getLastActiveIndex());
        Assertions.assertSame(fogSprite, fogEffect.getSpriteOrNull());
        Assertions.assertEquals(FOG_UNIT_TYPE, fogEffect.getLife());
    }

    @Test
    void rebuild_local_state_should_unlink_the_selection_nodes_and_clear_the_selection_flags() {
        Game game = createSmallGame();
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        SpriteImagePool images = game.getSpriteSystem().requireImagePool();
        SpriteImagePool circles = game.getSelectionImages().getCirclePool();
        SpriteImagePool healthBars = game.getSelectionImages().getHealthBarPool();
        Sprite sprite = allocateSprite(sprites);
        SpriteImage image = images.allocate();
        SpriteImage circle = circles.allocate();
        SpriteImage healthBar = healthBars.allocate();

        Assertions.assertNotNull(image);
        Assertions.assertNotNull(circle);
        Assertions.assertNotNull(healthBar);

        sprite.insertHeadImage(image);
        sprite.insertTailImage(circle);
        sprite.insertHeadImage(healthBar);
        circle.initializeNativeStorage(ImageIds.SELECTION_CIRCLE_22PIXELS, 0, 0, 0, SpriteImage.MODIFIER_SELECTION_CIRCLE);
        healthBar.initializeNativeStorage(ImageIds.HEALTH_BAR, 0, 0, 0, SpriteImage.MODIFIER_HEALTH_BAR);
        sprite.setFlags(Sprite.FLAG_SELECTED | Sprite.FLAG_SELECTION_CIRCLE | Sprite.FLAG_HIDDEN);

        // Rebuilds without a state hash check, as clearing the selection flags changes the state hash.
        game.getEngineGame().rebuildLocalState();

        Assertions.assertEquals(0, circles.getAllocatedCount());
        Assertions.assertEquals(0, healthBars.getAllocatedCount());
        Assertions.assertNull(circle.getSprite());
        Assertions.assertNull(healthBar.getSprite());
        Assertions.assertEquals(1, sprite.getImages().size());
        Assertions.assertSame(image, sprite.getImages().getFirst());
        Assertions.assertEquals(Sprite.FLAG_HIDDEN, sprite.getFlags());
    }

    @Test
    void create_should_offer_the_map_archive_and_the_replay_sections_when_the_simulation_plugins_are_created() throws Throwable {
        MpqArchive archive = MpqArchive.open(GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER));
        ReplayFile replay = createReplay(Map.of(REPLAY_SECTION_TAG, REPLAY_SECTION_DATA));
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[3];

        recording.setReplaySection(REPLAY_SECTION_TAG, null);

        RecordingSimulationPluginSource.record(recording, () -> {
            games[0] = Game.create(new GameSetup.Builder(null, createMap(), 1).setMapArchive(archive).build());
            games[1] = Game.create(new GameSetup.Builder(null, createMap(), 1).setReplay(replay).build());
            games[2] = Game.create(new GameSetup.Builder(null, createMap(), 1).setReplay(createReplay(Map.of())).build());
        });

        Assertions.assertSame(archive, games[0].getSetup().getMapArchive());
        Assertions.assertSame(archive, recording.getMapArchives().get(0));
        Assertions.assertNull(recording.getMapArchives().get(1));
        Assertions.assertNull(recording.getReplaySections().get(0), "a setup without a replay offers no section");
        Assertions.assertArrayEquals(REPLAY_SECTION_DATA, recording.getReplaySections().get(1));
        Assertions.assertNull(recording.getReplaySections().get(2), "a replay without the section offers none");
        Assertions.assertThrows(IllegalArgumentException.class, () -> games[1].getSetup().readReplaySection("GCFG"));
    }

    @Test
    void set_replay_section_should_keep_the_sections_by_tag_and_reject_other_tags() {
        Game game = Game.create(null, createMap(), 1);
        byte[] replaced = {9};

        game.setReplaySection(REPLAY_SECTION_TAG, REPLAY_SECTION_DATA);
        game.setReplaySection("ZZZZ", new byte[0]);
        game.setReplaySection(REPLAY_SECTION_TAG, replaced);

        Map<String, byte[]> sections = game.getReplaySections();

        Assertions.assertEquals(2, sections.size());
        Assertions.assertSame(replaced, sections.get(REPLAY_SECTION_TAG), "the data is retained, not copied");
        Assertions.assertEquals(REPLAY_SECTION_TAG, sections.keySet().iterator().next());
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.setReplaySection("SKIN", new byte[0]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.setReplaySection("TOOLONG", new byte[0]));
    }

    @Test
    void is_save_allowed_should_require_every_simulation_plugin_to_allow_a_save() throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[1];

        recording.setSaveAllowed(false);

        RecordingSimulationPluginSource.record(recording, () -> games[0] = Game.create(null, createMap(), 1));

        Assertions.assertFalse(games[0].isSaveAllowed());
        Assertions.assertTrue(Game.create(null, createMap(), 1).isSaveAllowed(), "a game without plugins can be saved");
    }

    @Test
    void can_snapshot_should_require_every_simulation_plugin_to_write_its_state() throws Throwable {
        RecordingSimulationPluginSource.Recording silent = new RecordingSimulationPluginSource.Recording();
        RecordingSimulationPluginSource.Recording writing = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[2];

        writing.setSnapshotForm(true);

        RecordingSimulationPluginSource.record(silent, () -> games[0] = Game.create(null, createMap(), 1));
        RecordingSimulationPluginSource.record(writing, () -> games[1] = Game.create(null, createMap(), 1));

        Assertions.assertFalse(games[0].canSnapshot());
        Assertions.assertFalse(games[0].getEngineGame().canSnapshot(), "a plugin without a snapshot form keeps its game from snapshots");
        Assertions.assertTrue(games[1].getEngineGame().canSnapshot());
        Assertions.assertTrue(Game.create(null, createMap(), 1).getEngineGame().canSnapshot(), "a game without plugins can snapshot");
    }

    @Test
    void can_snapshot_should_require_every_game_plugin_that_writes_its_state_to_have_a_snapshot_form() throws Throwable {
        Game[] games = new Game[2];

        MemoryReadingPluginSource.count(new MemoryReadingPluginSource.Counting(false), () -> games[0] = Game.create(null, createMap(), 1));
        MemoryReadingPluginSource.count(new MemoryReadingPluginSource.Counting(true), () -> games[1] = Game.create(null, createMap(), 1));

        Assertions.assertEquals(1, games[0].getPlugins().length);
        Assertions.assertFalse(games[0].getEngineGame().canSnapshot(), "a game plugin without a snapshot form keeps its game from snapshots");
        Assertions.assertTrue(games[1].getEngineGame().canSnapshot());
        Assertions.assertTrue(games[0].canSnapshot(), "the game plugins are a part of their own");
    }

    @Test
    @RequiresInstallation
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, game -> game, SnapshotRoundTripScenario.copyFromLaterGame(gameData, game -> game));
        }
    }

    @Test
    @RequiresInstallation
    void a_restored_game_with_computer_players_matches_the_captured_game_and_its_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            checkWholeGameRoundTrip(gameData, GameTestResources.REPLAY_TERRAN_VS_COMPUTER);
        }
    }

    @Test
    @RequiresInstallation
    void a_restored_game_on_an_eud_map_matches_the_captured_game_and_its_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            checkWholeGameRoundTrip(gameData, GameTestResources.REPLAY_EUD_WORM_GROWING);
        }
    }

    @Test
    @RequiresInstallation
    void write_snapshot_should_change_no_psi_provider_selection_image_or_later_tick() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkCapture(() -> startWithProvidersAndSelection(gameData), GameTest::describeProvidersAndSelectionImages);
        }
    }
}
