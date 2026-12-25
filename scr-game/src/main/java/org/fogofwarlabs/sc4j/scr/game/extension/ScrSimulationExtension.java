package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.NativePauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends running games of the SC:R mod with simulation plugins, per-game state that takes part in the simulation: it hears the frames, the
 * events and the mod commands of the game and decides at the decision points of its routines ({@link ScrSimulationPlugin}); with the rule of
 * the Pause and Resume commands of a live game ({@link #createPauseRule}), which needs no plugin; and with saved-game layouts other than the
 * native layout ({@link #createSaveLayout}, {@link #findSaveLayout}), which need no plugin either. A mod built from the SC:R mod's sources adds
 * an implementation with a public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension} of its jar; {@link ScrSimulationExtensionUtils}
 * calls the named implementations in the order of that file. The SC:R mod itself names none.
 * <p>
 * A mod with a simulation extension runs games the SC:R mod does not run, so it needs a game identity of its own, as a mod whose game extension
 * provides memory ({@link ScrGameExtension#providesMemory()}): its own LAN join version (the SC:R mod's LAN room refuses to start without one)
 * besides its own mod identity for rooms and replays.
 * <p>
 * A run of the mod tells the extensions when it opens and closes ({@link ScrRunListener}), so an extension keeps what the games of the run share
 * and gives its plugins the run's work scope.
 */
public interface ScrSimulationExtension extends ScrRunListener {
    /**
     * Creates the extension's simulation plugin of a game, once, when the game's SC:R system attaches; the plugin lives as long as the game, so
     * every new game, live, replay or loaded save, starts with a new plugin.
     * <p>
     * At this point the game offers its creation inputs ({@link Game#getSetup()}): the game data, the map, the players, the game options and the
     * scenario the map was built from ({@link GameSetup#getScenario()}; for a loaded save, the scenario built from the save; {@code null} for a
     * game without one), so an extension can return {@code null} for maps it does not handle. A live game started from a map file also offers the
     * map's MPQ archive ({@link GameSetup#getMapArchive()}), a replay played back offers the mod sections a game of the mod stored in it
     * ({@link GameSetup#readReplaySection}, {@link Game#setReplaySection}), and a game loaded from a saved game offers the saved game
     * ({@link GameSetup#getSavedGameStart()}). The map objects and units are not created, the trigger locations are not loaded and the map model
     * is not set yet.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} if the game needs none
     */
    default @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        return null;
    }

    /**
     * Creates the rule that decides the Pause and Resume commands of a live game instead of the native rule ({@link NativePauseRule}), once,
     * when the game's session starts. The rule of a simulation plugin of the game ({@link ScrSimulationPlugin#findPauseRule()}) comes first;
     * otherwise the first extension in extension order that creates a rule decides. The rule's decisions take part in the simulation
     * ({@link PauseRule}).
     *
     * @param setup the creation inputs of the game: the game data, the map, the players, the game options and, for a game started from a map
     *              file, the map's MPQ archive ({@link GameSetup#getMapArchive()})
     * @return the created rule, or {@code null} for the next extension's rule or the native rule
     */
    default @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        return null;
    }

    /**
     * Creates the layout a running game is saved in instead of the native layout ({@link NativeSaveLayout}), each time the game is saved
     * ({@link SaveGameUtils#write}); the first extension in extension order that creates a layout decides. A layout's format mark differs from
     * the native mark, and the extension finds the layout again by that mark ({@link #findSaveLayout}) so that its files load.
     *
     * @param game the running game, after the save was allowed ({@link Game#isSaveAllowed()})
     * @return the created layout, or {@code null} for the next extension's layout or the native layout
     */
    default @Nullable SaveLayout createSaveLayout(@NotNull Game game) {
        return null;
    }

    /**
     * Finds the layout of the saved-game files whose format mark is not the native mark, when a file is read ({@link SaveGameFile#parse}); the
     * first extension in extension order that finds a layout decides.
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if the extension has none
     */
    default @Nullable SaveLayout findSaveLayout(int formatMark) {
        return null;
    }
}
