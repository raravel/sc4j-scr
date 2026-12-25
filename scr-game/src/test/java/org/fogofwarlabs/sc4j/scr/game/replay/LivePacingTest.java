package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.test.FrameRunnerTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * Verifies the live frame schedule a {@link LivePacing} sets on a pacer for a game at the Fastest speed setting: the owed frames of a pass, the
 * lag limit, the most frames of a pass, the frames that did not run, the frames without duration and the catch-up after a turn wait.
 */
final class LivePacingTest {
    /**
     * A game name whose override runs one millisecond frames at the Fastest speed setting, whose lag limit stays 126 ms.
     */
    private static final @NotNull String SHORT_FRAME_GAME_NAME = "Live #x5";

    /**
     * Client times in milliseconds: one Fastest frame, a pass shorter than one, a slow pass that owes twenty short frames, and a pass beyond
     * the lag limit.
     */
    private static final long FRAME_MILLISECONDS = 42;
    private static final long SHORT_PASS_MILLISECONDS = 10;
    private static final long SLOW_PASS_MILLISECONDS = 20;
    private static final int SLOW_PASS_FRAMES = 20;
    private static final long LATE_PASS_MILLISECONDS = 200;
    /**
     * Live passes at Fastest: one that owes two frames, one that owes three within the lag limit, and one beyond it.
     */
    private static final long TWO_FRAME_PASS_MILLISECONDS = 100;
    private static final long THREE_FRAME_PASS_MILLISECONDS = 150;
    private static final long LAGGING_PASS_MILLISECONDS = 170;
    private static final int TWO_FRAMES = 2;
    private static final int THREE_FRAMES = 3;
    /**
     * A live game drawn every 16 ms for a second, whose turns stop after frame 5 from 200 ms to 300 ms, shorter than the lag limit.
     */
    private static final int PASS_MILLISECONDS = 16;
    private static final int RUN_MILLISECONDS = 1000;
    private static final int WAIT_START_MILLISECONDS = 200;
    private static final int WAIT_END_MILLISECONDS = 300;
    private static final int FRAMES_BEFORE_WAIT = 5;

    /**
     * Creates the live frame schedule of a game whose lobby speed is Fastest and that requests no speed.
     *
     * @param timing the game's speed configuration
     * @return the created schedule
     * @throws IOException if the terrain fixture cannot be parsed
     */
    private static @NotNull LivePacing createFastestPacing(@NotNull GameSpeed timing) throws IOException {
        return FrameRunnerTestUtils.createFastestFrameRunner(timing).getLivePacing();
    }

    /**
     * Runs one live pass as the client loop does: the pacer takes the live frame schedule, then runs the due frames.
     *
     * @param pacer   the client's pacer
     * @param pacing  the live frame schedule of the game
     * @param elapsed the client time since the previous pass in milliseconds
     * @param frame   runs one frame: {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     */
    private static int runPass(@NotNull SimulationPacer pacer, @NotNull LivePacing pacing, long elapsed, @NotNull BooleanSupplier frame) {
        pacing.configure(pacer);

        return pacer.update(elapsed, frame);
    }

    @Test
    void live_pacing_runs_owed_frames_and_restarts_the_schedule_only_beyond_the_lag_limit() throws IOException {
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        LivePacing pacing = createFastestPacing(GameSpeed.createPristineReplay());

        Assertions.assertEquals(TWO_FRAMES, runPass(pacer, pacing, TWO_FRAME_PASS_MILLISECONDS, () -> true));
        // 16 ms are left over: 166 ms owe three frames, 124 ms behind, within the lag limit.
        Assertions.assertEquals(THREE_FRAMES, runPass(pacer, pacing, THREE_FRAME_PASS_MILLISECONDS, () -> true));
        // 40 ms are left over: 210 ms are 168 ms behind, beyond the lag limit; the schedule restarts with one frame due.
        Assertions.assertEquals(1, runPass(pacer, pacing, LAGGING_PASS_MILLISECONDS, () -> true));
        Assertions.assertEquals(0, runPass(pacer, pacing, 0, () -> true));
    }

