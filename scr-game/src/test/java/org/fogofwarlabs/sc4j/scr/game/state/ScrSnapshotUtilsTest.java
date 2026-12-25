package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that a byte array the snapshot may hold is read into the array the game shares while it keeps its length.
 */
final class ScrSnapshotUtilsTest {
    private static final byte @NotNull [] WRITTEN_BYTES = {1, 2, 3};

    /**
     * A part whose state is one byte array that may be missing.
     */
    private static final class BytesPart implements SnapshotContributor {
        private byte @Nullable [] values;

        private BytesPart(byte @Nullable [] values) {
            this.values = values;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            if (writer.writePresence(this.values)) {
                writer.writeBytes(this.values);
            }
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.values = ScrSnapshotUtils.readByteArray(reader, this.values);
        }
    }

    @Test
    void read_byte_array_should_fill_the_current_array_when_the_lengths_match() throws IOException {
        byte[] current = new byte[WRITTEN_BYTES.length];
        BytesPart target = new BytesPart(current);

        SystemSnapshotScenario.copySnapshot(new BytesPart(WRITTEN_BYTES.clone()), target);

        Assertions.assertSame(current, target.values);
        Assertions.assertArrayEquals(WRITTEN_BYTES, current);
    }

    @Test
    void read_byte_array_should_create_an_array_when_the_lengths_differ() throws IOException {
        byte[] current = new byte[WRITTEN_BYTES.length + 1];
        BytesPart target = new BytesPart(current);

        SystemSnapshotScenario.copySnapshot(new BytesPart(WRITTEN_BYTES.clone()), target);

        Assertions.assertNotSame(current, target.values);
        Assertions.assertArrayEquals(WRITTEN_BYTES, target.values);
        Assertions.assertArrayEquals(new byte[WRITTEN_BYTES.length + 1], current);
    }

    @Test
    void read_byte_array_should_return_null_when_the_snapshot_holds_no_array() throws IOException {
        BytesPart target = new BytesPart(new byte[WRITTEN_BYTES.length]);

        SystemSnapshotScenario.copySnapshot(new BytesPart(null), target);

        Assertions.assertNull(target.values);
    }
}
