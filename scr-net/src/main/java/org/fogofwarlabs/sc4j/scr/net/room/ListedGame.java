package org.fogofwarlabs.sc4j.scr.net.room;

import org.jetbrains.annotations.NotNull;

import java.net.InetSocketAddress;

/**
 * A game on the game list of a room client's network ({@link ScrRoomClient#getGames()}): its advertised information and the host's address.
 */
public final class ListedGame {
    private final @NotNull GameInformation information;
    private final @NotNull InetSocketAddress address;
    private final long revision;

    /**
     * Creates a {@link ListedGame} instance.
     *
     * @param information the game's attributes
     * @param address     the host's game socket address
     * @param revision    the revision of the game's record
     */
    public ListedGame(@NotNull GameInformation information, @NotNull InetSocketAddress address, long revision) {
        this.information = information;
        this.address     = address;
        this.revision    = revision;
    }

    /**
     * @return the game's attributes
     */
    public @NotNull GameInformation getInformation() {
        return this.information;
    }

    /**
     * @return the host's game socket address
     */
    public @NotNull InetSocketAddress getAddress() {
        return this.address;
    }

    /**
     * @return the record revision
     */
    public long getRevision() {
        return this.revision;
    }
}
