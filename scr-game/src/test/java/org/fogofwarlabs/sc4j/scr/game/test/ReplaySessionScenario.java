package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.*;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandBlock;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayPlayback;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.*;

/**
 * Plays the commands of a replay through rollback sessions of several peers over links with mixed one-way latencies, jitter and loss
 * ({@link SimulatedLockstepNetwork}).
 * <p>
 * Every peer plays the replay back on its own game ({@link ScrReplayPlayback#createStart}), and the replay's commands reach the peers' games
 * through the sessions. The command blocks of each frame form a group; the peers own the groups in turn, each sends its groups as session
 * commands {@value #LEAD_FRAMES} frames before the replay loads them, and every peer puts each group it receives back into its replay's command
 * list. The groups the replay loads before that lead stay in every peer's replay from the start. Every session confirms the shared state hash of
 * every tick ({@link #getConfirmedHashes}), which a test compares with the hashes of the straight playback ({@link #playStraight}). Once every
 * peer is settled at the same tick ({@link #settle}), a test can compare each peer's full state hash with the straight playback's too.
 */
public final class ReplaySessionScenario implements AutoCloseable {
    /**
     * The frames before the replay loads a group at which its owner sends it.
     */
    private static final int LEAD_FRAMES = 48;

    private static final long ROUND_MILLIS = 10L;
    private static final int MAXIMUM_ROUNDS = 1_000_000;

    private static final long BASE_LATENCY_MILLIS = 10L;
    private static final long LATENCY_STEP_MILLIS = 20L;
    private static final int LATENCY_STEPS = 4;
    private static final long JITTER_MILLIS = 25L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0x0F_2026_1210L;

    private static final long RESEND_MILLIS = 40L;
    private static final @NotNull TransportTimeouts TIMEOUTS = new TransportTimeouts(RESEND_MILLIS,
                                                                                     new WaitingTimes(WaitingTimes.STANDARD_OVERDUE_MILLIS, 0L,
                                                                                                      WaitingTimes.NEVER));

