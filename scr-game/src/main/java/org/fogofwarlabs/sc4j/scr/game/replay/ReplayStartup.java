package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkSection;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySettings;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPlayerPhase;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepRecession;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.UnitPhase;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.map.MapUnitLoader;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.ProductionStatistics;
import org.fogofwarlabs.sc4j.scr.game.player.StartLocation;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.presentation.ObserverOverlay;
import org.fogofwarlabs.sc4j.scr.game.resource.ResourceAreas;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.VictoryCondition;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.visibility.MapVisibility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Prepares the game of a replay or live start for its startup phases: creates or takes its world, keeps the map's trigger data, and creates
 * its frame contexts ({@link #createFrame}) and trigger context ({@link #createTriggers}). Creating it runs no startup phase.
 */
public final class ReplayStartup {
    private static final int INITIAL_PLAYER_UPDATE_COUNTDOWN = 60;
    private static final int INITIAL_UNIT_STATUS_REFRESH_COUNTDOWN = 15;
    private static final int INITIAL_UNIT_STATUS_REFRESH_CYCLE = 6;

    /**
     * The two values of the players game option ({@link ReplaySettings#getRestrictionFlags()}) with which the Melee computer scripts start.
     */
    private static final int FIRST_MELEE_SCRIPT_PLAYERS_OPTION = 1;
    private static final int SECOND_MELEE_SCRIPT_PLAYERS_OPTION = 3;

    /**
     * Checks whether the replay header settings start the Melee computer scripts.
     *
     * @param settings the replay header settings
     * @return {@code true} if the players option is {@code 1} or {@code 3} and the victory condition, initial units or tournament option is set, {@code false} otherwise
     */
    static boolean startsMeleeScripts(@NotNull ReplaySettings settings) {
        int players = settings.getRestrictionFlags();

        if (players != FIRST_MELEE_SCRIPT_PLAYERS_OPTION && players != SECOND_MELEE_SCRIPT_PLAYERS_OPTION) {
            return false;
        }

        return settings.getVictoryCondition() != 0 || settings.getCreateInitialUnits() != 0 || settings.getTournamentMode() != 0;
    }

    /**
     * Checks that a replay's game can start: its victory condition has a trigger resource for the subtype value, and a map-settings game's map
     * has triggers.
     *
     * @return the victory condition of the replay
     * @throws UnsupportedOperationException if the game start fails
     */
    private static @NotNull VictoryCondition checkStart(@NotNull ReplayFile replay, @NotNull ChkFile mapFile) {
        ReplaySettings settings = replay.getHeader().getSettings();
        VictoryCondition victory = VictoryCondition.of(settings.getVictoryCondition());

        if (!victory.acceptsSubtypeValue(settings.getSubtypeValue())) {
            throw Exceptions.newUnsupportedOperationException("Game start fails: {0} has no trigger resource for subtype value {1}.",
                                                              victory,
                                                              settings.getSubtypeValue());
        }

        if (settings.usesMapSettings() && mapFile.getSections(ChkFile.TRIGGER_SECTION).isEmpty()) {
            throw Exceptions.newUnsupportedOperationException("Map-settings loading requires the TRIG section.");
        }

        return victory;
    }

    /**
     * Creates the world of a replay's start once the start passes its checks ({@link #checkStart}).
     *
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the game start fails or the game mode is not represented
     */
    private static @NotNull Game createWorld(@NotNull ReplayFile replay,
                                             @NotNull ChkFile mapFile,
                                             @NotNull GameData gameData,
                                             @NotNull ReplayInitialization initialization,
                                             int viewportWidth, int viewportHeight,
                                             int instructionLimit) throws IOException {
        checkStart(replay, mapFile);

        return ReplayLoaderUtils.createInitializedReplayWorld(initialization,
                                                              replay, mapFile,
                                                              gameData,
                                                              viewportWidth, viewportHeight,
                                                              instructionLimit);
    }


    private final @NotNull ReplayInitialization initialization;
    /**
     * The trigger resource of the victory condition ({@link VictoryCondition#getTriggerFile}), or {@code null}.
     */
    private final @Nullable String victoryTriggers;
    /**
     * A team game's leader slots ({@link ReplayLoaderUtils#getTeamLeaders}), or {@code null}.
     */
    private final int @Nullable [] teamLeaders;

    private final @NotNull List<byte @NotNull []> mapTriggers;
    private final @NotNull List<byte @NotNull []> mapLocations;
    private final @NotNull List<byte @NotNull []> mapUnitProperties;

    private final @NotNull Game game;

    private final @NotNull MapVisibility visibility;
    private final ProjectilePhase.@NotNull Context projectiles;

    /**
     * Creates a {@link ReplayStartup} instance and creates the game's world with its map objects from the installed data.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param initialization   the start inputs
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the game type, the map triggers or the start locations are not supported, or required state is not initialized
     */
    public ReplayStartup(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         @NotNull ReplayInitialization initialization,
                         int viewportWidth, int viewportHeight,
                         int instructionLimit) throws IOException {
        this(replay, mapFile, gameData, initialization,
             createWorld(replay, mapFile, gameData, initialization, viewportWidth, viewportHeight, instructionLimit),
             instructionLimit);
    }

    /**
     * Creates a {@link ReplayStartup} instance over the game of the replay created from the start's setup
     * ({@link ReplayLoaderUtils#createReplaySetup}) with the start's player relations and settings ({@link ReplayLoaderUtils#finishReplayWorld}).
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param initialization   the start inputs the setup was created with
     * @param game             the game created from the start's setup, before its startup
     * @param instructionLimit the script and movement instruction budget
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the game type, the map triggers or the start locations are not supported, or required state is not initialized
     */
    public ReplayStartup(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         @NotNull ReplayInitialization initialization,
                         @NotNull Game game,
                         int instructionLimit) throws IOException {
        this.initialization = initialization;

        ReplaySettings settings = replay.getHeader().getSettings();
        VictoryCondition victory = checkStart(replay, mapFile);

        this.victoryTriggers = victory.getTriggerFile(settings.getSubtypeValue());
        this.teamLeaders     = ReplayLoaderUtils.getTeamLeaders(replay.getHeader());

        List<byte[]> mapTriggers = new ArrayList<>();
        List<byte[]> mapLocations = new ArrayList<>();
        List<byte[]> mapUnitProperties = new ArrayList<>();

        if (settings.usesMapSettings()) {
            for (ChkSection section : mapFile.getSections(ChkFile.TRIGGER_SECTION)) {
                mapTriggers.add(section.getPayload());
            }

            for (ChkSection section : mapFile.getSections(ChkFile.LOCATION_SECTION)) {
                mapLocations.add(section.getPayload());
            }

            for (ChkSection section : mapFile.getSections(ChkFile.UNIT_PROPERTIES_SECTION)) {
                mapUnitProperties.add(section.getPayload());
            }
        }

        this.mapTriggers       = mapTriggers;
        this.mapLocations      = mapLocations;
        this.mapUnitProperties = mapUnitProperties;

        this.game = game;

        MessageLines messageLines = this.game.getInterfaceLink().getMessageLines();

        try {
            messageLines.setMapStrings(mapFile.getStrings());

            ChkSection stringSection = mapFile.getStringSection();

            if (stringSection != null) {
                messageLines.setMapStringSection(new MapStringSection(stringSection.getPayload(),
                                                                      stringSection.getName().equals(ChkFile.EXTENDED_STRING_SECTION)));
            }
        } catch (RuntimeException exception) {
            messageLines.setMapStrings(null);
        }

        this.game.getGameContext().setGameHeaderSection(replay.getHeaderSection());
        messageLines.setPlayerNames(replay.getPlayerNameBytes());
        messageLines.setMultiplayerSession(this.initialization.isMultiplayerSession());
        messageLines.setReplayPlayback(!this.initialization.isLive());
        messageLines.setLocalPlayer(this.initialization.isLive() ? this.initialization.getLocalPlayer() : -1);

        int[] startPositions = new int[MapUnitLoader.START_POSITIONS_SIZE];
        int[] playerTypes = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        if (this.game.getPlayerTable().getStartLocations().size() != PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newUnsupportedOperationException("Native resource areas require the final eight-slot start buffer.");
        }

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerIndex++) {
            StartLocation start = this.game.getPlayerTable().getStartLocations().get(playerIndex);

            if (start.getOwner() != playerIndex) {
                throw Exceptions.newUnsupportedOperationException("Native start locations lost their original slot ordering.");
            }

            startPositions[playerIndex * MapUnitLoader.POSITION_COMPONENT_COUNT + MapUnitLoader.HORIZONTAL_POSITION_INDEX] = start.getX();
            startPositions[playerIndex * MapUnitLoader.POSITION_COMPONENT_COUNT + MapUnitLoader.VERTICAL_POSITION_INDEX]   = start.getY();

            playerTypes[playerIndex] = this.game.getPlayerTable().requirePlayer(playerIndex).getType();
        }

        ResourceAreas areas = new ResourceAreas(this.game, gameData.getTerrainTileset(this.game.getMap().getTileset()));

        areas.initialize(startPositions, playerTypes);
        this.game.setResourceAreas(areas);

        int regionCount = this.game.getPathSystem().requireTerrainContours().getRegions().getRegionCount();

        this.game.setComputerPlayerPhase(new ComputerPlayerPhase(this.game,
                                                                 regionCount,
                                                                 new int[]{INITIAL_PLAYER_UPDATE_COUNTDOWN,
                                                                           INITIAL_UNIT_STATUS_REFRESH_COUNTDOWN,
                                                                           INITIAL_UNIT_STATUS_REFRESH_CYCLE, 0, 0, 0, 0, 0},
                                                                 new int[regionCount * PlayerTable.PLAYABLE_PLAYER_SLOTS]));

        for (MapUnitLoader.Creation creation : this.game.getMapUnitCreations()) {
            int poolIndex = creation.getPoolIndex();

            if (poolIndex != 0 && this.game.getUnitSystem().requireUnitPool().getGeneration(poolIndex) == creation.getGeneration()) {
                this.game.requireComputerPlayerPhase().registerPreplacedUnit(this.game.getUnitSystem().requireUnitPool().getUnit(poolIndex));
            }
        }

        this.game.requireComputerPlayerPhase().initializeScripts(startsMeleeScripts(settings));

        if (victory.createsFlags()) {
            this.game.getCaptureTheFlag().createFlags(this.teamLeaders, settings.getTeamsEnabled(), instructionLimit);
        }

        this.game.setCreepRecession(new CreepRecession(0, CreepRecession.RECORD_COUNT, new int[CreepRecession.LIST_COUNT]));
        this.game.getPathSystem().requireLocalPathSearch().initializeMovementContext(false, 0);

        this.visibility = new MapVisibility(gameData.getTerrainTileset(this.game.getMap().getTileset()),
                                            initialization.createInitialMapVisibilityControls());

        if (initialization.areCheatsRefused()) {
            this.game.getGameCheats().refuseCheats();
        }

        int bulletLimit = replay.getLimits().getEffectiveValues()[GameSetup.BULLET_LIMIT];
        EntityAllocator<Projectile> bulletAllocator = this.game.findBulletAllocator();

        this.projectiles = bulletAllocator == null
                           ? new ProjectilePhase.Context(bulletLimit)
                           : new ProjectilePhase.Context(bulletAllocator, bulletLimit);
        this.projectiles.initializeEmptyLists();

        this.game.getUnitRegistrySystem().requireRegistry().populateReplayOwners(this.game, initialization.getFrameTiming().getFrameDuration());

        ObserverOverlay observer = gameData.loadObserverOverlay();

        this.game.getUnitRegistrySystem().requireRegistry().bindReplaySubscriber(observer.getRecordId(),
                                                                                 observer.getRecordType(),
                                                                                 observer.getBindingRuntimeFlags());

        ProductionStatistics statistics = this.game.getPlayerTable().requireProductionStatistics();

        statistics.initializeSample(0);

        UnitSelection selection = initialization.createSelection(this.game.getUnitSystem().requireUnitPool());

        selection.bindStatistics(statistics);
        this.game.setSelection(selection);
        this.game.getSelectionImages().updateLocalRelations();
    }

    /**
     * @return the game, before its startup phases complete
     */
    public @NotNull Game getGame() {
        return this.game;
    }


    /**
     * Creates a {@link GameFrame} instance with the phase contexts and attaches it to the game; the secondary sprite effects use the game's
     * local pool, which the replay's limits set up. The game starts with the start cheat flags of the start inputs
     * ({@link ReplayInitialization#getStartCheatFlags}).
     *
     * @param units the startup unit and panel context
     * @return the created {@link GameFrame} instance, which the game retains
     * @throws IllegalStateException if the frame contexts are already attached
     */
    public @NotNull GameFrame createFrame(UnitPhase.@NotNull Context units) {
        if (this.game.getFrame() != null) {
            throw Exceptions.newIllegalStateException("Native startup frame contexts are already attached.");
        }

        this.visibility.setCheatFlags(this.initialization.getStartCheatFlags());

        GameFrame frame = new GameFrame(units,
                                        this.initialization.createMovementContext(),
                                        this.projectiles,
                                        this.game.getSpriteSystem(),
                                        this.visibility);

        this.game.setFrame(frame);

        return frame;
    }

    /**
     * Creates a {@link ScrTriggerContext} instance with the classic triggers initialized from the player outcomes, the map's triggers,
     * locations and unit properties, and the victory condition's triggers.
     *
     * @param playerOutcomes      the outcome bytes of the eight players
     * @param decodedSessionState the decoded session state
     * @return the created {@link ScrTriggerContext} instance
     * @throws IOException                   if the installed trigger resource cannot be read
     * @throws IllegalArgumentException      if the outcomes are not eight bytes
     * @throws IllegalStateException         if a playable player slot is empty
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the unit accounting or the player relations are not initialized
     */
    public @NotNull ScrTriggerContext createTriggers(byte @NotNull [] playerOutcomes, int decodedSessionState) throws IOException {
        if (playerOutcomes.length != PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Replay trigger outcomes require eight players.");
        }

        ScrTriggerContext triggers = new ScrTriggerContext();
        Player[] triggerPlayers = new Player[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int player = 0; player < triggerPlayers.length; player++) {
            triggerPlayers[player] = this.game.getPlayerTable().requirePlayer(player);
            triggerPlayers[player].setVictoryState(playerOutcomes[player]);
        }

        // The active-player walk visits the team leaders only in a multiplayer game; it decides the initially active players.
        triggers.setTeamLeaders(this.initialization.isMultiplayerSession() ? this.teamLeaders : null);
        triggers.initializeClassicPlayerRecords(triggerPlayers);

        for (byte[] locations : this.mapLocations) {
            triggers.loadLocations(locations);
        }

        for (byte[] properties : this.mapUnitProperties) {
            triggers.loadUnitProperties(properties);
        }

        for (byte[] records : this.mapTriggers) {
            triggers.loadRecords(records);
        }

        if (this.victoryTriggers != null) {
            triggers.loadAllPlayersResource(this.game.requireGameData().readInstalledFile(this.victoryTriggers));
        }

        triggers.setComputerPhase(this.game.getComputerPlayerPhase());
        triggers.initializeEvaluation(this.game.getPlayerTable().requireUnitAccounting(),
                                      this.game.getPlayerTable().requirePlayerRelations(),
                                      this.initialization.createTriggerEvaluationControls(decodedSessionState));

        return triggers;
    }
}
