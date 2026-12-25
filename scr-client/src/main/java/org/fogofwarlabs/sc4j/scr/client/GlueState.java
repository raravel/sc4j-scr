package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.client.glue.*;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.LanLaunch;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueLoadPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * Keeps menu resources, resume state and staged start failures across client games.
 */
final class GlueState implements ClientState {
    private static final @NotNull Logger LOGGER = Logger.of(GlueState.class);

    /**
     * The network text key of the replay-load error.
     */
    private static final @NotNull String REPLAY_LOAD_ERROR = "strERROR_LOAD_MAP";

    /**
     * Selects the graphics of the whole client ({@code Main.selectGraphicsQuality}).
     */
    interface GraphicsSelection {
        /**
         * @return the selected HD quality, or {@code null} for the SD graphics
         */
        HdRenderAssets.@Nullable Quality getQuality();

        /**
         * @return the HD quality the graphics device takes ({@link GraphicsChoice#selectHdQuality})
         */
        HdRenderAssets.@NotNull Quality getDeviceQuality();

        /**
         * Selects the graphics at once: the image set of an HD quality loads once and stays with the client.
         *
         * @param quality the HD quality, or {@code null} for the SD graphics
         */
        void select(HdRenderAssets.@Nullable Quality quality);
    }

    private final @NotNull ClientOptions options;
    private final @NotNull GraphicsSelection selection;

    private final @NotNull GlueSettings settings;
    private @NotNull Predicate<SettingKey<?>> availability;

    private @Nullable GlueInterface glue;
    private boolean unavailable;
    /**
     * Whether the menus opened the lobby of the launch options' LAN game ({@code --lan}), which they do once.
     */
    private boolean lanLaunched;

    private @Nullable String pendingError;
    private @Nullable GlueResume resume;
    private int gluePalette;

    /**
     * Creates a {@link GlueState} instance whose menus keep their choices in the run's options of the launch options; a chosen value applies to
     * the client's live values also when the option held it already, and the graphics options apply through the client's graphics selection.
     *
     * @param options   the launch options (install folders, map compatibility, the run's options)
     * @param selection the client's graphics selection, which the options' HD graphics setting applies through
     */
    GlueState(@NotNull ClientOptions options, @NotNull GraphicsSelection selection) {
        this.options   = options;
        this.selection = selection;

        this.settings     = new GlueSettings(options.getOptionStore());
        this.availability = key -> true;

        this.glue        = null;
        this.unavailable = false;
        this.lanLaunched = false;

        this.pendingError = null;
        this.resume       = null;
        this.gluePalette  = 0;

        // Without a chosen Mouse Sensitivity the menus show the one the client runs with, which follows the system.
        this.settings.setUnchosenValue(ScrOptions.MOUSE_SENSITIVITY, () -> options.getInterfaceSettings().getMouseSensitivity());
        this.settings.setAvailability(this::isOptionAvailable);
        this.settings.setApplication(this::applyOption);
        options.getOptionStore().getOptions().addListener(this::applyGraphicsOption);
    }

    /**
     * @return {@code true} if the menus are open, {@code false} otherwise
     */
    boolean isOpen() {
        return this.glue != null;
    }

    /**
     * @return {@code true} if opening the menus failed and is not retried, {@code false} otherwise
     */
    boolean isUnavailable() {
        return this.unavailable;
    }

    /**
     * @return {@code true} if the menus show their empty screen over a game, {@code false} otherwise
     */
    boolean isOverGame() {
        return this.glue != null && this.glue.isOverGame();
    }

    /**
     * @return the canvas of the open menus, with the interface placement of their last client frame, or {@code null} while they are closed
     */
    @Nullable GlueCanvas getCanvas() {
        return this.glue == null ? null : this.glue.getCanvas();
    }

    /**
     * Sets the display mode, which is kept in the run's engine settings and applied at once, as the options popup's display mode is.
     *
     * @param windowMode the selected display mode
     */
    void setWindowMode(int windowMode) {
        this.settings.setOption(EngineSettings.WINDOW_MODE, OptionStore.toWindowModeChoice(windowMode));
    }

