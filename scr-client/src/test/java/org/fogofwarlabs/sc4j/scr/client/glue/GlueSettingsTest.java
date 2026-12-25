package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.OptionStore;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the menu choices of a run: options and engine settings are read and written through their typed keys, a chosen value the option
 * held already is applied again, an option without a value shows the value the client runs with, a refused value is not kept, the create
 * screen's values read {@link GlueSettings#NONE} until chosen, and the text language is the mod's run setting, present only in a run with the
 * mod's settings.
 */
final class GlueSettingsTest {
    /**
     * A frame rate limit above the options' range.
     */
    private static final int TOO_HIGH_FRAME_RATE_LIMIT = 5000;
    /**
     * The mouse sensitivity the client runs with before one is chosen.
     */
    private static final int SYSTEM_MOUSE_SENSITIVITY = 12;
    private static final int CHOSEN_MOUSE_SENSITIVITY = 30;
    private static final int CHOSEN_GAME_SPEED = 4;

    /**
     * The latency the settings give outside a game.
     */
    private static final int NO_LATENCY = -1;

    private static final @NotNull String CHOSEN_LOCALE = "koKR";
    private static final @NotNull String UNKNOWN_LOCALE = "xxXX";

    @Test
    void set_option_should_keep_options_and_engine_settings_in_their_values() {
        OptionStore store = OptionStore.createDefaults();
        GlueSettings settings = new GlueSettings(store);

        settings.setOption(ScrOptions.SHOW_FRAME_RATE, true);
        settings.setOption(EngineSettings.VSYNC, "on");

        Assertions.assertTrue(store.getOptions().get(ScrOptions.SHOW_FRAME_RATE));
        Assertions.assertEquals("on", store.getEngineSettings().get(EngineSettings.VSYNC));
        Assertions.assertEquals(Boolean.TRUE, settings.findOption(ScrOptions.SHOW_FRAME_RATE));
        Assertions.assertEquals("on", settings.findOption(EngineSettings.VSYNC));
    }

    @Test
    void set_option_should_apply_a_value_the_option_held_already() {
        OptionStore store = OptionStore.createDefaults();
        GlueSettings settings = new GlueSettings(store);
        List<SettingKey<?>> changed = new ArrayList<>();
        List<SettingKey<?>> applied = new ArrayList<>();

        store.getOptions().addListener(changed::add);
        store.getEngineSettings().addListener(changed::add);
        settings.setApplication(applied::add);

        settings.setOption(ScrOptions.MOUSE_CONFINE, false);
        settings.setOption(ScrOptions.MOUSE_CONFINE, false);
        settings.setOption(EngineSettings.WINDOW_MODE, store.getEngineSettings().get(EngineSettings.WINDOW_MODE));

        Assertions.assertEquals(List.of(ScrOptions.MOUSE_CONFINE), changed);
        Assertions.assertEquals(List.of(ScrOptions.MOUSE_CONFINE, EngineSettings.WINDOW_MODE), applied);
    }

    @Test
    void set_option_should_not_keep_a_refused_value() {
        OptionStore store = OptionStore.createDefaults();
        GlueSettings settings = new GlueSettings(store);
        Integer defaultLimit = settings.getDefinition(ScrOptions.FRAME_RATE_LIMIT).getDefaultValue();

        settings.setOption(ScrOptions.FRAME_RATE_LIMIT, TOO_HIGH_FRAME_RATE_LIMIT);

        Assertions.assertEquals(defaultLimit, settings.findOption(ScrOptions.FRAME_RATE_LIMIT));
        Assertions.assertEquals(0, store.getOptions().getChangeCount());
    }

