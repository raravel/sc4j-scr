package org.fogofwarlabs.sc4j.scr.game.session.setup;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InMemorySavedGameStart;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

/**
 * Checks the player records and header bytes of melee game setups: recorded replays, saved team games, single-player Use Map Settings human
 * slots, games without a computer and the lobby race resolution.
 */
final class MeleeGameSetupTest {
    private static final int TEMPLATE_OPTIONS_START = 0x40;
    private static final int TEMPLATE_OPTIONS_END = 0x61;
    private static final int HEADER_TEMPLATE_OFFSET = 0x40;
    private static final int PLAYER_RECORDS_SIZE = ReplayHeaderBuilder.PLAYER_COUNT * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

    private static final @NotNull String MAP_NAME = "(2)Bottleneck.scm";
    private static final @NotNull String SCENARIO_FILE = "staredit\\scenario.chk";
    private static final @NotNull String TEMPLATE_DIRECTORY = "locales/enUS/Assets/Templates/";
    private static final @NotNull String RECORDED_PLAYER_NAME = "asd";
    private static final @NotNull String PLAYER_NAME = "tester";

    private static final int SEED = 12345;
    /**
     * The Zerg, Terran and Protoss races.
     */
    private static final int ZERG_RACE = 0;
    private static final int TERRAN_RACE = 1;
    private static final int PROTOSS_RACE = 2;

    /**
     * The slots of the first team of {@link GameTestResources#REPLAY_TEAM_MELEE}: its leader and the leader's teammate.
     */
    private static final int TEAM_LEADER_SLOT = 3;
    private static final int TEAMMATE_SLOT = 0;

    /**
     * The map sections of the Use Map Settings map with human slots ({@link #createHumanSlotsMap}): human slots {@code 0} (Terran), {@code 1}
     * (the player chooses the race), {@code 2} (Protoss) and {@code 3} (Terran), and a computer of the map (Zerg) in slot {@code 4}; slots
     * {@code 0} and {@code 1} in force {@code 1}, slots {@code 2} to {@code 4} in force {@code 2}, no force flags.
     */
    private static final @NotNull String HUMAN_SLOTS_OWNERS = "060606060500000000000000";
    private static final @NotNull String HUMAN_SLOTS_RACES = "010502010007070707070704";
    private static final @NotNull String HUMAN_SLOTS_FORCES = "0000010101000000" + "0000000000000000" + "00000000";

    private static final int PLAYER_SLOT = 0;
    private static final int SELECTABLE_RACE_SLOT = 1;
    private static final int FIXED_RACE_SLOT = 2;
    private static final int EMPTY_SLOT = 3;
    private static final int MAP_COMPUTER_SLOT = 4;

    private static final int FIRST_FORCE = 1;
    private static final int SECOND_FORCE = 2;

    /**
     * Creates the scenario of a Use Map Settings map with four human slots: the Ashworld scenario with {@code OWNR}, {@code SIDE} and
     * {@code FORC} sections appended, which replace its own.
     *
     * @return the scenario bytes
     * @throws IOException if the scenario cannot be read
     */
    private static byte @NotNull [] createHumanSlotsMap() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        output.writeBytes(GameTestResources.readAllBytes(GameTestResources.MAP_ASHWORLD_SCENARIO));

        writeSection(output, ChkFile.OWNER_SECTION, HUMAN_SLOTS_OWNERS);
        writeSection(output, ChkFile.RACE_SECTION, HUMAN_SLOTS_RACES);
        writeSection(output, ChkFile.FORCE_SECTION, HUMAN_SLOTS_FORCES);

