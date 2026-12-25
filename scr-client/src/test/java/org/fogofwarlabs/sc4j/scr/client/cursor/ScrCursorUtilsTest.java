package org.fogofwarlabs.sc4j.scr.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the native cursor pictures of the game screen's cursor contexts and the edge scroll contexts of the native scroll directions.
 */
final class ScrCursorUtilsTest {
    private static final int SCROLL_DIRECTIONS = 8;
    private static final int UP_RIGHT = 1;
    private static final int UP_LEFT = 7;

    @Test
    void get_picture_name_should_return_native_picture() {
        Assertions.assertEquals("arrow", ScrCursorUtils.getPictureName(CursorContext.NORMAL));
        Assertions.assertEquals("MagG", ScrCursorUtils.getPictureName(CursorContext.HOVER_FRIEND));
        Assertions.assertEquals("MagY", ScrCursorUtils.getPictureName(CursorContext.HOVER_NEUTRAL));
        Assertions.assertEquals("MagR", ScrCursorUtils.getPictureName(CursorContext.HOVER_ENEMY));
        Assertions.assertEquals("TargN", ScrCursorUtils.getPictureName(CursorContext.TARGET));
        Assertions.assertEquals("TargG", ScrCursorUtils.getPictureName(ScrCursorUtils.TARGET_FRIEND));
        Assertions.assertEquals("TargY", ScrCursorUtils.getPictureName(ScrCursorUtils.TARGET_NEUTRAL));
        Assertions.assertEquals("TargR", ScrCursorUtils.getPictureName(ScrCursorUtils.TARGET_ENEMY));
        Assertions.assertEquals("Drag", ScrCursorUtils.getPictureName(ScrCursorUtils.DRAG));
        Assertions.assertEquals("ScrollU", ScrCursorUtils.getPictureName(CursorContext.SCROLL_UP));
        Assertions.assertEquals("ScrollDL", ScrCursorUtils.getPictureName(CursorContext.SCROLL_DOWN_LEFT));
    }

    @Test
    void of_scroll_direction_should_go_clockwise_from_up() {
        Assertions.assertSame(CursorContext.SCROLL_UP, ScrCursorUtils.ofScrollDirection(0));
        Assertions.assertSame(CursorContext.SCROLL_UP_RIGHT, ScrCursorUtils.ofScrollDirection(UP_RIGHT));
        Assertions.assertSame(CursorContext.SCROLL_UP_LEFT, ScrCursorUtils.ofScrollDirection(UP_LEFT));

        for (int direction = 0; direction < SCROLL_DIRECTIONS; direction++) {
            Assertions.assertEquals(GameCursor.SCROLL[direction], ScrCursorUtils.getPictureName(ScrCursorUtils.ofScrollDirection(direction)));
        }

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> ScrCursorUtils.ofScrollDirection(SCROLL_DIRECTIONS));
    }

    @Test
    void get_picture_name_should_return_fallback_picture_when_context_has_none() {
        CursorContext repair = CursorContext.of("repair", ScrCursorUtils.TARGET_FRIEND);
        CursorContext pan = CursorContext.of("pan", CursorContext.SCROLL_UP_LEFT);

        Assertions.assertEquals("TargG", ScrCursorUtils.getPictureName(repair));
        Assertions.assertEquals("ScrollUL", ScrCursorUtils.getPictureName(pan));
        Assertions.assertEquals("arrow", ScrCursorUtils.getPictureName(CursorContext.PLACE_INVALID));
    }
}
