package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.MapAlignment;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.jetbrains.annotations.NotNull;

/**
 * Maps the inspection viewport to map pixels without modifying simulation state.
 * <p>
 * The position is the map position at the window's top-left corner. While the window has a size, the engine {@link Camera} ({@link #getCamera})
 * holds the position and zoom and keeps the position inside the map: its screen area is the window and its view insets are the edges the console
 * covers, so the free part is the game screen's columns and the play view's rows ({@link GameViewport}), aligned to the map's left and top edges on
 * an axis on which the map is shorter ({@link MapAlignment#START}); a move of the engine camera moves this camera. Before the window has a size
 * this camera holds the position and zoom itself, shows nothing and keeps the position inside the map.
 * <p>
 * Camera movement and zoom affect only client inspection.
 */
public final class ClientCamera {
    /**
     * The time constant of the animated zoom ({@link #zoomToward}) in seconds: the remaining zoom ratio shrinks by {@code 1/e} per time constant, so
     * about {@code 95} percent of a step is done after {@code 300} ms.
     */
    static final double ZOOM_TIME_CONSTANT_SECONDS = 0.1;

    private static final @NotNull Logger LOGGER = Logger.of(ClientCamera.class);
    /**
     * The relative distance to the target zoom below which the animated zoom snaps to it and stops.
     */
    private static final double ZOOM_SETTLE_RATIO = 0.002;
    /**
     * The factors of the smooth step of the eased zoom ({@link #zoomTo}): {@code 3 t^2 - 2 t^3} of the progress {@code t}.
     */
    private static final double EASE_SQUARE_FACTOR = 3;
    private static final double EASE_CUBE_FACTOR = 2;
    private static final int CALLER_TRACE_LIMIT = 4;
    /**
     * The divisor that takes a viewport dimension to its center.
     */
    private static final float CENTER_DIVISOR = 2.0f;

    /**
     * The kind of the running animated zoom ({@link #advanceZoom}).
     */
    private enum ZoomAnimation {
        /**
         * No animated zoom runs.
         */
        NONE,
        /**
         * The exponential approach of the wheel zoom ({@link #zoomToward}, {@link #approachZoom}).
         */
        APPROACH,
        /**
         * The eased zoom over a duration ({@link #zoomTo}).
         */
        EASED
    }

    /**
     * Formats the external caller frames retained for camera diagnostics.
     *
     * @return the formatted caller frames
     */
    private static @NotNull String formatCallerFrames() {
        return StackWalker.getInstance().walk(frames -> frames.dropWhile(frame -> !frame.getClassName().equals(ClientCamera.class.getName()))
                                                              .dropWhile(frame -> frame.getClassName().equals(ClientCamera.class.getName()))
                                                              .limit(CALLER_TRACE_LIMIT)
                                                              .map(ClientCamera::formatCallerFrame)
                                                              .toList()).toString();
    }

    /**
     * Formats one caller frame for camera diagnostics.
     *
     * @param frame the caller frame
     * @return the simple class name, method name and line number of the frame
     */
    private static @NotNull String formatCallerFrame(@NotNull StackWalker.StackFrame frame) {
        String type = frame.getClassName();

        return type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethodName() + ":" + frame.getLineNumber();
    }

    /**
     * Checks the arguments of an immediate or animated zoom.
     *
     * @param factor     the multiplicative zoom factor
     * @param horizontal the horizontal screen position
     * @param vertical   the vertical screen position
     * @throws IllegalArgumentException if the factor is not positive or any argument is not finite
     */
    private static void checkZoomArguments(float factor, float horizontal, float vertical) {
        if (!Float.isFinite(factor) || factor <= 0 || !Float.isFinite(horizontal) || !Float.isFinite(vertical)) {
            throw Exceptions.newIllegalArgumentException("Zoom arguments must be finite and the factor must be positive.");
        }
    }

    /**
     * The screen geometry: the window, the game screen columns and the play view rows ({@link #setViewport}).
     */
    private @NotNull GameViewport viewport;

    private final int mapWidth;
    private final int mapHeight;

    private final @NotNull Camera camera;

    /**
     * Whether the engine camera holds the position and zoom: the window had a size at the last move. Otherwise the fields below hold them.
     */
    private boolean placed;
    private float horizontalPosition;
    private float verticalPosition;
    private float zoom;

