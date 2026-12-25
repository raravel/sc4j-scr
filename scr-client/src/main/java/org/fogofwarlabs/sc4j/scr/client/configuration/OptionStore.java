package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * Keeps the values the client's option pages and menus choose in the run: the client's options ({@link ScrOptions}) and the run's engine
 * settings, which hold the display's vertical sync ({@link EngineSettings#VSYNC}) and window mode ({@link EngineSettings#WINDOW_MODE}). The
 * engine saves the changed values of a run after the client's frame and at the end of the run; the default options of a store of defaults
 * ({@link #createDefaults()}) are kept for the run only.
 */
public final class OptionStore {
    /**
     * Creates an {@link OptionStore} instance of the default options and engine settings, which nothing saves.
     *
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults() {
        return createDefaults(createDefaultValues(EngineSettings.SCHEMA));
    }

    /**
     * Creates an {@link OptionStore} instance of the default options, which nothing saves, and given engine settings.
     *
     * @param engineSettings the engine settings
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults(@NotNull SettingValues engineSettings) {
        return new OptionStore(createDefaultValues(ScrOptions.SCHEMA), engineSettings);
    }

    /**
     * Returns the engine setting's choice of a window mode of the client.
     *
     * @param windowMode the window mode, {@link GraphicsSettings#WINDOWED} to {@link GraphicsSettings#FULLSCREEN}; a value outside is clamped
     * @return the choice of {@link EngineSettings#WINDOW_MODE}
     */
    public static @NotNull String toWindowModeChoice(int windowMode) {
        List<String> modes = EngineSettings.WINDOW_MODE_OPTIONS;

        return modes.get(Math.clamp(windowMode, 0, modes.size() - 1));
    }

    private static @NotNull SettingValues createDefaultValues(@NotNull SettingsSchema schema) {
        try {
            return SettingValues.ofDefaults(schema);
        } catch (SettingValuesException exception) {
            throw Exceptions.newIllegalStateException(exception, "The defaults fail their checks.");
        }
    }


    private final @NotNull SettingValues options;
    private final @NotNull SettingValues engineSettings;

    /**
     * Creates an {@link OptionStore} instance.
     *
     * @param options        the run's options, of {@link ScrOptions#SCHEMA}
     * @param engineSettings the run's engine settings
     */
    public OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings) {
        this.options        = options;
        this.engineSettings = engineSettings;
    }

    /**
     * @return the run's options, of {@link ScrOptions#SCHEMA}
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the run's engine settings
     */
    public @NotNull SettingValues getEngineSettings() {
        return this.engineSettings;
    }

    /**
     * @return the client's vertical sync of the engine setting's choice
     */
    public GraphicsSettings.@NotNull Vsync getVsync() {
        return GraphicsSettings.Vsync.valueOf(this.engineSettings.get(EngineSettings.VSYNC).toUpperCase(Locale.ROOT));
    }

    /**
     * Returns the client's window mode of the engine setting's choice: {@link GraphicsSettings#WINDOWED},
     * {@link GraphicsSettings#WINDOWED_FULLSCREEN} or {@link GraphicsSettings#FULLSCREEN}.
     *
     * @return the window mode
     */
    public int getWindowMode() {
        return Math.max(GraphicsSettings.WINDOWED, EngineSettings.WINDOW_MODE_OPTIONS.indexOf(this.engineSettings.get(EngineSettings.WINDOW_MODE)));
    }
}
