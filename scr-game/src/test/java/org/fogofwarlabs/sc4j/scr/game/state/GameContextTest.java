package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Checks which map file paths the game context accepts, that its state snapshot holds no local relation and changes no state, and that it
 * restores every context value of a running game.
 */
final class GameContextTest {
    /**
     * The most path bytes the game context keeps, one less than its path buffer.
     */
    private static final int KEPT_PATH_BYTES = GameContext.MAP_PATH_SIZE - 1;

    /**
     * A character of three UTF-8 bytes.
     */
    private static final @NotNull String HANGUL = "\ud55c";
    private static final int HANGUL_BYTES = 3;
    private static final @NotNull String DRIVE = "C:\\";
    private static final byte @NotNull [] FILE = {1};

    private static final int LOCAL_RELATION = 2;

    /**
     * Creates a {@link GameContext} instance on a one-tile map without game data.
     *
     * @return the created {@link GameContext} instance
     */
    private static @NotNull GameContext createContext() {
        return new GameContext(null, new GameMap(1, 1, 0, new int[1]));
    }


    @Test
    void has_map_archive_file_should_refuse_a_path_whose_cut_splits_a_character() {
        GameContext context = createContext();

        // The cut keeps the first byte of the last character.
        byte[] split = (DRIVE + "x".repeat(KEPT_PATH_BYTES - DRIVE.length() - 1) + HANGUL).getBytes(StandardCharsets.UTF_8);
        byte[] whole = (DRIVE + "x".repeat(KEPT_PATH_BYTES - DRIVE.length() - HANGUL_BYTES) + HANGUL + "yy").getBytes(StandardCharsets.UTF_8);

        context.setMapArchive(split, FILE);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(whole, FILE);

        Assertions.assertTrue(context.hasMapArchiveFile(), "A cut between characters keeps a file name.");
    }

    @Test
    void has_map_archive_file_should_need_a_path_and_the_read_file() {
        GameContext context = createContext();
        byte[] path = "C:\\maps\\a.scx".getBytes(StandardCharsets.UTF_8);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(path, null);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(new byte[0], FILE);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(path, FILE);

        Assertions.assertTrue(context.hasMapArchiveFile());
    }

    @Test
    void write_snapshot_should_write_zeros_for_the_local_relations_and_keep_them() throws IOException {
        GameContext local = createContext();
        GameContext shared = createContext();

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            local.setLocalRelation(player, LOCAL_RELATION);
        }

        byte[] storage = local.getContextStorage().clone();

        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(shared), SystemSnapshotScenario.captureSnapshot(local));
        Assertions.assertArrayEquals(storage, local.getContextStorage(), "writing the snapshot changes no context byte");

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            Assertions.assertEquals(LOCAL_RELATION, local.getLocalRelation(player));
        }
    }

    @Test
    @RequiresInstallation
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, Game::getGameContext, runtime -> {
                GameContext context = runtime.getGame().getGameContext();

                context.setContextTileset(context.getContextTileset() + 1);
                context.setGameSeed(context.getGameSeed() + 1);
                context.setVisibleFogLevel(context.getVisibleFogLevel() + 1);
                context.setLastErrorBytes(FILE);
                context.getContextStorage()[0]++;
                context.getHostButtonSets().replace(0, 1, null, 1);
            });
        }
    }
}
