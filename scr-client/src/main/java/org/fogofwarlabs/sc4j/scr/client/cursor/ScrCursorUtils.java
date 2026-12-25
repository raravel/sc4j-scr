package org.fogofwarlabs.sc4j.scr.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Names the cursor contexts of the SC:R game screen and the native cursor picture of each: the engine contexts for the arrow, the magnifiers
 * over own, neutral and enemy units, the target without unit and the edge scrolls, and SC:R's own contexts for the selection box and the
 * targets over own, neutral and enemy units.
 */
public final class ScrCursorUtils {
    /**
     * Drawing a selection box ({@code Drag.grp}).
     */
    public static final @NotNull CursorContext DRAG = CursorContext.of("drag", CursorContext.NORMAL);
    /**
     * Targeting an own or allied unit ({@code TargG.grp}).
     */
    public static final @NotNull CursorContext TARGET_FRIEND = CursorContext.of("target-friend", CursorContext.TARGET);
    /**
     * Targeting a neutral unit, and the minimap while targeting ({@code TargY.grp}).
     */
    public static final @NotNull CursorContext TARGET_NEUTRAL = CursorContext.of("target-neutral", CursorContext.TARGET);
    /**
     * Targeting an enemy unit ({@code TargR.grp}).
     */
    public static final @NotNull CursorContext TARGET_ENEMY = CursorContext.of("target-enemy", CursorContext.TARGET);

    /**
     * The edge scroll contexts by native direction: up, then clockwise ({@link GameCursor#SCROLL}).
     */
    private static final @NotNull List<@NotNull CursorContext> SCROLLS = List.of(CursorContext.SCROLL_UP, CursorContext.SCROLL_UP_RIGHT,
                                                                                 CursorContext.SCROLL_RIGHT, CursorContext.SCROLL_DOWN_RIGHT,
                                                                                 CursorContext.SCROLL_DOWN, CursorContext.SCROLL_DOWN_LEFT,
                                                                                 CursorContext.SCROLL_LEFT, CursorContext.SCROLL_UP_LEFT);
    /**
     * The native cursor pictures of the contexts: the arrow, magnifier, target and drag pictures and the edge scroll pictures.
     */
    private static final @NotNull Map<@NotNull CursorContext, @NotNull String> PICTURES;

    static {
        Map<CursorContext, String> pictures = new HashMap<>(Map.of(CursorContext.NORMAL, GameCursor.ARROW,
                                                                   CursorContext.HOVER_FRIEND, "MagG",
                                                                   CursorContext.HOVER_NEUTRAL, "MagY",
                                                                   CursorContext.HOVER_ENEMY, "MagR",
                                                                   CursorContext.TARGET, "TargN",
                                                                   TARGET_FRIEND, "TargG",
                                                                   TARGET_NEUTRAL, "TargY",
                                                                   TARGET_ENEMY, "TargR",
                                                                   DRAG, "Drag"));

        for (int direction = 0; direction < SCROLLS.size(); direction++) {
            pictures.put(SCROLLS.get(direction), GameCursor.SCROLL[direction]);
        }

        PICTURES = Map.copyOf(pictures);
    }

    /**
     * Returns the edge scroll context of a native scroll direction.
     *
     * @param direction the direction: {@code 0} up, then clockwise to {@code 7} up-left
     * @return the edge scroll context
     * @throws IndexOutOfBoundsException if the direction is outside {@code 0} to {@code 7}
     */
    public static @NotNull CursorContext ofScrollDirection(int direction) {
        return SCROLLS.get(direction);
    }

    /**
     * Returns the native cursor picture of a context: its own, else the picture of its nearest fallback that has one.
     *
     * @param context the cursor context
     * @return the picture name, for example {@code arrow} or {@code ScrollUR}
     */
    public static @NotNull String getPictureName(@NotNull CursorContext context) {
        for (CursorContext shown = context; shown != null; shown = shown.getFallback()) {
            String picture = PICTURES.get(shown);

            if (picture != null) {
                return picture;
            }
        }

        return GameCursor.ARROW;
    }


    private ScrCursorUtils() {
    }
}
