package org.fogofwarlabs.sc4j.scr.net.beaconlink;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.net.lobby.MeshCheck;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.discovery.RoomList;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.GameInformation;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Holds the Beacon.Link network of SC:R games: a Beacon.Link session of the SC:R mod's identity, whose room list ({@link RoomList} over a
 * {@link LinkRoomDirectory}) is the game list (rooms of other mods are never listed), whose published room is the hosted game, and whose
 * overlay carries the game socket's datagrams unchanged on its own port ({@value #STORM_PORT}). There is no LAN discovery and no broadcast.
 * <p>
 * Every participant of a game has one IPv4 address of the shared address space {@code 100.64.0.0/10} and a port, the same on every machine
 * ({@link StormAddressBook}): the host's is derived from its key ({@link #getAddress}), and the host assigns each joiner the first free address
 * derived from the joiner's key. The game socket maps these addresses to the participants of the game and back; a datagram for an address of
 * no participant of the game is lost.
 * <p>
 * The host of a game adds every participant whose join its room accepted to its overlay, and sends the room's members with their addresses
 * on the room port ({@value #ROOM_PORT}) together with the game's record (the attributes the LAN discovery advertises). Every member takes
 * the member list as the whole truth: the listed members are the peers of its {@link MeshCheck}, which adds them to its overlay (a full mesh,
 * in which a pair without a direct path finds a relay among the members) and removes the members the host does not list. Every member
 * reports to the host the members its channels are open to, and the host's game may start only when every member pair is connected, directly
 * or through a relay ({@link #isReadyToStart()}). A joiner's host is reachable once its channel is open and its record arrived.
 * <p>
 * In the lobby a member whose channel closed leaves the game. From the game's start ({@link #onGameStarted()}) until the game socket closes,
 * the overlay keeps every participant of the game ({@link LinkOverlay#keepParticipant}): a closed channel is opened again, and only the game's
 * report of a player's departure ({@link #onPlayerDeparted}) releases the player. The provider owns the session and closes it; it is used
 * under the client's lock.
 */
public final class BeaconLinkProvider implements NetworkProvider {
    /**
     * The overlay port of the SC:R Storm session, which carries the game socket's datagrams.
     */
    public static final int STORM_PORT = GameNetwork.FIRST_MOD_PORT;
    /**
     * The overlay port of the room messages from the host of a game to its members.
     */
    public static final int ROOM_PORT = GameNetwork.FIRST_MOD_PORT + 1;

    private static final @NotNull Logger LOGGER = Logger.of(BeaconLinkProvider.class);

    /**
     * The time between two room searches while the game list is open, in milliseconds.
     */
    private static final long SEARCH_INTERVAL_MILLISECONDS = 1000L;
    /**
     * The time between two room messages of a host to its members, in milliseconds.
     */
    private static final long ANNOUNCE_INTERVAL_MILLISECONDS = 500L;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;
    /**
     * The data a listed game shows for a room without {@link ScrRoomData}: no type, subtype, speed or map size.
     */
    private static final @NotNull ScrRoomData NO_ROOM_DATA = new ScrRoomData(0, 0, 0, 0, 0);

    /**
     * A game datagram the game link holds for the game socket, with its sender's address in the game.
     */
    private static final class HeldDatagram {
        private final @NotNull InetSocketAddress source;
        private final byte @NotNull [] payload;

        private HeldDatagram(@NotNull InetSocketAddress source, byte @NotNull [] payload) {
            this.source  = source;
            this.payload = payload;
        }
    }

    /**
     * Carries the game socket's datagrams on the Storm port, addressed by the participants' addresses.
     */
    private final class GameLink implements DatagramLink<@NotNull InetSocketAddress> {
        private final @NotNull LinkRoomDirectory directory;
        /**
         * The full mesh check of the game's members: a host keeps the members' reports of the members their channels are open to, a joiner
         * connects the members its host names and reports the ones it reaches.
         */
        private final @NotNull MeshCheck<@NotNull LinkParticipant> mesh;

        private final @NotNull DatagramLink<@NotNull LinkParticipant> stormPort;
        private final @NotNull DatagramLink<@NotNull LinkParticipant> roomPort;

        /**
         * The datagrams taken from the Storm port before their senders left the game, which the game socket receives first.
         */
        private final @NotNull Deque<@NotNull HeldDatagram> held;

        private GameLink(@NotNull LinkNetwork network,
                         @NotNull DatagramLink<@NotNull LinkParticipant> stormPort, @NotNull DatagramLink<@NotNull LinkParticipant> roomPort) {
            this.directory = new LinkRoomDirectory(network, new MemberAdmission());
            this.mesh      = new MeshCheck<>(network.getReachability());

            this.stormPort = stormPort;
            this.roomPort  = roomPort;

            this.held = new ArrayDeque<>();
        }

        /**
         * Sends one datagram: the remaining bytes of the buffer.
         *
         * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
         * @param target   the receiver's address
         * @throws IOException if the link is closed or the datagram cannot be sent
         * @implSpec A datagram for an address of no participant of the game is lost, as on a network without that address.
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
            synchronized (BeaconLinkProvider.this) {
                LinkParticipant participant = BeaconLinkProvider.this.book.findParticipant(target);

                if (participant == null) {
                    return;
                }

                if (datagram.remaining() > this.stormPort.getMaximumDatagramLength()) {
                    throw Exceptions.newIOException("A game datagram of {0} bytes is longer than the overlay carries.", datagram.remaining());
                }

                this.stormPort.send(datagram, participant);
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
        public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            synchronized (BeaconLinkProvider.this) {
                HeldDatagram first = this.held.pollFirst();

                if (first != null) {
                    buffer.put(first.payload, 0, Math.min(first.payload.length, buffer.remaining()));

                    return first.source;
                }

                int start = buffer.position();

                while (true) {
                    LinkParticipant sender = this.stormPort.receive(buffer);

                    if (sender == null) {
                        return null;
                    }

                    InetSocketAddress address = BeaconLinkProvider.this.book.findAddress(sender);

                    if (address != null) {
                        return address;
                    }

                    buffer.position(start);
                }
            }
        }

        /**
         * @return the longest datagram the link carries, in bytes
         * @implSpec Returns the Storm port's length.
         */
        @Override
        public int getMaximumDatagramLength() {
            return this.stormPort.getMaximumDatagramLength();
        }

        /**
         * Closes the link; it receives and sends nothing afterwards.
         *
         * @implSpec Ends the game's use of the network: removes the game's participants from the overlay, closes both ports and withdraws a
         *         hosted room.
         */
        @Override
        public void close() {
            synchronized (BeaconLinkProvider.this) {
                BeaconLinkProvider.this.closeGame(this);
            }
        }

        /**
         * Moves every datagram waiting at the Storm port, including those the closed channels of leaving participants still hold, into the
         * link's queue with its sender's address. A datagram whose sender has no address is dropped.
         *
         * @throws IOException if the Storm port is closed
         */
        private void holdWaitingDatagrams() throws IOException {
            ByteBuffer buffer = ByteBuffer.allocate(this.stormPort.getMaximumDatagramLength());

            for (LinkParticipant sender = this.stormPort.receive(buffer); sender != null; sender = this.stormPort.receive(buffer.clear())) {
                InetSocketAddress address = BeaconLinkProvider.this.book.findAddress(sender);

                if (address != null) {
                    this.held.addLast(new HeldDatagram(address, Arrays.copyOf(buffer.array(), buffer.position())));
                }
            }
        }
    }

    /**
     * Admits the members of the hosted room: the room takes at most {@link StormRoomMessage#MAXIMUM_MEMBERS} members and no new member once its
     * game started, and gives each new member a free Storm address ({@link StormAddressBook#findFreeAddress}), which it records before the room's
     * directory adds the member to the overlay and frees again when the overlay cannot take the member.
     */
    private final class MemberAdmission implements LinkAdmission {
        /**
         * Decides on a participant whose join a published room accepted. A game that assigns data to its members assigns it here, before it admits
         * the participant.
         *
         * @param room    the published room the participant joined
         * @param channel the participant's open channel, naming the participant ({@link ParticipantChannel#getPeer})
         * @return {@code true} to admit the participant, {@code false} to refuse it
         * @implSpec Admits a member that joins again; records a new member with a free Storm address, or refuses it past the member cap, in a
         *         started game or without a free address.
         */
        @Override
        public boolean admit(@NotNull HostedRoom room, @NotNull ParticipantChannel channel) {
            BeaconLinkProvider provider = BeaconLinkProvider.this;
            LinkParticipant peer = channel.getPeer();

            if (provider.members.contains(peer)) {
                return true;
            }

            // A started game takes no new member.
            InetSocketAddress address = provider.gameRunning ? null
                                                             : provider.book.findFreeAddress(peer, getAddress(provider.session.getParticipant()));
            LinkParticipant holder = address == null ? null : provider.book.findParticipant(address);

            if (provider.members.size() >= StormRoomMessage.MAXIMUM_MEMBERS || address == null || holder != null && !holder.equals(peer)) {
                return false;
            }

            LOGGER.info("BEACON.LINK MEMBER JOINED: " + peer);
            provider.book.put(peer, address);
            provider.members.add(peer);

            provider.membersAdmitted = true;

            return true;
        }

        /**
         * Called when a participant this admission admitted cannot join the overlay, for example because the session holds the most channels it
         * allows: the directory has closed its channel. A game that assigned data to the participant in {@link #admit} releases it here. The default
         * does nothing.
         *
         * @param room    the published room the participant joined
         * @param channel the participant's closed channel
         * @param failure why the overlay did not take the participant
         * @implSpec Takes the participant out of the members and frees its Storm address.
         */
        @Override
        public void onAdmissionFailed(@NotNull HostedRoom room, @NotNull ParticipantChannel channel, @NotNull RuntimeException failure) {
            BeaconLinkProvider provider = BeaconLinkProvider.this;
            LinkParticipant peer = channel.getPeer();

            LOGGER.warning("BEACON.LINK MEMBER NOT ADDED: " + peer + ": " + failure.getMessage());
            provider.members.remove(peer);
            provider.book.remove(peer);
        }
    }

    /**
     * Returns the first derived address of a participant: its address in the SC:R games over Beacon.Link it hosts, and the first address a host
     * tries for it when it joins. The address derives from the participant's wire form (its player key and connection number) and is the same
     * on every machine. The host of a game gives a joiner whose address is taken its next free derived address.
     *
     * @param participant the participant
     * @return the address
     */
    public static @NotNull InetSocketAddress getAddress(@NotNull LinkParticipant participant) {
        return StormAddressBook.deriveAddress(participant, 0);
    }

    /**
     * Creates a {@link ListedGame} instance that lists a room: its description and its {@link ScrRoomData} at the host's address.
     *
     * @param room the room
     * @return the created {@link ListedGame} instance
     */
    private static @NotNull ListedGame createGame(@NotNull FoundRoom<LinkParticipant> room) {
        RoomDescription description = room.getDescription();
        ScrRoomData data = ScrRoomData.decode(description.getModData());
        ScrRoomData shown = data == null ? NO_ROOM_DATA : data;
        GameInformation information = new GameInformation(description.getRoomName(), "",
                                                          shown.getGameType(), shown.getSubtype(),
                                                          shown.getSpeed(), 0,
                                                          description.getMemberCount(), description.getCapacity(), 0,
                                                          0, 0,
                                                          0,
                                                          0,
                                                          0, 0,
                                                          false, false,
                                                          0L,
                                                          description.getMapName(), "",
                                                          0L, 0L,
                                                          "",
                                                          0,
                                                          shown.getMapWidth(), shown.getMapHeight());

        return new ListedGame(information, getAddress(room.getHost()), room.getNumber());
    }

    private static long getCurrentMilliseconds() {
        return System.nanoTime() / NANOSECONDS_PER_MILLISECOND;
    }


    private final @NotNull BeaconLinkSession session;
    private final @Nullable SessionIdentity identity;
    private final @NotNull LinkNetwork network;

    /**
     * The session's room directory of the game list, which only searches.
     */
    private final @NotNull LinkRoomDirectory roomDirectory;
    /**
     * The room list of the game list over {@link #roomDirectory}, created at the first search.
     */
    private @Nullable RoomList<LinkParticipant> roomList;

    private @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms;
    private @NotNull List<@NotNull FoundRoom<LinkParticipant>> otherRooms;

    private @Nullable GameLink link;
    private final @NotNull StormAddressBook book;
    private final @NotNull ByteBuffer roomBuffer;

    private @NotNull String password;

    private @Nullable HostedRoom hostedRoom;
    private @Nullable LanRecord hostedRecord;

    private final @NotNull List<@NotNull LinkParticipant> members;
    /**
     * The addresses of the members that left the hosted game, until the client takes them ({@link #pollDeparture()}).
     */
    private final @NotNull Deque<@NotNull InetSocketAddress> departures;
    /**
     * Whether the hosted room's admission took a new member since the last room messages.
     */
    private boolean membersAdmitted;

    private long announceTime;

    /**
     * Whether the game of the open game socket started ({@link #onGameStarted()}): its participants are kept until it reports their departure.
     */
    private boolean gameRunning;

    private @Nullable FoundRoom<LinkParticipant> joinedRoom;
    private @Nullable LinkRoomJoin hostJoin;
    private @Nullable LanRecord hostRecord;

    private @Nullable ListedGame connectedGame;
    private ProviderSession.@Nullable JoinState connectionFailure;

    /**
     * Creates a {@link BeaconLinkProvider} instance on a session whose identity it does not know, which it owns and closes through the network
     * over it.
     *
     * @param session the session of the SC:R mod's identity
     */
    public BeaconLinkProvider(@NotNull BeaconLinkSession session) {
        this(session, null);
    }

    /**
     * Creates a {@link BeaconLinkProvider} instance on a session, which it owns and closes through the network over it.
     *
     * @param session  the session of the SC:R mod's identity
     * @param identity the session's identity, which the rooms of an engine lobby on the network check, or {@code null} if it is not known
     */
    public BeaconLinkProvider(@NotNull BeaconLinkSession session, @Nullable SessionIdentity identity) {
        this.session  = session;
        this.identity = identity;
        this.network  = new LinkNetwork(session);

        this.roomDirectory = new LinkRoomDirectory(this.network);
        this.roomList      = null;

        this.rooms      = List.of();
        this.otherRooms = List.of();

        this.link       = null;
        this.book       = new StormAddressBook();
        this.roomBuffer = ByteBuffer.allocate(StormRoomMessage.MAXIMUM_LENGTH);

        this.password = "";

        this.hostedRoom   = null;
        this.hostedRecord = null;

        this.members         = new ArrayList<>();
        this.departures      = new ArrayDeque<>();
        this.membersAdmitted = false;

        this.announceTime = 0L;

        this.gameRunning = false;

        this.joinedRoom = null;
        this.hostJoin   = null;
        this.hostRecord = null;

        this.connectedGame     = null;
        this.connectionFailure = null;
    }

    /**
     * @return the provider's session
     */
    public @NotNull BeaconLinkSession getSession() {
        return this.session;
    }

    /**
     * @return the session's identity, which the rooms of an engine lobby on the network check, or {@code null} if the provider does not know it
     */
    public @Nullable SessionIdentity getSessionIdentity() {
        return this.identity;
    }

    /**
     * Returns the Beacon.Link network over the provider's session. The provider owns the network: it polls it ({@link #update()}) and closes it
     * ({@link #close()}). The network is used on the session's thread. A caller opens only free ports other than {@link #STORM_PORT} and
     * {@link #ROOM_PORT}, which the game socket opens, and closes only the links of the ports it opened, never the network.
     *
     * @return the network
     */
    public @NotNull LinkNetwork getNetwork() {
        return this.network;
    }

    /**
     * @return the Beacon.Link session the network runs on, whose community part (presence, channels, whispers) the multiplayer screens show, or {@code null} for a network without one
     * @implSpec Returns the provider's session.
     */
    @Override
    public @NotNull BeaconLinkSession getBeaconLinkSession() {
        return this.session;
    }

    /**
     * Finds the participant of the game that an address of the game names.
     *
     * @param address the address, as the provider session knows its peers
     * @return the participant, or {@code null} if the address names no participant of the game
     */
    public synchronized @Nullable LinkParticipant findParticipant(@NotNull InetSocketAddress address) {
        return this.book.findParticipant(address);
    }

    /**
     * Finds the channel that carries a game participant's datagrams, whose delay and relay state the game's network report shows.
     *
     * @param address the participant's address, as the provider session knows its peers
     * @return the channel, or {@code null} for a network without channels or an address of no participant of the game
     * @implSpec Returns the overlay's channel to the participant that the address names.
     */
    @Override
    public synchronized @Nullable ParticipantChannel findChannel(@NotNull InetSocketAddress address) {
        LinkParticipant participant = this.book.findParticipant(address);

        return participant == null ? null : this.session.getOverlay().getChannel(participant);
    }

    /**
     * Lists the games found on the network, except the one this client hosts.
     *
     * @return the games
     * @implSpec Lists the rooms of the last complete search by the SC:R mod's identity, without the session's own, at the host's address: the room
     *         name, the map name, the player counts and the room's {@link ScrRoomData} (game type, subtype, speed and map size; zero when a room
     *         carries none); the other attributes arrive with the join.
     */
    @Override
    public synchronized @NotNull List<ListedGame> getGames() {
        List<ListedGame> games = new ArrayList<>(this.rooms.size());

        for (FoundRoom<LinkParticipant> room : this.rooms) {
            games.add(createGame(room));
        }

        return games;
    }

    /**
     * Lists the rooms found on a network of rooms, except the one this client hosts: first the joinable ones, which {@link #getGames()} lists
     * as games, then those of another version or content of the mod, each with the refusal its host gives this run.
     *
     * @return the rooms, empty for a network without rooms
     * @implSpec Returns the rooms of the last complete search by the SC:R mod's identity; each room's description carries its
     *         {@link ScrRoomData} as the mod data, and {@link #getGames()} lists the joinable ones at the hosts' addresses ({@link #getAddress}).
     */
    @Override
    public synchronized @NotNull List<@NotNull FoundRoom<LinkParticipant>> getRooms() {
        List<FoundRoom<LinkParticipant>> found = new ArrayList<>(this.rooms.size() + this.otherRooms.size());

        found.addAll(this.rooms);
        found.addAll(this.otherRooms);

        return found;
    }

    /**
     * @return the game whose host {@link #connect} made reachable, with the host's own game attributes, or {@code null} while the connection is pending, has failed or was never started
     */
    @Override
    public synchronized @Nullable ListedGame getConnectedGame() {
        return this.connectedGame;
    }

    /**
     * @return why the connection {@link #connect} started failed ({@link ProviderSession.JoinState#REJECTED} or {@link ProviderSession.JoinState#TIMED_OUT}), or {@code null} while it is pending or reached the host
     */
    @Override
    public synchronized ProviderSession.@Nullable JoinState getConnectionFailure() {
        return this.connectionFailure;
    }

    /**
     * @return why the host refused the connection {@link #connect} started, when {@link #getConnectionFailure()} is {@link ProviderSession.JoinState#REJECTED} and the network names a reason, otherwise {@code null}
     * @implSpec Returns the refusal of the join of the room's host, for example a wrong password of a private room.
     */
    @Override
    public synchronized @Nullable JoinRefusal getJoinRefusal() {
        LinkRoomJoin join = this.hostJoin;

        return this.connectionFailure == ProviderSession.JoinState.REJECTED && join != null ? join.getRefusal() : null;
    }

    /**
     * Sets the password of the games this network hosts from now on and of the game {@link #connect} joins next: a hosted game with a
     * password is private, and a private game's host refuses a joiner without its password. A network without private games ignores it.
     *
     * @param password the password, empty for none
     * @implSpec A room published from now on is private with the password (the room's advertisement says so; the password is never sent), and the
     *         next join proves the password to a private room's host.
     */
    @Override
    public synchronized void setPassword(@NotNull String password) {
        this.password = password;
    }

    /**
     * @return the password of the games this network hosts and of the game it joins next ({@link #setPassword}), empty for none
     */
    public synchronized @NotNull String getPassword() {
        return this.password;
    }


    /**
     * @return {@code true} if the hosted game may start as far as the network goes (every pair of its players can reach each other) or this client hosts no game, {@code false} otherwise
     * @implSpec When hosting, the host's channel to every member must be open and every member must have reported a channel open to every
     *         other member.
     */
    @Override
    public synchronized boolean isReadyToStart() {
        GameLink game = this.link;

        if (game == null || this.hostedRoom == null) {
            return true;
        }

        for (LinkParticipant member : this.members) {
            if (this.network.getReachability().getReachability(member) != Reachability.REACHABLE) {
                return false;
            }
        }

        return game.mesh.isComplete(this.members);
    }

    /**
     * @return why the network cannot list, host or join games, or {@code null} while it can or is still trying (the client shows its text)
     * @implSpec Returns the session's failure, for example that no node answered.
     */
    @Override
    public synchronized @Nullable LinkFailure getFailure() {
        return this.session.getFailure();
    }


    /**
     * Sets the player's presence record, publishing it or updating it, on a network that shows presences.
     *
     * @param record the presence record
     * @implSpec Does nothing: Beacon.Link shows no presences.
     */
    @Override
    public void setPresence(@NotNull LanRecord record) {
    }

    /**
     * Sets the hosted game's record, publishing the game or updating it.
     *
     * @param record the game record
     * @param port   the game socket's local port ({@link GameProxySocket#getLocalPort()})
     * @implSpec Publishes the room of the game at the first call and updates it afterwards: the game name, the map name (both cut to
     *         {@value HostedRoom#MAXIMUM_NAME_LENGTH} UTF-8 bytes), the players, the open player slots and the {@link ScrRoomData} of the game as
     *         the room's mod data. The members receive the record with the next room message.
     */
    @Override
    public synchronized void setGame(@NotNull LanRecord record, int port) {
        GameInformation information = GameInformation.of(record);
        GameLink game = this.link;

        if (game == null || information == null || information.getName().isEmpty()) {
            return;
        }

        int capacity = Math.max(1, information.getPlayersMaximum() - information.getClosedSlots());
        String roomName = ScrRoomRules.limitListedName(information.getName());
        String mapName = ScrRoomRules.limitListedName(information.getMapName());
        RoomDescription description = new RoomDescription(roomName, mapName,
                                                          Math.clamp(information.getPlayersCurrent(), 0, capacity), capacity,
                                                          ScrRoomData.of(information).encode());
        HostedRoom room = this.hostedRoom;

        this.hostedRecord = record;

        if (room == null) {
            this.hostedRoom = game.directory.publish(description, this.password);

            LOGGER.info("BEACON.LINK ROOM PUBLISHED: " + description);
        } else if (!room.isWithdrawn()) {
            room.update(description);
        }
    }

    /**
     * Withdraws the hosted game of the given name.
     *
     * @param name the game name
     * @implSpec Withdraws the room; its members stay in the overlay until the game socket closes.
     */
    @Override
    public synchronized void withdraw(@NotNull String name) {
        HostedRoom room = this.hostedRoom;

        if (room != null) {
            room.withdraw();
        }
    }

    /**
     * Opens the socket of a hosted or joined game on this network; closing the socket ends the game's use of the network.
     *
     * @param port the local UDP port on the local network, {@link GameProxySocket#GAME_PORT} for a game
     * @return the opened socket
     * @throws IOException if the socket cannot be opened
     * @implSpec Opens the Storm and room ports of the session's network; the port is not used. The game's room directory publishes the hosted
     *         room, admits its members ({@link MemberAdmission}) and joins a listed room; its mesh check keeps the members' reports. The socket's
     *         local port is the session participant's.
     */
    @Override
    public synchronized @NotNull GameProxySocket openGameSocket(int port) throws IOException {
        GameLink previous = this.link;

        if (previous != null) {
            this.closeGame(previous);
        }

        DatagramLink<LinkParticipant> stormPort;

        try {
            stormPort = this.network.openPort(STORM_PORT);
        } catch (IllegalStateException exception) {
            throw Exceptions.newIOException(exception, "The Beacon.Link session cannot carry a game: {0}", exception.getMessage());
        }

        DatagramLink<LinkParticipant> roomPort;

        try {
            roomPort = this.network.openPort(ROOM_PORT);
        } catch (IllegalStateException exception) {
            stormPort.close();

            throw Exceptions.newIOException(exception, "The Beacon.Link session cannot carry a game: {0}", exception.getMessage());
        }

        GameLink opened = new GameLink(this.network, stormPort, roomPort);

        this.link = opened;

        return GameProxySocket.open(opened, getAddress(this.session.getParticipant()).getPort());
    }

    /**
     * Starts making the host of a listed game reachable for the game socket; {@link #getConnectedGame()} returns the game once it is.
     *
     * @param game the game, as {@link #getGames()} listed it
     * @implSpec Joins the listed room whose host has the game's address through the game's room directory: the host checks the engine version
     *         and the mod identity, a refusal ends the connection with {@link ProviderSession.JoinState#REJECTED}, every other failure of the join
     *         with {@link ProviderSession.JoinState#TIMED_OUT}.
     */
    @Override
    public synchronized void connect(@NotNull ListedGame game) {
        FoundRoom<LinkParticipant> found = null;

        for (FoundRoom<LinkParticipant> room : this.rooms) {
            if (getAddress(room.getHost()).equals(game.getAddress())) {
                found = room;
            }
        }

        this.connectedGame     = null;
        this.connectionFailure = null;
        this.hostRecord        = null;

        GameLink link = this.link;

        if (found == null || link == null) {
            LOGGER.warning("BEACON.LINK JOIN FAILED: no listed room of " + game.getAddress());

            this.connectionFailure = ProviderSession.JoinState.TIMED_OUT;

            return;
        }

        try {
            this.hostJoin = link.directory.join(found, this.password);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            LOGGER.warning("BEACON.LINK JOIN FAILED: " + exception.getMessage());

            this.connectionFailure = ProviderSession.JoinState.TIMED_OUT;

            return;
        }

        this.joinedRoom = found;
        this.addParticipant(found.getHost(), getAddress(found.getHost()));
    }

    /**
     * Carries out the network's due work without waiting.
     *
     * @implSpec Polls the session; without a game it searches the rooms, a host takes its room's joined participants and sends the room
     *         messages, and a joiner reads them and follows its channel to the host.
     */
    @Override
    public synchronized void update() {
        try {
            this.session.poll();
        } catch (IOException exception) {
            LOGGER.debug("BEACON.LINK POLL FAILED: " + exception.getMessage());
        }

        long now = getCurrentMilliseconds();
        GameLink game = this.link;

        if (game == null) {
            this.updateSearch();
        } else if (this.hostedRoom != null) {
            this.updateHostedRoom(game, now);
        } else if (this.joinedRoom != null) {
            this.updateJoinedRoom(game, now);
        }
    }

    /**
     * Takes the address of the next player of the hosted game whose connection the network saw end, in the order the network saw them.
     *
     * @return the player's address in the game, or {@code null} if none is waiting or the network does not see connections end
     * @implSpec Returns the address of the next member whose channel to the host closed in the lobby; the datagrams the member sent before were
     *         taken for the game socket first. A started game reports none.
     */
    @Override
    public synchronized @Nullable InetSocketAddress pollDeparture() {
        return this.departures.pollFirst();
    }

    /**
     * Tells the network that the game of the lobby started: from then on until the game socket closes, an ended connection of one of the
     * game's players is not a departure ({@link #pollDeparture()}); the network keeps the player reachable until the game reports the
     * player's departure ({@link #onPlayerDeparted}). A network whose connections never end ignores it.
     *
     * @implSpec Keeps every participant of the game in the overlay ({@link LinkOverlay#keepParticipant}), the host of a joined game included;
     *         calling it again does nothing more.
     */
    @Override
    public synchronized void onGameStarted() {
        if (this.link == null || this.gameRunning) {
            return;
        }

        this.gameRunning = true;

        for (LinkParticipant participant : this.book.getParticipants()) {
            this.keepParticipant(participant);
        }

        LOGGER.info("BEACON.LINK GAME STARTED: keeping " + this.book.getParticipants().size() + " participants");
    }

    /**
     * Tells the network that the started game reported a player's departure: the network may forget the player. A network whose
     * connections never end ignores it.
     *
     * @param address the player's address in the game
     * @implSpec In a started game, releases the participant of the address ({@link LinkOverlay#releaseParticipant}): its channel is not opened
     *         again and stays until it closes, and the participant's last datagrams still arrive; the game's close removes it.
     */
    @Override
    public synchronized void onPlayerDeparted(@NotNull InetSocketAddress address) {
        LinkParticipant participant = this.book.findParticipant(address);

        if (!this.gameRunning || participant == null) {
            return;
        }

        LOGGER.info("BEACON.LINK PARTICIPANT DEPARTED: " + participant);
        this.session.getOverlay().releaseParticipant(participant);
    }

    /**
     * @return {@code true} if the local machine has lost the network (no other machine of the network answers it), {@code false} while it reaches one or for a network that cannot tell
     * @implSpec With a game socket open: no node of the session is registered and no channel to a participant of the game is open (an open
     *         channel received something within its idle time).
     */
    @Override
    public synchronized boolean isLocalOffline() {
        if (this.link == null) {
            return false;
        }

        for (LinkNode node : this.session.getNodes()) {
            if (node.getState() == LinkNodeState.REGISTERED) {
                return false;
            }
        }

        for (LinkParticipant participant : this.book.getParticipants()) {
            ParticipantChannel channel = this.session.getOverlay().getChannel(participant);

            if (channel != null && channel.getState() == ChannelState.OPEN) {
                return false;
            }
        }

        return true;
    }

    /**
     * Tells the state of the connection to a participant of the started game, which the waiting-for-players dialog may show for an awaited
     * player.
     *
     * @param address the participant's address, as the provider session knows its peers
     * @return the state, {@link ConnectionState#CONNECTED} for a network that cannot tell
     * @implSpec From the overlay's channel to the participant the address names: {@link ConnectionState#CONNECTED} while it is open,
     *         {@link ConnectionState#CONNECTING} while it connects (a kept participant's channel opens again), {@link ConnectionState#DISCONNECTED}
     *         while it is closed or missing; {@link ConnectionState#CONNECTED} for an address of no participant.
     */
    @Override
    public synchronized @NotNull ConnectionState getConnectionState(@NotNull InetSocketAddress address) {
        LinkParticipant participant = this.book.findParticipant(address);

        if (participant == null) {
            return ConnectionState.CONNECTED;
        }

        ParticipantChannel channel = this.session.getOverlay().getChannel(participant);

        if (channel == null) {
            return ConnectionState.DISCONNECTED;
        }

        return switch (channel.getState()) {
            case OPEN -> ConnectionState.CONNECTED;
            case CONNECTING -> ConnectionState.CONNECTING;
            case CLOSED -> ConnectionState.DISCONNECTED;
        };
    }

    /**
     * Updates the room list of the game list ({@link RoomList#update()}): the first call creates the list, which starts a search at most once
     * per {@link #SEARCH_INTERVAL_MILLISECONDS}. Each complete search replaces the joinable rooms (without a join refusal) and
     * the other rooms; the session's own rooms are left out.
     */
    private void updateSearch() {
        RoomList<LinkParticipant> list = this.roomList;

        if (list == null) {
            list = new RoomList<>(this.roomDirectory, NetworkClock.SYSTEM, SEARCH_INTERVAL_MILLISECONDS);

            this.roomList = list;
        }

        this.roomDirectory.poll();

        if (!list.update()) {
            return;
        }

        List<FoundRoom<LinkParticipant>> joinable = new ArrayList<>();
        List<FoundRoom<LinkParticipant>> other = new ArrayList<>();

        for (FoundRoom<LinkParticipant> room : list.getRooms()) {
            if (room.getHost().equals(this.session.getParticipant())) {
                continue;
            }

            if (room.getJoinRefusal() == null) {
                joinable.add(room);
            } else {
                other.add(room);
            }
        }

        this.rooms      = List.copyOf(joinable);
        this.otherRooms = List.copyOf(other);
    }

    private void updateHostedRoom(@NotNull GameLink game, long now) {
        HostedRoom room = this.hostedRoom;

        if (room == null) {
            return;
        }

        // A started game keeps its members until it reports their departure.
        boolean changed = !this.gameRunning && this.removeClosedMembers(game);

        this.membersAdmitted = false;

        game.directory.poll();

        changed |= this.membersAdmitted;

        this.drainRoomPort(game, null);

        if (changed || now - this.announceTime >= ANNOUNCE_INTERVAL_MILLISECONDS) {
            this.announceTime = now;
            this.announce(game);
        }
    }

    /**
     * Removes the members of the lobby whose channel to the host closed: each leaves the room ({@link #pollDeparture()}), before a new channel
     * of the same participant joins it again.
     *
     * @param game the game link
     * @return {@code true} if a member left, {@code false} otherwise
     */
    private boolean removeClosedMembers(@NotNull GameLink game) {
        boolean changed = false;

        for (LinkParticipant member : List.copyOf(this.members)) {
            ParticipantChannel channel = this.session.getOverlay().getChannel(member);

            if (channel != null && channel.getState() != ChannelState.CLOSED) {
                continue;
            }

            LOGGER.info("BEACON.LINK MEMBER LEFT: " + member);

            // The game socket still receives what the member sent before its channel closed, such as its leave.
            try {
                game.holdWaitingDatagrams();
            } catch (IOException exception) {
                LOGGER.debug("BEACON.LINK GAME DATAGRAMS NOT HELD: " + exception.getMessage());
            }

            InetSocketAddress address = this.book.findAddress(member);

            if (address != null) {
                this.departures.addLast(address);
            }

            this.members.remove(member);
            game.mesh.removeReport(member);
            this.removeParticipant(member);

            changed = true;
        }

        return changed;
    }

    /**
     * Sends the game's record and the members with their addresses to every member.
     *
     * @param game the game link
     */
    private void announce(@NotNull GameLink game) {
        LanRecord record = this.hostedRecord;
        byte[] gameMessage = null;

        if (record != null) {
            try {
                gameMessage = StormRoomMessage.encodeGame(record);
            } catch (IllegalArgumentException exception) {
                LOGGER.warning("BEACON.LINK GAME RECORD NOT SENT: " + exception.getMessage());
            }
        }

        Map<LinkParticipant, InetSocketAddress> listed = new LinkedHashMap<>();

        for (LinkParticipant member : this.members) {
            InetSocketAddress address = this.book.findAddress(member);

            if (address != null) {
                listed.put(member, address);
            }
        }

        byte[] membersMessage = StormRoomMessage.encodeMembers(listed);

        for (LinkParticipant member : this.members) {
            try {
                if (gameMessage != null) {
                    game.roomPort.send(ByteBuffer.wrap(gameMessage), member);
                }

                game.roomPort.send(ByteBuffer.wrap(membersMessage), member);
            } catch (IOException exception) {
                LOGGER.debug("BEACON.LINK ROOM MESSAGE NOT SENT: " + exception.getMessage());
            }
        }
    }

    private void updateJoinedRoom(@NotNull GameLink game, long now) {
        FoundRoom<LinkParticipant> room = this.joinedRoom;

        if (room == null) {
            return;
        }

        LinkRoomJoin join = this.hostJoin;
        // A started game's channel to the host is the overlay's, which the overlay opens again when it closes.
        ParticipantChannel channel = this.gameRunning || join == null ? this.session.getOverlay().getChannel(room.getHost()) : join.getChannel();

        if (channel == null) {
            return;
        }

        this.drainRoomPort(game, room.getHost());

        if (now - this.announceTime >= ANNOUNCE_INTERVAL_MILLISECONDS && channel.getState() == ChannelState.OPEN) {
            this.announceTime = now;
            this.reportChannels(game, room.getHost());
        }

        if (this.connectedGame != null || this.connectionFailure != null) {
            return;
        }

        LanRecord record = this.hostRecord;
        GameInformation information = record == null ? null : GameInformation.of(record);

        if (channel.getState() == ChannelState.CLOSED) {
            ChannelFailure failure = join != null ? join.getFailure() : channel.getFailure();

            LOGGER.warning("BEACON.LINK JOIN FAILED: " + (failure == null ? "the channel closed" : failure.getTranslationKey()));

            this.connectionFailure = failure == ChannelFailure.JOIN_REFUSED ? ProviderSession.JoinState.REJECTED
                                                                            : ProviderSession.JoinState.TIMED_OUT;
        } else if (channel.getState() == ChannelState.OPEN && record != null && information != null) {
            LOGGER.info("BEACON.LINK HOST REACHED: " + room.getHost() + " (" + information.getName() + ")");

            this.connectedGame = new ListedGame(information, getAddress(room.getHost()), record.getRevision());
        }
    }

    /**
     * Tells the host which members this joiner reaches: the peers of the game's mesh check whose channels are open
     * ({@link MeshCheck#findReachedPeers()}).
     *
     * @param game the game link
     * @param host the host
     */
    private void reportChannels(@NotNull GameLink game, @NotNull LinkParticipant host) {
        List<LinkParticipant> connected = new ArrayList<>();

        for (LinkParticipant peer : game.mesh.findReachedPeers()) {
            if (connected.size() == StormRoomMessage.MAXIMUM_MEMBERS) {
                break;
            }

            connected.add(peer);
        }

        try {
            game.roomPort.send(ByteBuffer.wrap(StormRoomMessage.encodeChannels(connected)), host);
        } catch (IOException exception) {
            LOGGER.debug("BEACON.LINK ROOM MESSAGE NOT SENT: " + exception.getMessage());
        }
    }

    /**
     * Reads the room port: a joiner takes the host's messages, a host its members' channel reports.
     *
     * @param game the game link
     * @param host the host whose messages count, {@code null} on the host
     */
    private void drainRoomPort(@NotNull GameLink game, @Nullable LinkParticipant host) {
        ByteBuffer buffer = this.roomBuffer;

        while (true) {
            LinkParticipant sender;

            buffer.clear();

            try {
                sender = game.roomPort.receive(buffer);
            } catch (IOException exception) {
                return;
            }

            if (sender == null) {
                return;
            }

            boolean fromMember = host == null && this.members.contains(sender);
            StormRoomMessage message = sender.equals(host) || fromMember ? StormRoomMessage.parse(Arrays.copyOf(buffer.array(), buffer.position()))
                                                                         : null;

            if (message == null) {
                continue;
            }

            if (fromMember) {
                if (message.getKind() == StormRoomMessage.Kind.CHANNELS) {
                    game.mesh.setReport(sender, message.getConnected());
                }
            } else if (message.getKind() == StormRoomMessage.Kind.GAME) {
                this.hostRecord = message.getRecord();
            } else {
                this.applyMembers(game, message.getMembers(), host);
            }
        }
    }

    /**
     * Takes the host's member list as the whole truth: gives each listed member the address the host gives it. In the lobby the listed members
     * other than this joiner and the host are the peers of the game's mesh check ({@link MeshCheck#setPeers}): the ones no longer listed are
     * disconnected, a known one whose channel closed or whose connect the overlay refused is connected again, and each new one is connected on
     * its own ({@link #connectMember}). A started game keeps its members until it reports their departure, opens a new channel to a member whose
     * channel closed and keeps a member it lists anew.
     *
     * @param game    the game link
     * @param members the members with their addresses
     * @param host    the host, which stays
     */
    private void applyMembers(@NotNull GameLink game,
                              @NotNull Map<@NotNull LinkParticipant, @NotNull InetSocketAddress> members, @NotNull LinkParticipant host) {
        LinkParticipant self = this.session.getParticipant();
        List<LinkParticipant> peers = new ArrayList<>(game.mesh.getPeers());

        if (!this.gameRunning) {
            for (LinkParticipant known : this.book.getParticipants()) {
                if (known.equals(host)) {
                    continue;
                }

                if (!members.containsKey(known)) {
                    LOGGER.info("BEACON.LINK MEMBER LEFT: " + known);
                    this.book.remove(known);
                } else if (!peers.contains(known)) {
                    peers.add(known);
                }
            }

            peers.removeIf(peer -> !members.containsKey(peer));

            if (!game.mesh.setPeers(peers)) {
                LOGGER.warning("BEACON.LINK CHANNELS NOT REOPENED: " + game.mesh.getRefusedPeers());
            }
        }

        for (Map.Entry<LinkParticipant, InetSocketAddress> member : members.entrySet()) {
            LinkParticipant participant = member.getKey();
            InetSocketAddress current = this.book.findAddress(participant);

            if (participant.equals(self) || participant.equals(host)) {
                continue;
            }

            if (member.getValue().equals(current)) {
                if (this.gameRunning) {
                    this.reopenChannel(participant);
                }
            } else if (current == null && this.gameRunning) {
                this.addParticipant(participant, member.getValue());
            } else if (current == null) {
                this.connectMember(game, peers, participant, member.getValue());
            } else if (!this.book.put(participant, member.getValue())) {
                LOGGER.warning("BEACON.LINK MEMBER ADDRESS IGNORED: " + participant + " at " + member.getValue());
            }
        }
    }

    /**
     * Connects a new member of the lobby as a peer of the game's mesh check, then gives it its address in the game. A member whose address is
     * another participant's, or whose connection the overlay refuses, is neither a peer nor in the game's addresses; the host's next member
     * list connects it again.
     *
     * @param game        the game link
     * @param peers       the mesh check's peers, which the connected member joins
     * @param participant the member
     * @param address     the member's address in the game
     */
    private void connectMember(@NotNull GameLink game, @NotNull List<@NotNull LinkParticipant> peers,
                               @NotNull LinkParticipant participant, @NotNull InetSocketAddress address) {
        LinkParticipant holder = this.book.findParticipant(address);

        if (holder != null && !holder.equals(participant)) {
            LOGGER.warning("BEACON.LINK PARTICIPANT IGNORED: " + participant + " has the address of " + holder);

            return;
        }

        peers.add(participant);

        if (!game.mesh.setPeers(peers) && game.mesh.getRefusedPeers().contains(participant)) {
            peers.remove(participant);
            LOGGER.warning("BEACON.LINK PARTICIPANT IGNORED: " + participant + ": the overlay refused the connection");

            return;
        }

        this.book.put(participant, address);
    }

    /**
     * Opens a new channel to a member of a started game whose channel closed.
     *
     * @param participant the member
     */
    private void reopenChannel(@NotNull LinkParticipant participant) {
        ParticipantChannel channel = this.session.getOverlay().getChannel(participant);

        if (channel != null && channel.getState() != ChannelState.CLOSED) {
            return;
        }

        try {
            // noinspection resource
            this.session.getOverlay().addParticipant(participant);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            LOGGER.warning("BEACON.LINK CHANNEL NOT REOPENED: " + participant + ": " + exception.getMessage());
        }
    }

    /**
     * Adds a participant to the game: to the overlay (kept in a started game) and to the game socket's addresses.
     *
     * @param participant the participant
     * @param address     the participant's address in the game
     * @return {@code true} if the participant was added, {@code false} otherwise (the address is another participant's or the overlay holds the most channels it allows)
     */
    private boolean addParticipant(@NotNull LinkParticipant participant, @NotNull InetSocketAddress address) {
        LinkParticipant holder = this.book.findParticipant(address);

        if (holder != null && !holder.equals(participant)) {
            LOGGER.warning("BEACON.LINK PARTICIPANT IGNORED: " + participant + " has the address of " + holder);

            return false;
        }

        try {
            if (this.gameRunning) {
                this.session.getOverlay().keepParticipant(participant);
            } else {
                this.session.getOverlay().addParticipant(participant);
            }
        } catch (IllegalArgumentException | IllegalStateException exception) {
            LOGGER.warning("BEACON.LINK PARTICIPANT IGNORED: " + participant + ": " + exception.getMessage());

            return false;
        }

        this.book.put(participant, address);

        return true;
    }

    /**
     * Keeps a participant of the started game in the overlay: its channel is opened again whenever it closes.
     *
     * @param participant the participant
     */
    private void keepParticipant(@NotNull LinkParticipant participant) {
        try {
            // noinspection resource
            this.session.getOverlay().keepParticipant(participant);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            LOGGER.warning("BEACON.LINK PARTICIPANT NOT KEPT: " + participant + ": " + exception.getMessage());
        }
    }

    private void removeParticipant(@NotNull LinkParticipant participant) {
        this.book.remove(participant);
        this.session.getOverlay().removeParticipant(participant);
    }

    /**
     * Ends a game's use of the network.
     *
     * @param game the game's link; nothing happens unless it is the current one
     */
    private void closeGame(@NotNull GameLink game) {
        if (this.link != game) {
            return;
        }

        // The directory withdraws the hosted room.
        game.directory.close();

        for (LinkParticipant participant : this.book.getParticipants()) {
            this.removeParticipant(participant);
        }

        try {
            game.roomPort.close();
            game.stormPort.close();
        } catch (IOException exception) {
            LOGGER.debug("BEACON.LINK PORT CLOSE FAILED: " + exception.getMessage());
        }

        this.link        = null;
        this.gameRunning = false;

        game.held.clear();

        this.hostedRoom   = null;
        this.hostedRecord = null;
        this.members.clear();
        this.departures.clear();

        this.joinedRoom        = null;
        this.hostJoin          = null;
        this.hostRecord        = null;
        this.connectedGame     = null;
        this.connectionFailure = null;
    }


    /**
     * Closes the network: it withdraws what it published and closes its sockets.
     *
     * @implSpec Ends the current game's use of the network and closes the network with its session.
     */
    @Override
    public synchronized void close() {
        GameLink game = this.link;

        if (game != null) {
            this.closeGame(game);
        }

        this.roomDirectory.close();
        this.network.close();
    }
}
