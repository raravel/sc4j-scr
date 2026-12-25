package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatTextOverrides;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.LocalInterfaceEffects;
import org.fogofwarlabs.sc4j.scr.game.sprite.SelectionImages;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.CampaignMissionScenario;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Checks that frames run again after a restore read and write the same local state as in the first run.
 * <p>
 * A tick listener stands in for code that writes local state during a frame, such as an EUD trigger or a plugin; it runs after the frame's
 * systems.
 */
@RequiresInstallation
final class LocalStateRerunTest {
    /**
     * The campaign mission, played as StarCraft, whose first transmission at frame 156 writes its text.
     */
    private static final @NotNull String MISSION = "terran-1";
    /**
     * The frame of the capture, a few frames before the mission's first transmission.
     */
    private static final int CAPTURE_TICK = 150;
    /**
     * The frames that run after the capture: past the transmission.
     */
    private static final int RERUN_TICKS = 48;
    /**
     * The frames after the capture before the client writes, and before the tick listener writes.
     */
    private static final int CLIENT_WRITE_TICKS = 4;
    private static final int TICK_WRITE_TICKS = 8;

    /**
     * The client's values before each frame of the first run, and the client's live values before the restore.
     */
    private static final int SCREEN_STEP = 32;
    private static final int KEY = 0x31;
    private static final int MOUSE_BUTTON_STATES = 4;
    private static final int LIVE_SCREEN_X = 640;
    private static final int LIVE_SCREEN_Y = 480;
    private static final int LIVE_MOUSE_X = 100;
    private static final int LIVE_MOUSE_Y = 200;
    private static final int LIVE_MOUSE_BUTTONS = 3;
    private static final int LIVE_KEY_STATE = 0x80;

    /**
     * The status panel cache entry the tick listener counts up in every frame, and the entry and value the client writes.
     */
    private static final int TICK_CACHE_ENTRY = 0;
    private static final int CLIENT_CACHE_ENTRY = 1;
    private static final int CLIENT_CACHE_VALUE = 0x1234;

    /**
     * The sender of the client's chat line, a slot past the playable players, whose line has no name prefix, and its text.
     */
    private static final int CHAT_SENDER = PlayerTable.PLAYABLE_PLAYER_SLOTS;
    private static final byte @NotNull [] CHAT_TEXT = "client line".getBytes(StandardCharsets.US_ASCII);

    /**
     * The alert mark at the capture, the alert mark and the sprite selection index the tick listener writes, and the radius of the attack alert's
     * finder query.
     */
    private static final int CAPTURED_ALERT_MARK = 5;
    private static final int TICK_ALERT_MARK = 40;
    private static final int TICK_SELECTION_INDEX = 7;
    private static final int FINDER_QUERY_RADIUS = 352;

    /**
     * The stat text string the overrides change, and the texts at the capture and of the tick listener.
     */
    private static final int STAT_TEXT_ID = 1;
    private static final @NotNull String CAPTURED_STAT_TEXT = "Captured";
    private static final @NotNull String TICK_STAT_TEXT = "Written";

    /**
     * The melee replay whose Zerg players grow creep, the frames before the game's start creep is laid, the most frames between two spreads of
     * growing creep, the most frames the replay runs before its creep grows, and the frames that run after the capture.
     */
    private static final @NotNull String CREEP_REPLAY = GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE;
    private static final int CREEP_START_TICKS = 100;
    private static final int CREEP_SPREAD_TICKS = 20;
    private static final int MAXIMUM_CREEP_START_TICK = 20000;
    private static final int CREEP_RERUN_TICKS = 120;

    /**
     * A local selection that marks the selection circles of the units it selects and unmarks those of the units it leaves, as the client's
     * console does; a raw slot write marks nothing, as an EUD write.
     */
    private static final class MarkingSelection implements LocalSelection {
        /**
         * The game whose selection circles the selection marks.
         */
        private final @NotNull Game game;
        /**
         * The pool index of the unit in each slot.
         */
        private final int @NotNull [] slots;

