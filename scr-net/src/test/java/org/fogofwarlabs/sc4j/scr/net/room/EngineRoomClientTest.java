package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.AddressCodec;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDirectory;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Verifies that {@link EngineRoomClient} lists, joins, starts and runs the ready room of SC:R rooms on the engine lobby over Beacon.Link,
 * shows the latency bars of the measured round trips, gives a guest the options and the turns per second of the joined room, handles booted and lost
 * players, joins the next room of a host after their game ended, fails a join the network cannot make with the rejected state, keeps a room
 * through a transient network error, ends a room, a ready room or a join whose network game fails or whose network is closed with the network
 * failure error, and takes the waiting times and map length of the room extension.
 */
final class EngineRoomClientTest {
    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String GUEST_NAME = "guest";
    /**
     * The room name: longer than a Beacon.Link room listing takes, with characters of more than one UTF-8 byte.
     */
    private static final @NotNull String ROOM_NAME = "엔진 방 - The Long Room Name Of The Engine Room Test";
    private static final @NotNull String MAP_FILE_NAME = "melee.chk";
    /**
     * The map title: longer than a Beacon.Link room listing takes, with characters of more than one UTF-8 byte.
     */
    private static final @NotNull String MAP_TITLE = "격전의 사막 - The Long Melee Map Title Of The Test";

    /**
     * The native player ids of the host and the guest: the players in participant number order.
     */
    private static final int HOST_PLAYER_ID = 0;
    private static final int GUEST_PLAYER_ID = 1;

    private static final long PHASE_LIMIT_MILLISECONDS = 60_000L;
    private static final long POLL_PAUSE_MILLISECONDS = 1L;
    /**
     * The steps the host's ready room runs before the guest presses Start.
     */
    private static final int WAITING_STEPS = 100;

    /**
     * Drives the scenario in real time: each step advances the protocol clock to the real time, polls the nodes and sessions and updates
     * every client once.
     */
    private static final class Driver {
        private final @NotNull ClientScenario link;
        private final @NotNull List<@NotNull ScrRoomClient> clients;

        private final long realStart;
        private final long protocolStart;

        private Driver(@NotNull ClientScenario link) {
            this.link    = link;
            this.clients = new ArrayList<>();

            this.realStart     = System.nanoTime();
            this.protocolStart = link.getClock().getEpochMillis();
        }

        private void step() throws IOException {
            long target = this.protocolStart + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.realStart);

            if (target > this.link.getClock().getEpochMillis()) {
                this.link.getClock().advance(target - this.link.getClock().getEpochMillis());
            }

            this.link.pollAll();

            for (ScrRoomClient client : this.clients) {
                client.update();
            }
        }

