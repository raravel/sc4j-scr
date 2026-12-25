package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the shared state hash of a game does not depend on its local player: one recorded game runs live as the clients of two players
 * run it, tick by tick, and the two games keep the same shared state hash through the end while their full state hashes may differ, and on an
 * EUD map whose triggers read the local player, the trigger state differs between the two games and stays out of the shared state hash.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class LocalPlayerSharedHashTest {
    private static final int GAME_PLAYERS = 8;

    private static final @NotNull String TRIGGER_CONTEXT_PART = "system scr-trigger-context";

    /**
     * The ticks two live games of a recording ran, the ticks whose full state hashes differ, and the parts of the first of them that differ.
     */
    private static final class LocalPlayerRun {
        private final int ticks;
        private final int differentFullHashes;
        private final @NotNull List<@NotNull String> differentFullParts;

        private LocalPlayerRun(int ticks, int differentFullHashes, @NotNull List<@NotNull String> differentFullParts) {
            this.ticks               = ticks;
            this.differentFullHashes = differentFullHashes;
            this.differentFullParts  = differentFullParts;
        }

        private int getTicks() {
            return this.ticks;
        }

        private int getDifferentFullHashes() {
            return this.differentFullHashes;
        }

        private @NotNull List<@NotNull String> getDifferentFullParts() {
            return this.differentFullParts;
        }
    }

    /**
     * Returns the game players of a recording that a human played, in header order.
     *
     * @param replay the recording
     * @return the game players of the humans
     */
    private static @NotNull List<Integer> findHumanPlayers(@NotNull ReplayFile replay) {
        List<Integer> players = new ArrayList<>();

        for (ReplayHeader.ReplayPlayer player : replay.getHeader().getPlayers()) {
            if (player.getType() == PlayerTypes.HUMAN && player.getId() >= 0 && player.getId() < GAME_PLAYERS) {
                players.add(player.getId());
            }
        }

        return players;
    }

    private static long computeSharedStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeSharedStateHash();
    }

    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeStateHash();
    }

    /**
     * Finds the parts of the full state hashes of two games that differ, by name.
     *
     * @param first  the first game
     * @param second the second game
     * @return the names of the parts that differ
     */
    private static @NotNull List<@NotNull String> findDifferentFullParts(@NotNull ReplayRuntime first, @NotNull ReplayRuntime second) {
        return findDifferentParts(first.getGame().getEngineGame().computeDetailedStateHashBreakdown(),
                                  second.getGame().getEngineGame().computeDetailedStateHashBreakdown());
    }

    /**
     * Finds the parts of the shared state hashes of two games that differ, by name.
     *
     * @param first  the first game
     * @param second the second game
     * @return the names of the parts that differ
     */
    private static @NotNull List<@NotNull String> findDifferentSharedParts(@NotNull ReplayRuntime first, @NotNull ReplayRuntime second) {
        return findDifferentParts(first.getGame().getEngineGame().computeDetailedSharedStateHashBreakdown(),
                                  second.getGame().getEngineGame().computeDetailedSharedStateHashBreakdown());
    }

    /**
     * Finds the parts of two state hash breakdowns that differ, by name.
     *
     * @param firstParts  the breakdown of the first game
     * @param secondParts the breakdown of the second game
     * @return the names of the parts that differ
     */
    private static @NotNull List<@NotNull String> findDifferentParts(@NotNull StateHashBreakdown firstParts, @NotNull StateHashBreakdown secondParts) {
        Assertions.assertEquals(firstParts.getNames(), secondParts.getNames());

        return firstParts.findDifferentParts(secondParts);
    }

    /**
     * Starts a recorded game live as the client of one player runs it, loaded from a map file when one is named.
     *
     * @param resources   the installed game resources
     * @param replay      the recording
     * @param localPlayer the local player of the client
     * @param mapName     the map file the client loads the game from ({@link GameTestResources}), or {@code null} for none
     * @return the started runtime
     * @throws IOException if the map file or an installed resource cannot be read
     */
    private static @NotNull ReplayRuntime startRecorded(@NotNull InstallationTestResources resources, @NotNull ReplayFile replay, int localPlayer,
                                                        @Nullable String mapName) throws IOException {
        GameSourceFile sourceFile = mapName != null ? GameSourceFile.read(GameTestResources.getPath(mapName)) : null;

        return LiveMapGameScenario.startRecorded(resources.getGameData(), replay, localPlayer, sourceFile);
    }

    /**
     * Runs a recorded game of two human players live as the client of each runs it, tick by tick, and checks that the two games keep the same
     * shared state hash and end at the same tick without failure.
     *
     * @param resources  the installed game resources
     * @param replayName the recording ({@link GameTestResources})
     * @param mapName    the map file the clients load the game from ({@link GameTestResources}), or {@code null} for none
     * @return the run
     * @throws IOException if the recording, the map file or an installed resource cannot be read
     */
    private static @NotNull LocalPlayerRun runLocalPlayers(@NotNull InstallationTestResources resources, @NotNull String replayName,
                                                           @Nullable String mapName) throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(replayName)));
        List<Integer> players = findHumanPlayers(replay);

        Assertions.assertEquals(2, players.size(), "the recording is a game of two human players");

        try (ReplayRuntime first = startRecorded(resources, replay, players.get(0), mapName);
             ReplayRuntime second = startRecorded(resources, replay, players.get(1), mapName)) {
            List<String> differentFullParts = List.of();
            int differentFullHashes = 0;
            int tick = 0;
            boolean running = true;

            while (running) {
                int sharedTick = tick;

                Assertions.assertEquals(first.getGame().getCurrentFrame(), second.getGame().getCurrentFrame());
                Assertions.assertEquals(computeSharedStateHash(first), computeSharedStateHash(second),
                                        () -> "the shared state hash at tick " + sharedTick + ", parts " + findDifferentSharedParts(first, second));

                if (computeStateHash(first) != computeStateHash(second)) {
                    if (differentFullHashes == 0) {
                        differentFullParts = findDifferentFullParts(first, second);
                    }

                    differentFullHashes++;
                }

                boolean firstRan = first.step(0);
                boolean secondRan = second.step(0);

                Assertions.assertEquals(firstRan, secondRan, "both games end at the same tick");

                running = firstRan;
                tick++;
            }

            Assertions.assertNull(first.getFailure());
            Assertions.assertNull(second.getFailure());

            return new LocalPlayerRun(tick, differentFullHashes, differentFullParts);
        }
    }

    /**
     * Runs a recorded EUD game of two human players live as the client of each runs it, loaded from its map file, and checks that the games run
     * to the end of the recording and that the trigger state of the local player makes their full state hashes differ.
     *
     * @param resources  the installed game resources
     * @param replayName the recording ({@link GameTestResources})
     * @param mapName    the map file of the recording ({@link GameTestResources})
     * @throws IOException if the recording, the map file or an installed resource cannot be read
     */
    private static void assertEudLocalPlayers(@NotNull InstallationTestResources resources, @NotNull String replayName, @NotNull String mapName) throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(replayName)));
        LocalPlayerRun run = runLocalPlayers(resources, replayName, mapName);

        Assertions.assertEquals(replay.getHeader().getFrames() + 1, run.getTicks(), "the games run to the end of the recording");
        Assertions.assertTrue(run.getDifferentFullHashes() > 0, "the full state hash holds the trigger state of the local player");
        Assertions.assertTrue(run.getDifferentFullParts().contains(TRIGGER_CONTEXT_PART),
                              () -> "the different full parts " + run.getDifferentFullParts());
    }

    @Test
    void two_local_players_keep_the_same_shared_state_hash_through_the_end(@NotNull InstallationTestResources resources) throws IOException {
        String replayName = GameTestResources.REPLAY_PVP_FORTRESS;
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(replayName)));
        LocalPlayerRun run = runLocalPlayers(resources, replayName, null);

        Assertions.assertTrue(run.getTicks() > replay.getHeader().getFrames() / 2, "the games run through the recording");
        Assertions.assertTrue(run.getDifferentFullHashes() > 0, "the full state hash holds the state of the local player");
    }

    @Test
    void two_local_players_of_a_use_map_settings_game_keep_the_same_shared_state_hash(@NotNull InstallationTestResources resources) throws IOException {
        String replayName = GameTestResources.REPLAY_UMS_DEFILER_PERVERSION;
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(replayName)));
        LocalPlayerRun run = runLocalPlayers(resources, replayName, null);

        Assertions.assertTrue(run.getTicks() > replay.getHeader().getFrames() / 2, "the games run through the recording");
    }

    @Test
    void two_local_players_of_an_eud_game_keep_the_same_shared_state_hash_apart_from_triggers(@NotNull InstallationTestResources resources) throws IOException {
        assertEudLocalPlayers(resources, GameTestResources.REPLAY_EUD_COMPUTER_SHIELD_REPAIR_DESYNC, GameTestResources.MAP_EUD_COMPUTER);
    }

    @Test
    void two_local_players_of_a_civilization_defense_game_keep_the_same_shared_state_hash_apart_from_triggers(@NotNull InstallationTestResources resources) throws IOException {
        assertEudLocalPlayers(resources, GameTestResources.REPLAY_CIVILIZATION_DEFENSE_BUILDER_DESYNC, GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE);
    }
}
