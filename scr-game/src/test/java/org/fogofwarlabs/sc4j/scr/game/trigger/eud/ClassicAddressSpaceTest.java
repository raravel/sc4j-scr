package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.fogofwarlabs.sc4j.engine.state.StateHashParts;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicGameInfoRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicShadowedHostRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStatTextRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicUnitPointerRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicUnitTableRegion;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitFinderScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the access failures, the live unit state, the state snapshot and the state hashes of a game's EUD address space.
 */
final class ClassicAddressSpaceTest {
    /**
     * An extended Deaths address above every region of the map of the test replay.
     */
    private static final int ADDRESS_ABOVE_MAP_REGIONS = 0x28D860A8;
    /**
     * The address of the Storm archive list head, which a game without a source file does not serve.
     */
    private static final int STORM_ARCHIVE_HEAD = 0x1505ADF8;

    private static final int STAMPS = 0x6BD3D0;
    private static final int ALERT_MARK_WORD_OFFSET = 0x84;
    private static final int ALERT_MARK_SHIFT = 3 * Byte.SIZE;
    private static final int ALERT_MARK_MASK = 0xFF000000;
    private static final int ATTACK_ALERT_MARK = 100;
    private static final int FULL_ALERT_MARK = 255;
    private static final int IGNORED_WRITE_SAMPLE = 7;

    /**
     * The Terran console area table, a type-7 record region, and its size.
     */
    private static final int CONSOLE_AREAS = 0x515300;
    private static final int CONSOLE_AREAS_SIZE = 0x48;
    /**
     * The console area tables: {table address, size} rows, indexed by console race.
     */
    private static final int @NotNull [] CONSOLE_AREA_TABLES = {
            0x5152A8, 0x54, 0x515300, 0x48, 0x515348, 0x3C, 0x515388, 0x60
    };
    private static final int CONSOLE_AREA_TABLE_ROW_SIZE = 2;
    private static final int ZERG_CONSOLE_RACE = 0;
    private static final int TERRAN_CONSOLE_RACE = 1;
    /**
     * The owner list pointer, whose value the filled console area table receives, and that value.
     */
    private static final int OWNER_POINTER = 0x68C234;
    private static final int OWNER_LIST = 0x82F280;

    /**
     * The game information of the machine that created a network game and of a machine that joined it.
     */
    private static final int CREATED_PLAYERS_CURRENT = 1;
    private static final int JOINED_PLAYERS_CURRENT = 2;
    private static final int CREATED_GAME_STATE = 1;
    private static final int JOINED_GAME_STATE = 0;
    private static final int SLOT_COUNT = 8;
    private static final int SPEED = 6;
    private static final @NotNull String NETWORK_GAME_NAME = "Game";
    private static final @NotNull String CREATOR_NAME = "First";
    private static final @NotNull String JOINER_NAME = "Second";
    private static final @NotNull String MAP_NAME = "Map";

    /**
     * Addresses of regions with state of their own: an image entry, zero-initialized storage, the local player, the first active unit and a
     * {@code stat_txt} word.
     */
    private static final int IMAGE_ENTRY = ClassicStorageRegion.IMAGE_TABLE + 2 * ClassicStorageRegion.IMAGE_ENTRY_SIZE;
    private static final int ZERO_STORAGE = 0x5193A0;
    private static final int LOCAL_PLAYER = 0x512684;
    private static final int ACTIVE_HEAD = 0x628430;
    private static final int STAT_TEXT_WORD = ClassicStatTextRegion.BASE + 0x10;
    /**
     * The order target pointer of the first unit entry, which keeps a pointer to no entry start as a shadow.
     */
    private static final int ORDER_TARGET = ClassicUnitTableRegion.BASE + 0x5C;

    private static final int LOCAL_PLAYER_ID = 1;
    private static final int OTHER_LOCAL_PLAYER_ID = 2;
    private static final int WRITTEN_VALUE = 0x11223344;
    private static final int OTHER_WRITTEN_VALUE = 0x55667788;
    private static final int WRITTEN_BYTE = 0x7F;
    private static final int UNMAPPED_POINTER = 0x1234;
    private static final int OTHER_UNMAPPED_POINTER = 0x5678;
    private static final byte @NotNull [] STAT_TEXT_FILE = {3, 0, 8, 0, 9, 0, 10, 0, 'A', 0, 'B', 0, 'C', 0};
    private static final byte @NotNull [] OTHER_STAT_TEXT_FILE = {3, 0, 8, 0, 9, 0, 10, 0, 'X', 0, 'Y', 0, 'Z', 0};

