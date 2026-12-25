package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameChat;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Sends and receives the game messages of a LAN game as native game messages of the LAN client's provider session, under the client's lock.
 */
public final class LanGameChat implements ScrGameChat {
    /**
     * The provider session's target of every other player ({@link ProviderSession#sendMessage}).
     */
    private static final int EVERY_OTHER_PLAYER = -2;

    private final @NotNull LanClient client;

    /**
     * Creates a {@link LanGameChat} instance.
     *
     * @param client the LAN client whose provider session the game runs on
     */
    public LanGameChat(@NotNull LanClient client) {
        this.client = client;
    }

    /**
     * Sends a packet to every other player of the provider session.
     *
     * @param packet the packet
     * @return {@code true} if the packet was sent, {@code false} otherwise
     */
    @Override
    public boolean sendToAll(byte @NotNull [] packet) {
        synchronized (this.client) {
            ProviderSession session = this.client.getSession();

            if (session == null) {
                return false;
            }

            session.sendMessage(EVERY_OTHER_PLAYER, packet);

            return true;
        }
    }

    /**
     * Sends a packet to chosen players of the provider session, one game message each; the local player is skipped.
     *
     * @param packet    the packet
     * @param playerIds the recipients' network player IDs
     * @return {@code true} if the packet was sent, {@code false} otherwise
     */
    @Override
    public boolean send(byte @NotNull [] packet, int @NotNull [] playerIds) {
        synchronized (this.client) {
            ProviderSession session = this.client.getSession();

            if (session == null) {
                return false;
            }

            int self = session.getLocalId();

            for (int playerId : playerIds) {
                if (playerId != self) {
                    session.sendMessage(playerId, packet);
                }
            }

            return true;
        }
    }

    /**
     * Takes the provider session's received game messages.
     *
     * @return the messages in the session's order, empty without a provider session
     */
    @Override
    public @NotNull List<@NotNull Message> receive() {
        List<Message> messages = new ArrayList<>();

        synchronized (this.client) {
            ProviderSession session = this.client.getSession();

            if (session == null) {
                return messages;
            }

            for (ProviderSession.Message message = session.receiveMessage(); message != null; message = session.receiveMessage()) {
                messages.add(new Message(message.getSender(), message.getData()));
            }
        }

        return messages;
    }

    /**
     * @return the local player and the provider session's peers with a known network player ID, or {@code 0} without a provider session
     */
    @Override
    public int getPlayerCount() {
        synchronized (this.client) {
            ProviderSession session = this.client.getSession();

            if (session == null) {
                return 0;
            }

            int players = 1;

            for (ProviderPeer peer : session.getPeers()) {
                if (peer.getId() != ProviderPeer.UNKNOWN_ID) {
                    players++;
                }
            }

            return players;
        }
    }
}
