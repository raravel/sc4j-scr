package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.IntPredicate;

/**
 * Writes and reads the sparse state of EUD regions in state snapshots: the shadows whose flags are set and the nonzero values of zero-initialized
 * storage, each as their indices followed by their values. The same values enter the state hash of a region
 * ({@link ClassicRegion#computeStateHash}).
 */
public final class ClassicSnapshotUtils {
    /**
     * The multiplier that combines state values into a hash.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Writes the shadows whose flags are set: their indices, then their values.
     *
     * @param writer the writer of the snapshot
     * @param values the shadow values, read only where the flag is set
     * @param set    the flags of the shadows, as long as the values
     */
    public static void writeShadows(@NotNull StateSnapshotWriter writer, int @NotNull [] values, boolean @NotNull [] set) {
        writeSelected(writer, values, index -> set[index]);
    }

    /**
     * Reads the shadows written by {@link #writeShadows} back: every other flag is cleared and its value zeroed.
     *
     * @param reader the reader of the snapshot
     * @param values receives the shadow values
     * @param set    receives the flags of the shadows, as long as the values
     * @throws IOException if the snapshot ends early or holds an index out of order or outside the shadows
     */
    public static void readShadows(@NotNull StateSnapshotReader reader, int @NotNull [] values, boolean @NotNull [] set) throws IOException {
        int[] indices = readSelected(reader, values);

        Arrays.fill(set, false);

        for (int index : indices) {
            set[index] = true;
        }
    }

    /**
     * Writes the nonzero values of zero-initialized storage: their indices, then the values.
     *
     * @param writer the writer of the snapshot
     * @param values the storage
     */
    public static void writeNonZero(@NotNull StateSnapshotWriter writer, int @NotNull [] values) {
        writeSelected(writer, values, index -> values[index] != 0);
    }

    /**
     * Writes the nonzero bytes of zero-initialized storage: their indices, then the bytes.
     *
     * @param writer the writer of the snapshot
     * @param values the storage
     */
    public static void writeNonZero(@NotNull StateSnapshotWriter writer, byte @NotNull [] values) {
        int count = 0;

        for (byte value : values) {
            if (value != 0) {
                count++;
            }
        }

        int[] indices = new int[count];
        byte[] written = new byte[count];
        int position = 0;

        for (int index = 0; index < values.length; index++) {
            if (values[index] != 0) {
                indices[position] = index;
                written[position] = values[index];
                position++;
            }
        }

        writer.writeInts(indices);
        writer.writeBytes(written);
    }

    /**
     * Reads the values written by {@link #writeNonZero(StateSnapshotWriter, int[])} back: every other value becomes zero.
     *
     * @param reader the reader of the snapshot
     * @param values receives the storage
     * @throws IOException if the snapshot ends early or holds an index out of order or outside the storage
     */
    public static void readNonZero(@NotNull StateSnapshotReader reader, int @NotNull [] values) throws IOException {
        readSelected(reader, values);
    }

    /**
     * Reads the bytes written by {@link #writeNonZero(StateSnapshotWriter, byte[])} back: every other byte becomes zero.
     *
     * @param reader the reader of the snapshot
     * @param values receives the storage
     * @throws IOException if the snapshot ends early or holds an index out of order or outside the storage
     */
    public static void readNonZero(@NotNull StateSnapshotReader reader, byte @NotNull [] values) throws IOException {
        int[] indices = readIndices(reader, values.length);
        byte[] restored = new byte[indices.length];

        reader.readBytes(restored);

        Arrays.fill(values, (byte) 0);

        for (int position = 0; position < indices.length; position++) {
            values[indices[position]] = restored[position];
        }
    }

