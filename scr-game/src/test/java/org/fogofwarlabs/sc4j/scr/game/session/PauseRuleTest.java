package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RecordingSimulationPluginSource;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a live game takes the pause rule of its simulation plugins or extensions, which decides the Pause and Resume commands and resumes
 * the game by itself at the same turn step in two games, and asks it about a Pause command with the current frame.
 */
@RequiresInstallation
final class PauseRuleTest {
    private static final int MATCHED_PROFILE_SPEED = 4;
    private static final int TURNS_IN_TRANSIT = 2;
    private static final int MAXIMUM_WAIT_ITERATIONS = 20;
    private static final int GAME_COUNT = 2;

    /**
     * The iterations before the pause, while paused before the refused Resume command, and after the resume.
     */
    private static final int RUNNING_ITERATIONS = 10;
    private static final int REFUSED_RESUME_ITERATIONS = 5;
    private static final int RESUMED_ITERATIONS = 3;

    /**
     * The turn steps after which the test rule resumes the game by itself.
     */
    private static final int RESUME_TURN_STEPS = 30;

    private static final @NotNull String PLAYER_NAME = "tester";
    private static final int GAME_SEED = 12345;

    /**
     * A rule without a count under which every player pauses, no player resumes, and the game resumes by itself {@link #RESUME_TURN_STEPS}
     * turn steps after the pause.
     */
    private static final class TimedPauseRule implements PauseRule {
        private long pausedStep;

        private TimedPauseRule() {
            this.pausedStep = 0L;
        }

        @Override
        public boolean mayPause(@NotNull PauseState state, int slot) {
            return true;
        }

        @Override
        public boolean mayResume(@NotNull PauseState state, int slot) {
            return false;
        }

        @Override
        public void onPaused(@NotNull PauseState state, int slot) {
            this.pausedStep = state.getTurnSteps();
        }

        @Override
        public void onResumed(@NotNull PauseState state, int slot) {
        }

        @Override
        public boolean shouldResume(@NotNull PauseState state) {
            return state.getTurnSteps() - this.pausedStep >= RESUME_TURN_STEPS;
        }

        @Override
        public int getPausesLeft(int slot) {
            return PauseNotice.UNCOUNTED;
        }
    }

    /**
     * A rule without a count under which every player pauses and resumes, which keeps the frame of its last Pause query.
     */
    private static final class FrameReadingPauseRule implements PauseRule {
        private int queriedFrame;

        private FrameReadingPauseRule() {
            this.queriedFrame = -1;
        }

        @Override
        public boolean mayPause(@NotNull PauseState state, int slot) {
            this.queriedFrame = state.getFrame();

            return true;
        }

        @Override
        public boolean mayResume(@NotNull PauseState state, int slot) {
            return true;
        }

        @Override
        public void onPaused(@NotNull PauseState state, int slot) {
        }

        @Override
        public void onResumed(@NotNull PauseState state, int slot) {
        }

        @Override
        public boolean shouldResume(@NotNull PauseState state) {
            return false;
        }

        @Override
        public int getPausesLeft(int slot) {
            return PauseNotice.UNCOUNTED;
        }
    }


    @Test
    void pause_rule_of_the_plugins_resumes_by_itself_at_the_same_turn_step_in_two_games() throws Throwable {
        byte[] mapData = LiveSessionScenario.readBottleneckScenario();
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        List<String> outcomes = new ArrayList<>();

        recording.setPauseRules(TimedPauseRule::new);

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            RecordingSimulationPluginSource.record(recording, () -> {
                for (int index = 0; index < GAME_COUNT; index++) {
                    outcomes.add(this.playTimedPause(mapData, gameData));
                }
            });
        }

