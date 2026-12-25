package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.catalog.ReleaseStatus;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.ui.ScaledUiSpace;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.Music;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.cursor.GameCursor;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorMode;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.DialogSpaceUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.SheetFrameRecords;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ObserverProduction;
import org.fogofwarlabs.sc4j.scr.client.ui.portrait.PortraitTables;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedGraphics;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedImage;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrModGraphics;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceTimers;
import org.fogofwarlabs.sc4j.scr.game.presentation.MusicRotation;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Owns the renderer, fonts, cursor and shared resource caches for the client run over an opened installation, which it reads and leaves open:
 * whoever opened the installation closes it. Creation and use require the window's OpenGL context. The work of the client's screens and loads runs
 * in the client's work scope ({@link #getWork()}), which the engine client owns.
 */
public final class ClientContext implements AutoCloseable {
    /**
     * The table steps of {@link #loadClientData}: the sound table, the portrait tables, the production panel tables. One step per added image
     * follows them ({@link #getClientDataStepCount()}).
     */
    private static final int TABLE_STEP_COUNT = 3;
    private static final int SOUND_TABLE_STEP = 0;
    private static final int PORTRAIT_TABLES_STEP = 1;
    private static final int OBSERVER_PRODUCTION_STEP = 2;

    private static final int NO_HD_TILESET = -1;

    /**
     * The initial state of the global generator.
     */
    private static final int GLOBAL_RANDOM_SEED = 0;
    /**
     * The enable flag that closes the global generator's gate.
     */
    private static final int GLOBAL_RANDOM_DISABLED = 0;

    /**
     * Creates a {@link ClientContext} instance with the acquired client resources, the run's Beacon.Link, its text presenter and its release
     * status. The installation and the audio's mixer stay their owners': the context closes neither, also when the creation fails.
     *
     * @param platform      the client platform the client runs on
     * @param work          the client's work scope, which the engine client owns
     * @param device        the graphics device of the client window, which the interface renderer draws with
     * @param installLayout the selected client directories
     * @param installation  the opened StarCraft: Remastered installation, which stays open until its opener closes it
     * @param locale        the text locale, for example {@code koKR}
     * @param layers        the client's layer stack, which holds the open dialogs
     * @param surface       supplies the client's surface of the last frame, or {@code null} before the first frame
     * @param audio         the client audio, or {@code null} to play no sound
     * @param beaconLink    the Beacon.Link sessions of the multiplayer screens
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param releaseStatus the running SC4J version and how it stands against the latest SC4J release
     * @return the created {@link ClientContext} instance
     * @throws IOException if the renderer or the fonts cannot be loaded
     */
    public static @NotNull ClientContext open(@NotNull ClientPlatform platform, @NotNull WorkScope work, @NotNull GraphicsDevice device,
                                              @NotNull InstallLayout installLayout, @NotNull ScrInstallation installation, @NotNull String locale,
                                              @NotNull UiLayerStack layers, @NotNull Supplier<@Nullable UiSurface> surface,
                                              @Nullable ClientAudio audio,
                                              @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter,
                                              @NotNull ReleaseStatus releaseStatus) throws IOException {
        ScrResourceProvider resources = installation.getResources();
        InterfaceRenderer renderer = null;
        InterfaceFonts gameFonts = null;
        InterfaceFonts glueFonts = null;

        try {
            renderer  = new InterfaceRenderer(device);
            gameFonts = new InterfaceFonts(resources, renderer, locale, InterfaceFonts.Set.GAME, installLayout.getFontDirectories());
            glueFonts = new InterfaceFonts(resources, renderer, locale, InterfaceFonts.Set.GLUE, installLayout.getFontDirectories());

            renderer.setTextFonts(gameFonts);

            return new ClientContext(platform, work, installLayout, installation, renderer, gameFonts, glueFonts,
                                     new GameCursor(resources, renderer), layers, surface, audio, beaconLink, textPresenter, releaseStatus);
        } catch (IOException | RuntimeException exception) {
            if (glueFonts != null) {
                glueFonts.close();
            }

            if (gameFonts != null) {
                gameFonts.close();
            }

            if (renderer != null) {
                renderer.close();
            }

            throw exception;
        }
    }

    private final @NotNull ClientPlatform platform;
    private final @NotNull WorkScope work;
    private final @NotNull InstallLayout installLayout;

