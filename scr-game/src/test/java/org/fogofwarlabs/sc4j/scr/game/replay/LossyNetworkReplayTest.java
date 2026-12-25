package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestResourceUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.ReplaySessionScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Verifies that melee, Use Map Settings and EUD replays played through rollback sessions over lossy links ({@link ReplaySessionScenario})
 * confirm on every peer the shared state hash of every tick of the straight playback, restore every snapshot to its captured full state hash,
 * and end on the full state hash of the straight playback.
 */
final class LossyNetworkReplayTest {
    private static final int TICK_LIMIT = 1200;
    private static final int CORPUS_TICK_LIMIT = 3000;
    /**
     * The ticks of the EUD replay test outside the corpus run.
     */
    private static final int EUD_TICK_LIMIT = 400;
    /**
     * The ticks the session games stay before the end of the replay, past the ticks a peer runs ahead.
     */
    private static final int END_MARGIN_TICKS = 32;

    private static final int PEER_COUNT = 3;

    private static final @NotNull String REPLAY_SUFFIX = ".rep";
    private static final char PATH_SEPARATOR = '/';

    /**
     * The step in path order between the played replays of the replay corpus.
     */
    private static final int CORPUS_STRIDE = 40;
    /**
     * The step in path order between the read STARDATA replays, until enough of each game type are found.
     */
    private static final int ORIGINAL_STRIDE = 1000;
    private static final int ORIGINAL_MELEE_COUNT = 2;
    private static final int ORIGINAL_USE_MAP_SETTINGS_COUNT = 3;

    /**
     * A replay of the corpus run with its test name.
     */
    private static final class CorpusReplay {
        private final @NotNull String name;
        private final @NotNull Path replay;

        private CorpusReplay(@NotNull String name, @NotNull Path replay) {
            this.name   = name;
            this.replay = replay;
        }
    }

    /**
     * Plays a replay through the sessions with checked restores and checks every peer's confirmed hashes against the straight playback, then
     * settles the peers at one tick and checks each peer's full state hash against the straight playback's at that tick.
     *
     * @param gameData           the installed game data
     * @param replay             the replay file
     * @param tickLimit          the most ticks to compare
     * @param peerCount          the number of peers
     * @param skipFailedPlayback whether a straight playback that fails skips the test instead of failing it
     * @throws IOException if the replay cannot be read
     */
    private static void checkReplay(@NotNull GameData gameData, @NotNull Path replay, int tickLimit, int peerCount, boolean skipFailedPlayback) throws IOException {
        byte[] contents = Files.readAllBytes(replay);
        ReplaySessionScenario.StraightHashes straight;

        try {
            straight = ReplaySessionScenario.playStraight(gameData, contents, tickLimit + END_MARGIN_TICKS);
        } catch (IOException | RuntimeException exception) {
            if (!skipFailedPlayback) {
                throw exception;
            }

            Assumptions.abort("The straight playback fails: " + exception);

            return;
        }

        List<Long> sharedHashes = straight.getSharedHashes();
        int ticks = Math.min(tickLimit, sharedHashes.size() - END_MARGIN_TICKS);

        Assumptions.assumeTrue(!skipFailedPlayback || ticks > 0, "The replay is too short.");

        try (ReplaySessionScenario scenario = ReplaySessionScenario.start(gameData, contents, peerCount)) {
            long rollbacks = 0;

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                scenario.getSession(peer).setRestoreChecked(true);
            }

            scenario.run(ticks);

            Assertions.assertTrue(scenario.getSentGroupCount() > 0, "the sessions carry commands");
            Assertions.assertTrue(scenario.getNetwork().getLostCount() > 0, "the links lose datagrams");

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                int first = scenario.getFirstHashTick(peer);
                List<Long> confirmed = scenario.getConfirmedHashes(peer).subList(0, ticks - first);

                Assertions.assertEquals(sharedHashes.subList(first, ticks), confirmed, "peer " + peer);
                Assertions.assertEquals(0, scenario.getSession(peer).getHashExchange().getDesyncMonitor().getMismatchCount(), "peer " + peer);

                rollbacks += scenario.getSession(peer).getStatistics().getRollbackCount();
            }

            Assertions.assertTrue(rollbacks > 0, "a peer ran ticks again");