        Assertions.assertEquals(outcomes.getFirst(), outcomes.getLast());
    }

    @Test
    void pause_rule_the_extension_creates_decides_without_a_simulation_plugin() throws Throwable {
        byte[] mapData = LiveSessionScenario.readBottleneckScenario();
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        List<String> outcomes = new ArrayList<>();

        recording.setPluginCreated(false);
        recording.setCreatedPauseRules(TimedPauseRule::new);

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            RecordingSimulationPluginSource.record(recording, () -> outcomes.add(this.playTimedPause(mapData, gameData)));
        }

        Assertions.assertEquals(1, outcomes.size());
        Assertions.assertTrue(recording.getScenarios().isEmpty(), "no simulation plugin was created");
    }

    @Test
    void can_pause_asks_the_rule_with_the_current_frame() throws Throwable {
        byte[] mapData = LiveSessionScenario.readBottleneckScenario();
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();
        FrameReadingPauseRule rule = new FrameReadingPauseRule();

        recording.setPauseRules(() -> rule);

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            RecordingSimulationPluginSource.record(recording, () -> {
                LiveGame game = new LiveGame(MeleeGameSetup.createUseMapSettings(mapData, PLAYER_NAME, ScrRaceIds.TERRAN, 0, MATCHED_PROFILE_SPEED),
                                             GAME_SEED);

                game.attachNetwork(new LiveSessionScenario.Loopback(), TURNS_IN_TRANSIT);

                ReplayRuntime live = ReplayRuntime.createLiveGame(game.getReplay(), ChkFile.parseTolerant(mapData), gameData,
                                                                  game.getLocalPlayer(),
                                                                  RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                                  RunningGameScenario.INSTRUCTION_LIMIT);

                live.start(0);
                game.startSession(live.getGame(), live.getFrameTiming());

                LiveSessionScenario.runIterations(game, live, 0, RUNNING_ITERATIONS);

                int frame = live.getGame().getCurrentFrame();

                Assertions.assertTrue(frame > 0, "frames ran");
                Assertions.assertTrue(game.canPause(game.getLocalPlayer()));
                Assertions.assertEquals(frame, rule.queriedFrame);
            });
        }
    }


    /**
     * Plays a network game of one player: a Pause command, a refused Resume command and the rule's resume by itself.
     *
     * @param mapData  the scenario
     * @param gameData the game data
     * @return the turn step and frame of the pause and of the resume
     * @throws IOException if the scenario cannot be read
     */
    private @NotNull String playTimedPause(byte @NotNull [] mapData, @NotNull GameData gameData) throws IOException {
        LiveGame game = new LiveGame(MeleeGameSetup.createUseMapSettings(mapData, PLAYER_NAME, ScrRaceIds.TERRAN, 0, MATCHED_PROFILE_SPEED),
                                     GAME_SEED);

        game.attachNetwork(new LiveSessionScenario.Loopback(), TURNS_IN_TRANSIT);

        ReplayRuntime live = ReplayRuntime.createLiveGame(game.getReplay(), ChkFile.parseTolerant(mapData), gameData,
                                                          game.getLocalPlayer(),
                                                          RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                          RunningGameScenario.INSTRUCTION_LIMIT);

        live.start(0);
        game.startSession(live.getGame(), live.getFrameTiming());

        Assertions.assertInstanceOf(TimedPauseRule.class, game.getPauseRule());
        Assertions.assertEquals(PauseNotice.UNCOUNTED, game.getPausesLeft(game.getLocalPlayer()));

        int iteration = LiveSessionScenario.runIterations(game, live, 0, RUNNING_ITERATIONS);

        game.requestPause();
        iteration = this.runUntilPaused(game, live, iteration, true);

        List<PauseNotice> paused = live.takePauseNotices();

        Assertions.assertEquals(1, paused.size());
        Assertions.assertTrue(paused.getFirst().isPaused());
        Assertions.assertFalse(paused.getFirst().isAutomatic());
        Assertions.assertEquals(PauseNotice.UNCOUNTED, paused.getFirst().getPausesLeft());

        long pausedFrame = live.getGame().getCurrentFrame();

        game.requestResume();
        iteration = LiveSessionScenario.runIterations(game, live, iteration, REFUSED_RESUME_ITERATIONS);

        Assertions.assertTrue(game.isPaused(), "the rule lets no player resume");
        Assertions.assertTrue(live.takePauseNotices().isEmpty());

        int pausedIterations = REFUSED_RESUME_ITERATIONS;

        while (game.isPaused()) {
            Assertions.assertTrue(pausedIterations < RESUME_TURN_STEPS + MAXIMUM_WAIT_ITERATIONS, "the rule resumes the game by itself");

            LiveSessionScenario.exchangeTurnAndStep(game, live);
            iteration++;
            pausedIterations++;
        }

        List<PauseNotice> resumed = live.takePauseNotices();

        Assertions.assertEquals(1, resumed.size());
        Assertions.assertFalse(resumed.getFirst().isPaused());
        Assertions.assertTrue(resumed.getFirst().isAutomatic());
        Assertions.assertEquals(-1, resumed.getFirst().getSlot());
        // The resume runs in the turn step of the iteration's exchange, whose step then runs the first frame again.
        Assertions.assertEquals(pausedFrame + 1, live.getGame().getCurrentFrame(), "no frame ran while paused");

        LiveSessionScenario.runIterations(game, live, iteration, RESUMED_ITERATIONS);

        Assertions.assertTrue(live.getGame().getCurrentFrame() > pausedFrame, "frames run again after the resume");

        return "paused at frame " + pausedFrame + ", resumed after " + pausedIterations + " iterations at iteration " + iteration;
    }

    /**
     * Runs until the session reaches the requested pause state.
     *
     * @param game   the live command-stream session
     * @param live   the shared game runtime
     * @param first  the first host iteration
     * @param paused the awaited pause state
     * @return the next host iteration
     */
    private int runUntilPaused(@NotNull LiveGame game, @NotNull ReplayRuntime live, int first, boolean paused) {
        int iteration = first;

        while (game.isPaused() != paused) {
            Assertions.assertTrue(iteration < first + MAXIMUM_WAIT_ITERATIONS, "the command arrives with its turn");

            LiveSessionScenario.exchangeTurnAndStep(game, live);
            iteration++;
        }

        return iteration;
    }
}
