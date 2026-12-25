package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the snapshot of the local turns in transit of a game without network peers.
 */
final class LoopbackTurnsTest {
    /**
     * The Stop command, which the oldest turn in transit carries after its Sync command.
     */
    private static final byte @NotNull [] STOP_COMMAND = {0x1A, 0x00};
    /**
     * The turns kept in transit.
     */
    private static final int TURNS_IN_TRANSIT = 3;

    @Test
    void read_snapshot_should_restore_the_turns_in_transit_in_order() throws IOException {
        OutgoingTurnBuffer sourceTurn = new OutgoingTurnBuffer(LiveGame.MAXIMUM_TURN_BYTES);
        LoopbackTurns source = new LoopbackTurns(sourceTurn);
        LoopbackTurns target = new LoopbackTurns(new OutgoingTurnBuffer(LiveGame.MAXIMUM_TURN_BYTES));

        sourceTurn.queue(STOP_COMMAND);
        source.exchangeTurn(TURNS_IN_TRANSIT);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(TURNS_IN_TRANSIT, target.getTurnsInTransit());

        byte[] oldest = target.exchangeTurn(0);

        Assertions.assertEquals(OutgoingTurnBuffer.SYNC_COMMAND_LENGTH + STOP_COMMAND.length, oldest.length, "The oldest turn carries the Stop.");
        Assertions.assertArrayEquals(source.exchangeTurn(0), oldest);

        for (int index = 1; index < TURNS_IN_TRANSIT; index++) {
            Assertions.assertArrayEquals(source.exchangeTurn(0), target.exchangeTurn(0));
        }

        Assertions.assertEquals(0, target.getTurnsInTransit());
    }
}