    private final @NotNull Map<Integer, InterfaceAssets> tilesetAssets;

    private final @NotNull ScrInstallation installation;
    private final @NotNull InterfaceRenderer interfaceRenderer;
    private final @NotNull InterfaceFonts gameFonts;
    private final @NotNull InterfaceFonts glueFonts;

    private final @NotNull GameCursor cursor;

    /**
     * The client's layer stack, which holds the open dialogs.
     */
    private final @NotNull UiLayerStack layers;
    /**
     * Supplies the client's surface of the last frame, or {@code null} before the first frame.
     */
    private final @NotNull Supplier<@Nullable UiSurface> surface;
    /**
     * The space of the dialogs the glue's screens open, placed where the glue's canvas shows its interface pixels ({@link #placeGlueDialogs}).
     */
    private final @NotNull ScaledUiSpace glueSpace;
    /**
     * The space of the other dialogs (the console's and the game's), placed where the console shows its interface pixels
     * ({@link #placeConsoleDialogs}).
     */
    private final @NotNull ScaledUiSpace consoleSpace;
    /**
     * The input procedure of the open dialogs, which runs the client's native procedures ({@link #setDialogInput}).
     */
    private ScrDialog.@Nullable InputProcedure dialogInput;

    private final @NotNull InterfaceTimers timers;
    private final @NotNull SheetFrameRecords sheetFrameRecords;

    private final @Nullable ClientAudio audio;
    private final @NotNull Music music;
    /**
     * The game music rotation of this client process, which every non-campaign game start advances.
     */
    private final @NotNull MusicRotation musicRotation;

    /**
     * The player colour mode of this client process, which Shift+Tab cycles in every game.
     */
    private final @NotNull PlayerColorMode playerColorMode;

    private final @NotNull BeaconLinkAccess beaconLink;
    private final @NotNull ScrTextPresenter textPresenter;
    private final @NotNull ReleaseStatus releaseStatus;

    /**
     * The player of the run: the run's account, else the local ID chosen on the ID screen or a guest account before one is chosen.
     */
    private @NotNull ClientPlayer player;

    /**
     * The global generator, which holds the random state of the last finished game. Its gate starts closed; the lobby's race resolution opens it
     * while it draws.
     */
    private final @NotNull LcgRandom globalRandom;
    /**
     * The cheat flags of the last game of this client process, of which the next game keeps {@link GameCheats#KEPT_FLAGS}.
     */
    private int cheatFlags;

    /**
     * The client window, or {@code null} while it does not exist (an offscreen test).
     */
    private @Nullable HostWindow window;
    private final @NotNull TextClipboard clipboard;

    /**
     * The HD image set of the selected graphics, loaded once when selected and kept across the menus and games.
     */
    private @Nullable HdImageSet hdImages;
    /**
     * The HD tileset assets of the last map's tileset, for the image set's animations.
     */
    private @Nullable HdRenderAssets hdTilesetAssets;
    /**
     * The tileset of {@link #hdTilesetAssets}, or {@code -1} while none is loaded.
     */
    private int hdTileset;

    /**
     * The localized text tables of the client locale, loaded once and again only on a locale change.
     */
    private @Nullable TextTables textTables;
    /**
     * The sound names of {@code rez/sfx.json}, loaded at the client start.
     */
    private @Nullable SoundTable soundTable;
    /**
     * The portrait tables of {@code arr/portdata.dat} and {@code arr/portdata.tbl}, loaded at the client start.
     */
    private @Nullable PortraitTables portraitTables;
    /**
     * The icon tables of the replay production panel ({@code ObserverPanel2}), loaded at the client start.
     */
    private @Nullable ObserverProduction observerProduction;

