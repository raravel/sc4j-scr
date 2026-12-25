package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Verifies that the {@link ReplayFrameRunner} snapshot restores the frame durations, the frame budget and the replay speed.
 */
@RequiresInstallation
final class ReplayFrameRunnerTest {
    /**
     * The speed whose frame duration the change writes, and the written duration.
     */
    private static final int CHANGED_SPEED_INDEX = 0;
    private static final int CHANGED_DURATION = 10;

    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, Game::requireReplayFrameRunner, target -> {
                ReplayFrameRunner frameRunner = target.getGame().requireReplayFrameRunner();
                GameSpeed timing = frameRunner.getFrameTiming();

                timing.setTableDuration(CHANGED_SPEED_INDEX, CHANGED_DURATION);
                timing.takeFrameBudget();
                frameRunner.setGameSpeedOption(GameSpeed.FASTEST);
            });
        }
    }
}
