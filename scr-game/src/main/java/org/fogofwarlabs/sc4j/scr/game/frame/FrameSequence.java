package org.fogofwarlabs.sc4j.scr.game.frame;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayFrameRunner;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the engine tick phases of one SC:R game in the native frame order ({@link Step}). {@link Game#register} registers them as the mod's
 * phase list together with the phase of the trigger system ({@link ScrTriggerSystem}), which runs between {@link Step#FOLIAGE} and
 * {@link Step#DISPLAY_CLOCK}.
 * <p>
 * The world phases ({@link ScrFramePhase}) run as steps between {@link Step#WORLD_BEGIN} and {@link Step#WORLD_END}, which open and close the
 * frame phase of the execution scope and the SC:R random gate ({@link GameFrame#beginWorld}, {@link GameFrame#endWorld}). A world step that throws
 * ends the frame phase. The random gate is independent of the engine's active random range; the trigger system opens and closes it around the
 * trigger evaluation ({@link ReplayFrameRunner#updateTriggers()}). Setup ticks run only the world steps. The steps after the world require the
 * frame runner ({@link Game#requireReplayFrameRunner()}).
 */
public final class FrameSequence {
    /**
     * The steps of a frame in native order.
     */
    public enum Step {
        /**
         * Advances the frame counter ({@link ReplayFrameRunner#startFrame()}).
         */
        FRAME_START(PhaseSchedule.RUNNING),
        /**
         * Advances the production statistics by the recorded frame duration ({@link ReplayFrameRunner#advanceProductionStatistics()}).
         */
        PRODUCTION_STATISTICS(PhaseSchedule.RUNNING),
        /**
         * Opens the frame phase of the execution scope and the random gate ({@link GameFrame#beginWorld}); runs in setup ticks too.
         */
        WORLD_BEGIN(PhaseSchedule.RUNNING_AND_SETUP),
        /**
         * Recedes the creep ({@link ScrFramePhase#CREEP}).
         */
        CREEP(ScrFramePhase.CREEP),
        /**
         * Runs the computer players ({@link ScrFramePhase#COMPUTER_PLAYERS}).
         */
        COMPUTER_PLAYERS(ScrFramePhase.COMPUTER_PLAYERS),
        /**
         * Updates the map visibility ({@link ScrFramePhase#VISIBILITY}).
         */
        VISIBILITY(ScrFramePhase.VISIBILITY),
        /**
         * Updates the units ({@link ScrFramePhase#UNITS}).
         */
        UNITS(ScrFramePhase.UNITS),
        /**
         * Updates the bullets ({@link ScrFramePhase#BULLETS}).
         */
        BULLETS(ScrFramePhase.BULLETS),
        /**
         * Runs the step of the independent flingy objects ({@link ScrFramePhase#FLINGIES}).
         */
        FLINGIES(ScrFramePhase.FLINGIES),
        /**
         * Updates the secondary sprite effects ({@link ScrFramePhase#SPRITE_EFFECTS}).
         */
        SPRITE_EFFECTS(ScrFramePhase.SPRITE_EFFECTS),
        /**
         * Closes the random gate and the frame phase of the execution scope ({@link GameFrame#endWorld}).
         */
        WORLD_END(PhaseSchedule.RUNNING_AND_SETUP),
        /**
         * Updates the inactive foliage animations when foliage is shown ({@link ReplayFrameRunner#updateFoliage()}).
         */
        FOLIAGE(PhaseSchedule.RUNNING),
        /**
         * Refreshes the display state when the display clock second changes ({@link ReplayFrameRunner#updateDisplayClock()}).
         */
        DISPLAY_CLOCK(PhaseSchedule.RUNNING_AND_PAUSED);

        private final @NotNull PhaseSchedule schedule;
        private final @Nullable ScrFramePhase worldPhase;

        Step(@NotNull PhaseSchedule schedule) {
            this.schedule   = schedule;
            this.worldPhase = null;
        }

        Step(@NotNull ScrFramePhase worldPhase) {
            this.schedule   = PhaseSchedule.RUNNING_AND_SETUP;
            this.worldPhase = worldPhase;
        }

        /**
         * @return when the engine tick runs the step
         */
        public @NotNull PhaseSchedule getSchedule() {
            return this.schedule;
        }

        /**
         * @return the world phase the step runs, or {@code null} for a step outside the world phases
         */
        public @Nullable ScrFramePhase getWorldPhase() {
            return this.worldPhase;
        }
    }

    /**
     * Runs one step of the frame sequence of a game.
     */
    private static final class StepPhase implements TickPhase {
        private final @NotNull Game game;
        private final @NotNull Step step;

        private StepPhase(@NotNull Game game, @NotNull Step step) {
            this.game = game;
            this.step = step;
        }

        /**
         * @return the ticks this phase runs in: the schedule of its step
         */
        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return this.step.getSchedule();
        }

        /**
         * Runs this phase of the current tick.
         * <p>
         * A world phase that throws ends the frame phase of the execution scope ({@link GameFrame#abortWorld}) without advancing the phase index of
         * the frame.
         *
         * @param game the game
         */
        @Override
        public void run(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
            ScrFramePhase worldPhase = this.step.getWorldPhase();

            if (worldPhase != null) {
                GameFrame frame = this.game.requireFrame();
                boolean completed = false;

                try {
                    worldPhase.update(this.game, frame);

                    completed = true;
                } finally {
                    if (!completed) {
                        frame.abortWorld(this.game);
                    }
                }

                return;
            }

            switch (this.step) {
                case FRAME_START -> this.game.requireReplayFrameRunner().startFrame();
                case PRODUCTION_STATISTICS -> this.game.requireReplayFrameRunner().advanceProductionStatistics();
                case WORLD_BEGIN -> this.game.requireFrame().beginWorld(this.game);
                case WORLD_END -> this.game.requireFrame().endWorld(this.game);
                case FOLIAGE -> this.game.requireReplayFrameRunner().updateFoliage();
                case DISPLAY_CLOCK -> this.game.requireReplayFrameRunner().updateDisplayClock();
                default -> throw Exceptions.newIllegalStateException("The frame step {0} has no phase.", this.step);
            }
        }
    }

    private final @NotNull StepPhase @NotNull [] phases;

    /**
     * Creates a {@link FrameSequence} instance with one phase per step for a game.
     *
     * @param game the game whose frames the phases run
     */
    public FrameSequence(@NotNull Game game) {
        Step[] steps = Step.values();

        this.phases = new StepPhase[steps.length];

        for (Step step : steps) {
            this.phases[step.ordinal()] = new StepPhase(game, step);
        }
    }

    /**
     * Returns the phase of one step.
     *
     * @param step the step
     * @return the phase that runs the step
     */
    public @NotNull TickPhase getPhase(@NotNull Step step) {
        return this.phases[step.ordinal()];
    }
}