    /**
     * Selects graphics of an exact quality at once, as {@code /graphics} does; the run's options keep the choice of SD or HD graphics.
     *
     * @param choice the graphics
     */
    void selectGraphics(@NotNull GraphicsChoice choice) {
        this.selectQuality(choice.getQuality());
        this.settings.setOption(ScrOptions.RENDERER, choice == GraphicsChoice.SD ? GraphicsChoice.SD : GraphicsChoice.HD);
    }

    /**
     * Toggles SD and HD graphics, as F5 does: HD after SD, SD after HD and HD2. The choice is kept in the run's options and applied
     * at once, as the options popup's HD graphics are.
     *
     * @return the selected graphics, {@link GraphicsChoice#SD} or {@link GraphicsChoice#HD}
     */
    @NotNull GraphicsChoice toggleGraphics() {
        GraphicsChoice next = this.selection.getQuality() == null ? GraphicsChoice.HD : GraphicsChoice.SD;

        this.settings.setOption(ScrOptions.RENDERER, next);

        return next;
    }

    /**
     * Sets the latency access of the options popup's Network tab: the running game's latency ({@code DefaultLatency}).
     *
     * @param access the latency the tab shows, or {@code -1} when no game runs (the tab is not listed)
     * @param stage  takes the chosen latency, which the game sends when the popup closes
     */
    void setLatencyAccess(@NotNull IntSupplier access, @NotNull IntConsumer stage) {
        this.settings.setLatencyAccess(access, stage);
    }

    /**
     * Sets the test of the options that are enabled only in some client states ({@link GlueSettings#isOptionEnabled}).
     *
     * @param availability the test by option key
     */
    void setOptionAvailability(@NotNull Predicate<SettingKey<?>> availability) {
        this.availability = availability;
    }

    /**
     * Returns whether an option can be changed now: the client state's test, and Gamma only in full screen.
     *
     * @param key the key of the option or engine setting
     * @return {@code true} if the option's control is enabled, {@code false} otherwise
     */
    private boolean isOptionAvailable(@NotNull SettingKey<?> key) {
        // The Video page enables Gamma (and Monitor) only for WindowMode 2, full screen in a video mode.
        if (key.equals(ScrOptions.GAMMA)) {
            return this.options.getGraphicsSettings().getWindowMode() == GraphicsSettings.FULLSCREEN;
        }

        return this.availability.test(key);
    }

    /**
     * Applies a chosen option or engine setting that the run's values held already to the client's live values and graphics.
     *
     * @param key the key of the option or engine setting
     */
    private void applyOption(@NotNull SettingKey<?> key) {
        this.options.applyOption(key);
        this.applyGraphicsOption(key);
    }

    /**
     * Applies a graphics option of the run: the graphics apply at once, as F5 does (one image set in the client context), and a real-time
     * lighting other than the client's rebuilds the selected image set, as a graphics selection does. HD graphics keep a shown HD quality and
     * otherwise show the quality the graphics device takes.
     *
     * @param key the key of the option
     */
    private void applyGraphicsOption(@NotNull SettingKey<?> key) {
        SettingValues values = this.options.getOptionStore().getOptions();

        if (key.equals(ScrOptions.RENDERER)) {
            if (values.get(ScrOptions.RENDERER) == GraphicsChoice.SD) {
                this.selectQuality(null);
            } else if (this.selection.getQuality() == null) {
                this.selection.select(this.selection.getDeviceQuality());
            }
        } else if (key.equals(ScrOptions.HD_LIGHTING)) {
            boolean hdLighting = values.get(ScrOptions.HD_LIGHTING);

            if (hdLighting != this.options.isHdLighting()) {
                this.options.setHdLighting(hdLighting);
                this.selection.select(this.selection.getQuality());
            }
        }
    }

    /**
     * Selects the graphics of an HD quality unless they are selected already.
     *
     * @param quality the HD quality, or {@code null} for the SD graphics
     */
    private void selectQuality(HdRenderAssets.@Nullable Quality quality) {
        if (quality != this.selection.getQuality()) {
            this.selection.select(quality);
        }
    }

    /**
     * @return the current or staged menu palette ID, or {@code 0} before any palette is set
     */
    int getGluePalette() {
        return this.glue == null ? this.gluePalette : this.glue.getGluePalette();
    }

