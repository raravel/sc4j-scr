package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.golden.GoldenValues;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies that the engine playback of a {@code .rep} file plays the replay as the replay runtime does, on every game it starts and after seeks back.
 */
@RequiresInstallation
final class ScrReplayPlaybackTest {
    /**
     * The tick of the replay the seek test plays to before it seeks back.
     */
    private static final int SEEK_FROM_TICK = 1200;
    /**
     * The tick of the replay the seek test seeks back to.
     */
    private static final int SEEK_TO_TICK = 300;
    /**
     * The tick at which the seek test runs ticks held paused before it seeks back, and how many it runs.
     */
    private static final int PAUSE_TICK = 600;
    private static final int PAUSED_TICKS = 8;
    /**
     * The ticks between two snapshots of the thinning test's player.
     */
    private static final int RETENTION_SNAPSHOT_INTERVAL = 100;

    private static void playToEnd(@NotNull ReplayPlayer player) {
        while (player.runTick()) {
            Assertions.assertEquals(0, player.getMismatchCount());
        }
    }

    private static int readCompletedFrames(@NotNull ReplayPlayer player) {
        return ((ReplaySession) player.getInputs()).getLastCompletedFrame();
    }

    private static void assertEndValues(@NotNull GoldenValues expected, @NotNull ReplayPlayer player) {
        Game game = player.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);

        Assertions.assertEquals(expected.get(ReplayRunScenario.COMPLETED_FRAMES_KEY), Integer.toString(readCompletedFrames(player)));
        Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_STATE_KEY), Integer.toUnsignedString(game.getRandom().getState()));
        Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_TOTAL_KEY), Integer.toUnsignedString(game.getRandom().getTotalRandomCounts()));
    }


    @ExtendWith(GameResourcesExtension.class)
    @Test
    void every_game_of_one_playback_ends_as_the_replay_runtime_does(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
        ReplayPlayer first = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
        ReplayPlayer second = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);

        Assertions.assertNotSame(first.getSimulation().getGame(), second.getSimulation().getGame());
        Assertions.assertNull(first.findTimeline(), "A forward-only player keeps no timeline.");
        Assertions.assertFalse(first.canSeekBack());

        playToEnd(first);
        assertEndValues(expected, first);

        playToEnd(second);
        assertEndValues(expected, second);
    }

    /**
     * A seek back restores a snapshot of the player's timeline on the same game, without a restart, and the playback then ends as the replay
     * runtime does.
     */
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void seek_back_restores_a_snapshot_of_the_same_game_and_ends_as_the_runtime_does(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
        ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        List<org.fogofwarlabs.sc4j.engine.game.Game> previousGames = new ArrayList<>();

        player.addListener(new ReplayPlayer.Listener() {
            @Override
            public void onRestarted(@NotNull ReplayPlayer restarted, org.fogofwarlabs.sc4j.engine.game.@NotNull Game previousGame) {
                previousGames.add(previousGame);
            }
        });

        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);
        Assertions.assertTrue(player.canSeekBack());

        player.seek(SEEK_FROM_TICK);

        org.fogofwarlabs.sc4j.engine.game.Game game = player.getSimulation().getGame();

        player.seek(SEEK_TO_TICK);

        Assertions.assertEquals(List.of(), previousGames);
        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertSame(game, player.getSimulation().getGame());
        Assertions.assertEquals(SEEK_TO_TICK, player.getTick());

        playToEnd(player);
        assertEndValues(expected, player);
    }

    /**
     * A seek back drops the paused ticks: the player completes as many frames by a later tick as a playback that never paused, and ends as the
     * replay runtime does.
     */
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_seek_back_drops_the_paused_ticks_of_the_playback(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
        ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
        ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

        Assertions.assertEquals(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS, player.getSeekBackMode());

        player.seek(PAUSE_TICK);

        for (int tick = 0; tick < PAUSED_TICKS; tick++) {
            Assertions.assertTrue(player.runPausedTick());
        }

        player.seek(SEEK_TO_TICK);
        player.seek(SEEK_FROM_TICK);
        straight.seek(SEEK_FROM_TICK);

        Assertions.assertEquals(readCompletedFrames(straight), readCompletedFrames(player), "The paused ticks do not run again.");

        playToEnd(player);
        assertEndValues(expected, player);
    }

    /**
     * A seeking player keeps the default snapshot byte limit. A limit of the start snapshot's bytes keeps only the oldest and the newest snapshot,
     * and a seek back far behind the newest restores the start and reaches the state of straight play.
     */
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_seek_back_past_thinned_snapshots_reaches_the_state_of_straight_play(@NotNull InstallationTestResources resources) throws Exception {
        GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
        ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
        ReplayPlayer player = playback.createPlayer(Game.FACTORY, RETENTION_SNAPSHOT_INTERVAL);
        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);
        Assertions.assertEquals(ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT, timeline.getSnapshotByteLimit());
        Assertions.assertTrue(player.runTick());
        Assertions.assertEquals(1, timeline.getSnapshotCount());

        int startTick = player.getStartTick();

        timeline.setSnapshotByteLimit(timeline.getCosts().getSnapshotBytes());
        player.seek(SEEK_FROM_TICK);

        Assertions.assertEquals(2, timeline.getSnapshotCount(), "Only the oldest and the newest snapshot stay.");
        Assertions.assertEquals(startTick, timeline.getOldestTick());
        Assertions.assertEquals(startTick, timeline.findSnapshotTick(SEEK_TO_TICK));

        player.seek(SEEK_TO_TICK);
        straight.seek(SEEK_TO_TICK);

        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertEquals(straight.getTick(), player.getTick());
        Assertions.assertEquals(readCompletedFrames(straight), readCompletedFrames(player));
        Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), player.getSimulation().getGame().computeStateHash());
    }
}