    /**
     * Creates a {@link ClientContext} instance for the acquired client resources.
     *
     * @param platform          the client platform the client runs on
     * @param work              the client's work scope, which the engine client owns
     * @param installLayout     the selected client directories
     * @param installation      the opened installation
     * @param interfaceRenderer the shared interface renderer
     * @param gameFonts         the game font set
     * @param glueFonts         the menu font set
     * @param cursor            the drawn cursor
     * @param layers            the client's layer stack, which holds the open dialogs
     * @param surface           supplies the client's surface of the last frame, or {@code null} before the first frame
     * @param audio             the client audio, or {@code null} without sound
     * @param beaconLink        the Beacon.Link sessions of the multiplayer screens
     * @param textPresenter     how the client shows map texts and the texts of other players
     * @param releaseStatus     the running SC4J version and how it stands against the latest SC4J release
     */
    private ClientContext(@NotNull ClientPlatform platform, @NotNull WorkScope work,
                          @NotNull InstallLayout installLayout,
                          @NotNull ScrInstallation installation,
                          @NotNull InterfaceRenderer interfaceRenderer,
                          @NotNull InterfaceFonts gameFonts, @NotNull InterfaceFonts glueFonts,
                          @NotNull GameCursor cursor,
                          @NotNull UiLayerStack layers, @NotNull Supplier<@Nullable UiSurface> surface,
                          @Nullable ClientAudio audio,
                          @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter,
                          @NotNull ReleaseStatus releaseStatus) {
        this.platform      = platform;
        this.work          = work;
        this.installLayout = installLayout;

        this.tilesetAssets = new HashMap<>();

        this.installation      = installation;
        this.interfaceRenderer = interfaceRenderer;
        this.gameFonts         = gameFonts;
        this.glueFonts         = glueFonts;

        this.cursor = cursor;

        this.layers       = layers;
        this.surface      = surface;
        this.glueSpace    = new ScaledUiSpace(InterfaceTransform.ORIGINAL_WIDTH, InterfaceTransform.INTERFACE_HEIGHT);
        this.consoleSpace = new ScaledUiSpace(InterfaceTransform.ORIGINAL_WIDTH, InterfaceTransform.INTERFACE_HEIGHT);
        this.dialogInput  = null;

        this.timers            = new InterfaceTimers();
        this.sheetFrameRecords = new SheetFrameRecords(installation.getResources());

        this.audio         = audio;
        this.music         = new Music(installation.getResources(), audio);
        this.musicRotation = new MusicRotation();

        this.playerColorMode = new PlayerColorMode();

        this.beaconLink    = beaconLink;
        this.textPresenter = textPresenter;
        this.releaseStatus = releaseStatus;

        this.player = ClientPlayer.of(beaconLink.getAccount());

        this.globalRandom = new LcgRandom(GLOBAL_RANDOM_SEED);
        this.globalRandom.setEnabled(GLOBAL_RANDOM_DISABLED);
        this.cheatFlags = 0;

        this.window    = null;
        this.clipboard = new WindowClipboard(() -> this.window);

        this.hdImages        = null;
        this.hdTilesetAssets = null;
        this.hdTileset       = NO_HD_TILESET;

        this.textTables         = null;
        this.soundTable         = null;
        this.portraitTables     = null;
        this.observerProduction = null;
    }

    /**
     * @return the Beacon.Link sessions of the multiplayer screens
     */
    public @NotNull BeaconLinkAccess getBeaconLink() {
        return this.beaconLink;
    }

    /**
     * @return how the client shows map texts and the texts of other players
     */
    public @NotNull ScrTextPresenter getTextPresenter() {
        return this.textPresenter;
    }

    /**
     * @return the running SC4J version and how it stands against the latest SC4J release
     */
    public @NotNull ReleaseStatus getReleaseStatus() {
        return this.releaseStatus;
    }

    /**
     * @return the player of the run: the run's account, else the chosen local ID or a guest account
     */
    public @NotNull ClientPlayer getPlayer() {
        return this.player;
    }

    /**
     * Makes a local ID the player of a run without an account.
     *
     * @param name     the ID's name
     * @param fileName the file name of the ID's character file, which names its saved-game folder
     * @throws IllegalStateException if the run has an account
     */
    public void chooseLocalId(@NotNull String name, @NotNull String fileName) {
        if (this.beaconLink.getAccount() != null) {
            throw Exceptions.newIllegalStateException("A run with an account plays as its account.");
        }

        this.player = ClientPlayer.ofLocalId(name, fileName);
    }

    /**
     * @return the selected client directories
     */
    public @NotNull InstallLayout getInstallLayout() {
        return this.installLayout;
    }

    /**
     * @return the resource provider of the installation, open for the whole run
     */
    public @NotNull ScrResourceProvider getResources() {
        return this.installation.getResources();
    }

    /**
     * @return the opened installation, open for the whole run
     */
    public @NotNull ScrInstallation getInstallation() {
        return this.installation;
    }