    @Test
    void live_pacing_runs_at_most_the_bound_per_pass_and_keeps_the_rest_owed() throws IOException {
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        LivePacing pacing = createFastestPacing(GameSpeed.createPristineReplay(GameSpeed.parseOverrideIndex(SHORT_FRAME_GAME_NAME)));
        int frames = 0;
        int passes = 0;

        // A slow pass owes twenty short frames, within the lag limit of the speed setting: the passes after it run them four at a time.
        for (long elapsed = SLOW_PASS_MILLISECONDS; ; elapsed = 0) {
            int ran = runPass(pacer, pacing, elapsed, () -> true);

            if (ran == 0) {
                break;
            }

            Assertions.assertTrue(ran <= GameSpeed.MAXIMUM_LIVE_FRAMES_PER_PASS, "frames of one pass: " + ran);

            frames += ran;
            passes++;
        }

        Assertions.assertTrue(frames >= SLOW_PASS_FRAMES - 1 && frames <= SLOW_PASS_FRAMES, "frames run after the slow pass: " + frames);
        Assertions.assertTrue(passes <= SLOW_PASS_FRAMES / GameSpeed.MAXIMUM_LIVE_FRAMES_PER_PASS + 1, "passes: " + passes);

        // A pass beyond the lag limit restarts the schedule with one frame due.
        Assertions.assertEquals(1, runPass(pacer, pacing, LATE_PASS_MILLISECONDS, () -> true));
        Assertions.assertEquals(0, runPass(pacer, pacing, 0, () -> true));
    }

    @Test
    void live_pacing_keeps_the_owed_time_of_frames_that_did_not_run() throws IOException {
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        LivePacing pacing = createFastestPacing(GameSpeed.createPristineReplay());

        // The frame waits for a turn: it is due again in the next pass, however short.
        Assertions.assertEquals(0, runPass(pacer, pacing, FRAME_MILLISECONDS, () -> false));
        Assertions.assertEquals(1, runPass(pacer, pacing, SHORT_PASS_MILLISECONDS, () -> true));
        Assertions.assertEquals(0, runPass(pacer, pacing, SHORT_PASS_MILLISECONDS, () -> true));

        // A wait beyond the lag limit restarts the schedule with one frame due.
        Assertions.assertEquals(0, runPass(pacer, pacing, FRAME_MILLISECONDS, () -> false));
        Assertions.assertEquals(1, runPass(pacer, pacing, LATE_PASS_MILLISECONDS, () -> true));
    }

    @Test
    void live_pacing_runs_one_frame_per_pass_without_a_frame_duration() throws IOException {
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        GameSpeed timing = GameSpeed.createPristineReplay();

        timing.setTableDuration(GameSpeed.FASTEST, 0);

        LivePacing pacing = createFastestPacing(timing);

        Assertions.assertEquals(1, runPass(pacer, pacing, 0, () -> true));
        Assertions.assertEquals(1, runPass(pacer, pacing, LATE_PASS_MILLISECONDS, () -> true));
    }

    @Test
    void live_pacing_catches_up_after_a_short_turn_wait_without_losing_frames() throws IOException {
        int[] waiting = runLivePasses(true);
        int[] steady = runLivePasses(false);

        Assertions.assertEquals(FRAMES_BEFORE_WAIT, waiting[1], "frames when the wait ends");
        Assertions.assertTrue(waiting[2] >= TWO_FRAMES, "frames of the pass after the wait: " + waiting[2]);
        Assertions.assertEquals(steady[0], waiting[0], "a wait shorter than the lag limit loses no frame");
    }

    /**
     * Runs a second of live passes as the client does: each pass runs its due frames until a frame's turn has not arrived, which keeps its time.
     *
     * @param wait whether the turns after frame {@link #FRAMES_BEFORE_WAIT} arrive only at {@link #WAIT_END_MILLISECONDS}
     * @return the frames run in the second, the frames run before the wait ended, and the frames of the first pass after it
     * @throws IOException if the terrain fixture cannot be parsed
     */
    private static int @NotNull [] runLivePasses(boolean wait) throws IOException {
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        LivePacing pacing = createFastestPacing(GameSpeed.createPristineReplay());
        int[] frames = {0};
        int framesBeforeWaitEnd = 0;
        int firstPassAfterWait = 0;

        for (int now = PASS_MILLISECONDS; now <= RUN_MILLISECONDS; now += PASS_MILLISECONDS) {
            boolean turnsHeld = wait && now >= WAIT_START_MILLISECONDS && now < WAIT_END_MILLISECONDS;
            int ran = runPass(pacer, pacing, PASS_MILLISECONDS, () -> {
                if (turnsHeld && frames[0] >= FRAMES_BEFORE_WAIT) {
                    return false;
                }

                frames[0]++;

                return true;
            });

            if (now < WAIT_END_MILLISECONDS) {
                framesBeforeWaitEnd = frames[0];
            } else if (now - PASS_MILLISECONDS < WAIT_END_MILLISECONDS) {
                firstPassAfterWait = ran;
            }
        }

        return new int[]{frames[0], framesBeforeWaitEnd, firstPassAfterWait};
    }
}
