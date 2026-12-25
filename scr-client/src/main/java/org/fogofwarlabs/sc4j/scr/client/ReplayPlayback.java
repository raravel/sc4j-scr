package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.OwedTimePolicy;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.LivePacing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.LongToIntFunction;

/**
 * Paces the frames of a game against the client's scene time through the pacer of the game's replay player ({@link #setPacer}), and tracks
 * seek requests.
 * <p>
 * Replay playback speed only changes how many deterministic game frames run per client second: the game's frame duration paces the frames, a
 * speed below normal lengthens the pacer's tick duration, a speed above normal is the pacer's speed multiplier, and the unlimited speed runs as
 * many frames as the per-render budget allows. A seek runs the frames from the current state or, back, from the nearest snapshot of the replay
 * player's timeline, or from the replay's start for a game that cannot snapshot; the replay player's seek runs them
 * ({@link ClientSession#requestSeek}).
 * <p>
 * A live game keeps the native frame schedule ({@link #runLiveFrames}): owed time is carried across passes up to the lag limit, a pass runs at
 * most {@value GameSpeed#MAXIMUM_LIVE_FRAMES_PER_PASS} frames, and a frame that waits for a missing turn keeps its time. A session game runs the
 * same schedule through its network game's pacer ({@link ClientSession#runSessionFrames}).
 * <p>
 * Every pass needs the pacer; a pass without one fails.
 */
public final class ReplayPlayback {
    /**
     * The tick duration factor of each speed, which lengthens the frame duration below normal speed.
     */
    private static final int @NotNull [] SLOWDOWNS = {4, 2, 1, 1, 1, 1, 1, 1};
    /**
     * The speed multiplier of each speed above normal; the unlimited speed runs frames without host-clock pacing.
     */
    private static final int @NotNull [] SPEEDS = {1, 1, 1, 2, 4, 8, 16, 0};
    private static final int UNLIMITED_SPEED = 0;
    private static final @NotNull String @NotNull [] LABELS = {"x1/4", "x1/2", "x1", "x2", "x4", "x8", "x16", "MAX"};
    private static final int NORMAL_SPEED_INDEX = 2;

    /**
     * The prefix of a speed label, optional in a parsed value.
     */
    private static final @NotNull String SPEED_PREFIX = "x";

    /**
     * A seek must move more than this many whole seconds at the recorded speed.
     */
    private static final long MINIMUM_SEEK_SECONDS = 1;
    private static final long MILLISECONDS_PER_SECOND = 1000;

    private static final long NO_PENDING_SEEK_TARGET = -1;

    /**
     * The game loops of a paused replay one pass runs at the unlimited speed.
     */
    private static final int UNLIMITED_PAUSED_LOOPS_PER_PASS = 1;

    /**
     * @return the normal speed index, one game frame per recorded frame duration
     */
    public static int getNormalSpeedIndex() {
        return NORMAL_SPEED_INDEX;
    }

    /**
     * @return the label of the normal speed ({@link #getNormalSpeedIndex()}), which {@link #parseSpeed(String)} reads
     */
    public static @NotNull String getNormalSpeedLabel() {
        return LABELS[NORMAL_SPEED_INDEX];
    }

    /**
     * Parses a speed label such as {@code x2}, {@code 2}, {@code 1/2} or {@code max}.
     *
     * @param value the command-line value
     * @return the speed index
     * @throws IllegalArgumentException if the value names no supported speed
     */
    public static int parseSpeed(@NotNull String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);

        if (normalized.startsWith(SPEED_PREFIX)) {
            normalized = normalized.substring(SPEED_PREFIX.length());
        }

        for (int index = 0; index < LABELS.length; index++) {
            String label = LABELS[index].toLowerCase(Locale.ROOT);

            if (label.equals(normalized) || (label.startsWith(SPEED_PREFIX) && label.substring(SPEED_PREFIX.length()).equals(normalized))) {
                return index;
            }
        }

