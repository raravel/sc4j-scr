package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link ClientCameraZoom} reads and sets the camera's zoom relative to the native scale, within the camera's zoom limits, at once or
 * eased over a duration, and does nothing while the game view has no size.
 */
final class ClientCameraZoomTest {
    private static final int MAP_SIZE = 4096;
    private static final int WINDOW_WIDTH = 1920;
    private static final int WINDOW_HEIGHT = 1080;

    private static final float NEAR_ZOOM = 1.5f;
    private static final float FAR_ZOOM = 0.75f;
    private static final float BEYOND_LIMIT_ZOOM = 1000.0f;
    private static final long DURATION_MILLISECONDS = 500;
    private static final double DURATION_SECONDS = 0.5;

    private static final float ZOOM_TOLERANCE = 0.0001f;

    @Test
    void zoom_is_relative_to_the_native_scale_and_stays_within_the_limits() {
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);
        ClientCameraZoom zoom = new ClientCameraZoom(camera);
        GameViewport viewport = new GameViewport();

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(true, true, false);
        camera.setViewport(viewport);
        camera.setNativeZoom();

        float nativeZoom = camera.getNativeZoom();

        Assertions.assertTrue(zoom.isKnown());
        Assertions.assertEquals(1.0f, zoom.getZoom(), ZOOM_TOLERANCE, "the native scale is 1");
        Assertions.assertEquals(GameViewport.MAXIMUM_ZOOM / nativeZoom, zoom.getMaximumZoom(), ZOOM_TOLERANCE);
        Assertions.assertTrue(zoom.getMinimumZoom() <= 1.0f);

        zoom.setZoom(NEAR_ZOOM, 0);

        Assertions.assertEquals(NEAR_ZOOM, zoom.getZoom(), ZOOM_TOLERANCE, "no duration zooms at once");
        Assertions.assertEquals(NEAR_ZOOM * nativeZoom, camera.getZoom(), ZOOM_TOLERANCE);

        zoom.setZoom(BEYOND_LIMIT_ZOOM, 0);

        Assertions.assertEquals(zoom.getMaximumZoom(), zoom.getZoom(), ZOOM_TOLERANCE, "the zoom is clamped to the limits");

        zoom.setZoom(FAR_ZOOM, DURATION_MILLISECONDS);

        Assertions.assertTrue(camera.isZoomAnimating(), "a duration eases the zoom");

        camera.advanceZoom(DURATION_SECONDS);

        Assertions.assertEquals(FAR_ZOOM, zoom.getZoom(), ZOOM_TOLERANCE, "the zoom is the target once the duration ran");
        Assertions.assertThrows(IllegalArgumentException.class, () -> zoom.setZoom(0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> zoom.setZoom(Float.NaN, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> zoom.setZoom(1, -1));
    }

    @Test
    void zoom_is_unknown_and_unchanged_while_the_game_view_has_no_size() {
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);
        ClientCameraZoom zoom = new ClientCameraZoom(camera);

        Assertions.assertFalse(zoom.isKnown());

        zoom.setZoom(NEAR_ZOOM, 0);

        Assertions.assertEquals(1.0f, camera.getZoom(), "nothing changes while the zoom is unknown");
        Assertions.assertFalse(camera.isZoomAnimating());
    }
}
