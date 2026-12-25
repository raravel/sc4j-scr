package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.install.ModFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Resolves the client's folders in the mod's files ({@link ModFiles}): the map folder of the mod's storage folder with the replays and the
 * saved games in it, the client's own folders and files in the storage folder (single player IDs, desync dumps, the recent maps), user paths
 * relative to the storage folder, and the data directory used when none is given explicitly.
 * <p>
 * The replay and saved game folders lie in the map folder: {@code Replays}, and {@code Save} with the saved games of network games and one
 * folder per single player ID for the saved games of single player games.
 */
public final class InstallLayout {
    /**
     * The default data directory name.
     */
    public static final @NotNull String DATA_FOLDER = "data";
    /**
     * The folder of the desync dumps a network game writes at its first desync.
     */
    public static final @NotNull String DESYNC_FOLDER = "desyncs";
    /**
     * The folder of the single player IDs.
     */
    public static final @NotNull String CHARACTER_FOLDER = "characters";
    /**
     * The replay folder in the map folder.
     */
    public static final @NotNull String REPLAY_FOLDER = "Replays";
    /**
     * The saved game folder in the map folder: the saved games of network games and a folder per single player ID.
     */
    public static final @NotNull String SAVE_FOLDER = "Save";
    /**
     * The file of the maps this client hosted last.
     */
    public static final @NotNull String RECENT_MAPS_FILE = "recent-maps.txt";

    /**
     * The JVM property that names the data directory for development runs and tests.
     */
    public static final @NotNull String DATA_PROPERTY = "sc4j.data";

    private static final @NotNull String BUILD_INFO_FILE = ".build.info";
    private static final @NotNull String DATA_PACK_CONTENT_FOLDER = "data";

    private static final @NotNull String DEFAULT_SOURCE = "default";
    private static final @NotNull String OPTION_SOURCE = "option paths.data";
    private static final @NotNull String PROPERTY_SOURCE_PREFIX = "-D";

    private static final @NotNull String WINDOWS_DIRECTORY_VARIABLE = "WINDIR";
    private static final @NotNull String FONT_FOLDER = "Fonts";

    /**
     * A StarCraft: Remastered data directory and the setting it came from.
     */
    public static final class DataDirectory {
        private final @NotNull Path path;
        private final @NotNull String source;

        /**
         * Creates a {@link DataDirectory} instance.
         *
         * @param path   the data directory
         * @param source the configuration source of the directory
         */
        public DataDirectory(@NotNull Path path, @NotNull String source) {
            this.path   = path;
            this.source = source;
        }

        /**
         * @return the directory
         */
        public @NotNull Path getPath() {
            return this.path;
        }

        /**
         * @return where the directory was configured
         */
        public @NotNull String getSource() {
            return this.source;
        }

        /**
         * @return {@code true} if the directory holds a StarCraft: Remastered installation ({@link InstallLayout#isDataDirectory(Path)}), {@code false} otherwise
         */
        public boolean isPresent() {
            return isDataDirectory(this.path);
        }

        /**
         * Describes the missing installation and how to set its directory.
         *
         * @return the message shown when the installation is missing: the path tried, its source and how to set it
         */
        public @NotNull String describeMissing() {
            return "StarCraft: Remastered data not found at " + this.path.toAbsolutePath() + " (" + this.source + "). " +
                   "Copy the game's data (the folder holding .build.info and Data) to " +
                   (this.source.equals(DEFAULT_SOURCE) ? "that folder" : "the default folder next to the executable") +
                   ", or point to it with --data <folder> or the option paths.data.";
        }
    }

    /**
     * Checks whether a directory holds a StarCraft: Remastered installation.
     *
     * @param directory a candidate data directory
     * @return {@code true} if {@code .build.info} is in it (with its {@code Data} folder) or it is the {@code Data} folder of an installation, {@code false} otherwise
     */
    public static boolean isDataDirectory(@NotNull Path directory) {
        Path parent = directory.toAbsolutePath().getParent();

        return Files.isRegularFile(directory.resolve(BUILD_INFO_FILE)) ||
               parent != null && Files.isRegularFile(parent.resolve(BUILD_INFO_FILE)) &&
               Files.isDirectory(directory.resolve(DATA_PACK_CONTENT_FOLDER));
    }

