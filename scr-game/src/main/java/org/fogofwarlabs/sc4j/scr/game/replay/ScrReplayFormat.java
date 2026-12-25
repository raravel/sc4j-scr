package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayWriter;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Describes the {@code .rep} replay files of StarCraft: Remastered, the SC:R mod's replay {@link GameFileFormat}: {@link ReplayFile} reads them,
 * {@link ReplayWriter} writes them (the live game's replay,
 * {@link LiveGame#writeReplay}) with the native bytes, and the replay runtime plays them back with the
 * native command dispatcher, also for the engine's playback ({@link #readPlayback}, {@link ScrReplayPlayback}) over the installed data of the
 * run. The SC:R mod records no engine replay: its replays stay the native files.
 */
public final class ScrReplayFormat implements GameFileFormat<GameFileSummary> {
    /**
     * The name of the format for people.
     */
    public static final @NotNull String NAME = "StarCraft: Remastered replay";
    /**
     * The file name extension of the format's replay files, lower case without the dot.
     */
    public static final @NotNull String FILE_EXTENSION = "rep";

    private final @Nullable GameData installed;

    /**
     * Creates a {@link ScrReplayFormat} instance.
     *
     * @param installed the installed data of the run, whose games use the run's definition ({@link GameData#setGameDefinition}) and which the playback reads, or {@code null} for a format that plays no replay back
     */
    public ScrReplayFormat(@Nullable GameData installed) {
        this.installed = installed;
    }

    /**
     * @return the name of the format for people, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the file name extension of the format's files, without the dot, {@value #FILE_EXTENSION}
     */
    @Override
    public @NotNull String getFileExtension() {
        return FILE_EXTENSION;
    }


    /**
     * Tests whether file contents start like a file of this format; the contents may still be damaged.
     *
     * @param contents the file contents
     * @return {@code true} if the contents start like a file of this format, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return ReplayFile.isReplay(contents);
    }

    /**
     * Reads the summary of a file: its map, its tick and its players.
     *
     * @param contents the file contents
     * @return the created summary
     * @throws IOException if the contents are no readable file of this format for the running mod
     */
    @Override
    public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) throws IOException {
        ReplayHeader header = ReplayFile.parse(contents).getHeader();
        int playerCount = 0;

        for (ReplayHeader.ReplayPlayer player : header.getPlayers()) {
            if (player.getType() != PlayerTypes.NONE && !player.getName().isEmpty()) {
                playerCount++;
            }
        }

        return new GameFileSummary(header.getMap(), (int) Math.min(header.getFrames(), Integer.MAX_VALUE), playerCount);
    }

    /**
     * Reads a replay for playback.
     *
     * @param contents the file contents
     * @return the created playback, or {@code null} if the format plays no games back
     * @throws IOException if the contents are no readable replay of this format for the running mod
     * @implSpec A replay session of the file over the installed data of the run ({@link ScrReplayPlayback}); none without installed data.
     */
    @Override
    public @Nullable GamePlayback readPlayback(byte @NotNull [] contents) throws IOException {
        GameData data = this.installed;

        if (data == null) {
            return null;
        }

        ReplayFile replay = ReplayFile.parse(contents);
        byte[] mapData = replay.getMapData();

        if (mapData == null) {
            throw Exceptions.newIOException("The replay holds no map.");
        }

        try {
            return new ScrReplayPlayback(replay, ChkFile.parseTolerant(mapData), data);
        } catch (UnsupportedOperationException | IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay cannot be played back: {0}", exception.getMessage());
        }
    }
}
