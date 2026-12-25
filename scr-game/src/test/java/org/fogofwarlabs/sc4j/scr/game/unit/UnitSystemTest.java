package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordPools;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Function;

/**
 * Checks that the state snapshot of {@link UnitSystem} restores its unit lists and creation inputs and rejects snapshots that do not fit it.
 */
final class UnitSystemTest {
    /**
     * The unit capacity of the systems outside a game.
     */
    private static final int POOL_CAPACITY = 4;

    /**
     * The slots, owner and local player written to the unit lists and creation inputs of the source system.
     */
    private static final int FIRST_SLOT = 1;
    private static final int SECOND_SLOT = 2;
    private static final int THIRD_SLOT = 3;
    private static final int OWNER = 5;
    private static final int LOCAL_PLAYER = 6;

    /**
     * The pool index of the computer records of the units outside a game.
     */
    private static final int RECORD_INDEX = 7;

    private static @NotNull UnitSystem createSystem(int capacity) {
        UnitSystem system = new UnitSystem(new SearchCounter());

        system.initializeUnitPool(capacity);

        return system;
    }


    @RequiresInstallation
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        Function<Game, UnitSystem> part = Game::getUnitSystem;

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, part, SnapshotRoundTripScenario.copyFromLaterGame(gameData, part));
        }
    }

    @Test
    void read_snapshot_should_restore_the_unit_lists_and_the_creation_inputs() throws IOException {
        UnitSystem source = createSystem(POOL_CAPACITY);
        UnitSystem target = createSystem(POOL_CAPACITY);
        UnitPool sourcePool = source.requireUnitPool();

        sourcePool.setListHeadRaw(UnitPool.ListHead.FIRST_HIDDEN, SECOND_SLOT);
        sourcePool.setListHeadRaw(UnitPool.ListHead.FIRST_REVEALER, THIRD_SLOT);
        sourcePool.setNextCreatedIndexRaw(FIRST_SLOT, THIRD_SLOT);
        sourcePool.setPreviousOwnerIndexRaw(SECOND_SLOT, FIRST_SLOT);
        sourcePool.setFirstOwnerIndexRaw(OWNER, FIRST_SLOT);
        source.setUnitCreationContext(new UnitCreationContext(true, false, true, false, LOCAL_PLAYER));
        target.setUnitCreationContext(null);

        SystemSnapshotScenario.copySnapshot(source, target);

        UnitPool targetPool = target.requireUnitPool();
        UnitCreationContext targetContext = target.requireUnitCreationContext();

        Assertions.assertEquals(SECOND_SLOT, targetPool.getFirstCreatedIndex(false));
        Assertions.assertEquals(THIRD_SLOT, targetPool.getFirstRevealerIndex());
        Assertions.assertEquals(THIRD_SLOT, targetPool.getNextCreatedIndex(FIRST_SLOT));
        Assertions.assertEquals(FIRST_SLOT, targetPool.getPreviousOwnerIndex(SECOND_SLOT));
        Assertions.assertEquals(FIRST_SLOT, targetPool.getFirstOwnerIndex(OWNER));
        Assertions.assertTrue(targetContext.preservesNegativeTypeCounts());
        Assertions.assertFalse(targetContext.isRegistryPresent());
        Assertions.assertTrue(targetContext.isFoliageEnabled());
        Assertions.assertFalse(targetContext.isCompletionRefreshSuppressed());
        Assertions.assertEquals(LOCAL_PLAYER, targetContext.getLocalPlayer());
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(source), SystemSnapshotScenario.captureSnapshot(target));
    }

    @Test
    void read_snapshot_should_reject_a_snapshot_without_the_unit_pool() {
        UnitSystem source = new UnitSystem(new SearchCounter());
        UnitSystem target = createSystem(POOL_CAPACITY);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }

    @Test
    void read_snapshot_should_reject_a_unit_pool_of_another_capacity() {
        UnitSystem source = createSystem(POOL_CAPACITY);
        UnitSystem target = createSystem(POOL_CAPACITY + 1);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }

    @Test
    void read_snapshot_should_reject_a_computer_record_reference_that_names_no_record() throws IOException {
        UnitSystem source = createSystem(POOL_CAPACITY);
        UnitSystem target = createSystem(POOL_CAPACITY);
        UnitPool sourcePool = source.requireUnitPool();
        UnitPool targetPool = target.requireUnitPool();
        ComputerUnitRecord pooled = new ComputerUnitRecord(ComputerUnitRecord.KIND_MILITARY, RECORD_INDEX);
        ComputerUnitRecord missing = new ComputerUnitRecord(ComputerUnitRecord.KIND_BUILDING, RECORD_INDEX);
        ComputerUnitRecordPools pools = ComputerUnitRecordScenario.createRecordPools(pooled);

        sourcePool.bindComputerRecords(pools);
        targetPool.bindComputerRecords(pools);
        sourcePool.getUnit(FIRST_SLOT).setComputerRecord(pooled);
        targetPool.getUnit(FIRST_SLOT).setComputerRecord(pooled);

        SystemSnapshotScenario.copySnapshot(source, target);

        targetPool.getComputerRecords().set(SECOND_SLOT, ComputerUnitRecord.encodeReference(missing));

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }
}
