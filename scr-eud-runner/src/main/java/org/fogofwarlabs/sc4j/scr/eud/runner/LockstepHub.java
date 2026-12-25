package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.scr.game.session.TurnRate;
import org.fogofwarlabs.sc4j.scr.game.session.TurnRateTransport;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.session.NetworkPeerUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The turn streams of a network game whose players all run in this process: every player's sent turns are kept in order, and a player
 * receives its next turn step once every player has sent the turn of that step. With one {@link #transport} per player, several
 * {@link org.fogofwarlabs.sc4j.scr.game.session.LiveGame}s are one LAN game without a socket. It is not thread-safe: the runner steps every
 * game on one thread.
 * <p>
 * A player departs ({@link #depart}) as the LAN transport ({@code LanTurnTransport}) reports a departure: the others still take every turn
 * the player sent, then at the next step its Leave Game command, recorded as its own and placed before the step's turns, and from then on
 * the steps go on without it.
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
     * The step at which each player's departure takes effect, {@code -1} while it plays.
     */
    private final int @NotNull [] departureSteps;
    /**
     * The reason byte of each departed player's Leave Game command.
     */
    private final int @NotNull [] departureReasons;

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
        this.departureSteps   = new int[playerIds.length];
        this.departureReasons = new int[playerIds.length];
        Arrays.fill(this.departureSteps, -1);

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
     * @param index the player's index in the ids given at creation
     * @return whether the player departed
     */
    boolean hasDeparted(int index) {
        return this.departureSteps[index] >= 0;
    }

    /**
     * Makes a player depart: the others take the turns it sent so far, then its Leave Game command with the reason byte, and stop waiting for
     * it. Its later turns are discarded. A player that already departed stays as it is.
     *
     * @param index  the player's index in the ids given at creation
     * @param reason the reason byte of the Leave Game command ({@code 3} a departure, {@code 6} a drop)
     */
    void depart(int index, int reason) {
        if (index < 0 || index >= this.playerIds.length) {
            throw new IndexOutOfBoundsException(index);
        }

        if (this.departureSteps[index] >= 0) {
            return;
        }

        this.departureSteps[index]   = this.sent.get(index).size();
        this.departureReasons[index] = reason;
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

        interface Rated extends LockstepTransport, TurnRateTransport {}
        return new Rated() {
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
                if (!LockstepHub.this.hasDeparted(index)) {
                    LockstepHub.this.sent.get(index).add(turn);
                }
            }

            /**
             * Leaves the game: the other players take the local player's departure once they received every turn it sent.
             *
             * @param reason the departure reason, whose low byte is the Leave Game command's
             */
            @Override
            public void leave(org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason reason) {
                LockstepHub.this.depart(index, reason.getCode() & 0xFF);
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

        for (int player = 0; player < this.playerIds.length; player++) {
            if (!this.playsAt(player, step)) {
                continue;
            }

            if (this.sent.get(player).size() <= step) {
                return null;
            }
        }

        List<PeerTurn> turns = new ArrayList<>(this.playerIds.length);

        // As the LAN transport: the departures that take effect in this step come first, each recorded as the departed player's command.
        for (int player = 0; player < this.playerIds.length; player++) {
            if (this.departureSteps[player] == step) {
                byte[] payload = ReplayCommandCodecs.encodeValue(ReplayCommandIds.LEAVE_GAME, this.departureReasons[player]);

                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(this.playerIds[player]),
                                       ReplayCommandCodecs.prefixType(ReplayCommandIds.LEAVE_GAME, payload)));
            }
        }

        for (int player = 0; player < this.playerIds.length; player++) {
            if (this.playsAt(player, step)) {
                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(this.playerIds[player]), this.sent.get(player).get(step)));
            }
        }

        this.received[index]++;

        return turns;
    }

    /**
     * @return whether a player's turn belongs to a step: it has not departed, or its departure takes effect at a later step
     */
    private boolean playsAt(int player, int step) {
        int departure = this.departureSteps[player];

        return departure < 0 || step < departure;
    }
}
