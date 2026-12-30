package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.client.render.Vector4Uniform;
import java.util.function.IntBinaryOperator;
import java.util.function.IntUnaryOperator;

public final class DisplayColors {
    private static final ThreadLocal<DisplayColors> FRAME = new ThreadLocal<>();
    private static final int[] TEXT_CODES = {
        2, 3, 4, 5, 6, 7, -1, -1, 8, 14, 15, 16, 17, 21, 22, 23, 24, 25, 27, 28, 29, 30, -1, 31
    };

    private final IntBinaryOperator byteAt;
    private final IntUnaryOperator rgba;
    private final IntBinaryOperator filterAt;

    private DisplayColors(IntBinaryOperator byteAt, IntUnaryOperator rgba, IntBinaryOperator filterAt) {
        this.byteAt = byteAt;
        this.rgba = rgba;
        this.filterAt = filterAt;
    }

    public static void bind(IntBinaryOperator byteAt, IntUnaryOperator rgba, IntBinaryOperator filterAt) {
        FRAME.set(new DisplayColors(byteAt, rgba, filterAt));
    }

    public static void clear() {
        FRAME.remove();
    }

    public static int component(int address, int fallback) {
        DisplayColors colors = FRAME.get();
        return colors == null ? fallback : colors.byteAt.applyAsInt(address, fallback);
    }

    public static int filter(int address, int fallback) {
        DisplayColors colors = FRAME.get();
        return colors == null ? fallback : colors.filterAt.applyAsInt(address, fallback);
    }

    public static void upload(Vector4Uniform uniform, int color) {
        uniform.set((color >>> 24) / 255f, (color >>> 16 & 255) / 255f, (color >>> 8 & 255) / 255f, (color & 255) / 255f);
    }

    public static int palette(int index, int fallback) {
        DisplayColors colors = FRAME.get();
        return colors == null || index < 0 ? fallback : colors.rgba.applyAsInt(index);
    }

    public static int text(int code, int fallback) {
        if (FRAME.get() != null && code >= 2) {
            for (int row = 0; row < TEXT_CODES.length; row++) {
                if (code == TEXT_CODES[row]) {
                    return palette(component(0xDCB609 + row * 8, -1), fallback);
                }
            }
        }
        return fallback;
    }

    public static boolean hasExtraCircle(int group) {
        return (group == 5 || group == 6) && component(0xB95F43 + group * 8, -1) >= 0;
    }

    public static int misc(int entry, int fallback) {
        return palette(component(0xDCB730 + entry, -1), fallback);
    }
}