    /**
     * Writes a DWORD and checks that the state hash of the address space changes.
     *
     * @param space   an address space
     * @param address the classic address of the DWORD
     * @param value   the written DWORD
     */
    private static void assertWriteChangesStateHash(@NotNull ClassicAddressSpace space, int address, int value) {
        int before = space.computeStateHash(0);

        space.writeDword(address, value);

        Assertions.assertNotEquals(before, space.computeStateHash(0), String.format("The write to 0x%08X changes the state hash.", address));
    }

    /**
     * Creates an address space with regions of own storage, shadows and a {@code stat_txt} copy over a unit pool of its own, with player
     * {@link #LOCAL_PLAYER_ID} as the local player.
     *
     * @param statText the table bytes the {@code stat_txt} copy is created with
     * @return the created address space
     */
    private static @NotNull ClassicAddressSpace createSnapshotSpace(byte @NotNull [] statText) {
        return createSnapshotSpace(statText, LOCAL_PLAYER_ID);
    }

    /**
     * Creates an address space with regions of own storage, shadows and a {@code stat_txt} copy over a unit pool of its own.
     *
     * @param statText      the table bytes the {@code stat_txt} copy is created with
     * @param localPlayerId the player the local player regions serve
     * @return the created address space
     */
    private static @NotNull ClassicAddressSpace createSnapshotSpace(byte @NotNull [] statText, int localPlayerId) {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(ClassicStorageRegion.createImageTableRegion());
        space.addAll(ClassicStorageRegion.createEmulatorStorageRegions());
        space.addAll(ClassicShadowedHostRegion.createLocalPlayerRegions(() -> localPlayerId));
        space.add(new ClassicUnitTableRegion(pool));
        space.add(ClassicUnitPointerRegion.createUnitListRegion(pool));
        space.add(new ClassicStatTextRegion(statText));

        return space;
    }


    /**
     * Creates the address space of one machine of a network game: the regions of {@link #createSnapshotSpace} with the machine's local player, the
     * game information block of the machine's game header and the console area tables, filled for the machine's console race.
     *
     * @param localPlayerId the player the local player regions serve
     * @param consoleRace   the console race of the local player
     * @param header        the game header section of the machine
     * @return the created address space
     */
    private static @NotNull ClassicAddressSpace createMachineSpace(int localPlayerId, int consoleRace, byte @NotNull [] header) {
        ClassicAddressSpace space = createSnapshotSpace(STAT_TEXT_FILE, localPlayerId);

        space.add(new ClassicStorageRegion(OWNER_POINTER, new byte[Integer.BYTES]));
        space.writeDword(OWNER_POINTER, OWNER_LIST);
        space.add(new ClassicGameInfoRegion(header));

        for (int row = 0; row < CONSOLE_AREA_TABLES.length; row += CONSOLE_AREA_TABLE_ROW_SIZE) {
            int table = CONSOLE_AREA_TABLES[row];

            Assertions.assertTrue(ClassicConsoleAreasUtils.isTable(table));

            space.add(ClassicStorageRegion.createMachineEmulatorStorageRegion(table, new byte[CONSOLE_AREA_TABLES[row + 1]]));
        }

        ClassicConsoleAreasUtils.fill(space, consoleRace);

        return space;
    }

    /**
     * Creates the breakdown of the parts of the shared state hash of an address space.
     *
     * @param space the address space
     * @return the breakdown
     */
    private static @NotNull StateHashBreakdown createBreakdown(@NotNull ClassicAddressSpace space) {
        return createBreakdown(space, StateScope.SHARED);
    }

