package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

/**
 * Checks the string lookup of the map string section, its registered strings, the change tracking of its writes and its snapshot read.
 */
final class MapStringSectionTest {
    /**
     * The string count of the fixture sections.
     */
    private static final int STRING_COUNT = 2;
    /**
     * The largest string count of a {@code STRx} section that leaves no WORD string index to register.
     */
    private static final int FULL_STRING_COUNT = 0xFFFF;
    /**
     * The length of a string one byte longer than a registered string can be.
     */
    private static final int OVERLONG_STRING_LENGTH = 0x10000;
    /**
     * The offsets of two bytes of the fixture strings that a source section changes.
     */
    private static final int FIRST_CHANGED_OFFSET = 7;
    private static final int SECOND_CHANGED_OFFSET = 9;
    /**
     * The bytes of one change block of the section.
     */
    private static final int BLOCK_SIZE = 64;
    /**
     * The bytes of the large fixture section: 64 whole blocks and a last block of 5 bytes.
     */
    private static final int LARGE_SECTION_SIZE = 64 * BLOCK_SIZE + 5;
    /**
     * The offsets of bytes in four different blocks of the large fixture section, the last in its last block.
     */
    private static final int @NotNull [] LARGE_CHANGED_OFFSETS = {3, 5 * BLOCK_SIZE + 1, 30 * BLOCK_SIZE + 63, LARGE_SECTION_SIZE - 1};
    /**
     * The seed of the large fixture bytes and of the random writes.
     */
    private static final long SEED = 0x57a7_2026L;
    /**
     * The number of DWORD writes compared with byte writes, and the masks of the bytes each write may change.
     */
    private static final int DWORD_WRITE_COUNT = 2000;
    private static final int @NotNull [] DWORD_CHANGE_MASKS = {0, 0xFF, 0xFF00FF00, 0x00FF0000, -1};

    /**
     * The snapshot part of one string section ({@link MapStringSection#writeSnapshot}).
     */
    private static final class SectionPart implements SnapshotContributor {
        private final @NotNull MapStringSection section;

        private SectionPart(@NotNull MapStringSection section) {
            this.section = section;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.section.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.section.readSnapshot(reader);
        }
    }

    /**
     * Creates a {@code STR } section with the strings {@code "ab"} and {@code "c"}.
     *
     * @return the section
     */
    private static @NotNull MapStringSection createSection() {
        ByteBuffer payload = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN);

        payload.putShort((short) STRING_COUNT);
        payload.putShort((short) 6);
        payload.putShort((short) 9);
        payload.put("ab\0c\0".getBytes(StandardCharsets.US_ASCII));