    @Test
    void set_option_should_pass_on_a_failure_of_the_client_applying_the_value() {
        OptionStore store = OptionStore.createDefaults();
        GlueSettings settings = new GlueSettings(store);

        store.getOptions().addListener(key -> {
            throw Exceptions.newIllegalArgumentException("The client cannot apply {0}.", key);
        });

        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.setOption(ScrOptions.SHOW_FRAME_RATE, true));
        Assertions.assertTrue(store.getOptions().get(ScrOptions.SHOW_FRAME_RATE), "the value is kept before the client applies it");
    }

    @Test
    void set_option_should_refuse_an_unknown_key() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.setOption(SettingKey.of("game.unknown", Boolean.class), true));
        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.setOption(SettingKey.of("game.showFps", Integer.class), 1));
    }

    @Test
    void find_option_should_refuse_an_unknown_key() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.findOption(SettingKey.of("game.unknown", Boolean.class)));
    }

    @Test
    void find_option_should_show_the_unchosen_value_until_one_is_chosen() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertNull(settings.findOption(ScrOptions.MOUSE_SENSITIVITY));

        settings.setUnchosenValue(ScrOptions.MOUSE_SENSITIVITY, () -> SYSTEM_MOUSE_SENSITIVITY);

        Assertions.assertEquals(SYSTEM_MOUSE_SENSITIVITY, settings.findOption(ScrOptions.MOUSE_SENSITIVITY));

        settings.setOption(ScrOptions.MOUSE_SENSITIVITY, CHOSEN_MOUSE_SENSITIVITY);

        Assertions.assertEquals(CHOSEN_MOUSE_SENSITIVITY, settings.findOption(ScrOptions.MOUSE_SENSITIVITY));
    }

    @Test
    void get_create_game_value_should_read_none_until_a_value_is_chosen() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertEquals(GlueSettings.NONE, settings.getCreateGameValue(ScrOptions.CREATE_GAME_SPEED));

        settings.setOption(ScrOptions.CREATE_GAME_SPEED, CHOSEN_GAME_SPEED);

        Assertions.assertEquals(CHOSEN_GAME_SPEED, settings.getCreateGameValue(ScrOptions.CREATE_GAME_SPEED));
    }

    @Test
    void is_option_enabled_should_follow_the_availability_test() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertTrue(settings.isOptionEnabled(ScrOptions.GAME_SPEED));

        settings.setAvailability(key -> !key.equals(ScrOptions.GAME_SPEED));

        Assertions.assertFalse(settings.isOptionEnabled(ScrOptions.GAME_SPEED));
        Assertions.assertTrue(settings.isOptionEnabled(ScrOptions.MOUSE_CONFINE));
    }

    @Test
    void has_option_should_tell_whether_the_options_or_engine_settings_hold_the_key() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertTrue(settings.hasOption(ScrOptions.GAME_SPEED));
        Assertions.assertTrue(settings.hasOption(EngineSettings.VSYNC));
        Assertions.assertFalse(settings.hasOption(ScrMod.LOCALE_KEY), "a run without the mod's settings has no text language");
    }

    @Test
    void set_option_should_keep_the_text_language_in_the_run_settings() throws IOException, ManifestException, SettingValuesException {
        SettingDefinition<String> definition = ScrModTestResources.readManifest().getSettings().findDefinition(ScrMod.LOCALE_KEY);

        Assertions.assertNotNull(definition);

        SettingValues runSettings = SettingValues.ofDefaults(SettingsSchema.of(List.of(definition)));
        GlueSettings settings = new GlueSettings(OptionStore.createDefaults(runSettings));

        Assertions.assertTrue(settings.hasOption(ScrMod.LOCALE_KEY));

        settings.setOption(ScrMod.LOCALE_KEY, CHOSEN_LOCALE);
        settings.setOption(ScrMod.LOCALE_KEY, UNKNOWN_LOCALE);

        Assertions.assertEquals(CHOSEN_LOCALE, runSettings.get(ScrMod.LOCALE_KEY));
        Assertions.assertEquals(CHOSEN_LOCALE, settings.findOption(ScrMod.LOCALE_KEY));
        Assertions.assertEquals(1, runSettings.getChangeCount(), "the changed run setting is saved");
    }

    @Test
    void get_latency_should_read_no_latency_outside_a_game() {
        GlueSettings settings = GlueSettings.createInMemory();

        Assertions.assertEquals(NO_LATENCY, settings.getLatency());
    }
}
