package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.session.UntimedTicks;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;

/**
 * Says when a live game's next frame has no duration: its live frame duration ({@link ReplayFrameRunner#getLiveDuration()}) is {@code 0} or
 * less. Such a frame is due at once, {@value GameSpeed#UNTIMED_LIVE_FRAMES_PER_PASS} per pass of the live game loop.
 */
public final class LiveUntimedFrames implements UntimedTicks {
    private final @NotNull ReplayFrameRunner frameRunner;

    /**
     * Creates a {@link LiveUntimedFrames} instance.
     *
     * @param frameRunner the frame runner of the live game, which holds its live frame duration
     */
    LiveUntimedFrames(@NotNull ReplayFrameRunner frameRunner) {
        this.frameRunner = frameRunner;
    }

    /**
     * @return {@code true} if the game's next tick takes no time, {@code false} if it takes the time of the pacer's tick rate
     */
    @Override
    public boolean isNextTickUntimed() {
        return this.frameRunner.getLiveDuration() <= 0;
    }

    /**
     * @return the most untimed ticks one update runs at normal speed, at least {@code 1}; at a higher speed the most is that many times the speed
     */
    @Override
    public int getTicksPerUpdate() {
        return GameSpeed.UNTIMED_LIVE_FRAMES_PER_PASS;
    }


    /**
     * @return the policy's name and the live frame duration, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "LiveUntimedFrames[" + this.frameRunner.getLiveDuration() + " ms]";
    }
}
