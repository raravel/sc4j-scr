package org.fogofwarlabs.sc4j.scr;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.ScrClientScene;
import org.fogofwarlabs.sc4j.scr.client.ScrInstallation;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.data.format.casc.BuildInfo;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.extension.ScrToolExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrExtensionRunUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.game.save.ScrSaveFormat;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;

/**
 * Represents the SC:R mod over the player's StarCraft: Remastered installation, the folder of its setting
 * {@value #GAME_FOLDER_SETTING}.
 * <p>
 * The mod refuses every build other than {@value #SUPPORTED_BUILD}, opens the installation ({@link ScrInstallation}) and registers the SC:R
 * client ({@link ScrClientScene} on the engine client shell), the installation's resources ({@link ScrResourceProvider}), the SC:R simulation
 * ({@link Game#register}) with its random generator ({@link LcgRandom}), pools and game system, and the content of the installation's data
 * ({@link GameData#registerContent}). It also registers the playback games of the engine's {@code play-replay} task
 * ({@link ModRegistration#registerPlaybackGames}, {@link Game#FACTORY} with the setup a replay holds, {@link GameSetup#OPTION}), the native
 * replay format ({@link ScrReplayFormat}), which reads a {@code --replay} file and plays it back over the installation's data, and the native
 * saved games of every kind ({@link ScrSaveFormat}). The games of the installation's data use the run's definition
 * ({@link GameData#setGameDefinition}), which the playback games and the replay format set.
 * <p>
 * The client runs on the client platform of the run with the mod's storage folder as its root: its maps, replays, desync dumps
 * ({@code desyncs}), saved games and single player IDs ({@code characters}) live in {@code <install>/userdata/mods/scr/}; its in-game options
 * are the run's options ({@link ScrOptions}) and the log is the runtime's. The installation's build version is added to the mod identity.
 * <p>
 * The text language is the locale of the setting {@value #LOCALE_SETTING} when the installation has it, else English; the setting's default is
 * the option of the user's locale ({@link ModContext#getLocale}), else English. The client shows map texts and the texts of other players as
 * the client extensions of the mod's jar choose ({@link ScrClientExtensionUtils}); the mod's command line tools are those of its tool
 * extensions ({@link ScrToolExtensionUtils}). The game and simulation extensions of the mod's jar hear the run open with the run's work scope
 * and close ({@link ScrExtensionRunUtils}).
 */
public final class ScrMod implements Mod {
    /**
     * The setting naming the StarCraft: Remastered folder, which every mod that declares its shared name uses.
     */
    public static final @NotNull String GAME_FOLDER_SETTING = "gameFolder";

    /**
     * The setting naming the text language, such as {@code koKR}; its default follows the user's locale ({@link ModContext#getLocale}).
     */
    public static final @NotNull String LOCALE_SETTING = "locale";
    /**
     * The key of the text language setting ({@value #LOCALE_SETTING}) in the run's settings ({@link ModContext#getSettings}).
     */
    public static final @NotNull SettingKey<String> LOCALE_KEY = SettingKey.of(LOCALE_SETTING, String.class);

    /**
     * The only StarCraft: Remastered build the mod runs with.
     */
    public static final @NotNull String SUPPORTED_BUILD = "1.23.10.13515";

    private static final @NotNull SettingKey<Path> GAME_FOLDER_KEY = SettingKey.of(GAME_FOLDER_SETTING, Path.class);
    private static final @NotNull String BUILD_INFO_FILE = ".build.info";

    /**
     * Describes the run's identity as the runtime's {@code IDENTITY} line does, with the full content and data digests.
     *
     * @param identity the run's identity
     * @return the description
     */
    private static @NotNull String describeBuild(@NotNull SessionIdentity identity) {
        return identity.getModId() + " " + identity.getModVersion() + " (engine " + identity.getEngineVersion() +
               ", content " + HexFormat.of().formatHex(identity.getContentDigest()) +
               ", data " + HexFormat.of().formatHex(identity.getDataDigest()) + ")";
    }