        private void runUntil(@NotNull BooleanSupplier condition, @NotNull String description) throws IOException, InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PHASE_LIMIT_MILLISECONDS);

            while (!condition.getAsBoolean()) {
                Assertions.assertTrue(System.nanoTime() < deadline, () -> "not reached in time: " + description);
                this.step();
                Thread.sleep(POLL_PAUSE_MILLISECONDS);
            }
        }
    }

    /**
     * The ways the test network fails its polls.
     */
    private enum PollFailure {
        /**
         * The polls pass to the provider's network.
         */
        NONE,
        /**
         * The polls fail with an I/O error while the network stays open.
         */
        TRANSIENT,
        /**
         * The polls fail with an {@link IllegalStateException}.
         */
        BROKEN
    }

    /**
     * Wraps the provider's network; its poll fails as the test sets.
     */
    private static final class FailingNetwork implements GameNetwork<LinkParticipant> {
        private final @NotNull FailingRoomNetwork owner;

        private FailingNetwork(@NotNull FailingRoomNetwork owner) {
            this.owner = owner;
        }

        @Override
        public @NotNull LinkParticipant getLocalAddress() {
            return this.owner.provider.getNetwork().getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<LinkParticipant> getAddressCodec() {
            return this.owner.provider.getNetwork().getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<LinkParticipant> getReachability() {
            return this.owner.provider.getNetwork().getReachability();
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.owner.provider.getNetwork().getMaximumDatagramLength();
        }

        @Override
        public boolean isAuthenticated() {
            return this.owner.provider.getNetwork().isAuthenticated();
        }


        @Override
        public @NotNull DatagramLink<LinkParticipant> openPort(int port) {
            return this.owner.provider.getNetwork().openPort(port);
        }

        @Override
        public void poll() throws IOException {
            switch (this.owner.failure) {
                case TRANSIENT -> throw Exceptions.newIOException("The test network fails for a moment.");
                case BROKEN -> throw Exceptions.newIllegalStateException("The test network fails.");
                case NONE -> this.owner.provider.getNetwork().poll();
            }
        }

        @Override
        public void close() {
            this.owner.provider.getNetwork().close();
        }
    }

    /**
     * Holds the rooms of a Beacon.Link provider as the engine room client finds them, over a network that fails on demand.
     */
    private static final class FailingRoomNetwork implements EngineRoomClient.RoomNetwork<LinkParticipant> {
        private final @NotNull BeaconLinkProvider provider;
        private final @NotNull FailingNetwork network;

        private @NotNull PollFailure failure;

        private FailingRoomNetwork(@NotNull BeaconLinkProvider provider) {
            this.provider = provider;
            this.network  = new FailingNetwork(this);

            this.failure = PollFailure.NONE;
        }

        @Override
        public @NotNull GameNetwork<LinkParticipant> getNetwork() {
            return this.network;
        }

        @Override
        public @NotNull RoomDirectory<LinkParticipant> openDirectory() {
            return new LinkRoomDirectory(this.provider.getNetwork());
        }

        @Override
        public @Nullable FoundRoom<LinkParticipant> findRoom(@NotNull ListedGame game) {
            for (FoundRoom<LinkParticipant> room : this.provider.getRooms()) {
                if (room.getNumber() == game.getRevision() && BeaconLinkProvider.getAddress(room.getHost()).equals(game.getAddress())) {
                    return room;
                }
            }

            return null;
        }

        @Override
        public @NotNull String getPassword() {
            return this.provider.getPassword();
        }

        @Override
        public boolean isClosed() {
            return this.provider.getBeaconLinkSession().isClosed();
        }
    }

    /**
     * Opens a Beacon.Link session of an engine room tests' mod on 127.0.0.1, waits until it registers at the node and opens a room client on
     * it.
     */
    private static @NotNull EngineRoomClient<?> openClient(@NotNull ClientScenario link, @NotNull PeerSocket node, @NotNull Path folder,
                                                           @NotNull String name, @NotNull String modId) throws IOException {
        SessionIdentity identity = ClientScenario.createIdentity(ClientScenario.ENGINE_VERSION, modId, "1.0.0");
        BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));
        Path maps = Files.createDirectories(folder.resolve(name));

        link.await(() -> session.getObservedAddress() != null, "the session registers");

        ScrRoomClient client = ScrRoomClients.open(TestWorkUtils.getScope(), name, new BeaconLinkProvider(session, identity),
                                                   new MapFolders(List.of(maps), maps));

        return Assertions.assertInstanceOf(EngineRoomClient.class, client);
    }

    /**
     * Opens a Beacon.Link session of the engine room tests' mod on 127.0.0.1, waits until it registers at the node and opens the rooms of its
     * provider over a network that can be made to fail.
     */
    private static @NotNull FailingRoomNetwork openFailingNetwork(@NotNull ClientScenario link, @NotNull PeerSocket node) throws IOException {
        SessionIdentity identity = ClientScenario.createIdentity(ClientScenario.ENGINE_VERSION, ScrRoomTestExtension.ENGINE_MOD_ID, "1.0.0");
        BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));

        link.await(() -> session.getObservedAddress() != null, "the session registers");

        return new FailingRoomNetwork(new BeaconLinkProvider(session, identity));
    }

    /**
     * Hosts a room on a melee map.
     */
    private static void hostRoom(@NotNull EngineRoomClient<?> host, @NotNull Path folder) throws IOException {
        byte[] scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES,
                                                              ScrRoomTestUtils.MELEE_FORCES);
        Path mapFile = Files.write(folder.resolve(HOST_NAME).resolve(MAP_FILE_NAME), scenario);

        host.host(ROOM_NAME, ScrRoomClient.HostedMap.read(mapFile, ChkFile.parseTolerant(scenario), MAP_TITLE), RoomGameOptions.MELEE,
                  GameSpeed.FASTEST);
    }

    /**
     * Asserts the waiting times of a client's network game.
     */
    private static void assertWaitingTimes(@NotNull WaitingTimes expected, @NotNull EngineRoomClient<?> client) {
        ScrNetworkGameFactory<?> factory = client.getGameFactory();

        Assertions.assertNotNull(factory);
        Assertions.assertSame(expected, factory.getTimeouts().getWaitingTimes());
    }

    /**
     * Asserts the longest map a client's rooms receive.
     */
    private static void assertMaximumMapLength(long expected, @NotNull EngineRoomClient<?> client) {
        Assertions.assertEquals(expected, client.getMaps().getMaximumMapLength());
    }

    /**
     * Hosts a room on a melee map and lets a guest join it and receive the map, then starts the room's game.
     */
    private static void startRoom(@NotNull Driver driver, @NotNull EngineRoomClient<?> host, @NotNull EngineRoomClient<?> guest,
                                  @NotNull Path folder) throws IOException, InterruptedException {
        joinRoom(driver, host, guest, folder);

        EngineGameRoom hostRoom = host.getRoom();

        Assertions.assertNotNull(hostRoom);
        driver.runUntil(() -> ((LobbyHost<?>) hostRoom.getLobby()).isReadyToStart(), "the room is ready to start");
        Assertions.assertTrue(hostRoom.startGame());
        driver.runUntil(() -> hasStart(host) && hasStart(guest), "both network games take the start");
    }

    /**
     * Hosts a room on a melee map and lets a guest join it and receive the map.
     */
    private static void joinRoom(@NotNull Driver driver, @NotNull EngineRoomClient<?> host, @NotNull EngineRoomClient<?> guest,
                                 @NotNull Path folder) throws IOException, InterruptedException {
        hostRoom(host, folder);

        GameInformation hosted = host.getGameInformation();

        Assertions.assertNotNull(hosted);
        Assertions.assertEquals(ScrRoomRules.limitListedName(ROOM_NAME), hosted.getName());
        assertWaitingTimes(ScrNetworkGameFactory.WAITING_TIMES, host);
        driver.runUntil(() -> !guest.getGames().isEmpty(), "the guest lists the room");

        ListedGame listed = guest.getGames().getFirst();

        Assertions.assertEquals(ScrRoomRules.limitListedName(ROOM_NAME), listed.getInformation().getName());
        Assertions.assertEquals(ScrRoomRules.limitListedName(MAP_TITLE), listed.getInformation().getMapName());
        Assertions.assertEquals(GameSpeed.FASTEST, listed.getInformation().getGameSpeed());

        guest.join(listed);
        driver.runUntil(() -> {
            EngineGameRoom room = guest.getRoom();

            return guest.getState() == ScrRoomClient.State.LOBBY && room != null && room.getTable().isMapKnown();
        }, "the guest enters the room with its map");

        Assertions.assertNotNull(guest.getMapPath());
        Assertions.assertEquals(GameSpeed.FASTEST, guest.getSpeed());
        assertWaitingTimes(ScrNetworkGameFactory.WAITING_TIMES, guest);
        assertMaximumMapLength(FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH, guest);
    }

    /**
     * Leaves a network game the game thread took, answers the other machine until the departure finished and closes the game.
     */
    private static void finishGame(@NotNull Driver driver, @NotNull NetworkGame<?> game) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PHASE_LIMIT_MILLISECONDS);

        game.leave();

        while (!game.isFinished()) {
            Assertions.assertTrue(System.nanoTime() < deadline, "the departure finishes in time");
            driver.step();
            game.poll();
            Thread.sleep(POLL_PAUSE_MILLISECONDS);
        }

        game.close();
    }

    private static boolean hasStart(@NotNull EngineRoomClient<?> client) {
        NetworkGame<?> game = client.getNetworkGame();

        return game != null && game.getStart() != null && game.getStartBarrier() != null;
    }

    /**
     * Asserts that a client's start holds each member in the slot of its native player id.
     */
    private static void assertResolvedStart(@NotNull EngineRoomClient<?> client, int localPlayerId) {
        ScrGameStartSource<?> source = client.getStartSource();

        Assertions.assertNotNull(source);

        NetworkGameStart<?> start = source.getStart();
        ScrRoomResolution resolution = source.getResolution();
        NativePeerIds peerIds = source.createPeerIds();

        Assertions.assertNotNull(start);
        Assertions.assertNotNull(resolution);
        Assertions.assertEquals(localPlayerId, peerIds.getLocalPlayerId());
        Assertions.assertSame(start.getLocalPeer(), peerIds.getLocalPeer());

        MeleeGameSetup.PlayerRecord[] records = LobbyResolution.resolve(resolution.createResolutionTable(), resolution.createResolutionOptions(),
                                                                        resolution.getSeed()).getRecords();

        for (LockstepPeer peer : peerIds.getPeers()) {
            RoomMember member = start.getRoom().findMember(peer);
            RoomSlot slot = member == null ? null : start.getRoom().findSlot(member);

            Assertions.assertNotNull(slot);
            Assertions.assertEquals(peerIds.getPlayerId(peer), records[slot.getIndex()].getPlayerId());
        }
    }

    @Test
    void two_players_pass_the_room_and_its_ready_room_over_beacon_link(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);
                assertResolvedStart(host, HOST_PLAYER_ID);
                assertResolvedStart(guest, GUEST_PLAYER_ID);

                host.beginBriefing();
                guest.beginBriefing();
                host.readyBriefing();

                for (int step = 0; step < WAITING_STEPS; step++) {
                    driver.step();
                    Assertions.assertFalse(host.updateBriefing(), "the host waits for the guest's Start");
                }

                guest.readyBriefing();

                boolean[] passed = new boolean[2];

                driver.runUntil(() -> {
                    passed[0] |= host.updateBriefing();
                    passed[1] |= guest.updateBriefing();

                    return passed[0] && passed[1];
                }, "both pass the ready room");

                NetworkGame<?> taken = host.takeNetworkGame();

                Assertions.assertNull(host.getNetworkGame());
                Assertions.assertThrows(IllegalStateException.class, host::takeNetworkGame);

                taken.close();
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void get_latency_bars_should_show_the_measured_round_trip_to_each_other_member(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                Assertions.assertEquals(0, host.getLatencyBars(GUEST_PLAYER_ID), "no bars outside a room");

                joinRoom(driver, host, guest, folder);

                Assertions.assertEquals(0, host.getLatencyBars(HOST_PLAYER_ID), "no bars for the own slot");
                Assertions.assertEquals(0, guest.getLatencyBars(GUEST_PLAYER_ID), "no bars for the own slot");
                Assertions.assertEquals(0, host.getLatencyBars(PlayerTable.PLAYABLE_PLAYER_SLOTS - 1), "no bars without a member");

                // A round trip on 127.0.0.1 stays below the first threshold at the default turns per second.
                driver.runUntil(() -> host.getLatencyBars(GUEST_PLAYER_ID) == ScrRoomClient.MAXIMUM_LATENCY_BARS &&
                                      guest.getLatencyBars(HOST_PLAYER_ID) == ScrRoomClient.MAXIMUM_LATENCY_BARS,
                                "both members measure the round trip to the other");
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void get_game_information_should_give_a_guest_the_options_and_turn_rate_of_the_joined_room(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                host.setGameFlags(ScrRoomClient.ORIGINAL_LIMITS_FLAG);
                joinRoom(driver, host, guest, folder);

                GameInformation hosted = host.getGameInformation();
                GameInformation joined = guest.getGameInformation();

                Assertions.assertNotNull(hosted);
                Assertions.assertNotNull(joined);
                Assertions.assertEquals(ScrRoomClient.DEFAULT_TURN_RATE, hosted.getNetworkTurnRate());
                Assertions.assertEquals(hosted.getNetworkTurnRate(), joined.getNetworkTurnRate());
                Assertions.assertEquals(ScrRoomClient.ORIGINAL_LIMITS_FLAG, hosted.getFlags());
                Assertions.assertEquals(hosted.getFlags(), joined.getFlags());
                Assertions.assertEquals(hosted.getGameType(), joined.getGameType());
                Assertions.assertEquals(hosted.getSubtype(), joined.getSubtype());
                Assertions.assertEquals(hosted.getGameSpeed(), joined.getGameSpeed());
                Assertions.assertEquals(hosted.getName(), joined.getName());
                Assertions.assertEquals(HOST_NAME, joined.getHostName());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void the_ready_room_releases_a_player_whose_connection_is_lost(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);

                host.beginBriefing();
                guest.beginBriefing();
                host.readyBriefing();

                driver.clients.remove(guest);
                guest.getNetwork().close();
                driver.runUntil(host::updateBriefing, "the host passes the ready room without the lost guest");
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_guest_booted_from_the_room_leaves_its_network_game_and_keeps_the_booted_notice(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                joinRoom(driver, host, guest, folder);

                EngineGameRoom hostRoom = host.getRoom();
                EngineGameRoom guestRoom = guest.getRoom();

                Assertions.assertNotNull(hostRoom);
                Assertions.assertNotNull(guestRoom);
                Assertions.assertTrue(hostRoom.boot(guestRoom.getLocalPlayerSlot(), false));
                driver.runUntil(() -> guest.getNetworkGame() == null, "the booted guest leaves the room's network game");

                Assertions.assertSame(guestRoom, guest.getRoom(), "the guest keeps the ended room");
                Assertions.assertEquals(ScrGameRoom.LobbyError.BOOTED, guestRoom.getLobbyError());

                guest.leave();

                Assertions.assertEquals(ScrRoomClient.State.BROWSING, guest.getState());
                Assertions.assertNull(guest.getRoom());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_guest_joins_the_next_room_of_its_host_after_the_host_left_their_game(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);

                NetworkGame<?> hostGame = host.takeNetworkGame();
                NetworkGame<?> guestGame = guest.takeNetworkGame();

                finishGame(driver, hostGame);
                finishGame(driver, guestGame);

                host.leave();
                guest.leave();
                driver.runUntil(() -> guest.getGames().isEmpty(), "the guest no longer lists the started room");

                joinRoom(driver, host, guest, folder);

                Assertions.assertNull(guest.getJoinFailure());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_join_the_network_cannot_make_fails_with_the_rejected_state(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                hostRoom(host, folder);
                driver.runUntil(() -> !guest.getGames().isEmpty(), "the guest lists the room");

                ListedGame listed = guest.getGames().getFirst();

                driver.clients.remove(guest);
                Assertions.assertInstanceOf(BeaconLinkProvider.class, guest.getNetwork()).getBeaconLinkSession().close();

                guest.join(listed);

                Assertions.assertEquals(ScrRoomClient.State.FAILED, guest.getState());
                Assertions.assertEquals(ProviderSession.JoinState.REJECTED, guest.getJoinFailure());
                Assertions.assertNull(guest.getRoom());
                Assertions.assertNull(guest.getNetworkGame());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_room_keeps_a_transient_network_error_and_ends_when_its_network_game_fails(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            FailingRoomNetwork failing = openFailingNetwork(link, node);
            Path maps = Files.createDirectories(folder.resolve(GUEST_NAME));
            SessionRules rules = ScrNetworkExtensionUtils.createSessionRules(failing.provider);
            SessionIdentity identity = failing.provider.getSessionIdentity();

            Assertions.assertNotNull(rules);
            Assertions.assertNotNull(identity);

            EngineRoomClient<LinkParticipant> guest = new EngineRoomClient<>(TestWorkUtils.getScope(), GUEST_NAME, failing.provider, failing,
                                                                             identity, rules, ScrNetworkGameFactory.WAITING_TIMES,
                                                                             new ScrLobbyMaps(new MapFolders(List.of(maps), maps),
                                                                                              FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH),
                                                                             () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), () -> 0);

            driver.clients.addAll(List.of(host, guest));

            try {
                joinRoom(driver, host, guest, folder);

                EngineGameRoom guestRoom = guest.getRoom();

                Assertions.assertNotNull(guestRoom);

                failing.failure = PollFailure.TRANSIENT;
                guest.update();
                guest.update();

                Assertions.assertNotNull(guest.getNetworkGame(), "a transient network error keeps the network game");
                Assertions.assertEquals(ScrRoomClient.State.LOBBY, guest.getState());
                Assertions.assertNull(guestRoom.getLobbyError());

                failing.failure = PollFailure.BROKEN;
                guest.update();

                Assertions.assertNull(guest.getNetworkGame(), "the failed network game is closed");
                Assertions.assertSame(guestRoom, guest.getRoom(), "the guest keeps the ended room");
                Assertions.assertEquals(EngineRoomClient.NETWORK_FAILURE_ERROR, guestRoom.getLobbyError());

                guest.update();

                Assertions.assertEquals(EngineRoomClient.NETWORK_FAILURE_ERROR, guestRoom.getLobbyError());

                guest.leave();

                Assertions.assertEquals(ScrRoomClient.State.BROWSING, guest.getState());
                Assertions.assertNull(guest.getRoom());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_ready_room_whose_network_is_closed_ends_with_the_network_failure_error(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);

                EngineGameRoom guestRoom = guest.getRoom();

                Assertions.assertNotNull(guestRoom);

                host.beginBriefing();
                guest.beginBriefing();
                guest.readyBriefing();

                driver.clients.remove(guest);
                Assertions.assertInstanceOf(BeaconLinkProvider.class, guest.getNetwork()).getBeaconLinkSession().close();

                Assertions.assertFalse(guest.updateBriefing());
                Assertions.assertNull(guest.getNetworkGame(), "the network game of the closed network is closed");
                Assertions.assertSame(guestRoom, guest.getRoom(), "the guest keeps the ended room");
                Assertions.assertEquals(EngineRoomClient.NETWORK_FAILURE_ERROR, guestRoom.getLobbyError());
                Assertions.assertFalse(guest.updateBriefing());
                Assertions.assertEquals(EngineRoomClient.NETWORK_FAILURE_ERROR, guestRoom.getLobbyError());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_join_whose_network_is_closed_fails_with_the_rejected_state(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                hostRoom(host, folder);
                driver.runUntil(() -> !guest.getGames().isEmpty(), "the guest lists the room");

                driver.clients.remove(guest);
                guest.join(guest.getGames().getFirst());

                Assertions.assertEquals(ScrRoomClient.State.JOINING, guest.getState());

                Assertions.assertInstanceOf(BeaconLinkProvider.class, guest.getNetwork()).getBeaconLinkSession().close();
                guest.update();

                Assertions.assertEquals(ScrRoomClient.State.FAILED, guest.getState());
                Assertions.assertEquals(ProviderSession.JoinState.REJECTED, guest.getJoinFailure());
                Assertions.assertNull(guest.getRoom());
                Assertions.assertNull(guest.getNetworkGame());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void the_rooms_take_the_waiting_times_and_map_length_the_extension_gives(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.TIMED_MOD_ID);

            try {
                hostRoom(host, folder);
                assertWaitingTimes(ScrRoomTestExtension.WAITING_TIMES, host);
                assertMaximumMapLength(ScrRoomTestExtension.MAXIMUM_MAP_LENGTH, host);
            } finally {
                host.close();
            }
        }
    }
}
