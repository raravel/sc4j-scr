package org.fogofwarlabs.sc4j.scr.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.game.CursorResolver;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the cursor context of the SC:R game screen's pointer by the native rules: the arrow while a trigger pauses the game, the edge scroll
 * while the camera scrolls toward an edge, the world interface's cursor over the map view, its minimap cursor over the minimap and the arrow
 * elsewhere on the console. {@link ScrCursorUtils} names the native cursor pictures of the contexts.
 */
public final class ScrCursorResolver implements CursorResolver {
    /**
     * Tells where the pointer of the game screen is and what holds the cursor.
     */
    public interface PointerState {
        /**
         * @return {@code true} if a trigger pauses the game, {@code false} otherwise
         */
        boolean isTriggerPaused();

        /**
         * @return the edge scroll context of the edge the camera scrolls toward, or {@code null} if it scrolls toward no edge
         */
        @Nullable CursorContext findScrollContext();

        /**
         * @return {@code true} if the pointer is over the map view, {@code false} otherwise
         */
        boolean isOverMap();

        /**
         * @return {@code true} if the pointer is over the minimap, {@code false} otherwise
         */
        boolean isOverMinimap();
    }


    private final @NotNull WorldInterface world;
    private final @NotNull PointerState pointer;

    /**
     * Creates a {@link ScrCursorResolver} instance.
     *
     * @param world   the world interface whose cursors show over the map view and the minimap
     * @param pointer the state of the pointer
     */
    public ScrCursorResolver(@NotNull WorldInterface world, @NotNull PointerState pointer) {
        this.world   = world;
        this.pointer = pointer;
    }

    /**
     * Finds the cursor context of the pointer.
     *
     * @return the cursor context
     */
    @Override
    public @NotNull CursorContext findContext() {
        if (this.pointer.isTriggerPaused()) {
            return CursorContext.NORMAL;
        }

        CursorContext scroll = this.pointer.findScrollContext();

        if (scroll != null) {
            return scroll;
        }

        if (this.pointer.isOverMap()) {
            return this.world.getCursor();
        }

        return this.pointer.isOverMinimap() ? this.world.getMinimapCursor() : CursorContext.NORMAL;
    }
}
