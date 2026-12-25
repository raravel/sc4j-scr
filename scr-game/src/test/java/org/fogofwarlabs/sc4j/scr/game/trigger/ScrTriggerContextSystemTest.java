package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStormArchives;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicSpriteTableRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

/**
 * Checks that the trigger context system snapshot restores the trigger scheduling, running records and EUD emulation of a running game.
 */
@RequiresInstallation
final class ScrTriggerContextSystemTest {
    private static final @NotNull Function<Game, ScrTriggerContextSystem> PART = game -> game.getEngineGame().getSystem(ScrTriggerContextSystem.KEY);

    /**
     * Addresses of regions with state of their own: an image entry, a {@code stat_txt} word, a code constant, the local player, a pointer DWORD and the
     * first free bullet head.
     */
    private static final int IMAGE_ENTRY = ClassicStorageRegion.IMAGE_TABLE + ClassicStorageRegion.IMAGE_ENTRY_SIZE;
    private static final int STAT_TEXT_WORD = ClassicStatTextRegion.BASE + 0x20;
    private static final int CODE_CONSTANT = 0x4A3898;
    private static final int LOCAL_PLAYER = 0x512684;
    private static final int OWNER_POINTER = 0x68C234;
    private static final int BULLET_FIRST_FREE = 0x64EED8;
    private static final int @NotNull [] WRITTEN_ADDRESSES = {
            IMAGE_ENTRY, STAT_TEXT_WORD, CODE_CONSTANT, LOCAL_PLAYER, OWNER_POINTER, BULLET_FIRST_FREE
    };

    /**
     * The iscript column of {@code images.dat}, a validated DAT array, and an iscript id past the valid ids, which the column keeps as a shadow.
     */
    private static final int IMAGES_ISCRIPT = 0x66EC48;
    private static final int INVALID_ISCRIPT = 0x19B;

    private static final int WRITTEN_VALUE = 0x5A5A5A5A;

    /**
     * The aligned DWORDs of each classic region the region test writes at most, and the bits it flips in each before the capture and after it.
     */
    private static final int SAMPLED_DWORDS = 8;
    private static final int CAPTURED_MASK = 0x01010101;
    private static final int CHANGED_MASK = 0x02020202;

    /**
     * The regions that take writes and show state of this machine, which stays out of the state snapshot: the key states, the mouse position
     * of the view and the values of the local interface state.
     */
    private static final @NotNull Set<Integer> LOCAL_REGIONS = Set.of(
            ClassicKeyStateRegion.BASE, LocalView.MOUSE_ADDRESS,
            LocalInterfaceState.MOUSE_BUTTONS_ADDRESS, LocalInterfaceState.CHAT_MODE_ADDRESS, LocalInterfaceState.INTERFACE_TICK_ADDRESS,
            LocalInterfaceState.DISPLAYED_BUTTON_SET_ADDRESS, LocalInterfaceState.GLUE_PALETTE_ADDRESS, LocalInterfaceState.SCROLL_STEPS_ADDRESS,
            LocalInterfaceState.UNIT_SPEECH_MUTE_ADDRESS, LocalInterfaceState.SELECTION_REFRESH_ADDRESS, LocalInterfaceState.STALL_STAMP_ADDRESS,
            LocalInterfaceState.STALL_COUNTDOWN_ADDRESS, LocalInterfaceState.PORTRAIT_REFRESH_ADDRESS, LocalInterfaceState.CHAT_LABEL_ADDRESS,
            LocalInterfaceState.STATUS_PANEL_CACHE_ADDRESS
    );
    /**
     * The offset of the selection index BYTE in an entry of the classic sprite table, a view mark of the local player.
     */
    private static final int SPRITE_SELECTION_INDEX = 11;

    /**
     * Creates a {@link SnapshotRoundTripScenario.GameStarter} instance that starts the worm EUD replay as a client plays it back
     * ({@link RunningGameScenario#startClientReplay}).
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @return the created {@link SnapshotRoundTripScenario.GameStarter} instance
     */
    private static @NotNull SnapshotRoundTripScenario.GameStarter createWormStarter(@NotNull GameData gameData) {
        return () -> RunningGameScenario.startClientReplay(gameData, GameTestResources.REPLAY_EUD_WORM_GROWING);
    }

