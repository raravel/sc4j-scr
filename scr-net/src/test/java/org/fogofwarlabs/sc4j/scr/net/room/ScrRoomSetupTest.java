package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange;
import org.fogofwarlabs.sc4j.engine.net.lobby.SlotState;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Verifies on installed maps that the game setup of a started engine room ({@link ScrRoomResolution#createGameSetup}) equals the native
 * lobby's of the same room at every machine: the resolved records and colours, the start slots, each player's lobby slot, each observer's slot
 * and name, the command slots and the game information.
 */
@RequiresInstallation
final class ScrRoomSetupTest {
    private static final @NotNull String FOUR_PLAYER_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String TWO_PLAYER_MAP = "(2)Bottleneck.scm";

    private static final int HOST = 0;
    private static final int FIRST_JOINER = 1;
    private static final int SECOND_JOINER = 2;
    private static final int OBSERVER = 3;

    private static final int OBSERVER_SLOT = 8;
    private static final int OBSERVER_PLAYER_ID = PlayerTable.PLAYABLE_PLAYER_SLOTS;
    private static final int NETWORK_IDS = PlayerTable.PLAYABLE_PLAYER_SLOTS + PlayerTable.OBSERVER_SLOTS;

    private static final int SEED = 0x2A2A;
    private static final int TURN_RATE = 24;

    private static byte @NotNull [] readScenario(@NotNull String mapName) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, mapName);

        return MpqArchive.open(mapPath).readFile(ChkFile.ARCHIVE_ENTRY);
    }

    /**
     * Creates the native game setup of a room at a machine; a machine that joined the room counts the players that joined before it.
     *
     * @param playersCurrent the players present when the machine joined, or {@code -1} at the host
     */
    private static @NotNull MeleeGameSetup createNativeSetup(byte @NotNull [] scenario, @NotNull LobbyTable table, @NotNull RoomGameOptions options,
                                                             @NotNull String hostName, int playersCurrent) throws IOException {
        MeleeGameSetup game = MeleeGameSetup.createNetwork(scenario, hostName, table.createResolutionTable(options),
                                                           LobbyTable.createResolutionOptions(options), options.createTemplate(),
                                                           ScrLobbyOptions.DEFAULT_SPEED, false);

        game.setNetworkGameInformation(ScrRoomTestUtils.GAME_NAME, TURN_RATE);

        if (playersCurrent >= 0) {
            game.setJoinedGame(playersCurrent);
        }

        return game;
    }

    /**
     * Creates the native lobby table of a room whose observer, if any, has the native observer id.
     */
    private static @NotNull LobbyTable createNativeStartTable(@NotNull ScrRulesRoom room, boolean observer) {
        LobbyTable table = room.getNativeTable().copy();

        if (observer) {
            MeleeGameSetup.PlayerRecord record = table.getRecord(OBSERVER_SLOT);

            table.setRecord(OBSERVER_SLOT, new MeleeGameSetup.PlayerRecord(OBSERVER_PLAYER_ID, record.getType(), record.getRace(), record.getTeam(),
                                                                           record.getName()));
        }

        return table;
    }

    private static void assertSameSetup(@NotNull MeleeGameSetup expected, @NotNull MeleeGameSetup actual) {
        int[] expectedColors = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        int[] actualColors = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        MeleeGameSetup.PlayerRecord[] expectedRecords = expected.resolve(SEED, expectedColors);
        MeleeGameSetup.PlayerRecord[] actualRecords = actual.resolve(SEED, actualColors);

        Assertions.assertEquals(expectedRecords.length, actualRecords.length);

        for (int index = 0; index < expectedRecords.length; index++) {
            String message = "record " + index;

            Assertions.assertEquals(expectedRecords[index].getPlayerId(), actualRecords[index].getPlayerId(), message);
            Assertions.assertEquals(expectedRecords[index].getType(), actualRecords[index].getType(), message);
            Assertions.assertEquals(expectedRecords[index].getRace(), actualRecords[index].getRace(), message);
            Assertions.assertEquals(expectedRecords[index].getTeam(), actualRecords[index].getTeam(), message);
            Assertions.assertEquals(expectedRecords[index].getName(), actualRecords[index].getName(), message);
        }

        Assertions.assertArrayEquals(expectedColors, actualColors);
        Assertions.assertEquals(expected.getStartSlots(), actual.getStartSlots());
        Assertions.assertArrayEquals(expected.getResolvedCommandSlots(), actual.getResolvedCommandSlots());
        Assertions.assertArrayEquals(expected.getLobbyTypes(), actual.getLobbyTypes());

        for (int playerId = 0; playerId < NETWORK_IDS; playerId++) {
            int observerSlot = expected.getObserverSlot(playerId);

            Assertions.assertEquals(expected.getRoomSlot(playerId), actual.getRoomSlot(playerId), "player " + playerId);
            Assertions.assertEquals(observerSlot, actual.getObserverSlot(playerId), "observer " + playerId);

            if (observerSlot >= PlayerTable.FIRST_OBSERVER_SLOT) {
                Assertions.assertEquals(expected.getObserverName(observerSlot), actual.getObserverName(observerSlot));
            }
        }

        Assertions.assertEquals(expected.getSpeed(), actual.getSpeed());
        Assertions.assertEquals(expected.getNetworkGameName(), actual.getNetworkGameName());
        Assertions.assertEquals(expected.getNetworkTurnRate(), actual.getNetworkTurnRate());
        Assertions.assertEquals(expected.isJoinedGame(), actual.isJoinedGame());
        Assertions.assertEquals(expected.getPlayersCurrent(), actual.getPlayersCurrent());
        Assertions.assertEquals(expected.getGameType(), actual.getGameType());
        Assertions.assertArrayEquals(expected.getTemplateOptions(), actual.getTemplateOptions());
    }

    /**
     * Asserts that each listed member's machine creates the native game setup of the room.
     */
    private static void assertNativeSetups(byte @NotNull [] scenario, @NotNull ScrRulesRoom room, boolean observer,
                                           int @NotNull ... members) throws IOException {
        ScrRoomResolution resolution = new ScrRoomResolution(room.getRoom(), room.getRules().getTable(), SEED);
        LobbyTable nativeTable = createNativeStartTable(room, observer);
        String hostName = nativeTable.getRecord(room.getSlotIndex(HOST)).getName();

        for (int member : members) {
            MeleeGameSetup expected = createNativeSetup(scenario, nativeTable, room.getOptions(), hostName, member == HOST ? -1 : member);
            MeleeGameSetup actual = resolution.createGameSetup(scenario, room.getPeer(member), TURN_RATE, false);

            assertSameSetup(expected, actual);
        }
    }

    private static @NotNull ScrRulesRoom createRoom(byte @NotNull [] scenario, @NotNull RoomGameOptions options) throws IOException {
        return ScrRulesRoom.createMapRoom(scenario, ChkFile.parseTolerant(scenario), options);
    }

    /**
     * Closes the open player slots of the room at its host.
     */
    private static void closeOpenPlayerSlots(@NotNull ScrRulesRoom room) {
        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            if (room.getNativeTable().getRecord(index).getType() != LobbyTable.TYPE_OPEN) {
                continue;
            }

            room.getNativeTable().applySlotState(room.getOptions(), index, LobbyTable.SLOT_CLOSED, room.getSlotIndex(HOST));

            Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(index), SlotState.CLOSED)));
        }
    }

    private static void openObserverSlot(@NotNull ScrRulesRoom room) {
        room.getNativeTable().applySlotState(room.getOptions(), OBSERVER_SLOT, LobbyTable.SLOT_OPEN, room.getSlotIndex(HOST));

        Assertions.assertTrue(room.request(HOST, RoomChange.slotState(room.getSlot(OBSERVER_SLOT), SlotState.OPEN)));
    }

    private static void joinAll(@NotNull ScrRulesRoom room, int @NotNull ... members) {
        for (int member : members) {
            room.join(member);
        }

        room.assertSameTable();
    }

    @Test
    void a_melee_room_with_an_observer_on_a_four_player_map_starts_the_native_game() throws IOException {
        byte[] scenario = readScenario(FOUR_PLAYER_MAP);
        ScrRulesRoom room = createRoom(scenario, RoomGameOptions.MELEE);

        joinAll(room, HOST, FIRST_JOINER, SECOND_JOINER);
        closeOpenPlayerSlots(room);
        openObserverSlot(room);
        joinAll(room, OBSERVER);

        Assertions.assertEquals(OBSERVER_SLOT, room.getSlotIndex(OBSERVER));
        assertNativeSetups(scenario, room, true, HOST, FIRST_JOINER, SECOND_JOINER);
    }

    @Test
    void a_top_vs_bottom_room_on_a_two_player_map_starts_the_native_game() throws IOException {
        byte[] scenario = readScenario(TWO_PLAYER_MAP);
        ScrRulesRoom room = createRoom(scenario, RoomGameOptions.TOP_VS_BOTTOM_1);

        joinAll(room, HOST, FIRST_JOINER);
        assertNativeSetups(scenario, room, false, HOST, FIRST_JOINER);
    }
}
