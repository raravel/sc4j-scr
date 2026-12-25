package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.scr.client.ClientContext;
import org.fogofwarlabs.sc4j.scr.client.TextTables;
import org.fogofwarlabs.sc4j.scr.client.cursor.GameCursor;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.*;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.LanLaunch;
import org.fogofwarlabs.sc4j.scr.client.glue.menu.MainMenuScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.menu.NativeGlueScreensUtils;
import org.fogofwarlabs.sc4j.scr.client.glue.menu.TitleScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueFatalPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueLoadPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.OptionsPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueScoreScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.score.ScoreScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.session.setup.CampaignMissions;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Runs the out-of-game screen flow, drawing and input on client resources and queues requests to start games or exit.
 * <p>
 * The client shows each screen as a scene of its own ({@link GlueScreenSwitch}): it enters the screen when the scene opens ({@link #enter}),
 * updates the glue in the scene's update ({@link #update}), draws it in the scene's frame ({@link #draw}) and polls the outgoing requests. A
 * screen requested by a screen becomes current on the next frame; modal glue popups may also run over a game.
 */
public final class GlueInterface implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(GlueInterface.class);

    private static final float NOT_LOADING = -1;
    /**
     * The message key for a next scenario that cannot be loaded.
     */
    private static final @NotNull String CAMPAIGN_LINK_ERROR = "strERROR_CAMPAIGN_LINK";

    /**
     * The palette folder names indexed by screen palette IDs.
     */
    private static final @NotNull List<String> PALETTE_FOLDERS = List.of(
            "palmm", "palcs",
            "palrt", "palrz", "palrp",
            "palpd", "palpv", "palzd", "palzv", "paltd", "paltv",
            "palnl", "battlenet"
    );

    /**
     * The empty screen under the glue popups shown over a game: no dialog, no background, nothing drawn.
     */
    private static final class OverlayScreen extends GlueScreen {
        private OverlayScreen() {
            super("", SHARED_PALETTE_FOLDER, null);
        }

        /**
         * Called when a control is activated by a click, its hotkey, Esc or Enter.
         * <p>
         * The overlay has no controls.
         *
         * @param control the control id
         */
        @Override
        protected void onActivate(int control) {
        }
    }

    /**
     * Routes the navigation of the glue screens to this interface; a screen change applies on the next frame.
     */
    private final class Navigator implements GlueNavigator {
        /**
         * Replaces the current screen.
         *
         * @param destination the next screen
         */
        @Override
        public void show(@NotNull Destination destination) {
            GlueInterface.this.screenSwitch.replace(GlueInterface.this.registry.create(GlueInterface.this.context, destination));
        }

        /**
         * Replaces the current screen with a screen the caller created, for a step of the flow that is not a destination of
         * its own (for example the credits after the ending).
         *
         * @param screen the next screen
         */
        @Override
        public void replace(@NotNull GlueScreen screen) {
            GlueInterface.this.screenSwitch.replace(screen);
        }

        /**
         * Continues the campaign walk at an episode entry: a cinematic entry plays its clip and continues with the next
         * entry, a mission entry opens its ready room, the end of the table returns to the campaign screen.
         *
         * @param entry the entry, or {@code null} at the end of the episode
         */
        @Override
        public void playCampaign(CampaignEpisodes.@Nullable Entry entry) {
            GlueInterface.this.screenSwitch.replace(GlueInterface.this.createCampaignScreen(entry));
        }

        /**
         * Leaves the glue for a game.
         *
         * @param request the game to start
         */
        @Override
        public void start(@NotNull GlueGameRequest request) {
            GlueInterface.this.gameRequest = request;
        }

        /**
         * Opens the ready room for a custom Use Map Settings game; its Start button starts the game.
         *
         * @param request the custom game
         */
        @Override
        public void openReadyRoom(@NotNull GlueGameRequest request) {
            try {
                GlueScreen screen = ReadyRoomScreen.createForCustomGame(request, GlueInterface.this.context.isMapCompatibility());

                GlueInterface.this.screenSwitch.replace(screen);
            } catch (IOException | RuntimeException exception) {
                // Starts the game without the ready room; the game checks the map itself.
                LOGGER.warning("READY ROOM UNAVAILABLE: " + exception.getMessage());
                GlueInterface.this.gameRequest = request;
            }
        }

        /**
         * Leaves the program (main menu Exit).
         */
        @Override
        public void exit() {
            GlueInterface.this.exitRequested = true;
        }

        /**
         * Shows an open popup over the current screen as the top popup of the glue, which updates and draws it.
         *
         * @param popup the open popup
         */
        @Override
        public void addPopup(@NotNull GlueScreen popup) {
            GlueInterface.this.popups.add(popup);
        }

        /**
         * Closes a popup shown with {@link #addPopup}; does nothing if the glue closed it already.
         *
         * @param popup the popup
         */
        @Override
        public void closePopup(@NotNull GlueScreen popup) {
            if (GlueInterface.this.popups.remove(popup)) {
                popup.close();
            }
        }
    }

    /**
     * Creates a {@link GlueInterface} instance that opens the glue on the client's resources; {@link #start} shows its first screen, the
     * title screen. Needs the window's OpenGL context.
     *
     * @param client       the client resources (resource provider, interface renderer, fonts, cursor), which stay open after the glue
     * @param locale       the text locale, for example {@code enUS}
     * @param folders      the folders of IDs, maps and replays
     * @param resume       the screen to continue at after a game, or {@code null} to start at the title screen
     * @param screenSwitch the switch of the current screen
     * @return the created {@link GlueInterface} instance
     * @throws IOException if the glue assets cannot be read
     */
    public static @NotNull GlueInterface open(@NotNull ClientContext client,
                                              @NotNull String locale,
                                              @NotNull GlueFolders folders,
                                              @Nullable GlueResume resume,
                                              @NotNull GlueScreenSwitch screenSwitch) throws IOException {
        return open(client, locale, folders, resume, GlueSettings.createInMemory(), screenSwitch);
    }

    /**
     * Creates a {@link GlueInterface} instance that opens the glue on the client's resources and the menu choices kept across starts;
     * {@link #start} shows its first screen, the title screen.
     *
     * @param client       the client resources, which stay open after the glue
     * @param locale       the text locale, for example {@code enUS}
     * @param folders      the folders of IDs, maps and replays
     * @param resume       the screen to continue at after a game, or {@code null} to start at the title screen
     * @param settings     the menu choices kept across starts
     * @param screenSwitch the switch of the current screen
     * @return the created {@link GlueInterface} instance
     * @throws IOException if the glue assets cannot be read
     */
    public static @NotNull GlueInterface open(@NotNull ClientContext client,
                                              @NotNull String locale,
                                              @NotNull GlueFolders folders,
                                              @Nullable GlueResume resume,
                                              @NotNull GlueSettings settings,
                                              @NotNull GlueScreenSwitch screenSwitch) throws IOException {
        ScrResourceProvider resources = client.getResources();
        GlueCanvas canvas = null;
        GlueAudio audio = null;

        try {
            canvas = new GlueCanvas(resources,
                                    client.getInterfaceRenderer(),
                                    client.getPlatform().getVideoDecoder(),
                                    locale,
                                    client.getGlueFonts(), client.getGameFonts(),
                                    client.getSheetFrameRecords());
            audio  = new GlueAudio(resources, client.getMusic(), client.getAudio());

            TextTables text = client.getTextTables(locale);

            return new GlueInterface(client,
                                     canvas,
                                     audio,
                                     locale,
                                     text.getControl(), text.getGluText(), text.getNetwork(),
                                     CampaignMissionNames.load(resources, locale),
                                     loadFlicLayout(resources),
                                     folders,
                                     resume,
                                     settings,
                                     screenSwitch);
        } catch (IOException | RuntimeException exception) {
            if (audio != null) {
                audio.close();
            }

            if (canvas != null) {
                canvas.close();
            }

            throw exception;
        }
    }

    private static @NotNull GlueFlicLayout loadFlicLayout(@NotNull ScrResourceProvider resources) {
        try {
            return GlueFlicLayout.load(resources);
        } catch (IOException exception) {
            LOGGER.warning("GLUE VIDEO PLACEMENTS UNAVAILABLE: " + exception.getMessage());

            return GlueFlicLayout.createEmpty();
        }
    }

    private static void advanceProgress(@NotNull CharacterFile character, boolean expansion, CampaignEpisodes.@NotNull Entry entry) {
        try {
            CampaignScreen.advanceProgress(character, expansion, entry);
        } catch (IOException exception) {
            CampaignScreen.logSaveFailure(LOGGER, character, exception);
        }
    }

    /**
     * Finds the palette ID of a screen from its palette folder name.
     *
     * @param screen the screen
     * @return the palette folder's index, or {@code 0} when unknown
     */
    private static int getPaletteId(@NotNull GlueScreen screen) {
        String folder = screen.getPaletteFolder().toLowerCase(Locale.ROOT);
        int index = PALETTE_FOLDERS.indexOf(folder.substring(folder.lastIndexOf('/') + 1));

        return Math.max(index, 0);
    }

    private final @NotNull InterfaceRenderer renderer;
    private final @NotNull GlueCanvas canvas;
    private final @NotNull GlueAudio audio;
    private final @NotNull GlueContext context;
    private final @NotNull GlueScreenRegistry registry;

    private @NotNull String qualityPrefix;
    private boolean originalAspectRatio;
    private @Nullable RenderTarget target;

    private boolean overGame;

    private final @NotNull LoadingPanel loadingPanel;
    private @Nullable String loadingCaption;
    private float loadingProgress;
    private boolean clientLoading;

    /**
     * The switch of the current screen, which the client applies through its scenes.
     */
    private final @NotNull GlueScreenSwitch screenSwitch;
    /**
     * The current screen, entered last ({@link #enter}), or {@code null} before the first screen and after the current screen was left.
     */
    private @Nullable GlueScreen screen;
    /**
     * The screen to continue at after a game, which {@link #start} shows first, or {@code null} to start at the title screen.
     */
    private @Nullable GlueResume resume;
    /**
     * The open popups over the current screen, bottom first: each is updated and drawn after the screen.
     */
    private final @NotNull List<@NotNull GlueScreen> popups;

    private boolean exitRequested;
    private @Nullable GlueGameRequest gameRequest;

    private @Nullable String pendingError;
    /**
     * The {@code network.json} key of a message the next screen that becomes current shows over itself once it is open.
     */
    private @Nullable String screenError;

    private final @NotNull TitleScreen titleScreen;
    /**
     * The palette ID of the last screen entered.
     */
    private int gluePalette;

    private final @NotNull GameCursor cursor;
    private float pointerX;
    private float pointerY;
    private boolean pointerInside;

    private GlueInterface(@NotNull ClientContext client,
                          @NotNull GlueCanvas canvas,
                          @NotNull GlueAudio audio,
                          @NotNull String locale,
                          @NotNull GluText controlText, @NotNull GluText gluText, @NotNull GluText networkText,
                          @NotNull CampaignMissionNames missionNames,
                          @NotNull GlueFlicLayout flicLayout,
                          @NotNull GlueFolders folders,
                          @Nullable GlueResume resume,
                          @NotNull GlueSettings settings,
                          @NotNull GlueScreenSwitch screenSwitch) throws IOException {
        this.renderer = client.getInterfaceRenderer();
        this.canvas   = canvas;
        this.audio    = audio;
        this.context  = new GlueContext(client,
                                        canvas,
                                        audio,
                                        locale,
                                        controlText, gluText, networkText,
                                        missionNames,
                                        new Navigator(),
                                        flicLayout,
                                        folders,
                                        settings);
        this.registry = new GlueScreenRegistry();

        NativeGlueScreensUtils.register(this.registry);

        this.qualityPrefix       = GlueCanvas.SD_PREFIX;
        this.originalAspectRatio = false;
        this.target              = null;

        this.overGame = false;

        this.loadingPanel    = LoadingPanel.load(this.context);
        this.loadingCaption  = null;
        this.loadingProgress = NOT_LOADING;
        this.clientLoading   = false;

        this.screenSwitch = screenSwitch;
        this.screen       = null;
        this.resume       = resume;
        this.popups       = new ArrayList<>();

        this.exitRequested = false;
        this.gameRequest   = null;

        this.pendingError = null;
        this.screenError  = null;

        this.titleScreen = new TitleScreen();
        this.gluePalette = 0;

        this.cursor        = client.getCursor();
        this.pointerX      = 0;
        this.pointerY      = 0;
        this.pointerInside = false;
    }

    /**
     * @return {@code true} if a game runs under the glue ({@link #enterGame}), {@code false} otherwise
     */
    public boolean isOverGame() {
        return this.overGame;
    }

    /**
     * @return {@code true} if Exit was chosen, {@code false} otherwise
     */
    public boolean isExitRequested() {
        return this.exitRequested;
    }

    /**
     * @return {@code true} if a popup is open over the current screen (over a game: the glue takes the input), {@code false} otherwise
     */
    public boolean isPopupOpen() {
        GlueScreen current = this.screen;

        return current != null && current.hasPopup();
    }

    /**
     * @return the dialogs of the open modal popups, ordered from bottom to top
     */
    public @NotNull List<ScrDialog> getPopupLayers() {
        List<ScrDialog> layers = new ArrayList<>();
        GlueScreen current = this.screen;

        for (GlueScreen popup = current == null ? null : current.getPopup(); popup != null; popup = popup.getPopup()) {
            layers.add(popup.getLayer());
        }

        return layers;
    }

    /**
     * @return the palette ID of the last screen entered
     */
    public int getGluePalette() {
        return this.gluePalette;
    }

    /**
     * @return the canvas the screens draw on, with the interface placement of the last drawn frame
     */
    public @NotNull GlueCanvas getCanvas() {
        return this.canvas;
    }


    /**
     * Sets strict or relaxed map compatibility rules for the map browser.
     *
     * @param mapCompatibility {@code true} for the relaxed {@code 1.16}-era map rules
     */
    public void setMapCompatibility(boolean mapCompatibility) {
        this.context.setMapCompatibility(mapCompatibility);
    }

    /**
     * Sets the asset set of the glue ({@link GlueCanvas#SD_PREFIX}, {@link GlueCanvas#HD2_PREFIX} or
     * {@link GlueCanvas#HD_PREFIX}), following the game's graphics mode.
     *
     * @param prefix the asset set prefix
     */
    public void setQualityPrefix(@NotNull String prefix) {
        this.qualityPrefix = prefix;
    }

    /**
     * Sets whether the client keeps the original aspect ratio, which also sets the glue width.
     *
     * @param originalAspectRatio whether the original {@code 4:3} game screen is kept
     */
    public void setOriginalAspectRatio(boolean originalAspectRatio) {
        this.originalAspectRatio = originalAspectRatio;
    }

    /**
     * Sets another render target to draw into instead of the window (the SD target of SD graphics): the glue keeps laying
     * out, hit testing and drawing in window coordinates, which map onto the whole target.
     *
     * @param target the render target, or {@code null} for the window
     */
    public void setTarget(@Nullable RenderTarget target) {
        this.target = target;
    }

    /**
     * Sets the loading panel ({@link LoadingPanel}) shown over the current screen, or hides it; the title screen's own
     * blinking "Loading" gives way to it.
     *
     * @param caption  what loads, for example {@code HD2}, or {@code null}
     * @param progress the progress {@code 0..1}, or a negative value to hide the panel
     */
    public void setLoading(@Nullable String caption, float progress) {
        this.loadingCaption  = caption;
        this.loadingProgress = progress < 0 ? NOT_LOADING : progress;

        this.titleScreen.setLoadingTextShown(progress < 0);
    }

    /**
     * Sets whether the client's loading runs (the title screen waits for it).
     *
     * @param loading whether loading tasks remain
     */
    public void setClientLoading(boolean loading) {
        this.clientLoading = loading;
    }

    /**
     * Sets the place of the drawn cursor without moving the pointer of the screens (for example on the first frame after a
     * game, and while the window hides the system cursor); it is shown while the pointer is over the window, and the screens show
     * tooltips only then ({@link GlueContext#isPointerInside}).
     *
     * @param screenX the framebuffer x
     * @param screenY the framebuffer y
     * @param inside  whether the pointer is over the window
     */
    public void setPointer(float screenX, float screenY, boolean inside) {
        this.pointerX      = screenX;
        this.pointerY      = screenY;
        this.pointerInside = inside;

        this.context.setPointerInside(inside);
    }

    /**
     * Sets the palette ID an EUD write stored; the next screen entry replaces it.
     *
     * @param palette the palette ID
     */
    public void setGluePalette(int palette) {
        this.gluePalette = palette;
    }


    /**
     * Enters an empty screen as a game starts: the glue stays open with a screen that draws nothing and does not clear the framebuffer, and
     * shows its popups over the game view (the options popup {@link #showOptions}, the loading panel {@link #setLoading}). The window draws the
     * glue after the game frame and gives it the input while {@link #isPopupOpen}.
     * <p>
     * The empty screen is no scene of the client's: the client shows the game ({@link GlueScreenSwitch#showGame}), which leaves the screen
     * shown before. The glue music is not stopped here.
     */
    public void enterGame() {
        try {
            this.enter(new OverlayScreen());
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("GLUE SCREEN FAILED: " + exception.getMessage());
        }

        this.screenSwitch.showGame();
        this.overGame = true;
    }

    /**
     * Shows the glue menus again after the game has ended, from the screen the game was started from.
     *
     * @param resume the screen to continue at (the score screen first when it has one)
     */
    public void leaveGame(@NotNull GlueResume resume) {
        this.overGame = false;

        this.screenSwitch.switchTo(this.createResumeScreen(resume));

        this.screenSwitch.clearPendingScreen();
    }

    /**
     * Shows a screen directly, without the navigator's way to it.
     *
     * @param destination the screen
     */
    public void showScreen(GlueNavigator.@NotNull Destination destination) {
        this.screenSwitch.replace(this.registry.create(this.context, destination));
    }

    /**
     * Opens the lobby of a LAN game of the launch options in the multiplayer flow of Brood War; the lobby screen hosts the game and starts it
     * ({@link GlueContext#getLanLaunch}).
     *
     * @param launch the launched game
     */
    public void startLanLaunch(@NotNull LanLaunch launch) {
        this.context.setExpansion(true);
        this.context.setMultiplayer(true);
        this.context.setLanLaunch(launch);

        this.showScreen(GlueNavigator.Destination.GAME_LOBBY);
    }

    /**
     * Takes the game the glue asked for.
     *
     * @return the request, or {@code null} if none is pending
     */
    public @Nullable GlueGameRequest takeGameRequest() {
        GlueGameRequest request = this.gameRequest;

        this.gameRequest = null;

        return request;
    }

    /**
     * Queues a game-start error for display over the main menu after the title screen.
     *
     * @param networkKey the {@code network.json} key of the message, for example {@code strERROR_LOAD_MAP}
     */
    public void showError(@NotNull String networkKey) {
        this.pendingError = networkKey;
    }


    /**
     * Shows the first screen: the screen to continue at after a game when the glue was opened with one, else the title screen.
     *
     * @throws IOException if the first screen cannot be entered
     */
    public void start() throws IOException {
        GlueResume first = this.resume;

        this.resume = null;

        // The resume screen may queue a screen error, which the first screen shows once it is open.
        GlueScreen next = first == null ? this.titleScreen : this.createResumeScreen(first);

        if (!this.screenSwitch.switchTo(next)) {
            throw Exceptions.newIOException("The first glue screen {0} cannot be opened.", next.getClass().getSimpleName());
        }
    }

    /**
     * Enters a screen as the current screen: opens it and its dialog, gives the window's text input to its keyboard focus and shows the queued
     * screen error over it. The empty screen over a game, which no scene of the client's leaves, is left here.
     *
     * @param next the screen
     * @throws IOException if the screen's dialog, palette or assets cannot be read
     */
    public void enter(@NotNull GlueScreen next) throws IOException {
        next.open(this.context);
        this.context.openDialog(next.getLayer());

        GlueScreen previous = this.screen;

        this.screen      = next;
        this.gluePalette = getPaletteId(next);

        if (previous instanceof OverlayScreen) {
            this.leave(previous);
        }

        next.restoreTextInput();
        this.showScreenError();
    }

    /**
     * Leaves a screen: closes it and its dialog. Another current screen takes the window's text input again, which the left screen turned off
     * when it closed.
     *
     * @param left the screen
     */
    public void leave(@NotNull GlueScreen left) {
        left.close();
        this.context.closeDialog(left.getLayer());

        GlueScreen current = this.screen;

        if (current == left) {
            this.screen = null;
        } else if (current != null) {
            current.restoreTextInput();
        }
    }


    /**
     * Updates the glue at the supplied time: runs the due interface timers, updates the current screen and its popups, leaves the finished title
     * screen and shows a queued start error over the main menu; over a game the error waits until the glue leaves the game.
     *
     * @param time the scene time in milliseconds
     */
    public void update(long time) {
        // Pump timers before updating the current screen.
        this.context.getTimers().pump((int) time);

        GlueScreen current = this.screen;

        if (current != null) {
            current.update(time);
        }

        for (int index = 0; index < this.popups.size(); index++) {
            this.popups.get(index).update(time);
        }

        if (this.screen == this.titleScreen && this.titleScreen.isFinished()) {
            // A run without an account chooses its local ID first.
            GlueNavigator.Destination destination = this.context.hasPlayer() ? GlueNavigator.Destination.MAIN_MENU : GlueNavigator.Destination.LOGIN;

            this.screenSwitch.switchTo(this.registry.create(this.context, destination));
        }

        if (this.pendingError != null && !this.overGame && this.screen != this.titleScreen && !(this.screen instanceof MainMenuScreen)) {
            // Show failed-start messages over the main menu.
            GlueNavigator.Destination destination = GlueNavigator.Destination.MAIN_MENU;

            this.screenSwitch.switchTo(this.registry.create(this.context, destination));
        }

        if (this.pendingError != null && this.screen instanceof MainMenuScreen menu) {
            String message = this.context.getNetworkText().get(this.pendingError);

            this.pendingError = null;
            menu.showError(message);
        }

        // The title screen stays until the client's start loading has finished.
        this.titleScreen.setLoadingFinished(!this.clientLoading);
    }

    /**
     * Draws the current screen and its popups over the whole framebuffer.
     *
     * @param surface the interface surface of the frame: the framebuffer and its logical units
     * @param time    the scene time in milliseconds
     */
    public void draw(@NotNull UiSurface surface, long time) {
        int framebufferWidth = surface.getFramebufferWidth();
        int framebufferHeight = surface.getFramebufferHeight();

        // The glue sets its own target, viewport and clip, in window coordinates mapped onto the target.
        RenderTarget drawTarget = this.target;

        if (drawTarget != null) {
            this.renderer.begin(drawTarget, framebufferWidth, framebufferHeight);
        } else {
            this.renderer.begin(framebufferWidth, framebufferHeight);
        }

        this.canvas.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, GlueCanvas.NO_CLIP_SIZE);
        this.canvas.setViewport(this.qualityPrefix, surface, this.originalAspectRatio);
        this.context.placeDialogs();

        if (!this.overGame) {
            this.canvas.clear();
        }

        try {
            GlueScreen current = this.screen;

            if (current != null) {
                current.draw(this.canvas);
            }

            for (int index = 0; index < this.popups.size(); index++) {
                this.popups.get(index).draw(this.canvas);
            }

            if (this.loadingProgress != NOT_LOADING) {
                this.loadingPanel.draw(this.canvas, this.loadingCaption, this.loadingProgress);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("GLUE DRAW FAILED: " + exception.getMessage());
        }

        if (!this.overGame) {
            this.canvas.coverOutsideInterface(framebufferWidth, framebufferHeight);
        }

        // Over a game the game places its cursor, except under the glue's modal popup, which places the arrow.
        if (!this.overGame || this.isPopupOpen()) {
            this.placeCursor(time);
        }

        this.canvas.end();
    }

    /**
     * Places the game arrow of the frame while the pointer is inside, except on the title and cinematic screens; the
     * present draws it over the whole frame.
     *
     * @param time the time in milliseconds
     */
    private void placeCursor(long time) {
        GlueScreen current = this.screen;

        if (!this.pointerInside || current == null || current == this.titleScreen || current instanceof CinematicScreen) {
            return;
        }

        this.cursor.place(this.canvas.getAssets(), GameCursor.ARROW, this.pointerX, this.pointerY, this.canvas.getScale(), time);
    }


    /**
     * Opens the options popup ({@link OptionsPopup}) over the current screen: the main menu's Options, and the game
     * menu's Options over a game ({@link #enterGame}).
     */
    public void showOptions() {
        this.requireScreen().showPopup(new OptionsPopup(this.getPopupPaletteFolder()));
    }

    /**
     * Opens the running game's save dialog over the current screen.
     *
     * @param target      the running game's saved games
     * @param consoleRace the console race of the game (its dialog sheet)
     * @param result      receives {@code true} once Save sent the Save Game command, {@code false} on Cancel
     */
    public void showSaveGame(GlueSavePopup.@NotNull Target target, int consoleRace, @NotNull Consumer<Boolean> result) {
        this.requireScreen().showPopup(new GlueSavePopup(this.getPopupPaletteFolder(), this.getPopupConsoleRace(consoleRace), target, result));
    }

    /**
     * Opens the running game's load dialog over the current screen.
     *
     * @param source      the running game's saved games
     * @param consoleRace the console race of the game (its dialog sheet)
     * @param result      receives {@code true} once Load sent the Load Game command, {@code false} on Cancel
     */
    public void showLoadGame(GlueLoadPopup.@NotNull Source source, int consoleRace, @NotNull Consumer<Boolean> result) {
        this.requireScreen().showPopup(new GlueLoadPopup(this.getPopupPaletteFolder(), this.getPopupConsoleRace(consoleRace), source, result));
    }

    /**
     * Opens a fatal notice using the current screen palette, or the game overlay palette.
     *
     * @param networkKey the {@code network.json} key of the message, for example {@code strERROR_NOT_SUPPORTED_EUD_MAP}
     * @param detail     the second string, or {@code null} for none
     * @param fonts      the game's font set
     */
    public void showFatal(@NotNull String networkKey, @Nullable String detail, @NotNull InterfaceFonts fonts) {
        String message = this.context.getNetworkText().get(networkKey);

        this.requireScreen().showPopup(new GlueFatalPopup(this.getPopupPaletteFolder(), message.isEmpty() ? networkKey : message, detail, fonts));
    }

    /**
     * @return the palette folder of a popup: the game overlay palette over a game, the current screen's palette otherwise
     */
    private @NotNull String getPopupPaletteFolder() {
        return this.overGame ? GlueScreen.SHARED_PALETTE_FOLDER : this.requireScreen().getPaletteFolder();
    }

    /**
     * @param consoleRace the console race of the game
     * @return the console race of a popup: the game's over a game, {@link GluePopup#NO_CONSOLE_RACE} otherwise
     */
    private int getPopupConsoleRace(int consoleRace) {
        return this.overGame ? consoleRace : GluePopup.NO_CONSOLE_RACE;
    }


    /**
     * Handles one window input event that the layer stack hands no dialog through {@link #routeInput}: a pointer event goes to the screen, a
     * key, a character or the wheel to the screen or popup that takes the keys ({@link #findKeyTarget}).
     *
     * @param event the event, pointer positions in framebuffer pixels
     */
    public void handleInput(@NotNull InputEvent event) {
        GlueScreen target = event.isPointerEvent() ? this.screen : this.findKeyTarget();

        if (target != null) {
            this.routeInput(target, event, null, null);
        }
    }

    /**
     * Handles one window input event that the layer stack hands an open dialog through {@link #routeInput}: the screen or popup whose dialog it
     * is takes it, the current screen for a dialog of the game's console; a left press presses the dialog's control under the pointer, and a
     * release releases the press the dialog holds.
     *
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack hands the event to
     * @param dialogEvent the event in the dialog's space
     */
    public void handleDialogInput(@NotNull InputEvent event, @NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        GlueScreen target = this.findScreen(dialog);

        if (target != null) {
            this.routeInput(target, event, dialog, dialogEvent);
        }
    }

    /**
     * Hovers the control under a pointer move in the dialog the layer stack hands the move to, through the screen or popup whose dialog it is
     * ({@link GlueScreen#hoverDialog}).
     *
     * @param dialog      the dialog the layer stack hands the move to
     * @param dialogEvent the move in the dialog's space
     */
    public void hoverDialog(@NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        GlueScreen target = this.findScreen(dialog);

        if (target != null) {
            target.hoverDialog(dialog, dialogEvent);
        }
    }

    /**
     * Hands a window input event to a screen or popup: a button event goes on only for the left button and the right button's press, for the
     * pages' context menus; a pointer event is turned into interface coordinates, and a pointer move and a left press keep the pointer
     * position.
     *
     * @param target      the screen or popup that takes the event
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack hands the event to, or {@code null} for none
     * @param dialogEvent the event in the dialog's space, or {@code null} without a dialog
     */
    private void routeInput(@NotNull GlueScreen target, @NotNull InputEvent event, @Nullable ScrDialog dialog, @Nullable InputEvent dialogEvent) {
        if (event.getType() == InputEvent.Type.BUTTON_PRESSED || event.getType() == InputEvent.Type.BUTTON_RELEASED) {
            boolean contextPress = event.getButton() == PointerButton.RIGHT && event.getType() == InputEvent.Type.BUTTON_PRESSED;

            if (event.getButton() != PointerButton.LEFT && !contextPress) {
                return;
            }
        }

        if (event.getType() == InputEvent.Type.POINTER_MOVED ||
            event.getType() == InputEvent.Type.BUTTON_PRESSED && event.getButton() == PointerButton.LEFT) {
            this.pointerX = event.getX();
            this.pointerY = event.getY();
        }

        InputEvent routed = event.isPointerEvent()
                            ? event.createAt(this.canvas.toInterfaceX(event.getX()), this.canvas.toInterfaceY(event.getY()))
                            : event;

        target.handleInput(routed, dialog, dialogEvent);
    }

    /**
     * Applies an edit operation to the focused edit control of the screen or popup that takes the keys.
     *
     * @param operation the operation
     */
    public void applyEditOperation(@NotNull TextEditOperation operation) {
        GlueScreen target = this.findKeyTarget();

        if (target != null) {
            target.applyEditOperation(operation);
        }
    }

    /**
     * Finds the screen or popup that takes the keys: the top popup, else the screen.
     *
     * @return the screen or popup that takes the keys, or {@code null} without a current screen
     */
    private @Nullable GlueScreen findKeyTarget() {
        GlueScreen target = this.screen;

        while (target != null && target.getPopup() != null) {
            target = target.getPopup();
        }

        return target;
    }

    /**
     * Finds the screen or popup whose dialog an open dialog is: the current screen or one of its popups, else the current screen for a dialog
     * of the game's console.
     *
     * @param dialog the open dialog
     * @return the screen or popup whose dialog it is, or {@code null} without a current screen
     */
    private @Nullable GlueScreen findScreen(@NotNull ScrDialog dialog) {
        for (GlueScreen shown = this.screen; shown != null; shown = shown.getPopup()) {
            if (shown.getLayer() == dialog) {
                return shown;
            }
        }

        return this.screen;
    }


    /**
     * @return the current screen
     * @throws IllegalStateException if no screen is current
     */
    private @NotNull GlueScreen requireScreen() {
        GlueScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The glue shows no screen.");
        }

        return current;
    }

    /**
     * Shows the queued screen error over the current screen once and clears it.
     */
    private void showScreenError() {
        if (this.screenError == null) {
            return;
        }

        String message = this.context.getNetworkText().get(this.screenError);

        this.screenError = null;
        this.requireScreen().showError(message);
    }

    /**
     * Creates the screen a glue opened after a game starts at: the score screen when there is one, then the resume screen.
     *
     * @param resume the screen to continue at
     * @return the first screen
     */
    private @NotNull GlueScreen createResumeScreen(@NotNull GlueResume resume) {
        ScoreScreen score = resume.getScore();

        if (score == null) {
            return this.resume(resume);
        }

        Path watched = score.getWatchedReplay();
        Runnable watch = watched == null
                         ? () -> this.screenSwitch.replace(this.resume(resume))
                         : () -> this.gameRequest = GlueGameRequest.createReplayWithReturnDestination(watched,
                                                                                                      resume.getPlayerName(),
                                                                                                      resume.isExpansion(),
                                                                                                      resume.getDestination());

        return new GlueScoreScreen(score, resume.getReplaySaver(), () -> this.screenSwitch.replace(this.resume(resume)), watch);
    }

    /**
     * Restores the game choice of a resumed glue, raises the player's campaign progress after a won mission and opens the glue's screen; a
     * campaign mission chosen in the game opens its ready room instead ({@link #openChosenMission}).
     *
     * @param resume the screen to continue at
     * @return the resumed screen
     */
    private @NotNull GlueScreen resume(@NotNull GlueResume resume) {
        CampaignEpisodes.Entry chosen = resume.getChosenMission();

        if (chosen != null) {
            return this.openChosenMission(chosen);
        }

        this.context.setExpansion(resume.isExpansion());

        CampaignEpisodes.Entry played = resume.getCampaignMission() < 0
                                        ? null
                                        : CampaignEpisodes.findMissionEntry(resume.isExpansion(), resume.getCampaignMission());
        // Continue a won mission at the next entry or the scenario selected by its map.
        CampaignEpisodes.Entry target = played == null || !resume.isVictory() ? null : this.walkAfterVictory(played, resume.getCampaignScenario());

        if (target != null) {
            advanceProgress(this.context.getCharacter(), resume.isExpansion(), target);
        }

        GlueScreen next;
        GlueGameRequest nextScenario = resume.getNextScenario();

        if (nextScenario != null) {
            next = this.openNextScenario(nextScenario);
        } else if (played != null) {
            // Continue a victory after its finale; a defeat returns to the ready room and replays the establishing shot.
            next = target != null ? this.continueAfterVictory(played, target) : this.openReadyRoom(played);
        } else {
            GlueNavigator.Destination destination = resume.getDestination();

            next = this.registry.create(this.context, destination);
        }

        return next;
    }

    /**
     * Returns the next campaign entry or the mission named by a scenario, keeping the played entry when no target is found.
     *
     * @param played   the won mission's entry
     * @param scenario the scenario selected by the mission's map, or {@code null} for none
     * @return the entry to continue at
     */
    private CampaignEpisodes.@NotNull Entry walkAfterVictory(CampaignEpisodes.@NotNull Entry played, @Nullable String scenario) {
        if (scenario == null || scenario.isEmpty()) {
            CampaignEpisodes.Entry next = played.createNextEntry();

            return next == null ? played : next;
        }

        try {
            CampaignEpisodes.Entry named = CampaignEpisodes.findScenario(scenario, CampaignMissions.load(this.canvas.getResources()));

            return named == null ? played : named;
        } catch (IOException exception) {
            LOGGER.warning("CAMPAIGN SCENARIO UNAVAILABLE: " + scenario + ": " + exception.getMessage());

            return played;
        }
    }

    /**
     * Opens the next custom scenario in its ready room, or queues a campaign-link error over campaign selection.
     *
     * @param request the next scenario
     * @return the ready room, or the campaign screen if the scenario cannot be loaded
     */
    private @NotNull GlueScreen openNextScenario(@NotNull GlueGameRequest request) {
        try {
            return ReadyRoomScreen.createForCustomGame(request, this.context.isMapCompatibility());
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("NEXT SCENARIO UNAVAILABLE: " + request.getPath() + ": " + exception.getMessage());
            this.screenError = CAMPAIGN_LINK_ERROR;

            return new CampaignScreen(this.context.isExpansion());
        }
    }

    /**
     * Creates the campaign entry screen, its cinematic or its ready room.
     *
     * @param entry the entry, or {@code null} at the end of the episode
     * @return the created screen
     */
    private @NotNull GlueScreen createCampaignScreen(CampaignEpisodes.@Nullable Entry entry) {
        // Show the ending after the last episode.
        if (entry != null && entry.isEnding()) {
            GlueNavigator.Destination destination = GlueNavigator.Destination.ENDING;

            return this.registry.create(this.context, destination);
        }

        if (entry == null || entry.getMission() == 0) {
            return new CampaignScreen(this.context.isExpansion());
        }

        if (entry.getCinematic() != 0) {
            return new CinematicScreen(CinematicScreen.createSequenceWithPrelude(entry.getCinematic()),
                                       () -> this.context.getNavigator().playCampaign(entry.createNextEntry()));
        }

        return this.openReadyRoom(entry);
    }

    /**
     * Opens the ready room of a campaign mission chosen in a game, in the mission's campaign: after its establishing shot
     * ({@link #openReadyRoom}), or with {@link GlueContext#isNoGlues} the mission starts at once.
     *
     * @param mission the chosen mission entry
     * @return the establishing shot screen, or the ready room
     */
    private @NotNull GlueScreen openChosenMission(CampaignEpisodes.@NotNull Entry mission) {
        this.context.setExpansion(mission.isExpansion());

        if (this.context.isNoGlues()) {
            this.gameRequest = GlueGameRequest.createCampaign(this.context.getPlayerName(), mission.isExpansion(), mission.getMission());
        }

        return this.openReadyRoom(mission);
    }

    /**
     * Creates a mission ready room after its establishing shot when one is available and {@link GlueContext#isNoGlues} does not skip it.
     *
     * @param entry the mission entry
     * @return the establishing shot screen, or the ready room
     */
    private @NotNull GlueScreen openReadyRoom(CampaignEpisodes.@NotNull Entry entry) {
        String shot = EstablishingShot.getName(entry.getMission());

        if (shot == null || this.context.isNoGlues()) {
            return new ReadyRoomScreen(entry);
        }

        return new EstablishingShotScreen(shot, () -> this.screenSwitch.replace(new ReadyRoomScreen(entry)));
    }

    /**
     * Continues at the target entry after the played mission's finale, when one is available and {@link GlueContext#isNoGlues} does not skip
     * it.
     *
     * @param played the won mission's entry
     * @param target the entry to continue at
     * @return the finale screen, or the target entry's screen
     */
    private @NotNull GlueScreen continueAfterVictory(CampaignEpisodes.@NotNull Entry played, CampaignEpisodes.@NotNull Entry target) {
        String finale = EstablishingShot.getFinaleName(played.getMission());

        if (finale == null || this.context.isNoGlues()) {
            return this.createCampaignScreen(target);
        }

        return new EstablishingShotScreen(finale, () -> this.screenSwitch.replace(this.createCampaignScreen(target)));
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * This method is invoked automatically on objects managed by the
     * {@code try}-with-resources statement.
     *
     * @apiNote While this interface method is declared to throw {@code
     *         Exception}, implementers are <em>strongly</em> encouraged to
     *         declare concrete implementations of the {@code close} method to
     *         throw more specific exceptions, or to throw no exception at all
     *         if the close operation cannot fail.
     *
     *         <p>
     *         Cases where the close operation may fail require careful
     *         attention by implementers. It is strongly advised to relinquish
     *         the underlying resources and to internally <em>mark</em> the
     *         resource as closed, prior to throwing the exception. The {@code
     *         close} method is unlikely to be invoked more than once and so
     *         this ensures that the resources are released in a timely manner.
     *         Furthermore it reduces problems that could arise when the resource
     *         wraps, or is wrapped, by another resource.
     *
     *         <p>
     *         <em>Implementers of this interface are also strongly advised
     *         to not have the {@code close} method throw {@link
     *         InterruptedException}.</em>
     *         <p>
     *         This exception interacts with a thread's interrupted status,
     *         and runtime misbehavior is likely to occur if an {@code
     *         InterruptedException} is {@linkplain Throwable#addSuppressed
     *         suppressed}.
     *         <p>
     *         More generally, if it would cause problems for an
     *         exception to be suppressed, the {@code AutoCloseable.close}
     *         method should not throw it.
     *
     *         <p>
     *         Note that unlike the {@link Closeable#close close}
     *         method of {@link Closeable}, this {@code close} method
     *         is <em>not</em> required to be idempotent.  In other words,
     *         calling this {@code close} method more than once may have some
     *         visible side effect, unlike {@code Closeable.close} which is
     *         required to have no effect if called more than once.
     *         <p>
     *         However, implementers of this interface are strongly encouraged
     *         to make their {@code close} methods idempotent.
     * @implSpec Releases the popups, the current screen, the glue textures and the glue sounds; the client resources stay open.
     */
    @Override
    public void close() {
        // The popups close, top first, then the current screen.
        for (int index = this.popups.size() - 1; index >= 0; index--) {
            this.popups.remove(index).close();
        }

        GlueScreen current = this.screen;

        if (current != null) {
            this.leave(current);
        }

        this.audio.close();
        this.canvas.close();
    }
}