        /**
         * Creates a {@link MarkingSelection} instance with empty slots.
         *
         * @param game the game whose selection circles the selection marks
         */
        private MarkingSelection(@NotNull Game game) {
            this.game  = game;
            this.slots = new int[CAPACITY];
        }

        /**
         * @param position the slot from {@code 0} through {@code 11}
         * @return the pool index of the unit in the slot, or {@code 0} for an empty slot
         */
        @Override
        public int getSelectedPoolIndex(int position) {
            return this.slots[position];
        }

        /**
         * Sets one local selection slot directly without a command or sound; the console shows it on the next refresh.
         *
         * @param position  the slot from {@code 0} through {@code 11}
         * @param poolIndex the pool index of the unit to store, or {@code 0} for an empty slot
         */
        @Override
        public void setSelectedPoolIndexRaw(int position, int poolIndex) {
            this.slots[position] = poolIndex;
        }

        /**
         * Adds the second offspring of a hatched egg to the local selection when the egg was selected.
         *
         * @param egg    the unit that hatched (the first offspring keeps the egg's unit)
         * @param second the second offspring
         */
        @Override
        public void addHatchedUnit(@NotNull Unit egg, @NotNull Unit second) {
            List<Unit> units = this.findUnits();

            if (units.contains(egg) && units.size() < CAPACITY) {
                units.add(second);
                this.select(units);
            }
        }

        /**
         * Shows units as the local selection, marking their selection circles.
         *
         * @param units the units, at most {@link #CAPACITY}
         */
        @Override
        public void showSelection(@NotNull Unit @NotNull [] units) {
            this.select(List.of(units));
        }

        /**
         * Removes a retired or hidden unit from the local selection and unmarks its selection circle.
         *
         * @param unit the unit
         */
        @Override
        public void removeUnit(@NotNull Unit unit) {
            List<Unit> units = this.findUnits();

            if (units.remove(unit)) {
                this.select(units);
            }
        }

        /**
         * @return the units of the slots up to the first empty slot
         */
        private @NotNull List<Unit> findUnits() {
            UnitPool pool = this.game.getUnitSystem().requireUnitPool();
            List<Unit> units = new ArrayList<>();

            for (int position = 0; position < CAPACITY && this.slots[position] != EMPTY_SLOT; position++) {
                units.add(pool.getUnit(this.slots[position]));
            }

            return units;
        }

        /**
         * Unmarks the units of the slots, fills the slots with units and marks them.
         *
         * @param units the units, at most {@link #CAPACITY}
         */
        private void select(@NotNull List<Unit> units) {
            SelectionImages images = this.game.getSelectionImages();

            for (Unit unit : this.findUnits()) {
                images.deselectUnit(unit);
            }

            Arrays.fill(this.slots, EMPTY_SLOT);

            for (int position = 0; position < units.size(); position++) {
                this.slots[position] = units.get(position).getIndex();

                images.selectUnit(units.get(position), position);
            }
        }
    }

    /**
     * Runs the started mission with its effects presented to {@link #CAPTURE_TICK}, confirming each frame.
     *
     * @param game the live game of the mission
     * @param live the started runtime of the mission
     * @return the scenario at the capture frame
     */
    private static @NotNull RerunScenario startAtCapture(@NotNull LiveGame game, @NotNull ReplayRuntime live) {
        RerunScenario.prepareMessageLines(live.getGame());

        RerunScenario scenario = new RerunScenario(live, game, GameSpeed.FASTEST_DURATION);

        while (scenario.getTick() < CAPTURE_TICK) {
            scenario.runTick();
            scenario.confirm();
        }

        return scenario;
    }