    /**
     * Adds the shadows whose flags are set, as {@link #writeShadows} writes them, to a diagnostic hash: the index and value of each, then their
     * count.
     *
     * @param hash   the hash so far
     * @param values the shadow values, read only where the flag is set
     * @param set    the flags of the shadows, as long as the values
     * @return the hash with the set shadows mixed in
     */
    public static int computeShadowsHash(int hash, int @NotNull [] values, boolean @NotNull [] set) {
        int count = 0;

        for (int index = 0; index < set.length; index++) {
            if (set[index]) {
                hash = HASH_MULTIPLIER * hash + index;
                hash = HASH_MULTIPLIER * hash + values[index];
                count++;
            }
        }

        return HASH_MULTIPLIER * hash + count;
    }

    /**
     * Adds the nonzero values of zero-initialized storage, as {@link #writeNonZero(StateSnapshotWriter, int[])} writes them, to a diagnostic hash:
     * the index and value of each, then their count.
     *
     * @param hash   the hash so far
     * @param values the storage
     * @return the hash with the nonzero values mixed in
     */
    public static int computeNonZeroHash(int hash, int @NotNull [] values) {
        int count = 0;

        for (int index = 0; index < values.length; index++) {
            if (values[index] != 0) {
                hash = HASH_MULTIPLIER * hash + index;
                hash = HASH_MULTIPLIER * hash + values[index];
                count++;
            }
        }

        return HASH_MULTIPLIER * hash + count;
    }

    /**
     * Adds the nonzero bytes of zero-initialized storage, as {@link #writeNonZero(StateSnapshotWriter, byte[])} writes them, to a diagnostic hash:
     * the index and byte of each, then their count.
     *
     * @param hash   the hash so far
     * @param values the storage
     * @return the hash with the nonzero bytes mixed in
     */
    public static int computeNonZeroHash(int hash, byte @NotNull [] values) {
        int count = 0;

        for (int index = 0; index < values.length; index++) {
            if (values[index] != 0) {
                hash = HASH_MULTIPLIER * hash + index;
                hash = HASH_MULTIPLIER * hash + values[index];
                count++;
            }
        }

        return HASH_MULTIPLIER * hash + count;
    }

    /**
     * Writes the selected values: their indices, then the values.
     *
     * @param writer   the writer of the snapshot
     * @param values   the values
     * @param selected tells whether the value at an index is written
     */
    private static void writeSelected(@NotNull StateSnapshotWriter writer, int @NotNull [] values, @NotNull IntPredicate selected) {
        int count = 0;

        for (int index = 0; index < values.length; index++) {
            if (selected.test(index)) {
                count++;
            }
        }

        int[] indices = new int[count];
        int[] written = new int[count];
        int position = 0;

        for (int index = 0; index < values.length; index++) {
            if (selected.test(index)) {
                indices[position] = index;
                written[position] = values[index];
                position++;
            }
        }

        writer.writeInts(indices);
        writer.writeInts(written);
    }

    /**
     * Reads the values written by {@link #writeSelected} back: every other value becomes zero.
     *
     * @param reader the reader of the snapshot
     * @param values receives the values
     * @return the indices of the read values
     * @throws IOException if the snapshot ends early or holds an index out of order or outside the values
     */
    private static int @NotNull [] readSelected(@NotNull StateSnapshotReader reader, int @NotNull [] values) throws IOException {
        int[] indices = readIndices(reader, values.length);
        int[] restored = new int[indices.length];

        reader.readInts(restored);

        Arrays.fill(values, 0);

        for (int position = 0; position < indices.length; position++) {
            values[indices[position]] = restored[position];
        }

        return indices;
    }

    /**
     * Reads the indices of sparse values and checks that they increase and lie inside the storage.
     *
     * @param reader the reader of the snapshot
     * @param length the length of the storage
     * @return the indices
     * @throws IOException if the snapshot ends early or holds an index out of order or outside the storage
     */
    private static int @NotNull [] readIndices(@NotNull StateSnapshotReader reader, int length) throws IOException {
        int[] indices = reader.readIntArray();
        int previous = -1;

        for (int index : indices) {
            if (index <= previous || index >= length) {
                throw Exceptions.newIOException("Invalid EUD storage index {0} of {1} values in the state snapshot.", index, length);
            }

            previous = index;
        }

        return indices;
    }


    private ClassicSnapshotUtils() {
    }
}