    /**
     * Creates a {@link InstallLayout} instance over the files of the mod.
     *
     * @param files the mod's files
     * @return the created {@link InstallLayout} instance
     */
    public static @NotNull InstallLayout of(@NotNull ModFiles files) {
        return new InstallLayout(files);
    }


    private final @NotNull ModFiles files;
    private final @NotNull List<Path> fontDirectories;

    /**
     * Creates a {@link InstallLayout} instance.
     *
     * @param files the mod's files
     */
    private InstallLayout(@NotNull ModFiles files) {
        this.files = files;

        String windowsDirectory = System.getenv(WINDOWS_DIRECTORY_VARIABLE);

        this.fontDirectories = windowsDirectory == null || windowsDirectory.isBlank()
                               ? List.of()
                               : List.of(Path.of(windowsDirectory).resolve(FONT_FOLDER));
    }

    /**
     * @return the mod's storage folder, the root of relative user paths
     */
    public @NotNull Path getRoot() {
        return this.files.getStorageDirectory();
    }

    /**
     * @return the font folder of Windows ({@code %WINDIR%\Fonts}), or an empty list without {@code WINDIR}
     */
    public @NotNull List<Path> getFontDirectories() {
        return this.fontDirectories;
    }

    /**
     * @return {@code <storage>/data}, the data directory used when none is given explicitly
     */
    public @NotNull Path getDefaultDataDirectory() {
        return this.files.resolve(DATA_FOLDER);
    }

    /**
     * Returns the mod's map folder ({@link ModFiles#getMapsDirectory}), the only folder the map browser lists and the only folder a network
     * joiner searches for a map or a saved game, with all its subfolders, the replay and saved game folders among them.
     *
     * @return the mod's map folder
     */
    public @NotNull Path getMapDirectory() {
        return this.files.getMapsDirectory();
    }

    /**
     * @return {@code <maps>/Replays}, the folder of the replays the client writes and lists
     */
    public @NotNull Path getReplayDirectory() {
        return this.getMapDirectory().resolve(REPLAY_FOLDER);
    }

    /**
     * @return {@code <storage>/desyncs}
     */
    public @NotNull Path getDesyncDirectory() {
        return this.files.resolve(DESYNC_FOLDER);
    }

    /**
     * @return {@code <maps>/Save}, the folder of the saved games of network games and of the single player IDs' saved game folders
     */
    public @NotNull Path getSaveDirectory() {
        return this.getMapDirectory().resolve(SAVE_FOLDER);
    }

    /**
     * @return {@code <storage>/characters}
     */
    public @NotNull Path getCharacterDirectory() {
        return this.files.resolve(CHARACTER_FOLDER);
    }

    /**
     * @return {@code <storage>/recent-maps.txt}
     */
    public @NotNull Path getRecentMapsFile() {
        return this.files.resolve(RECENT_MAPS_FILE);
    }

    /**
     * Resolves a relative user path under the storage folder and preserves an absolute user path.
     *
     * @param path the input or output path
     * @return the normalized path in the storage folder, or the unchanged absolute path
     */
    public @NotNull Path resolveUserPath(@NotNull Path path) {
        return path.isAbsolute() ? path : this.getRoot().resolve(path).normalize();
    }

    /**
     * Resolves the data directory from the option value, else the JVM property {@value #DATA_PROPERTY}, else {@code <storage>/data}. Relative
     * option and property values resolve under the storage folder. {@code --data} takes precedence over all of them and is handled by the launch
     * options.
     *
     * @param configured the option {@code paths.data}, or {@code null}
     * @return the data directory and where it came from
     */
    public @NotNull DataDirectory resolveDataDirectory(@Nullable String configured) {
        if (configured != null) {
            return new DataDirectory(this.resolveUserPath(Path.of(configured)), OPTION_SOURCE);
        }

        String property = System.getProperty(DATA_PROPERTY, "");

        if (!property.isBlank()) {
            return new DataDirectory(this.resolveUserPath(Path.of(property)), PROPERTY_SOURCE_PREFIX + DATA_PROPERTY);
        }

        return new DataDirectory(this.getDefaultDataDirectory(), DEFAULT_SOURCE);
    }
}
