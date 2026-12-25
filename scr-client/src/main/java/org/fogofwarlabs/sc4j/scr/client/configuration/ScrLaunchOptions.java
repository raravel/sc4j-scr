package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Declares the SC:R client's launch options as the engine launch options schema of the mod ({@link #SCHEMA}, registered by the mod): the runtime
 * reads the mod arguments of a client run against it ({@code --<name> <value>} or an alias of {@link #ALIASES}, a flag alone or with
 * {@code true}/{@code false}, a list option once per element) and the client reads the typed values ({@link ClientOptions#create}). No option
 * has a default. The window size ({@code --window WxH}) is a pair of integers, the camera center and the fixed pointer ({@code --camera X,Y},
 * {@code --pointer X,Y}) are pairs of decimal numbers. The values of the other composite forms are strings of that form, which
 * {@link ClientOptions} splits: the console player ({@code --console N[:replay]}) and the replay speed label ({@code --speed}). The rules
 * between options are {@link ClientOptions}' too.
 */
public final class ScrLaunchOptions {
    private static final @NotNull String ENGLISH = "en";

    private static final int MAXIMUM_PREVIEW_STEPS = 10000;
    private static final int MAXIMUM_IMAGE_ANIMATION = 255;
    private static final int MAXIMUM_IMAGE_STEPS = 10000;

    private static final @NotNull Pattern CONSOLE_PATTERN = Pattern.compile("[0-7](:replay)?");
    private static final @NotNull Pattern SPEED_PATTERN = Pattern.compile("(?i)(x)?(1/4|1/2|1|2|4|8|16|max)");
    private static final @NotNull Pattern LOCALE_PATTERN = Pattern.compile("[A-Za-z]{4}");
    private static final @NotNull Pattern PATH_PATTERN = Pattern.compile(".*\\S.*");

    private static final @NotNull List<@NotNull String> HD_SKINS = List.of("default", "presale", "carbot");
    private static final @NotNull List<@NotNull String> HD_CONSOLES = List.of("wide", "centered");

    /**
     * The character between the width and the height of {@code --window}.
     */
    private static final char WINDOW_SIZE_SEPARATOR = 'x';
    /**
     * The smallest window width and height {@code --window} takes.
     */
    private static final @NotNull IntegerPair MINIMUM_WINDOW_SIZE = new IntegerPair(320, 240);
    /**
     * The character between the two coordinates of {@code --camera} and {@code --pointer}.
     */
    private static final char COORDINATE_SEPARATOR = ',';
    /**
     * The smallest coordinates {@code --pointer} takes.
     */
    private static final @NotNull DecimalPair MINIMUM_POINTER = new DecimalPair(0, 0);

    static final @NotNull BooleanSetting SMOKE = flag("smoke", "Smoke run (120 frames)");
    static final @NotNull BooleanSetting HIDDEN = flag("hidden", "Hidden window");
    static final @NotNull DecimalSetting CONTENT_SCALE = decimal("content-scale", "Content scale of the hidden window");
    static final @NotNull IntegerSetting FRAMES = number("frames", "Frames to run", 1, null);
    static final @NotNull BooleanSetting HELP = flag("help", "Help");

    /**
     * The StarCraft: Remastered installation folder ({@code --data}); the mod gives its installation when the launch request has none.
     */
    public static final @NotNull StringSetting DATA = text("data", "Data folder", PATH_PATTERN);
    /**
     * The game locale such as {@code koKR} ({@code --locale}); the mod gives the locale of its settings when the launch request has none.
     */
    public static final @NotNull StringSetting LOCALE = text("locale", "Language", LOCALE_PATTERN);
    static final @NotNull StringSetting SCREENSHOT = text("screenshot", "Screenshot file", PATH_PATTERN);
    static final @NotNull EnumSetting<LogLevel> LOG_LEVEL = new EnumSetting<>("log-level", label("Log level"), null, false, null, null,
                                                                              LogLevel.class);

    static final @NotNull IntegerSetting PREVIEW_STEPS = number("preview-steps", "Preview steps", 0, MAXIMUM_PREVIEW_STEPS);
    static final @NotNull IntegerSetting FOCUS_UNIT = number("focus-unit", "Focused CHK unit", 0, null);
    static final @NotNull IntegerSetting UNIT_FRAME = number("unit-frame", "Unit frame", 0, null);
    static final @NotNull BooleanSetting MIRROR_UNIT = flag("mirror-unit", "Mirrored unit");
    static final @NotNull IntegerSetting IMAGE_ANIMATION = number("image-animation", "Image animation", 0, MAXIMUM_IMAGE_ANIMATION);
    static final @NotNull IntegerSetting IMAGE_STEPS = number("image-steps", "Image steps", 0, MAXIMUM_IMAGE_STEPS);
    static final @NotNull BooleanSetting INSPECT_MAP = flag("inspect-map", "Map inspection");
    static final @NotNull BooleanSetting MAP_COMPATIBILITY = flag("map-compat", "Map compatibility");

    static final @NotNull BooleanSetting PLAY = flag("play", "Play the replay");
    static final @NotNull StringSetting SPEED = text("speed", "Replay speed", SPEED_PATTERN);
    static final @NotNull ListSetting<Integer> SEEK = new ListSetting<>("seek", label("Replay frames to reach"), null, false, null, null,
                                                                        number("seek", "Replay frame", 0, null), 0, Integer.MAX_VALUE);
    static final @NotNull DecimalPairSetting CAMERA = new DecimalPairSetting("camera", label("Camera center (X,Y map pixels)"), null,
                                                                             false, null, null, COORDINATE_SEPARATOR, null, null);
    static final @NotNull DecimalSetting ZOOM = decimal("zoom", "Zoom");
    static final @NotNull StringSetting CONSOLE = text("console", "Console player (N or N:replay)", CONSOLE_PATTERN);

    static final @NotNull EnumSetting<GraphicsChoice> RENDERER = new EnumSetting<>("renderer", label("Graphics"), null, false, null, null,
                                                                                   GraphicsChoice.class);
    static final @NotNull BooleanSetting HD_LIGHTING = flag("hd-lighting", "HD lighting");
    static final @NotNull ChoiceSetting HD_SKIN = choice("hd-skin", "HD skin", HD_SKINS);
    static final @NotNull ChoiceSetting HD_CONSOLE = choice("hd-console", "HD console", HD_CONSOLES);
    static final @NotNull EnumSetting<GraphicsSettings.Vsync> VSYNC = new EnumSetting<>("vsync", label("VSync"), null, false, null, null,
                                                                                        GraphicsSettings.Vsync.class);
    static final @NotNull IntegerSetting MAXIMUM_FPS = number("max-fps", "Frame rate limit (fps)", 0, ClientValuesUtils.MAXIMUM_FRAME_RATE_LIMIT);
    static final @NotNull BooleanSetting SMOOTH_TURNING = flag("smooth-turning", "Smooth turning");
    static final @NotNull BooleanSetting SHADOW_STACKING = flag("shadow-stacking", "Shadow stacking");
    static final @NotNull BooleanSetting ENVIRONMENT_EFFECTS = flag("environment-effects", "Environment effects");
    static final @NotNull IntegerSetting SD_FILTER = number("sd-filter", "SD filter", 0, GraphicsSettings.MAXIMUM_SD_FILTER_MODE);
    static final @NotNull BooleanSetting ORIGINAL_ASPECT_RATIO = flag("original-aspect-ratio", "Original aspect ratio");
    static final @NotNull IntegerSetting GAMMA = number("gamma", "Gamma", GraphicsSettings.MINIMUM_GAMMA, GraphicsSettings.MAXIMUM_GAMMA);
    static final @NotNull EnumSetting<SoundPathResolver.AudioSet> AUDIO = new EnumSetting<>("audio", label("Audio"), null, false, null, null,
                                                                                            SoundPathResolver.AudioSet.class);

    static final @NotNull BooleanSetting NO_GRAB = flag("no-grab", "Free cursor");
    static final @NotNull DecimalPairSetting POINTER = new DecimalPairSetting("pointer", label("Fixed pointer (X,Y framebuffer pixels)"), null,
                                                                              false, null, null, COORDINATE_SEPARATOR, MINIMUM_POINTER, null);
    static final @NotNull StringSetting DEBUG = text("debug", "Debug layers", null);
    static final @NotNull PairSetting WINDOW = new PairSetting("window", label("Window size (WxH)"), null, false, null, null,
                                                               WINDOW_SIZE_SEPARATOR, MINIMUM_WINDOW_SIZE, null);
    static final @NotNull ListSetting<String> COMMAND = new ListSetting<>("command", label("Commands"), null, false, null, null,
                                                                          text("command", "Command", null), 0, Integer.MAX_VALUE);

    static final @NotNull StringSetting MELEE = text("melee", "Melee map", PATH_PATTERN);
    static final @NotNull StringSetting UMS = text("ums", "Use map settings map", PATH_PATTERN);
    static final @NotNull StringSetting CAMPAIGN = text("campaign", "Campaign mission", PATH_PATTERN);
    static final @NotNull StringSetting RACE = text("race", "Race", null);
    static final @NotNull StringSetting COMPUTER = text("computer", "Computer races", null);
    static final @NotNull IntegerSetting SLOT = number("slot", "Slot", null, null);
    static final @NotNull IntegerSetting GAME_SPEED = number("game-speed", "Game speed", 0, GameSpeed.FASTEST);
    static final @NotNull StringSetting NAME = text("name", "Player name", null);
    static final @NotNull StringSetting SAVE = text("save", "Replay file", PATH_PATTERN);
    static final @NotNull BooleanSetting LAN = flag("lan", "LAN game");

    /**
     * The launch options schema of the SC:R client.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(
            SMOKE, HIDDEN, CONTENT_SCALE, FRAMES, HELP,
            DATA, LOCALE, SCREENSHOT, LOG_LEVEL,
            PREVIEW_STEPS, FOCUS_UNIT, UNIT_FRAME, MIRROR_UNIT, IMAGE_ANIMATION, IMAGE_STEPS, INSPECT_MAP, MAP_COMPATIBILITY,
            PLAY, SPEED, SEEK, CAMERA, ZOOM, CONSOLE,
            RENDERER, HD_LIGHTING, HD_SKIN, HD_CONSOLE, VSYNC, MAXIMUM_FPS, SMOOTH_TURNING, SHADOW_STACKING, ENVIRONMENT_EFFECTS, SD_FILTER,
            ORIGINAL_ASPECT_RATIO, GAMMA, AUDIO,
            NO_GRAB, POINTER, DEBUG, WINDOW, COMMAND,
            MELEE, UMS, CAMPAIGN, RACE, COMPUTER, SLOT, GAME_SPEED, NAME, SAVE, LAN
    ));
    /**
     * The aliases of the launch options, by alias argument: {@code -h} for {@code --help}.
     */
    public static final @NotNull Map<@NotNull String, @NotNull String> ALIASES = Map.of("-h", HELP.getName());

    private static @NotNull LocalizedText label(@NotNull String english) {
        return LocalizedText.of(Map.of(ENGLISH, english));
    }

    private static @NotNull BooleanSetting flag(@NotNull String key, @NotNull String english) {
        return new BooleanSetting(key, label(english), null, false, null, null);
    }

    private static @NotNull IntegerSetting number(@NotNull String key, @NotNull String english,
                                                  @Nullable Integer minimum, @Nullable Integer maximum) {
        return new IntegerSetting(key, label(english), null, false, null, null, minimum, maximum);
    }

    private static @NotNull DecimalSetting decimal(@NotNull String key, @NotNull String english) {
        return new DecimalSetting(key, label(english), null, false, null, null, null, null);
    }

    private static @NotNull ChoiceSetting choice(@NotNull String key, @NotNull String english, @NotNull List<@NotNull String> options) {
        return new ChoiceSetting(key, label(english), null, false, null, null, options, false);
    }

    private static @NotNull StringSetting text(@NotNull String key, @NotNull String english, @Nullable Pattern pattern) {
        return new StringSetting(key, label(english), null, false, null, null, pattern);
    }


    private ScrLaunchOptions() {
    }
}
