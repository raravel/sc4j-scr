package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.client.audio.*;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestResultUtils;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrSoundFiles;
import org.fogofwarlabs.sc4j.scr.data.type.ScrSoundTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTechnology;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Verifies that the sounds of a Stim Pack command, a single-unit Unload command and an Unload All order in a headless
 * live single-player game survive the frame increment of their game loop and reach the client's playback layer through
 * the tick effect journal ({@link SoundEffectListener}, {@link ScrSoundPlayer}, {@link ClientSoundPlayback#playEvent}), that
 * the sounds of the startup phases play at the first play step before the sounds of the first loop, that a muted sound
 * player plays none of the sounds it gets, and that the playback's decisions for replays on a silent device on a simulated
 * clock (which sound plays on which channel at which gain and position, which channel stops) match their recorded traces.
 */
@RequiresInstallation
final class ClientSoundPlaybackTest {
    private static final int INSTRUCTION_LIMIT = 100000;

    /**
     * The installed melee map and its scenario file.
     */
    private static final @NotNull String MELEE_MAP_EXTENSION = ".scm";
    private static final @NotNull String SCENARIO_FILE = "staredit\\scenario.chk";

    /**
     * The lobby of the live game: the human's name, the Fastest speed and the game seed.
     */
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final int FASTEST_SPEED = 6;
    private static final int GAME_SEED = 777;

    private static final int TILE_SIZE = 32;

    /**
     * The milliseconds of a Fastest frame, the elapsed time and host tick step of every loop.
     */
    private static final int FRAME_DURATION = 42;
    /**
     * The game loops run before the test units are created.
     */
    private static final int STARTUP_FRAMES = 8;

    /**
     * The distance of the test units from the Command Center, and the offsets of the passengers and the Dropship from the first Marine.
     */
    private static final int UNIT_DISTANCE = 96;
    private static final int PASSENGER_OFFSET = 24;
    private static final int SECOND_PASSENGER_OFFSET = 48;
    private static final int DROPSHIP_HORIZONTAL_OFFSET = 64;
    private static final int DROPSHIP_VERTICAL_OFFSET = 48;

    /**
     * The played IDs of the Stim Pack sounds, and the volume an on-screen sound exceeds.
     */
    private static final int FIRST_STIM_SOUND = 278;
    private static final int LAST_STIM_SOUND = 279;
    private static final int AUDIBLE_VOLUME = 10;
    /**
     * The played ID of the Terran transport unload sound ({@code Misc\TDrTra01.wav}): the transport unload sound {@code 43} plus the
     * Terran race offset {@code 1}.
     */
    private static final int TERRAN_TRANSPORT_UNLOAD_SOUND = 44;
    /**
     * The sounds raised after each setup tick, after the first game loop and after every game loop of a replay, which its start and first loops
     * do not raise, and the slot index of their source unit.
     */
    private static final int SETUP_TICK_SOUND = FIRST_STIM_SOUND;
    private static final int FIRST_LOOP_SOUND = TERRAN_TRANSPORT_UNLOAD_SOUND;
    private static final int LOOP_SOUND = TERRAN_TRANSPORT_UNLOAD_SOUND;
    private static final int SOUND_SOURCE_INDEX = 1;

    /**
     * The game loop budgets of a command sound, a boarding, the pause after the unload and the Unload All order.
     */
    private static final int SOUND_FRAMES = 30;
    private static final int BOARDING_FRAMES = 400;
    private static final int SETTLE_FRAMES = 20;
    private static final int UNLOAD_ALL_FRAMES = 60;

    /**
     * The unit status bit of a unit loaded in a transport.
     */
    private static final int LOADED_STATUS = 0x40;

    /**
     * The fields of a played event record: the sound ID, the volume and whether its file resolves.
     */
    private static final int SOUND_ID_FIELD = 0;
    private static final int VOLUME_FIELD = 1;
    private static final int AVAILABLE_FIELD = 2;
    private static final int AVAILABLE = 1;

    /**
     * The replays of the decision traces and the SHA-256 digests of their traces; each trace is also written to the test results
     * ({@code audio-trace-<replay>.txt}).
     */
    private static final @NotNull List<String> TRACE_REPLAYS = List.of(GameTestResources.REPLAY_TERRAN_VS_COMPUTER,
                                                                       GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY,
                                                                       GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE);
    private static final @NotNull List<String> TRACE_DIGESTS = List.of("b93163768a5592f2cf9a8b545c3a20413dcadd96e603a0a2f25edffef9566ebc",
                                                                       "94180003fb197f5884ad663512972c660462844b2df5cd744cd4ad4a2998f17e",
                                                                       "612cff7c0540b384b3f67c7f0e207315682addf1d6c6290917e461bcc189c578");
    /**
     * The game loops played before a trace, whose sounds are discarded, and the game loops of a trace; each loop is {@link #FRAME_DURATION}
     * milliseconds of the simulated clock.
     */
    private static final int TRACE_SKIPPED_LOOPS = 6000;
    private static final int TRACE_LOOPS = 4000;
    /**
     * The game loops between camera moves: the camera moves to the first positioned sound of a loop at most this often.
     */
    private static final int TRACE_CAMERA_LOOPS = 100;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;
    private static final @NotNull String TRACE_FILE_PREFIX = "audio-trace-";
    private static final @NotNull String TRACE_FILE_SUFFIX = ".txt";
    private static final @NotNull String TRACE_DIGEST_ALGORITHM = "SHA-256";

    /**
     * A silent device that writes every buffer upload, voice start and stop of a playing voice into its trace lines, with the game loop.
     */
    private static final class TraceDevice implements AudioDevice {
        private final @NotNull SilentAudioDevice device;
        private final @NotNull StringBuilder trace;

        private final @NotNull List<AudioBuffer> buffers;
        private int loop;
        private int voiceCount;

        /**
         * Creates a {@link TraceDevice} instance.
         *
         * @param device the silent device that times the voices
         * @param trace  receives the trace lines of the device
         */
        private TraceDevice(@NotNull SilentAudioDevice device, @NotNull StringBuilder trace) {
            this.device = device;
            this.trace  = trace;

            this.buffers    = new ArrayList<>();
            this.loop       = 0;
            this.voiceCount = 0;
        }

        /**
         * Sets the game loop of the following trace lines.
         *
         * @param loop the game loop
         */
        private void setLoop(int loop) {
            this.loop = loop;
        }

        @Override
        public long getTime() {
            return this.device.getTime();
        }

        @Override
        public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
            AudioBuffer buffer = this.device.createBuffer(clip);

            this.trace.append(this.loop).append(" buffer ").append(this.buffers.size()).append(' ').append(clip.getChannelCount()).append(' ')
                      .append(clip.getSampleRate()).append(' ').append(clip.getFrameCount()).append('\n');
            this.buffers.add(buffer);

            return buffer;
        }

        @Override
        public @NotNull AudioVoice createVoice() {
            return new TraceVoice(this, this.device.createVoice(), this.voiceCount++);
        }

        @Override
        public @NotNull StreamVoice createStreamVoice() {
            return this.device.createStreamVoice();
        }

        @Override
        public void close() {
            this.device.close();
        }
    }

    /**
     * A voice of a {@link TraceDevice}.
     */
    private static final class TraceVoice implements AudioVoice {
        private final @NotNull TraceDevice owner;
        private final @NotNull AudioVoice voice;
        private final int number;

        private @Nullable AudioBuffer buffer;
        private boolean looping;
        private float gain;
        private float pan;

        /**
         * Creates a {@link TraceVoice} instance.
         *
         * @param owner  the device
         * @param voice  the silent voice
         * @param number the voice's creation number
         */
        private TraceVoice(@NotNull TraceDevice owner, @NotNull AudioVoice voice, int number) {
            this.owner  = owner;
            this.voice  = voice;
            this.number = number;

            this.buffer  = null;
            this.looping = false;
            this.gain    = 1.0f;
            this.pan     = 0.0f;
        }

        @Override
        public boolean isPlaying() {
            return this.voice.isPlaying();
        }

        @Override
        public void setBuffer(@Nullable AudioBuffer buffer) {
            this.voice.setBuffer(buffer);
            this.buffer = buffer;
        }

        @Override
        public void setLooping(boolean looping) {
            this.voice.setLooping(looping);
            this.looping = looping;
        }

        @Override
        public void setGain(float gain) {
            this.voice.setGain(gain);
            this.gain = gain;
        }

        @Override
        public void setPan(float pan) {
            this.voice.setPan(pan);
            this.pan = pan;
        }

        @Override
        public void start() {
            this.voice.start();
            this.owner.trace.append(this.owner.loop).append(" start ").append(this.number).append(' ')
                            .append(this.buffer == null ? -1 : this.owner.buffers.indexOf(this.buffer)).append(' ').append(this.gain).append(' ')
                            .append(this.pan).append(' ').append(this.looping).append('\n');
        }

        @Override
        public void stop() {
            if (this.voice.isPlaying()) {
                this.owner.trace.append(this.owner.loop).append(" stop ").append(this.number).append('\n');
            }

            this.voice.stop();
        }

        @Override
        public void release() {
            this.voice.release();
        }
    }

    /**
     * Steps the callback until its condition succeeds or the frame budget is exhausted.
     *
     * @param step   the frame callback
     * @param done   the completion predicate
     * @param frames the maximum number of steps
     */
    private static void stepUntil(@NotNull Runnable step, @NotNull BooleanSupplier done, int frames) {
        for (int index = 0; index < frames && !done.getAsBoolean(); index++) {
            step.run();
        }
    }

    /**
     * Finds the first allocated, visible command center of an owner.
     *
     * @param state the initialized world
     * @param owner the required owner
     * @return the matching unit, or {@code null} if none is present
     */
    private static @Nullable Unit findCommandCenter(@NotNull Game state, int owner) {
        UnitPool pool = state.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            Unit unit = pool.getUnit(index);

            if (pool.isAllocated(index) && unit.getSpriteOrNull() != null && unit.getOwnerIndex() == owner &&
                unit.getUnitId() == ScrUnitIds.TERRAN_COMMAND_CENTER) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Encodes the allocated unit handle into two little-endian bytes.
     *
     * @param state the initialized world
     * @param unit  the selected unit
     * @return the encoded handle bytes
     */
    private static byte @NotNull [] encodeUnitHandle(@NotNull Game state, @NotNull Unit unit) {
        UnitPool unitPool = state.getUnitSystem().getUnitPool();
        int poolIndex = unit.getIndex();

        Assertions.assertNotNull(unitPool);

        int value = unitPool.getHandle(poolIndex);

        return new byte[]{(byte) value, (byte) (value >>> Byte.SIZE)};
    }

    /**
     * Reads a replay of the test resources.
     *
     * @param replay the replay, a {@link GameTestResources} name
     * @return the replay
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayFile readReplay(@NotNull String replay) throws IOException {
        return ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(replay)));
    }

    /**
     * Reads the map a replay carries.
     *
     * @param replayFile the replay
     * @return the map
     * @throws IOException if the map cannot be parsed
     */
    private static @NotNull ChkFile readMap(@NotNull ReplayFile replayFile) throws IOException {
        byte[] mapContents = replayFile.getMapData();

        Assertions.assertNotNull(mapContents);

        return ChkFile.parseTolerant(mapContents);
    }

    /**
     * Creates the runtime of a replay with the viewport and the instruction limit of the running game scenario, not started.
     *
     * @param replayFile the replay
     * @param map        the map of the replay
     * @param gameData   the game data
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException if a required installed resource cannot be loaded
     */
    private static @NotNull ReplayRuntime createReplayRuntime(@NotNull ReplayFile replayFile, @NotNull ChkFile map,
                                                              @NotNull GameData gameData) throws IOException {
        return new ReplayRuntime(replayFile,
                                 map,
                                 gameData,
                                 RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                 RunningGameScenario.INSTRUCTION_LIMIT);
    }

    /**
     * Creates a sound playback without audio output, whose observer still sees every played event.
     *
     * @param files the installed sound files
     * @return the created {@link ClientSoundPlayback} instance
     */
    private static @NotNull ClientSoundPlayback createPlayback(@NotNull ScrSoundFiles files) {
        return new ClientSoundPlayback(new LwjglPlatform(VideoDecoder.NONE).getSoundDecoder(), files, null);
    }

    /**
     * Creates the engine sound listener with a sound player of a runtime's game and adds it to the simulation of the runtime; added before the
     * start, it hears the startup phases.
     *
     * @param runtime  the runtime
     * @param playback the playback that plays the sounds
     * @param camera   the camera used to resolve sound positions
     * @return the sound player of the listener
     */
    private static @NotNull ScrSoundPlayer listenToSounds(@NotNull ReplayRuntime runtime, @NotNull ClientSoundPlayback playback,
                                                          @NotNull ClientCamera camera) {
        Game game = runtime.getGame();
        Simulation simulation = runtime.getSimulation();
        ScrSoundPlayer soundPlayer = new ScrSoundPlayer(playback, new ScrGameView(game), new ScrPresentation(game), camera);

        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), soundPlayer));

        return soundPlayer;
    }

    /**
     * Finds the first played sound ID inside the inclusive range.
     *
     * @param heard the played event records
     * @param first the first ID in the range
     * @param last  the last ID in the range
     * @return the event record, or {@code null} if no sound matches
     */
    private static int @Nullable [] findSoundEvent(@NotNull List<int[]> heard, int first, int last) {
        for (int[] sound : heard) {
            if (sound[SOUND_ID_FIELD] >= first && sound[SOUND_ID_FIELD] <= last) {
                return sound;
            }
        }

        return null;
    }

    /**
     * Formats played sound IDs for a failed fixture assertion.
     *
     * @param heard the played event records
     * @return the ID list
     */
    private static @NotNull String formatSoundEvents(@NotNull List<int[]> heard) {
        StringBuilder text = new StringBuilder();

        for (int[] sound : heard) {
            text.append(sound[SOUND_ID_FIELD]).append(' ');
        }

        return text.toString();
    }

    /**
     * Plays a replay for {@link #TRACE_SKIPPED_LOOPS} game loops without sound, then for {@link #TRACE_LOOPS} game loops with a camera that
     * follows the sounds, and records every played sound event (sound, source unit type, position, volume, priority, property bits,
     * availability) and every device decision of the playback; the device decisions of a loop follow its events.
     *
     * @param gameData the game data
     * @param files    the installed sound files
     * @param replay   the replay, a {@link GameTestResources} name
     * @return the trace
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull String recordTrace(@NotNull GameData gameData, @NotNull ScrSoundFiles files, @NotNull String replay) throws IOException {
        ReplayFile replayFile = readReplay(replay);
        ChkFile map = readMap(replayFile);
        ReplayRuntime runtime = createReplayRuntime(replayFile, map, gameData);

        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        Game game = runtime.getGame();
        ClientCamera camera = new ClientCamera(map.getWidth() * TILE_SIZE, map.getHeight() * TILE_SIZE);
        StringBuilder trace = new StringBuilder();
        StringBuilder eventTrace = new StringBuilder();
        StringBuilder deviceTrace = new StringBuilder();
        long[] time = {0L};
        ScrSoundTypeView sounds = gameData.getSoundTypes();
        UnitSounds held = game.getUnitSounds();
        int[] firstSound = {0, 0};

        int cameraLoop = TRACE_SKIPPED_LOOPS - TRACE_CAMERA_LOOPS;

        camera.centerOn(map.getWidth() * TILE_SIZE / 2.0f, map.getHeight() * TILE_SIZE / 2.0f);

        TraceDevice device = new TraceDevice(new SilentAudioDevice(() -> time[0]), deviceTrace);
        SoundDecoder decoder = new LwjglPlatform(VideoDecoder.NONE).getSoundDecoder();

        // Keeps the sound effects bus at full gain; the traces record the gains of the playback itself.
        try (AudioMixer mixer = new AudioMixer(device);
             ClientSoundPlayback playback = new ClientSoundPlayback(decoder, files, FixedVolume.createFullAudio(mixer, decoder))) {
            TickEffects effects = runtime.getSimulation().getEffects();

            // Takes the position of the first sound of each loop before the sound listener drops the loop's sounds.
            runtime.getSimulation().addTickListener((engineGame, tick) -> {
                firstSound[0] = held.getCount() > 0 ? held.getX(0) : 0;
                firstSound[1] = held.getCount() > 0 ? held.getY(0) : 0;
            });

            listenToSounds(runtime, playback, camera);

            playback.setObserver((soundId, sourceUnitType, positionX, positionY, volume, available) -> {
                boolean known = soundId >= 0 && soundId < sounds.getCount();

                eventTrace.append(game.getCurrentFrame()).append(" event ").append(soundId).append(' ').append(sourceUnitType)
                          .append(' ').append(positionX).append(' ').append(positionY).append(' ').append(volume)
                          .append(' ').append(known ? sounds.getPriority(soundId) : -1).append(' ').append(known ? sounds.getFlags(soundId) : -1)
                          .append(' ').append(available).append('\n');
            });

            effects.setPresenting(false);

            for (int loop = 0; loop < TRACE_SKIPPED_LOOPS && runtime.getFailure() == null; loop++) {
                runtime.step(FRAME_DURATION);
            }

            effects.setPresenting(true);

            for (int loop = TRACE_SKIPPED_LOOPS; loop < TRACE_SKIPPED_LOOPS + TRACE_LOOPS; loop++) {
                time[0] = loop * FRAME_DURATION * NANOSECONDS_PER_MILLISECOND;
                device.setLoop(loop);

                // Resets the first sound position; a step past the replay's end runs no loop.
                firstSound[0] = 0;
                firstSound[1] = 0;

                runtime.step(FRAME_DURATION);

                boolean positioned = firstSound[0] != 0 || firstSound[1] != 0;

                if (positioned && loop - cameraLoop >= TRACE_CAMERA_LOOPS) {
                    cameraLoop = loop;
                    camera.centerOn(firstSound[0], firstSound[1]);
                    trace.append(loop).append(" camera ").append(firstSound[0]).append(' ').append(firstSound[1]).append('\n');
                }

                effects.play();

                trace.append(eventTrace).append(deviceTrace);
                eventTrace.setLength(0);
                deviceTrace.setLength(0);

                if (runtime.getFailure() != null || runtime.getSession() == null || runtime.getSession().isEnded()) {
                    break;
                }
            }
        }

        trace.append(deviceTrace);

        return trace.toString();
    }

    @Test
    void replay_sound_decisions_match_recorded_traces() throws IOException, NoSuchAlgorithmException {
        List<String> digests = new ArrayList<>();

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrSoundFiles files = new ScrSoundFiles(ScrResourceProvider.borrow(storage));

            for (int index = 0; index < TRACE_REPLAYS.size(); index++) {
                String replay = TRACE_REPLAYS.get(index);
                String trace = recordTrace(gameData, files, replay);
                byte[] contents = trace.getBytes(StandardCharsets.UTF_8);
                String name = Path.of(replay).getFileName().toString();
                Path result = TestResultUtils.getResultPath(TRACE_FILE_PREFIX + name + TRACE_FILE_SUFFIX);

                Files.createDirectories(result.toAbsolutePath().getParent());
                Files.write(result, contents);

                digests.add(HexFormat.of().formatHex(MessageDigest.getInstance(TRACE_DIGEST_ALGORITHM).digest(contents)));
            }
        }

        Assertions.assertEquals(TRACE_DIGESTS, digests, "the decision traces changed, see " + TRACE_FILE_PREFIX + "*" + TRACE_FILE_SUFFIX);
    }

    @Test
    void setup_tick_sounds_play_at_the_first_play_step_before_the_sounds_of_the_first_loop() throws IOException {
        ReplayFile replayFile = readReplay(GameTestResources.REPLAY_TERRAN_VS_COMPUTER);
        ChkFile map = readMap(replayFile);

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             ClientSoundPlayback playback = createPlayback(new ScrSoundFiles(ScrResourceProvider.borrow(storage)))) {
            ReplayRuntime runtime = createReplayRuntime(replayFile, map, gameData);
            UnitSounds sounds = runtime.getGame().getUnitSounds();
            org.fogofwarlabs.sc4j.engine.entity.Unit source = new org.fogofwarlabs.sc4j.engine.entity.Unit(SOUND_SOURCE_INDEX);
            int[] setupTicks = {0};
            int[] loops = {0};
            List<Integer> heard = new ArrayList<>();

            // Raises one sound after each setup tick and one after the first loop, before the sound listener takes them.
            runtime.getSimulation().addTickListener(new TickListener() {
                @Override
                public void onSetupTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
                    setupTicks[0]++;
                    sounds.playWithoutPosition(SETUP_TICK_SOUND, source);
                }

                @Override
                public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
                    if (loops[0]++ == 0) {
                        sounds.playWithoutPosition(FIRST_LOOP_SOUND, source);
                    }
                }
            });

            listenToSounds(runtime, playback, new ClientCamera(map.getWidth() * TILE_SIZE, map.getHeight() * TILE_SIZE));

            // No audio in tests: the observer still sees every played event.
            playback.setEnabled(false);
            playback.setObserver((soundId, sourceUnitType, positionX, positionY, volume, available) -> {
                if (soundId == SETUP_TICK_SOUND || soundId == FIRST_LOOP_SOUND) {
                    heard.add(soundId);
                }
            });

            runtime.start(0);

            Assertions.assertNull(runtime.getFailure());
            Assertions.assertNotEquals(0, setupTicks[0], "the start ran setup ticks");
            Assertions.assertEquals(List.of(), heard, "no sound plays inside the start");

            Assertions.assertTrue(runtime.step(FRAME_DURATION));
            Assertions.assertEquals(1, loops[0], "one loop ran");

            runtime.getSimulation().getEffects().play();

            List<Integer> expected = new ArrayList<>(Collections.nCopies(setupTicks[0], SETUP_TICK_SOUND));

            expected.add(FIRST_LOOP_SOUND);

            Assertions.assertEquals(expected, heard, "each setup tick's sound plays once, before the sound of the first loop");
        }
    }

    @Test
    void a_muted_sound_player_plays_none_of_the_sounds_of_its_loops() throws IOException {
        ReplayFile replayFile = readReplay(GameTestResources.REPLAY_TERRAN_VS_COMPUTER);
        ChkFile map = readMap(replayFile);

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             ClientSoundPlayback playback = createPlayback(new ScrSoundFiles(ScrResourceProvider.borrow(storage)))) {
            ReplayRuntime runtime = createReplayRuntime(replayFile, map, gameData);

            runtime.start(0);

            Assertions.assertNull(runtime.getFailure());

            UnitSounds sounds = runtime.getGame().getUnitSounds();
            org.fogofwarlabs.sc4j.engine.entity.Unit source = new org.fogofwarlabs.sc4j.engine.entity.Unit(SOUND_SOURCE_INDEX);
            TickEffects effects = runtime.getSimulation().getEffects();
            List<Integer> heard = new ArrayList<>();

            // Raises one sound after each loop, before the sound listener takes it.
            runtime.getSimulation().addTickListener((engineGame, tick) -> sounds.playWithoutPosition(LOOP_SOUND, source));

            ScrSoundPlayer soundPlayer = listenToSounds(runtime, playback, new ClientCamera(map.getWidth() * TILE_SIZE, map.getHeight() * TILE_SIZE));

            // No audio in tests: the observer still sees every played event.
            playback.setEnabled(false);
            playback.setObserver((soundId, sourceUnitType, positionX, positionY, volume, available) -> {
                if (soundId == LOOP_SOUND) {
                    heard.add(soundId);
                }
            });

            soundPlayer.setAudible(false);

            Assertions.assertTrue(runtime.step(FRAME_DURATION));

            effects.play();

            Assertions.assertEquals(List.of(), heard, "a muted loop plays no sound");

            soundPlayer.setAudible(true);

            Assertions.assertTrue(runtime.step(FRAME_DURATION));

            effects.play();

            Assertions.assertEquals(List.of(LOOP_SOUND), heard, "the next audible loop plays only its own sound");
        }
    }

    @Test
    void command_and_order_sounds_reach_playback_layer() throws IOException {
        Path mapPath;

        try (Stream<Path> maps = Files.list(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER))) {
            mapPath = maps.filter(path -> path.getFileName().toString().endsWith(MELEE_MAP_EXTENSION)).sorted().findFirst().orElse(null);
        }

        Assertions.assertNotNull(mapPath, "An installed melee map is required.");

        byte[] mapData = MpqArchive.open(mapPath).readFile(SCENARIO_FILE);

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            MeleeGameSetup setup = new MeleeGameSetup(mapData, PLAYER_NAME, ScrRaceIds.TERRAN, 0, new int[]{ScrRaceIds.ZERG}, FASTEST_SPEED);
            LiveGame game = new LiveGame(setup, GAME_SEED);
            ChkFile map = ChkFile.parseTolerant(mapData);
            ReplayRuntime live = ReplayRuntime.createLiveGame(game.getReplay(),
                                                              map,
                                                              gameData,
                                                              game.getLocalPlayer(),
                                                              RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                              INSTRUCTION_LIMIT);

            live.start(0);

            Assertions.assertNull(live.getFailure());

            Game state = live.getGame();
            int local = game.getLocalPlayer();
            List<int[]> heard = new ArrayList<>();
            ClientCamera camera = new ClientCamera(map.getWidth() * TILE_SIZE, map.getHeight() * TILE_SIZE);

            ScrSoundFiles files = new ScrSoundFiles(ScrResourceProvider.borrow(storage));

            try (ClientSoundPlayback playback = createPlayback(files)) {
                TickEffects effects = live.getSimulation().getEffects();

                listenToSounds(live, playback, camera);

                // No audio in tests: the observer still sees every played event.
                playback.setEnabled(false);
                playback.setObserver((soundId, sourceUnitType, positionX, positionY, volume, available) -> {
                    heard.add(new int[]{soundId, volume, available ? AVAILABLE : 0});
                });

                Runnable step = () -> {
                    game.exchangeTurn(state.getCurrentFrame());

                    Assertions.assertTrue(live.step(FRAME_DURATION));

                    effects.play();
                };

                for (int index = 0; index < STARTUP_FRAMES; index++) {
                    step.run();
                }

                Unit center = findCommandCenter(state, local);

                Assertions.assertNotNull(center, "the local Command Center");

                Sprite horizontalSprite = center.getSpriteOrNull();

                Assertions.assertNotNull(horizontalSprite);

                int x = horizontalSprite.getX() + UNIT_DISTANCE;
                Sprite verticalSprite = center.getSpriteOrNull();

                Assertions.assertNotNull(verticalSprite);

                int y = verticalSprite.getY() + UNIT_DISTANCE;

                camera.centerOn(x, y);

                // Creates the units inside a frame phase of the execution scope, as a trigger action does.
                GameExecutionScope creationScope = state.getExecutionScope();
                int creationFrame = state.getCurrentFrame();

                Assertions.assertNotNull(creationScope);

                creationScope.beginFramePhase(creationFrame);

                Unit marine;
                Unit passenger;
                Unit second;
                Unit dropship;

                try {
                    marine    = state.getTriggers().createUnit(ScrUnitIds.TERRAN_MARINE, x, y, local, INSTRUCTION_LIMIT);
                    passenger = state.getTriggers().createUnit(ScrUnitIds.TERRAN_MARINE, x + PASSENGER_OFFSET, y, local, INSTRUCTION_LIMIT);
                    second    = state.getTriggers().createUnit(ScrUnitIds.TERRAN_MARINE, x + SECOND_PASSENGER_OFFSET, y, local,
                                                               INSTRUCTION_LIMIT);
                    dropship  = state.getTriggers().createUnit(ScrUnitIds.TERRAN_DROPSHIP,
                                                               x + DROPSHIP_HORIZONTAL_OFFSET, y + DROPSHIP_VERTICAL_OFFSET, local,
                                                               INSTRUCTION_LIMIT);
                } finally {
                    GameExecutionScope endingScope = state.getExecutionScope();

                    Assertions.assertNotNull(endingScope);

                    endingScope.endFramePhase();
                }

                Assertions.assertNotNull(marine);
                Assertions.assertNotNull(passenger);
                Assertions.assertNotNull(second);
                Assertions.assertNotNull(dropship);

                PlayerTechnology technology = state.getPlayerTable().getPlayerTechnology();
                int technologyId = ScrTechIds.STIM_PACKS;

                Assertions.assertNotNull(technology);

                technology.setResearched(local, technologyId, true);

                // Stim Pack: the sound is raised while the command executes, before the frame increment.
                heard.clear();

                byte[] marineHandle = encodeUnitHandle(state, marine);

                game.submit(ReplayCommandIds.SELECT, new byte[]{1, marineHandle[0], marineHandle[1]});
                game.submit(ReplayCommandIds.STIM, new byte[0]);
                stepUntil(step, () -> findSoundEvent(heard, FIRST_STIM_SOUND, LAST_STIM_SOUND) != null, SOUND_FRAMES);

                int[] stim = findSoundEvent(heard, FIRST_STIM_SOUND, LAST_STIM_SOUND);

                Assertions.assertNotNull(stim, "Stim Pack sound played: " + formatSoundEvents(heard));
                Assertions.assertEquals(AVAILABLE, stim[AVAILABLE_FIELD], "Stim Pack sound file resolves");
                Assertions.assertTrue(stim[VOLUME_FIELD] > AUDIBLE_VOLUME, "Stim Pack sound is audible on screen");

                // Load two marines, then unload one by command and the other by the Unload All order.
                for (Unit boarding : new Unit[]{passenger, second}) {
                    byte[] boardingHandle = encodeUnitHandle(state, boarding);

                    game.submit(ReplayCommandIds.SELECT, new byte[]{1, boardingHandle[0], boardingHandle[1]});

                    Sprite targetHorizontalSprite = dropship.getSpriteOrNull();

                    Assertions.assertNotNull(targetHorizontalSprite);

                    int targetX = targetHorizontalSprite.getX();
                    Sprite targetVerticalSprite = dropship.getSpriteOrNull();

                    Assertions.assertNotNull(targetVerticalSprite);

                    int targetY = targetVerticalSprite.getY();
                    byte[] targetHandle = encodeUnitHandle(state, dropship);
                    int targetType = dropship.getUnitId();
                    byte[] targetPayload = {(byte) targetX, (byte) (targetX >>> Byte.SIZE),
                                            (byte) targetY, (byte) (targetY >>> Byte.SIZE),
                                            targetHandle[0], targetHandle[1],
                                            (byte) targetType, (byte) (targetType >>> Byte.SIZE), 0};

                    game.submit(ReplayCommandIds.RIGHT_CLICK, targetPayload);
                    stepUntil(step, () -> (boarding.getStatus() & LOADED_STATUS) != 0, BOARDING_FRAMES);

                    Assertions.assertNotEquals(0, boarding.getStatus() & LOADED_STATUS, "marine boarded the dropship");
                }

                heard.clear();

                byte[] dropshipHandle = encodeUnitHandle(state, dropship);

                game.submit(ReplayCommandIds.SELECT, new byte[]{1, dropshipHandle[0], dropshipHandle[1]});
                game.submit(ReplayCommandIds.UNLOAD, encodeUnitHandle(state, passenger));
                stepUntil(step, () -> findSoundEvent(heard, TERRAN_TRANSPORT_UNLOAD_SOUND, TERRAN_TRANSPORT_UNLOAD_SOUND) != null, SOUND_FRAMES);

                Assertions.assertNotNull(findSoundEvent(heard, TERRAN_TRANSPORT_UNLOAD_SOUND, TERRAN_TRANSPORT_UNLOAD_SOUND),
                                         "Unload command sound played: " + formatSoundEvents(heard));

                heard.clear();
                stepUntil(step, () -> false, SETTLE_FRAMES);
                game.submit(ReplayCommandIds.UNLOAD_ALL, new byte[]{0});
                stepUntil(step, () -> findSoundEvent(heard, TERRAN_TRANSPORT_UNLOAD_SOUND, TERRAN_TRANSPORT_UNLOAD_SOUND) != null, UNLOAD_ALL_FRAMES);

                int[] unloadAll = findSoundEvent(heard, TERRAN_TRANSPORT_UNLOAD_SOUND, TERRAN_TRANSPORT_UNLOAD_SOUND);

                Assertions.assertNotNull(unloadAll, "Unload All sound played: " + formatSoundEvents(heard));
                Assertions.assertEquals(AVAILABLE, unloadAll[AVAILABLE_FIELD], "unload sound file resolves");
            }
        }
    }
}
