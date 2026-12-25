package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.CameraTargetScroll;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.ScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.debug.CameraCommands;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the game screen's camera by the native edge and key scroll and the Center View scroll, SC:R's {@link CameraDriver}: one step of the native
 * scroll step table at every interface tick ({@link #updateTick}) while scroll keys are held or the pointer rests in an edge zone of the game view,
 * at the key and edge scroll speeds of the options. The scroll moves the game screen's top-left corner in whole map pixels
 * ({@link GameScreenCamera#ofPlayView}); the edge zones lie in interface pixels at the game view's edges ({@link GameViewport#toInterfaceX},
 * {@link GameViewport#toEdgeInterfaceY}). The scroll pauses while its {@link Host} says so and while a game dialog is open over the game
 * ({@link Host#isGameDialogOpen}), and runs on during a drag; the key scroll and the edge scroll do not move the camera while the host blocks
 * them ({@link Host#isCameraInputBlocked}). The pointer comes from the game screen's pointer ({@link #updateTick}), which the client gives as the
 * system cursor inside the window; the keys come from the host's key states, not from the screen's key events, and the camera's zoom animates on
 * the client's frame time ({@link ClientCamera#advanceZoom}). Its slash commands are the engine camera commands of the shown game's camera and the
 * native scroll, and SC:R's own zoom and drag panning commands ({@link #registerCommands}).
 * <p>
 * A Center View scroll that a trigger starts ({@link #startCenterView}) moves the whole view toward its target instead
 * ({@link GameScreenCamera#ofWholeView}), one step of the table's speed row {@value #CENTER_VIEW_SPEED} at every interface tick unless the host
 * holds it ({@link Host#isCenterViewPaused}); the edge and key scroll pause until the trigger finishes it ({@link #finishCenterView}).
 */
public final class ScrCameraDriver implements CameraDriver {
    /**
     * The pointer position of a pointer outside the window ({@link #updateTick}): negative, so the edge zones scroll nothing.
     */
    public static final float NO_POINTER = -1;

    /**
     * The width of the edge zones in interface pixels.
     */
    private static final int EDGE_WIDTH = 2;
    private static final int KEY_DIRECTION_X_INDEX = 0;
    private static final int KEY_DIRECTION_Y_INDEX = 1;
    /**
     * The key direction while the key scroll is blocked: none.
     */
    private static final int @NotNull [] NO_KEY_DIRECTION = {0, 0};

    /**
     * The alignment of a Center View target in map pixels.
     */
    private static final int CENTER_VIEW_ALIGNMENT = 8;
    /**
     * The step table row of a Center View scroll.
     */
    private static final int CENTER_VIEW_SPEED = 6;

    /**
     * The game state that the native scroll reads.
     */
    public interface Host {
        /**
         * @return the camera of the shown game
         */
        @NotNull ClientCamera getClientCamera();

        /**
         * @return {@code true} if the scroll pauses and the edge direction clears, for example while the selection box confines the pointer, {@code false} otherwise
         */
        boolean isScrollPaused();

        /**
         * Tests whether a game dialog is open over the game: a menu page, a popup, a console dialog or the network waiting dialog. An open dialog
         * pauses the edge and key scroll but not a Center View scroll.
         *
         * @return {@code true} if a game dialog is open over the game, {@code false} otherwise
         */
        boolean isGameDialogOpen();

        /**
         * @return {@code true} if the Center View scroll holds its steps, for example while a popup holds a live single-player game, {@code false} otherwise
         */
        boolean isCenterViewPaused();

        /**
         * @param key a scroll key
         * @return {@code true} if the key scrolls: it is held and the game lets it scroll, {@code false} otherwise
         */
        boolean isScrollKeyDown(@NotNull Key key);

        /**
         * @param input a kind of the local player's camera input
         * @return {@code true} if the game blocks the input, so that it does not move the camera, {@code false} otherwise
         */
        boolean isCameraInputBlocked(@NotNull ScrCameraInput input);

        /**
         * @return the step table row of the key scroll
         */
        int getKeyScrollSpeed();

        /**
         * @return the step table row of the edge scroll
         */
        int getEdgeScrollSpeed();
    }

    private final @NotNull GameViewport viewport;
    private final @NotNull Host host;
    private final CameraCommands.@NotNull Target commandTarget;

    private final @NotNull SteppedScrollRate rate;
    private final @NotNull CameraScroll scroll;
    private final @NotNull CameraTargetScroll centerView;

    /**
     * Creates a {@link ScrCameraDriver} instance with no scroll running.
     *
     * @param viewport      the client's screen geometry
     * @param steps         the native scroll step table
     * @param host          the game state the scroll reads
     * @param commandTarget where SC:R's zoom and drag panning commands act
     * @throws IllegalArgumentException if the step table has no speed row {@value #CENTER_VIEW_SPEED}
     */
    public ScrCameraDriver(@NotNull GameViewport viewport, @NotNull ScrollStepTable steps, @NotNull Host host,
                           CameraCommands.@NotNull Target commandTarget) {
        this.viewport      = viewport;
        this.host          = host;
        this.commandTarget = commandTarget;

        this.rate       = new SteppedScrollRate(steps);
        this.scroll     = new CameraScroll(EDGE_WIDTH, this.rate);
        this.centerView = new CameraTargetScroll(CENTER_VIEW_ALIGNMENT, CENTER_VIEW_SPEED, steps);
    }

    /**
     * @return the camera it moves
     */
    @Override
    public @NotNull Camera getCamera() {
        return this.host.getClientCamera().getCamera();
    }

    /**
     * @return the horizontal direction of the edge the pointer scrolls the camera toward: {@code -1} left, {@code 1} right, else {@code 0}
     */
    @Override
    public int getScrollEdgeX() {
        return this.scroll.getEdgeX();
    }

    /**
     * @return the vertical direction of the edge the pointer scrolls the camera toward: {@code -1} up, {@code 1} down, else {@code 0}
     */
    @Override
    public int getScrollEdgeY() {
        return this.scroll.getEdgeY();
    }

    /**
     * @return {@code true} if a Center View scroll runs until the trigger finishes it, {@code false} otherwise
     */
    public boolean isCenterViewActive() {
        return this.centerView.isActive();
    }


    /**
     * Handles a key event of the screen's input route.
     *
     * @param event the event
     * @return {@code false}
     */
    @Override
    public boolean handleKey(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Moves the camera for one interface tick. The screen calls it once for each due interface tick before {@link #update}.
     * <p>
     * The edge scroll runs on during a drag.
     *
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs
     */
    @Override
    public void updateTick(float pointerX, float pointerY, boolean dragging) {
        if (this.centerView.isActive()) {
            this.scroll.clearEdge();

            if (!this.host.isCenterViewPaused()) {
                this.centerView.tick(GameScreenCamera.ofWholeView(this.host.getClientCamera(), this.viewport));
            }

            return;
        }

        if (this.host.isScrollPaused() || this.host.isGameDialogOpen()) {
            this.scroll.clearEdge();

            return;
        }

        boolean edgeBlocked = this.host.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL);
        int[] keys = this.host.isCameraInputBlocked(ScrCameraInput.KEY_SCROLL) ? NO_KEY_DIRECTION
                                                                               : CameraScroll.getKeyboardDirection(this.host::isScrollKeyDown);
        GameScreenCamera view = GameScreenCamera.ofPlayView(this.host.getClientCamera(), this.viewport);
        int interfaceX = (int) Math.floor(this.viewport.toInterfaceX(pointerX));
        int interfaceY = (int) Math.floor(this.viewport.toEdgeInterfaceY(pointerY));

        if (edgeBlocked) {
            this.scroll.clearEdge();
        }

        this.rate.setKeySpeed(this.host.getKeyScrollSpeed());
        this.rate.setEdgeSpeed(this.host.getEdgeScrollSpeed());

        // The stepped rate takes one step per interface tick, whatever the time.
        this.scroll.update(view,
                           keys[KEY_DIRECTION_X_INDEX], keys[KEY_DIRECTION_Y_INDEX],
                           interfaceX, interfaceY,
                           pointerX >= 0 && !edgeBlocked,
                           this.viewport.getInterfaceWidth(), GameViewport.INTERFACE_HEIGHT,
                           0);
    }

    /**
     * Moves the camera for the time since the last frame.
     * <p>
     * Does nothing.
     *
     * @param milliseconds the time since the last frame in milliseconds
     * @param pointerX     the logical column of the pointer, negative without pointer
     * @param pointerY     the logical row of the pointer
     * @param dragging     whether a drag runs, which pauses the edge scroll
     */
    @Override
    public void update(long milliseconds, float pointerX, float pointerY, boolean dragging) {
    }

    /**
     * Registers the camera's slash commands in a registry.
     *
     * @param registry the registry of the client's commands
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        new org.fogofwarlabs.sc4j.engine.client.camera.CameraCommands(this.getCamera(), this.scroll).register(registry);
        CameraCommands.register(registry, this.commandTarget);
    }

    /**
     * Starts a Center View scroll toward a target, aligned down to {@value #CENTER_VIEW_ALIGNMENT} pixels; the arrival callback of a scroll still
     * pending runs first.
     *
     * @param x       the map x of the whole view's left edge at the target
     * @param y       the map y of the whole view's top edge at the target
     * @param arrival what runs once the view reaches the target or stops moving
     */
    public void startCenterView(int x, int y, @NotNull Runnable arrival) {
        this.centerView.start(x, y, arrival);
    }

    /**
     * Finishes the Center View scroll: the edge and key scroll run again.
     */
    public void finishCenterView() {
        this.centerView.finish();
    }

    /**
     * Starts over for a new game: no Center View scroll and no arrival callback of the previous game, no acceleration, no key scroll pending, no
     * edge direction.
     */
    public void reset() {
        this.centerView.reset();
        this.scroll.reset();
    }
}
