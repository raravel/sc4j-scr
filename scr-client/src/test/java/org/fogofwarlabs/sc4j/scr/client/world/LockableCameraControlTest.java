package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Verifies that the lockable camera control keeps the camera and the view jumps from moving while the lock holds and lets them move once it opens.
 */
final class LockableCameraControlTest {
    private static final int MAP_SIZE = 128 * 32;

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;

    private static final int TARGET_X = 1000;
    private static final int TARGET_Y = 500;
    private static final int MOVED_X = 2000;
    private static final int MOVED_Y = 1200;
    /**
     * A place whose alert position the jumps store.
     */
    private static final int ALERT_X = 2400;
    private static final int ALERT_Y = 1600;

    private static final int SLOT_COUNT = 3;
    private static final int JUMP_SNAP = 8;

    private static @NotNull GameScreenCamera createCamera() {
        GameViewport viewport = new GameViewport();
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);
        camera.setViewport(viewport);
        camera.setNativeZoom();

        GameScreenCamera screen = GameScreenCamera.ofPlayView(camera, viewport);

        screen.moveTo(TARGET_X, TARGET_Y);

        return screen;
    }

    @Test
    void move_to_should_leave_the_camera_where_it_is_while_the_lock_holds() {
        GameScreenCamera camera = createCamera();
        AtomicBoolean locked = new AtomicBoolean(true);
        LockableCameraControl lockable = new LockableCameraControl(camera, locked::get);

        lockable.moveTo(MOVED_X, MOVED_Y);

        Assertions.assertEquals(TARGET_X, camera.getX(), "held");
        Assertions.assertEquals(TARGET_Y, camera.getY(), "held");

        locked.set(false);
        lockable.moveTo(MOVED_X, MOVED_Y);

        Assertions.assertEquals(MOVED_X, camera.getX());
        Assertions.assertEquals(MOVED_Y, camera.getY());
    }

    @Test
    void view_jumps_store_positions_but_do_not_jump_while_the_lock_holds() {
        GameScreenCamera camera = createCamera();
        AtomicBoolean locked = new AtomicBoolean(false);
        ViewJumps jumps = new ViewJumps(new LockableCameraControl(camera, locked::get), SLOT_COUNT, JUMP_SNAP);

        jumps.saveSlot(0);
        camera.moveTo(MOVED_X, MOVED_Y);
        locked.set(true);
        jumps.saveSlot(1);
        jumps.storeAlert(ALERT_X, ALERT_Y);
        jumps.jumpToSlot(0);
        jumps.jumpToAlert();
        jumps.centerOn(ALERT_X, ALERT_Y);

        Assertions.assertEquals(MOVED_X, camera.getX(), "no jump while the lock holds");
        Assertions.assertEquals(MOVED_Y, camera.getY(), "no jump while the lock holds");

        locked.set(false);
        jumps.jumpToSlot(0);

        Assertions.assertEquals(TARGET_X, camera.getX());
        Assertions.assertEquals(TARGET_Y, camera.getY());

        jumps.jumpToSlot(1);

        Assertions.assertEquals(MOVED_X, camera.getX(), "the slot stored while the lock held");
        Assertions.assertEquals(MOVED_Y, camera.getY(), "the slot stored while the lock held");

        jumps.jumpToAlert();

        Assertions.assertEquals(ALERT_X - (int) camera.getViewWidth() / 2, camera.getX(), "the alert stored while the lock held");
        Assertions.assertEquals(ALERT_Y - (int) camera.getViewHeight() / 2, camera.getY(), "the alert stored while the lock held");
    }
}
