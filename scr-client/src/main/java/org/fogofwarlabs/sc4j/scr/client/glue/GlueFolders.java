package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.client.ClientPlayer;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Holds the folders and files of the install layout that the glue screens read and write ({@link InstallLayout}): single-player IDs, maps, replays,
 * saved games and the recently hosted maps. The Beacon.Link block list is the run's account's ignore list
 * ({@link CommunitySession#getIgnored()}).
 */
public final class GlueFolders {
    /**
     * Creates a {@link GlueFolders} instance over the folders of an install layout.
     *
     * @param layout the install layout
     * @return the created {@link GlueFolders} instance
     */
    public static @NotNull GlueFolders of(@NotNull InstallLayout layout) {
        return new GlueFolders(layout.getCharacterDirectory(), layout.getMapDirectory(), layout.getReplayDirectory(), layout.getSaveDirectory(),
                               layout.getRecentMapsFile());
    }


    private final @NotNull Path characterDirectory;
    private final @NotNull Path mapDirectory;
    private final @NotNull Path replayDirectory;
    private final @NotNull Path saveDirectory;
    private final @NotNull Path recentMapsFile;

    /**
     * Creates a {@link GlueFolders} instance.
     *
     * @param characterDirectory the single-player ID folder
     * @param mapDirectory       the map folder
     * @param replayDirectory    the replay folder
     * @param saveDirectory      the folder of the saved games of network games and of the IDs' saved-game folders
     * @param recentMapsFile     the file of the recently hosted maps
     */
    private GlueFolders(@NotNull Path characterDirectory, @NotNull Path mapDirectory, @NotNull Path replayDirectory, @NotNull Path saveDirectory,
                        @NotNull Path recentMapsFile) {
        this.characterDirectory = characterDirectory;
        this.mapDirectory       = mapDirectory;
        this.replayDirectory    = replayDirectory;
        this.saveDirectory      = saveDirectory;
        this.recentMapsFile     = recentMapsFile;
    }

    /**
     * @return the single-player ID folder
     */
    public @NotNull Path getCharacterDirectory() {
        return this.characterDirectory;
    }

    /**
     * @return the folder of the local IDs: the {@value ClientPlayer#LOCAL_ID_FOLDER} subfolder of the single-player ID folder
     */
    public @NotNull Path getLocalIdDirectory() {
        return this.characterDirectory.resolve(ClientPlayer.LOCAL_ID_FOLDER);
    }

    /**
     * @return the map folder
     */
    public @NotNull Path getMapDirectory() {
        return this.mapDirectory;
    }

    /**
     * @return the map folders a LAN client searches for a lobby's map and saved game: the map folder alone, with downloads in its {@link LanMapTransfer#DOWNLOAD_FOLDER} subfolder
     */
    public @NotNull MapFolders getLanMapFolders() {
        return MapFolders.of(List.of(this.mapDirectory), LanMapTransfer.DOWNLOAD_FOLDER);
    }

    /**
     * @return the replay folder
     */
    public @NotNull Path getReplayDirectory() {
        return this.replayDirectory;
    }

    /**
     * Returns the saved-game folder of a player's single-player games.
     *
     * @param player the player
     * @return the player's folder in the save folder ({@link ClientPlayer#getSaveDirectory(Path)})
     */
    public @NotNull Path getSaveDirectory(@NotNull ClientPlayer player) {
        return player.getSaveDirectory(this.saveDirectory);
    }

    /**
     * Returns the folder of the saved games of network games: the save folder in the map folder, which also holds the players' folders of
     * single-player saved games ({@link #getSaveDirectory(ClientPlayer)}).
     *
     * @return the save folder
     */
    public @NotNull Path getNetworkSaveDirectory() {
        return this.saveDirectory;
    }

    /**
     * @return the file of the maps this client hosted last
     */
    public @NotNull Path getRecentMapsFile() {
        return this.recentMapsFile;
    }


    /**
     * Checks whether a file is a saved game of network games: a file in the save folder itself with the extension of a saved-game kind,
     * ignoring case.
     *
     * @param file the file
     * @param kind the saved-game kind of the network games
     * @return {@code true} if the file is a saved game of the kind in the save folder, {@code false} otherwise
     */
    public boolean isNetworkSavedGame(@NotNull Path file, @NotNull SaveGameKind kind) {
        return this.saveDirectory.equals(file.getParent()) &&
               String.valueOf(file.getFileName()).toLowerCase(Locale.ROOT).endsWith(kind.getExtension());
    }

    /**
     * Checks whether a folder holds single-player saved games: a folder in the save folder, which is a player's folder or the
     * {@value ClientPlayer#LOCAL_ID_FOLDER} folder of the local IDs' folders.
     *
     * @param folder the folder
     * @return {@code true} if the folder lies in the save folder itself, {@code false} otherwise
     */
    public boolean isSinglePlayerSaveDirectory(@NotNull Path folder) {
        return this.saveDirectory.equals(folder.getParent());
    }
}
