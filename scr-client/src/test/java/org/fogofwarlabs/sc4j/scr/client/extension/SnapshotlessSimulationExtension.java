package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

/**
 * A simulation extension of the tests, named by the service file of the tests, whose plugin changes nothing and has no snapshot form: while a
 * thread runs with it ({@link #run}) every game the thread creates has the plugin and cannot snapshot. Otherwise it creates no plugin.
 */
public final class SnapshotlessSimulationExtension implements ScrSimulationExtension {
    /**
     * Whether the current thread runs with the extension's plugin.
     */
    private static final @NotNull ThreadLocal<@NotNull Boolean> RUNNING = ThreadLocal.withInitial(() -> false);

    /**
     * Runs an action with this extension's plugin in every game the current thread creates.
     *
     * @param action the action
     * @throws Throwable if the action fails
     */
    public static void run(@NotNull Executable action) throws Throwable {
        RUNNING.set(true);

        try {
            action.execute();
        } finally {
            RUNNING.remove();
        }
    }

    /**
     * Creates a {@link SnapshotlessSimulationExtension} instance.
     */
    public SnapshotlessSimulationExtension() {
    }

    /**
     * Creates the extension's simulation plugin of a game, once, when the game's SC:R system attaches; the plugin lives as long as the game, so
     * every new game, live, replay or loaded save, starts with a new plugin.
     * <p>
     * At this point the game offers its creation inputs ({@link Game#getSetup()}): the game data, the map, the players, the game options and the
     * scenario the map was built from ({@link GameSetup#getScenario()}; for a loaded save, the scenario
     * built from the save; {@code null} for a game without one), so an extension can return {@code null} for maps it does not handle. A live game
     * started from a map file also offers the map's MPQ archive ({@link GameSetup#getMapArchive()}), a
     * replay played back offers the mod sections a game of the mod stored in it
     * ({@link GameSetup#readReplaySection}, {@link Game#setReplaySection}), and a game loaded from a saved
     * game offers the saved game ({@link GameSetup#getSavedGameStart()}). The map objects and units are not
     * created, the trigger locations are not loaded and the map model is not set yet.
     * <p>
     * Creates a plugin only while the current thread runs with the extension ({@link #run}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not run with the extension
     */
    @Override
    public @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        if (!RUNNING.get()) {
            return null;
        }

        return new ScrSimulationPlugin() {
        };
    }
}