    /**
     * Runs {@link #RERUN_TICKS} frames without confirming them, with a write of the client after {@link #CLIENT_WRITE_TICKS} of them.
     *
     * @param scenario the scenario
     * @param write    the write of the client
     * @return the state hash after each frame
     */
    private static long @NotNull [] runWithClientWrite(@NotNull RerunScenario scenario, @NotNull Runnable write) {
        long[] before = scenario.runTicks(CLIENT_WRITE_TICKS);

        write.run();

        long[] after = scenario.runTicks(RERUN_TICKS - CLIENT_WRITE_TICKS);
        long[] hashes = Arrays.copyOf(before, RERUN_TICKS);

        System.arraycopy(after, 0, hashes, CLIENT_WRITE_TICKS, after.length);

        return hashes;
    }

    /**
     * Writes a snapshot as a stream writes it.
     *
     * @param snapshot the snapshot
     * @return the written bytes
     */
    private static byte @NotNull [] writeSnapshot(@NotNull StateSnapshot snapshot) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            snapshot.write(output);
        } catch (IOException exception) {
            Assertions.fail(exception);
        }

        return bytes.toByteArray();
    }

    private static void restore(@NotNull RerunScenario scenario) {
        try {
            scenario.restore();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    /**
     * Plays the creep replay until its creep grows, captures the game, runs frames with a draw of the client from the runtime random generator
     * before each frame, restores the capture and runs the frames again without the draws. The read values equal those of the capture after the
     * restore and those of the first run after the run again.
     *
     * @param reader reads the checked values of the game
     * @throws IOException if the installed data or the replay cannot be read, or the capture does not fit the game
     */
    private static void checkCreepRerun(@NotNull Function<@NotNull Game, int @NotNull []> reader) throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, CREEP_REPLAY);
            RerunScenario scenario = new RerunScenario(runtime, null, GameSpeed.FASTEST_DURATION);
            Game game = runtime.getGame();
            RuntimeRandom random = game.getRuntimeRandom();
            int lastSpreadTick = -CREEP_SPREAD_TICKS - 1;

            // The creep grows once two spreads draw creep variants close together, after the start creep was laid.
            while (true) {
                Assertions.assertTrue(scenario.getTick() < MAXIMUM_CREEP_START_TICK, "the creep grows");

                int draws = random.getDrawCount();
                int tick = scenario.getTick();

                scenario.runTick();
                scenario.confirm();

                if (tick < CREEP_START_TICKS || random.getDrawCount() == draws) {
                    continue;
                }

                if (tick - lastSpreadTick <= CREEP_SPREAD_TICKS) {
                    break;
                }

                lastSpreadTick = tick;
            }

            scenario.capture();

            int[] captured = reader.apply(game);
            long[] hashes = new long[CREEP_RERUN_TICKS];

            for (int tick = 0; tick < CREEP_RERUN_TICKS; tick++) {
                random.draw();
                hashes[tick] = scenario.runTick();
            }

            int[] first = reader.apply(game);

            Assertions.assertFalse(Arrays.equals(captured, first), "the creep grows in the run");

            scenario.restore();

            Assertions.assertArrayEquals(captured, reader.apply(game), "the restored values");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(CREEP_RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertArrayEquals(first, reader.apply(game), "the values after the run again");
        }
    }

    /**
     * @param game the game
     * @return the tile ID of every tile of the map
     */
    private static int @NotNull [] readTileIds(@NotNull Game game) {
        GameMap map = game.getMap();
        int[] tileIds = new int[map.getTileCount()];

        for (int tile = 0; tile < tileIds.length; tile++) {
            tileIds[tile] = map.getTileId(tile);
        }

        return tileIds;
    }

    /**
     * @param game the game
     * @return the creep graphics cache entry and the tile flags, temporary creep included, of every tile of the map
     */
    private static int @NotNull [] readCreepGraphics(@NotNull Game game) {
        GameMap map = game.getMap();
        CreepField creep = game.getCreepField();

        Assertions.assertNotNull(creep);

        int tiles = map.getTileCount();
        int[] values = new int[tiles * 2];

        for (int tile = 0; tile < tiles; tile++) {
            values[tile]         = creep.getGraphicsCache(tile);
            values[tiles + tile] = map.getTileFlags(tile);
        }

        return values;
    }

    /**
     * @param link the interface link of the game
     * @return the screen and mouse positions, the key state and the mouse buttons the frame reads
     */
    private static @NotNull String readLocalValues(@NotNull InterfaceLink link) {
        LocalView view = link.getLocalView();
        LocalKeyStates keys = link.getLocalKeyStates();

        return view.getScreenX() + " " + view.getScreenY() + " " + view.getMouseX() + " " + view.getMouseY() + " " +
               keys.getState(KEY) + " " + keys.getAsyncPressed(KEY) + " " + link.getLocalInterface().getMouseButtons();
    }

    /**
     * @param lines the message lines
     * @return the bytes and the deadline of every line
     */
    private static @NotNull String readLines(@NotNull MessageLines lines) {
        StringBuilder text = new StringBuilder();

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            text.append(Arrays.toString(lines.getLine(line))).append('@').append(lines.getDeadline(line)).append('\n');
        }

        return text.toString();
    }

    /**
     * @param selection the local selection
     * @return the pool index of every slot
     */
    private static @NotNull String readSelection(@NotNull LocalSelection selection) {
        int[] slots = new int[LocalSelection.CAPACITY];

        for (int slot = 0; slot < slots.length; slot++) {
            slots[slot] = selection.getSelectedPoolIndex(slot);
        }

        return Arrays.toString(slots);
    }

    /**
     * Describes the selection marks of a unit's sprite: its selection index, its local sprite flags, its flash timer, then the position, image type,
     * drawing function and first drawing value of each selection node in its image list.
     *
     * @param unit the unit
     * @return the description
     */
    private static @NotNull String readMarks(@NotNull Unit unit) {
        Sprite sprite = requireSprite(unit);
        List<String> nodes = new ArrayList<>();

        for (int position = 0; position < sprite.getImages().size(); position++) {
            SpriteImage image = sprite.getImages().get(position);

            if (SelectionImages.isSelectionImage(image)) {
                nodes.add(position + ":" + image.getImageTypeId() + ":" + image.getModifier() + ":" + image.getModifierData1());
            }
        }

        int flags = sprite.getFlags() & SelectionImages.LOCAL_SPRITE_FLAGS;

        return sprite.getSelectionIndex() + " " + flags + " " + sprite.getFlashTimer() + " " + nodes;
    }

    private static @NotNull Sprite requireSprite(@NotNull Unit unit) {
        Sprite sprite = unit.getSpriteOrNull();

        Assertions.assertNotNull(sprite);

        return sprite;
    }

    /**
     * @param game   the game
     * @param player the local player
     * @return the first two Marines or SCVs of the local player, whose death ends no mission
     */
    private static @NotNull Unit @NotNull [] findLocalUnits(@NotNull Game game, int player) {
        UnitPool pool = game.getUnitSystem().getUnitPool();
        List<Unit> units = new ArrayList<>();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0 && units.size() < 2; index = pool.getNextCreatedIndex(index)) {
            Unit unit = pool.getUnit(index);
            boolean common = unit.getUnitId() == ScrUnitIds.TERRAN_MARINE || unit.getUnitId() == ScrUnitIds.TERRAN_SCV;

            if (common && unit.getOwnerIndex() == player && unit.getSpriteOrNull() != null) {
                units.add(unit);
            }
        }

        Assertions.assertEquals(2, units.size(), "the local player has two Marines or SCVs");

        return units.toArray(Unit[]::new);
    }


    @Test
    void rerun_reads_the_local_values_of_the_first_run() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            InterfaceLink link = live.getGame().getInterfaceLink();
            LocalView view = link.getLocalView();
            LocalKeyStates keys = link.getLocalKeyStates();
            LocalInterfaceState state = link.getLocalInterface();
            List<String> first = new ArrayList<>();

            keys.setAllReleased();
            scenario.capture();

            for (int tick = 0; tick < RERUN_TICKS; tick++) {
                view.setView(tick * SCREEN_STEP, tick * SCREEN_STEP, tick, tick);
                keys.setState(KEY, tick);
                keys.setAsyncPressed(KEY, tick % 2 == 0);
                state.setMouseButtons(tick % MOUSE_BUTTON_STATES);
                scenario.runTick();
                first.add(readLocalValues(link));
            }

            view.setView(LIVE_SCREEN_X, LIVE_SCREEN_Y, LIVE_MOUSE_X, LIVE_MOUSE_Y);
            keys.setState(KEY, LIVE_KEY_STATE);
            state.setMouseButtons(LIVE_MOUSE_BUTTONS);

            String liveValues = readLocalValues(link);

            restore(scenario);

            List<String> again = new ArrayList<>();

            for (int tick = 0; tick < RERUN_TICKS; tick++) {
                scenario.runTick();
                again.add(readLocalValues(link));
            }

            Assertions.assertEquals(first, again, "the values each tick of the run again reads");

            live.getSimulation().applyLiveInputs();

            Assertions.assertEquals(liveValues, readLocalValues(link), "the client's values after the run again");
        });
    }

    @Test
    void rerun_keeps_eud_writes_to_interface_storage() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            LocalInterfaceState state = live.getGame().getInterfaceLink().getLocalInterface();
            List<String> read = new ArrayList<>();

            state.setStatusPanelCache(new int[LocalInterfaceState.STATUS_PANEL_CACHE_DWORDS]);
            // As an EUD trigger does, the tick listener reads the cache and counts an entry up in place.
            live.getSimulation().addTickListener((engineGame, tick) -> {
                int[] cache = state.getStatusPanelCache();

                read.add(cache[TICK_CACHE_ENTRY] + " " + cache[CLIENT_CACHE_ENTRY]);
                cache[TICK_CACHE_ENTRY]++;
            });
            scenario.capture();

            int captured = state.getStatusPanelCache()[TICK_CACHE_ENTRY];
            long[] hashes = runWithClientWrite(scenario, () -> state.setStatusPanelCacheEntry(CLIENT_CACHE_ENTRY, CLIENT_CACHE_VALUE));
            List<String> first = List.copyOf(read);

            read.clear();
            restore(scenario);

            Assertions.assertEquals(captured, state.getStatusPanelCache()[TICK_CACHE_ENTRY], "the restored cache");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the cache each tick of the run again reads");
            Assertions.assertEquals(CLIENT_CACHE_VALUE, state.getStatusPanelCache()[CLIENT_CACHE_ENTRY], "the client's write applies again");
        });
    }

    @Test
    void rerun_draws_the_same_creep_variants() throws IOException {
        checkCreepRerun(LocalStateRerunTest::readTileIds);
    }

    @Test
    void rerun_reads_the_restored_creep_graphics() throws IOException {
        checkCreepRerun(LocalStateRerunTest::readCreepGraphics);
    }

    @Test
    void rerun_keeps_the_message_lines_of_the_first_run() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            MessageLines lines = live.getGame().getInterfaceLink().getMessageLines();
            List<String> read = new ArrayList<>();

            live.getSimulation().addTickListener((engineGame, tick) -> read.add(readLines(lines)));
            scenario.capture();

            String captured = readLines(lines);
            long[] hashes = runWithClientWrite(scenario, () -> lines.writeChat(CHAT_SENDER, CHAT_TEXT));
            List<String> first = List.copyOf(read);

            Assertions.assertNotEquals(captured, first.getLast(), "the run writes a line");

            read.clear();
            restore(scenario);

            Assertions.assertEquals(captured, readLines(lines), "the restored lines");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the lines and their deadlines after each tick of the run again");
        });
    }

    @Test
    void rerun_keeps_the_local_selection_with_client_and_death_edits() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            InterfaceLink link = live.getGame().getInterfaceLink();
            LocalSelection selection = new MarkingSelection(live.getGame());
            Unit[] units = findLocalUnits(live.getGame(), game.getLocalPlayer());
            Unit dying = units[0];
            Unit kept = units[1];
            List<String> read = new ArrayList<>();

            link.setLocalSelection(selection);
            link.runLocalAction(() -> selection.showSelection(new Unit[]{dying}));
            // The tick listener kills the first selected unit, whose death removes it from the local selection.
            live.getSimulation().addTickListener((engineGame, tick) -> {
                if (tick == CAPTURE_TICK + TICK_WRITE_TICKS) {
                    live.getGame().getUnitLifecycle().kill(dying, RunningGameScenario.INSTRUCTION_LIMIT);
                }

                read.add(readSelection(selection));
            });
            scenario.capture();

            String captured = readSelection(selection);
            long[] hashes = runWithClientWrite(scenario, () -> link.runLocalAction(() -> selection.showSelection(new Unit[]{dying, kept})));
            List<String> first = List.copyOf(read);

            Assertions.assertEquals(kept.getIndex(), selection.getSelectedPoolIndex(0), "the death leaves the second unit");
            Assertions.assertEquals(LocalSelection.EMPTY_SLOT, selection.getSelectedPoolIndex(1), "the death leaves one unit");

            read.clear();
            restore(scenario);

            Assertions.assertEquals(captured, readSelection(selection), "the restored selection");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the selection after each tick of the run again");
        });
    }

    @Test
    void restore_gives_back_the_selection_marks_of_the_run() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            InterfaceLink link = live.getGame().getInterfaceLink();
            LocalSelection selection = new MarkingSelection(live.getGame());
            Unit[] units = findLocalUnits(live.getGame(), game.getLocalPlayer());
            Unit marked = units[0];
            Unit written = units[1];
            Supplier<String> marks = () -> readMarks(marked) + " | " + readMarks(written);
            List<String> read = new ArrayList<>();

            link.setLocalSelection(selection);
            // The console selects and flashes the first unit; an EUD write puts the second one in the next slot without marking it.
            link.runLocalAction(() -> {
                selection.showSelection(new Unit[]{marked});
                selection.setSelectedPoolIndexRaw(1, written.getIndex());
                requireSprite(marked).setFlashTimer(Sprite.FLASH_DURATION);
            });
            scenario.runTick();
            scenario.confirm();

            Assertions.assertEquals(written.getIndex(), selection.getSelectedPoolIndex(1), "the written slot");
            Assertions.assertEquals(0, requireSprite(written).getFlags() & SelectionImages.LOCAL_SPRITE_FLAGS, "the written unit is not marked");
            Assertions.assertTrue(readMarks(written).endsWith("[]"), "the written unit has no selection node");

            live.getSimulation().addTickListener((engineGame, tick) -> read.add(marks.get()));
            scenario.capture();

            String captured = marks.get();
            long[] hashes = runWithClientWrite(scenario, () -> link.runLocalAction(() -> selection.showSelection(new Unit[]{written, marked})));
            List<String> first = List.copyOf(read);

            Assertions.assertNotEquals(captured, marks.get(), "the run changes the marks");

            read.clear();
            restore(scenario);

            Assertions.assertEquals(captured, marks.get(), "the restored marks");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the marks after each tick of the run again");
        });
    }

    @Test
    void rerun_keeps_the_alert_mark_sprite_selection_index_and_finder_counter() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            LocalInterfaceEffects effects = live.getGame().getLocalInterfaceEffects();
            SearchCounter counter = live.getGame().getUnitSystem().getUnitFinderSearchCounter();
            Unit unit = findLocalUnits(live.getGame(), game.getLocalPlayer())[0];
            Sprite sprite = unit.getSpriteOrNull();
            List<String> read = new ArrayList<>();

            Assertions.assertNotNull(sprite);

            unit.setAlertMark(CAPTURED_ALERT_MARK);
            // As an EUD trigger does, the tick listener writes the alert mark and the sprite's selection index.
            live.getSimulation().addTickListener((engineGame, tick) -> {
                if (tick == CAPTURE_TICK + TICK_WRITE_TICKS) {
                    unit.setAlertMark(TICK_ALERT_MARK);
                    sprite.setSelectionIndex(TICK_SELECTION_INDEX);
                }

                read.add(unit.getAlertMark() + " " + sprite.getSelectionIndex() + " " + counter.getValue());
            });
            scenario.capture();

            int capturedIndex = sprite.getSelectionIndex();
            int capturedCounter = counter.getValue();
            long[] hashes = runWithClientWrite(scenario, () -> effects.markAttackAlertArea(unit.getPositionX(), unit.getPositionY()));
            List<String> first = List.copyOf(read);

            read.clear();
            effects.decrementAttackAlertMarks();
            restore(scenario);

            Assertions.assertEquals(CAPTURED_ALERT_MARK, unit.getAlertMark(), "the restored alert mark");
            Assertions.assertEquals(capturedIndex, sprite.getSelectionIndex(), "the restored selection index");
            Assertions.assertEquals(capturedCounter, counter.getValue(), "the restored finder counter");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the alert mark, the selection index and the finder counter after each tick of the run again");
        });
    }

    @Test
    void finder_counter_and_markers_stay_out_of_the_shared_part() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            UnitSpatialIndex spatialIndex = live.getGame().getUnitSystem().getUnitSpatialIndex();
            SearchCounter counter = live.getGame().getUnitSystem().getUnitFinderSearchCounter();
            Unit unit = findLocalUnits(live.getGame(), game.getLocalPlayer())[0];
            StateSnapshot before = StateSnapshot.capture(live.getSimulation().getGame());
            int capturedCounter = counter.getValue();

            Assertions.assertEquals(CAPTURE_TICK, scenario.getTick());
            Assertions.assertNotNull(spatialIndex);

            // The query of the attack alert moves the counter and stamps the markers of the units around the unit.
            int found = spatialIndex.collectPlacementCandidates(unit.getPositionX() - FINDER_QUERY_RADIUS, unit.getPositionY() - FINDER_QUERY_RADIUS,
                                                                unit.getPositionX() + FINDER_QUERY_RADIUS, unit.getPositionY() + FINDER_QUERY_RADIUS);

            Assertions.assertTrue(found > 0, "the query finds the unit");

            StateSnapshot after = StateSnapshot.capture(live.getSimulation().getGame());

            Assertions.assertNotEquals(capturedCounter, counter.getValue(), "the query moves the counter");
            Assertions.assertArrayEquals(writeSnapshot(before.withoutLocalSection()), writeSnapshot(after.withoutLocalSection()), "the shared part");
            Assertions.assertFalse(Arrays.equals(writeSnapshot(before), writeSnapshot(after)), "the local section holds the counter");
        });
    }

    @Test
    void rerun_keeps_the_stat_text_overrides() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            StatTextOverrides overrides = live.getGame().getInterfaceLink().getStatTextOverrides();
            List<String> read = new ArrayList<>();

            overrides.set(STAT_TEXT_ID, CAPTURED_STAT_TEXT);
            // As a plugin does, the tick listener replaces the text.
            live.getSimulation().addTickListener((engineGame, tick) -> {
                if (tick == CAPTURE_TICK + TICK_WRITE_TICKS) {
                    overrides.set(STAT_TEXT_ID, TICK_STAT_TEXT);
                }

                read.add(overrides.find(STAT_TEXT_ID));
            });
            scenario.capture();

            long[] hashes = scenario.runTicks(RERUN_TICKS);
            List<String> first = List.copyOf(read);
            long changes = overrides.getChangeCount();

            read.clear();
            restore(scenario);

            Assertions.assertEquals(CAPTURED_STAT_TEXT, overrides.find(STAT_TEXT_ID), "the restored text");
            Assertions.assertTrue(overrides.getChangeCount() > changes, "the restore changes the texts");
            Assertions.assertArrayEquals(hashes, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(first, read, "the text after each tick of the run again");
            Assertions.assertEquals(TICK_STAT_TEXT, first.getLast());
        });
    }
}
