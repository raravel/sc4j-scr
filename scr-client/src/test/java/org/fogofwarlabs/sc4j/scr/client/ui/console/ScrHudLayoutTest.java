package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests SC:R's HUD layout: the view insets of the session's camera, the console plate over the strip below the play view, the parts at the screen
 * rectangles of their console dialogs, the dialogs the console placement moves, the replay controls at the replay pane of the observer console,
 * the message display over the rows of the message lines, hidden parts while the console is not drawn or a dialog is hidden, the console plate
 * shown while the console is shown and the play view ends at it, and the native command grid.
 */
final class ScrHudLayoutTest {
    private static final int MAP_SIZE = 128 * 32;

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;
    /**
     * The window pixels per interface unit of the {@code 640} interface in the window.
     */
    private static final float SCALE = 2;

    /**
     * The columns and the rows of the native command card.
     */
    private static final int NATIVE_GRID_SIDE = 3;

    /**
     * The interface rectangles of the test console's dialogs: left, top, width and height.
     */
    private static final int @NotNull [] COMMAND_CARD = {506, 358, 134, 122};
    private static final int @NotNull [] SELECTION = {164, 390, 282, 90};
    private static final int @NotNull [] RESOURCES = {420, 0, 220, 20};
    private static final int @NotNull [] PORTRAIT = {415, 408, 60, 56};
    private static final int @NotNull [] MINIMAP = {0, 345, 138, 135};
    private static final int @NotNull [] MENU = {498, 315, 100, 20};

    /**
     * Where the test placement moves the resource dialog in the classic screen.
     */
    private static final int MOVED_LEFT = 100;
    private static final int MOVED_TOP = 50;

    /**
     * The console the layout places in the tests: a fixed installed layout, its dialogs shown unless hidden.
     */
    private static final class TestConsole implements ScrHudLayout.Console {
        private final @NotNull ConsoleLayout installed;
        private final boolean observer;
        private final @NotNull Set<ScrConsolePlacement.@NotNull Dialog> hidden;

        private @Nullable ScrConsolePlacement placement;
        private @Nullable ConsoleLayout layout;

        private TestConsole(boolean observer, @NotNull Set<ScrConsolePlacement.@NotNull Dialog> hidden) {
            this.installed = createConsoleLayout();
            this.observer  = observer;
            this.hidden    = hidden;

            this.placement = null;
            this.layout    = null;
        }

        @Override
        public @Nullable ConsoleLayout findInstalledLayout() {
            return this.installed;
        }

        @Override
        public boolean isObserverConsole() {
            return this.observer;
        }

        @Override
        public boolean isRemastered() {
            return false;
        }

        @Override
        public HdConsoleLayout.@NotNull Variant getHdVariant() {
            return HdConsoleLayout.Variant.CENTERED;
        }

        @Override
        public @Nullable ScrConsolePlacement getPlacement() {
            return this.placement;
        }

        @Override
        public void setLayout(@NotNull ConsoleLayout layout) {
            this.layout = layout;
        }

        @Override
        public @Nullable DialogLayout findShownDialog(ScrConsolePlacement.@NotNull Dialog dialog) {
            ConsoleLayout placed = this.layout;

            if (placed == null || this.hidden.contains(dialog)) {
                return null;
            }

            return switch (dialog) {
                case COMMAND_CARD -> placed.getCommandButtons();
                case SELECTION -> placed.getSelectionPanel();
                case RESOURCES -> placed.getResources();
                case PORTRAIT -> placed.getPortrait();
                case MINIMAP -> placed.getMinimap();
                case MENU -> placed.getMenu();
                case TEXT_BOX -> null;
            };
        }
    }

    private static @NotNull DialogLayout createDialog(@NotNull String name, int @NotNull [] rectangle) {
        return DialogLayout.of(new DialogDefinition(name, rectangle[0], rectangle[1], rectangle[2], rectangle[3], List.of()));
    }

    private static @NotNull ConsoleLayout createConsoleLayout() {
        return new ConsoleLayout(createDialog("command", COMMAND_CARD), createDialog("selection", SELECTION), createDialog("resources", RESOURCES),
                                 createDialog("portrait", PORTRAIT), createDialog("minimap", MINIMAP), createDialog("menu", MENU));
    }

    private static @NotNull GameViewport createViewport() {
        return createViewport(false);
    }

    private static @NotNull GameViewport createViewport(boolean fullHeightView) {
        GameViewport viewport = new GameViewport();

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, fullHeightView);

