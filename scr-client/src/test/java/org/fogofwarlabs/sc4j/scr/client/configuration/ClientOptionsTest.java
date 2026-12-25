package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Verifies the launch options schema and the rules between launch options, the replay camera, audio set, renderer and seek options, the
 * startup tips and the end of hidden runs, the LAN start of a melee or Use Map Settings game, and file paths under the mod's storage folder;
 * and the run's options with synthetic saved values: the client starts with the values the options hold, applies the options changed later in
 * the run, and launch options override the options for the run.
 */
final class ClientOptionsTest {
    private static final int SMOKE_FRAME_LIMIT = 120;

    /**
     * The speed index of {@code x2}.
     */
    private static final int DOUBLE_SPEED_INDEX = 3;
    /**
     * The neutral gamma, the default of the Video options.
     */
    private static final int NEUTRAL_GAMMA = 100;
    /**
     * A gamma inside the options' range, other than the default.
     */
    private static final int BRIGHT_GAMMA = 125;

    /**
     * The hotkey actions the hotkey tests bind: Move, Stop and Train SCV.
     */
    private static final int MOVE = 664;
    private static final int STOP = 665;
    private static final int TRAIN_SCV = 592;

    private static final @NotNull Map<String, Object> SAVED_OPTIONS = Map.of(
            "graphics.renderer", "hd2",
            "graphics.fpsLimitEnabled", true,
            "graphics.fpsLimit", 144L,
            "graphics.hdSkin", "carbot",
            "graphics.hdLighting", false,
            "audio.set", "classic",
            "input.mouseConfine", false,
            "game.speed", "x2",
            "maps.compatibility", true
    );

    /**
     * A data folder that is not a path: it holds a NUL character.
     */
    private static final @NotNull String NOT_A_PATH = "games\0SC";

    private static final int CHANGED_SOUND_EFFECTS_VOLUME = 35;
    private static final int CHANGED_GAME_SPEED = 6;

    /**
     * The native frame limit of a game, the manifest's engine default.
     */
    private static final int GAME_FRAME_LIMIT = 300;
    /**
     * The frame rate limit of {@code --max-fps 60}.
     */
    private static final int RUN_FRAME_RATE_LIMIT = 60;