    /**
     * Creates a {@link SnapshotRoundTripScenario.GameStarter} instance that starts the worm EUD replay and discards the running triggers of every
     * player with a classic trigger list, releasing the list first if asked.
     * <p>
     * Without the release, the list nodes keep triggers that no running trigger holds.
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @param release  whether the classic trigger lists are released before the running triggers are discarded
     * @return the created {@link SnapshotRoundTripScenario.GameStarter} instance
     */
    private static @NotNull SnapshotRoundTripScenario.GameStarter createDiscardingStarter(@NotNull GameData gameData, boolean release) {
        SnapshotRoundTripScenario.GameStarter worm = createWormStarter(gameData);

        return () -> {
            ReplayRuntime runtime = worm.start();
            ClassicAddressSpace space = requireAddressSpace(runtime);
            ClassicTriggerMirror mirror = requireMirror(runtime);
            ScrTriggerContext context = requireContext(runtime);

            for (int player = findTriggerList(mirror); player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                if (mirror.isEmpty(player)) {
                    continue;
                }

                if (release) {
                    mirror.releaseList(player, space);
                }

                context.clearPlayerRecords(player);

                Assertions.assertEquals(release, mirror.isEmpty(player));
            }

            return runtime;
        };
    }

    /**
     * Drops the EUD address space and the classic trigger lists of a running EUD game, which the next use creates again.
     *
     * @param runtime the runtime of a running EUD game
     */
    private static void dropAddressSpace(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = requireContext(runtime);

        requireAddressSpace(runtime);

        context.extendedDeathsOperations = null;
        context.triggerMirror            = null;
    }

    /**
     * @param mirror the trigger mirror of a running EUD game
     * @return the first player whose trigger list the mirror holds
     */
    private static int findTriggerList(@NotNull ClassicTriggerMirror mirror) {
        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            if (!mirror.isEmpty(player)) {
                return player;
            }
        }

