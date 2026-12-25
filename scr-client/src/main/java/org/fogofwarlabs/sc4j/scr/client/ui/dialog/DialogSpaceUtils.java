package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.ui.ScaledUiSpace;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places the spaces of the native dialogs on the client's layer stack ({@link ScaledUiSpace}): a screen shows its dialogs in interface units
 * that its {@link InterfaceTransform} maps to framebuffer pixels, the client's input works in framebuffer pixels, and the stack routes the pointer
 * in the logical units of the client's surface.
 */
public final class DialogSpaceUtils {
    /**
     * Places a space of dialogs where an interface transform shows its interface units: the space's origin is the transform's origin and one
     * unit of the space covers the transform's scale, both converted from framebuffer pixels to the surface's logical units. A point of the
     * surface then maps to the interface unit that the transform gives its framebuffer pixel.
     *
     * @param space     the space of the dialogs
     * @param transform the transform of the screen that shows the dialogs
     * @param surface   the client's surface, or {@code null} before the first frame (the logical units are framebuffer pixels)
     */
    public static void place(@NotNull ScaledUiSpace space, @NotNull InterfaceTransform transform, @Nullable UiSurface surface) {
        float left = transform.toScreenX(0);
        float top = transform.toScreenY(0);
        float scale = transform.getScale();

        if (surface == null || surface.isPixelExact()) {
            space.setPlacement(left, top, scale, scale);

            return;
        }

        space.setPlacement(surface.toLogicalX(left), surface.toLogicalY(top), scale / surface.getPixelScaleX(), scale / surface.getPixelScaleY());
    }

    /**
     * Converts a framebuffer x of the client's input to the logical units of the client's surface, which the layer stack routes in.
     *
     * @param x       the framebuffer x
     * @param surface the client's surface, or {@code null} before the first frame (the logical units are framebuffer pixels)
     * @return the x on the surface
     */
    public static float toSurfaceX(float x, @Nullable UiSurface surface) {
        return surface == null || surface.isPixelExact() ? x : surface.toLogicalX(x);
    }

    /**
     * Converts a framebuffer y of the client's input to the logical units of the client's surface, which the layer stack routes in.
     *
     * @param y       the framebuffer y
     * @param surface the client's surface, or {@code null} before the first frame (the logical units are framebuffer pixels)
     * @return the y on the surface
     */
    public static float toSurfaceY(float y, @Nullable UiSurface surface) {
        return surface == null || surface.isPixelExact() ? y : surface.toLogicalY(y);
    }


    private DialogSpaceUtils() {
    }
}
