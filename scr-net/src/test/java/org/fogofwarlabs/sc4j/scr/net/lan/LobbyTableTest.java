package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/**
 * Verifies the lobby table of a game room on generated scenarios: the game settings {@code 0x4a} and the lobby data {@code 0x69} it
 * derives from a map and game options, the request checks, the host's slot changes, the placement of joining players, and the hosted
 * {@link LanLobby} that answers with the table of its setup.
 */
final class LobbyTableTest {
    private static final @NotNull String HOST_NAME = "B";
    private static final @NotNull String JOINER_NAME = "A";
    private static final @NotNull String OBSERVER_NAME = "C";

    private static final int HOST_PLAYER = 0;
    private static final int JOINER_PLAYER = 1;
    private static final int OBSERVER_PLAYER = 2;
    private static final int NO_PLAYER = -1;
    private static final int NO_SLOT = -1;

    /**
     * The generated scenarios' tileset (platform, which hides the colours {@code 0x14} and {@code 0x15}) and size in tiles, as the recorded
     * map's.
     */
    private static final int TILESET = 1;
    private static final int MAP_SIZE = 128;
    /**
     * The {@code FORC} section: eight force bytes, four force name string WORDs, four force flags; the first force's flags and its name,
     * the scenario's one string.
     */
    private static final int FORC_SIZE = 20;
    private static final int FORC_NAMES_OFFSET = 8;
    private static final int FORC_FLAGS_OFFSET = 16;
    private static final int FIRST_FORCE_FLAGS = 1;
    private static final @NotNull String FORCE_NAME = "Top";
    private static final int FORCE_NAME_STRING = 1;

    /**
     * The two-player scenario, as the recorded map: two human slots whose players choose the race, six unused slots.
     */
    private static final int @NotNull [] TWO_PLAYER_OWNERS = {6, 6, 0, 0, 0, 0, 0, 0};
    private static final int @NotNull [] TWO_PLAYER_RACES = {5, 5, 1, 1, 0, 2, 1, 0};
    private static final int @NotNull [] TWO_PLAYER_FORCES = {0, 0, 0, 0, 0, 0, 0, 0};
    /**
     * The forces scenario: human slots in two forces (slots {@code 0} and {@code 2} choose the race, slot {@code 1} is Terran, slot
     * {@code 3} Protoss) and a computer of the first force.
     */
    private static final int @NotNull [] FORCES_OWNERS = {6, 6, 6, 6, 5, 0, 0, 0};
    private static final int @NotNull [] FORCES_RACES = {5, 1, 5, 2, 0, 0, 0, 0};
    private static final int @NotNull [] FORCES_FORCES = {0, 1, 1, 0, 0, 0, 0, 0};
    /**
     * The game settings {@code 0x4a} of the forces scenario under Use Map Settings: id, tileset, width, height, template types and races,
     * saved types, map forces and force flags, the selectable-race bytes.
     */
    private static final @NotNull String FORCES_GAME_SETTINGS = "4a" + "0100" + "8000" + "8000" +
                                                                "060606060500000000000000" + "070107020000000000000000" +
                                                                "060606060500000000000000" + "010202010100000001000000" +
                                                                "0100010000000000";

    /**
     * The offset of the tileset in the game settings {@code 0x4a}, and of the lobby data in its command {@code 0x69}, after the ids.
     */
    private static final int SETTINGS_TILESET_OFFSET = 1;
    private static final int LOBBY_DATA_OFFSET = 1;

    /**
     * {@code Team Melee(1).got}: two teams of four slots.
     */
    private static final @NotNull RoomGameOptions TEAM_MELEE_2 = RoomGameOptions.parse(HexFormat.of().parseHex(
            "0b0001000200000001010102020001010201000000000032000000" + "0000000000"
    ));

    /**
     * The {@code CRGB} section: eight RGB triples, then eight colour modes.
     */
    private static final int CRGB_SIZE = 32;
    private static final int CRGB_MODES = 24;
    private static final int CRGB_TRIPLE_SIZE = 3;
    private static final int CRGB_RANDOM = 0;
    private static final int CRGB_PLAYER_CHOICE = 1;
    private static final int CRGB_MAP_COLOR = 2;
    private static final int CRGB_COLOR_INDEX = 3;
    /**
     * The slots of the generated {@code CRGB} section: the map's own colour, a colour index, a random colour, the player's choice and a colour
     * index past the last colour.
     */
    private static final int MAP_COLOR_SLOT = 0;
    private static final int COLOR_INDEX_SLOT = 1;
    private static final int RANDOM_COLOR_SLOT = 2;
    private static final int CHOSEN_COLOR_SLOT = 3;
    private static final int INVALID_INDEX_SLOT = 4;
    private static final int MAP_ORANGE = 0xFF8000;
    private static final int PINK_COLOR = 15;
    private static final int INVALID_COLOR_INDEX = 0x20;

    private static final int HOST_SLOT = 0;
    private static final int JOINER_SLOT = 1;
    private static final int SECOND_SLOT = 2;
    private static final int THIRD_SLOT = 3;
    private static final int FOURTH_SLOT = 4;
    private static final int FIFTH_SLOT = 5;
    private static final int LAST_SLOT = 7;
    private static final int FIRST_OBSERVER_RECORD = 8;
    private static final int LAST_OBSERVER_RECORD = 11;

    private static final int MELEE_FORCE = 0;
    private static final int TOP_FORCE = 1;
    private static final int BOTTOM_FORCE = 2;

    /**
     * The colours of the colour check: the reserved colour, the platform's hidden colours, a colour and its similar colours, and other free colours.
     */
    private static final int RESERVED_COLOR = 0xE;
    private static final int FIRST_HIDDEN_COLOR = 0x14;
    private static final int SECOND_HIDDEN_COLOR = 0x15;
    private static final int FREE_COLOR = 0;
    private static final int USED_COLOR = 1;
    private static final int USED_SIMILAR_COLOR = 0xD;
    private static final int USED_OTHER_SIMILAR_COLOR = 0x12;
    private static final int CHOSEN_COLOR = 2;
    private static final int CHOSEN_SIMILAR_COLOR = 8;
    private static final int OTHER_COLOR = 3;
    private static final int SECOND_OTHER_COLOR = 4;

