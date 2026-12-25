package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Brings a {@link NetworkGame} to the start of an SC:R game room on the engine lobby. The source polls the room's lobby on a network view
 * ({@link LockedGameNetwork}); once the lobby started, its start is the lobby's with the resolved room ({@link ScrRoomResolution}): each member
 * in the slot the native start resolves for it and the observers in none. The start and its resolution are created once, from the room's lobby
 * table, which a room guest reads from the map before the start.
 * <p>
 * A start whose datagrams carry a tag of the room key is refused; only a network that authenticates its datagrams itself (Beacon.Link) plays the
 * room's game.
 *
 * @param <A> the type of the network's addresses
 */
public final class ScrGameStartSource<A> implements GameStartSource<A> {
    private final @NotNull GameLobby<A> lobby;
    private final @NotNull GameNetwork<A> network;
    private final @NotNull EngineGameRoom room;

    private @Nullable ScrRoomResolution resolution;
    private @Nullable NetworkGameStart<A> start;

    /**
     * Creates a {@link ScrGameStartSource} instance.
     *
     * @param lobby   the room's lobby, which the source polls and closes
     * @param network the network of the lobby and the game, a view whose owner keeps the network open
     * @param room    the room of the lobby, whose lobby table resolves the start
     */
    public ScrGameStartSource(@NotNull GameLobby<A> lobby, @NotNull GameNetwork<A> network, @NotNull EngineGameRoom room) {
        this.lobby   = lobby;
        this.network = network;
        this.room    = room;

        this.resolution = null;
        this.start      = null;
    }

    /**
     * @return the room's lobby
     */
    public @NotNull GameLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the room of the lobby
     */
    public @NotNull EngineGameRoom getRoom() {
        return this.room;
    }

    /**
     * @return the network of the game
     */
    @Override
    public @NotNull GameNetwork<A> getNetwork() {
        return this.network;
    }

    /**
     * @return the native start of the started room, or {@code null} before the start of the game and its resolution ({@link #getStart()})
     */
    public @Nullable ScrRoomResolution getResolution() {
        this.getStart();

        return this.resolution;
    }

    /**
     * @return the started game, the same on every machine, or {@code null} before the start
     * @throws IllegalStateException if the lobby's start carries a room key
     */
    @Override
    public @Nullable NetworkGameStart<A> getStart() {
        NetworkGameStart<A> started = this.lobby.getStart();
        ScrRoomTable table = this.room.getTable();

        if (this.start != null || started == null || !table.isMapKnown()) {
            return this.start;
        }

        if (started.isAuthenticatedByRoomKey()) {
            throw Exceptions.newIllegalStateException("The start of an SC:R room needs a network that authenticates its datagrams itself.");
        }

        ScrRoomResolution resolved = new ScrRoomResolution(started.getRoom(), table, (int) started.getSetup().getSeed());

        this.resolution = resolved;
        this.start      = new NetworkGameStart<>(started.getSessionId(), null, started.getRules(), started.getSetup(), resolved.createResolvedRoom(),
                                                 started.getRoutes(), started.getLocalPeer());

        return this.start;
    }

    /**
     * Creates the network player IDs of the started game's participants at this machine.
     *
     * @return the created {@link NativePeerIds} instance
     * @throws IllegalStateException if the game has not started
     */
    public @NotNull NativePeerIds createPeerIds() {
        NetworkGameStart<A> started = this.getStart();
        ScrRoomResolution resolved = this.resolution;

        if (started == null || resolved == null) {
            throw Exceptions.newIllegalStateException("The game of the room has not started.");
        }

        return new NativePeerIds(resolved.getPlayerIds(), started.getLocalPeer());
    }


    /**
     * Handles the waiting messages of the source. After the start the source keeps answering while it is polled until the start reached every
     * participant, and leaves the connections to the peers to the game.
     *
     * @throws IOException if the network fails
     */
    @Override
    public void poll() throws IOException {
        this.lobby.poll();
    }

    /**
     * Closes the source and what it opened on the network. Before the start this machine leaves the room. A port that cannot be closed is
     * logged and ignored; calling it again does nothing.
     */
    @Override
    public void close() {
        this.lobby.close();
    }
}