        throw Exceptions.newIllegalArgumentException("Unsupported playback speed: {0} (use x1/4, x1/2, x1, x2, x4, x8, x16 or max).", value);
    }

    private int speedIndex;

    /**
     * The pacer of the game's replay player.
     */
    private @Nullable SimulationPacer pacer;

    private long seekTarget;
    private boolean seekStartPending;

    /**
     * Creates a {@link ReplayPlayback} instance without a pacer and without a pending seek.
     *
     * @param speedIndex the initial speed index from {@link #parseSpeed(String)}
     */
    ReplayPlayback(int speedIndex) {
        this.speedIndex = Math.clamp(speedIndex, 0, SPEEDS.length - 1);

        this.pacer = null;

        this.seekTarget       = NO_PENDING_SEEK_TARGET;
        this.seekStartPending = false;
    }

    /**
     * @return the display label of the current speed
     */
    @NotNull String getSpeedLabel() {
        return LABELS[this.speedIndex];
    }

    /**
     * @return {@code true} if frames run without host-clock pacing, {@code false} otherwise
     */
    boolean isUnlimited() {
        return SPEEDS[this.speedIndex] == UNLIMITED_SPEED;
    }

    /**
     * @return the pending seek target frame, or {@code -1} if no seek is pending
     */
    long getSeekTarget() {
        return this.seekTarget;
    }

    /**
     * @return {@code true} if the running game's replay player has a pacer ({@link #setPacer}), {@code false} otherwise
     */
    boolean hasPacer() {
        return this.pacer != null;
    }

    /**
     * Sets the pacer of the running game's replay player ({@link ClientSession#getPacer()}), which paces its frames from the next pass on.
     *
     * @param pacer the pacer, or {@code null} while no game with a replay player started successfully
     */
    void setPacer(@Nullable SimulationPacer pacer) {
        this.pacer = pacer;
    }


    /**
     * Selects the next faster speed, keeping the fastest speed at the end of the range.
     */
    void increaseSpeed() {
        this.speedIndex = Math.min(this.speedIndex + 1, SPEEDS.length - 1);
        this.resetClock();
    }

    /**
     * Selects the next slower speed, keeping the slowest speed at the start of the range.
     */
    void decreaseSpeed() {
        this.speedIndex = Math.max(this.speedIndex - 1, 0);
        this.resetClock();
    }

    /**
     * Runs the game frames of replay playback due at the current speed after some client time through the pacer: its tick duration is the
     * game's frame duration times the speed's slowdown, its speed multiplier the speed's. The frame stops the pass when it cannot run (the budget
     * is spent, the game stopped), and the pacer drops the time a pass could not use down to one frame. The unlimited speed is not paced
     * ({@link #runUnpacedFrames}).
     *
     * @param elapsedMilliseconds       the client time since the previous call
     * @param frameDurationMilliseconds the game's frame duration
     * @param frame                     runs one frame: {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     * @throws IllegalStateException if the speed is unlimited or there is no pacer
     */
    int runDueFrames(long elapsedMilliseconds, int frameDurationMilliseconds, @NotNull BooleanSupplier frame) {
        if (this.isUnlimited()) {
            throw Exceptions.newIllegalStateException("The unlimited speed runs its frames without pacing.");
        }

        SimulationPacer current = this.requirePacer();

        this.configureSpeed(current, frameDurationMilliseconds);

        return current.update(elapsedMilliseconds, frame);
    }

    /**
     * Runs the game loops of a paused replay through the update of its replay player, which paces them by the pacer: at the playback speed as
     * frames run ({@link #runDueFrames}), at the unlimited speed {@value #UNLIMITED_PAUSED_LOOPS_PER_PASS} per pass. The update gets the client
     * time, none at the unlimited speed.
     *
     * @param elapsedMilliseconds       the client time since the previous call
     * @param frameDurationMilliseconds the game's frame duration
     * @param update                    updates the paused replay player ({@link ClientSession#updatePausedReplay}) with client time in milliseconds and returns the loops that ran
     * @return the loops that ran
     * @throws IllegalStateException if there is no pacer
     */
    int runPausedLoops(long elapsedMilliseconds, int frameDurationMilliseconds, @NotNull LongToIntFunction update) {
        SimulationPacer current = this.requirePacer();

        if (this.isUnlimited()) {
            this.configure(current, current.getOwedTimePolicy(), UNLIMITED_PAUSED_LOOPS_PER_PASS, true);
            current.setSpeed(SimulationPacer.NORMAL_SPEED);

            return update.applyAsInt(0);
        }

        this.configureSpeed(current, frameDurationMilliseconds);

        return update.applyAsInt(elapsedMilliseconds);
    }

    /**
     * Runs the frames of a live game due by its native frame schedule through the pacer, which takes the game's live frame schedule
     * ({@link LivePacing#configure}): the owed time is carried across passes until the lag exceeds the lag limit of the live speed, then the
     * schedule restarts with one frame due. A pass runs at most {@value GameSpeed#MAXIMUM_LIVE_FRAMES_PER_PASS} frames, and the time of further
     * owed frames stays for the next passes. A frame that does not run, for example for a missing turn, keeps its time. A frame without duration
     * is due {@value GameSpeed#UNTIMED_LIVE_FRAMES_PER_PASS} per pass.
     *
     * @param elapsedMilliseconds the client time since the previous pass
     * @param pacing              the live frame schedule of the game
     * @param frame               runs one frame: {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran, {@code 0} through {@value GameSpeed#MAXIMUM_LIVE_FRAMES_PER_PASS}
     * @throws IllegalStateException if there is no pacer
     */
    int runLiveFrames(long elapsedMilliseconds, @NotNull LivePacing pacing, @NotNull BooleanSupplier frame) {
        SimulationPacer current = this.requirePacer();

        pacing.configure(current);

        return current.update(elapsedMilliseconds, frame);
    }

    /**
     * Runs frames without host-clock pacing through the pacer (the unlimited playback speed), until a frame cannot run.
     *
     * @param frame runs one frame: {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     * @throws IllegalStateException if there is no pacer
     */
    int runUnpacedFrames(@NotNull BooleanSupplier frame) {
        SimulationPacer current = this.requirePacer();

        this.configure(current, current.getOwedTimePolicy(), Integer.MAX_VALUE, true);
        current.setSpeed(SimulationPacer.NORMAL_SPEED);

        return current.update(0, frame);
    }

    /**
     * Discards the partially elapsed frame time: the pacer goes on without owed time.
     */
    void resetClock() {
        if (this.pacer != null) {
            this.pacer.reset();
        }
    }

    /**
     * @return the pacer of the running game's replay player
     * @throws IllegalStateException if there is no pacer
     */
    private @NotNull SimulationPacer requirePacer() {
        SimulationPacer current = this.pacer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game has no replay player whose pacer paces its frames.");
        }

        return current;
    }

    /**
     * Sets the pacing of a pass on the pacer, changing only what differs: every frame takes the time of the tick rate, and a change between
     * paced and unpaced runs discards the owed time.
     *
     * @param current               the pacer
     * @param policy                the owed time policy
     * @param maximumTicksPerUpdate the most frames of a pass at normal speed
     * @param unpaced               whether the frames run without host-clock pacing
     */
    private void configure(@NotNull SimulationPacer current, @NotNull OwedTimePolicy policy, int maximumTicksPerUpdate, boolean unpaced) {
        if (current.getOwedTimePolicy() != policy) {
            current.setOwedTimePolicy(policy);
        }

        if (current.getMaximumTicksPerUpdate() != maximumTicksPerUpdate) {
            current.setMaximumTicksPerUpdate(maximumTicksPerUpdate);
        }

        if (current.getUntimedTicks() != null) {
            current.setUntimedTicks(null);
        }

        if (current.isUnpaced() != unpaced) {
            current.setUnpaced(unpaced);
        }
    }

    /**
     * Sets the paced playback at the current speed on the pacer: one frame due at a time, its tick duration the game's frame duration times the
     * speed's slowdown, its speed multiplier the speed's.
     *
     * @param current                   the pacer
     * @param frameDurationMilliseconds the game's frame duration
     */
    private void configureSpeed(@NotNull SimulationPacer current, int frameDurationMilliseconds) {
        this.configure(current, OwedTimePolicy.ONE_TICK, SimulationPacer.DEFAULT_MAXIMUM_TICKS_PER_UPDATE, false);
        this.setTickDuration(current, frameDurationMilliseconds, SLOWDOWNS[this.speedIndex]);
        current.setSpeed(SPEEDS[this.speedIndex]);
    }

    /**
     * Sets the game's frame duration times a speed's slowdown as the pacer's tick duration when it changed.
     *
     * @param current                   the pacer
     * @param frameDurationMilliseconds the game's frame duration
     * @param slowdown                  the tick duration factor of the speed
     */
    private void setTickDuration(@NotNull SimulationPacer current, int frameDurationMilliseconds, int slowdown) {
        int tickMilliseconds = Math.clamp((long) Math.max(frameDurationMilliseconds, GameSpeed.MINIMUM_TICK_DURATION) * slowdown,
                                          GameSpeed.MINIMUM_TICK_DURATION, GameSpeed.MAXIMUM_TICK_DURATION);

        if (current.getTickRate().getMilliseconds() != tickMilliseconds) {
            current.setTickRate(TickRate.ofMilliseconds(tickMilliseconds));
        }
    }

    /**
     * Requests playback to reach a completed frame. The request replaces a pending seek and starts anew on the replay player
     * ({@link #takeSeekStart()}), whose seek restores the nearest snapshot first for a frame before the completed frame it starts at
     * ({@link ClientSession#requestSeek}).
     *
     * @param targetFrame the completed frame to reach, clamped at {@code 0}
     */
    void requestSeek(long targetFrame) {
        this.seekTarget       = Math.max(0, targetFrame);
        this.seekStartPending = true;
    }

    /**
     * Tests whether the seek bar sends its Replay Seek command: no seek is pending and the clamped replay target is at least two whole seconds
     * away at the recorded speed. The command's run requests the seek ({@link #requestSeek}).
     *
     * @param targetFrame    the requested frame
     * @param completedFrame the currently completed frame
     * @param totalFrames    the replay frame count
     * @param recordedSpeed  the recorded game speed
     * @return {@code true} if the seek bar sends the command, {@code false} otherwise
     */
    boolean canSendReplaySeek(long targetFrame, long completedFrame, long totalFrames, int recordedSpeed) {
        if (this.seekTarget >= 0) {
            return false;
        }

        long target = Math.clamp(targetFrame, 0, totalFrames);
        long milliseconds = Math.abs(target - completedFrame) * GameSpeed.getBaseDuration(recordedSpeed);

        return milliseconds / MILLISECONDS_PER_SECOND > MINIMUM_SEEK_SECONDS;
    }

    /**
     * Consumes the pending start of a requested seek, which the replay player then runs ({@link ClientSession#requestSeek}).
     *
     * @return {@code true} if a requested seek has not yet been started on the replay player, {@code false} otherwise
     */
    boolean takeSeekStart() {
        boolean start = this.seekStartPending;

        this.seekStartPending = false;

        return start;
    }

    /**
     * Ends the pending seek.
     */
    void finishSeek() {
        this.seekTarget       = NO_PENDING_SEEK_TARGET;
        this.seekStartPending = false;
        this.resetClock();
    }
}
