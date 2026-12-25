package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Carries the local outgoing turns of a game without network peers back to the local player, as the single-player turn
 * provider does for a single-player game and for replay playback.
 * <p>
 * Each turn step receives the oldest turn in transit, an empty turn while none is, then sends the outgoing turn until the
 * requested number of turns is in transit again. A received turn is therefore the outgoing turn of an earlier turn step. A turn the
 * outgoing turn sends early ({@link OutgoingTurnBuffer#queue}) joins the turns in transit.
 * <p>
 * The state snapshot holds the turns in transit ({@link #writeSnapshot}); the outgoing turn writes its own.
 */
public final class LoopbackTurns implements OutgoingTurnBuffer.TurnSender, SnapshotContributor {
    /**
     * The turn a turn step receives while no turn is in transit.
     */
    private static final byte @NotNull [] EMPTY_TURN = new byte[0];

    private final @NotNull OutgoingTurnBuffer outgoingTurn;

    private final @NotNull ArrayDeque<byte[]> turnsInTransit;

    /**
     * Creates a {@link LoopbackTurns} instance without turns in transit.
     *
     * @param outgoingTurn the local outgoing turn the turn steps send
     */
    public LoopbackTurns(@NotNull OutgoingTurnBuffer outgoingTurn) {
        this.outgoingTurn = outgoingTurn;

        this.turnsInTransit = new ArrayDeque<>();
    }

    /**
     * @return the local turns sent and not yet received back
     */
    @Override
    public int getTurnsInTransit() {
        return this.turnsInTransit.size();
    }


    /**
     * Sends the local player's next turn.
     *
     * @param turn the turn bytes
     */
    @Override
    public void sendTurn(byte @NotNull [] turn) {
        this.turnsInTransit.addLast(turn);
    }

    /**
     * Runs the turn exchange of one turn step: receives the oldest turn in transit, then sends the outgoing turn
     * ({@link OutgoingTurnBuffer#send()}) while fewer than {@code transitTurns} turns are in transit.
     *
     * @param transitTurns the turns kept in transit after the exchange
     * @return the received turn, empty while no turn was in transit
     * @throws UnsupportedOperationException if the outgoing turn cannot be sent
     */
    public byte @NotNull [] exchangeTurn(int transitTurns) {
        byte[] received = this.turnsInTransit.isEmpty() ? EMPTY_TURN : this.turnsInTransit.removeFirst();

        while (this.turnsInTransit.size() < transitTurns) {
            this.sendTurn(this.outgoingTurn.send());
        }

        return received;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of turns in transit, then the bytes of each turn from the oldest on.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.turnsInTransit.size());

        for (byte[] turn : this.turnsInTransit) {
            writer.writeBytes(turn);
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
        int count = reader.readInt();

        this.turnsInTransit.clear();

        for (int index = 0; index < count; index++) {
            this.turnsInTransit.addLast(reader.readByteArray());
        }
    }
}
