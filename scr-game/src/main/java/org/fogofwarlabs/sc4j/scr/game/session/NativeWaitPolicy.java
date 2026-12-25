package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.WaitPolicy;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the native policy of the waiting-for-players dialog: the countdown never holds. It counts down from its full count, or from two
 * less than the last count when the previous dialog closed less than two minutes before, one second per second, to zero, at which a player
 * may drop the awaited players.
 */
public final class NativeWaitPolicy implements WaitPolicy {
    /**
     * Creates a {@link NativeWaitPolicy} instance.
     */
    public NativeWaitPolicy() {
    }

    /**
     * Tests whether the countdown holds; called at every update of the waiting state while a participant is overdue.
     *
     * @param waiting      the waiting state, with its awaited participants and their connection states
     * @param waitedMillis the time since the wait started, in milliseconds of the transport's clock
     * @return {@code false}
     */
    @Override
    public boolean holdsCountdown(@NotNull WaitingState waiting, long waitedMillis) {
        return false;
    }
}
