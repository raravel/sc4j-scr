package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the host display update of a game as a tick listener of the game's simulation: the local interface's display panels finish their frame
 * ({@link InterfaceLink#requestDisplayFrame}). The update runs after each startup phase ({@link #onSetupTick}), after each game loop that
 * completed its frame ({@link #onTick}) and after a restore ({@link #onRestore}).
 * <p>
 * The display listens after the replay session ({@link ReplaySession#createStart}).
 */
public final class ReplayDisplay implements TickListener {
    private final @NotNull Game game;

    private final int totalFrames;
    private final int recordedFramePeriod;

    /**
     * Creates a {@link ReplayDisplay} instance for a game.
     *
     * @param game                the game
     * @param totalFrames         the recorded frame count of the replay
     * @param recordedFramePeriod the frame duration of the recorded speed
     */
    public ReplayDisplay(@NotNull Game game, int totalFrames, int recordedFramePeriod) {
        this.game = game;

        this.totalFrames         = totalFrames;
        this.recordedFramePeriod = recordedFramePeriod;
    }

    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick never runs again; its effects are
     * submitted with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Runs the host display update of the startup phase, then expires the message lines on the host clock
     * ({@link MessageLines#expireByHostClock}).
     *
     * @param game the game in its state after the setup tick
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onSetupTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.finishFrame();
        this.game.getInterfaceLink().getMessageLines().expireByHostClock();
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Runs the host display update of a game loop that completed its frame ({@link ReplayFrameRunner#isFrameCompleted()}); a held paused loop
     * and a loop that ended the game have none.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        if (this.game.requireReplayFrameRunner().isFrameCompleted()) {
            this.finishFrame();
        }
    }

    /**
     * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
     * <p>
     * Finishes a display frame of the restored game, so the display panels show its frame ({@link #finishFrame}); the message lines keep their
     * restored state.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        this.finishFrame();
    }

    /**
     * Finishes the local interface's display frame of the game's current frame ({@link InterfaceLink#requestDisplayFrame}).
     *
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    private void finishFrame() {
        this.game.getInterfaceLink().requestDisplayFrame(this.game.getCurrentFrame(), this.totalFrames, this.recordedFramePeriod);
    }
}