    /**
     * The kind of the running animated zoom ({@link #zoomToward}, {@link #zoomTo}, {@link #advanceZoom}).
     */
    private @NotNull ZoomAnimation zoomAnimation;
    /**
     * The zoom the animation approaches.
     */
    private float targetZoom;
    /**
     * The eased zoom ({@link #zoomTo}): the zoom it started from, its duration and the time it ran in seconds.
     */
    private float startZoom;
    private double zoomDurationSeconds;
    private double zoomElapsedSeconds;
    /**
     * The anchor of the animated zoom: the screen position that keeps showing the anchor's map position.
     */
    private float anchorScreenX;
    private float anchorScreenY;
    private float anchorWorldX;
    private float anchorWorldY;

    /**
     * Creates a {@link ClientCamera} instance at the top-left map corner.
     *
     * @param mapWidth  the map width in map pixels
     * @param mapHeight the map height in map pixels
     * @throws IllegalArgumentException if either map dimension is negative
     */
    public ClientCamera(int mapWidth, int mapHeight) {
        this.viewport = new GameViewport();

        if (mapWidth < 0 || mapHeight < 0) {
            throw Exceptions.newIllegalArgumentException("Map dimensions cannot be negative.");
        }

        this.mapWidth  = mapWidth;
        this.mapHeight = mapHeight;

        // The engine camera needs a map of at least one pixel.
        this.camera = new Camera(new SquareProjection(), Math.max(1, mapWidth), Math.max(1, mapHeight));

        this.placed             = false;
        this.horizontalPosition = 0;
        this.verticalPosition   = 0;
        this.zoom               = 1.0f;

        this.zoomAnimation       = ZoomAnimation.NONE;
        this.targetZoom          = 1.0f;
        this.startZoom           = 1.0f;
        this.zoomDurationSeconds = 0;
        this.zoomElapsedSeconds  = 0;
        this.anchorScreenX       = 0;
        this.anchorScreenY       = 0;
        this.anchorWorldX        = 0;
        this.anchorWorldY        = 0;

        this.camera.setMapAlignment(MapAlignment.START);
        this.camera.setZoomLimits(GameViewport.MINIMUM_ZOOM, GameViewport.MAXIMUM_ZOOM);
    }

    /**
     * @return the engine camera that holds this camera's position and zoom while the window has a size, with the window as its screen area and the console's edges as its view insets; before the window has a size it is not placed and this camera ignores its moves
     */
    public @NotNull Camera getCamera() {
        return this.camera;
    }

    /**
     * @return the map width in map pixels
     */
    public int getMapWidth() {
        return this.mapWidth;
    }

    /**
     * @return the map height in map pixels
     */
    public int getMapHeight() {
        return this.mapHeight;
    }

    /**
     * @return the map position at the left viewport edge in map pixels
     */
    public float getX() {
        return this.placed ? this.camera.getX() : this.horizontalPosition;
    }

    /**
     * @return the map position at the top viewport edge in map pixels
     */
    public float getY() {
        return this.placed ? this.camera.getY() : this.verticalPosition;
    }

    /**
     * @return the number of screen pixels per map pixel
     */
    public float getZoom() {
        return this.placed ? this.camera.getZoom() : this.zoom;
    }

    /**
     * @return the zoom a running animated zoom approaches, or the current zoom when none runs
     */
    public float getTargetZoom() {
        return this.zoomAnimation != ZoomAnimation.NONE ? this.targetZoom : this.getZoom();
    }

    /**
     * @return {@code true} if an animated zoom runs, {@code false} otherwise
     */
    public boolean isZoomAnimating() {
        return this.zoomAnimation != ZoomAnimation.NONE;
    }

    /**
     * @return the viewport width in screen pixels
     */
    public int getViewportWidth() {
        return this.viewport.getWindowWidth();
    }

    /**
     * @return the viewport height in screen pixels
     */
    public int getViewportHeight() {
        return this.viewport.getWindowHeight();
    }

    /**
     * @return the native scale: the interface scale of the viewport ({@link GameViewport#getNativeZoom}), {@code 480} game rows in the window height at the native aspects
     */
    public float getNativeZoom() {
        return this.viewport.getNativeZoom();
    }

