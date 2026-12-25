package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Verifies the option store of a run: a store of defaults holds no saved values, also over the run's engine settings, chosen values are changes
 * the engine saves and read back from their saved form, and the display's vertical sync and window mode map between the engine settings'
 * choices and the client's values.
 */
final class OptionStoreTest {
    private static final int WRITTEN_FRAME_RATE_LIMIT = 240;
    private static final int WRITTEN_TIP_NUMBER = 101;
    private static final int WRITTEN_SOUND_EFFECTS_VOLUME = 35;
    private static final int WRITTEN_GAME_SPEED = 6;
    private static final int WRITTEN_GAME_TYPE = 3;
    /**
     * The values the change test sets: eleven options and two engine settings.
     */
    private static final int CHANGED_VALUE_COUNT = 13;

    /**
     * A window mode past the last choice, {@link GraphicsSettings#FULLSCREEN}.
     */
    private static final int WINDOW_MODE_PAST_THE_CHOICES = 7;

    @Test
    void create_defaults_should_hold_the_defaults_without_saved_values() {
        OptionStore store = OptionStore.createDefaults();

        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
        Assertions.assertTrue(store.getEngineSettings().toSavedValues().isEmpty());
        Assertions.assertEquals(ClientOptions.DEFAULT_GAME_SPEED, store.getOptions().get(ScrOptions.GAME_SPEED));
        Assertions.assertEquals(GraphicsSettings.Vsync.OFF, store.getVsync());
        Assertions.assertEquals(GraphicsSettings.WINDOWED, store.getWindowMode());
    }

    @Test
    void create_defaults_should_keep_the_given_engine_settings() {
        SettingValues engineSettings = OptionStore.createDefaults().getEngineSettings();

        engineSettings.set(EngineSettings.WINDOW_MODE, "fullscreen");

        OptionStore store = OptionStore.createDefaults(engineSettings);

        Assertions.assertSame(engineSettings, store.getEngineSettings());
        Assertions.assertEquals(GraphicsSettings.FULLSCREEN, store.getWindowMode());
        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
    }

    @Test
    void options_keep_chosen_values_as_changes_of_the_run() throws SettingValuesException {
        OptionStore store = OptionStore.createDefaults();
        SettingValues options = store.getOptions();

        options.set(ScrOptions.CREATE_GAME_TYPE, WRITTEN_GAME_TYPE);
        options.set(ScrOptions.CREATE_GAME_SPEED, WRITTEN_GAME_SPEED);
        options.set(ScrOptions.RENDERER, GraphicsChoice.SD);
        options.set(ScrOptions.HD_LIGHTING, false);
        options.set(ScrOptions.FRAME_RATE_LIMIT, WRITTEN_FRAME_RATE_LIMIT);
        options.set(ScrOptions.GAME_SPEED, WRITTEN_GAME_SPEED);
        options.set(ScrOptions.TIP_NUMBER, WRITTEN_TIP_NUMBER);
        options.set(ScrOptions.CONSOLE_SPLIT, false);
        options.set(ScrOptions.AUDIO_SET, SoundPathResolver.AudioSet.CLASSIC);
        options.set(ScrOptions.SOUND_EFFECTS_VOLUME, WRITTEN_SOUND_EFFECTS_VOLUME);
        options.set(ScrOptions.MUSIC_ENABLED, false);
        store.getEngineSettings().set(EngineSettings.VSYNC, "adaptive");
        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, OptionStore.toWindowModeChoice(GraphicsSettings.WINDOWED_FULLSCREEN));

        Assertions.assertEquals(CHANGED_VALUE_COUNT, options.getChangeCount() + store.getEngineSettings().getChangeCount(),
                                "every kept value is a change the engine saves");

        SettingValues saved = SettingValues.resolve(ScrOptions.SCHEMA, options.toSavedValues());

        Assertions.assertEquals(WRITTEN_GAME_TYPE, saved.get(ScrOptions.CREATE_GAME_TYPE));
        Assertions.assertEquals(WRITTEN_GAME_SPEED, saved.get(ScrOptions.CREATE_GAME_SPEED));
        Assertions.assertEquals(GraphicsChoice.SD, saved.get(ScrOptions.RENDERER));
        Assertions.assertFalse(saved.get(ScrOptions.HD_LIGHTING));
        Assertions.assertEquals(WRITTEN_FRAME_RATE_LIMIT, saved.get(ScrOptions.FRAME_RATE_LIMIT));
        Assertions.assertEquals(WRITTEN_GAME_SPEED, saved.get(ScrOptions.GAME_SPEED));
        Assertions.assertEquals(WRITTEN_TIP_NUMBER, saved.get(ScrOptions.TIP_NUMBER));
        Assertions.assertFalse(saved.get(ScrOptions.CONSOLE_SPLIT));
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, saved.get(ScrOptions.AUDIO_SET));
        Assertions.assertEquals(WRITTEN_SOUND_EFFECTS_VOLUME, saved.get(ScrOptions.SOUND_EFFECTS_VOLUME));
        Assertions.assertFalse(saved.get(ScrOptions.MUSIC_ENABLED));
        Assertions.assertEquals(Map.of(EngineSettings.VSYNC.getName(), "adaptive", EngineSettings.WINDOW_MODE.getName(), "borderless"),
                                store.getEngineSettings().toSavedValues());
    }

    @Test
    void get_vsync_and_get_window_mode_should_read_the_engine_choices() {
        OptionStore store = OptionStore.createDefaults();
        SettingValues engineSettings = store.getEngineSettings();

        engineSettings.set(EngineSettings.VSYNC, "adaptive");
        engineSettings.set(EngineSettings.WINDOW_MODE, "borderless");

        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, store.getVsync());
        Assertions.assertEquals(GraphicsSettings.WINDOWED_FULLSCREEN, store.getWindowMode());

        engineSettings.set(EngineSettings.VSYNC, "on");
        engineSettings.set(EngineSettings.WINDOW_MODE, "fullscreen");

        Assertions.assertEquals(GraphicsSettings.Vsync.ON, store.getVsync());
        Assertions.assertEquals(GraphicsSettings.FULLSCREEN, store.getWindowMode());
    }

    @Test
    void to_window_mode_choice_should_clamp_a_mode_outside_the_choices() {
        Assertions.assertEquals("borderless", OptionStore.toWindowModeChoice(GraphicsSettings.WINDOWED_FULLSCREEN));
        Assertions.assertEquals("fullscreen", OptionStore.toWindowModeChoice(WINDOW_MODE_PAST_THE_CHOICES));
        Assertions.assertEquals("windowed", OptionStore.toWindowModeChoice(-WINDOW_MODE_PAST_THE_CHOICES));
    }
}
