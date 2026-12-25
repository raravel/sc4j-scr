package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.StartBarrier;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Verifies that {@link ScrGameStartSource} gives every machine's network game the resolved start with the native player ids, passes a start
 * stage once every participant reported it or left, and refuses a start whose datagrams carry the room key.
 */
final class ScrGameStartSourceTest {
    private static final @NotNull String MAP_NAME = "melee.chk";
    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String PLAYER_NAME = "player";
    private static final @NotNull String OBSERVER_NAME = "observer";
    private static final @NotNull String STAGE = "briefing";

    private static final int SEED = 0x5EED;
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull SessionIdentity IDENTITY = SessionIdentity.of("0.1", "scr", SemanticVersion.parse("1.0.0"),
                                                                                new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);

    /**
     * The native player ids of the host, the guest in a player slot and the guest in an observer slot.
     */
    private static final int HOST_PLAYER_ID = 0;
    private static final int PLAYER_PLAYER_ID = 1;
    private static final int OBSERVER_PLAYER_ID = PlayerTable.PLAYABLE_PLAYER_SLOTS;
    private static final int OBSERVER_SLOT = 8;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;
    private static final int WAITING_ROUNDS = 100;

    /**
     * Wraps a local network as a network that authenticates its datagrams itself.
     */
    private static final class AuthenticatedNetwork implements GameNetwork<InetSocketAddress> {
        private final @NotNull LanNetwork network;

        private AuthenticatedNetwork(@NotNull LanNetwork network) {
            this.network = network;
        }

        /**
         * @return this machine's address on the network
         */
        @Override
        public @NotNull InetSocketAddress getLocalAddress() {
            return this.network.getLocalAddress();
        }

        /**
         * @return the wire form of the network's addresses
         */
        @Override
        public @NotNull AddressCodec<InetSocketAddress> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        /**
         * @return whether the peers can be reached, and the connections to them
         */
        @Override
        public @NotNull PeerReachability<InetSocketAddress> getReachability() {
            return this.network.getReachability();
        }

        /**
         * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is
         * opened, so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A
         * game port that carries the room key tag carries
         * {@value org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
         *
         * @return the longest datagram a port carries, in bytes
         */
        @Override
        public int getMaximumDatagramLength() {
            return this.network.getMaximumDatagramLength();
        }

        /**
         * @return {@code true} if the network authenticates every datagram of its ports itself (an encrypted channel), {@code false} if any machine that reaches the network's address can send a datagram to a port
         */
        @Override
        public boolean isAuthenticated() {
            return true;
        }


        /**
         * Opens a port of the network: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
         *
         * @param port the port number, {@code 0} to {@value org.fogofwarlabs.sc4j.net.DatagramPorts#MAXIMUM_PORT}
         * @return the port's link
         * @throws IllegalArgumentException if the port number is out of range
         * @throws IllegalStateException    if the port is open already or the network is closed
         */
        @Override
        public @NotNull DatagramLink<InetSocketAddress> openPort(int port) {
            return this.network.openPort(port);
        }

        /**
         * Carries out the network's own work between the protocols' polls: a network over connections maintains them. A network of plain
         * sockets does nothing.
         *
         * @throws IOException if the network fails
         */
        @Override
        public void poll() throws IOException {
            this.network.poll();
        }

        /**
         * Closes the network: its ports and its link. Calling it again does nothing.
         */
        @Override
        public void close() {
            this.network.close();
        }
    }

    /**
     * Holds one machine's room with the source and the network game of its start.
     */
    private static final class Machine {
        private final @NotNull EngineGameRoom room;
        private final @NotNull ScrGameStartSource<InetSocketAddress> source;
        private final @NotNull NetworkGame<InetSocketAddress> game;

        private Machine(@NotNull EngineGameRoom room, @NotNull ScrGameStartSource<InetSocketAddress> source,
                        @NotNull NetworkGame<InetSocketAddress> game) {
            this.room   = room;
            this.source = source;
            this.game   = game;
        }

        private boolean hasStart() {
            return this.game.getStart() != null && this.game.getStartBarrier() != null;
        }

        private @NotNull StartBarrier getBarrier() {
            StartBarrier barrier = this.game.getStartBarrier();

            Assertions.assertNotNull(barrier);

            return barrier;
        }
    }