    /**
     * @return the screen geometry the camera uses
     */
    public @NotNull GameViewport getViewport() {
        return this.viewport;
    }

    /**
     * @return the largest map x of the game screen's left edge: the map's right edge at the game screen's right edge, or the map width while the window has no size
     */
    public float getMaximumScreenX() {
        return this.placed ? this.camera.getMaximumX() + this.camera.getViewInsetLeft() / this.camera.getZoom() : this.mapWidth;
    }

    /**
     * @return the largest map y of the game screen's top edge: the map's bottom edge at the play view's bottom, or the map height while the window has no size
     */
    public float getMaximumScreenY() {
        return this.placed ? this.camera.getMaximumY() + this.camera.getViewInsetTop() / this.camera.getZoom() : this.mapHeight;
    }

    /**
     * Sets the visible map area, a window of one pixel per logical unit, and clamps the camera to its bounds.
     *
     * @param width  the viewport width in screen pixels
     * @param height the viewport height in screen pixels
     * @throws IllegalArgumentException if either viewport dimension is not positive
     */
    public void setViewportSize(int width, int height) {
        this.viewport.setSurface(UiSurface.of(width, height, DisplayScale.ONE));
        this.place(this.getX(), this.getY(), this.getZoom());
    }

    /**
     * Sets the native scale ({@link #getNativeZoom()}), keeping the map position at the viewport center.
     */
    public void setNativeZoom() {
        if (this.viewport.getWindowHeight() > 0) {
            this.zoomAt(this.getNativeZoom() / this.getZoom(),
                        this.viewport.getWindowWidth() / CENTER_DIVISOR,
                        this.viewport.getWindowHeight() / CENTER_DIVISOR);
        }
    }

    /**
     * Sets the client's shared screen geometry: the camera then clamps against its game screen columns and play view rows and takes its native scale
     * ({@link GameViewport}).
     *
     * @param viewport the client's viewport
     */
    public void setViewport(@NotNull GameViewport viewport) {
        this.viewport = viewport;
        this.place(this.getX(), this.getY(), this.getZoom());
    }


    /**
     * Moves the camera by screen-space distances.
     *
     * @param horizontal the horizontal distance, positive toward the right
     * @param vertical   the vertical distance, positive toward the bottom
     * @throws IllegalArgumentException if either distance is not finite
     */
    public void pan(float horizontal, float vertical) {
        if (!Float.isFinite(horizontal) || !Float.isFinite(vertical)) {
            throw Exceptions.newIllegalArgumentException("Camera distances must be finite.");
        }

        float fromX = this.getX();
        float fromY = this.getY();
        float zoom = this.getZoom();

        this.place(fromX + horizontal / zoom, fromY + vertical / zoom, zoom);

        // A pan during an animated zoom moves its anchor along.
        this.anchorWorldX += this.getX() - fromX;
        this.anchorWorldY += this.getY() - fromY;

        LOGGER.debug(() -> "CAMERA PAN: " + fromX + "," + fromY + " -> " + this.getX() + "," + this.getY() + " from " + formatCallerFrames());
    }

    /**
     * Centers the viewport on a map position, subject to map boundaries.
     *
     * @param horizontal the horizontal map position in pixels
     * @param vertical   the vertical map position in pixels
     * @throws IllegalArgumentException if either coordinate is not finite
     */
    public void centerOn(float horizontal, float vertical) {
        if (!Float.isFinite(horizontal) || !Float.isFinite(vertical)) {
            throw Exceptions.newIllegalArgumentException("Camera coordinates must be finite.");
        }

        float zoom = this.getZoom();

        this.place(horizontal - this.viewport.getWindowWidth() / (CENTER_DIVISOR * zoom),
                   vertical - this.viewport.getWindowHeight() / (CENTER_DIVISOR * zoom),
                   zoom);

        // The rest of an animated zoom keeps the new center in the middle of the viewport.
        this.anchorScreenX = this.viewport.getWindowWidth() / CENTER_DIVISOR;
        this.anchorScreenY = this.viewport.getWindowHeight() / CENTER_DIVISOR;
        this.anchorWorldX  = horizontal;
        this.anchorWorldY  = vertical;

        LOGGER.debug(() -> "CAMERA CENTER: " + horizontal + "," + vertical + " -> " + this.getX() + "," + this.getY() + " from " +
                           formatCallerFrames());
    }

