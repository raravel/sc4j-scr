package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStorageChanges;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

/**
 * The emulation's copy of the {@code stat_txt} string table: the installed {@code rez/stat_txt.tbl} followed by zeros, the file size plus
 * {@code 0x6000} bytes rounded down to a DWORD. Reads and writes reach every byte of the buffer; a write marks the region modified, and
 * {@link #commit} makes the buffer the game's {@code stat_txt} table.
 */
public final class ClassicStatTextRegion implements ClassicRegion {
    /**
     * The classic address of the buffer.
     */
    public static final int BASE = 0x19184660;
    /**
     * The installed table the emulation copies.
     */
    public static final @NotNull String FILE = "rez/stat_txt.tbl";
    /**
     * The zero bytes the buffer holds after the file.
     */
    private static final int SPARE = 0x6000;

    /**
     * The multiplier that combines state values into a hash.
     */
    private static final int HASH_MULTIPLIER = 31;


    /**
     * Creates a {@link ClassicStatTextRegion} instance over a copy of the installed table.
     *
     * @param gameData the installed game data
     * @return the created {@link ClassicStatTextRegion} instance
     * @throws UncheckedIOException if the installed table cannot be read
     */
    public static @NotNull ClassicStatTextRegion load(@NotNull GameData gameData) {
        try {
            return new ClassicStatTextRegion(gameData.readInstalledFile(FILE));
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception, "The EUD stat_txt copy needs {0}.", FILE);
        }
    }


    private final byte @NotNull [] bytes;
    private final @NotNull ClassicStorageChanges changes;

    private boolean modified;


    /**
     * Creates a {@link ClassicStatTextRegion} instance over a copy of the table bytes.
     *
     * @param file the installed table bytes
     */
    public ClassicStatTextRegion(byte @NotNull [] file) {
        this.bytes   = Arrays.copyOf(file, file.length + SPARE & -Integer.BYTES);
        this.changes = new ClassicStorageChanges(this.bytes);

        this.modified = false;
    }


    /**
     * @return {@code true} if a write is not yet committed, {@code false} otherwise
     */
    public boolean isModified() {
        return this.modified;
    }

    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return BASE;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return this.bytes.length;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.bytes[offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        this.changes.prepareWrite();

        this.bytes[offset] = (byte) value;
        this.modified      = true;
    }

    /**
     * Commits a written buffer as the game's {@code stat_txt} table; does nothing without a write.
     *
     * @param world the game whose table the buffer becomes
     */
    public void commit(@NotNull Game world) {
        if (!this.modified) {
            return;
        }

        this.modified = false;

        world.getGameContext().setStatTextTable(this.bytes);
    }

    /**
     * Adds the region's own state, which {@link #writeSnapshot} writes, to a diagnostic hash.
     * <p>
     * Adds the buffer ({@link ClassicStorageChanges#computeStateHash}) and whether a write is not yet committed.
     *
     * @param hash the hash so far
     * @return the hash with the region's own state mixed in
     */
    @Override
    public int computeStateHash(int hash) {
        hash = this.changes.computeStateHash(hash);

        return HASH_MULTIPLIER * hash + (this.modified ? 1 : 0);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the buffer ({@link ClassicStorageChanges#writeSnapshot}) and whether a write is not yet committed.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.changes.writeSnapshot(writer);
        writer.writeBoolean(this.modified);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.changes.readSnapshot(reader);
        this.modified = reader.readBoolean();
    }
}