    /**
     * Asserts that a machine's network game took the resolved start, and returns the resolved slot of each native player id: each player in the
     * slot whose resolved record names its id, the observers in none.
     */
    private static @NotNull Map<@NotNull Integer, @NotNull Integer> assertResolvedStart(@NotNull Machine machine, int localPlayerId) {
        NetworkGameStart<InetSocketAddress> start = machine.source.getStart();
        ScrRoomResolution resolution = machine.source.getResolution();

        Assertions.assertNotNull(start);
        Assertions.assertNotNull(resolution);
        Assertions.assertSame(start, machine.game.getStart());
        Assertions.assertFalse(start.isAuthenticatedByRoomKey());

        NativePeerIds peerIds = machine.source.createPeerIds();
        MeleeGameSetup.PlayerRecord[] records = LobbyResolution.resolve(resolution.createResolutionTable(), resolution.createResolutionOptions(),
                                                                        resolution.getSeed()).getRecords();
        RoomState room = start.getRoom();
        Map<Integer, Integer> slots = new HashMap<>();

        Assertions.assertEquals(localPlayerId, peerIds.getLocalPlayerId());
        Assertions.assertEquals(room.getMembers().size(), peerIds.getPeers().size());

        for (RoomMember member : room.getMembers()) {
            LockstepPeer peer = member.getPeer();
            int playerId = peerIds.getPlayerId(peer);
            RoomSlot slot = room.findSlot(member);

            if (playerId >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                Assertions.assertNull(slot);

                continue;
            }

            Assertions.assertNotNull(slot);
            Assertions.assertEquals(playerId, records[slot.getIndex()].getPlayerId());
            slots.put(playerId, slot.getIndex());
        }

        return slots;
    }


    private final @NotNull InMemoryDatagramNetwork memory;
    private long millis;

    private final @NotNull List<@NotNull Machine> machines;
    private final @NotNull List<@NotNull LanNetwork> networks;

    private final byte @NotNull [] scenario;

