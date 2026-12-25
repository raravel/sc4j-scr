package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.LoopbackTurns;
import org.fogofwarlabs.sc4j.scr.game.session.OutgoingTurnBuffer;
import org.fogofwarlabs.sc4j.scr.game.session.SyncRing;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Plays a replay against a simulation state: the native game loop of a replay or live game as the inputs ({@link TickInputs}, the
 * {@link PlaybackInputs} of an engine playback, without state hash checkpoints), the end ({@link ReplayEnd}) and a tick listener
 * ({@link TickListener}) of the engine replay player that runs the game's simulation ({@link #createPlayer}). Each game loop is one engine tick: its
 * command point runs the native turn and command rules below, then prepares the tick's frame ({@link ReplayFrameRunner#prepareFrame}), or makes the
 * tick run none ({@link ReplayFrameRunner#skipFrame}); the tick's phases are the game's frame sequence. Commands due at the current frame are
 * delivered in order before the frame advances. The commands run in their own scope with the random generator enabled.
 * <p>
 * Replay playback runs each frame's command blocks through the {@link ReplayCommandBuffer}, which can run other commands
 * than the recorded ones for a frame whose blocks overflow the buffer and that runs after its loading call. A live game
 * runs its recorded commands.
 * <p>
 * Each step is one game loop of the turn gate ({@link GameSpeed#takeFrameBudget()}): the session start stores the
 * turn-wait budget of the game start, and a step whose loop runs a turn step runs the live game's commands of its frame,
 * counts the turn step ({@link Game#incrementTurnCount()}) and then adds the timeout back
 * ({@link GameSpeed#addTurnTimeout()}), before the commands-executed call and the frame. A step without a turn step runs
 * no live command and counts no turn step; replay playback runs its frame's blocks in every step. Outside a multiplayer
 * game every step runs a turn step, a paused frame's step too.
 * <p>
 * The first step runs the startup turn step before its own turn step: the commands of a network game's startup turn
 * ({@link #setStartupTurnCommandCount}), which see the turn count {@code 0}, then the count of the startup turn step.
 * <p>
 * Replay playback runs the turn steps of a single-player game. The session start supplies the single-player turn limits
 * and the local outgoing turn with the Sync command queued ({@link OutgoingTurnBuffer}). Each turn step, the startup
 * turn step included, exchanges the turns of the local player ({@link LoopbackTurns}) after the replay commands and
 * before it counts the turn step: it receives the turn sent {@link LiveGame#LATENCY_TURNS} plus the latency setting turn
 * steps earlier, sends the outgoing turn, which queues the Sync command of the next turn with the newest Sync record
 * ({@link SyncRing}: the session start makes record 1, each turn step one more once it counts), and runs the received turn's
 * leading Keep Alive, Restart Game, Pause, Resume, Sync, Latency, Replay Speed and Replay Seek commands
 * ({@link ReplayCommandUtils#walkReplayTurn}); its other commands do not run. Restart Game, Pause, Resume and Replay Seek
 * run through the command handler as the recorded ones do. EUD maps read the buffer and its turn limits and queue
 * commands into it as in a live game, and the viewer's controls queue Replay Speed and Replay Seek commands
 * ({@link #decreaseSpeed()}, {@link #increaseSpeed()}, {@link #playOrPause()}, {@link #seek(int)}). While the viewer's
 * playback is paused, the player runs its game loops as held paused ticks ({@link ReplayPlayer#runPausedTick()}): the
 * turn steps run without a frame.
 * <p>
 * No game loop with a frame runs past the replay's last frame ({@link #isFinished()}), paused loops go on; a game loop whose commands or turn
 * step end the game ({@link Game#end(GameEnd)}) runs no frame, and no further game loop runs ({@link #getEnd()}).
 * <p>
 * Each run of due commands hands them, at the tick's command point, to the simulation's command sink in one command dispatch, every record as a
 * {@link RecordedCommandType} command whose player is the engine player of the record its issuer resolves to (the neutral player for an issuer
 * without one); the command handler runs each record as it is. A command that fails fails the engine tick, so the game runs no further tick.
 * <p>
 * The session's state between ticks is part of its game's state snapshot ({@link Game#writeSnapshot}, {@link #writeSnapshot}): the ticks a
 * restored game runs again take the commands and turns they took the first time.
 */
public final class ReplaySession implements PlaybackInputs, ReplayEnd, TickListener, SnapshotContributor {
    /**
     * The block frame when no block is loaded.
     */
    private static final int NO_BLOCK = -1;

    /**
     * The offset of the Replay Speed command's paused byte (the speed configuration's mode) in its payload.
     */
    private static final int REPLAY_SPEED_MODE_OFFSET = 0;
    /**
     * The offset of the Replay Speed command's speed setting DWORD in its payload.
     */
    private static final int REPLAY_SPEED_SETTING_OFFSET = REPLAY_SPEED_MODE_OFFSET + 1;
    /**
     * The offset of the Replay Speed command's factor DWORD in its payload.
     */
    private static final int REPLAY_SPEED_FACTOR_OFFSET = REPLAY_SPEED_SETTING_OFFSET + Integer.BYTES;

    /**
     * The factor above which Slow Down at {@link GameSpeed#FASTEST} and Speed Up at speed {@code 0} halve the factor.
     */
    private static final int UNSCALED_FACTOR = 1;
    /**
     * The largest factor Speed Up doubles to at {@link GameSpeed#FASTEST}.
     */
    private static final int MAXIMUM_FACTOR = 16;


    /**
     * Runs the recorded commands of a run in one command dispatch: the first command opens it (random generator enabled,
     * the execution scope's command phase), {@link #close()} closes it after the run, also after a failed command.
     */
    private final class RecordedDispatch {
        private boolean open;

        private RecordedDispatch() {
            this.open = false;
        }

        /**
         * Opens the dispatch before the first command of a run; a later command of the run finds it open.
         */
        private void open() {
            if (!this.open) {
                ReplaySession.this.beginCommandDispatch();

                this.open = true;
            }
        }

        /**
         * Closes the dispatch a command of the run opened.
         */
        private void close() {
            if (this.open) {
                this.open = false;

                ReplaySession.this.endCommandDispatch();
            }
        }
    }

    /**
     * Creates an engine replay player over the starts of a replay's games, each over a new game ({@link #createStart}), whose pause runs the
     * game loops as held paused ticks ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}). With an interval of {@code 1} or more the player seeks
     * back: its timeline captures a snapshot every interval, its ticks run unrecorded through the timeline, and a seek back restores the nearest
     * snapshot and runs only the replay's own game loops from there, without the ones the playback ran paused
     * ({@link ReplayPlayer.SeekBackMode#DROP_HELD_TICKS}); for a game that cannot snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}) a seek back restarts the playback on a new start instead. With
     * {@link ReplayPlayer#FORWARD_ONLY} the player has no timeline, the simulation records every tick and the player seeks forward only.
     *
     * @param starts           creates the start of the playback over a new game
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}, or {@link ReplayPlayer#FORWARD_ONLY}
     * @return the created player
     * @throws IOException              if the replay's start does not fit the created game
     * @throws IllegalArgumentException if the interval is negative
     */
    static @NotNull ReplayPlayer createReplayPlayer(ReplayStart.@NotNull Factory starts, int snapshotInterval) throws IOException {
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.PAUSED_TICKS, snapshotInterval);

        player.setSeekBackMode(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS);

        return player;
    }


    private final @NotNull Game game;
    private final @NotNull ReplayFile replay;
    private final @NotNull ReplayCommandHandler commandHandler;
    private final @NotNull ReplayFrameRunner frameRunner;
    /**
     * The game's speed configuration, whose turn-wait budget schedules the turn steps.
     */
    private final @NotNull GameSpeed timing;

    private final @NotNull List<ReplayCommand> commands;
    private final @NotNull ReplayCommandBuffer commandBuffer;
    /**
     * The commands of the current frame in dispatch order, of which those from {@link #dueIndex} on have not run.
     */
    private final @NotNull List<ReplayCommand> dueCommands;
    /**
     * The commands the loaded frame that has not run will run, read from the replay command buffer once its loading call
     * ended ({@link #getPendingCommand()}); empty until read.
     */
    private final @NotNull List<ReplayCommand> loadedCommands;

    /**
     * The command type of the recorded commands the session hands over and the command dispatch they run in.
     */
    private final @NotNull RecordedCommandType recordedType;
    private final @NotNull RecordedDispatch dispatch;
    /**
     * The command sink of the running tick's command point, or {@code null} outside it.
     */
    private @Nullable CommandSink sink;

    /**
     * The host clock read before each tick that runs a frame ({@link #setHostTickSource}), or {@code null} when the readings are given
     * ({@link #setElapsedHostTicks}).
     */
    private @Nullable HostTickSource hostTickSource;
    /**
     * The measured host ticks of the next game loop's frame, which that frame takes once.
     */
    private int elapsedHostTicks;

    private int commandIndex;
    /**
     * The index of the next due command to run.
     */
    private int dueIndex;
    /**
     * The command index that {@link #commandIndex} takes once the due commands ran.
     */
    private int dueEnd;
    /**
     * The number of due commands the last step ran, the last of them before {@link #dueIndex}.
     */
    private int executedCount;

    /**
     * The loaded command block frame, or minus one when no block is loaded.
     */
    private int blockFrame;
    /**
     * The end index of the loaded command block in {@link #commands}.
     */
    private int blockEnd;
    /**
     * Whether the loaded block has not run yet.
     */
    private boolean blockPending;

    /**
     * The last completed frame; another thread (a client's stall watchdog) reads it while the game thread steps.
     */
    private volatile int lastCompletedFrame;

    private @Nullable Runnable commandsExecutedListener;

    /**
     * Whether the first step has not run the startup turn step yet.
     */
    private boolean startupTurnPending;
    /**
     * Reads the number of commands of a network game's startup turn, or {@code null} when the startup turn runs none.
     */
    private @Nullable IntSupplier startupTurnCommandCount;

    /**
     * The local player's sent turns on their way back during replay playback, or {@code null} in a live game, whose
     * session exchanges the turns.
     */
    private final @Nullable LoopbackTurns loopbackTurns;
    /**
     * The network player ID and the player slot the received turns of replay playback run as: the replay's local player, the
     * first human ({@link ReplayInitialization#findNativeReplayLocalPlayer}), whose slot the replay load also stores as the
     * local network player ID.
     */
    private final int loopbackPlayerId;
    /**
     * The Sync records of replay playback, whose newest record the queued Sync command carries, or {@code null} in a live
     * game, whose session makes its own.
     */
    private final @Nullable SyncRing syncRing;

    /**
     * The latency setting of the last Latency command a received turn ran: the extra turns kept in transit.
     */
    private int latency;
    /**
     * The viewer's playback that the Replay Speed commands of a received turn pause and continue, or {@code null} without a
     * viewer.
     */
    private ReplayCommandExecutor.@Nullable PlaybackControl playbackControl;
    /**
     * The state of a live game's network session that its snapshot keeps beside this session's ({@link #setSessionState}), or {@code null}
     * without one.
     */
    private @Nullable SnapshotContributor sessionState;

    /**
     * Creates a {@link ReplaySession} instance for a game and its frame runner, and sets it as the game's replay session. The session start
     * is the game start: it stores the turn-wait budget and, in replay playback, makes Sync record {@code 1} and queues its Sync command.
     *
     * @param game           the initialized simulation state
     * @param replay         the parsed replay
     * @param commandHandler the command execution handler
     * @param frameRunner    the frame runner of the game
     * @throws IllegalArgumentException if the frame runner belongs to another game
     */
    public ReplaySession(@NotNull Game game,
                         @NotNull ReplayFile replay,
                         @NotNull ReplayCommandHandler commandHandler,
                         @NotNull ReplayFrameRunner frameRunner) {
        if (frameRunner.getGame() != game) {
            throw Exceptions.newIllegalArgumentException("The native replay caller belongs to a different simulation state.");
        }

        this.game           = game;
        this.replay         = replay;
        this.commandHandler = commandHandler;
        this.frameRunner    = frameRunner;
        this.timing         = frameRunner.getFrameTiming();

        this.commands       = replay.getCommands();
        this.commandBuffer  = new ReplayCommandBuffer(this.commands, replay.getCommandBlocks());
        this.dueCommands    = new ArrayList<>();
        this.loadedCommands = new ArrayList<>();

        this.recordedType = new RecordedCommandType(game, commandHandler);
        this.dispatch     = new RecordedDispatch();
        this.sink         = null;

        this.hostTickSource   = null;
        this.elapsedHostTicks = 0;

        this.commandIndex  = 0;
        this.dueIndex      = 0;
        this.dueEnd        = 0;
        this.executedCount = 0;

        this.blockFrame   = NO_BLOCK;
        this.blockEnd     = 0;
        this.blockPending = false;

        this.lastCompletedFrame = game.getCurrentFrame();

        this.commandsExecutedListener = null;

        this.startupTurnPending      = true;
        this.startupTurnCommandCount = null;

        // A live game's session supplies its own outgoing turn and turn limits; replay playback starts single-player ones.
        OutgoingTurnBuffer outgoingTurn = game.isReplayPlayback() ? new OutgoingTurnBuffer(LiveGame.MAXIMUM_TURN_BYTES) : null;
        LoopbackTurns loopbackTurns = outgoingTurn == null ? null : new LoopbackTurns(outgoingTurn);

        this.loopbackTurns    = loopbackTurns;
        this.loopbackPlayerId = ReplayInitialization.findNativeReplayLocalPlayer(replay.getHeader());
        this.syncRing         = outgoingTurn == null ? null : new SyncRing(this.loopbackPlayerId, false);

        this.latency         = 0;
        this.playbackControl = null;
        this.sessionState    = null;

        // The session start is the game start, which stores the turn-wait budget.
        this.timing.resetTurnBudget();

        this.game.setReplaySession(this);

        if (outgoingTurn != null && loopbackTurns != null) {
            outgoingTurn.setTurnSender(loopbackTurns, LiveGame.LATENCY_TURNS);

            this.game.getInterfaceLink().setOutgoingTurn(outgoingTurn);
            this.game.getInterfaceLink().setSessionTurnLimits(LiveGame.LATENCY_TURNS, LiveGame.MAXIMUM_TURN_BYTES);

            // The game start makes Sync record 1 and queues its Sync command.
            this.updateSyncRecord();
            outgoingTurn.startSync(this.syncRing);
        }
    }

    /**
     * @return the simulation state
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the next unconsumed command index in the replay's command list
     */
    public int getNextCommandIndex() {
        return this.commandIndex;
    }

    /**
     * Returns the commands the last step ran, in order: in replay playback the commands the replay command buffer ran
     * ({@link ReplayCommandBuffer#run}), in a live game the recorded commands.
     *
     * @return a read-only view of the commands, valid until the next step
     */
    public @NotNull List<ReplayCommand> getExecutedCommands() {
        if (this.executedCount == 0) {
            return List.of();
        }

        return Collections.unmodifiableList(this.dueCommands.subList(this.dueIndex - this.executedCount, this.dueIndex));
    }

    /**
     * Returns the command the next step runs first, as far as it is known: a due command that has not run, the first command
     * a loaded frame runs from the replay command buffer ({@link ReplayCommandBuffer#readCommands}), or else the next recorded
     * command.
     *
     * @return the command, or {@code null} if no command is left
     */
    public @Nullable ReplayCommand getPendingCommand() {
        if (this.dueIndex < this.dueCommands.size()) {
            return this.dueCommands.get(this.dueIndex);
        }

        int nextCommandIndex = this.commandIndex;

        if (this.blockPending) {
            if (this.loadedCommands.isEmpty()) {
                this.commandBuffer.readCommands(this.blockFrame, this.loadedCommands);
            }

            if (!this.loadedCommands.isEmpty()) {
                return this.loadedCommands.getFirst();
            }

            nextCommandIndex = this.blockEnd;
        }

        return nextCommandIndex < this.commands.size() ? this.commands.get(nextCommandIndex) : null;
    }

    /**
     * @return the last completed frame, initially the startup frame
     */
    public int getLastCompletedFrame() {
        return this.lastCompletedFrame;
    }

    /**
     * @return {@code true} if all replay frames have been processed, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.lastCompletedFrame >= this.replay.getHeader().getFrames();
    }

    /**
     * @return {@code true} if the game ended before its last frame ({@link #getEnd()}), {@code false} otherwise
     */
    public boolean isEnded() {
        return this.getEnd() != null;
    }

    /**
     * Returns why the game ended before its last frame: a command ended it ({@link Game#getEnd()}), or a trigger accessed
     * an EUD address the game does not serve ({@link ScrTriggerContext#hasEudFailure()}). The last completed frame is the
     * frame of the end.
     *
     * @return the end, or {@code null} while the game runs
     */
    public @Nullable GameEnd getEnd() {
        GameEnd end = this.game.getEnd();
        ScrTriggerContext triggers = this.game.getTriggerContext();

        if (end != null) {
            return end;
        }

        return triggers != null && triggers.hasEudFailure() ? GameEnd.EUD_FAILURE : null;
    }

    /**
     * Checks whether the running or last game loop completed its frame: it ran one and did not end the game
     * ({@link ReplayFrameRunner#isFrameCompleted()}).
     *
     * @return {@code true} if the game loop completed its frame, {@code false} otherwise (a held paused loop, a loop waiting for its turn, a loop that ended the game or one after it)
     */
    public boolean isFrameCompleted() {
        return this.frameRunner.isFrameCompleted();
    }

    /**
     * Sets the call made after each frame's commands execute and before the frame advances.
     *
     * @param commandsExecutedListener the call, or {@code null} for none
     */
    public void setCommandsExecutedListener(@Nullable Runnable commandsExecutedListener) {
        this.commandsExecutedListener = commandsExecutedListener;
    }

    /**
     * Sets the source of the number of commands a network game's startup turn recorded: the first step runs that many of
     * its frame's live commands as the startup turn step, before it counts the startup turn step, and the rest as its own
     * turn step. The source is read once, by the first step.
     *
     * @param startupTurnCommandCount the source, or {@code null} for a startup turn without commands
     */
    public void setStartupTurnCommandCount(@Nullable IntSupplier startupTurnCommandCount) {
        this.startupTurnCommandCount = startupTurnCommandCount;
    }

    /**
     * Sets the viewer's playback that the Replay Speed commands of a received turn pause and continue. Without one (a
     * headless run) those commands only change the speed configuration.
     *
     * @param playbackControl the viewer's playback, or {@code null} for none
     */
    public void setPlaybackControl(ReplayCommandExecutor.@Nullable PlaybackControl playbackControl) {
        this.playbackControl = playbackControl;
    }

    /**
     * Sets the state of the live game's network session that the snapshot keeps after this session's own ({@link #writeSnapshot}): the
     * values the session's turn steps change outside the game, which a tick that runs again needs as its first run found them.
     *
     * @param sessionState the session's state, or {@code null} for none
     */
    public void setSessionState(@Nullable SnapshotContributor sessionState) {
        this.sessionState = sessionState;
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
        SnapshotContributor session = this.sessionState;

        return session == null || session.canSnapshot();
    }

    /**
     * Sets the host clock that the session reads before each tick that runs a game loop's frame (not before a held paused tick): the elapsed
     * tick difference the frame's unit phase gets.
     *
     * @param hostTickSource the host clock, or {@code null} to take only the readings given by {@link #setElapsedHostTicks}
     */
    public void setHostTickSource(@Nullable HostTickSource hostTickSource) {
        this.hostTickSource = hostTickSource;
    }

    /**
     * Sets the host reading of the next game loop's frame: its unit phase takes the elapsed ticks once, and a later frame without a new value
     * gets none (a headless run).
     *
     * @param elapsedHostTicks the measured DWORD difference for the unit phase
     */
    public void setElapsedHostTicks(int elapsedHostTicks) {
        this.elapsedHostTicks = elapsedHostTicks;
    }


    /**
     * Creates the engine replay player of this session's game that plays forward only ({@link ReplayPlayer#FORWARD_ONLY}): it runs the game
     * loops as ticks of the simulation, with this session as its inputs and its end, and while the viewer's playback is paused as held paused
     * ticks ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}). The player has no timeline and captures no snapshot: it runs the simulation directly,
     * so the simulation records every tick ({@link Simulation#tick}), and it seeks forward only. The session listens to the simulation's ticks
     * for the last completed frame.
     *
     * @param simulation the simulation of the game that ran the startup phases as setup ticks, without inputs yet
     * @return the created player
     * @throws IllegalArgumentException if the simulation runs another game
     * @throws IllegalStateException    if the simulation has inputs or ran a regular tick
     */
    public @NotNull ReplayPlayer createPlayer(@NotNull Simulation simulation) {
        return this.createPausedTicksPlayer(simulation, ReplayPlayer.FORWARD_ONLY);
    }

    /**
     * Creates the engine replay player of this session's game that seeks back: as {@link #createPlayer} does, with a timeline that captures a
     * snapshot every {@link ReplayPlayer#DEFAULT_SNAPSHOT_INTERVAL} ticks and keeps at most {@link ReplayPlayer#DEFAULT_SNAPSHOT_BYTE_LIMIT}
     * bytes of them, past which it thins the older ones ({@link Timeline#setSnapshotByteLimit}). The ticks run unrecorded through the timeline,
     * and a seek back restores the nearest kept snapshot and runs only the replay's own game loops from there, without the ones the playback ran
     * paused ({@link ReplayPlayer.SeekBackMode#DROP_HELD_TICKS}). The player of a game that cannot snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}) has no timeline: it runs the simulation directly, as {@link #createPlayer}
     * does, and seeks forward only ({@link ReplayPlayer#canSeekBack()}).
     *
     * @param simulation the simulation of the game that ran the startup phases as setup ticks, without inputs yet
     * @return the created player
     * @throws IllegalArgumentException if the simulation runs another game
     * @throws IllegalStateException    if the simulation has inputs or ran a regular tick
     */
    @NotNull ReplayPlayer createSeekingPlayer(@NotNull Simulation simulation) {
        ReplayPlayer player = this.createPausedTicksPlayer(simulation, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

        player.setSeekBackMode(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS);

        return player;
    }

    /**
     * Creates the engine replay player of this session's game over its start ({@link #createStart}), whose pause runs held paused ticks
     * ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}).
     *
     * @param simulation       the simulation of the game that ran the startup phases as setup ticks, without inputs yet
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}, or {@link ReplayPlayer#FORWARD_ONLY}
     * @return the created player
     * @throws IllegalArgumentException if the simulation runs another game
     * @throws IllegalStateException    if the simulation has inputs or ran a regular tick
     */
    private @NotNull ReplayPlayer createPausedTicksPlayer(@NotNull Simulation simulation, int snapshotInterval) {
        ReplayStart start = this.createStart(simulation);

        return new ReplayPlayer(start.getSimulation(), start.getInputs(), start.getEnd(), ReplayPlayer.PauseMode.PAUSED_TICKS, snapshotInterval);
    }

    /**
     * Creates the start of an engine replay player over this session's game: the simulation with this session as its inputs and its end, for a
     * player whose pause runs held paused ticks ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}). The session listens to the simulation's ticks
     * for the last completed frame. Closing the start closes the simulation plugins of the session's game ({@link Game#closeSimulationPlugins()}):
     * the player closes the start it replaces by a restart and its last start when it is closed ({@link ReplayPlayer#close()}).
     *
     * @param simulation the simulation of the game that ran the startup phases as setup ticks, without inputs yet
     * @return the created start
     * @throws IllegalArgumentException if the simulation runs another game
     */
    public @NotNull ReplayStart createStart(@NotNull Simulation simulation) {
        if (simulation.getGame() != this.game.getEngineGame()) {
            throw Exceptions.newIllegalArgumentException("The simulation runs another game than the replay session.");
        }

        simulation.addTickListener(this);

        return new ReplayStart(simulation, this, this, this.game::closeSimulationPlugins);
    }

    /**
     * @return the number of checkpoints that did not match so far, {@code 0} for a format without checkpoints
     * @implSpec {@code 0}.
     */
    @Override
    public int getMismatchCount() {
        return 0;
    }

    /**
     * Tests whether the replay ended before its next tick. An end may let paused ticks run on after the last recorded tick.
     * <p>
     * The next tick does not run once the game ended ({@link #isEnded()}), nor once the replay finished ({@link #isFinished()}) unless it
     * runs paused.
     *
     * @param game       the replayed game, between ticks
     * @param pausedTick whether the next tick runs paused ({@link ReplayPlayer.PauseMode#PAUSED_TICKS})
     * @return {@code true} if the next tick does not run, {@code false} otherwise
     */
    @Override
    public boolean isReached(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, boolean pausedTick) {
        return this.isEnded() || !pausedTick && this.isFinished();
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * A game loop that ran a frame and did not end the game completes its frame ({@link #isFrameCompleted()}, {@link #getLastCompletedFrame()}).
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        if (this.frameRunner.isFrameCompleted()) {
            this.lastCompletedFrame = this.game.getCurrentFrame();
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * The state of a live game's network session, when set, must be ready.
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        SnapshotContributor session = this.sessionState;

        return session == null || session.canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the command cursor, whether the startup turn step is pending, the latency setting and the last completed frame, then the replay
     * command buffer ({@link ReplayCommandBuffer#writeSnapshot}); in replay playback the local player's turns in transit
     * ({@link LoopbackTurns#writeSnapshot}), the outgoing turn ({@link OutgoingTurnBuffer#writeSnapshot}) and its Sync records
     * ({@link SyncRing#writeSnapshot}); then the state of a live game's network session ({@link #setSessionState}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.commandIndex);
        writer.writeInt(this.dueEnd);
        writer.writeInt(this.blockFrame);
        writer.writeInt(this.blockEnd);
        writer.writeBoolean(this.blockPending);
        writer.writeBoolean(this.startupTurnPending);
        writer.writeInt(this.latency);
        writer.writeInt(this.lastCompletedFrame);

        this.commandBuffer.writeSnapshot(writer);

        LoopbackTurns loopback = this.loopbackTurns;

        if (writer.writePresence(loopback)) {
            loopback.writeSnapshot(writer);
            this.game.getInterfaceLink().getOutgoingTurn().writeSnapshot(writer);
        }

        SyncRing ring = this.syncRing;

        if (writer.writePresence(ring)) {
            ring.writeSnapshot(writer);
        }

        SnapshotContributor session = this.sessionState;

        if (writer.writePresence(session)) {
            session.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.commandIndex       = reader.readInt();
        this.dueEnd             = reader.readInt();
        this.blockFrame         = reader.readInt();
        this.blockEnd           = reader.readInt();
        this.blockPending       = reader.readBoolean();
        this.startupTurnPending = reader.readBoolean();
        this.latency            = reader.readInt();
        this.lastCompletedFrame = reader.readInt();

        this.dueCommands.clear();
        this.loadedCommands.clear();

        this.dueIndex      = 0;
        this.executedCount = 0;

        this.commandBuffer.readSnapshot(reader);

        LoopbackTurns loopback = this.loopbackTurns;

        if (reader.readPresence(loopback, "loopback turns")) {
            loopback.readSnapshot(reader);
            this.game.getInterfaceLink().getOutgoingTurn().readSnapshot(reader);
        }

        SyncRing ring = this.syncRing;

        if (reader.readPresence(ring, "Sync records")) {
            ring.readSnapshot(reader);
        }

        SnapshotContributor session = this.sessionState;

        if (reader.readPresence(session, "network session state")) {
            session.readSnapshot(reader);
        }
    }

    /**
     * Forgets the commands the last game loop ran ({@link #getExecutedCommands()}), before a step that may run no game loop.
     */
    void clearExecutedCommands() {
        this.executedCount = 0;
    }

    /**
     * Queues the Replay Speed command of the viewer's Slow Down: at {@link GameSpeed#FASTEST} a factor above one is
     * halved, otherwise a speed setting above {@code 0} is lowered, and at speed {@code 0} the factor doubles (only a
     * factor of {@code 0}, which stays). The command carries the playback's paused state.
     *
     * @throws IllegalStateException if the session runs a live game
     */
    public void decreaseSpeed() {
        int speed = this.timing.getSpeedIndex();
        int factor = this.timing.getFactor();

        if (speed == GameSpeed.FASTEST && Integer.compareUnsigned(factor, UNSCALED_FACTOR) > 0) {
            factor >>>= 1;
        } else if (speed > 0) {
            speed--;
        } else if (Integer.compareUnsigned(factor, UNSCALED_FACTOR) < 0) {
            factor += factor;
        }

        this.queueReplaySpeed(speed, factor, this.timing.getMode());
    }

    /**
     * Queues the Replay Speed command of the viewer's Speed Up: at speed {@code 0} a factor above one is halved,
     * otherwise a speed setting below {@link GameSpeed#FASTEST} is raised, and at {@link GameSpeed#FASTEST} the factor
     * doubles while it is below {@value #MAXIMUM_FACTOR}. The command carries the playback's paused state.
     *
     * @throws IllegalStateException if the session runs a live game
     */
    public void increaseSpeed() {
        int speed = this.timing.getSpeedIndex();
        int factor = this.timing.getFactor();

        if (speed == 0 && Integer.compareUnsigned(factor, UNSCALED_FACTOR) > 0) {
            factor >>>= 1;
        } else if (speed < GameSpeed.FASTEST) {
            speed++;
        } else if (Integer.compareUnsigned(factor, MAXIMUM_FACTOR) < 0) {
            factor += factor;
        }

        this.queueReplaySpeed(speed, factor, this.timing.getMode());
    }

    /**
     * Queues the Replay Speed command of the viewer's Play/Pause: the current speed and factor with the paused state
     * toggled.
     *
     * @throws IllegalStateException if the session runs a live game
     */
    public void playOrPause() {
        this.queueReplaySpeed(this.timing.getSpeedIndex(), this.timing.getFactor(), this.timing.getMode() == 0 ? 1 : 0);
    }

    /**
     * Configures the replay's speed as the replay start and a Replay Speed command do: the speed setting, the factor and the
     * mode rebuild the speed configuration ({@link GameSpeed#configure}), and the speed setting becomes the game speed
     * option that trigger Waits count down with ({@link ReplayFrameRunner#setGameSpeedOption}).
     *
     * @param speed  the speed setting
     * @param factor the DWORD factor
     * @param mode   the mode byte, not {@code 0} while the playback is paused
     * @throws IllegalArgumentException if the speed setting is outside {@code 0..6}
     */
    public void configureSpeed(int speed, int factor, int mode) {
        this.timing.configure(speed, factor, mode);
        this.frameRunner.setGameSpeedOption(speed);
    }

    /**
     * Queues the Replay Seek command of the viewer's seek bar.
     *
     * @param frame the frame to seek to
     * @throws IllegalStateException if the session runs a live game
     */
    public void seek(int frame) {
        byte[] command = new byte[ReplayCommandUtils.getFixedLength(ReplayCommandIds.REPLAY_SEEK)];

        ByteBuffer.wrap(command).order(ByteOrder.LITTLE_ENDIAN).put((byte) ReplayCommandIds.REPLAY_SEEK).putInt(frame);

        this.queueLocalCommand(command);
    }

    /**
     * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
     * <p>
     * Reads the host clock for a tick that is not held ({@link #setHostTickSource}) and clears the interface events of the previous tick.
     *
     * @param game the game in its state before the tick
     * @param tick the tick
     * @throws IllegalStateException         if an earlier frame stopped part way, or the host clock's platform call fails
     * @throws UnsupportedOperationException if the world, selection, execution scope, production statistics or foliage state is not initialized
     */
    @Override
    public void prepare(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        HostTickSource source = this.hostTickSource;

        if (source != null && !game.getClock().isHeld()) {
            this.setElapsedHostTicks(source.readElapsedTicks());
        }

        this.executedCount = 0;

        // The client took the previous iteration's sounds after its tick; this iteration's commands and frame raise new ones.
        this.game.getUnitSounds().clear();
        // The client took the previous iteration's command errors after its tick; this iteration's commands and frame raise new ones.
        this.game.getInterfaceLink().getCommandErrorEvents().clear();
        this.game.getInterfaceLink().getNotificationEvents().clear();
        this.frameRunner.prepareCommands();
    }

    /**
     * Hands over the commands of a tick at its command point, in their order.
     * <p>
     * Runs the game loop of the tick and delivers its due commands to the sink. A tick held paused, or a tick after the game ended, runs no
     * frame.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick
     * @param sink the sink of the commands, which executes them
     */
    @Override
    public void submitInputs(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick, @NotNull CommandSink sink) {
        this.sink = sink;

        try {
            this.runTurnStep();
        } finally {
            this.sink = null;
        }

        int hostTicks = this.elapsedHostTicks;

        this.elapsedHostTicks = 0;

        if (this.game.getEnd() != null || game.getClock().isHeld()) {
            this.frameRunner.skipFrame();
        } else {
            this.frameRunner.prepareFrame(hostTicks);
        }
    }

    /**
     * Runs the turn step and the commands of the running game loop: takes the turn-wait budget, selects the due commands, runs the startup
     * turn step in the first loop, the due commands and the loop's turn step, then the commands-executed call.
     */
    private void runTurnStep() {
        int currentFrame = this.game.getCurrentFrame();
        boolean turnStep = this.timing.takeFrameBudget();

        if (this.game.isReplayPlayback()) {
            this.selectReplayBlock(currentFrame);
        } else if (turnStep) {
            this.selectLiveCommands(currentFrame);
        } else {
            this.dueCommands.clear();
            this.dueIndex = 0;
            this.dueEnd   = this.commandIndex;
        }

        if (this.startupTurnPending) {
            IntSupplier startupCommandCount = this.startupTurnCommandCount;
            int startupEnd = startupCommandCount == null ? this.dueIndex : this.dueIndex + startupCommandCount.getAsInt();

            this.startupTurnPending = false;

            this.runDueCommands(Math.min(startupEnd, this.dueCommands.size()));
            this.exchangeLoopbackTurn();
            this.game.incrementTurnCount();
            this.updateSyncRecord();
        }

        this.runDueCommands(this.dueCommands.size());

        this.commandIndex = this.dueEnd;

        if (turnStep) {
            this.exchangeLoopbackTurn();
            this.game.incrementTurnCount();
            this.updateSyncRecord();
            this.timing.addTurnTimeout();
        }

        Runnable executed = this.commandsExecutedListener;

        if (executed != null) {
            executed.run();
        }
    }

    /**
     * Runs the due commands before an end index in order, in one command dispatch with the random generator enabled: each due record goes
     * to the command point's sink for the engine player of its issuer's record ({@link #findIssuer}); the first record opens the dispatch
     * ({@link RecordedDispatch}), which closes after the run, also after a failed command. A record counts as run once the sink returns.
     *
     * @param end the due command index the run stops at
     * @throws IllegalStateException if no tick's command point runs
     */
    private void runDueCommands(int end) {
        CommandSink target = this.sink;

        if (target == null) {
            throw Exceptions.newIllegalStateException("The due commands run at the command point of a tick.");
        }

        try {
            while (this.dueIndex < end) {
                ReplayCommand command = this.dueCommands.get(this.dueIndex);

                this.dispatch.open();
                target.submit(this.findIssuer(command), this.recordedType, command);
                this.dueIndex++;
                this.executedCount++;
                this.commandIndex = Math.min(this.commandIndex + 1, this.dueEnd);
            }
        } finally {
            this.dispatch.close();
        }
    }


    /**
     * Finds the engine player of a recorded command's issuer: the player of the player slot it resolves to, or the neutral player
     * for an issuer without one (whose command the native dispatcher skips or rejects).
     *
     * @param command the recorded command
     * @return the engine player the session submits the command as
     */
    private @NotNull Player findIssuer(@NotNull ReplayCommand command) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.game.getEngineGame();
        int issuer = command.getPlayerId();

        if (issuer >= 0 && issuer <= ReplayCommandIssuer.LAST_ISSUER) {
            ReplayCommandIssuer resolved = ReplayCommandIssuer.resolve(this.game, issuer);

            if (resolved.getStatus() == ReplayCommandIssuer.Status.RESOLVED) {
                return engineGame.getPlayer(resolved.getRecordIndex());
            }
        }

        return engineGame.getPlayer(PlayerTable.NEUTRAL_PLAYER_ID);
    }

    /**
     * Opens a command dispatch: enables the random generator and the execution scope's command phase.
     */
    private void beginCommandDispatch() {
        GameExecutionScope scope = this.game.getExecutionScope();

        this.game.getRandom().setEnabled(1);

        if (scope != null) {
            scope.beginCommandDispatch();
        }
    }

    /**
     * Closes a command dispatch opened by {@link #beginCommandDispatch()}.
     */
    private void endCommandDispatch() {
        GameExecutionScope scope = this.game.getExecutionScope();

        this.game.getRandom().setEnabled(0);

        if (scope != null) {
            scope.endCommandDispatch();
        }
    }

    /**
     * Exchanges the local player's turns in a turn step of replay playback ({@link LoopbackTurns#exchangeTurn}) and runs
     * the received turn's commands that replay playback runs ({@link ReplayCommandUtils#walkReplayTurn}); a live game's
     * session exchanges its turns itself.
     */
    private void exchangeLoopbackTurn() {
        LoopbackTurns loopback = this.loopbackTurns;

        if (loopback == null) {
            return;
        }

        byte[] turn = loopback.exchangeTurn(LiveGame.LATENCY_TURNS + this.latency);

        ReplayCommandUtils.walkReplayTurn(turn, 0, turn.length, this::runLoopbackCommand);
    }

    /**
     * Makes the Sync record of a turn step of replay playback after the turn step counts ({@link SyncRing#update}); a live
     * game's session makes its own records.
     */
    private void updateSyncRecord() {
        SyncRing ring = this.syncRing;

        if (ring == null) {
            return;
        }

        ring.sampleDrawing(this.game);
        ring.update(this.game);
    }

    /**
     * Runs one command of a received turn of replay playback: Restart Game, Pause, Resume and Replay Seek run through the
     * command handler as the local player's slot ({@link ReplayCommandHandler#executeReceived}), whatever slot its
     * network player ID names. Keep Alive and Sync only count the turn's marker, which replay playback does not read.
     *
     * @param turn   the received turn
     * @param offset the offset of the command's type byte
     * @param length the command length, type byte included
     */
    private void runLoopbackCommand(byte @NotNull [] turn, int offset, int length) {
        int typeId = Byte.toUnsignedInt(turn[offset]);
        byte[] payload = Arrays.copyOfRange(turn, offset + 1, offset + length);
        ByteBuffer fields = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);

        switch (typeId) {
            case ReplayCommandIds.RESTART_GAME, ReplayCommandIds.PAUSE, ReplayCommandIds.RESUME, ReplayCommandIds.REPLAY_SEEK -> {
                ReplayCommand command = new ReplayCommand(this.game.getCurrentFrame(), this.loopbackPlayerId, typeId, payload);

                this.beginCommandDispatch();

                try {
                    this.commandHandler.executeReceived(this.game, this.loopbackPlayerId, command);
                } finally {
                    this.endCommandDispatch();
                }
            }
            case ReplayCommandIds.LATENCY -> this.latency = LiveGame.readLatency(Byte.toUnsignedInt(payload[0]));
            case ReplayCommandIds.REPLAY_SPEED -> this.applyReplaySpeed(fields.getInt(REPLAY_SPEED_SETTING_OFFSET),
                                                                        fields.getInt(REPLAY_SPEED_FACTOR_OFFSET),
                                                                        Byte.toUnsignedInt(fields.get(REPLAY_SPEED_MODE_OFFSET)));
            default -> {
            }
        }
    }

    /**
     * Applies a Replay Speed command: configures the speed ({@link #configureSpeed}) and pauses or continues the viewer's
     * playback by the mode.
     *
     * @param speed  the speed setting
     * @param factor the DWORD factor
     * @param mode   the mode byte, not {@code 0} while the playback is paused
     */
    private void applyReplaySpeed(int speed, int factor, int mode) {
        ReplayCommandExecutor.PlaybackControl playback = this.playbackControl;

        this.configureSpeed(speed, factor, mode);

        if (playback != null) {
            playback.setPlaybackPaused(mode != 0);
        }
    }

    /**
     * Queues a Replay Speed command of the viewer's controls.
     *
     * @param speed  the speed setting
     * @param factor the DWORD factor
     * @param mode   the mode byte
     * @throws IllegalStateException if the session runs a live game
     */
    private void queueReplaySpeed(int speed, int factor, int mode) {
        byte[] command = new byte[ReplayCommandUtils.getFixedLength(ReplayCommandIds.REPLAY_SPEED)];

        ByteBuffer.wrap(command).order(ByteOrder.LITTLE_ENDIAN)
                  .put((byte) ReplayCommandIds.REPLAY_SPEED)
                  .put((byte) mode)
                  .putInt(speed)
                  .putInt(factor);

        this.queueLocalCommand(command);
    }

    /**
     * Queues a command of the viewer's controls into the local outgoing turn.
     *
     * @param command the command bytes, type byte first
     * @throws IllegalStateException if the session runs a live game
     */
    private void queueLocalCommand(byte @NotNull [] command) {
        if (this.loopbackTurns == null) {
            throw Exceptions.newIllegalStateException("Only replay playback queues the replay viewer's commands.");
        }

        this.game.getInterfaceLink().getOutgoingTurn().queue(command);
    }

    /**
     * Selects the commands of a replay frame: once the signed frame counter passed the loaded frame, the buffer loads the
     * next frame's blocks (a loaded frame that never ran is dropped), and a loaded frame whose frame the counter has
     * reached runs. A grown buffer copy lasts until the end of this call, so a frame that runs in a later call than its
     * loading one runs from the buffer image.
     *
     * @param currentFrame the frame counter
     */
    private void selectReplayBlock(int currentFrame) {
        if (this.blockFrame > currentFrame) {
            return;
        }

        try {
            if (this.blockFrame < currentFrame) {
                if (this.blockPending) {
                    this.commandIndex = this.blockEnd;
                    this.dueEnd       = this.blockEnd;
                }

                this.blockFrame   = this.commandBuffer.load();
                this.blockPending = this.blockFrame != NO_BLOCK;
                this.loadedCommands.clear();

                if (!this.blockPending) {
                    return;
                }

                this.blockEnd = this.commandIndex + this.commandBuffer.getCount();

                if (this.blockFrame > currentFrame) {
                    return;
                }
            }

            if (!this.blockPending) {
                return;
            }

            this.blockPending = false;
            this.dueCommands.clear();
            this.commandBuffer.run(this.blockFrame, this.dueCommands);
            this.dueIndex = 0;
            this.dueEnd   = this.blockEnd;
        } finally {
            this.commandBuffer.release();
        }
    }

    /**
     * Selects the commands a live game recorded for this frame: every command not yet run, each recorded at the frame
     * counter of its turn ({@link LiveGame#exchangeTurn}).
     *
     * @param currentFrame the frame counter
     * @throws IllegalStateException if a command was recorded for another frame
     */
    private void selectLiveCommands(int currentFrame) {
        int end = this.commandIndex;

        while (end < this.commands.size() && (int) this.commands.get(end).getFrame() == currentFrame) {
            end++;
        }

        if (end < this.commands.size() && (int) this.commands.get(end).getFrame() < currentFrame) {
            throw Exceptions.newIllegalStateException("A live command was recorded for frame {0} before frame {1}.",
                                                      this.commands.get(end).getFrame(),
                                                      currentFrame);
        }

        this.dueCommands.clear();
        this.dueCommands.addAll(this.commands.subList(this.commandIndex, end));
        this.dueIndex = 0;
        this.dueEnd   = end;
    }
}
