package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the console plate of SC:R's HUD: its HUD area holds the points on the console art's mask, above its area too, and no point off the
 * art or while it is hidden, and the areas of the panel roles hold no point ({@link ScrConsolePlate#PANEL_HIT_SHAPE}).
 */
final class ScrConsolePlateTest {
    private static final float PLATE_TOP = 720;
    private static final float PLATE_WIDTH = 1280;
    private static final float PLATE_HEIGHT = 240;

    /**
     * The test art reaches above the plate's area left of this column.
     */
    private static final float RAISED_RIGHT = 400;
    /**
     * The first row of the test art's part above the plate's area.
     */
    private static final float RAISED_TOP = 680;

    /**
     * The test art leaves a transparent notch in the plate's area right of this column.
     */
    private static final float NOTCH_LEFT = 1000;
    /**
     * The first row of the test art below the notch.
     */
    private static final float NOTCH_BOTTOM = 760;

    /**
     * Tests the alpha mask of the test console art: the plate's area without the notch, and the raised part above it.
     *
     * @param screenX the window x in framebuffer pixels
     * @param screenY the window y in framebuffer pixels
     * @return {@code true} if the test art covers the point, {@code false} otherwise
     */
    private static boolean isTestArt(float screenX, float screenY) {
        if (screenY >= PLATE_TOP) {
            return screenX < NOTCH_LEFT || screenY >= NOTCH_BOTTOM;
        }

        return screenY >= RAISED_TOP && screenX < RAISED_RIGHT;
    }

    private static @NotNull Widget createPlateWidget() {
        ScrConsolePlate plate = new ScrConsolePlate(ScrConsolePlateTest::isTestArt);
        Widget widget = plate.getWidget();

        widget.setBounds(0, PLATE_TOP, PLATE_WIDTH, PLATE_HEIGHT);

        return widget;
    }

    @Test
    void get_widget_should_return_a_hud_area() {
        Assertions.assertInstanceOf(HudArea.class, createPlateWidget());
    }

    @Test
    void widget_holds_a_point_of_the_art_above_its_area() {
        Widget widget = createPlateWidget();

        Assertions.assertTrue(widget.isSolid());
        Assertions.assertTrue(widget.isAt(RAISED_RIGHT - 1, RAISED_TOP));
        Assertions.assertFalse(widget.isAt(RAISED_RIGHT, RAISED_TOP));
    }

    @Test
    void widget_holds_no_point_of_its_area_off_the_art() {
        Widget widget = createPlateWidget();

        Assertions.assertTrue(widget.isAt(NOTCH_LEFT - 1, PLATE_TOP));
        Assertions.assertFalse(widget.isAt(NOTCH_LEFT, PLATE_TOP));
        Assertions.assertTrue(widget.isAt(NOTCH_LEFT, NOTCH_BOTTOM));
    }

    @Test
    void widget_holds_no_point_while_hidden() {
        Widget widget = createPlateWidget();

        widget.setVisible(false);

        Assertions.assertFalse(widget.isAt(0, PLATE_TOP));
        Assertions.assertFalse(widget.isAt(RAISED_RIGHT - 1, RAISED_TOP));
    }

    @Test
    void areas_of_the_panel_roles_hold_no_point() {
        List<Widget> areas = List.of(new ScrResourceDisplay().getWidget(), new ScrSelectionDisplay().getWidget(), new ScrCommandDisplay().getWidget(),
                                     new ScrReplayControls(() -> null).getWidget());

        for (Widget area : areas) {
            area.setBounds(0, PLATE_TOP, PLATE_WIDTH, PLATE_HEIGHT);

            Assertions.assertTrue(area.isSolid());
            Assertions.assertFalse(area.isAt(0, PLATE_TOP));
        }
    }
}
