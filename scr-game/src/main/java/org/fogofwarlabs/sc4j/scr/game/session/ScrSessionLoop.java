package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Runs the inputs of a network session through a live game's native game loop: the session's commands go through the native turn step of the
 * live game ({@link LiveGame#recordTurnStep}) and run from its history through the replay session ({@link ReplaySession}), as the received turns
 * of a LAN game do.
 * <p>
 * Each run of a tick runs the session's {@link TickInputs#prepare} and the replay session's preparation. At the tick's command point the session
 * hands its commands of the tick to a collecting sink: each command is held as a command of its issuer's network player ID, the ID of the record
 * whose slot the issuer's engine player is. When the loop's turn step is due ({@link GameSpeed#isTurnStepDue()}), the held commands are recorded in
 * native order at the frame about to execute: a Leave Game command for each player that departed since the last turn step first, with the
 * reason's low byte ({@link LiveGame#DROP_REASON} for a drop), then the turns of the present players {@code 7} down to {@code 0}, a turn without
 * commands included. Then the replay session runs the loop's turn step from the history ({@link ReplaySession#submitInputs}). Commands that run
 * outside the command stream (pause, resume, latency and the other session commands) run as the live game records them, before the loop.
 * <p>
 * The departure listener of the session takes the departures of the other participants; the live game takes the local participant's departure
 * from the session's status ({@link LiveGame#attachSession}). An observer issues no command of the session and records no Leave Game command, as
 * a native observer's turns execute nowhere.
 * <p>
 * The loop keeps a repeated run of a tick in line with its first run. Its state is part of the game's state snapshot
 * ({@link ReplaySession#setSessionState}): the held commands, the present players, the number of departures recorded at a turn step, the number
 * of held saved games and the live game's session state ({@link LiveGame}: its history length, pause state, pause rule, latency and turns per
 * second). The departures stay in a log by the tick the session took them, since the session tells each departure once. The live game's
 * outgoing turn is a machine input of the game ({@link OutgoingTurnBuffer#writeMachineInputs}), so a repeated run reads the turn of the first run
 * and queues into a scratch turn; a repeated run sends no turn ({@link #isRerunning()}).
 * <p>
 * The loop is the recorder of the session's simulation ({@link TickRecorder}): each confirmed tick hands the live game's commands recorded up to
 * the tick and the frames completed after it to the live game's replay ({@link LiveGame#writeReplay}) and its history
 * ({@link LiveGame#getHistory()}), so both hold confirmed commands only. A saved game that a run of a tick captured is held until the tick is
 * confirmed and then written ({@link #holdSavedGame}), so a saved game holds the state of the tick's confirmed run.
 */
public final class ScrSessionLoop implements SessionInputsWrapper, PeerDepartureListener, TickRecorder, TickListener, SnapshotContributor {
    /**
     * The tick of no pending recording.
     */
    private static final int NO_TICK = -1;

    /**
     * The first capacity of the history ends by tick.
     */
    private static final int INITIAL_TICK_CAPACITY = 64;

    /**
     * The inputs that run the session's inputs through the native game loop.
     */
    private final class LoopInputs implements TickInputs {
        private final @NotNull TickInputs sessionInputs;

        /**
         * Creates a {@link LoopInputs} instance.
         *
         * @param sessionInputs the inputs of the session
         */
        private LoopInputs(@NotNull TickInputs sessionInputs) {
            this.sessionInputs = sessionInputs;
        }

        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         * <p>
         * Runs the session's preparation and the replay session's.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            this.sessionInputs.prepare(game, tick);

            ScrSessionLoop.this.replaySession.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Holds the session's commands of the tick, records the held commands at a due turn step and runs the replay session's game loop, which
         * runs the recorded commands of a due turn step. Then notes the history's end for the tick's recording.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ScrSessionLoop loop = ScrSessionLoop.this;

            loop.commandTick = tick;
            this.sessionInputs.submitInputs(game, tick, loop.collector);

            if (loop.timing.isTurnStepDue()) {
                loop.recordTurnStep(tick);
            }

            loop.replaySession.submitInputs(game, tick, sink);
            loop.setHistoryEnd(tick, loop.liveGame.getExecutedCommandCount());

            if (loop.pendingRecordTick == tick) {
                loop.pendingRecordTick = NO_TICK;

                loop.recordHistory(tick);
            }
        }
    }

    /**
     * Holds each command of the session as a command of its issuer's network player ID: the type byte and the payload.
     */
    private final class CommandCollector implements CommandSink {
        /**
         * Submits one command of a player.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         * @throws IllegalStateException if the player's slot holds no record of a player in the network player IDs {@code 0} to {@code 7}
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            int playerId = ScrSessionLoop.this.liveGame.getPlayerId(player.getIndex());

            if (playerId < 0 || playerId >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                throw Exceptions.newIllegalStateException("The session's player {0} holds no player record.", player);
            }

            CommandOutput output = ScrSessionLoop.this.heldCommands[playerId];

            output.writeByte(type.getId());
            type.write(command, output);
        }
    }

    /**
     * Holds a departure of another participant with the tick the session took it at.
     */
    private static final class LoggedDeparture {
        private final @NotNull PeerDeparture departure;
        private final int tick;

        /**
         * Creates a {@link LoggedDeparture} instance.
         *
         * @param departure the departure
         * @param tick      the tick about to run when the session took the departure
         */
        private LoggedDeparture(@NotNull PeerDeparture departure, int tick) {
            this.departure = departure;
            this.tick      = tick;
        }
    }

    /**
     * Holds the write of a saved game that a run of a tick captured until the tick is confirmed.
     */
    private static final class HeldSave {
        private final @NotNull Runnable write;
        private final int tick;
        private final int sequence;

        /**
         * Creates a {@link HeldSave} instance.
         *
         * @param write    the write of the captured saved game
         * @param tick     the tick whose run captured it
         * @param sequence the number of saved games held before it
         */
        private HeldSave(@NotNull Runnable write, int tick, int sequence) {
            this.write    = write;
            this.tick     = tick;
            this.sequence = sequence;
        }
    }

    private final @NotNull LiveGame liveGame;
    private final @NotNull ReplaySession replaySession;
    private final @NotNull Game game;
    private final @NotNull Simulation simulation;
    private final @NotNull GameSpeed timing;
    private final @NotNull NativePeerIds peerIds;

    private final @NotNull CommandCollector collector;
    /**
     * The held commands of the players {@code 0} to {@code 7} by network player ID, each command its type byte and payload.
     */
    private final @NotNull CommandOutput @NotNull [] heldCommands;
    /**
     * Whether the players {@code 0} to {@code 7} by network player ID are present: in the session and not departed at a recorded turn step.
     */
    private final boolean @NotNull [] present;
    /**
     * The departures of the other participants in the order the session reported them, with the tick it took each at.
     */
    private final @NotNull List<@NotNull LoggedDeparture> departures;
    /**
     * The number of departures from the start of {@link #departures} that a turn step recorded.
     */
    private int recordedDepartures;

    /**
     * The history's length after the command point of each tick from {@link #firstEndTick} on, of the run of the tick on the current course.
     */
    private int @NotNull [] historyEnds;
    private int firstEndTick;
    private int endCount;
    /**
     * The frames completed after each tick from {@link #firstEndTick} on, of the run of the tick on the current course.
     */
    private int @NotNull [] frameEnds;
    private int frameEndCount;
    /**
     * Whether the completed frames of the last recorded tick wait for the end of its run.
     */
    private boolean framesPending;
    /**
     * The confirmed tick that the session recorded before it ran, whose history the end of its command point records, or {@link #NO_TICK}.
     */
    private int pendingRecordTick;
    /**
     * The tick whose command point runs, or ran last.
     */
    private int commandTick;

    /**
     * The saved games captured by the runs of the ticks the session did not confirm yet, in capture order.
     */
    private final @NotNull List<@NotNull HeldSave> heldSaves;
    /**
     * The number of saved games held on the current course.
     */
    private int heldSaveCount;

    /**
     * Creates a {@link ScrSessionLoop} instance over a live game's started runtime: the loop's state joins the game's state snapshot through the
     * replay session ({@link ReplaySession#setSessionState}), the live game's outgoing turn joins the game's machine inputs, and the live game
     * asks the loop whether a tick runs again.
     *
     * @param liveGame the live game, attached to the session ({@link LiveGame#attachSession}) and started
     * @param runtime  the runtime of the live game, started in session mode ({@link ReplayRuntime#setSimulationDriver}) without a regular tick
     * @param peerIds  the native network player IDs of the session's participants
     * @throws IllegalStateException if the runtime's startup is incomplete, or a regular tick ran
     */
    public ScrSessionLoop(@NotNull LiveGame liveGame, @NotNull ReplayRuntime runtime, @NotNull NativePeerIds peerIds) {
        ReplaySession session = runtime.getSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("The session loop runs over a started replay runtime.");
        }

        this.liveGame      = liveGame;
        this.replaySession = session;
        this.game          = runtime.getGame();
        this.simulation    = runtime.getSimulation();
        this.timing        = runtime.getFrameTiming();
        this.peerIds       = peerIds;

        this.collector          = new CommandCollector();
        this.heldCommands       = new CommandOutput[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.present            = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.departures         = new ArrayList<>();
        this.recordedDepartures = 0;

        this.historyEnds       = new int[INITIAL_TICK_CAPACITY];
        this.firstEndTick      = this.simulation.getTick();
        this.endCount          = 0;
        this.frameEnds         = new int[INITIAL_TICK_CAPACITY];
        this.frameEndCount     = 0;
        this.framesPending     = false;
        this.pendingRecordTick = NO_TICK;
        this.commandTick       = NO_TICK;

        this.heldSaves     = new ArrayList<>();
        this.heldSaveCount = 0;

        for (int playerId = 0; playerId < this.heldCommands.length; playerId++) {
            this.heldCommands[playerId] = new CommandOutput();
        }

        for (LockstepPeer peer : peerIds.getPeers()) {
            int playerId = peerIds.getPlayerId(peer);

            if (playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                this.present[playerId] = true;
            }
        }

        this.game.getEngineGame().getMachineInputs().addSource(liveGame.getOutgoingTurn());
        this.simulation.addTickListener(this);
        session.setSessionState(this);
        liveGame.attachSessionLoop(this);
    }

    /**
     * Wraps the inputs of a session into the inputs the session's simulation runs.
     *
     * @param sessionInputs the inputs of the session
     * @return the inputs the simulation runs
     */
    @Override
    public @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs) {
        return new LoopInputs(sessionInputs);
    }

    /**
     * Called when the session's transport reports a departure.
     * <p>
     * Logs the departure of another participant for the turn step of its tick; the live game takes the local participant's.
     *
     * @param departure the departure
     * @param tick      the tick about to run, the same on every machine for another participant's departure
     */
    @Override
    public void onDeparture(@NotNull PeerDeparture departure, int tick) {
        if (departure.getPeer() != this.peerIds.getLocalPeer()) {
            this.departures.add(new LoggedDeparture(departure, tick));
        }
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Notes the frames completed after the tick; those of a recorded tick that wait for its run go to the replay
     * ({@link LiveGame#recordConfirmedFrames}).
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        int frames = this.game.getCurrentFrame();

        if (this.framesPending && tick == this.firstEndTick - 1) {
            this.framesPending = false;

            this.liveGame.recordConfirmedFrames(frames);

            return;
        }

        int index = tick - this.firstEndTick;

        if (index < 0) {
            return;
        }

        if (index >= this.frameEnds.length) {
            this.frameEnds = Arrays.copyOf(this.frameEnds, Math.max(index + 1, this.frameEnds.length * 2));
        }

        this.frameEnds[index] = frames;

        this.frameEndCount = index + 1;
    }

    /**
     * Called once per recorded tick, before the tick's commands.
     * <p>
     * Hands the live game's commands recorded up to the tick and the frames completed after it to its replay
     * ({@link LiveGame#recordConfirmedCommands}, {@link LiveGame#recordConfirmedFrames}) and runs the writes of the saved games the tick's run
     * captured.
     *
     * @param tick     the tick
     * @param tickHash supplies the shared state hash before the tick's commands ({@link Simulation#computeSharedTickHash()})
     */
    @Override
    public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        if (tick < this.simulation.getTick()) {
            this.recordHistory(tick);
        } else {
            this.pendingRecordTick = tick;
        }
    }

    /**
     * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
     *
     * @param tick the tick
     * @return {@code false}
     */
    @Override
    public boolean isHashTick(int tick) {
        return false;
    }

    /**
     * Submits one command of a player.
     * <p>
     * Does nothing.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     * <p>
     * Answers as the live game's pause rule does ({@link PauseRule#canSnapshot()}).
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        return this.liveGame.getPauseRule().canSnapshot();
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Answers as the live game's pause rule does ({@link PauseRule#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.liveGame.getPauseRule().canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the held commands of each network player ID, the present players, the number of recorded departures, the number of held saved
     * games and the live game's session state ({@link LiveGame#writeSessionSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (CommandOutput commands : this.heldCommands) {
            writer.writeBytes(commands.toByteArray());
        }

        writer.writeBooleans(this.present);
        writer.writeInt(this.recordedDepartures);
        writer.writeInt(this.heldSaveCount);

        this.liveGame.writeSessionSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Drops the saved games held after the snapshot.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (CommandOutput commands : this.heldCommands) {
            commands.clear();
            commands.writeBytes(reader.readByteArray());
        }

        reader.readBooleans(this.present);

        int recorded = reader.readInt();

        if (recorded < 0 || recorded > this.departures.size()) {
            throw Exceptions.newIOException("The snapshot names {0} recorded departures of {1}.", recorded, this.departures.size());
        }

        this.recordedDepartures = recorded;
        this.heldSaveCount      = reader.readInt();

        this.heldSaves.removeIf(save -> save.sequence >= this.heldSaveCount);
        this.liveGame.readSessionSnapshot(reader);
    }

    /**
     * Tests whether a tick runs again: the tick that runs now ran before on the current course ({@link Simulation#isRerun()}). The live game
     * sends no turn then.
     *
     * @return {@code true} inside a repeated run of a tick, {@code false} inside a first run and between ticks
     */
    boolean isRerunning() {
        return this.simulation.isRerun() && this.game.getEngineGame().getLocalActions().isRunning();
    }

    /**
     * Holds the write of a saved game that the run of the tick whose command point runs captured, until the session confirms the tick; a
     * confirmed tick that runs again from an earlier snapshot holds none, since its first confirmed run wrote it.
     *
     * @param write the write of the captured saved game
     */
    void holdSavedGame(@NotNull Runnable write) {
        if (this.commandTick >= this.firstEndTick) {
            this.heldSaves.add(new HeldSave(write, this.commandTick, this.heldSaveCount++));
        }
    }

    /**
     * Records the held commands and the departures of the logged ticks up to a tick as the turns of a turn step, in native order, at the frame
     * about to execute, and clears them: every present player sends a turn, also one without commands.
     */
    private void recordTurnStep(int tick) {
        List<PeerTurn> turns = new ArrayList<>();

        while (this.recordedDepartures < this.departures.size() && this.departures.get(this.recordedDepartures).tick <= tick) {
            PeerDeparture departure = this.departures.get(this.recordedDepartures++).departure;
            int playerId = this.peerIds.getPlayerId(departure.getPeer());

            // The departed player's Leave Game command is recorded as its own.
            if (playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                DepartureReason reason = departure.getKind() == DepartureKind.DROPPED ? LiveGame.DROP_REASON : departure.getReason();
                byte[] payload = ReplayCommandCodecs.encodeValue(ReplayCommandIds.LEAVE_GAME, reason.getCode());

                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), ReplayCommandCodecs.prefixType(ReplayCommandIds.LEAVE_GAME, payload)));

                this.present[playerId] = false;
            }
        }

        for (int playerId = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; playerId >= 0; playerId--) {
            CommandOutput commands = this.heldCommands[playerId];

            if (this.present[playerId] || commands.getLength() > 0) {
                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), commands.toByteArray()));
                commands.clear();
            }
        }

        this.liveGame.recordTurnStep(turns, this.game.getCurrentFrame());
    }

    /**
     * Notes the history's length after the command point of a tick; a recorded tick that runs again keeps its recording.
     */
    private void setHistoryEnd(int tick, int historyEnd) {
        int index = tick - this.firstEndTick;

        if (index < 0) {
            return;
        }

        if (index >= this.historyEnds.length) {
            this.historyEnds = Arrays.copyOf(this.historyEnds, Math.max(index + 1, this.historyEnds.length * 2));
        }

        this.historyEnds[index] = historyEnd;

        this.endCount = Math.max(this.endCount, index + 1);
    }

    /**
     * Hands the live game's commands recorded up to a confirmed tick and the frames completed after it to its replay, or notes that the frames
     * wait for the end of the tick's run, runs the writes of the saved games captured up to the tick, and forgets the history and frame ends up
     * to the tick.
     *
     * @throws IllegalStateException if the tick has no history end
     */
    private void recordHistory(int tick) {
        int index = tick - this.firstEndTick;

        if (index < 0 || index >= this.endCount) {
            throw Exceptions.newIllegalStateException("Tick {0} has no history end to record.", tick);
        }

        this.liveGame.recordConfirmedCommands(this.historyEnds[index]);

        if (index < this.frameEndCount) {
            this.liveGame.recordConfirmedFrames(this.frameEnds[index]);
        } else {
            this.framesPending = true;
        }

        while (!this.heldSaves.isEmpty() && this.heldSaves.getFirst().tick <= tick) {
            this.heldSaves.removeFirst().write.run();
        }

        int kept = this.endCount - index - 1;
        int keptFrameEnds = Math.max(this.frameEndCount - index - 1, 0);

        System.arraycopy(this.historyEnds, index + 1, this.historyEnds, 0, kept);
        System.arraycopy(this.frameEnds, index + 1, this.frameEnds, 0, keptFrameEnds);

        this.firstEndTick  = tick + 1;
        this.endCount      = kept;
        this.frameEndCount = keptFrameEnds;
    }
}
