package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.DesyncListener;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.rollback.DelayContext;
import org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.LivePacing;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayFrameRunner;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.ScrSessionLoop;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the SC:R parts of a {@link NetworkGame} of an SC:R game room on the engine lobby. The game is the started runtime's
 * ({@link ReplayRuntime}): the network game takes it once the runtime is attached ({@link #attachGame}); the transport, the messages and the
 * start stages run while the runtime loads. The session runs the runtime's simulation with the attached session loop ({@link ScrSessionLoop})
 * as its inputs wrapper, departure listener and recorder, and with the attached desync listener and state hash history.
 * <p>
 * The transport waits by the given waiting times; the native waiting dialog's ({@link #WAITING_TIMES}) make a participant overdue after
 * {@value #OVERDUE_MILLIS} ms, let a person drop it {@value #DROP_COUNTDOWN_MILLIS} ms later and never drop it by itself, in every
 * connection state. The delay policy is the engine's {@link AdaptiveDelayPolicy} with a local minimum delay ({@link #setMinimumDelay}). The
 * pacer runs the live game loop's frame schedule at the game's frame duration ({@link #createPacer}). The transport, the session and the wait
 * policy keep the engine defaults.
 * <p>
 * The owner of the network game attaches the runtime; the network game asks for the game on its own thread. The attached parts are kept under
 * this factory's monitor.
 *
 * @param <A> the type of the network's addresses
 */
public final class ScrNetworkGameFactory<A> implements NetworkGameFactory<A> {
    /**
     * The time after which an awaited participant is overdue and the waiting dialog shows.
     */
    public static final long OVERDUE_MILLIS = 2500L;
    /**
     * The countdown of the waiting dialog, after which a person may drop the overdue participants.
     */
    public static final long DROP_COUNTDOWN_MILLIS = 45000L;
    /**
     * The waiting times of the native waiting dialog: overdue after {@value #OVERDUE_MILLIS} ms, dropped on a person's request after the
     * countdown, never by itself.
     */
    public static final @NotNull WaitingTimes WAITING_TIMES = new WaitingTimes(OVERDUE_MILLIS, OVERDUE_MILLIS + DROP_COUNTDOWN_MILLIS,
                                                                               WaitingTimes.NEVER);

    /**
     * Holds the engine's delay policy under a local minimum delay.
     */
    private final class MinimumDelayPolicy implements DelayPolicy {
        private final @NotNull DelayPolicy policy;

        private MinimumDelayPolicy(@NotNull DelayPolicy policy) {
            this.policy = policy;
        }

        /**
         * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
         *
         * @param rules the session's rules
         * @return the choice
         */
        @Override
        public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
            return this.raise(this.policy.chooseInitial(rules));
        }

        /**
         * Chooses the delay and the mode for the local inputs from the context's tick on.
         *
         * @param context what the session measured, with the current choice
         * @return the choice, the current one to keep it
         */
        @Override
        public @NotNull DelayChoice choose(@NotNull DelayContext context) {
            return this.raise(this.policy.choose(context));
        }

        private @NotNull DelayChoice raise(@NotNull DelayChoice choice) {
            int minimum = ScrNetworkGameFactory.this.minimumDelay;

            return choice.getDelay() >= minimum ? choice : new DelayChoice(minimum, choice.getMode());
        }
    }

    /**
     * Holds the source of the attached runtime's game and command types.
     */
    private final class AttachedGames implements GameSource {
        /**
         * Creates a game of a setup in its start state, ready for its first tick.
         *
         * @param setup the setup, whose map is one of the source's
         * @return the created {@link Game} instance
         * @throws IllegalArgumentException if the source has no map of the setup
         * @throws IllegalStateException    if no runtime is attached
         */
        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            return ScrNetworkGameFactory.this.requireRuntime().getSimulation().getGame();
        }

        /**
         * @return the command types of the games by id
         * @throws IllegalStateException if no runtime is attached or the attached runtime has not started
         */
        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            CommandRegistry<? extends CommandType<?>> commands = ScrNetworkGameFactory.this.requireRuntime().getCommandTypes();

            if (commands == null) {
                throw Exceptions.newIllegalStateException("The attached runtime has not started.");
            }

            return commands;
        }
    }


    private final @NotNull TransportTimeouts timeouts;
    private final @NotNull GameSource games;

    private @Nullable ReplayRuntime runtime;
    private @Nullable ScrSessionLoop loop;
    private @Nullable DesyncListener desyncListener;
    private @Nullable StateHashHistory hashHistory;

    private volatile int minimumDelay;

    /**
     * Creates a {@link ScrNetworkGameFactory} instance without attached runtime and without minimum delay.
     *
     * @param waitingTimes the waiting times of the transport, {@link #WAITING_TIMES} for the native waiting dialog's
     */
    public ScrNetworkGameFactory(@NotNull WaitingTimes waitingTimes) {
        this.timeouts = new TransportTimeouts(TransportTimeouts.DEFAULT_RESEND_MILLIS, waitingTimes);
        this.games    = new AttachedGames();

        this.runtime        = null;
        this.loop           = null;
        this.desyncListener = null;
        this.hashHistory    = null;

        this.minimumDelay = 0;
    }

    /**
     * Returns the source of the network game's game and command types: the attached runtime's.
     *
     * @return the source, which refuses its game and command types before a runtime is attached
     */
    public @NotNull GameSource getGames() {
        return this.games;
    }

    /**
     * @return {@code true} once a runtime is attached, {@code false} before
     */
    public synchronized boolean isAttached() {
        return this.runtime != null;
    }

    /**
     * @return the least input delay in ticks this machine chooses
     */
    public int getMinimumDelay() {
        return this.minimumDelay;
    }

    /**
     * Sets the least input delay in ticks this machine chooses from the next choice of its delay policy on: the Latency menu's choice. The
     * session still clamps the delay to the rules' maximum.
     *
     * @param minimumDelay the least delay, {@code 0} for none
     * @throws IllegalArgumentException if the delay is negative
     */
    public void setMinimumDelay(int minimumDelay) {
        if (minimumDelay < 0) {
            throw Exceptions.newIllegalArgumentException("A minimum delay is not negative: {0}", minimumDelay);
        }

        this.minimumDelay = minimumDelay;
    }


    /**
     * Attaches the started runtime of this machine's game: the network game creates its session on the runtime's simulation at its next poll.
     *
     * @param runtime        the runtime, started in session mode ({@link ReplayRuntime#setSimulationDriver}) with its command types
     * @param loop           the loop of the runtime's game: the wrapper of the session's inputs, the receiver of the transport's departures and the recorder of the confirmed ticks
     * @param desyncListener the receiver of detected desyncs, or {@code null} to only count them
     * @param hashHistory    the history of the session's local state hashes, or {@code null} to keep none
     * @throws IllegalStateException if a runtime is attached already or the runtime has not started
     */
    public synchronized void attachGame(@NotNull ReplayRuntime runtime, @NotNull ScrSessionLoop loop,
                                        @Nullable DesyncListener desyncListener, @Nullable StateHashHistory hashHistory) {
        if (this.runtime != null) {
            throw Exceptions.newIllegalStateException("A runtime is attached already.");
        }

        if (runtime.getCommandTypes() == null) {
            throw Exceptions.newIllegalStateException("The runtime has not started.");
        }

        this.runtime        = runtime;
        this.loop           = loop;
        this.desyncListener = desyncListener;
        this.hashHistory    = hashHistory;
    }

    private synchronized @NotNull ReplayRuntime requireRuntime() {
        ReplayRuntime attached = this.runtime;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("No runtime is attached.");
        }

        return attached;
    }

    /**
     * @return the resend time and the waiting times of the game's transport, by default {@link TransportTimeouts#DEFAULTS}
     */
    @Override
    public @NotNull TransportTimeouts getTimeouts() {
        return this.timeouts;
    }

    /**
     * Creates this machine's game of a start. The network game asks at the start and at every poll until a game is returned; then it creates
     * the simulation, the session and the recorder. The transport, the messages and the start stages ({@link NetworkGame#getStartBarrier()})
     * run from the start on. A game that loads later returns {@code null} until it is ready.
     *
     * @param start the started game
     * @param games the source of the game of the start's setup
     * @return the created game, or {@code null} if it is not ready yet
     */
    @Override
    public synchronized @Nullable Game createGame(@NotNull NetworkGameStart<A> start, @NotNull GameSource games) {
        ReplayRuntime attached = this.runtime;

        return attached == null ? null : attached.getSimulation().getGame();
    }

    /**
     * Creates the simulation of this machine's game, which the session runs.
     *
     * @param game this machine's game ({@link #createGame})
     * @return the created simulation without inputs, by default {@code new Simulation(game)}
     * @throws IllegalArgumentException if the game is not the attached runtime's
     * @throws IllegalStateException    if no runtime is attached
     */
    @Override
    public @NotNull Simulation createSimulation(@NotNull Game game) {
        Simulation simulation = this.requireRuntime().getSimulation();

        if (simulation.getGame() != game) {
            throw Exceptions.newIllegalArgumentException("The game is not the attached runtime''s.");
        }

        return simulation;
    }

    /**
     * @return the wrapper of the session's inputs into the inputs the simulation runs, by default {@link SessionInputsWrapper#NONE}
     */
    @Override
    public synchronized @NotNull SessionInputsWrapper getInputsWrapper() {
        ScrSessionLoop attached = this.loop;

        return attached == null ? SessionInputsWrapper.NONE : attached;
    }

    /**
     * Creates the choice of the local delay and mode of a tick-stamped session; a turn-based session takes none.
     * <p>
     * The policy's delay is at least the minimum delay ({@link #setMinimumDelay}).
     *
     * @return the created policy, by default an {@link AdaptiveDelayPolicy}
     */
    @Override
    public @NotNull DelayPolicy createDelayPolicy() {
        return new MinimumDelayPolicy(new AdaptiveDelayPolicy());
    }

    /**
     * @return the receiver of detected desyncs, or {@code null} (the default) to only count them
     */
    @Override
    public synchronized @Nullable DesyncListener getDesyncListener() {
        return this.desyncListener;
    }

    /**
     * @return the history of this machine's state hashes for a desync report, or {@code null} (the default) to keep none
     */
    @Override
    public synchronized @Nullable StateHashHistory getStateHashHistory() {
        return this.hashHistory;
    }

    /**
     * @return the receiver of the transport's departures, or {@code null} (the default) to only keep them
     */
    @Override
    public synchronized @Nullable PeerDepartureListener getDepartureListener() {
        return this.loop;
    }

    /**
     * Creates the pacer of this machine's game's new ticks ({@link NetworkGame#runDueTicks}), which the network game creates with the game's
     * session. The game supplies the tick rate through its clock, which its commands and phases may change during the game; a tick that cannot
     * run for a missing turn keeps its time within the pacer's {@link OwedTimePolicy}.
     * <p>
     * The pacer runs the live game loop's frame schedule of the game's frame runner ({@link ReplayFrameRunner#getLivePacing()}): it follows the
     * game's clock, which holds the frame duration of the live speed, runs at most {@value GameSpeed#MAXIMUM_LIVE_FRAMES_PER_PASS} frames an
     * update and keeps the owed time up to the lag limit of the live speed setting. A frame of duration {@code 0} or less runs at once,
     * {@value GameSpeed#UNTIMED_LIVE_FRAMES_PER_PASS} an update ({@link LivePacing#createPacer}).
     *
     * @param game this machine's game ({@link #createGame})
     * @return the created pacer
     * @throws IllegalStateException if no runtime is attached
     */
    @Override
    public @NotNull SimulationPacer createPacer(@NotNull Game game) {
        return this.requireRuntime().getGame().requireReplayFrameRunner().getLivePacing().createPacer(game.getClock());
    }

    /**
     * Creates the recorder of this machine's game, which hears every tick and command from the first tick on, for example a replay recorder
     * ({@link GameFileFormat#createRecording}). The start holds the members of the room in peer number order with
     * their names and players, and the session's rules ({@link NetworkGameStart#createRecordingStart}).
     *
     * @param start the start of this machine's game, created from the start's setup, before its first tick
     * @return the created recorder, or {@code null} (the default) to record nothing
     */
    @Override
    public synchronized @Nullable TickRecorder createRecorder(@NotNull RecordingStart start) {
        return this.loop;
    }
}
