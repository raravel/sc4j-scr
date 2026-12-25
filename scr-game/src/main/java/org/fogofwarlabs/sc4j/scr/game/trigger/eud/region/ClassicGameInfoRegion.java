package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * The live game-info block: the game header section from its game settings up to the player records. The simulation
 * reads the game type and subtype WORDs and the option template (victory, starting units, allies, teams for shared
 * control, cheats). The game decodes them once into immutable settings, so a write that changes one of those bytes
 * throws {@link UnsupportedOperationException}. The other bytes (game name, map size, map name, ...) keep what EUD writes.
 * <p>
 * The present player count, the created or joined game byte and the game name, which holds the local human of a network game, follow the
 * machine: the machine state hash holds them ({@link #computeMachineStateHash}), the state hash the other bytes.
 */
public final class ClassicGameInfoRegion implements ClassicRegion {
    /**
     * The classic address of the block.
     */
    public static final int BASE = 0x5967F8;

    /**
     * The offset of the block in the game header.
     */
    private static final int HEADER_OFFSET = 0x14;
    /**
     * The size of the block, up to the player records of the game header.
     */
    private static final int SIZE = ReplayHeaderBuilder.PLAYERS_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game type WORD.
     */
    private static final int GAME_TYPE = ReplayHeaderBuilder.GAME_TYPE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game subtype WORD, which follows the game type WORD.
     */
    private static final int SUBTYPE = ReplayHeaderBuilder.GAME_SUBTYPE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the option template, which runs to the end of the block.
     */
    private static final int TEMPLATE = 0x6D;
    /**
     * The offset of the present player count BYTE.
     */
    private static final int PLAYERS_CURRENT = ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the BYTE that tells a created game from a joined one.
     */
    private static final int GAME_STATE = ReplayHeaderBuilder.GAME_STATE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game name buffer.
     */
    private static final int GAME_NAME = ReplayHeaderBuilder.GAME_NAME_OFFSET - HEADER_OFFSET;

    /**
     * The multiplier that combines state values into a hash.
     */
    private static final int HASH_MULTIPLIER = 31;


    /**
     * Tells whether a byte of the block follows the machine.
     *
     * @param offset the byte offset, below {@link #SIZE}
     * @return {@code true} if the byte is the present player count, the created or joined game byte or a game name byte, {@code false} otherwise
     */
    private static boolean isMachineOffset(int offset) {
        return offset == PLAYERS_CURRENT || offset == GAME_STATE || offset >= GAME_NAME && offset < GAME_NAME + ReplayHeaderBuilder.GAME_NAME_SIZE;
    }


    private final byte @NotNull [] bytes;


    /**
     * Creates a {@link ClassicGameInfoRegion} instance over a copy of the game header's block.
     *
     * @param header the game header section ({@link ReplayHeaderBuilder#HEADER_SIZE} bytes)
     */
    public ClassicGameInfoRegion(byte @NotNull [] header) {
        this.bytes = Arrays.copyOfRange(header, HEADER_OFFSET, HEADER_OFFSET + SIZE);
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
        return SIZE;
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
     * @throws UnsupportedOperationException if the write changes a game setting byte that the simulation reads
     */
    @Override
    public void writeByte(int offset, int value) {
        boolean simulated = offset >= GAME_TYPE && offset < SUBTYPE + Short.BYTES || offset >= TEMPLATE;

        if (simulated && (this.bytes[offset] & BYTE_MASK) != (value & BYTE_MASK)) {
            throw Exceptions.newUnsupportedOperationException(
                    "EUD write {0} to {1} changes the game settings that the simulation reads.",
                    String.format("0x%02X", value & BYTE_MASK),
                    String.format("0x%08X", BASE + offset)
            );
        }

        this.bytes[offset] = (byte) value;
    }

    /**
     * Adds the region's own state, which {@link #writeSnapshot} writes, to a diagnostic hash.
     * <p>
     * Adds the block's bytes that do not follow the machine.
     *
     * @param hash the hash so far
     * @return the hash with the region's own state mixed in
     */
    @Override
    public int computeStateHash(int hash) {
        return HASH_MULTIPLIER * hash + this.computeBytesHash(StateScope.SHARED);
    }

    /**
     * Adds the region's own state that follows the machine, which {@link #writeSnapshot} also writes, to a diagnostic hash: state that each
     * machine fills from its own local player or game information and that {@link #computeStateHash} leaves out.
     * <p>
     * Adds the present player count, the created or joined game byte and the game name bytes.
     *
     * @param hash the hash so far
     * @return the hash with the region's machine state mixed in
     */
    @Override
    public int computeMachineStateHash(int hash) {
        return HASH_MULTIPLIER * hash + this.computeBytesHash(StateScope.MACHINE);
    }

    /**
     * Computes the hash of the block's bytes of a scope: the bytes that follow the machine ({@link #isMachineOffset}) are of the machine's
     * scope, the others of the shared one.
     *
     * @param scope the scope of the bytes, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @return the hash of the bytes
     */
    private int computeBytesHash(@NotNull StateScope scope) {
        boolean machineState = scope == StateScope.MACHINE;
        int state = 1;

        for (int offset = 0; offset < this.bytes.length; offset++) {
            if (isMachineOffset(offset) == machineState) {
                state = HASH_MULTIPLIER * state + this.bytes[offset];
            }
        }

        return state;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the block's bytes.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBytes(this.bytes);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readBytes(this.bytes);
    }
}
