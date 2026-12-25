package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.LinearScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.debug.CameraCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.DebugCommands;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Verifies that SC:R's camera driver scrolls one native step per interface tick by keys and edge zones unless a game dialog is open, runs the
 * Center View scroll and registers the camera commands.
 */
final class ScrCameraDriverTest {
    private static final int MAP_SIZE = 128 * 32;

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;

    private static final int TARGET_X = 1000;
    private static final int TARGET_Y = 500;

    private static final int STEP_UNIT = 8;
    /**
     * The speed rows of the test table, through the Center View's row {@code 6}.
     */
    private static final int SPEED_COUNT = 7;
    /**
     * The step count of the test table, whose speed row {@code 0} takes the step index times the unit.
     */
    private static final int STEP_COUNT = 7;
    /**
     * The first two steps of the test table: one unit, then two.
     */
    private static final int FIRST_TWO_STEPS = 3 * STEP_UNIT;
    /**
     * The first step of the Center View's speed row {@code 6} in the test table: seven units.
     */
    private static final int CENTER_VIEW_FIRST_STEP = 7 * STEP_UNIT;
    /**
     * The distance to a Center View target several steps away, aligned to the target alignment.
     */
    private static final int CENTER_VIEW_DISTANCE = 400;

    /**
     * A window row in the middle of the game view, outside the top and bottom edge zones.
     */
    private static final float MIDDLE_ROW = 400;
    /**
     * The time of a frame update.
     */
    private static final long FRAME_MILLISECONDS = 1000L;

    /**
     * The zoom of the native scale in percent.
     */
    private static final int NATIVE_ZOOM_PERCENT = 100;
    private static final @NotNull List<String> COMMAND_NAMES = List.of("/camera", "/zoom", "/edgescroll", "/keyscroll", "/pan");

    private static final class TestHost implements ScrCameraDriver.Host {
        private final @NotNull ClientCamera camera;
        private final @NotNull Set<ScrCameraInput> blockedInputs;

        private boolean paused;
        private boolean gameDialogOpen;
        private boolean centerViewPaused;
        private @Nullable Key heldKey;

        private TestHost(@NotNull ClientCamera camera) {
            this.camera        = camera;
            this.blockedInputs = EnumSet.noneOf(ScrCameraInput.class);

            this.paused           = false;
            this.gameDialogOpen   = false;
            this.centerViewPaused = false;
            this.heldKey          = null;
        }

        @Override
        public @NotNull ClientCamera getClientCamera() {
            return this.camera;
        }

        @Override
        public boolean isScrollPaused() {
            return this.paused;
        }

        @Override
        public boolean isGameDialogOpen() {
            return this.gameDialogOpen;
        }

        @Override
        public boolean isCenterViewPaused() {
            return this.centerViewPaused;
        }

        @Override
        public boolean isScrollKeyDown(@NotNull Key key) {
            return key == this.heldKey;
        }

        @Override
        public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
            return this.blockedInputs.contains(input);
        }

        @Override
        public int getKeyScrollSpeed() {
            return 0;
        }