    /**
     * Sets the staged palette ID and applies it to open menus.
     *
     * @param palette the palette ID
     */
    void setGluePalette(int palette) {
        this.gluePalette = palette;

        if (this.glue != null) {
            this.glue.setGluePalette(palette);
        }
    }

    /**
     * Sets the render target the menu layer draws into.
     *
     * @param target the render target, or {@code null} for the window
     */
    void setTarget(@Nullable RenderTarget target) {
        if (this.glue != null) {
            this.glue.setTarget(target);
        }
    }

    /**
     * @return {@code true} if a modal menu popup is open, {@code false} otherwise
     */
    boolean isPopupOpen() {
        return this.glue != null && this.glue.isPopupOpen();
    }

    /**
     * @return the dialogs of the open glue popups, bottom first, modal layers of the client's dialog stack (none when the glue is closed)
     */
    @NotNull List<ScrDialog> getPopupLayers() {
        return this.glue == null ? List.of() : this.glue.getPopupLayers();
    }

    /**
     * Sets the screen the glue opens at next ({@link GlueResume}).
     *
     * @param next the resume point
     */
    void setResume(@NotNull GlueResume next) {
        this.resume = next;
    }

    /**
     * @return {@code true} if the menus requested program exit, {@code false} otherwise
     */
    boolean isExitRequested() {
        return this.glue != null && this.glue.isExitRequested();
    }


    /**
     * Applies an edit operation to the focused edit of the menus, if any.
     *
     * @param operation the edit operation
     */
    void applyEditOperation(@NotNull TextEditOperation operation) {
        if (this.glue != null) {
            this.glue.applyEditOperation(operation);
        }
    }

    /**
     * Opens the glue on the client's resources: at the resume screen when a game has ended, else at the title screen, or with its empty screen
     * over a running game. The first opening without a game shows the lobby of the launch options' LAN game ({@code --lan}).
     *
     * @param client       the client resources
     * @param locale       the text locale
     * @param screenSwitch the switch of the glue's current screen
     * @param overGame     whether a game runs, which the glue opens over
     * @throws IOException if the glue assets cannot be read or its first screen cannot be opened; the glue is then unavailable
     */
    void open(@NotNull ClientContext client, @NotNull String locale, @NotNull GlueScreenSwitch screenSwitch, boolean overGame) throws IOException {
        GlueResume first = overGame ? null : this.resume;
        GlueInterface opened;

        try {
            GlueFolders folders = GlueFolders.of(this.options.getInstallLayout());

            opened = GlueInterface.open(client, locale, folders, first, this.settings, screenSwitch);
        } catch (IOException | RuntimeException exception) {
            this.unavailable = true;

            throw exception;
        }

        this.glue   = opened;
        this.resume = null;

        opened.setMapCompatibility(this.options.isMapCompatibility());

        if (overGame) {
            opened.enterGame();

            return;
        }

        try {
            opened.start();
        } catch (IOException | RuntimeException exception) {
            this.glue        = null;
            this.unavailable = true;
            opened.close();

            throw exception;
        }

        ClientOptions.Melee melee = this.options.getMelee();

        if (melee != null && melee.isLan() && !this.lanLaunched) {
            this.lanLaunched = true;

            opened.startLanLaunch(new LanLaunch(melee.getMap(), melee.isUsingMapSettings(), MeleeGameSetup.parseRace(melee.getRace()),
                                                melee.parseComputerRaces(), melee.getSpeed()));
        }
    }

    /**
     * Enters the open glue's empty screen over the game when a game takes the window.
     */
    void enterGame() {
        if (this.glue != null && !this.glue.isOverGame()) {
            this.glue.enterGame();
        }
    }

    /**
     * Shows the glue menus again after a game has ended, at the resume screen set by {@link #setResume} (the main menu when none was set).
     */
    void leaveGame() {
        GlueInterface menus = this.glue;

        if (menus == null || !menus.isOverGame()) {
            return;
        }

        GlueResume next = this.resume == null ? GlueResume.createAfterGame(null, false) : this.resume;

        this.resume = null;

        menus.leaveGame(next);
    }