    /**
     * Creates the breakdown of the parts of the state hash of an address space in the pass of a scope.
     *
     * @param space the address space
     * @param scope the scope of the pass, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @return the breakdown
     */
    private static @NotNull StateHashBreakdown createBreakdown(@NotNull ClassicAddressSpace space, @NotNull StateScope scope) {
        StateHashParts parts = new StateHashParts(0, scope);
        int hash = space.computeStateHash(0);

        space.contributeStateHashParts(parts);

        return parts.createBreakdown(scope == StateScope.MACHINE ? space.computeMachineStateHash(hash) : hash);
    }

    /**
     * Finds the parts of two breakdowns of the same parts whose hashes differ.
     *
     * @param first  the first breakdown
     * @param second the second breakdown
     * @return the names of the parts that differ
     */
    private static @NotNull List<@NotNull String> findDifferentParts(@NotNull StateHashBreakdown first, @NotNull StateHashBreakdown second) {
        Assertions.assertEquals(first.getNames(), second.getNames());

        return first.findDifferentParts(second);
    }

    /**
     * Creates the game header section of one machine of a network game.
     *
     * @param playersCurrent the present player count of the machine's game information
     * @param gameState      the game information byte that tells a created game from a joined one
     * @param humanName      the local human
     * @return the header bytes
     */
    private static byte @NotNull [] createMachineHeader(int playersCurrent, int gameState, @NotNull String humanName) {
        return new ReplayHeaderBuilder().setHostName(NETWORK_GAME_NAME)
                                        .setCounts(playersCurrent, SLOT_COUNT, SPEED, gameState)
                                        .setNames(humanName, MAP_NAME)
                                        .build();
    }


    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void read_for_trigger_should_report_access_failures_when_the_game_has_no_source_file(@NotNull InstallationTestResources resources) throws Exception {
        ReplayFile replay = ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE));
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(mapData);

        ReplayRuntime runtime = new ReplayRuntime(replay, ChkFile.parseTolerant(mapData), resources.getGameData(),
                                                  RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                  RunningGameScenario.INSTRUCTION_LIMIT);

        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        Game game = runtime.getGame();
        ClassicAddressSpace space = ClassicAddressSpace.create(game.getTriggerContext(), game);
        List<Integer> failures = new ArrayList<>();

        space.setFailureListener(failures::add);

        Assertions.assertEquals(0, space.readForTrigger(ADDRESS_ABOVE_MAP_REGIONS));
        Assertions.assertEquals(0, space.readForTrigger(ClassicStormArchives.HEAD_BASE), "no Storm archive list without a source file");
        Assertions.assertEquals(List.of(ADDRESS_ABOVE_MAP_REGIONS, STORM_ARCHIVE_HEAD), failures);
    }

    @RequiresInstallation
    @Test
    void attack_alert_marks_and_finder_stamps_are_served_by_classic_regions() throws Exception {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = UnitFinderScenario.start(gameData);
            UnitPool pool = game.getUnitSystem().getUnitPool();
            UnitSpatialIndex finder = game.getUnitSystem().getUnitSpatialIndex();

            Assertions.assertNotNull(pool);
            Assertions.assertNotNull(finder);

            Unit active = pool.getUnit(pool.getFirstCreatedIndex(true));

            Assertions.assertNotNull(active.getSpriteOrNull());

            ClassicAddressSpace space = ClassicAddressSpace.create(game);
            int counterBefore = game.getUnitSystem().getUnitFinderSearchCounter().getValue();
            int markerAddress = STAMPS + Integer.BYTES * active.getIndex();
            int markWordAddress = ClassicUnitTableRegion.BASE + (active.getIndex() - 1) * ClassicUnitTableRegion.ENTRY_SIZE + ALERT_MARK_WORD_OFFSET;

            active.setAlertMark(0);

            game.getLocalInterfaceEffects().markAttackAlertArea(active.getPositionX(), active.getPositionY());

            Assertions.assertAll(
                    () -> Assertions.assertEquals(counterBefore + 1, game.getUnitSystem().getUnitFinderSearchCounter().getValue()),
                    () -> Assertions.assertEquals(counterBefore + 1, space.readDword(markerAddress)),
                    () -> Assertions.assertEquals(ATTACK_ALERT_MARK, space.readDword(markWordAddress) >>> ALERT_MARK_SHIFT)
            );

            space.writeDword(markerAddress, IGNORED_WRITE_SAMPLE);

            Assertions.assertEquals(counterBefore + 1, space.readDword(markerAddress), "The live finder marker region is write-ignored.");

            game.getLocalInterfaceEffects().decrementAttackAlertMarks();

            Assertions.assertEquals(ATTACK_ALERT_MARK - 1, space.readDword(markWordAddress) >>> ALERT_MARK_SHIFT);

            int previousWord = space.readDword(markWordAddress);

            space.writeDword(markWordAddress, previousWord & ~ALERT_MARK_MASK | ALERT_MARK_MASK);

            Assertions.assertEquals(FULL_ALERT_MARK, active.getAlertMark());

            game.getLocalInterfaceEffects().decrementAttackAlertMarks();

            Assertions.assertEquals(FULL_ALERT_MARK - 1, space.readDword(markWordAddress) >>> ALERT_MARK_SHIFT);
        }
    }

    @RequiresInstallation
    @Test
    void type_7_records_are_emulation_storage_that_a_memory_source_may_replace() throws Exception {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = UnitFinderScenario.start(gameData);
            ClassicAddressSpace space = ClassicAddressSpace.create(game);
            ClassicRegion records = space.findRegion(CONSOLE_AREAS);

            Assertions.assertNotNull(records);
            Assertions.assertTrue(records.isEmulatorStorage());

            byte[] table = new byte[CONSOLE_AREAS_SIZE];
            ClassicMemorySink sink = new ClassicMemorySink(space);

            Assertions.assertEquals(CONSOLE_AREAS_SIZE, sink.read(CONSOLE_AREAS, table, 0, table.length));

            sink.add(new ClassicStorageRegion(CONSOLE_AREAS, table.clone()));
            space.writeDword(CONSOLE_AREAS, IGNORED_WRITE_SAMPLE);

            Assertions.assertEquals(IGNORED_WRITE_SAMPLE, space.readDword(CONSOLE_AREAS));
            Assertions.assertFalse(space.findRegion(CONSOLE_AREAS).isEmulatorStorage());
        }
    }

    @Test
    void read_snapshot_should_restore_the_written_storage_and_shadows() throws IOException {
        ClassicAddressSpace source = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace target = createSnapshotSpace(STAT_TEXT_FILE);

        source.writeDword(IMAGE_ENTRY, WRITTEN_VALUE);
        source.writeDword(STAT_TEXT_WORD, WRITTEN_VALUE);
        source.writeDword(LOCAL_PLAYER, WRITTEN_VALUE);
        source.writeDword(ACTIVE_HEAD, UNMAPPED_POINTER);

        target.writeDword(ZERO_STORAGE, WRITTEN_VALUE);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(WRITTEN_VALUE, target.readDword(IMAGE_ENTRY));
        Assertions.assertEquals(WRITTEN_VALUE, target.readDword(STAT_TEXT_WORD));
        Assertions.assertEquals(WRITTEN_VALUE, target.readDword(LOCAL_PLAYER), "The shadow of the local player is restored.");
        Assertions.assertEquals(UNMAPPED_POINTER, target.readDword(ACTIVE_HEAD), "The shadow of the unit list head is restored.");
        Assertions.assertEquals(0, target.readDword(ZERO_STORAGE), "Storage the source never wrote gets its created bytes back.");
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(source), SystemSnapshotScenario.captureSnapshot(target));
    }

    @Test
    void write_snapshot_should_write_storage_with_its_created_bytes_as_unchanged() throws IOException {
        ClassicAddressSpace written = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace created = createSnapshotSpace(STAT_TEXT_FILE);

        written.writeDword(ZERO_STORAGE, WRITTEN_VALUE);
        written.writeDword(ZERO_STORAGE, 0);

        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(created), SystemSnapshotScenario.captureSnapshot(written));
    }

    @Test
    void read_snapshot_should_fail_for_storage_created_with_other_bytes() {
        ClassicAddressSpace source = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace target = createSnapshotSpace(OTHER_STAT_TEXT_FILE);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }

    @Test
    void read_snapshot_should_fail_for_another_region_layout() {
        ClassicAddressSpace source = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace target = createSnapshotSpace(STAT_TEXT_FILE);

        source.add(ClassicStorageRegion.createBulletTableRegion());

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }

    @Test
    void compute_state_hash_should_change_with_every_write_of_the_regions_own_state() {
        ClassicAddressSpace space = createSnapshotSpace(STAT_TEXT_FILE);

        assertWriteChangesStateHash(space, IMAGE_ENTRY, WRITTEN_VALUE);
        assertWriteChangesStateHash(space, IMAGE_ENTRY, OTHER_WRITTEN_VALUE);
        assertWriteChangesStateHash(space, ZERO_STORAGE, WRITTEN_VALUE);
        assertWriteChangesStateHash(space, STAT_TEXT_WORD, WRITTEN_VALUE);
        assertWriteChangesStateHash(space, LOCAL_PLAYER, WRITTEN_VALUE);
        assertWriteChangesStateHash(space, ACTIVE_HEAD, UNMAPPED_POINTER);
        assertWriteChangesStateHash(space, ORDER_TARGET, UNMAPPED_POINTER);
        assertWriteChangesStateHash(space, ORDER_TARGET, OTHER_UNMAPPED_POINTER);
    }

    @Test
    void compute_state_hash_should_be_equal_after_a_snapshot_read() throws IOException {
        ClassicAddressSpace source = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace target = createSnapshotSpace(STAT_TEXT_FILE);

        source.writeDword(IMAGE_ENTRY, WRITTEN_VALUE);
        source.writeDword(STAT_TEXT_WORD, WRITTEN_VALUE);
        source.writeDword(LOCAL_PLAYER, WRITTEN_VALUE);
        source.writeDword(ACTIVE_HEAD, UNMAPPED_POINTER);
        source.writeDword(ORDER_TARGET, UNMAPPED_POINTER);

        target.writeDword(ZERO_STORAGE, WRITTEN_VALUE);
        target.writeDword(ORDER_TARGET, OTHER_UNMAPPED_POINTER);

        // The target keeps the hashes of its regions before the read.
        target.computeStateHash(0);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(source.computeStateHash(0), target.computeStateHash(0));
    }

    @Test
    void compute_state_hash_should_be_equal_for_state_written_back_to_its_created_values() {
        ClassicAddressSpace written = createSnapshotSpace(STAT_TEXT_FILE);
        ClassicAddressSpace created = createSnapshotSpace(STAT_TEXT_FILE);

        written.writeDword(ZERO_STORAGE, WRITTEN_VALUE);
        written.writeDword(ORDER_TARGET, UNMAPPED_POINTER);
        written.computeStateHash(0);
        written.writeDword(ZERO_STORAGE, 0);
        written.writeDword(ORDER_TARGET, 0);

        Assertions.assertEquals(created.computeStateHash(0), written.computeStateHash(0));
    }

    @Test
    void compute_state_hash_should_leave_out_the_local_player_a_shadow_starts_from() {
        ClassicAddressSpace first = createSnapshotSpace(STAT_TEXT_FILE, LOCAL_PLAYER_ID);
        ClassicAddressSpace second = createSnapshotSpace(STAT_TEXT_FILE, OTHER_LOCAL_PLAYER_ID);

        first.findRegion(LOCAL_PLAYER).writeByte(1, WRITTEN_BYTE);
        second.findRegion(LOCAL_PLAYER).writeByte(1, WRITTEN_BYTE);

        Assertions.assertNotEquals(first.readDword(LOCAL_PLAYER), second.readDword(LOCAL_PLAYER), "The shadows keep the local players.");
        Assertions.assertEquals(first.computeStateHash(0), second.computeStateHash(0));
    }

    @Test
    void compute_state_hash_should_be_equal_for_machines_with_other_local_players() {
        byte[] createdHeader = createMachineHeader(CREATED_PLAYERS_CURRENT, CREATED_GAME_STATE, CREATOR_NAME);
        byte[] joinedHeader = createMachineHeader(JOINED_PLAYERS_CURRENT, JOINED_GAME_STATE, JOINER_NAME);
        ClassicAddressSpace first = createMachineSpace(LOCAL_PLAYER_ID, TERRAN_CONSOLE_RACE, createdHeader);
        ClassicAddressSpace second = createMachineSpace(OTHER_LOCAL_PLAYER_ID, ZERG_CONSOLE_RACE, joinedHeader);

        first.findRegion(LOCAL_PLAYER).writeByte(1, WRITTEN_BYTE);
        second.findRegion(LOCAL_PLAYER).writeByte(1, WRITTEN_BYTE);

        Assertions.assertEquals(first.computeStateHash(0), second.computeStateHash(0));
        Assertions.assertNotEquals(first.computeMachineStateHash(0), second.computeMachineStateHash(0), "The machine state hash holds the rest.");

        first.writeDword(IMAGE_ENTRY, WRITTEN_VALUE);

        Assertions.assertNotEquals(first.computeStateHash(0), second.computeStateHash(0), "The state both machines share stays in the hash.");
    }

    @Test
    void contribute_state_hash_parts_should_name_the_shared_region_that_differs() {
        byte[] createdHeader = createMachineHeader(CREATED_PLAYERS_CURRENT, CREATED_GAME_STATE, CREATOR_NAME);
        byte[] joinedHeader = createMachineHeader(JOINED_PLAYERS_CURRENT, JOINED_GAME_STATE, JOINER_NAME);
        ClassicAddressSpace first = createMachineSpace(LOCAL_PLAYER_ID, TERRAN_CONSOLE_RACE, createdHeader);
        ClassicAddressSpace second = createMachineSpace(OTHER_LOCAL_PLAYER_ID, ZERG_CONSOLE_RACE, joinedHeader);
        StateHashBreakdown breakdown = createBreakdown(first);

        Assertions.assertFalse(breakdown.getNames().contains(String.format("region %08X ClassicStorageRegion", CONSOLE_AREAS)),
                               "The regions that follow the machine are not parts.");
        Assertions.assertEquals(List.of(), findDifferentParts(breakdown, createBreakdown(second)));

        first.writeDword(IMAGE_ENTRY, WRITTEN_VALUE);

        Assertions.assertEquals(List.of(String.format("region %08X ClassicStorageRegion", first.findRegion(IMAGE_ENTRY).getBase())),
                                findDifferentParts(createBreakdown(first), createBreakdown(second)));
    }

    @Test
    void contribute_state_hash_parts_should_name_the_machine_regions_of_a_full_breakdown() {
        byte[] createdHeader = createMachineHeader(CREATED_PLAYERS_CURRENT, CREATED_GAME_STATE, CREATOR_NAME);
        byte[] joinedHeader = createMachineHeader(JOINED_PLAYERS_CURRENT, JOINED_GAME_STATE, JOINER_NAME);
        ClassicAddressSpace first = createMachineSpace(LOCAL_PLAYER_ID, TERRAN_CONSOLE_RACE, createdHeader);
        ClassicAddressSpace second = createMachineSpace(OTHER_LOCAL_PLAYER_ID, ZERG_CONSOLE_RACE, joinedHeader);
        StateHashBreakdown breakdown = createBreakdown(first, StateScope.MACHINE);
        int zergTableAddress = CONSOLE_AREA_TABLES[ZERG_CONSOLE_RACE * CONSOLE_AREA_TABLE_ROW_SIZE];
        String terranTable = String.format("machine region %08X ClassicStorageRegion", CONSOLE_AREAS);
        String zergTable = String.format("machine region %08X ClassicStorageRegion", zergTableAddress);
        String gameInfo = String.format("region %08X ClassicGameInfoRegion", ClassicGameInfoRegion.BASE);
        List<String> different = findDifferentParts(breakdown, createBreakdown(second, StateScope.MACHINE));

        Assertions.assertTrue(breakdown.getNames().contains(terranTable), "The regions that follow the machine are named parts.");
        Assertions.assertEquals(createBreakdown(first).getNames(),
                                breakdown.getNames().stream().filter(name -> !name.startsWith("machine ")).toList(),
                                "The shared breakdown holds the other parts.");
        Assertions.assertTrue(different.containsAll(List.of(zergTable, terranTable, gameInfo)), "The machine state of every region is in its part.");
    }
}
