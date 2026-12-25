package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.OrdersDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.TechdataDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UnitsDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UpgradesDat;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

/**
 * Checks that the requirement indexes are machine state: an upgrade test of one machine's buttons, outside the ticks, builds the upgrade index
 * of that machine's game only, and the shared state hashes of both machines stay the same while the full state hashes and the index values
 * differ.
 */
final class RequirementIndexStateHashTest {
    /**
     * The frames each game runs before the checks.
     */
    private static final int FRAMES = 8;
    /**
     * The requirement index of a type whose index no test built yet.
     */
    private static final int UNINDEXED = 0xFFFF;

    private static @NotNull ReplayRuntime start(@NotNull ReplayFile replay, @NotNull GameData gameData) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);

        runtime.start(0);

        while (runtime.getGame().getCurrentFrame() < FRAMES) {
            Assertions.assertTrue(runtime.step(0));
        }

        return runtime;
    }

    private static @NotNull IntColumn getUpgradeIndices(@NotNull Game game) {
        TypeTable<UpgradeType> upgrades = game.getEngineGame().getContent().getTable(UpgradeType.KIND);

        return upgrades.getColumn((IntProperty) ScrDatKind.UPGRADES.getProperty(UpgradesDat.REQUIREMENT_INDEX));
    }

    private static @NotNull Unit findUnit(@NotNull Game game) {
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        int index = pool.getFirstCreatedIndex(true);

        Assertions.assertNotEquals(0, index, "the game has a unit");

        return pool.getUnit(index);
    }

    private static @NotNull StateScope getScope(@NotNull ScrDatKind kind, @NotNull String field) {
        return kind.getProperty(field).getScope();
    }


    @Test
    void the_requirement_index_columns_are_machine_columns() {
        Assertions.assertSame(StateScope.MACHINE, getScope(ScrDatKind.UNITS, UnitsDat.REQUIREMENT_INDEX));
        Assertions.assertSame(StateScope.MACHINE, getScope(ScrDatKind.ORDERS, OrdersDat.REQUIREMENT_INDEX));
        Assertions.assertSame(StateScope.MACHINE, getScope(ScrDatKind.TECHDATA, TechdataDat.RESEARCH_REQUIREMENT_INDEX));
        Assertions.assertSame(StateScope.MACHINE, getScope(ScrDatKind.TECHDATA, TechdataDat.USE_REQUIREMENT_INDEX));
        Assertions.assertSame(StateScope.MACHINE, getScope(ScrDatKind.UPGRADES, UpgradesDat.REQUIREMENT_INDEX));
        Assertions.assertSame(StateScope.SHARED, getScope(ScrDatKind.UNITS, UnitsDat.GROUP_FLAGS));
    }

    @RequiresInstallation
    @Test
    void an_upgrade_test_of_one_machine_keeps_the_shared_state_hash() throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_TVT_PYTHON)));

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game tested = start(replay, gameData).getGame();
            Game other = start(replay, gameData).getGame();
            IntColumn testedIndices = getUpgradeIndices(tested);
            IntColumn otherIndices = getUpgradeIndices(other);
            Unit unit = findUnit(tested);

            Assertions.assertEquals(UNINDEXED, testedIndices.get(ScrUpgradeIds.TERRAN_INFANTRY_ARMOR), "no test built the index yet");
            Assertions.assertEquals(tested.getEngineGame().computeStateHash(), other.getEngineGame().computeStateHash());

            tested.getRequirements().checkUpgrade(unit, ScrUpgradeIds.TERRAN_INFANTRY_ARMOR, unit.getOwnerIndex());

            Assertions.assertNotEquals(UNINDEXED, testedIndices.get(ScrUpgradeIds.TERRAN_INFANTRY_ARMOR), "the test built the index");
            Assertions.assertEquals(UNINDEXED, otherIndices.get(ScrUpgradeIds.TERRAN_INFANTRY_ARMOR));
            Assertions.assertEquals(other.getEngineGame().computeSharedStateHash(), tested.getEngineGame().computeSharedStateHash());
            Assertions.assertEquals(other.getEngineGame().computeSharedStateHashBreakdown().getNames(),
                                    tested.getEngineGame().computeSharedStateHashBreakdown().getNames());
            Assertions.assertNotEquals(other.getEngineGame().computeStateHash(), tested.getEngineGame().computeStateHash());
        }
    }
}
