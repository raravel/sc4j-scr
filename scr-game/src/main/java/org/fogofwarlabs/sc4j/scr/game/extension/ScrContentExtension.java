package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Extends the game data of the SC:R mod: the installed data once it is loaded, and each game's own tables once the game is created. A mod
 * built from the SC:R mod's sources adds an implementation with a public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.game.extension.ScrContentExtension} of its jar; {@link ScrContentExtensionUtils} calls
 * the named implementations in the order of that file. The SC:R mod itself names none.
 */
public interface ScrContentExtension {
    /**
     * Extends the installed data right after it is loaded, before any game is made from it: unit types, graphics and interface art added
     * through {@link GameData#getAddedUnitTypes()} and {@link GameData#getAddedGraphics()} belong here, so every game, replay and screen of
     * the session sees them.
     *
     * @param installed the installed data
     * @throws IOException if a file the extension reads cannot be read
     */
    default void extendInstalledData(@NotNull GameData installed) throws IOException {
    }

    /**
     * Extends a game's own tables right after the game is created over its copy of the installed tables, before a Use Map Settings map
     * writes its unit, upgrade and technology settings; such a map's own values replace the values written here. Every game passes here: a
     * live game, a replay and the game a saved game is loaded into. The values written here also hold for the data a saved game does not
     * hold, such as the sightless mark of a unit type ({@link ScrUnitTypeView#setSightless}).
     *
     * @param game the game's own data
     */
    default void extendGameData(@NotNull GameData game) {
    }
}