        return viewport;
    }

    private static @NotNull HudLayer createHud(@NotNull ScrHudLayout layout) {
        HudLayer hud = new HudLayer(Theme.builder().build(), new HudTexts(Locale.ENGLISH));

        hud.setHudLayout(layout);
        hud.setConsolePlate(new ScrConsolePlate((screenX, screenY) -> false));
        hud.setResourceDisplay(new ScrResourceDisplay());
        hud.setSelectionDisplay(new ScrSelectionDisplay());
        hud.setMessageDisplay(new ScrMessageDisplay(new ScrMessageDisplay.Lines() {
            @Override
            public void showMessage(@NotNull String text) {
            }

            @Override
            public void showStatus(@NotNull String text) {
            }
        }));
        hud.setReplayControls(new ScrReplayControls(() -> null));

        return hud;
    }

    private static void assertBounds(float left, float top, float width, float height, @NotNull Widget widget) {
        Assertions.assertTrue(widget.isVisible());
        Assertions.assertEquals(left, widget.getX());
        Assertions.assertEquals(top, widget.getY());
        Assertions.assertEquals(width, widget.getWidth());
        Assertions.assertEquals(height, widget.getHeight());
    }

    private static void assertDialogBounds(int @NotNull [] dialog, @NotNull Widget widget) {
        assertBounds(dialog[0] * SCALE, dialog[1] * SCALE, dialog[2] * SCALE, dialog[3] * SCALE, widget);
    }

    private static @NotNull HudPart requirePart(@Nullable HudPart part) {
        Assertions.assertNotNull(part);

        return part;
    }

    private static @NotNull Widget requireWidget(@Nullable HudPart part) {
        return requirePart(part).getWidget();
    }

    @Test
    void lay_out_should_give_the_hud_the_view_insets_of_the_session_camera() {
        GameViewport viewport = createViewport();
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);
        HudLayer hud = createHud(new ScrHudLayout(viewport, new TestConsole(false, Set.of()), () -> true, () -> true));

        camera.setViewport(viewport);
        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Camera placed = camera.getCamera();

        Assertions.assertEquals(placed.getViewInsetLeft(), hud.getViewInsetLeft());
        Assertions.assertEquals(placed.getViewInsetTop(), hud.getViewInsetTop());
        Assertions.assertEquals(placed.getViewInsetRight(), hud.getViewInsetRight());
        Assertions.assertEquals(placed.getViewInsetBottom(), hud.getViewInsetBottom());
        Assertions.assertTrue(hud.getViewInsetBottom() > 0, "the console covers the rows below the play view");
    }

    @Test
    void lay_out_should_place_the_parts_at_the_screen_rectangles_of_their_console_dialogs() {
        GameViewport viewport = createViewport();
        TestConsole console = new TestConsole(false, Set.of());
        HudLayer hud = createHud(new ScrHudLayout(viewport, console, () -> true, () -> true));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Widget plate = requireWidget(hud.getConsolePlate());

        Assertions.assertSame(console.installed, console.layout, "the race console without a placement draws its installed dialogs");
        assertDialogBounds(RESOURCES, requireWidget(hud.getResourceDisplay()));
        assertDialogBounds(SELECTION, requireWidget(hud.getSelectionDisplay()));
        Assertions.assertTrue(plate.isVisible());
        Assertions.assertEquals(0, plate.getX());
        Assertions.assertEquals(viewport.getPlayRows(), plate.getY(), "the plate starts below the play view");
        Assertions.assertEquals(WINDOW_WIDTH, plate.getWidth());
        Assertions.assertEquals(WINDOW_HEIGHT - viewport.getPlayRows(), plate.getHeight());
    }

    @Test
    void lay_out_should_give_the_console_the_dialogs_its_placement_moves() {
        TestConsole console = new TestConsole(false, Set.of());
        ScrConsolePlacement placement = new ScrConsolePlacement(ConsoleLayout.INTERFACE_WIDTH, ConsoleLayout.INTERFACE_HEIGHT);
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), console, () -> true, () -> true));

        placement.moveDialog(ScrConsolePlacement.Dialog.RESOURCES, MOVED_LEFT, MOVED_TOP);
        console.placement = placement;
        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        ConsoleLayout placed = console.layout;

        Assertions.assertNotNull(placed);
        Assertions.assertEquals(MOVED_LEFT, placed.getResources().getX());
        Assertions.assertEquals(MOVED_TOP, placed.getResources().getY());
        Assertions.assertSame(console.installed.getSelectionPanel(), placed.getSelectionPanel(), "an unplaced dialog keeps its installed layout");
        assertBounds(MOVED_LEFT * SCALE, MOVED_TOP * SCALE, RESOURCES[2] * SCALE, RESOURCES[3] * SCALE, requireWidget(hud.getResourceDisplay()));
    }

    @Test
    void lay_out_should_place_the_message_display_over_the_rows_of_the_message_lines() {
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), new TestConsole(false, Set.of()), () -> true, () -> true));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Widget messages = requireWidget(hud.getMessageDisplay());

        assertBounds(0, MessageAreaUtils.FIRST_ROW * SCALE, WINDOW_WIDTH,
                     (MessageAreaUtils.STATUS_ROW + MessageAreaUtils.ROW_STEP - MessageAreaUtils.FIRST_ROW) * SCALE, messages);
        Assertions.assertFalse(messages.isSolid(), "the world under the message lines stays reachable");
    }

    @Test
    void lay_out_should_host_the_replay_controls_at_the_replay_pane_of_the_observer_console() {
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), new TestConsole(true, Set.of()), () -> true, () -> true));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Panel region = hud.getQueueRegion();
        ScrReplayControls controls = (ScrReplayControls) hud.getReplayControls();

        Assertions.assertNotNull(controls);
        assertDialogBounds(COMMAND_CARD, region);
        assertBounds(0, 0, COMMAND_CARD[2] * SCALE, COMMAND_CARD[3] * SCALE, controls.getWidget());
        Assertions.assertFalse(requireWidget(hud.getResourceDisplay()).isVisible(), "the observer console shows no resources");
        assertDialogBounds(SELECTION, requireWidget(hud.getSelectionDisplay()));
    }

    @Test
    void lay_out_should_hide_the_queue_region_at_the_race_console() {
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), new TestConsole(false, Set.of()), () -> true, () -> true));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(hud.getQueueRegion().isVisible());
    }

    @Test
    void lay_out_should_hide_a_part_whose_console_dialog_is_hidden() {
        TestConsole console = new TestConsole(false, Set.of(ScrConsolePlacement.Dialog.SELECTION));
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), console, () -> true, () -> true));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(requireWidget(hud.getSelectionDisplay()).isVisible());
        Assertions.assertTrue(requireWidget(hud.getResourceDisplay()).isVisible());
    }

    @Test
    void lay_out_should_hide_the_parts_but_the_console_plate_while_the_console_is_not_drawn() {
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), new TestConsole(true, Set.of()), () -> true, () -> false));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(hud.getQueueRegion().isVisible());
        Assertions.assertTrue(requireWidget(hud.getConsolePlate()).isVisible(), "the plate keeps its hit above the hidden console");

        for (HudPart part : List.of(requirePart(hud.getResourceDisplay()), requirePart(hud.getSelectionDisplay()),
                                    requirePart(hud.getMessageDisplay()))) {
            Assertions.assertFalse(part.getWidget().isVisible());
        }
    }

    @Test
    void lay_out_should_hide_the_plate_of_a_hidden_console_in_a_full_height_play_view() {
        GameViewport viewport = createViewport(true);
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);
        AtomicBoolean drawn = new AtomicBoolean(false);
        HudLayer hud = createHud(new ScrHudLayout(viewport, new TestConsole(false, Set.of()), () -> true, drawn::get));
        ScrConsolePlate plate = new ScrConsolePlate((screenX, screenY) -> true);

        hud.setConsolePlate(plate);
        camera.setViewport(viewport);
        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(plate.getWidget().isAt(0, WINDOW_HEIGHT - 1), "the hidden console's art takes no press");
        Assertions.assertEquals(0, hud.getViewInsetBottom(), "the play view reaches the window bottom");
        Assertions.assertEquals(camera.getCamera().getViewInsetBottom(), hud.getViewInsetBottom());

        drawn.set(true);
        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertTrue(plate.getWidget().isAt(0, WINDOW_HEIGHT - 1), "a drawn console's art keeps its hit");
    }

    @Test
    void lay_out_should_hide_the_console_plate_while_the_console_is_not_shown() {
        HudLayer hud = createHud(new ScrHudLayout(createViewport(), new TestConsole(false, Set.of()), () -> false, () -> false));

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(requireWidget(hud.getConsolePlate()).isVisible());
    }

    @Test
    void command_grid_is_the_native_three_by_three_card() {
        ScrHudLayout layout = new ScrHudLayout(createViewport(), new TestConsole(false, Set.of()), () -> true, () -> true);

        Assertions.assertEquals(NATIVE_GRID_SIDE, layout.getCommandColumns());
        Assertions.assertEquals(NATIVE_GRID_SIDE, layout.getCommandRows());
    }
}
