package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.NetworkReplayScenario;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitGroupMovement;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayLoaderUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/**
 * Checks the simulation plugins of a running game: their creation inputs, events, decisions, adjustments, mod commands, replay sections, save
 * refusal and snapshot state; and the saved-game layout of a simulation extension.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScrSimulationExtensionTest {
    private static final @NotNull String HUMAN_NAME = "tester";
    private static final int SEED = 0x6AB9B92E;

    private static final int STEPPED_FRAMES = 48;
    private static final int MOD_COMMAND_FRAMES = 96;

    private static final int POSITION_X = 1000;
    private static final int POSITION_Y = 1000;
    private static final int TARGET_OFFSET = 24;
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The hit points the weakened target keeps, with eight fractional bits.
     */
    private static final int WEAK_HIT_POINTS = 1 << 8;
    /**
     * The base damage a decision gives a hit, with eight fractional bits: more than any Zergling has hit points.
     */
    private static final int LETHAL_DAMAGE = 1000 << 8;

    /**
     * The range an adjustment adds to a weapon, in map pixels.
     */
    private static final int RANGE_BONUS = 64;
    /**
     * The speed an adjusted unit is asked for, and the factor of its adjustment.
     */
    private static final int ADJUSTED_SPEED = 0x100;
    private static final int SPEED_FACTOR = 2;
    /**
     * The adjusted maximum hit points, with eight fractional bits: more than a Marine has.
     */
    private static final int MAXIMUM_HIT_POINTS = 100 << 8;

    private static final byte @NotNull [] MOD_COMMAND_DATA = {0x53, 0x43, 0x34, 0x4A};

    private static final @NotNull String REPLAY_SECTION_TAG = "TEST";
    /**
     * The size of the replay section a live game sets: many chunks of random data.
     */
    private static final int REPLAY_SECTION_SIZE = 3 * 1024 * 1024 + 7;

    private static final byte @NotNull [] SAVED_GAME_NAME = "refused".getBytes(StandardCharsets.US_ASCII);

    /**
     * The tick of the replay the seek tests play to before they seek back, and the tick they seek back to.
     */
    private static final int SEEK_FROM_TICK = 1200;
    private static final int SEEK_TO_TICK = 300;

    /**
     * The format mark of {@link AppendedPartLayout} and the DWORD its appended part writes.
     */
    private static final int APPENDED_PART_FORMAT_MARK = 'T' | 'E' << Byte.SIZE | 'S' << Short.SIZE | 'T' << (Integer.SIZE - Byte.SIZE);
    private static final int APPENDED_PART_VALUE = 0x5343344A;

    /**
     * The format mark of {@link ModPartLayout}, and the tags and data of the parts it adds.
     */
    private static final int MOD_PART_FORMAT_MARK = 'T' | 'E' << Byte.SIZE | 'S' << Short.SIZE | 'M' << (Integer.SIZE - Byte.SIZE);
    private static final @NotNull String LEADING_PART_TAG = "TSTL";
    private static final @NotNull String TRAILING_PART_TAG = "TSTT";
    private static final byte @NotNull [] LEADING_PART = {0x4C, 0x45, 0x41, 0x44};
    private static final byte @NotNull [] TRAILING_PART = new byte[70_000];

    /**
     * A layout of the native game parts and a part after them that writes {@link #APPENDED_PART_VALUE} and keeps the DWORD it reads.
     */
    private static final class AppendedPartLayout implements SaveLayout, SaveSection {
        private int readValue;

        private AppendedPartLayout() {
            this.readValue = 0;
        }

        @Override
        public int getFormatMark() {
            return APPENDED_PART_FORMAT_MARK;
        }

        @Override
        public @NotNull List<@NotNull SaveSection> createWorldParts() {
            List<SaveSection> parts = new ArrayList<>(new NativeSaveLayout().createWorldParts());

            parts.add(this);

            return parts;
        }

        @Override
        public void write(@NotNull SaveGameContext context, @NotNull SaveFileWriter output) {
            output.writeDword(APPENDED_PART_VALUE);
        }

        @Override
        public void read(@NotNull SaveGameContext context, @NotNull SaveFileReader input) {
            this.readValue = input.readDword();
        }
    }

    /**
     * A layout of the native game parts and a part after them, which adds two parts to the trailer and keeps the order of its reads and the parts
     * they found.
     */
    private static final class ModPartLayout implements SaveLayout, SaveSection {
        private static byte @Nullable [] readPart(@NotNull SaveGameFile file, @NotNull String tag) {
            try {
                return file.readModSection(tag);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }


        private final int formatMark;
        private final @NotNull Map<@NotNull String, byte @NotNull []> parts;

        private final @NotNull List<@NotNull String> reads;
        private byte @Nullable [] leadingPart;
        private byte @Nullable [] trailingPart;

        private ModPartLayout(int formatMark, @NotNull Map<@NotNull String, byte @NotNull []> parts) {
            this.formatMark = formatMark;
            this.parts      = parts;

            this.reads        = new ArrayList<>();
            this.leadingPart  = null;
            this.trailingPart = null;
        }

        @Override
        public int getFormatMark() {
            return this.formatMark;
        }

        @Override
        public @NotNull List<@NotNull SaveSection> createWorldParts() {
            List<SaveSection> worldParts = new ArrayList<>(new NativeSaveLayout().createWorldParts());

            worldParts.add(this);

            return worldParts;
        }

        @Override
        public @NotNull Map<@NotNull String, byte @NotNull []> createModParts(@NotNull SaveGameContext context) {
            return this.parts;
        }

        @Override
        public void readLeadingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
            this.reads.add("leading");
            this.leadingPart = readPart(file, LEADING_PART_TAG);
        }

        @Override
        public void readTrailingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
            this.reads.add("trailing");
            this.trailingPart = readPart(file, TRAILING_PART_TAG);
        }

        @Override
        public void write(@NotNull SaveGameContext context, @NotNull SaveFileWriter output) {
        }

        @Override
        public void read(@NotNull SaveGameContext context, @NotNull SaveFileReader input) {
            this.reads.add("world");
        }
    }

    /**
     * A layout of the native game parts whose parts cannot be created.
     */
    private static final class RefusingPartLayout implements SaveLayout {
        private RefusingPartLayout() {
        }

        @Override
        public int getFormatMark() {
            return MOD_PART_FORMAT_MARK;
        }

        @Override
        public @NotNull List<@NotNull SaveSection> createWorldParts() {
            return new NativeSaveLayout().createWorldParts();
        }

        @Override
        public @NotNull Map<@NotNull String, byte @NotNull []> createModParts(@NotNull SaveGameContext context) {
            throw Exceptions.newIllegalStateException("The parts of the layout cannot be created.");
        }
    }

    /**
     * A layout of the native game parts that keeps what the game holds when its parts are created and read: the state hash when the parts are
     * created, the first created unit when the leading parts are read and the first psi provider when the trailing parts are read.
     */
    private static final class ProbingPartLayout implements SaveLayout {
        private long createdStateHash;
        private int leadingUnitIndex;
        private int trailingProviderIndex;

        private ProbingPartLayout() {
            this.createdStateHash      = 0L;
            this.leadingUnitIndex      = -1;
            this.trailingProviderIndex = -1;
        }

        @Override
        public int getFormatMark() {
            return MOD_PART_FORMAT_MARK;
        }

        @Override
        public @NotNull List<@NotNull SaveSection> createWorldParts() {
            return new NativeSaveLayout().createWorldParts();
        }

        @Override
        public @NotNull Map<@NotNull String, byte @NotNull []> createModParts(@NotNull SaveGameContext context) {
            this.createdStateHash = context.getGame().getEngineGame().computeStateHash();

            return Map.of(LEADING_PART_TAG, LEADING_PART);
        }

        @Override
        public void readLeadingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
            this.leadingUnitIndex = context.getGame().getUnitSystem().requireUnitPool().getFirstCreatedIndex(true);
        }

        @Override
        public void readTrailingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
            this.trailingProviderIndex = context.getGame().getPsi().getFirstProviderIndex();
        }
    }

    private static @NotNull Game createLiveGame(@NotNull GameData gameData, @NotNull LiveGame live, @NotNull ChkFile scenario) throws IOException {
        ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), scenario, gameData,
                                                             live.getLocalPlayer(),
                                                             RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                             RunningGameScenario.INSTRUCTION_LIMIT);

        return runtime.getGame();
    }

    private static @NotNull Unit createUnit(@NotNull ReplayRuntime runtime, int unitType, int offset, int owner) {
        Unit[] created = new Unit[1];

        RunningGameScenario.runInCommandDispatch(runtime, () -> created[0] = RunningGameScenario.createUnit(runtime.getGame(),
                                                                                                            unitType,
                                                                                                            POSITION_X + offset, POSITION_Y,
                                                                                                            owner));

        return created[0];
    }

    private static @NotNull Unit createUnitAt(@NotNull ReplayRuntime runtime, int unitType, int positionX, int positionY) {
        Unit[] created = new Unit[1];

        RunningGameScenario.runInCommandDispatch(runtime, () -> created[0] = RunningGameScenario.createUnit(runtime.getGame(),
                                                                                                            unitType,
                                                                                                            positionX, positionY,
                                                                                                            RunningGameScenario.HUMAN));

        return created[0];
    }

    /**
     * Finds the center of a tile without walkable minitiles whose left neighbor tile carries a Marine.
     *
     * @return the blocked position and the position of the Marine on its left, as {@code x, y, x, y}
     */
    private static int @NotNull [] findBlockedPositionBesideGround(@NotNull Game game) {
        UnitPositioning positioning = game.getUnitPositioning();

        for (int tileY = 2; tileY < game.getMap().getHeight() - 2; tileY++) {
            for (int tileX = 2; tileX < game.getMap().getWidth() - 1; tileX++) {
                int blockedX = tileX * TerrainTileset.TILE_SIZE + TerrainTileset.TILE_SIZE / 2;
                int blockedY = tileY * TerrainTileset.TILE_SIZE + TerrainTileset.TILE_SIZE / 2;
                int groundX = blockedX - TerrainTileset.TILE_SIZE;

                if ((game.getMap().getTileFlags(tileX, tileY) & (MapTileFlags.WALKABLE | MapTileFlags.PARTIALLY_WALKABLE)) == 0 &&
                    positioning.isTerrainPlacementWalkable(ScrUnitIds.TERRAN_MARINE, groundX, blockedY)) {
                    return new int[]{blockedX, blockedY, groundX, blockedY};
                }
            }
        }

        return Assertions.fail("The map has no unwalkable tile beside ground.");
    }

    private static RecordingSimulationPluginSource.@NotNull RecordingPlugin findRecordingPlugin(@NotNull ReplayPlayer player) {
        Game game = player.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);
        ScrSimulationPlugins plugins = game.getSimulationPlugins();

        Assertions.assertNotNull(plugins);

        return (RecordingSimulationPluginSource.RecordingPlugin) plugins.getPlugins()[0];
    }

    private static void hit(@NotNull ReplayRuntime runtime, @NotNull Unit source, @NotNull Unit target) {
        RunningGameScenario.runInCommandDispatch(runtime, () -> runtime.getGame().getUnitDamage().dealWeaponHit(ScrWeaponIds.GAUSS_RIFLE,
                                                                                                                source, target,
                                                                                                                RunningGameScenario.INSTRUCTION_LIMIT));
    }

    private static @NotNull UnitDiedEvent findDeath(RecordingSimulationPluginSource.@NotNull Recording recording, @NotNull Unit unit) {
        List<UnitDiedEvent> deaths = recording.findEvents(UnitDiedEvent.class).stream().filter(event -> event.getUnit().getUnit() == unit).toList();

        Assertions.assertEquals(1, deaths.size(), "one death of the unit");

        return deaths.getFirst();
    }


    @Test
    void plugin_creation_sees_the_scenario_of_live_replayed_and_saved_games(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        byte[] mapData = MpqArchive.open(GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER)).readFile(ChkFile.ARCHIVE_ENTRY);
        LiveGame live = new LiveGame(MeleeGameSetup.createUseMapSettings(mapData, HUMAN_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST), SEED);
        ReplayFile replay = ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
        byte[] saveData = GameTestResources.readAllBytes(GameTestResources.SAVE_SINGLE_PLAYER_WITH_COMPUTER);
        LiveGame saved = SaveGameSession.read(SaveGameFile.parse(saveData)).createLiveGame();
        byte[] replayMapData = replay.getMapData();

        Assertions.assertNotNull(replayMapData);

        ChkFile replayScenario = ChkFile.parseTolerant(replayMapData);
        ChkFile liveScenario = ChkFile.parseTolerant(mapData);
        ChkFile inspectionScenario = ChkFile.parseTolerant(replayMapData);
        ChkFile savedScenario = ChkFile.parseTolerant(saved.getSetup().getMapData());
        ChkFile[] expected = {replayScenario, liveScenario, inspectionScenario, savedScenario};
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[expected.length];

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime replayed = new ReplayRuntime(replay, replayScenario, gameData,
                                                       RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                       RunningGameScenario.INSTRUCTION_LIMIT);

            games[0] = replayed.getGame();
            games[1] = createLiveGame(gameData, live, liveScenario);
            games[2] = ReplayLoaderUtils.createReplayInspectionState(replay, inspectionScenario, gameData);
            games[3] = createLiveGame(gameData, saved, savedScenario);
        });

        Assertions.assertEquals(expected.length, recording.getScenarios().size());

        for (int index = 0; index < expected.length; index++) {
            Assertions.assertSame(expected[index], recording.getScenarios().get(index), "the scenario at plugin creation");
            Assertions.assertSame(expected[index], games[index].getSetup().getScenario(), "the scenario of the setup");
        }
    }

    @Test
    void frame_start_runs_before_the_triggers_of_each_frame(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setFrameProbe(game -> {
            ScrTriggerContext triggers = game.getTriggerContext();

            return triggers == null ? -1 : triggers.getClockCountdown();
        });

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);

            for (int step = 0; step < STEPPED_FRAMES; step++) {
                int frame = game.getCurrentFrame();
                int countdown = triggers.getClockCountdown();
                int starts = recording.getFrameValues().size();

                Assertions.assertTrue(runtime.step(0));
                Assertions.assertEquals(frame + 1, game.getCurrentFrame());
                Assertions.assertEquals(starts + 1, recording.getFrameValues().size());
                Assertions.assertEquals(countdown, recording.getFrameValues().getLast(), "the frame start precedes the trigger step");
                Assertions.assertNotEquals(countdown, triggers.getClockCountdown(), "the trigger step of the frame ran");
            }
        });
    }

    @Test
    void death_by_weapon_damage_names_the_killer_and_the_weapon(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            Unit zergling = createUnit(runtime, ScrUnitIds.ZERG_ZERGLING, TARGET_OFFSET, RunningGameScenario.COMPUTER);

            recording.getEvents().clear();
            zergling.setHitPoints(WEAK_HIT_POINTS);
            hit(runtime, marine, zergling);

            UnitDamagedEvent damage = recording.findEvents(UnitDamagedEvent.class).getLast();
            UnitDiedEvent death = findDeath(recording, zergling);
            SimulationUnit killer = death.getKiller();

            Assertions.assertSame(zergling, damage.getTarget().getUnit());
            Assertions.assertNotNull(damage.getSource());
            Assertions.assertSame(marine, damage.getSource().getUnit());
            Assertions.assertEquals(ScrWeaponIds.GAUSS_RIFLE, damage.getWeapon());
            Assertions.assertTrue(damage.getDamage() >= WEAK_HIT_POINTS);
            Assertions.assertNotNull(killer);
            Assertions.assertSame(marine, killer.getUnit());
            Assertions.assertEquals(RunningGameScenario.HUMAN, death.getKillerPlayer());
            Assertions.assertEquals(ScrWeaponIds.GAUSS_RIFLE, death.getWeapon());
            Assertions.assertEquals(ScrUnitIds.ZERG_ZERGLING, death.getUnit().getUnitType());
            Assertions.assertEquals(RunningGameScenario.COMPUTER, death.getUnit().getOwnerIndex());
        });
    }

    @Test
    void death_animation_reports_the_sprite_its_iscript_creates(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            Unit zergling = createUnit(runtime, ScrUnitIds.ZERG_ZERGLING, TARGET_OFFSET, RunningGameScenario.COMPUTER);
            int zerglingSprite = zergling.requireSprite().getPoolIndex();
            int zerglingImage = zergling.requireSprite().requireMainImage().getImageTypeId();

            recording.getEvents().clear();
            zergling.setHitPoints(WEAK_HIT_POINTS);
            hit(runtime, marine, zergling);

            for (int step = 0; step < STEPPED_FRAMES; step++) {
                Assertions.assertTrue(runtime.step(0));
            }

            List<SpriteCreatedEvent> created = recording.findEvents(SpriteCreatedEvent.class).stream()
                                                        .filter(event -> event.getSourceSprite() == zerglingSprite)
                                                        .toList();
            SpritePool sprites = game.getSpriteSystem().getSpritePool();

            Assertions.assertEquals(1, created.size(), "one sprite of the death animation");
            Assertions.assertEquals(zerglingImage, created.getFirst().getSourceImageType());
            Assertions.assertNotNull(sprites);
            Assertions.assertEquals(created.getFirst().getSpriteType(), sprites.getSprite(created.getFirst().getSprite()).getSpriteTypeId());
        });
    }

    @Test
    void weapon_damage_decision_cancels_or_raises_the_damage(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            Unit zergling = createUnit(runtime, ScrUnitIds.ZERG_ZERGLING, TARGET_OFFSET, RunningGameScenario.COMPUTER);
            int hitPoints = zergling.getHitPoints();

            recording.getEvents().clear();
            recording.setDecider(decision -> {
                if (decision instanceof WeaponDamageDecision damage) {
                    damage.setCancelled(true);
                }
            });
            hit(runtime, marine, zergling);

            Assertions.assertEquals(hitPoints, zergling.getHitPoints(), "a cancelled hit deals no damage");
            Assertions.assertTrue(recording.findEvents(UnitDamagedEvent.class).isEmpty());

            recording.setDecider(decision -> {
                if (decision instanceof WeaponDamageDecision damage) {
                    damage.setDamage(LETHAL_DAMAGE);
                }
            });
            hit(runtime, marine, zergling);

            Assertions.assertEquals(0, zergling.getHitPoints(), "a raised hit kills the target");
            Assertions.assertEquals(ScrWeaponIds.GAUSS_RIFLE, findDeath(recording, zergling).getWeapon());
        });
    }

    @Test
    void adjustments_change_the_weapon_range_the_speed_and_the_maximum_hit_points(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            int range = game.getUnitTargeting().getWeaponMaximumRange(marine, ScrWeaponIds.GAUSS_RIFLE);
            int speed = game.getUnitSpeed().calculateModifiedSpeed(marine, ADJUSTED_SPEED);

            recording.setAdjuster(new ScrSimulationPlugin() {
                @Override
                public int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
                    return unit == marine ? range + RANGE_BONUS : range;
                }

                @Override
                public int adjustMovementSpeed(@NotNull Unit unit, int speed) {
                    return unit == marine ? speed * SPEED_FACTOR : speed;
                }

                @Override
                public int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
                    return unit == marine ? MAXIMUM_HIT_POINTS : maximumHitPoints;
                }
            });

            Assertions.assertEquals(range + RANGE_BONUS, game.getUnitTargeting().getWeaponMaximumRange(marine, ScrWeaponIds.GAUSS_RIFLE));
            Assertions.assertEquals(speed * SPEED_FACTOR, game.getUnitSpeed().calculateModifiedSpeed(marine, ADJUSTED_SPEED));
            Assertions.assertEquals(MAXIMUM_HIT_POINTS >> Byte.SIZE, game.getUnitQueries().getMaximumHitPoints(marine));

            RunningGameScenario.runInCommandDispatch(runtime, () -> game.getUnitHealth().setHitPoints(marine, MAXIMUM_HIT_POINTS + 1,
                                                                                                      RunningGameScenario.INSTRUCTION_LIMIT));

            Assertions.assertEquals(MAXIMUM_HIT_POINTS, marine.getHitPoints(), "the hit points stop at the adjusted maximum");
        });
    }

    @Test
    void order_decision_rejects_or_changes_an_issued_order(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            int idleOrder = marine.getPrimaryOrder();
            Runnable move = () -> game.getOrders().issue(marine,
                                                         ScrOrderIds.MOVE,
                                                         null,
                                                         POSITION_X, POSITION_Y + TARGET_OFFSET,
                                                         ScrUnitIds.NONE,
                                                         false,
                                                         RunningGameScenario.INSTRUCTION_LIMIT);

            recording.getEvents().clear();
            recording.setDecider(decision -> {
                if (decision instanceof OrderDecision order && order.getOrderId() == ScrOrderIds.MOVE) {
                    order.setRejected(true);
                }
            });
            RunningGameScenario.runInCommandDispatch(runtime, move);

            Assertions.assertEquals(idleOrder, marine.getPrimaryOrder(), "a rejected order leaves the orders unchanged");
            Assertions.assertTrue(recording.findEvents(OrderIssuedEvent.class).stream().noneMatch(event -> event.getOrderId() == ScrOrderIds.MOVE));

            recording.setDecider(decision -> {
                if (decision instanceof OrderDecision order && order.getOrderId() == ScrOrderIds.MOVE) {
                    order.setOrderId(ScrOrderIds.HOLD_POSITION);
                }
            });
            RunningGameScenario.runInCommandDispatch(runtime, move);

            OrderIssuedEvent issued = recording.findEvents(OrderIssuedEvent.class).getLast();

            Assertions.assertEquals(ScrOrderIds.HOLD_POSITION, marine.getPrimaryOrder(), "a changed order is issued instead");
            Assertions.assertSame(marine, issued.getUnit().getUnit());
            Assertions.assertEquals(ScrOrderIds.HOLD_POSITION, issued.getOrderId());
        });
    }

    @Test
    void order_decision_of_a_command_on_blocked_ground_keeps_the_requested_position(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            int[] positions = findBlockedPositionBesideGround(game);
            int blockedX = positions[0];
            int blockedY = positions[1];
            Unit marine = createUnitAt(runtime, ScrUnitIds.TERRAN_MARINE, positions[2], positions[3]);
            List<OrderDecision> decisions = new ArrayList<>();
            UnitSelection selection = game.getSelection();

            Assertions.assertNotNull(selection);

            recording.setDecider(decision -> {
                if (decision instanceof OrderDecision order && order.getUnit().getUnit() == marine) {
                    decisions.add(order);
                }
            });
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                selection.select(game, RunningGameScenario.HUMAN, new Unit[]{marine});

                Assertions.assertTrue(game.getUnitCommands().rightClick(RunningGameScenario.HUMAN,
                                                                        blockedX, blockedY,
                                                                        null,
                                                                        ScrUnitIds.NONE,
                                                                        false,
                                                                        RunningGameScenario.INSTRUCTION_LIMIT));
            });

            Assertions.assertEquals(1, decisions.size(), "one decision for the command");

            OrderDecision decision = decisions.getFirst();

            Assertions.assertFalse(decision.isInserted());
            Assertions.assertEquals(blockedX, decision.getRequestedPositionX());
            Assertions.assertEquals(blockedY, decision.getRequestedPositionY());
            Assertions.assertTrue(game.getUnitPositioning().isTerrainPlacementWalkable(ScrUnitIds.TERRAN_MARINE,
                                                                                       decision.getPositionX(), decision.getPositionY()),
                                  "the command moves its target off the blocked ground");

            int destination = UnitGroupMovement.calculateUnitPosition(game, ScrUnitIds.TERRAN_MARINE, positions[2], positions[3], blockedX, blockedY);

            Assertions.assertEquals(destination & WORD_MASK, decision.getPositionX(), "the destination of a command for one unit");
            Assertions.assertEquals(destination >>> Short.SIZE, decision.getPositionY());
        });
    }

    @Test
    void inserted_order_decision_leaves_a_rejected_order_out_of_the_queue(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData());
            Game game = runtime.getGame();
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE, 0, RunningGameScenario.HUMAN);
            List<OrderDecision> decisions = new ArrayList<>();
            int[] insertedOrder = {ScrOrderIds.PATROL};

            recording.setDecider(decision -> {
                if (!(decision instanceof OrderDecision order) || order.getUnit().getUnit() != marine) {
                    return;
                }

                decisions.add(order);

                if (order.isInserted()) {
                    order.setOrderId(insertedOrder[0]);
                    order.setRejected(insertedOrder[0] == ScrOrderIds.PATROL);
                }
            });
            RunningGameScenario.runInCommandDispatch(runtime, () -> game.getOrders().issue(marine,
                                                                                           ScrOrderIds.MOVE,
                                                                                           null,
                                                                                           POSITION_X, POSITION_Y + TARGET_OFFSET,
                                                                                           ScrUnitIds.NONE,
                                                                                           false,
                                                                                           RunningGameScenario.INSTRUCTION_LIMIT));

            Assertions.assertEquals(1, decisions.size(), "the queue work of an issued order offers no second decision");
            Assertions.assertFalse(decisions.getFirst().isInserted());
            Assertions.assertEquals(POSITION_Y + TARGET_OFFSET, decisions.getFirst().getRequestedPositionY());

            Runnable insert = () -> game.getOrders().queueBack(marine, ScrOrderIds.PATROL, null, POSITION_X, POSITION_Y, ScrUnitIds.NONE);

            recording.getEvents().clear();
            decisions.clear();
            RunningGameScenario.runInCommandDispatch(runtime, insert);

            Assertions.assertEquals(1, decisions.size());
            Assertions.assertTrue(decisions.getFirst().isInserted());
            Assertions.assertEquals(POSITION_X, decisions.getFirst().getRequestedPositionX());
            Assertions.assertNull(marine.getLastOrder(), "a rejected inserted order is not queued");
            Assertions.assertTrue(recording.findEvents(OrderIssuedEvent.class).isEmpty(), "an inserted order reports no issued order");

            insertedOrder[0] = ScrOrderIds.HOLD_POSITION;
            RunningGameScenario.runInCommandDispatch(runtime, insert);

            OrderPool.Order queued = marine.getLastOrder();

            Assertions.assertNotNull(queued);
            Assertions.assertEquals(ScrOrderIds.HOLD_POSITION, queued.getOrderId(), "a changed inserted order is queued instead");
        });
    }

    @Test
    void mod_command_reaches_the_plugins_and_is_kept_in_the_written_replay(@NotNull InstallationTestResources resources) throws Throwable {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        byte[] scenario = MpqArchive.open(map).readFile(ChkFile.ARCHIVE_ENTRY);
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(scenario, HUMAN_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST);
        LiveGame live = new LiveGame(setup, SEED);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[1];

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), ChkFile.parseTolerant(scenario), resources.getGameData(),
                                                                 live.getLocalPlayer(),
                                                                 RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                                 RunningGameScenario.INSTRUCTION_LIMIT);

            games[0] = runtime.getGame();
            NetworkReplayScenario.copyCodeConstants(runtime.getGame(), resources.getGamePath());
            NetworkReplayScenario.prepare(runtime.getGame());
            runtime.setSourceFile(GameSourceFile.read(map));
            runtime.start(0);

            Assertions.assertTrue(live.submitModCommand(MOD_COMMAND_DATA));

            new ReplayRunScenario(runtime, GameSpeed.FASTEST_DURATION, live::exchangeTurn).runTo(MOD_COMMAND_FRAMES);
        });

        Assertions.assertEquals(1, recording.getModCommandData().size());
        Assertions.assertArrayEquals(MOD_COMMAND_DATA, recording.getModCommandData().getFirst());
        Assertions.assertSame(games[0].getPlayerTable().getPlayer(live.getLocalPlayer()), recording.getModCommandPlayers().getFirst());

        List<ReplayCommand> recorded = ReplayFile.parse(live.writeReplay(0, 0))
                                                 .getCommands()
                                                 .stream()
                                                 .filter(command -> command.getTypeId() == ReplayCommandIds.MOD_COMMAND)
                                                 .toList();

        Assertions.assertEquals(1, recorded.size());
        Assertions.assertArrayEquals(new byte[]{(byte) MOD_COMMAND_DATA.length, 0x53, 0x43, 0x34, 0x4A}, recorded.getFirst().getPayload());
    }

    @Test
    void mod_command_submitter_of_a_live_session_queues_commands_of_the_local_player(@NotNull InstallationTestResources resources) throws Throwable {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        byte[] scenario = MpqArchive.open(map).readFile(ChkFile.ARCHIVE_ENTRY);
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(scenario, HUMAN_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST);
        LiveGame live = new LiveGame(setup, SEED);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Game[] games = new Game[1];
        ScrModCommandSubmitter[] submitters = new ScrModCommandSubmitter[2];

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), ChkFile.parseTolerant(scenario), resources.getGameData(),
                                                                 live.getLocalPlayer(),
                                                                 RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                                 RunningGameScenario.INSTRUCTION_LIMIT);

            games[0] = runtime.getGame();
            NetworkReplayScenario.copyCodeConstants(runtime.getGame(), resources.getGamePath());
            NetworkReplayScenario.prepare(runtime.getGame());
            runtime.setSourceFile(GameSourceFile.read(map));
            runtime.start(0);

            submitters[0] = runtime.getGame().getInterfaceLink().getModCommandSubmitter();

            live.startSession(runtime.getGame(), runtime.getFrameTiming());

            ScrModCommandSubmitter submitter = runtime.getGame().getInterfaceLink().getModCommandSubmitter();

            Assertions.assertNotNull(submitter);
            Assertions.assertTrue(submitter.submitModCommand(MOD_COMMAND_DATA));

            submitters[1] = submitter;

            new ReplayRunScenario(runtime, GameSpeed.FASTEST_DURATION, live::exchangeTurn).runTo(MOD_COMMAND_FRAMES);
        });

        Assertions.assertNull(submitters[0], "no submitter before the session starts");
        Assertions.assertSame(live, submitters[1]);
        Assertions.assertEquals(1, recording.getModCommandData().size());
        Assertions.assertArrayEquals(MOD_COMMAND_DATA, recording.getModCommandData().getFirst());
        Assertions.assertSame(games[0].getPlayerTable().getPlayer(live.getLocalPlayer()), recording.getModCommandPlayers().getFirst());
    }

    @Test
    void plugin_creation_sees_the_map_archive_of_a_live_game_started_from_a_map_file(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        MeleeGameSetup loaded = MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST);
        MpqArchive networkArchive = MpqArchive.open(map);
        MeleeGameSetup network = MeleeGameSetup.createUseMapSettings(networkArchive.readFile(ChkFile.ARCHIVE_ENTRY), HUMAN_NAME, ScrRaceIds.TERRAN, 0,
                                                                     GameSpeed.FASTEST);
        ReplayFile replay = ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
        LiveGame saved = SaveGameSession.read(SaveGameFile.parse(GameTestResources.readAllBytes(GameTestResources.SAVE_SINGLE_PLAYER_WITH_COMPUTER)))
                                        .createLiveGame();
        byte[] replayMapData = replay.getMapData();
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        Assertions.assertNotNull(replayMapData);
        network.setMapArchive(networkArchive);

        RecordingSimulationPluginSource.record(recording, () -> {
            createLiveGame(gameData, new LiveGame(loaded, SEED), ChkFile.parseTolerant(loaded.getMapData()));
            createLiveGame(gameData, new LiveGame(network, SEED), ChkFile.parseTolerant(network.getMapData()));
            new ReplayRuntime(replay, ChkFile.parseTolerant(replayMapData), gameData,
                              RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                              RunningGameScenario.INSTRUCTION_LIMIT);
            createLiveGame(gameData, saved, ChkFile.parseTolerant(saved.getSetup().getMapData()));
        });

        MpqArchive loadedArchive = loaded.getMapArchive();

        Assertions.assertNotNull(loadedArchive);
        Assertions.assertArrayEquals(loaded.getMapData(), loadedArchive.readFile(ChkFile.ARCHIVE_ENTRY), "the archive holds the scenario");
        Assertions.assertEquals(4, recording.getMapArchives().size());
        Assertions.assertSame(loadedArchive, recording.getMapArchives().get(0), "a single-player game loaded from its map file");
        Assertions.assertSame(networkArchive, recording.getMapArchives().get(1), "a network game whose map archive is set");
        Assertions.assertNull(recording.getMapArchives().get(2), "a replay");
        Assertions.assertNull(recording.getMapArchives().get(3), "a game started from a saved game");
    }

    @Test
    void replay_section_a_live_game_sets_is_offered_when_its_replay_plays_back(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        byte[] data = new byte[REPLAY_SECTION_SIZE];
        RecordingSimulationPluginSource.Recording writing = new RecordingSimulationPluginSource.Recording();
        RecordingSimulationPluginSource.Recording reading = new RecordingSimulationPluginSource.Recording();

        new Random(SEED).nextBytes(data);
        writing.setReplaySection(REPLAY_SECTION_TAG, data);
        reading.setReplaySection(REPLAY_SECTION_TAG, null);

        RecordingSimulationPluginSource.record(writing, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);

            for (int frame = 0; frame < STEPPED_FRAMES; frame++) {
                LiveMapGameScenario.stepFrame(runtime, live);
            }
        });

        ReplayFile written = ReplayFile.parse(live.writeReplay(STEPPED_FRAMES, 0));
        byte[] writtenMapData = written.getMapData();

        Assertions.assertNotNull(writtenMapData);

        RecordingSimulationPluginSource.record(reading, () -> new ReplayRuntime(written, ChkFile.parseTolerant(writtenMapData), gameData,
                                                                                RunningGameScenario.VIEWPORT_WIDTH,
                                                                                RunningGameScenario.VIEWPORT_HEIGHT,
                                                                                RunningGameScenario.INSTRUCTION_LIMIT));

        Assertions.assertNull(writing.getReplaySections().getFirst(), "a live game's own recording holds no section");
        Assertions.assertArrayEquals(data, written.readModSection(REPLAY_SECTION_TAG));
        Assertions.assertArrayEquals(data, reading.getReplaySections().getFirst(), "the played back replay offers the section");
    }

    @Test
    void save_and_load_are_refused_while_a_simulation_plugin_does_not_allow_a_save(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setSaveAllowed(false);

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);
            int queued = live.getOutgoingTurn().getLength();

            Assertions.assertFalse(runtime.getGame().isSaveAllowed());

            live.requestSaveGame(0, SAVED_GAME_NAME);

            Assertions.assertEquals(queued, live.getOutgoingTurn().getLength(), "no Save Game command is queued");
            Assertions.assertThrows(IllegalStateException.class, () -> SaveGameUtils.write(new SaveGameContext(runtime, live), description));

            recording.setSaveAllowed(true);
            live.requestSaveGame(0, SAVED_GAME_NAME);

            Assertions.assertTrue(live.getOutgoingTurn().getLength() > queued, "a Save Game command is queued once the plugin allows it");

            SaveGameFile file = SaveGameUtils.write(new SaveGameContext(runtime, live), description);
            LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
            ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, map);

            recording.setSaveAllowed(false);

            Assertions.assertThrows(IllegalStateException.class, () -> SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive)),
                                    "a game whose plugin does not allow a save is not loaded");
        });
    }

    @Test
    void a_game_is_saved_and_loaded_in_the_layout_a_simulation_extension_creates(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        AppendedPartLayout layout = new AppendedPartLayout();

        recording.setSaveLayout(layout);

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);
            SaveGameFile file = SaveGameUtils.write(new SaveGameContext(runtime, live), description);
            LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
            ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, map);

            SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive));

            Assertions.assertSame(layout, file.getLayout(), "the file's format mark names the extension's layout");
            Assertions.assertEquals(APPENDED_PART_VALUE, layout.readValue, "the appended part reads what it wrote");
        });
    }

    @Test
    void a_game_is_saved_and_loaded_with_the_parts_its_layout_adds(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        Map<String, byte[]> parts = new LinkedHashMap<>();

        parts.put(LEADING_PART_TAG, LEADING_PART);
        parts.put(TRAILING_PART_TAG, TRAILING_PART);

        ModPartLayout layout = new ModPartLayout(MOD_PART_FORMAT_MARK, parts);

        recording.setSaveLayout(layout);

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);
            SaveGameFile file = SaveGameFile.parse(SaveGameUtils.write(new SaveGameContext(runtime, live), description).toByteArray());

            Assertions.assertArrayEquals(LEADING_PART, file.readModSection(LEADING_PART_TAG));
            Assertions.assertArrayEquals(TRAILING_PART, file.readModSection(TRAILING_PART_TAG));
            Assertions.assertNull(file.readModSection("TSTX"));

            LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
            ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, map);

            Assertions.assertSame(file, recording.getSavedGameStarts().getLast(), "the loaded game's plugins are created with the saved game");
            Assertions.assertNull(recording.getSavedGameStarts().getFirst(), "a game of a lobby starts from no saved game");

            SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive));

            Assertions.assertEquals(List.of("leading", "world", "trailing"), layout.reads);
            Assertions.assertArrayEquals(LEADING_PART, layout.leadingPart);
            Assertions.assertArrayEquals(TRAILING_PART, layout.trailingPart);
        });
    }

    @Test
    void a_save_is_refused_when_its_layout_adds_parts_it_cannot_add(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);
            SaveGameContext context = new SaveGameContext(runtime, live);

            recording.setSaveLayout(new ModPartLayout(SaveGameFile.FORMAT_MARK, Map.of(LEADING_PART_TAG, LEADING_PART)));

            Assertions.assertThrows(IllegalStateException.class, () -> SaveGameUtils.write(context, description), "the native format adds no part");

            recording.setSaveLayout(new ModPartLayout(MOD_PART_FORMAT_MARK, Map.of("LMTS", LEADING_PART)));

            Assertions.assertThrows(IllegalStateException.class, () -> SaveGameUtils.write(context, description), "a part takes no native tag");
        });
    }

    @Test
    void a_save_whose_layout_cannot_create_its_parts_changes_the_game_as_a_written_save(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame writtenLive = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        LiveGame refusedLive = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime written = LiveMapGameScenario.startLive(gameData, writtenLive, map);
            ReplayRuntime refused = LiveMapGameScenario.startLive(gameData, refusedLive, map);

            createUnit(written, ScrUnitIds.PROTOSS_PYLON, 0, RunningGameScenario.HUMAN);
            createUnit(refused, ScrUnitIds.PROTOSS_PYLON, 0, RunningGameScenario.HUMAN);

            Assertions.assertEquals(written.getGame().getEngineGame().computeStateHash(), refused.getGame().getEngineGame().computeStateHash());

            recording.setSaveLayout(new ModPartLayout(MOD_PART_FORMAT_MARK, Map.of(LEADING_PART_TAG, LEADING_PART)));
            SaveGameUtils.write(new SaveGameContext(written, writtenLive), description);

            recording.setSaveLayout(new RefusingPartLayout());

            Assertions.assertThrows(IllegalStateException.class, () -> SaveGameUtils.write(new SaveGameContext(refused, refusedLive), description));
            Assertions.assertEquals(written.getGame().getEngineGame().computeStateHash(), refused.getGame().getEngineGame().computeStateHash(),
                                    "the refused save changes the game as the written save does");
        });
    }

    @Test
    void mod_parts_are_created_before_the_save_changes_the_game_and_read_around_the_pool_parts(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        SaveGameDescription description = new SaveGameDescription(SaveGameDescription.CLIENT_VERSION, false, SAVED_GAME_NAME, List.of(HUMAN_NAME),
                                                                  SaveGameDescription.CUSTOM_GAME_TYPE, "", "", 0);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        ProbingPartLayout layout = new ProbingPartLayout();

        recording.setSaveLayout(layout);

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);

            createUnit(runtime, ScrUnitIds.PROTOSS_PYLON, 0, RunningGameScenario.HUMAN);

            long unsavedStateHash = runtime.getGame().getEngineGame().computeStateHash();
            SaveGameFile file = SaveGameUtils.write(new SaveGameContext(runtime, live), description);

            Assertions.assertEquals(unsavedStateHash, layout.createdStateHash, "the parts are created before the save changes the game");

            LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
            ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, map);

            SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive));

            Assertions.assertEquals(0, layout.leadingUnitIndex, "the leading parts are read before the pool parts create the units");
            Assertions.assertEquals(0, layout.trailingProviderIndex, "the trailing parts are read before the Pylons join the provider list");
            Assertions.assertNotEquals(0, loaded.getGame().getPsi().getFirstProviderIndex(), "the saved Pylon joins the provider list");
        });
    }

    @Test
    void the_replay_of_a_live_game_is_refused_while_a_simulation_plugin_does_not_allow_it(@NotNull InstallationTestResources resources) throws Throwable {
        GameData gameData = resources.getGameData();
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(map, HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, map);

            Assertions.assertTrue(runtime.getGame().isReplayAllowed());

            recording.setReplayAllowed(false);

            Assertions.assertFalse(runtime.getGame().isReplayAllowed());
        });
    }

    /**
     * A plugin that writes its state with the game snapshot leaves its game able to snapshot: a seek back restores the plugin's state with the
     * game to that of a straight playback.
     */
    @Test
    void seek_back_restores_the_state_a_simulation_plugin_writes_with_the_snapshot(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setSnapshotForm(true);

        RecordingSimulationPluginSource.record(recording, () -> {
            GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
            ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
            ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
            Timeline timeline = player.findTimeline();

            Assertions.assertNotNull(timeline, "a plugin that writes its state leaves its game able to snapshot");

            player.seek(SEEK_FROM_TICK);

            int laterFrames = findRecordingPlugin(player).getStartedFrames();

            player.seek(SEEK_TO_TICK);
            straight.seek(SEEK_TO_TICK);

            Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
            Assertions.assertTrue(findRecordingPlugin(straight).getStartedFrames() < laterFrames);
            Assertions.assertEquals(findRecordingPlugin(straight).getStartedFrames(), findRecordingPlugin(player).getStartedFrames());
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), player.getSimulation().getGame().computeStateHash());
        });
    }

    /**
     * A plugin without a snapshot form keeps its game from snapshots: an engine playback seeks it back by a restart on a new game, which reaches
     * the plugin state and the game state of a straight playback.
     */
    @Test
    void seek_back_restarts_a_replay_whose_simulation_plugin_has_no_snapshot_form(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
            ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
            ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
            List<org.fogofwarlabs.sc4j.engine.game.Game> previousGames = new ArrayList<>();

            player.addListener(new ReplayPlayer.Listener() {
                @Override
                public void onRestarted(@NotNull ReplayPlayer restarted, org.fogofwarlabs.sc4j.engine.game.@NotNull Game previousGame) {
                    previousGames.add(previousGame);
                }
            });

            Assertions.assertFalse(player.getSimulation().getGame().canSnapshot());
            Assertions.assertNull(player.findTimeline(), "a game that cannot snapshot has no timeline");
            Assertions.assertTrue(player.canSeekBack(), "a playback seeks back by a restart");

            player.seek(SEEK_FROM_TICK);

            org.fogofwarlabs.sc4j.engine.game.Game game = player.getSimulation().getGame();

            player.seek(SEEK_TO_TICK);
            straight.seek(SEEK_TO_TICK);

            Assertions.assertEquals(List.of(game), previousGames);
            Assertions.assertNotSame(game, player.getSimulation().getGame());
            Assertions.assertEquals(straight.getTick(), player.getTick());
            Assertions.assertEquals(findRecordingPlugin(straight).getStartedFrames(), findRecordingPlugin(player).getStartedFrames());
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), player.getSimulation().getGame().computeStateHash());
        });
    }

    /**
     * The replay runtime of a game whose plugin has no snapshot form plays forward only, also when it is asked to seek back: it keeps no
     * timeline and a seek back starts none, without a failure.
     */
    @Test
    void replay_runtime_plays_forward_only_while_a_simulation_plugin_has_no_snapshot_form(@NotNull InstallationTestResources resources) throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        RecordingSimulationPluginSource.record(recording, () -> {
            ReplayRuntime runtime = RunningGameScenario.startClientReplay(resources.getGameData(), GameTestResources.REPLAY_TERRAN_VS_COMPUTER, true);
            ReplayPlayer player = runtime.getPlayer();
            ReplaySession session = runtime.getSession();

            Assertions.assertNotNull(player);
            Assertions.assertNotNull(session);

            for (int frame = 0; frame < STEPPED_FRAMES; frame++) {
                Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
            }

            long completed = session.getLastCompletedFrame();

            Assertions.assertFalse(runtime.getGame().getEngineGame().canSnapshot());
            Assertions.assertNull(player.findTimeline());
            Assertions.assertFalse(runtime.canSeekBack());

            runtime.requestSeek(completed / 2);

            Assertions.assertFalse(runtime.isSeeking());
            Assertions.assertNull(runtime.getFailure());
            Assertions.assertEquals(completed, session.getLastCompletedFrame());
        });
    }
}
