package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.replay.SavedGameStart;
import org.fogofwarlabs.sc4j.scr.game.save.section.TrailerSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Map;

/**
 * A saved game of the tests that a live game starts from: the parts of a saved-game layout and a map path, held in memory.
 */
public final class InMemorySavedGameStart implements SavedGameStart {
    private final @NotNull Map<@NotNull String, byte @NotNull []> parts;
    private final @Nullable Path mapPath;

    /**
     * Creates a {@link InMemorySavedGameStart} instance without parts and without map path.
     */
    public InMemorySavedGameStart() {
        this(Map.of(), null);
    }

    /**
     * Creates a {@link InMemorySavedGameStart} instance.
     *
     * @param parts   the parts of a saved-game layout by tag
     * @param mapPath the path of the map, or {@code null} for none
     */
    public InMemorySavedGameStart(@NotNull Map<@NotNull String, byte @NotNull []> parts, @Nullable Path mapPath) {
        this.parts   = Map.copyOf(parts);
        this.mapPath = mapPath;
    }

    /**
     * Reads a part a saved-game layout added to the file. Each call decodes the part anew.
     *
     * @param tag the part's tag: four printable ASCII characters other than the reserved replay section tags and the tags of the trailer's own parts
     * @return the part's data, or {@code null} if the file has no part of the tag
     * @throws IllegalArgumentException if the text cannot tag a part of a saved game
     */
    @Override
    public byte @Nullable [] readModSection(@NotNull String tag) {
        if (!TrailerSection.isModPartTag(tag)) {
            throw Exceptions.newIllegalArgumentException("\"{0}\" cannot tag a part of a saved game.", tag);
        }

        byte[] data = this.parts.get(tag);

        return data == null ? null : data.clone();
    }

    /**
     * @return the path of the map the saved game was played on, as its banner holds it, or {@code null} if the banner holds none
     */
    @Override
    public @Nullable Path getMapPath() {
        return this.mapPath;
    }
}
