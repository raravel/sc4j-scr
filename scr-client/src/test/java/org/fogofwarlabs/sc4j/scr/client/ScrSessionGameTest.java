package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.LanReferenceGame;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Plays SC:R games from the room to the end as headless {@link ClientSession}s on {@link EngineRoomClient}s over a lossy in-memory network
 * and checks that every machine, the native {@link LanReferenceGame} and the replay run the same commands with the same shared state hashes,
 * that chat and a leaving machine reach the others, and that a session game paces its frames by its speed table, one untimed frame per pass.
 */
@RequiresInstallation
final class ScrSessionGameTest {
    private static final @NotNull String MELEE_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String MELEE_MAP_NAME = "Blood Bath";
    private static final @NotNull String USE_MAP_SETTINGS_MAP_NAME = "zergling";
    private static final @NotNull String ROOM_NAME = "session game";
    private static final @NotNull String PLAYER_NAME_PREFIX = "player";

    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull SessionIdentity IDENTITY = SessionIdentity.of("0.1", "scr", SemanticVersion.parse("1.0.0"),
                                                                                new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);
    private static final int MAXIMUM_DELAY = 8;
    private static final int MAXIMUM_ROLLBACK_TICKS = 8;
    private static final int HASH_INTERVAL = 8;
    private static final @NotNull SessionRules RULES = SessionRules.tickStamped(MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY),
                                                                                MAXIMUM_ROLLBACK_TICKS, HASH_INTERVAL);
    private static final int SEED = 0x5EED;

    private static final long LATENCY_MILLIS = 10L;
    private static final long JITTER_MILLIS = 15L;
    private static final int LOSS_PERCENT = 5;
    private static final long LINK_SEED = 0x11AL;

    private static final long LOBBY_ROUND_MILLIS = 5L;
    private static final long FRAME_MILLIS = GameSpeed.FASTEST_DURATION;
    private static final int ROUND_LIMIT = 50_000;

    private static final long PACING_PASS_MILLIS = 10L;
    private static final int PACING_PASSES = 840;
    private static final int WRITTEN_DURATION = 2 * GameSpeed.FASTEST_DURATION;
    private static final long NO_TABLE_WRITE_FRAME = -1L;
    private static final int PACING_MINIMUM_PERCENT = 75;
    private static final int UNTIMED_MINIMUM_PERCENT = 50;
    private static final long PERCENT = 100L;

    private static final int FRAMES = 240;
    private static final int FIRST_MOVE_FRAME = 30;
    private static final int SECOND_MOVE_FRAME = 150;
    private static final int CHAT_FRAME = 60;
    private static final int LEAVE_FRAME = 200;
    private static final int MOVES = 2;
    private static final int COMMANDS_PER_MOVE = 2;

    private static final int SELECTION_LIMIT = 12;
    private static final int RIGHT_CLICK_SIZE = 11;
    private static final int MOVE_ORIGIN = 1000;
    private static final int MOVE_PLAYER_SPACING = 100;

    private static final @NotNull String CHAT_TEXT = "session chat";
    private static final int LEAVE_REASON_BYTE = 3;
    /**
     * The frames between a native LAN client's submission of a command and the frame that runs it: the turns it keeps in transit, a turn step
     * every frame.
     */
    private static final int LAN_COMMAND_DELAY = 3;
    private static final @NotNull String REPLAY_FILE_NAME = "session.rep";

    /**
     * Lists no games and opens no sockets: the test joins the host's room directly.
     */
    private static final class TestProvider implements NetworkProvider {
        @Override
        public @NotNull List<ListedGame> getGames() {
            return List.of();
        }

        @Override
        public @Nullable ListedGame getConnectedGame() {
            return null;
        }

        @Override
        public ProviderSession.@Nullable JoinState getConnectionFailure() {
            return null;
        }

        @Override
        public boolean isReadyToStart() {
            return true;
        }

        @Override
        public @Nullable LinkFailure getFailure() {
            return null;
        }

        @Override
        public void setPresence(@NotNull LanRecord record) {
        }

        @Override
        public void setGame(@NotNull LanRecord record, int port) {
        }

        @Override
        public void withdraw(@NotNull String name) {
        }

        @Override
        public @NotNull GameProxySocket openGameSocket(int port) throws IOException {
            throw Exceptions.newIOException("The test network opens no game socket on the port {0}.", port);
        }

        @Override
        public void connect(@NotNull ListedGame game) {
        }

        @Override
        public void update() {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Shows a local network as a network that authenticates its datagrams itself, as Beacon.Link does: the room's start then carries no room
     * key.
     */
    private static final class AuthenticatedNetwork implements GameNetwork<InetSocketAddress> {
        private final @NotNull LanNetwork network;

        private AuthenticatedNetwork(@NotNull LanNetwork network) {
            this.network = network;
        }

        @Override
        public @NotNull InetSocketAddress getLocalAddress() {
            return this.network.getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<InetSocketAddress> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<InetSocketAddress> getReachability() {
            return this.network.getReachability();
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.network.getMaximumDatagramLength();
        }

        @Override
        public boolean isAuthenticated() {
            return true;
        }

        @Override
        public @NotNull DatagramLink<InetSocketAddress> openPort(int port) {
            return this.network.openPort(port);
        }

        @Override
        public void poll() {
            this.network.poll();
        }

        @Override
        public void close() {
            this.network.close();
        }
    }

    /**
     * Holds a room a {@link DirectRoomDirectory} publishes, which nobody lists.
     */
    private static final class UnlistedRoom implements PublishedRoom {
        private @NotNull RoomDescription description;
        private boolean withdrawn;

        private UnlistedRoom(@NotNull RoomDescription description) {
            this.description = description;
            this.withdrawn   = false;
        }

        @Override
        public @NotNull RoomDescription getDescription() {
            return this.description;
        }

        @Override
        public boolean isWithdrawn() {
            return this.withdrawn;
        }

        @Override
        public void update(@NotNull RoomDescription description) {
            this.description = description;
        }

        @Override
        public void withdraw() {
            this.withdrawn = true;
        }
    }

    /**
     * Publishes a room nowhere and joins a room at its host's address.
     */
    private static final class DirectRoomDirectory implements RoomDirectory<InetSocketAddress> {
        @Override
        public @NotNull PublishedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
            return new UnlistedRoom(description);
        }

        @Override
        public @NotNull RoomSearch<InetSocketAddress> search() {
            throw Exceptions.newUnsupportedOperationException("The test directory searches no rooms.");
        }

        @Override
        public @NotNull RoomJoin<InetSocketAddress> join(@NotNull FoundRoom<InetSocketAddress> room, @NotNull String password) {
            return RoomJoin.direct(room.getHost(), password);
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds the rooms of one machine's network: its network, a direct directory and the room at a listed game's address.
     */
    private static final class TestRoomNetwork implements EngineRoomClient.RoomNetwork<InetSocketAddress> {
        private final @NotNull GameNetwork<InetSocketAddress> network;

        private TestRoomNetwork(@NotNull GameNetwork<InetSocketAddress> network) {
            this.network = network;
        }

        @Override
        public @NotNull GameNetwork<InetSocketAddress> getNetwork() {
            return this.network;
        }

        @Override
        public @NotNull RoomDirectory<InetSocketAddress> openDirectory() {
            return new DirectRoomDirectory();
        }

        @Override
        public @NotNull FoundRoom<InetSocketAddress> findRoom(@NotNull ListedGame game) {
            GameInformation information = game.getInformation();

            return new FoundRoom<>(game.getAddress(), game.getRevision(),
                                   new RoomDescription(information.getName(), information.getMapName(), 1, PlayerTable.PLAYABLE_PLAYER_SLOTS));
        }

        @Override
        public @NotNull String getPassword() {
            return "";
        }

        @Override
        public boolean isClosed() {
            return false;
        }
    }

    /**
     * One machine: its network, its room client and, once the room's game started, its game session with the shared state hash of each frame it
     * ran.
     */
    private static final class Machine {
        private final @NotNull String name;
        private final @NotNull LanNetwork network;
        private final @NotNull EngineRoomClient<InetSocketAddress> client;

        private @Nullable ClientSession session;
        private @Nullable NativePeerIds peerIds;
        private @Nullable ScrRoomResolution resolution;

        private final @NotNull Map<@NotNull Long, @NotNull Long> sharedHashes;
        private final @NotNull Set<@NotNull Long> commandedFrames;
        private final @NotNull List<@NotNull Integer> chatSenders;

        private long leaveMillis;
        private long closeMillis;

        private Machine(@NotNull String name, @NotNull LanNetwork network, @NotNull EngineRoomClient<InetSocketAddress> client) {
            this.name    = name;
            this.network = network;
            this.client  = client;

            this.session    = null;
            this.peerIds    = null;
            this.resolution = null;

            this.sharedHashes    = new HashMap<>();
            this.commandedFrames = new HashSet<>();
            this.chatSenders     = new ArrayList<>();

            this.leaveMillis = -1L;
            this.closeMillis = -1L;
        }

        private @NotNull ClientSession requireSession() {
            ClientSession current = this.session;

            Assertions.assertNotNull(current, this.name + " has a game");

            return current;
        }

        private @NotNull LiveGame requireLive() {
            LiveGame live = this.requireSession().getLiveGame();

            Assertions.assertNotNull(live);

            return live;
        }

        private @NotNull NativePeerIds requirePeerIds() {
            NativePeerIds current = this.peerIds;

            Assertions.assertNotNull(current);

            return current;
        }

        private long getFrame() {
            return this.requireSession().getGame().getCurrentFrame();
        }

        private boolean hasStart() {
            NetworkGame<InetSocketAddress> game = this.client.getNetworkGame();

            return game != null && game.getStart() != null && game.getStartBarrier() != null;
        }

        private boolean isLeft() {
            return this.leaveMillis >= 0L;
        }

        /**
         * Selects the local player's workers and orders them to a point.
         *
         * @param targetX the horizontal map position of the point
         * @param targetY the vertical map position of the point
         */
        private void moveWorkers(int targetX, int targetY) {
            Game game = this.requireSession().getGame();
            LiveGame live = this.requireLive();
            UnitPool pool = game.getUnitSystem().getUnitPool();
            List<Integer> handles = new ArrayList<>();

            Assertions.assertNotNull(pool);

            for (int index = pool.getFirstCreatedIndex(true);
                 index != 0 && handles.size() < SELECTION_LIMIT;
                 index = pool.getNextCreatedIndex(index)) {
                Unit unit = pool.getUnit(index);
                int type = unit.getUnitId();

                if (unit.getOwnerIndex() == live.getLocalPlayer() &&
                    (type == ScrUnitIds.TERRAN_SCV || type == ScrUnitIds.ZERG_DRONE || type == ScrUnitIds.PROTOSS_PROBE)) {
                    handles.add(pool.getHandle(index));
                }
            }

            Assertions.assertFalse(handles.isEmpty(), this.name + " has workers");

            ByteBuffer select = ByteBuffer.allocate(Byte.BYTES + Integer.BYTES * handles.size()).order(ByteOrder.LITTLE_ENDIAN);

            select.put((byte) handles.size());

            for (int handle : handles) {
                select.putInt(handle);
            }

            Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, select.array()));

            ByteBuffer order = ByteBuffer.allocate(RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

            order.putShort((short) targetX).putShort((short) targetY).putInt(0).putShort((short) ScrUnitIds.NONE).put((byte) 0);

            Assertions.assertTrue(live.submit(ReplayCommandIds.RIGHT_CLICK_121, order.array()));
        }
    }


    private final @NotNull InMemoryDatagramNetwork memory;
    private final @NotNull List<@NotNull Machine> machines;
    private long millis;

    private @Nullable ScrInstallation installation;
    private @NotNull LogLevel previousLevel;

    ScrSessionGameTest() {
        this.memory   = new InMemoryDatagramNetwork();
        this.machines = new ArrayList<>();
        this.millis   = 0L;

        this.installation  = null;
        this.previousLevel = Logging.getLevel();
    }

    @BeforeEach
    void setUp() throws IOException {
        this.installation  = ScrInstallation.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
        this.previousLevel = Logging.getLevel();

        Logging.setLevel(LogLevel.INFO);
    }

    @AfterEach
    void tearDown() {
        Logging.setLevel(this.previousLevel);
        this.leaveGames();

        for (Machine machine : this.machines) {
            ClientSession session = machine.session;

            if (session != null) {
                session.close();
            }

            machine.client.close();
            machine.network.close();
        }

        if (this.installation != null) {
            this.installation.close();
        }
    }

    @Test
    void two_players_play_a_melee_game_from_the_room_alike(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        this.openRoom(folder, mapPath, MELEE_MAP_NAME, RoomGameOptions.MELEE, 2);
        this.startGames();
        this.play(null);
        this.assertSameGame(2);
        this.assertChat();
    }

    @Test
    void a_melee_game_plays_as_the_native_lan_game_of_its_commands_and_its_replay_plays_back_alike(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        this.openRoom(folder, mapPath, MELEE_MAP_NAME, RoomGameOptions.MELEE, 2);
        this.startGames();
        this.play(null);
        this.assertSameGame(2);

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            LanReferenceGame reference = this.playLanReference(gameData, mapPath);

            for (int index = 0; index < this.machines.size(); index++) {
                Machine machine = this.machines.get(index);
                String name = machine.name + " and its LAN game";

                assertSameCommands(machine.requireLive().getHistory(), reference.getHistory(index), name);
                assertSameFrames(machine.sharedHashes, reference.getSharedHashes(index), name);
                Assertions.assertEquals(machine.requireSession().getGame().getEnd(), reference.getGame(index).getEnd(), name);
            }
        }

        Machine host = this.machines.getFirst();
        Path replay = folder.resolve(REPLAY_FILE_NAME);

        host.requireSession().saveReplay(replay);
        assertSameFrames(host.sharedHashes, this.playBack(replay), host.name + " and its replay");
    }

    @Test
    void four_players_play_alike_and_a_leaving_player_answers_until_its_departure_is_taken(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        this.openRoom(folder, mapPath, MELEE_MAP_NAME, RoomGameOptions.MELEE, 4);
        this.startGames();

        Machine leaver = this.machines.getLast();

        this.play(leaver);

        ClientSession leaverSession = leaver.requireSession();

        Assertions.assertEquals(GameEnd.LEFT_NETWORK, leaverSession.getEnd());
        Assertions.assertTrue(leaverSession.isNetworkGameClosed(), "the leaver's network game closed");
        Assertions.assertTrue(leaver.closeMillis - leaver.leaveMillis < NetworkGame.DEPARTURE_MILLIS,
                              "the others took the departure before the departure time passed");

        int leaverId = leaver.requirePeerIds().getLocalPlayerId();

        for (Machine machine : this.machines.subList(0, this.machines.size() - 1)) {
            ReplayCommand leave = this.findLeaveGame(machine.requireLive(), leaverId);

            Assertions.assertEquals(LEAVE_REASON_BYTE, Byte.toUnsignedInt(leave.getPayload()[0]), machine.name);
            Assertions.assertFalse(machine.requireSession().isNetworkGameClosed(), machine.name + " plays on");
        }

        this.assertSameGame(4);
        this.assertChat();
    }

    @Test
    void a_session_game_runs_its_frames_at_the_frame_duration_of_its_speed_table_through_its_network_game(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        this.openRoom(folder, mapPath, MELEE_MAP_NAME, RoomGameOptions.MELEE, 2);
        this.startGames();

        int[] frames = this.runSessionPasses(NO_TABLE_WRITE_FRAME, WRITTEN_DURATION, new int[this.machines.size()]);
        long[] noEarlierFrames = new long[frames.length];

        this.assertPacing(frames, noEarlierFrames, GameSpeed.FASTEST_DURATION);

        // Every machine writes the Fastest entry of its duration table before the same frame, as an EUD write of the trigger step would.
        long writeFrame = this.machines.stream().mapToLong(Machine::getFrame).max().orElseThrow() + 1L;
        int[] slowerFrames = this.runSessionPasses(writeFrame, WRITTEN_DURATION, new int[this.machines.size()]);
        long[] fastestFrames = new long[frames.length];

        for (int index = 0; index < frames.length; index++) {
            fastestFrames[index] = writeFrame - frames[index];
        }

        this.assertPacing(slowerFrames, fastestFrames, WRITTEN_DURATION);
        this.assertSameHashes();
    }

    @Test
    void a_session_game_runs_a_frame_without_duration_at_once_one_per_pass_of_the_client_loop(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        this.openRoom(folder, mapPath, MELEE_MAP_NAME, RoomGameOptions.MELEE, 2);
        this.startGames();

        // Every machine writes 0 to the Fastest entry of its duration table before the same frame, as an EUD write of the trigger step would.
        long writeFrame = this.machines.stream().mapToLong(Machine::getFrame).max().orElseThrow() + 1L;
        int[] mostPerPass = new int[this.machines.size()];

        this.runSessionPasses(writeFrame, 0, mostPerPass);

        int[] mostUntimedPerPass = new int[this.machines.size()];
        int[] frames = this.runSessionPasses(NO_TABLE_WRITE_FRAME, 0, mostUntimedPerPass);

        for (int index = 0; index < this.machines.size(); index++) {
            Machine machine = this.machines.get(index);
            ClientSession session = machine.requireSession();

            Assertions.assertEquals(0, session.getFrameDuration(), machine.name);
            Assertions.assertEquals(GameSpeed.UNTIMED_LIVE_FRAMES_PER_PASS, mostUntimedPerPass[index],
                                    machine.name + " runs one untimed frame a pass");
            Assertions.assertTrue(frames[index] >= PACING_PASSES * UNTIMED_MINIMUM_PERCENT / PERCENT,
                                  machine.name + ": " + frames[index] + " frames in " + PACING_PASSES + " passes");
        }

        this.assertSameHashes();
    }

    @Test
    void two_players_pass_the_ready_room_and_play_a_use_map_settings_game_alike(@TempDir @NotNull Path folder) throws IOException {
        Path mapPath = GameTestResources.getPath(GameTestResources.MAP_ZERGLING_BLOOD);

        this.openRoom(folder, mapPath, USE_MAP_SETTINGS_MAP_NAME, RoomGameOptions.USE_MAP_SETTINGS, 2);

        for (Machine machine : this.machines) {
            Assertions.assertTrue(machine.client.isUseMapSettings());
            machine.client.beginBriefing();
            machine.client.readyBriefing();
        }

        boolean[] passed = new boolean[this.machines.size()];

        this.runUntil(() -> {
            boolean all = true;

            for (int index = 0; index < passed.length; index++) {
                passed[index] |= this.machines.get(index).client.updateBriefing();
                all &= passed[index];
            }

            return all;
        }, "every player passes the ready room");

        this.startGames();
        this.runFrames();

        for (Machine machine : this.machines) {
            Assertions.assertEquals(0, machine.requireLive().getSyncMismatches(), machine.name);
        }

        this.assertSameHashes();
    }


    /**
     * Asserts that two games recorded the same commands: frame, player, type and payload.
     *
     * @param expected the commands of the first game
     * @param actual   the commands of the second game
     * @param name     the name of the compared games in failure messages
     */
    private static void assertSameCommands(@NotNull List<@NotNull ReplayCommand> expected, @NotNull List<@NotNull ReplayCommand> actual,
                                           @NotNull String name) {
        Assertions.assertEquals(expected.size(), actual.size(), name);

        for (int index = 0; index < expected.size(); index++) {
            ReplayCommand command = expected.get(index);
            ReplayCommand other = actual.get(index);

            Assertions.assertEquals(command.getFrame(), other.getFrame(), name + ", command " + index);
            Assertions.assertEquals(command.getPlayerId(), other.getPlayerId(), name + ", command " + index);
            Assertions.assertEquals(command.getTypeId(), other.getTypeId(), name + ", command " + index);
            Assertions.assertArrayEquals(command.getPayload(), other.getPayload(), name + ", command " + index);
        }
    }

    /**
     * Asserts that two games ran every frame to {@value #FRAMES} with the same shared state hash.
     *
     * @param expected the shared state hashes of the first game by frame
     * @param actual   the shared state hashes of the second game by frame
     * @param name     the name of the compared games in failure messages
     */
    private static void assertSameFrames(@NotNull Map<@NotNull Long, @NotNull Long> expected, @NotNull Map<@NotNull Long, @NotNull Long> actual,
                                         @NotNull String name) {
        for (long frame = 1L; frame <= FRAMES; frame++) {
            Long hash = expected.get(frame);

            Assertions.assertNotNull(hash, name + ": the session game ran frame " + frame);
            Assertions.assertEquals(hash, actual.get(frame), name + " at frame " + frame);
        }
    }


    /**
     * Hosts a room on a map in the first machine's map folder and lets the other machines join it and receive the map, then starts the room's
     * game.
     *
     * @param folder  the folder of the machines' map folders
     * @param mapPath the installed map
     * @param mapName the map name of the room
     * @param options the game options of the room
     * @param players the number of machines
     * @throws IOException if the map cannot be copied or read
     */
    private void openRoom(@NotNull Path folder, @NotNull Path mapPath, @NotNull String mapName, @NotNull RoomGameOptions options,
                          int players) throws IOException {
        Machine host = this.open(folder, 0);
        Path hostMap = Files.copy(mapPath, folder.resolve(host.name).resolve(mapPath.getFileName().toString()));
        ChkFile scenario = ChkFile.parseTolerant(MpqArchive.open(hostMap).readFile(ChkFile.ARCHIVE_ENTRY));

        host.client.host(ROOM_NAME, ScrRoomClient.HostedMap.read(hostMap, scenario, mapName), options, GameSpeed.FASTEST);

        GameInformation information = host.client.getGameInformation();

        Assertions.assertNotNull(information);

        ListedGame listed = new ListedGame(information, host.network.getLocalAddress(), 0L);

        for (int index = 1; index < players; index++) {
            Machine guest = this.open(folder, index);

            guest.client.join(listed);
            this.runUntil(() -> {
                EngineGameRoom room = guest.client.getRoom();

                return guest.client.getState() == ScrRoomClient.State.LOBBY && room != null && room.getTable().isMapKnown() &&
                       guest.client.getMapPath() != null;
            }, guest.name + " enters the room with its map");
        }

        EngineGameRoom hostRoom = host.client.getRoom();

        Assertions.assertNotNull(hostRoom);
        this.runUntil(((LobbyHost<?>) hostRoom.getLobby())::isReadyToStart, "the room is ready to start");
        Assertions.assertTrue(hostRoom.startGame());
        this.runUntil(() -> this.machines.stream().allMatch(Machine::hasStart), "every network game takes the start");
    }

    /**
     * Opens a machine's network with latency, jitter and loss, and its room client.
     *
     * @param folder the folder of the machines' map folders
     * @param index  the machine index
     * @return the opened machine
     * @throws IOException if the map folder cannot be created
     */
    private @NotNull Machine open(@NotNull Path folder, int index) throws IOException {
        String name = PLAYER_NAME_PREFIX + index;
        Path maps = Files.createDirectories(folder.resolve(name));
        DatagramEndpoint endpoint = this.memory.open();
        DatagramLink<InetSocketAddress> link = new DelayedDatagramLink<>(endpoint, () -> this.millis, LINK_SEED + index,
                                                                         new LinkConditions(LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
        LanNetwork network = new LanNetwork(link, endpoint.getLocalAddress());
        EngineRoomClient<InetSocketAddress> client = new EngineRoomClient<>(TestWorkUtils.getScope(), name, new TestProvider(),
                                                                            new TestRoomNetwork(new AuthenticatedNetwork(network)),
                                                                            IDENTITY, RULES, ScrNetworkGameFactory.WAITING_TIMES,
                                                                            new ScrLobbyMaps(new MapFolders(List.of(maps), maps),
                                                                                             FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH),
                                                                            () -> this.millis, () -> SEED);
        Machine machine = new Machine(name, network, client);

        this.machines.add(machine);

        return machine;
    }

    /**
     * Starts every machine's game as the client does: the setup, the seed and the native network ids of the room's resolution, a headless
     * session on the room's network game, which its start takes over.
     *
     * @throws IOException if a map or the game data cannot be read
     */
    private void startGames() throws IOException {
        ScrInstallation opened = this.installation;

        Assertions.assertNotNull(opened);

        for (Machine machine : this.machines) {
            ScrGameStartSource<InetSocketAddress> source = machine.client.getStartSource();
            Path mapPath = machine.client.getMapPath();

            Assertions.assertNotNull(source);
            Assertions.assertNotNull(mapPath);

            ScrRoomResolution resolution = source.getResolution();
            NativePeerIds peerIds = source.createPeerIds();

            Assertions.assertNotNull(resolution);

            MpqArchive mapArchive = MpqArchive.open(mapPath);
            MeleeGameSetup setup = resolution.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), peerIds.getLocalPeer(),
                                                              ScrRoomClient.DEFAULT_TURN_RATE, true);

            setup.setMapArchive(mapArchive);

            ClientSession session = ClientSession.startSession(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), opened,
                                                               mapPath, setup, resolution.getSeed(),
                                                               machine.client, peerIds, null);

            machine.session    = session;
            machine.peerIds    = peerIds;
            machine.resolution = resolution;

            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();

            Assertions.assertTrue(session.canStep(), session.getStatus());
            Assertions.assertTrue(session.isNetworkGame());
            Assertions.assertNull(machine.client.getNetworkGame(), "the game took the network game over");

            session.getGame().getInterfaceLink().getMessageLines()
                   .setChatListener((line, style, color, sender, textStart, textSource) -> machine.chatSenders.add(sender));
        }
    }

    /**
     * Runs every machine's game to {@value #FRAMES} frames without commands.
     */
    private void runFrames() {
        this.runUntil(() -> {
            boolean done = true;

            for (Machine machine : this.machines) {
                done &= machine.getFrame() >= FRAMES || this.stepFrame(machine);
            }

            return done;
        }, "every game reaches frame " + FRAMES);
    }

    /**
     * Runs every machine's game to {@value #FRAMES} frames: each player moves its workers at {@value #FIRST_MOVE_FRAME} and
     * {@value #SECOND_MOVE_FRAME}, the first machine chats at {@value #CHAT_FRAME}, and a leaving machine leaves at {@value #LEAVE_FRAME}, then
     * answers the others until its network game closed.
     *
     * @param leaver the machine that leaves, or {@code null} for none
     */
    private void play(@Nullable Machine leaver) {
        this.runUntil(() -> {
            boolean done = true;

            for (Machine machine : this.machines) {
                ClientSession session = machine.requireSession();

                if (machine.isLeft()) {
                    session.stepFrame(false);
                    session.updateNetworkGame();

                    if (machine.closeMillis < 0L && session.isNetworkGameClosed()) {
                        machine.closeMillis = this.millis;
                    }

                    done &= machine.closeMillis >= 0L;

                    continue;
                }

                long frame = machine.getFrame();

                if (frame >= FRAMES) {
                    session.updateNetworkGame();

                    continue;
                }

                if ((frame == FIRST_MOVE_FRAME || frame == SECOND_MOVE_FRAME) && machine.commandedFrames.add(frame)) {
                    machine.moveWorkers(MOVE_ORIGIN + MOVE_PLAYER_SPACING * machine.requireLive().getLocalPlayer(), MOVE_ORIGIN + (int) frame);
                }

                if (frame == CHAT_FRAME && machine == this.machines.getFirst() && machine.commandedFrames.add(frame)) {
                    session.sendNetworkChat(CHAT_TEXT, ChatPrompt.MODE_ALL);
                }

                if (frame == LEAVE_FRAME && machine == leaver) {
                    session.leaveNetwork();
                    machine.leaveMillis = this.millis;
                    done                = false;

                    continue;
                }

                done &= this.stepFrame(machine);
            }

            return done;
        }, "every game reaches frame " + FRAMES);
    }

    /**
     * Runs a machine's next frame, takes its received chat and carries out its network game's work.
     *
     * @param machine the machine
     * @return {@code true} if the game reached {@value #FRAMES} frames, {@code false} otherwise
     */
    private boolean stepFrame(@NotNull Machine machine) {
        ClientSession session = machine.requireSession();

        if (session.stepFrame(false)) {
            Game game = session.getGame();

            machine.sharedHashes.put((long) game.getCurrentFrame(), game.getEngineGame().computeSharedStateHash());
        }

        Assertions.assertTrue(session.canStep() || session.getEnd() != null, () -> machine.name + ": " + session.getStatus());

        session.receiveNetworkChat();
        session.updateNetworkGame();

        return machine.getFrame() >= FRAMES;
    }

    /**
     * Runs passes of every machine's client loop: the test's clock advances by {@value #PACING_PASS_MILLIS} ms, and each machine runs the frames
     * of its session game due after that time ({@link ClientSession#runSessionFrames}).
     *
     * @param writeFrame      the frame before which each machine writes the Fastest duration, or {@value #NO_TABLE_WRITE_FRAME} for none
     * @param writtenDuration the written duration in milliseconds
     * @param mostPerPass     receives the most frames each machine ran in one pass, in the machines' order
     * @return the frames each machine ran in {@value #PACING_PASSES} passes, in the machines' order
     */
    private int @NotNull [] runSessionPasses(long writeFrame, int writtenDuration, int @NotNull [] mostPerPass) {
        int[] frames = new int[this.machines.size()];

        for (int pass = 0; pass < PACING_PASSES; pass++) {
            this.millis += PACING_PASS_MILLIS;

            for (int index = 0; index < this.machines.size(); index++) {
                Machine machine = this.machines.get(index);
                ClientSession session = machine.requireSession();

                machine.client.update();

                int ran = session.runSessionFrames(PACING_PASS_MILLIS, false, () -> this.runSessionFrame(machine, writeFrame, writtenDuration));

                frames[index] += ran;
                mostPerPass[index] = Math.max(mostPerPass[index], ran);

                session.updateNetworkGame();
            }
        }

        return frames;
    }

    /**
     * Asserts that every machine paced its session game of {@value #PACING_PASSES} passes through its network game's pacer at a frame duration,
     * after some frames at the Fastest duration: the game's clock and the pacer hold the duration, and the frames a machine ran at it are at
     * most those due in the time left and the most time owed before the passes (the lag limit and one frame), and not fewer than
     * {@value #PACING_MINIMUM_PERCENT} percent of those due in the time left.
     *
     * @param frames        the frames each machine ran, in the machines' order
     * @param fastestFrames the frames each machine ran at the Fastest duration before the frames at the duration, in the machines' order
     * @param duration      the frame duration in milliseconds
     */
    private void assertPacing(int @NotNull [] frames, long @NotNull [] fastestFrames, int duration) {
        TickRate tickRate = TickRate.ofMilliseconds(duration);

        for (int index = 0; index < this.machines.size(); index++) {
            Machine machine = this.machines.get(index);
            ClientSession session = machine.requireSession();
            SimulationPacer pacer = session.findSessionPacer();
            long ran = frames[index] - fastestFrames[index];
            long dueFrames = (PACING_PASSES * PACING_PASS_MILLIS - fastestFrames[index] * GameSpeed.FASTEST_DURATION) / duration;
            long owedFrames = (GameSpeed.getLagLimit(GameSpeed.FASTEST) + GameSpeed.FASTEST_DURATION) / duration;

            Assertions.assertTrue(session.isSessionGame());
            Assertions.assertNull(session.getPacer(), "a session game has no replay player");
            Assertions.assertNotNull(pacer, machine.name);
            Assertions.assertEquals(duration, session.getFrameDuration(), machine.name);
            Assertions.assertEquals(tickRate, session.getGame().getEngineGame().getClock().getTickRate(), machine.name);
            Assertions.assertEquals(tickRate, pacer.getTickRate(), machine.name + " paces at the duration table's entry");
            Assertions.assertTrue(ran <= dueFrames + owedFrames && ran >= dueFrames * PACING_MINIMUM_PERCENT / PERCENT,
                                  machine.name + ": " + ran + " frames, " + dueFrames + " due at " + duration + " ms");
            Assertions.assertEquals(machine.sharedHashes.size(), machine.getFrame(), machine.name);
        }
    }

    /**
     * Runs a machine's next frame as one frame of the client's pass and keeps its shared state hash; before a frame, writes a duration to the
     * Fastest entry of the duration table.
     *
     * @param machine         the machine
     * @param writeFrame      the frame before which the duration table is written, or {@value #NO_TABLE_WRITE_FRAME} for none
     * @param writtenDuration the written duration in milliseconds
     * @return {@code true} if the frame ran, {@code false} if the pass stops
     */
    private boolean runSessionFrame(@NotNull Machine machine, long writeFrame, int writtenDuration) {
        ClientSession session = machine.requireSession();

        if (machine.getFrame() + 1L == writeFrame) {
            session.getFrameTiming().setTableDuration(GameSpeed.FASTEST, writtenDuration);
        }

        if (!session.stepFrame(false)) {
            return false;
        }

        Game game = session.getGame();

        machine.sharedHashes.put((long) game.getCurrentFrame(), game.getEngineGame().computeSharedStateHash());

        return true;
    }

    /**
     * Asserts that the machines that played on ran the same commands at the same frames, two moves of every player, with the same shared
     * state hashes and no desync.
     *
     * @param players the number of players of the game
     */
    private void assertSameGame(int players) {
        List<Machine> playing = this.machines.stream().filter(machine -> !machine.isLeft()).toList();
        List<ReplayCommand> reference = this.getMoves(playing.getFirst().requireLive());

        Assertions.assertEquals(MOVES * COMMANDS_PER_MOVE * players, reference.size(), "two moves of every player, select and order each");

        for (Machine machine : playing) {
            List<ReplayCommand> history = this.getMoves(machine.requireLive());

            Assertions.assertEquals(FRAMES, machine.getFrame(), machine.name);
            Assertions.assertEquals(reference.size(), history.size(), machine.name);

            for (int index = 0; index < history.size(); index++) {
                Assertions.assertEquals(reference.get(index).getFrame(), history.get(index).getFrame(), machine.name);
                Assertions.assertEquals(reference.get(index).getPlayerId(), history.get(index).getPlayerId(), machine.name);
                Assertions.assertEquals(reference.get(index).getTypeId(), history.get(index).getTypeId(), machine.name);
            }

            Assertions.assertEquals(0, machine.requireLive().getSyncMismatches(), machine.name);
        }

        this.assertSameHashes();
    }

    /**
     * @param live the live game
     * @return the move commands of a game's history: the selections and the orders
     */
    private @NotNull List<@NotNull ReplayCommand> getMoves(@NotNull LiveGame live) {
        return live.getHistory().stream()
                   .filter(command -> command.getTypeId() == ReplayCommandIds.SELECT_121 || command.getTypeId() == ReplayCommandIds.RIGHT_CLICK_121)
                   .toList();
    }

    /**
     * Asserts that every frame two machines ran has the same shared state hash on both.
     */
    private void assertSameHashes() {
        Map<Long, Long> reference = this.machines.getFirst().sharedHashes;

        Assertions.assertFalse(reference.isEmpty());

        for (Machine machine : this.machines) {
            int compared = 0;

            for (Map.Entry<Long, Long> entry : machine.sharedHashes.entrySet()) {
                Long expected = reference.get(entry.getKey());

                if (expected != null) {
                    Assertions.assertEquals(expected, entry.getValue(), machine.name + " at frame " + entry.getKey());
                    compared++;
                }
            }

            Assertions.assertTrue(compared > 0, machine.name);
        }
    }

    /**
     * Plays the native LAN game of the machines' setups and seed: each machine's player submits each of its recorded commands
     * {@value #LAN_COMMAND_DELAY} frames before the frame the session game ran it.
     *
     * @param gameData the installed game data
     * @param mapPath  the map of the games
     * @return the played LAN game
     * @throws IOException if the map cannot be read
     */
    private @NotNull LanReferenceGame playLanReference(@NotNull GameData gameData, @NotNull Path mapPath) throws IOException {
        List<MeleeGameSetup> setups = new ArrayList<>();
        List<List<LanReferenceGame.Command>> commands = new ArrayList<>();
        int[] playerIds = new int[this.machines.size()];
        byte[] mapData = MpqArchive.open(mapPath).readFile(ChkFile.ARCHIVE_ENTRY);
        int seed = 0;

        for (int index = 0; index < this.machines.size(); index++) {
            Machine machine = this.machines.get(index);
            ScrRoomResolution resolution = machine.resolution;
            NativePeerIds peerIds = machine.requirePeerIds();
            List<LanReferenceGame.Command> scheduled = new ArrayList<>();

            Assertions.assertNotNull(resolution);

            for (ReplayCommand command : machine.requireLive().getHistory()) {
                if (command.getPlayerId() == peerIds.getLocalPlayerId()) {
                    scheduled.add(new LanReferenceGame.Command(command.getFrame() - LAN_COMMAND_DELAY, command.getTypeId(), command.getPayload()));
                }
            }

            setups.add(resolution.createGameSetup(mapData, peerIds.getLocalPeer(), ScrRoomClient.DEFAULT_TURN_RATE, true));
            commands.add(scheduled);
            playerIds[index] = peerIds.getLocalPlayerId();
            seed             = resolution.getSeed();
        }

        return LanReferenceGame.play(gameData, mapPath, setups, seed, playerIds, commands, FRAMES);
    }

    /**
     * Plays a replay back to {@value #FRAMES} frames at its game speed.
     *
     * @param replay the replay file
     * @return the shared state hash of the game after every frame, by the frame
     * @throws IOException if the replay cannot be loaded
     */
    private @NotNull Map<@NotNull Long, @NotNull Long> playBack(@NotNull Path replay) throws IOException {
        ScrInstallation opened = this.installation;
        Map<Long, Long> hashes = new HashMap<>();

        Assertions.assertNotNull(opened);

        try (ClientSession viewer = ClientSession.load(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), opened, replay, null)) {
            viewer.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            viewer.startReplay();

            while (viewer.getGame().getCurrentFrame() < FRAMES && viewer.stepFrame(false)) {
                Game game = viewer.getGame();

                hashes.put((long) game.getCurrentFrame(), game.getEngineGame().computeSharedStateHash());
            }
        }

        return hashes;
    }

    /**
     * Asserts that the first machine's chat line reached every other machine once, from the first machine's player.
     */
    private void assertChat() {
        int sender = this.machines.getFirst().requireLive().getLocalPlayer();

        for (Machine machine : this.machines.subList(1, this.machines.size())) {
            Assertions.assertEquals(List.of(sender), machine.chatSenders, machine.name);
        }
    }

    private @NotNull ReplayCommand findLeaveGame(@NotNull LiveGame live, int playerId) {
        for (ReplayCommand command : live.getHistory()) {
            if (command.getTypeId() == ReplayCommandIds.LEAVE_GAME && command.getPlayerId() == playerId) {
                return command;
            }
        }

        return Assertions.fail("No Leave Game command of player " + playerId);
    }

    /**
     * Leaves every started game and runs the network games on the test's clock until each closed, at most the departure time and one more
     * frame: closing a session waits for its network game's departure on the network game's clock, which only the test advances.
     */
    private void leaveGames() {
        long deadline = this.millis + NetworkGame.DEPARTURE_MILLIS + FRAME_MILLIS;

        for (Machine machine : this.machines) {
            if (machine.session != null) {
                machine.session.leaveNetwork();
            }
        }

        while (this.millis <= deadline) {
            boolean closed = true;

            for (Machine machine : this.machines) {
                ClientSession session = machine.session;

                if (session != null) {
                    session.updateNetworkGame();
                    closed &= session.isNetworkGameClosed();
                }
            }

            if (closed) {
                return;
            }

            this.millis += FRAME_MILLIS;
        }
    }

    /**
     * Runs rounds until a condition holds: before the games start every room client runs its network once and the clock advances by
     * {@value #LOBBY_ROUND_MILLIS} ms, afterwards by one frame's time.
     *
     * @param condition   the condition
     * @param description the description of the condition in the failure message
     */
    private void runUntil(@NotNull BooleanSupplier condition, @NotNull String description) {
        for (int round = 0; round < ROUND_LIMIT; round++) {
            boolean playing = this.machines.stream().anyMatch(machine -> machine.session != null);

            if (condition.getAsBoolean()) {
                return;
            }

            for (Machine machine : this.machines) {
                machine.client.update();
            }

            this.millis += playing ? FRAME_MILLIS : LOBBY_ROUND_MILLIS;
        }

        Assertions.fail("Not reached in " + ROUND_LIMIT + " rounds: " + description);
    }
}
