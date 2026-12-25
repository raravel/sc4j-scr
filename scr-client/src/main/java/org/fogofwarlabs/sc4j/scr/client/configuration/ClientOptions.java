package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Holds the client's launch options ({@link ScrLaunchOptions}) over the run's options and engine display settings, and checks the rules between
 * launch options.
 */
public final class ClientOptions {
    /**
     * The defaults of the values that the run's options set as well ({@link ScrOptions}): the HD graphics with HD lighting, the remastered audio,
     * the game speed of the menus, the menu settings of the unit limits and the custom hotkeys, the cursor confined to the window, the strict map
     * rules, the log threshold and the rolling log file of a visible run.
     */
    static final @NotNull GraphicsChoice DEFAULT_RENDERER = GraphicsChoice.HD;
    static final boolean DEFAULT_HD_LIGHTING = true;
    static final @NotNull SoundPathResolver.AudioSet DEFAULT_AUDIO_SET = SoundPathResolver.AudioSet.REMASTERED;
    static final int DEFAULT_GAME_SPEED = 4;
    static final boolean DEFAULT_EXTENDED_UNIT_LIMITS = true;
    static final boolean DEFAULT_CUSTOM_HOTKEYS = true;
    static final boolean DEFAULT_MOUSE_CONFINE = true;
    static final boolean DEFAULT_MAP_COMPATIBILITY = false;
    static final @NotNull LogLevel DEFAULT_LOG_LEVEL = LogLevel.INFO;
    static final boolean DEFAULT_LOG_FILE = true;

    private static final @NotNull Logger LOGGER = Logger.of(ClientOptions.class);

    private static final int DEFAULT_WINDOW_WIDTH = 1280;
    private static final int DEFAULT_WINDOW_HEIGHT = 800;

    /**
     * The video memory of a graphics device that is not known yet, as a device that reports none.
     */
    private static final long UNKNOWN_VIDEO_MEMORY = 0;

    private static final int SMOKE_FRAME_LIMIT = 120;

    private static final @NotNull String CONSOLE_REPLAY_SUFFIX = ":replay";
    private static final @NotNull String HD_CONSOLE_CENTERED = "centered";

    /**
     * The launch command option, the prefix and the complete pattern of the launch-only {@code /wait N} command that holds the next launch
     * commands for game frames, and the frame count reported for any other command.
     */
    private static final @NotNull String COMMAND_OPTION = "--command";
    private static final @NotNull String LAUNCH_WAIT_PREFIX = "/wait ";
    private static final @NotNull String LAUNCH_WAIT_PATTERN = "/wait [0-9]+";
    private static final long NO_LAUNCH_WAIT = -1;

    private static final @NotNull String DEFAULT_MELEE_RACE = "terran";
    private static final @NotNull String DEFAULT_MELEE_COMPUTERS = "";
    private static final @NotNull String DEFAULT_PLAYER_NAME = "Player";

    /**
     * The options the client applies while it runs, by key.
     */
    private static final @NotNull Map<SettingKey<?>, LiveOption<?>> LIVE_OPTIONS = createLiveOptions();

    /**
     * A single-player game against computer players ({@code --melee}), with the map's own settings ({@code --ums}),
     * or a built-in campaign mission ({@code --campaign}); with {@code --lan} a melee or Use Map Settings game is hosted as a LAN game instead.
     */
    public static final class Melee {
        private final @NotNull Path map;
        private final @Nullable String campaign;
        private final boolean usingMapSettings;
        private final boolean lan;

        private final @NotNull String name;
        private final @NotNull String race;
        private final int slot;
        private final @NotNull String computers;

        private final int speed;
        private final @Nullable Path save;

        /**
         * Creates a {@link Melee} instance.
         * <p>
         * With a campaign mission the map is the {@code --campaign} argument, used only as the session and replay file name. With the map's own
         * settings the slot is the index among the map's human slots.
         *
         * @param map              the map file or raw {@code .chk}
         * @param campaign         the built-in campaign mission ({@code --campaign}: index or launch name such as {@code bw-terran-1})
         * @param usingMapSettings whether the map's own settings fix players, races and forces ({@code --ums})
         * @param lan              whether the game is hosted as a LAN game ({@code --lan})
         * @param name             the human player's name ({@code --name})
         * @param race             the human race: {@code terran}, {@code zerg}, {@code protoss} or {@code random} ({@code --race})
         * @param slot             the human player's slot ({@code --slot})
         * @param computers        the comma-separated computer races ({@code --computer})
         * @param speed            the game speed {@code 0..6}, {@code 6 = Fastest} ({@code --game-speed})
         * @param save             where the replay is saved at the end, or {@code null} for the default path ({@code --save})
         */
        Melee(@NotNull Path map, @Nullable String campaign, boolean usingMapSettings, boolean lan,
              @NotNull String name, @NotNull String race, int slot,
              @NotNull String computers,
              int speed,
              @Nullable Path save) {
            this.map              = map;
            this.campaign         = campaign;
            this.usingMapSettings = usingMapSettings;
            this.lan              = lan;

            this.name      = name;
            this.race      = race;
            this.slot      = slot;
            this.computers = computers;

            this.speed = speed;
            this.save  = save;
        }

        /**
         * @return the map path
         */
        public @NotNull Path getMap() {
            return this.map;
        }

        /**
         * @return the campaign ID, or {@code null} when absent
         */
        public @Nullable String getCampaign() {
            return this.campaign;
        }

        /**
         * @return {@code true} if the map supplies game rules, {@code false} otherwise
         */
        public boolean isUsingMapSettings() {
            return this.usingMapSettings;
        }

        /**
         * @return {@code true} if the game is hosted as a LAN game ({@code --lan}), {@code false} otherwise
         */
        public boolean isLan() {
            return this.lan;
        }

        /**
         * @return the local player name
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the local player race
         */
        public @NotNull String getRace() {
            return this.race;
        }

        /**
         * @return the local player slot
         */
        public int getSlot() {
            return this.slot;
        }

        /**
         * @return the computer-player specification
         */
        public @NotNull String getComputers() {
            return this.computers;
        }

        /**
         * Reads the computer races of the computer-player specification ({@link MeleeGameSetup#parseRaces}), none for an empty one.
         *
         * @return the computer races in the order of the specification
         * @throws IllegalArgumentException if a name is not a race
         */
        public int @NotNull [] parseComputerRaces() {
            return MeleeGameSetup.parseRaces(this.computers);
        }

        /**
         * @return the initial game speed
         */
        public int getSpeed() {
            return this.speed;
        }

        /**
         * @return the replay destination, or {@code null} to use the default path
         */
        public @Nullable Path getSave() {
            return this.save;
        }
    }

    /**
     * An option the client applies while it runs: its key and the live value it sets.
     *
     * @param <T> the Java type of the value
     */
    private static final class LiveOption<T> {
        private final @NotNull SettingKey<T> key;
        private final @NotNull BiConsumer<ClientOptions, T> target;

        /**
         * Creates a {@link LiveOption} instance.
         *
         * @param key    the key of the option
         * @param target sets the live value of a client to a value of the option
         */
        private LiveOption(@NotNull SettingKey<T> key, @NotNull BiConsumer<ClientOptions, T> target) {
            this.key    = key;
            this.target = target;
        }

