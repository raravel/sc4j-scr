package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputRecord;
import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputSource;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.frame.UnitPhase;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TransmissionPortraitTimer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Owns one startup attempt of a replay or live game and its game, also when the startup stopped part way. The replay player of a runtime
 * that seeks back ({@link #setSeekBack}) restores the nearest snapshot of its timeline for a seek back of replay playback ({@link #requestSeek});
 * the player of any other runtime plays forward only, and its simulation records every tick. The player of a game that cannot snapshot
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}, a simulation plugin without a snapshot form) plays forward only too
 * ({@link #canSeekBack()}): its owner seeks back by starting a new runtime and seeking forward to the frame.
 * Its owner closes it ({@link #close()}) when done with its game.
 * <p>
 * A failed phase is final and callers create a new runtime to reset it, with one exception: after a game loop that failed in the
 * simulation's tick runner, a seek back restores a snapshot taken before the failed loop, which ends the failure, and the runtime runs again
 * ({@link #canSeekBackPastFailure()}).
 */
public final class ReplayRuntime implements AutoCloseable {
    private static final int VIEWPORT_WIDTH_INDEX = 2;
    private static final int CONSOLE_WIDTH = 640;
    private static final int STARTUP_PHASE_COUNT = 2;

    /**
     * The seek frame while no seek runs.
     */
    private static final long NO_SEEK_FRAME = -1;

    /**
     * Follows the restores of the simulation of the runtime's replay player: gives the player's pacer the frame duration of the game a restore
     * brought back.
     */
    private final class PlayerListener implements TickListener {
        /**
         * Creates a {@link PlayerListener} instance.
         */
        private PlayerListener() {
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Does nothing.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        }

        /**
         * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
         * <p>
         * Gives the player's pacer the frame duration of the restored game's speed ({@link #updateTickRate}).
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            ReplayRuntime.this.updateTickRate();
        }
    }

    /**
     * Records the host clock that the session reads before each game loop ({@link ReplaySession#prepare}) as a per-tick machine input of the
     * game: the first run of a tick reads the client's host clock, and every run again of the tick reads the value of its first run.
     */
    private static final class RecordedHostTicks implements HostTickSource, MachineInputSource, TickListener {
        private @Nullable HostTickSource source;

        private int elapsedTicks;
        private boolean recorded;

        /**
         * Creates a {@link RecordedHostTicks} instance without a host clock.
         */
        private RecordedHostTicks() {
            this.source = null;

            this.elapsedTicks = 0;
            this.recorded     = false;
        }

        /**
         * @return this recorded host clock for the session, or {@code null} without the client's host clock
         */
        private @Nullable HostTickSource getSessionSource() {
            return this.source == null ? null : this;
        }

        /**
         * Sets the client's host clock, which the first run of each tick reads.
         *
         * @param source the host clock, or {@code null} for none
         */
        private void setSource(@Nullable HostTickSource source) {
            this.source = source;
        }

        /**
         * Reads the elapsed tick difference that the unit phase compares with its host-timing diagnostic range.
         * <p>
         * Returns the value the run of the tick recorded, or reads the client's host clock for a tick without a record.
         *
         * @return the wrapped 32-bit difference of the host uptime clock and an earlier reading of the same clock
         * @throws IllegalStateException if the platform call fails or the runtime has no host clock
         */
        @Override
        public int readElapsedTicks() {
            if (this.recorded) {
                return this.elapsedTicks;
            }

            HostTickSource current = this.source;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The runtime has no host clock.");
            }

            return current.readElapsedTicks();
        }

        /**
         * Writes the current values that the next tick reads.
         * <p>
         * Writes the client's host clock as it reads now, or that the runtime has none.
         *
         * @param writer the writer of the values
         * @throws IllegalStateException if the platform call fails
         */
        @Override
        public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
            HostTickSource current = this.source;

            this.recorded = current != null;

            if (writer.writePresence(current)) {
                this.elapsedTicks = current.readElapsedTicks();

                writer.writeInt(this.elapsedTicks);
            }
        }

        /**
         * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
         * <p>
         * Reads the host clock of the tick's first run.
         *
         * @param reader the reader of the values
         * @throws IOException if the values end early or do not fit this source
         */
        @Override
        public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
            this.recorded = reader.readBoolean();

            if (this.recorded) {
                this.elapsedTicks = reader.readInt();
            }
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Does nothing.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        }

        /**
         * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
         * <p>
         * Forgets the recorded value: a run again of a tick without a record reads the client's host clock.
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            this.recorded = false;
        }
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live game whose command stream grows while it runs.
     * <p>
     * The game runs with the replay flag clear and the human or an observer as local player ({@link ReplayInitialization#createLiveGame}); startup,
     * command execution and frames run as in replay playback.
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario, with its sections in order
     * @param gameData         the installed game data
     * @param localPlayer      the human's player slot
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException if a required installed resource cannot be loaded
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay, mapFile, gameData, localPlayer, false, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live game, single-player or network
     * ({@link ReplayInitialization#createLiveGame(ReplayHeader, int, boolean)}).
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario, with its sections in order
     * @param gameData         the installed game data
     * @param localPlayer      the human's player slot
     * @param networkGame      whether the game is a network game
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        boolean networkGame,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay, mapFile, gameData, localPlayer, networkGame, null, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game: as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, boolean, int, int, int)} with the slot races the team
     * bases use before team placement.
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario, with its sections in order
     * @param gameData         the installed game data
     * @param localPlayer      the human's player slot
     * @param networkGame      whether the game is a network game
     * @param teamSlotRaces    the eight slot races in lobby order, or {@code null} outside team games
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay,
                              mapFile,
                              gameData,
                              localPlayer,
                              localPlayer,
                              networkGame,
                              teamSlotRaces,
                              viewportWidth, viewportHeight,
                              instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game whose local human is not its force's leader: as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, boolean, int[], int, int, int)} with the human's own slot
     * as the local selection slot ({@link ReplayInitialization#setLocalSelectionSlot}).
     *
     * @param replay             the in-memory recording of the live game
     * @param mapFile            the scenario, with its sections in order
     * @param gameData           the installed game data
     * @param localPlayer        the player the human commands, its force's leader in a team game
     * @param localSelectionSlot the human's own slot
     * @param networkGame        whether the game is a network game
     * @param teamSlotRaces      the eight slot races in lobby order, or {@code null} outside team games
     * @param viewportWidth      the viewport width in pixels
     * @param viewportHeight     the viewport height in pixels
     * @param instructionLimit   the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int localSelectionSlot,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay,
                              mapFile,
                              gameData,
                              localPlayer,
                              localSelectionSlot,
                              networkGame,
                              teamSlotRaces,
                              new MusicRotation(),
                              viewportWidth, viewportHeight,
                              instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game whose local human is not its force's leader, as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, int, boolean, int[], int, int, int)} does, with the client
     * process's music rotation, which a non-campaign start advances.
     *
     * @param replay             the in-memory recording of the live game
     * @param mapFile            the scenario, with its sections in order
     * @param gameData           the installed game data
     * @param localPlayer        the player the human commands, its force's leader in a team game
     * @param localSelectionSlot the human's own slot
     * @param networkGame        whether the game is a network game
     * @param teamSlotRaces      the eight slot races in lobby order, or {@code null} outside team games
     * @param musicRotation      the music rotation of the client process
     * @param viewportWidth      the viewport width in pixels
     * @param viewportHeight     the viewport height in pixels
     * @param instructionLimit   the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int localSelectionSlot,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        @NotNull MusicRotation musicRotation,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        if (!PlayerSlots.isPlayerId(localPlayer)) {
            throw Exceptions.newIllegalArgumentException("A live local player is one of the eight game players or an observer, not {0}.",
                                                         localPlayer);
        }

        return new ReplayRuntime(replay,
                                 mapFile,
                                 gameData,
                                 createInitialization(replay, localPlayer, localSelectionSlot, networkGame, teamSlotRaces, musicRotation,
                                                      viewportWidth, viewportHeight, instructionLimit),
                                 null,
                                 viewportWidth, viewportHeight,
                                 instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance over the game of a replay, created from the replay's setup
     * ({@link ReplayLoaderUtils#createReplaySetup}) with its player relations and settings ({@link ReplayLoaderUtils#finishReplayWorld}),
     * for a game the engine created from that setup. The engine's replay player runs the started session ({@link #createStart}); the runtime
     * runs no player of its own.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param initialization   the start inputs the setup was created with
     * @param game             the game created from the replay's setup, before its startup
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public static @NotNull ReplayRuntime createPlayback(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        @NotNull ReplayInitialization initialization,
                                                        @NotNull Game game,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        checkInputs(replay, viewportWidth, viewportHeight, instructionLimit);

        return new ReplayRuntime(replay, mapFile, gameData, initialization, game, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Checks the inputs of a runtime.
     *
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private static void checkInputs(@NotNull ReplayFile replay, int viewportWidth, int viewportHeight, int instructionLimit) {
        if (viewportWidth <= 0 || viewportHeight <= 0 || instructionLimit <= 0) {
            throw Exceptions.newIllegalArgumentException("Replay execution requires positive viewport dimensions and instruction budget.");
        }

        if (replay.getUnknownTypeCount() != 0) {
            throw Exceptions.newUnsupportedOperationException("Replay execution cannot consume a stream with skipped unknown command blocks.");
        }
    }

    /**
     * Creates the start inputs of a runtime once its inputs pass their checks ({@link #checkInputs}): a replay's for no live local player, else a
     * live game's with the local selection slot.
     *
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private static @NotNull ReplayInitialization createInitialization(@NotNull ReplayFile replay,
                                                                      int liveLocalPlayer,
                                                                      int localSelectionSlot,
                                                                      boolean networkGame,
                                                                      int @Nullable [] teamSlotRaces,
                                                                      @NotNull MusicRotation musicRotation,
                                                                      int viewportWidth, int viewportHeight,
                                                                      int instructionLimit) {
        checkInputs(replay, viewportWidth, viewportHeight, instructionLimit);

        ReplayInitialization initialization = liveLocalPlayer < 0
                                              ? ReplayInitialization.createFreshReplay(replay.getHeader(), replay.getSpeedOverrideIndex(),
                                                                                       musicRotation)
                                              : ReplayInitialization.createLiveGame(replay.getHeader(), liveLocalPlayer, networkGame,
                                                                                    replay.getSpeedOverrideIndex(), musicRotation);

        initialization.setTeamSlotRaces(teamSlotRaces);

        if (liveLocalPlayer >= 0) {
            initialization.setLocalSelectionSlot(localSelectionSlot);
        }

        return initialization;
    }


    private final @NotNull ReplayFile replay;
    private final @NotNull ReplayInitialization initialization;
    private final @NotNull ReplayStartup startup;
    /**
     * The simulation of the runtime's game: the startup phases run as its setup ticks ({@link #start}), and a replay player runs the game loops
     * as its ticks.
     */
    private final @NotNull Simulation simulation;
    /**
     * The host clock that the session reads, recorded per tick ({@link #setHostTickSource}).
     */
    private final @NotNull RecordedHostTicks hostTicks;

    private final int @NotNull [] viewport;
    private final int instructionLimit;

    private int screenWidth;
    private int screenHeight;
    private @Nullable GameSourceFile sourceFile;
    /**
     * Whether the replay player seeks back through the snapshots of its timeline ({@link #setSeekBack}); otherwise it plays forward only.
     */
    private boolean seekBack;

    private @Nullable ReplayCommandObserver commandObserver;
    private ReplayCommandExecutor.@Nullable PlaybackControl playbackControl;
    /**
     * The presentation effects of the game's ticks ({@link #setPresentationSink}), or {@code null} while the client presents the ticks itself.
     */
    private @Nullable PresentationEffects presentationEffects;

    /**
     * Whether the engine's replay player runs the started session ({@link #createStart}) instead of a player of the runtime.
     */
    private final boolean playback;
    /**
     * The driver of a live game whose network session runs the game loops ({@link #setSimulationDriver}), or {@code null} for a player of the
     * runtime.
     */
    private @Nullable SimulationDriver sessionDriver;

    private @NotNull String phase;
    private boolean started;
    private @Nullable Exception failure;
    /**
     * Whether the retained failure is a failed restore of a seek back ({@link #requestSeek}), which no later seek back ends.
     */
    private boolean restoreFailed;

    private @Nullable ReplaySession session;
    private @Nullable ReplayPlayer player;
    private @Nullable ReplayFrameRunner frameRunner;
    private @Nullable ReplayDisplay display;
    private @Nullable ReplayCommandExecutor commandExecutor;

    /**
     * The last completed frame at the replay player's start tick, from which each tick completes at most one frame ({@link #requestSeek}).
     */
    private int playerStartFrame;
    /**
     * The frame the running seek brings the last completed frame to ({@link #requestSeek}), or {@link #NO_SEEK_FRAME} while none runs.
     */
    private long seekFrame;

    /**
     * Creates a {@link ReplayRuntime} instance for replay playback and creates the game's world with its map objects. Commands run only after
     * {@link #start}.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public ReplayRuntime(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         int viewportWidth, int viewportHeight,
                         int instructionLimit) throws IOException {
        this(replay, mapFile, gameData, new MusicRotation(), viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for replay playback with the client process's music rotation, which a non-campaign start
     * advances, and creates the game's world with its map objects. Commands run only after {@link #start}.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param musicRotation    the music rotation of the client process
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public ReplayRuntime(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         @NotNull MusicRotation musicRotation,
                         int viewportWidth, int viewportHeight,
                         int instructionLimit) throws IOException {
        this(replay, mapFile, gameData,
             createInitialization(replay, -1, -1, false, null, musicRotation, viewportWidth, viewportHeight, instructionLimit),
             null,
             viewportWidth, viewportHeight,
             instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance from start inputs: over a game created from the start's setup, or over a game it creates.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the replay's map, with its sections in order
     * @param gameData         the installed game data
     * @param initialization   the start inputs, checked
     * @param game             the game created from the start's setup, or {@code null} to create it
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script and movement instruction budget per invocation
     * @throws IOException if a required installed resource cannot be loaded
     */
    private ReplayRuntime(@NotNull ReplayFile replay,
                          @NotNull ChkFile mapFile,
                          @NotNull GameData gameData,
                          @NotNull ReplayInitialization initialization,
                          @Nullable Game game,
                          int viewportWidth, int viewportHeight,
                          int instructionLimit) throws IOException {
        this.replay         = replay;
        this.initialization = initialization;
        this.startup        = game == null
                              ? new ReplayStartup(replay, mapFile, gameData, initialization, viewportWidth, viewportHeight, instructionLimit)
                              : new ReplayStartup(replay, mapFile, gameData, initialization, game, instructionLimit);
        this.simulation     = new Simulation(this.startup.getGame().getEngineGame());
        this.hostTicks      = new RecordedHostTicks();

        this.viewport         = new int[]{0, 0, viewportWidth, viewportHeight};
        this.instructionLimit = instructionLimit;

        this.screenWidth  = StartScreenUtils.DEFAULT_SCREEN_WIDTH;
        this.screenHeight = StartScreenUtils.DEFAULT_SCREEN_HEIGHT;
        this.sourceFile   = null;
        this.seekBack     = false;

        this.commandObserver     = null;
        this.playbackControl     = null;
        this.presentationEffects = null;

        this.playback      = game != null;
        this.sessionDriver = null;

        this.phase         = "constructed";
        this.started       = false;
        this.failure       = null;
        this.restoreFailed = false;

        this.session         = null;
        this.player          = null;
        this.frameRunner     = null;
        this.display         = null;
        this.commandExecutor = null;

        this.playerStartFrame = 0;
        this.seekFrame        = NO_SEEK_FRAME;

        MessageLines messageLines = this.startup.getGame().getInterfaceLink().getMessageLines();
        MachineInputRecord machineInputs = this.startup.getGame().getEngineGame().getMachineInputs();

        machineInputs.addSource(this.hostTicks);
        machineInputs.addSource(messageLines);
        this.simulation.addTickListener(this.hostTicks);
    }

    /**
     * @return the runtime's game, with the changes made before a failure
     */
    public @NotNull Game getGame() {
        return this.startup.getGame();
    }

    /**
     * @return the start inputs the game was created from, including the start-up draws' music player
     */
    public @NotNull ReplayInitialization getInitialization() {
        return this.initialization;
    }

    /**
     * @return the script and movement instruction budget per invocation
     */
    public int getInstructionLimit() {
        return this.instructionLimit;
    }

    /**
     * @return the live speed configuration and duration table, including changes from EUD writes and replay speed commands
     */
    public @NotNull GameSpeed getFrameTiming() {
        return this.initialization.getFrameTiming();
    }

    /**
     * @return the frame duration of the game's speed configuration in milliseconds
     */
    public int getFrameDuration() {
        return this.initialization.getFrameTiming().getFrameDuration();
    }

    /**
     * @return the current or first failed startup phase
     */
    public @NotNull String getPhase() {
        return this.phase;
    }

    /**
     * @return the retained failure, or {@code null} before a failure and after a seek back that ended it ({@link #canSeekBackPastFailure()})
     */
    public @Nullable Exception getFailure() {
        return this.failure;
    }

    /**
     * Checks whether the replay player seeks back ({@link #requestSeek}) through the snapshots of its timeline: a player of a runtime that seeks
     * back ({@link #setSeekBack}) over a game that can snapshot ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}).
     *
     * @return {@code true} if the replay player seeks back, {@code false} otherwise and before the start
     */
    public boolean canSeekBack() {
        ReplayPlayer driver = this.player;

        return driver != null && driver.canSeekBack();
    }

    /**
     * Checks whether a seek back ({@link #requestSeek}) ends the retained failure: a game loop that failed in the simulation's tick runner
     * ({@link Simulation#isFailed()}) of a replay player that seeks back ({@link #canSeekBack()}), with no failed restore since. The seek back
     * restores a snapshot taken before the failed loop, which ends the failure.
     *
     * @return {@code true} if a seek back ends the retained failure, {@code false} otherwise
     */
    public boolean canSeekBackPastFailure() {
        ReplayPlayer driver = this.player;

        return this.failure != null && !this.restoreFailed && driver != null && driver.canSeekBack() && driver.getSimulation().isFailed();
    }

    /**
     * Returns the simulation of the runtime's game: the startup phases run as its setup ticks ({@link #start}), and the runtime's replay player
     * ({@link #getPlayer()}), the engine's replay player ({@link #createStart}) or a network session ({@link #setSimulationDriver}) runs the game
     * loops as its ticks. A tick listener added before the start hears the startup phases ({@link TickListener#onSetupTick}).
     *
     * @return the simulation of the runtime's game
     */
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the replay session, or {@code null} until the startup completes
     */
    public @Nullable ReplaySession getSession() {
        return this.session;
    }

    /**
     * Returns the engine replay player that runs the session's game loops as ticks of the game's simulation. Its pacer takes the game's frame
     * duration ({@link GameSpeed#getTickRate()}) at the start, after a restore and when the replay speed is configured ({@link #configureSpeed}),
     * and a driver that updates the player sets the current frame duration on the pacer before each update.
     * <p>
     * A runtime whose session the engine's replay player runs ({@link #createStart}) and a live game whose network session runs the game loops
     * ({@link #setSimulationDriver}) have no player.
     *
     * @return the player, or {@code null} until the startup completes or without a player of the runtime
     */
    public @Nullable ReplayPlayer getPlayer() {
        return this.player;
    }

    /**
     * Checks whether a seek of replay playback runs ({@link #requestSeek}): the updates go on with it until the last completed frame reaches the
     * seek's frame or the replay ends.
     *
     * @return {@code true} if a seek of replay playback runs, {@code false} otherwise
     */
    public boolean isSeeking() {
        return this.player != null && this.player.isSeeking();
    }

    /**
     * @return the native command types of the session's command dispatcher by type byte, which run the game's commands, or {@code null} before the start
     */
    public @Nullable CommandRegistry<ScrCommandType<?>> getCommandTypes() {
        ReplayCommandExecutor executor = this.commandExecutor;

        return executor != null ? executor.getCommandTypes() : null;
    }

    /**
     * Sets the game screen size the start places the start screen of a replay or observer view with ({@link #start}); without it the
     * start uses the default screen size ({@link StartScreenUtils#DEFAULT_SCREEN_WIDTH}, {@link StartScreenUtils#DEFAULT_SCREEN_HEIGHT}).
     *
     * @param screenWidth  the game screen width in map pixels
     * @param screenHeight the game screen height in map pixels
     * @throws IllegalStateException    if startup has already been attempted
     * @throws IllegalArgumentException if a screen dimension is not positive
     */
    public void setScreenSize(int screenWidth, int screenHeight) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The screen size is set before startup.");
        }

        if (screenWidth <= 0 || screenHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("The screen size {0} x {1} is not positive.", screenWidth, screenHeight);
        }

        this.screenWidth  = screenWidth;
        this.screenHeight = screenHeight;
    }

    /**
     * Sets the file the game is loaded from: the replay file of replay playback, the map file of a live game. The start
     * keeps its path in the game context ({@link GameContext#setMapArchive}); without a source file the path stays empty,
     * so the EUD emulation builds no Storm archive list.
     *
     * @param sourceFile the source file
     * @throws IllegalStateException if startup has already been attempted
     */
    public void setSourceFile(@NotNull GameSourceFile sourceFile) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The source file is set before startup.");
        }

        this.sourceFile = sourceFile;
    }

    /**
     * Sets the diagnostic observer notified around every recorded command. It must be set before {@link #start} and
     * must not change game state; {@code null} (the default) disables observation.
     *
     * @param commandObserver the observer, or {@code null}
     */
    public void setCommandObserver(@Nullable ReplayCommandObserver commandObserver) {
        this.commandObserver = commandObserver;
    }

    /**
     * Sets the replay viewer's playback that Pause and Resume commands pause and continue and Replay Seek commands seek
     * ({@link ReplayCommandExecutor#setPlaybackControl}) and the received turns' Replay Speed commands pause and continue
     * ({@link ReplaySession#setPlaybackControl}); it may be set before or after {@link #start}.
     *
     * @param playbackControl the viewer's playback, or {@code null} for none
     */
    public void setPlaybackControl(ReplayCommandExecutor.@Nullable PlaybackControl playbackControl) {
        this.playbackControl = playbackControl;

        if (this.commandExecutor != null) {
            this.commandExecutor.setPlaybackControl(playbackControl);
        }

        if (this.session != null) {
            this.session.setPlaybackControl(playbackControl);
        }
    }

    /**
     * Makes a live game's network session run the game loops: the start creates no replay player of the runtime, and each game loop runs
     * through the driver ({@link #runTick()}). The driver runs the ticks of the runtime's simulation ({@link #getSimulation()}), which stays
     * without inputs after the startup phases; the network session binds its own inputs, which run the replay session's game loop
     * ({@link ReplaySession#prepare}, {@link ReplaySession#submitInputs}).
     *
     * @param driver the driver of the runtime's simulation, whose session may be created after the start; until then it runs no tick
     * @throws IllegalStateException if startup has already been attempted, or the runtime plays a replay
     */
    public void setSimulationDriver(@NotNull SimulationDriver driver) {
        if (this.started || this.playback || !this.initialization.isLive()) {
            throw Exceptions.newIllegalStateException("A live game's driver is set before startup.");
        }

        this.sessionDriver = driver;
    }

    /**
     * Sets the host clock that the session reads before each game loop that runs a frame ({@link ReplaySession#setHostTickSource}); it may be
     * set before or after {@link #start}. The game records it per tick as a machine input: the first run of a tick reads the host clock, and
     * every run again of the tick reads the value of its first run.
     *
     * @param hostTickSource the host clock, or {@code null} to take only the readings that {@link #step} gives
     */
    public void setHostTickSource(@Nullable HostTickSource hostTickSource) {
        this.hostTicks.setSource(hostTickSource);

        if (this.session != null) {
            this.session.setHostTickSource(this.hostTicks.getSessionSource());
        }
    }

    /**
     * Makes the game's ticks present their output through a client side: a presentation effect listener of the simulation submits the output
     * of every tick to the simulation's effect journal ({@link PresentationEffects}), which the client plays through the sink, and the game's
     * interface link holds that output for it ({@link InterfaceLink#setEffectsPresented}). Without a sink the client presents the ticks itself.
     * A sink set before {@link #start} hears the startup phases too.
     *
     * @param sink the client side, which plays the effects
     * @throws IllegalStateException if a sink is already set
     */
    public void setPresentationSink(@NotNull PresentationSink sink) {
        if (this.presentationEffects != null) {
            throw Exceptions.newIllegalStateException("The presentation sink is set once.");
        }

        PresentationEffects effects = new PresentationEffects(this, sink);

        this.presentationEffects = effects;

        this.getGame().getInterfaceLink().setEffectsPresented(true);
        this.simulation.addTickListener(effects);
    }

    /**
     * Sets whether the replay player seeks back ({@link #requestSeek}): such a player's timeline captures a snapshot of the game every
     * {@link ReplayPlayer#DEFAULT_SNAPSHOT_INTERVAL} ticks and keeps at most {@link ReplayPlayer#DEFAULT_SNAPSHOT_BYTE_LIMIT} bytes of them, and a
     * seek back restores the nearest kept one and runs only the replay's own game loops from there, without the ones the playback ran paused
     * ({@link ReplaySession#createSeekingPlayer}); any other player (the default) plays forward only, captures no snapshot and lets the simulation
     * record every tick ({@link ReplaySession#createPlayer}). The player of a game that cannot snapshot plays forward only either way
     * ({@link #canSeekBack()}).
     *
     * @param seekBack whether the replay player seeks back
     * @throws IllegalStateException if startup has already been attempted
     */
    public void setSeekBack(boolean seekBack) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The seek back is set before startup.");
        }

        this.seekBack = seekBack;
    }

    /**
     * Sets the game speed option that trigger Waits use during replay playback ({@link ReplayFrameRunner#setGameSpeedOption(int)}) without
     * changing the speed configuration ({@link #configureSpeed} changes both); headless runs keep the profile speed.
     *
     * @param speed the option {@code 0..6}, or {@code -1} for the profile speed
     * @throws IllegalStateException if the replay has not started
     */
    public void setGameSpeedOption(int speed) {
        if (this.frameRunner == null) {
            throw Exceptions.newIllegalStateException("The game speed option is set after startup.");
        }

        this.frameRunner.setGameSpeedOption(speed);
    }


    /**
     * Configures the replay's speed and the game speed option of its trigger Waits ({@link ReplaySession#configureSpeed}): the interactive viewer
     * starts a replay at its options' speed setting with factor {@code 1} and mode {@code 0}, as the replay start does, and a restarted replay at
     * the setting and factor it had.
     *
     * @param speed  the speed setting {@code 0..6}
     * @param factor the DWORD factor
     * @param mode   the mode byte, not {@code 0} while the playback is paused
     * @throws IllegalStateException    if the replay has not started
     * @throws IllegalArgumentException if the speed setting is outside {@code 0..6}
     */
    public void configureSpeed(int speed, int factor, int mode) {
        if (this.session == null) {
            throw Exceptions.newIllegalStateException("The replay speed is configured after startup.");
        }

        this.session.configureSpeed(speed, factor, mode);
        this.updateTickRate();
    }

    /**
     * Takes the pauses and resumes the recorded commands made ({@link PauseNotices#take()}).
     *
     * @return the notices in execution order, empty before the start
     */
    public @NotNull List<PauseNotice> takePauseNotices() {
        return this.getGame().getInterfaceLink().getPauseNotices().take();
    }

    /**
     * Takes the latency settings the executed Latency commands made ({@link LatencyNotices#take()}); a silent command makes none.
     *
     * @return the notices in execution order, empty before the start
     */
    public @NotNull List<LatencyNotice> takeLatencyNotices() {
        return this.getGame().getInterfaceLink().getLatencyNotices().take();
    }

    /**
     * Makes replay playback present the first human player's triggers ({@link ReplayInitialization#selectNativeReplayLocalPlayer()}). The
     * viewer then ends that player's transmission waits on its wall clock ({@link TransmissionPortraitTimer}); headless runs leave it off and
     * stay independent of host time.
     *
     * @return the selected trigger local player, {@code 8} when the replay has none
     * @throws IllegalStateException if the replay already started or this is a live game
     */
    public int useNativeReplayLocalPlayer() {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The replay local player is chosen before startup.");
        }

        this.initialization.selectNativeReplayLocalPlayer();

        return this.initialization.getTriggerLocalPlayer();
    }

    /**
     * Runs the startup phases of frame {@code 0} with the installed interface resources. A failure keeps the failed phase ({@link #getPhase()})
     * and closes the random scope; the phase is not retried. The game phases run as setup ticks of the runtime's simulation
     * ({@link #getSimulation()}), which its tick listeners hear, the host display ({@link ReplayDisplay}) among them.
     * <p>
     * A replay or observer start whose local view was not supplied places the game start's screen of the first human
     * ({@link ReplayInitialization#findStartScreenPlayer()}) with the set screen size ({@link #setScreenSize}, {@link StartScreenUtils}),
     * with the mouse at the screen's top-left and no mouse button down. A live player's display places its own start screen.
     * <p>
     * A completed startup creates the runtime's replay player ({@link #getPlayer()}), unless the engine's replay player runs the session
     * ({@link #createStart}) or a network session's driver runs the game loops ({@link #setSimulationDriver}); then the session listens to the
     * simulation's ticks before the host display.
     *
     * @param elapsedHostTicks the measured unsigned host tick difference at startup
     * @throws IllegalStateException         if startup has already been attempted
     * @throws UnsupportedOperationException if the execution scope, the unit registry, the foliage or the creep field is not initialized
     */
    public void start(int elapsedHostTicks) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("Replay startup cannot be retried after partial execution.");
        }

        this.started = true;

        Game game = this.getGame();

        if (this.sourceFile != null) {
            game.getGameContext().setMapArchive(this.sourceFile.getPath(), this.sourceFile.getContents());
        }

        try {
            this.phase = "display resources";

            UnitPhase.Context units = new UnitPhase.Context(UnitPhase.INITIAL_PRIMARY_REDISTRIBUTION_TIMER,
                                                            UnitPhase.INITIAL_SECONDARY_REDISTRIBUTION_TIMER);

            units.initializeLurkerHitHistory();

            game.getInterfaceLink().requestDisplayStart(this.viewport[VIEWPORT_WIDTH_INDEX] - CONSOLE_WIDTH,
                                                        this.initialization.getLocalPlayer(),
                                                        this.initialization.getFrameTiming().getSpeedIndex());

            ReplayDisplay replayDisplay = new ReplayDisplay(game,
                                                            (int) this.replay.getHeader().getFrames(),
                                                            this.initialization.getFrameTiming().getDuration(this.replay.getHeader().getSpeed()));

            this.display = replayDisplay;
            this.simulation.addTickListener(replayDisplay);

            GameFrame frame = this.startup.createFrame(units);

            game.requireExecutionScope().finishInitialization();
            game.getUnitRegistrySystem().requireRegistry().finishInitialization();
            game.requireFoliage().finishInitialization();
            game.requireCreepField().finishInitialization();

            frame.prepare(elapsedHostTicks, this.viewport, this.instructionLimit);

            // The startup phases are setup ticks of the game's simulation, before the session binds its inputs.
            for (int phaseIndex = 0; phaseIndex < STARTUP_PHASE_COUNT; phaseIndex++) {
                this.phase = "startup game phase " + phaseIndex;
                this.simulation.setupTick();
            }

            this.phase = "startup completion";

            if (this.initialization.isReplayOrObserver() && !game.getInterfaceLink().getLocalView().isKnown()) {
                StartScreenUtils.placeStartScreen(game, this.initialization.findStartScreenPlayer(), this.screenWidth, this.screenHeight);
                game.getInterfaceLink().getLocalInterface().setMouseButtons(0);
            }

            ScrTriggerContext triggers = this.startup.createTriggers(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS], 0);
            ReplayFrameRunner frameRunner = new ReplayFrameRunner(game,
                                                                  frame,
                                                                  triggers,
                                                                  this.initialization.getFrameTiming(), this.replay.getHeader().getSpeed(),
                                                                  true,
                                                                  this.viewport,
                                                                  this.instructionLimit,
                                                                  0, 0,
                                                                  0);

            frameRunner.setReplayFlag(!this.initialization.isLive());
            this.frameRunner = frameRunner;

            ReplayCommandExecutor commandExecutor = new ReplayCommandExecutor(this.instructionLimit, (int) this.replay.getHeader().getFrames());

            commandExecutor.setPlaybackControl(this.playbackControl);
            this.commandExecutor = commandExecutor;

            ReplayCommandObserver observer = this.commandObserver;
            ReplayCommandHandler handler = commandExecutor;

            if (observer != null) {
                handler = new ReplayCommandHandler() {
                    @Override
                    public void execute(@NotNull Game commandState, @NotNull ReplayCommand command) {
                        observer.onBeforeCommand(commandState, command);
                        commandExecutor.execute(commandState, command);
                        observer.onAfterCommand(commandState, command);
                    }

                    @Override
                    public void executeReceived(@NotNull Game commandState, int senderSlot, @NotNull ReplayCommand command) {
                        observer.onBeforeCommand(commandState, command);
                        commandExecutor.executeReceived(commandState, senderSlot, command);
                        observer.onAfterCommand(commandState, command);
                    }
                };
            }

            ReplaySession replaySession = new ReplaySession(game, this.replay, handler, frameRunner);

            replaySession.setPlaybackControl(this.playbackControl);
            replaySession.setHostTickSource(this.hostTicks.getSessionSource());
            game.markWorldInitialized();

            if (this.sessionDriver != null) {
                replaySession.createStart(this.simulation);
                this.moveDisplayBehindSession(replayDisplay);
            } else if (!this.playback) {
                this.player           = this.createPlayer(replaySession, replayDisplay);
                this.playerStartFrame = replaySession.getLastCompletedFrame();
            }

            this.session = replaySession;
            this.phase   = "running";

            this.updateTickRate();
        } catch (IOException | RuntimeException exception) {
            this.failure = exception;
        } finally {
            game.getRandom().setEnabled(0);
        }
    }

    /**
     * Creates the start of the engine's replay player over the started session ({@link ReplaySession#createStart}): the simulation of the game
     * after the startup phases, which ran as its setup ticks, with the session as its inputs and its end. The host display listens to the
     * simulation after the session ({@link ReplayDisplay}).
     *
     * @return the created start
     * @throws IllegalStateException if the runtime runs a player of its own, or startup is incomplete or failed
     */
    public @NotNull ReplayStart createStart() {
        if (!this.playback) {
            throw Exceptions.newIllegalStateException("The replay runtime runs a player of its own.");
        }

        ReplaySession current = this.session;
        ReplayDisplay currentDisplay = this.display;

        if (current == null || currentDisplay == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        ReplayStart start = current.createStart(this.simulation);

        this.moveDisplayBehindSession(currentDisplay);

        return start;
    }

    /**
     * Creates the replay player of the runtime over its started session and its simulation, after the startup phases and without inputs yet,
     * whose pause runs held paused ticks: a player that seeks back through the snapshots of its timeline ({@link #setSeekBack},
     * {@link ReplaySession#createSeekingPlayer}), forward only for a game that cannot snapshot, or one that plays forward only
     * ({@link ReplaySession#createPlayer}). The host display listens to the simulation after the session ({@link ReplayDisplay}), and the runtime
     * follows the restores ({@link PlayerListener}).
     *
     * @param replaySession the started session
     * @param replayDisplay the host display, which heard the startup phases
     * @return the created player
     */
    private @NotNull ReplayPlayer createPlayer(@NotNull ReplaySession replaySession, @NotNull ReplayDisplay replayDisplay) {
        ReplayPlayer created = this.seekBack ? replaySession.createSeekingPlayer(this.simulation) : replaySession.createPlayer(this.simulation);

        this.moveDisplayBehindSession(replayDisplay);
        this.simulation.addTickListener(new PlayerListener());

        return created;
    }

    /**
     * Moves the host display, then the presentation effects ({@link #setPresentationSink}), behind the replay session among the tick listeners of
     * the simulation, once the start of the session's player added the session ({@link ReplaySession#createStart}): the display heard the
     * startup phases and follows each game loop after the session.
     *
     * @param replayDisplay the host display
     */
    private void moveDisplayBehindSession(@NotNull ReplayDisplay replayDisplay) {
        PresentationEffects effects = this.presentationEffects;

        this.simulation.removeTickListener(replayDisplay);
        this.simulation.addTickListener(replayDisplay);

        if (effects != null) {
            this.simulation.removeTickListener(effects);
            this.simulation.addTickListener(effects);
        }
    }

    /**
     * Runs the next game loop with a frame through the replay player ({@link ReplayPlayer#runTick()}), or through the driver of a live game's
     * network session ({@link #setSimulationDriver}), whose loop reads the host clock ({@link #setHostTickSource}) and is followed by its host
     * display update ({@link ReplayDisplay}). A failed call retains its partial state and its failure ({@link #getFailure()}), which prevents
     * subsequent attempts.
     *
     * @return {@code true} if a replay frame completed, {@code false} otherwise (the replay had finished, the game ended or a network session's driver ran no tick)
     * @throws IllegalStateException if startup is incomplete or a failure is retained
     */
    public boolean runTick() {
        ReplaySession current = this.session;
        SimulationDriver driver = this.player != null ? this.player : this.sessionDriver;

        if (current == null || driver == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        try {
            this.phase = "replay game frame";

            current.clearExecutedCommands();

            boolean ran = driver.runTick();

            if (!ran || this.getGame().getEnd() != null) {
                return false;
            }

            this.phase = "running";

            return true;
        } catch (RuntimeException exception) {
            this.failure = exception;

            throw exception;
        }
    }

    /**
     * Runs the next game loop with a frame with a given host reading ({@link ReplaySession#setElapsedHostTicks}, {@link #runTick()}).
     *
     * @param elapsedHostTicks the measured unsigned host tick difference for the game phase
     * @return {@code true} if a replay frame completed, {@code false} otherwise (the replay had finished or the game ended)
     * @throws IllegalStateException if startup is incomplete or a failure is retained
     */
    public boolean step(int elapsedHostTicks) {
        ReplaySession current = this.session;

        if (current == null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        current.setElapsedHostTicks(elapsedHostTicks);

        return this.runTick();
    }

    /**
     * Starts a seek of replay playback to a frame, which the updates run ({@link #update}): the replay player runs the game loops for at most its
     * seek budget per update ({@link ReplayPlayer#requestSeek}), each followed by its host display update ({@link ReplayDisplay}). A
     * game loop completes at most one frame, and none while the trigger phase gate (Pause Game) holds the frame, so the player is asked for as
     * many ticks as frames remain, and again for the frames still missing once those ticks ran. The seek ends when the last completed frame
     * reaches the frame or the replay ends.
     * <p>
     * A frame before the last completed frame of a player that seeks back ({@link #canSeekBack()}) first restores the game from the nearest
     * snapshot of the player's timeline at or before the tick that cannot have completed the frame yet: the tick as many ticks after the
     * player's start as the frame lies after the start's frame. The seek then runs from the restored game, without the game loops the playback
     * ran paused ({@link ReplayPlayer.SeekBackMode#DROP_HELD_TICKS}); the player's pacer takes the restored game's frame duration. The restore
     * drops the course after the restored tick in the simulation ({@link Simulation#dropCourse}), held ticks or not: the per-tick machine inputs
     * and the viewer's local actions after it are dropped, so the seek's ticks and the later ones run as first runs with the viewer's current
     * values and the viewer's earlier actions do not apply again. A player that plays forward only, also the player of a game that cannot
     * snapshot, starts no seek for a frame at or before the last completed frame.
     * <p>
     * After a game loop that failed in the simulation's tick runner ({@link #canSeekBackPastFailure()}) only such a seek back runs: the restored
     * snapshot lies before the failed loop, so the restore ends the tick runner's failure, the runtime drops the retained failure and the seek runs
     * from the restored game.
     *
     * @param frame the frame to reach, clamped to the replay's frame count
     * @throws IOException           if a snapshot does not fit the game; the failure is retained and the runtime runs no further game loop
     * @throws IllegalStateException if startup is incomplete, the runtime runs a live game, or a failure is retained that the seek does not end
     */
    public void requestSeek(long frame) throws IOException {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;

        if (current == null || driver == null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        if (this.initialization.isLive()) {
            throw Exceptions.newIllegalStateException("Only replay playback seeks.");
        }

        boolean back = frame < current.getLastCompletedFrame() && driver.canSeekBack();

        if (this.failure != null && !(back && this.canSeekBackPastFailure())) {
            throw Exceptions.newIllegalStateException("A failed replay seeks only back past a failed game loop.");
        }

        this.cancelSeek();

        if (back) {
            long restoredTick = driver.getStartTick() + Math.max(0, frame - this.playerStartFrame);

            try {
                driver.requestSeek(Math.toIntExact(restoredTick));
            } catch (IOException | RuntimeException exception) {
                this.failure       = exception;
                this.restoreFailed = true;

                throw exception;
            }

            driver.getSimulation().dropCourse();

            // The restored snapshot lies before the failed game loop, so the restore ended the tick runner's failure.
            if (this.failure != null && !driver.getSimulation().isFailed()) {
                this.failure = null;
                this.phase   = "running";
            }
        }

        this.seekFrame = Math.min(frame, this.replay.getHeader().getFrames());
        this.requestSeekTicks(current, driver);
    }

    /**
     * Ends a seek of replay playback where it is ({@link ReplayPlayer#cancelSeek()}); without one nothing changes.
     */
    public void cancelSeek() {
        this.seekFrame = NO_SEEK_FRAME;

        if (this.player != null) {
            this.player.cancelSeek();
        }
    }

    /**
     * Updates the replay player of replay playback while a seek runs ({@link #requestSeek}) or the viewer's playback is paused, through the
     * player's update with a gate ({@link ReplayPlayer#update(long, BooleanSupplier)}): the game loops of the seek for at most the player's seek
     * budget, each with a frame and its host display update, or the held paused ticks that the elapsed time allows at the pace of the player's
     * pacer, whose turn steps run without a frame. The update asks the gate before each loop and stops at the first loop it refuses, when the
     * playback resumes or at the replay's end; a finished replay's paused loops go on, so its viewer's controls still run. Each loop the gate
     * lets run starts with no executed commands, as {@link #runTick()} does. A seek whose ticks ran short of its frame asks the player for the
     * frames still missing ({@link #requestSeek}). A failed call retains its partial state and its failure ({@link #getFailure()}), which
     * prevents subsequent attempts.
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            asked before each loop: {@code true} if the loop may run, {@code false} if the update stops
     * @return the game loops that ran
     * @throws IllegalStateException if startup is incomplete, a failure is retained, the runtime runs a live game, or the player neither seeks nor is paused
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;

        if (current == null || driver == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        if (this.initialization.isLive()) {
            throw Exceptions.newIllegalStateException("Only replay playback seeks and runs game loops without a frame.");
        }

        if (!driver.isSeeking() && !driver.isPaused()) {
            throw Exceptions.newIllegalStateException("The replay player is updated while it seeks or its playback is paused.");
        }

        BooleanSupplier loopGate = () -> {
            if (!tickGate.getAsBoolean()) {
                return false;
            }

            current.clearExecutedCommands();

            return true;
        };

        try {
            this.phase = driver.isSeeking() ? "replay game frame" : "replay paused game loop";

            int ran = driver.update(elapsedMilliseconds, loopGate);

            if (this.seekFrame != NO_SEEK_FRAME && !driver.isSeeking()) {
                this.requestSeekTicks(current, driver);
            }

            this.phase = "running";

            return ran;
        } catch (RuntimeException exception) {
            this.failure = exception;

            throw exception;
        }
    }

    /**
     * Gives the replay player's pacer the game's current frame duration ({@link GameSpeed#getTickRate()}) when it changed, at the start and when
     * the replay speed is configured; a driver that paces the player by another frame duration sets the pacer before each update.
     */
    private void updateTickRate() {
        ReplayPlayer driver = this.player;
        TickRate tickRate = this.getFrameTiming().getTickRate();

        if (driver != null && !driver.getPacer().getTickRate().equals(tickRate)) {
            driver.getPacer().setTickRate(tickRate);
        }
    }

    /**
     * Asks the replay player for as many seek ticks as frames remain up to the seek's frame ({@link #requestSeek}); once the last completed frame
     * reached it or the game ended, the seek ends instead.
     *
     * @param current the replay session
     * @param driver  the replay player
     */
    private void requestSeekTicks(@NotNull ReplaySession current, @NotNull ReplayPlayer driver) {
        long frames = this.seekFrame - current.getLastCompletedFrame();

        if (frames <= 0 || current.isEnded()) {
            this.seekFrame = NO_SEEK_FRAME;

            return;
        }

        try {
            driver.requestSeek(Math.toIntExact(driver.getTick() + frames));
        } catch (IOException exception) {
            // A seek forward restores nothing.
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes the simulation plugins of the runtime's game ({@link Game#closeSimulationPlugins()}); the owner runs no game loop of the runtime
     * afterwards. A second call does nothing. A runtime over a given game ({@link #createPlayback}) whose start an engine replay player runs is
     * not closed: the game lives on in that player, which closes it through the start ({@link ReplayStart#close()}).
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    @Override
    public void close() {
        this.getGame().closeSimulationPlugins();
    }
}
