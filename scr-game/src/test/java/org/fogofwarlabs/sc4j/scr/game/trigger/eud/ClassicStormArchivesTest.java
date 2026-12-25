package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Tests that the Storm archive list of two machines that load one map from different paths has the same state hash.
 */
final class ClassicStormArchivesTest {
    private static final int FIRST_BASE = 0x1A000000;

    /**
     * The embedded archives and their chunk parts: header, block table and hash table.
     */
    private static final int EMBEDDED_ARCHIVES = 4;
    private static final int PART_HEADER = 1;
    private static final int PART_BLOCK_TABLE = 2;
    private static final int PART_HASH_TABLE = 3;
    private static final int ARCHIVE_PARTS = 3;
    /**
     * The tag byte and the length DWORD before the bytes of a chunk.
     */
    private static final int CHUNK_PREFIX_SIZE = 1 + Integer.BYTES;

    /**
     * The map file: an MPQ header followed by a hash table and a block table of one entry each.
     */
    private static final int MPQ_MAGIC = 0x1A51504D;
    private static final int HEADER_SIZE = 0x20;
    private static final int TABLE_ENTRY_SIZE = 16;
    private static final int TABLE_COUNT = 2;
    private static final int SECTOR_SHIFT = 3;
    private static final int SECTOR_SHIFT_FIELD = 0x0E;
    private static final int HASH_TABLE_FIELD = 0x10;
    private static final int BLOCK_TABLE_FIELD = 0x14;
    private static final int HASH_COUNT_FIELD = 0x18;
    private static final int BLOCK_COUNT_FIELD = 0x1C;

    /**
     * The offsets in a list node of its archive object and, in the object, of the sector size after the path buffer.
     */
    private static final int NODE_OBJECT = 8;
    private static final int OBJECT_SECTOR_SIZE = 0x118;

    private static final byte @NotNull [] FIRST_PATH = "C:/First/maps/Map.scx".getBytes(StandardCharsets.UTF_8);
    private static final byte @NotNull [] SECOND_PATH = "D:/Second/userdata/maps/Download/Map.scx".getBytes(StandardCharsets.UTF_8);
    private static final int WRITTEN_VALUE = 0x11223344;

    private static byte @NotNull [] createEmbeddedArchives() {
        int archiveSize = ARCHIVE_PARTS * CHUNK_PREFIX_SIZE + HEADER_SIZE + TABLE_COUNT * TABLE_ENTRY_SIZE;
        ByteBuffer records = ByteBuffer.allocate(EMBEDDED_ARCHIVES * archiveSize).order(ByteOrder.LITTLE_ENDIAN);

        for (int archive = 0; archive < EMBEDDED_ARCHIVES; archive++) {
            records.put((byte) PART_HEADER).putInt(HEADER_SIZE).put(new byte[HEADER_SIZE]);
            records.put((byte) PART_BLOCK_TABLE).putInt(TABLE_ENTRY_SIZE).put(new byte[TABLE_ENTRY_SIZE]);
            records.put((byte) PART_HASH_TABLE).putInt(TABLE_ENTRY_SIZE).put(new byte[TABLE_ENTRY_SIZE]);
        }

        return records.array();
    }

    private static byte @NotNull [] createMapArchive() {
        ByteBuffer file = ByteBuffer.allocate(HEADER_SIZE + TABLE_COUNT * TABLE_ENTRY_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        file.putInt(MPQ_MAGIC).putInt(HEADER_SIZE);
        file.putShort(SECTOR_SHIFT_FIELD, (short) SECTOR_SHIFT);
        file.putInt(HASH_TABLE_FIELD, HEADER_SIZE).putInt(BLOCK_TABLE_FIELD, HEADER_SIZE + TABLE_ENTRY_SIZE);
        file.putInt(HASH_COUNT_FIELD, 1).putInt(BLOCK_COUNT_FIELD, 1);

        return file.array();
    }

    private static @NotNull ClassicAddressSpace createSpace(byte @NotNull [] mapPath) {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.addAll(ClassicStormArchives.create(createEmbeddedArchives(), mapPath, createMapArchive(), FIRST_BASE));

        return space;
    }

    @Test
    void create_should_keep_the_map_path_out_of_the_shared_state_hash() {
        ClassicAddressSpace first = createSpace(FIRST_PATH);
        ClassicAddressSpace second = createSpace(SECOND_PATH);
        int mapNode = first.readDword(ClassicStormArchives.HEAD_BASE + Integer.BYTES);

        Assertions.assertEquals(mapNode, second.readDword(ClassicStormArchives.HEAD_BASE + Integer.BYTES), "both lists have the same layout");
        Assertions.assertNotEquals(first.readDword(mapNode + NODE_OBJECT), second.readDword(mapNode + NODE_OBJECT), "the nodes hold their paths");
        Assertions.assertEquals(first.computeStateHash(0), second.computeStateHash(0));
        Assertions.assertNotEquals(first.computeMachineStateHash(0), second.computeMachineStateHash(0), "the machine state hash holds the path");

        first.writeDword(mapNode + NODE_OBJECT + OBJECT_SECTOR_SIZE, WRITTEN_VALUE);

        Assertions.assertNotEquals(first.computeStateHash(0), second.computeStateHash(0), "the bytes after the path stay in the state hash");
    }
}