        return new MapStringSection(payload.array(), false);
    }

    private static byte @NotNull [] createLargePayload(long seed) {
        byte[] payload = new byte[LARGE_SECTION_SIZE];

        new Random(seed).nextBytes(payload);
        ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).putShort(0, (short) STRING_COUNT);

        return payload;
    }

    private static void flipByte(@NotNull MapStringSection section, int offset) {
        section.writeByte(offset, section.readByte(offset) ^ 0xFF);
    }

    private static byte @NotNull [] encode(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }


    @Test
    void register_string_should_take_the_indices_after_the_string_count() {
        MapStringSection section = createSection();

        Assertions.assertEquals(STRING_COUNT + 1, section.registerString(encode("first")));
        Assertions.assertEquals(STRING_COUNT + 2, section.registerString(encode("second")));
        Assertions.assertEquals(2, section.getRegisteredStringCount());
        Assertions.assertEquals("ab", section.getString(1));
        Assertions.assertEquals("c", section.getString(2));
        Assertions.assertEquals("first", section.getString(STRING_COUNT + 1));
        Assertions.assertArrayEquals(encode("second"), section.getStringBytes(STRING_COUNT + 2));
        Assertions.assertNull(section.getStringBytes(STRING_COUNT + 3));
    }

    @Test
    void register_string_should_reject_a_nul() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> createSection().registerString(new byte[]{'a', 0, 'b'}));
    }

    @Test
    void register_string_should_reject_text_longer_than_a_word_length() {
        byte[] text = new byte[OVERLONG_STRING_LENGTH];

        Arrays.fill(text, (byte) 'a');

        Assertions.assertThrows(IllegalArgumentException.class, () -> createSection().registerString(text));
    }

    @Test
    void register_string_should_fail_when_no_word_index_is_left() {
        ByteBuffer payload = ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);

        payload.putInt(FULL_STRING_COUNT);

        MapStringSection section = new MapStringSection(payload.array(), true);

        Assertions.assertThrows(IllegalStateException.class, () -> section.registerString(encode("text")));
    }

    @Test
    void compute_registered_string_hash_should_follow_the_registrations() {
        MapStringSection first = createSection();
        MapStringSection second = createSection();
        MapStringSection other = createSection();

        first.registerString(encode("text"));
        second.registerString(encode("text"));
        other.registerString(encode("other"));

        Assertions.assertEquals(first.computeRegisteredStringHash(0), second.computeRegisteredStringHash(0));
        Assertions.assertNotEquals(first.computeRegisteredStringHash(0), other.computeRegisteredStringHash(0));
    }

    @Test
    void write_dword_should_track_changes_as_four_byte_writes_do() {
        byte[] payload = createLargePayload(SEED);
        MapStringSection byDword = new MapStringSection(payload, false);
        MapStringSection byByte = new MapStringSection(payload, false);
        Random random = new Random(SEED);

        for (int write = 0; write < DWORD_WRITE_COUNT; write++) {
            int offset = random.nextInt(LARGE_SECTION_SIZE - Integer.BYTES + 1);
            int value = byDword.readDword(offset) ^ random.nextInt() & DWORD_CHANGE_MASKS[random.nextInt(DWORD_CHANGE_MASKS.length)];
            long before = byDword.getChangeCount();

            byDword.writeDword(offset, value);

            for (int index = 0; index < Integer.BYTES; index++) {
                byByte.writeByte(offset + index, value >>> index * Byte.SIZE);
            }

            Assertions.assertEquals(byByte.getChangeCount(), byDword.getChangeCount(), "a change per byte that differs");

            for (int block = 0; block < LARGE_SECTION_SIZE; block += BLOCK_SIZE) {
                int length = Math.min(BLOCK_SIZE, LARGE_SECTION_SIZE - block);

                Assertions.assertEquals(byByte.findChangeSince(block, length, before), byDword.findChangeSince(block, length, before));
            }
        }

        Assertions.assertArrayEquals(byByte.toByteArray(), byDword.toByteArray());
    }

    @Test
    void read_snapshot_should_write_each_restored_byte_that_differs() throws IOException {
        MapStringSection source = createSection();
        MapStringSection target = createSection();

        source.writeByte(FIRST_CHANGED_OFFSET, 'x');
        source.writeByte(SECOND_CHANGED_OFFSET, 'y');

        long before = target.getChangeCount();

        SystemSnapshotScenario.copySnapshot(new SectionPart(source), new SectionPart(target));

        Assertions.assertArrayEquals(source.toByteArray(), target.toByteArray());
        Assertions.assertEquals(before + 2, target.getChangeCount(), "a change per restored byte that differs");
        Assertions.assertEquals(0, target.findChangeSince(FIRST_CHANGED_OFFSET, 1, before));

        long restored = target.getChangeCount();

        SystemSnapshotScenario.copySnapshot(new SectionPart(source), new SectionPart(target));

        Assertions.assertEquals(restored, target.getChangeCount(), "equal bytes change nothing");
        Assertions.assertEquals(-1, target.findChangeSince(0, source.toByteArray().length, restored));
    }

    @Test
    void write_snapshot_should_hold_only_the_blocks_that_differ_from_the_created_bytes() throws IOException {
        byte[] payload = createLargePayload(SEED);
        MapStringSection unchanged = new MapStringSection(payload, false);
        MapStringSection restored = new MapStringSection(payload, false);
        MapStringSection changed = new MapStringSection(payload, false);
        int unchangedSize = SystemSnapshotScenario.captureSnapshot(new SectionPart(unchanged)).length;

        flipByte(restored, LARGE_CHANGED_OFFSETS[1]);
        flipByte(restored, LARGE_CHANGED_OFFSETS[1]);
        flipByte(changed, LARGE_CHANGED_OFFSETS[1]);
        flipByte(changed, LARGE_CHANGED_OFFSETS[1] + 1);
        flipByte(changed, LARGE_CHANGED_OFFSETS[3]);

        Assertions.assertTrue(unchangedSize < LARGE_SECTION_SIZE, "an unchanged section writes no section bytes");
        Assertions.assertEquals(unchangedSize, SystemSnapshotScenario.captureSnapshot(new SectionPart(restored)).length,
                                "a block changed back to its created bytes is not written");
        Assertions.assertEquals(unchangedSize + 2 * Integer.BYTES + BLOCK_SIZE + LARGE_SECTION_SIZE % BLOCK_SIZE,
                                SystemSnapshotScenario.captureSnapshot(new SectionPart(changed)).length,
                                "each changed block writes its index and its bytes");
    }

    @Test
    void read_snapshot_should_restore_every_block_and_the_registered_strings_exactly() throws IOException {
        byte[] payload = createLargePayload(SEED);
        MapStringSection source = new MapStringSection(payload, false);
        MapStringSection target = new MapStringSection(payload, false);

        flipByte(source, LARGE_CHANGED_OFFSETS[0]);
        flipByte(source, LARGE_CHANGED_OFFSETS[3]);
        source.registerString(encode("source"));

        for (int offset : LARGE_CHANGED_OFFSETS) {
            target.writeByte(offset, target.readByte(offset) ^ 0x0F);
        }

        target.registerString(encode("target"));
        target.registerString(encode("other"));

        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(new SectionPart(source));

        SystemSnapshotScenario.restoreSnapshot(snapshot, new SectionPart(target));

        Assertions.assertArrayEquals(source.toByteArray(), target.toByteArray());
        Assertions.assertEquals(1, target.getRegisteredStringCount());
        Assertions.assertEquals(source.computeRegisteredStringHash(0), target.computeRegisteredStringHash(0));
        Assertions.assertArrayEquals(snapshot, SystemSnapshotScenario.captureSnapshot(new SectionPart(target)));

        MapStringSection created = new MapStringSection(payload, false);

        SystemSnapshotScenario.restoreSnapshot(SystemSnapshotScenario.captureSnapshot(new SectionPart(created)), new SectionPart(target));

        Assertions.assertArrayEquals(payload, target.toByteArray(), "the snapshot of an unchanged section restores the created bytes");
        Assertions.assertEquals(0, target.getRegisteredStringCount());
    }

    @Test
    void read_snapshot_should_reject_a_section_created_from_other_bytes() throws IOException {
        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(new SectionPart(new MapStringSection(createLargePayload(SEED), false)));
        MapStringSection other = new MapStringSection(createLargePayload(SEED + 1), false);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.restoreSnapshot(snapshot, new SectionPart(other)));
    }
}