        return output.toByteArray();
    }

    private static void writeSection(@NotNull ByteArrayOutputStream output, @NotNull String name, @NotNull String data) {
        byte[] payload = HexFormat.of().parseHex(data);

        output.writeBytes(name.getBytes(StandardCharsets.US_ASCII));
        output.writeBytes(ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.length).array());
        output.writeBytes(payload);
    }

    /**
     * Resolves the recorded lobby case and compares every relevant header byte.
     *
     * @param name          the replay resource ({@link GameTestResources})
     * @param humanRace     the human lobby race
     * @param computerRaces the computer races in lobby order
     * @throws IOException if the fixture or installed map cannot be read
     */
    private static void checkRecording(@NotNull String name, int humanRace, int @NotNull [] computerRaces) throws IOException {
        Path path = GameTestResources.getPath(name);
        byte[] file = Files.readAllBytes(path);
        ReplayFile replay = ReplayFile.parse(file);
        ReplayHeader header = replay.getHeader();
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(mapData);

        MeleeGameSetup setup = new MeleeGameSetup(mapData, RECORDED_PLAYER_NAME, humanRace, 0, computerRaces, header.getSpeed());
        LiveGame game = new LiveGame(setup, (int) header.getRandomSeed());
        byte[] recorded = ReplayFile.readHeaderSection(file);
        byte[] written = ReplayFile.readHeaderSection(game.writeReplay(header.getFrames(), 0));

        for (int slot = 0; slot < ReplayHeaderBuilder.PLAYER_COUNT; slot++) {
            int offset = ReplayHeaderBuilder.PLAYERS_OFFSET + slot * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;
            boolean computer = recorded[offset + ReplayHeaderBuilder.PLAYER_TYPE_OFFSET] == PlayerTypes.COMPUTER;

            for (int index = 0; index < ReplayHeaderBuilder.PLAYER_RECORD_SIZE; index++) {
                if (computer && index >= ReplayHeaderBuilder.PLAYER_NAME_OFFSET) {
                    continue;
                }

                Assertions.assertEquals(recorded[offset + index], written[offset + index], name + " player record " + slot + " byte " + index);
            }
        }

        for (int index = 0; index < recorded.length; index++) {
            if (index >= ReplayHeaderBuilder.PLAYERS_OFFSET && index < ReplayHeaderBuilder.PLAYERS_OFFSET + PLAYER_RECORDS_SIZE) {
                continue;
            }

            Assertions.assertEquals(recorded[index], written[index], name + " header byte 0x" + Integer.toHexString(index));
        }
    }


    @Test
    void written_header_matches_recorded_random_computer_race_game() throws IOException {
        checkRecording(GameTestResources.REPLAY_TERRAN_VS_COMPUTER, ScrRaceIds.TERRAN, new int[]{ScrRaceIds.RANDOM});
    }

    @Test
    void written_header_matches_recorded_fixed_race_game() throws IOException {
        checkRecording(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT, ScrRaceIds.ZERG, new int[]{ScrRaceIds.ZERG});
    }

    @Test
    void written_header_matches_recorded_four_player_game() throws IOException {
        checkRecording(GameTestResources.REPLAY_FREE_FOR_ALL_COMPUTERS, ScrRaceIds.TERRAN,
                       new int[]{ScrRaceIds.PROTOSS, ScrRaceIds.TERRAN, ScrRaceIds.ZERG});
    }

    @RequiresInstallation
    @Test
    void header_templates_equal_installed_melee_and_use_map_settings_templates() throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
        byte[] mapData = MpqArchive.open(mapPath).readFile(SCENARIO_FILE);

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            String[] templates = {"Melee(1).got", "Use Map Settings(1).got"};
            boolean[] useMapSettings = {false, true};

            for (int index = 0; index < templates.length; index++) {
                byte[] template = storage.readFile(TEMPLATE_DIRECTORY + templates[index]);
                MeleeGameSetup setup = useMapSettings[index]
                                       ? MeleeGameSetup.createUseMapSettings(mapData, PLAYER_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST)
                                       : new MeleeGameSetup(mapData, PLAYER_NAME, ScrRaceIds.TERRAN, 0, new int[]{ScrRaceIds.ZERG}, GameSpeed.FASTEST);
                byte[] header = ReplayFile.readHeaderSection(new LiveGame(setup, 1).writeReplay(0, 0));

                for (int offset = TEMPLATE_OPTIONS_START; offset < TEMPLATE_OPTIONS_END; offset++) {
                    Assertions.assertEquals(template[offset], header[HEADER_TEMPLATE_OFFSET + offset],
                                            templates[index] + " byte 0x" + Integer.toHexString(offset));
                }
            }
        }
    }

    /**
     * Checks a single-player Use Map Settings game with computers in the map's other human slots: each takes the slot's map race, the given
     * race where the player chooses it, and the slot's force; a human slot without a computer stays empty.
     */
    @Test
    void single_player_use_map_settings_gives_computers_the_chosen_human_slots() throws IOException {
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(createHumanSlotsMap(), PLAYER_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST);

        setup.setHumanSlotComputers(new int[]{MeleeGameSetup.NO_COMPUTER, ScrRaceIds.ZERG, ScrRaceIds.TERRAN, MeleeGameSetup.NO_COMPUTER});

        MeleeGameSetup.PlayerRecord[] records = setup.resolve(SEED, new int[PlayerTable.PLAYABLE_PLAYER_SLOTS]);

        Assertions.assertEquals(PlayerTypes.HUMAN, records[PLAYER_SLOT].getType());
        Assertions.assertEquals(TERRAN_RACE, records[PLAYER_SLOT].getRace());

        Assertions.assertEquals(PlayerTypes.COMPUTER, records[SELECTABLE_RACE_SLOT].getType());
        Assertions.assertEquals(ZERG_RACE, records[SELECTABLE_RACE_SLOT].getRace(), "the given race where the player chooses it");
        Assertions.assertEquals(FIRST_FORCE, records[SELECTABLE_RACE_SLOT].getTeam());

        Assertions.assertEquals(PlayerTypes.COMPUTER, records[FIXED_RACE_SLOT].getType());
        Assertions.assertEquals(PROTOSS_RACE, records[FIXED_RACE_SLOT].getRace(), "the map fixes the race");
        Assertions.assertEquals(SECOND_FORCE, records[FIXED_RACE_SLOT].getTeam());

        Assertions.assertEquals(PlayerTypes.NONE, records[EMPTY_SLOT].getType(), "a human slot without a computer");
        Assertions.assertEquals(PlayerTypes.COMPUTER, records[MAP_COMPUTER_SLOT].getType());
        Assertions.assertEquals(ZERG_RACE, records[MAP_COMPUTER_SLOT].getRace());
    }

    /**
     * Checks that without computers in its human slots a single-player Use Map Settings game leaves the map's other human slots empty, and that
     * only a single-player Use Map Settings game with lobby races takes such computers.
     */
    @Test
    void single_player_use_map_settings_leaves_other_human_slots_empty_by_default() throws IOException {
        byte[] map = createHumanSlotsMap();
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(map, PLAYER_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST);
        MeleeGameSetup.PlayerRecord[] records = setup.resolve(SEED, new int[PlayerTable.PLAYABLE_PLAYER_SLOTS]);

        for (int slot : new int[]{SELECTABLE_RACE_SLOT, FIXED_RACE_SLOT, EMPTY_SLOT}) {
            Assertions.assertEquals(PlayerTypes.NONE, records[slot].getType(), "human slot " + slot);
        }

        MeleeGameSetup melee = new MeleeGameSetup(map, PLAYER_NAME, ScrRaceIds.TERRAN, 0, new int[]{ScrRaceIds.ZERG}, GameSpeed.FASTEST);

        Assertions.assertThrows(IllegalArgumentException.class, () -> melee.setHumanSlotComputers(new int[]{MeleeGameSetup.NO_COMPUTER}));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> setup.setHumanSlotComputers(new int[]{MeleeGameSetup.NO_COMPUTER, ScrRaceIds.USER_SELECTABLE}));
    }

    @Test
    void resolve_should_make_the_humans_of_a_saved_team_game_command_their_force_leader() throws IOException {
        for (String resource : List.of(GameTestResources.REPLAY_TEAM_MELEE, GameTestResources.REPLAY_TEAM_MELEE_NATIVE_CLIENT)) {
            byte[] file = Files.readAllBytes(GameTestResources.getPath(resource));
            ReplayFile replay = ReplayFile.parse(file);
            byte[] mapData = replay.getMapData();

            Assertions.assertNotNull(mapData);

            MeleeGameSetup setup = MeleeGameSetup.createSaved(mapData, ReplayFile.readHeaderSection(file), true,
                                                              new byte[PlayerTable.PLAYER_SLOTS], new byte[PlayerTable.PLAYER_SLOTS], false,
                                                              new InMemorySavedGameStart());
            LiveGame game = new LiveGame(setup, SEED, replay.getHeader().getPlayers().get(TEAMMATE_SLOT).getId());
            int[] commandSlots = setup.getResolvedCommandSlots();

            Assertions.assertEquals(TEAM_LEADER_SLOT, game.getLocalPlayer(), resource + ": the teammate commands the leader's units");

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                Assertions.assertEquals(slot == TEAMMATE_SLOT ? TEAM_LEADER_SLOT : slot, commandSlots[slot], resource + " slot " + slot);
            }
        }
    }

    /**
     * Checks that a melee game without a computer opponent is refused and that a blank computer text names no computer.
     */
    @Test
    void load_should_refuse_a_melee_game_without_a_computer_opponent() {
        Path map = GameTestResources.getPath(GameTestResources.MAP_ARCHIVE_NEW_AVALON);

        Assertions.assertFalse(MeleeGameSetup.hasComputerOpponent(new int[0]));
        Assertions.assertTrue(MeleeGameSetup.hasComputerOpponent(new int[]{ScrRaceIds.RANDOM}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MeleeGameSetup.load(map, PLAYER_NAME, "terran", "", 0, GameSpeed.FASTEST));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MeleeGameSetup.load(map, PLAYER_NAME, "terran", " ", 0, GameSpeed.FASTEST));
    }

    @Test
    void parse_races_should_read_no_race_from_blank_text() {
        Assertions.assertArrayEquals(new int[0], MeleeGameSetup.parseRaces(""));
        Assertions.assertArrayEquals(new int[0], MeleeGameSetup.parseRaces(" "));
        Assertions.assertArrayEquals(new int[]{ScrRaceIds.ZERG, ScrRaceIds.RANDOM}, MeleeGameSetup.parseRaces("zerg,random"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MeleeGameSetup.parseRaces("zerg,,terran"));
    }

    @Test
    void resolve_lobby_race_should_draw_random_race_from_global_generator_and_close_gate() {
        LcgRandom global = new LcgRandom(0);

        global.setEnabled(0);

        int race = MeleeGameSetup.resolveLobbyRace(global, ScrRaceIds.RANDOM);

        Assertions.assertTrue(race >= ZERG_RACE && race <= PROTOSS_RACE, "a random race resolves to a race");
        Assertions.assertNotEquals(0, global.getState(), "the draw advances the global state from its initial 0");
        Assertions.assertEquals(0, global.getEnabled(), "the gate closes after the resolution");

        // The same history gives the same race: the global state is the only input.
        LcgRandom again = new LcgRandom(0);

        again.setEnabled(0);

        Assertions.assertEquals(race, MeleeGameSetup.resolveLobbyRace(again, ScrRaceIds.RANDOM));
    }

    @Test
    void resolve_lobby_race_should_draw_nothing_for_a_chosen_race() {
        LcgRandom global = new LcgRandom(SEED);

        global.setEnabled(0);

        Assertions.assertEquals(TERRAN_RACE, MeleeGameSetup.resolveLobbyRace(global, ScrRaceIds.TERRAN));
        Assertions.assertEquals(SEED, global.getState());
        Assertions.assertEquals(0, global.getEnabled());
    }
}