        /**
         * Sets the live value of a client to the option's value; an option without a value leaves it as it is.
         *
         * @param client the client
         * @param values the run's options
         */
        private void apply(@NotNull ClientOptions client, @NotNull SettingValues values) {
            T value = values.find(this.key);

            if (value != null) {
                this.target.accept(client, value);
            }
        }
    }

    /**
     * Creates a {@link ClientOptions} instance from the values of the launch options ({@link ScrLaunchOptions#SCHEMA}) and the replay of the
     * launch request: the run's options and engine display settings first, then the launch options given, with relative paths and the client
     * folders below a given root. A hidden run, {@code --help}, a client without a run and a run whose options are ignored (a data folder that is
     * not a path) start from the defaults of the options and keep the menus' choices for the run only. The created instance applies the options
     * the menus change later to its live values.
     *
     * @param launchOptions the values of the launch options, of {@link ScrLaunchOptions#SCHEMA}
     * @param replay        the replay of the launch request, or {@code null} for none
     * @param inputScripted whether an input script of the launch request feeds the client's input, which ends a hidden run as a player would
     * @param layout        the client root and its folders
     * @param run           the store of the run's options ({@link ScrOptions}) and engine settings (vertical sync, window mode) that the client starts from and keeps the menus' choices in, or {@code null} for a client without a run
     * @return the created {@link ClientOptions} instance
     * @throws IllegalArgumentException if a launch option needs or excludes another one, or a value of a composite form is out of its range
     */
    public static @NotNull ClientOptions create(@NotNull SettingValues launchOptions, @Nullable Path replay, boolean inputScripted,
                                                @NotNull InstallLayout layout,
                                                @Nullable OptionStore run) {
        boolean hidden = isSet(launchOptions, ScrLaunchOptions.HIDDEN);
        boolean help = isSet(launchOptions, ScrLaunchOptions.HELP);
        Integer frames = launchOptions.find(ScrLaunchOptions.FRAMES.getKey());
        int frameLimit = frames != null ? frames : isSet(launchOptions, ScrLaunchOptions.SMOKE) ? SMOKE_FRAME_LIMIT : 0;
        float contentScale = readScale(launchOptions, ScrLaunchOptions.CONTENT_SCALE, "--content-scale", 1);

        String data = launchOptions.find(ScrLaunchOptions.DATA.getKey());
        InstallLayout.DataDirectory dataDirectory = data == null ? null
                                                                 : new InstallLayout.DataDirectory(layout.resolveUserPath(Path.of(data)), "--data");
        Path replayPath = replay == null ? null : layout.resolveUserPath(replay);
        String screenshot = launchOptions.find(ScrLaunchOptions.SCREENSHOT.getKey());
        Path screenshotPath = screenshot == null ? null : layout.resolveUserPath(Path.of(screenshot));

        int previewSteps = readInteger(launchOptions, ScrLaunchOptions.PREVIEW_STEPS, 0);
        int focusUnit = readInteger(launchOptions, ScrLaunchOptions.FOCUS_UNIT, -1);
        int unitFrame = readInteger(launchOptions, ScrLaunchOptions.UNIT_FRAME, 0);
        boolean mirrorUnit = isSet(launchOptions, ScrLaunchOptions.MIRROR_UNIT);
        int imageAnimation = readInteger(launchOptions, ScrLaunchOptions.IMAGE_ANIMATION, -1);
        int imageSteps = readInteger(launchOptions, ScrLaunchOptions.IMAGE_STEPS, 0);
        boolean inspectMap = isSet(launchOptions, ScrLaunchOptions.INSPECT_MAP);
        boolean mapCompatibility = readFlag(launchOptions, ScrLaunchOptions.MAP_COMPATIBILITY, DEFAULT_MAP_COMPATIBILITY);

        boolean playRequested = isSet(launchOptions, ScrLaunchOptions.PLAY);
        String speed = launchOptions.find(ScrLaunchOptions.SPEED.getKey());
        int speedIndex = speed == null ? ReplayPlayback.getNormalSpeedIndex() : ReplayPlayback.parseSpeed(speed);
        List<Integer> seekTargets = launchOptions.find(ScrLaunchOptions.SEEK.getKey());
        long[] seekFrames = seekTargets == null ? new long[0] : seekTargets.stream().mapToLong(Integer::longValue).toArray();
        long seekFrame = seekFrames.length == 0 ? -1 : seekFrames[0];

        DecimalPair camera = launchOptions.find(ScrLaunchOptions.CAMERA.getKey());
        float cameraX = camera == null ? Float.NaN : (float) camera.getFirst();
        float cameraY = camera == null ? Float.NaN : (float) camera.getSecond();
        float zoom = readScale(launchOptions, ScrLaunchOptions.ZOOM, "--zoom", Float.NaN);

        if (camera != null && (!Float.isFinite(cameraX) || !Float.isFinite(cameraY))) {
            throw Exceptions.newIllegalArgumentException("--camera coordinates must be finite.");
        }

        String console = launchOptions.find(ScrLaunchOptions.CONSOLE.getKey());
        boolean consoleReplayControls = console != null && console.endsWith(CONSOLE_REPLAY_SUFFIX);
        String consoleSlot = consoleReplayControls ? console.substring(0, console.length() - CONSOLE_REPLAY_SUFFIX.length()) : console;
        int consolePlayer = consoleSlot == null ? -1 : ClientValuesUtils.parseInteger("--console", consoleSlot);

        GraphicsChoice requestedRenderer = launchOptions.find(ScrLaunchOptions.RENDERER.getKey());
        GraphicsChoice renderer = requestedRenderer == null ? DEFAULT_RENDERER : requestedRenderer;
        boolean hdLighting = readFlag(launchOptions, ScrLaunchOptions.HD_LIGHTING, DEFAULT_HD_LIGHTING);
        String hdSkinChoice = launchOptions.find(ScrLaunchOptions.HD_SKIN.getKey());
        String hdSkin = hdSkinChoice == null ? null : ClientValuesUtils.parseHdSkin("--hd-skin", hdSkinChoice);
        SoundPathResolver.AudioSet requestedAudioSet = launchOptions.find(ScrLaunchOptions.AUDIO.getKey());
        SoundPathResolver.AudioSet audioSet = requestedAudioSet == null ? DEFAULT_AUDIO_SET : requestedAudioSet;
        LogLevel requestedLogLevel = launchOptions.find(ScrLaunchOptions.LOG_LEVEL.getKey());
        LogLevel logLevel = requestedLogLevel == null ? DEFAULT_LOG_LEVEL : requestedLogLevel;
        String locale = launchOptions.find(ScrLaunchOptions.LOCALE.getKey());

        DecimalPair pointer = launchOptions.find(ScrLaunchOptions.POINTER.getKey());
        float pointerX = pointer == null ? Float.NaN : (float) pointer.getFirst();
        float pointerY = pointer == null ? Float.NaN : (float) pointer.getSecond();
        String debugLayers = launchOptions.find(ScrLaunchOptions.DEBUG.getKey());
        IntegerPair window = launchOptions.find(ScrLaunchOptions.WINDOW.getKey());
        int windowWidth = window == null ? DEFAULT_WINDOW_WIDTH : window.getFirst();
        int windowHeight = window == null ? DEFAULT_WINDOW_HEIGHT : window.getSecond();
        List<String> requestedCommands = launchOptions.find(ScrLaunchOptions.COMMAND.getKey());
        List<String> commands = requestedCommands == null ? List.of() : requestedCommands;

        if (pointer != null && (!Float.isFinite(pointerX) || !Float.isFinite(pointerY))) {
            throw Exceptions.newIllegalArgumentException("--pointer coordinates must be finite.");
        }

        // Check the frame count of every launch wait.
        for (String command : commands) {
            getLaunchWaitFrames(command);
        }

        String melee = launchOptions.find(ScrLaunchOptions.MELEE.getKey());
        String ums = launchOptions.find(ScrLaunchOptions.UMS.getKey());
        String campaign = launchOptions.find(ScrLaunchOptions.CAMPAIGN.getKey());
        String save = launchOptions.find(ScrLaunchOptions.SAVE.getKey());
        Path meleeMap = null;

        if ((melee != null ? 1 : 0) + (ums != null ? 1 : 0) + (campaign != null ? 1 : 0) > 1) {
            throw Exceptions.newIllegalArgumentException("--melee, --ums and --campaign exclude each other.");
        }

        if (melee != null) {
            meleeMap = layout.resolveUserPath(Path.of(melee));
        }

        if (ums != null) {
            meleeMap = layout.resolveUserPath(Path.of(ums));
        }

        if (campaign != null) {
            meleeMap = Path.of(campaign);
        }

        boolean lan = isSet(launchOptions, ScrLaunchOptions.LAN);

        if (lan && melee == null && ums == null && !help) {
            throw Exceptions.newIllegalArgumentException("--lan requires --melee or --ums.");
        }

        if (lan && (isGiven(launchOptions, ScrLaunchOptions.SLOT) || isGiven(launchOptions, ScrLaunchOptions.NAME))) {
            throw Exceptions.newIllegalArgumentException("--lan excludes --slot and --name.");
        }

        // A LAN room applies its own start checks; a direct melee game needs a computer opponent.
        if (melee != null && !lan && !help) {
            int[] computerRaces = MeleeGameSetup.parseRaces(readText(launchOptions, ScrLaunchOptions.COMPUTER, DEFAULT_MELEE_COMPUTERS));

            if (!MeleeGameSetup.hasComputerOpponent(computerRaces)) {
                throw Exceptions.newIllegalArgumentException("--melee without --lan requires --computer.");
            }
        }

        if (hidden && frameLimit == 0 && !inputScripted && !help) {
            throw Exceptions.newIllegalArgumentException("--hidden requires --smoke, --frames or --input-script.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.CONTENT_SCALE) && !hidden && !help) {
            throw Exceptions.newIllegalArgumentException("--content-scale requires --hidden.");
        }

        if (focusUnit >= 0 && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--focus-unit requires --replay.");
        }

        if (seekFrame >= 0 && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--seek requires --replay without map or unit inspection.");
        }

        if (playRequested && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--play requires --replay without map or unit inspection.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.PREVIEW_STEPS) && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--preview-steps requires --replay.");
        }

        if ((isGiven(launchOptions, ScrLaunchOptions.UNIT_FRAME) || mirrorUnit) && focusUnit < 0 && !help) {
            throw Exceptions.newIllegalArgumentException("--unit-frame and --mirror-unit require --focus-unit.");
        }

        if (imageAnimation >= 0 && (focusUnit < 0 || isGiven(launchOptions, ScrLaunchOptions.UNIT_FRAME) || mirrorUnit) && !help) {
            throw Exceptions.newIllegalArgumentException("--image-animation requires --focus-unit and cannot combine with manual frame or " +
                                                         "mirror options.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.IMAGE_STEPS) && imageAnimation < 0 && !help) {
            throw Exceptions.newIllegalArgumentException("--image-steps requires --image-animation.");
        }

        if ((!Float.isNaN(cameraX) || !Float.isNaN(zoom)) && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--camera and --zoom require --replay.");
        }

        if (consolePlayer >= 0 && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--console requires --replay without map or unit inspection.");
        }

        if (!Float.isNaN(pointerX) && replayPath == null && meleeMap == null && !help) {
            throw Exceptions.newIllegalArgumentException("--pointer requires --replay, --melee, --ums or --campaign.");
        }

        // The run's options first, then only the launch options actually given. A hidden run and --help start from the defaults and keep the
        // menus' choices for this run only.
        OptionStore store = hidden || help || run == null ? OptionStore.createDefaults() : run;
        SettingValues values = store.getOptions();
        boolean extendedUnitLimits = DEFAULT_EXTENDED_UNIT_LIMITS;
        boolean customHotkeys = DEFAULT_CUSTOM_HOTKEYS;
        boolean logFile = !hidden && DEFAULT_LOG_FILE;
        String dataFolder = null;

        // A hidden run opens no tips at a mission start and writes no log file.
        if (hidden) {
            values.set(ScrOptions.SHOW_TIPS, false);
            values.set(ScrOptions.LOG_FILE, false);
        }

        try {
            // The data folder is checked before any option is used: a folder that is not a path ignores all options.
            dataFolder = readDataFolder(values);

            if (!isGiven(launchOptions, ScrLaunchOptions.RENDERER)) {
                renderer = values.get(ScrOptions.RENDERER);
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.HD_SKIN)) {
                hdSkin = ClientValuesUtils.parseHdSkin(ScrOptions.HD_SKIN.getName(), values.get(ScrOptions.HD_SKIN));
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.HD_LIGHTING)) {
                hdLighting = values.get(ScrOptions.HD_LIGHTING);
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.AUDIO)) {
                audioSet = values.get(ScrOptions.AUDIO_SET);
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.MAP_COMPATIBILITY)) {
                mapCompatibility = values.get(ScrOptions.MAP_COMPATIBILITY);
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.SPEED)) {
                speedIndex = ReplayPlayback.parseSpeed(values.get(ScrOptions.REPLAY_SPEED));
            }

            if (!isGiven(launchOptions, ScrLaunchOptions.LOG_LEVEL)) {
                logLevel = values.get(ScrOptions.LOG_LEVEL);
            }

            extendedUnitLimits = values.get(ScrOptions.EXTENDED_UNIT_LIMITS);
            customHotkeys      = values.get(ScrOptions.CUSTOM_HOTKEYS);
            logFile            = values.get(ScrOptions.LOG_FILE);
        } catch (RuntimeException exception) {
            LOGGER.warning("OPTIONS IGNORED: {0}", exception.getMessage());

            // The client runs with the defaults, which the menus show and keep for this run only.
            store  = OptionStore.createDefaults(store.getEngineSettings());
            values = store.getOptions();
        }

        if (dataDirectory == null) {
            dataDirectory = layout.resolveDataDirectory(dataFolder);
        }

        Melee meleeGame = meleeMap == null ? null : new Melee(meleeMap, campaign, ums != null, lan,
                                                              readText(launchOptions, ScrLaunchOptions.NAME, DEFAULT_PLAYER_NAME),
                                                              readText(launchOptions, ScrLaunchOptions.RACE, DEFAULT_MELEE_RACE),
                                                              readInteger(launchOptions, ScrLaunchOptions.SLOT, 0),
                                                              readText(launchOptions, ScrLaunchOptions.COMPUTER, DEFAULT_MELEE_COMPUTERS),
                                                              readInteger(launchOptions, ScrLaunchOptions.GAME_SPEED, GameSpeed.FASTEST),
                                                              save == null ? null : layout.resolveUserPath(Path.of(save)));

        // Check the races of a LAN game before its room opens.
        if (meleeGame != null && meleeGame.isLan()) {
            MeleeGameSetup.parseRace(meleeGame.getRace());
            meleeGame.parseComputerRaces();
        }

        ClientOptions created = new ClientOptions(layout,
                                                  dataDirectory,
                                                  replayPath,
                                                  screenshotPath,
                                                  frameLimit,
                                                  previewSteps,
                                                  focusUnit, unitFrame, mirrorUnit,
                                                  imageAnimation, imageSteps,
                                                  hidden,
                                                  inspectMap || focusUnit >= 0,
                                                  playRequested,
                                                  speedIndex,
                                                  seekFrames,
                                                  help,
                                                  cameraX, cameraY, zoom,
                                                  requestedRenderer == null ? GraphicsRequest.createChosen(renderer)
                                                                            : GraphicsRequest.createExact(requestedRenderer),
                                                  hdLighting,
                                                  hdSkin,
                                                  consolePlayer, consoleReplayControls,
                                                  pointerX, pointerY,
                                                  debugLayers,
                                                  windowWidth, windowHeight,
                                                  locale,
                                                  commands,
                                                  meleeGame,
                                                  store);

        created.audioSet = audioSet;

        created.extendedUnitLimits = extendedUnitLimits;
        created.customHotkeys      = customHotkeys;

        created.vsyncOverride          = launchOptions.find(ScrLaunchOptions.VSYNC.getKey());
        created.frameRateLimitOverride = launchOptions.find(ScrLaunchOptions.MAXIMUM_FPS.getKey());

        created.logLevel = logLevel;
        created.logFile  = logFile;

        created.contentScale = contentScale;

        created.mapCompatibility = mapCompatibility;

        // The live values: the run's display settings and options first, then only the launch options actually given.
        created.graphics.setVsync(store.getVsync());
        created.graphics.setWindowMode(store.getWindowMode());

        for (LiveOption<?> option : LIVE_OPTIONS.values()) {
            option.apply(created, values);
        }

        created.applyLaunchOptions(launchOptions, hidden || window != null);

        // The menus' later choices apply as they are kept.
        values.addListener(created::applyOption);
        store.getEngineSettings().addListener(created::applyOption);

        return created;
    }

    /**
     * Returns the game frames a launch {@code /wait N} command ({@code --command}) holds the remaining launch commands for.
     *
     * @param command the launch command
     * @return the frame count, or {@code -1} if the command is not a launch wait
     * @throws IllegalArgumentException if the frame count is not a long integer
     */
    public static long getLaunchWaitFrames(@NotNull String command) {
        if (!command.matches(LAUNCH_WAIT_PATTERN)) {
            return NO_LAUNCH_WAIT;
        }

        return ClientValuesUtils.parseLong(COMMAND_OPTION, command.substring(LAUNCH_WAIT_PREFIX.length()));
    }


    /**
     * Creates the options the client applies while it runs: the graphics, sound and interface values, the mouse confinement, the hotkeys and
     * the game speed.
     *
     * @return the options by key
     */
    private static @NotNull Map<SettingKey<?>, LiveOption<?>> createLiveOptions() {
        List<LiveOption<?>> options = List.of(
                new LiveOption<>(ScrOptions.FRAME_RATE_LIMIT_ENABLED, (client, value) -> client.graphics.setFrameRateLimitEnabled(value)),
                new LiveOption<>(ScrOptions.FRAME_RATE_LIMIT, (client, value) -> client.graphics.setFrameRateLimit(value)),
                new LiveOption<>(ScrOptions.SMOOTH_TURNING, (client, value) -> client.graphics.setSmoothTurning(value)),
                new LiveOption<>(ScrOptions.SHADOW_STACKING, (client, value) -> client.graphics.setShadowStacking(value)),
                new LiveOption<>(ScrOptions.ENVIRONMENT_EFFECTS, (client, value) -> client.graphics.setEnvironmentEffects(value)),
                new LiveOption<>(ScrOptions.SD_FILTER_MODE, (client, value) -> client.graphics.setSdFilterMode(value)),
                new LiveOption<>(ScrOptions.ORIGINAL_ASPECT_RATIO, (client, value) -> client.graphics.setOriginalAspectRatio(value)),
                new LiveOption<>(ScrOptions.GAMMA, (client, value) -> client.graphics.setGamma(value)),
                new LiveOption<>(ScrOptions.MUSIC_VOLUME, (client, value) -> client.sound.setMusicVolume(value)),
                new LiveOption<>(ScrOptions.MUSIC_ENABLED, (client, value) -> client.sound.setMusicEnabled(value)),
                new LiveOption<>(ScrOptions.SOUND_EFFECTS_VOLUME, (client, value) -> client.sound.setSoundEffectsVolume(value)),
                new LiveOption<>(ScrOptions.SOUND_EFFECTS_ENABLED, (client, value) -> client.sound.setSoundEffectsEnabled(value)),
                new LiveOption<>(ScrOptions.UNIT_SPEECH, (client, value) -> client.sound.setUnitSpeech(value)),
                new LiveOption<>(ScrOptions.UNIT_ACKNOWLEDGMENTS, (client, value) -> client.sound.setUnitAcknowledgments(value)),
                new LiveOption<>(ScrOptions.BUILDING_SOUNDS, (client, value) -> client.sound.setBuildingSounds(value)),
                new LiveOption<>(ScrOptions.SOUND_IN_BACKGROUND, (client, value) -> client.sound.setSoundInBackground(value)),
                new LiveOption<>(ScrOptions.GAME_SUBTITLES, (client, value) -> client.sound.setGameSubtitles(value)),
                new LiveOption<>(ScrOptions.CINEMATIC_SUBTITLES, (client, value) -> client.sound.setCinematicSubtitles(value)),
                new LiveOption<>(ScrOptions.ORIGINAL_UNIT_VOICES, (client, value) -> client.sound.setOriginalUnitVoices(value)),
                new LiveOption<>(ScrOptions.ORIGINAL_CAMPAIGN, (client, value) -> client.sound.setOriginalCampaign(value)),
                new LiveOption<>(ScrOptions.MOUSE_CONFINE, (client, value) -> client.noGrab = !value),
                new LiveOption<>(ScrOptions.MOUSE_SENSITIVITY_ENABLED, (client, value) -> client.interfaceSettings.setMouseSensitivityEnabled(value)),
                new LiveOption<>(ScrOptions.MOUSE_SENSITIVITY, (client, value) -> client.interfaceSettings.setMouseSensitivity(value)),
                new LiveOption<>(ScrOptions.MOUSE_SCALING, (client, value) -> client.interfaceSettings.setMouseScaling(value)),
                new LiveOption<>(ScrOptions.HARDWARE_CURSOR, (client, value) -> client.interfaceSettings.setHardwareCursor(value)),
                new LiveOption<>(ScrOptions.KEY_SCROLL, (client, value) -> client.interfaceSettings.setKeyScroll(value)),
                new LiveOption<>(ScrOptions.MOUSE_SCROLL, (client, value) -> client.interfaceSettings.setMouseScroll(value)),
                new LiveOption<>(ScrOptions.HOTKEY_PROFILE, (client, value) -> client.hotkeyProfile = toHotkeyProfile(value)),
                new LiveOption<>(ScrOptions.HOTKEYS, (client, value) -> client.hotkeys = Map.copyOf(HotkeyBindingsUtils.fromBindings(value))),
                new LiveOption<>(ScrOptions.GAME_SPEED, (client, value) -> client.gameSpeed = value),
                new LiveOption<>(ScrOptions.SHOW_FRAME_RATE, (client, value) -> client.interfaceSettings.setFrameRateShown(value)),
                new LiveOption<>(ScrOptions.SHOW_TURN_RATE, (client, value) -> client.interfaceSettings.setTurnRateShown(value)),
                new LiveOption<>(ScrOptions.GAME_TIMER, (client, value) -> client.interfaceSettings.setGameTimer(value)),
                new LiveOption<>(ScrOptions.TIP_NUMBER, (client, value) -> client.interfaceSettings.setTipNumber(value)),
                new LiveOption<>(ScrOptions.SHOW_TIPS, (client, value) -> client.interfaceSettings.setTipsShown(value)),
                new LiveOption<>(ScrOptions.COLOR_CYCLING, (client, value) -> client.interfaceSettings.setColorCycling(value)),
                new LiveOption<>(ScrOptions.UNIT_PORTRAITS, (client, value) -> client.interfaceSettings.setUnitPortraits(value)),
                new LiveOption<>(ScrOptions.CONSOLE_SPLIT, (client, value) -> client.interfaceSettings.setConsoleSplit(value)),
                new LiveOption<>(ScrOptions.SHOW_ACTIONS_PER_MINUTE, (client, value) -> client.interfaceSettings.setActionsPerMinuteShown(value)),
                new LiveOption<>(ScrOptions.ACTIONS_PER_MINUTE_ALERT,
                                 (client, value) -> client.interfaceSettings.setActionsPerMinuteAlertEnabled(value)),
                new LiveOption<>(ScrOptions.ACTIONS_PER_MINUTE_ALERT_THRESHOLD,
                                 (client, value) -> client.interfaceSettings.setActionsPerMinuteAlertThreshold(value)),
                new LiveOption<>(ScrOptions.ACTIONS_PER_MINUTE_ALERT_COLOR,
                                 (client, value) -> client.interfaceSettings.setActionsPerMinuteAlertColorEnabled(value)),
                new LiveOption<>(ScrOptions.ACTIONS_PER_MINUTE_ALERT_SOUND,
                                 (client, value) -> client.interfaceSettings.setActionsPerMinuteAlertSoundEnabled(value))
        );

        Map<SettingKey<?>, LiveOption<?>> byKey = new LinkedHashMap<>();

        for (LiveOption<?> option : options) {
            byKey.put(option.key, option);
        }

        return Collections.unmodifiableMap(byKey);
    }

    private static boolean isSet(@NotNull SettingValues launchOptions, @NotNull BooleanSetting option) {
        return Boolean.TRUE.equals(launchOptions.find(option.getKey()));
    }

    private static boolean isGiven(@NotNull SettingValues launchOptions, @NotNull SettingDefinition<?> option) {
        return launchOptions.hasValue(option.getKey());
    }

    /**
     * Reads the data folder of the options ({@link ScrOptions#DATA_FOLDER}).
     *
     * @param values the run's options
     * @return the folder as written, or {@code null} without a value
     * @throws IllegalArgumentException if the folder is not a valid path
     */
    private static @Nullable String readDataFolder(@NotNull SettingValues values) {
        String folder = values.find(ScrOptions.DATA_FOLDER);

        if (folder != null) {
            try {
                Path.of(folder);
            } catch (InvalidPathException exception) {
                throw Exceptions.newIllegalArgumentException(exception, "{0} is not a valid path: {1}", ScrOptions.DATA_FOLDER, folder);
            }
        }

        return folder;
    }

    /**
     * Converts a choice of {@link ScrOptions#HOTKEY_PROFILE} to its hotkey profile name.
     *
     * @param choice the choice of {@link ScrOptions#HOTKEY_PROFILE}, in lower case
     * @return the profile name with its canonical spelling
     */
    private static @NotNull String toHotkeyProfile(@NotNull String choice) {
        return choice.equalsIgnoreCase(HotkeyProfile.NO_HOTKEYS) ? HotkeyProfile.NO_HOTKEYS : HotkeyProfile.DEVICE;
    }

    private static boolean readFlag(@NotNull SettingValues launchOptions, @NotNull BooleanSetting option, boolean absent) {
        Boolean value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    private static int readInteger(@NotNull SettingValues launchOptions, @NotNull IntegerSetting option, int absent) {
        Integer value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    private static @NotNull String readText(@NotNull SettingValues launchOptions, @NotNull StringSetting option, @NotNull String absent) {
        String value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    /**
     * Reads a positive finite scale of a launch option, as a {@code float}.
     *
     * @param launchOptions the values of the launch options
     * @param option        the scale option
     * @param name          the option name of the failure message
     * @param absent        the scale without a value
     * @return the scale, or {@code absent} without a value
     * @throws IllegalArgumentException if the scale is not positive and finite
     */
    private static float readScale(@NotNull SettingValues launchOptions, @NotNull DecimalSetting option, @NotNull String name, float absent) {
        Double value = launchOptions.find(option.getKey());

        if (value == null) {
            return absent;
        }

        float scale = value.floatValue();

        if (!Float.isFinite(scale) || scale <= 0) {
            throw Exceptions.newIllegalArgumentException("{0} must be a positive finite scale.", name);
        }

        return scale;
    }

    private final @NotNull InstallLayout installLayout;

    private @NotNull String hotkeyProfile;
    private @NotNull Map<Integer, Integer> hotkeys;

    private @NotNull SoundPathResolver.AudioSet audioSet;

    private boolean extendedUnitLimits;
    private boolean customHotkeys;
    private int gameSpeed;

    private final @NotNull GraphicsSettings graphics;
    private GraphicsSettings.@Nullable Vsync vsyncOverride;
    private @Nullable Integer frameRateLimitOverride;

    private final @NotNull SoundSettings sound;
    private final @NotNull InterfaceSettings interfaceSettings;

    private @NotNull LogLevel logLevel;
    private boolean logFile;

    private final @NotNull InstallLayout.DataDirectory dataDirectory;

    private final @Nullable Path replayPath;
    private final @Nullable Path screenshotPath;

    private final int frameLimit;
    private final int previewSteps;

    private final int focusUnit;
    private final int unitFrame;
    private final boolean mirrorUnit;

    private final int imageAnimation;
    private final int imageSteps;

    private final boolean hidden;
    private float contentScale;
    private boolean noGrab;

    private boolean mapCompatibility;

    private final boolean inspectMap;
    private final boolean playRequested;
    private final int speedIndex;
    private final long @NotNull [] seekFrames;

    private final boolean help;

    private final float cameraX;
    private final float cameraY;
    private final float zoom;

    private final @NotNull GraphicsRequest graphicsRequest;
    private boolean hdLighting;
    private final @Nullable String hdSkin;

    private final int consolePlayer;
    private final boolean consoleReplayControls;

    private final float pointerX;
    private final float pointerY;

    private final @Nullable String debugLayers;

    private final int windowWidth;
    private final int windowHeight;

    private final @Nullable String locale;

    private final @NotNull List<String> commands;

    private final @Nullable Melee melee;

    private final @NotNull OptionStore optionStore;

    /**
     * Creates a {@link ClientOptions} instance. The seek frames and commands are copied.
     *
     * @param installLayout         the selected install layout
     * @param dataDirectory         the data directory and its configuration source
     * @param replayPath            the replay path, or {@code null} when absent
     * @param screenshotPath        the screenshot path, or {@code null} when absent
     * @param frameLimit            the frames to run, {@code 0} for no limit
     * @param previewSteps          the preview step count
     * @param focusUnit             the CHK placement index of the unit to preview, or {@code -1} for none
     * @param unitFrame             the unit preview frame
     * @param mirrorUnit            whether the unit preview is mirrored
     * @param imageAnimation        the iscript animation to preview, or {@code -1} for none
     * @param imageSteps            the iscript preview step count
     * @param hidden                whether the client runs without a visible window
     * @param inspectMap            whether map inspection is enabled
     * @param playRequested         whether replay playback starts immediately
     * @param speedIndex            the replay playback speed index
     * @param seekFrames            the seek frames, copied on construction
     * @param help                  whether usage help was requested
     * @param cameraX               the initial camera x-coordinate
     * @param cameraY               the initial camera y-coordinate
     * @param zoom                  the initial camera zoom
     * @param graphicsRequest       the graphics the run starts with
     * @param hdLighting            whether HD lighting is enabled
     * @param hdSkin                the HD skin, or {@code null} for the default animations
     * @param consolePlayer         the player slot whose console shows from startup, or {@code -1} for none
     * @param consoleReplayControls whether the console shows replay controls
     * @param pointerX              the initial pointer x-coordinate
     * @param pointerY              the initial pointer y-coordinate
     * @param debugLayers           the requested debug layers, or {@code null} when absent
     * @param windowWidth           the initial window width
     * @param windowHeight          the initial window height
     * @param locale                the requested locale, or {@code null} when absent
     * @param commands              the startup commands, copied on construction
     * @param melee                 the game creation options, or {@code null} when absent
     * @param optionStore           the store of the run's options and engine settings
     */
    private ClientOptions(@NotNull InstallLayout installLayout,
                          @NotNull InstallLayout.DataDirectory dataDirectory,
                          @Nullable Path replayPath,
                          @Nullable Path screenshotPath,
                          int frameLimit,
                          int previewSteps,
                          int focusUnit, int unitFrame, boolean mirrorUnit,
                          int imageAnimation, int imageSteps,
                          boolean hidden,
                          boolean inspectMap,
                          boolean playRequested,
                          int speedIndex,
                          long @NotNull [] seekFrames,
                          boolean help,
                          float cameraX, float cameraY, float zoom,
                          @NotNull GraphicsRequest graphicsRequest,
                          boolean hdLighting,
                          @Nullable String hdSkin,
                          int consolePlayer, boolean consoleReplayControls,
                          float pointerX, float pointerY,
                          @Nullable String debugLayers,
                          int windowWidth, int windowHeight,
                          @Nullable String locale,
                          @NotNull List<String> commands,
                          @Nullable Melee melee,
                          @NotNull OptionStore optionStore) {
        this.installLayout = installLayout;

        this.hotkeyProfile = HotkeyProfile.DEVICE;
        this.hotkeys       = Map.of();

        this.audioSet = DEFAULT_AUDIO_SET;

        this.extendedUnitLimits = DEFAULT_EXTENDED_UNIT_LIMITS;
        this.customHotkeys      = DEFAULT_CUSTOM_HOTKEYS;
        this.gameSpeed          = DEFAULT_GAME_SPEED;

        this.graphics               = new GraphicsSettings();
        this.vsyncOverride          = null;
        this.frameRateLimitOverride = null;

        this.sound             = new SoundSettings();
        this.interfaceSettings = new InterfaceSettings();

        this.logLevel = DEFAULT_LOG_LEVEL;
        this.logFile  = false;

        this.dataDirectory = dataDirectory;

        this.replayPath     = replayPath;
        this.screenshotPath = screenshotPath;

        this.frameLimit   = frameLimit;
        this.previewSteps = previewSteps;

        this.focusUnit  = focusUnit;
        this.unitFrame  = unitFrame;
        this.mirrorUnit = mirrorUnit;

        this.imageAnimation = imageAnimation;
        this.imageSteps     = imageSteps;

        this.hidden       = hidden;
        this.contentScale = 1;
        this.noGrab       = !DEFAULT_MOUSE_CONFINE;

        this.mapCompatibility = DEFAULT_MAP_COMPATIBILITY;

        this.inspectMap    = inspectMap;
        this.playRequested = playRequested;
        this.speedIndex    = speedIndex;
        this.seekFrames    = seekFrames.clone();

        this.help = help;

        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.zoom    = zoom;

        this.graphicsRequest = graphicsRequest;
        this.hdLighting      = hdLighting;
        this.hdSkin          = hdSkin;

        this.consolePlayer         = consolePlayer;
        this.consoleReplayControls = consoleReplayControls;

        this.pointerX = pointerX;
        this.pointerY = pointerY;

        this.debugLayers = debugLayers;

        this.windowWidth  = windowWidth;
        this.windowHeight = windowHeight;

        this.locale = locale;

        this.commands = List.copyOf(commands);

        this.melee = melee;

        this.optionStore = optionStore;
    }

    /**
     * @return the data directory: {@code --data}, else the option {@code paths.data}, the JVM property {@code sc4j.data} or the default folder
     */
    public @NotNull Path getGameDirectory() {
        return this.dataDirectory.getPath();
    }

    /**
     * @return the data directory with the setting it came from
     */
    @NotNull InstallLayout.DataDirectory getDataDirectory() {
        return this.dataDirectory;
    }

    /**
     * @return the client's folders in the mod's files
     */
    public @NotNull InstallLayout getInstallLayout() {
        return this.installLayout;
    }

    /**
     * @return the requested replay path, or {@code null}
     */
    public @Nullable Path getReplayPath() {
        return this.replayPath;
    }

    /**
     * @return the screenshot output path, or {@code null}
     */
    public @Nullable Path getScreenshotPath() {
        return this.screenshotPath;
    }

    /**
     * @return the configured frame limit
     */
    public int getFrameLimit() {
        return this.frameLimit;
    }

    /**
     * @return the configured preview step count
     */
    public int getPreviewSteps() {
        return this.previewSteps;
    }

    /**
     * @return the CHK placement index of the unit selected for preview, or {@code -1} for none
     */
    public int getFocusUnit() {
        return this.focusUnit;
    }

    /**
     * @return the configured unit preview frame
     */
    public int getUnitFrame() {
        return this.unitFrame;
    }

    /**
     * @return the iscript animation selected for preview, or {@code -1} for none
     */
    public int getImageAnimation() {
        return this.imageAnimation;
    }

    /**
     * @return the configured iscript preview step count
     */
    public int getImageSteps() {
        return this.imageSteps;
    }

    /**
     * @return {@code true} if the unit preview is mirrored, {@code false} otherwise
     */
    public boolean isMirrorUnit() {
        return this.mirrorUnit;
    }

    /**
     * @return {@code true} if the client window is hidden, {@code false} otherwise
     */
    public boolean isHidden() {
        return this.hidden;
    }

    /**
     * Returns the display scale of the hidden window's monitor. The hidden window is its size times this scale in pixels, as a visible window is
     * on a monitor of that scale.
     *
     * @return the display scale of the hidden window's monitor ({@code --content-scale}, default {@code 1})
     */
    public float getContentScale() {
        return this.contentScale;
    }

    /**
     * @return {@code true} if replay playback starts at game speed after loading and the client exits when it stops, {@code false} otherwise
     */
    public boolean isPlayRequested() {
        return this.playRequested;
    }

    /**
     * @return the initial playback speed index
     */
    public int getSpeedIndex() {
        return this.speedIndex;
    }

    /**
     * @return the completed frame to reach after loading, or {@code -1} for none
     */
    public long getSeekFrame() {
        return this.seekFrames.length == 0 ? -1 : this.seekFrames[0];
    }

    /**
     * Returns the timeline targets from {@code --seek}, reached one after another in either direction.
     *
     * @return the targets in command-line order, empty for none
     */
    public long @NotNull [] getSeekFrames() {
        return this.seekFrames.clone();
    }

    /**
     * @return {@code true} if map inspection is requested, {@code false} otherwise
     */
    public boolean isInspectMap() {
        return this.inspectMap;
    }

    /**
     * @return {@code true} if command-line help is requested, {@code false} otherwise
     */
    public boolean isHelp() {
        return this.help;
    }

    /**
     * @return the requested initial camera center x-coordinate in map pixels, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraX() {
        return this.cameraX;
    }

    /**
     * @return the requested initial camera center y-coordinate in map pixels, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraY() {
        return this.cameraY;
    }

    /**
     * @return the requested initial screen pixels per map pixel, or {@link Float#NaN} for the default
     */
    public float getZoom() {
        return this.zoom;
    }

    /**
     * Returns the HD scene asset quality the run starts with: the one {@code --renderer} names, else for the HD graphics of the options (the
     * default) the quality the graphics device takes ({@link GraphicsChoice#selectHdQuality}).
     *
     * @param videoMemory the video memory the graphics device reports in bytes, {@code 0} if it reports none
     * @return the HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getSceneQuality(long videoMemory) {
        return this.graphicsRequest.resolveQuality(videoMemory);
    }

    /**
     * Returns the HD scene asset quality the run starts with before the graphics device is known ({@link #getSceneQuality} on a device that
     * reports no video memory).
     *
     * @return the HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getInitialSceneQuality() {
        return this.getSceneQuality(UNKNOWN_VIDEO_MEMORY);
    }

    /**
     * @return {@code true} if the HD renderer uses deferred lighting, {@code false} otherwise ({@code --hd-lighting on} by default)
     */
    public boolean isHdLighting() {
        return this.hdLighting;
    }

    /**
     * Sets the HD lighting path (the options popup's Real-Time Lighting); the client applies it at once.
     *
     * @param hdLighting {@code true} for the deferred lighting path
     */
    public void setHdLighting(boolean hdLighting) {
        this.hdLighting = hdLighting;
    }

    /**
     * @return the HD unit skin folder selected by {@code --hd-skin} ({@code PreSale} or {@code Carbot}), or {@code null} for the default animations
     */
    public @Nullable String getHdSkin() {
        return this.hdSkin;
    }

    /**
     * @return the player slot whose in-game console is shown from startup, or {@code -1} for none
     */
    public int getConsolePlayer() {
        return this.consolePlayer;
    }

    /**
     * @return {@code true} if the console shows replay controls instead of the player's command card, {@code false} otherwise
     */
    public boolean isConsoleReplayControls() {
        return this.consoleReplayControls;
    }

    /**
     * @return the fixed pointer column in framebuffer pixels that stands in for the mouse, or {@link Float#NaN} to follow the mouse
     */
    public float getPointerX() {
        return this.pointerX;
    }

    /**
     * @return the fixed pointer row in framebuffer pixels, or {@link Float#NaN} to follow the mouse
     */
    public float getPointerY() {
        return this.pointerY;
    }

    /**
     * @return the debug layers shown from startup as a comma-separated list of {@code /debug} arguments, or {@code null} for none
     */
    public @Nullable String getDebugLayers() {
        return this.debugLayers;
    }

    /**
     * @return the window width in pixels
     */
    public int getWindowWidth() {
        return this.windowWidth;
    }

    /**
     * @return the window height in pixels
     */
    public int getWindowHeight() {
        return this.windowHeight;
    }

    /**
     * @return the game locale such as {@code koKR} for interface text and speech ({@code --locale}), or {@code null} for the installed locale
     */
    public @Nullable String getLocale() {
        return this.locale;
    }

    /**
     * @return the prompt commands ({@code --command}, repeatable) run after each command-line seek
     */
    public @NotNull List<String> getCommands() {
        return this.commands;
    }

    /**
     * @return the single-player or LAN game to start instead of a replay, or {@code null}
     */
    public @Nullable Melee getMelee() {
        return this.melee;
    }

    /**
     * @return the active hotkey profile ({@code input.hotkeyProfile}, default {@code $device})
     */
    public @NotNull String getHotkeyProfile() {
        return this.hotkeyProfile;
    }

    /**
     * @return the hotkey overrides of the options by {@code stat_txt} ID ({@code input.hotkeys})
     */
    public @NotNull Map<Integer, Integer> getHotkeys() {
        return this.hotkeys;
    }

    /**
     * @return {@code true} if maps load with the relaxed {@code 1.16}-era rules ({@code --map-compat}), {@code false} otherwise
     */
    public boolean isMapCompatibility() {
        return this.mapCompatibility;
    }

    /**
     * @return {@code true} if the cursor is left free ({@code --no-grab}, for debugging), {@code false} otherwise (confined to the window)
     */
    public boolean isNoGrab() {
        return this.noGrab;
    }

    /**
     * @return the selected remastered or classic sound set, independent of the renderer
     */
    public @NotNull SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * @return the configured game speed, or the default speed when no setting overrides it
     */
    public int getGameSpeed() {
        return this.gameSpeed;
    }

    /**
     * @return {@code true} if created games use extended unit limits, {@code false} otherwise (classic limits)
     */
    public boolean isExtendedUnitLimits() {
        return this.extendedUnitLimits;
    }

    /**
     * @return {@code true} if created games allow player hotkey profiles, {@code false} otherwise (default hotkeys)
     */
    public boolean isCustomHotkeys() {
        return this.customHotkeys;
    }

    /**
     * Returns the store of the run's options and engine settings that keeps the menus' choices. A hidden run, {@code --help}, a client without a
     * run and a run whose options are ignored have a store of the defaults, kept for the run only.
     *
     * @return the store of the menus' choices
     */
    public @NotNull OptionStore getOptionStore() {
        return this.optionStore;
    }

    /**
     * @return the log threshold: {@code --log-level}, else the options' {@code logging.level}, else {@link LogLevel#INFO}
     */
    public @NotNull LogLevel getLogLevel() {
        return this.logLevel;
    }

    /**
     * Returns whether the rolling log file is written. The options' {@code logging.file} selects it, defaulting to {@code true} for visible
     * windows and {@code false} for {@code --hidden} runs.
     *
     * @return {@code true} if the rolling log file under {@code logs/} is written, {@code false} otherwise
     */
    public boolean isLogFileEnabled() {
        return this.logFile;
    }

    /**
     * @return the current display pacing and graphics options
     */
    public @NotNull GraphicsSettings getGraphicsSettings() {
        return this.graphics;
    }

    /**
     * @return the VSync of the {@code --vsync} option for this run only, or {@code null} for the options' VSync
     */
    public GraphicsSettings.@Nullable Vsync getVsyncOverride() {
        return this.vsyncOverride;
    }

    /**
     * Returns the frame rate limit of the {@code --max-fps} option for this run only; {@code 0} turns the options' limit off.
     *
     * @return the frame rate limit of the {@code --max-fps} option, or {@code null} for the options' limit
     */
    public @Nullable Integer getFrameRateLimitOverride() {
        return this.frameRateLimitOverride;
    }

    /**
     * Finds the frame limit of this run in a frame context: the limit of the {@code --max-fps} option, or the frame context's default limit for
     * {@code --max-fps 0}, which turns the options' limit off.
     *
     * @param defaultLimit the default frame limit of the frame context, {@code 0} for none
     * @return the frame limit of this run, or {@code null} for the options' limit
     */
    public @Nullable Integer findFrameLimitOverride(int defaultLimit) {
        Integer override = this.frameRateLimitOverride;

        return override == null || override > 0 ? override : Integer.valueOf(defaultLimit);
    }

    /**
     * Returns the frame rate limit the run paces its frames with: the {@code --max-fps} option's, otherwise the options'
     * ({@link GraphicsSettings#getEffectiveFrameRateLimit}).
     *
     * @return the frame rate limit the run paces its frames with, {@code 0} for none
     */
    public int getEffectiveFrameRateLimit() {
        return this.frameRateLimitOverride != null ? this.frameRateLimitOverride : this.graphics.getEffectiveFrameRateLimit();
    }

    /**
     * @return the current sound options
     */
    public @NotNull SoundSettings getSoundSettings() {
        return this.sound;
    }

    /**
     * @return the in-game interface settings (scroll speeds, frame rate and turns per second display), from the options or the native defaults
     */
    public @NotNull InterfaceSettings getInterfaceSettings() {
        return this.interfaceSettings;
    }


    /**
     * Applies the run's value of an option or engine setting to the live values: the display's vertical sync and window mode, and the options
     * the client applies while it runs. An unchanged value is applied as well, which restores a live value that a launch option changed. An
     * option the client reads only at start, or one without a value, is left as it is.
     *
     * @param key the key of the option or engine setting
     */
    public void applyOption(@NotNull SettingKey<?> key) {
        if (key.equals(EngineSettings.VSYNC)) {
            this.graphics.setVsync(this.optionStore.getVsync());
        } else if (key.equals(EngineSettings.WINDOW_MODE)) {
            this.graphics.setWindowMode(this.optionStore.getWindowMode());
        } else {
            LiveOption<?> option = LIVE_OPTIONS.get(key);

            if (option != null) {
                option.apply(this, this.optionStore.getOptions());
            }
        }
    }

    /**
     * Checks that the data directory holds a StarCraft: Remastered installation and returns it.
     *
     * @return the data directory
     * @throws IOException if the data directory holds no installation; the message names the path tried and how to set it
     */
    public @NotNull Path requireGameDirectory() throws IOException {
        if (!this.dataDirectory.isPresent()) {
            throw Exceptions.newIOException(this.dataDirectory.describeMissing());
        }

        return this.dataDirectory.getPath();
    }

    /**
     * Applies the launch options given for this run over the live values of the options.
     *
     * @param launchOptions the values of the launch options, of {@link ScrLaunchOptions#SCHEMA}
     * @param windowed      whether the run keeps a window: a hidden run or a window size on the command line
     */
    private void applyLaunchOptions(@NotNull SettingValues launchOptions, boolean windowed) {
        if (windowed) {
            this.graphics.setWindowMode(GraphicsSettings.WINDOWED);
        }

        Boolean smoothTurning = launchOptions.find(ScrLaunchOptions.SMOOTH_TURNING.getKey());
        Boolean shadowStacking = launchOptions.find(ScrLaunchOptions.SHADOW_STACKING.getKey());
        Boolean environmentEffects = launchOptions.find(ScrLaunchOptions.ENVIRONMENT_EFFECTS.getKey());
        Integer sdFilterMode = launchOptions.find(ScrLaunchOptions.SD_FILTER.getKey());
        Boolean originalAspectRatio = launchOptions.find(ScrLaunchOptions.ORIGINAL_ASPECT_RATIO.getKey());
        Integer gamma = launchOptions.find(ScrLaunchOptions.GAMMA.getKey());
        String hdConsole = launchOptions.find(ScrLaunchOptions.HD_CONSOLE.getKey());
        Boolean noGrab = launchOptions.find(ScrLaunchOptions.NO_GRAB.getKey());

        if (smoothTurning != null) {
            this.graphics.setSmoothTurning(smoothTurning);
        }

        if (shadowStacking != null) {
            this.graphics.setShadowStacking(shadowStacking);
        }

        if (environmentEffects != null) {
            this.graphics.setEnvironmentEffects(environmentEffects);
        }

        if (sdFilterMode != null) {
            this.graphics.setSdFilterMode(sdFilterMode);
        }

        if (originalAspectRatio != null) {
            this.graphics.setOriginalAspectRatio(originalAspectRatio);
        }

        if (gamma != null) {
            this.graphics.setGamma(gamma);
        }

        // --hd-console overrides the options' Mini-Map Position (consoleSplit: the wide layout is the split one).
        if (hdConsole != null) {
            this.interfaceSettings.setConsoleSplit(!HD_CONSOLE_CENTERED.equals(hdConsole));
        }

        if (noGrab != null) {
            this.noGrab = noGrab;
        }
    }
}
