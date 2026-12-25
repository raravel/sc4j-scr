package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

/**
 * Creates the simulation plugins, the pause rules and the saved-game layouts of the {@link ScrSimulationExtension} implementations that the jar
 * of the running mod names. They are found once per class loader, with the class loader of {@link ScrSimulationExtension}, so a mod jar in its
 * own class loader finds its own implementations.
 */
public final class ScrSimulationExtensionUtils {
    private static final @NotNull List<@NotNull ScrSimulationExtension> EXTENSIONS = ServiceLoader.load(ScrSimulationExtension.class, ScrSimulationExtension.class.getClassLoader())
                                                                                                  .stream()
                                                                                                  .map(ServiceLoader.Provider::get)
                                                                                                  .toList();

    /**
     * @return the extensions in the order of the service file
     */
    static @NotNull List<@NotNull ScrSimulationExtension> getExtensions() {
        return EXTENSIONS;
    }


    /**
     * Lets every extension create its simulation plugin of a game ({@link ScrSimulationExtension#createPlugin}). When an extension fails, the
     * plugins created before are closed in reverse extension order ({@link ScrSimulationPlugin#close()}), their close failures suppressed in the
     * extension's failure.
     *
     * @param game the game, when its SC:R system attaches
     * @return the created plugins in extension order, or {@code null} if no extension created one
     */
    public static @Nullable ScrSimulationPlugins createPlugins(@NotNull Game game) {
        List<ScrSimulationPlugin> plugins = new ArrayList<>(EXTENSIONS.size());

        try {
            for (ScrSimulationExtension extension : EXTENSIONS) {
                ScrSimulationPlugin plugin = extension.createPlugin(game);

                if (plugin != null) {
                    plugins.add(plugin);
                }
            }
        } catch (RuntimeException | Error failure) {
            for (int index = plugins.size() - 1; index >= 0; index--) {
                try {
                    plugins.get(index).close();
                } catch (RuntimeException exception) {
                    failure.addSuppressed(exception);
                }
            }

            throw failure;
        }

        return plugins.isEmpty() ? null : new ScrSimulationPlugins(game, plugins.toArray(new ScrSimulationPlugin[0]));
    }

    /**
     * Creates the pause rule of a live game: that of the first extension that creates one ({@link ScrSimulationExtension#createPauseRule}).
     *
     * @param setup the creation inputs of the game, when its session starts
     * @return the created rule, or {@code null} if no extension creates one
     */
    public static @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        for (ScrSimulationExtension extension : EXTENSIONS) {
            PauseRule rule = extension.createPauseRule(setup);

            if (rule != null) {
                return rule;
            }
        }

        return null;
    }

    /**
     * Creates the layout a running game is saved in: that of the first extension that creates one ({@link ScrSimulationExtension#createSaveLayout}),
     * otherwise the native layout.
     *
     * @param game the running game
     * @return the created layout
     */
    public static @NotNull SaveLayout createSaveLayout(@NotNull Game game) {
        for (ScrSimulationExtension extension : EXTENSIONS) {
            SaveLayout layout = extension.createSaveLayout(game);

            if (layout != null) {
                return layout;
            }
        }

        return new NativeSaveLayout();
    }

    /**
     * Finds the layout of the saved-game files with a format mark: the native layout for {@link SaveGameFile#FORMAT_MARK}, otherwise that of the
     * first extension that finds one ({@link ScrSimulationExtension#findSaveLayout}).
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if neither the native layout nor an extension has the mark
     */
    public static @Nullable SaveLayout findSaveLayout(int formatMark) {
        if (formatMark == SaveGameFile.FORMAT_MARK) {
            return new NativeSaveLayout();
        }

        for (ScrSimulationExtension extension : EXTENSIONS) {
            SaveLayout layout = extension.findSaveLayout(formatMark);

            if (layout != null) {
                return layout;
            }
        }

        return null;
    }

    /**
     * Tells whether the running mod has a simulation extension, so it runs games the SC:R mod does not run.
     *
     * @return {@code true} if the running mod names a simulation extension, {@code false} otherwise
     */
    public static boolean hasExtensions() {
        return !EXTENSIONS.isEmpty();
    }

    private ScrSimulationExtensionUtils() {
    }
}
