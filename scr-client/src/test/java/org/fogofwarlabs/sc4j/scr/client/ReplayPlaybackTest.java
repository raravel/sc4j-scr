package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.LivePacing;
import org.fogofwarlabs.sc4j.scr.game.test.FrameRunnerTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.LongToIntFunction;

/**
 * Verifies the replay viewer's playback speeds, the frames the replay player's pacer runs at a speed or after a live pass, and its seek requests,
 * seek options and Replay Seek command checks.
 */
final class ReplayPlaybackTest {
    /**
     * The Fastest frame duration in milliseconds.
     */
    private static final int FASTEST_FRAME_DURATION = 42;
    /**
     * Client times in milliseconds: one Fastest frame, slightly less than one, and one millisecond.
     */
    private static final long FRAME_MILLISECONDS = 42;
    private static final long SHORT_FRAME_MILLISECONDS = 41;
    private static final long ONE_MILLISECOND = 1;
    /**
     * Client times in milliseconds at a quarter speed: a part of a frame, and the rest that completes it.
     */
    private static final long QUARTER_SPEED_PART_MILLISECONDS = 100;
    private static final long QUARTER_SPEED_REST_MILLISECONDS = 68;
    /**
     * The frames one Fastest frame time holds at double speed and at the largest factor.
     */
    private static final int DOUBLE_SPEED_FRAMES = 2;
    private static final int LARGEST_FACTOR_FRAMES = 16;
    /**
     * The Slow Down presses that reach the slowest playback speed from unlimited playback.
     */
    private static final int SLOW_DOWN_PRESSES = 10;

    /**
     * Seek requests: a forward target and a negative target.
     */
    private static final int FORWARD_SEEK_TARGET = 500;
    private static final int NEGATIVE_SEEK_TARGET = -5;
    /**
     * The seek frame of the command-line options.
     */
    private static final int OPTION_SEEK_FRAME = 1200;

    /**
     * Replay Seek checks from a completed frame of a replay: targets just under and at a whole second ahead at Fastest, an
     * earlier target, a target past the end, and a completed frame near the end.
     */
    private static final int SEEK_COMPLETED_FRAME = 1000;
    private static final int SEEK_TOTAL_FRAMES = 5000;
    private static final int UNDER_SECOND_SEEK_TARGET = 1047;
    private static final int SECOND_SEEK_TARGET = 1048;
    private static final int EARLIER_SEEK_TARGET = 100;
    private static final int PAST_END_SEEK_TARGET = 9000;
    private static final int NEAR_END_COMPLETED_FRAME = 4990;
    /**
     * The recorded game speeds of the Replay Seek checks: Fastest and Slowest.
     */
    private static final int FASTEST_SPEED = 6;
    private static final int SLOWEST_SPEED = 0;

    /**
     * The frames an unpaced run takes before a frame cannot run.
     */
    private static final int UNPACED_FRAMES = 20;

    /**
     * Creates a playback whose frames run on the pacer of a replay player.
     *
     * @param speedIndex the speed index
     * @return the created playback
     */
    private static @NotNull ReplayPlayback createPaced(int speedIndex) {
        ReplayPlayback playback = new ReplayPlayback(speedIndex);

        playback.setPacer(new SimulationPacer(TickRate.DEFAULT));

        return playback;
    }

    /**
     * Creates the live frame schedule of a game at the Fastest speed setting whose frames have no duration.
     *
     * @return the created schedule
     * @throws IOException if the terrain fixture cannot be parsed
     */
    private static @NotNull LivePacing createUntimedPacing() throws IOException {
        GameSpeed timing = GameSpeed.createPristineReplay();

        timing.setTableDuration(GameSpeed.FASTEST, 0);

        return FrameRunnerTestUtils.createFastestFrameRunner(timing).getLivePacing();
    }