    /**
     * Changes zoom at once while retaining the map position under the pointer when boundaries permit. A running animated zoom ({@link #zoomToward},
     * {@link #approachZoom}, {@link #zoomTo}) stops.
     *
     * @param factor     the positive multiplicative zoom factor
     * @param horizontal the pointer position from the left viewport edge in screen pixels
     * @param vertical   the pointer position from the top viewport edge in screen pixels
     * @throws IllegalArgumentException if the factor is not positive or any argument is not finite
     */
    public void zoomAt(float factor, float horizontal, float vertical) {
        checkZoomArguments(factor, horizontal, vertical);

        this.zoomAtOnce(this.clampZoom(this.getZoom() * factor), horizontal, vertical);
    }

    /**
     * Zooms to a zoom about a screen position, clamped to the camera's zoom limits: at once for no duration, as {@link #zoomAt} does, otherwise eased
     * over the duration ({@link #advanceZoom}). The eased zoom follows a smooth step in logarithmic space, slow at its start and its end, and the map
     * position under the screen position at this moment stays under it for the rest of the animation when boundaries permit. The call replaces a
     * running animated zoom; an immediate zoom ({@link #zoomAt}) and an animated zoom ({@link #zoomToward}, {@link #approachZoom}) stop the eased
     * zoom.
     *
     * @param zoom            the number of screen pixels per map pixel
     * @param horizontal      the anchor position from the left viewport edge in screen pixels
     * @param vertical        the anchor position from the top viewport edge in screen pixels
     * @param durationSeconds the duration in seconds, {@code 0} for at once
     * @throws IllegalArgumentException if the zoom is not positive, any argument is not finite or the duration is negative
     */
    public void zoomTo(float zoom, float horizontal, float vertical, double durationSeconds) {
        checkZoomArguments(zoom, horizontal, vertical);

        if (!Double.isFinite(durationSeconds) || durationSeconds < 0) {
            throw Exceptions.newIllegalArgumentException("The zoom duration must be finite and not negative.");
        }

        float target = this.clampZoom(zoom);

        if (durationSeconds == 0) {
            this.zoomAtOnce(target, horizontal, vertical);

            return;
        }

        this.anchorScreenX       = horizontal;
        this.anchorScreenY       = vertical;
        this.anchorWorldX        = this.screenToWorldX(horizontal);
        this.anchorWorldY        = this.screenToWorldY(vertical);
        this.targetZoom          = target;
        this.startZoom           = this.getZoom();
        this.zoomDurationSeconds = durationSeconds;
        this.zoomElapsedSeconds  = 0;
        this.zoomAnimation       = target != this.startZoom ? ZoomAnimation.EASED : ZoomAnimation.NONE;
    }

    /**
     * Starts or extends an animated zoom ({@link #advanceZoom}) about a screen position. The target zoom is multiplied by the factor, so repeated
     * wheel steps accumulate, and stays within the camera's zoom limits; a running eased zoom ({@link #zoomTo}) stops, and the target then starts
     * from the current zoom. The map position under the screen position at this moment stays under it for the rest of the animation when boundaries
     * permit.
     *
     * @param factor     the positive multiplicative factor of the target zoom
     * @param horizontal the anchor position from the left viewport edge in screen pixels
     * @param vertical   the anchor position from the top viewport edge in screen pixels
     * @throws IllegalArgumentException if the factor is not positive or any argument is not finite
     */
    public void zoomToward(float factor, float horizontal, float vertical) {
        checkZoomArguments(factor, horizontal, vertical);

        float zoom = this.zoomAnimation == ZoomAnimation.EASED ? this.getZoom() : this.getTargetZoom();

        this.startApproach(this.clampZoom(zoom * factor), horizontal, vertical);
    }

