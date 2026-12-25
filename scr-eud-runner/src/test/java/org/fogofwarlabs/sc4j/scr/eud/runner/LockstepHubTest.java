package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void aDepartedPlayersLeaveCommandFollowsTheTurnsItSent() {
        LockstepHub hub = new LockstepHub(0, 1, 2);
        LockstepTransport first = hub.transport(0);
        LockstepTransport second = hub.transport(1);
        LockstepTransport third = hub.transport(2);

        for (byte turn = 1; turn <= 2; turn++) {
            first.sendTurn(new byte[]{turn});
            second.sendTurn(new byte[]{(byte) (turn + 10)});
        }

        third.sendTurn(new byte[]{21});
        second.leave(org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason.of(3));
        // A departed player's later turns are discarded.
        second.sendTurn(new byte[]{99});
        third.sendTurn(new byte[]{22});

        assertTrue(hub.hasDeparted(1));
        assertFalse(hub.hasDeparted(0));

        // The turns the player sent before leaving still arrive.
        assertEquals(3, first.receiveTurns().size());
        assertEquals(3, first.receiveTurns().size());

        first.sendTurn(new byte[]{3});
        third.sendTurn(new byte[]{23});

        List<PeerTurn> step = first.receiveTurns();

        assertNotNull(step);
        assertEquals(3, step.size());
        // Leave Game (0x57) with the reason byte, as the departed player's command, before the step's turns.
        assertEquals(1, step.getFirst().getPeer().getNumber());
        assertArrayEquals(new byte[]{0x57, 3}, step.getFirst().getTurn());
        assertArrayEquals(new byte[]{3}, step.get(1).getTurn());
        assertArrayEquals(new byte[]{23}, step.get(2).getTurn());

        first.sendTurn(new byte[]{4});
        third.sendTurn(new byte[]{24});

        // From then on the steps go on without the player, and its leave is not repeated.
        assertEquals(2, first.receiveTurns().size());
        assertEquals(3, third.receiveTurns().size());
    }

    @Test
    void aDropCarriesItsReasonAndADepartureHappensOnce() {
        LockstepHub hub = new LockstepHub(0, 1);
        LockstepTransport first = hub.transport(0);

        hub.depart(1, 6);
        hub.depart(1, 3);
        first.sendTurn(new byte[]{1});

        List<PeerTurn> step = first.receiveTurns();

        assertNotNull(step);
        assertArrayEquals(new byte[]{0x57, 6}, step.getFirst().getTurn());
        assertEquals(2, step.size());
        assertThrows(IndexOutOfBoundsException.class, () -> hub.depart(2, 3));
    }

    @Test
    void idsMustBeGivenAndDistinct() {
        assertThrows(IllegalArgumentException.class, LockstepHub::new);
        assertThrows(IllegalArgumentException.class, () -> new LockstepHub(1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> new LockstepHub(0, 1).transport(2));
    }
}
