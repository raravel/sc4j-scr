package org.fogofwarlabs.sc4j.scr.client.extension;

/**
 * The kinds of chat texts a chat surface shows ({@link ScrChatText#getKind}).
 */
public enum ScrChatKind {
    /**
     * A line a player said.
     */
    SAY,
    /**
     * An emote: the text starts with the player's name.
     */
    EMOTE,
    /**
     * A whisper another player sent.
     */
    WHISPER
}