            int settledTick = scenario.settle();

            Assertions.assertTrue(settledTick < sharedHashes.size(), "the straight playback reaches the settled tick " + settledTick);

            long straightFullHash = straight.getFullHashes().get(settledTick);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                long fullHash = scenario.getSession(peer).getSimulation().computeTickHash();

                Assertions.assertEquals(straightFullHash, fullHash, "the full state hash of peer " + peer + " at tick " + settledTick);
            }
        }
    }

    /**
     * Picks the replays of the corpus run: every {@value #CORPUS_STRIDE}th replay of the replay corpus, the first {@value #ORIGINAL_MELEE_COUNT}
     * melee and {@value #ORIGINAL_USE_MAP_SETTINGS_COUNT} Use Map Settings replays of every {@value #ORIGINAL_STRIDE}th STARDATA replay, and the
     * EUD replay of the test resources.
     *
     * @return the replays, each with its test name
     * @throws IOException if a folder cannot be read
     */
    private static @NotNull List<@NotNull CorpusReplay> pickCorpusReplays() throws IOException {
        List<CorpusReplay> replays = new ArrayList<>();
        Path corpus = ExternalInput.CORPUS.getPath();
        List<Path> corpusReplays = TestResourceUtils.listFiles(corpus, REPLAY_SUFFIX);

        for (int index = 0; index < corpusReplays.size(); index += CORPUS_STRIDE) {
            Path replay = corpusReplays.get(index);

            replays.add(new CorpusReplay("corpus/" + getRelativeName(corpus, replay), replay));
        }

        Path originals = ExternalInput.REPLAYS.getPath();
        List<Path> originalReplays = TestResourceUtils.listFiles(originals, REPLAY_SUFFIX);
        int melee = 0;
        int useMapSettings = 0;

        for (int index = 0; index < originalReplays.size(); index += ORIGINAL_STRIDE) {
            Path replay = originalReplays.get(index);
            boolean isUseMapSettings;

            try {
                isUseMapSettings = ReplayFile.parse(Files.readAllBytes(replay)).getHeader().getType() == GameTemplate.TYPE_USE_MAP_SETTINGS;
            } catch (IOException exception) {
                continue;
            }

            if (isUseMapSettings && useMapSettings < ORIGINAL_USE_MAP_SETTINGS_COUNT) {
                useMapSettings++;
                replays.add(new CorpusReplay("original-ums/" + getRelativeName(originals, replay), replay));
            } else if (!isUseMapSettings && melee < ORIGINAL_MELEE_COUNT) {
                melee++;
                replays.add(new CorpusReplay("original-melee/" + getRelativeName(originals, replay), replay));
            }
        }

        String eud = GameTestResources.REPLAY_EUD_WORM_GROWING;

        replays.add(new CorpusReplay("eud/" + eud, GameTestResources.getPath(eud)));

        return replays;
    }

    private static @NotNull String getRelativeName(@NotNull Path folder, @NotNull Path replay) {
        return folder.relativize(replay).toString().replace(File.separatorChar, PATH_SEPARATOR);
    }


    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_melee_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS), TICK_LIMIT, PEER_COUNT, false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_use_map_settings_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_UMS_SURVIVAL), TICK_LIMIT, PEER_COUNT, false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void an_eud_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_EUD_WORM_GROWING), EUD_TICK_LIMIT, PEER_COUNT, false);
    }

    /**
     * Creates one test per picked corpus replay ({@link #pickCorpusReplays}). A replay whose straight playback fails is skipped.
     *
     * @param resources the installed game resources
     * @return one test per picked replay
     * @throws IOException if a corpus folder cannot be read
     */
    @CorpusTest({ExternalInput.INSTALLATION, ExternalInput.CORPUS, ExternalInput.REPLAYS})
    @ExtendWith(GameResourcesExtension.class)
    @TestFactory
    @NotNull Stream<DynamicTest> corpus_replays_over_lossy_links_confirm_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        GameData gameData = resources.getGameData();

        return pickCorpusReplays().stream().map(input -> DynamicTest.dynamicTest(input.name, input.replay.toUri(), () -> {
            checkReplay(gameData, input.replay, CORPUS_TICK_LIMIT, PEER_COUNT, true);
        }));
    }
}
