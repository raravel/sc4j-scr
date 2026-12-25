package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalActionJournal;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.PresentationSink;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.ScrSessionLoop;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Plays a melee network game of several human players in one process over engine network sessions, one peer per human.
 * <p>
 * Each peer has a {@link LiveGame} attached to a {@link RollbackSession} ({@link LiveGame#attachSession}) and a {@link ReplayRuntime} whose local
 * player is its human and whose game loops the session runs through a {@link ScrSessionLoop}; the loop also records the session's confirmed ticks.
 * The sessions run in delay mode with the engine's delay policy, in rollback mode with a fixed delay of
 * {@value AdaptiveDelayPolicy#ROLLBACK_DELAY} tick, or with a fixed delay and mode per peer. They send their inputs over an
 * {@link InMemoryLockstepNetwork} whose waiting follows a clock the scenario moves, or over the datagram transports of a
 * {@link SimulatedLockstepNetwork}, whose links may delay, reorder and lose datagrams and whose clock moves {@value #ROUND_MILLIS} ms after every
 * round of game loops.
 * <p>
 * A game loop of a peer ({@link #step}) runs the live game's exchange, the runtime's game loop, which runs a tick once the session confirmed it,
 * and the play step of the tick effects. The play step presents through the runtime's presentation sink if a {@link PeerSetup} gave it one; the
 * sink tells the game plugins of every played frame ({@link PresentationSink#framePlayed}). Every peer keeps the shared state hash and the turn
 * count of each tick it ran ({@link #getSharedHashes}, {@link #getTurnCounts}) and the shared state hash of each tick its session confirmed
 * ({@link #getConfirmedHashes}). A test drives a player through the commands it submits to the peer's live game, for example from a frame action
 * ({@link #setFrameAction}) or a step action ({@link #setStepAction}). Each game has a unit finder search counter of its own.
 */
public final class SessionMapGameScenario {
    /**
     * The native time after which an awaited player is overdue and the waiting-for-players dialog opens.
     */
    public static final long OVERDUE_MILLIS = 2500L;
    /**
     * The time after which the in-memory network drops an awaited player by itself, far beyond the scenarios' clock.
     */
    public static final long DROP_MILLIS = 600_000L;

    private static final @NotNull String PLAYER_NAME_PREFIX = "player";
    /**
     * The turns per second of the game information.
     */
    private static final int TURNS_PER_SECOND = 24;
    /**
     * The force of every melee player.
     */
    private static final int MELEE_FORCE = 1;
    /**
     * The resolution options of a melee network game whose start slots are shuffled by the seed.
     */
    private static final LobbyResolution.@NotNull Options MELEE_OPTIONS = new LobbyResolution.Options(true, false, 0, false, false);

    /**
     * The choice of a session in rollback mode: the least rollback delay.
     */
    private static final @NotNull DelayChoice ROLLBACK_CHOICE = new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK);
    /**
     * The ticks between two state hashes of the sessions of fixed choices: every tick.
     */
    private static final int EVERY_TICK = 1;

    /**
     * The game loops a peer may try before a scenario run fails.
     */
    private static final int MAXIMUM_ROUNDS = 100_000;
    /**
     * The milliseconds the clock of a simulated network moves after every round of game loops.
     */
    private static final long ROUND_MILLIS = 10L;

    /**
     * Runs an action of a test before the first game loop of each frame a peer reaches.
     */
    @FunctionalInterface
    public interface FrameAction {
        /**
         * Called before the first game loop of a peer at a frame past every frame the peer reached before, ahead of the live game's exchange.
         *
         * @param peer  the peer's index in execution order
         * @param frame the frame the peer's game is at
         */
        void onFrame(int peer, int frame);
    }

    /**
     * Runs an action of a test before every game loop of a peer, also while its game does not advance, such as during a pause.
     */
    @FunctionalInterface
    public interface StepAction {
        /**
         * Called before every game loop of a peer whose game did not end, after the frame action ({@link FrameAction}) and ahead of the live
         * game's exchange.
         *
         * @param peer the peer's index in execution order
         */
        void beforeStep(int peer);
    }

    /**
     * Prepares the runtime of each peer before its game starts: for example its presentation sink
     * ({@link ReplayRuntime#setPresentationSink}), which then hears the startup phases too, or the tick listeners of its simulation.
     */
    @FunctionalInterface
    public interface PeerSetup {
        /**
         * The setup that leaves every runtime as it is: without a presentation sink.
         */
        @NotNull PeerSetup NONE = (peer, runtime) -> {
        };

        /**
         * Called for each peer in peer order once its runtime is created, before its game starts and its session is created.
         *
         * @param peer    the peer's index in execution order
         * @param runtime the peer's runtime
         */
        void prepare(int peer, @NotNull ReplayRuntime runtime);
    }

    /**
     * Makes the same choice at every choice.
     */
    private static final class FixedPolicy implements DelayPolicy {
        private final @NotNull DelayChoice choice;

        /**
         * Creates a {@link FixedPolicy} instance.
         *
         * @param choice the choice
         */
        private FixedPolicy(@NotNull DelayChoice choice) {
            this.choice = choice;
        }

        /**
         * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
         *
         * @param rules the session's rules
         * @return the choice
         */
        @Override
        public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
            return this.choice;
        }

        /**
         * Chooses the delay and the mode for the local inputs from the context's tick on.
         *
         * @param context what the session measured, with the current choice
         * @return the choice, the current one to keep it
         */
        @Override
        public @NotNull DelayChoice choose(@NotNull DelayContext context) {
            return this.choice;
        }
    }

    /**
     * The network session of one peer, created after its runtime started: the live game's session status and outgoing sink, and the runtime's
     * driver.
     */
    private static final class PeerSession implements SimulationDriver, SessionStatus, CommandSink {
        private @Nullable RollbackSession session;

        /**
         * Creates a {@link PeerSession} instance without its session.
         */
        private PeerSession() {
            this.session = null;
        }

        /**
         * @return the session
         * @throws IllegalStateException if the session is not created yet
         */
        private @NotNull RollbackSession requireSession() {
            RollbackSession current = this.session;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The peer's session is not created yet.");
            }

            return current;
        }

        /**
         * @return the simulation the driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.requireSession().getSimulation();
        }

        /**
         * Runs the next tick of the simulation if it may run now.
         *
         * @return {@code true} if a new tick ran, {@code false} otherwise
         */
        @Override
        public boolean runTick() {
            return this.requireSession().runTick();
        }

        /**
         * @return the participants of the session in execution order, the local one included
         */
        @Override
        public @NotNull SessionRoster getRoster() {
            return this.requireSession().getRoster();
        }

        /**
         * @return the departures the session took from its transport so far, in their order
         */
        @Override
        public @NotNull List<@NotNull PeerDeparture> getDepartures() {
            return this.requireSession().getDepartures();
        }

        /**
         * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
         */
        @Override
        public @Nullable WaitingState getWaitingState() {
            RollbackSession current = this.session;

            return current == null ? null : current.getWaitingState();
        }

        /**
         * @return what the session counted and measured so far
         */
        @Override
        public @NotNull SessionStatistics getStatistics() {
            return this.requireSession().getStatistics();
        }

        /**
         * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
         */
        @Override
        public boolean isSettled() {
            return this.requireSession().isSettled();
        }

        /**
         * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
         */
        @Override
        public void dropWaitingPeers() {
            this.requireSession().dropWaitingPeers();
        }

        /**
         * Leaves the session through its transport ({@link LockstepTransport#leave}).
         *
         * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
         */
        @Override
        public void leave(@NotNull DepartureReason reason) {
            this.requireSession().leave(reason);
        }

        /**
         * Submits one command of a player.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.requireSession().getOutgoingSink().submit(player, type, command);
        }
    }

    /**
     * The live game, runtime and session of one peer, with the shared state hash and the turn count of each tick it ran.
     */
    private static final class Peer {
        private final @NotNull LiveGame live;
        private final @NotNull ReplayRuntime runtime;
        private final @NotNull RollbackSession session;

        private final @NotNull List<@NotNull Long> sharedHashes;
        private final @NotNull List<@NotNull Integer> turnCounts;
        private final @NotNull List<@NotNull Long> confirmedHashes;

        private boolean silent;
        private boolean ended;
        private int lastFrame;

        /**
         * Creates a {@link Peer} instance.
         *
         * @param live    the peer's live game
         * @param runtime the peer's runtime
         * @param session the peer's session
         */
        private Peer(@NotNull LiveGame live, @NotNull ReplayRuntime runtime, @NotNull RollbackSession session) {
            this.live    = live;
            this.runtime = runtime;
            this.session = session;

            this.sharedHashes    = new ArrayList<>();
            this.turnCounts      = new ArrayList<>();
            this.confirmedHashes = new ArrayList<>();

            this.silent    = false;
            this.ended     = false;
            this.lastFrame = -1;

            session.getHashExchange().setHashListener((tick, hash) -> this.confirmedHashes.add(hash));
        }
    }

    /**
     * Starts a melee game of human players on a map whose start positions the seed shuffles, one peer each, the peers in execution order.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network player ID of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param inputMode the input mode of every session: {@link InputMode#DELAY} with the engine's delay policy, or {@link InputMode#ROLLBACK}
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMelee(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds, int seed,
                                                             @NotNull String gameName, @NotNull InputMode inputMode) throws IOException {
        long[] clock = new long[1];
        List<LockstepPeer> peers = createPeers(playerIds.length);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers, () -> clock[0], OVERDUE_MILLIS, DROP_MILLIS);
        SessionMapGameScenario scenario = new SessionMapGameScenario(clock, null);
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(inputMode),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
        DelayPolicy policy = inputMode == InputMode.ROLLBACK ? new FixedPolicy(ROLLBACK_CHOICE) : new AdaptiveDelayPolicy();
        List<DelayPolicy> policies = Collections.nCopies(peers.size(), policy);

        scenario.addPeers(gameData, mapPath, playerIds, seed, gameName, peers, network::getTransport, rules, policies, PeerSetup.NONE);

        return scenario;
    }

    /**
     * Starts a melee game as {@link #startMelee(GameData, Path, int[], int, String, InputMode)} does over a perfect in-memory lockstep network,
     * each peer's session with a fixed delay and mode and a state hash of every tick.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network player ID of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param choices   the delay and mode of each peer's session, in peer order
     * @param setup     the setup of each peer's runtime
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMelee(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds, int seed,
                                                             @NotNull String gameName, @NotNull List<@NotNull DelayChoice> choices,
                                                             @NotNull PeerSetup setup) throws IOException {
        return startMelee(gameData, mapPath, playerIds, seed, gameName, createFixedRules(), createFixedPolicies(choices), setup);
    }

    /**
     * Starts a melee game as {@link #startMelee(GameData, Path, int[], int, String, InputMode)} does over a perfect in-memory lockstep network,
     * with the rules of every session and the delay policy of each.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network player ID of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param rules     the rules of every peer's session
     * @param policies  the delay policy of each peer's session, in peer order
     * @param setup     the setup of each peer's runtime
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMelee(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds, int seed,
                                                             @NotNull String gameName, @NotNull SessionRules rules,
                                                             @NotNull List<@NotNull DelayPolicy> policies, @NotNull PeerSetup setup) throws IOException {
        long[] clock = new long[1];
        List<LockstepPeer> peers = createPeers(playerIds.length);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers, () -> clock[0], OVERDUE_MILLIS, DROP_MILLIS);
        SessionMapGameScenario scenario = new SessionMapGameScenario(clock, null);

        scenario.addPeers(gameData, mapPath, playerIds, seed, gameName, peers, network::getTransport, rules, policies, setup);

        return scenario;
    }

    /**
     * Starts a melee game as {@link #startMelee(GameData, Path, int[], int, String, List, PeerSetup)} does over the transports of a simulated network
     * ({@link #getNetwork()}), whose links are perfect until the test sets their conditions.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network player ID of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param choices   the delay and mode of each peer's session, in peer order
     * @param timeouts  the timing of the transports
     * @param linkSeed  the seed of the links' jitter and loss choices
     * @param setup     the setup of each peer's runtime
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMeleeOverLinks(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds,
                                                                      int seed, @NotNull String gameName, @NotNull List<@NotNull DelayChoice> choices,
                                                                      @NotNull TransportTimeouts timeouts, long linkSeed,
                                                                      @NotNull PeerSetup setup) throws IOException {
        return startMeleeOverLinks(gameData, mapPath, playerIds, seed, gameName, createFixedRules(), createFixedPolicies(choices),
                                   peers -> new SimulatedLockstepNetwork(peers, SessionKind.TICK_STAMPED, timeouts, linkSeed), setup);
    }

    /**
     * Starts a melee game over the transports of a simulated network that a source creates for the peers ({@link #getNetwork()}), with the
     * rules of every session and the delay policy of each.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network player ID of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param rules     the rules of every peer's session
     * @param policies  the delay policy of each peer's session, in peer order
     * @param networks  the source of the network, given the peers in peer order
     * @param setup     the setup of each peer's runtime
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMeleeOverLinks(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds,
                                                                      int seed, @NotNull String gameName, @NotNull SessionRules rules,
                                                                      @NotNull List<@NotNull DelayPolicy> policies,
                                                                      @NotNull Function<List<LockstepPeer>, SimulatedLockstepNetwork> networks,
                                                                      @NotNull PeerSetup setup) throws IOException {
        List<LockstepPeer> peers = createPeers(playerIds.length);
        SimulatedLockstepNetwork network = networks.apply(peers);
        SessionMapGameScenario scenario = new SessionMapGameScenario(new long[1], network);

        scenario.addPeers(gameData, mapPath, playerIds, seed, gameName, peers, network::getTransport, rules, policies, setup);

        return scenario;
    }

    /**
     * @param playerId the network player ID of a human
     * @return the human's name in the lobby table: {@value #PLAYER_NAME_PREFIX} and the network player ID plus one
     */
    public static @NotNull String getPlayerName(int playerId) {
        return PLAYER_NAME_PREFIX + (playerId + 1);
    }

    private static @NotNull List<@NotNull LockstepPeer> createPeers(int count) {
        List<LockstepPeer> peers = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            peers.add(new LockstepPeer(index));
        }

        return peers;
    }

    /**
     * Creates the rules of the sessions of fixed choices: both input modes, the default delay and rollback limits and a state hash of every tick.
     */
    private static @NotNull SessionRules createFixedRules() {
        return SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY, InputMode.ROLLBACK),
                                        SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, EVERY_TICK);
    }

    private static @NotNull List<@NotNull DelayPolicy> createFixedPolicies(@NotNull List<@NotNull DelayChoice> choices) {
        List<DelayPolicy> policies = new ArrayList<>(choices.size());

        for (DelayChoice choice : choices) {
            policies.add(new FixedPolicy(choice));
        }

        return policies;
    }

    /**
     * Creates the runtime of a peer's live game in session mode, prepares it by the peer setup and starts it, as the client starts a live game
     * ({@link LiveMapGameScenario#startLive}).
     *
     * @throws IOException if the map, its source file or the installed text files cannot be read
     */
    private static @NotNull ReplayRuntime startRuntime(@NotNull GameData gameData, @NotNull LiveGame live, @NotNull Path mapPath,
                                                       @NotNull SimulationDriver driver, int peer, @NotNull PeerSetup setup) throws IOException {
        ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(),
                                                             ChkFile.parseTolerant(live.getSetup().getMapData()),
                                                             gameData,
                                                             live.getLocalPlayer(),
                                                             false,
                                                             live.getTeamSlotRaces(),
                                                             RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                             RunningGameScenario.INSTRUCTION_LIMIT);

        LiveMapGameScenario.prepareInterface(runtime.getGame());
        LiveMapGameScenario.separateSearchCounter(runtime.getGame());

        runtime.setSourceFile(GameSourceFile.read(mapPath));
        runtime.setSimulationDriver(driver);
        setup.prepare(peer, runtime);
        live.startSession(runtime.getGame(), runtime.getFrameTiming());
        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        ReplaySession session = runtime.getSession();

        Assertions.assertNotNull(session);

        live.attachReplaySession(session);

        return runtime;
    }

    /**
     * @param live a live game
     * @return the history of the live game, one line per command: its frame, network player ID, type and payload
     */
    private static @NotNull List<@NotNull String> describe(@NotNull LiveGame live) {
        List<String> lines = new ArrayList<>();

        for (ReplayCommand command : live.getHistory()) {
            lines.add(command.getFrame() + " " + command.getPlayerId() + " " + command.getTypeId() + " " + HexFormat.of().formatHex(command.getPayload()));
        }

        return lines;
    }

    /**
     * Creates the roster of a peer's session: every peer plays the engine player of the slot its network player ID's record holds in the peer's game.
     */
    private static @NotNull SessionRoster createRoster(@NotNull LiveGame live, @NotNull Game game, @NotNull List<@NotNull LockstepPeer> peers,
                                                       @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> ids,
                                                       @NotNull LockstepPeer localPeer) {
        List<Participant> participants = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            int slot = live.findSlot(ids.get(peer));

            participants.add(new Participant(peer, slot < 0 ? null : game.getEngineGame().getPlayer(slot)));
        }

        return new SessionRoster(participants, localPeer);
    }

    /**
     * Creates the lobby table of a melee game: a human in each of the first start slots of the map, the human of the {@code n}th start slot with
     * network player ID {@code n} and its name ({@link #getPlayerName}), playing Terran; the other start slots stay open and the
     * other slots closed.
     *
     * @throws IllegalArgumentException if the map has fewer start slots than humans
     */
    private static LobbyResolution.@NotNull Table createTable(@NotNull ChkFile scenario, int humanCount) {
        byte[] owners = scenario.requireSection(ChkFile.OWNER_SECTION);
        LobbyResolution.Table table = new LobbyResolution.Table();
        int humans = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            boolean start = slot < owners.length && Byte.toUnsignedInt(owners[slot]) == LobbyResolution.TYPE_OPEN;

            table.playerId[slot]     = -1;
            table.type[slot]         = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.race[slot]         = ScrRaceIds.RANDOM;
            table.team[slot]         = MELEE_FORCE;
            table.name[slot]         = "";
            table.templateType[slot] = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.templateRace[slot] = ScrRaceIds.RANDOM;
            table.templateTeam[slot] = MELEE_FORCE;
            table.savedType[slot]    = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.lobbyColor[slot]   = slot;

            if (start && humans < humanCount) {
                table.playerId[slot] = humans;
                table.type[slot]     = MeleeGameSetup.TYPE_HUMAN;
                table.race[slot]     = ScrRaceIds.TERRAN;
                table.name[slot]     = getPlayerName(humans);
                humans++;
            }
        }

        if (humans < humanCount) {
            throw Exceptions.newIllegalArgumentException("The map has {0} start slots for {1} humans.", humans, humanCount);
        }

        table.tileset = scenario.getTileset();

        return table;
    }


    private final long @NotNull [] clock;
    private final @Nullable SimulatedLockstepNetwork network;
    private final @NotNull List<@NotNull Peer> peers;

    private @Nullable FrameAction frameAction;
    private @Nullable StepAction stepAction;

    /**
     * Creates a {@link SessionMapGameScenario} instance without peers.
     *
     * @param clock   the clock of the in-memory network's waiting in milliseconds, its only element
     * @param network the simulated network of the peers, or {@code null} for an in-memory network
     */
    private SessionMapGameScenario(long @NotNull [] clock, @Nullable SimulatedLockstepNetwork network) {
        this.clock   = clock;
        this.network = network;
        this.peers   = new ArrayList<>();

        this.frameAction = null;
        this.stepAction  = null;
    }

    /**
     * @return the number of peers, one per human player
     */
    public int getPeerCount() {
        return this.peers.size();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's live game, which takes the commands of its local player
     */
    public @NotNull LiveGame getLiveGame(int peer) {
        return this.peers.get(peer).live;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's game
     */
    public @NotNull Game getGame(int peer) {
        return this.peers.get(peer).runtime.getGame();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's runtime
     */
    public @NotNull ReplayRuntime getRuntime(int peer) {
        return this.peers.get(peer).runtime;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the frame timing of the peer's game, which holds its turn-wait budget
     */
    public @NotNull GameSpeed getFrameTiming(int peer) {
        return this.peers.get(peer).runtime.getFrameTiming();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's network session
     */
    public @NotNull RollbackSession getSession(int peer) {
        return this.peers.get(peer).session;
    }

    /**
     * @return the simulated network of the peers
     * @throws IllegalStateException if the peers play over an in-memory network
     */
    public @NotNull SimulatedLockstepNetwork getNetwork() {
        SimulatedLockstepNetwork current = this.network;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The peers play over an in-memory network.");
        }

        return current;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the shared state hash after each tick the peer ran, by tick from the first game loop
     */
    public @NotNull List<@NotNull Long> getSharedHashes(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).sharedHashes);
    }

    /**
     * @param peer the peer's index in execution order
     * @return the game's turn count ({@link Game#getTurnCount()}) after each tick the peer ran, by tick from the first game loop
     */
    public @NotNull List<@NotNull Integer> getTurnCounts(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).turnCounts);
    }

    /**
     * @param peer the peer's index in execution order
     * @return the shared state hash of each hash tick the peer's session confirmed, in tick order: of every tick for the sessions of fixed choices
     */
    public @NotNull List<@NotNull Long> getConfirmedHashes(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).confirmedHashes);
    }

    /**
     * @param peer the peer's index in execution order
     * @return {@code true} once the peer's game ended or its local player left the session, {@code false} otherwise
     */
    public boolean isEnded(int peer) {
        return this.peers.get(peer).ended;
    }

    /**
     * Sets the action of a test before the first game loop of each frame a peer reaches.
     *
     * @param frameAction the action, or {@code null} for none
     */
    public void setFrameAction(@Nullable FrameAction frameAction) {
        this.frameAction = frameAction;
    }

    /**
     * Sets the action of a test before every game loop of a peer.
     *
     * @param stepAction the action, or {@code null} for none
     */
    public void setStepAction(@Nullable StepAction stepAction) {
        this.stepAction = stepAction;
    }

    /**
     * Makes a peer stop or resume its game loops; a silent peer sends nothing.
     *
     * @param peer   the peer's index in execution order
     * @param silent whether the peer stops
     */
    public void setSilent(int peer, boolean silent) {
        this.peers.get(peer).silent = silent;
    }


    /**
     * Makes a peer silent ({@link #setSilent}) and disconnects it from the simulated network.
     *
     * @param peer the peer's index in execution order
     * @throws IllegalStateException if the peers play over an in-memory network
     */
    public void disconnect(int peer) {
        SimulatedLockstepNetwork current = this.getNetwork();

        this.setSilent(peer, true);
        current.disconnect(current.getPeers().get(peer));
    }

    /**
     * Moves the clock of the network's waiting forward; a simulated network then polls its transports.
     *
     * @param millis the milliseconds
     */
    public void advanceClock(long millis) {
        SimulatedLockstepNetwork current = this.network;

        if (current != null) {
            current.advance(millis);
        } else {
            this.clock[0] += millis;
        }
    }

    /**
     * Runs one game loop of a peer if its session may run the next tick: the frame action at a frame past those the peer reached
     * ({@link #setFrameAction}), the step action ({@link #setStepAction}), the live game's exchange, then the runtime's game loop and the play
     * step of the tick effects, after which the peer keeps the shared state hash of a tick that ran.
     *
     * @param peer the peer's index in execution order
     * @return {@code true} if a tick ran, {@code false} otherwise (the session waits, or the peer's game ended)
     * @throws IllegalStateException if the peer's game failed
     */
    public boolean step(int peer) {
        Peer current = this.peers.get(peer);
        Game game = current.runtime.getGame();
        FrameAction action = this.frameAction;
        StepAction stepAction = this.stepAction;
        int frame = game.getCurrentFrame();

        if (action != null && !current.ended && frame > current.lastFrame) {
            current.lastFrame = frame;

            action.onFrame(peer, frame);
        }

        if (stepAction != null && !current.ended) {
            stepAction.beforeStep(peer);
        }

        if (current.ended || !current.live.exchangeTurn(game.getCurrentFrame())) {
            current.ended = true;

            return false;
        }

        game.getInterfaceLink().getMessageLines().expire(game.getCurrentFrame() * GameSpeed.FASTEST_DURATION);

        boolean ran = current.runtime.step(GameSpeed.FASTEST_DURATION);

        current.live.updateOutcome(game);

        if (current.runtime.getFailure() != null) {
            throw Exceptions.newIllegalStateException("The game of peer {0} failed: {1}", peer, current.runtime.getFailure());
        }

        current.runtime.getSimulation().getEffects().play();

        if (!ran) {
            current.ended = game.getEnd() != null;

            return false;
        }

        current.sharedHashes.add(game.getEngineGame().computeSharedStateHash());
        current.turnCounts.add(game.getTurnCount());

        return true;
    }

    /**
     * Runs game loops until every running peer that is not silent ran the given number of ticks: in each round peer {@code p} tries
     * {@code p + 1} loops, and the clock of a simulated network moves after each round.
     *
     * @param ticks the ticks every such peer has run at the end, counted from the first game loop
     * @throws IllegalStateException if a peer's game failed, or the peers did not get there within the scenario's rounds
     */
    public void runTicks(int ticks) {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            for (int index = 0; index < this.peers.size(); index++) {
                Peer peer = this.peers.get(index);

                for (int attempt = 0; attempt <= index && !peer.silent && !peer.ended && peer.sharedHashes.size() < ticks; attempt++) {
                    this.step(index);
                }

                done &= peer.silent || peer.ended || peer.sharedHashes.size() >= ticks;
            }

            if (done) {
                return;
            }

            this.advanceRound();
        }

        throw Exceptions.newIllegalStateException("The peers did not run {0} ticks within {1} rounds.", ticks, MAXIMUM_ROUNDS);
    }

    /**
     * Checks that every peer ran as many ticks as the first peer and ended them alike: the same shared state hash, the same history and replay
     * up to the frames every peer confirmed, and no desync of its session.
     *
     * @throws IOException if a written replay cannot be read
     */
    public void assertSameEnd() throws IOException {
        Peer first = this.peers.getFirst();
        long frames = first.runtime.getGame().getCurrentFrame();

        for (Peer peer : this.peers) {
            frames = Math.min(frames, ReplayFile.parse(peer.live.writeReplay(frames, 0)).getHeader().getFrames());
        }

        for (int index = 0; index < this.peers.size(); index++) {
            Peer peer = this.peers.get(index);

            Assertions.assertEquals(first.sharedHashes.size(), peer.sharedHashes.size(), "peer " + index);
            Assertions.assertEquals(first.sharedHashes.getLast(), peer.sharedHashes.getLast(), "peer " + index);
            Assertions.assertEquals(describe(first.live), describe(peer.live), "peer " + index);
            Assertions.assertArrayEquals(first.live.writeReplay(frames, 0), peer.live.writeReplay(frames, 0), "peer " + index);
            Assertions.assertEquals(0, peer.live.getSyncMismatches(), "peer " + index);
        }
    }

    /**
     * Runs game loops in rounds until every running peer that is not silent ran the given number of ticks: each round first runs an action
     * with the round's index, then peer {@code p} tries {@code p + 1} loops, also once it ran the ticks, and the clock of a simulated network
     * moves after each round.
     *
     * @param ticks       the ticks every such peer has run at least at the end, counted from the first game loop
     * @param beforeRound the action before each round, given the round's index
     * @throws IllegalStateException if a peer's game failed, or the peers did not get there within the scenario's rounds
     */
    public void runAhead(int ticks, @NotNull IntConsumer beforeRound) {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            beforeRound.accept(round);

            for (int index = 0; index < this.peers.size(); index++) {
                Peer peer = this.peers.get(index);

                for (int attempt = 0; attempt <= index && !peer.silent && !peer.ended; attempt++) {
                    this.step(index);
                }

                done &= peer.silent || peer.ended || peer.sharedHashes.size() >= ticks;
            }

            if (done) {
                return;
            }

            this.advanceRound();
        }

        throw Exceptions.newIllegalStateException("The peers did not run {0} ticks within {1} rounds.", ticks, MAXIMUM_ROUNDS);
    }

    /**
     * Brings every running peer that is not silent up to date without a new tick ({@link RollbackSession#update}) until its session settled:
     * every tick it ran is confirmed and ran with its confirmed inputs. Then every peer that is not silent runs again the local writes of its
     * game plugins that a rollback left pending, as before its next tick, and plays the tick effects.
     *
     * @throws IllegalStateException if the sessions did not settle within the scenario's rounds
     */
    public void settle() {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            for (Peer peer : this.peers) {
                if (!peer.silent && !peer.ended && !peer.session.isSettled()) {
                    peer.session.update();
                    done &= peer.session.isSettled();
                }
            }

            if (done) {
                this.catchUp();

                return;
            }

            this.advanceRound();
        }

        throw Exceptions.newIllegalStateException("The sessions did not settle within {0} rounds.", MAXIMUM_ROUNDS);
    }


    /**
     * Makes every peer that is not silent run again the pending local writes of its game, as before its next tick, and play the tick effects.
     */
    private void catchUp() {
        for (Peer peer : this.peers) {
            if (!peer.silent) {
                LocalActionJournal actions = peer.runtime.getGame().getEngineGame().getLocalActions();

                if (actions.getPendingCount() > 0) {
                    actions.run(() -> {
                    });
                }

                peer.runtime.getSimulation().getEffects().play();
            }
        }
    }

    /**
     * Moves the clock of a simulated network by one round; an in-memory network's clock stays.
     */
    private void advanceRound() {
        SimulatedLockstepNetwork current = this.network;

        if (current != null) {
            current.advance(ROUND_MILLIS);
        }
    }

    /**
     * Starts one peer per human of a melee game: its live game attached to a session over its transport, and its runtime.
     *
     * @throws IOException if the map cannot be read or a game cannot start
     */
    private void addPeers(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds, int seed, @NotNull String gameName,
                          @NotNull List<@NotNull LockstepPeer> peers, @NotNull Function<@NotNull LockstepPeer, @NotNull TickInputTransport> transports,
                          @NotNull SessionRules rules, @NotNull List<@NotNull DelayPolicy> policies, @NotNull PeerSetup peerSetup) throws IOException {
        MpqArchive mapArchive = MpqArchive.open(mapPath);
        byte[] mapData = mapArchive.readFile(ChkFile.ARCHIVE_ENTRY);
        LobbyResolution.Table table = createTable(ChkFile.parseTolerant(mapData), playerIds.length);
        Map<LockstepPeer, Integer> ids = new IdentityHashMap<>();

        for (int index = 0; index < playerIds.length; index++) {
            ids.put(peers.get(index), playerIds[index]);
        }

        for (int index = 0; index < playerIds.length; index++) {
            MeleeGameSetup setup = MeleeGameSetup.createNetwork(mapData, getPlayerName(0), table, MELEE_OPTIONS, GameTemplate.MELEE,
                                                                GameSpeed.FASTEST, true);

            setup.setMapArchive(mapArchive);
            setup.setNetworkGameInformation(gameName, TURNS_PER_SECOND);

            LiveGame live = new LiveGame(setup, seed, playerIds[index]);
            NativePeerIds peerIds = new NativePeerIds(ids, peers.get(index));
            PeerSession peerSession = new PeerSession();

            live.attachSession(peerSession, peerSession, peerIds);

            ReplayRuntime runtime = startRuntime(gameData, live, mapPath, peerSession, index, peerSetup);
            ScrSessionLoop loop = new ScrSessionLoop(live, runtime, peerIds);

            peerSession.session = new RollbackSession(runtime.getSimulation(), loop, transports.apply(peers.get(index)),
                                                      Objects.requireNonNull(runtime.getCommandTypes()),
                                                      createRoster(live, runtime.getGame(), peers, ids, peers.get(index)),
                                                      rules, policies.get(index), InputPrediction.NO_COMMANDS,
                                                      live::onSessionDesync, loop);

            runtime.getSimulation().setRecorder(loop);
            this.peers.add(new Peer(live, runtime, peerSession.session));
        }
    }
}
