package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.session.OwedTimePolicy;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the owed time of a live game's frame schedule up to the lag limit of the game's live speed setting beyond one frame
 * ({@link GameSpeed#getLagLimit}, {@link ReplayFrameRunner#getLiveSpeed()}); past it the schedule restarts with one frame due
 * ({@link OwedTimePolicy#withinLagLimit}). The lag limit follows a change of the speed setting.
 */
public final class LiveLagLimit implements OwedTimePolicy {
    private final @NotNull ReplayFrameRunner frameRunner;

    private int lagLimit;
    private @NotNull OwedTimePolicy policy;

    /**
     * Creates a {@link LiveLagLimit} instance at the game's current live speed setting.
     *
     * @param frameRunner the frame runner of the live game, which holds its live speed setting
     */
    LiveLagLimit(@NotNull ReplayFrameRunner frameRunner) {
        this.frameRunner = frameRunner;

        this.lagLimit = GameSpeed.getLagLimit(frameRunner.getLiveSpeed());
        this.policy   = OwedTimePolicy.withinLagLimit(this.lagLimit);
    }

    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMicroseconds the owed time with the elapsed time added in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @return the owed time the update runs ticks from, at least {@code 0}
     */
    @Override
    public long limitBeforeTicks(long owedMicroseconds, long tickMicroseconds) {
        return this.getCurrentPolicy().limitBeforeTicks(owedMicroseconds, tickMicroseconds);
    }

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMicroseconds the owed time left in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time kept for the next update, at least {@code 0}
     */
    @Override
    public long limitAfterTicks(long owedMicroseconds, long tickMicroseconds, boolean stopped) {
        return this.getCurrentPolicy().limitAfterTicks(owedMicroseconds, tickMicroseconds, stopped);
    }

    /**
     * Returns the engine policy of the current live speed setting's lag limit, created anew when the lag limit changed.
     *
     * @return the engine policy of the current lag limit
     */
    private @NotNull OwedTimePolicy getCurrentPolicy() {
        int current = GameSpeed.getLagLimit(this.frameRunner.getLiveSpeed());

        if (current != this.lagLimit) {
            this.lagLimit = current;
            this.policy   = OwedTimePolicy.withinLagLimit(current);
        }

        return this.policy;
    }


    /**
     * @return the policy's name and current lag limit, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "LiveLagLimit[" + this.lagLimit + " ms]";
    }
}
