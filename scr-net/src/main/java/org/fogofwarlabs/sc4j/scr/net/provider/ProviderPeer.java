package org.fogofwarlabs.sc4j.scr.net.provider;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;

/**
 * Holds one peer of a provider session: its sequence state per packet class, its network player ID and name, its timing and its departure.
 * <p>
 * Times are values of the session clock in milliseconds. The local player's own record has no address. Every channel starts at sequence
 * {@code 0}.
 */
public final class ProviderPeer {
    /**
     * The network player ID of a peer that has no player slot yet.
     */
    public static final int UNKNOWN_ID = 0xFF;

    /**
     * Flag: the peer joined after the turn the others are at; its turns start later.
     */
    public static final int FLAG_JOINED_LATE = 4;
    /**
     * Flag: the peer announced its departure (subtype {@code 11}) or departure information was relayed (subtype {@code 12}).
     */
    public static final int FLAG_DEPARTED = 8;
    /**
     * Flag: the peer's player information (subtype {@code 6}) was received.
     */
    public static final int FLAG_KNOWN = 0x10;

    private final @Nullable InetSocketAddress address;
    private final @NotNull ProviderChannel @NotNull [] channels;

    private int id;
    private int formerId;
    private int flags;
    private @NotNull String name;
    private @NotNull String statistics;

    private boolean host;
    private boolean joining;
    private int joinTime;

    private int lastReceiveTime;

    private int pingTime;
    private int pingId;
    private int pongId;
    private int roundTripTime;

    private int turnAcknowledgement;
    private int firstTurn;

    private int departureReason;
    private int departureTurn;

    private int stallTime;

    /**
     * The resend requests sent for this player's turns since the last {@link #takeTurnResendRequestsSent()}.
     */
    private int turnResendRequestsSent;
    /**
     * The turn resend requests received from this peer since the last {@link #takeTurnResendRequestsReceived()}.
     */
    private int turnResendRequestsReceived;

    /**
     * Creates a {@link ProviderPeer} instance with an unknown ID and all sequences at {@code 0}.
     *
     * @param address      the provider address, or {@code null} for the local player's own record
     * @param creationTime the creation time, stored as the last receive time
     */
    ProviderPeer(@Nullable InetSocketAddress address, int creationTime) {
        this.address  = address;
        this.channels = new ProviderChannel[ProviderPacket.CLASS_COUNT];

        for (int packetClass = 0; packetClass < this.channels.length; packetClass++) {
            this.channels[packetClass] = new ProviderChannel(0, 0);
        }

        this.id         = UNKNOWN_ID;
        this.formerId   = UNKNOWN_ID;
        this.flags      = 0;
        this.name       = "";
        this.statistics = "";

        this.host     = false;
        this.joining  = false;
        this.joinTime = 0;

        this.lastReceiveTime = creationTime;

        this.pingTime      = 0;
        this.pingId        = 0;
        this.pongId        = 0;
        this.roundTripTime = 0;

        this.turnAcknowledgement = 0;
        this.firstTurn           = 0;

        this.departureReason = 0;
        this.departureTurn   = 0;

        this.stallTime = 0;

        this.turnResendRequestsSent     = 0;
        this.turnResendRequestsReceived = 0;
    }

    /**
     * @return the provider address, or {@code null} for the local player's own record
     */
    public @Nullable InetSocketAddress getAddress() {
        return this.address;
    }

    /**
     * @param packetClass the packet class, {@link ProviderPacket#CONTROL} to {@link ProviderPacket#UNRELIABLE}
     * @return the class's sequence state
     */
    public @NotNull ProviderChannel getChannel(int packetClass) {
        return this.channels[packetClass];
    }

    /**
     * @return the network player ID, {@link #UNKNOWN_ID} before the peer has a slot
     */
    public int getId() {
        return this.id;
    }

    /**
     * Sets the network player ID; a known ID also becomes the former ID.
     *
     * @param id the network player ID, {@link #UNKNOWN_ID} for none
     */
    void setId(int id) {
        this.id = id;

        if (id != UNKNOWN_ID) {
            this.formerId = id;
        }
    }

    int getFormerId() {
        return this.formerId;
    }

    /**
     * @return the flags, a combination of {@link #FLAG_JOINED_LATE}, {@link #FLAG_DEPARTED} and {@link #FLAG_KNOWN}
     */
    public int getFlags() {
        return this.flags;
    }

    void setFlags(int flags) {
        this.flags = flags;
    }

    /**
     * @return the player name
     */
    public @NotNull String getName() {
        return this.name;
    }

