package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Presents the native countdown timer of a game's triggers as the engine trigger timers: one timer in game seconds over the countdown of the
 * trigger state ({@link ScrTriggerContext#getCountdownTimer()}), which EUD writes change and the game's state hash and save cover. The native
 * trigger clock counts it down once a game second, so {@link #countDown} changes nothing; the elapsed time is the native elapsed game seconds.
 */
final class ScrTriggerTimers implements TriggerTimers {
    /**
     * The number of timers: the one countdown of the native triggers.
     */
    private static final int TIMER_COUNT = 1;

    private final @NotNull ScrTriggerContext context;

    /**
     * Creates a {@link ScrTriggerTimers} instance.
     *
     * @param context the trigger state that holds the countdown
     */
    ScrTriggerTimers(@NotNull ScrTriggerContext context) {
        this.context = context;
    }

    /**
     * @return {@code 1}
     */
    @Override
    public int getCount() {
        return TIMER_COUNT;
    }

    /**
     * Returns the time a timer still counts down, in the time unit of the timers.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return the remaining time, {@code 0} for a timer that ran out or was never set
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public int get(int timer) {
        Objects.checkIndex(timer, TIMER_COUNT);

        return this.context.getCountdownTimer();
    }

    /**
     * Sets a timer.
     * <p>
     * The countdown takes the value as Set Countdown Timer sets it, clamped to the native countdown range.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @param time  the time the timer counts down from, in the time unit of the timers; a negative value counts as {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public void set(int timer, int time) {
        Objects.checkIndex(timer, TIMER_COUNT);

        this.context.modifyCountdownTimer(TriggerModifiers.SET_TO, time);
    }

    /**
     * Returns the elapsed time of a game in the time unit of the timers
     * ({@link ElapsedTimeCondition}).
     * <p>
     * The default returns the game time in ticks ({@link GameClock#getGameTime()}).
     * <p>
     * Returns the native elapsed game seconds ({@link ScrTriggerContext#getElapsedClockTicks()}).
     *
     * @param game the game whose triggers run
     * @return the elapsed time
     */
    @Override
    public int getElapsedTime(@NotNull Game game) {
        return this.context.getElapsedClockTicks();
    }

    /**
     * Counts every timer down by the time of a number of ticks, to {@code 0} at the least.
     * <p>
     * Does nothing: the native trigger clock counts the countdown down once a game second.
     *
     * @param ticks the ticks that passed
     */
    @Override
    public void countDown(int ticks) {
    }
}
