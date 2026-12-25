package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.engine.map.storage.RecentMaps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies that the recently hosted map files name each map by its path relative to the map folder and list only the names of map files below
 * the map folder, each file once.
 */
final class RecentMapFilesTest {
    private static final @NotNull String RECENT_MAPS_FILE = "recent-maps.txt";
    private static final @NotNull String MAP_FOLDER = "maps";

    private static @NotNull Path createFile(@NotNull Path file) throws IOException {
        Files.createDirectories(file.getParent());

        return Files.write(file, new byte[]{0});
    }

    @Test
    void add_should_name_a_map_by_its_path_relative_to_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path oldStorage = directory.resolve("old");
        Path newStorage = directory.resolve("new");
        Path oldMaps = oldStorage.resolve(MAP_FOLDER);
        Path newMaps = newStorage.resolve(MAP_FOLDER);
        Path hosted = createFile(oldMaps.resolve("Ladder").resolve("Lost Temple.scm"));
        RecentMapFiles recent = RecentMapFiles.read(oldStorage.resolve(RECENT_MAPS_FILE), oldMaps);

        recent.add(hosted);

        Assertions.assertEquals(List.of("Ladder/Lost Temple.scm"), Files.readAllLines(oldStorage.resolve(RECENT_MAPS_FILE), StandardCharsets.UTF_8));
        Assertions.assertEquals(List.of(hosted), recent.getFiles());

        // The user data is copied to another install; the old install keeps its files.
        Path copied = createFile(newMaps.resolve("Ladder").resolve("Lost Temple.scm"));

        Files.copy(oldStorage.resolve(RECENT_MAPS_FILE), newStorage.resolve(RECENT_MAPS_FILE));

        Assertions.assertEquals(List.of(copied), RecentMapFiles.read(newStorage.resolve(RECENT_MAPS_FILE), newMaps).getFiles());
    }

    @Test
    void get_files_should_list_only_names_of_map_files_below_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path maps = directory.resolve(MAP_FOLDER);
        Path first = createFile(maps.resolve("First.scx"));
        Path second = createFile(maps.resolve("Sub").resolve("Second.SCM"));
        Path outside = createFile(directory.resolve("Outside.scx"));
        Path file = directory.resolve(RECENT_MAPS_FILE);

        createFile(maps.resolve("Notes.txt"));
        Files.createDirectories(maps.resolve("Folder.scx"));
        Files.write(file, List.of(outside.toString(), first.toString(), "../Outside.scx", "Missing.scx", "Notes.txt", "Folder.scx",
                                  "First.scx", "Sub/../First.scx", "Sub/Second.SCM"), StandardCharsets.UTF_8);

        Assertions.assertEquals(List.of(first, second), RecentMapFiles.read(file, maps).getFiles());
    }

    @Test
    void add_should_not_keep_a_file_outside_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path maps = directory.resolve(MAP_FOLDER);
        Path file = directory.resolve(RECENT_MAPS_FILE);
        RecentMapFiles recent = RecentMapFiles.read(file, maps);

        recent.add(createFile(directory.resolve("Outside.scx")));
        recent.add(maps);

        Assertions.assertEquals(List.of(), RecentMaps.read(file).getMaps());
        Assertions.assertEquals(List.of(), recent.getFiles());
    }
}