    /**
     * Enters a screen of the open glue whose scene the client opened ({@link GlueInterface#enter}).
     *
     * @param screen the screen
     * @throws IOException           if the screen's dialog, palette or assets cannot be read
     * @throws IllegalStateException if the glue is not open
     */
    void enterScreen(@NotNull GlueScreen screen) throws IOException {
        GlueInterface menus = this.glue;

        if (menus == null) {
            throw Exceptions.newIllegalStateException("The menus are not open.");
        }

        menus.enter(screen);
    }

    /**
     * Leaves a screen of the open glue whose scene the client closed ({@link GlueInterface#leave}); the closed glue has left its screens.
     *
     * @param screen the screen
     */
    void leaveScreen(@NotNull GlueScreen screen) {
        if (this.glue != null) {
            this.glue.leave(screen);
        }
    }

    /**
     * Opens the options popup over the current screen (the main menu's Options, the game menu's Options).
     */
    void showOptions() {
        if (this.glue != null) {
            this.glue.showOptions();
        }
    }

    /**
     * Opens the game's save dialog over the game ({@link GlueInterface#showSaveGame}).
     *
     * @param target      the running game's saved games
     * @param consoleRace the console race of the game
     * @param result      receives {@code true} once Save sent the Save Game command, {@code false} on Cancel
     */
    void showSaveGame(GlueSavePopup.@NotNull Target target, int consoleRace, @NotNull Consumer<Boolean> result) {
        if (this.glue != null) {
            this.glue.showSaveGame(target, consoleRace, result);
        }
    }

    /**
     * Opens the game's load dialog over the game ({@link GlueInterface#showLoadGame}).
     *
     * @param source      the running game's saved games
     * @param consoleRace the console race of the game
     * @param result      receives {@code true} once Load sent the Load Game command, {@code false} on Cancel
     */
    void showLoadGame(GlueLoadPopup.@NotNull Source source, int consoleRace, @NotNull Consumer<Boolean> result) {
        if (this.glue != null) {
            this.glue.showLoadGame(source, consoleRace, result);
        }
    }

    /**
     * Toggles and persists music playback.
     *
     * @return {@code true} if music is now enabled, {@code false} otherwise
     */
    boolean toggleMusicEnabled() {
        boolean enabled = !this.options.getSoundSettings().isMusicEnabled();

        this.settings.setOption(ScrOptions.MUSIC_ENABLED, enabled);

        return enabled;
    }

    /**
     * Toggles and persists sound-effect playback.
     *
     * @return {@code true} if effects are now enabled, {@code false} otherwise
     */
    boolean toggleSoundEffectsEnabled() {
        boolean enabled = !this.options.getSoundSettings().isSoundEffectsEnabled();

        this.settings.setOption(ScrOptions.SOUND_EFFECTS_ENABLED, enabled);

        return enabled;
    }

    /**
     * Toggles and persists cursor confinement.
     *
     * @return {@code true} if the cursor is now confined, {@code false} otherwise
     */
    boolean toggleMouseConfine() {
        boolean confined = this.options.isNoGrab();

        this.settings.setOption(ScrOptions.MOUSE_CONFINE, confined);

        return confined;
    }

    /**
     * Toggles and persists the frame-rate display.
     *
     * @return {@code true} if the display is enabled, {@code false} otherwise
     */
    boolean toggleShowFrameRate() {
        boolean shown = !this.options.getInterfaceSettings().isFrameRateShown();

        this.settings.setOption(ScrOptions.SHOW_FRAME_RATE, shown);

        return shown;
    }

    /**
     * Toggles and persists the display of turns per second.
     *
     * @return {@code true} if the display is enabled, {@code false} otherwise
     */
    boolean toggleShowTurnRate() {
        boolean shown = !this.options.getInterfaceSettings().isTurnRateShown();

        this.settings.setOption(ScrOptions.SHOW_TURN_RATE, shown);

        return shown;
    }

    /**
     * Persists changed tip-page state.
     *
     * @param tipNumber the last shown tip
     * @param showTips  whether tips open at mission start
     */
    void storeTips(int tipNumber, boolean showTips) {
        this.settings.setOption(ScrOptions.TIP_NUMBER, tipNumber);
        this.settings.setOption(ScrOptions.SHOW_TIPS, showTips);
    }

