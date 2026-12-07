package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnRate;
import org.fogofwarlabs.sc4j.scr.game.session.NetworkPeerUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The turn streams of a network game whose players all run in this process: every player's sent turns are kept in order, and a player
 * receives its next turn step once every player has sent the turn of that step. With one {@link #transport} per player, several
 * {@link org.fogofwarlabs.sc4j.scr.game.session.LiveGame}s are one LAN game without a socket. It is not thread-safe: the runner steps every
 * game on one thread.
 */
final class LockstepHub {
    /**
     * The turns per second and provider turns in transit of the LAN provider ({@code ProviderSession}), as {@link LoopbackTransport} states
     * them.
     */
    private static final int TURNS_PER_SECOND = 24;
    private static final int PROVIDER_TURNS_IN_TRANSIT = 2;

    private final int @NotNull [] playerIds;
    private final @NotNull List<List<byte[]>> sent;
    private final int @NotNull [] received;

    /**
     * Creates the turn streams of a game's players.
     *
     * @param playerIds the network ids of the players, in the order a turn step delivers their turns
     * @throws IllegalArgumentException if no player is given or an id repeats
     */
    LockstepHub(int @NotNull ... playerIds) {
        if (playerIds.length == 0) {
            throw new IllegalArgumentException("A network game has at least one player.");
        }

        for (int index = 0; index < playerIds.length; index++) {
            for (int other = 0; other < index; other++) {
                if (playerIds[index] == playerIds[other]) {
                    throw new IllegalArgumentException("The network id " + playerIds[index] + " repeats.");
                }
            }
        }

        this.playerIds = playerIds.clone();
        this.sent      = new ArrayList<>();
        this.received  = new int[playerIds.length];

        for (int index = 0; index < playerIds.length; index++) {
            this.sent.add(new ArrayList<>());
        }
    }

    /**
     * @param index the player's index in the ids given at creation
     * @return the turns the player sent so far
     */
    int getSentTurns(int index) {
        return this.sent.get(index).size();
    }

    /**
     * @param index the player's index in the ids given at creation
     * @return the turn steps the player received so far
     */
    int getReceivedSteps(int index) {
        return this.received[index];
    }

    /**
     * Creates the transport of one player.
     *
     * @param index the player's index in the ids given at creation
     * @return the player's transport
     */
    @NotNull LockstepTransport transport(int index) {
        if (index < 0 || index >= this.playerIds.length) {
            throw new IndexOutOfBoundsException(index);
        }

        return new LockstepTransport() {
            /**
             * @return the local turns sent and not yet received back
             */
            @Override
            public int getTurnsInTransit() {
                return LockstepHub.this.sent.get(index).size() - LockstepHub.this.received[index];
            }

            /**
             * @return the turn rate of a LAN game's transport, as {@link LoopbackTransport#getTurnRate()}
             */
            @Override
            public @NotNull TurnRate getTurnRate() {
                return new TurnRate(0, TURNS_PER_SECOND, PROVIDER_TURNS_IN_TRANSIT);
            }

            /**
             * Sends the local player's next turn to every player.
             *
             * @param turn the turn bytes
             */
            @Override
            public void sendTurn(byte @NotNull [] turn) {
                LockstepHub.this.sent.get(index).add(turn);
            }

            /**
             * Takes the next turn step: every player's turn of it, in the order of the ids, once all of them were sent.
             *
             * @return the turns of the step, or {@code null} while a player's turn is missing
             */
            @Override
            public @Nullable List<@NotNull PeerTurn> receiveTurns() {
                return LockstepHub.this.receive(index);
            }
        };
    }

    private @Nullable List<@NotNull PeerTurn> receive(int index) {
        int step = this.received[index];

        for (List<byte[]> turns : this.sent) {
            if (turns.size() <= step) {
                return null;
            }
        }

        List<PeerTurn> turns = new ArrayList<>(this.playerIds.length);

        for (int player = 0; player < this.playerIds.length; player++) {
            turns.add(new PeerTurn(NetworkPeerUtils.getPeer(this.playerIds[player]), this.sent.get(player).get(step)));
        }

        this.received[index]++;

        return turns;
    }
}
