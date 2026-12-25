package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Verifies that {@link ScrRoomResolution} gives the players the native ids {@code 0..7} and the observers {@code 8..11} in participant
 * number order, that its resolution table and resolved records equal the native lobby table's of the same room with those ids, and that the
 * resolved room holds each member in its own resolved slot and the observers in none.
 */
final class ScrRoomResolutionTest {
    private static final int HOST = 0;
    private static final int JOINER = 1;
    private static final int OBSERVER = 2;

    private static final int FIRST_CLOSED_SLOT = 2;
    private static final int SECOND_CLOSED_SLOT = 3;
    private static final int OBSERVER_SLOT = 8;
    private static final int OBSERVER_PLAYER_ID = 8;

    private static final int SEED = 0x1234;

    private static @NotNull ScrRulesRoom createStartedRoom() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(RoomGameOptions.MELEE);
        LobbyTable nativeTable = room.getNativeTable();

        room.join(HOST);
        room.join(JOINER);

        for (int index : new int[]{FIRST_CLOSED_SLOT, SECOND_CLOSED_SLOT}) {
            nativeTable.applySlotState(room.getOptions(), index, LobbyTable.SLOT_CLOSED, room.getSlotIndex(HOST));

            Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(index), SlotState.CLOSED)));
        }

        nativeTable.applySlotState(room.getOptions(), OBSERVER_SLOT, LobbyTable.SLOT_OPEN, room.getSlotIndex(HOST));

        Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(OBSERVER_SLOT), SlotState.OPEN)));

        room.join(OBSERVER);

        Assertions.assertEquals(OBSERVER_SLOT, room.getSlotIndex(OBSERVER));
        room.assertSameTable();

        return room;
    }

    /**
     * Creates the native lobby table of a room whose observer has the native observer id.
     */
    private static @NotNull LobbyTable createNativeStartTable(@NotNull ScrRulesRoom room) {
        LobbyTable table = room.getNativeTable().copy();
        MeleeGameSetup.PlayerRecord observer = table.getRecord(OBSERVER_SLOT);

        table.setRecord(OBSERVER_SLOT, new MeleeGameSetup.PlayerRecord(OBSERVER_PLAYER_ID, observer.getType(), observer.getRace(), observer.getTeam(),
                                                                       observer.getName()));

        return table;
    }

    private static void assertSameRecords(MeleeGameSetup.@NotNull PlayerRecord @NotNull [] expected,
                                          MeleeGameSetup.@NotNull PlayerRecord @NotNull [] actual) {
        Assertions.assertEquals(expected.length, actual.length);

        for (int index = 0; index < expected.length; index++) {
            String message = "record " + index;

            Assertions.assertEquals(expected[index].getPlayerId(), actual[index].getPlayerId(), message);
            Assertions.assertEquals(expected[index].getType(), actual[index].getType(), message);
            Assertions.assertEquals(expected[index].getRace(), actual[index].getRace(), message);
            Assertions.assertEquals(expected[index].getTeam(), actual[index].getTeam(), message);
            Assertions.assertEquals(expected[index].getName(), actual[index].getName(), message);
        }
    }

    @Test
    void gives_players_and_observers_their_native_ids() throws IOException {
        ScrRulesRoom room = createStartedRoom();
        ScrRoomResolution resolution = new ScrRoomResolution(room.getRoom(), room.getRules().getTable(), SEED);
        LockstepPeer observer = room.getPeer(OBSERVER);

        Assertions.assertEquals(Map.of(room.getPeer(HOST), HOST, room.getPeer(JOINER), JOINER, observer, OBSERVER_PLAYER_ID),
                                resolution.getPlayerIds());
        Assertions.assertEquals(OBSERVER_PLAYER_ID, resolution.getPlayerId(observer));
        Assertions.assertSame(observer, resolution.findPeer(OBSERVER_PLAYER_ID));
        Assertions.assertNull(resolution.findPeer(OBSERVER));
    }

    @Test
    void resolves_the_start_as_the_native_lobby() throws IOException {
        ScrRulesRoom room = createStartedRoom();
        ScrRoomResolution resolution = new ScrRoomResolution(room.getRoom(), room.getRules().getTable(), SEED);
        LobbyResolution.Table expectedTable = createNativeStartTable(room).createResolutionTable(room.getOptions());
        LobbyResolution.Table actualTable = resolution.createResolutionTable();

        Assertions.assertArrayEquals(expectedTable.playerId, actualTable.playerId);
        Assertions.assertArrayEquals(expectedTable.type, actualTable.type);
        Assertions.assertArrayEquals(expectedTable.team, actualTable.team);
        Assertions.assertArrayEquals(expectedTable.name, actualTable.name);
        Assertions.assertArrayEquals(expectedTable.observerId, actualTable.observerId);
        Assertions.assertArrayEquals(expectedTable.observerName, actualTable.observerName);
        Assertions.assertArrayEquals(expectedTable.lobbyColor, actualTable.lobbyColor);

        LobbyResolution.Options options = LobbyTable.createResolutionOptions(room.getOptions());
        LobbyResolution.Result expected = LobbyResolution.resolve(expectedTable, options, SEED);

        assertSameRecords(expected.getRecords(), LobbyResolution.resolve(actualTable, options, SEED).getRecords());
        Assertions.assertArrayEquals(expected.getColors(), LobbyResolution.resolve(actualTable, options, SEED).getColors());
    }

    @Test
    void holds_each_member_in_its_resolved_slot() throws IOException {
        ScrRulesRoom room = createStartedRoom();
        ScrRoomResolution resolution = new ScrRoomResolution(room.getRoom(), room.getRules().getTable(), SEED);
        LobbyResolution.Result expected = LobbyResolution.resolve(createNativeStartTable(room).createResolutionTable(room.getOptions()),
                                                                  LobbyTable.createResolutionOptions(room.getOptions()), SEED);
        RoomState resolved = resolution.createResolvedRoom();

        Assertions.assertEquals(PlayerTable.PLAYABLE_PLAYER_SLOTS, resolved.getSlots().size());
        Assertions.assertEquals(room.getRoom().getMembers(), resolved.getMembers());

        for (RoomSlot slot : resolved.getSlots()) {
            MeleeGameSetup.PlayerRecord record = expected.getRecords()[slot.getIndex()];
            LockstepPeer member = slot.getMember();

            Assertions.assertEquals(record.getType() == PlayerTypes.HUMAN, member != null);
            Assertions.assertEquals(record.getTeam(), slot.getTeam());
            Assertions.assertEquals(expected.getColors()[slot.getIndex()], slot.getColorIndex());

            if (member != null) {
                Assertions.assertEquals(record.getPlayerId(), resolution.getPlayerId(member));
                Assertions.assertEquals(ScrRoomTable.findFaction(record.getRace()), slot.getFaction());
            }
        }

        RoomMember observer = resolved.findMember(room.getPeer(OBSERVER));

        Assertions.assertNotNull(observer);
        Assertions.assertNull(resolved.findSlot(observer));
    }

    @Test
    void refuses_a_table_without_the_map() throws IOException {
        ScrRulesRoom room = createStartedRoom();
        ScrRoomTable unknown = ScrRoomTable.createUnknown(RoomGameOptions.MELEE);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new ScrRoomResolution(room.getRoom(), unknown, SEED));
    }
}
