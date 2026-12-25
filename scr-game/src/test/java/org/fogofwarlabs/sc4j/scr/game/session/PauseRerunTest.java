package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RecordingSimulationPluginSource;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Checks that a rollback session game decides a pause from the restored pause state of a tick it runs again, and that a pause rule without a
 * snapshot form keeps a game from rollback.
 */
@RequiresInstallation
final class PauseRerunTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "pause";
    private static final int SEED = 0x9A05E;

    /**
     * The network ids of the peers: the second peer runs ahead and runs ticks again when the commands of the first peer arrive.
     */
    private static final int[] PLAYER_IDS = {0, 1};
    private static final int LEADING_PEER = 1;
    private static final int PAUSING_PEER = 0;

    private static final int PAUSE_TICK = 40;
    private static final int PAUSED_TICK = 100;
    private static final int RESUMED_TICK = 160;
    private static final int PAUSED_AGAIN_TICK = 220;
    private static final int RESUMED_AGAIN_TICK = 280;
    private static final int LAST_TICK = 340;

    /**
     * The game loops the leading peer runs alone before and after its pause request, together within the rollback depth of its session.
     */
    private static final int AHEAD_LOOPS = 2;
    private static final int PAUSING_LOOPS = 5;

    /**
     * The player slots of a game.
     */
    private static final int SLOT_COUNT = 8;

    /**
     * A rule under which every player pauses once, only the pausing player resumes, and the game never resumes by itself; it writes its pause
     * counts with the game snapshot if it has a snapshot form.
     */
    private static final class OncePauseRule implements PauseRule {
        private final int @NotNull [] pauses;
        private final boolean snapshotForm;

        /**
         * Creates a {@link OncePauseRule} instance without pauses.
         *
         * @param snapshotForm whether the rule writes its pause counts with the game snapshot
         */
        private OncePauseRule(boolean snapshotForm) {
            this.pauses       = new int[SLOT_COUNT];
            this.snapshotForm = snapshotForm;
        }

        @Override
        public boolean mayPause(@NotNull PauseState state, int slot) {
            return this.pauses[slot] == 0;
        }

        @Override
        public boolean mayResume(@NotNull PauseState state, int slot) {
            return state.getPausingSlot() == slot;
        }

        @Override
        public void onPaused(@NotNull PauseState state, int slot) {
            this.pauses[slot]++;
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
            return 1 - this.pauses[slot];
        }

        @Override
        public boolean canSnapshot() {
            return this.snapshotForm;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            for (int count : this.pauses) {
                writer.writeInt(count);
            }
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            for (int slot = 0; slot < this.pauses.length; slot++) {
                this.pauses[slot] = reader.readInt();
            }
        }
    }

    private static @NotNull SessionMapGameScenario start(@NotNull GameData gameData) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);

        return SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, InputMode.ROLLBACK);
    }

    /**
     * Checks that every peer is paused or running as expected, the paused peers at the frame of the first peer.
     *
     * @param scenario the scenario
     * @param paused   whether the peers are paused
     * @param message  what made them so
     */
    private static void assertPaused(@NotNull SessionMapGameScenario scenario, boolean paused, @NotNull String message) {
        for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
            Assertions.assertEquals(paused, scenario.getLiveGame(peer).isPaused(), "peer " + peer + ": " + message);

            if (paused) {
                Assertions.assertEquals(scenario.getGame(0).getCurrentFrame(), scenario.getGame(peer).getCurrentFrame(), "peer " + peer + ": " + message);
            }
        }
    }


    @Test
    void rerun_decides_a_pause_from_the_restored_pause_state() throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setSnapshotForm(true);
        recording.setPauseRules(() -> new OncePauseRule(true));

        RecordingSimulationPluginSource.record(recording, () -> {
            try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
                SessionMapGameScenario scenario = start(gameData);
                LiveGame pausing = scenario.getLiveGame(PAUSING_PEER);
                LiveGame leading = scenario.getLiveGame(LEADING_PEER);
                int pausingSlot = pausing.getLocalPlayer();
                int leadingSlot = leading.getLocalPlayer();

                scenario.runTicks(PAUSE_TICK);

                for (int loop = 0; loop < AHEAD_LOOPS; loop++) {
                    scenario.step(LEADING_PEER);
                }

                leading.requestPause();

                for (int loop = 0; loop < PAUSING_LOOPS; loop++) {
                    scenario.step(LEADING_PEER);
                }

                Assertions.assertTrue(leading.isPaused(), "the leading peer runs its own pause ahead of the other peer");
                Assertions.assertEquals(0, leading.getPausesLeft(leadingSlot));

                long rollbacks = scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount();

                pausing.requestPause();
                scenario.runAhead(PAUSED_TICK, round -> {
                });

                Assertions.assertTrue(scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount() > rollbacks,
                                      "the earlier pause makes the leading peer run ticks again");
                assertPaused(scenario, true, "the earlier pause");

                for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                    LiveGame live = scenario.getLiveGame(peer);

                    Assertions.assertEquals(0, live.getPausesLeft(pausingSlot), "peer " + peer + " counts the earlier pause");
                    Assertions.assertEquals(1, live.getPausesLeft(leadingSlot), "peer " + peer + " ignores the pause of a paused game");
                }

                pausing.requestResume();
                scenario.runAhead(RESUMED_TICK, round -> {
                });
                assertPaused(scenario, false, "the resume of the pausing player");

                leading.requestPause();
                scenario.runAhead(PAUSED_AGAIN_TICK, round -> {
                });
                assertPaused(scenario, true, "the pause left to the leading player");

                leading.requestResume();
                scenario.runAhead(RESUMED_AGAIN_TICK, round -> {
                });
                assertPaused(scenario, false, "the second resume");

                scenario.runTicks(LAST_TICK);
                scenario.assertSameEnd();
            }
        });
    }

    @Test
    void pause_rule_without_a_snapshot_form_keeps_the_game_from_rollback() throws Throwable {
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setSnapshotForm(true);
        recording.setPauseRules(() -> new OncePauseRule(false));

        RecordingSimulationPluginSource.record(recording, () -> {
            try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
                IllegalArgumentException refusal = Assertions.assertThrows(IllegalArgumentException.class, () -> start(gameData),
                                                                           "a session that allows only rollback refuses the game");

                Assertions.assertTrue(refusal.getMessage().contains("cannot snapshot"), refusal.getMessage());
            }
        });
    }
}