    private static final int SLOT_ID_FIRST_OBSERVER = 0x80;
    private static final int SLOT_ID_LAST_OBSERVER = 0x83;
    private static final int SAVED_SLOT = 3;
    private static final int OTHER_SAVED_SLOT = 4;

    private static @NotNull ChkFile createScenario(int @NotNull [] owners, int @NotNull [] races, int @NotNull [] forces, byte @Nullable [] colors) throws IOException {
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
        forceSection[FORC_FLAGS_OFFSET] = FIRST_FORCE_FLAGS;

        writeSection(data, ChkFile.TILESET_SECTION, ByteBuffer.allocate(Short.BYTES)
                                                              .order(ByteOrder.LITTLE_ENDIAN)
                                                              .putShort((short) TILESET)
                                                              .array());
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

        if (colors != null) {
            writeSection(data, ChkFile.PLAYER_COLORS_SECTION, colors);
        }

        return ChkFile.parse(data.toByteArray());
    }

    private static void writeSection(@NotNull ByteArrayOutputStream data, @NotNull String name, byte @NotNull [] payload) {
        data.writeBytes(name.getBytes(StandardCharsets.US_ASCII));
        data.writeBytes(ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.length).array());
        data.writeBytes(payload);
    }

    private static @NotNull ChkFile createTwoPlayerScenario() throws IOException {
        return createScenario(TWO_PLAYER_OWNERS, TWO_PLAYER_RACES, TWO_PLAYER_FORCES, null);
    }

    private static @NotNull ChkFile createForcesScenario() throws IOException {
        return createScenario(FORCES_OWNERS, FORCES_RACES, FORCES_FORCES, null);
    }

    private static @NotNull ChkFile createColorsScenario() throws IOException {
        byte[] colors = new byte[CRGB_SIZE];

        colors[MAP_COLOR_SLOT * CRGB_TRIPLE_SIZE]         = (byte) (MAP_ORANGE >>> Short.SIZE);
        colors[MAP_COLOR_SLOT * CRGB_TRIPLE_SIZE + 1]     = (byte) (MAP_ORANGE >>> Byte.SIZE);
        colors[COLOR_INDEX_SLOT * CRGB_TRIPLE_SIZE + 2]   = PINK_COLOR;
        colors[INVALID_INDEX_SLOT * CRGB_TRIPLE_SIZE + 2] = INVALID_COLOR_INDEX;

        Arrays.fill(colors, CRGB_MODES, CRGB_SIZE, (byte) CRGB_PLAYER_CHOICE);

        colors[CRGB_MODES + MAP_COLOR_SLOT]     = CRGB_MAP_COLOR;
        colors[CRGB_MODES + COLOR_INDEX_SLOT]   = CRGB_COLOR_INDEX;
        colors[CRGB_MODES + RANDOM_COLOR_SLOT]  = CRGB_RANDOM;
        colors[CRGB_MODES + INVALID_INDEX_SLOT] = CRGB_COLOR_INDEX;

        return createScenario(TWO_PLAYER_OWNERS, TWO_PLAYER_RACES, TWO_PLAYER_FORCES, colors);
    }

    private static int placePlayer(@NotNull LobbyTable table, @NotNull RoomGameOptions options, int playerId, @NotNull String name) {
        return table.placePlayer(options, new boolean[LobbyTable.RECORDS], null, null, playerId, name, 0, 0);
    }

    private static @NotNull LobbyTable createHostedTable(@NotNull ChkFile map, @NotNull RoomGameOptions options) {
        LobbyTable table = LobbyTable.create(map, options);

        placePlayer(table, options, HOST_PLAYER, HOST_NAME);

        return table;
    }

    private static void assertRecord(int playerId, int type, int race, int team, @NotNull String name, MeleeGameSetup.@NotNull PlayerRecord actual) {
        assertRecord(new MeleeGameSetup.PlayerRecord(playerId, type, race, team, name), actual, "record");
    }

    private static void assertRecord(MeleeGameSetup.@NotNull PlayerRecord expected, MeleeGameSetup.@NotNull PlayerRecord actual,
                                     @NotNull String where) {
        Assertions.assertEquals(expected.getPlayerId(), actual.getPlayerId(), where);
        Assertions.assertEquals(expected.getType(), actual.getType(), where);
        Assertions.assertEquals(expected.getRace(), actual.getRace(), where);
        Assertions.assertEquals(expected.getTeam(), actual.getTeam(), where);
        Assertions.assertEquals(expected.getName(), actual.getName(), where);
    }

    private static void assertResolutionTable(LobbyResolution.@NotNull Table expected, LobbyResolution.@NotNull Table actual) {
        Assertions.assertEquals(expected.tileset, actual.tileset);
        Assertions.assertArrayEquals(expected.playerId, actual.playerId);
        Assertions.assertArrayEquals(expected.type, actual.type);
        Assertions.assertArrayEquals(expected.race, actual.race);
        Assertions.assertArrayEquals(expected.team, actual.team);
        Assertions.assertArrayEquals(expected.name, actual.name);
        Assertions.assertArrayEquals(expected.templateType, actual.templateType);
        Assertions.assertArrayEquals(expected.templateRace, actual.templateRace);
        Assertions.assertArrayEquals(expected.savedType, actual.savedType);
        Assertions.assertArrayEquals(expected.templateTeam, actual.templateTeam);
        Assertions.assertArrayEquals(expected.observerId, actual.observerId);
        Assertions.assertArrayEquals(expected.observerName, actual.observerName);
        Assertions.assertArrayEquals(expected.selectableRace, actual.selectableRace);
        Assertions.assertArrayEquals(expected.lobbyColor, actual.lobbyColor);
        Assertions.assertArrayEquals(expected.colorLock, actual.colorLock);
        Assertions.assertArrayEquals(expected.colorKept, actual.colorKept);
        Assertions.assertArrayEquals(expected.mapColor, actual.mapColor);
        Assertions.assertArrayEquals(expected.forceFlags, actual.forceFlags);
        Assertions.assertEquals(expected.customColorFlag, actual.customColorFlag);
    }

    private static void assertHostedLobby(@NotNull ChkFile map, @NotNull RoomGameOptions options) {
        LobbyTable table = createHostedTable(map, options);
        InMemoryLanScenario network = new InMemoryLanScenario(1);

        network.host(LanLobby.Setup.create(map, options,
                                           HOST_NAME,
                                           LanTestResources.CAPTURED_MAP_FILE_NAME,
                                           LanTestResources.CAPTURED_MAP_FILE_SIZE, LanTestResources.CAPTURED_MAP_CHECKSUM),
                     options.encode(), null);

        LanLobby host = network.lobbies[0];

        Assertions.assertNotNull(host);
        Assertions.assertEquals(HOST_SLOT, host.getLocalPlayerSlot());

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            assertRecord(table.getRecord(index), host.getRecord(index), "record " + index);
            Assertions.assertEquals(table.isComputerSlotAllowed(options, index), host.isComputerSlotAllowed(index), "record " + index);
        }

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(table.getColor(slot), host.getColor(slot));
            Assertions.assertEquals(table.isColorLocked(slot), host.isColorLocked(slot));
            Assertions.assertEquals(table.isRaceSelectable(slot), host.isRaceSelectable(slot));

            for (int color = 0; color <= LobbyTable.COLOR_MAP_SPECIFIED; color++) {
                Assertions.assertEquals(table.isColorAvailable(color, slot), host.isColorAvailable(color, slot), "color " + color);
            }

            for (int race = 0; race <= LobbyResolution.SELECTABLE_RACE; race++) {
                Assertions.assertEquals(table.isRaceChangeAllowed(options, slot, race, HOST_SLOT, false),
                                        host.isRaceChangeAllowed(slot, race, HOST_SLOT), "race " + race);
            }
        }

        assertResolutionTable(table.createResolutionTable(options), host.createResolutionTable());
    }


    @Test
    void a_top_vs_bottom_table_with_its_host_derives_the_recorded_lobby() throws IOException {
        ChkFile map = createTwoPlayerScenario();
        LobbyTable table = LobbyTable.create(map, RoomGameOptions.TOP_VS_BOTTOM_1);
        LanLobby.Setup recorded = LanTestResources.createCapturedLobbySetup(HOST_NAME);

        Assertions.assertEquals(HOST_SLOT, placePlayer(table, RoomGameOptions.TOP_VS_BOTTOM_1, HOST_PLAYER, HOST_NAME));
        Assertions.assertEquals(HexFormat.of().formatHex(recorded.getGameSettings()), HexFormat.of().formatHex(table.getGameSettings()));
        Assertions.assertArrayEquals(LobbyTable.createEmpty().getLobbyData(), table.getLobbyData(), "every color is the player's choice");

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            assertRecord(recorded.getRecord(index), table.getRecord(index), "record " + index);
        }

        LanLobby.Setup setup = LanLobby.Setup.create(map, RoomGameOptions.TOP_VS_BOTTOM_1,
                                                     HOST_NAME,
                                                     LanTestResources.CAPTURED_MAP_FILE_NAME,
                                                     LanTestResources.CAPTURED_MAP_FILE_SIZE, LanTestResources.CAPTURED_MAP_CHECKSUM);

        Assertions.assertArrayEquals(table.getGameSettings(), setup.getGameSettings());

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            assertRecord(table.getRecord(index), setup.getRecord(index), "setup record " + index);
        }
    }

    @Test
    void use_map_settings_keeps_the_map_types_forces_and_colors() throws IOException {
        ChkFile map = createForcesScenario();
        LobbyTable table = LobbyTable.create(map, RoomGameOptions.USE_MAP_SETTINGS);

        Assertions.assertEquals(FORCES_GAME_SETTINGS, HexFormat.of().formatHex(table.getGameSettings()));
        Assertions.assertEquals(TOP_FORCE, table.getMapForce(HOST_SLOT));
        Assertions.assertEquals(BOTTOM_FORCE, table.getMapForce(JOINER_SLOT));

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(FORCES_OWNERS[slot], table.getRecord(slot).getType());
            Assertions.assertEquals(FORCES_OWNERS[slot], table.getTemplateType(slot));
            Assertions.assertEquals(table.getMapForce(slot), table.getRecord(slot).getTeam());
            Assertions.assertEquals(LobbyTable.COLOR_MAP_SPECIFIED, table.getColor(slot), "a map without colors keeps its own");
            Assertions.assertTrue(table.isColorLocked(slot));
        }

        Assertions.assertTrue(table.isRaceSelectable(HOST_SLOT));
        Assertions.assertFalse(table.isRaceSelectable(JOINER_SLOT));

        LobbyResolution.Table resolution = table.createResolutionTable(RoomGameOptions.USE_MAP_SETTINGS);

        Assertions.assertFalse(resolution.customColorFlag);
        Assertions.assertTrue(resolution.colorKept[HOST_SLOT]);
        Assertions.assertEquals(TILESET, resolution.tileset);

        byte[][] names = LobbyTable.readForceNames(map);

        Assertions.assertEquals(FORCE_NAME, new String(names[0], StandardCharsets.US_ASCII));
        Assertions.assertEquals(0, names[1].length, "a force without a name string reads empty");
    }

    @Test
    void a_color_section_fixes_and_locks_the_slot_colors() throws IOException {
        LobbyTable table = createHostedTable(createColorsScenario(), RoomGameOptions.MELEE);

        Assertions.assertEquals(LobbyTable.COLOR_MAP_SPECIFIED, table.getColor(MAP_COLOR_SLOT));
        Assertions.assertTrue(table.isColorLocked(MAP_COLOR_SLOT));
        Assertions.assertEquals(PINK_COLOR, table.getColor(COLOR_INDEX_SLOT));
        Assertions.assertTrue(table.isColorLocked(COLOR_INDEX_SLOT));
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(RANDOM_COLOR_SLOT));
        Assertions.assertTrue(table.isColorLocked(RANDOM_COLOR_SLOT));
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(CHOSEN_COLOR_SLOT));
        Assertions.assertFalse(table.isColorLocked(CHOSEN_COLOR_SLOT), "the player chooses the color");
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(INVALID_INDEX_SLOT), "an index past the last color is Random");
        Assertions.assertTrue(table.isColorLocked(INVALID_INDEX_SLOT));

        LobbyResolution.Table resolution = table.createResolutionTable(RoomGameOptions.MELEE);

        Assertions.assertTrue(resolution.customColorFlag, "a CRGB section sets the custom color flag");
        Assertions.assertTrue(resolution.colorKept[MAP_COLOR_SLOT]);
        Assertions.assertEquals(MAP_ORANGE, resolution.mapColor[MAP_COLOR_SLOT], "the lobby data carries the map color");
        Assertions.assertFalse(resolution.colorKept[COLOR_INDEX_SLOT]);
        Assertions.assertEquals(-1, resolution.mapColor[COLOR_INDEX_SLOT]);

        Assertions.assertEquals(NO_SLOT, table.applyColorRequest(RoomGameOptions.MELEE, HOST_SLOT, OTHER_COLOR, HOST_SLOT, false),
                                "a locked color refuses every change");
    }

    @Test
    void the_color_check_refuses_reserved_hidden_used_and_similar_colors() throws IOException {
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), RoomGameOptions.TOP_VS_BOTTOM_1);

        placePlayer(table, RoomGameOptions.TOP_VS_BOTTOM_1, JOINER_PLAYER, JOINER_NAME);

        Assertions.assertFalse(table.isColorAvailable(RESERVED_COLOR, HOST_SLOT));
        Assertions.assertFalse(table.isColorAvailable(FIRST_HIDDEN_COLOR, HOST_SLOT), "the platform hides the color");
        Assertions.assertFalse(table.isColorAvailable(SECOND_HIDDEN_COLOR, HOST_SLOT), "the platform hides the color");
        Assertions.assertTrue(table.isColorAvailable(FREE_COLOR, HOST_SLOT));

        table.setColor(JOINER_SLOT, USED_COLOR);
        table.setColor(SECOND_SLOT, OTHER_COLOR);

        Assertions.assertFalse(table.isColorAvailable(USED_COLOR, HOST_SLOT));
        Assertions.assertFalse(table.isColorAvailable(USED_SIMILAR_COLOR, HOST_SLOT));
        Assertions.assertFalse(table.isColorAvailable(USED_OTHER_SIMILAR_COLOR, HOST_SLOT));
        Assertions.assertTrue(table.isColorAvailable(USED_COLOR, JOINER_SLOT), "a slot's own color stays available to it");
        Assertions.assertTrue(table.isColorAvailable(OTHER_COLOR, HOST_SLOT), "an unused slot's color is free");
        Assertions.assertTrue(table.isColorAvailable(CHOSEN_COLOR, HOST_SLOT));
    }

    @Test
    void color_requests_follow_the_owner_rule() throws IOException {
        RoomGameOptions options = RoomGameOptions.TOP_VS_BOTTOM_1;
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), options);

        placePlayer(table, options, JOINER_PLAYER, JOINER_NAME);

        Assertions.assertEquals(HOST_SLOT, table.applyColorRequest(options, HOST_SLOT, CHOSEN_COLOR, HOST_SLOT, false));
        Assertions.assertEquals(CHOSEN_COLOR, table.getColor(HOST_SLOT));
        Assertions.assertEquals(NO_SLOT, table.applyColorRequest(options, JOINER_SLOT, SECOND_OTHER_COLOR, HOST_SLOT, false),
                                "the host's request for a human");
        Assertions.assertEquals(JOINER_SLOT, table.applyColorRequest(options, JOINER_SLOT, CHOSEN_SIMILAR_COLOR, JOINER_SLOT, false));
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(JOINER_SLOT), "a color too similar to another sets Random");
        Assertions.assertEquals(JOINER_SLOT, table.applyColorRequest(options, JOINER_SLOT, SECOND_OTHER_COLOR, JOINER_SLOT, false));
        Assertions.assertEquals(SECOND_OTHER_COLOR, table.getColor(JOINER_SLOT));
        Assertions.assertEquals(NO_SLOT, table.applyColorRequest(options, JOINER_SLOT, LobbyTable.COLOR_COUNT, JOINER_SLOT, false));
        Assertions.assertEquals(NO_SLOT, table.applyColorRequest(options, JOINER_SLOT, FREE_COLOR, JOINER_SLOT, true),
                                "a saved game keeps its colors");
        Assertions.assertEquals(NO_SLOT, table.applyColorRequest(options, FIRST_OBSERVER_RECORD, FREE_COLOR, JOINER_SLOT, false));
    }

    @Test
    void race_requests_follow_the_game_type_and_the_owner_rule() throws IOException {
        RoomGameOptions options = RoomGameOptions.TOP_VS_BOTTOM_1;
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), options);

        placePlayer(table, options, JOINER_PLAYER, JOINER_NAME);

        Assertions.assertTrue(table.isRaceChangeAllowed(options, HOST_SLOT, ScrRaceIds.ZERG, HOST_SLOT, false));
        Assertions.assertTrue(table.isRaceChangeAllowed(options, HOST_SLOT, ScrRaceIds.RANDOM, HOST_SLOT, false));
        Assertions.assertTrue(table.isRaceChangeAllowed(options, HOST_SLOT, LobbyResolution.SELECTABLE_RACE, HOST_SLOT, false));
        Assertions.assertFalse(table.isRaceChangeAllowed(options, HOST_SLOT, ScrRaceIds.INDEPENDENT, HOST_SLOT, false));
        Assertions.assertFalse(table.isRaceChangeAllowed(options, JOINER_SLOT, ScrRaceIds.ZERG, HOST_SLOT, false), "the host's request for a human");
        Assertions.assertTrue(table.isRaceChangeAllowed(options, JOINER_SLOT, ScrRaceIds.TERRAN, JOINER_SLOT, false));
        Assertions.assertFalse(table.isRaceChangeAllowed(options, JOINER_SLOT, ScrRaceIds.TERRAN, JOINER_SLOT, true), "a saved game keeps its races");
        Assertions.assertFalse(table.isRaceChangeAllowed(options, FIRST_OBSERVER_RECORD, ScrRaceIds.TERRAN, JOINER_SLOT, false));
        Assertions.assertEquals(List.of(JOINER_SLOT), table.applyRaceRequest(options, JOINER_SLOT, ScrRaceIds.TERRAN));
        assertRecord(JOINER_PLAYER, PlayerTypes.HUMAN, ScrRaceIds.TERRAN, BOTTOM_FORCE, JOINER_NAME, table.getRecord(JOINER_SLOT));

        LobbyTable mapTable = createHostedTable(createForcesScenario(), RoomGameOptions.USE_MAP_SETTINGS);

        Assertions.assertEquals(JOINER_SLOT, placePlayer(mapTable, RoomGameOptions.USE_MAP_SETTINGS, JOINER_PLAYER, JOINER_NAME));
        Assertions.assertTrue(mapTable.isRaceChangeAllowed(RoomGameOptions.USE_MAP_SETTINGS, HOST_SLOT, ScrRaceIds.ZERG, HOST_SLOT, false));
        Assertions.assertFalse(mapTable.isRaceChangeAllowed(RoomGameOptions.USE_MAP_SETTINGS, JOINER_SLOT, ScrRaceIds.ZERG, JOINER_SLOT, false),
                               "the map fixes the slot's race");
    }

    @Test
    void computers_take_player_slots_by_the_game_type_and_the_map() throws IOException {
        RoomGameOptions options = RoomGameOptions.USE_MAP_SETTINGS;
        LobbyTable table = LobbyTable.create(createForcesScenario(), options);
        LobbyTable meleeTable = LobbyTable.create(createTwoPlayerScenario(), RoomGameOptions.MELEE);

        Assertions.assertTrue(meleeTable.isComputerSlotAllowed(RoomGameOptions.MELEE, LAST_SLOT));
        Assertions.assertFalse(meleeTable.isComputerSlotAllowed(RoomGameOptions.MELEE, FIRST_OBSERVER_RECORD));
        Assertions.assertFalse(table.isComputerSlotAllowed(options, SECOND_SLOT), "a map's human slot");

        LobbyTable fixedTable = table.copy();

        Assertions.assertEquals(List.of(THIRD_SLOT), fixedTable.applySlotState(options, THIRD_SLOT, LobbyTable.SLOT_COMPUTER, NO_SLOT));
        assertRecord(NO_PLAYER, PlayerTypes.EITHER_PREFER_COMPUTER, ScrRaceIds.RANDOM, TOP_FORCE, "", fixedTable.getRecord(THIRD_SLOT));

        table.setComputersInHumanSlotsAllowed(true);

        Assertions.assertTrue(table.isComputerSlotAllowed(options, SECOND_SLOT));
        Assertions.assertFalse(table.isComputerSlotAllowed(options, FOURTH_SLOT), "a map's computer slot");
        Assertions.assertFalse(table.isComputerSlotAllowed(options, FIRST_OBSERVER_RECORD));
        Assertions.assertEquals(List.of(SECOND_SLOT), table.applySlotState(options, SECOND_SLOT, LobbyTable.SLOT_COMPUTER, NO_SLOT));
        assertRecord(NO_PLAYER, PlayerTypes.EITHER_PREFER_COMPUTER, ScrRaceIds.RANDOM, BOTTOM_FORCE, "", table.getRecord(SECOND_SLOT));
        Assertions.assertEquals(List.of(THIRD_SLOT), table.applySlotState(options, THIRD_SLOT, LobbyTable.SLOT_COMPUTER, NO_SLOT));
        assertRecord(NO_PLAYER, PlayerTypes.EITHER_PREFER_COMPUTER, ScrRaceIds.PROTOSS, TOP_FORCE, "", table.getRecord(THIRD_SLOT));
        Assertions.assertEquals(List.of(THIRD_SLOT), table.applySlotState(options, THIRD_SLOT, LobbyTable.SLOT_OPEN, NO_SLOT));
        assertRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, ScrRaceIds.PROTOSS, TOP_FORCE, "", table.getRecord(THIRD_SLOT));
        Assertions.assertEquals(LobbyTable.COLOR_MAP_SPECIFIED, table.getColor(THIRD_SLOT), "a locked color stays");
    }

    @Test
    void slot_states_return_a_slot_to_its_template_record() throws IOException {
        RoomGameOptions options = RoomGameOptions.TOP_VS_BOTTOM_1;
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), options);

        table.setColor(JOINER_SLOT, OTHER_COLOR);

        Assertions.assertEquals(List.of(JOINER_SLOT), table.applySlotState(options, JOINER_SLOT, LobbyTable.SLOT_COMPUTER, HOST_SLOT));
        assertRecord(NO_PLAYER, PlayerTypes.EITHER_PREFER_COMPUTER, ScrRaceIds.RANDOM, BOTTOM_FORCE, "", table.getRecord(JOINER_SLOT));
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(JOINER_SLOT));
        Assertions.assertEquals(List.of(), table.applySlotState(options, JOINER_SLOT, LobbyTable.SLOT_COMPUTER, HOST_SLOT), "already a computer");
        Assertions.assertEquals(List.of(), table.applySlotState(options, HOST_SLOT, LobbyTable.SLOT_CLOSED, NO_SLOT), "a human's slot");
        Assertions.assertEquals(JOINER_SLOT, table.applyColorRequest(options, JOINER_SLOT, SECOND_OTHER_COLOR, HOST_SLOT, false),
                                "the host's computer");
        Assertions.assertEquals(SECOND_OTHER_COLOR, table.getColor(JOINER_SLOT));
        Assertions.assertEquals(List.of(JOINER_SLOT), table.applySlotState(options, JOINER_SLOT, LobbyTable.SLOT_CLOSED, HOST_SLOT));
        assertRecord(NO_PLAYER, PlayerTypes.CLOSED, ScrRaceIds.RANDOM, BOTTOM_FORCE, "", table.getRecord(JOINER_SLOT));
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(JOINER_SLOT));
        Assertions.assertEquals(List.of(FIRST_OBSERVER_RECORD), table.applySlotState(options, FIRST_OBSERVER_RECORD, LobbyTable.SLOT_OPEN, HOST_SLOT));
        assertRecord(NO_PLAYER, LobbyTable.TYPE_OBSERVER_OPEN, 0, MELEE_FORCE, "", table.getRecord(FIRST_OBSERVER_RECORD));
    }

    @Test
    void a_team_game_changes_a_whole_force_with_a_computer() throws IOException {
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), TEAM_MELEE_2);

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(slot < FOURTH_SLOT ? TOP_FORCE : BOTTOM_FORCE, table.getRecord(slot).getTeam());
        }

        Assertions.assertEquals(FOURTH_SLOT, table.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, BOTTOM_FORCE));
        Assertions.assertEquals(NO_SLOT, table.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, TOP_FORCE), "the host's own team");
        Assertions.assertNull(table.applySlotState(TEAM_MELEE_2, JOINER_SLOT, LobbyTable.SLOT_COMPUTER, HOST_SLOT), "a human holds the force");
        Assertions.assertEquals(List.of(FOURTH_SLOT, FIFTH_SLOT, FIFTH_SLOT + 1, LAST_SLOT),
                                table.applySlotState(TEAM_MELEE_2, FIFTH_SLOT, LobbyTable.SLOT_COMPUTER, HOST_SLOT));
        Assertions.assertTrue(table.hasComputer(BOTTOM_FORCE));
        Assertions.assertTrue(table.hasComputerSlot(BOTTOM_FORCE));
        Assertions.assertFalse(table.hasComputer(TOP_FORCE));
        Assertions.assertEquals(NO_SLOT, table.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, BOTTOM_FORCE), "a team with a computer");
        Assertions.assertEquals(LAST_SLOT, table.applyColorRequest(TEAM_MELEE_2, FIFTH_SLOT, OTHER_COLOR, HOST_SLOT, false));
        Assertions.assertTrue(table.isRaceChangeAllowed(TEAM_MELEE_2, FIFTH_SLOT, ScrRaceIds.TERRAN, HOST_SLOT, false));
        Assertions.assertEquals(List.of(FOURTH_SLOT, FIFTH_SLOT, FIFTH_SLOT + 1, LAST_SLOT),
                                table.applyRaceRequest(TEAM_MELEE_2, FIFTH_SLOT, ScrRaceIds.TERRAN));

        for (int slot = FOURTH_SLOT; slot <= LAST_SLOT; slot++) {
            assertRecord(NO_PLAYER, PlayerTypes.EITHER_PREFER_COMPUTER, ScrRaceIds.TERRAN, BOTTOM_FORCE, "", table.getRecord(slot));
            Assertions.assertEquals(OTHER_COLOR, table.getColor(slot));
        }

        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(HOST_SLOT));
        Assertions.assertEquals(List.of(JOINER_SLOT, SECOND_SLOT, THIRD_SLOT),
                                table.applySlotState(TEAM_MELEE_2, JOINER_SLOT, LobbyTable.SLOT_CLOSED, HOST_SLOT));
    }

    @Test
    void swaps_and_moves_keep_each_slot_race_and_force() throws IOException {
        RoomGameOptions options = RoomGameOptions.TOP_VS_BOTTOM_1;
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), options);

        table.applySlotState(options, FIRST_OBSERVER_RECORD, LobbyTable.SLOT_OPEN, HOST_SLOT);
        table.swapSlots(HOST_SLOT, FIRST_OBSERVER_RECORD);

        assertRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, LobbyResolution.SELECTABLE_RACE, TOP_FORCE, "", table.getRecord(HOST_SLOT));
        assertRecord(HOST_PLAYER, LobbyTable.TYPE_OBSERVER, 0, MELEE_FORCE, HOST_NAME, table.getRecord(FIRST_OBSERVER_RECORD));

        table.moveSlot(FIRST_OBSERVER_RECORD, JOINER_SLOT);

        assertRecord(HOST_PLAYER, PlayerTypes.HUMAN, LobbyResolution.SELECTABLE_RACE, BOTTOM_FORCE, HOST_NAME, table.getRecord(JOINER_SLOT));
        assertRecord(NO_PLAYER, LobbyTable.TYPE_OBSERVER_OPEN, 0, MELEE_FORCE, "", table.getRecord(FIRST_OBSERVER_RECORD));

        table.releaseSlot(JOINER_SLOT);

        assertRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, LobbyResolution.SELECTABLE_RACE, BOTTOM_FORCE, "", table.getRecord(JOINER_SLOT));

        table.applySlotState(options, JOINER_SLOT, LobbyTable.SLOT_CLOSED, HOST_SLOT);
        table.releaseSlot(JOINER_SLOT);

        Assertions.assertEquals(PlayerTypes.CLOSED, table.getRecord(JOINER_SLOT).getType(), "a closed slot stays closed");
    }

    @Test
    void joining_players_take_the_first_open_slot_then_an_open_observer_slot() throws IOException {
        RoomGameOptions options = RoomGameOptions.TOP_VS_BOTTOM_1;
        LobbyTable table = LobbyTable.create(createTwoPlayerScenario(), options);
        boolean[] pendingSlots = new boolean[LobbyTable.RECORDS];

        Assertions.assertEquals(HOST_SLOT, table.placePlayer(options, pendingSlots, null, null, HOST_PLAYER, HOST_NAME, 0, 0));
        Assertions.assertEquals(JOINER_SLOT, table.placePlayer(options, pendingSlots, null, null, JOINER_PLAYER, JOINER_NAME, 0, 0));
        Assertions.assertTrue(pendingSlots[JOINER_SLOT], "the chosen slot waits for its change to reach the players");
        Assertions.assertEquals(NO_SLOT, placePlayer(table, options, OBSERVER_PLAYER, OBSERVER_NAME), "the observer slots are closed");

        table.applySlotState(options, FIRST_OBSERVER_RECORD, LobbyTable.SLOT_OPEN, HOST_SLOT);

        Assertions.assertEquals(FIRST_OBSERVER_RECORD, placePlayer(table, options, OBSERVER_PLAYER, OBSERVER_NAME));
        assertRecord(JOINER_PLAYER, PlayerTypes.HUMAN, LobbyResolution.SELECTABLE_RACE, BOTTOM_FORCE, JOINER_NAME, table.getRecord(JOINER_SLOT));
        assertRecord(OBSERVER_PLAYER, LobbyTable.TYPE_OBSERVER, 0, MELEE_FORCE, OBSERVER_NAME, table.getRecord(FIRST_OBSERVER_RECORD));
    }

    @Test
    void use_map_settings_places_players_and_force_moves_by_the_open_slots() throws IOException {
        RoomGameOptions options = RoomGameOptions.USE_MAP_SETTINGS;
        LobbyTable table = createHostedTable(createForcesScenario(), options);

        Assertions.assertEquals(TOP_FORCE, table.getRecord(HOST_SLOT).getTeam(), "a tie keeps the lower force");
        Assertions.assertEquals(JOINER_SLOT, placePlayer(table, options, JOINER_PLAYER, JOINER_NAME), "the force with more open slots");
        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, FOURTH_SLOT, BOTTOM_FORCE, new boolean[LobbyTable.RECORDS]), "a computer");
        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, JOINER_SLOT, TOP_FORCE, new boolean[LobbyTable.RECORDS]),
                                "a force with a computer slot");
        Assertions.assertEquals(List.of(FOURTH_SLOT), table.applySlotState(options, FOURTH_SLOT, LobbyTable.SLOT_CLOSED, HOST_SLOT));
        Assertions.assertEquals(THIRD_SLOT, table.reserveForceSlot(options, HOST_SLOT, TOP_FORCE, new boolean[LobbyTable.RECORDS]));
        Assertions.assertEquals(SECOND_SLOT, table.reserveForceSlot(options, JOINER_SLOT, BOTTOM_FORCE, new boolean[LobbyTable.RECORDS]));
        Assertions.assertEquals(THIRD_SLOT, table.reserveForceSlot(options, JOINER_SLOT, TOP_FORCE, new boolean[LobbyTable.RECORDS]));

        boolean[] pendingSlots = new boolean[LobbyTable.RECORDS];

        pendingSlots[THIRD_SLOT] = true;

        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, JOINER_SLOT, TOP_FORCE, pendingSlots), "a pending slot");

        table.moveSlot(JOINER_SLOT, SECOND_SLOT);

        assertRecord(JOINER_PLAYER, PlayerTypes.HUMAN, LobbyResolution.SELECTABLE_RACE, BOTTOM_FORCE, JOINER_NAME, table.getRecord(SECOND_SLOT));
        assertRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, ScrRaceIds.TERRAN, BOTTOM_FORCE, "", table.getRecord(JOINER_SLOT));
    }

    @Test
    void host_actions_refuse_what_the_native_lobby_refuses() throws IOException {
        RoomGameOptions options = RoomGameOptions.USE_MAP_SETTINGS;
        LobbyTable table = createHostedTable(createForcesScenario(), options);
        boolean[] pendingSlots = new boolean[LobbyTable.RECORDS];

        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(RoomGameOptions.MELEE, HOST_SLOT, BOTTOM_FORCE, pendingSlots), "not Use Map Settings");
        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, HOST_SLOT, MELEE_FORCE, pendingSlots), "force 0");
        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, HOST_SLOT, LobbyTable.FORCES + 1, pendingSlots), "past the last force");
        Assertions.assertEquals(NO_SLOT, table.reserveForceSlot(options, NO_SLOT, BOTTOM_FORCE, pendingSlots), "no slot held");
        Assertions.assertEquals(JOINER_SLOT, table.reserveForceSlot(options, HOST_SLOT, BOTTOM_FORCE, pendingSlots));
        Assertions.assertEquals(NO_SLOT, table.reserveMoveSlot(HOST_SLOT, TOP_FORCE, pendingSlots), "already in that force");
        Assertions.assertEquals(SECOND_SLOT, table.reserveMoveSlot(HOST_SLOT, BOTTOM_FORCE, pendingSlots), "the next slot that is not pending");
        Assertions.assertEquals(THIRD_SLOT, table.reserveMoveSlot(FIRST_OBSERVER_RECORD, TOP_FORCE, pendingSlots), "an observer into any force");

        Assertions.assertNull(table.applySlotState(options, FIFTH_SLOT, LobbyTable.SLOT_CLOSED + 1, HOST_SLOT), "an unknown state");
        Assertions.assertNull(table.applySlotState(options, FIRST_OBSERVER_RECORD, LobbyTable.SLOT_COMPUTER, HOST_SLOT), "a computer observer");
        Assertions.assertNull(table.applySlotState(options, HOST_SLOT, LobbyTable.SLOT_CLOSED, HOST_SLOT), "the host's own slot");
        Assertions.assertEquals(List.of(FIRST_OBSERVER_RECORD), table.applySlotState(options, FIRST_OBSERVER_RECORD, LobbyTable.SLOT_OPEN, HOST_SLOT));
        Assertions.assertEquals(NO_SLOT, table.reserveObserverMoveSlot(FIRST_OBSERVER_RECORD, pendingSlots), "already an observer");
        Assertions.assertEquals(FIRST_OBSERVER_RECORD, table.reserveObserverMoveSlot(HOST_SLOT, pendingSlots));

        LobbyTable teamTable = createHostedTable(createTwoPlayerScenario(), TEAM_MELEE_2);

        Assertions.assertEquals(NO_SLOT, teamTable.findTeamSlot(RoomGameOptions.MELEE, HOST_SLOT, BOTTOM_FORCE), "not a team game");
        Assertions.assertEquals(NO_SLOT, teamTable.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, MELEE_FORCE), "team 0");
        Assertions.assertEquals(NO_SLOT, teamTable.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, BOTTOM_FORCE + 1), "past the team count");
        Assertions.assertEquals(NO_SLOT, teamTable.findTeamSlot(TEAM_MELEE_2, NO_SLOT, BOTTOM_FORCE), "no slot held");
        Assertions.assertEquals(FOURTH_SLOT, teamTable.findTeamSlot(TEAM_MELEE_2, HOST_SLOT, BOTTOM_FORCE));

        Assertions.assertTrue(LobbyTable.isSwapAllowed(LobbyTable.getSlotId(HOST_SLOT), LobbyTable.getSlotId(FIRST_OBSERVER_RECORD)));
        Assertions.assertFalse(LobbyTable.isSwapAllowed(LobbyTable.getSlotId(HOST_SLOT), LobbyTable.getSlotId(HOST_SLOT)), "the same slot");
        Assertions.assertFalse(LobbyTable.isSwapAllowed(LobbyTable.getSlotId(HOST_SLOT), FIRST_OBSERVER_RECORD), "a byte that names no slot");
    }

    @Test
    void a_saved_template_takes_the_records_and_locks_every_color() throws IOException {
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), RoomGameOptions.TOP_VS_BOTTOM_1);
        LobbyTable saved = table.createWithTemplate(table.getRecords(), LobbyTable.createSavedLobbyData());
        LobbyResolution.Table resolution = saved.createResolutionTable(RoomGameOptions.TOP_VS_BOTTOM_1);

        Assertions.assertEquals(PlayerTypes.HUMAN, saved.getTemplateType(HOST_SLOT));
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, saved.getTemplateType(JOINER_SLOT));
        Assertions.assertEquals(PlayerTypes.HUMAN, resolution.savedType[HOST_SLOT]);
        Assertions.assertEquals(TOP_FORCE, saved.getMapForce(HOST_SLOT), "the map forces stay");

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertTrue(saved.isColorLocked(slot));
            Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, saved.getColor(slot));
        }

        Assertions.assertFalse(LobbyTable.isSavedInPlace(RoomGameOptions.MELEE));
        Assertions.assertTrue(LobbyTable.isSavedInPlace(RoomGameOptions.USE_MAP_SETTINGS));
        Assertions.assertTrue(LobbyTable.isSavedInPlace(TEAM_MELEE_2));

        byte[] savedSlots = new byte[LobbyTable.RECORDS];

        Arrays.fill(savedSlots, (byte) LobbyTable.NO_SAVED_SLOT);

        Assertions.assertTrue(LobbyTable.assignSavedSlot(savedSlots, HOST_SLOT, SAVED_SLOT));
        Assertions.assertFalse(LobbyTable.assignSavedSlot(savedSlots, JOINER_SLOT, SAVED_SLOT), "another slot holds it");
        Assertions.assertFalse(LobbyTable.assignSavedSlot(savedSlots, HOST_SLOT, OTHER_SAVED_SLOT), "the slot holds one");
        Assertions.assertEquals(SAVED_SLOT, savedSlots[HOST_SLOT]);
    }

    @Test
    void a_joiner_table_takes_the_host_messages() throws IOException {
        LobbyTable hostTable = createHostedTable(createColorsScenario(), RoomGameOptions.MELEE);
        LobbyTable table = LobbyTable.createEmpty();

        Assertions.assertFalse(table.hasGameSettings());
        Assertions.assertEquals(PlayerTypes.NONE, table.getRecord(HOST_SLOT).getType());
        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(HOST_SLOT));
        Assertions.assertThrows(IllegalStateException.class, () -> table.createResolutionTable(RoomGameOptions.MELEE));
        Assertions.assertThrows(IllegalStateException.class, () -> table.createWithTemplate(table.getRecords(), table.getLobbyData()));

        byte[] lobbyDataCommand = new byte[LOBBY_DATA_OFFSET + LobbyTable.LOBBY_DATA_SIZE];

        System.arraycopy(hostTable.getLobbyData(), 0, lobbyDataCommand, LOBBY_DATA_OFFSET, LobbyTable.LOBBY_DATA_SIZE);

        table.setGameSettings(hostTable.getGameSettings());
        table.setLobbyData(lobbyDataCommand, LOBBY_DATA_OFFSET);

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            table.setRecord(index, hostTable.getRecord(index));
        }

        Assertions.assertTrue(table.hasGameSettings());
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, table.getTemplateType(JOINER_SLOT));
        Assertions.assertArrayEquals(hostTable.getLobbyData(), table.getLobbyData());
        assertResolutionTable(hostTable.createResolutionTable(RoomGameOptions.MELEE), table.createResolutionTable(RoomGameOptions.MELEE));
    }

    @Test
    void a_copy_and_its_parts_are_independent() throws IOException {
        LobbyTable table = createHostedTable(createTwoPlayerScenario(), RoomGameOptions.MELEE);
        LobbyTable copy = table.copy();

        copy.setColor(HOST_SLOT, SECOND_OTHER_COLOR);
        copy.releaseSlot(HOST_SLOT);
        table.getRecords()[JOINER_SLOT]                  = table.getRecord(HOST_SLOT);
        table.getGameSettings()[SETTINGS_TILESET_OFFSET] = 0;

        Assertions.assertEquals(LobbyTable.COLOR_DEFAULT, table.getColor(HOST_SLOT));
        Assertions.assertEquals(HOST_PLAYER, table.getRecord(HOST_SLOT).getPlayerId());
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, table.getRecord(JOINER_SLOT).getType());
        Assertions.assertEquals(TILESET, table.createResolutionTable(RoomGameOptions.MELEE).tileset);
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, copy.getTemplateType(HOST_SLOT));
    }

    @Test
    void slot_ids_and_slot_types_follow_the_slot_kind() {
        Assertions.assertEquals(HOST_SLOT, LobbyTable.getSlotId(HOST_SLOT));
        Assertions.assertEquals(LAST_SLOT, LobbyTable.getSlotId(LAST_SLOT));
        Assertions.assertEquals(SLOT_ID_FIRST_OBSERVER, LobbyTable.getSlotId(FIRST_OBSERVER_RECORD));
        Assertions.assertEquals(SLOT_ID_LAST_OBSERVER, LobbyTable.getSlotId(LAST_OBSERVER_RECORD));
        Assertions.assertEquals(PlayerTypes.EITHER_PREFER_COMPUTER, LobbyTable.getSlotType(JOINER_SLOT, LobbyTable.SLOT_COMPUTER));
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, LobbyTable.getSlotType(JOINER_SLOT, LobbyTable.SLOT_OPEN));
        Assertions.assertEquals(LobbyTable.TYPE_OBSERVER_OPEN, LobbyTable.getSlotType(FIRST_OBSERVER_RECORD, LobbyTable.SLOT_OPEN));
        Assertions.assertEquals(PlayerTypes.CLOSED, LobbyTable.getSlotType(JOINER_SLOT, LobbyTable.SLOT_CLOSED));
    }

    @Test
    void a_hosted_lobby_answers_with_the_table_of_its_setup() throws IOException {
        assertHostedLobby(createTwoPlayerScenario(), RoomGameOptions.TOP_VS_BOTTOM_1);
        assertHostedLobby(createColorsScenario(), RoomGameOptions.MELEE);
        assertHostedLobby(createForcesScenario(), RoomGameOptions.USE_MAP_SETTINGS);
        assertHostedLobby(createTwoPlayerScenario(), TEAM_MELEE_2);
    }
}
