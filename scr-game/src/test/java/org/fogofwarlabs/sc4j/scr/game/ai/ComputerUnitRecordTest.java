package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the computer unit record: its build queue data moves with the build queue, and a reference names only a record of the pool of its kind.
 */
final class ComputerUnitRecordTest {
    /**
     * The regions and the scheduler counters of the computer-player phase outside an installation.
     */
    private static final int REGION_COUNT = 1;
    private static final int COUNTER_COUNT = 8;
    /**
     * A reference to the first record of kind {@code 5}, which has no record pool.
     */
    private static final int UNKNOWN_KIND_REFERENCE = 0x50001;

    @Test
    void decode_reference_should_reject_a_kind_without_a_record_pool() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);
        ComputerPlayerPhase phase = new ComputerPlayerPhase(game, REGION_COUNT, new int[COUNTER_COUNT],
                                                            new int[REGION_COUNT * PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        ComputerUnitRecord military = phase.getUnitRecord(ComputerUnitRecord.KIND_MILITARY, 0);

        Assertions.assertSame(military, ComputerUnitRecord.decodeReference(phase, ComputerUnitRecord.encodeReference(military)));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> ComputerUnitRecord.decodeReference(phase, UNKNOWN_KIND_REFERENCE));
    }

    @RequiresInstallation
    @Test
    void queue_slot_data_moves_with_canceled_build_queue_entry() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = Game.create(data, new GameMap(32, 32, 0, new int[1024]), 1);

            game.getPlayerTable().setPlayer(0, new Player(0, 0, PlayerTypes.HUMAN, 1, 0));

            ComputerUnitRecord record = new ComputerUnitRecord(ComputerUnitRecord.KIND_BUILDING, 1);
            UnitPool units = new UnitPool(1);

            UnitPoolScenario.bindComputerRecords(units, ComputerUnitRecordScenario.createRecordPools(record));

            Unit barracks = units.getUnit(1);

            barracks.setOwnerIndex(0);
            barracks.setComputerRecord(record);

            ComputerTown first = new ComputerTown(1);
            ComputerTown second = new ComputerTown(2);

            barracks.setBuildQueueIndex(3);

            int[] slots = {ScrUnitIds.TERRAN_GHOST, ScrUnitIds.NONE, ScrUnitIds.NONE, ScrUnitIds.TERRAN_MARINE, ScrUnitIds.TERRAN_FIREBAT};

            barracks.setFirstBuildQueueType(slots[0]);
            barracks.setSecondBuildQueueType(slots[1]);
            barracks.setThirdBuildQueueType(slots[2]);
            barracks.setFourthBuildQueueType(slots[3]);
            barracks.setFifthBuildQueueType(slots[4]);

            record.queueKinds[3]   = 1;
            record.queueTargets[3] = first;
            record.queueKinds[4]   = 2;
            record.queueTargets[4] = second;
            record.queueKinds[0]   = 4;
            record.queueTargets[0] = null;
            record.queueKinds[1]   = 0;

            game.getUnitLifecycle().cancelBuildQueueEntry(barracks, 0, 1000);

            Assertions.assertEquals(32, barracks.getBuildQueueUnitType(3));
            Assertions.assertEquals(1, barracks.getBuildQueueUnitType(4));
            Assertions.assertEquals(228, barracks.getBuildQueueUnitType(0));
            Assertions.assertEquals(2, record.queueKinds[3]);
            Assertions.assertSame(second, record.queueTargets[3]);
            Assertions.assertEquals(4, record.queueKinds[4]);
            Assertions.assertNull(record.queueTargets[4]);
            Assertions.assertEquals(0, record.queueKinds[0], "The slot emptied by the move takes the empty slot's data.");
            Assertions.assertNull(record.queueTargets[0]);
        }
    }
}
