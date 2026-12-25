package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Verifies how the web pages' tooltip wraps a plain text, where it stands next to the text it belongs to and that it draws every line in its
 * text colour.
 */
final class WebTooltipTest {
    /**
     * Wrap widths in units of one per character.
     */
    private static final float WORD_WIDTH = 9;
    private static final float CHARACTER_WIDTH = 4;

    private static final float INTERFACE_WIDTH = 640;
    private static final float INTERFACE_HEIGHT = 480;

    private static final float BOX_WIDTH = 100;
    private static final float BOX_HEIGHT = 30;

    private static final float ANCHOR_LEFT = 50;
    private static final float ANCHOR_TOP = 200;
    private static final float ANCHOR_BOTTOM = 220;

    private static final float RIGHT_EDGE_ANCHOR = 600;
    private static final float NEGATIVE_ANCHOR = -10;
    private static final float TOP_EDGE_ANCHOR = 10;
    private static final float TOP_EDGE_BOTTOM = 20;
    private static final float BOTTOM_EDGE_ANCHOR = 460;
    private static final float TALL_BOX_HEIGHT = 470;

    private static final int FONT_SLOT = 0;
    private static final int SHADOW_AND_TEXT = 2;

    @Test
    void wrap_should_break_at_words_and_line_feeds() {
        List<String> lines = WebTooltip.wrap("en taro adun\nmy life for aiur", String::length, WORD_WIDTH);

        Assertions.assertEquals(List.of("en taro", "adun", "my life", "for aiur"), lines);
    }

    @Test
    void wrap_should_break_a_word_wider_than_the_maximum_between_characters() {
        List<String> lines = WebTooltip.wrap("gg abcdefghij", String::length, CHARACTER_WIDTH);

        Assertions.assertEquals(List.of("gg", "abcd", "efgh", "ij"), lines);
    }

    @Test
    void wrap_should_keep_a_short_text_on_one_line() {
        Assertions.assertEquals(List.of("gg"), WebTooltip.wrap("gg", String::length, WORD_WIDTH));
    }

    @Test
    void place_left_should_keep_the_box_inside_the_interface() {
        Assertions.assertEquals(ANCHOR_LEFT, WebTooltip.placeLeft(ANCHOR_LEFT, BOX_WIDTH, INTERFACE_WIDTH));
        Assertions.assertEquals(INTERFACE_WIDTH - BOX_WIDTH, WebTooltip.placeLeft(RIGHT_EDGE_ANCHOR, BOX_WIDTH, INTERFACE_WIDTH),
                                "A box at the right edge moves left.");
        Assertions.assertEquals(0, WebTooltip.placeLeft(NEGATIVE_ANCHOR, BOX_WIDTH, INTERFACE_WIDTH));
    }

    @Test
    void place_top_should_put_the_box_above_the_text_or_below_it_at_the_top_edge() {
        Assertions.assertEquals(ANCHOR_TOP - WebTooltip.ANCHOR_GAP - BOX_HEIGHT,
                                WebTooltip.placeTop(ANCHOR_TOP, ANCHOR_BOTTOM, BOX_HEIGHT, INTERFACE_HEIGHT));
        Assertions.assertEquals(TOP_EDGE_BOTTOM + WebTooltip.ANCHOR_GAP,
                                WebTooltip.placeTop(TOP_EDGE_ANCHOR, TOP_EDGE_BOTTOM, BOX_HEIGHT, INTERFACE_HEIGHT),
                                "A box that does not fit above goes below.");
        Assertions.assertEquals(INTERFACE_HEIGHT - TALL_BOX_HEIGHT,
                                WebTooltip.placeTop(BOTTOM_EDGE_ANCHOR, INTERFACE_HEIGHT, TALL_BOX_HEIGHT, INTERFACE_HEIGHT),
                                "A box that fits neither above nor below ends at the interface's bottom.");
    }

    @Test
    void draw_should_draw_every_line_with_its_shadow_in_the_text_color() {
        RecordingDialogPainter painter = new RecordingDialogPainter();

        WebTooltip.draw(painter, FONT_SLOT, List.of("en taro", "adun"), ANCHOR_LEFT, ANCHOR_TOP, ANCHOR_BOTTOM, INTERFACE_WIDTH, INTERFACE_HEIGHT);

        Assertions.assertEquals(List.of("en taro", "en taro", "adun", "adun"), painter.getTexts(), "Each line draws its shadow, then itself.");
        Assertions.assertEquals(WebTooltip.TEXT, painter.getColors().get(SHADOW_AND_TEXT - 1));
        Assertions.assertEquals(WebTooltip.TEXT, painter.getColors().getLast());
    }
}
