package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the map string section the loader keeps ({@code STR } or {@code STRx}) as mutable bytes.
 * <p>
 * Trigger text resolves through it, and the EUD emulation serves it as one region (the pointee of the classic string pointer), so a write through the
 * emulation changes the text later actions show.
 * <p>
 * It also holds registered strings ({@link #registerString}): strings outside the section bytes under string indices the map does not use, which
 * every lookup ({@link #getStringBytes}) resolves as map strings.
 * <p>
 * A snapshot holds the section bytes as the blocks that differ from the bytes the section was created with, next to the SHA-256 digest of
 * those bytes ({@link DigestUtils#sha256}), which the reader checks against the bytes its own section was created with. The section keeps a
 * copy of those bytes and their digest from its creation on.
 */
public final class MapStringSection {
    /**
     * The size of the string count and of an offset entry of a {@code STR } section (WORDs).
     */
    private static final int ENTRY_SIZE = 2;
    /**
     * The size of the string count and of an offset entry of a {@code STRx} section (DWORDs).
     */
    private static final int EXTENDED_ENTRY_SIZE = 4;
    /**
     * The index of the first string; string indices are one-based.
     */
    private static final int FIRST_STRING_INDEX = 1;
    /**
     * The last string index a registered string can take, the largest WORD, which every trigger string field holds.
     */
    private static final int LAST_REGISTERED_INDEX = 0xFFFF;
    /**
     * The most bytes a registered string can hold, the largest WORD.
     */
    private static final int MAXIMUM_REGISTERED_LENGTH = 0xFFFF;
    /**
     * The multiplier that combines the registered strings in {@link #computeRegisteredStringHash(int)}.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The log2 of the byte span that shares one change stamp.
     */
    private static final int CHANGE_BLOCK_SHIFT = 6;
    /**
     * The log2 of the byte span that shares one coarse change stamp, checked before its blocks.
     */
    private static final int CHANGE_GROUP_SHIFT = 10;
    /**
     * The byte span that shares one change stamp.
     */
    private static final int CHANGE_BLOCK_SIZE = 1 << CHANGE_BLOCK_SHIFT;
    /**
     * The log2 of the blocks in one group.
     */
    private static final int GROUP_BLOCK_SHIFT = CHANGE_GROUP_SHIFT - CHANGE_BLOCK_SHIFT;
    /**
     * The block index that stands for no block: the result of a block search that finds none ({@link #findStampedBlock},
     * {@link #findChangedBlock}), and the block before the first one.
     */
    private static final int NO_BLOCK = -1;
    /**
     * The mask of one unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The low seven bits of each byte of a DWORD.
     */
    private static final int BYTE_LOW_BITS = 0x7F7F7F7F;
    /**
     * The high bit of each byte of a DWORD.
     */
    private static final int BYTE_HIGH_BITS = 0x80808080;
    /**
     * Little-endian DWORD access to {@link #bytes} at any offset.
     */
    private static final @NotNull VarHandle DWORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    private final byte @NotNull [] bytes;
    private final boolean extended;

    /**
     * The number of byte writes that changed a byte so far; such a write stamps its block and group with the new count.
     */
    private long changeCount;
    /**
     * The change count of the last change in each block, {@code 0} for a block never changed.
     */
    private final long @NotNull [] blockChangeCounts;
    /**
     * The change count of the last change in each group of blocks.
     */
    private final long @NotNull [] groupChangeCounts;

    /**
     * The string index of the first registered string, {@code 0} before the first registration.
     */
    private int firstRegisteredIndex;
    /**
     * The registered strings in index order from {@link #firstRegisteredIndex}.
     */
    private final @NotNull List<byte[]> registeredStrings;

    /**
     * A copy of the bytes the section was created with.
     */
    private final byte @NotNull [] initialBytes;
    /**
     * The SHA-256 digest of the bytes the section was created with.
     */
    private final byte @NotNull [] initialDigest;

    /**
     * Receives the bytes of one block of a snapshot while the block is restored.
     */
    private final byte @NotNull [] restoredBlock;

    /**
     * Creates a {@link MapStringSection} instance with a copy of a section payload, no changes and no registered strings. Keeps a second copy
     * of the payload and its SHA-256 digest for the snapshots.
     *
     * @param payload  the section payload, copied
     * @param extended whether the section is {@code STRx} (DWORD count and offsets)
     */
    public MapStringSection(byte @NotNull [] payload, boolean extended) {
        this.bytes    = payload.clone();
        this.extended = extended;

        this.changeCount       = 0;
        this.blockChangeCounts = new long[(this.bytes.length >>> CHANGE_BLOCK_SHIFT) + 1];
        this.groupChangeCounts = new long[(this.bytes.length >>> CHANGE_GROUP_SHIFT) + 1];

        this.firstRegisteredIndex = 0;
        this.registeredStrings    = new ArrayList<>();

        this.initialBytes  = payload.clone();
        this.initialDigest = DigestUtils.sha256(payload);

        this.restoredBlock = new byte[CHANGE_BLOCK_SIZE];
    }

    /**
     * @return {@code true} if the section is {@code STRx} (DWORD count and offsets), {@code false} otherwise
     */
    public boolean isExtended() {
        return this.extended;
    }

    /**
     * @return the section size in bytes
     */
    public int getSize() {
        return this.bytes.length;
    }

    /**
     * Returns the array that holds the section bytes, not a copy, for the EUD emulation, which reads the bytes in place.
     * <p>
     * Callers must not write to the array: every change goes through {@link #writeByte} or {@link #writeDword}, which track it
     * ({@link #getChangeCount()}, {@link #findChangeSince}), and the snapshots hold only the tracked changes.
     *
     * @return the array that holds the section bytes, which callers only read
     */
    @ApiStatus.Internal
    public byte @NotNull [] getBackingBytes() {
        return this.bytes;
    }

    /**
     * @return the number of byte writes that changed a byte so far, which only grows
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * @return the number of registered strings ({@link #registerString})
     */
    public int getRegisteredStringCount() {
        return this.registeredStrings.size();
    }

    /**
     * Resolves a string: a registered string ({@link #registerString}) answers its index; otherwise the loader's lookup finds no string for a section
     * shorter than one entry, an index below {@code 1} or past the count, an offset entry past the section or an offset at or past the section
     * size, and else the bytes up to the first NUL.
     *
     * @param stringIndex the one-based string index
     * @return the string bytes, or {@code null} when the lookup finds no string
     */
    public byte @Nullable [] getStringBytes(int stringIndex) {
        int registered = stringIndex - this.firstRegisteredIndex;

        if (this.firstRegisteredIndex != 0 && registered >= 0 && registered < this.registeredStrings.size()) {
            return this.registeredStrings.get(registered).clone();
        }

        int entrySize = this.extended ? EXTENDED_ENTRY_SIZE : ENTRY_SIZE;

        if (this.bytes.length < entrySize || stringIndex < FIRST_STRING_INDEX) {
            return null;
        }

        long count = this.readStringCount();
        long entryOffset = (long) stringIndex * entrySize;

        if (stringIndex > count || entryOffset + entrySize > this.bytes.length) {
            return null;
        }

        long start = this.extended ? LittleEndianUtils.readUnsigned32(this.bytes, (int) entryOffset)
                                   : LittleEndianUtils.readUnsigned16(this.bytes, (int) entryOffset);

        if (start >= this.bytes.length) {
            return null;
        }

        int end = (int) start;

        while (end < this.bytes.length && this.bytes[end] != 0) {
            end++;
        }

        byte[] result = new byte[end - (int) start];

        System.arraycopy(this.bytes, (int) start, result, 0, result.length);

        return result;
    }

    /**
     * @param stringIndex the one-based string index
     * @return the decoded string, empty when the lookup finds no string
     */
    public @NotNull String getString(int stringIndex) {
        byte[] text = this.getStringBytes(stringIndex);

        return text == null ? "" : LegacyTextUtils.decode(text, 0, text.length);
    }

    /**
     * Registers a string under the next string index the map does not use: the first registration takes the index after the section's string
     * count, every later one the index after the previous registration. Every lookup ({@link #getStringBytes}) then resolves the index to the
     * string, so trigger text, sound paths, mission objectives and leaderboard labels can name it.
     * <p>
     * The same registrations in the same order give the same indices. Registered strings are simulation state, which
     * {@link #computeRegisteredStringHash} hashes; they are not part of the section bytes, which the EUD emulation and saved games hold.
     *
     * @param text the string bytes, without a NUL
     * @return the string index assigned to the string, at most {@code 65535}
     * @throws IllegalArgumentException if the text holds a NUL or more than {@code 65535} bytes
     * @throws IllegalStateException    if no string index up to {@code 65535} is left
     */
    public int registerString(byte @NotNull [] text) {
        if (text.length > MAXIMUM_REGISTERED_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A registered string holds more than {0} bytes.", MAXIMUM_REGISTERED_LENGTH);
        }

        for (byte value : text) {
            if (value == 0) {
                throw Exceptions.newIllegalArgumentException("A registered string holds no NUL.");
            }
        }

        if (this.firstRegisteredIndex == 0) {
            long count = this.bytes.length < (this.extended ? EXTENDED_ENTRY_SIZE : ENTRY_SIZE) ? 0 : this.readStringCount();

            if (count >= LAST_REGISTERED_INDEX) {
                throw Exceptions.newIllegalStateException("The map uses every string index up to {0}.", LAST_REGISTERED_INDEX);
            }

            this.firstRegisteredIndex = (int) count + 1;
        }

        int stringIndex = this.firstRegisteredIndex + this.registeredStrings.size();

        if (stringIndex > LAST_REGISTERED_INDEX) {
            throw Exceptions.newIllegalStateException("Every string index up to {0} is registered.", LAST_REGISTERED_INDEX);
        }

        this.registeredStrings.add(text.clone());

        return stringIndex;
    }

    /**
     * Mixes the registered strings ({@link #registerString}) and their indices into a state hash.
     *
     * @param hash the hash so far
     * @return the hash with the registered strings mixed in
     */
    public int computeRegisteredStringHash(int hash) {
        hash = HASH_MULTIPLIER * hash + this.firstRegisteredIndex;

        for (byte[] text : this.registeredStrings) {
            hash = HASH_MULTIPLIER * hash + Arrays.hashCode(text);
        }

        return hash;
    }

    /**
     * Computes the hash of the section bytes, as EUD writes left them, with {@link Arrays#hashCode(byte[])}; the registered strings stay out.
     *
     * @return the hash of the section bytes
     */
    public int computeBytesHash() {
        return Arrays.hashCode(this.bytes);
    }

    /**
     * Writes the digest of the bytes the section was created with, the number of blocks that differ from those bytes and each of these blocks as
     * its index and its bytes, then the string index of the first registered string and the registered strings.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBytes(this.initialDigest);

        int countPosition = writer.reserveInt();
        int count = 0;

        for (int block = this.findChangedBlock(0); block != NO_BLOCK; block = this.findChangedBlock(block + 1)) {
            writer.writeInt(block);
            writer.writeByteRange(this.bytes, block << CHANGE_BLOCK_SHIFT, this.getBlockLength(block));

            count++;
        }

        writer.setReservedInt(countPosition, count);

        writer.writeInt(this.firstRegisteredIndex);
        writer.writeInt(this.registeredStrings.size());

        for (byte[] text : this.registeredStrings) {
            writer.writeBytes(text);
        }
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values: the written blocks take their written bytes, every
     * other block the bytes the section was created with. A restored byte that differs is written as a write does, so readers that keep what
     * they derived from the bytes ({@link #findChangeSince}) see the change.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds a section created from other bytes, more blocks than its bytes hold, blocks out of order or outside the section, more strings than the string indices allow or a string longer than a registered string can be
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        byte[] digest = new byte[DigestUtils.SHA_256_LENGTH];

        reader.readBytes(digest);

        if (!Arrays.equals(digest, this.initialDigest)) {
            throw Exceptions.newIOException("The state snapshot holds a string section created from other bytes.");
        }

        int count = reader.readCount(Integer.BYTES + 1);
        int blockCount = (this.bytes.length + CHANGE_BLOCK_SIZE - 1) >>> CHANGE_BLOCK_SHIFT;
        byte[] restored = this.restoredBlock;
        int previous = NO_BLOCK;

        for (int index = 0; index < count; index++) {
            int block = reader.readInt();

            if (block <= previous || block >= blockCount) {
                throw Exceptions.newIOException("Invalid string section block {0} after block {1} in the state snapshot.", block, previous);
            }

            int blockLength = this.getBlockLength(block);

            reader.readByteRange(restored, 0, blockLength);

            this.restoreUnwrittenBlocks(previous + 1, block);
            this.restoreRange(restored, 0, block << CHANGE_BLOCK_SHIFT, blockLength);

            previous = block;
        }

        this.restoreUnwrittenBlocks(previous + 1, blockCount);

        this.readRegisteredStrings(reader);
    }

    /**
     * Copies the section bytes, as EUD writes left them.
     *
     * @return a copy of the section bytes
     */
    public byte @NotNull [] toByteArray() {
        return this.bytes.clone();
    }

    /**
     * Finds the first byte of a range that may have changed after a change count was observed. Changes are tracked per block of
     * {@code 1 << CHANGE_BLOCK_SHIFT} bytes, so the answer is the first range byte in a block with a change.
     *
     * @param offset      the first byte offset
     * @param length      the number of bytes, at least {@code 1}
     * @param changeCount a value of {@link #getChangeCount()} observed earlier
     * @return the index in the range of that byte, or {@code -1} if the range holds the bytes it held at that count
     */
    public int findChangeSince(int offset, int length, long changeCount) {
        int lastBlock = (offset + length - 1) >>> CHANGE_BLOCK_SHIFT;
        int block = offset >>> CHANGE_BLOCK_SHIFT;

        while (block <= lastBlock) {
            int group = block >>> GROUP_BLOCK_SHIFT;

            if (this.groupChangeCounts[group] <= changeCount) {
                block = group + 1 << GROUP_BLOCK_SHIFT;
            } else if (this.blockChangeCounts[block] <= changeCount) {
                block++;
            } else {
                return Math.max(offset, block << CHANGE_BLOCK_SHIFT) - offset;
            }
        }

        return -1;
    }

    /**
     * Reads one byte of the section.
     *
     * @param offset the byte offset
     * @return the unsigned byte
     */
    public int readByte(int offset) {
        return Byte.toUnsignedInt(this.bytes[offset]);
    }

    /**
     * Reads a little-endian DWORD of the section.
     *
     * @param offset the offset of four bytes inside the section
     * @return the little-endian DWORD
     */
    public int readDword(int offset) {
        return (int) DWORD.get(this.bytes, offset);
    }

    /**
     * Copies a range of the section.
     *
     * @param offset            the first byte offset
     * @param destination       the receiving array
     * @param destinationOffset the first index written
     * @param length            the number of bytes
     */
    public void read(int offset, byte @NotNull [] destination, int destinationOffset, int length) {
        System.arraycopy(this.bytes, offset, destination, destinationOffset, length);
    }

    /**
     * Stores one byte; a byte that changes stamps its block and group with the next change count.
     *
     * @param offset the byte offset
     * @param value  the byte in the low eight bits
     */
    public void writeByte(int offset, int value) {
        if (this.bytes[offset] == (byte) value) {
            return;
        }

        this.bytes[offset] = (byte) value;

        this.changeCount++;
        this.blockChangeCounts[offset >>> CHANGE_BLOCK_SHIFT] = this.changeCount;
        this.groupChangeCounts[offset >>> CHANGE_GROUP_SHIFT] = this.changeCount;
    }

    /**
     * Stores a little-endian DWORD as four {@link #writeByte} calls in address order do: the change count grows by the number of bytes that
     * change, and each block and group of a changed byte takes the change count of its last changed byte.
     *
     * @param offset the offset of four bytes inside the section
     * @param value  the DWORD
     */
    public void writeDword(int offset, int value) {
        int changed = (int) DWORD.get(this.bytes, offset) ^ value;

        if (changed == 0) {
            return;
        }

        DWORD.set(this.bytes, offset, value);

        int block = offset >>> CHANGE_BLOCK_SHIFT;

        if (block == offset + Integer.BYTES - 1 >>> CHANGE_BLOCK_SHIFT) {
            // The high bit of each byte of the mask is set when that byte changed; the bytes share one block and group.
            int changedBytes = ((changed & BYTE_LOW_BITS) + BYTE_LOW_BITS | changed) & BYTE_HIGH_BITS;

            this.changeCount += Integer.bitCount(changedBytes);

            this.blockChangeCounts[block]                         = this.changeCount;
            this.groupChangeCounts[offset >>> CHANGE_GROUP_SHIFT] = this.changeCount;

            return;
        }

        for (int index = 0; index < Integer.BYTES; index++) {
            if ((changed >>> index * Byte.SIZE & BYTE_MASK) == 0) {
                continue;
            }

            this.changeCount++;
            this.blockChangeCounts[offset + index >>> CHANGE_BLOCK_SHIFT] = this.changeCount;
            this.groupChangeCounts[offset + index >>> CHANGE_GROUP_SHIFT] = this.changeCount;
        }
    }

    /**
     * Gives every block of a range of blocks that has a change stamp the bytes the section was created with.
     *
     * @param firstBlock the first block of the range
     * @param endBlock   the block after the range
     */
    private void restoreUnwrittenBlocks(int firstBlock, int endBlock) {
        byte[] initial = this.initialBytes;

        for (int block = this.findStampedBlock(firstBlock, endBlock); block != NO_BLOCK; block = this.findStampedBlock(block + 1, endBlock)) {
            int offset = block << CHANGE_BLOCK_SHIFT;

            this.restoreRange(initial, offset, offset, this.getBlockLength(block));
        }
    }

    /**
     * Writes each byte of a range that differs from the source bytes ({@link #writeByte}).
     *
     * @param source       the source bytes
     * @param sourceOffset the offset of the range in the source bytes
     * @param offset       the first byte offset of the range in the section
     * @param length       the number of bytes
     */
    private void restoreRange(byte @NotNull [] source, int sourceOffset, int offset, int length) {
        int end = offset + length;
        int shift = sourceOffset - offset;

        for (int index = offset; index < end; index++) {
            int mismatch = Arrays.mismatch(this.bytes, index, end, source, index + shift, end + shift);

            if (mismatch < 0) {
                return;
            }

            index += mismatch;

            this.writeByte(index, source[index + shift]);
        }
    }

    /**
     * Reads the string index of the first registered string and the registered strings, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds more strings than the string indices allow or a string longer than a registered string can be
     */
    private void readRegisteredStrings(@NotNull StateSnapshotReader reader) throws IOException {
        this.firstRegisteredIndex = reader.readInt();

        int count = reader.readInt();

        if (count < 0 || count > LAST_REGISTERED_INDEX) {
            throw Exceptions.newIOException("Invalid registered string count {0} in the state snapshot.", count);
        }

        this.registeredStrings.clear();

        for (int index = 0; index < count; index++) {
            byte[] text = reader.readByteArray();

            if (text.length > MAXIMUM_REGISTERED_LENGTH) {
                throw Exceptions.newIOException("Invalid registered string length {0} in the state snapshot.", text.length);
            }

            this.registeredStrings.add(text);
        }
    }

    /**
     * Finds the first block from a block on whose bytes differ from the bytes the section was created with.
     *
     * @param block the first block searched
     * @return the block, or {@link #NO_BLOCK} if no block from the given one on differs
     */
    private int findChangedBlock(int block) {
        byte[] initial = this.initialBytes;
        int endBlock = this.blockChangeCounts.length;

        for (int stamped = this.findStampedBlock(block, endBlock); stamped != NO_BLOCK; stamped = this.findStampedBlock(stamped + 1, endBlock)) {
            int offset = stamped << CHANGE_BLOCK_SHIFT;
            int end = offset + this.getBlockLength(stamped);

            if (Arrays.mismatch(this.bytes, offset, end, initial, offset, end) >= 0) {
                return stamped;
            }
        }

        return NO_BLOCK;
    }

    /**
     * Finds the first block from a block on and before an end block that a change stamped.
     *
     * @param block    the first block searched
     * @param endBlock the block after the last one searched
     * @return the block, or {@link #NO_BLOCK} if no block of the range has a change stamp
     */
    private int findStampedBlock(int block, int endBlock) {
        while (block < endBlock) {
            int group = block >>> GROUP_BLOCK_SHIFT;

            if (this.groupChangeCounts[group] == 0) {
                block = group + 1 << GROUP_BLOCK_SHIFT;
            } else if (this.blockChangeCounts[block] == 0) {
                block++;
            } else {
                return block;
            }
        }

        return NO_BLOCK;
    }

    /**
     * @param block the block
     * @return the number of section bytes in the block, fewer than a whole block only for the last one
     */
    private int getBlockLength(int block) {
        return Math.min(CHANGE_BLOCK_SIZE, this.bytes.length - (block << CHANGE_BLOCK_SHIFT));
    }

    /**
     * Reads the string count of a section at least one entry long: the WORD of {@code STR }, the DWORD of {@code STRx}.
     *
     * @return the unsigned string count
     */
    private long readStringCount() {
        return this.extended ? LittleEndianUtils.readUnsigned32(this.bytes, 0) : LittleEndianUtils.readUnsigned16(this.bytes, 0);
    }
}
