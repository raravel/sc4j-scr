package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnExchange;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.NetworkPeerUtils;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Carries the turns of a LAN room's lobby and ready room turn steps through its {@link ProviderSession}, as the lockstep transport of the
 * lobby's turn exchanges ({@link TurnExchange}): a receive takes the turns of the eight player slots and the four observer slots once every
 * present player's turn arrived, in slot order, each peer the slot's network player ID ({@link LobbyTable#getSlotId}). The turn batch of the last
 * receive keeps the slots' turn statuses ({@link #getLastBatch()}), which the lobby timeout and the ready room read.
 */
final class LobbyTurnTransport implements LockstepTransport {
    private final @NotNull ProviderSession session;

    /**
     * The turns of a complete receive, in a list that the next receive reuses.
     */
    private final @NotNull List<@NotNull PeerTurn> turns;
    /**
     * The turn batch of the last receive.
     */
    private ProviderSession.@Nullable TurnBatch lastBatch;

    /**
     * Creates a {@link LobbyTurnTransport} instance over a lobby's session.
     *
     * @param session the provider session of the lobby
     */
    LobbyTurnTransport(@NotNull ProviderSession session) {
        this.session = session;

        this.turns     = new ArrayList<>();
        this.lastBatch = null;
    }

    /**
     * @return the local turns sent and not yet received back
     */
    @Override
    public int getTurnsInTransit() {
        return this.session.getTurnsInTransit();
    }

    /**
     * @return the turn batch of the last receive, complete or not, with the slots' turn statuses
     * @throws IllegalStateException if no receive ran yet
     */
    ProviderSession.@NotNull TurnBatch getLastBatch() {
        ProviderSession.TurnBatch batch = this.lastBatch;

        if (batch == null) {
            throw Exceptions.newIllegalStateException("No lobby turn was received yet.");
        }

        return batch;
    }


    /**
     * Sends the local participant's next turn. The transport copies the bytes; the caller may reuse the array.
     *
     * @param turn the turn bytes
     * @implSpec Sends the turn as the local player's next lobby turn through the session.
     */
    @Override
    public void sendTurn(byte @NotNull [] turn) {
        this.session.sendTurn(turn);
    }

    /**
     * Takes the next turn of every participant once all of them arrived. The list and its turns stay valid until the next receive.
     *
     * @return the participants' turns in execution order, or {@code null} while a participant's turn is missing
     * @implSpec Takes the next turn of every slot once every present player's turn arrived, keeping the batch ({@link #getLastBatch()}): the
     *         slots' turns in slot order, each peer the slot's network player ID.
     */
    @Override
    public @Nullable List<@NotNull PeerTurn> receiveTurns() {
        ProviderSession.TurnBatch batch = this.session.receiveTurns(0, LobbyTable.RECORDS, PlayerTable.OBSERVER_SLOTS);

        this.lastBatch = batch;

        if (!batch.isComplete()) {
            return null;
        }

        this.turns.clear();

        for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
            byte[] turn = batch.getTurn(slot);

            if (turn != null) {
                this.turns.add(new PeerTurn(NetworkPeerUtils.getPeer(LobbyTable.getSlotId(slot)), turn));
            }
        }

        return this.turns;
    }
}
