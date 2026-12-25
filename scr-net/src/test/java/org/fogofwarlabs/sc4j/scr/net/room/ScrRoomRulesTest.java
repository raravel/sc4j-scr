package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaces;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.ScrRoomData;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Verifies that {@link ScrRoomRules} keep a room equal to the native lobby table under the same placements and requests, refuse the requests
 * the native lobby refuses, and check, set up, describe and list a room.
 */
final class ScrRoomRulesTest {
    private static final int HOST = 0;
    private static final int JOINER = 1;
    private static final int SECOND_JOINER = 2;

    private static final int FIRST_FORCE = 1;
    private static final int SECOND_FORCE = 2;

    private static final int PROTOSS_SLOT = 3;
    private static final int COMPUTER_SLOT = 4;
    private static final int OPEN_PLAYER_SLOT = 3;
    private static final int FIRST_OBSERVER_SLOT = 8;

    private static final int CHOSEN_COLOR = 3;
    private static final int SEED = 7;

    private static final @NotNull String SHORT_TITLE = "Lost Temple";
    /**
     * A title of 47 ASCII bytes followed by characters of three UTF-8 bytes: the first of them would end at byte 50.
     */
    private static final @NotNull String LONG_TITLE = "A Long Map Title That Fills The Room Listing Of" + "스타";

    @Test
    void places_members_as_the_native_lobby() throws IOException {
        ScrRulesRoom forces = ScrRulesRoom.createForcesRoom(false);

        forces.join(HOST);
        forces.join(JOINER);
        forces.join(SECOND_JOINER);

        forces.assertSameTable();

        ScrRulesRoom team = ScrRulesRoom.createMeleeRoom(ScrRoomTestUtils.TEAM_MELEE_2);

        team.join(HOST);
        team.join(JOINER);
        team.join(SECOND_JOINER);

        team.assertSameTable();
    }

    @Test
    void moves_into_a_force_as_the_native_force_change() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createForcesRoom(false);

        room.join(HOST);
        room.join(JOINER);

        // The first force has a computer slot: the move request takes its open slot by a swap.
        int source = room.getSlotIndex(JOINER);
        int target = room.getNativeTable().reserveMoveSlot(source, FIRST_FORCE, new boolean[LobbyTable.RECORDS]);

        room.getNativeTable().swapSlots(source, target);

        Assertions.assertTrue(room.request(JOINER, RoomChange.team(room.getSlot(source), FIRST_FORCE)));
        Assertions.assertEquals(target, room.getSlotIndex(JOINER));
        room.assertSameTable();

