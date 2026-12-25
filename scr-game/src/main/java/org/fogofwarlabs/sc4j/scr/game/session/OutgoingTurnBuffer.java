package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputSource;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Retains the local outgoing turn bytes and length, including commands queued through EUD writes.
 * <p>
 * Sending copies the used bytes, Keep Alive for an empty turn, and queues the next turn's Sync command. Bytes beyond the
 * length retain earlier turns. Once a game starts its Sync records ({@link #startSync}), the queued Sync command carries
 * the newest record of its ring at the time it is queued, and a sent turn's leading Sync command carries the newest record
 * at the time it is sent. An EUD write that changes the queued Sync command throws.
 * <p>
 * A command that does not fit the turn sends the turn early through the game's turn sender ({@link #setTurnSender}), as an extra turn,
 * and starts the next turn with it; while too many turns are in transit ({@link #MAXIMUM_TURNS_IN_TRANSIT}) the command is dropped.
 * <p>
 * The state snapshot holds the bytes and the length ({@link #writeSnapshot}); the turn sender and the observer choice are the game's setup, and the
 * game's Sync records write their own ({@link SyncRing#writeSnapshot}).
 * <p>
 * A game whose ticks may run again takes the buffer as a machine input source ({@link #writeMachineInputs}): a repeated run of a tick reads the
 * bytes and the length of the tick's first run, and the live buffer then replaces what the repeated run queued or wrote. The live buffer holds
 * what the first runs and the client queued.
 */
public final class OutgoingTurnBuffer implements SnapshotContributor, MachineInputSource {
    /**
     * The buffer size in bytes.
     */
    public static final int SIZE = 0x200;

    /**
     * The bound on the turns in transit plus the game's base turns in transit below which a command that does not fit sends the turn early.
     */
    public static final int MAXIMUM_TURNS_IN_TRANSIT = 16;

    /**
     * The Sync command type.
     */
    public static final int SYNC_COMMAND = ReplayCommandIds.SYNC;
    /**
     * The length of the Sync command, type byte included.
     */
    public static final int SYNC_COMMAND_LENGTH = ReplayCommandUtils.SYNC_COMMAND_LENGTH;

    /**
     * The Keep Alive command type.
     */
    public static final int KEEP_ALIVE_COMMAND = ReplayCommandIds.KEEP_ALIVE;

    /**
     * The offset of the first Sync record byte, after the command type.
     */
    private static final int RECORD_START = 1;

    private static final int BYTE_MASK = 0xFF;

    /**
     * The upper-case hexadecimal digits of the byte values in the messages.
     */
    private static final @NotNull HexFormat MESSAGE_HEX_FORMAT = HexFormat.of().withUpperCase();

    /**
     * Sends the local turns of a game and counts those in transit: the network transport, or the loopback turns of a game without
     * network players.
     */
    public interface TurnSender {
        /**
         * @return the local turns sent and not yet received back
         */
        int getTurnsInTransit();

        /**
         * Sends the local player's next turn.
         *
         * @param turn the turn bytes
         */
        void sendTurn(byte @NotNull [] turn);
    }

    private final byte @NotNull [] bytes;
    private final int maximumBytes;

    /**
     * The sender of the turns sent early, or {@code null} before the game sets one ({@link #setTurnSender}).
     */
    private @Nullable TurnSender turnSender;
    /**
     * The game's base turns in transit, without the latency setting's turns.
     */
    private int baseTurnsInTransit;

    private int length;

    /**
     * Whether a send queues no Sync command for the next turn: an observer's game.
     */
    private boolean observer;
    /**
     * The Sync records of the game, or {@code null} before the game starts them: the Sync command then carries zero bytes.
     */
    private @Nullable SyncRing syncRing;

    /**
     * Creates an {@link OutgoingTurnBuffer} instance with the Sync command queued.
     *
     * @param maximumBytes the maximum bytes of one turn
     */
    public OutgoingTurnBuffer(int maximumBytes) {
        this.bytes        = new byte[SIZE];
        this.maximumBytes = maximumBytes;

        this.turnSender         = null;
        this.baseTurnsInTransit = 0;

        this.length = 0;

        this.observer = false;
        this.syncRing = null;

        this.queueSync();
    }

    /**
     * @return the used buffer length
     */
    public int getLength() {
        return this.length;
    }

    /**
     * Sets the length DWORD as an EUD write does; the next send uses it.
     *
     * @param length the new length
     */
    public void setLength(int length) {
        this.length = length;
    }

    /**
     * Sets the sender of the turns that a command which does not fit sends early ({@link #queue}).
     *
     * @param turnSender         the game's turn sender
     * @param baseTurnsInTransit the game's base turns in transit, without the latency setting's turns
     */
    public void setTurnSender(@NotNull TurnSender turnSender, int baseTurnsInTransit) {
        this.turnSender         = turnSender;
        this.baseTurnsInTransit = baseTurnsInTransit;
    }


    /**
     * Reads one buffer byte.
     *
     * @param offset the offset in the buffer
     * @return the unsigned byte value
     */
    public int readByte(int offset) {
        return this.bytes[offset] & BYTE_MASK;
    }

    /**
     * Writes one buffer byte.
     *
     * @param offset the offset in the buffer
     * @param value  the byte
     * @throws UnsupportedOperationException if the write changes a byte of the Sync command
     */
    public void writeByte(int offset, int value) {
        if (offset < SYNC_COMMAND_LENGTH && (this.bytes[offset] & BYTE_MASK) != (value & BYTE_MASK)) {
            throw Exceptions.newUnsupportedOperationException(
                    "An EUD write of 0x{0} to outgoing turn byte 0x{1} changes the queued Sync command, whose sending is then not represented.",
                    MESSAGE_HEX_FORMAT.toHexDigits((byte) value), Integer.toHexString(offset).toUpperCase(Locale.ROOT)
            );
        }

        this.bytes[offset] = (byte) value;
    }

    /**
     * @param commandLength the length of a command, type byte included
     * @return {@code true} if a command of the length fits in the turn after the queued bytes, {@code false} otherwise
     */
    public boolean hasRoom(int commandLength) {
        return this.length + commandLength <= this.maximumBytes;
    }

    /**
     * Queues one command at the current buffer length. A command that would pass the maximum turn bytes first sends the queued turn
     * ({@link #send()}) through the turn sender as an extra turn while fewer than {@link #MAXIMUM_TURNS_IN_TRANSIT} less the base turns in
     * transit are in transit, and is dropped otherwise.
     *
     * @param command the command bytes, type byte first
     * @return {@code true} if queued, {@code false} if dropped because too many turns are in transit
     * @throws IllegalStateException         if the command does not fit and no turn sender is set
     * @throws UnsupportedOperationException if the length DWORD of the extra turn lies outside the buffer
     * @throws IllegalArgumentException      if the command does not fit the buffer after the extra turn
     */
    public boolean queue(byte @NotNull [] command) {
        if (this.length + command.length > this.maximumBytes) {
            TurnSender sender = this.turnSender;

            if (sender == null) {
                throw Exceptions.newIllegalStateException(
                        "Queuing {0} command bytes on {1} passes the maximum turn bytes 0x{2}, and no turn sender is set.",
                        command.length, this.length, Integer.toHexString(this.maximumBytes).toUpperCase(Locale.ROOT)
                );
            }

            if (sender.getTurnsInTransit() >= MAXIMUM_TURNS_IN_TRANSIT - this.baseTurnsInTransit) {
                return false;
            }

            sender.sendTurn(this.send());
        }

        if (this.length + command.length > SIZE) {
            throw Exceptions.newIllegalArgumentException("A command of {0} bytes does not fit the 0x{1}-byte turn buffer after {2} queued bytes.",
                                                         command.length, Integer.toHexString(SIZE).toUpperCase(Locale.ROOT), this.length);
        }

        System.arraycopy(command, 0, this.bytes, this.length, command.length);

        this.length += command.length;

        return true;
    }

    /**
     * Starts the Sync commands of the game from its Sync records, as the game start queues the Sync command of its first
     * record: the queued Sync command takes the newest record of the ring now, and each send takes it again for the sent
     * turn and queues the next turn's Sync command with the newest record.
     *
     * @param syncRing the game's Sync records
     */
    public void startSync(@NotNull SyncRing syncRing) {
        this.syncRing = syncRing;

        this.writeSyncRecord(this.bytes);
    }

    /**
     * Sends the turn: an empty turn first becomes Keep Alive ({@code 05}) at the buffer start, then the bytes below the
     * length are taken, a leading Sync command takes the newest record of the game's Sync records, and the Sync command of
     * the next turn is queued; an observer's game ({@link #useObserverTurns()}) leaves the next turn empty instead.
     *
     * @return the turn bytes
     * @throws UnsupportedOperationException if the length DWORD lies outside the buffer
     */
    public byte @NotNull [] send() {
        if (this.length < 0 || this.length > SIZE) {
            throw Exceptions.newUnsupportedOperationException("The outgoing turn length 0x{0} lies outside the 0x{1}-byte turn buffer.",
                                                              Integer.toHexString(this.length).toUpperCase(Locale.ROOT),
                                                              Integer.toHexString(SIZE).toUpperCase(Locale.ROOT));
        }

        if (this.length == 0) {
            this.bytes[0] = (byte) KEEP_ALIVE_COMMAND;
            this.length   = 1;
        }

        byte[] turn = Arrays.copyOf(this.bytes, this.length);

        if (turn.length >= SYNC_COMMAND_LENGTH && turn[0] == SYNC_COMMAND) {
            this.writeSyncRecord(turn);
        }

        if (this.observer) {
            this.length = 0;
        } else {
            this.queueSync();
        }

        return turn;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the turn bytes, also those beyond the length, and the length.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBytes(this.bytes);
        writer.writeInt(this.length);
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
        this.length = reader.readInt();
    }

    /**
     * Writes the current values that the next tick reads.
     * <p>
     * Writes the turn bytes, also those beyond the length, and the length.
     *
     * @param writer the writer of the values
     */
    @Override
    public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
        this.writeSnapshot(writer);
    }

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    @Override
    public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
        this.readSnapshot(reader);
    }

    /**
     * Queues no Sync command after a send, as an observer's game does: the turns after the queued one carry only the
     * commands queued for them, Keep Alive ({@code 05}) when none.
     */
    public void useObserverTurns() {
        this.observer = true;
    }

    private void queueSync() {
        this.bytes[0] = (byte) SYNC_COMMAND;
        this.writeSyncRecord(this.bytes);

        this.length = SYNC_COMMAND_LENGTH;
    }

    /**
     * Writes the record bytes of a Sync command at the start of a turn: those of the newest record of the game's Sync
     * records ({@link SyncRing#createCommand()}), or zero bytes before the game starts them.
     *
     * @param turn the turn whose leading Sync command takes the record
     */
    private void writeSyncRecord(byte @NotNull [] turn) {
        SyncRing ring = this.syncRing;

        if (ring == null) {
            Arrays.fill(turn, RECORD_START, SYNC_COMMAND_LENGTH, (byte) 0);

            return;
        }

        System.arraycopy(ring.createCommand(), RECORD_START, turn, RECORD_START, SYNC_COMMAND_LENGTH - RECORD_START);
    }
}
