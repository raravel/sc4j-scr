package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifies the client's options schema: options at their defaults start the client with the values of a run without options, and values
 * outside an option are refused when they are set or read from the saved values.
 */
final class ScrOptionsTest {
    /**
     * A frame rate limit above the options' range.
     */
    private static final int TOO_HIGH_FRAME_RATE_LIMIT = 5000;
    /**
     * A gamma above the options' range.
     */
    private static final int TOO_HIGH_GAMMA = 150;

    /**
     * Reads the values of the client options that the run's options set, by option name; the display's vertical sync and window mode are the
     * engine settings of the run and are left out.
     *
     * @param options the client options
     * @return the values by option name
     */
    private static @NotNull Map<String, Object> readClientValues(@NotNull ClientOptions options) {
        GraphicsSettings graphics = options.getGraphicsSettings();
        SoundSettings sound = options.getSoundSettings();
        InterfaceSettings settings = options.getInterfaceSettings();
        Map<String, Object> values = new LinkedHashMap<>();

        values.put("graphics.renderer", options.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY));
        values.put("graphics.fpsLimitEnabled", graphics.isFrameRateLimitEnabled());
        values.put("graphics.fpsLimit", graphics.getFrameRateLimit());
        values.put("graphics.smoothTurning", graphics.isSmoothTurning());
        values.put("graphics.shadowStacking", graphics.isShadowStacking());
        values.put("graphics.environmentEffects", graphics.isEnvironmentEffects());
        values.put("graphics.sdFilterMode", graphics.getSdFilterMode());
        values.put("graphics.originalAspectRatio", graphics.isOriginalAspectRatio());
        values.put("graphics.gamma", graphics.getGamma());
        values.put("graphics.hdSkin", options.getHdSkin());
        values.put("graphics.hdLighting", options.isHdLighting());

        values.put("audio.set", options.getAudioSet());
        values.put("audio.musicVolume", sound.getMusicVolume());
        values.put("audio.musicEnabled", sound.isMusicEnabled());
        values.put("audio.sfxVolume", sound.getSoundEffectsVolume());
        values.put("audio.sfxEnabled", sound.isSoundEffectsEnabled());
        values.put("audio.unitSpeech", sound.isUnitSpeech());
        values.put("audio.unitAcknowledgments", sound.isUnitAcknowledgments());
        values.put("audio.buildingSounds", sound.isBuildingSounds());
        values.put("audio.soundInBackground", sound.isSoundInBackground());
        values.put("audio.gameSubtitles", sound.isGameSubtitles());
        values.put("audio.cinematicSubtitles", sound.isCinematicSubtitles());
        values.put("audio.originalUnitVoices", sound.isOriginalUnitVoices());
        values.put("audio.originalCampaign", sound.isOriginalCampaign());

        values.put("input.mouseConfine", !options.isNoGrab());
        values.put("input.useMouseSensitivity", settings.isMouseSensitivityEnabled());
        values.put("input.mouseSensitivity", settings.getMouseSensitivity());
        values.put("input.mouseScaling", settings.isMouseScaling());
        values.put("input.hardwareCursor", settings.isHardwareCursor());
        values.put("input.keyScroll", settings.getKeyScroll());
        values.put("input.mouseScroll", settings.getMouseScroll());
        values.put("input.hotkeyProfile", options.getHotkeyProfile());
        values.put("input.hotkeys", options.getHotkeys());

        values.put("game.speed", options.getSpeedIndex());
        values.put("game.gameSpeed", options.getGameSpeed());
        values.put("game.extendedUnitLimits", options.isExtendedUnitLimits());
        values.put("game.customHotkeys", options.isCustomHotkeys());
        values.put("game.showFps", settings.isFrameRateShown());
        values.put("game.showTurnRate", settings.isTurnRateShown());
        values.put("game.gameTimer", settings.isGameTimer());
        values.put("game.tipNumber", settings.getTipNumber());
        values.put("game.showTips", settings.isTipsShown());
        values.put("game.colorCycling", settings.isColorCycling());
        values.put("game.unitPortraits", settings.getUnitPortraits());
        values.put("game.consoleSplit", settings.isConsoleSplit());
        values.put("game.showApm", settings.isActionsPerMinuteShown());
        values.put("game.apmAlert", settings.isActionsPerMinuteAlertEnabled());
        values.put("game.apmAlertValue", settings.getActionsPerMinuteAlertThreshold());
        values.put("game.apmAlertColor", settings.isActionsPerMinuteAlertColorEnabled());
        values.put("game.apmAlertSound", settings.isActionsPerMinuteAlertSoundEnabled());

        values.put("logging.level", options.getLogLevel());
        values.put("logging.file", options.isLogFileEnabled());
        values.put("paths.data", options.getGameDirectory());
        values.put("maps.compatibility", options.isMapCompatibility());

        return values;
    }

    @Test
    void options_at_their_defaults_start_the_client_as_a_run_without_options() throws SettingValuesException {
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        OptionStore store = new OptionStore(SettingValues.ofDefaults(ScrOptions.SCHEMA), SettingValues.ofDefaults(EngineSettings.SCHEMA));

        ClientOptions withoutOptions = ClientLaunchScenario.createOptions(layout, null);
        ClientOptions atDefaults = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(readClientValues(withoutOptions), readClientValues(atDefaults));
    }

    @Test
    void options_refuse_a_value_that_does_not_fit() {
        SettingValues options = OptionStore.createDefaults().getOptions();

        Assertions.assertThrows(IllegalArgumentException.class, () -> options.set(ScrOptions.FRAME_RATE_LIMIT, TOO_HIGH_FRAME_RATE_LIMIT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> options.set(ScrOptions.GAMMA, TOO_HIGH_GAMMA));
        Assertions.assertThrows(IllegalArgumentException.class, () -> options.set(ScrOptions.HD_SKIN, "hd"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> options.set(SettingKey.of("graphics.smoothTurning", Integer.class), 1));
        Assertions.assertEquals(0, options.getChangeCount(), "a refused value is not kept");
    }

    @Test
    void options_refuse_invalid_saved_values() {
        List<Map<String, Object>> invalid = List.of(Map.of("graphics.fpsLimit", 5000L), Map.of("audio.set", "hd"),
                                                    Map.of("audio.musicVolume", 101L), Map.of("audio.sfxEnabled", 1L),
                                                    Map.of("graphics.gamma", 150L), Map.of("graphics.smoothTurning", "no"),
                                                    Map.of("paths.data", 3L), Map.of("paths.data", " "), Map.of("game.speed", "x3"),
                                                    Map.of("input.hotkeys", Map.of("664", "q")));

        for (Map<String, Object> saved : invalid) {
            Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(ScrOptions.SCHEMA, saved), saved.toString());
        }
    }
}
