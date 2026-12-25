package org.fogofwarlabs.sc4j.scr.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorPresenter;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Presents the cursor of SC:R's game screen: keeps the cursor context the screen's cursor step shows
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#updateCursor}), whose native picture the client places as the animated cursor
 * sheet ({@link GameCursor}) at the frame's scene time. The order type is not kept: SC:R's contexts carry the target colors
 * ({@link ScrCursorUtils}).
 */
public final class ScrCursorPresenter implements CursorPresenter {
    private @NotNull CursorContext context;

    /**
     * Creates a {@link ScrCursorPresenter} instance that shows the normal cursor.
     */
    public ScrCursorPresenter() {
        this.context = CursorContext.NORMAL;
    }

    /**
     * @return the cursor context the presenter shows: the last one it was told, {@link CursorContext#NORMAL} before the first
     */
    public @NotNull CursorContext getContext() {
        return this.context;
    }


    /**
     * Shows the cursor of a context.
     *
     * @param context   the cursor context of the pointer
     * @param orderType the order type of the waiting targeted action, or {@code null} for none
     */
    @Override
    public void show(@NotNull CursorContext context, @Nullable OrderType orderType) {
        this.context = context;
    }
}