    /**
     * Registers what the mod adds to the engine over an opened installation.
     *
     * @param registration  receives the mod's registrations
     * @param installation  the opened installation
     * @param buildInfo     the build information of the installation
     * @param locale        the installed text locale
     * @param textPresenter how the client shows map texts and the texts of other players
     */
    private static void register(@NotNull ModRegistration registration,
                                 @NotNull ScrInstallation installation, @NotNull BuildInfo buildInfo,
                                 @NotNull String locale, @NotNull ScrTextPresenter textPresenter) {
        GameData data = installation.getGameData();

        registration.addIdentityData(buildInfo.getVersion().getBytes(StandardCharsets.UTF_8));
        registration.registerResourceProvider(installation.getResources());
        registration.registerClient(client -> ScrClientScene.create(client, installation, locale, textPresenter,
                                                                    describeBuild(client.getRun().getIdentity())));
        registration.registerOptions(ScrOptions.SCHEMA);
        registration.registerLaunchOptions(ScrLaunchOptions.SCHEMA, ScrLaunchOptions.ALIASES);

        Game.register(registration.getGameDefinition());
        data.registerContent(registration.getGameDefinition());

        registration.registerPlaybackGames(definition -> {
            data.setGameDefinition(definition);

            return Game.FACTORY::createGame;
        });
        registration.registerReplayFormat(fileContext -> {
            data.setGameDefinition(fileContext.getGameDefinition());

            return new ScrReplayFormat(data);
        });

        for (SaveGameKind kind : SaveGameKind.values()) {
            registration.registerSaveFormat(identity -> new ScrSaveFormat(kind));
        }

        ScrToolExtensionUtils.registerTools(registration);
    }


    private @Nullable ScrInstallation installation;

    /**
     * Creates a {@link ScrMod} instance; the runtime calls {@link #load} next.
     */
    public ScrMod() {
        this.installation = null;
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the mod refuses the run, for example for unsupported external data
     * @implSpec Reads the {@code .build.info} of the installation and refuses every build other than {@value #SUPPORTED_BUILD}; then opens the
     *         installation and its data, adds the installation's build version to the identity, registers the installation's resource provider,
     *         the client scene with the text presenter of the mod's client extensions, the client's options ({@link ScrOptions}), the SC:R
     *         simulation and the content of the installation's data, the playback games, the native replay format, the native save format
     *         of each {@link SaveGameKind} and the tools of the mod's tool extensions ({@link ScrToolExtensionUtils}); then tells the game and the
     *         simulation extensions that the run opens. The installation is closed again if the registration or an extension fails.
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        SettingValues settings = context.getSettings();

        if (!settings.hasValue(GAME_FOLDER_KEY)) {
            throw ModException.create("The mod {0} has no StarCraft: Remastered folder (setting {1}).",
                                      context.getManifest().getId(), GAME_FOLDER_SETTING);
        }

        Path installation = settings.get(GAME_FOLDER_KEY);
        Path buildInfoFile = installation.resolve(BUILD_INFO_FILE);
        BuildInfo buildInfo;

        try {
            buildInfo = BuildInfo.readFrom(buildInfoFile);
        } catch (IOException | IllegalArgumentException exception) {
            throw ModException.create(exception, "The StarCraft: Remastered installation {0} has no readable {1}: {2}",
                                      installation, BUILD_INFO_FILE, exception.getMessage());
        }

        if (!SUPPORTED_BUILD.equals(buildInfo.getVersion())) {
            throw ModException.create("StarCraft: Remastered {0} in {1} is not supported; the SC:R mod runs with build {2} only.",
                                      buildInfo.getVersion(), installation, SUPPORTED_BUILD);
        }

        context.getLogger().info("SC:R INSTALLATION: {0} (build {1})", installation, buildInfo.getVersion());

        String chosenLocale = settings.get(LOCALE_KEY);
        String locale = GameLocaleUtils.selectInstalled(chosenLocale, installation);
        ScrTextPresenter textPresenter = ScrClientExtensionUtils.createTextPresenter(context);

        context.getLogger().info("SC:R LOCALE: {0} for {1} in {2}", locale, chosenLocale, installation);

        ScrInstallation opened;

        try {
            opened = ScrInstallation.open(installation, context.getWork().getCompute());
        } catch (IOException exception) {
            throw ModException.create(exception, "The StarCraft: Remastered installation {0} cannot be read: {1}",
                                      installation, exception.getMessage());
        }

        try {
            this.installation = opened;

            register(registration, opened, buildInfo, locale, textPresenter);
            ScrExtensionRunUtils.openRun(context.getWork());
        } catch (RuntimeException | Error exception) {
            this.installation = null;

            try {
                opened.close();
            } catch (RuntimeException | Error closeFailure) {
                exception.addSuppressed(closeFailure);
            }

            throw exception;
        }
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     *
     * @implSpec The client application releases its own resources when it returns and leaves the installation open. The simulation and then
     *         the game extensions hear the run close; the installation (its data, storage and resource provider) is closed last, by the mod that
     *         opened it.
     */
    @Override
    public void close() {
        ScrInstallation opened = this.installation;

        if (opened != null) {
            this.installation = null;

            ScrExtensionRunUtils.closeRun();
            opened.close();
        }
    }
}
