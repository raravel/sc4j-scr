package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a rollback session game hands out the history, replay, saved games and latency notices of confirmed ticks only.
 */
@RequiresInstallation
final class ConfirmedSessionOutputTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "confirmed";
    private static final int SEED = 0xC0F1;

    /**
     * The network ids of the peers: the first peer runs slowest and moves its workers, the second plays the first human, who saves, and the
     * third runs fastest and runs ticks again when the commands of the first peer arrive.
     */
    private static final int[] PLAYER_IDS = {1, 0, 2};
    private static final int MOVING_PEER = 0;
    private static final int SAVING_PEER = 1;
    private static final int LEADING_PEER = 2;

    private static final int SELECT_TICK = 30;
    private static final int REQUEST_ROUND = 20;
    private static final int MOVING_ROUNDS = 60;
    private static final int AHEAD_TICKS = 120;
    private static final int LAST_TICK = 240;

    /**
     * The most units of one selection.
     */
    private static final int SELECTION_LIMIT = 12;
    /**
     * The right-click command: x, y, target handle, target unit type, queued flag.
     */
    private static final int RIGHT_CLICK_SIZE = 11;
    private static final int MOVE_X = 800;
    private static final int MOVE_Y = 900;
    private static final int MOVE_STEP = 16;

    private static final byte @NotNull [] SAVE_NAME = "confirmed".getBytes(StandardCharsets.US_ASCII);
    private static final int SAVE_TIME = 0x5AFE;

    /**
     * The saved games of one peer: the shared state hash and the frame of each capture, and those of each write.
     */
    private static final class SavedGames implements LiveGame.SavedGameHandler {
        private final @NotNull Game game;
        private final @NotNull List<@NotNull String> captured;
        private final @NotNull List<@NotNull String> written;

        /**
         * Creates a {@link SavedGames} instance without saved games.
         *
         * @param game the peer's game
         */
        private SavedGames(@NotNull Game game) {
            this.game     = game;
            this.captured = new ArrayList<>();
            this.written  = new ArrayList<>();
        }

        @Override
        public @NotNull Runnable saveGame(int time, byte @NotNull [] name) {
            String capture = this.game.getCurrentFrame() + " " + Long.toHexString(this.game.getEngineGame().computeSharedStateHash());

            this.captured.add(capture);

            return () -> this.written.add(capture);
        }

        @Override
        public void loadGame(int time, byte @NotNull [] name) {
        }
    }

    private static @NotNull SessionMapGameScenario start(@NotNull GameData gameData) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);

        return SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, InputMode.ROLLBACK);
    }

    private static long readReplayFrames(byte @NotNull [] replay) {
        try {
            return ReplayFile.parse(replay).getHeader().getFrames();
        } catch (IOException exception) {
            return Assertions.fail(exception);
        }
    }

    /**
     * Selects the workers of the moving peer's player.
     */
    private static void selectWorkers(@NotNull SessionMapGameScenario scenario) {
        LiveGame live = scenario.getLiveGame(MOVING_PEER);
        UnitPool pool = scenario.getGame(MOVING_PEER).getUnitSystem().getUnitPool();
        List<Integer> handles = new ArrayList<>();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0 && handles.size() < SELECTION_LIMIT; index = pool.getNextCreatedIndex(index)) {
            Unit unit = pool.getUnit(index);
            int type = unit.getUnitId();

            if (unit.getOwnerIndex() == live.getLocalPlayer() &&
                (type == ScrUnitIds.TERRAN_SCV || type == ScrUnitIds.ZERG_DRONE || type == ScrUnitIds.PROTOSS_PROBE)) {
                handles.add(pool.getHandle(index));
            }
        }

        ByteBuffer select = ByteBuffer.allocate(Byte.BYTES + Integer.BYTES * handles.size()).order(ByteOrder.LITTLE_ENDIAN);

        select.put((byte) handles.size());

        for (int handle : handles) {
            select.putInt(handle);
        }

        Assertions.assertFalse(handles.isEmpty(), "the moving player has workers");
        Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, select.array()));
    }

    /**
     * Orders the selected workers of a peer's player to a point that moves with the round, within the moving rounds.
     */
    private static void moveWorkers(@NotNull SessionMapGameScenario scenario, int peer, int round) {
        if (round >= MOVING_ROUNDS) {
            return;
        }

        ByteBuffer order = ByteBuffer.allocate(RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        order.putShort((short) (MOVE_X + MOVE_STEP * (round % MOVE_STEP))).putShort((short) MOVE_Y).putInt(0).putShort((short) ScrUnitIds.NONE)
             .put((byte) 0);

        scenario.getLiveGame(peer).submit(ReplayCommandIds.RIGHT_CLICK_121, order.array());
    }


    @Test
    void history_and_replay_hold_the_confirmed_ticks_only() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData);
            LiveGame leading = scenario.getLiveGame(LEADING_PEER);
            List<ReplayCommand> seen = new ArrayList<>();
            long[] replayFrames = new long[1];
            boolean[] ahead = new boolean[1];

            scenario.runTicks(SELECT_TICK);
            selectWorkers(scenario);
            scenario.runAhead(AHEAD_TICKS, round -> {
                moveWorkers(scenario, MOVING_PEER, round);
                moveWorkers(scenario, LEADING_PEER, round);

                List<ReplayCommand> history = leading.getHistory();
                int frame = scenario.getGame(LEADING_PEER).getCurrentFrame();
                long frames = readReplayFrames(leading.writeReplay(frame, 0));

                for (int index = 0; index < seen.size(); index++) {
                    Assertions.assertSame(seen.get(index), history.get(index), "the history only grows");
                }

                Assertions.assertTrue(frames >= replayFrames[0] && frames <= frame, "the replay's frames only grow");

                ahead[0] |= history.size() < leading.getExecutedCommandCount() && frames < frame;
                replayFrames[0] = frames;

                seen.clear();
                seen.addAll(history);
            });
            scenario.runTicks(LAST_TICK);

            Assertions.assertTrue(ahead[0], "the leading peer ran commands and frames its session did not confirm yet");
            Assertions.assertTrue(scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount() > 0);
            scenario.assertSameEnd();
        }
    }

    @Test
    void save_game_holds_the_state_of_the_confirmed_run_of_its_tick() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData);
            List<SavedGames> saves = new ArrayList<>();

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                SavedGames handler = new SavedGames(scenario.getGame(peer));

                saves.add(handler);
                scenario.getLiveGame(peer).setSavedGameHandler(handler);
            }

            scenario.runTicks(SELECT_TICK);
            selectWorkers(scenario);
            scenario.runAhead(AHEAD_TICKS, round -> {
                moveWorkers(scenario, MOVING_PEER, round);

                if (round == REQUEST_ROUND) {
                    scenario.getLiveGame(SAVING_PEER).requestSaveGame(SAVE_TIME, SAVE_NAME);
                }
            });
            scenario.runTicks(LAST_TICK);

            Assertions.assertTrue(saves.get(LEADING_PEER).captured.size() > 1, "the leading peer captured the saved game again in a run again");

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                Assertions.assertEquals(1, saves.get(peer).written.size(), "peer " + peer + " writes one saved game");
                Assertions.assertEquals(saves.getFirst().written, saves.get(peer).written, "peer " + peer + " saves the confirmed state");
            }

            scenario.assertSameEnd();
        }
    }

    @Test
    void latency_notice_of_a_corrected_run_is_presented_once() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData);
            RerunScenario.RecordingSink sink = new RerunScenario.RecordingSink();
            LiveGame moving = scenario.getLiveGame(MOVING_PEER);

            scenario.getRuntime(LEADING_PEER).setPresentationSink(sink);
            scenario.runTicks(SELECT_TICK);
            selectWorkers(scenario);
            scenario.runAhead(AHEAD_TICKS, round -> {
                moveWorkers(scenario, MOVING_PEER, round);

                if (round == REQUEST_ROUND) {
                    Assertions.assertTrue(moving.requestLatency(LiveGame.MAXIMUM_LATENCY));
                }
            });
            scenario.runTicks(LAST_TICK);

            List<String> notices = sink.getPlayed().stream().filter(line -> line.startsWith(RerunScenario.LATENCY)).toList();

            Assertions.assertEquals(List.of(RerunScenario.LATENCY + moving.getLocalPlayer() + " " + moving.getLatency()), notices);
            Assertions.assertTrue(scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount() > 0);
            scenario.assertSameEnd();
        }
    }
}
