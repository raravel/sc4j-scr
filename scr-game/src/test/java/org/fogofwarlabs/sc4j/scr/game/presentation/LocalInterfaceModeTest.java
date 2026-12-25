package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.production.ProductionScenario;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that unit deaths, the unit phase and construction starts leave or recheck the cursor modes of the local interface.
 */
@RequiresInstallation
final class LocalInterfaceModeTest {
    private static final int UNIT_X = 3200;
    private static final int UNIT_Y = 2600;
    private static final int SECOND_UNIT_X = 3240;

    private static final int LOCKDOWN_FRAMES = 200;

    private static final int SITE_TILE = 10;
    private static final int DEPOT_HALF_WIDTH = 48;
    private static final int DEPOT_HALF_HEIGHT = 32;
    private static final int DEPOT_X = SITE_TILE * TerrainTileset.TILE_SIZE + DEPOT_HALF_WIDTH;
    private static final int DEPOT_Y = SITE_TILE * TerrainTileset.TILE_SIZE + DEPOT_HALF_HEIGHT;

    private static @Nullable GameData gameData;
    private static @Nullable ReplayRuntime runtime;

    /**
     * The calls of the local interface's cursor modes.
     */
    private enum Call {
        RECHECK_PLACEMENT,
        LEAVE_PLACEMENT,
        LEAVE_MODES
    }

    /**
     * Records the calls in their order.
     */
    private static final class RecordingInterfaceMode implements LocalInterfaceMode {
        private final @NotNull List<Call> calls;

        private RecordingInterfaceMode() {
            this.calls = new ArrayList<>();
        }

        @Override
        public void recheckPlacement() {
            this.calls.add(Call.RECHECK_PLACEMENT);
        }

        @Override
        public void leavePlacement() {
            this.calls.add(Call.LEAVE_PLACEMENT);
        }

        @Override
        public void leaveModes() {
            this.calls.add(Call.LEAVE_MODES);
        }
    }

    @BeforeAll
    static void startGame() throws IOException {
        gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
        runtime  = RunningGameScenario.startLiveGame(gameData);
    }

    @AfterAll
    static void closeGameData() {
        runtime = null;

        if (gameData != null) {
            gameData.close();
        }
    }

    private static @NotNull Game requireGame() {
        Assertions.assertNotNull(runtime);

        return runtime.getGame();
    }

    private static @NotNull RecordingInterfaceMode installRecording(@NotNull Game game) {
        RecordingInterfaceMode recording = new RecordingInterfaceMode();

        game.getInterfaceLink().setLocalInterfaceMode(recording);

        return recording;
    }

    private static void select(@NotNull Game game, @NotNull Unit @NotNull ... units) {
        LocalSelection selection = game.getInterfaceLink().getLocalSelection();

        for (int position = 0; position < LocalSelection.CAPACITY; position++) {
            selection.setSelectedPoolIndexRaw(position, position < units.length ? units[position].getIndex() : LocalSelection.EMPTY_SLOT);
        }
    }

    private static void stepFrame(@NotNull ReplayRuntime started) {
        Assertions.assertTrue(started.step(0));
    }

    @AfterEach
    void resetInterface() {
        Game game = requireGame();

        game.getInterfaceLink().setLocalInterfaceMode(null);
        select(game);
    }


    @Test
    void a_dying_last_selected_unit_of_the_local_player_leaves_the_modes_then_rechecks_the_placement() {
        RecordingInterfaceMode recording = installRecording(requireGame());

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = requireGame();
            Unit marine = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);

            select(game, marine);
            game.getUnitLifecycle().die(marine, RunningGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertEquals(LocalSelection.EMPTY_SLOT, game.getInterfaceLink().getLocalSelection().getSelectedPoolIndex(0));
        });

        Assertions.assertEquals(List.of(Call.LEAVE_MODES, Call.RECHECK_PLACEMENT), recording.calls);
    }

    @Test
    void a_dying_unit_keeps_the_modes_while_another_unit_stays_selected() {
        RecordingInterfaceMode recording = installRecording(requireGame());

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = requireGame();
            Unit first = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SCV, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
            Unit second = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SCV, SECOND_UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);

            select(game, first, second);
            game.getUnitLifecycle().die(first, RunningGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertEquals(second.getIndex(), game.getInterfaceLink().getLocalSelection().getSelectedPoolIndex(0));
        });

        Assertions.assertEquals(List.of(Call.RECHECK_PLACEMENT), recording.calls);
    }

    @Test
    void a_dying_unit_of_another_player_does_not_recheck_the_placement() {
        RecordingInterfaceMode recording = installRecording(requireGame());

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = requireGame();
            Unit marine = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, UNIT_X, UNIT_Y, RunningGameScenario.COMPUTER);

            game.getUnitLifecycle().die(marine, RunningGameScenario.INSTRUCTION_LIMIT);
        });

        Assertions.assertEquals(List.of(), recording.calls);
    }

    @Test
    void the_unit_phase_leaves_the_modes_when_no_selected_unit_is_enabled() {
        Assertions.assertNotNull(runtime);

        Unit[] marine = new Unit[1];

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            marine[0] = RunningGameScenario.createUnit(requireGame(), ScrUnitIds.TERRAN_MARINE, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
        });

        Game game = requireGame();
        RecordingInterfaceMode recording = installRecording(game);

        select(game, marine[0]);
        stepFrame(runtime);

        Assertions.assertFalse(recording.calls.contains(Call.LEAVE_MODES), "an enabled selected unit keeps the modes");

        marine[0].setLockdownTimer(LOCKDOWN_FRAMES);
        stepFrame(runtime);

        Assertions.assertTrue(recording.calls.contains(Call.LEAVE_MODES), "a selection of disabled units leaves the modes");

        recording.calls.clear();
        marine[0].setLockdownTimer(0);
        select(game);
        stepFrame(runtime);

        Assertions.assertTrue(recording.calls.contains(Call.LEAVE_MODES), "an empty selection leaves the modes");
    }

    @Test
    void an_scv_starting_a_building_rechecks_the_placement() {
        Game game = ProductionScenario.createConstructionGame(gameData);
        RecordingInterfaceMode recording = installRecording(game);
        Unit scv = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_SCV, DEPOT_X, DEPOT_Y, ProductionScenario.PLAYER);

        scv.setBuildQueueIndex(0);
        scv.setFirstBuildQueueType(ScrUnitIds.TERRAN_SUPPLY_DEPOT);

        game.getOrders().issue(scv, ScrOrderIds.PLACE_BUILDING, null, DEPOT_X, DEPOT_Y, ScrUnitIds.NONE, false, RunningGameScenario.INSTRUCTION_LIMIT);
        game.getUnitTerranConstruction().placeBuilding(scv, RunningGameScenario.INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of(), recording.calls, "a builder on its way keeps the placement");

        game.getUnitTerranConstruction().placeBuilding(scv, RunningGameScenario.INSTRUCTION_LIMIT);

        Assertions.assertEquals(ScrOrderIds.CONSTRUCTING_BUILDING, scv.getPrimaryOrder());
        Assertions.assertEquals(List.of(Call.RECHECK_PLACEMENT), recording.calls);
    }
}