    /**
     * @return the interface renderer of the menus and the console
     */
    public @NotNull InterfaceRenderer getInterfaceRenderer() {
        return this.interfaceRenderer;
    }

    /**
     * @return the four game dialog font slots: {@code font8}, {@code font10}, {@code font16} and {@code font16x}
     */
    public @NotNull InterfaceFonts getGameFonts() {
        return this.gameFonts;
    }

    /**
     * @return the four menu dialog font slots: {@code font10}, {@code font14}, {@code font16} and {@code font16x}
     */
    public @NotNull InterfaceFonts getGlueFonts() {
        return this.glueFonts;
    }

    /**
     * @return the drawn game cursor
     */
    public @NotNull GameCursor getCursor() {
        return this.cursor;
    }

    /**
     * @return the client's layer stack of the open menu and in-game dialogs ({@link ScrDialog}) and the engine client's own layers
     */
    public @NotNull UiLayerStack getLayers() {
        return this.layers;
    }

    /**
     * @return the space of the dialogs the glue's screens open, in the glue's interface pixels ({@link #placeGlueDialogs})
     */
    public @NotNull ScaledUiSpace getGlueSpace() {
        return this.glueSpace;
    }

    /**
     * @return the shared interface timer list for menus and in-game dialogs
     */
    public @NotNull InterfaceTimers getTimers() {
        return this.timers;
    }

    /**
     * @return the shared cache of the dialog sheets' GRP frame offsets and sizes
     */
    public @NotNull SheetFrameRecords getSheetFrameRecords() {
        return this.sheetFrameRecords;
    }

    /**
     * @return the client platform the client runs on: its audio, video decoder and host clock
     */
    public @NotNull ClientPlatform getPlatform() {
        return this.platform;
    }

    /**
     * @return the client's work scope, in which the client's screens and loads run their work
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the client window, or {@code null} while it does not exist
     */
    public @Nullable HostWindow getWindow() {
        return this.window;
    }

    /**
     * Sets the client window whose clipboard and focus the screens use.
     *
     * @param window the client window, or {@code null} while it does not exist
     */
    public void setWindow(@Nullable HostWindow window) {
        this.window = window;
    }

    /**
     * @return the system clipboard of the client window; without the window it holds nothing
     */
    public @NotNull TextClipboard getClipboard() {
        return this.clipboard;
    }

    /**
     * @return the client audio, or {@code null} if the client plays no sound
     */
    public @Nullable ClientAudio getAudio() {
        return this.audio;
    }

    /**
     * @return the music of the glue screens and the games
     */
    public @NotNull Music getMusic() {
        return this.music;
    }

    /**
     * @return the game music rotation of this client process, which every non-campaign game start advances
     */
    public @NotNull MusicRotation getMusicRotation() {
        return this.musicRotation;
    }

    /**
     * @return the player colour mode of this client process, which Shift+Tab cycles in every game
     */
    public @NotNull PlayerColorMode getPlayerColorMode() {
        return this.playerColorMode;
    }

    /**
     * @return the global generator, which holds the random state of the last finished game
     */
    public @NotNull LcgRandom getGlobalRandom() {
        return this.globalRandom;
    }

    /**
     * @return the cheat flags of the last game of this client process, {@code 0} before the first game
     */
    public int getCheatFlags() {
        return this.cheatFlags;
    }

    /**
     * Sets the cheat flags of the last game of this client process, read by the glue and kept in part by the next game.
     *
     * @param cheatFlags the cheat flags at the end of the game
     */
    public void setCheatFlags(int cheatFlags) {
        this.cheatFlags = cheatFlags;
    }

    /**
     * @return the HD image set of the selected graphics, or {@code null} with the SD graphics
     */
    public @Nullable HdImageSet getHdImages() {
        return this.hdImages;
    }

    /**
     * Sets the HD image set (a graphics change): the previous set and the tileset assets built on it are released.
     *
     * @param images the new image set, or {@code null} for the SD graphics
     */
    public void setHdImages(@Nullable HdImageSet images) {
        if (this.hdImages == images) {
            return;
        }

        this.hdTilesetAssets = null;
        this.hdTileset       = NO_HD_TILESET;

        if (this.hdImages != null) {
            this.hdImages.close();
        }

        this.hdImages = images;
    }


