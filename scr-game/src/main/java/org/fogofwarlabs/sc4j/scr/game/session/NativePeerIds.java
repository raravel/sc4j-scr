package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Maps the participants of an engine network session to the network player IDs of the game's records: each participant's peer to the
 * network player ID its player or observer record holds, the same on every machine. Players hold IDs {@code 0} to {@code 7}, observers
 * the IDs of their observer records ({@link MeleeGameSetup#getObserverSlot}).
 */
public final class NativePeerIds {
    private final @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> playerIds;
    private final @NotNull Map<@NotNull Integer, @NotNull LockstepPeer> peers;
    private final @NotNull List<@NotNull LockstepPeer> orderedPeers;

    private final @NotNull LockstepPeer localPeer;
    private final int localPlayerId;

    /**
     * Creates a {@link NativePeerIds} instance.
     *
     * @param playerIds the network player ID of every participant's peer
     * @param localPeer the local participant's peer
     * @throws IllegalArgumentException if two peers share a network player ID, an ID is not a byte or the local peer has no ID
     */
    public NativePeerIds(@NotNull Map<@NotNull LockstepPeer, @NotNull Integer> playerIds, @NotNull LockstepPeer localPeer) {
        Map<LockstepPeer, Integer> copiedIds = new IdentityHashMap<>();
        Map<Integer, LockstepPeer> copiedPeers = new HashMap<>();

        for (Map.Entry<LockstepPeer, Integer> entry : playerIds.entrySet()) {
            int playerId = entry.getValue();

            if (playerId < 0 || playerId >= NetworkPeerUtils.NETWORK_ID_COUNT) {
                throw Exceptions.newIllegalArgumentException("Invalid network player id: {0}", playerId);
            }

            if (copiedPeers.putIfAbsent(playerId, entry.getKey()) != null) {
                throw Exceptions.newIllegalArgumentException("Network player id {0} is given to two peers.", playerId);
            }

            copiedIds.put(entry.getKey(), playerId);
        }

        Integer localPlayerId = copiedIds.get(localPeer);

        if (localPlayerId == null) {
            throw Exceptions.newIllegalArgumentException("The local peer {0} has no network player id.", localPeer);
        }

        List<LockstepPeer> ordered = new ArrayList<>(copiedIds.keySet());

        ordered.sort(Comparator.comparingInt(LockstepPeer::getNumber));

        this.playerIds    = Collections.unmodifiableMap(copiedIds);
        this.peers        = Collections.unmodifiableMap(copiedPeers);
        this.orderedPeers = List.copyOf(ordered);

        this.localPeer     = localPeer;
        this.localPlayerId = localPlayerId;
    }

    /**
     * @return the peers of every participant, in peer number order
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.orderedPeers;
    }

    /**
     * @return the local participant's peer
     */
    public @NotNull LockstepPeer getLocalPeer() {
        return this.localPeer;
    }

    /**
     * @return the local participant's network player ID
     */
    public int getLocalPlayerId() {
        return this.localPlayerId;
    }

    /**
     * Returns the network player ID of a participant.
     *
     * @param peer the participant's peer
     * @return the network player ID
     * @throws IllegalArgumentException if the peer takes no part in the session
     */
    public int getPlayerId(@NotNull LockstepPeer peer) {
        Integer playerId = this.playerIds.get(peer);

        if (playerId == null) {
            throw Exceptions.newIllegalArgumentException("The peer {0} has no network player id.", peer);
        }

        return playerId;
    }

    /**
     * Finds the participant of a network player ID.
     *
     * @param playerId the network player ID
     * @return the participant's peer, or {@code null} if no participant holds the ID
     */
    public @Nullable LockstepPeer findPeer(int playerId) {
        return this.peers.get(playerId);
    }
}
