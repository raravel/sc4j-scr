package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.NetworkReplayScenario;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a game plugin that observes EUD writes leaves the simulation unchanged and takes part in the snapshots of its game as its snapshot
 * form says.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScrGameExtensionTest {
    private static final @NotNull String HUMAN_NAME = "tester";
    private static final int SEED = 0x6AB9B92E;
    private static final int FRAMES = 480;

    /**
     * The frames of the worm EUD replay a seek back starts from and goes to, after the first timeline snapshot past the start
     * ({@link ReplayPlayer#DEFAULT_SNAPSHOT_INTERVAL}), and the most updates a seek runs.
     */
    private static final int SEEK_FROM_FRAME = 1800;
    private static final int SEEK_TO_FRAME = 1300;
    private static final int MAXIMUM_SEEK_LOOPS = 1000;

    /**
     * The ticks a forward-only playback seeks back from and to.
     */
    private static final int SEEK_FROM_TICK = 600;
    private static final int SEEK_TO_TICK = 300;

    /**
     * Runs the EUD map as a Use Map Settings game and records the state hash before every frame and after the last.
     *
     * @param resources the installation resources
     * @param map       the EUD map
     * @param games     receives the created game
     * @return the state hashes
     * @throws Exception if the map cannot be read or the game cannot run
     */
    private static @NotNull List<Long> runStateHashes(@NotNull InstallationTestResources resources, @NotNull Path map, @NotNull List<Game> games) throws Exception {
        byte[] scenario = MpqArchive.open(map).readFile(ChkFile.ARCHIVE_ENTRY);
        ChkFile chk = ChkFile.parseTolerant(scenario);
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(scenario, HUMAN_NAME, ScrRaceIds.TERRAN, 0, GameSpeed.FASTEST);
        LiveGame live = new LiveGame(setup, SEED);
        ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), chk, resources.getGameData(), live.getLocalPlayer(),
                                                             RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                             RunningGameScenario.INSTRUCTION_LIMIT);
        Game game = runtime.getGame();
        List<Long> hashes = new ArrayList<>();

        games.add(game);
        NetworkReplayScenario.copyCodeConstants(game, resources.getGamePath());
        NetworkReplayScenario.prepare(game);
        runtime.setSourceFile(GameSourceFile.read(map));
        runtime.start(0);

        new ReplayRunScenario(runtime, GameSpeed.FASTEST_DURATION, frame -> {
            hashes.add(game.getEngineGame().computeStateHash());
            live.exchangeTurn(frame);
        }).runTo(FRAMES);

        hashes.add(game.getEngineGame().computeStateHash());

        return hashes;
    }

    /**
     * Starts the worm EUD replay as a client plays it back.
     */
    private static @NotNull ReplayRuntime startReplay(@NotNull InstallationTestResources resources, boolean seekBack) throws IOException {
        return RunningGameScenario.startClientReplay(resources.getGameData(), GameTestResources.REPLAY_EUD_WORM_GROWING, seekBack);
    }

    /**
     * Runs the game loops of a replay runtime until it completed a frame.
     */
    private static void runTo(@NotNull ReplayRuntime runtime, int frame) {
        ReplaySession session = runtime.getSession();

        Assertions.assertNotNull(session);

        while (session.getLastCompletedFrame() < frame) {
            Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
        }
    }

    /**
     * Seeks a replay runtime back to a frame and runs the updates of the seek.
     */
    private static void seekBack(@NotNull ReplayRuntime runtime, int frame) throws IOException {
        runtime.requestSeek(frame);

        for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
            runtime.update(0, () -> true);
        }

        Assertions.assertFalse(runtime.isSeeking());
        Assertions.assertNull(runtime.getFailure());
    }

    private static MemoryReadingPluginSource.@NotNull MemoryReadingPlugin findPlugin(@NotNull Game game) {
        return (MemoryReadingPluginSource.MemoryReadingPlugin) game.getPlugins()[0];
    }

    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getSimulation().getGame().computeStateHash();
    }


    @Test
    void an_observing_plugin_leaves_the_state_hash_of_every_frame_unchanged(@NotNull InstallationTestResources resources) throws Throwable {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        List<Game> plain = new ArrayList<>();
        List<Game> observed = new ArrayList<>();
        List<Long> expected = runStateHashes(resources, map, plain);
        List<List<Long>> actual = new ArrayList<>();
        long writes = MemoryReadingPluginSource.count(() -> actual.add(runStateHashes(resources, map, observed)));

        Assertions.assertEquals(0, plain.getFirst().getPlugins().length);
        Assertions.assertEquals(1, observed.getFirst().getPlugins().length);
        Assertions.assertTrue(writes > 0, "the map writes EUD memory");
        Assertions.assertEquals(FRAMES + 1, expected.size());
        Assertions.assertEquals(expected, actual.getFirst());
    }

    /**
     * A seek back restores the state a plugin writes with the game snapshot to that of a straight playback, from a snapshot with the game's EUD
     * address space and from the snapshot of the player's start, before the map wrote EUD memory.
     */
    @Test
    void seek_back_restores_the_state_a_game_plugin_writes_with_the_snapshot(@NotNull InstallationTestResources resources) throws Throwable {
        MemoryReadingPluginSource.count(new MemoryReadingPluginSource.Counting(true), () -> {
            ReplayRuntime straight = startReplay(resources, false);
            ReplayRuntime runtime = startReplay(resources, true);
            ReplayPlayer player = runtime.getPlayer();

            Assertions.assertNotNull(player);

            runTo(runtime, SEEK_FROM_FRAME);

            Timeline timeline = player.findTimeline();
            long laterWrites = findPlugin(runtime.getGame()).getWrites();

            Assertions.assertNotNull(timeline, "a plugin that writes its state leaves its game able to snapshot");

            seekBack(runtime, SEEK_TO_FRAME);
            runTo(straight, SEEK_TO_FRAME);

            long straightWrites = findPlugin(straight.getGame()).getWrites();

            Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
            Assertions.assertTrue(straightWrites > 0, "the map writes EUD memory before the earlier frame");
            Assertions.assertTrue(straightWrites < laterWrites, "the map writes EUD memory between the frames");
            Assertions.assertEquals(straightWrites, findPlugin(runtime.getGame()).getWrites());
            Assertions.assertEquals(computeStateHash(straight), computeStateHash(runtime));

            seekBack(runtime, 0);

            Assertions.assertEquals(0, findPlugin(runtime.getGame()).getWrites(), "the snapshot of the player's start holds no heard write");

            runTo(runtime, SEEK_TO_FRAME);

            Assertions.assertEquals(straightWrites, findPlugin(runtime.getGame()).getWrites(), "an address space is heard once");
            Assertions.assertEquals(computeStateHash(straight), computeStateHash(runtime));
        });
    }

    /**
     * A restore into a new game at the replay's start gives the address space its captured bytes before the plugin reads its state: the plugin
     * gets the captured state and hears the later writes once.
     */
    @Test
    void a_restore_into_a_new_game_gives_a_game_plugin_its_state_after_the_address_space(@NotNull InstallationTestResources resources) throws Throwable {
        MemoryReadingPluginSource.count(new MemoryReadingPluginSource.Counting(true), () -> {
            ReplayRuntime straight = startReplay(resources, false);
            ReplayRuntime restored = startReplay(resources, false);
            StateSnapshotBuffer capture = new StateSnapshotBuffer();

            runTo(straight, SEEK_TO_FRAME);
            capture.capture(straight.getSimulation().getGame(), true);
            restored.getSimulation().restore(capture, false);

            Assertions.assertEquals(findPlugin(straight.getGame()).getWrites(), findPlugin(restored.getGame()).getWrites());

            runTo(straight, SEEK_FROM_FRAME);
            runTo(restored, SEEK_FROM_FRAME);

            Assertions.assertEquals(findPlugin(straight.getGame()).getWrites(), findPlugin(restored.getGame()).getWrites(),
                                    "the later writes are heard once");
            Assertions.assertEquals(computeStateHash(straight), computeStateHash(restored));
        });
    }

    /**
     * A plugin without a snapshot form keeps its game from snapshots: the engine playback of a replay has no timeline and seeks back by a restart,
     * and the client replay runtime plays forward only.
     */
    @Test
    void a_game_plugin_without_a_snapshot_form_makes_a_replay_seek_back_by_a_restart(@NotNull InstallationTestResources resources) throws Throwable {
        MemoryReadingPluginSource.count(new MemoryReadingPluginSource.Counting(false), () -> {
            GamePlayback playback = RunningGameScenario.readPlayback(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
            ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
            ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

            Assertions.assertNull(player.findTimeline(), "a game that cannot snapshot has no timeline");

            player.seek(SEEK_FROM_TICK);

            org.fogofwarlabs.sc4j.engine.game.Game game = player.getSimulation().getGame();

            player.seek(SEEK_TO_TICK);
            straight.seek(SEEK_TO_TICK);

            Assertions.assertNotSame(game, player.getSimulation().getGame(), "the seek back restarts on a new game");
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), player.getSimulation().getGame().computeStateHash());

            ReplayRuntime runtime = startReplay(resources, true);
            ReplayPlayer runtimePlayer = runtime.getPlayer();

            Assertions.assertNotNull(runtimePlayer);

            runTo(runtime, SEEK_TO_FRAME);

            Assertions.assertTrue(findPlugin(runtime.getGame()).getWrites() > 0, "the map writes EUD memory");
            Assertions.assertNull(runtimePlayer.findTimeline());
            Assertions.assertFalse(runtime.canSeekBack(), "the runtime's owner seeks back by a restart");
        });
    }
}
