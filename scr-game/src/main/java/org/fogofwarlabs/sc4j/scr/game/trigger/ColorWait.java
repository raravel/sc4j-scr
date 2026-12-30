package org.fogofwarlabs.sc4j.scr.game.trigger;

import java.io.IOException;
import java.util.TreeMap;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;

/** Local 32-bit SC:R display tables addressed through Wait's current-player operand. */
public final class ColorWait {
    public static final int PALETTE = 0xBA9068;
    public static final int TEXT = 0xDCB608;
    public static final int MISC = 0xDCB730;
    public static final int CIRCLE = 0xB95F40;
    public static final int WIRE = 0xDB20B8;
    public static final int TINT = 0xB308A8;
    public static final int DRAG = 0xB3CA58;
    public static final int SHADOW = 0xB3CA68;
    public static final int SCREEN = 0xB3CA88;
    private static final int WAIT = 0xDB8714;
    // Start and DWORD count, including the flag-clear and recovery walks in scr_colors v4.
    private static final int[] RANGES = {
        PALETTE, 256, TEXT, 48, MISC, 8, CIRCLE, 1, CIRCLE + 8, 1, CIRCLE + 16, 1,
        CIRCLE + 40, 1, CIRCLE + 48, 1, WIRE, 6, WIRE + 104, 3, WIRE + 156, 10,
        TINT, 34, DRAG, 4, SHADOW, 4, SCREEN, 4,
        0xDB8754, 1, 0xDB8838, 1, 0xDB8BC4, 2, 0xDB99F8, 6, 0xDBD2C8, 13, 0xDBD310, 3,
        0xD8FF20, 10, 0xD16770, 35, 0xD9648C, 1, 0xD2FD14, 4, 0xD90B3C, 2,
        0xD197DC, 5
    };

    private final TreeMap<Integer, Integer> values = new TreeMap<>();

    static boolean accepts(int player) {
        long address = WAIT + 4L * player;
        for (int i = 0; i < RANGES.length; i += 2) {
            if (address >= RANGES[i] && address < RANGES[i] + 4 * RANGES[i + 1]) {
                return true;
            }
        }
        return false;
    }

    void write(int player, int value) {
        this.values.put(WAIT + 4 * player, value);
    }

    int read(int player) {
        return this.values.getOrDefault(WAIT + 4 * player, 0);
    }

    public boolean isEmpty() {
        return this.values.isEmpty();
    }

    public int component(int address, int fallback) {
        Integer word = this.values.get(address & ~3);
        return word == null ? fallback : word >>> ((address & 3) * 8) & 255;
    }

    public int palette(int index, int fallback) {
        return this.values.getOrDefault(PALETTE + 4 * index, fallback);
    }

    public int rgba(int index, int fallback) {
        Integer color = this.values.get(PALETTE + 4 * index);
        return color == null ? fallback : Integer.reverseBytes(color & 0xFFFFFF) | 255;
    }

    public int filter(int base, int fallback) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            Integer bits = this.values.get(base + i * 4);
            int channel = bits == null ? (fallback >>> (24 - 8 * i)) & 255
                    : Math.clamp(Math.round(Float.intBitsToFloat(bits) * 255), 0, 255);
            result = result << 8 | channel;
        }
        return result;
    }

    void save(StateSnapshotWriter writer) {
        writer.writeInt(this.values.size());
        this.values.forEach((address, value) -> {
            writer.writeInt(address);
            writer.writeInt(value);
        });
    }

    void restore(StateSnapshotReader reader) throws IOException {
        this.values.clear();
        int size = reader.readInt();
        for (int i = 0; i < size; i++) {
            int address = reader.readInt();
            if ((address & 3) != 0 || !accepts((address - WAIT) / 4)) {
                throw new IOException("Invalid display table address");
            }
            this.values.put(address, reader.readInt());
        }
    }
}
