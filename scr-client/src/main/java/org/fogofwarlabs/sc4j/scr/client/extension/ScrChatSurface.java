package org.fogofwarlabs.sc4j.scr.client.extension;

/**
 * The places that show chat texts ({@link ScrChatText#getSurface}).
 */
public enum ScrChatSurface {
    /**
     * The Beacon.Link channel chat pages: the channel chat, the room list and the game creation.
     */
    CHANNEL,
    /**
     * The chat of a game lobby.
     */
    ROOM,
    /**
     * A running game: the message area and the chat history.
     */
    GAME,
    /**
     * The playback of a replay.
     */
    REPLAY
}