    ScrGameStartSourceTest() {
        this.memory = new InMemoryDatagramNetwork();
        this.millis = 0L;

        this.machines = new ArrayList<>();
        this.networks = new ArrayList<>();

        this.scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES,
                                                            ScrRoomTestUtils.MELEE_FORCES);
    }

    @AfterEach
    void tearDown() {
        for (Machine machine : this.machines) {
            machine.game.close();
        }

        for (LanNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void players_and_an_observer_take_the_resolved_start_and_pass_its_stage(@TempDir @NotNull Path folder) throws IOException {
        Machine host = this.host(folder, true);
        Machine player = this.join(folder, host, PLAYER_NAME, true);
        Machine observer = this.join(folder, host, OBSERVER_NAME, true);

        this.moveToObserverSlot(host, observer);
        this.start(host);

        Map<Integer, Integer> slots = assertResolvedStart(host, HOST_PLAYER_ID);

        Assertions.assertEquals(slots, assertResolvedStart(player, PLAYER_PLAYER_ID));
        Assertions.assertEquals(slots, assertResolvedStart(observer, OBSERVER_PLAYER_ID));
        Assertions.assertEquals(List.of(HOST_PLAYER_ID, PLAYER_PLAYER_ID), slots.keySet().stream().sorted().toList());

        host.getBarrier().report(STAGE);
        player.getBarrier().report(STAGE);
        this.runRounds(WAITING_ROUNDS);

        Assertions.assertFalse(host.getBarrier().isPassed(STAGE));
        Assertions.assertFalse(player.getBarrier().isPassed(STAGE));

        observer.getBarrier().report(STAGE);
        this.pollUntil(() -> host.getBarrier().isPassed(STAGE) && player.getBarrier().isPassed(STAGE) && observer.getBarrier().isPassed(STAGE));
    }

    @Test
    void a_participant_that_leaves_releases_the_stage(@TempDir @NotNull Path folder) throws IOException {
        Machine host = this.host(folder, true);
        Machine player = this.join(folder, host, PLAYER_NAME, true);

        this.start(host);
        host.getBarrier().report(STAGE);
        this.runRounds(WAITING_ROUNDS);

        Assertions.assertFalse(host.getBarrier().isPassed(STAGE));

        player.game.leave(DepartureReason.LEAVE);
        this.pollUntil(() -> host.getBarrier().isPassed(STAGE));
    }

    @Test
    void refuses_a_start_whose_datagrams_carry_the_room_key(@TempDir @NotNull Path folder) throws IOException {
        Machine host = this.host(folder, false);

        this.join(folder, host, PLAYER_NAME, false);
        this.pollUntil(((LobbyHost<?>) host.source.getLobby())::isReadyToStart);

        Assertions.assertTrue(host.room.startGame());
        Assertions.assertThrows(IllegalStateException.class, host.source::getStart);
    }

    private @NotNull Machine host(@NotNull Path folder, boolean authenticated) throws IOException {
        Path hostFolder = Files.createDirectories(folder.resolve(HOST_NAME));
        Path mapFile = Files.write(hostFolder.resolve(MAP_NAME), this.scenario);
        ScrLobbyMaps maps = new ScrLobbyMaps(new MapFolders(List.of(hostFolder), hostFolder), FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH);
        ScrRoomTable table = ScrRoomTable.create(ScrRoomTestUtils.parseScenario(this.scenario), RoomGameOptions.MELEE, false);
        ScrRoomRules rules = new ScrRoomRules(table, "");
        RoomState room = ScrRoomTestUtils.createRoom(ScrLobbyMaps.createReference(mapFile), table);
        GameNetwork<InetSocketAddress> network = this.open(authenticated);
        LobbyHost<InetSocketAddress> lobby = new LobbyHost<>(network, () -> this.millis, IDENTITY, ScrLobbyOptions.createSetupCodec(),
                                                             maps, rules, room, HOST_NAME, "");

        return this.add(lobby, network, EngineGameRoom.createHost(lobby, () -> this.millis, rules, () -> SEED));
    }

    private @NotNull Machine join(@NotNull Path folder, @NotNull Machine host, @NotNull String name, boolean authenticated) throws IOException {
        Path guestFolder = Files.createDirectories(folder.resolve(name));
        ScrLobbyMaps maps = new ScrLobbyMaps(new MapFolders(List.of(guestFolder), guestFolder), FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH);
        GameNetwork<InetSocketAddress> network = this.open(authenticated);
        LobbyGuest<InetSocketAddress> lobby = new LobbyGuest<>(network, RoomJoin.direct(host.source.getNetwork().getLocalAddress(), ""),
                                                               () -> this.millis, IDENTITY, ScrLobbyOptions.createSetupCodec(), maps, name);
        Machine guest = this.add(lobby, network, EngineGameRoom.createGuest(lobby, () -> this.millis, maps, false));

        this.pollUntil(() -> guest.room.getState() == ScrGameRoom.State.LOBBY && guest.room.getLocalPlayerSlot() >= 0 &&
                             guest.room.getTable().isMapKnown());

        return guest;
    }

    private @NotNull Machine add(@NotNull GameLobby<InetSocketAddress> lobby, @NotNull GameNetwork<InetSocketAddress> network,
                                 @NotNull EngineGameRoom room) {
        ScrGameStartSource<InetSocketAddress> source = new ScrGameStartSource<>(lobby, network, room);
        ScrNetworkGameFactory<InetSocketAddress> factory = new ScrNetworkGameFactory<>(ScrNetworkGameFactory.WAITING_TIMES);
        Machine machine = new Machine(room, source,
                                      new NetworkGame<>(TestWorkUtils.getScope(), source, () -> this.millis, factory.getGames(), factory));

        this.machines.add(machine);

        return machine;
    }

    private @NotNull GameNetwork<InetSocketAddress> open(boolean authenticated) throws IOException {
        LanNetwork network = new LanNetwork(this.memory.open());

        this.networks.add(network);

        return authenticated ? new AuthenticatedNetwork(network) : network;
    }

    /**
     * Opens the observer slot at the host and moves the guest into it.
     */
    private void moveToObserverSlot(@NotNull Machine host, @NotNull Machine guest) throws IOException {
        Assertions.assertTrue(host.room.setSlotState(OBSERVER_SLOT, LobbyTable.SLOT_OPEN));
        this.pollUntil(() -> guest.room.getRecord(OBSERVER_SLOT).getType() == LobbyTable.TYPE_OBSERVER_OPEN);

        guest.room.requestObserver();
        this.pollUntil(() -> guest.room.getLocalPlayerSlot() == OBSERVER_SLOT);
    }

    /**
     * Starts the host's room once it is ready, and polls until every network game took the start.
     */
    private void start(@NotNull Machine host) throws IOException {
        this.pollUntil(((LobbyHost<?>) host.source.getLobby())::isReadyToStart);

        Assertions.assertTrue(host.room.startGame());

        this.pollUntil(() -> this.machines.stream().allMatch(Machine::hasStart));
    }

    /**
     * Polls every machine's network game, updates its room and advances the clock.
     */
    private void runRound() throws IOException {
        for (Machine machine : this.machines) {
            machine.game.poll();
            machine.room.update();
        }

        this.millis += ROUND_MILLIS;
    }

    private void runRounds(int rounds) throws IOException {
        for (int round = 0; round < rounds; round++) {
            this.runRound();
        }
    }

    private void pollUntil(@NotNull BooleanSupplier condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.getAsBoolean(); round++) {
            this.runRound();
        }

        if (!condition.getAsBoolean()) {
            throw Exceptions.newAssertionError("The machines did not answer in {0} rounds.", ROUND_LIMIT);
        }
    }
}
