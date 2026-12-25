package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds a network of the room tests that lists no game and opens no socket. The test extension ({@link ScrRoomTestExtension}) creates
 * session rules for a network of engine sessions only.
 */
final class ScrRoomTestProvider implements NetworkProvider {
    private final boolean engineSessions;

    /**
     * Creates a {@link ScrRoomTestProvider} instance.
     *
     * @param engineSessions {@code true} if the test extension creates session rules for the network, {@code false} otherwise
     */
    ScrRoomTestProvider(boolean engineSessions) {
        this.engineSessions = engineSessions;
    }

    /**
     * @return {@code true} if the test extension creates session rules for the network, {@code false} otherwise
     */
    boolean hasEngineSessions() {
        return this.engineSessions;
    }

    /**
     * Lists the games found on the network, except the one this client hosts.
     *
     * @return an empty list
     */
    @Override
    public @NotNull List<ListedGame> getGames() {
        return List.of();
    }

    /**
     * @return {@code null}: the network connects to no game
     */
    @Override
    public @Nullable ListedGame getConnectedGame() {
        return null;
    }

    /**
     * @return {@code null}: the network connects to no game
     */
    @Override
    public ProviderSession.@Nullable JoinState getConnectionFailure() {
        return null;
    }

    /**
     * @return {@code true}: the network hosts no game
     */
    @Override
    public boolean isReadyToStart() {
        return true;
    }

    /**
     * @return {@code null}: the network does not fail
     */
    @Override
    public @Nullable LinkFailure getFailure() {
        return null;
    }

    /**
     * Sets the player's presence record, publishing it or updating it, on a network that shows presences: none here.
     *
     * @param record the presence record
     */
    @Override
    public void setPresence(@NotNull LanRecord record) {
    }

    /**
     * Sets the hosted game's record, publishing the game or updating it: none here.
     *
     * @param record the game record
     * @param port   the game socket's local port
     */
    @Override
    public void setGame(@NotNull LanRecord record, int port) {
    }


    /**
     * Withdraws the hosted game of the given name: none here.
     *
     * @param name the game name
     */
    @Override
    public void withdraw(@NotNull String name) {
    }

    /**
     * Opens the socket of a hosted or joined game on this network.
     *
     * @param port the local UDP port on the local network
     * @return never
     * @throws IOException if called, as the network opens no socket
     */
    @Override
    public @NotNull GameProxySocket openGameSocket(int port) throws IOException {
        throw Exceptions.newIOException("The test network opens no game socket on the port {0}.", port);
    }

    /**
     * Starts making the host of a listed game reachable for the game socket: none here.
     *
     * @param game the game
     */
    @Override
    public void connect(@NotNull ListedGame game) {
    }

    /**
     * Carries out the network's due work without waiting: none here.
     */
    @Override
    public void update() {
    }


    /**
     * Closes the network: it withdraws what it published and closes its sockets; none here.
     */
    @Override
    public void close() {
    }
}
