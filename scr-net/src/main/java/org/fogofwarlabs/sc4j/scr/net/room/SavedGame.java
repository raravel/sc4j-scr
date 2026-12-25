package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.core.AsciiCaseUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameSession;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * A multiplayer saved game that a game room loads: the file, its identity ({@link SaveGameInformation}) and the lobby the saved game started
 * from, resolved again with its seed.
 * <p>
 * The host creates the room from its file; a joiner finds its own file by the advertised save ID ({@link #find}). Every machine starts the game
 * from its own file.
 */
public final class SavedGame {
    /**
     * The bytes of a file name that the name stem of a searched saved game is cut from.
     */
    private static final int NAME_LIMIT = 31;
    /**
     * The bytes that the name stem of a found saved game stays below.
     */
    private static final int STEM_LIMIT = 28;
    private static final byte EXTENSION_SEPARATOR = '.';

    private static final @NotNull Logger LOGGER = Logger.of(SavedGame.class);

    /**
     * Creates a {@link SavedGame} instance from a multiplayer saved game file.
     *
     * @param file the saved game file
     * @return the created {@link SavedGame} instance
     * @throws IOException if the file cannot be parsed as a multiplayer saved game
     */
    public static @NotNull SavedGame read(@NotNull Path file) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(Files.readAllBytes(file));
        SaveGameInformation information = SaveGameInformation.read(saved);
        SaveGameSession session = SaveGameSession.read(saved);
        MeleeGameSetup setup = session.getSetup();

        if (!setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is not a network game.", file.getFileName());
        }

        MeleeGameSetup.PlayerRecord[] records = setup.resolve(session.getSeed(), new int[PlayerTable.PLAYABLE_PLAYER_SLOTS]);

        return new SavedGame(file, information, setup, records);
    }

    /**
     * Finds the saved game of a save ID in map folders with two walks of the folders ({@link MapFolders#findFile}).
     * <p>
     * The first walk takes the first file whose name ends with the save format's extension, ignoring ASCII case, whose name stem is shorter
     * than {@code 28} bytes and whose game information section holds the save ID ({@link SaveGameFile#readSaveGameId}). The stem is the first
     * {@code 31} bytes of the UTF-8 file name up to their last dot. The second walk takes the first file named the stem and the extension,
     * ignoring ASCII case, and reads it.
     *
     * @param folders    the map folders
     * @param format     the multiplayer save format of the client's product ({@code mlx} or {@code mlt} files)
     * @param saveGameId the save ID
     * @return the saved game, or {@code null} when no file holds the save ID or the file of its name is no readable multiplayer saved game
     */
    public static @Nullable SavedGame find(@NotNull MapFolders folders, @NotNull GameFileFormat<?> format, int saveGameId) {
        byte[] extension = ("." + format.getFileExtension()).getBytes(StandardCharsets.UTF_8);
        Path matched = folders.findFile(file -> hasSaveGameId(file, extension, saveGameId));

        if (matched == null) {
            return null;
        }

        byte[] stem = getStem(matched);
        byte[] fileName = Arrays.copyOf(stem, stem.length + extension.length);

        System.arraycopy(extension, 0, fileName, stem.length, extension.length);

        Path named = folders.findFile(file -> AsciiCaseUtils.equalsIgnoreCase(getFileName(file), fileName));

        if (named == null) {
            return null;
        }

        try {
            return read(named);
        } catch (IOException | RuntimeException exception) {
            LOGGER.info("LAN SAVED GAME UNREADABLE: " + named + ": " + exception.getMessage());

            return null;
        }
    }

    /**
     * Checks whether a file ends with an extension, ignoring ASCII case, has a name stem shorter than {@value #STEM_LIMIT} bytes and holds a save
     * ID. Only the file's banner, format mark and game information section are read.
     */
    private static boolean hasSaveGameId(@NotNull Path file, byte @NotNull [] extension, int saveGameId) throws IOException {
        byte[] name = getFileName(file);
        byte[] ending = Arrays.copyOfRange(name, Math.max(0, name.length - extension.length), name.length);

        if (!AsciiCaseUtils.equalsIgnoreCase(ending, extension) || getStem(file).length >= STEM_LIMIT) {
            return false;
        }

        try (InputStream input = new BufferedInputStream(Files.newInputStream(file))) {
            return SaveGameFile.readSaveGameId(input) == saveGameId;
        }
    }

    /**
     * Returns the name stem of a file: the first {@value #NAME_LIMIT} bytes of its UTF-8 name up to their last dot, or all of them without one.
     */
    private static byte @NotNull [] getStem(@NotNull Path file) {
        byte[] name = getFileName(file);
        int length = Math.min(name.length, NAME_LIMIT);
        int end = length;

        for (int index = 0; index < length; index++) {
            if (name[index] == EXTENSION_SEPARATOR) {
                end = index;
            }
        }

        return Arrays.copyOf(name, end);
    }

    private static byte @NotNull [] getFileName(@NotNull Path file) {
        return String.valueOf(file.getFileName()).getBytes(StandardCharsets.UTF_8);
    }


    private final @NotNull Path file;
    private final @NotNull SaveGameInformation information;

    private final @NotNull MeleeGameSetup setup;
    private final MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records;

    private SavedGame(@NotNull Path file, @NotNull SaveGameInformation information,
                      @NotNull MeleeGameSetup setup, MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records) {
        this.file        = file;
        this.information = information;

        this.setup   = setup;
        this.records = records;
    }

    /**
     * @return the saved game file
     */
    public @NotNull Path getFile() {
        return this.file;
    }

    /**
     * @return the saved game's identity
     */
    public @NotNull SaveGameInformation getInformation() {
        return this.information;
    }

    /**
     * @return the lobby the saved game started from
     */
    public @NotNull MeleeGameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the saved game's options, the {@code 32} bytes its template holds
     */
    public @NotNull RoomGameOptions getOptions() {
        return RoomGameOptions.parse(this.setup.getTemplate().encode());
    }

    /**
     * @return the saved game's twelve records at its start, resolved with its seed; a new array
     */
    public MeleeGameSetup.@NotNull PlayerRecord @NotNull [] getRecords() {
        return this.records.clone();
    }
}
