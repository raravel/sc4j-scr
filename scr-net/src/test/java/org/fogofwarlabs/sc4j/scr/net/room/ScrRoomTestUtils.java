package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Builds the generated scenarios and rooms of the room tests and compares lobby tables.
 */
final class ScrRoomTestUtils {
    /**
     * The scenario's tileset and size.
     */
    static final int TILESET = 1;
    static final int MAP_SIZE = 128;

    /**
     * The melee scenario: four human slots whose players choose the race, four unused slots.
     */
    static final int @NotNull [] MELEE_OWNERS = {6, 6, 6, 6, 0, 0, 0, 0};
    static final int @NotNull [] MELEE_RACES = {5, 5, 5, 5, 0, 0, 0, 0};
    static final int @NotNull [] MELEE_FORCES = {0, 0, 0, 0, 0, 0, 0, 0};
    /**
     * The forces scenario: human slots in two forces (slots {@code 0} and {@code 2} choose the race, slot {@code 1} is Terran, slot
     * {@code 3} Protoss) and a computer of the first force.
     */
    static final int @NotNull [] FORCES_OWNERS = {6, 6, 6, 6, 5, 0, 0, 0};
    static final int @NotNull [] FORCES_RACES = {5, 1, 5, 2, 0, 0, 0, 0};
    static final int @NotNull [] FORCES_FORCES = {0, 1, 1, 0, 0, 0, 0, 0};

    /**
     * {@code Team Melee(1).got}: two teams of four slots.
     */
    static final @NotNull RoomGameOptions TEAM_MELEE_2 = RoomGameOptions.parse(HexFormat.of().parseHex(
            "0b0001000200000001010102020001010201000000000032000000" + "0000000000"
    ));

    /**
     * The game name of the test rooms and their session's turns.
     */
    static final @NotNull String GAME_NAME = "Room";
    static final int TICKS_PER_TURN = 2;
    static final int LATENCY_TURNS = 2;

    private static final int FORC_SIZE = 20;
    private static final int FORC_NAMES_OFFSET = 8;
    private static final @NotNull String FORCE_NAME = "Top";
    private static final int FORCE_NAME_STRING = 1;

    /**
     * Creates the raw scenario file of a generated map: tileset, size, owners, races, forces and the first force's name.
     *
     * @param owners the eight owner types
     * @param races  the eight races
     * @param forces the eight forces
     * @return the scenario bytes
     */
    static byte @NotNull [] createScenarioData(int @NotNull [] owners, int @NotNull [] races, int @NotNull [] forces) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] ownerSection = new byte[LobbyTable.RECORDS];
        byte[] raceSection = new byte[LobbyTable.RECORDS];
        byte[] forceSection = new byte[FORC_SIZE];
        byte[] name = FORCE_NAME.getBytes(StandardCharsets.US_ASCII);

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            ownerSection[slot] = (byte) owners[slot];
            raceSection[slot]  = (byte) races[slot];
            forceSection[slot] = (byte) forces[slot];
        }

        forceSection[FORC_NAMES_OFFSET] = FORCE_NAME_STRING;

        writeSection(data, ChkFile.TILESET_SECTION, ByteBuffer.allocate(Short.BYTES).order(ByteOrder.LITTLE_ENDIAN).putShort((short) TILESET).array());
        writeSection(data, ChkFile.DIMENSIONS_SECTION, ByteBuffer.allocate(2 * Short.BYTES)
                                                                 .order(ByteOrder.LITTLE_ENDIAN)
                                                                 .putShort((short) MAP_SIZE)
                                                                 .putShort((short) MAP_SIZE)
                                                                 .array());
        writeSection(data, ChkFile.OWNER_SECTION, ownerSection);
        writeSection(data, ChkFile.RACE_SECTION, raceSection);
        writeSection(data, ChkFile.FORCE_SECTION, forceSection);
        // One string after the string count and its offset, with its NUL.
        writeSection(data, ChkFile.STRING_SECTION, ByteBuffer.allocate(2 * Short.BYTES + name.length + 1)
                                                             .order(ByteOrder.LITTLE_ENDIAN)
                                                             .putShort((short) 1)
                                                             .putShort((short) (2 * Short.BYTES))
                                                             .put(name)
                                                             .array());

        return data.toByteArray();
    }

    private static void writeSection(@NotNull ByteArrayOutputStream data, @NotNull String name, byte @NotNull [] payload) {
        data.writeBytes(name.getBytes(StandardCharsets.US_ASCII));
        data.writeBytes(ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.length).array());
        data.writeBytes(payload);
    }

    /**
     * Parses a generated scenario.
     *
     * @param data the scenario bytes
     * @return the scenario
     * @throws IOException if the bytes are no scenario
     */
    static @NotNull ChkFile parseScenario(byte @NotNull [] data) throws IOException {
        return ChkFile.parse(data);
    }

    /**
     * Creates a room without members of a table: a room slot for every record of the table, the table's game options at the fastest speed.
     *
     * @param map   the room's map
     * @param table the room's lobby table
     * @return the created {@link RoomState} instance
     */
    static @NotNull RoomState createRoom(@NotNull MapReference map, @NotNull ScrRoomTable table) {
        ScrLobbyOptions options = new ScrLobbyOptions(table.getOptions(), ScrLobbyOptions.DEFAULT_SPEED, GAME_NAME, 0);

        return table.createRoom(map, options, SessionRules.turnBased(new TurnSchedule(TICKS_PER_TURN, LATENCY_TURNS)));
    }

    /**
     * Asserts that two lobby tables have the same records (Random and the selectable race count as one race) and the same slot colours.
     *
     * @param expected the expected table
     * @param actual   the actual table
     */
    static void assertSameTable(@NotNull LobbyTable expected, @NotNull LobbyTable actual) {
        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            MeleeGameSetup.PlayerRecord expectedRecord = expected.getRecord(index);
            MeleeGameSetup.PlayerRecord actualRecord = actual.getRecord(index);
            String message = "record " + index;

            Assertions.assertEquals(expectedRecord.getType(), actualRecord.getType(), message);
            Assertions.assertEquals(normalizeRace(expectedRecord.getRace()), normalizeRace(actualRecord.getRace()), message);
            Assertions.assertEquals(expectedRecord.getTeam(), actualRecord.getTeam(), message);

            if (isHeld(expectedRecord.getType())) {
                Assertions.assertEquals(expectedRecord.getPlayerId(), actualRecord.getPlayerId(), message);
                Assertions.assertEquals(expectedRecord.getName(), actualRecord.getName(), message);
            }
        }

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(expected.getColor(slot), actual.getColor(slot), "color " + slot);
        }
    }

    /**
     * Tells whether a record type holds a player.
     *
     * @param type the record type
     * @return {@code true} if the type is human or observer, {@code false} otherwise
     */
    static boolean isHeld(int type) {
        return type == PlayerTypes.HUMAN || type == LobbyTable.TYPE_OBSERVER;
    }

    private static int normalizeRace(int race) {
        return race == LobbyResolution.SELECTABLE_RACE ? ScrRaceIds.RANDOM : race;
    }


    private ScrRoomTestUtils() {
    }
}
