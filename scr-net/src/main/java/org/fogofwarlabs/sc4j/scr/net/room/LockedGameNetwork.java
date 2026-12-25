package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows a network that another owner polls and closes as a network of its own, for a protocol that runs on another thread than the owner's:
 * every call takes a lock, the monitor the owner holds while it polls the network. The ports this view opens send, receive and close under
 * the lock, and so does the reachability. Closing the view closes only the ports it opened; the network stays open for its owner.
 *
 * @param <A> the type of the network's addresses
 */
public final class LockedGameNetwork<A> implements GameNetwork<A> {
    private static final @NotNull Logger LOGGER = Logger.of(LockedGameNetwork.class);

    /**
     * Sends, receives and closes a port of the network under the lock.
     */
    private final class LockedLink implements DatagramLink<A> {
        private final @NotNull DatagramLink<A> link;
        private final int port;

        private LockedLink(@NotNull DatagramLink<A> link, int port) {
            this.link = link;
            this.port = port;
        }

        /**
         * @return the longest datagram the link carries, in bytes
         */
        @Override
        public int getMaximumDatagramLength() {
            synchronized (LockedGameNetwork.this.lock) {
                return this.link.getMaximumDatagramLength();
            }
        }


        /**
         * Sends one datagram: the remaining bytes of the buffer.
         *
         * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
         * @param target   the receiver's address
         * @throws IOException if the link is closed or the datagram cannot be sent
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
            synchronized (LockedGameNetwork.this.lock) {
                this.link.send(datagram, target);
            }
        }

        /**
         * Receives the next waiting datagram into the buffer, from its position; a datagram longer than the remaining space is cut. Returns at once
         * when none is waiting.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender's address, or {@code null} if no datagram is waiting
         * @throws IOException if the link is closed
         */
        @Override
        public @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException {
            synchronized (LockedGameNetwork.this.lock) {
                return this.link.receive(buffer);
            }
        }

        /**
         * Closes the link; it receives and sends nothing afterwards.
         *
         * @throws IOException if the link cannot be closed
         */
        @Override
        public void close() throws IOException {
            synchronized (LockedGameNetwork.this.lock) {
                LockedGameNetwork.this.links.remove(this);
                this.link.close();
            }
        }
    }

    /**
     * Tells the network's reachability and holds its connections under the lock.
     */
    private final class LockedReachability implements PeerReachability<A> {
        private final @NotNull PeerReachability<A> reachability;

        private LockedReachability(@NotNull PeerReachability<A> reachability) {
            this.reachability = reachability;
        }

        /**
         * @param peer the peer's address
         * @return whether the peer can be reached now
         */
        @Override
        public @NotNull Reachability getReachability(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                return this.reachability.getReachability(peer);
            }
        }