    void setName(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the player's statistics string
     */
    public @NotNull String getStatistics() {
        return this.statistics;
    }

    void setStatistics(@NotNull String statistics) {
        this.statistics = statistics;
    }

    /**
     * @return {@code true} if this peer hosts the game, {@code false} otherwise
     */
    public boolean isHost() {
        return this.host;
    }

    void setHost(boolean host) {
        this.host = host;
    }

    boolean isJoining() {
        return this.joining;
    }

    void setJoining(boolean joining) {
        this.joining = joining;
    }

    int getJoinTime() {
        return this.joinTime;
    }

    void setJoinTime(int joinTime) {
        this.joinTime = joinTime;
    }

    /**
     * @return the time of the last packet received from this peer directly (relayed packets do not count)
     */
    public int getLastReceiveTime() {
        return this.lastReceiveTime;
    }

    void setLastReceiveTime(int lastReceiveTime) {
        this.lastReceiveTime = lastReceiveTime;
    }

    int getPingTime() {
        return this.pingTime;
    }

    int getPingId() {
        return this.pingId;
    }

    int getPongId() {
        return this.pongId;
    }

    /**
     * @return the last measured round trip in milliseconds
     */
    public int getRoundTripTime() {
        return this.roundTripTime;
    }

    int getTurnAcknowledgement() {
        return this.turnAcknowledgement;
    }

    void setTurnAcknowledgement(int turnAcknowledgement) {
        this.turnAcknowledgement = turnAcknowledgement;
    }

    /**
     * @return the first turn the player takes part in, as its join or its player information named it
     */
    public int getFirstTurn() {
        return this.firstTurn;
    }

    /**
     * Sets the first turn the player takes part in.
     *
     * @param firstTurn the unsigned 16-bit turn
     */
    void setFirstTurn(int firstTurn) {
        this.firstTurn = firstTurn;
    }

    /**
     * @return the departure reason of subtype {@code 11} or {@code 12}
     */
    public int getDepartureReason() {
        return this.departureReason;
    }

    /**
     * @return the turn of departure of subtype {@code 11} or {@code 12}
     */
    public int getDepartureTurn() {
        return this.departureTurn;
    }

    /**
     * Sets the departure turn and reason and marks the player departed.
     *
     * @param turn   the departure turn
     * @param reason the departure reason
     */
    void setDeparture(int turn, int reason) {
        this.flags |= FLAG_DEPARTED;
        this.departureTurn   = turn;
        this.departureReason = reason;
    }

    int getStallTime() {
        return this.stallTime;
    }

    /**
     * Sets the time of the last resend request for this player's overdue turn.
     *
     * @param stallTime the time of the last resend request
     */
    void setStallTime(int stallTime) {
        this.stallTime = stallTime;
    }

    /**
     * @return {@code true} if a round trip was measured (a keep-alive went out and an identified answer came back), {@code false} otherwise
     */
    public boolean hasRoundTripTime() {
        return this.pingTime != 0 && this.pongId != 0;
    }


    /**
     * Returns and resets the number of resend requests sent for this player's turns since the previous call.
     * <p>
     * Counts the requests for an overdue turn and for a turn missing ahead of a received one.
     *
     * @return the number of requests
     */
    public int takeTurnResendRequestsSent() {
        int requests = this.turnResendRequestsSent;

        this.turnResendRequestsSent = 0;

        return requests;
    }

    /**
     * Returns and resets the number of turn resend requests received from this peer since the previous call.
     *
     * @return the number of requests
     */
    public int takeTurnResendRequestsReceived() {
        int requests = this.turnResendRequestsReceived;

        this.turnResendRequestsReceived = 0;

        return requests;
    }

    /**
     * Counts a resend request sent for this player's turns.
     */
    void countTurnResendRequestSent() {
        this.turnResendRequestsSent++;
    }

    /**
     * Counts a turn resend request received from this peer.
     */
    void countTurnResendRequestReceived() {
        this.turnResendRequestsReceived++;
    }

    /**
     * Starts the next keep-alive ping.
     *
     * @param now the current time
     * @return the new ping ID
     */
    int startPing(int now) {
        this.pingId++;
        this.pingTime = now;

        return this.pingId;
    }

    /**
     * Measures a keep-alive round trip from the last ping.
     * <p>
     * A supplied ID must match the last ping; an absent ID still updates the measured time.
     *
     * @param id        the ping ID of the answer, ignored when absent
     * @param idPresent {@code true} if the answer carries a ping ID
     * @param now       the current time
     */
    void receivePong(int id, boolean idPresent, int now) {
        if (idPresent) {
            if (id != this.pingId) {
                return;
            }

            this.pongId = id;
        }

        int roundTrip = now - this.pingTime;

        this.roundTripTime = roundTrip;
    }

    /**
     * Clears the flags, keeps the network player ID as the former ID and sets the ID to {@link #UNKNOWN_ID}.
     */
    void clearId() {
        this.flags    = 0;
        this.formerId = this.id;
        this.id       = UNKNOWN_ID;
    }
}
