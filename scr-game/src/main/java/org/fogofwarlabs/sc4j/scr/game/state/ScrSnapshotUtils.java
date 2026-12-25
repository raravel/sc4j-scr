package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Writes and reads the values of the SC:R state snapshot sides that the engine snapshot encoding has no form of its own for: a byte array that
 * the snapshot may hold, read into the array the game shares, and units as their one-based slots.
 */
public final class ScrSnapshotUtils {
    /**
     * Reads a byte array that the snapshot may hold, written as its presence ({@link StateSnapshotWriter#writePresence}) and then its bytes
     * ({@link StateSnapshotWriter#writeBytes}), into the current array if it has the written length; every holder of the array then sees the
     * read bytes.
     *
     * @param reader  the reader of the snapshot
     * @param current the current array, or {@code null} for none
     * @return the current array with the read bytes, a created array if the lengths differ, or {@code null} if none was written
     * @throws IOException if the snapshot ends or holds an invalid presence or an array length that is negative or longer than the bytes left
     */
    public static byte @Nullable [] readByteArray(@NotNull StateSnapshotReader reader, byte @Nullable [] current) throws IOException {
        if (!reader.readBoolean()) {
            return null;
        }

        byte[] values = reader.readByteArray();

        if (current == null || current.length != values.length) {
            return values;
        }

        System.arraycopy(values, 0, current, 0, values.length);

        return current;
    }

    /**
     * Writes a unit as its one-based slot.
     *
     * @param writer the writer of the snapshot
     * @param unit   the unit, or {@code null} for none
     */
    public static void writeUnit(@NotNull StateSnapshotWriter writer, @Nullable Unit unit) {
        writer.writeInt(unit == null ? 0 : unit.getIndex());
    }

    /**
     * Reads a unit written by {@link #writeUnit}: the unit of the slot in a unit pool.
     *
     * @param reader the reader of the snapshot
     * @param units  the unit pool of the game, or {@code null} if the game has none
     * @return the unit, or {@code null} if none was written
     * @throws IOException if the snapshot ends or the slot is not a slot of the unit pool
     */
    public static @Nullable Unit readUnit(@NotNull StateSnapshotReader reader, @Nullable UnitPool units) throws IOException {
        int index = reader.readInt();

        if (index == 0) {
            return null;
        }

        if (units == null || index < 1 || index > units.getCapacity()) {
            throw Exceptions.newIOException("The state snapshot names the unit slot {0}, which the game does not have.", index);
        }

        return units.getUnit(index);
    }

    private ScrSnapshotUtils() {
    }
}
