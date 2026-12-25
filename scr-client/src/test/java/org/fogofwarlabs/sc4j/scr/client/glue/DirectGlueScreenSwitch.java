package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.scene.Scene;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Switches the screens of a glue on an engine scene switcher without an engine client, as the client's scenes do: each screen is a scene that
 * enters the screen into the glue when it opens and leaves it when it closes, and the game is a scene that shows no screen. A requested screen
 * becomes current at the start of the next frame ({@link #runFrame}).
 */
public final class DirectGlueScreenSwitch implements GlueScreenSwitch {
    private static final @NotNull Logger LOGGER = Logger.of(DirectGlueScreenSwitch.class);

    /**
     * Shows one screen of the glue: enters the screen when it opens and leaves it when it closes.
     */
    private static final class ScreenScene implements Scene<GlueInterface, UiSurface> {
        private final @NotNull GlueScreen screen;

        private @Nullable GlueInterface glue;

        private ScreenScene(@NotNull GlueScreen screen) {
            this.screen = screen;

            this.glue = null;
        }

        /**
         * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
         * scene with it, also when the scene is already open.
         * <p>
         * Enters the screen into the glue.
         *
         * @param context the client's shared services
         * @throws IOException if a resource of the scene cannot be read
         */
        @Override
        public void open(@NotNull GlueInterface context) throws IOException {
            context.enter(this.screen);

            this.glue = context;
        }

        /**
         * Updates the scene at the supplied time.
         * <p>
         * Does nothing: the frame updates the glue ({@link #runFrame}).
         *
         * @param time the client time in milliseconds
         */
        @Override
        public void update(long time) {
        }

        /**
         * Draws the scene.
         * <p>
         * Draws nothing: the frame draws the glue ({@link #runFrame}).
         *
         * @param surface the surface
         */
        @Override
        public void draw(@NotNull UiSurface surface) {
        }

        /**
         * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
         * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
         * <p>
         * Leaves the screen.
         */
        @Override
        public void close() {
            GlueInterface entered = this.glue;

            if (entered != null) {
                entered.leave(this.screen);
            }

            this.glue = null;
        }
    }

    /**
     * Stands for the game, which shows no screen of the glue.
     */
    private static final class GameScene implements Scene<GlueInterface, UiSurface> {
        /**
         * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
         * scene with it, also when the scene is already open.
         * <p>
         * Does nothing: the game shows no screen.
         *
         * @param context the client's shared services
         */
        @Override
        public void open(@NotNull GlueInterface context) {
        }

        /**
         * Updates the scene at the supplied time.
         * <p>
         * Does nothing.
         *
         * @param time the client time in milliseconds
         */
        @Override
        public void update(long time) {
        }

        /**
         * Draws the scene.
         * <p>
         * Draws nothing.
         *
         * @param surface the surface
         */
        @Override
        public void draw(@NotNull UiSurface surface) {
        }

        /**
         * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
         * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
         * <p>
         * Does nothing.
         */
        @Override
        public void close() {
        }
    }

    /**
     * Logs a screen that cannot be entered.
     */
    private static final class SwitchLog implements SceneSwitcher.Listener<Scene<GlueInterface, UiSurface>> {
        /**
         * Called after a scene became current. A covering scene ({@link SceneSwitcher#cover}) becomes current with the covered scene as the left
         * scene; when it is taken off ({@link SceneSwitcher#uncover}), the covered scene becomes current again.
         * <p>
         * Does nothing.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        @Override
        public void onSwitched(@Nullable Scene<GlueInterface, UiSurface> previous, @NotNull Scene<GlueInterface, UiSurface> next) {
        }

        /**
         * Called when a scene the switcher switches to fails to open; the current scene stays.
         * <p>
         * Logs the failure.
         *
         * @param scene     the scene that failed
         * @param exception what its open threw
         */
        @Override
        public void onOpenFailed(@NotNull Scene<GlueInterface, UiSurface> scene, @NotNull Exception exception) {
            LOGGER.warning("GLUE SCREEN FAILED: " + exception.getMessage());
        }
    }

    private @Nullable GlueInterface glue;
    private @Nullable SceneSwitcher<GlueInterface, UiSurface, Scene<GlueInterface, UiSurface>> scenes;

    /**
     * Creates a {@link DirectGlueScreenSwitch} instance without a glue; {@link #start} gives it one.
     */
    public DirectGlueScreenSwitch() {
        this.glue   = null;
        this.scenes = null;
    }

    /**
     * Makes a screen current at the start of the next frame, replacing a screen requested before.
     *
     * @param screen the next screen
     */
    @Override
    public void replace(@NotNull GlueScreen screen) {
        this.requireScenes().replace(new ScreenScene(screen));
    }

    /**
     * Makes a screen current now: enters it, then leaves the current screen. When the screen cannot be entered the current screen stays.
     *
     * @param screen the next screen
     * @return {@code true} if the screen became current, {@code false} if it could not be entered
     */
    @Override
    public boolean switchTo(@NotNull GlueScreen screen) {
        return this.requireScenes().switchTo(new ScreenScene(screen));
    }

    /**
     * Drops the screen requested with {@link #replace}, if any.
     */
    @Override
    public void clearPendingScreen() {
        this.requireScenes().clearPendingScene();
    }

    /**
     * Shows the game in place of the glue's screens as a game starts: drops the screen requested with {@link #replace} and leaves the current
     * screen, if any. The glue's empty screen stays entered over the game ({@link GlueInterface#enterGame}).
     */
    @Override
    public void showGame() {
        SceneSwitcher<GlueInterface, UiSurface, Scene<GlueInterface, UiSurface>> current = this.requireScenes();

        current.clearPendingScene();

        if (!(current.getScene() instanceof GameScene)) {
            current.switchTo(new GameScene());
        }
    }


    /**
     * Gives the switch its glue and shows the glue's first screen ({@link GlueInterface#start}).
     *
     * @param opened the opened glue, whose switch this is
     * @throws IOException if the first screen cannot be entered
     */
    public void start(@NotNull GlueInterface opened) throws IOException {
        this.glue   = opened;
        this.scenes = new SceneSwitcher<>(opened, new SwitchLog(), new PointerCapture());

        opened.start();
    }

    /**
     * Runs one frame of the glue: makes the requested screen current ({@link SceneSwitcher#applyPendingScene}), updates the glue and draws it.
     *
     * @param surface the interface surface of the frame
     * @param time    the frame time in milliseconds
     */
    public void runFrame(@NotNull UiSurface surface, long time) {
        GlueInterface target = this.requireGlue();

        this.requireScenes().applyPendingScene(time);

        target.update(time);
        target.draw(surface, time);
    }

    private @NotNull GlueInterface requireGlue() {
        GlueInterface target = this.glue;

        if (target == null) {
            throw Exceptions.newIllegalStateException("The screen switch has no glue.");
        }

        return target;
    }

    private @NotNull SceneSwitcher<GlueInterface, UiSurface, Scene<GlueInterface, UiSurface>> requireScenes() {
        SceneSwitcher<GlueInterface, UiSurface, Scene<GlueInterface, UiSurface>> current = this.scenes;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The screen switch has no glue.");
        }

        return current;
    }
}
