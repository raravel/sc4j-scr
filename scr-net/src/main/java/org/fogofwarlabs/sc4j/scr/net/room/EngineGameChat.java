package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessage;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The game messages of an engine network game: the network game's messages ({@link PeerMessages}) on the channel {@value #CHANNEL}, each
 * participant addressed by its network player ID ({@link NativePeerIds}).
 * <p>
 * The game thread that polls the network game calls it.
 *
 * @param <A> the type of the network's addresses
 */
public final class EngineGameChat<A> implements ScrGameChat {
    /**
     * The message channel of the game messages: the first channel of a game.
     */
    public static final int CHANNEL = PeerMessages.FIRST_GAME_CHANNEL;

    private final @NotNull NetworkGame<A> game;
    private final @NotNull NativePeerIds peerIds;

    /**
     * Creates an {@link EngineGameChat} instance.
     *
     * @param game    the started network game
     * @param peerIds the network player IDs of the game's participants
     */
    public EngineGameChat(@NotNull NetworkGame<A> game, @NotNull NativePeerIds peerIds) {
        this.game    = game;
        this.peerIds = peerIds;
    }

    /**
     * @return the network game's messages, or {@code null} before the start or once this machine left
     */
    private @Nullable PeerMessages<A> findMessages() {
        PeerMessages<A> messages = this.game.getMessages();

        return messages == null || messages.isLeft() ? null : messages;
    }

    /**
     * Sends a packet to every other participant that did not depart.
     *
     * @param packet the packet
     * @return {@code true} if the packet was sent, {@code false} before the start or once this machine left
     */
    @Override
    public boolean sendToAll(byte @NotNull [] packet) {
        PeerMessages<A> messages = this.findMessages();

        if (messages == null) {
            return false;
        }

        messages.sendToAll(CHANNEL, packet);

        return true;
    }

    /**
     * Sends a packet to the participants of chosen network player IDs; the local participant and an ID no participant holds are skipped.
     *
     * @param packet    the packet
     * @param playerIds the recipients' network player IDs
     * @return {@code true} if the packet was sent, {@code false} before the start or once this machine left
     */
    @Override
    public boolean send(byte @NotNull [] packet, int @NotNull [] playerIds) {
        PeerMessages<A> messages = this.findMessages();

        if (messages == null) {
            return false;
        }

        List<LockstepPeer> recipients = new ArrayList<>();

        for (int playerId : playerIds) {
            LockstepPeer peer = this.peerIds.findPeer(playerId);

            if (peer != null && peer != this.peerIds.getLocalPeer()) {
                recipients.add(peer);
            }
        }

        if (!recipients.isEmpty()) {
            messages.send(CHANNEL, packet, recipients);
        }

        return true;
    }

    /**
     * Takes the received packets of the channel, each with its sender's network player ID.
     *
     * @return the packets in arrival order, empty before the start or once this machine left
     */
    @Override
    public @NotNull List<@NotNull Message> receive() {
        PeerMessages<A> messages = this.findMessages();
        List<Message> received = new ArrayList<>();

        if (messages == null) {
            return received;
        }

        for (PeerMessage message = messages.receive(CHANNEL); message != null; message = messages.receive(CHANNEL)) {
            received.add(new Message(this.peerIds.getPlayerId(message.getSender()), message.getBytes()));
        }

        return received;
    }

    /**
     * @return the participants that did not depart from the messages, the local one included, or {@code 0} before the start or once this machine left
     */
    @Override
    public int getPlayerCount() {
        PeerMessages<A> messages = this.findMessages();

        if (messages == null) {
            return 0;
        }

        int players = 0;

        for (LockstepPeer peer : messages.getPeers()) {
            if (!messages.isDeparted(peer)) {
                players++;
            }
        }

        return players;
    }
}
