package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.FileMapReceiver;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.MapExchange;
import org.fogofwarlabs.sc4j.net.transfer.FileTransferSource;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrDataExtensionUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Gives an SC:R game room the maps of this machine: the files of the SC4J map folders, a received map saved in their download folder under
 * the map's file name. A map is named by its file name, its size and the digest of its contents ({@link MapReference}); a file of the map
 * folders is a copy of the map when it has the size and the digest, whatever its name, and a file of another size is not read. A map file is an
 * archive with its scenario {@value ChkFile#ARCHIVE_ENTRY}, or a raw scenario file of the extension {@value #RAW_SCENARIO_EXTENSION}.
 * <p>
 * A map is never held in memory as a whole: the host sends it from its file, a joiner receives it into a file of up to the largest map length
 * and keeps it once its scenario parses, file digests are read in blocks, and a scenario is read from the archive file.
 * <p>
 * The room calls it on the thread that polls the room; it is not thread-safe.
 */
public final class ScrLobbyMaps implements LobbyMaps {
    /**
     * The file name extension of a raw scenario file.
     */
    public static final @NotNull String RAW_SCENARIO_EXTENSION = ".chk";

    /**
     * Creates the reference of a map file: its file name, its size and the digest of its contents, read in blocks.
     *
     * @param file the map file
     * @return the created {@link MapReference} instance
     * @throws IOException if the file cannot be read
     */
    public static @NotNull MapReference createReference(@NotNull Path file) throws IOException {
        return MapReference.create(file.getFileName().toString(), file);
    }

    /**
     * Reads the scenario of a map file: the archive's {@value ChkFile#ARCHIVE_ENTRY}, read from the archive file, or the contents of a raw
     * scenario file.
     *
     * @param fileName the map's file name, which tells a raw scenario file
     * @param file     the map file
     * @return the scenario bytes
     * @throws IOException if the file cannot be read, a raw scenario file exceeds {@link ScrDataExtensionUtils#getMaximumScenarioSize()}, or the file is no map archive with a scenario
     */
    public static byte @NotNull [] readScenarioData(@NotNull String fileName, @NotNull Path file) throws IOException {
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(RAW_SCENARIO_EXTENSION)) {
            return MpqArchive.readArchivedFile(file, ChkFile.ARCHIVE_ENTRY);
        }

        long size = Files.size(file);

        if (size > ScrDataExtensionUtils.getMaximumScenarioSize()) {
            throw Exceptions.newIOException("The scenario size {0} exceeds the map list limit: {1}", size, fileName);
        }

        return Files.readAllBytes(file);
    }

    /**
     * Checks a received map file before it is kept: its scenario must parse.
     */
    private static void checkScenario(@NotNull MapReference map, @NotNull Path file) throws IOException {
        ChkFile.parseTolerant(readScenarioData(map.getName(), file));
    }


    private final @NotNull FolderLobbyMaps files;

    /**
     * Creates a {@link ScrLobbyMaps} instance.
     *
     * @param folders          the map folders: the folders a map is searched in, and the download folder a received map is saved in
     * @param maximumMapLength the longest map a joiner receives, in bytes; {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH} by default
     */
    public ScrLobbyMaps(@NotNull MapFolders folders, long maximumMapLength) {
        this.files = new FolderLobbyMaps(folders, "", maximumMapLength, ScrLobbyMaps::checkScenario);
    }

    /**
     * @return the longest map a joiner receives, in bytes
     */
    public long getMaximumMapLength() {
        return this.files.getMaximumMapLength();
    }

    /**
     * Checks whether this machine has a map.
     * <p>
     * A file of the map folders has the map when it has the reference's size and its contents have the reference's digest; the name is not
     * compared.
     *
     * @param map the map reference
     * @return {@code true} if this machine has the reference's map, {@code false} otherwise
     */
    @Override
    public boolean hasMap(@NotNull MapReference map) {
        return this.files.hasMap(map);
    }

    /**
     * Opens the file contents of a map for the members that miss it ({@link MapExchange}). The lobby reads them while it offers the map and
     * closes the source when the offer ends. The contents must have the reference's size and digest; a member's download of other contents
     * fails.
     *
     * @param map the map reference
     * @return the source of the contents of the reference's map, or {@code null} if this machine cannot send it
     * @throws IOException if the map cannot be opened
     */
    @Override
    public @Nullable FileTransferSource openMap(@NotNull MapReference map) throws IOException {
        return this.files.openMap(map);
    }

    /**
     * Creates the receiver a room guest receives a missing map into ({@link MapExchange}). The receiver sets how large a map it takes, holds the
     * bytes received so far, and keeps the map once its download is complete and matches the reference's size and digest.
     *
     * @param map the map reference
     * @return the created {@link FileMapReceiver} instance
     * @throws IOException if the receiver cannot be created
     */
    @Override
    public @NotNull FileMapReceiver createReceiver(@NotNull MapReference map) throws IOException {
        return this.files.createReceiver(map);
    }

    /**
     * Finds the file of a map this machine has ({@link FolderLobbyMaps#findFile}): a file of another size than the reference's is not read, and
     * a file's digest is read again only when its size or modification time changed.
     *
     * @param map the map reference
     * @return the first file of the map folders with the reference's size and digest, or {@code null} if no folder holds one
     */
    public @Nullable Path findFile(@NotNull MapReference map) {
        return this.files.findFile(map);
    }

    /**
     * Reads the scenario of a map this machine has ({@link #readScenarioData(String, Path)}).
     *
     * @param map the map reference
     * @return the scenario bytes
     * @throws IOException if this machine does not have the map, or its file is no map archive with a scenario
     */
    public byte @NotNull [] readScenarioData(@NotNull MapReference map) throws IOException {
        Path file = this.findFile(map);

        if (file == null) {
            throw Exceptions.newIOException("This machine does not have the map {0}.", map.getName());
        }

        return readScenarioData(map.getName(), file);
    }
}
