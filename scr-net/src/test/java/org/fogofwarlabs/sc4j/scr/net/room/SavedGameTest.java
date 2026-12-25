package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.game.save.ScrSaveFormat;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies how a joiner finds the saved game of a save ID in its map folders ({@link SavedGame#find}).
 */
final class SavedGameTest {
    private static final @NotNull ScrSaveFormat MULTIPLAYER_FORMAT = new ScrSaveFormat(SaveGameKind.MULTIPLAYER);

    private static final int TOM_AND_JERRY_SAVE_GAME_ID = 0x6ABFE919;
    private static final int MULTIPLAYER_SAVE_GAME_ID = 0x6ABFE896;
    private static final int MISSING_SAVE_GAME_ID = 0x12345678;

    /**
     * Name stems of {@code 27} and {@code 28} bytes, below and at the stem limit of a found saved game.
     */
    private static final @NotNull String SHORT_ENOUGH_STEM = "a".repeat(27);
    private static final @NotNull String TOO_LONG_STEM = "a".repeat(28);

    private static @NotNull MapFolders createMapFolders(@NotNull Path mapDirectory) {
        return MapFolders.of(List.of(mapDirectory), MapFolders.DOWNLOAD_FOLDER);
    }

    private static @NotNull Path copySave(@NotNull String resource, @NotNull Path file) throws IOException {
        Files.createDirectories(file.getParent());

        return Files.copy(GameTestResources.getPath(resource), file);
    }


    @Test
    void find_should_search_every_subfolder_of_the_map_folders_for_the_save_id(@TempDir @NotNull Path maps) throws IOException {
        copySave(GameTestResources.SAVE_MULTIPLAYER_WITH_COMPUTER, maps.resolve("first.mlx"));

        Path nested = copySave(GameTestResources.SAVE_TOM_AND_JERRY, maps.resolve("Save").resolve("Team").resolve("Second.MLX"));
        SavedGame found = SavedGame.find(createMapFolders(maps), MULTIPLAYER_FORMAT, TOM_AND_JERRY_SAVE_GAME_ID);

        Assertions.assertNotNull(found);
        Assertions.assertEquals(nested, found.getFile());
        Assertions.assertEquals(TOM_AND_JERRY_SAVE_GAME_ID, found.getInformation().getSaveGameId());
        Assertions.assertNull(SavedGame.find(createMapFolders(maps), MULTIPLAYER_FORMAT, MISSING_SAVE_GAME_ID));
    }

    @Test
    void find_should_skip_files_of_another_extension_or_of_a_long_name_stem(@TempDir @NotNull Path maps) throws IOException {
        copySave(GameTestResources.SAVE_TOM_AND_JERRY, maps.resolve("original.mlt"));
        copySave(GameTestResources.SAVE_TOM_AND_JERRY, maps.resolve(TOO_LONG_STEM + ".mlx"));

        Assertions.assertNull(SavedGame.find(createMapFolders(maps), MULTIPLAYER_FORMAT, TOM_AND_JERRY_SAVE_GAME_ID));

        Path shortName = copySave(GameTestResources.SAVE_TOM_AND_JERRY, maps.resolve("Save").resolve(SHORT_ENOUGH_STEM + ".mlx"));
        SavedGame found = SavedGame.find(createMapFolders(maps), MULTIPLAYER_FORMAT, TOM_AND_JERRY_SAVE_GAME_ID);

        Assertions.assertNotNull(found);
        Assertions.assertEquals(shortName, found.getFile());
    }

    /**
     * The file of the save ID only names the saved game; the first file of that name in the map folders, ignoring ASCII case, is the one read.
     */
    @Test
    void find_should_read_the_first_file_named_like_the_file_of_the_save_id(@TempDir @NotNull Path maps) throws IOException {
        Path sameName = copySave(GameTestResources.SAVE_MULTIPLAYER_WITH_COMPUTER, maps.resolve("game.mlx"));

        copySave(GameTestResources.SAVE_TOM_AND_JERRY, maps.resolve("Save").resolve("GAME.mlx"));

        SavedGame found = SavedGame.find(createMapFolders(maps), MULTIPLAYER_FORMAT, TOM_AND_JERRY_SAVE_GAME_ID);

        Assertions.assertNotNull(found);
        Assertions.assertEquals(sameName, found.getFile());
        Assertions.assertEquals(MULTIPLAYER_SAVE_GAME_ID, found.getInformation().getSaveGameId());
    }
}
