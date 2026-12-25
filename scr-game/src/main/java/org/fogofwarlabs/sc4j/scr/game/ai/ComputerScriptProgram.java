package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the main and the expansion AI script buffers and finds a script by its ID in their directories (16-byte entries in the main
 * program, 8-byte entries in the expansion program).
 * <p>
 * The state snapshot holds the two script buffers ({@link #writeSnapshot}), with a mark in place of a buffer that no write changed.
 */
final class ComputerScriptProgram implements SnapshotContributor {
    /**
     * The bytes the loader adds after each resource before the size is rounded down.
     */
    private static final int BUFFER_PADDING = 0x6000;
    /**
     * The buffer size is rounded down to a multiple of this.
     */
    private static final int BUFFER_ALIGNMENT = 4;
    /**
     * The zero bytes of the padding, which a buffer that no write changed holds after its resource.
     */
    private static final byte @NotNull [] PADDING_ZEROS = new byte[BUFFER_PADDING];

    /**
     * The size of the directory pointer at the start of a resource and of a directory entry field.
     */
    private static final int POINTER_SIZE = Integer.BYTES;
    /**
     * The directory entry size of the main program.
     */
    private static final int MAIN_DIRECTORY_STRIDE = 16;
    /**
     * The directory entry size of the expansion program.
     */
    private static final int EXPANSION_DIRECTORY_STRIDE = 8;
    /**
     * The offset of the script address in a directory entry, after the ID.
     */
    private static final int ENTRY_ADDRESS_OFFSET = 4;
    /**
     * The number of programs {@link #find} searches: the main program, then the expansion program.
     */
    private static final int PROGRAM_COUNT = 2;

    private static void validateDirectory(byte @NotNull [] program, int stride) {
        if (program.length < POINTER_SIZE) {
            throw Exceptions.newIllegalArgumentException("Computer script resource has no directory pointer.");
        }

        int directory = LittleEndianUtils.readInt32(program, 0);

        if (directory < POINTER_SIZE || directory > program.length - POINTER_SIZE) {
            throw Exceptions.newIllegalArgumentException("Computer script directory is outside its resource.");
        }

        for (int offset = directory; offset <= program.length - POINTER_SIZE; offset += stride) {
            if (LittleEndianUtils.readInt32(program, offset) == 0) {
                return;
            }

            if (offset > program.length - stride) {
                break;
            }
        }

        throw Exceptions.newIllegalArgumentException("Computer script directory has no terminator.");
    }

    /**
     * Writes a script buffer: whether a write changed it from its resource and the zeros after it, then the buffer if it changed, else the digest
     * of the resource as the mark.
     *
     * @param writer   the writer of the snapshot
     * @param buffer   the live script buffer
     * @param resource the resource the buffer was made from
     * @param digest   the SHA-256 digest of the resource
     */
    private static void writeBuffer(@NotNull StateSnapshotWriter writer, byte @NotNull [] buffer, byte @NotNull [] resource, byte @NotNull [] digest) {
        boolean changed = !Arrays.equals(buffer, 0, resource.length, resource, 0, resource.length) ||
                          !Arrays.equals(buffer, resource.length, buffer.length, PADDING_ZEROS, 0, buffer.length - resource.length);

        writer.writeBoolean(changed);
        writer.writeBytes(changed ? buffer : digest);
    }

    /**
     * Reads a script buffer written by {@link #writeBuffer} in place: a changed buffer's bytes, or for the mark the resource followed by zeros,
     * once the written digest shows that the writing game's resource has the same bytes.
     *
     * @param reader   the reader of the snapshot
     * @param buffer   the live script buffer
     * @param resource the resource the buffer was made from
     * @param digest   the SHA-256 digest of the resource
     * @throws IOException if the snapshot ends early, holds a buffer of another size, or marks the buffer of a resource with other bytes
     */
    private static void readBuffer(@NotNull StateSnapshotReader reader, byte @NotNull [] buffer, byte @NotNull [] resource, byte @NotNull [] digest) throws IOException {
        if (reader.readBoolean()) {
            reader.readBytes(buffer);

            return;
        }

        if (!Arrays.equals(reader.readByteArray(), digest)) {
            throw Exceptions.newIOException("The state snapshot marks the computer scripts of another installation.");
        }

        System.arraycopy(resource, 0, buffer, 0, resource.length);
        Arrays.fill(buffer, resource.length, buffer.length, (byte) 0);
    }


    /**
     * The resources the script buffers were made from and their SHA-256 digests.
     */
    private final byte @NotNull [] mainResource;
    private final byte @NotNull [] expansionResource;
    private final byte @NotNull [] mainDigest;
    private final byte @NotNull [] expansionDigest;

    private final byte @NotNull [] mainProgram;
    private final byte @NotNull [] expansionProgram;

    /**
     * Creates a {@link ComputerScriptProgram} instance with the two script buffers: each resource followed by zeros up to its size plus
     * {@value #BUFFER_PADDING}, rounded down to a multiple of {@value #BUFFER_ALIGNMENT}. The script reader bounds by that size, and the EUD
     * regions of the two programs are these buffers. It keeps a copy of each resource and its digest for the state snapshot.
     *
     * @param mainProgram      the main program resource
     * @param expansionProgram the expansion program resource
     * @throws IllegalArgumentException if a directory is missing, outside its resource or not terminated
     */
    ComputerScriptProgram(byte @NotNull [] mainProgram, byte @NotNull [] expansionProgram) {
        this.mainResource      = mainProgram.clone();
        this.expansionResource = expansionProgram.clone();
        this.mainDigest        = DigestUtils.sha256(mainProgram);
        this.expansionDigest   = DigestUtils.sha256(expansionProgram);

        this.mainProgram      = Arrays.copyOf(mainProgram, mainProgram.length + BUFFER_PADDING & ~(BUFFER_ALIGNMENT - 1));
        this.expansionProgram = Arrays.copyOf(expansionProgram, expansionProgram.length + BUFFER_PADDING & ~(BUFFER_ALIGNMENT - 1));

        validateDirectory(this.mainProgram, MAIN_DIRECTORY_STRIDE);
        validateDirectory(this.expansionProgram, EXPANSION_DIRECTORY_STRIDE);
    }

    /**
     * @param expansion whether the expansion program is requested
     * @return the live buffer of the program, which EUD writes change
     */
    byte @NotNull [] getBuffer(boolean expansion) {
        return expansion ? this.expansionProgram : this.mainProgram;
    }


    /**
     * Finds an AI script ID in the main directory, then in the expansion directory.
     *
     * @param id the AI script ID
     * @return the program index in the upper 32 bits and the script address in the lower 32 bits, or {@code -1} if no directory entry with a nonzero address has the ID
     * @throws IllegalArgumentException if the entry's address is outside its resource
     */
    long find(int id) {
        for (int programIndex = 0; programIndex < PROGRAM_COUNT; programIndex++) {
            byte[] program = programIndex == 0 ? this.mainProgram : this.expansionProgram;
            int stride = programIndex == 0 ? MAIN_DIRECTORY_STRIDE : EXPANSION_DIRECTORY_STRIDE;
            int directory = LittleEndianUtils.readInt32(program, 0);

            for (int offset = directory; offset <= program.length - stride; offset += stride) {
                int candidate = LittleEndianUtils.readInt32(program, offset);

                if (candidate == 0) {
                    break;
                }

                if (candidate == id) {
                    int address = LittleEndianUtils.readInt32(program, offset + ENTRY_ADDRESS_OFFSET);

                    if (address != 0) {
                        if (address < 0 || address >= program.length) {
                            throw Exceptions.newIllegalArgumentException("Computer script entry exceeds its resource.");
                        }

                        return (long) programIndex << Integer.SIZE | Integer.toUnsignedLong(address);
                    }

                    break;
                }
            }
        }

        return -1;
    }

    /**
     * Reads one unsigned byte of a program.
     *
     * @param expansion whether the expansion program is read
     * @param address   the byte address
     * @return the unsigned byte
     * @throws IllegalStateException if the address is outside the program buffer
     */
    int readByte(boolean expansion, int address) {
        byte[] program = expansion ? this.expansionProgram : this.mainProgram;

        if (address < 0 || address >= program.length) {
            throw Exceptions.newIllegalStateException("Computer script address exceeds its resource: {0}", address);
        }

        return Byte.toUnsignedInt(program[address]);
    }

    /**
     * Reads the text of script opcode {@code debug}, from the address up to the first zero within the program buffer.
     *
     * @param expansion whether the expansion program is read
     * @param address   the first text byte
     * @return the text bytes without the terminator
     * @throws IllegalStateException if the text reaches the program end
     */
    byte @NotNull [] readText(boolean expansion, int address) {
        byte[] program = expansion ? this.expansionProgram : this.mainProgram;

        if (address < 0 || address >= program.length) {
            throw Exceptions.newIllegalStateException("Computer script text address exceeds its resource: {0}", address);
        }

        int end = address;

        while (end < program.length && program[end] != 0) {
            end++;
        }

        if (end >= program.length) {
            throw Exceptions.newIllegalStateException("Computer script text is not terminated before its resource ends: {0}", address);
        }

        return Arrays.copyOfRange(program, address, end);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the main and then the expansion script buffer ({@link #getBuffer}). A buffer that holds its resource followed by zeros, as no write
     * changed it, is written as a mark: the SHA-256 digest of its resource, which the reader checks against its own resource before it restores
     * the buffer from it. A changed buffer is written whole.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writeBuffer(writer, this.mainProgram, this.mainResource, this.mainDigest);
        writeBuffer(writer, this.expansionProgram, this.expansionResource, this.expansionDigest);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the buffers in place.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        readBuffer(reader, this.mainProgram, this.mainResource, this.mainDigest);
        readBuffer(reader, this.expansionProgram, this.expansionResource, this.expansionDigest);
    }
}
