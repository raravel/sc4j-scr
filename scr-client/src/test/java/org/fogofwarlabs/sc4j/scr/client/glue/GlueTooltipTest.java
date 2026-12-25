package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebTooltip;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that a glue screen's tooltip finds the pointer only while the screen takes it and shows a text only in the frame that asked for it.
 */
final class GlueTooltipTest {
    private static final float POINTER_X = 120;
    private static final float POINTER_Y = 300;
    private static final float BOX_LEFT = 100;
    private static final float BOX_TOP = 290;
    private static final float BOX_WIDTH = 200;
    private static final float BOX_HEIGHT = 20;
    private static final float OTHER_BOX_TOP = 320;
    private static final float MAXIMUM_WIDTH = 150;

    @Test
    void is_pointer_in_should_find_the_pointer_only_while_the_screen_takes_it() {
        GlueTooltip tooltip = new GlueTooltip();

        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT), "No frame has begun.");

        tooltip.begin(POINTER_X, POINTER_Y, true);

        Assertions.assertTrue(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT));
        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, OTHER_BOX_TOP, BOX_WIDTH, BOX_HEIGHT));

        tooltip.begin(POINTER_X, POINTER_Y, false);

        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT), "A popup or a slide holds the pointer.");
    }

    @Test
    void show_should_last_until_the_next_frame_begins() {
        GlueTooltip tooltip = new GlueTooltip();

        tooltip.begin(POINTER_X, POINTER_Y, true);
        tooltip.show("en taro adun", WebTooltip.FONT, BOX_LEFT, BOX_TOP, BOX_TOP + BOX_HEIGHT, MAXIMUM_WIDTH);
        tooltip.show("gg", WebTooltip.FONT, BOX_LEFT, BOX_TOP, BOX_TOP + BOX_HEIGHT, MAXIMUM_WIDTH);

        Assertions.assertEquals("gg", tooltip.getText(), "A later control's text replaces an earlier one in the same frame.");

        tooltip.begin(POINTER_X, POINTER_Y, true);

        Assertions.assertNull(tooltip.getText(), "A frame in which no control asks shows nothing.");
    }
}
