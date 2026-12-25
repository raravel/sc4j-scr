package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;

/**
 * Sets the native live frame schedule on a {@link SimulationPacer}: the owed time is kept up to the lag limit of the live speed setting
 * ({@link LiveLagLimit}), an update runs at most {@value GameSpeed#MAXIMUM_LIVE_FRAMES_PER_PASS} frames, and a frame of duration {@code 0} or
 * less is due at once, {@value GameSpeed#UNTIMED_LIVE_FRAMES_PER_PASS} an update ({@link LiveUntimedFrames}). The frame runner of the live
 * game gives the speed setting and the frame duration ({@link ReplayFrameRunner#getLiveSpeed()}, {@link ReplayFrameRunner#getLiveDuration()}).
 */
public final class LivePacing {
    private final @NotNull ReplayFrameRunner frameRunner;

    private final @NotNull LiveLagLimit lagLimit;
    private final @NotNull LiveUntimedFrames untimedFrames;

    /**
     * Creates a {@link LivePacing} instance.
     *
     * @param frameRunner the frame runner of the live game, which holds its live speed setting and frame duration
     */
    LivePacing(@NotNull ReplayFrameRunner frameRunner) {
        this.frameRunner = frameRunner;

        this.lagLimit      = new LiveLagLimit(frameRunner);
        this.untimedFrames = new LiveUntimedFrames(frameRunner);
    }

    /**
     * Creates a {@link SimulationPacer} instance that runs the live frame schedule and follows the tick rate of a game clock, which holds the frame
     * duration of the live speed ({@link SimulationPacer#setGameClock}).
     *
     * @param clock the clock of the live game
     * @return the created {@link SimulationPacer} instance
     */
    public @NotNull SimulationPacer createPacer(@NotNull GameClock clock) {
        SimulationPacer pacer = new SimulationPacer(clock.getTickRate(), GameSpeed.MAXIMUM_LIVE_FRAMES_PER_PASS);

        pacer.setOwedTimePolicy(this.lagLimit);
        pacer.setUntimedTicks(this.untimedFrames);
        pacer.setGameClock(clock);

        return pacer;
    }

    /**
     * Sets the live frame schedule on a pacer that also runs other schedules, changing only what differs: normal speed, paced, the owed time
     * policy, the most frames of an update and the untimed frames of the schedule. While the next frame is timed, the pacer then takes the tick
     * rate of the live frame duration ({@link ReplayFrameRunner#getLiveTickRate()}).
     *
     * @param pacer the pacer
     */
    public void configure(@NotNull SimulationPacer pacer) {
        pacer.setSpeed(SimulationPacer.NORMAL_SPEED);

        if (pacer.getOwedTimePolicy() != this.lagLimit) {
            pacer.setOwedTimePolicy(this.lagLimit);
        }

        if (pacer.getMaximumTicksPerUpdate() != GameSpeed.MAXIMUM_LIVE_FRAMES_PER_PASS) {
            pacer.setMaximumTicksPerUpdate(GameSpeed.MAXIMUM_LIVE_FRAMES_PER_PASS);
        }

        if (pacer.getUntimedTicks() != this.untimedFrames) {
            pacer.setUntimedTicks(this.untimedFrames);
        }

        if (pacer.isUnpaced()) {
            pacer.setUnpaced(false);
        }

        if (this.untimedFrames.isNextTickUntimed()) {
            return;
        }

        TickRate tickRate = this.frameRunner.getLiveTickRate();

        if (!pacer.getTickRate().equals(tickRate)) {
            pacer.setTickRate(tickRate);
        }
    }
}