    /**
     * Places the space of the glue's dialogs where the glue's canvas shows its interface pixels in the window ({@link DialogSpaceUtils#place}); the
     * glue places it whenever it places its canvas.
     *
     * @param canvas the transform of the glue's interface pixels to framebuffer pixels
     */
    public void placeGlueDialogs(@NotNull InterfaceTransform canvas) {
        DialogSpaceUtils.place(this.glueSpace, canvas, this.surface.get());
    }

    /**
     * Places the space of the other dialogs (the console's and the game's) where the console shows its interface pixels in the window
     * ({@link DialogSpaceUtils#place}); the game places it whenever it routes the pointer to its dialogs.
     *
     * @param layout the transform of the console's interface pixels to framebuffer pixels
     */
    public void placeConsoleDialogs(@NotNull InterfaceTransform layout) {
        DialogSpaceUtils.place(this.consoleSpace, layout, this.surface.get());
    }

    /**
     * Sets the input procedure of the dialogs opened from now on: the client's route to its native procedures, which takes the pointer, key
     * and character events and the dropped files the layer stack hands an open dialog, and the composition of the input method while the
     * client's own text route takes text ({@link ScrDialog#setInputProcedure}).
     *
     * @param dialogInput the input procedure, or {@code null} while the dialogs take no input but the composition of their text input controls
     */
    public void setDialogInput(ScrDialog.@Nullable InputProcedure dialogInput) {
        this.dialogInput = dialogInput;
    }

    /**
     * Opens a dialog over the others on the client's layer stack, in the space it has, else in the console's space ({@link #placeConsoleDialogs}),
     * with the client's input procedure ({@link #setDialogInput}); a dialog already open moves to the top and keeps its press and hover.
     *
     * @param dialog the dialog
     */
    public void openDialog(@NotNull ScrDialog dialog) {
        if (dialog.findSpace() == null) {
            dialog.setSpace(this.consoleSpace);
        }

        dialog.setInputProcedure(this.dialogInput);

        this.layers.push(dialog);
    }

    /**
     * Closes a dialog; it gives up its hover and press.
     *
     * @param dialog the dialog
     */
    public void closeDialog(@NotNull ScrDialog dialog) {
        this.layers.remove(dialog);
    }

    /**
     * Moves every open dialog to the position its anchor gives now ({@link ScrDialog#moveToAnchor}), before the layer stack routes a pointer
     * event to them.
     */
    void moveDialogsToAnchors() {
        List<UiLayer> open = this.layers.getLayers();

        for (int index = 0; index < open.size(); index++) {
            if (open.get(index) instanceof ScrDialog dialog) {
                dialog.moveToAnchor();
            }
        }
    }


    /**
     * Returns the localized text tables of a locale, loading them on the first call and when the locale changes.
     *
     * @param locale the locale such as {@code koKR}
     * @return the tables
     * @throws IOException if a table is missing or malformed
     */
    public @NotNull TextTables getTextTables(@NotNull String locale) throws IOException {
        TextTables tables = this.textTables;

        if (tables == null || !tables.getLocale().equals(locale)) {
            tables          = TextTables.load(this.getResources(), locale);
            this.textTables = tables;
        }

        return tables;
    }

    /**
     * Returns the game data of the installation. Games use their own copy through {@link GameData#createGameCopy}.
     *
     * @return the game data
     */
    public @NotNull GameData getGameData() {
        return this.installation.getGameData();
    }

    /**
     * Returns the sound names of {@code rez/sfx.json}, loading them on the first call.
     *
     * @return the table
     * @throws IOException if {@code rez/sfx.json} cannot be read
     */
    public @NotNull SoundTable getSoundTable() throws IOException {
        SoundTable table = this.soundTable;

        if (table == null) {
            table           = SoundTable.load(this.getResources());
            this.soundTable = table;
        }

        return table;
    }

    /**
     * Returns the portrait tables shared by every portrait player, loading them on the first call.
     *
     * @return the tables
     * @throws IOException if a portrait table is missing or malformed
     */
    public @NotNull PortraitTables getPortraitTables() throws IOException {
        PortraitTables tables = this.portraitTables;

        if (tables == null) {
            tables              = PortraitTables.load(this.getResources());
            this.portraitTables = tables;
        }

        return tables;
    }

    /**
     * Returns the icon tables of the replay production panel, loading them on the first call.
     *
     * @return the tables
     * @throws IOException if the panel script cannot be read
     */
    public @NotNull ObserverProduction getObserverProduction() throws IOException {
        ObserverProduction production = this.observerProduction;

        if (production == null) {
            production              = ObserverProduction.load(this.getResources());
            this.observerProduction = production;
        }

        return production;
    }


