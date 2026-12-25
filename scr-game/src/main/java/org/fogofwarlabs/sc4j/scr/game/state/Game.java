package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerSystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.load.ScrContentImporter;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.ability.*;
import org.fogofwarlabs.sc4j.scr.game.ai.*;
import org.fogofwarlabs.sc4j.scr.game.combat.*;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepRecession;
import org.fogofwarlabs.sc4j.scr.game.creep.ScrCreepSystem;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.frame.*;
import org.fogofwarlabs.sc4j.scr.game.map.*;
import org.fogofwarlabs.sc4j.scr.game.modifier.ScrStatModifierUtils;
import org.fogofwarlabs.sc4j.scr.game.modifier.ScrStatModifiers;
import org.fogofwarlabs.sc4j.scr.game.movement.*;
import org.fogofwarlabs.sc4j.scr.game.order.*;
import org.fogofwarlabs.sc4j.scr.game.path.PathSystem;
import org.fogofwarlabs.sc4j.scr.game.path.ScrPathfindingSystem;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatTextOverrides;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.scr.game.production.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayFrameRunner;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.replay.WorldStart;
import org.fogofwarlabs.sc4j.scr.game.resource.*;
import org.fogofwarlabs.sc4j.scr.game.session.LocalInterfaceEffects;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.sprite.*;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.terrain.Foliage;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.trigger.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.ScrGameUnitBounds;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.ScrSpatialIndex;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.fogofwarlabs.sc4j.scr.game.visibility.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents the SC:R game system of an engine game ({@link #SYSTEM_KEY}), created from an explicit {@link GameSetup}
 * ({@link #create(GameSetup)}). It owns the game's systems, one instance each. Data-owning systems hold the state ({@link PlayerTable},
 * {@link UnitSystem}, {@link SpriteSystem}, {@link PathSystem}, {@link GameContext}, {@link InterfaceLink} and the owners installed by world
 * initialization); those that hold state of their own are engine systems registered under their keys ({@link #register}). Behavior systems
 * ({@link UnitAttack}, {@link IscriptExecutor}, ...) hold the rules and reach each other through this object.
 * <p>
 * Pool construction and world readiness are separate lifecycle steps; optional execution contexts stay absent until their inputs are
 * established. The state hash mixes the represented game fields. It is not the sync checksum of the native game.
 * <p>
 * The engine game holds the random generator (the {@link LcgRandom} of the setup's random seed) and the tick clock. The native frame counter is
 * this game's own state ({@link #getCurrentFrame()}): EUD writes store it and only a tick that runs a frame advances it. The SC:R units,
 * bullets, images, sprites, sprite effects and orders are engine entities in pools of their own layouts ({@link #register}). The secondary
 * sprite effects of the fog sprites and the selection nodes follow the local player and live in local pools; the local interface bytes of the
 * units and the view marks of the sprites are local columns ({@link UnitInterfaceState}, {@link SpriteViewMarks}).
 * <p>
 * The state hash covers the state this game system keeps itself ({@link #contributeStateHash}) and the state of each data-owning system. The
 * state snapshot holds this game system's part ({@link #writeSnapshot}), the simulation plugins included, and the game plugins through
 * {@link ScrGamePluginSystem}. The values that follow the local machine are in the local section ({@link #writeLocalSnapshot}) and are linked
 * or rebuilt after a restore ({@link #rebuildLocalState}). The C runtime generator and the values the client supplies before every tick are
 * per-tick machine inputs ({@link #writeMachineInputs}); the client's writes to the local state between ticks run through the engine game's
 * local action journal ({@link InterfaceLink#runLocalAction}). A game whose simulation plugins or game plugins cannot write their state takes
 * no snapshot ({@link #canSnapshot()}, {@link ScrGamePluginSystem#canSnapshot()}).
 */
public final class Game implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor, MachineInputSource,
                                   LocalStateRebuilder, AutoCloseable {
    /**
     * The key of the SC:R game system.
     */
    public static final @NotNull SystemKey<Game> SYSTEM_KEY = SystemKey.of("scr.game", Game.class);
    /**
     * Creates the engine games of setups that carry an SC:R setup ({@link GameSetup#OPTION}): the engine game of the SC:R game of that setup
     * ({@link #create(GameSetup)}).
     */
    public static final @NotNull GameFactory FACTORY = setup -> create(setup.getOptions().get(GameSetup.OPTION)).getEngineGame();

    /**
     * The cheat option byte that permits cheats.
     */
    private static final int CHEATS_PERMITTED = 1;
    /**
     * The one-based {@code stat_txt} ID of the name of unit type {@code 0}; the names of the other types follow.
     */
    private static final int FIRST_UNIT_NAME_STRING = 1;
    /**
     * The state snapshot value of a game that did not end.
     */
    private static final int NO_GAME_END = -1;

    /**
     * The definition of SC:R games without game data, as {@link #register} sets it up without content; games with game data use the definition
     * of their installed data, which also holds the content ({@link GameData#getGameDefinition()}).
     */
    private static final @NotNull GameDefinition DEFINITION = register(new GameDefinition.Builder()).build();

    /**
     * Registers the SC:R simulation on a game definition: the SC:R stats ({@link ScrStats}) and upgrade effects ({@link ScrStatModifierUtils}), the
     * terrain layers ({@link ScrTerrainLayers}), the SC:R random generator ({@link LcgRandom#FACTORY}), the tick rate of the fastest game speed
     * ({@link GameSpeed#getTickRate(int)}) and the SC:R unit bounds ({@link ScrGameUnitBounds#FACTORY}). The engine unit lifecycle counts no units.
     * <p>
     * The SC:R unit pool is the engine unit pool ({@link UnitPoolLayout}, {@link UnitPool#MAXIMUM_CAPACITY} slots unless the setup's unit limit
     * sets them, and a scratch slot, {@link UnitPool#acquireScratch()}). The bullets, images, sprites, sprite effects and orders are empty pools of
     * their own layouts ({@link BulletPoolLayout}, {@link SpriteImagePoolLayout}, {@link SpritePoolLayout}, {@link SpriteEffectPoolLayout},
     * {@link OrderPoolLayout}). The secondary sprite effects and the selection nodes are empty local pools ({@link SelectionImagePoolLayout}), which
     * the state hash and the snapshot leave out.
     * <p>
     * The systems are the SC:R game system, which a setup's {@link GameSetup#OPTION} creates, the data-owning systems it creates, in the order of
     * their parts in the state hash, with the trigger context system ({@link ScrTriggerContextSystem}) and the unit registry system
     * ({@link ScrUnitRegistrySystem}) of the machine scope, as no game rule outside the triggers reads trigger state and none reads the unit
     * registry, the SC:R systems under the engine system keys ({@link ScrOrderSystem}, {@link ScrRequirementSystem}, {@link ScrProjectileSystem},
     * {@link ScrTriggerSystem}, {@link ScrComputerPlayerSystem}, {@link UnitSounds} and the stateless views), the game plugin system
     * ({@link ScrGamePluginSystem}) and the SC:R hooks ({@link ScrHooks#register}). The tick phases are the steps of the {@link FrameSequence} in
     * native order, with the trigger system's phase between the foliage and the display clock steps. A setup with a world start runs the world
     * initialization ({@link WorldStart#INITIALIZER}) and the map objects ({@link WorldStart#POPULATOR}).
     *
     * @param definition the open definition builder
     * @return the definition builder
     * @throws IllegalStateException if the definition is built
     */
    public static GameDefinition.@NotNull Builder register(GameDefinition.@NotNull Builder definition) {
        for (Stat<UnitType> stat : ScrStats.getTypes()) {
            definition.getContent().register(stat);
        }

        ScrStatModifierUtils.register(definition.getContent());
        ScrTerrainLayers.register(definition);

        return ScrHooks.register(definition).setRandomFactory(LcgRandom.FACTORY)
                       .setTickRate(GameSpeed.getTickRate(GameSpeed.FASTEST))
                       .setCountingUnits(false)
                       .setPoolCapacity(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND, UnitPool.MAXIMUM_CAPACITY)
                       .setPoolLayout(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND, UnitPoolLayout.INSTANCE)
                       .setScratchSlot(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND, true)
                       .setPoolCapacity(Projectile.KIND, 0)
                       .setPoolLayout(Projectile.KIND, BulletPoolLayout.INSTANCE)
                       .addEntityKind(SpriteImage.KIND)
                       .setPoolCapacity(SpriteImage.KIND, 0)
                       .setPoolLayout(SpriteImage.KIND, SpriteImagePoolLayout.INSTANCE)
                       .setPoolScope(SpriteImage.KIND, StateScope.MACHINE)
                       .addEntityKind(Sprite.KIND)
                       .setPoolCapacity(Sprite.KIND, 0)
                       .setPoolLayout(Sprite.KIND, SpritePoolLayout.INSTANCE)
                       .setPoolScope(Sprite.KIND, StateScope.MACHINE)
                       .addEntityKind(SpriteEffect.KIND)
                       .setPoolCapacity(SpriteEffect.KIND, 0)
                       .setPoolLayout(SpriteEffect.KIND, SpriteEffectPoolLayout.INSTANCE)
                       .addEntityKind(OrderPool.Order.KIND)
                       .setPoolCapacity(OrderPool.Order.KIND, 0)
                       .setPoolLayout(OrderPool.Order.KIND, OrderPoolLayout.INSTANCE)
                       .addEntityKind(SpriteEffect.SECONDARY_KIND)
                       .setPoolCapacity(SpriteEffect.SECONDARY_KIND, 0)
                       .setPoolLayout(SpriteEffect.SECONDARY_KIND, SpriteEffectPoolLayout.SECONDARY)
                       .setPoolScope(SpriteEffect.SECONDARY_KIND, StateScope.LOCAL)
                       .addEntityKind(SpriteImage.SELECTION_CIRCLE_KIND)
                       .setPoolCapacity(SpriteImage.SELECTION_CIRCLE_KIND, 0)
                       .setPoolLayout(SpriteImage.SELECTION_CIRCLE_KIND, SelectionImagePoolLayout.CIRCLES)
                       .setPoolScope(SpriteImage.SELECTION_CIRCLE_KIND, StateScope.LOCAL)
                       .addEntityKind(SpriteImage.HEALTH_BAR_KIND)
                       .setPoolCapacity(SpriteImage.HEALTH_BAR_KIND, 0)
                       .setPoolLayout(SpriteImage.HEALTH_BAR_KIND, SelectionImagePoolLayout.HEALTH_BARS)
                       .setPoolScope(SpriteImage.HEALTH_BAR_KIND, StateScope.LOCAL)
                       .setUnitBounds(ScrGameUnitBounds.FACTORY)
                       .useSystem(SYSTEM_KEY, context -> new Game(context.getSetup().getOptions().get(GameSetup.OPTION)))
                       .useSystem(PlayerTable.KEY, context -> context.require(SYSTEM_KEY).playerTable)
                       .useSystem(PathSystem.KEY, context -> context.require(SYSTEM_KEY).pathSystem)
                       .useSystem(ScrTriggerContextSystem.KEY, context -> context.require(SYSTEM_KEY).triggerContextSystem)
                       .setSystemScope(ScrTriggerContextSystem.KEY, StateScope.MACHINE)
                       .useSystem(ScrUnitRegistrySystem.KEY, context -> context.require(SYSTEM_KEY).unitRegistrySystem)
                       .setSystemScope(ScrUnitRegistrySystem.KEY, StateScope.MACHINE)
                       .useSystem(UnitSystem.KEY, context -> context.require(SYSTEM_KEY).unitSystem)
                       .useSystem(GameContext.KEY, context -> context.require(SYSTEM_KEY).gameContext)
                       .useSystem(ScrResourceAreaSystem.KEY, context -> context.require(SYSTEM_KEY).resourceAreaSystem)
                       .useSystem(SpriteSystem.KEY, context -> context.require(SYSTEM_KEY).spriteSystem)
                       .setSystemScope(SpriteSystem.KEY, StateScope.MACHINE)
                       .useSystem(ScrCreepSystem.KEY, context -> context.require(SYSTEM_KEY).creepSystem)
                       .useSystem(ScrSightSystem.KEY, context -> context.require(SYSTEM_KEY).sightSystem)
                       .useSystem(OrderSystem.KEY, context -> new ScrOrderSystem())
                       .useSystem(RequirementSystem.KEY, context -> new ScrRequirementSystem())
                       .useSystem(EconomySystem.KEY, context -> new ScrEconomySystem())
                       .useSystem(HarvestSystem.KEY, context -> new ScrHarvestSystem())
                       .useSystem(SpatialIndex.KEY, context -> new ScrSpatialIndex())
                       .useSystem(VisibilitySystem.KEY, context -> new ScrVisibilitySystem())
                       .useSystem(CollisionSystem.KEY, context -> new ScrCollisionSystem())
                       .useSystem(PathfindingSystem.KEY, context -> new ScrPathfindingSystem())
                       .useSystem(MovementSystem.KEY, context -> new ScrMovementSystem())
                       .useSystem(CombatSystem.KEY, context -> new ScrCombatSystem())
                       .useSystem(ProjectileSystem.KEY, context -> new ScrProjectileSystem())
                       .useSystem(ProductionSystem.KEY, context -> new ScrProductionSystem())
                       .useSystem(ResearchSystem.KEY, context -> new ScrResearchSystem())
                       .useSystem(RallyPoints.KEY, context -> new ScrRallyPoints())
                       .useSystem(ConstructionSystem.KEY, context -> new ScrConstructionSystem())
                       .useSystem(TriggerSystem.KEY, context -> new ScrTriggerSystem())
                       .useSystem(ComputerPlayerSystem.KEY, context -> new ScrComputerPlayerSystem())
                       .useSystem(SoundEffects.KEY, context -> context.require(SYSTEM_KEY).unitSounds)
                       .useSystem(ScrGamePluginSystem.KEY, context -> context.require(SYSTEM_KEY).pluginSystem)
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.FRAME_START))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.PRODUCTION_STATISTICS))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.WORLD_BEGIN))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.CREEP))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.COMPUTER_PLAYERS))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.VISIBILITY))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.UNITS))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.BULLETS))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.FLINGIES))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.SPRITE_EFFECTS))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.WORLD_END))
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.FOLIAGE))
                       .addTickPhase(TriggerSystem.KEY)
                       .addTickPhase(SYSTEM_KEY, game -> game.frameSequence.getPhase(FrameSequence.Step.DISPLAY_CLOCK))
                       .addInitializer(WorldStart.INITIALIZER)
                       .setMapPopulator(WorldStart.POPULATOR);
    }

    /**
     * Creates a {@link Game} instance from a minimal setup with only the data, the map and the random seed
     * ({@link GameSetup#of}), as tests and previews do.
     *
     * @param gameData   the game data tables, or {@code null} for a world built without game data
     * @param map        the map
     * @param randomSeed the initial state of the random generator
     * @return the created {@link Game} instance
     */
    public static @NotNull Game create(@Nullable GameData gameData, @NotNull GameMap map, int randomSeed) {
        return create(GameSetup.of(gameData, map, randomSeed));
    }

    /**
     * Creates a {@link Game} instance from an explicit setup: the engine game of the definition of the setup's game data
     * ({@link GameData#getGameDefinition()}), or of the SC:R definition without content for a setup without game data,
     * and the setup's engine setup ({@link GameSetup#createEngineSetup()}), whose SC:R game system this is.
     *
     * @param setup the creation inputs
     * @return the created {@link Game} instance
     */
    public static @NotNull Game create(@NotNull GameSetup setup) {
        GameData gameData = setup.getGameData();
        GameDefinition definition = gameData != null ? gameData.getGameDefinition() : DEFINITION;

        return org.fogofwarlabs.sc4j.engine.game.Game.create(definition, setup.createEngineSetup()).getSystem(SYSTEM_KEY);
    }

    /**
     * Creates the definition of the games of installed data without a run: the SC:R simulation ({@link #register}) and the content of the data
     * ({@link GameData#registerContent}).
     *
     * @param installed the installed game data
     * @return the created {@link GameDefinition} instance
     */
    static @NotNull GameDefinition createDefinition(@NotNull GameData installed) {
        GameDefinition.Builder definition = register(new GameDefinition.Builder());

        installed.registerContent(definition);

        return definition.build();
    }

    /**
     * Registers the content of installed data: the SC:R content imported from the installed DAT tables, animation library, image names, added
     * unit types and added graphics ({@link ScrContentImporter}), the SC:R per-player properties ({@link PlayerProgressColumns}) and the shield
     * damage layer of every unit type ({@link ScrShieldLayer#INSTANCE}).
     *
     * @param installed the installed game data
     * @param content   the open content registry
     */
    static void registerContent(@NotNull GameData installed, @NotNull ContentRegistry content) {
        new ScrContentImporter(installed.getUnits(), installed.getWeapons(), installed.getFlingy(), installed.getSprites(), installed.getImages(),
                               installed.getOrders(), installed.getUpgrades(), installed.getTechdata(), installed.getSfxdata(),
                               installed.getIscriptLibrary(), installed.getImageNames(), installed.getAddedUnitTypes(), installed.getAddedGraphics())
                .register(content);
        PlayerProgressColumns.register(content);

        for (UnitType type : content.getTypes(UnitType.KIND).getTypes()) {
            content.addDamageLayer(type, ScrShieldLayer.INSTANCE);
        }
    }

    /**
     * Returns the reason a game ended from its state snapshot value.
     *
     * @param ordinal the ordinal of the reason, or {@link #NO_GAME_END}
     * @return the reason, or {@code null} for a game that did not end
     * @throws IOException if the value names no reason
     */
    private static @Nullable GameEnd readGameEnd(int ordinal) throws IOException {
        if (ordinal == NO_GAME_END) {
            return null;
        }

        GameEnd[] reasons = GameEnd.values();

        if (ordinal < 0 || ordinal >= reasons.length) {
            throw Exceptions.newIOException("Invalid game end {0} in the state snapshot.", ordinal);
        }

        return reasons[ordinal];
    }

    private final @NotNull GameSetup setup;
    /**
     * The setup's game data until the game attaches, then the game's own copy over the engine content.
     */
    private @Nullable GameData gameData;
    private final @NotNull GameMap map;
    private final @NotNull ScrTerrainGrid terrain;

    private @Nullable LcgRandom random;
    private final @NotNull RuntimeRandom runtimeRandom;

    private @NotNull GameRulesVersion rulesVersion;
    private @Nullable GameSettings gameSettings;
    private boolean cheatsEnabled;
    private boolean replayPlayback;
    private @Nullable PlayerSlots playerSlots;

    private org.fogofwarlabs.sc4j.engine.game.@Nullable Game engineGame;
    private @Nullable EntityAllocator<Projectile> bulletAllocator;
    private @Nullable OrderPool orderStorage;
    private @Nullable ScrHooks hooks;
    private @Nullable ScrStatModifiers statModifiers;

    private @NotNull ScrGamePlugin @NotNull [] plugins;
    private @NotNull ClassicMemorySource @NotNull [] memorySources;
    private @Nullable ScrSimulationPlugins simulationPlugins;
    private final @NotNull Map<String, byte @NotNull []> replaySections;

    private int currentFrame;
    private int turnCount;
    private int commandDispatchMarkerCount;

    private int requestedGameSpeed;
    private int updateTilesCountdown;
    private @Nullable Integer buildingPowerRefresh;

    private boolean worldInitialized;
    /**
     * The end a command gave the game, or {@code null} while the game runs.
     */
    private @Nullable GameEnd end;

    private @Nullable GameExecutionScope executionScope;
    private @Nullable GameFrame frame;
    private @Nullable ReplayFrameRunner replayFrameRunner;
    private @Nullable ReplaySession replaySession;
    private @Nullable UnitSelection selection;
    private @Nullable OrderPool orderPool;
    private @Nullable Foliage foliage;
    private @Nullable UnitStrengthTable unitStrengthTable;
    private @Nullable ComputerPlayerPhase computerPlayerPhase;

    private final @NotNull UnitPsi psi;
    private final @NotNull CostTests costTests;

    private @NotNull List<MapSpriteEffectLoader.Creation> mapSpriteEffectCreations;
    private @NotNull List<MapUnitLoader.Creation> mapUnitCreations;
    private @NotNull List<StartingUnitLoader.Creation> startingUnitCreations;

    private final @NotNull PlayerTable playerTable;
    private final @NotNull PathSystem pathSystem;
    private final @NotNull ScrTriggerContextSystem triggerContextSystem;
    private final @NotNull ScrUnitRegistrySystem unitRegistrySystem;
    private final @NotNull UnitSystem unitSystem;
    private final @NotNull GameContext gameContext;
    private final @NotNull ScrResourceAreaSystem resourceAreaSystem;
    private final @NotNull SpriteSystem spriteSystem;
    private final @NotNull ScrCreepSystem creepSystem;
    private final @NotNull ScrSightSystem sightSystem;
    private final @NotNull ScrGamePluginSystem pluginSystem;
    private final @NotNull InterfaceLink interfaceLink;

    private final @NotNull FrameSequence frameSequence;
    private final @NotNull ScrOrderBehaviors orderBehaviors;

    private final @NotNull UnitPhase unitPhase;

    private final @NotNull UnitBuildingMove unitBuildingMove;
    private final @NotNull UnitCompletion unitCompletion;
    private final @NotNull UnitEnergy unitEnergy;
    private final @NotNull UnitHealth unitHealth;
    private final @NotNull UnitInitializer unitInitializer;
    private final @NotNull UnitLifecycle unitLifecycle;
    private final @NotNull UnitOwnership unitOwnership;
    private final @NotNull UnitQueries unitQueries;
    private final @NotNull UnitRelocation unitRelocation;
    private final @NotNull UnitStatusEffects unitStatusEffects;
    private final @NotNull UnitStorageConstructor unitStorageConstructor;
    private final @NotNull UnitTimers unitTimers;

    private final @NotNull IscriptExecutor iscriptExecutor;
    private final @NotNull SelectionImages selectionImages;

    private final @NotNull MovementCollision movementCollision;
    private final @NotNull UnitFollowMovement unitFollowMovement;
    private final @NotNull UnitMovement unitMovement;
    private final @NotNull UnitMovementCollision unitMovementCollision;
    private final @NotNull UnitPointMovement unitPointMovement;
    private final @NotNull UnitSliding unitSliding;
    private final @NotNull UnitSpeed unitSpeed;
    private final @NotNull UnitTargetMovement unitTargetMovement;

    private final @NotNull SpriteVisibility spriteVisibility;
    private final @NotNull UnitBurrowing unitBurrowing;
    private final @NotNull UnitCloaking unitCloaking;
    private final @NotNull UnitVisibility unitVisibility;
    private final @NotNull LocalVision localVision;

    private final @NotNull CritterOrders critterOrders;
    private final @NotNull DoodadOrders doodadOrders;
    private @Nullable ScrOrderSystem orders;
    private final @NotNull UnitCommands unitCommands;
    private final @NotNull UnitOrderEligibility unitOrderEligibility;
    private final @NotNull UnitOrders unitOrders;
    private final @NotNull UnitRescue unitRescue;

    private final @NotNull ProjectilePhase projectilePhase;
    private final @NotNull UnitAttack unitAttack;
    private final @NotNull UnitDamage unitDamage;
    private final @NotNull UnitTargeting unitTargeting;
    private final @NotNull UnitTurret unitTurret;

    private final @NotNull PlayerDeparture playerDeparture;

    private final @NotNull LarvaSpawner larvaSpawner;
    private final @NotNull ProductionQueueCommands productionQueueCommands;
    private @Nullable ScrRequirementSystem requirements;
    private final @NotNull SupplyCheck supplyCheck;
    private final @NotNull UnitAddons unitAddons;
    private final @NotNull UnitBuildTime unitBuildTime;
    private final @NotNull UnitConstruction unitConstruction;
    private final @NotNull UnitMorphing unitMorphing;
    private final @NotNull UnitPlacement unitPlacement;
    private final @NotNull UnitPositioning unitPositioning;
    private final @NotNull UnitProduction unitProduction;
    private final @NotNull UnitRally unitRally;
    private final @NotNull UnitResearch unitResearch;
    private final @NotNull UnitTechnology unitTechnology;
    private final @NotNull UnitTerranConstruction unitTerranConstruction;
    private final @NotNull UnitTraining unitTraining;
    private final @NotNull UnitWarping unitWarping;

    private final @NotNull ArchonOrders archonOrders;
    private final @NotNull DisruptionWeb disruptionWeb;
    private final @NotNull UnitBuildingFlight unitBuildingFlight;
    private final @NotNull UnitHallucination unitHallucination;
    private final @NotNull UnitHangar unitHangar;
    private final @NotNull UnitInfestation unitInfestation;
    private final @NotNull UnitMedic unitMedic;
    private final @NotNull UnitNuclear unitNuclear;
    private final @NotNull UnitNydus unitNydus;
    private final @NotNull UnitPowerups unitPowerups;
    private final @NotNull UnitShieldBattery unitShieldBattery;
    private final @NotNull UnitSpells unitSpells;
    private final @NotNull UnitTransport unitTransport;

    private final @NotNull UnitHarvesting unitHarvesting;
    private final @NotNull UnitResourceSearch unitResourceSearch;

    private final @NotNull ComputerTerrain computerTerrain;
    private final @NotNull ComputerResources computerResources;
    private final @NotNull ComputerPlacement computerPlacement;
    private final @NotNull ComputerMilitary computerMilitary;
    private final @NotNull ComputerAttack computerAttack;
    private final @NotNull ComputerCombat computerCombat;
    private final @NotNull ComputerDefense computerDefense;
    private final @NotNull ComputerOrders computerOrders;
    private final @NotNull ComputerRequirements computerRequirements;
    private final @NotNull ComputerTargets computerTargets;
    private final @NotNull ComputerTechnology computerTechnology;
    private final @NotNull ComputerTowns computerTowns;
    private final @NotNull ComputerUnits computerUnits;
    private @Nullable ScrComputerPlayerSystem computerPlayers;

    private final @NotNull CaptureTheFlag captureTheFlag;
    private final @NotNull TriggerConditions triggerConditions;
    private final @NotNull TriggerLocations triggerLocations;
    private @Nullable ScrTriggerSystem triggers;
    private final @NotNull TriggerUnitActions triggerUnitActions;

    private final @NotNull GameCheats gameCheats;

    private final @NotNull UnitSounds unitSounds;

    private final @NotNull LocalInterfaceEffects localInterfaceEffects;

    /**
     * Creates a {@link Game} instance from an explicit setup, as the SC:R game system of a new engine game.
     * <p>
     * The setup's rules version, cheat option and players are applied, and its limits create the sprite-effect and order pools; the image, sprite and
     * unit pools follow when the engine game lays out their slots. Execution contexts and the remaining owners are installed by the ordered world
     * initialization ({@link GameLoader}). The map update countdown starts at one; order and trigger timers belong to their retained execution
     * contexts.
     *
     * @param setup the creation inputs
     */
    private Game(@NotNull GameSetup setup) {
        GameData gameData = setup.getGameData();
        GameMap map = setup.getMap();
        int[] limits = setup.getLimits();

        this.setup    = setup;
        this.gameData = gameData;
        this.map      = map;
        this.terrain  = new ScrTerrainGrid(this);

        this.random        = null;
        this.runtimeRandom = setup.getRuntimeRandom();

        this.rulesVersion   = setup.getRulesVersion();
        this.gameSettings   = null;
        this.cheatsEnabled  = setup.getCheatsEnabled() == CHEATS_PERMITTED;
        this.replayPlayback = false;
        this.playerSlots    = null;

        this.engineGame      = null;
        this.bulletAllocator = null;
        this.orderStorage    = null;
        this.hooks           = null;
        this.statModifiers   = null;

        this.plugins           = new ScrGamePlugin[0];
        this.memorySources     = new ClassicMemorySource[0];
        this.simulationPlugins = null;
        this.replaySections    = new LinkedHashMap<>();

        this.currentFrame               = 0;
        this.turnCount                  = 0;
        this.commandDispatchMarkerCount = 0;

        this.requestedGameSpeed   = -1;
        this.updateTilesCountdown = 1;
        this.buildingPowerRefresh = null;

        this.worldInitialized = false;
        this.end              = null;

        this.executionScope      = null;
        this.frame               = null;
        this.replayFrameRunner   = null;
        this.replaySession       = null;
        this.selection           = null;
        this.orderPool           = null;
        this.foliage             = null;
        this.unitStrengthTable   = null;
        this.computerPlayerPhase = null;

        this.psi       = new UnitPsi(this);
        this.costTests = new CostTests();

        this.mapSpriteEffectCreations = List.of();
        this.mapUnitCreations         = List.of();
        this.startingUnitCreations    = List.of();

        this.playerTable          = new PlayerTable(gameData);
        this.pathSystem           = new PathSystem();
        this.triggerContextSystem = new ScrTriggerContextSystem();
        this.unitRegistrySystem   = new ScrUnitRegistrySystem();
        this.unitSystem           = new UnitSystem(gameData != null ? gameData.getUnitFinderSearchCounter() : new SearchCounter());
        this.gameContext          = new GameContext(gameData, map);
        this.resourceAreaSystem   = new ScrResourceAreaSystem();
        this.spriteSystem         = new SpriteSystem();
        this.creepSystem          = new ScrCreepSystem();
        this.sightSystem          = new ScrSightSystem();
        this.pluginSystem         = new ScrGamePluginSystem(this);
        this.interfaceLink        = new InterfaceLink();

        this.frameSequence  = new FrameSequence(this);
        this.orderBehaviors = new NativeOrderTable(this).createBehaviors();

        this.unitPhase = new UnitPhase(this);

        this.unitBuildingMove       = new UnitBuildingMove(this);
        this.unitCompletion         = new UnitCompletion(this);
        this.unitEnergy             = new UnitEnergy(this);
        this.unitHealth             = new UnitHealth(this);
        this.unitInitializer        = new UnitInitializer(this);
        this.unitLifecycle          = new UnitLifecycle(this);
        this.unitOwnership          = new UnitOwnership(this);
        this.unitQueries            = new UnitQueries(this);
        this.unitRelocation         = new UnitRelocation(this);
        this.unitStatusEffects      = new UnitStatusEffects(this);
        this.unitStorageConstructor = new UnitStorageConstructor(this);
        this.unitTimers             = new UnitTimers(this);

        this.iscriptExecutor = new IscriptExecutor(this);
        this.selectionImages = new SelectionImages(this);

        this.movementCollision     = new MovementCollision(this);
        this.unitFollowMovement    = new UnitFollowMovement(this);
        this.unitMovement          = new UnitMovement(this);
        this.unitMovementCollision = new UnitMovementCollision(this);
        this.unitPointMovement     = new UnitPointMovement(this);
        this.unitSliding           = new UnitSliding(this);
        this.unitSpeed             = new UnitSpeed(this);
        this.unitTargetMovement    = new UnitTargetMovement(this);

        this.spriteVisibility = new SpriteVisibility(this);
        this.unitBurrowing    = new UnitBurrowing(this);
        this.unitCloaking     = new UnitCloaking(this);
        this.unitVisibility   = new UnitVisibility(this);
        this.localVision      = new LocalVision(this);

        this.critterOrders        = new CritterOrders(this);
        this.doodadOrders         = new DoodadOrders(this);
        this.orders               = null;
        this.unitCommands         = new UnitCommands(this);
        this.unitOrderEligibility = new UnitOrderEligibility(this);
        this.unitOrders           = new UnitOrders(this);
        this.unitRescue           = new UnitRescue(this);

        this.projectilePhase = new ProjectilePhase(this);
        this.unitAttack      = new UnitAttack(this);
        this.unitDamage      = new UnitDamage(this);
        this.unitTargeting   = new UnitTargeting(this);
        this.unitTurret      = new UnitTurret(this);

        this.playerDeparture = new PlayerDeparture(this);

        this.larvaSpawner            = new LarvaSpawner(this);
        this.productionQueueCommands = new ProductionQueueCommands(this);
        this.requirements            = null;
        this.supplyCheck             = new SupplyCheck(this);
        this.unitAddons              = new UnitAddons(this);
        this.unitBuildTime           = new UnitBuildTime(this);
        this.unitConstruction        = new UnitConstruction(this);
        this.unitMorphing            = new UnitMorphing(this);
        this.unitPlacement           = new UnitPlacement(this);
        this.unitPositioning         = new UnitPositioning(this);
        this.unitProduction          = new UnitProduction(this);
        this.unitRally               = new UnitRally(this);
        this.unitResearch            = new UnitResearch(this);
        this.unitTechnology          = new UnitTechnology(this);
        this.unitTerranConstruction  = new UnitTerranConstruction(this);
        this.unitTraining            = new UnitTraining(this);
        this.unitWarping             = new UnitWarping(this);

        this.archonOrders       = new ArchonOrders(this);
        this.disruptionWeb      = new DisruptionWeb(this);
        this.unitBuildingFlight = new UnitBuildingFlight(this);
        this.unitHallucination  = new UnitHallucination(this);
        this.unitHangar         = new UnitHangar(this);
        this.unitInfestation    = new UnitInfestation(this);
        this.unitMedic          = new UnitMedic(this);
        this.unitNuclear        = new UnitNuclear(this);
        this.unitNydus          = new UnitNydus(this);
        this.unitPowerups       = new UnitPowerups(this);
        this.unitShieldBattery  = new UnitShieldBattery(this);
        this.unitSpells         = new UnitSpells(this);
        this.unitTransport      = new UnitTransport(this);

        this.unitHarvesting     = new UnitHarvesting(this);
        this.unitResourceSearch = new UnitResourceSearch(this);

        this.computerTerrain      = new ComputerTerrain(this);
        this.computerResources    = new ComputerResources(this);
        this.computerPlacement    = new ComputerPlacement(this);
        this.computerMilitary     = new ComputerMilitary(this);
        this.computerAttack       = new ComputerAttack(this);
        this.computerCombat       = new ComputerCombat(this);
        this.computerDefense      = new ComputerDefense(this);
        this.computerOrders       = new ComputerOrders(this);
        this.computerRequirements = new ComputerRequirements(this);
        this.computerTargets      = new ComputerTargets(this);
        this.computerTechnology   = new ComputerTechnology(this);
        this.computerTowns        = new ComputerTowns(this);
        this.computerUnits        = new ComputerUnits(this);
        this.computerPlayers      = null;

        this.captureTheFlag     = new CaptureTheFlag(this);
        this.triggerConditions  = new TriggerConditions(this);
        this.triggerLocations   = new TriggerLocations(this);
        this.triggers           = null;
        this.triggerUnitActions = new TriggerUnitActions(this);

        this.gameCheats = new GameCheats(this);

        this.unitSounds = new UnitSounds(this);

        this.localInterfaceEffects = new LocalInterfaceEffects(this);

        if (limits != null) {
            this.gameContext.setLimits(limits);
        }

        for (int slotId = 0; slotId < PlayerTable.PLAYER_SLOTS; slotId++) {
            Player player = setup.getPlayer(slotId);

            if (player != null) {
                this.playerTable.setPlayer(slotId, player);
            }
        }
    }

    /**
     * @return the explicit inputs the game was created from
     */
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the allocator of the engine game's projectile pool ({@link BulletPoolLayout}), or {@code null} for a game without an engine game
     */
    public @Nullable EntityAllocator<Projectile> findBulletAllocator() {
        return this.bulletAllocator;
    }

    /**
     * Sets the allocator of the engine game's projectile pool, when the engine game creates the pool.
     *
     * @param bulletAllocator the allocator of the empty projectile pool
     */
    public void setBulletAllocator(@NotNull EntityAllocator<Projectile> bulletAllocator) {
        this.bulletAllocator = bulletAllocator;
    }

    /**
     * Returns the order storage of the engine game's order pool, which the layout created with the pool's factory ({@link OrderPoolLayout}).
     *
     * @return the order storage, whose capacity may not be established yet
     * @throws IllegalStateException if the engine order pool of the game is not laid out yet
     */
    public @NotNull OrderPool requireOrderStorage() {
        OrderPool storage = this.orderStorage;

        if (storage == null) {
            throw Exceptions.newIllegalStateException("The engine order pool of the game is not laid out yet.");
        }

        return storage;
    }

    /**
     * Sets the order storage of the engine game's order pool before that pool exists, when the layout creates the pool's factory
     * ({@link OrderPoolLayout#createFactory}); the order pool is established over it ({@link #initializeOrderPool}).
     *
     * @param orderStorage the order storage, not bound to its slots yet
     * @throws IllegalStateException if the game already has order storage
     */
    public void setOrderStorage(@NotNull OrderPool orderStorage) {
        if (this.orderStorage != null || this.orderPool != null) {
            throw Exceptions.newIllegalStateException("Native order storage is already initialized.");
        }

        this.orderStorage = orderStorage;
    }

    /**
     * Returns the engine game whose SC:R game system this is.
     *
     * @return the engine game
     * @throws IllegalStateException if the game system is not attached yet
     */
    public org.fogofwarlabs.sc4j.engine.game.@NotNull Game getEngineGame() {
        org.fogofwarlabs.sc4j.engine.game.Game attached = this.engineGame;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit pool columns ({@link UnitPool#getColumns()}) on the engine unit pool, the flingy motion columns of the bullets
     * ({@link FlingyMotion#COLUMNS}) on the engine projectile pool, the sprite columns ({@link SpritePool#getColumns()}) on the engine sprite pool
     * and the visual columns of the images ({@link SpriteImagePool#getVisualColumns()}) on the engine image pool and the local pools of the selection
     * nodes.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (ColumnKey<?> key : UnitPool.getColumns()) {
            registrar.addColumn(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND, key);
        }

        for (ColumnKey<?> key : FlingyMotion.COLUMNS) {
            registrar.addColumn(Projectile.KIND, key);
        }

        for (ColumnKey<?> key : SpritePool.getColumns()) {
            registrar.addColumn(Sprite.KIND, key);
        }

        SpriteImagePool.getVisualColumns().declare(registrar, SpriteImage.KIND);
        SpriteImagePool.getVisualColumns().declare(registrar, SpriteImage.SELECTION_CIRCLE_KIND);
        SpriteImagePool.getVisualColumns().declare(registrar, SpriteImage.HEALTH_BAR_KIND);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Replaces the setup's game data with the game's own copy over the engine content ({@link GameData#createGameCopy(GameContent)}) and
     * creates the plugins of the mod's game and simulation extensions.
     *
     * @param game the game
     * @throws IllegalStateException if the engine game's random generator is not the SC:R generator ({@link LcgRandom#FACTORY})
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        GameData setupData = this.gameData;

        if (!(game.getRandom() instanceof LcgRandom lcgRandom)) {
            throw Exceptions.newIllegalStateException("The SC:R game system needs the SC:R random generator, not {0}.", game.getRandom());
        }

        this.engineGame      = game;
        this.random          = lcgRandom;
        this.hooks           = new ScrHooks(game);
        this.requirements    = ScrRequirementSystem.of(game);
        this.orders          = ScrOrderSystem.of(game);
        this.triggers        = ScrTriggerSystem.of(game);
        this.computerPlayers = ScrComputerPlayerSystem.of(game);

        this.statModifiers = new ScrStatModifiers(this, game);

        if (setupData != null) {
            this.gameData = setupData.createGameCopy(game.getContent());

            this.unitSystem.setLifecycle(game.getUnitLifecycle(), game.getContent().getDefinition().getTypes(UnitType.KIND));
        }

        this.interfaceLink.setLocalActions(game.getLocalActions());

        this.plugins           = ScrGameExtensionUtils.createPlugins(this);
        this.memorySources     = ScrGameExtensionUtils.createMemorySources(this);
        this.simulationPlugins = ScrSimulationExtensionUtils.createPlugins(this);
    }

    /**
     * Applies the modifiers of a stat to a value ({@link ScrStatModifiers#apply}): through the engine rules for a player slot and entries that
     * name content types, otherwise the SC:R effect on the native values, because the owners and type entries of the SC:R simulation may lie
     * past the player slots and the DAT tables (values EUD wrote). A stat without an SC:R effect, and every stat before the game attaches, keeps
     * the value.
     *
     * @param stat            the stat
     * @param player          the player DWORD of the owner
     * @param unitTypeIndex   the {@code units.dat} entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the {@code weapons.dat} entry of the weapon for a weapon stat, otherwise {@link TypeRegistry#NO_INDEX}
     * @param value           the table value
     * @return the modified value
     */
    public int applyModifiers(@NotNull Stat<?> stat, int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        ScrStatModifiers modifiers = this.statModifiers;

        return modifiers != null ? modifiers.apply(stat, player, unitTypeIndex, weaponTypeIndex, value) : value;
    }

    /**
     * Returns the SC:R upgrade effects of the stats, which this game created when it attached.
     *
     * @return the stat modifiers
     * @throws IllegalStateException if the game is not attached to its engine game yet
     */
    public @NotNull ScrStatModifiers getStatModifiers() {
        ScrStatModifiers modifiers = this.statModifiers;

        if (modifiers == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return modifiers;
    }

    /**
     * Returns the game data: the game's own DAT tables over its engine content, with the storage, scripts and resources
     * shared with the installed data.
     *
     * @return the game data tables, or {@code null} for a world built without game data
     */
    public @Nullable GameData getGameData() {
        return this.gameData;
    }

    /**
     * Returns the game data tables of a world built with game data.
     *
     * @return the game data tables
     * @throws NullPointerException if the world was built without game data
     */
    public @NotNull GameData requireGameData() {
        GameData gameData = this.gameData;

        if (gameData == null) {
            throw Exceptions.newNullPointerException("The game was built without game data.");
        }

        return gameData;
    }

    /**
     * Returns the native unit type whose per-type rules apply to a type ({@link GameData#getBaseType(int)}): the base type of an added unit
     * type, the type itself for every other id and in a world built without game data. The values of the unit type table stay the unit's own.
     *
     * @param unitType the unit type
     * @return the native unit type of the per-type rules
     */
    public int getBaseType(int unitType) {
        GameData gameData = this.gameData;

        return gameData != null ? gameData.getBaseType(unitType) : unitType;
    }

    /**
     * Returns the native unit type whose per-type rules apply to a unit: the base type ({@link #getBaseType(int)}) of its type.
     *
     * @param unit the unit
     * @return the native unit type of the per-type rules
     */
    public int getBaseType(@NotNull Unit unit) {
        return this.getBaseType(unit.getUnitId());
    }

    /**
     * @return the map
     */
    public @NotNull GameMap getMap() {
        return this.map;
    }

    /**
     * @return the terrain of the map as the engine terrain grid, over the map's tile flags and the creep field
     */
    public @NotNull ScrTerrainGrid getTerrain() {
        return this.terrain;
    }

    /**
     * @return the random generator of the engine game
     * @throws IllegalStateException if the game system is not attached yet
     */
    public @NotNull LcgRandom getRandom() {
        LcgRandom attached = this.random;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the C runtime generator that the creep tile variants, the player-list orders, the cheat input and the unit responses share
     */
    public @NotNull RuntimeRandom getRuntimeRandom() {
        return this.runtimeRandom;
    }

    /**
     * @return the game-version state; a new game unless a replay loader established it
     */
    public @NotNull GameRulesVersion getRulesVersion() {
        return this.rulesVersion;
    }

    /**
     * Sets the game-version state, as the replay loader establishes it.
     *
     * @param rulesVersion the game-version state
     */
    public void setRulesVersion(@NotNull GameRulesVersion rulesVersion) {
        this.rulesVersion = rulesVersion;
    }

    /**
     * @return the game options the world was started with, or {@code null} when not established
     */
    public @Nullable GameSettings getGameSettings() {
        return this.gameSettings;
    }

    /**
     * Sets the game options the world was started with (the game-option block, for example the victory condition).
     *
     * @param gameSettings the established options
     */
    public void setGameSettings(@NotNull GameSettings gameSettings) {
        this.gameSettings = gameSettings;
    }

    /**
     * @return {@code true} if the game option permits cheats, {@code false} otherwise
     */
    public boolean areCheatsEnabled() {
        return this.cheatsEnabled;
    }

    /**
     * Sets cheat eligibility from the game option.
     *
     * @param enabled the option byte, which must equal {@code 1} to permit cheats
     */
    public void setCheatsEnabled(int enabled) {
        this.cheatsEnabled = enabled == CHEATS_PERMITTED;
    }

    /**
     * @return the active cheat flags ({@link GameCheats}) of the frame visibility, or {@code 0} without a frame
     */
    public int getCheatFlags() {
        return this.frame == null ? 0 : this.frame.getVisibility().getCheatFlags();
    }

    /**
     * @return {@code true} if Operation Cwal is active, {@code false} otherwise
     */
    public boolean isOperationCwal() {
        return (this.getCheatFlags() & GameCheats.OPERATION_CWAL) != 0;
    }

    /**
     * @return {@code true} if the world plays a replay, {@code false} otherwise
     */
    public boolean isReplayPlayback() {
        return this.replayPlayback;
    }

    /**
     * Sets whether the world plays a replay.
     *
     * @param replayPlayback {@code true} if the world plays a replay
     */
    public void setReplayPlayback(boolean replayPlayback) {
        this.replayPlayback = replayPlayback;
    }

    /**
     * @return the player slots that resolve the issuers of the live session's commands, or {@code null} for a replay or without a session
     */
    public @Nullable PlayerSlots getPlayerSlots() {
        return this.playerSlots;
    }

    /**
     * Sets the player slots of the live session that resolve the issuers of its commands.
     *
     * @param playerSlots the live session's player slots, or {@code null} for none
     */
    public void setPlayerSlots(@Nullable PlayerSlots playerSlots) {
        this.playerSlots = playerSlots;
    }

    /**
     * @return the current frame: the native frame counter DWORD, which a tick that runs a frame advances ({@link #advanceFrame()})
     */
    public int getCurrentFrame() {
        return this.currentFrame;
    }

    /**
     * Sets the current frame: a frame change clears the attack alert events, and any frame after {@code 0} finishes the
     * initialization of the execution scope, the unit registry, the foliage and the creep.
     *
     * @param currentFrame the new current frame
     */
    public void setCurrentFrame(int currentFrame) {
        // Sound events stay; the replay session clears them before each loop's commands.
        if (this.currentFrame != currentFrame) {
            this.interfaceLink.getAttackAlertEvents().clear();
        }

        if (currentFrame != 0) {
            this.finishOwnerInitialization();
        }

        this.currentFrame = currentFrame;
    }

    /**
     * Stores the frame counter DWORD as an EUD write does: a plain store without the frame-change bookkeeping of
     * {@link #setCurrentFrame}. Every reader sees the new value, the frame increment continues from it and replay playback
     * schedules its command blocks against it.
     *
     * @param currentFrame the new frame counter
     */
    public void storeCurrentFrame(int currentFrame) {
        this.currentFrame = currentFrame;
    }

    /**
     * Advances the frame counter at the start of a frame, as {@link #setCurrentFrame} does for a changed frame: the counter rises by one
     * (DWORD overflow), the attack alert events are cleared and, after frame {@code 0}, the initialization of the execution scope, the unit
     * registry, the foliage and the creep is finished.
     */
    public void advanceFrame() {
        this.currentFrame++;
        this.interfaceLink.getAttackAlertEvents().clear();

        if (this.currentFrame != 0) {
            this.finishOwnerInitialization();
        }
    }

    /**
     * Returns the DWORD count of the turn steps since the game started; its low WORD stamps the selection history. Unlike the frame counter, a
     * paused frame's step counts too and EUD writes do not change it.
     *
     * @return the turn count
     */
    public int getTurnCount() {
        return this.turnCount;
    }

    /**
     * Counts one turn step: the session counts the startup turn step and then every step once its commands ran, before
     * the frame runs.
     */
    public void incrementTurnCount() {
        this.turnCount++;
    }

    /**
     * @return the DWORD marker counter from the latest represented command dispatch
     */
    public int getCommandDispatchMarkerCount() {
        return this.commandDispatchMarkerCount;
    }

    /**
     * Sets the command dispatch marker counter without changing its DWORD bits.
     *
     * @param commandDispatchMarkerCount the new counter
     */
    public void setCommandDispatchMarkerCount(int commandDispatchMarkerCount) {
        this.commandDispatchMarkerCount = commandDispatchMarkerCount;
    }

    /**
     * Returns the speed of the last executed Game Speed command: replay mode stores it, and in a single-player game the
     * command posts the speed change that sets the game speed configuration read by the trigger timer and the frame pacing.
     *
     * @return the requested speed {@code 0..6}, or {@code -1} when no Game Speed command executed
     */
    public int getRequestedGameSpeed() {
        return this.requestedGameSpeed;
    }

    /**
     * Sets the speed requested by a Game Speed command.
     *
     * @param requestedGameSpeed the speed {@code 0..6}
     */
    public void setRequestedGameSpeed(int requestedGameSpeed) {
        this.requestedGameSpeed = requestedGameSpeed;
    }

    /**
     * @return the end a command gave the game ({@link #end(GameEnd)}), or {@code null} while the game runs
     */
    public @Nullable GameEnd getEnd() {
        return this.end;
    }

    /**
     * Ends the game: the commands and the turn step of the current game loop complete, then the session runs no further
     * frame. A later end replaces the earlier one.
     *
     * @param end the end
     */
    public void end(@NotNull GameEnd end) {
        this.end = end;
    }

    /**
     * @return the update tiles countdown
     */
    public int getUpdateTilesCountdown() {
        return this.updateTilesCountdown;
    }

    /**
     * Sets the update tiles countdown.
     *
     * @param updateTilesCountdown the new update tiles countdown
     */
    public void setUpdateTilesCountdown(int updateTilesCountdown) {
        this.updateTilesCountdown = updateTilesCountdown;
    }

    /**
     * @return the building power refresh gate DWORD, or {@code null} before its first write
     */
    public @Nullable Integer getBuildingPowerRefresh() {
        return this.buildingPowerRefresh;
    }

    /**
     * Returns the building power refresh gate of a world that has written it.
     *
     * @return the building power refresh gate DWORD
     * @throws UnsupportedOperationException if the gate has not been written
     */
    public int requireBuildingPowerRefresh() {
        Integer buildingPowerRefresh = this.buildingPowerRefresh;

        if (buildingPowerRefresh == null) {
            throw Exceptions.newUnsupportedOperationException("The building power gate is not initialized.");
        }

        return buildingPowerRefresh;
    }

    /**
     * Sets the building power refresh gate after its update phase.
     *
     * @param buildingPowerRefresh the gate DWORD
     */
    public void setBuildingPowerRefresh(int buildingPowerRefresh) {
        this.buildingPowerRefresh = buildingPowerRefresh;
    }

    /**
     * @return {@code true} if the world initialization is complete ({@link #markWorldInitialized()}), {@code false} otherwise
     */
    public boolean hasInitializedWorldState() {
        return this.worldInitialized;
    }

    /**
     * @return the construction and frame execution scope, or {@code null} before initialization
     */
    public @Nullable GameExecutionScope getExecutionScope() {
        return this.executionScope;
    }

    /**
     * Returns the construction and frame execution scope of an initialized world.
     *
     * @return the construction and frame execution scope
     * @throws UnsupportedOperationException if the execution scope is not initialized
     */
    public @NotNull GameExecutionScope requireExecutionScope() {
        GameExecutionScope executionScope = this.executionScope;

        if (executionScope == null) {
            throw Exceptions.newUnsupportedOperationException("The execution scope is not initialized.");
        }

        return executionScope;
    }

    /**
     * @return the retained frame contexts, or {@code null} before initialization
     */
    public @Nullable GameFrame getFrame() {
        return this.frame;
    }

    /**
     * Returns the retained frame contexts of an initialized world.
     *
     * @return the retained frame contexts
     * @throws UnsupportedOperationException if the frame contexts are not initialized
     */
    public @NotNull GameFrame requireFrame() {
        GameFrame frame = this.frame;

        if (frame == null) {
            throw Exceptions.newUnsupportedOperationException("The frame contexts are not initialized.");
        }

        return frame;
    }

    /**
     * Sets the frame contexts established by world initialization.
     *
     * @param frame the frame contexts
     * @throws IllegalStateException if the frame contexts are already installed
     */
    public void setFrame(@NotNull GameFrame frame) {
        if (this.frame != null) {
            throw Exceptions.newIllegalStateException("Native frame contexts are already initialized.");
        }

        this.frame = frame;
    }

    /**
     * Returns the established frame caller, which the frame steps after the world step use.
     *
     * @return the frame caller
     * @throws UnsupportedOperationException if no frame caller is established
     */
    public @NotNull ReplayFrameRunner requireReplayFrameRunner() {
        ReplayFrameRunner runner = this.replayFrameRunner;

        if (runner == null) {
            throw Exceptions.newUnsupportedOperationException("The frame caller is not established.");
        }

        return runner;
    }

    /**
     * Sets the frame caller whose controls the frame steps after the world step use; a new caller replaces the previous one.
     *
     * @param replayFrameRunner the frame caller
     */
    public void setReplayFrameRunner(@NotNull ReplayFrameRunner replayFrameRunner) {
        this.replayFrameRunner = replayFrameRunner;
    }

    /**
     * Sets the replay session that runs the game's loops, whose state between ticks the game's snapshot holds ({@link #writeSnapshot}); a new
     * session replaces the previous one.
     *
     * @param replaySession the replay session
     */
    public void setReplaySession(@NotNull ReplaySession replaySession) {
        this.replaySession = replaySession;
    }

    /**
     * @return the established selection context, or {@code null} when unavailable
     */
    public @Nullable UnitSelection getSelection() {
        return this.selection;
    }

    /**
     * Returns the selection context of an initialized world.
     *
     * @return the selection context
     * @throws UnsupportedOperationException if the selection storage is not initialized
     */
    public @NotNull UnitSelection requireSelection() {
        UnitSelection selection = this.selection;

        if (selection == null) {
            throw Exceptions.newUnsupportedOperationException("The selection storage is not initialized.");
        }

        return selection;
    }

    /**
     * Sets the command selection context established by world initialization.
     *
     * @param selection the selection context
     * @throws IllegalStateException if a context is already installed
     */
    public void setSelection(@NotNull UnitSelection selection) {
        if (this.selection != null) {
            throw Exceptions.newIllegalStateException("Native selection is already initialized.");
        }

        this.selection = selection;
    }

    /**
     * @return the order storage, or {@code null} before initialization
     */
    public @Nullable OrderPool getOrderPool() {
        return this.orderPool;
    }

    /**
     * Returns the order storage of an initialized world.
     *
     * @return the order storage
     * @throws UnsupportedOperationException if the order pool is not initialized
     */
    public @NotNull OrderPool requireOrderPool() {
        OrderPool orderPool = this.orderPool;

        if (orderPool == null) {
            throw Exceptions.newUnsupportedOperationException("The order pool is not initialized.");
        }

        return orderPool;
    }

    /**
     * @return the established fog descriptors and visibility context, or {@code null} before initialization
     */
    public @Nullable SightCoverage getSightCoverage() {
        return this.sightSystem.getCoverage();
    }

    /**
     * Returns the fog descriptors and visibility context of an initialized world.
     *
     * @return the fog descriptors and visibility context
     * @throws UnsupportedOperationException if the sight coverage is not initialized
     */
    public @NotNull SightCoverage requireSightCoverage() {
        SightCoverage sightCoverage = this.sightSystem.getCoverage();

        if (sightCoverage == null) {
            throw Exceptions.newUnsupportedOperationException("The sight coverage is not initialized.");
        }

        return sightCoverage;
    }

    /**
     * Sets the fog storage established by world initialization.
     *
     * @param sightCoverage the fog storage
     * @throws IllegalStateException if fog storage is already initialized
     */
    public void setSightCoverage(@NotNull SightCoverage sightCoverage) {
        this.sightSystem.setCoverage(sightCoverage);
    }

    /**
     * @return the explicitly initialized creep context, or {@code null} before its producer runs
     */
    public @Nullable CreepField getCreepField() {
        return this.creepSystem.getField();
    }

    /**
     * Returns the creep context of an initialized world.
     *
     * @return the creep context
     * @throws UnsupportedOperationException if the creep field is not initialized
     */
    public @NotNull CreepField requireCreepField() {
        CreepField creepField = this.creepSystem.getField();

        if (creepField == null) {
            throw Exceptions.newUnsupportedOperationException("The creep field is not initialized.");
        }

        return creepField;
    }

    /**
     * Sets the creep context with its established visibility state; its tile variants draw from {@link #getRuntimeRandom}.
     *
     * @param creepField the initialized creep context
     * @throws IllegalStateException if the creep context is already installed
     */
    public void setCreepField(@NotNull CreepField creepField) {
        this.creepSystem.setField(creepField);
    }

    /**
     * @return the established creep recession counters, or {@code null} before initialization
     */
    public @Nullable CreepRecession getCreepRecession() {
        return this.creepSystem.getRecession();
    }

    /**
     * Returns the creep recession counters of an initialized world.
     *
     * @return the creep recession counters
     * @throws UnsupportedOperationException if the creep recession is not initialized
     */
    public @NotNull CreepRecession requireCreepRecession() {
        CreepRecession creepRecession = this.creepSystem.getRecession();

        if (creepRecession == null) {
            throw Exceptions.newUnsupportedOperationException("The creep recession is not initialized.");
        }

        return creepRecession;
    }

    /**
     * Sets the creep recession context established by world initialization.
     *
     * @param creepRecession the initialized recession context
     * @throws IllegalStateException if the recession context is already installed
     */
    public void setCreepRecession(@NotNull CreepRecession creepRecession) {
        this.creepSystem.setRecession(creepRecession);
    }

    /**
     * @return the established foliage context, or {@code null} before its initialization
     */
    public @Nullable Foliage getFoliage() {
        return this.foliage;
    }

    /**
     * Returns the foliage context of an initialized world.
     *
     * @return the foliage context
     * @throws UnsupportedOperationException if the foliage is not initialized
     */
    public @NotNull Foliage requireFoliage() {
        Foliage foliage = this.foliage;

        if (foliage == null) {
            throw Exceptions.newUnsupportedOperationException("The foliage is not initialized.");
        }

        return foliage;
    }

    /**
     * Sets the foliage grid, cleared before its procedural population.
     *
     * @param foliage the cleared foliage grid
     * @throws IllegalStateException if foliage storage is already initialized
     */
    public void setFoliage(@NotNull Foliage foliage) {
        if (this.foliage != null) {
            throw Exceptions.newIllegalStateException("Native foliage storage is already initialized.");
        }

        this.foliage = foliage;
    }

    /**
     * @return the initialized resource-area records, or {@code null} before the map postprocessing
     */
    public @Nullable ResourceAreas getResourceAreas() {
        return this.resourceAreaSystem.getAreas();
    }

    /**
     * Returns the resource-area records of an initialized world.
     *
     * @return the resource-area records
     * @throws UnsupportedOperationException if the resource areas are not initialized
     */
    public @NotNull ResourceAreas requireResourceAreas() {
        ResourceAreas resourceAreas = this.resourceAreaSystem.getAreas();

        if (resourceAreas == null) {
            throw Exceptions.newUnsupportedOperationException("The resource areas are not initialized.");
        }

        return resourceAreas;
    }

    /**
     * Sets the resource-area records initialized by the map postprocessing.
     *
     * @param resourceAreas the initialized resource-area context
     * @throws IllegalStateException if the resource areas are already installed
     */
    public void setResourceAreas(@NotNull ResourceAreas resourceAreas) {
        this.resourceAreaSystem.setAreas(resourceAreas);
    }

    /**
     * @return the unit strength tables, or {@code null} before initialization
     */
    public @Nullable UnitStrengthTable getUnitStrengthTable() {
        return this.unitStrengthTable;
    }

    /**
     * Returns the unit strength tables of an initialized world.
     *
     * @return the unit strength tables
     * @throws UnsupportedOperationException if the unit strength tables are not initialized
     */
    public @NotNull UnitStrengthTable requireUnitStrengthTable() {
        UnitStrengthTable unitStrengthTable = this.unitStrengthTable;

        if (unitStrengthTable == null) {
            throw Exceptions.newUnsupportedOperationException("The unit strength tables are not initialized.");
        }

        return unitStrengthTable;
    }

    /**
     * Sets the unit strength tables established by world initialization.
     *
     * @param unitStrengthTable the established strength tables
     * @throws IllegalStateException if the strength tables are already installed
     */
    public void setUnitStrengthTable(@NotNull UnitStrengthTable unitStrengthTable) {
        if (this.unitStrengthTable != null) {
            throw Exceptions.newIllegalStateException("Native unit strength is already initialized.");
        }

        this.unitStrengthTable = unitStrengthTable;
    }

    /**
     * @return the established computer player scheduler, or {@code null} before initialization
     */
    public @Nullable ComputerPlayerPhase getComputerPlayerPhase() {
        return this.computerPlayerPhase;
    }

    /**
     * Returns the computer player scheduler of an initialized world.
     *
     * @return the computer player scheduler
     * @throws UnsupportedOperationException if the computer-player phase is not initialized
     */
    public @NotNull ComputerPlayerPhase requireComputerPlayerPhase() {
        ComputerPlayerPhase computerPlayerPhase = this.computerPlayerPhase;

        if (computerPlayerPhase == null) {
            throw Exceptions.newUnsupportedOperationException("The computer-player phase is not initialized.");
        }

        return computerPlayerPhase;
    }

    /**
     * Sets the computer player scheduler established by world initialization.
     *
     * @param computerPlayerPhase the initialized scheduler
     * @throws IllegalStateException if the scheduler is already installed
     */
    public void setComputerPlayerPhase(@NotNull ComputerPlayerPhase computerPlayerPhase) {
        if (this.computerPlayerPhase != null) {
            throw Exceptions.newIllegalStateException("Native computer-player phase is already initialized.");
        }

        this.computerPlayerPhase = computerPlayerPhase;
    }

    /**
     * @return the trigger scheduling context, or {@code null} before initialization
     */
    public @Nullable ScrTriggerContext getTriggerContext() {
        return this.triggerContextSystem.getContext();
    }

    /**
     * Sets the trigger scheduling context and binds it to this world ({@link ScrTriggerContext#setWorld}).
     *
     * @param triggerContext the trigger scheduling and record state
     */
    public void setTriggerContext(@NotNull ScrTriggerContext triggerContext) {
        this.triggerContextSystem.setContext(triggerContext);

        triggerContext.setWorld(this);
    }

    /**
     * @return the psionic provider membership and resource-derived coverage
     */
    public @NotNull UnitPsi getPsi() {
        return this.psi;
    }

    /**
     * @return the cost tests of the game and the costs they last tested per player
     */
    public @NotNull CostTests getCostTests() {
        return this.costTests;
    }

    /**
     * @return the retained ordered {@code THG2} creation outcomes
     */
    public @NotNull List<MapSpriteEffectLoader.Creation> getMapSpriteEffectCreations() {
        return this.mapSpriteEffectCreations;
    }

    /**
     * Sets the {@code THG2} creation outcomes of the map, copied.
     *
     * @param creations the completed {@code THG2} creation outcomes in section order
     */
    public void setMapSpriteEffectCreations(@NotNull List<MapSpriteEffectLoader.Creation> creations) {
        this.mapSpriteEffectCreations = List.copyOf(creations);
    }

    /**
     * @return the retained ordered {@code UNIT} creation outcomes
     */
    public @NotNull List<MapUnitLoader.Creation> getMapUnitCreations() {
        return this.mapUnitCreations;
    }

    /**
     * Sets the {@code UNIT} creation outcomes of the map, copied.
     *
     * @param creations the completed {@code UNIT} creation outcomes in section order
     */
    public void setMapUnitCreations(@NotNull List<MapUnitLoader.Creation> creations) {
        this.mapUnitCreations = List.copyOf(creations);
    }

    /**
     * @return the retained starting-unit requests and completed placement snapshots
     */
    public @NotNull List<StartingUnitLoader.Creation> getStartingUnitCreations() {
        return this.startingUnitCreations;
    }

    /**
     * Sets the starting-unit outcomes, copied.
     *
     * @param creations the starting-unit outcomes in creation order
     */
    public void setStartingUnitCreations(@NotNull List<StartingUnitLoader.Creation> creations) {
        this.startingUnitCreations = List.copyOf(creations);
    }

    /**
     * @return the player table (players, start locations and per-player tables), the game's player table under {@link PlayerTable#KEY}
     */
    public @NotNull PlayerTable getPlayerTable() {
        return this.playerTable;
    }

    /**
     * @return the unit storage (pool, finder, creation inputs), the game's unit system under {@link UnitSystem#KEY}
     */
    public @NotNull UnitSystem getUnitSystem() {
        return this.unitSystem;
    }

    /**
     * @return the unit registry storage, the game's unit registry system under {@link ScrUnitRegistrySystem#KEY}
     */
    public @NotNull ScrUnitRegistrySystem getUnitRegistrySystem() {
        return this.unitRegistrySystem;
    }

    /**
     * @return the sprite storage (image, sprite and sprite-effect pools), the game's sprite system under {@link SpriteSystem#KEY}
     */
    public @NotNull SpriteSystem getSpriteSystem() {
        return this.spriteSystem;
    }

    /**
     * @return the path storage (terrain contours, path pool and workspaces), the game's path system under {@link PathSystem#KEY}
     */
    public @NotNull PathSystem getPathSystem() {
        return this.pathSystem;
    }

    /**
     * @return the creep storage (creep field and creep recession), the game's creep system under {@link ScrCreepSystem#KEY}
     */
    public @NotNull ScrCreepSystem getCreepSystem() {
        return this.creepSystem;
    }

    /**
     * @return the shared sight and fog storage (sight coverage), the game's sight system under {@link ScrSightSystem#KEY}
     */
    public @NotNull ScrSightSystem getSightSystem() {
        return this.sightSystem;
    }

    /**
     * @return the game context values no other system owns, the game's game context under {@link GameContext#KEY}
     */
    public @NotNull GameContext getGameContext() {
        return this.gameContext;
    }

    /**
     * @return the presentation events and local inputs of the local interface
     */
    public @NotNull InterfaceLink getInterfaceLink() {
        return this.interfaceLink;
    }

    /**
     * @return the behavior of every order id, created with the game; the order types' behaviors are registered in a frozen engine order registry
     */
    public @NotNull ScrOrderBehaviors getOrderBehaviors() {
        return this.orderBehaviors;
    }

    /**
     * @return the hook points the SC:R systems call, resolved when the game system attached ({@link ScrHooks})
     * @throws IllegalStateException if the game system is not attached yet
     */
    public @NotNull ScrHooks getHooks() {
        ScrHooks attached = this.hooks;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the plugins of the running mod's game extensions ({@link ScrGameExtensionUtils}), empty without extensions
     */
    public @NotNull ScrGamePlugin @NotNull [] getPlugins() {
        return this.plugins;
    }

    /**
     * @return the memory sources of the running mod's game extensions ({@link ScrGameExtensionUtils#createMemorySources}), empty without any
     */
    public @NotNull ClassicMemorySource @NotNull [] getMemorySources() {
        return this.memorySources;
    }

    /**
     * Returns the plugins of the running mod's simulation extensions, created when the game system attached
     * ({@link ScrSimulationExtensionUtils#createPlugins}), which the simulation routines report to and ask.
     *
     * @return the plugins, or {@code null} if no extension created one or the plugins closed ({@link #closeSimulationPlugins()})
     */
    public @Nullable ScrSimulationPlugins getSimulationPlugins() {
        return this.simulationPlugins;
    }

    /**
     * @return a copy of the replay sections ({@link #setReplaySection}) by tag, in first-set order; the data arrays are shared
     */
    public @NotNull Map<String, byte @NotNull []> getReplaySections() {
        synchronized (this.replaySections) {
            return new LinkedHashMap<>(this.replaySections);
        }
    }

    /**
     * Sets a replay section of this game: the SC:R mod writes it as a mod section of the replay it writes of a live game
     * ({@link ReplayFile#readModSection}), and the setup of a game that plays the replay back offers it ({@link GameSetup#readReplaySection}).
     * Mods choose their own tags; a section of a tag set before is replaced. A replay played back writes no replay.
     *
     * @param tag  the section tag: four printable ASCII characters other than the reserved tags ({@link ReplayFile#isModSectionTag})
     * @param data the section data, retained, not copied
     * @throws IllegalArgumentException if the tag is not a mod section tag
     */
    public void setReplaySection(@NotNull String tag, byte @NotNull [] data) {
        if (!ReplayFile.isModSectionTag(tag)) {
            throw Exceptions.newIllegalArgumentException("\"{0}\" is not a mod section tag.", tag);
        }

        synchronized (this.replaySections) {
            this.replaySections.put(tag, data);
        }
    }

    /**
     * Checks whether this game can be saved: every simulation plugin allows it ({@link ScrSimulationPlugin#allowsSave()}).
     *
     * @return {@code true} if the game can be saved, {@code false} otherwise
     */
    public boolean isSaveAllowed() {
        return this.simulationPlugins == null || this.simulationPlugins.allowsSave();
    }

    /**
     * Checks whether the replay of this live game is recorded: every simulation plugin allows it ({@link ScrSimulationPlugin#allowsReplay()}).
     *
     * @return {@code true} if the replay is recorded, {@code false} otherwise
     */
    public boolean isReplayAllowed() {
        return this.simulationPlugins == null || this.simulationPlugins.allowsReplay();
    }

    /**
     * Closes the simulation plugins of this game ({@link ScrSimulationPlugins#close()}) when its owner is done with it; the game has no simulation
     * plugins afterwards ({@link #getSimulationPlugins()}), so a second call does nothing. A game without simulation plugins is left as it is.
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    public void closeSimulationPlugins() {
        ScrSimulationPlugins closed = this.simulationPlugins;

        if (closed == null) {
            return;
        }

        this.simulationPlugins = null;

        closed.close();
    }

    /**
     * @return the {@link UnitPhase} system of this game
     */
    public @NotNull UnitPhase getUnitPhase() {
        return this.unitPhase;
    }

    /**
     * @return the {@link UnitBuildingMove} system of this game
     */
    public @NotNull UnitBuildingMove getUnitBuildingMove() {
        return this.unitBuildingMove;
    }

    /**
     * @return the {@link UnitCompletion} system of this game
     */
    public @NotNull UnitCompletion getUnitCompletion() {
        return this.unitCompletion;
    }

    /**
     * @return the {@link UnitEnergy} system of this game
     */
    public @NotNull UnitEnergy getUnitEnergy() {
        return this.unitEnergy;
    }

    /**
     * @return the {@link UnitHealth} system of this game
     */
    public @NotNull UnitHealth getUnitHealth() {
        return this.unitHealth;
    }

    /**
     * @return the {@link UnitInitializer} system of this game
     */
    public @NotNull UnitInitializer getUnitInitializer() {
        return this.unitInitializer;
    }

    /**
     * @return the {@link UnitLifecycle} system of this game
     */
    public @NotNull UnitLifecycle getUnitLifecycle() {
        return this.unitLifecycle;
    }

    /**
     * @return the {@link UnitOwnership} system of this game
     */
    public @NotNull UnitOwnership getUnitOwnership() {
        return this.unitOwnership;
    }

    /**
     * @return the {@link UnitQueries} system of this game
     */
    public @NotNull UnitQueries getUnitQueries() {
        return this.unitQueries;
    }

    /**
     * @return the {@link UnitRelocation} system of this game
     */
    public @NotNull UnitRelocation getUnitRelocation() {
        return this.unitRelocation;
    }

    /**
     * @return the {@link UnitStatusEffects} system of this game
     */
    public @NotNull UnitStatusEffects getUnitStatusEffects() {
        return this.unitStatusEffects;
    }

    /**
     * @return the {@link UnitStorageConstructor} system of this game
     */
    public @NotNull UnitStorageConstructor getUnitStorageConstructor() {
        return this.unitStorageConstructor;
    }

    /**
     * @return the {@link UnitTimers} system of this game
     */
    public @NotNull UnitTimers getUnitTimers() {
        return this.unitTimers;
    }

    /**
     * @return the {@link IscriptExecutor} system of this game
     */
    public @NotNull IscriptExecutor getIscriptExecutor() {
        return this.iscriptExecutor;
    }

    /**
     * @return the {@link SelectionImages} system of this game
     */
    public @NotNull SelectionImages getSelectionImages() {
        return this.selectionImages;
    }

    /**
     * @return the {@link MovementCollision} system of this game
     */
    public @NotNull MovementCollision getMovementCollision() {
        return this.movementCollision;
    }

    /**
     * @return the {@link UnitFollowMovement} system of this game
     */
    public @NotNull UnitFollowMovement getUnitFollowMovement() {
        return this.unitFollowMovement;
    }

    /**
     * @return the {@link UnitMovement} system of this game
     */
    public @NotNull UnitMovement getUnitMovement() {
        return this.unitMovement;
    }

    /**
     * @return the {@link UnitMovementCollision} system of this game
     */
    public @NotNull UnitMovementCollision getUnitMovementCollision() {
        return this.unitMovementCollision;
    }

    /**
     * @return the {@link UnitPointMovement} system of this game
     */
    public @NotNull UnitPointMovement getUnitPointMovement() {
        return this.unitPointMovement;
    }

    /**
     * @return the {@link UnitSliding} system of this game
     */
    public @NotNull UnitSliding getUnitSliding() {
        return this.unitSliding;
    }

    /**
     * @return the {@link UnitSpeed} system of this game
     */
    public @NotNull UnitSpeed getUnitSpeed() {
        return this.unitSpeed;
    }

    /**
     * @return the {@link UnitTargetMovement} system of this game
     */
    public @NotNull UnitTargetMovement getUnitTargetMovement() {
        return this.unitTargetMovement;
    }

    /**
     * @return the {@link SpriteVisibility} system of this game
     */
    public @NotNull SpriteVisibility getSpriteVisibility() {
        return this.spriteVisibility;
    }

    /**
     * @return the {@link UnitBurrowing} system of this game
     */
    public @NotNull UnitBurrowing getUnitBurrowing() {
        return this.unitBurrowing;
    }

    /**
     * @return the {@link UnitCloaking} system of this game
     */
    public @NotNull UnitCloaking getUnitCloaking() {
        return this.unitCloaking;
    }

    /**
     * @return the {@link UnitVisibility} system of this game
     */
    public @NotNull UnitVisibility getUnitVisibility() {
        return this.unitVisibility;
    }

    /**
     * @return the {@link LocalVision} of this game's local view
     */
    public @NotNull LocalVision getLocalVision() {
        return this.localVision;
    }

    /**
     * @return the {@link CritterOrders} system of this game
     */
    public @NotNull CritterOrders getCritterOrders() {
        return this.critterOrders;
    }

    /**
     * @return the {@link DoodadOrders} system of this game
     */
    public @NotNull DoodadOrders getDoodadOrders() {
        return this.doodadOrders;
    }

    /**
     * @return the {@link ScrOrderSystem} of this game, the game's {@link OrderSystem}
     * @throws IllegalStateException if the SC:R game system is not attached yet
     */
    public @NotNull ScrOrderSystem getOrders() {
        ScrOrderSystem attached = this.orders;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the {@link UnitCommands} system of this game
     */
    public @NotNull UnitCommands getUnitCommands() {
        return this.unitCommands;
    }

    /**
     * @return the {@link UnitOrderEligibility} system of this game
     */
    public @NotNull UnitOrderEligibility getUnitOrderEligibility() {
        return this.unitOrderEligibility;
    }

    /**
     * @return the {@link UnitOrders} system of this game
     */
    public @NotNull UnitOrders getUnitOrders() {
        return this.unitOrders;
    }

    /**
     * @return the {@link UnitRescue} system of this game
     */
    public @NotNull UnitRescue getUnitRescue() {
        return this.unitRescue;
    }

    /**
     * @return the {@link ProjectilePhase} system of this game
     */
    public @NotNull ProjectilePhase getProjectilePhase() {
        return this.projectilePhase;
    }

    /**
     * @return the {@link UnitAttack} system of this game
     */
    public @NotNull UnitAttack getUnitAttack() {
        return this.unitAttack;
    }

    /**
     * @return the {@link UnitDamage} system of this game
     */
    public @NotNull UnitDamage getUnitDamage() {
        return this.unitDamage;
    }

    /**
     * @return the {@link UnitTargeting} system of this game
     */
    public @NotNull UnitTargeting getUnitTargeting() {
        return this.unitTargeting;
    }

    /**
     * @return the {@link UnitTurret} system of this game
     */
    public @NotNull UnitTurret getUnitTurret() {
        return this.unitTurret;
    }

    /**
     * @return the {@link PlayerDeparture} system of this game
     */
    public @NotNull PlayerDeparture getPlayerDeparture() {
        return this.playerDeparture;
    }

    /**
     * @return the {@link LarvaSpawner} system of this game
     */
    public @NotNull LarvaSpawner getLarvaSpawner() {
        return this.larvaSpawner;
    }

    /**
     * @return the {@link ProductionQueueCommands} system of this game
     */
    public @NotNull ProductionQueueCommands getProductionQueueCommands() {
        return this.productionQueueCommands;
    }

    /**
     * @return the {@link ScrRequirementSystem} of this game, the game's {@link RequirementSystem}
     * @throws IllegalStateException if the SC:R game system is not attached yet
     */
    public @NotNull ScrRequirementSystem getRequirements() {
        ScrRequirementSystem attached = this.requirements;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the {@link SupplyCheck} system of this game
     */
    public @NotNull SupplyCheck getSupplyCheck() {
        return this.supplyCheck;
    }

    /**
     * @return the {@link UnitAddons} system of this game
     */
    public @NotNull UnitAddons getUnitAddons() {
        return this.unitAddons;
    }

    /**
     * @return the {@link UnitBuildTime} system of this game
     */
    public @NotNull UnitBuildTime getUnitBuildTime() {
        return this.unitBuildTime;
    }

    /**
     * @return the {@link UnitConstruction} system of this game
     */
    public @NotNull UnitConstruction getUnitConstruction() {
        return this.unitConstruction;
    }

    /**
     * @return the {@link UnitMorphing} system of this game
     */
    public @NotNull UnitMorphing getUnitMorphing() {
        return this.unitMorphing;
    }

    /**
     * @return the {@link UnitPlacement} system of this game
     */
    public @NotNull UnitPlacement getUnitPlacement() {
        return this.unitPlacement;
    }

    /**
     * @return the {@link UnitPositioning} system of this game
     */
    public @NotNull UnitPositioning getUnitPositioning() {
        return this.unitPositioning;
    }

    /**
     * @return the {@link UnitProduction} system of this game
     */
    public @NotNull UnitProduction getUnitProduction() {
        return this.unitProduction;
    }

    /**
     * @return the {@link UnitRally} system of this game
     */
    public @NotNull UnitRally getUnitRally() {
        return this.unitRally;
    }

    /**
     * @return the {@link UnitResearch} system of this game
     */
    public @NotNull UnitResearch getUnitResearch() {
        return this.unitResearch;
    }

    /**
     * @return the {@link UnitTechnology} system of this game
     */
    public @NotNull UnitTechnology getUnitTechnology() {
        return this.unitTechnology;
    }

    /**
     * @return the {@link UnitTerranConstruction} system of this game
     */
    public @NotNull UnitTerranConstruction getUnitTerranConstruction() {
        return this.unitTerranConstruction;
    }

    /**
     * @return the {@link UnitTraining} system of this game
     */
    public @NotNull UnitTraining getUnitTraining() {
        return this.unitTraining;
    }

    /**
     * @return the {@link UnitWarping} system of this game
     */
    public @NotNull UnitWarping getUnitWarping() {
        return this.unitWarping;
    }

    /**
     * @return the {@link ArchonOrders} system of this game
     */
    public @NotNull ArchonOrders getArchonOrders() {
        return this.archonOrders;
    }

    /**
     * @return the {@link DisruptionWeb} system of this game
     */
    public @NotNull DisruptionWeb getDisruptionWeb() {
        return this.disruptionWeb;
    }

    /**
     * @return the {@link UnitBuildingFlight} system of this game
     */
    public @NotNull UnitBuildingFlight getUnitBuildingFlight() {
        return this.unitBuildingFlight;
    }

    /**
     * @return the {@link UnitHallucination} system of this game
     */
    public @NotNull UnitHallucination getUnitHallucination() {
        return this.unitHallucination;
    }

    /**
     * @return the {@link UnitHangar} system of this game
     */
    public @NotNull UnitHangar getUnitHangar() {
        return this.unitHangar;
    }

    /**
     * @return the {@link UnitInfestation} system of this game
     */
    public @NotNull UnitInfestation getUnitInfestation() {
        return this.unitInfestation;
    }

    /**
     * @return the {@link UnitMedic} system of this game
     */
    public @NotNull UnitMedic getUnitMedic() {
        return this.unitMedic;
    }

    /**
     * @return the {@link UnitNuclear} system of this game
     */
    public @NotNull UnitNuclear getUnitNuclear() {
        return this.unitNuclear;
    }

    /**
     * @return the {@link UnitNydus} system of this game
     */
    public @NotNull UnitNydus getUnitNydus() {
        return this.unitNydus;
    }

    /**
     * @return the {@link UnitPowerups} system of this game
     */
    public @NotNull UnitPowerups getUnitPowerups() {
        return this.unitPowerups;
    }

    /**
     * @return the {@link UnitShieldBattery} system of this game
     */
    public @NotNull UnitShieldBattery getUnitShieldBattery() {
        return this.unitShieldBattery;
    }

    /**
     * @return the {@link UnitSpells} system of this game
     */
    public @NotNull UnitSpells getUnitSpells() {
        return this.unitSpells;
    }

    /**
     * @return the {@link UnitTransport} system of this game
     */
    public @NotNull UnitTransport getUnitTransport() {
        return this.unitTransport;
    }

    /**
     * @return the {@link UnitHarvesting} system of this game
     */
    public @NotNull UnitHarvesting getUnitHarvesting() {
        return this.unitHarvesting;
    }

    /**
     * @return the {@link UnitResourceSearch} system of this game
     */
    public @NotNull UnitResourceSearch getUnitResourceSearch() {
        return this.unitResourceSearch;
    }

    /**
     * @return the {@link ComputerTerrain} system of this game
     */
    public @NotNull ComputerTerrain getComputerTerrain() {
        return this.computerTerrain;
    }

    /**
     * @return the {@link ComputerResources} system of this game
     */
    public @NotNull ComputerResources getComputerResources() {
        return this.computerResources;
    }

    /**
     * @return the {@link ComputerPlacement} system of this game
     */
    public @NotNull ComputerPlacement getComputerPlacement() {
        return this.computerPlacement;
    }

    /**
     * @return the {@link ComputerMilitary} system of this game
     */
    public @NotNull ComputerMilitary getComputerMilitary() {
        return this.computerMilitary;
    }

    /**
     * @return the {@link ComputerAttack} system of this game
     */
    public @NotNull ComputerAttack getComputerAttack() {
        return this.computerAttack;
    }

    /**
     * @return the {@link ComputerCombat} system of this game
     */
    public @NotNull ComputerCombat getComputerCombat() {
        return this.computerCombat;
    }

    /**
     * @return the {@link ComputerDefense} system of this game
     */
    public @NotNull ComputerDefense getComputerDefense() {
        return this.computerDefense;
    }

    /**
     * @return the {@link ComputerOrders} system of this game
     */
    public @NotNull ComputerOrders getComputerOrders() {
        return this.computerOrders;
    }

    /**
     * @return the {@link ComputerRequirements} system of this game
     */
    public @NotNull ComputerRequirements getComputerRequirements() {
        return this.computerRequirements;
    }

    /**
     * @return the {@link ComputerTargets} system of this game
     */
    public @NotNull ComputerTargets getComputerTargets() {
        return this.computerTargets;
    }

    /**
     * @return the {@link ComputerTechnology} system of this game
     */
    public @NotNull ComputerTechnology getComputerTechnology() {
        return this.computerTechnology;
    }

    /**
     * @return the {@link ComputerTowns} system of this game
     */
    public @NotNull ComputerTowns getComputerTowns() {
        return this.computerTowns;
    }

    /**
     * @return the {@link ComputerUnits} system of this game
     */
    public @NotNull ComputerUnits getComputerUnits() {
        return this.computerUnits;
    }

    /**
     * @return the {@link ScrComputerPlayerSystem} of this game, the game's {@link ComputerPlayerSystem}
     * @throws IllegalStateException if the SC:R game system is not attached yet
     */
    public @NotNull ScrComputerPlayerSystem getComputerPlayers() {
        ScrComputerPlayerSystem attached = this.computerPlayers;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the {@link CaptureTheFlag} system of this game
     */
    public @NotNull CaptureTheFlag getCaptureTheFlag() {
        return this.captureTheFlag;
    }

    /**
     * @return the {@link TriggerConditions} system of this game
     */
    public @NotNull TriggerConditions getTriggerConditions() {
        return this.triggerConditions;
    }

    /**
     * @return the {@link TriggerLocations} system of this game
     */
    public @NotNull TriggerLocations getTriggerLocations() {
        return this.triggerLocations;
    }

    /**
     * @return the {@link ScrTriggerSystem} of this game, the game's {@link TriggerSystem}
     * @throws IllegalStateException if the SC:R game system is not attached yet
     */
    public @NotNull ScrTriggerSystem getTriggers() {
        ScrTriggerSystem attached = this.triggers;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R game system is not attached to its engine game yet.");
        }

        return attached;
    }

    /**
     * @return the {@link TriggerUnitActions} system of this game
     */
    public @NotNull TriggerUnitActions getTriggerUnitActions() {
        return this.triggerUnitActions;
    }

    /**
     * @return the {@link GameCheats} system of this game
     */
    public @NotNull GameCheats getGameCheats() {
        return this.gameCheats;
    }

    /**
     * @return the {@link UnitSounds} system of this game
     */
    public @NotNull UnitSounds getUnitSounds() {
        return this.unitSounds;
    }

    /**
     * @return the {@link LocalInterfaceEffects} system of this game
     */
    public @NotNull LocalInterfaceEffects getLocalInterfaceEffects() {
        return this.localInterfaceEffects;
    }


    /**
     * Returns the map's name of a unit type: an added unit type has its registered name, any other type id from {@link ScrUnitIds#NONE} on
     * (unsigned) has an empty name, a type with a nonzero map string index ({@code units.dat} {@code Unit Map String}) is named by that map
     * string, and every other type by its default name. A type whose {@code stat_txt} name a plugin overrides ({@link StatTextOverrides}) has its
     * default name.
     *
     * @param unitType the unit type
     * @return the map's name, the added type's name, empty for other ids from {@link ScrUnitIds#NONE} on, or {@code null} for the default name
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the map names the type but the string table is unreadable
     */
    public @Nullable String getUnitDisplayName(int unitType) {
        GameData gameData = this.requireGameData();

        if (Integer.compareUnsigned(unitType, ScrUnitIds.NONE) >= 0) {
            String addedName = gameData.getAddedUnitName(unitType);

            return addedName == null ? "" : addedName;
        }

        int stringIndex = gameData.getUnitTypes().getMapStringIndex(unitType);

        if (stringIndex == 0 || this.interfaceLink.getStatTextOverrides().find(unitType + FIRST_UNIT_NAME_STRING) != null) {
            return null;
        }

        String name = this.interfaceLink.getMessageLines().getMapString(stringIndex);

        if (name == null) {
            throw Exceptions.newUnsupportedOperationException("The map names unit type {0} but its string table is unreadable.", unitType);
        }

        return name;
    }

    /**
     * Establishes the initial construction scope before sequential frame execution.
     *
     * @throws IllegalStateException if the scope was already initialized or frame processing started
     */
    public void initializeExecutionScope() {
        if (this.executionScope != null || this.getCurrentFrame() != 0 || this.worldInitialized) {
            throw Exceptions.newIllegalStateException("Construction scope cannot be initialized in this state.");
        }

        this.executionScope = new GameExecutionScope();
    }

    /**
     * Initializes the order pool with the established capacity: the order storage of the engine game's order pool.
     *
     * @param capacity the established runtime order capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if order storage is already initialized or the engine order pool is not laid out yet
     */
    public void initializeOrderPool(int capacity) {
        if (this.orderPool != null) {
            throw Exceptions.newIllegalStateException("Native order storage is already initialized.");
        }

        OrderPool pool = this.requireOrderStorage();

        pool.establishCapacity(capacity);

        this.orderPool = pool;
    }

    /**
     * Resets the edge storage of the unit spatial index after the unit capacity is established.
     *
     * @throws NullPointerException  if the world was built without game data
     * @throws IllegalStateException if unit storage is absent or the index is already initialized
     */
    public void initializeUnitSpatialIndex() {
        this.unitSystem.initializeUnitSpatialIndex(this.requireGameData().getUnitTypes());
    }

    /**
     * Requests a building power refresh by writing {@code 1} to the refresh gate.
     */
    public void requestBuildingPowerRefresh() {
        this.buildingPowerRefresh = 1;
    }

    /**
     * Marks the world initialization complete after every creation and startup effect: finishes the initialization of the
     * execution scope, the unit registry, the foliage and the creep.
     *
     * @throws IllegalStateException if a unit, sprite or image pool or the selection context is absent, or subscriber effects remain pending
     */
    public void markWorldInitialized() {
        if (this.unitSystem.getUnitPool() == null || this.spriteSystem.getSpritePool() == null || this.spriteSystem.getImagePool() == null ||
            this.selection == null) {
            throw Exceptions.newIllegalStateException("Native world initialization requires all native pools and selection context.");
        }

        UnitRegistry unitRegistry = this.unitRegistrySystem.getRegistry();

        if (unitRegistry != null && unitRegistry.hasPendingSubscriberEffects()) {
            throw Exceptions.newIllegalStateException("Native registry subscriber effects remain pending.");
        }

        this.finishOwnerInitialization();

        this.worldInitialized = true;
    }

    /**
     * Finishes the initialization of the execution scope, the unit registry, the foliage and the creep, each when present.
     */
    private void finishOwnerInitialization() {
        if (this.executionScope != null) {
            this.executionScope.finishInitialization();
        }

        UnitRegistry unitRegistry = this.unitRegistrySystem.getRegistry();

        if (unitRegistry != null) {
            unitRegistry.finishInitialization();
        }

        if (this.foliage != null) {
            this.foliage.finishInitialization();
        }

        CreepField creepField = this.creepSystem.getField();

        if (creepField != null) {
            creepField.finishInitialization();
        }
    }

    /**
     * Rebuilds the local state from the shared state just read from a snapshot.
     * <p>
     * Rebuilds the secondary sprite effects from the fog sprites of the restored sprite pool unless the local section brought them back
     * ({@link SpriteSystem#rebuildSecondarySpriteEffects}), then links the selection nodes again: those of the local section when the restore read
     * it, otherwise those of the local selection ({@link SelectionImages#rebuildNodes}); every new node runs its Init script.
     */
    @Override
    public void rebuildLocalState() {
        this.spriteSystem.rebuildSecondarySpriteEffects();
        this.selectionImages.rebuildNodes();
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the state this game system keeps itself, without the values that follow the local player: the counters, the frame
     * ({@link GameFrame#computeStateHash}), the execution scope, the foliage ({@link Foliage#computeStateHash}), the random generator, the map's
     * tiles as every client shares them ({@link GameMap#getSharedTileId}) and their flags without the temporary creep flag, whether the order pool
     * is initialized, the unit strength tables and the selection ({@link UnitSelection#computeStateHash}). The orders are mixed with the engine
     * order pool ({@link OrderPool.Order#contributeStateHash}). It mixes no state of the simulation plugins ({@link ScrSimulationPlugin}).
     * <p>
     * The command dispatch marker count, the call counts of the random generator and the registered map strings
     * ({@link MapStringSection#computeRegisteredStringHash}) are machine state: the full pass mixes them, the shared pass leaves them out. The
     * frame and the selection leave out their machine state in the shared pass as well.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.getCurrentFrame());
        hash.mix(this.turnCount);
        hash.mixBoolean(this.cheatsEnabled);
        hash.mix(this.psi.getFirstProviderIndex());

        Unit firstCloakedUnit = this.unitCloaking.getFirstCloakedUnit();

        hash.mix(firstCloakedUnit == null ? 0 : firstCloakedUnit.getIndex());
        hash.mixBoolean(this.worldInitialized);

        hash.mixBoolean(this.frame != null);

        if (this.frame != null) {
            hash.mix(this.frame.computeStateHash(0, scope));
        }

        hash.mixBoolean(this.executionScope != null);

        if (this.executionScope != null) {
            hash.mixBoolean(this.executionScope.isInitializationActive());
            hash.mix(this.executionScope.getFramePhase());
        }

        hash.mixBoolean(this.foliage != null);

        if (this.foliage != null) {
            hash.mix(this.foliage.computeStateHash(0));
        }

        LcgRandom generator = this.getRandom();

        hash.mix(generator.getState());
        hash.mix(generator.getEnabled());
        hash.mix(this.updateTilesCountdown);

        if (scope == StateScope.MACHINE) {
            hash.mix(this.commandDispatchMarkerCount);
            hash.mix(generator.getTotalRandomCounts());

            for (int sourceIndex = 0; sourceIndex < LcgRandom.SOURCE_COUNT; sourceIndex++) {
                hash.mix(generator.getCallCount(sourceIndex));
            }

            MapStringSection mapStrings = this.interfaceLink.getMessageLines().getMapStringSection();

            if (mapStrings != null && mapStrings.getRegisteredStringCount() != 0) {
                hash.mix(mapStrings.computeRegisteredStringHash(0));
            }
        }

        this.contributeMapHash(hash);

        hash.mixBoolean(this.orderPool != null);
        hash.mix(this.buildingPowerRefresh == null ? -1 : this.buildingPowerRefresh);

        this.contributeUnitStrengthHash(hash);

        hash.mixBoolean(this.selection != null);

        if (this.selection != null) {
            hash.mixLong(this.selection.computeStateHash(scope));
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * The machine state is the command dispatch marker count, the call counts of the random generator, the registered map strings, and the machine
     * state of the frame and the selection ({@link #contributeStateHash}).
     *
     * @return {@code true}
     */
    @Override
    public boolean hasMachineState() {
        return true;
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        return (this.simulationPlugins == null || this.simulationPlugins.canSnapshot()) &&
               (this.replaySession == null || this.replaySession.canSnapshot());
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * The simulation plugins and the replay session, when present, must be ready; the other parts this part writes only read.
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return (this.simulationPlugins == null || this.simulationPlugins.canCaptureConcurrently()) &&
               (this.replaySession == null || this.replaySession.canCaptureConcurrently());
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the counters this game system keeps, the cheat switch, the world readiness and the reason the game ended; the execution scope, the
     * frame, the map strings and the foliage when present; the map's tiles and flags ({@link GameMap#writeSnapshot}) without the temporary creep
     * flag; the tables that EUD writes change (unit strengths, flee distances, damage multipliers and the costs of the cost tests); the psi
     * providers and the head of the cloaked-unit list; then the selection, the game's data copy, the frame runner, the replay session and the
     * simulation plugins when present. The random generator, the tick clock, the order pool and the projectiles are other parts of the snapshot.
     * Writing changes no state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        Integer powerRefresh = this.buildingPowerRefresh;
        GameEnd gameEnd = this.end;

        writer.writeInt(this.currentFrame);
        writer.writeInt(this.turnCount);
        writer.writeInt(this.commandDispatchMarkerCount);
        writer.writeInt(this.requestedGameSpeed);
        writer.writeInt(this.updateTilesCountdown);

        if (writer.writePresence(powerRefresh)) {
            writer.writeInt(powerRefresh);
        }

        writer.writeBoolean(this.cheatsEnabled);
        writer.writeBoolean(this.worldInitialized);
        writer.writeInt(gameEnd == null ? NO_GAME_END : gameEnd.ordinal());

        GameExecutionScope scope = this.executionScope;

        if (writer.writePresence(scope)) {
            scope.writeSnapshot(writer);
        }

        GameFrame gameFrame = this.frame;

        if (writer.writePresence(gameFrame)) {
            gameFrame.writeSnapshot(writer);
        }

        MapStringSection mapStrings = this.interfaceLink.getMessageLines().getMapStringSection();

        if (writer.writePresence(mapStrings)) {
            mapStrings.writeSnapshot(writer);
        }

        Foliage gameFoliage = this.foliage;

        if (writer.writePresence(gameFoliage)) {
            gameFoliage.writeSnapshot(writer);
        }

        this.map.writeSnapshot(writer, MapTileFlags.TEMPORARY_CREEP);

        UnitStrengthTable strengths = this.unitStrengthTable;

        if (writer.writePresence(strengths)) {
            writer.writeInts(strengths.getLiveStrengths());
        }

        writer.writeInts(this.unitDamage.getFleeDistances());
        writer.writeInts(this.unitDamage.getDamageMultipliers());
        writer.writeInts(this.costTests.getMineralCosts());
        writer.writeInts(this.costTests.getGasCosts());
        writer.writeInts(this.costTests.getSupplyCosts());

        this.psi.writeSnapshot(writer);
        this.unitCloaking.writeSnapshot(writer);

        UnitSelection unitSelection = this.selection;

        if (writer.writePresence(unitSelection)) {
            unitSelection.writeSnapshot(writer);
        }

        GameData data = this.gameData;

        if (writer.writePresence(data)) {
            data.writeSnapshot(writer);
        }

        ReplayFrameRunner frameRunner = this.replayFrameRunner;

        if (writer.writePresence(frameRunner)) {
            frameRunner.writeSnapshot(writer);
        }

        ReplaySession session = this.replaySession;

        if (writer.writePresence(session)) {
            session.writeSnapshot(writer);
        }

        ScrSimulationPlugins plugins = this.simulationPlugins;

        if (writer.writePresence(plugins)) {
            plugins.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The temporary creep flag of the map tiles stays as it is.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.currentFrame               = reader.readInt();
        this.turnCount                  = reader.readInt();
        this.commandDispatchMarkerCount = reader.readInt();
        this.requestedGameSpeed         = reader.readInt();
        this.updateTilesCountdown       = reader.readInt();
        this.buildingPowerRefresh       = reader.readBoolean() ? reader.readInt() : null;

        this.cheatsEnabled    = reader.readBoolean();
        this.worldInitialized = reader.readBoolean();
        this.end              = readGameEnd(reader.readInt());

        GameExecutionScope scope = this.executionScope;

        if (reader.readPresence(scope, "execution scope")) {
            scope.readSnapshot(reader);
        }

        GameFrame gameFrame = this.frame;

        if (reader.readPresence(gameFrame, "frame")) {
            gameFrame.readSnapshot(reader, this.unitSystem.getUnitPool());
        }

        MapStringSection mapStrings = this.interfaceLink.getMessageLines().getMapStringSection();

        if (reader.readPresence(mapStrings, "map string section")) {
            mapStrings.readSnapshot(reader);
        }

        Foliage gameFoliage = this.foliage;

        if (reader.readPresence(gameFoliage, "foliage")) {
            gameFoliage.readSnapshot(reader);
        }

        this.map.readSnapshot(reader, MapTileFlags.TEMPORARY_CREEP);

        UnitStrengthTable strengths = this.unitStrengthTable;

        if (reader.readPresence(strengths, "unit strength table")) {
            reader.readInts(strengths.getLiveStrengths());
        }

        reader.readInts(this.unitDamage.getFleeDistances());
        reader.readInts(this.unitDamage.getDamageMultipliers());
        reader.readInts(this.costTests.getMineralCosts());
        reader.readInts(this.costTests.getGasCosts());
        reader.readInts(this.costTests.getSupplyCosts());

        this.psi.readSnapshot(reader);
        this.unitCloaking.readSnapshot(reader);

        UnitSelection unitSelection = this.selection;

        if (reader.readPresence(unitSelection, "selection")) {
            unitSelection.readSnapshot(reader);
        }

        GameData data = this.gameData;

        if (reader.readPresence(data, "game data")) {
            data.readSnapshot(reader);
        }

        ReplayFrameRunner frameRunner = this.replayFrameRunner;

        if (reader.readPresence(frameRunner, "frame runner")) {
            frameRunner.readSnapshot(reader);
        }

        ReplaySession session = this.replaySession;

        if (reader.readPresence(session, "replay session")) {
            session.readSnapshot(reader);
        }

        ScrSimulationPlugins plugins = this.simulationPlugins;

        if (reader.readPresence(plugins, "simulation plugins")) {
            plugins.readSnapshot(reader);
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the state of the C runtime generator ({@link RuntimeRandom#writeSnapshot}), the temporary creep flag of the map tiles
     * ({@link GameMap#writeLocalSnapshot}), the local state of the interface link ({@link InterfaceLink#writeLocalSnapshot}), the local vision
     * ({@link LocalVision#writeLocalSnapshot}) and the linked selection nodes ({@link SelectionImages#writeLocalSnapshot}), the values that follow
     * the local machine and that the state hash and {@link #writeSnapshot} leave out.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        this.runtimeRandom.writeSnapshot(writer);
        this.map.writeLocalSnapshot(writer, MapTileFlags.TEMPORARY_CREEP);
        this.interfaceLink.writeLocalSnapshot(writer);
        this.localVision.writeLocalSnapshot(writer);
        this.selectionImages.writeLocalSnapshot(writer);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.runtimeRandom.readSnapshot(reader);
        this.map.readLocalSnapshot(reader, MapTileFlags.TEMPORARY_CREEP);
        this.interfaceLink.readLocalSnapshot(reader);
        this.localVision.readLocalSnapshot(reader);
        this.selectionImages.readLocalSnapshot(reader);
    }

    /**
     * Writes the current values that the next tick reads.
     * <p>
     * Writes the state of the C runtime generator ({@link RuntimeRandom#writeMachineInputs}) and the values the client supplies before every tick
     * ({@link InterfaceLink#writeMachineInputs}).
     *
     * @param writer the writer of the values
     */
    @Override
    public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
        this.runtimeRandom.writeMachineInputs(writer);
        this.interfaceLink.writeMachineInputs(writer);
    }

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    @Override
    public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
        this.runtimeRandom.readMachineInputs(reader);
        this.interfaceLink.readMachineInputs(reader);
    }

    private void contributeMapHash(@NotNull StateHash hash) {
        hash.mix(this.map.getWidth());
        hash.mix(this.map.getHeight());
        hash.mix(this.map.getTileset());

        for (int tileIndex = 0; tileIndex < this.map.getTileCount(); tileIndex++) {
            hash.mix(this.map.getSharedTileId(tileIndex));
        }

        hash.mixBoolean(this.map.hasTileFlags());
        hash.mix(this.map.hasOverlayTiles() ? this.map.getTileCount() : -1);

        if (this.map.hasOverlayTiles()) {
            for (int tileIndex = 0; tileIndex < this.map.getTileCount(); tileIndex++) {
                hash.mix(this.map.getOverlayTileId(tileIndex));
            }
        }

        if (this.map.hasTileFlags()) {
            for (int tileIndex = 0; tileIndex < this.map.getTileFlagCount(); tileIndex++) {
                hash.mix(this.map.getTileFlags(tileIndex) & ~MapTileFlags.TEMPORARY_CREEP);
            }
        }
    }

    private void contributeUnitStrengthHash(@NotNull StateHash hash) {
        UnitStrengthTable strengths = this.unitStrengthTable;

        hash.mixBoolean(strengths != null);

        if (strengths == null) {
            return;
        }

        for (int direction = 0; direction < UnitStrengthTable.DIRECTION_COUNT; direction++) {
            for (int unitType = 0; unitType < ScrUnitIds.NONE; unitType++) {
                hash.mix(strengths.getStrength(unitType, direction));
            }

            for (int added = 0; added < strengths.getAddedCount(); added++) {
                hash.mix(strengths.getStrength(ScrAddedUnitTypes.FIRST_ID + added, direction));
            }
        }
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes the simulation plugins of this game ({@link #closeSimulationPlugins()}); a second call does nothing.
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    @Override
    public void close() {
        this.closeSimulationPlugins();
    }
}