    /**
     * Starts or retargets an animated zoom ({@link #advanceZoom}) toward a zoom about a screen position, clamped to the camera's zoom limits. It
     * animates like the wheel zoom ({@link #zoomToward}) and stops a running eased zoom ({@link #zoomTo}). The map position under the screen
     * position at this moment stays under it for the rest of the animation when boundaries permit.
     *
     * @param zoom       the number of screen pixels per map pixel
     * @param horizontal the anchor position from the left viewport edge in screen pixels
     * @param vertical   the anchor position from the top viewport edge in screen pixels
     * @throws IllegalArgumentException if the zoom is not positive or any argument is not finite
     */
    public void approachZoom(float zoom, float horizontal, float vertical) {
        checkZoomArguments(zoom, horizontal, vertical);

        this.startApproach(this.clampZoom(zoom), horizontal, vertical);
    }

    /**
     * Advances the animated zoom by real time. The wheel zoom ({@link #zoomToward}) approaches its target exponentially in logarithmic space,
     * {@code zoom *= (target / zoom) ^ (1 - exp(-seconds / ZOOM_TIME_CONSTANT_SECONDS))}, independent of the frame rate, and snaps to the target once
     * within {@code 0.2} percent of it. The eased zoom ({@link #zoomTo}) is {@code start * (target / start) ^ (3 t^2 - 2 t^3)} at the share {@code t}
     * of its duration that ran, and the target once the duration ran. The camera position follows the anchor and is clamped to the map.
     *
     * @param elapsedSeconds the real time since the previous call, in seconds
     */
    public void advanceZoom(double elapsedSeconds) {
        if (this.zoomAnimation == ZoomAnimation.NONE || !(elapsedSeconds > 0)) {
            return;
        }

        // The limits can change with the viewport while the animation runs.
        float target = this.clampZoom(this.targetZoom);
        double next;

        if (this.zoomAnimation == ZoomAnimation.EASED) {
            this.zoomElapsedSeconds += elapsedSeconds;

            double progress = Math.min(1, this.zoomElapsedSeconds / this.zoomDurationSeconds);
            double eased = progress * progress * (EASE_SQUARE_FACTOR - EASE_CUBE_FACTOR * progress);

            next = this.startZoom * Math.pow(target / (double) this.startZoom, eased);

            if (progress >= 1) {
                next               = target;
                this.zoomAnimation = ZoomAnimation.NONE;
            }
        } else {
            float current = this.getZoom();
            double progress = 1 - Math.exp(-elapsedSeconds / ZOOM_TIME_CONSTANT_SECONDS);

            next = current * Math.pow(target / (double) current, progress);

            if (Math.abs(next / target - 1) < ZOOM_SETTLE_RATIO) {
                next               = target;
                this.zoomAnimation = ZoomAnimation.NONE;
            }
        }

        float zoom = (float) next;

        this.targetZoom = target;
        this.place(this.anchorWorldX - this.anchorScreenX / zoom, this.anchorWorldY - this.anchorScreenY / zoom, zoom);
    }

    /**
     * Converts a horizontal viewport coordinate to a map coordinate.
     *
     * @param horizontal the viewport coordinate in screen pixels
     * @return the map coordinate in pixels
     */
    public float screenToWorldX(float horizontal) {
        return this.getX() + horizontal / this.getZoom();
    }

    /**
     * Converts a vertical viewport coordinate to a map coordinate.
     *
     * @param vertical the viewport coordinate in screen pixels
     * @return the map coordinate in pixels
     */
    public float screenToWorldY(float vertical) {
        return this.getY() + vertical / this.getZoom();
    }

    /**
     * Returns the map column of the pixel under a horizontal viewport coordinate, as the game maps the pointer: the screen position plus the pointer
     * offset in whole map pixels. The column is the pixel that contains the point, never the next one, so the right map edge gives the last column;
     * a point past the map gives the nearest column of the map.
     *
     * @param horizontal the viewport coordinate in screen pixels
     * @return the map column from {@code 0} to the map width less one
     */
    public int getMapPixelX(float horizontal) {
        return Math.clamp((long) Math.floor(this.screenToWorldX(horizontal)), 0, Math.max(0, this.mapWidth - 1));
    }

    /**
     * Returns the map row of the pixel under a vertical viewport coordinate, as the game maps the pointer: the screen position plus the pointer
     * offset in whole map pixels. The row is the pixel that contains the point, never the next one, so the bottom map edge gives the last row; a
     * point past the map gives the nearest row of the map.
     *
     * @param vertical the viewport coordinate in screen pixels
     * @return the map row from {@code 0} to the map height less one
     */
    public int getMapPixelY(float vertical) {
        return Math.clamp((long) Math.floor(this.screenToWorldY(vertical)), 0, Math.max(0, this.mapHeight - 1));
    }