    @Test
    void create_should_inspect_map_only_with_inspect_map_or_focus_unit() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--inspect-map").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0").isInspectMap());
    }

    @Test
    void create_should_reject_hidden_window_without_positive_frame_limit() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--hidden"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames", "-1"));
    }

    @Test
    void create_should_run_a_hidden_window_with_an_input_script_without_a_frame_limit() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--ums", "b.scx", "--hidden", "--input-script", "steps.txt");

        Assertions.assertTrue(options.isHidden());
        Assertions.assertEquals(0, options.getFrameLimit(), "the game's end and the score screen end the run, not a frame count");
    }

    @Test
    void create_should_give_a_hidden_window_its_content_scale() throws SettingValuesException {
        Assertions.assertEquals(1, ClientLaunchScenario.createOptions("--hidden", "--frames", "3").getContentScale());
        Assertions.assertEquals(2, ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "2").getContentScale());
        Assertions.assertEquals(1.5f, ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "1.5").getContentScale());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--content-scale", "2"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "0"));
    }

    @Test
    void create_should_turn_the_startup_tips_off_for_a_hidden_run_and_read_no_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("game.showTips", true, "game.tipNumber", 7L));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep").getInterfaceSettings().isTipsShown());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--hidden", "--frames", "3").getInterfaceSettings().isTipsShown());

        ClientOptions hidden = ClientLaunchScenario.createOptions(layout, store, "--hidden", "--frames", "3");

        Assertions.assertFalse(hidden.getInterfaceSettings().isTipsShown());
        Assertions.assertEquals(0, hidden.getInterfaceSettings().getTipNumber());
        Assertions.assertNotSame(store, hidden.getOptionStore(), "a hidden run keeps the menus' choices for the run only");
        Assertions.assertEquals(7, ClientLaunchScenario.createOptions(layout, store).getInterfaceSettings().getTipNumber());
    }

    @Test
    void create_should_accept_bounded_replay_capture_with_spaces_in_paths() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--data", "game data", "--replay", "recordings/test game.rep",
                                                                   "--hidden", "--frames", "3",
                                                                   "--screenshot", "test output/frame.png", "--focus-unit", "14");

        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("game data"), options.getGameDirectory());
        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("recordings/test game.rep"), options.getReplayPath());
        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("test output/frame.png"), options.getScreenshotPath());
        Assertions.assertEquals(3, options.getFrameLimit());
        Assertions.assertEquals(14, options.getFocusUnit());
        Assertions.assertTrue(options.isHidden());
    }

    @Test
    void create_should_accept_smoke_invocation_and_reject_invalid_arguments() throws SettingValuesException {
        Assertions.assertEquals(SMOKE_FRAME_LIMIT, ClientLaunchScenario.createOptions("--smoke").getFrameLimit());
        Assertions.assertEquals(SMOKE_FRAME_LIMIT, ClientLaunchScenario.createOptions("--smoke", "--hidden").getFrameLimit());
        Assertions.assertEquals(3, ClientLaunchScenario.createOptions("--smoke", "--frames", "3").getFrameLimit());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("smoke"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unknown"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "0"));
    }

    @Test
    void create_should_bound_unit_frame_and_mirror_unit_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "14",
                                                                   "--unit-frame", "17", "--mirror-unit", "--hidden", "--frames", "3");

        Assertions.assertEquals(17, options.getUnitFrame());
        Assertions.assertTrue(options.isMirrorUnit());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getUnitFrame());
        Assertions.assertFalse(ClientLaunchScenario.createOptions().isMirrorUnit());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--mirror-unit"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame"));
    }

    @Test
    void create_should_bound_isolated_image_preview_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                   "--image-animation", "255", "--image-steps", "10000");

        Assertions.assertEquals(255, options.getImageAnimation());
        Assertions.assertEquals(10000, options.getImageSteps());
        Assertions.assertEquals(-1, ClientLaunchScenario.createOptions().getImageAnimation());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "256"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "10001"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--mirror-unit"));
    }

    @Test
    void create_should_bound_preview_steps_independently_of_frame_limit() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "12", "--frames", "3");

        Assertions.assertEquals(12, options.getPreviewSteps());
        Assertions.assertEquals(3, options.getFrameLimit());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getPreviewSteps());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--preview-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "-1"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "10001"));
    }

    @Test
    void create_should_select_map_compatibility_only_on_request() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isMapCompatibility());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--map-compat").isMapCompatibility());
    }

    @Test
    void create_should_reject_control_and_recording_options_as_unknown() {
        for (String option : new String[]{"--control", "--recording", "--save-recording", "--control-steps", "--move-to"}) {
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                       () -> ClientLaunchScenario.createOptions("--replay", "test.rep", option));

            Assertions.assertTrue(exception.getMessage().contains(option), exception.getMessage());
        }
    }

    @Test
    void create_should_refuse_more_than_one_game_to_start() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--ums", "b.scx"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--campaign", "0"));
    }

    @Test
    void create_should_host_a_melee_or_use_map_settings_game_as_a_lan_game_and_refuse_the_other_forms() throws SettingValuesException {
        ClientOptions.Melee melee = ClientLaunchScenario.createOptions("--melee", "a.scm", "--race", "zerg", "--computer", "protoss,random", "--lan")
                                                        .getMelee();
        ClientOptions.Melee ums = ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan").getMelee();
        ClientOptions.Melee direct = ClientLaunchScenario.createOptions("--melee", "a.scm", "--computer", "zerg").getMelee();

        Assertions.assertNotNull(melee);
        Assertions.assertTrue(melee.isLan());
        Assertions.assertArrayEquals(new int[]{ScrRaceIds.PROTOSS, ScrRaceIds.RANDOM}, melee.parseComputerRaces());
        Assertions.assertNotNull(ums);
        Assertions.assertTrue(ums.isLan());
        Assertions.assertTrue(ums.isUsingMapSettings());
        Assertions.assertEquals(0, ums.parseComputerRaces().length);
        Assertions.assertNotNull(direct);
        Assertions.assertFalse(direct.isLan());

        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--lan"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--campaign", "0", "--lan"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan", "--slot", "1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan", "--name", "x"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan", "--computer", "elf"));
    }

    @Test
    void create_should_refuse_a_direct_melee_game_without_a_computer() throws SettingValuesException {
        IllegalArgumentException refusal = Assertions.assertThrows(IllegalArgumentException.class,
                                                                   () -> ClientLaunchScenario.createOptions("--melee", "a.scm"));

        Assertions.assertEquals("--melee without --lan requires --computer.", refusal.getMessage());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--computer", " "));
        Assertions.assertNotNull(ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan").getMelee(),
                                 "a LAN lobby applies its own start checks");
        Assertions.assertNotNull(ClientLaunchScenario.createOptions("--ums", "b.scx").getMelee());
    }

    @Test
    void create_should_resolve_relative_files_under_the_storage_folder_and_preserve_absolute_files() throws SettingValuesException {
        Path root = Path.of("chosen root").toAbsolutePath().normalize();
        Path absoluteReplay = Path.of("outside root", "game.rep").toAbsolutePath();
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data",
                                                                   "--replay", "recordings/game.rep", "--screenshot", "captures/frame.png");

        Assertions.assertEquals(root.resolve("game data"), options.getGameDirectory());
        Assertions.assertEquals(root.resolve("recordings/game.rep"), options.getReplayPath());
        Assertions.assertEquals(root.resolve("captures/frame.png"), options.getScreenshotPath());

        ClientOptions absolute = ClientLaunchScenario.createOptions(layout, null, "--replay", absoluteReplay.toString());

        Assertions.assertEquals(absoluteReplay, absolute.getReplayPath());
    }

    @Test
    void create_should_place_paths_under_a_given_root(@TempDir @NotNull Path root) throws SettingValuesException {
        InstallLayout layout = ClientLaunchScenario.createLayout(root.resolve("userdata").resolve("mods").resolve("scr"));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data",
                                                                   "--melee", "maps/game.scm", "--computer", "random");
        ClientOptions.Melee melee = options.getMelee();

        Assertions.assertSame(layout, options.getInstallLayout());
        Assertions.assertEquals(layout.getRoot().resolve("game data"), options.getGameDirectory());
        Assertions.assertTrue(options.getOptionStore().getOptions().toSavedValues().isEmpty(), "a run without options starts from the defaults");
        Assertions.assertNotNull(melee);
        Assertions.assertEquals(layout.getMapDirectory().resolve("game.scm"), melee.getMap());
    }

    @Test
    void create_should_resolve_map_and_save_paths_under_the_storage_folder(@TempDir @NotNull Path root) throws SettingValuesException {
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data", "--ums", "maps/game.scx",
                                                                   "--save", "replays/game.rep");
        ClientOptions.Melee melee = options.getMelee();

        Assertions.assertEquals(root.resolve("game data"), options.getGameDirectory());
        Assertions.assertNotNull(melee);
        Assertions.assertEquals(root.resolve("maps/game.scx"), melee.getMap());
        Assertions.assertEquals(root.resolve("replays/game.rep"), melee.getSave());

        ClientOptions campaign = ClientLaunchScenario.createOptions(layout, null, "--campaign", "bw-terran-1");
        ClientOptions.Melee campaignGame = campaign.getMelee();

        Assertions.assertNotNull(campaignGame);
        Assertions.assertEquals(Path.of("bw-terran-1"), campaignGame.getMap());
        Assertions.assertEquals("bw-terran-1", campaignGame.getCampaign());
    }

    @Test
    void create_should_read_initial_replay_camera_and_default_to_unset() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "3850,3800.5", "--zoom", "2");

        Assertions.assertEquals(3850, options.getCameraX());
        Assertions.assertEquals(3800.5f, options.getCameraY());
        Assertions.assertEquals(2, options.getZoom());

        ClientOptions defaults = ClientLaunchScenario.createOptions("--replay", "test.rep");

        Assertions.assertTrue(Float.isNaN(defaults.getCameraX()));
        Assertions.assertTrue(Float.isNaN(defaults.getCameraY()));
        Assertions.assertTrue(Float.isNaN(defaults.getZoom()));
    }

    @Test
    void create_should_reject_invalid_camera_and_zoom() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--camera", "10,10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "NaN,1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom"));
    }

    @Test
    void create_should_default_audio_to_remastered_independent_of_renderer() throws SettingValuesException {
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions().getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--renderer", "sd").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC,
                                ClientLaunchScenario.createOptions("--audio", "classic", "--renderer", "hd2").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--audio", "remastered").getAudioSet());
    }

    @Test
    void create_should_reject_unknown_audio_set() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--audio", "hd"));
    }

    @Test
    void create_should_select_renderer_quality_and_reject_unknown_renderer() throws SettingValuesException {
        long videoMemory = GraphicsChoice.HD_VIDEO_MEMORY;

        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions().getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, ClientLaunchScenario.createOptions().getSceneQuality(videoMemory - 1));
        Assertions.assertNull(ClientLaunchScenario.createOptions("--renderer", "sd").getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, ClientLaunchScenario.createOptions("--renderer", "hd2").getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions("--renderer", "hd").getSceneQuality(0));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer", "carbot"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer"));
    }

    @Test
    void create_should_read_forward_and_backward_seek_targets_in_order() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "900", "--seek", "100", "--seek", "2000",
                                                                   "--frames", "10");

        Assertions.assertArrayEquals(new long[]{900, 100, 2000}, options.getSeekFrames());
        Assertions.assertEquals(900, options.getSeekFrame());
    }

    @Test
    void create_should_keep_single_seek_target_and_empty_default() throws SettingValuesException {
        Assertions.assertArrayEquals(new long[]{42}, ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "42").getSeekFrames());

        ClientOptions none = ClientLaunchScenario.createOptions("--replay", "a.rep");

        Assertions.assertEquals(0, none.getSeekFrames().length);
        Assertions.assertEquals(-1, none.getSeekFrame());
    }

    @Test
    void create_should_reject_negative_seek_targets() {
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "10", "--seek", "-1"));
    }

    @Test
    void create_should_reject_overflowing_launch_wait_count() {
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                                                                     () -> ClientLaunchScenario.createOptions("--command", "/wait 99999999999999999999"));

        Assertions.assertTrue(exception.getMessage().contains("--command"), exception.getMessage());
    }

    @Test
    void create_should_read_the_window_size_as_a_pair_of_integers() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--window", "640x480");

        Assertions.assertEquals(640, options.getWindowWidth());
        Assertions.assertEquals(480, options.getWindowHeight());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "0x480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "640,480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "319x240"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "320x239"));
        Assertions.assertEquals(320, ClientLaunchScenario.createOptions("--window", "320x240").getWindowWidth());
    }

    @Test
    void create_should_read_the_short_help_option_as_its_alias() throws SettingValuesException {
        Assertions.assertTrue(ClientLaunchScenario.createOptions("-h").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help").isHelp());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isHelp());
    }

    @Test
    void create_should_reject_partial_speed_label() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--speed", "ax"));
    }

    @Test
    void create_should_reject_malformed_values_with_the_option_name() {
        String[][] invalidArguments = {{"--replay", "a.rep", "--seek", ","}, {"--replay", "a.rep", "--console", ":replay"},
                                       {"--replay", "a.rep", "--focus-unit", "x"}, {"--replay", "a.rep", "--camera", "1,y"},
                                       {"--window", "640xlarge"}};

        for (String[] arguments : invalidArguments) {
            String option = arguments[arguments.length - 2].substring(2);
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                       () -> ClientLaunchScenario.createOptions(arguments));

            Assertions.assertTrue(exception.getMessage().contains(option), () -> option + ": " + exception.getMessage());
        }
    }

    @Test
    void create_should_read_the_values_the_options_hold() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store);
        GraphicsSettings graphics = options.getGraphicsSettings();

        Assertions.assertSame(store, options.getOptionStore());
        Assertions.assertTrue(graphics.isFrameRateLimitEnabled());
        Assertions.assertEquals(144, graphics.getFrameRateLimit());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, options.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY), "a kept hd2 reads as HD");
        Assertions.assertEquals("Carbot", options.getHdSkin());
        Assertions.assertFalse(options.isHdLighting());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, options.getAudioSet());
        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertEquals(DOUBLE_SPEED_INDEX, options.getSpeedIndex());
        Assertions.assertTrue(options.isMapCompatibility());
        Assertions.assertEquals(ClientOptions.DEFAULT_GAME_SPEED, options.getGameSpeed(), "an option without a saved value has its default");
    }

    @Test
    void create_should_apply_the_options_changed_later_in_the_run() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store);
        Map<Integer, Integer> keys = Map.of(MOVE, (int) ';');

        store.getOptions().set(ScrOptions.SOUND_EFFECTS_VOLUME, CHANGED_SOUND_EFFECTS_VOLUME);
        store.getOptions().set(ScrOptions.GAMMA, BRIGHT_GAMMA);
        store.getOptions().set(ScrOptions.SHOW_FRAME_RATE, true);
        store.getOptions().set(ScrOptions.GAME_SPEED, CHANGED_GAME_SPEED);
        store.getOptions().set(ScrOptions.MOUSE_CONFINE, false);
        store.getOptions().set(ScrOptions.HOTKEYS, HotkeyBindingsUtils.toBindings(keys));
        store.getEngineSettings().set(EngineSettings.VSYNC, "adaptive");
        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, OptionStore.toWindowModeChoice(GraphicsSettings.WINDOWED_FULLSCREEN));

        Assertions.assertEquals(CHANGED_SOUND_EFFECTS_VOLUME, options.getSoundSettings().getSoundEffectsVolume());
        Assertions.assertEquals(BRIGHT_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertTrue(options.getInterfaceSettings().isFrameRateShown());
        Assertions.assertEquals(CHANGED_GAME_SPEED, options.getGameSpeed());
        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertEquals(keys, options.getHotkeys());
        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, options.getGraphicsSettings().getVsync());
        Assertions.assertEquals(GraphicsSettings.WINDOWED_FULLSCREEN, options.getGraphicsSettings().getWindowMode());
    }

    @Test
    void create_should_let_launch_options_override_the_options_for_the_run() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        store.getEngineSettings().set(EngineSettings.VSYNC, "adaptive");

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, fromOptions.getGraphicsSettings().getVsync());
        Assertions.assertEquals(144, fromOptions.getGraphicsSettings().getFrameRateLimit());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, fromOptions.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY));
        Assertions.assertEquals("Carbot", fromOptions.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, fromOptions.getAudioSet());
        Assertions.assertNull(fromOptions.getLocale(), "the locale comes from --locale only");
        Assertions.assertNull(fromOptions.getVsyncOverride());
        Assertions.assertNull(fromOptions.getFrameRateLimitOverride());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--vsync", "off", "--max-fps", "60",
                                                                      "--hd-skin", "default", "--renderer", "sd",
                                                                      "--audio", "remastered",
                                                                      "--locale", "enUS");

        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, overridden.getGraphicsSettings().getVsync(), "--vsync applies to the run only");
        Assertions.assertEquals(144, overridden.getGraphicsSettings().getFrameRateLimit(), "--max-fps applies to the run only");
        Assertions.assertEquals(GraphicsSettings.Vsync.OFF, overridden.getVsyncOverride());
        Assertions.assertEquals(60, overridden.getFrameRateLimitOverride());
        Assertions.assertEquals(60, overridden.getEffectiveFrameRateLimit());
        Assertions.assertNull(overridden.getHdSkin());
        Assertions.assertNull(overridden.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY));
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, overridden.getAudioSet());
        Assertions.assertEquals("enUS", overridden.getLocale());

        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);

        Assertions.assertNull(none.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, none.getAudioSet());
        Assertions.assertNotSame(store, none.getOptionStore());
    }

    @Test
    void find_frame_limit_override_should_return_the_default_limit_when_max_fps_is_zero() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);
        ClientOptions limited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", String.valueOf(RUN_FRAME_RATE_LIMIT));
        ClientOptions unlimited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", "0");

        Assertions.assertNull(fromOptions.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(RUN_FRAME_RATE_LIMIT, limited.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(GAME_FRAME_LIMIT, unlimited.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(0, unlimited.getEffectiveFrameRateLimit(), "--max-fps 0 throttles nothing");
        Assertions.assertTrue(unlimited.getGraphicsSettings().isFrameRateLimitEnabled(), "--max-fps applies to the run only");
    }

    @Test
    void create_should_read_the_data_folder_option_and_let_data_override_it() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("paths.data", "games/SC"));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(fromOptions.getInstallLayout().getRoot().resolve("games").resolve("SC"), fromOptions.getGameDirectory());
        Assertions.assertEquals("option paths.data", fromOptions.getDataDirectory().getSource());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--data", "other");

        Assertions.assertEquals(overridden.getInstallLayout().getRoot().resolve("other"), overridden.getGameDirectory());
        Assertions.assertEquals("--data", overridden.getDataDirectory().getSource());

        // Without --data or paths.data: -Dsc4j.data (set by the build for tests) or <install root>/data.
        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);
        String property = System.getProperty(InstallLayout.DATA_PROPERTY, "");
        Path expectedDirectory = property.isBlank() ? none.getInstallLayout().getRoot().resolve("data") : Path.of(property);

        if (!expectedDirectory.isAbsolute()) {
            expectedDirectory = none.getInstallLayout().getRoot().resolve(expectedDirectory).normalize();
        }

        Assertions.assertEquals(expectedDirectory, none.getGameDirectory());
    }

    @Test
    void create_should_ignore_the_options_when_the_data_folder_is_not_a_path() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("paths.data", NOT_A_PATH, "graphics.gamma", (long) BRIGHT_GAMMA));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, store);
        OptionStore shown = options.getOptionStore();

        Assertions.assertEquals(NEUTRAL_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(ClientLaunchScenario.createOptions(layout, null).getGameDirectory(), options.getGameDirectory());

        Assertions.assertNotSame(store, shown, "the menus keep their choices for the run only");
        Assertions.assertSame(store.getEngineSettings(), shown.getEngineSettings());
        Assertions.assertEquals(NEUTRAL_GAMMA, shown.getOptions().get(ScrOptions.GAMMA), "the menus show the defaults the client runs with");

        shown.getOptions().set(ScrOptions.GAMMA, BRIGHT_GAMMA);

        Assertions.assertEquals(BRIGHT_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(NOT_A_PATH, store.getOptions().get(ScrOptions.DATA_FOLDER));
        Assertions.assertEquals(0, store.getOptions().getChangeCount(), "the ignored options stay as they are");
    }

    @Test
    void create_should_keep_the_native_graphics_defaults_until_set() throws SettingValuesException {
        GraphicsSettings defaults = new GraphicsSettings();

        Assertions.assertTrue(defaults.isSmoothTurning(), "SC:R's UseHDRotation defaults to on");
        Assertions.assertTrue(defaults.isShadowStacking(), "SC:R's ShadowStacking defaults to on");
        Assertions.assertEquals(NEUTRAL_GAMMA, defaults.getGamma());

        OptionStore store = ClientLaunchScenario.createStore(Map.of("graphics.smoothTurning", false, "graphics.shadowStacking", false,
                                                                    "graphics.gamma", (long) BRIGHT_GAMMA));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        GraphicsSettings graphics = ClientLaunchScenario.createOptions(layout, store).getGraphicsSettings();

        Assertions.assertFalse(graphics.isSmoothTurning());
        Assertions.assertFalse(graphics.isShadowStacking());
        Assertions.assertEquals(BRIGHT_GAMMA, graphics.getGamma());
    }

    @Test
    void create_should_keep_the_native_sound_defaults_until_set() throws SettingValuesException {
        Map<String, Object> saved = new LinkedHashMap<>();

        saved.put("audio.set", "classic");
        saved.put("audio.musicVolume", 40L);
        saved.put("audio.unitSpeech", false);
        saved.put("audio.sfxEnabled", false);
        saved.put("audio.sfxVolume", 75L);
        saved.put("audio.gameSubtitles", false);

        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        SoundSettings sound = ClientLaunchScenario.createOptions(layout, ClientLaunchScenario.createStore(saved)).getSoundSettings();

        Assertions.assertEquals(40, sound.getMusicVolume());
        Assertions.assertTrue(sound.isMusicEnabled(), "absent values keep the native default");
        Assertions.assertEquals(75, sound.getSoundEffectsVolume());
        Assertions.assertFalse(sound.isSoundEffectsEnabled());
        Assertions.assertFalse(sound.isUnitSpeech());
        Assertions.assertTrue(sound.isUnitAcknowledgments());
        Assertions.assertFalse(sound.isGameSubtitles());
    }

    @Test
    void create_should_read_saved_hotkey_bindings() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("input.mouseConfine", false));
        Map<Integer, Integer> keys = new LinkedHashMap<>();

        keys.put(MOVE, (int) ';');
        keys.put(STOP, (int) 's');
        keys.put(TRAIN_SCV, (int) 'ㅅ');

        store.getOptions().set(ScrOptions.HOTKEY_PROFILE, HotkeyProfile.DEVICE);
        store.getOptions().set(ScrOptions.HOTKEYS, HotkeyBindingsUtils.toBindings(keys));

        Map<String, Object> saved = store.getOptions().toSavedValues();

        Assertions.assertEquals(Map.of("STR_MAKE_T_SCV", "'ㅅ'", "STR_MOVE", "';'", "STR_STOP", "'s'"), saved.get(ScrOptions.HOTKEYS.getName()));

        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, ClientLaunchScenario.createStore(saved));

        Assertions.assertEquals(keys, options.getHotkeys());
        Assertions.assertEquals(HotkeyProfile.DEVICE, options.getHotkeyProfile());
        Assertions.assertTrue(options.isNoGrab());

        options.getOptionStore().getOptions().set(ScrOptions.HOTKEY_PROFILE, HotkeyProfile.NO_HOTKEYS.toLowerCase(Locale.ROOT));

        Assertions.assertEquals(HotkeyProfile.NO_HOTKEYS, options.getHotkeyProfile());
    }
}