        // The second force has none: the force change moves the member into it, then within it to its next open slot.
        for (int move = 0; move < 2; move++) {
            source = room.getSlotIndex(JOINER);
            target = room.getNativeTable().reserveForceSlot(room.getOptions(), source, SECOND_FORCE, new boolean[LobbyTable.RECORDS]);

            Assertions.assertTrue(target >= 0);

            room.getNativeTable().moveSlot(source, target);

            Assertions.assertTrue(room.request(JOINER, RoomChange.team(room.getSlot(source), SECOND_FORCE)));
            Assertions.assertEquals(target, room.getSlotIndex(JOINER));
            room.assertSameTable();
        }
    }

    @Test
    void moves_to_another_team_and_to_the_observers_as_the_native_move_request() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(ScrRoomTestUtils.TEAM_MELEE_2);

        room.join(HOST);
        room.join(JOINER);

        int source = room.getSlotIndex(JOINER);
        int ownTeam = room.getNativeTable().getRecord(source).getTeam();
        int otherTeam = ownTeam == FIRST_FORCE ? SECOND_FORCE : FIRST_FORCE;

        Assertions.assertFalse(room.request(JOINER, RoomChange.team(room.getSlot(source), ownTeam)));

        int target = room.getNativeTable().reserveMoveSlot(source, otherTeam, new boolean[LobbyTable.RECORDS]);

        room.getNativeTable().swapSlots(source, target);

        Assertions.assertTrue(room.request(JOINER, RoomChange.team(room.getSlot(source), otherTeam)));
        Assertions.assertEquals(target, room.getSlotIndex(JOINER));
        room.assertSameTable();

        // The observer slots open only by the host's slot change.
        Assertions.assertFalse(room.request(JOINER, RoomChange.observe()));

        room.getNativeTable().applySlotState(room.getOptions(), FIRST_OBSERVER_SLOT, LobbyTable.SLOT_OPEN, room.getSlotIndex(HOST));

        Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(FIRST_OBSERVER_SLOT), SlotState.OPEN)));

        source = room.getSlotIndex(JOINER);
        target = room.getNativeTable().reserveObserverMoveSlot(source, new boolean[LobbyTable.RECORDS]);

        room.getNativeTable().swapSlots(source, target);

        Assertions.assertTrue(room.request(JOINER, RoomChange.observe()));
        Assertions.assertEquals(FIRST_OBSERVER_SLOT, room.getSlotIndex(JOINER));
        Assertions.assertFalse(room.request(JOINER, RoomChange.observe()));
        room.assertSameTable();
        Assertions.assertEquals(1, room.getRules().createSetup(room.getRoom(), SEED).getPlayers().size());
    }

    @Test
    void changes_a_force_with_a_computer_as_the_native_lobby() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(ScrRoomTestUtils.TEAM_MELEE_2);

        room.join(HOST);

        int hostSlot = room.getSlotIndex(HOST);
        int target = room.findTeamWithoutMember();

        Assertions.assertTrue(target >= 0);

        room.getNativeTable().applySlotState(room.getOptions(), target, LobbyTable.SLOT_COMPUTER, hostSlot);

        Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(target), SlotState.COMPUTER)));
        room.assertSameTable();

        Assertions.assertTrue(room.getNativeTable().isRaceChangeAllowed(room.getOptions(), target, ScrRaceIds.PROTOSS, hostSlot, false));

        room.getNativeTable().applyRaceRequest(room.getOptions(), target, ScrRaceIds.PROTOSS);

        Assertions.assertTrue(room.request(HOST, RoomChange.faction(room.getSlot(target), ScrRaces.PROTOSS)));
        room.assertSameTable();

        Assertions.assertTrue(room.getNativeTable().applyColorRequest(room.getOptions(), target, CHOSEN_COLOR, hostSlot, false) >= 0);
        Assertions.assertTrue(room.request(HOST, RoomChange.color(room.getSlot(target), CHOSEN_COLOR)));
        room.assertSameTable();

        // The host's own slot keeps its state.
        Assertions.assertFalse(room.request(HOST, RoomChange.slotState(room.getSlot(hostSlot), SlotState.CLOSED)));
    }

    @Test
    void swaps_slots_as_the_native_swap() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(RoomGameOptions.MELEE);

        room.join(HOST);
        room.join(JOINER);

        int source = room.getSlotIndex(JOINER);

        room.getNativeTable().swapSlots(source, OPEN_PLAYER_SLOT);

        Assertions.assertTrue(room.request(HOST, RoomChange.swapSlots(room.getSlot(source), room.getSlot(OPEN_PLAYER_SLOT))));
        Assertions.assertEquals(OPEN_PLAYER_SLOT, room.getSlotIndex(JOINER));
        room.assertSameTable();
    }

    @Test
    void refuses_the_requests_the_native_lobby_refuses() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createForcesRoom(false);

        room.join(HOST);
        room.join(JOINER);

        RoomSlot hostSlot = room.getSlot(room.getSlotIndex(HOST));
        RoomSlot joinerSlot = room.getSlot(room.getSlotIndex(JOINER));

        Assertions.assertFalse(room.request(JOINER, RoomChange.faction(hostSlot, ScrRaces.ZERG)));
        Assertions.assertFalse(room.request(JOINER, RoomChange.team(hostSlot, SECOND_FORCE)));
        Assertions.assertFalse(room.request(JOINER, RoomChange.takeSlot(room.getSlot(OPEN_PLAYER_SLOT))));
        Assertions.assertFalse(room.request(HOST, RoomChange.options(GameOptions.DEFAULTS)));
        // The map fixes the race of the joiner's Terran slot.
        Assertions.assertFalse(room.request(JOINER, RoomChange.faction(joinerSlot, ScrRaces.ZERG)));
        Assertions.assertTrue(room.request(JOINER, RoomChange.ready(true)));
        room.assertSameTable();
    }

    @Test
    void gives_a_computer_in_a_human_slot_the_map_race() throws IOException {
        for (boolean computersInHumanSlots : new boolean[]{false, true}) {
            ScrRulesRoom room = ScrRulesRoom.createForcesRoom(computersInHumanSlots);

            room.join(HOST);
            room.getNativeTable().applySlotState(room.getOptions(), PROTOSS_SLOT, LobbyTable.SLOT_COMPUTER, room.getSlotIndex(HOST));

            Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(PROTOSS_SLOT), SlotState.COMPUTER)));
            Assertions.assertEquals(computersInHumanSlots ? ScrRaces.PROTOSS : null, room.getSlot(PROTOSS_SLOT).getFaction());
            room.assertSameTable();
        }
    }

    @Test
    void returns_a_departed_members_slot_to_the_map_state() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createForcesRoom(false);

        room.join(HOST);
        room.join(JOINER);

        int source = room.getSlotIndex(JOINER);

        room.getNativeTable().swapSlots(source, COMPUTER_SLOT);

        Assertions.assertTrue(room.request(HOST, RoomChange.swapSlots(room.getSlot(source), room.getSlot(COMPUTER_SLOT))));
        room.assertSameTable();

        room.getNativeTable().releaseSlot(COMPUTER_SLOT);
        room.leave(JOINER);

        Assertions.assertEquals(SlotState.COMPUTER, room.getSlot(COMPUTER_SLOT).getState());
        room.assertSameTable();
    }

    @Test
    void checks_the_start_and_describes_the_room() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(RoomGameOptions.MELEE);

        room.join(HOST);
        room.join(JOINER);

        Assertions.assertTrue(room.getRules().isReadyToStart(room.getRoom()));
        Assertions.assertEquals(2, room.getRules().createSetup(room.getRoom(), SEED).getPlayers().size());

        RoomMember joiner = room.getRoom().findMember(room.getPeer(JOINER));

        Assertions.assertNotNull(joiner);
        Assertions.assertFalse(room.getRules().isReadyToStart(room.getRoom().withMember(joiner.withMapState(LobbyMapState.MISSING))));

        ScrRoomData data = ScrRoomData.decode(room.getRules().describe(room.getRoom()));

        Assertions.assertNotNull(data);
        Assertions.assertEquals(RoomGameOptions.MELEE.getTypeId(), data.getGameType());
        Assertions.assertEquals(RoomGameOptions.MELEE.getSubTypeId(), data.getSubtype());
        Assertions.assertEquals(ScrLobbyOptions.DEFAULT_SPEED, data.getSpeed());
        Assertions.assertEquals(ScrRoomTestUtils.MAP_SIZE, data.getMapWidth());
        Assertions.assertEquals(ScrRoomTestUtils.MAP_SIZE, data.getMapHeight());
    }

    @Test
    void lists_the_map_title_cut_to_fit_a_room_listing() throws IOException {
        ScrRulesRoom room = ScrRulesRoom.createMeleeRoom(RoomGameOptions.MELEE);
        ScrRoomTable table = room.getRules().getTable();

        Assertions.assertEquals(SHORT_TITLE, new ScrRoomRules(table, SHORT_TITLE).describeMap(room.getRoom()));

        String listed = new ScrRoomRules(table, LONG_TITLE).describeMap(room.getRoom());

        Assertions.assertEquals(LONG_TITLE.substring(0, LONG_TITLE.length() - 2), listed);
        Assertions.assertTrue(listed.getBytes(StandardCharsets.UTF_8).length <= HostedRoom.MAXIMUM_NAME_LENGTH);

        // Without a title the room lists its map reference's name.
        Assertions.assertEquals(room.getRoom().getMap().getName(), new ScrRoomRules(table, "").describeMap(room.getRoom()));
    }
}
