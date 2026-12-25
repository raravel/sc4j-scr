package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.engine.map.storage.RecentMaps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Holds the map files a client hosted last, newest first, for the map drop-down of the create game page: a {@link RecentMaps} list that names
 * each map by its path relative to the map folder, the names of its folders and its file joined by {@code /}.
 * <p>
 * The listed files are the names that resolve to a map file below the map folder, each file once. A name with a root (an absolute path), a
 * name that leads out of the map folder and a name whose file is gone or is no map are not listed.
 */
final class RecentMapFiles {
    private static final @NotNull String NAME_SEPARATOR = "/";
    private static final @NotNull String PARENT_FOLDER = "..";

    /**
     * Reads the list from its file.
     *
     * @param file         the list file; a file that does not exist or cannot be read is an empty list
     * @param mapDirectory the map folder, the root of the map browser
     * @return the read list, kept in the file
     */
    static @NotNull RecentMapFiles read(@NotNull Path file, @NotNull Path mapDirectory) {
        return new RecentMapFiles(RecentMaps.read(file), mapDirectory);
    }

    private final @NotNull RecentMaps maps;
    private final @NotNull Path mapDirectory;

    private RecentMapFiles(@NotNull RecentMaps maps, @NotNull Path mapDirectory) {
        this.maps         = maps;
        this.mapDirectory = mapDirectory;
    }

    /**
     * Lists the map files of the names, newest first, each file once: the map folder resolved by the name, as the map browser lists the file.
     *
     * @return the files in a new list
     */
    @NotNull List<@NotNull Path> getFiles() {
        List<Path> files = new ArrayList<>();

        for (String name : this.maps.getMaps()) {
            Path file = this.resolve(name);

            if (file != null && !files.contains(file)) {
                files.add(file);
            }
        }

        return files;
    }


    /**
     * Puts a hosted map file first under its name relative to the map folder and writes the list; a file outside the map folder is not kept.
     *
     * @param file the hosted map file, as the map browser lists it
     */
    void add(@NotNull Path file) {
        if (!file.startsWith(this.mapDirectory) || file.equals(this.mapDirectory)) {
            return;
        }

        StringJoiner name = new StringJoiner(NAME_SEPARATOR);

        for (Path part : this.mapDirectory.relativize(file)) {
            name.add(part.toString());
        }

        this.maps.add(name.toString());
    }

    /**
     * @param name a map's name relative to the map folder
     * @return the map file the name names below the map folder, or {@code null} if it names none
     */
    private @Nullable Path resolve(@NotNull String name) {
        Path relative;

        try {
            relative = Path.of(name).normalize();
        } catch (InvalidPathException exception) {
            return null;
        }

        if (relative.getRoot() != null || relative.startsWith(PARENT_FOLDER)) {
            return null;
        }

        Path file = this.mapDirectory.resolve(relative);

        return FileBrowserScreen.isMapFile(file) && Files.isRegularFile(file) ? file : null;
    }
}
