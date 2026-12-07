package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class LockstepHubTest {
    @Test
    void aStepArrivesOnlyOnceEveryPlayerSentIt() {
        LockstepHub hub = new LockstepHub(0, 1, 2);
        LockstepTransport first = hub.transport(0);
        LockstepTransport second = hub.transport(1);
        LockstepTransport third = hub.transport(2);

        first.sendTurn(new byte[]{10});
        second.sendTurn(new byte[]{20});

        assertNull(first.receiveTurns());
        assertEquals(1, first.getTurnsInTransit());

        third.sendTurn(new byte[]{30});

        List<PeerTurn> step = first.receiveTurns();

        assertNotNull(step);
        assertEquals(3, step.size());
        assertArrayEquals(new byte[]{10}, step.get(0).getTurn());
        assertArrayEquals(new byte[]{20}, step.get(1).getTurn());
        assertArrayEquals(new byte[]{30}, step.get(2).getTurn());
        assertEquals(0, first.getTurnsInTransit());
        assertNull(first.receiveTurns());
        // Every player receives the same step, in the order of the ids.
        assertArrayEquals(new byte[]{30}, third.receiveTurns().get(2).getTurn());
        assertEquals(1, hub.getReceivedSteps(0));
        assertEquals(0, hub.getReceivedSteps(1));
        assertEquals(1, hub.getSentTurns(1));
    }

    @Test
    void stepsArriveInOrder() {
        LockstepHub hub = new LockstepHub(4, 7);
        LockstepTransport first = hub.transport(0);
        LockstepTransport second = hub.transport(1);

        for (byte turn = 1; turn <= 3; turn++) {
            first.sendTurn(new byte[]{turn});
            second.sendTurn(new byte[]{(byte) (turn + 100)});
        }

        assertEquals(3, first.getTurnsInTransit());

        for (byte turn = 1; turn <= 3; turn++) {
            List<PeerTurn> step = second.receiveTurns();

            assertNotNull(step);
            assertArrayEquals(new byte[]{turn}, step.get(0).getTurn());
            assertArrayEquals(new byte[]{(byte) (turn + 100)}, step.get(1).getTurn());
        }

        assertNull(second.receiveTurns());
    }

    @Test
    void idsMustBeGivenAndDistinct() {
        assertThrows(IllegalArgumentException.class, LockstepHub::new);
        assertThrows(IllegalArgumentException.class, () -> new LockstepHub(1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> new LockstepHub(0, 1).transport(2));
    }
}
