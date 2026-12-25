package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingBeaconLink;
import org.fogofwarlabs.sc4j.catalog.ReleaseState;
import org.fogofwarlabs.sc4j.catalog.ReleaseStatus;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.scr.client.BeaconLinkAccess;
import org.fogofwarlabs.sc4j.scr.client.ClientContext;
import org.fogofwarlabs.sc4j.scr.client.ScrInstallation;
import org.fogofwarlabs.sc4j.scr.client.audio.FixedVolume;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.*;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Draws the glue's Beacon.Link screens offscreen: a hidden window's graphics device, a render target of the frame size, the installed client
 * resources and a Beacon.Link of one registered node whose session's community part is the given one ({@link RecordingBeaconLink}), played
 * with the account {@value #ACCOUNT_NAME} unless the scenario names another account or none.
 */
public final class BeaconLinkGlueScenario implements AutoCloseable {
    /**
     * The name of the scenario's account.
     */
    public static final @NotNull String ACCOUNT_NAME = "Raynor";
    /**
     * The mod id of the session's player and of the players who can play with it.
     */
    public static final @NotNull String MOD_ID = "scr";
    /**
     * The mod version of the session's player and of the players who can play with it.
     */
    public static final @NotNull String MOD_VERSION = "0.1.0";
    /**
     * The running SC4J version of a scenario's run, independent of the built version.
     */
    public static final @NotNull SemanticVersion RUNNING_VERSION = Objects.requireNonNull(SemanticVersion.parse("0.1.0"));
    /**
     * The release status of a run whose latest release is not known, which a scenario's run has unless another is given.
     */
    public static final @NotNull ReleaseStatus UNKNOWN_RELEASE = ReleaseStatus.of(RUNNING_VERSION, ReleaseState.UNKNOWN, null);

    private static final int WINDOW_WIDTH = 640;
    private static final int WINDOW_HEIGHT = 480;
    /**
     * The frozen host time step between two client frames and the drawn time a screen gets to settle (swish, fades), in milliseconds.
     */
    private static final int FRAME_MILLISECONDS = 20;
    private static final int SETTLE_MILLISECONDS = 3000;
    /**
     * The width of the Beacon.Link dialogs, centered on the interface's width.
     */
    private static final float DIALOG_WIDTH = 640;
    private static final int CENTER_DIVISOR = 2;
    private static final int NO_MODIFIERS = 0;

    /**
     * Hands the glue the input the client's layer stack hands an open dialog, as the client's dialog input procedure does: the pending event
     * goes to the glue with the dialog, and a pointer move hovers the dialog's control.
     */
    private final class GlueDialogInput implements ScrDialog.InputProcedure {
        /**
         * Handles an input event the layer stack hands a dialog: a pointer, key or character event, a wheel movement, dropped files no control
         * takes, or the composition of the input method while the client's own text route takes text.
         * <p>
         * Leaves a composition to what lies under the dialog and takes every other event.
         *
         * @param dialog the dialog the stack hands the event to
         * @param event  the event, pointer positions in the dialog's space
         * @return {@code true} if the procedure used the event, {@code false} to leave it to what lies under the dialog
         */
        @Override
        public boolean handleInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            if (event.isCompositionEvent()) {
                return false;
            }

            InputEvent pending = BeaconLinkGlueScenario.this.takePendingInput();

            if (pending != null) {
                BeaconLinkGlueScenario.this.glue.handleDialogInput(pending, dialog, event);
            }

            if (event.getType() == InputEvent.Type.POINTER_MOVED) {
                BeaconLinkGlueScenario.this.glue.hoverDialog(dialog, event);
            }

            return true;
        }

        /**
         * Handles a pointer move while a dialog holds a press and the hover goes on to another layer
         * ({@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}): the move drags the pressed control, and the dialog's hover stays as the stack set it.
         *
         * @param dialog the dialog that holds the press
         * @param event  the pointer move, its position in the dialog's space
         */
        @Override
        public void handleHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
            InputEvent pending = BeaconLinkGlueScenario.this.takePendingInput();

            if (pending != null) {
                BeaconLinkGlueScenario.this.glue.handleDialogInput(pending, dialog, event);
            }
        }

        /**
         * Returns whether the client's own text route takes typed text, so that a dialog without a text input control of its own lets the
         * input method compose text and hands the composition to the procedure.
         *
         * @return {@code true} if the client's text route takes typed text, {@code false} otherwise
         */
        @Override
        public boolean isTakingText() {
            return false;
        }
    }

    /**
     * Creates a {@link BeaconLinkGlueScenario} instance and opens the glue.
     *
     * @param root          the install root of the client's folders, empty
     * @param locale        the text locale, for example {@code koKR}
     * @param width         the frame width in pixels
     * @param height        the frame height in pixels
     * @param qualityPrefix the glue's asset set ({@link GlueCanvas#SD_PREFIX}, ...)
     * @param community     the community part of the Beacon.Link session
     * @return the created {@link BeaconLinkGlueScenario} instance
     * @throws IOException if an installed asset cannot be read
     */
    public static @NotNull BeaconLinkGlueScenario open(@NotNull Path root, @NotNull String locale,
                                                       int width, int height, @NotNull String qualityPrefix,
                                                       @NotNull CommunitySession community) throws IOException {
        return open(root, locale, width, height, qualityPrefix, community, List.of());
    }

    /**
     * Creates a {@link BeaconLinkGlueScenario} instance whose room searches find the given rooms, and opens the glue.
     *
     * @param root          the install root of the client's folders, empty
     * @param locale        the text locale, for example {@code koKR}
     * @param width         the frame width in pixels
     * @param height        the frame height in pixels
     * @param qualityPrefix the glue's asset set ({@link GlueCanvas#SD_PREFIX}, ...)
     * @param community     the community part of the Beacon.Link session
     * @param rooms         the rooms every search finds; those with a join refusal are another version's
     * @return the created {@link BeaconLinkGlueScenario} instance
     * @throws IOException if an installed asset cannot be read
     */
    public static @NotNull BeaconLinkGlueScenario open(@NotNull Path root, @NotNull String locale,
                                                       int width, int height, @NotNull String qualityPrefix,
                                                       @NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) throws IOException {
        return open(root, locale, width, height, qualityPrefix, community, rooms, ACCOUNT_NAME);
    }

    /**
     * Creates a {@link BeaconLinkGlueScenario} instance whose room searches find the given rooms and whose run has the given account, and
     * opens the glue.
     *
     * @param root          the install root of the client's folders, empty
     * @param locale        the text locale, for example {@code koKR}
     * @param width         the frame width in pixels
     * @param height        the frame height in pixels
     * @param qualityPrefix the glue's asset set ({@link GlueCanvas#SD_PREFIX}, ...)
     * @param community     the community part of the Beacon.Link session
     * @param rooms         the rooms every search finds; those with a join refusal are another version's
     * @param accountName   the name of the run's account, or {@code null} for a run without an account (a guest)
     * @return the created {@link BeaconLinkGlueScenario} instance
     * @throws IOException if an installed asset cannot be read
     */
    public static @NotNull BeaconLinkGlueScenario open(@NotNull Path root, @NotNull String locale,
                                                       int width, int height, @NotNull String qualityPrefix,
                                                       @NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms,
                                                       @Nullable String accountName) throws IOException {
        return open(root, locale, width, height, qualityPrefix, community, rooms, accountName, UNKNOWN_RELEASE);
    }

    /**
     * Creates a {@link BeaconLinkGlueScenario} instance whose room searches find the given rooms and whose run has the given account and SC4J
     * release status, and opens the glue.
     *
     * @param root          the install root of the client's folders, empty
     * @param locale        the text locale, for example {@code koKR}
     * @param width         the frame width in pixels
     * @param height        the frame height in pixels
     * @param qualityPrefix the glue's asset set ({@link GlueCanvas#SD_PREFIX}, ...)
     * @param community     the community part of the Beacon.Link session
     * @param rooms         the rooms every search finds; those with a join refusal are another version's
     * @param accountName   the name of the run's account, or {@code null} for a run without an account (a guest)
     * @param releaseStatus the running SC4J version and the latest SC4J release
     * @return the created {@link BeaconLinkGlueScenario} instance
     * @throws IOException if an installed asset cannot be read
     */
    public static @NotNull BeaconLinkGlueScenario open(@NotNull Path root, @NotNull String locale,
                                                       int width, int height, @NotNull String qualityPrefix,
                                                       @NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms,
                                                       @Nullable String accountName, @NotNull ReleaseStatus releaseStatus) throws IOException {
        ClientPlatform platform = new LwjglPlatform(VideoDecoder.NONE);
        ClientHost host = platform.createHost();

        try {
            HostWindow window = host.createWindow(WindowSettings.builder(BeaconLinkGlueScenario.class.getSimpleName(), WINDOW_WIDTH, WINDOW_HEIGHT)
                                                                .build());

            return new BeaconLinkGlueScenario(platform, host, window.getGraphicsDevice(),
                                              root, locale,
                                              width, height, qualityPrefix,
                                              community, rooms,
                                              accountName, releaseStatus);
        } catch (IOException | RuntimeException exception) {
            host.close();

            throw exception;
        }
    }

    private final @NotNull ClientHost host;
    private final int width;
    private final int height;

    private final @NotNull Texture colorTexture;
    private final @NotNull RenderTarget target;

    private final @NotNull RecordingBeaconLink beaconLink;

    private final @NotNull ScrInstallation installation;
    private final @NotNull AudioMixer mixer;
    private final @NotNull ClientContext client;

    private final @NotNull DirectGlueScreenSwitch screenSwitch;
    private final @NotNull GlueInterface glue;

    private long time;
    private @Nullable InputEvent pendingInput;

    private BeaconLinkGlueScenario(@NotNull ClientPlatform platform, @NotNull ClientHost host, @NotNull GraphicsDevice device,
                                   @NotNull Path root, @NotNull String locale,
                                   int width, int height, @NotNull String qualityPrefix,
                                   @NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms,
                                   @Nullable String accountName, @NotNull ReleaseStatus releaseStatus) throws IOException {
        this.host   = host;
        this.width  = width;
        this.height = height;

        this.colorTexture = device.createTexture(width, height, TextureFormat.RGBA8, TextureSampling.NEAREST);
        this.target       = device.createRenderTarget();
        this.target.setColorTarget(0, this.colorTexture);

        this.beaconLink = new RecordingBeaconLink(community, rooms, null, accountName);

        InstallLayout layout = ClientLaunchScenario.createLayout(root);
        GlueFolders folders = GlueFolders.of(layout);

        this.installation = ScrInstallation.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
        this.mixer        = new AudioMixer(new SilentAudioDevice(System::nanoTime));

        try {
            this.client = ClientContext.open(platform, TestWorkUtils.getScope(), device,
                                             layout, this.installation, locale,
                                             new UiLayerStack(), () -> null,
                                             FixedVolume.createFullAudio(this.mixer, platform.getSoundDecoder()),
                                             new BeaconLinkAccess(this.beaconLink, null), ScrTextPresenter.UNCHANGED,
                                             releaseStatus);
        } catch (IOException | RuntimeException exception) {
            this.mixer.close();
            this.installation.close();

            throw exception;
        }

        this.client.setDialogInput(new GlueDialogInput());

        this.screenSwitch = new DirectGlueScreenSwitch();

        try {
            this.glue = GlueInterface.open(this.client, locale, folders, null, this.screenSwitch);
        } catch (IOException | RuntimeException exception) {
            this.client.close();
            this.mixer.close();
            this.installation.close();

            throw exception;
        }

        try {
            this.screenSwitch.start(this.glue);
        } catch (IOException | RuntimeException exception) {
            this.glue.close();
            this.client.close();
            this.mixer.close();
            this.installation.close();

            throw exception;
        }

        this.time         = 0;
        this.pendingInput = null;

        this.glue.setQualityPrefix(qualityPrefix);
        this.glue.setTarget(this.target);
    }

    /**
     * @return the recorded Beacon.Link of the client, whose sessions report its failure
     */
    public @NotNull RecordingBeaconLink getBeaconLink() {
        return this.beaconLink;
    }

    /**
     * @return the client's resources, which name the run's player
     */
    public @NotNull ClientContext getClient() {
        return this.client;
    }

    /**
     * @return {@code true} if a popup is open over the screen, {@code false} otherwise
     */
    public boolean isPopupOpen() {
        return this.glue.isPopupOpen();
    }

    /**
     * @return the dialogs of the open popups, the one over the screen first
     */
    public @NotNull List<ScrDialog> getPopupDialogs() {
        return this.glue.getPopupLayers();
    }

    /**
     * @return the dialog of the shown screen, under its popups
     */
    public @NotNull ScrDialog getScreenDialog() {
        return (ScrDialog) this.client.getLayers().getLayers().getLast();
    }

    /**
     * Shows a screen and draws it until it settled.
     *
     * @param destination the screen
     */
    public void show(GlueNavigator.@NotNull Destination destination) {
        this.glue.showScreen(destination);
        this.settle();
    }

    /**
     * Draws the current screen for the settle time of frozen time.
     */
    public void settle() {
        this.draw(SETTLE_MILLISECONDS);
    }

    /**
     * Draws the current screen frame by frame for a time of frozen time.
     *
     * @param milliseconds the time to draw
     */
    public void draw(int milliseconds) {
        for (int elapsed = 0; elapsed < milliseconds; elapsed += FRAME_MILLISECONDS) {
            this.screenSwitch.runFrame(UiSurface.of(this.width, this.height, DisplayScale.ONE), this.time);
            this.time += FRAME_MILLISECONDS;
        }
    }

    /**
     * Clicks a point of the shown dialog with the left button and draws until the screen settled; the pointer stays there.
     *
     * @param dialogX the x in the dialog's pixels
     * @param dialogY the y in the dialog's pixels
     */
    public void click(float dialogX, float dialogY) {
        this.tap(dialogX, dialogY);
        this.settle();
    }

    /**
     * Clicks a point of the shown dialog with the left button without drawing; the pointer stays there.
     *
     * @param dialogX the x in the dialog's pixels
     * @param dialogY the y in the dialog's pixels
     */
    public void tap(float dialogX, float dialogY) {
        GlueCanvas canvas = this.glue.getCanvas();
        float x = canvas.toScreenX((canvas.getInterfaceWidth() - DIALOG_WIDTH) / CENTER_DIVISOR + dialogX);
        float y = canvas.toScreenY(dialogY);

        this.route(InputEvent.createPointerMoved(x, y));
        this.route(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, x, y, false));
        this.route(InputEvent.createButtonReleased(PointerButton.LEFT, NO_MODIFIERS, x, y));
    }

    /**
     * Double-clicks a point of the shown dialog with the left button without drawing: a click, then a press the host marks as the second
     * press of a double press; the pointer stays there.
     *
     * @param dialogX the x in the dialog's pixels
     * @param dialogY the y in the dialog's pixels
     */
    public void doubleTap(float dialogX, float dialogY) {
        GlueCanvas canvas = this.glue.getCanvas();
        float x = canvas.toScreenX((canvas.getInterfaceWidth() - DIALOG_WIDTH) / CENTER_DIVISOR + dialogX);
        float y = canvas.toScreenY(dialogY);

        this.tap(dialogX, dialogY);
        this.route(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, x, y, true));
        this.route(InputEvent.createButtonReleased(PointerButton.LEFT, NO_MODIFIERS, x, y));
    }

    /**
     * Presses the right button at a point of the shown dialog and draws until the screen settled; the pointer stays there.
     *
     * @param dialogX the x in the dialog's pixels
     * @param dialogY the y in the dialog's pixels
     */
    public void rightClick(float dialogX, float dialogY) {
        GlueCanvas canvas = this.glue.getCanvas();
        float x = canvas.toScreenX((canvas.getInterfaceWidth() - DIALOG_WIDTH) / CENTER_DIVISOR + dialogX);
        float y = canvas.toScreenY(dialogY);

        this.route(InputEvent.createPointerMoved(x, y));
        this.route(InputEvent.createButtonPressed(PointerButton.RIGHT, NO_MODIFIERS, x, y, false));
        this.route(InputEvent.createButtonReleased(PointerButton.RIGHT, NO_MODIFIERS, x, y));
        this.settle();
    }

    /**
     * Moves the pointer to a point of the shown dialog and draws until the screen settled.
     *
     * @param dialogX the x in the dialog's pixels
     * @param dialogY the y in the dialog's pixels
     */
    public void hover(float dialogX, float dialogY) {
        GlueCanvas canvas = this.glue.getCanvas();

        this.route(InputEvent.createPointerMoved(canvas.toScreenX((canvas.getInterfaceWidth() - DIALOG_WIDTH) / CENTER_DIVISOR + dialogX),
                                                 canvas.toScreenY(dialogY)));
        this.settle();
    }

    /**
     * Types a text into the focused input and draws until the screen settled.
     *
     * @param text the text
     */
    public void type(@NotNull String text) {
        text.codePoints().forEach(codePoint -> this.route(InputEvent.createCharacterTyped(codePoint)));
        this.settle();
    }

    /**
     * Presses and releases a key and draws until the screen settled.
     *
     * @param key the key, for example {@link Key#ENTER}
     */
    public void press(@NotNull Key key) {
        this.route(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, NO_MODIFIERS));
        this.route(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, NO_MODIFIERS));
        this.settle();
    }

    /**
     * Routes a window event as the client does: through the layer stack, whose open dialogs hand it to the glue ({@link GlueDialogInput}), else
     * to the glue as the input no layer takes.
     *
     * @param event the event, pointer positions in framebuffer pixels
     */
    private void route(@NotNull InputEvent event) {
        this.pendingInput = event;

        if (event.hasPosition()) {
            for (UiLayer layer : this.client.getLayers().getLayers()) {
                if (layer instanceof ScrDialog dialog) {
                    dialog.moveToAnchor();
                }
            }
        }

        boolean taken = this.client.getLayers().handleInput(event);
        InputEvent pending = this.takePendingInput();

        if (!taken && pending != null) {
            this.glue.handleInput(pending);
        }
    }

    private @Nullable InputEvent takePendingInput() {
        InputEvent pending = this.pendingInput;

        this.pendingInput = null;

        return pending;
    }

    /**
     * Closes the glue, the client resources, the audio mixer, the installation, the render target and the host.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.glue::close,
                this.client::close,
                this.mixer::close,
                this.installation::close,
                this.target::close,
                this.colorTexture::close,
                this.host::close
        );
    }
}
