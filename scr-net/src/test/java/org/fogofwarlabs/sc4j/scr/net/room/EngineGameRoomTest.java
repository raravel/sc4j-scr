package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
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
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Verifies that {@link EngineGameRoom} shares the records, map, chat, game start and start countdown of a room with its guests over in-memory
 * networks, ends the room of a guest that cannot receive the map with the file error, and places, moves, boots and replaces members like the
 * native lobby.
 */
final class EngineGameRoomTest {
    private static final @NotNull String MAP_NAME = "melee.chk";
    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String CHAT_TEXT = "gl hf";

    private static final int SEED = 0x5EED;
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull SessionIdentity IDENTITY = SessionIdentity.of("0.1", "scr", SemanticVersion.parse("1.0.0"),
                                                                                new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);

    private static final int GUEST_COUNT = 3;
    private static final int SWAP_TARGET_SLOT = 3;
    private static final int OBSERVER_SLOT = 8;

    /**
     * The maximum map length of a guest that no map fits in.
     */
    private static final long TOO_SHORT_MAXIMUM_MAP_LENGTH = 1L;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;

    /**
     * Holds a hosted room with its rules.
     */
    private static final class HostedRoom {
        private final @NotNull EngineGameRoom room;
        private final @NotNull LobbyHost<InetSocketAddress> lobby;
        private final @NotNull ScrRoomRules rules;

        private HostedRoom(@NotNull EngineGameRoom room, @NotNull LobbyHost<InetSocketAddress> lobby, @NotNull ScrRoomRules rules) {
            this.room  = room;
            this.lobby = lobby;
            this.rules = rules;
        }
    }

