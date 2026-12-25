package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.frame.FrameSequence;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerSystem;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the controls of the native frame of an engine tick and runs the steps of the game's frame sequence ({@link FrameSequence}) after the
 * world step. The tick's inputs ({@link ReplaySession}) decide at the tick's command point, after the commands, whether the tick runs a frame
 * ({@link #prepareFrame}) or none ({@link #skipFrame}): a frame runs while the trigger phase gate is open and pauses the engine tick while it
 * is set, and a game loop without a frame pauses the engine tick and skips the steps that run while paused. Startup phases and host
 * scheduling are supplied by the caller.
 * <p>
 * The state snapshot holds the game's speed configuration and the controls that change after creation ({@link #writeSnapshot}); the game
 * system writes it with its own part ({@link Game#writeSnapshot}).
 * <p>
 * The runner gives the frame timing of the live game loop and the live frame schedule that paces it ({@link #getLivePacing()}).
 */
public final class ReplayFrameRunner implements SnapshotContributor {
    private static final int VIEWPORT_VALUE_COUNT = 4;
    private static final int MILLISECONDS_PER_SECOND = 1000;
    private static final int BYTE_MASK = 0xFF;

    private final @NotNull Game game;
    private final @NotNull GameFrame frame;
    private final @NotNull ScrTriggerContext triggerContext;

    private final @NotNull GameSpeed timing;
    /**
     * The speed of the game's lobby, which the replay header records.
     */
    private final int lobbySpeed;
    private final int recordedFrameDuration;

    private final boolean foliageEnabled;

    private final int @NotNull [] viewport;

    private final int instructionLimit;
    private final int triggerPhaseGate;
    private final int triggersEnabledWhileGated;

    private final @NotNull LivePacing livePacing;

    private boolean replayFlag;
    private int gameSpeedOption;

    private boolean frameRuns;
    private int phaseGate;
    private int enabledWhileGated;
    private int displaySeconds;

    /**
     * Creates a {@link ReplayFrameRunner} instance for a game.
     * <p>
     * Sets the runner and the trigger context on the game, and the frame timing on the trigger context.
     *
     * @param game                      the initialized game
     * @param frame                     the phase contexts of the game's frames
     * @param triggerContext            the initialized trigger context
     * @param timing                    the game's speed configuration
     * @param recordedSpeed             the game speed the replay header records, from {@code 0} through {@code 6}
     * @param foliageEnabled            whether foliage is shown
     * @param viewport                  the viewport's tile coordinates and pixel dimensions, four values
     * @param instructionLimit          the positive movement and script instruction budget
     * @param triggerPhaseGate          the trigger phase gate bits each frame ORs into the context's gate
     * @param triggersEnabledWhileGated the trigger enable BYTE each frame ORs into the context's value
     * @param initialDisplaySeconds     the display clock in seconds
     * @throws IllegalArgumentException if the recorded speed, the viewport length or the instruction budget is out of range
     */
    public ReplayFrameRunner(@NotNull Game game,
                             @NotNull GameFrame frame,
                             @NotNull ScrTriggerContext triggerContext,
                             @NotNull GameSpeed timing, int recordedSpeed,
                             boolean foliageEnabled,
                             int @NotNull [] viewport,
                             int instructionLimit,
                             int triggerPhaseGate, int triggersEnabledWhileGated,
                             int initialDisplaySeconds) {
        if (recordedSpeed < 0 || recordedSpeed > GameSpeed.FASTEST || viewport.length != VIEWPORT_VALUE_COUNT || instructionLimit <= 0) {
            throw Exceptions.newIllegalArgumentException("Native replay caller controls are outside their represented ranges.");
        }

        this.game           = game;
        this.frame          = frame;
        this.triggerContext = triggerContext;

        this.timing                = timing;
        this.lobbySpeed            = recordedSpeed;
        this.recordedFrameDuration = GameSpeed.getBaseDuration(recordedSpeed);

        this.foliageEnabled = foliageEnabled;

        this.viewport = viewport.clone();

        this.instructionLimit          = instructionLimit;
        this.triggerPhaseGate          = triggerPhaseGate;
        this.triggersEnabledWhileGated = triggersEnabledWhileGated & BYTE_MASK;

        this.livePacing = new LivePacing(this);

        this.replayFlag      = true;
        this.gameSpeedOption = -1;

        this.frameRuns         = false;
        this.phaseGate         = 0;
        this.enabledWhileGated = 0;
        this.displaySeconds    = initialDisplaySeconds;

        game.setTriggerContext(triggerContext);
        game.setReplayFrameRunner(this);
        triggerContext.setFrameTiming(timing);
    }

    /**
     * @return the game this runner runs
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the game's speed configuration, timeouts and turn-wait budget
     */
    public @NotNull GameSpeed getFrameTiming() {
        return this.timing;
    }

    /**
     * @return the speed setting of the live game loop from {@code 0} through {@code 6} ({@link GameSpeed#selectLiveSpeed})
     */
    public int getLiveSpeed() {
        return GameSpeed.selectLiveSpeed(this.game.getRequestedGameSpeed(), this.lobbySpeed);
    }

    /**
     * Returns the frame duration of the live game loop at its speed setting ({@link #getLiveSpeed()}), the override duration when an override is
     * selected, as the duration table holds it ({@link GameSpeed#getDuration}), which may be {@code 0} or less.
     *
     * @return the frame duration in milliseconds
     */
    public int getLiveDuration() {
        return this.timing.getDuration(this.getLiveSpeed());
    }

    /**
     * Returns the tick rate of the live game loop: one tick of its frame duration, clamped ({@link GameSpeed#getLiveTickRate}).
     *
     * @return the tick rate
     */
    public @NotNull TickRate getLiveTickRate() {
        return this.timing.getLiveTickRate(this.getLiveSpeed());
    }

    /**
     * @return the live frame schedule of the game, which paces its frames at the live game loop's timing
     */
    public @NotNull LivePacing getLivePacing() {
        return this.livePacing;
    }

    /**
     * @return {@code true} if commands and triggers run without advancing a frame, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.triggerContext.getPhaseGate() != 0;
    }

    /**
     * Checks whether the current or last tick completed its frame: it ran one, paused or not ({@link #prepareFrame}), and the game did not end.
     *
     * @return {@code true} if the tick completed its frame, {@code false} otherwise (a tick without a frame, {@link #skipFrame}, or a game that ended)
     */
    public boolean isFrameCompleted() {
        return this.frameRuns && this.game.getEnd() == null;
    }

    /**
     * Sets whether the replay rules of the trigger phase and its speed apply.
     *
     * @param replayFlag whether the session plays a replay
     */
    public void setReplayFlag(boolean replayFlag) {
        this.replayFlag = replayFlag;
    }

    /**
     * Sets the viewer speed used by replay trigger timers, or the profile speed when unset.
     *
     * @param speed the speed option, or {@code -1} for the profile speed
     * @throws IllegalArgumentException if the speed is outside the supported options
     */
    public void setGameSpeedOption(int speed) {
        if (speed < -1 || speed > GameSpeed.FASTEST) {
            throw Exceptions.newIllegalArgumentException("The game speed option must be -1 or 0..6: {0}", speed);
        }

        this.gameSpeedOption = speed;
    }


    /**
     * Checks the game's contexts before any pending command is consumed, then sets the host clock that the message lines read during the
     * tick ({@link MessageLines#prepareTickClock}).
     *
     * @throws IllegalStateException         if an earlier frame stopped part way and no restore ended the engine tick runner's failure since
     * @throws UnsupportedOperationException if the world, selection, execution scope, production statistics or foliage state is not initialized
     */
    public void prepareCommands() {
        if (this.game.getEngineGame().getTickRunner().isFailed()) {
            throw Exceptions.newIllegalStateException("The native replay caller stopped during a partially applied frame.");
        }

        if (!this.game.hasInitializedWorldState() || this.game.getSelection() == null ||
            this.game.getExecutionScope() == null || this.game.getPlayerTable().getProductionStatistics() == null ||
            this.game.getPlayerTable().getProductionStatistics().getSampleCount() == 0 ||
            (this.foliageEnabled && this.game.getFoliage() == null)) {
            throw Exceptions.newUnsupportedOperationException("Native replay execution requires established world, selection and accounting state.");
        }

        this.game.getInterfaceLink().getMessageLines().prepareTickClock();
    }

    /**
     * Prepares the frame of the current tick at its command point, after the commands: the frame runs its steps in order, the engine tick
     * paused while the trigger phase gate is set, with this runner's controls. The engine clock takes the tick rate of
     * the live game loop ({@link #updateTickRate}), the same in a live game and its replay. A failed partial frame fails the engine tick runner
     * and cannot be retried as though it had completed: no frame runs until a restore of a snapshot at or before the failed tick
     * ({@link Simulation#restore}) ends the failure. The restore brings back the partial frame's game state that the snapshot holds (the frame
     * phases, the execution scope, the random generator); the frame state of this runner is set again at the next tick's command point.
     *
     * @param elapsedHostTicks the measured host tick difference, a DWORD, passed to the unit phase
     * @throws IllegalStateException         if an earlier frame stopped part way and no restore ended the engine tick runner's failure since
     * @throws UnsupportedOperationException if the production statistics, the foliage or the execution scope is not initialized
     */
    public void prepareFrame(int elapsedHostTicks) {
        this.prepareCommands();

        this.frameRuns         = true;
        this.phaseGate         = this.triggerContext.getPhaseGate() | this.triggerPhaseGate;
        this.enabledWhileGated = this.triggerContext.getTriggersEnabledWhileGated() | this.triggersEnabledWhileGated;

        this.game.getEngineGame().getClock().setPaused(this.triggerContext.getPhaseGate() != 0);
        this.updateTickRate();

        this.frame.prepare(elapsedHostTicks, this.viewport, this.instructionLimit);
    }

    /**
     * Sets the tick rate of the live game loop on the engine clock when it changed ({@link #getLiveTickRate()}).
     */
    private void updateTickRate() {
        GameClock clock = this.game.getEngineGame().getClock();
        TickRate tickRate = this.getLiveTickRate();

        if (!clock.getTickRate().equals(tickRate)) {
            clock.setTickRate(tickRate);
        }
    }

    /**
     * Makes the current tick run no frame, at its command point: a game loop that ended the game or that the paused replay viewer runs. The
     * engine tick is paused and the steps that run while paused (the trigger and display clock steps) do nothing.
     */
    public void skipFrame() {
        this.frameRuns = false;

        this.game.getEngineGame().getClock().setPaused(true);
    }

    /**
     * Runs the frame start step: advances the frame counter ({@link Game#advanceFrame()}).
     */
    public void startFrame() {
        this.game.advanceFrame();
    }

    /**
     * Runs the production statistics step: advances the production statistics by the recorded frame duration.
     */
    public void advanceProductionStatistics() {
        this.game.getPlayerTable().requireProductionStatistics().advanceReplayFrame(this.recordedFrameDuration);
    }

    /**
     * Runs the foliage step: updates the inactive foliage animations when foliage is shown.
     */
    public void updateFoliage() {
        if (this.foliageEnabled) {
            this.game.requireFoliage().updateInactiveAnimations();
        }
    }

    /**
     * Runs the trigger step, also while paused, for the game's trigger system ({@link ScrTriggerSystem#run}): the trigger evaluation with the
     * phase gate of this frame in the frame phase of the execution scope, with the random generator enabled, which it leaves disabled. The
     * simulation plugins start the frame first, in the same scope ({@link ScrSimulationPlugins#startFrame()}). The engine clock then takes the
     * tick rate of the live game loop ({@link #updateTickRate}) for the next tick, with the durations the trigger step wrote. A tick without a
     * frame ({@link #skipFrame}) runs no trigger step.
     */
    public void updateTriggers() {
        if (!this.frameRuns) {
            return;
        }

        this.game.getRandom().setEnabled(1);

        GameExecutionScope scope = this.game.requireExecutionScope();

        scope.beginFramePhase(this.frame.getPhaseIndex());

        try {
            ScrSimulationPlugins simulation = this.game.getSimulationPlugins();

            if (simulation != null) {
                simulation.startFrame();
            }

            int requestedSpeed = this.replayFlag ? this.gameSpeedOption : this.game.getRequestedGameSpeed();
            int triggerDuration = requestedSpeed >= 0 ? this.timing.getDuration(requestedSpeed) : this.timing.getFrameDuration();

            ScrTriggerSystem.update(this.triggerContext,
                                    triggerDuration,
                                    this.replayFlag ? 1 : 0,
                                    this.phaseGate, this.enabledWhileGated,
                                    this.game,
                                    this.instructionLimit);
        } finally {
            scope.endFramePhase();
        }

        this.game.getRandom().setEnabled(0);

        this.updateTickRate();
    }

    /**
     * Runs the display clock step, also while paused: refreshes the local interface's display state when the second of the display clock changes
     * ({@link InterfaceLink#requestDisplayRefresh}), then expires the message lines on the host clock of the tick when the frame completed
     * ({@link #isFrameCompleted()}, {@link MessageLines#expireByHostClock}). A tick without a frame ({@link #skipFrame}) runs no display clock
     * step.
     *
     * @throws UnsupportedOperationException if the local interface refuses the display refresh
     */
    public void updateDisplayClock() {
        if (!this.frameRuns) {
            return;
        }

        int seconds = Integer.divideUnsigned(this.game.getCurrentFrame() * this.recordedFrameDuration, MILLISECONDS_PER_SECOND);

        if (seconds != this.displaySeconds) {
            this.displaySeconds = seconds;
            this.game.getInterfaceLink().requestDisplayRefresh();
        }

        if (this.isFrameCompleted()) {
            this.game.getInterfaceLink().getMessageLines().expireByHostClock();
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the game's speed configuration ({@link GameSpeed#writeSnapshot}), whether the replay rules apply and the game speed option that
     * replay trigger timers count with.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.timing.writeSnapshot(writer);

        writer.writeBoolean(this.replayFlag);
        writer.writeInt(this.gameSpeedOption);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.timing.readSnapshot(reader);

        boolean writtenReplayFlag = reader.readBoolean();
        int writtenSpeedOption = reader.readInt();

        if (writtenSpeedOption < -1 || writtenSpeedOption > GameSpeed.FASTEST) {
            throw Exceptions.newIOException("Invalid game speed option {0} in the state snapshot.", writtenSpeedOption);
        }

        this.replayFlag      = writtenReplayFlag;
        this.gameSpeedOption = writtenSpeedOption;
    }
}
