package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine {@link LockstepPeer} of every network player ID: the senders of the turns a {@link LockstepTransport} of the native turn
 * stream receives, and the participants its waiting state awaits. A network player ID is a byte (players {@code 0} to {@code 7}, observers
 * from {@code 0x80}); its peer number is the ID. The live game maps a network player ID to the slot it holds through its player slots, as the
 * native records do.
 */
public final class NetworkPeerUtils {
    /**
     * The number of network player IDs: one byte.
     */
    public static final int NETWORK_ID_COUNT = 0x100;

    private static final @NotNull LockstepPeer @NotNull [] PEERS = new LockstepPeer[NETWORK_ID_COUNT];

    static {
        for (int playerId = 0; playerId < NETWORK_ID_COUNT; playerId++) {
            PEERS[playerId] = new LockstepPeer(playerId);
        }
    }

    /**
     * Returns the peer of a network player ID, the same instance for every call.
     *
     * @param playerId the network player ID, {@code 0} to {@code 255}
     * @return the peer whose number is the network player ID
     * @throws IllegalArgumentException if the ID is not a byte
     */
    public static @NotNull LockstepPeer getPeer(int playerId) {
        if (playerId < 0 || playerId >= NETWORK_ID_COUNT) {
            throw Exceptions.newIllegalArgumentException("Invalid network player id: {0}", playerId);
        }

        return PEERS[playerId];
    }


    private NetworkPeerUtils() {
    }
}