        @Override
        public int getEdgeScrollSpeed() {
            return 0;
        }
    }

    private static final class TestCommandTarget implements CameraCommands.Target {
        private boolean wheelZoom;
        private boolean dragPan;

        private TestCommandTarget() {
            this.wheelZoom = false;
            this.dragPan   = false;
        }

        @Override
        public boolean isWheelZoom() {
            return this.wheelZoom;
        }

        @Override
        public void setWheelZoom(boolean enabled) {
            this.wheelZoom = enabled;
        }

        @Override
        public boolean isDragPan() {
            return this.dragPan;
        }

        @Override
        public void setDragPan(boolean enabled) {
            this.dragPan = enabled;
        }

        @Override
        public boolean hasGameView() {
            return true;
        }

        @Override
        public boolean isZoomLocked() {
            return false;
        }

        @Override
        public int getZoomPercent() {
            return NATIVE_ZOOM_PERCENT;
        }

        @Override
        public void setZoomPercent(int percent) {
        }
    }

    private static @NotNull GameViewport createViewport() {
        GameViewport viewport = new GameViewport();

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);

        return viewport;
    }

    private static @NotNull ClientCamera createCamera(@NotNull GameViewport viewport) {
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);

        camera.setViewport(viewport);
        camera.setNativeZoom();
        GameScreenCamera.ofPlayView(camera, viewport).moveTo(TARGET_X, TARGET_Y);

        return camera;
    }

    private static @NotNull ScrCameraDriver createDriver(@NotNull GameViewport viewport, @NotNull TestHost host) {
        return new ScrCameraDriver(viewport, new LinearScrollStepTable(SPEED_COUNT, STEP_COUNT, STEP_UNIT), host, new TestCommandTarget());
    }

    @Test
    void update_tick_should_move_one_native_step_per_tick_by_the_held_keys() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.heldKey = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + FIRST_TWO_STEPS, view.getX(), "steps 1 and 2");
        Assertions.assertEquals(TARGET_Y, view.getY());
    }

    @Test
    void update_should_move_nothing_while_scroll_keys_are_held() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.heldKey = Key.RIGHT;
        driver.update(FRAME_MILLISECONDS, ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X, view.getX());
        Assertions.assertEquals(TARGET_Y, view.getY());
    }

    @Test
    void update_tick_should_scroll_toward_the_edge_zone_of_the_pointer_in_the_window() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX(), "no pointer in the window");
        Assertions.assertEquals(TARGET_X, view.getX());

        driver.updateTick(0, MIDDLE_ROW, true);

        Assertions.assertEquals(-1, driver.getScrollEdgeX(), "the left edge zone, also during a drag");
        Assertions.assertEquals(0, driver.getScrollEdgeY());
        Assertions.assertEquals(TARGET_X - STEP_UNIT, view.getX(), "step 1");
    }

    @Test
    void update_tick_should_clear_the_edge_and_keep_the_camera_when_the_scroll_pauses() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        driver.updateTick(0, MIDDLE_ROW, false);

        float x = view.getX();

        host.paused  = true;
        host.heldKey = Key.RIGHT;
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX());
        Assertions.assertEquals(x, view.getX());
    }

    @Test
    void update_tick_should_take_no_held_key_and_no_edge_while_a_game_dialog_is_open() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.gameDialogOpen = true;
        host.heldKey        = Key.LEFT;
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX(), "the edge clears");
        Assertions.assertEquals(TARGET_X, view.getX(), "the held key does not scroll");
        Assertions.assertEquals(TARGET_Y, view.getY());

        host.gameDialogOpen = false;
        host.heldKey        = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + STEP_UNIT, view.getX(), "the key scroll runs again once the dialog closes: step 1");
    }

    @Test
    void update_tick_should_clear_the_edge_and_keep_the_camera_while_the_edge_scroll_is_blocked() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        driver.updateTick(0, MIDDLE_ROW, false);

        float x = view.getX();

        host.blockedInputs.add(ScrCameraInput.EDGE_SCROLL);
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX(), "the edge clears");
        Assertions.assertEquals(x, view.getX());

        host.heldKey = Key.RIGHT;
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(x + STEP_UNIT, view.getX(), "the key scroll still moves: step 1");

        host.heldKey = null;
        host.blockedInputs.remove(ScrCameraInput.EDGE_SCROLL);
        driver.updateTick(0, MIDDLE_ROW / 2, false);

        Assertions.assertEquals(-1, driver.getScrollEdgeX(), "the edge scroll of a moved pointer runs again");
    }

    @Test
    void update_tick_should_take_no_held_key_while_the_key_scroll_is_blocked() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.blockedInputs.add(ScrCameraInput.KEY_SCROLL);
        host.heldKey = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X, view.getX());
        Assertions.assertEquals(TARGET_Y, view.getY());

        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(-1, driver.getScrollEdgeX(), "the edge scroll still runs");
        Assertions.assertEquals(TARGET_X - STEP_UNIT, view.getX(), "step 1");
    }

    @Test
    void update_tick_should_leave_the_scroll_settings_as_they_are_while_the_scroll_is_blocked() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        ConsoleCommandRegistry registry = DebugCommands.createRegistry();

        driver.registerCommands(registry);
        host.blockedInputs.add(ScrCameraInput.EDGE_SCROLL);
        host.blockedInputs.add(ScrCameraInput.KEY_SCROLL);
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertTrue(registry.run("/edgescroll").startsWith("Edge scrolling on"), "the player's edge scroll setting stays on");
        Assertions.assertTrue(registry.run("/keyscroll").startsWith("Key scrolling on"), "the player's key scroll setting stays on");
    }

    @Test
    void update_tick_should_step_the_center_view_in_place_of_the_native_scroll() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofWholeView(camera, viewport);
        AtomicInteger arrivals = new AtomicInteger();

        host.heldKey = Key.LEFT;
        driver.startCenterView(TARGET_X + CENTER_VIEW_DISTANCE, TARGET_Y, arrivals::incrementAndGet);
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertTrue(driver.isCenterViewActive());
        Assertions.assertEquals(TARGET_X + CENTER_VIEW_FIRST_STEP, view.getX(), "step 1 of the Center View row");
        Assertions.assertEquals(TARGET_Y, view.getY());
        Assertions.assertEquals(0, driver.getScrollEdgeX(), "the edge clears while the Center View runs");
        Assertions.assertEquals(0, arrivals.get());
    }

    @Test
    void update_tick_should_step_the_center_view_while_a_game_dialog_is_open() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofWholeView(camera, viewport);

        host.gameDialogOpen = true;
        driver.startCenterView(TARGET_X + CENTER_VIEW_DISTANCE, TARGET_Y, () -> {
        });
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + CENTER_VIEW_FIRST_STEP, view.getX(), "step 1 of the Center View row");
    }

    @Test
    void update_tick_should_hold_the_center_view_while_the_host_pauses_it() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofWholeView(camera, viewport);

        host.centerViewPaused = true;
        driver.startCenterView(TARGET_X + CENTER_VIEW_DISTANCE, TARGET_Y, () -> {
        });
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertTrue(driver.isCenterViewActive());
        Assertions.assertEquals(TARGET_X, view.getX(), "held");

        host.centerViewPaused = false;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + CENTER_VIEW_FIRST_STEP, view.getX(), "step 1 after the pause");
    }

    @Test
    void finish_center_view_should_let_the_native_scroll_run_again_after_the_arrival() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);
        AtomicInteger arrivals = new AtomicInteger();

        host.heldKey = Key.RIGHT;
        driver.startCenterView(TARGET_X + CENTER_VIEW_FIRST_STEP, TARGET_Y, arrivals::incrementAndGet);
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(1, arrivals.get(), "the arrival runs once");
        Assertions.assertTrue(driver.isCenterViewActive(), "the Center View runs until it is finished");
        Assertions.assertEquals(TARGET_X + CENTER_VIEW_FIRST_STEP, view.getX(), "no key scroll before the finish");

        driver.finishCenterView();
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertFalse(driver.isCenterViewActive());
        Assertions.assertEquals(TARGET_X + CENTER_VIEW_FIRST_STEP + STEP_UNIT, view.getX(), "key scroll step 1");
    }

    @Test
    void reset_should_drop_the_center_view_and_its_pending_arrival() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);
        AtomicInteger arrivals = new AtomicInteger();

        driver.startCenterView(TARGET_X + CENTER_VIEW_DISTANCE, TARGET_Y, arrivals::incrementAndGet);
        driver.reset();

        Assertions.assertFalse(driver.isCenterViewActive());

        driver.startCenterView(TARGET_X + CENTER_VIEW_DISTANCE, TARGET_Y, () -> {
        });

        Assertions.assertEquals(0, arrivals.get(), "the arrival of the previous game never runs");

        driver.reset();
        host.heldKey = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + STEP_UNIT, view.getX(), "key scroll step 1");
    }

    @Test
    void get_camera_should_return_the_engine_camera_of_the_shown_game() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        ScrCameraDriver driver = createDriver(viewport, new TestHost(camera));

        Assertions.assertSame(camera.getCamera(), driver.getCamera());
        Assertions.assertEquals(camera.getX(), driver.getCamera().getX());
    }

    @Test
    void handle_key_should_use_no_key_event() {
        GameViewport viewport = createViewport();
        ScrCameraDriver driver = createDriver(viewport, new TestHost(createCamera(viewport)));

        Assertions.assertFalse(driver.handleKey(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0)));
    }

    @Test
    void register_commands_should_list_the_engine_camera_commands_with_scr_zoom_and_pan_once() {
        GameViewport viewport = createViewport();
        ScrCameraDriver driver = createDriver(viewport, new TestHost(createCamera(viewport)));
        ConsoleCommandRegistry registry = DebugCommands.createRegistry();

        driver.registerCommands(registry);
        driver.registerCommands(registry);

        List<String> names = registry.getCommands().stream().map(ConsoleCommand::getName).toList();
        long zoomLines = registry.getHelpLines().stream().filter(line -> line.startsWith("/zoom ")).count();

        Assertions.assertEquals(COMMAND_NAMES, names, "registering again replaces the commands");
        Assertions.assertEquals(1, zoomLines, "/help lists /zoom once");
        Assertions.assertEquals("Wheel zoom off, zoom 100%.", registry.run("/zoom"), "SC:R's /zoom replaces the engine's");
        Assertions.assertEquals("Drag panning off.", registry.run("/pan"));
        Assertions.assertTrue(registry.run("/camera").startsWith("Camera at "));
    }

    @Test
    void register_commands_should_let_edgescroll_turn_the_native_edge_scroll_off_and_on() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        ScrCameraDriver driver = createDriver(viewport, new TestHost(camera));
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);
        ConsoleCommandRegistry registry = DebugCommands.createRegistry();

        driver.registerCommands(registry);
        registry.run("/edgescroll off");
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX(), "no edge scroll while it is off");
        Assertions.assertEquals(TARGET_X, view.getX());

        registry.run("/edgescroll on");
        driver.updateTick(0, MIDDLE_ROW, false);

        Assertions.assertEquals(-1, driver.getScrollEdgeX());
        Assertions.assertEquals(TARGET_X - STEP_UNIT, view.getX(), "step 1");
    }
}
