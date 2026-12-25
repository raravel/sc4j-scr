package org.fogofwarlabs.sc4j.scr.net.room;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The game messages of a running network game: the chat and whisper packets the players and observers send each other, addressed by their
 * network player IDs. The local participant never receives its own packets.
 * <p>
 * The game thread calls it.
 */
public interface ScrGameChat {
    /**
     * A received game message: the sender's network player ID and the packet.
     */
    final class Message {
        private final int sender;
        private final byte @NotNull [] data;

        /**
         * Creates a {@link Message} instance.
         *
         * @param sender the sender's network player ID
         * @param data   the packet
         */
        public Message(int sender, byte @NotNull [] data) {
            this.sender = sender;
            this.data   = data;
        }

        /**
         * @return the sender's network player ID
         */
        public int getSender() {
            return this.sender;
        }

        /**
         * @return the packet
         */
        public byte @NotNull [] getData() {
            return this.data;
        }
    }

    /**
     * Sends a packet to every other participant.
     *
     * @param packet the packet
     * @return {@code true} if the packet was sent, {@code false} if the game's network is gone
     */
    boolean sendToAll(byte @NotNull [] packet);

    /**
     * Sends a packet to chosen participants; the local participant and an ID no participant holds are skipped.
     *
     * @param packet    the packet
     * @param playerIds the recipients' network player IDs
     * @return {@code true} if the packet was sent, {@code false} if the game's network is gone
     */
    boolean send(byte @NotNull [] packet, int @NotNull [] playerIds);

    /**
     * Takes the received packets.
     *
     * @return the packets in arrival order, empty once the game's network is gone
     */
    @NotNull List<@NotNull Message> receive();

    /**
     * @return the participants with a known network player ID, the local one included, or {@code 0} once the game's network is gone
     */
    int getPlayerCount();
}
