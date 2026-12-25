package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.save.section.TrailerSection;
import org.jetbrains.annotations.NotNull;

import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;

/**
 * Names the format mark of a saved-game file and the game parts between the pool parts and the trailer that the file holds in that layout.
 * {@link SaveGameUtils#write} writes a game in the layout a simulation extension creates for it ({@link ScrSimulationExtension#createSaveLayout})
 * or in the native layout ({@link NativeSaveLayout}); {@link SaveGameFile#parse} finds the layout of a file by its format mark.
 * <p>
 * The banner, the startup parts up to the record slot, the pool parts and the trailer keep their native form in every layout. The started game
 * takes its terrain from the native parts up to the map tile array ({@link SaveGameFile#readMapTiles}), so the game parts of a layout also start
 * with the terrain overlay, the creep recession and the map arrays in their native form.
 * <p>
 * A layout may add tagged parts of its own after the trailer's own parts ({@link #createModParts}) and reads them back at two points of a
 * load: before the pool parts ({@link #readLeadingModParts}) and after the trailer ({@link #readTrailingModParts}). The native layout adds none.
 */
public interface SaveLayout {
    /**
     * @return the plain DWORD after the banner that marks the files of this layout
     */
    int getFormatMark();

    /**
     * Creates the parts between the pool parts and the trailer, in file order.
     *
     * @return the created game parts
     */
    @NotNull List<@NotNull SaveSection> createWorldParts();

    /**
     * Creates the tagged parts the layout adds after the trailer's own parts ({@link TrailerSection#isModPartTag}). {@link SaveGameUtils#write}
     * calls it before it writes or changes anything. When it throws, the file is written without the parts and the save then fails, so the game
     * changes as on every save.
     *
     * @param context the running game
     * @return the parts by tag, in file order
     * @throws IllegalStateException if the game cannot be saved in the layout
     * @implSpec Returns no part.
     */
    default @NotNull Map<@NotNull String, byte @NotNull []> createModParts(@NotNull SaveGameContext context) {
        return Map.of();
    }

    /**
     * Reads the tagged parts of the layout into a game started from a saved game ({@link SaveGameUtils#read}), after the game structure, the
     * random state and the local relations, before the pool parts.
     *
     * @param context the started game
     * @param file    the saved game, whose parts {@link SaveGameFile#readModSection} reads
     * @throws UncheckedIOException if a part is malformed or does not fit the started game
     * @implSpec Reads nothing.
     */
    default void readLeadingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
    }

    /**
     * Reads the tagged parts of the layout into a game started from a saved game ({@link SaveGameUtils#read}), after the trailer, before the
     * completed Pylons join the provider list.
     *
     * @param context the started game
     * @param file    the saved game, whose parts {@link SaveGameFile#readModSection} reads
     * @throws UncheckedIOException if a part is malformed or does not fit the started game
     * @implSpec Reads nothing.
     */
    default void readTrailingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
    }
}