        /**
         * @param peer the peer's address
         * @return {@code true} if the datagrams to the peer go through a relay, {@code false} otherwise
         */
        @Override
        public boolean isRelayed(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                return this.reachability.isRelayed(peer);
            }
        }

        /**
         * Returns the round trip time last measured on the connection to a peer.
         *
         * @param peer the peer's address
         * @return the round trip time in milliseconds, or {@link PeerReachability#UNKNOWN_ROUND_TRIP} if the network measured none to the peer
         */
        @Override
        public long getRoundTripMillis(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                return this.reachability.getRoundTripMillis(peer);
            }
        }


        /**
         * Connects a peer: the network opens what it needs to reach it. Connecting a peer again does nothing more while its connection is open or
         * opening; a peer whose connection failed or was closed gets a new one.
         *
         * @param peer the peer's address
         * @throws IllegalArgumentException if the address is the network's own
         * @throws IllegalStateException    if the network cannot hold another connection or is closed
         */
        @Override
        public void connect(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                this.reachability.connect(peer);
            }
        }

        /**
         * Keeps a peer: connects it ({@link #connect}), and from then on the network opens the connection again whenever it is lost, until the peer
         * is released ({@link #release}) or disconnected. A running game keeps its participants until they depart.
         *
         * @param peer the peer's address
         * @throws IllegalStateException if the network cannot hold another connection or is closed
         */
        @Override
        public void keep(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                this.reachability.keep(peer);
            }
        }

        /**
         * Releases a kept peer: the network stops opening its connection again. Releasing a peer that is not kept does nothing.
         *
         * @param peer the peer's address
         */
        @Override
        public void release(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                this.reachability.release(peer);
            }
        }

        /**
         * Disconnects a peer and closes its connection; a kept peer is released. Disconnecting a peer that is not connected does nothing.
         *
         * @param peer the peer's address
         */
        @Override
        public void disconnect(@NotNull A peer) {
            synchronized (LockedGameNetwork.this.lock) {
                this.reachability.disconnect(peer);
            }
        }
    }


    private final @NotNull GameNetwork<A> network;
    private final @NotNull Object lock;

    private final @NotNull PeerReachability<A> reachability;
    private final @NotNull List<@NotNull LockedLink> links;

    private boolean closed;

    /**
     * Creates a {@link LockedGameNetwork} instance.
     *
     * @param network the network, which its owner polls and closes
     * @param lock    the monitor the owner holds while it polls the network
     */
    public LockedGameNetwork(@NotNull GameNetwork<A> network, @NotNull Object lock) {
        this.network = network;
        this.lock    = lock;

        this.reachability = new LockedReachability(network.getReachability());
        this.links        = new ArrayList<>();

        this.closed = false;
    }

    /**
     * @return this machine's address on the network
     */
    @Override
    public @NotNull A getLocalAddress() {
        synchronized (this.lock) {
            return this.network.getLocalAddress();
        }
    }

    /**
     * @return the wire form of the network's addresses
     */
    @Override
    public @NotNull AddressCodec<A> getAddressCodec() {
        synchronized (this.lock) {
            return this.network.getAddressCodec();
        }
    }

    /**
     * @return whether the peers can be reached, and the connections to them
     */
    @Override
    public @NotNull PeerReachability<A> getReachability() {
        return this.reachability;
    }

    /**
     * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is opened,
     * so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A game port
     * that carries the room key tag carries {@value org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
     *
     * @return the longest datagram a port carries, in bytes
     */
    @Override
    public int getMaximumDatagramLength() {
        synchronized (this.lock) {
            return this.network.getMaximumDatagramLength();
        }
    }

    /**
     * @return {@code true} if the network authenticates every datagram of its ports itself (an encrypted channel), {@code false} if any machine that reaches the network's address can send a datagram to a port
     */
    @Override
    public boolean isAuthenticated() {
        synchronized (this.lock) {
            return this.network.isAuthenticated();
        }
    }


    /**
     * Opens a port of the network: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
     *
     * @param port the port number, {@code 0} to {@value org.fogofwarlabs.sc4j.net.DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the network is closed
     */
    @Override
    public @NotNull DatagramLink<A> openPort(int port) {
        synchronized (this.lock) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The network view is closed.");
            }

            LockedLink link = new LockedLink(this.network.openPort(port), port);

            this.links.add(link);

            return link;
        }
    }

    /**
     * Carries out the network's own work between the protocols' polls: a network over connections maintains them. A network of plain
     * sockets does nothing.
     *
     * @throws IOException if the network fails
     */
    @Override
    public void poll() throws IOException {
        synchronized (this.lock) {
            this.network.poll();
        }
    }

    /**
     * Closes the ports this view opened; the network stays open for its owner. A port that cannot be closed is logged and ignored; calling it
     * again does nothing.
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) {
                return;
            }

            this.closed = true;

            for (LockedLink link : List.copyOf(this.links)) {
                try {
                    link.close();
                } catch (IOException exception) {
                    LOGGER.warning("NETWORK VIEW: the port {0} cannot be closed: {1}", link.port, exception.getMessage());
                }
            }
        }
    }
}