    @Test
    void parse_speed_should_accept_speeds_beyond_fastest_and_reject_unknown_values() {
        Assertions.assertEquals("x1/4", new ReplayPlayback(ReplayPlayback.parseSpeed("x1/4")).getSpeedLabel());
        Assertions.assertEquals("x2", new ReplayPlayback(ReplayPlayback.parseSpeed("2")).getSpeedLabel());
        Assertions.assertEquals("x16", new ReplayPlayback(ReplayPlayback.parseSpeed("X16")).getSpeedLabel());
        Assertions.assertTrue(new ReplayPlayback(ReplayPlayback.parseSpeed("max")).isUnlimited());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReplayPlayback.parseSpeed("x3"));
    }

    @Test
    void parse_speed_should_reject_unlimited_label_without_its_first_letter() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReplayPlayback.parseSpeed("ax"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReplayPlayback.parseSpeed("xax"));
        Assertions.assertTrue(new ReplayPlayback(ReplayPlayback.parseSpeed("MAX")).isUnlimited());
    }

    @Test
    void run_due_frames_should_pace_client_time_at_selected_speed_through_the_player_pacer() {
        ReplayPlayback playback = createPaced(ReplayPlayback.getNormalSpeedIndex());

        Assertions.assertEquals(1, playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));
        Assertions.assertEquals(0, playback.runDueFrames(SHORT_FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));
        Assertions.assertEquals(1, playback.runDueFrames(ONE_MILLISECOND, FASTEST_FRAME_DURATION, () -> true));

        playback.increaseSpeed();

        Assertions.assertEquals("x2", playback.getSpeedLabel());
        Assertions.assertEquals(DOUBLE_SPEED_FRAMES, playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));

        playback.increaseSpeed();
        playback.increaseSpeed();
        playback.increaseSpeed();

        Assertions.assertEquals(LARGEST_FACTOR_FRAMES, playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));

        playback.increaseSpeed();
        playback.increaseSpeed();

        Assertions.assertTrue(playback.isUnlimited());
        Assertions.assertThrows(IllegalStateException.class, () -> playback.runDueFrames(ONE_MILLISECOND, FASTEST_FRAME_DURATION, () -> true));

        for (int step = 0; step < SLOW_DOWN_PRESSES; step++) {
            playback.decreaseSpeed();
        }

        Assertions.assertEquals("x1/4", playback.getSpeedLabel());
        Assertions.assertEquals(0, playback.runDueFrames(QUARTER_SPEED_PART_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));
        Assertions.assertEquals(1, playback.runDueFrames(QUARTER_SPEED_REST_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));
    }

    @Test
    void run_due_frames_should_stop_at_a_frame_that_cannot_run() {
        ReplayPlayback playback = createPaced(ReplayPlayback.getNormalSpeedIndex());

        playback.increaseSpeed();

        Assertions.assertEquals(0, playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> false));
    }

    @Test
    void run_due_frames_and_paused_loops_should_pace_the_time_after_a_live_pass_without_frame_duration() throws IOException {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);
        LivePacing pacing = createUntimedPacing();

        playback.setPacer(pacer);

        LongToIntFunction update = elapsed -> pacer.update(elapsed, () -> true);

        // A live pass leaves its untimed frames on the pacer; a paced pass after it runs only the frames its time owes.
        Assertions.assertEquals(1, playback.runLiveFrames(0, pacing, () -> true));
        Assertions.assertEquals(0, playback.runDueFrames(0, FASTEST_FRAME_DURATION, () -> true));
        Assertions.assertEquals(1, playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, () -> true));
        Assertions.assertEquals(1, playback.runLiveFrames(0, pacing, () -> true));
        Assertions.assertEquals(0, playback.runPausedLoops(0, FASTEST_FRAME_DURATION, update));
    }

    @Test
    void a_pass_without_a_pacer_fails_instead_of_running_frames() throws IOException {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());
        LivePacing pacing = createUntimedPacing();
        int[] frames = {0};
        BooleanSupplier frame = () -> ++frames[0] > 0;

        Assertions.assertFalse(playback.hasPacer());
        Assertions.assertThrows(IllegalStateException.class, () -> playback.runDueFrames(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, frame));
        Assertions.assertThrows(IllegalStateException.class, () -> playback.runLiveFrames(FRAME_MILLISECONDS, pacing, frame));
        Assertions.assertThrows(IllegalStateException.class, () -> playback.runUnpacedFrames(frame));
        Assertions.assertThrows(IllegalStateException.class,
                                () -> playback.runPausedLoops(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, elapsed -> frames[0]++));
        Assertions.assertEquals(0, frames[0], "no frame runs without a pacer");
    }

    @Test
    void run_unpaced_frames_should_run_until_a_frame_cannot_run() {
        ReplayPlayback playback = createPaced(ReplayPlayback.parseSpeed("max"));
        int[] frames = {0};

        Assertions.assertEquals(UNPACED_FRAMES, playback.runUnpacedFrames(() -> ++frames[0] <= UNPACED_FRAMES));
    }

    @Test
    void run_paused_loops_should_run_one_loop_per_pass_at_unlimited_speed() {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.parseSpeed("max"));
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);

        playback.setPacer(pacer);

        LongToIntFunction update = elapsed -> pacer.update(elapsed, () -> true);

        Assertions.assertEquals(1, playback.runPausedLoops(0, FASTEST_FRAME_DURATION, update));
        Assertions.assertEquals(1, playback.runPausedLoops(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, update));
    }

    @Test
    void run_paused_loops_should_pace_the_update_at_the_playback_speed() {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());
        SimulationPacer pacer = new SimulationPacer(TickRate.DEFAULT);

        playback.setPacer(pacer);

        LongToIntFunction update = elapsed -> pacer.update(elapsed, () -> true);

        Assertions.assertEquals(1, playback.runPausedLoops(FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, update));
        Assertions.assertEquals(0, playback.runPausedLoops(SHORT_FRAME_MILLISECONDS, FASTEST_FRAME_DURATION, update));
        Assertions.assertFalse(pacer.isUnpaced());
    }

    @Test
    void request_seek_should_keep_the_target_clamped_at_zero_until_the_seek_finishes() {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());

        Assertions.assertEquals(-1, playback.getSeekTarget());

        playback.requestSeek(FORWARD_SEEK_TARGET);

        Assertions.assertEquals(FORWARD_SEEK_TARGET, playback.getSeekTarget());

        playback.requestSeek(NEGATIVE_SEEK_TARGET);

        Assertions.assertEquals(0, playback.getSeekTarget());

        playback.finishSeek();

        Assertions.assertEquals(-1, playback.getSeekTarget());
    }

    @Test
    void take_seek_start_should_report_each_requested_seek_once() {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());

        Assertions.assertFalse(playback.takeSeekStart());

        playback.requestSeek(FORWARD_SEEK_TARGET);

        Assertions.assertTrue(playback.takeSeekStart());
        Assertions.assertFalse(playback.takeSeekStart());

        playback.requestSeek(NEGATIVE_SEEK_TARGET);

        Assertions.assertTrue(playback.takeSeekStart());

        playback.requestSeek(FORWARD_SEEK_TARGET);
        playback.finishSeek();

        Assertions.assertFalse(playback.takeSeekStart());
    }

    @Test
    void launch_options_give_the_speed_and_seek_target_and_refuse_an_invalid_seek() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "a.rep", "--speed", "x8", "--seek", "1200");

        Assertions.assertEquals(OPTION_SEEK_FRAME, options.getSeekFrame());
        Assertions.assertEquals("x8", new ReplayPlayback(options.getSpeedIndex()).getSpeedLabel());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--seek", "5"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "-1"));
    }

    @Test
    void can_send_replay_seek_should_accept_only_beyond_one_second_and_after_previous_seek() {
        ReplayPlayback playback = new ReplayPlayback(ReplayPlayback.getNormalSpeedIndex());

        // At Fastest (42 ms): 47 frames are 1974 ms, one whole second; 48 frames are 2016 ms.
        Assertions.assertFalse(playback.canSendReplaySeek(UNDER_SECOND_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED));
        Assertions.assertTrue(playback.canSendReplaySeek(SECOND_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED));
        Assertions.assertEquals(-1, playback.getSeekTarget(), "The command's run requests the seek.");
        Assertions.assertTrue(playback.canSendReplaySeek(EARLIER_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED),
                              "An earlier frame is sent too.");

        // The target is clamped to the frame count: 10 frames at Fastest are less than a second.
        Assertions.assertFalse(playback.canSendReplaySeek(PAST_END_SEEK_TARGET, NEAR_END_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED));
        Assertions.assertTrue(playback.canSendReplaySeek(PAST_END_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, SLOWEST_SPEED));

        playback.requestSeek(SECOND_SEEK_TARGET);

        // The previous target is not reached yet: no second seek.
        Assertions.assertFalse(playback.canSendReplaySeek(EARLIER_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED));

        playback.finishSeek();

        Assertions.assertTrue(playback.canSendReplaySeek(EARLIER_SEEK_TARGET, SEEK_COMPLETED_FRAME, SEEK_TOTAL_FRAMES, FASTEST_SPEED));
    }
}
