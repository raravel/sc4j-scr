package org.fogofwarlabs.sc4j.scr.data.format.replay;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Represents the saved game a live game starts from ({@link ReplayFile#markSavedGameStart}): the parts a saved-game layout added to the file and
 * the path of the map the saved game was played on.
 */
public interface SavedGameStart {
    /**
     * Reads a part a saved-game layout added to the file. Each call decodes the part anew.
     *
     * @param tag the part's tag: four printable ASCII characters other than the reserved replay section tags and the tags of the trailer's own parts
     * @return the part's data, or {@code null} if the file has no part of the tag
     * @throws IOException              if the part is malformed
     * @throws IllegalArgumentException if the text cannot tag a part of a saved game
     */
    byte @Nullable [] readModSection(@NotNull String tag) throws IOException;

    /**
     * @return the path of the map the saved game was played on, as its banner holds it, or {@code null} if the banner holds none
     */
    @Nullable Path getMapPath();
}
