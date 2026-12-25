package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Describes the StarCraft: Remastered saved games of one kind ({@link SaveGameKind}) as a {@link GameFileFormat}. {@link SaveGameFile} reads
 * them and {@link SaveGameUtils} writes and restores them in the native file layout or the layout of a simulation extension ({@link SaveLayout}).
 * <p>
 * The four kinds share one file layout, so {@link #matches} and {@link #readSummary} accept a file of any kind; the kind names the file name
 * extension the format lists and saves.
 */
public final class ScrSaveFormat implements GameFileFormat<GameFileSummary> {
    /**
     * The name of the format for people.
     */
    public static final @NotNull String NAME = "StarCraft: Remastered saved game";

    private final @NotNull SaveGameKind kind;

    /**
     * Creates a {@link ScrSaveFormat} instance for the saved games of one kind.
     *
     * @param kind the kind whose file name extension the format lists and saves
     */
    public ScrSaveFormat(@NotNull SaveGameKind kind) {
        this.kind = kind;
    }

    /**
     * @return the kind whose file name extension the format lists and saves
     */
    public @NotNull SaveGameKind getKind() {
        return this.kind;
    }

    /**
     * @return the name of the format for people, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the file name extension of the format's files, without the dot, such as {@code snx}
     */
    @Override
    public @NotNull String getFileExtension() {
        return this.kind.getExtension().substring(1);
    }


    /**
     * Tests whether file contents start like a file of this format; the contents may still be damaged.
     *
     * @param contents the file contents
     * @return {@code true} if the contents start like a file of this format, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return SaveGameFile.isSaveFile(contents);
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
        SaveGameFile file = SaveGameFile.parse(contents);
        SaveGameDescription description = file.getDescription();
        int frame = ByteBuffer.wrap(file.getGameStructure()).order(ByteOrder.LITTLE_ENDIAN).getInt(GameStructureView.FRAME_OFFSET);

        return new GameFileSummary(description.getScenarioTitle(), (int) Math.min(Integer.toUnsignedLong(frame), Integer.MAX_VALUE),
                                   description.getPlayers().size());
    }
}