    /**
     * Opens the fatal notice over the current menu screen.
     *
     * @param networkKey the message key
     * @param detail     the optional second string
     * @param fonts      the game fonts
     */
    void showFatal(@NotNull String networkKey, @Nullable String detail, @NotNull InterfaceFonts fonts) {
        if (this.glue != null) {
            this.glue.showFatal(networkKey, detail, fonts);
        }
    }

    /**
     * Stages the replay-load error to display on the next menu frame.
     */
    void showReplayLoadError() {
        this.pendingError = REPLAY_LOAD_ERROR;
    }

    /**
     * Updates the open glue at the scene time ({@link GlueInterface#update}), with the pointer of the frame.
     *
     * @param time          the scene time in milliseconds
     * @param pointerX      the pointer's framebuffer x
     * @param pointerY      the pointer's framebuffer y
     * @param pointerInside whether the pointer is over the window (the drawn cursor shows)
     * @param loading       whether the client's loading runs (the title screen waits for it)
     * @return the game the glue asked for in this update, or {@code null}
     */
    @Nullable GlueGameRequest update(long time, float pointerX, float pointerY, boolean pointerInside, boolean loading) {
        GlueInterface menus = this.glue;

        if (menus == null) {
            return null;
        }

        if (this.pendingError != null) {
            menus.showError(this.pendingError);
            this.pendingError = null;
        }

        menus.setClientLoading(loading);
        menus.setPointer(pointerX, pointerY, pointerInside);
        menus.update(time);

        return menus.takeGameRequest();
    }

    /**
     * Draws the open glue's frame ({@link GlueInterface#draw}).
     *
     * @param qualityPrefix   the glue asset set prefix
     * @param surface         the interface surface of the frame
     * @param time            the scene time in milliseconds
     * @param loading         whether the client's loading runs (the loading panel shows)
     * @param loadingCaption  what loads, for example {@code HD2}, or {@code null}
     * @param loadingProgress the loading progress {@code 0..1} while {@code loading}
     */
    void draw(@NotNull String qualityPrefix, @NotNull UiSurface surface, long time,
              boolean loading, @Nullable String loadingCaption, float loadingProgress) {
        GlueInterface menus = this.glue;

        if (menus == null) {
            return;
        }

        menus.setQualityPrefix(qualityPrefix);
        menus.setOriginalAspectRatio(this.options.getGraphicsSettings().isOriginalAspectRatio());
        menus.setLoading(loadingCaption, loading ? loadingProgress : -1);
        menus.draw(surface, time);
    }

    /**
     * Runs the steps the native order puts before the dialogs, after the client's hotkeys. The menus have none.
     *
     * @param event the event, pointer positions in framebuffer pixels
     * @return {@code false}
     */
    @Override
    public boolean handleLeadingInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Handles an input event the layer stack hands an open dialog, its procedures acting on that dialog. The open glue takes it
     * ({@link GlueInterface#handleDialogInput}).
     *
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack hands the event to
     * @param dialogEvent the event in the dialog's space
     */
    @Override
    public void handleDialogInput(@NotNull InputEvent event, @NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        if (this.glue != null) {
            this.glue.handleDialogInput(event, dialog, dialogEvent);
        }
    }

    /**
     * Hovers the control under a pointer move the layer stack hands an open dialog ({@link GlueInterface#hoverDialog}).
     *
     * @param dialog      the dialog the layer stack hands the move to
     * @param dialogEvent the move in the dialog's space
     */
    @Override
    public void hoverDialog(@NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        if (this.glue != null) {
            this.glue.hoverDialog(dialog, dialogEvent);
        }
    }

    /**
     * Handles one input event.
     *
     * @param event the event
     */
    @Override
    public void onInput(@NotNull InputEvent event) {
        if (this.glue != null) {
            this.glue.handleInput(event);
        }
    }

    /**
     * Closes the glue at the end of the run; the resume screen and a pending error are kept.
     */
    void close() {
        if (this.glue != null) {
            this.glue.close();
        }

        this.glue = null;
    }
}