    private static void assertSameRecords(@NotNull EngineGameRoom expected, @NotNull EngineGameRoom actual) {
        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            MeleeGameSetup.PlayerRecord expectedRecord = expected.getRecord(index);
            MeleeGameSetup.PlayerRecord actualRecord = actual.getRecord(index);

            Assertions.assertEquals(expectedRecord.getType(), actualRecord.getType());
            Assertions.assertEquals(expectedRecord.getRace(), actualRecord.getRace());
            Assertions.assertEquals(expectedRecord.getTeam(), actualRecord.getTeam());
            Assertions.assertEquals(expectedRecord.getPlayerId(), actualRecord.getPlayerId());
            Assertions.assertEquals(expectedRecord.getName(), actualRecord.getName());
        }

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(expected.getColor(slot), actual.getColor(slot));
        }
    }

    private static int getLocalNumber(@NotNull EngineGameRoom room) {
        return room.getRecord(room.getLocalPlayerSlot()).getPlayerId();
    }

    private static boolean hasMember(@NotNull LobbyHost<?> lobby, @NotNull String name) {
        return lobby.getRoom().getMembers().stream().anyMatch(member -> member.getName().equals(name));
    }


    private final @NotNull InMemoryDatagramNetwork memory;
    private long millis;

    private final @NotNull List<@NotNull EngineGameRoom> rooms;
    private final @NotNull List<@NotNull LanNetwork> networks;

    private final byte @NotNull [] scenario;

    EngineGameRoomTest() {
        this.memory = new InMemoryDatagramNetwork();
        this.millis = 0L;

        this.rooms    = new ArrayList<>();
        this.networks = new ArrayList<>();

        this.scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES,
                                                            ScrRoomTestUtils.MELEE_FORCES);
    }

    @AfterEach
    void tearDown() throws IOException {
        for (EngineGameRoom room : this.rooms) {
            room.close();
        }

        for (LanNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void a_guest_shares_the_room_its_map_and_its_game_start(@TempDir @NotNull Path folder) throws IOException {
        HostedRoom hosted = this.host(folder);
        EngineGameRoom host = hosted.room;
        EngineGameRoom guest = this.join(folder, hosted, "guest");

        this.pollUntil(() -> guest.isMapTransferComplete() && host.isMapTransferComplete() && guest.getTable().isMapKnown());

        int guestNumber = getLocalNumber(guest);

        Assertions.assertEquals(ScrGameRoom.State.LOBBY, guest.getState());
        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, host.getDownloadPercent(guestNumber));
        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, guest.getDownloadPercent(guestNumber));
        Assertions.assertEquals(-1, guest.getDownloadPercent(GUEST_COUNT + 1));
        Assertions.assertTrue(guest.isLocalPlayer(guestNumber));
        assertSameRecords(host, guest);

        ScrGameRoom.Notice joined = host.pollNotice();

        Assertions.assertNotNull(joined);
        Assertions.assertEquals(ScrGameRoom.Notice.Kind.JOINED, joined.getKind());

        guest.changeRace(guest.getLocalPlayerSlot(), ScrRaceIds.PROTOSS);
        this.pollUntil(() -> guest.getRecord(guest.getLocalPlayerSlot()).getRace() == ScrRaceIds.PROTOSS);

        host.swapSlots(host.getPlayerSlot(guestNumber), SWAP_TARGET_SLOT);
        this.pollUntil(() -> guest.getLocalPlayerSlot() == SWAP_TARGET_SLOT);
        assertSameRecords(host, guest);

        Assertions.assertTrue(guest.sendChat(CHAT_TEXT));
        Assertions.assertFalse(guest.sendChat("x".repeat(ScrGameRoom.CHAT_LIMIT)));

        List<ScrGameRoom.Chat> received = new ArrayList<>();

        this.pollUntil(() -> {
            for (ScrGameRoom.Chat chat = host.pollChat(); chat != null; chat = host.pollChat()) {
                received.add(chat);
            }

            return !received.isEmpty();
        });

        Assertions.assertEquals(guestNumber, received.getFirst().getPlayer());
        Assertions.assertEquals(CHAT_TEXT, received.getFirst().getText());

        this.pollUntil(hosted.lobby::isReadyToStart);

        Assertions.assertTrue(host.startGame());
        Assertions.assertEquals(ScrGameRoom.State.COUNTDOWN, host.getState());
        Assertions.assertFalse(host.startGame());

        this.pollUntil(() -> guest.getState() == ScrGameRoom.State.COUNTDOWN);

        long countdownStart = this.millis;

        this.pollUntil(() -> guest.getState() == ScrGameRoom.State.GAME);

        Assertions.assertTrue(this.millis - countdownStart >= EngineGameRoom.COUNTDOWN_MILLISECONDS, "the guest counts down before the game");
        Assertions.assertEquals(ScrGameRoom.State.GAME, host.getState());
        Assertions.assertFalse(host.startGame());
    }

    @Test
    void a_guest_that_cannot_receive_the_map_leaves_with_the_file_error(@TempDir @NotNull Path folder) throws IOException {
        HostedRoom hosted = this.host(folder);
        EngineGameRoom guest = this.join(folder, hosted, "guest", TOO_SHORT_MAXIMUM_MAP_LENGTH);

        this.pollUntil(() -> guest.getLobbyError() != null);

        Assertions.assertEquals(ScrGameRoom.LobbyError.FILE_ERROR, guest.getLobbyError());
        Assertions.assertFalse(hosted.room.isMapTransferComplete());
    }

    @Test
    void four_members_take_the_native_slots_and_a_booted_guest_leaves(@TempDir @NotNull Path folder) throws IOException {
        HostedRoom hosted = this.host(folder);
        EngineGameRoom host = hosted.room;
        LobbyTable nativeTable = LobbyTable.create(ScrRoomTestUtils.parseScenario(this.scenario), RoomGameOptions.MELEE);
        List<EngineGameRoom> guests = new ArrayList<>();

        nativeTable.placePlayer(RoomGameOptions.MELEE, new boolean[LobbyTable.RECORDS], null, null, LobbyHost.HOST_PEER_NUMBER, HOST_NAME, 0, 0);

        for (int number = 1; number <= GUEST_COUNT; number++) {
            String name = "guest " + number;
            EngineGameRoom guest = this.join(folder, hosted, name);

            guests.add(guest);
            this.pollUntil(() -> guest.getState() == ScrGameRoom.State.LOBBY && guest.getLocalPlayerSlot() >= 0);
            nativeTable.placePlayer(RoomGameOptions.MELEE, new boolean[LobbyTable.RECORDS], null, null, number, name, 0, 0);
        }

        this.pollUntil(host::isMapTransferComplete);
        ScrRoomTestUtils.assertSameTable(nativeTable, hosted.rules.getTable().createTable(hosted.lobby.getRoom()));

        EngineGameRoom observer = guests.getFirst();
        int observerSource = observer.getLocalPlayerSlot();

        Assertions.assertTrue(host.setSlotState(OBSERVER_SLOT, LobbyTable.SLOT_OPEN));
        Assertions.assertFalse(host.setSlotState(OBSERVER_SLOT, LobbyTable.SLOT_OPEN));
        nativeTable.applySlotState(RoomGameOptions.MELEE, OBSERVER_SLOT, LobbyTable.SLOT_OPEN, host.getLocalPlayerSlot());
        this.pollUntil(() -> observer.getRecord(OBSERVER_SLOT).getType() == LobbyTable.TYPE_OBSERVER_OPEN);

        observer.requestObserver();
        nativeTable.swapSlots(observerSource, nativeTable.reserveObserverMoveSlot(observerSource, new boolean[LobbyTable.RECORDS]));
        this.pollUntil(() -> observer.getLocalPlayerSlot() == OBSERVER_SLOT);
        ScrRoomTestUtils.assertSameTable(nativeTable, hosted.rules.getTable().createTable(hosted.lobby.getRoom()));

        for (EngineGameRoom guest : guests) {
            this.pollUntil(() -> guest.getLocalPlayerSlot() == host.getPlayerSlot(getLocalNumber(guest)));
            assertSameRecords(host, guest);
        }

        EngineGameRoom booted = guests.getLast();

        while (host.pollNotice() != null) {
            // The join notices.
        }

        Assertions.assertFalse(host.boot(host.getLocalPlayerSlot(), false));
        Assertions.assertTrue(host.boot(booted.getLocalPlayerSlot(), false));
        this.pollUntil(() -> booted.getLobbyError() == ScrGameRoom.LobbyError.BOOTED);

        ScrGameRoom.Notice left = host.pollNotice();

        Assertions.assertNotNull(left);
        Assertions.assertEquals(ScrGameRoom.Notice.Kind.LEFT, left.getKind());
    }

    @Test
    void a_guest_joining_the_full_room_as_a_member_leaves_takes_the_freed_slot(@TempDir @NotNull Path folder) throws IOException {
        HostedRoom hosted = this.host(folder);
        EngineGameRoom host = hosted.room;
        List<EngineGameRoom> guests = new ArrayList<>();

        for (int number = 1; number <= GUEST_COUNT; number++) {
            EngineGameRoom guest = this.join(folder, hosted, "guest " + number);

            guests.add(guest);
            this.pollUntil(() -> guest.getState() == ScrGameRoom.State.LOBBY && guest.getLocalPlayerSlot() >= 0);
        }

        EngineGameRoom departing = guests.getLast();
        String departingName = "guest " + GUEST_COUNT;
        String joinerName = "guest " + (GUEST_COUNT + 1);
        int freed = host.getPlayerSlot(getLocalNumber(departing));

        departing.close();
        this.rooms.remove(departing);

        EngineGameRoom joiner = this.join(folder, hosted, joinerName);

        // The host's room sees the departure and the join in one update.
        this.pollLobbiesUntil(host, () -> hasMember(hosted.lobby, joinerName) && !hasMember(hosted.lobby, departingName));
        this.pollUntil(() -> joiner.getState() == ScrGameRoom.State.LOBBY && joiner.getLocalPlayerSlot() >= 0 &&
                             host.getPlayerSlot(getLocalNumber(joiner)) >= 0);

        Assertions.assertNull(joiner.getLobbyError(), "the joiner stays in the room");
        Assertions.assertEquals(freed, host.getPlayerSlot(getLocalNumber(joiner)), "the joiner takes the freed slot");
    }

    private @NotNull HostedRoom host(@NotNull Path folder) throws IOException {
        Path hostFolder = Files.createDirectories(folder.resolve(HOST_NAME));
        Path mapFile = Files.write(hostFolder.resolve(MAP_NAME), this.scenario);
        ScrLobbyMaps maps = new ScrLobbyMaps(new MapFolders(List.of(hostFolder), hostFolder), FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH);
        MapReference map = ScrLobbyMaps.createReference(mapFile);
        ScrRoomTable table = ScrRoomTable.create(ScrRoomTestUtils.parseScenario(this.scenario), RoomGameOptions.MELEE, false);
        ScrRoomRules rules = new ScrRoomRules(table, "");
        RoomState room = ScrRoomTestUtils.createRoom(map, table);
        LobbyHost<InetSocketAddress> lobby = new LobbyHost<>(this.open(), () -> this.millis, IDENTITY, ScrLobbyOptions.createSetupCodec(),
                                                             maps, rules, room, HOST_NAME, "");
        EngineGameRoom hostRoom = EngineGameRoom.createHost(lobby, () -> this.millis, rules, () -> SEED);

        this.rooms.add(hostRoom);

        return new HostedRoom(hostRoom, lobby, rules);
    }

    private @NotNull EngineGameRoom join(@NotNull Path folder, @NotNull HostedRoom hosted, @NotNull String name) throws IOException {
        return this.join(folder, hosted, name, FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH);
    }

    private @NotNull EngineGameRoom join(@NotNull Path folder, @NotNull HostedRoom hosted, @NotNull String name, long maximumMapLength) throws IOException {
        Path guestFolder = Files.createDirectories(folder.resolve(name));
        ScrLobbyMaps maps = new ScrLobbyMaps(new MapFolders(List.of(guestFolder), guestFolder), maximumMapLength);
        GameSetupCodec codec = ScrLobbyOptions.createSetupCodec();
        LobbyGuest<InetSocketAddress> lobby = new LobbyGuest<>(this.open(), RoomJoin.direct(hosted.lobby.getNetwork().getLocalAddress(), ""),
                                                               () -> this.millis, IDENTITY, codec, maps, name);
        EngineGameRoom guest = EngineGameRoom.createGuest(lobby, () -> this.millis, maps, false);

        this.rooms.add(guest);

        return guest;
    }

    private @NotNull LanNetwork open() throws IOException {
        LanNetwork network = new LanNetwork(this.memory.open());

        this.networks.add(network);

        return network;
    }

    /**
     * Polls every room's lobby, updates the room and advances the clock until the condition holds.
     */
    private void pollUntil(@NotNull BooleanSupplier condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.getAsBoolean(); round++) {
            for (EngineGameRoom room : this.rooms) {
                room.getLobby().poll();
                room.update();
            }

            this.millis += ROUND_MILLIS;
        }

        if (!condition.getAsBoolean()) {
            throw Exceptions.newAssertionError("The rooms did not answer in {0} rounds.", ROUND_LIMIT);
        }
    }

    /**
     * Polls every room's lobby and updates every room but a held one, advancing the clock, until the condition holds.
     */
    private void pollLobbiesUntil(@NotNull EngineGameRoom held, @NotNull BooleanSupplier condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.getAsBoolean(); round++) {
            for (EngineGameRoom room : this.rooms) {
                room.getLobby().poll();

                if (room != held) {
                    room.update();
                }
            }

            this.millis += ROUND_MILLIS;
        }

        if (!condition.getAsBoolean()) {
            throw Exceptions.newAssertionError("The lobbies did not answer in {0} rounds.", ROUND_LIMIT);
        }
    }
}