        return Assertions.fail("The game has no trigger list.");
    }

    /**
     * Reads the bytes of every region of an address space as trigger conditions read them, each up to the first DWORD no region serves.
     *
     * @param space an address space
     * @return the bytes of each region by its base
     */
    private static @NotNull Map<Integer, byte[]> readRegions(@NotNull ClassicAddressSpace space) {
        Map<Integer, byte[]> regions = new TreeMap<>();

        for (ClassicRegion region : space.getRegions()) {
            byte[] bytes = new byte[region.getSize()];
            int count = space.readQuietly(region.getBase(), bytes, 0, bytes.length);

            regions.put(region.getBase(), Arrays.copyOf(bytes, count));
        }

        return regions;
    }

    /**
     * @param first  the bytes of the regions of one address space by their bases
     * @param second the bytes of the regions of another address space by their bases
     * @return the bases of the regions whose bytes differ, or that only one of the spaces holds
     */
    private static @NotNull Set<Integer> findDifferentRegions(@NotNull Map<Integer, byte[]> first, @NotNull Map<Integer, byte[]> second) {
        Set<Integer> bases = new TreeSet<>(first.keySet());

        bases.addAll(second.keySet());
        bases.removeIf(base -> first.containsKey(base) && second.containsKey(base) && Arrays.equals(first.get(base), second.get(base)));

        return bases;
    }

    /**
     * Reads the bytes of every region of an address space ({@link #readRegions}) without the state of this machine, which stays out of the
     * state snapshot: the regions of {@link #LOCAL_REGIONS} and the selection index of every sprite entry ({@link #SPRITE_SELECTION_INDEX}).
     *
     * @param space an address space
     * @return the bytes of each region by its base, without the regions of the local state and with every sprite selection index zeroed
     */
    private static @NotNull Map<Integer, byte[]> readSharedRegions(@NotNull ClassicAddressSpace space) {
        Map<Integer, byte[]> regions = readRegions(space);

        regions.keySet().removeAll(LOCAL_REGIONS);

        byte[] sprites = regions.get(ClassicSpriteTableRegion.BASE);

        if (sprites != null) {
            for (int offset = SPRITE_SELECTION_INDEX; offset < sprites.length; offset += ClassicSpriteTableRegion.ENTRY_SIZE) {
                sprites[offset] = 0;
            }
        }

        return regions;
    }

    /**
     * @param bases region bases
     * @return the bases as hexadecimal addresses, in order
     */
    private static @NotNull List<String> formatBases(@NotNull Set<Integer> bases) {
        return bases.stream().map(base -> String.format("0x%06X", base)).toList();
    }

    /**
     * Makes a change and checks that the state hash of the trigger context changes.
     *
     * @param context the trigger context of a running game
     * @param change  the change of the context's state
     * @param name    the name of the change in the failure message
     */
    private static void assertChangesStateHash(@NotNull ScrTriggerContext context, @NotNull Runnable change, @NotNull String name) {
        int before = context.computeStateHash(0);

        change.run();

        Assertions.assertNotEquals(before, context.computeStateHash(0), name + " changes the state hash.");
    }

    /**
     * @param runtime the runtime of a running game
     * @return the trigger context of the game
     */
    private static @NotNull ScrTriggerContext requireContext(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = runtime.getGame().getTriggerContext();

        Assertions.assertNotNull(context);

        return context;
    }

    /**
     * @param runtime the runtime of a running EUD game
     * @return the classic address space the trigger context of the game made
     */
    private static @NotNull ClassicAddressSpace requireAddressSpace(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = requireContext(runtime);

        Assertions.assertNotEquals(0, context.getExtendedDeathsMode(), "The game runs EUD triggers.");

        return Assertions.assertInstanceOf(ClassicAddressSpace.class, context.extendedDeathsOperations, "The game made its address space.");
    }

    /**
     * @param runtime the runtime of a running EUD game
     * @return the classic trigger lists the trigger context of the game made with its address space
     */
    private static @NotNull ClassicTriggerMirror requireMirror(@NotNull ReplayRuntime runtime) {
        requireAddressSpace(runtime);

        ClassicTriggerMirror mirror = requireContext(runtime).triggerMirror;

        Assertions.assertNotNull(mirror);

        return mirror;
    }

    /**
     * Writes sampled DWORDs of every region of an address space that takes writes: up to {@link #SAMPLED_DWORDS} aligned DWORDs spread over the
     * region, each the DWORD it reads with a mask applied. A DWORD the region rejects stays as it is.
     *
     * @param space an address space
     * @param mask  the bits each written DWORD flips
     */
    private static void writeRegions(@NotNull ClassicAddressSpace space, int mask) {
        for (ClassicRegion region : List.copyOf(space.getRegions())) {
            if (region.isWriteIgnored()) {
                continue;
            }

            int first = region.getBase() + ClassicRegion.DWORD_OFFSET_MASK & ~ClassicRegion.DWORD_OFFSET_MASK;
            int dwords = Math.max(1, (region.getBase() + region.getSize() - first) / Integer.BYTES);
            int step = Math.max(1, dwords / SAMPLED_DWORDS);

            for (int dword = 0; dword < dwords; dword += step) {
                int address = first + dword * Integer.BYTES;

                try {
                    space.writeDword(address, space.readDword(address) ^ mask);
                } catch (UnsupportedOperationException exception) {
                    // The region rejects writes to this DWORD.
                }
            }
        }
    }


    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, PART, SnapshotRoundTripScenario.copyFromLaterGame(gameData, PART));
        }
    }

    @Test
    void read_snapshot_should_restore_the_eud_emulation_of_a_later_game() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.GameStarter starter = createWormStarter(gameData);
            SnapshotRoundTripScenario.Change later = SnapshotRoundTripScenario.copyFromLaterGame(starter, PART);

            SnapshotRoundTripScenario.checkRoundTrip(starter, PART, runtime -> {
                requireAddressSpace(runtime);
                later.apply(runtime);
            });
        }
    }

    @Test
    void read_snapshot_should_restore_written_eud_storage_and_released_trigger_lists() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(createWormStarter(gameData), PART, runtime -> {
                ClassicAddressSpace space = requireAddressSpace(runtime);
                ClassicTriggerMirror mirror = requireMirror(runtime);

                for (int address : WRITTEN_ADDRESSES) {
                    space.writeDword(address, WRITTEN_VALUE);
                }

                space.writeDword(IMAGES_ISCRIPT, INVALID_ISCRIPT);

                for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                    if (!mirror.isEmpty(player)) {
                        mirror.releaseList(player, space);
                    }
                }
            });
        }
    }

    @Test
    void compute_state_hash_should_follow_the_eud_emulation_the_snapshot_holds() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = createWormStarter(gameData).start();
            ScrTriggerContext context = requireContext(runtime);
            ClassicAddressSpace space = requireAddressSpace(runtime);
            ClassicTriggerMirror mirror = requireMirror(runtime);
            int player = findTriggerList(mirror);

            // The regions of the mirror are its head, then its nodes.
            int firstNode = mirror.getRegions().get(1).getBase();

            for (int address : WRITTEN_ADDRESSES) {
                assertChangesStateHash(context, () -> space.writeDword(address, WRITTEN_VALUE), String.format("The write to 0x%08X", address));
            }

            assertChangesStateHash(context, () -> space.writeDword(IMAGES_ISCRIPT, INVALID_ISCRIPT), "The invalid iscript id");
            assertChangesStateHash(context, () -> space.writeDword(firstNode + Integer.BYTES, WRITTEN_VALUE), "The node link");
            assertChangesStateHash(context, () -> mirror.releaseList(player, space), "The release of the trigger list");
        }
    }

    @Test
    void read_snapshot_should_restore_trigger_nodes_whose_running_triggers_were_discarded() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.GameStarter starter = createDiscardingStarter(gameData, false);

            SnapshotRoundTripScenario.checkRoundTrip(starter, PART, SnapshotRoundTripScenario.copyFromLaterGame(starter, PART));
        }
    }

    @Test
    void read_snapshot_should_give_every_eud_address_the_bytes_of_the_written_game() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.GameStarter starter = createWormStarter(gameData);

            // Both games stamp the unit finder query markers from the same search count.
            gameData.getUnitFinderSearchCounter().setValue(0);

            ReplayRuntime source = starter.start();

            gameData.getUnitFinderSearchCounter().setValue(0);

            ReplayRuntime target = starter.start();
            ClassicAddressSpace written = requireAddressSpace(source);
            ClassicAddressSpace restored = requireAddressSpace(target);
            ClassicTriggerMirror mirror = requireMirror(source);

            Assertions.assertEquals(Set.of(), findDifferentRegions(readRegions(written), readRegions(restored)), "Two equal games hold equal bytes.");

            for (int address : WRITTEN_ADDRESSES) {
                written.writeDword(address, WRITTEN_VALUE);
            }

            written.writeDword(IMAGES_ISCRIPT, INVALID_ISCRIPT);
            mirror.releaseList(findTriggerList(mirror), written);

            Map<Integer, byte[]> writtenBytes = readRegions(written);

            Assertions.assertNotEquals(Set.of(), findDifferentRegions(writtenBytes, readRegions(restored)));

            SystemSnapshotScenario.copySnapshot(PART.apply(source.getGame()), PART.apply(target.getGame()));

            Assertions.assertEquals(Set.of(), findDifferentRegions(writtenBytes, readRegions(restored)), "Every region reads the written bytes.");
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_the_context_has_not_made() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(createWormStarter(gameData), PART, ScrTriggerContextSystemTest::dropAddressSpace);
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_around_released_trigger_lists() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(createDiscardingStarter(gameData, true), PART, runtime -> {
                Assertions.assertNotNull(requireAddressSpace(runtime).findRegion(ClassicStormArchives.HEAD_BASE),
                                         "The game has a Storm archive list.");

                dropAddressSpace(runtime);
            });
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_around_nodes_of_discarded_running_triggers() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(createDiscardingStarter(gameData, false), PART, ScrTriggerContextSystemTest::dropAddressSpace);
        }
    }

    @Test
    void read_snapshot_should_drop_the_eud_address_space_the_snapshot_does_not_hold() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime source = RunningGameScenario.start(gameData);
            ReplayRuntime target = RunningGameScenario.start(gameData);
            ScrTriggerContext context = requireContext(target);

            Assertions.assertNull(requireContext(source).extendedDeathsOperations, "A melee game makes no EUD address space.");
            Assertions.assertInstanceOf(ClassicAddressSpace.class, ExtendedDeathsUtils.getExtendedDeathsOperations(context));

            SystemSnapshotScenario.copySnapshot(PART.apply(source.getGame()), PART.apply(target.getGame()));

            Assertions.assertNull(context.extendedDeathsOperations, "The address space is made again at its next use.");
            Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(PART.apply(source.getGame())),
                                         SystemSnapshotScenario.captureSnapshot(PART.apply(target.getGame())));
        }
    }

    /**
     * Compares every region without the state of this machine ({@link #readSharedRegions}).
     */
    @Test
    void game_snapshot_restores_what_every_eud_region_reads() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = createWormStarter(gameData).start();
            ClassicAddressSpace space = requireAddressSpace(runtime);
            Simulation simulation = runtime.getSimulation();
            org.fogofwarlabs.sc4j.engine.game.Game game = simulation.getGame();
            StateSnapshotBuffer capture = new StateSnapshotBuffer();

            writeRegions(space, CAPTURED_MASK);

            Map<Integer, byte[]> written = readSharedRegions(space);

            capture.capture(game, true);

            byte[] captured = SystemSnapshotScenario.writeSnapshot(capture.toSnapshot());

            writeRegions(space, CHANGED_MASK);

            Assertions.assertNotEquals(List.of(), formatBases(findDifferentRegions(written, readSharedRegions(space))),
                                       "The second writes change regions.");

            simulation.restore(capture, false);

            Assertions.assertEquals(capture.getStateHash(), game.computeStateHash());
            Assertions.assertArrayEquals(captured, SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game)));
            Assertions.assertEquals(List.of(), formatBases(findDifferentRegions(written, readSharedRegions(space))),
                                    "The regions whose bytes differ from the capture after the restore.");
        }
    }
}