    /**
     * Converts a horizontal map coordinate to a viewport coordinate.
     *
     * @param horizontal the map coordinate in pixels
     * @return the viewport coordinate in screen pixels
     */
    public float worldToScreenX(float horizontal) {
        return (horizontal - this.getX()) * this.getZoom();
    }

    /**
     * Converts a vertical map coordinate to a viewport coordinate.
     *
     * @param vertical the map coordinate in pixels
     * @return the viewport coordinate in screen pixels
     */
    public float worldToScreenY(float vertical) {
        return (vertical - this.getY()) * this.getZoom();
    }

    /**
     * Applies the limits of a changed viewport ({@link GameViewport#setSurface}, {@link GameViewport#setInterface}).
     */
    public void applyViewport() {
        this.place(this.getX(), this.getY(), this.getZoom());
    }

    /**
     * Clamps a zoom to the camera's zoom limits: the smallest zoom at which the game view still shows only the map, and
     * {@link GameViewport#MAXIMUM_ZOOM}.
     *
     * @param zoom the number of screen pixels per map pixel
     * @return the clamped zoom
     */
    private float clampZoom(float zoom) {
        return Math.clamp(zoom, this.viewport.getMinimumZoom(this.mapWidth, this.mapHeight), GameViewport.MAXIMUM_ZOOM);
    }

    /**
     * Starts the exponential approach of the animated zoom ({@link #advanceZoom}) toward a zoom, anchored at a screen position.
     *
     * @param zoom       the number of screen pixels per map pixel, within the zoom limits
     * @param horizontal the anchor position from the left viewport edge in screen pixels
     * @param vertical   the anchor position from the top viewport edge in screen pixels
     */
    private void startApproach(float zoom, float horizontal, float vertical) {
        this.anchorScreenX = horizontal;
        this.anchorScreenY = vertical;
        this.anchorWorldX  = this.screenToWorldX(horizontal);
        this.anchorWorldY  = this.screenToWorldY(vertical);
        this.targetZoom    = zoom;
        this.zoomAnimation = zoom != this.getZoom() ? ZoomAnimation.APPROACH : ZoomAnimation.NONE;
    }

    /**
     * Changes the zoom at once, stopping a running animated zoom, and keeps the map position under a screen position when boundaries permit.
     *
     * @param zoom       the number of screen pixels per map pixel, within the zoom limits
     * @param horizontal the screen position from the left viewport edge in screen pixels
     * @param vertical   the screen position from the top viewport edge in screen pixels
     */
    private void zoomAtOnce(float zoom, float horizontal, float vertical) {
        float worldHorizontal = this.screenToWorldX(horizontal);
        float worldVertical = this.screenToWorldY(vertical);

        this.zoomAnimation = ZoomAnimation.NONE;
        this.place(worldHorizontal - horizontal / zoom, worldVertical - vertical / zoom, zoom);
    }

    /**
     * Moves the camera to a position at a zoom and keeps it inside the map. While the window has a size, the engine camera takes the window as its
     * screen area, the edges the console covers (left of and right of the game screen's columns, below the play view's rows) as its view insets,
     * the zoom and the position, and clamps the position; without a window size this camera keeps the zoom and the position inside the map.
     *
     * @param x    the map x at the window's left edge
     * @param y    the map y at the window's top edge
     * @param zoom the number of screen pixels per map pixel
     */
    private void place(float x, float y, float zoom) {
        int width = this.viewport.getWindowWidth();
        int height = this.viewport.getWindowHeight();

        this.placed = width > 0 && height > 0;

        if (!this.placed) {
            this.horizontalPosition = Math.clamp(x, 0, this.mapWidth);
            this.verticalPosition   = Math.clamp(y, 0, this.mapHeight);
            this.zoom               = zoom;

            return;
        }

        this.camera.setScreenSize(width, height);
        this.camera.setViewInsets(this.viewport.getGameLeft(), 0, this.viewport.getViewInsetRight(width), this.viewport.getViewInsetBottom(height));
        this.camera.setZoom(zoom);
        this.camera.moveTo(x, y);
    }
}