    /**
     * Loads and caches HD tileset assets for the current image set and animations.
     *
     * @param tileset the map tileset index
     * @return the tileset assets
     * @throws IOException if there is no image set or the assets cannot be read
     */
    public @NotNull HdRenderAssets getHdTilesetAssets(int tileset) throws IOException {
        HdImageSet images = this.hdImages;

        if (images == null) {
            throw Exceptions.newIOException("HD images are unavailable.");
        }

        HdRenderAssets assets = this.hdTilesetAssets;

        if (assets == null || this.hdTileset != tileset || assets.getAnimations() != images.getAnimations()) {
            ContentDefinition content = this.getGameData().getGameDefinition().getContentDefinition();

            this.hdTilesetAssets = null;
            assets               = HdRenderAssets.load(content, tileset, images.getAnimations());
            this.hdTilesetAssets = assets;
            this.hdTileset       = tileset;
        }

        return assets;
    }

    /**
     * Returns the interface data of a tileset for lookups that do not depend on the asset set (the tile groups and minimap colours of a map preview),
     * loaded once per run. Painters keep their own {@link InterfaceAssets}, whose asset set they select.
     *
     * @param tileset the tileset index
     * @return the tileset's interface data
     * @throws IOException if the tileset cannot be read
     */
    public @NotNull InterfaceAssets getTilesetAssets(int tileset) throws IOException {
        InterfaceAssets assets = this.tilesetAssets.get(tileset);

        if (assets == null) {
            assets = InterfaceAssets.load(this.getResources(), tileset);
            this.tilesetAssets.put(tileset, assets);
        }

        return assets;
    }


    /**
     * Returns the number of steps of {@link #loadClientData}: the three tables, then one per image the mods add.
     *
     * @return the number of steps
     */
    public int getClientDataStepCount() {
        return TABLE_STEP_COUNT + this.getGameData().getAddedGraphics().getImages().size();
    }

    /**
     * Loads one step of the client's locale-independent game data; a loaded step is kept. The steps are {@code 0} the sound table, {@code 1}
     * the portrait tables, {@code 2} the production panel, then the SD frames of the added images in id order ({@link #getClientDataStepCount()}).
     *
     * @param step the step
     * @throws IOException              if the table or the frames are missing or malformed
     * @throws IllegalArgumentException if the step is unknown
     */
    public void loadClientData(int step) throws IOException {
        switch (step) {
            case SOUND_TABLE_STEP -> this.getSoundTable();
            case PORTRAIT_TABLES_STEP -> this.getPortraitTables();
            case OBSERVER_PRODUCTION_STEP -> this.getObserverProduction();
            default -> this.loadAddedImage(step);
        }
    }

    /**
     * Loads the SD frames of an added image: the frames the games read when they create it ({@link GameData#getGrpFile}) and the sprite sheet
     * the renderers draw ({@link ScrModGraphics#loadSheet()}). The HD frames load with the HD image set.
     *
     * @param step the step, {@link #TABLE_STEP_COUNT} for the first added image
     * @throws IOException              if the frames are missing or malformed
     * @throws IllegalArgumentException if the step names no added image
     */
    private void loadAddedImage(int step) throws IOException {
        GameData data = this.getGameData();
        List<ScrAddedImage> images = data.getAddedGraphics().getImages();
        int index = step - TABLE_STEP_COUNT;

        if (index < 0 || index >= images.size()) {
            throw Exceptions.newIllegalArgumentException("Unknown client data step: {0}", step);
        }

        ScrModGraphics graphics = images.get(index).getGraphics();

        data.getGrpFile(ScrAddedGraphics.FIRST_IMAGE_ID + index);

        if (graphics != null) {
            graphics.loadSheet();
        }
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
     * @implSpec Closes the music, image set, cursor, fonts and renderer in this order; the installation and the audio's mixer stay their
     *         owners'. A close failure propagates and skips the remaining steps.
     */
    @Override
    public void close() {
        this.music.close();
        this.setHdImages(null);
        this.cursor.close();
        this.interfaceRenderer.releaseTextFonts(this.gameFonts);
        this.glueFonts.close();
        this.gameFonts.close();
        this.interfaceRenderer.close();
    }
}
