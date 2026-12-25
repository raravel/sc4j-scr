package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStorageConstructor;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the Terran-versus-computer replay ({@link GameTestResources#REPLAY_TERRAN_VS_COMPUTER}) to an early frame, as a replay or as a live game of
 * its human player, and creates completed units in its running game inside a command dispatch.
 * <p>
 * It also reads a replay of the test resources as an engine playback, gives the players of a running game psi providers, finds the units of a
 * player that a selection can hold, and advances the turn count of a game.
 */
public final class RunningGameScenario {
    /**
     * The computer player of the replay.
     */
    public static final int COMPUTER = 0;
    /**
     * The human player of the replay.
     */
    public static final int HUMAN = 1;

    /**
     * The instruction limit shared by the game tests for runtimes, created units and game calls.
     */
    public static final int INSTRUCTION_LIMIT = 100_000;
    /**
     * The viewport width in pixels shared by the game tests.
     */
    public static final int VIEWPORT_WIDTH = 640;
    /**
     * The viewport height in pixels shared by the game tests, used with {@link #VIEWPORT_WIDTH}.
     */
    public static final int VIEWPORT_HEIGHT = 480;

    private static final int START_FRAME = 200;

    private static final int CREATION_TAG_OWNER_SHIFT = 8;

    /**
     * The positions of the Pylons of {@link #createPsiProviders}.
     */
    private static final int PYLON_X = 3560;
    private static final int SECOND_PYLON_X = 3720;
    private static final int PYLON_Y = 2160;

    /**
     * Starts the replay and runs it to its start frame.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the started replay runtime
     * @throws IOException if the replay cannot be read
     */
    public static @NotNull ReplayRuntime start(@NotNull GameData gameData) throws IOException {
        return run(createRuntime(readReplay(), gameData));
    }

    /**
     * Starts a replay of the test resources as a client plays it back, with the local interface state a client supplies before session startup
     * and the replay file as the game's source file, and runs it to the start frame.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param replay   the replay resource name ({@link GameTestResources}), a replay that contains its map
     * @return the started replay runtime
     * @throws IOException if the replay or the installed text files cannot be read
     */
    public static @NotNull ReplayRuntime startClientReplay(@NotNull GameData gameData, @NotNull String replay) throws IOException {
        return startClientReplay(gameData, replay, false);
    }

    /**
     * Starts a replay of the test resources as a client plays it back ({@link #startClientReplay(GameData, String)}), with a replay player that
     * seeks back through the snapshots of its timeline or plays forward only ({@link ReplayRuntime#setSeekBack}).
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param replay   the replay resource name ({@link GameTestResources}), a replay that contains its map
     * @param seekBack whether the replay player seeks back
     * @return the started replay runtime
     * @throws IOException if the replay or the installed text files cannot be read
     */
    public static @NotNull ReplayRuntime startClientReplay(@NotNull GameData gameData, @NotNull String replay, boolean seekBack) throws IOException {
        return startClientReplay(gameData, GameTestResources.getPath(replay), seekBack);
    }

    /**
     * Starts a replay file as a client plays it back ({@link #startClientReplay(GameData, String, boolean)}), such as a replay of an external
     * corpus.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param replay   the replay file, a replay that contains its map
     * @param seekBack whether the replay player seeks back
     * @return the started replay runtime
     * @throws IOException if the replay or the installed text files cannot be read
     */
    public static @NotNull ReplayRuntime startClientReplay(@NotNull GameData gameData, @NotNull Path replay, boolean seekBack) throws IOException {
        byte[] contents = Files.readAllBytes(replay);
        ReplayRuntime runtime = createRuntime(ReplayFile.parse(contents), gameData);

        LiveMapGameScenario.prepareInterface(runtime.getGame());
        runtime.setSourceFile(GameSourceFile.create(replay, contents));
        runtime.setSeekBack(seekBack);

        return run(runtime);
    }

    /**
     * Starts a replay file as the client of a machine of its own plays it back ({@link #startClientReplay(GameData, Path, boolean)}), with its
     * own unit finder search counter ({@link LiveMapGameScenario#separateSearchCounter}), so several runtimes in one process stand for several
     * machines.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param replay   the replay file, a replay that contains its map
     * @param seekBack whether the replay player seeks back
     * @return the started replay runtime
     * @throws IOException if the replay or the installed text files cannot be read
     */
    public static @NotNull ReplayRuntime startMachineClientReplay(@NotNull GameData gameData, @NotNull Path replay, boolean seekBack) throws IOException {
        byte[] contents = Files.readAllBytes(replay);
        ReplayRuntime runtime = createRuntime(ReplayFile.parse(contents), gameData);

        LiveMapGameScenario.prepareInterface(runtime.getGame());
        LiveMapGameScenario.separateSearchCounter(runtime.getGame());
        runtime.setSourceFile(GameSourceFile.create(replay, contents));
        runtime.setSeekBack(seekBack);

        return run(runtime);
    }

    /**
     * Starts the replay as a live game whose local player is {@link #HUMAN} and runs it to its start frame.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the started live game runtime
     * @throws IOException if the replay cannot be read
     */
    public static @NotNull ReplayRuntime startLiveGame(@NotNull GameData gameData) throws IOException {
        ReplayFile replay = readReplay();
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(mapData);

        return run(ReplayRuntime.createLiveGame(replay, ChkFile.parseTolerant(mapData), gameData, HUMAN,
                                                VIEWPORT_WIDTH, VIEWPORT_HEIGHT, INSTRUCTION_LIMIT));
    }

    /**
     * Creates a {@link ReplayRuntime} instance that plays a replay on the map stored in the replay, with the shared viewport
     * ({@link #VIEWPORT_WIDTH} by {@link #VIEWPORT_HEIGHT}) and the shared {@link #INSTRUCTION_LIMIT}. The runtime is not started.
     *
     * @param replay   the replay, which must contain its map
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException if the map of the replay cannot be parsed
     */
    public static @NotNull ReplayRuntime createRuntime(@NotNull ReplayFile replay, @NotNull GameData gameData) throws IOException {
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(mapData, "The replay has no map data.");

        return new ReplayRuntime(replay, ChkFile.parseTolerant(mapData), gameData, VIEWPORT_WIDTH, VIEWPORT_HEIGHT, INSTRUCTION_LIMIT);
    }

    /**
     * Reads a replay of the test resources as an engine playback of the native replay format ({@link ScrReplayFormat#readPlayback}).
     *
     * @param gameData the installed game data, which must stay open while the playback is used
     * @param replay   the replay resource name ({@link GameTestResources}), a replay that contains its map
     * @return the read playback
     * @throws IOException if the replay cannot be read
     */
    public static @NotNull GamePlayback readPlayback(@NotNull GameData gameData, @NotNull String replay) throws IOException {
        GamePlayback playback = new ScrReplayFormat(gameData).readPlayback(Files.readAllBytes(GameTestResources.getPath(replay)));

        Assertions.assertNotNull(playback, "The replay has no playback.");

        return playback;
    }

    /**
     * Reads the Terran-versus-computer replay.
     *
     * @return the parsed replay
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayFile readReplay() throws IOException {
        Path path = GameTestResources.getPath(GameTestResources.REPLAY_TERRAN_VS_COMPUTER);

        return ReplayFile.parse(Files.readAllBytes(path));
    }

    /**
     * Starts a runtime and runs it to the start frame.
     *
     * @param runtime the created runtime
     * @return the started runtime
     */
    private static @NotNull ReplayRuntime run(@NotNull ReplayRuntime runtime) {
        runtime.start(0);

        Game game = runtime.getGame();

        while (game.getCurrentFrame() < START_FRAME) {
            Assertions.assertTrue(runtime.step(0));
        }

        return runtime;
    }

    /**
     * Runs the body inside a command dispatch of the runtime's game.
     *
     * @param runtime the started replay runtime
     * @param body    the body to run
     */
    public static void runInCommandDispatch(@Nullable ReplayRuntime runtime, @NotNull Runnable body) {
        Assertions.assertNotNull(runtime);

        GameExecutionScope scope = runtime.getGame().getExecutionScope();

        Assertions.assertNotNull(scope);

        scope.beginCommandDispatch();

        try {
            body.run();
        } finally {
            scope.endCommandDispatch();
        }
    }

    /**
     * Creates a {@link Unit} instance as a completed unit at a position clamped to the map.
     *
     * @param game      the running game
     * @param unitType  the unit type
     * @param positionX the horizontal position
     * @param positionY the vertical position
     * @param owner     the owning player
     * @return the created {@link Unit} instance
     */
    public static @NotNull Unit createUnit(@NotNull Game game, int unitType, int positionX, int positionY, int owner) {
        GameData unitData = game.getGameData();

        Assertions.assertNotNull(unitData);

        ScrUnitTypeView units = unitData.getUnitTypes();
        UnitCreationContext creation = game.getUnitSystem().getUnitCreationContext();

        Assertions.assertNotNull(creation);

        int horizontal = UnitPositioning.clampCoordinate(positionX,
                                                         units.getDimensionLeft(unitType), units.getDimensionRight(unitType),
                                                         game.getMap().getWidth() * TerrainTileset.TILE_SIZE,
                                                         0);
        int vertical = UnitPositioning.clampCoordinate(positionY,
                                                       units.getDimensionUp(unitType), units.getDimensionDown(unitType),
                                                       game.getMap().getHeight() * TerrainTileset.TILE_SIZE,
                                                       UnitPositioning.MAP_BOTTOM_MARGIN);
        UnitStorageConstructor creationConstructor = game.getUnitStorageConstructor();
        UnitAccounting creationAccounting = game.getPlayerTable().getUnitAccounting();

        Assertions.assertNotNull(creationAccounting);

        Unit unit = creationConstructor.create(creation,
                                               creationAccounting,
                                               unitType,
                                               horizontal, vertical,
                                               owner,
                                               owner | owner << CREATION_TAG_OWNER_SHIFT,
                                               INSTRUCTION_LIMIT);

        Assertions.assertNotNull(unit);

        UnitStorageConstructor completionConstructor = game.getUnitStorageConstructor();
        Player completionPlayer = game.getPlayerTable().getPlayer(owner);

        Assertions.assertNotNull(completionPlayer);
        Assertions.assertTrue(completionConstructor.tryComplete(creation, unit, completionPlayer.getType(), INSTRUCTION_LIMIT));

        return unit;
    }

    /**
     * Creates a completed Pylon of each player of the replay inside a command dispatch and makes both psi providers, as their first order does.
     *
     * @param runtime the started replay runtime
     */
    public static void createPsiProviders(@NotNull ReplayRuntime runtime) {
        Game game = runtime.getGame();

        runInCommandDispatch(runtime, () -> {
            Unit first = createUnit(game, ScrUnitIds.PROTOSS_PYLON, PYLON_X, PYLON_Y, COMPUTER);
            Unit second = createUnit(game, ScrUnitIds.PROTOSS_PYLON, SECOND_PYLON_X, PYLON_Y, HUMAN);

            game.getPsi().initializeProvider(first, INSTRUCTION_LIMIT);
            game.getPsi().initializeProvider(second, INSTRUCTION_LIMIT);
        });

        Assertions.assertNotEquals(0, game.getPsi().getFirstProviderIndex());
    }

    /**
     * Finds the shown units of a player that may join a selection of more than one unit ({@link UnitSelection#canSelectMultiple}), in the order of
     * the active unit list, at most {@link UnitSelection#MAXIMUM_SELECTED}.
     *
     * @param game  the running game
     * @param owner the player
     * @return the found units, at least one
     */
    public static @NotNull Unit @NotNull [] findSelectableUnits(@NotNull Game game, int owner) {
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        ScrUnitTypeView unitTypes = game.requireGameData().getUnitTypes();
        List<Unit> units = new ArrayList<>();

        for (int poolIndex = pool.getFirstCreatedIndex(true); poolIndex != 0; poolIndex = pool.getNextCreatedIndex(poolIndex)) {
            Unit unit = pool.getUnit(poolIndex);
            Sprite sprite = unit.getSpriteOrNull();

            if (unit.getOwnerIndex() == owner && sprite != null && (sprite.getFlags() & Sprite.FLAG_HIDDEN) == 0 &&
                UnitSelection.canSelectMultiple(unitTypes, unit)) {
                units.add(unit);
            }

            if (units.size() == UnitSelection.MAXIMUM_SELECTED) {
                break;
            }
        }

        Assertions.assertFalse(units.isEmpty(), "The player has no unit a selection can hold.");

        return units.toArray(new Unit[0]);
    }

    /**
     * Increments the turn count of a game by a number of turn steps, as the session does.
     *
     * @param game  the game
     * @param turns the number of turn steps
     */
    public static void advanceTurns(@NotNull Game game, int turns) {
        for (int turn = 0; turn < turns; turn++) {
            game.incrementTurnCount();
        }
    }


    /**
     * Creates a {@link RunningGameScenario} instance.
     */
    private RunningGameScenario() {
    }
}
