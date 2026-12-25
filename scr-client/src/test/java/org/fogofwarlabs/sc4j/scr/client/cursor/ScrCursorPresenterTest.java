package org.fogofwarlabs.sc4j.scr.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the cursor presenter of SC:R's game screen: it keeps the last context the screen's cursor step shows, the normal cursor before the first.
 */
final class ScrCursorPresenterTest {
    @Test
    void get_context_should_return_the_normal_cursor_before_the_first_show() {
        Assertions.assertSame(CursorContext.NORMAL, new ScrCursorPresenter().getContext());
    }

    @Test
    void show_should_keep_the_last_context() {
        ScrCursorPresenter presenter = new ScrCursorPresenter();

        presenter.show(ScrCursorUtils.TARGET_ENEMY, null);
        presenter.show(CursorContext.HOVER_FRIEND, null);

        Assertions.assertSame(CursorContext.HOVER_FRIEND, presenter.getContext());
    }
}