    /**
     * The delay and mode of the session of each peer a scenario may have.
     */
    private static final @NotNull List<@NotNull DelayChoice> CHOICES = List.of(new DelayChoice(1, InputMode.ROLLBACK),
                                                                               new DelayChoice(2, InputMode.ROLLBACK),
                                                                               new DelayChoice(1, InputMode.ROLLBACK));
    /**
     * The rules of the sessions: rollback mode with the default limits and a state hash of every tick.
     */
    private static final @NotNull SessionRules RULES = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.ROLLBACK),
                                                                                SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, 1);
    private static final int SNAPSHOT_INTERVAL = 8;
    /**
     * The first hash tick of a session that confirmed no hash yet.
     */
    private static final int NO_TICK = -1;

    /**
     * The command id of a group.
     */
    private static final int GROUP_TYPE_ID = 0;
    private static final @NotNull GroupType GROUP_TYPE = new GroupType();

    /**
     * The command blocks of one frame of a replay, with their commands.
     */
    private static final class CommandGroup {
        private final int index;
        private final int frame;
        private final @NotNull List<@NotNull ReplayCommand> commands;

        /**
         * Creates a {@link CommandGroup} instance.
         *
         * @param index    the group's index in the replay
         * @param frame    the frame of the group's blocks
         * @param commands the group's commands in stream order
         */
        private CommandGroup(int index, int frame, @NotNull List<@NotNull ReplayCommand> commands) {
            this.index    = index;
            this.frame    = frame;
            this.commands = commands;
        }
    }

    /**
     * Carries a group as a session command: its index, its frame and its commands, each with its player, type and payload.
     */
    private static final class GroupType implements CommandType<CommandGroup> {
        /**
         * @return the id of the type in the mod's command stream, {@code 0} or more
         */
        @Override
        public int getId() {
            return GROUP_TYPE_ID;
        }

        /**
         * Reads a command from its encoded payload.
         *
         * @param input the payload of one command, positioned at its first byte
         * @return the command
         * @throws IOException if the payload is not a well-formed command of this type
         */
        @Override
        public @NotNull CommandGroup read(@NotNull CommandInput input) throws IOException {
            int index = input.readInt();
            int frame = input.readInt();
            int count = input.readUnsignedShort();
            List<ReplayCommand> commands = new ArrayList<>(count);

            for (int command = 0; command < count; command++) {
                int playerId = input.readUnsignedByte();
                int typeId = input.readUnsignedByte();
                byte[] payload = input.readBytes(input.readUnsignedShort());

                commands.add(new ReplayCommand(frame, playerId, typeId, payload));
            }

            return new CommandGroup(index, frame, commands);
        }

        /**
         * Writes the encoded payload of a command.
         *
         * @param command the command
         * @param output  the output the payload is appended to
         */
        @Override
        public void write(@NotNull CommandGroup command, @NotNull CommandOutput output) {
            output.writeInt(command.index).writeInt(command.frame).writeShort(command.commands.size());

            for (ReplayCommand replayCommand : command.commands) {
                output.writeByte(replayCommand.getPlayerId()).writeByte(replayCommand.getTypeId()).writeShort(replayCommand.getPayload().length)
                      .writeBytes(replayCommand.getPayload());
            }
        }

        /**
         * Applies a command of a player to the game.
         *
         * @param game    the game
         * @param player  the issuing player
         * @param command the command
         * @throws UnsupportedOperationException if called
         */
        @Override
        public void execute(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, @NotNull Player player, @NotNull CommandGroup command) {
            throw Exceptions.newUnsupportedOperationException("A group of replay commands is put into the replay, not executed.");
        }
    }

    /**
     * The groups of a replay: the frame and the command range of each.
     */
    private static final class Groups {
        private final int @NotNull [] frames;
        private final int @NotNull [] firstCommands;
        private final int @NotNull [] commandEnds;

        private final int firstSent;

        /**
         * Creates a {@link Groups} instance of a replay's command blocks.
         *
         * @param blocks the replay's command blocks in stream order
         */
        private Groups(@NotNull List<@NotNull ReplayCommandBlock> blocks) {
            List<int[]> groups = new ArrayList<>();

            for (ReplayCommandBlock block : blocks) {
                int end = block.getFirstCommandIndex() + block.getCommandCount();

                if (!groups.isEmpty() && groups.getLast()[0] == (int) block.getFrame()) {
                    groups.getLast()[2] = end;
                } else {
                    groups.add(new int[]{(int) block.getFrame(), block.getFirstCommandIndex(), end});
                }
            }

            int sent = 1;

            while (sent < groups.size() && groups.get(sent - 1)[0] < LEAD_FRAMES) {
                sent++;
            }

            this.frames        = new int[groups.size()];
            this.firstCommands = new int[groups.size()];
            this.commandEnds   = new int[groups.size()];

            this.firstSent = Math.min(sent, groups.size());

            for (int index = 0; index < groups.size(); index++) {
                this.frames[index]        = groups.get(index)[0];
                this.firstCommands[index] = groups.get(index)[1];
                this.commandEnds[index]   = groups.get(index)[2];
            }
        }

        private int getCount() {
            return this.frames.length;
        }

        /**
         * @param index a group's index, at least {@code 1}
         * @return the frame at whose game loop and later the replay may load the group: the frame after the previous group's
         */
        private int getLoadFrame(int index) {
            return this.frames[index - 1] + 1;
        }
    }

    /**
     * One peer: its game's playback start, its session and the confirmed hashes.
     */
    private static final class Peer {
        private final @NotNull ReplayStart start;
        private final @NotNull Game game;
        private final @NotNull ReplaySession replaySession;
        private final @NotNull List<ReplayCommand> commands;
        private final @NotNull Player player;
        private final @NotNull RollbackSession session;

        private final @NotNull List<@NotNull Long> confirmedHashes;
        private final boolean @NotNull [] placed;

        private int firstHashTick;
        private int firstMissing;
        private int nextOwned;

        /**
         * Creates a {@link Peer} instance whose own groups start at its index.
         *
         * @param start   the start of the peer's playback
         * @param replay  the peer's replay, whose command list the peer fills
         * @param groups  the replay's groups
         * @param index   the peer's index
         * @param network the network of the peers
         */
        private Peer(@NotNull ReplayStart start, @NotNull ReplayFile replay, @NotNull Groups groups, int index,
                     @NotNull SimulatedLockstepNetwork network) {
            List<LockstepPeer> peers = network.getPeers();
            List<Player> players = new ArrayList<>(peers.size());
            CommandRegistry<GroupType> types = new CommandRegistry<>(GROUP_TYPE_ID + 1);

            for (int peer = 0; peer < peers.size(); peer++) {
                players.add(start.getSimulation().getGame().getPlayer(peer));
            }

            types.register(GROUP_TYPE);

            this.start         = start;
            this.game          = start.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);
            this.replaySession = (ReplaySession) start.getInputs();
            this.commands      = replay.getCommands();
            this.player        = players.get(index);
            this.session       = new RollbackSession(start.getSimulation(), sessionInputs -> new PeerInputs(this, groups, sessionInputs),
                                                     network.getTransport(peers.get(index)), types,
                                                     SessionRoster.of(peers, players, peers.get(index)), RULES,
                                                     new FixedPolicy(CHOICES.get(index)), InputPrediction.NO_COMMANDS, null, null);

            this.confirmedHashes = new ArrayList<>();
            this.placed          = new boolean[groups.getCount()];

            this.firstHashTick = NO_TICK;
            this.firstMissing  = groups.firstSent;
            this.nextOwned     = groups.firstSent + Math.floorMod(index - groups.firstSent, peers.size());

            this.session.setSnapshotIntervalSetting(SnapshotIntervalSetting.fixed(SNAPSHOT_INTERVAL));
            this.session.getHashExchange().setHashListener((tick, hash) -> {
                if (this.firstHashTick == NO_TICK) {
                    this.firstHashTick = tick;
                }

                if (tick != this.firstHashTick + this.confirmedHashes.size()) {
                    throw Exceptions.newIllegalStateException("The session confirmed the hash of tick {0} after the hashes up to tick {1}.", tick,
                                                              this.getHashedTicks() - 1);
                }

                this.confirmedHashes.add(hash);
            });
            start.getSimulation().getEffects().setPresenting(false);

            Arrays.fill(this.placed, 0, groups.firstSent, true);

            if (groups.firstSent < groups.getCount()) {
                Collections.fill(this.commands.subList(groups.firstCommands[groups.firstSent], this.commands.size()), null);
            }
        }

        /**
         * @return the ticks up to which the session confirmed the hash of every tick from its first hash tick on
         */
        private int getHashedTicks() {
            return this.firstHashTick == NO_TICK ? 0 : this.firstHashTick + this.confirmedHashes.size();
        }

        /**
         * Sends the peer's own groups whose send frame its game reached.
         */
        private void sendGroups(@NotNull Groups groups, @NotNull ReplayFile replay, int peerCount) {
            CommandSink outgoing = this.session.getOutgoingSink();

            while (this.nextOwned < groups.getCount() && this.game.getCurrentFrame() >= groups.getLoadFrame(this.nextOwned) - LEAD_FRAMES) {
                int index = this.nextOwned;
                List<ReplayCommand> original = replay.getCommands().subList(groups.firstCommands[index], groups.commandEnds[index]);

                outgoing.submit(this.player, GROUP_TYPE, new CommandGroup(index, groups.frames[index], List.copyOf(original)));
                this.nextOwned += peerCount;
            }
        }

        /**
         * Puts a received group into the replay's command list; a group put before stays.
         */
        private void place(@NotNull Groups groups, @NotNull CommandGroup group) {
            if (this.placed[group.index]) {
                return;
            }

            for (int index = 0; index < group.commands.size(); index++) {
                this.commands.set(groups.firstCommands[group.index] + index, group.commands.get(index));
            }

            this.placed[group.index] = true;

            while (this.firstMissing < this.placed.length && this.placed[this.firstMissing]) {
                this.firstMissing++;
            }
        }
    }

    /**
     * The inputs of a peer's simulation: the session's commands put their groups into the replay, then the replay session runs the frame.
     */
    private static final class PeerInputs implements TickInputs {
        private final @NotNull Peer peer;
        private final @NotNull Groups groups;
        private final @NotNull TickInputs sessionInputs;

        private PeerInputs(@NotNull Peer peer, @NotNull Groups groups, @NotNull TickInputs sessionInputs) {
            this.peer          = peer;
            this.groups        = groups;
            this.sessionInputs = sessionInputs;
        }

        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            this.sessionInputs.prepare(game, tick);
            this.peer.replaySession.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Puts the groups of the tick's session commands into the replay, then runs the replay session's game loop.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         * @throws IllegalStateException if the replay may load a group that did not arrive
         */
        @Override
        public void submitInputs(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick, @NotNull CommandSink sink) {
            Peer target = this.peer;

            this.sessionInputs.submitInputs(game, tick, new CommandSink() {
                @Override
                public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                    target.place(PeerInputs.this.groups, (CommandGroup) command);
                }
            });

            int missing = target.firstMissing;

            if (missing < this.groups.getCount() && target.game.getCurrentFrame() + 1 >= this.groups.getLoadFrame(missing)) {
                throw Exceptions.newIllegalStateException("The group {0} of frame {1} did not arrive by frame {2}.", missing,
                                                          this.groups.frames[missing], target.game.getCurrentFrame());
            }

            target.replaySession.submitInputs(game, tick, sink);
        }
    }

    /**
     * Makes the same choice at every choice.
     */
    private static final class FixedPolicy implements DelayPolicy {
        private final @NotNull DelayChoice choice;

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
     * The state hashes of a straight playback ({@link #playStraight}), by tick: the shared state hash and the full state hash of every tick
     * that ran, each taken before the tick.
     */
    public static final class StraightHashes {
        private final @NotNull List<@NotNull Long> sharedHashes;
        private final @NotNull List<@NotNull Long> fullHashes;

        private StraightHashes(@NotNull List<@NotNull Long> sharedHashes, @NotNull List<@NotNull Long> fullHashes) {
            this.sharedHashes = sharedHashes;
            this.fullHashes   = fullHashes;
        }

        /**
         * @return the shared state hash of each tick that ran, by tick
         */
        public @NotNull List<@NotNull Long> getSharedHashes() {
            return Collections.unmodifiableList(this.sharedHashes);
        }

        /**
         * @return the full state hash of each tick that ran, by tick
         */
        public @NotNull List<@NotNull Long> getFullHashes() {
            return Collections.unmodifiableList(this.fullHashes);
        }
    }

    /**
     * Starts the peers of a replay, each at the replay's start, over a network whose links have mixed one-way latencies, jitter and loss: the
     * latency of each direction depends on both peers.
     *
     * @param gameData  the installed game data
     * @param contents  the replay file's bytes
     * @param peerCount the number of peers, {@code 2} or {@code 3}: the sessions of rollback delay {@code 1}, {@code 2} and {@code 1}
     * @return the started scenario
     * @throws IOException if the replay cannot be read or its start does not fit the game
     */
    public static @NotNull ReplaySessionScenario start(@NotNull GameData gameData, byte @NotNull [] contents, int peerCount) throws IOException {
        List<LockstepPeer> peers = new ArrayList<>(peerCount);

        for (int index = 0; index < peerCount; index++) {
            peers.add(new LockstepPeer(index));
        }

        SimulatedLockstepNetwork network = new SimulatedLockstepNetwork(peers, SessionKind.TICK_STAMPED, TIMEOUTS, LINK_SEED);

        for (int source = 0; source < peers.size(); source++) {
            for (int target = 0; target < peers.size(); target++) {
                if (source != target) {
                    long latencyMillis = BASE_LATENCY_MILLIS + LATENCY_STEP_MILLIS * ((source + 2 * target) % LATENCY_STEPS);

                    network.setConditions(peers.get(source), peers.get(target), new LinkConditions(latencyMillis, JITTER_MILLIS, LOSS_PERCENT));
                }
            }
        }

        ReplayFile original = ReplayFile.parse(contents);
        ReplaySessionScenario scenario = new ReplaySessionScenario(original, network);

        try {
            for (int index = 0; index < peers.size(); index++) {
                ReplayFile replay = ReplayFile.parse(contents);
                ReplayStart start = createStart(replay, gameData);

                scenario.peers.add(new Peer(start, replay, scenario.groups, index, network));
            }
        } catch (IOException | RuntimeException exception) {
            scenario.close();

            throw exception;
        }

        return scenario;
    }

    /**
     * Plays a replay back straight, one tick after the other, as a forward-only replay player does, and takes the shared and the full state
     * hash before every tick.
     *
     * @param gameData  the installed game data
     * @param contents  the replay file's bytes
     * @param tickLimit the most ticks to play
     * @return the state hashes of each tick that ran
     * @throws IOException if the replay cannot be read or its start does not fit the game
     */
    public static @NotNull StraightHashes playStraight(@NotNull GameData gameData, byte @NotNull [] contents, int tickLimit) throws IOException {
        List<Long> sharedHashes = new ArrayList<>();
        List<Long> fullHashes = new ArrayList<>();

        try (ReplayStart start = createStart(ReplayFile.parse(contents), gameData)) {
            Simulation simulation = start.getSimulation();

            simulation.setInputs(start.getInputs());
            simulation.getEffects().setPresenting(false);

            while (sharedHashes.size() < tickLimit && !start.getEnd().isReached(simulation.getGame(), false)) {
                sharedHashes.add(simulation.computeSharedTickHash());
                fullHashes.add(simulation.computeTickHash());
                simulation.tick();
                simulation.confirm(simulation.getTick());
            }
        }

        return new StraightHashes(sharedHashes, fullHashes);
    }

    /**
     * Creates a {@link ReplayStart} instance of a playback of a replay ({@link ScrReplayPlayback#createStart}) whose game has the local interface
     * inputs of a client, which EUD triggers may read ({@link LiveMapGameScenario#prepareInterface}), and the unit finder search counter of a process
     * of its own ({@link LiveMapGameScenario#separateSearchCounter}).
     *
     * @param replay   the replay
     * @param gameData the installed game data
     * @return the created {@link ReplayStart} instance
     * @throws IOException if the replay holds no map or its start does not fit the game
     */
    private static @NotNull ReplayStart createStart(@NotNull ReplayFile replay, @NotNull GameData gameData) throws IOException {
        byte[] mapData = replay.getMapData();

        if (mapData == null) {
            throw Exceptions.newIOException("The replay holds no map.");
        }

        ReplayStart start = new ScrReplayPlayback(replay, ChkFile.parseTolerant(mapData), gameData).createStart(Game.FACTORY);

        try {
            Game game = start.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);

            LiveMapGameScenario.prepareInterface(game);
            LiveMapGameScenario.separateSearchCounter(game);
        } catch (IOException | RuntimeException exception) {
            start.close();

            throw exception;
        }

        return start;
    }


    private final @NotNull ReplayFile original;
    private final @NotNull Groups groups;
    private final @NotNull SimulatedLockstepNetwork network;
    private final @NotNull List<@NotNull Peer> peers;

    /**
     * Creates a {@link ReplaySessionScenario} instance without peers.
     *
     * @param original the replay as read, whose commands the peers send
     * @param network  the network of the peers
     */
    private ReplaySessionScenario(@NotNull ReplayFile original, @NotNull SimulatedLockstepNetwork network) {
        this.original = original;
        this.groups   = new Groups(original.getCommandBlocks());
        this.network  = network;
        this.peers    = new ArrayList<>();
    }

    /**
     * @return the network of the peers
     */
    public @NotNull SimulatedLockstepNetwork getNetwork() {
        return this.network;
    }

    /**
     * @return the number of peers
     */
    public int getPeerCount() {
        return this.peers.size();
    }

    /**
     * @return the number of groups the peers send through their sessions
     */
    public int getSentGroupCount() {
        return this.groups.getCount() - this.groups.firstSent;
    }

    /**
     * @param peer the peer's index
     * @return the peer's session
     */
    public @NotNull RollbackSession getSession(int peer) {
        return this.peers.get(peer).session;
    }

    /**
     * @param peer the peer's index
     * @return the first tick whose shared state hash the peer's session confirmed
     */
    public int getFirstHashTick(int peer) {
        return this.peers.get(peer).firstHashTick;
    }

    /**
     * @param peer the peer's index
     * @return the shared state hash of every tick the peer's session confirmed, by tick from its first hash tick ({@link #getFirstHashTick})
     */
    public @NotNull List<@NotNull Long> getConfirmedHashes(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).confirmedHashes);
    }


    /**
     * Runs rounds until every peer's session confirmed the hashes of the ticks below the given tick: in each round peer {@code p} sends its due
     * groups and tries {@code p + 1} ticks, then the network's clock moves {@value #ROUND_MILLIS} ms. A peer that confirmed the ticks runs no
     * further tick.
     *
     * @param ticks the tick below which every peer confirmed the hashes at the end
     * @throws IllegalStateException if a peer's game failed, a group did not arrive in time, or the peers ran out of rounds
     */
    public void run(int ticks) {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            for (int index = 0; index < this.peers.size(); index++) {
                Peer peer = this.peers.get(index);

                for (int attempt = 0; attempt <= index && peer.getHashedTicks() < ticks; attempt++) {
                    peer.sendGroups(this.groups, this.original, this.peers.size());
                    peer.session.runTick();
                }

                done &= peer.getHashedTicks() >= ticks;
            }

            if (done) {
                return;
            }

            this.network.advance(ROUND_MILLIS);
        }

        throw Exceptions.newIllegalStateException("The peers did not confirm {0} ticks within {1} rounds.", ticks, MAXIMUM_ROUNDS);
    }

    /**
     * Runs rounds until every peer is settled at the same tick ({@link RollbackSession#isSettled()}): the peers first bring their games up to
     * date, then the furthest tick is the target. In each round a peer brings its game up to date and, if it is behind the target, sends its due
     * groups and runs one tick, then the network's clock moves {@value #ROUND_MILLIS} ms.
     *
     * @return the tick at which every peer is settled
     * @throws IllegalStateException if a peer's game failed or the peers did not settle within the rounds
     */
    public int settle() {
        int target = -1;

        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean current = true;
            boolean settled = true;

            for (Peer peer : this.peers) {
                if (!peer.session.update()) {
                    current = false;
                    settled = false;

                    continue;
                }

                if (target != -1 && peer.session.getTick() < target) {
                    peer.sendGroups(this.groups, this.original, this.peers.size());
                    peer.session.runTick();
                }

                settled &= peer.session.getTick() == target && peer.session.isSettled();
            }

            if (target == -1 && current) {
                for (Peer peer : this.peers) {
                    target = Math.max(target, peer.session.getTick());
                }
            } else if (settled) {
                return target;
            }

            this.network.advance(ROUND_MILLIS);
        }

        throw Exceptions.newIllegalStateException("The peers did not settle within {0} rounds.", MAXIMUM_ROUNDS);
    }


    /**
     * Closes the network and every peer's playback start.
     */
    @Override
    public void close() {
        this.network.close();

        for (Peer peer : this.peers) {
            peer.start.close();
        }
    }
}
