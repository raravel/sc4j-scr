package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes the latency bars of a room slot from a round trip and the game's turns per second, and reads the millisecond clock of the room clients.
 */
public final class NetworkTimingUtils {
    /**
     * The advertised turns per second, {@code 0} for the dynamic turn rate, and their round-trip latency thresholds in milliseconds.
     */
    private static final int @NotNull [] LATENCY_RATES = {0, 8, 10, 12, 14, 16, 20, 24};
    private static final int @NotNull [] @NotNull [] LATENCY_THRESHOLDS = {
            {187, 250, 400, 625},
            {281, 375, 500, 625},
            {225, 300, 400, 500},
            {188, 250, 333, 417},
            {161, 214, 286, 357},
            {141, 188, 250, 313},
            {113, 150, 200, 250},
            {94, 125, 167, 208}
    };

    /**
     * Returns the latency bars of a player: none without a matching peer or for the local player; one while the player's round trip is
     * unknown (the peer's last keep-alive round trip, valid once a ping went out and its answer came back, {@link ProviderPeer#hasRoundTripTime});
     * otherwise five less the thresholds of the turns per second that the round trip reaches ({@link #getLatencyBars(int, int)}).
     *
     * @param session  the session, {@code null} for none
     * @param player   the player's network player ID, or {@code -1} for a slot without a player
     * @param turnRate the game's turns per second
     * @return the number of bars, {@code 0}..{@link ScrRoomClient#MAXIMUM_LATENCY_BARS}
     */
    public static int getLatencyBars(@Nullable ProviderSession session, int player, int turnRate) {
        if (session == null || player < 0 || player == session.getLocalId()) {
            return 0;
        }

        ProviderPeer peer = session.findPeer(player);

        // No bars without a peer; one without a round trip.
        if (peer == null) {
            return 0;
        }

        if (!peer.hasRoundTripTime()) {
            return 1;
        }

        return getLatencyBars(peer.getRoundTripTime(), turnRate);
    }

    /**
     * Returns the bars of a known round trip: five, one fewer for each threshold of the turns per second that the round trip reaches
     * (unsigned); a rate without thresholds takes the first table (rate {@code 0}).
     *
     * @param roundTrip the round trip in milliseconds
     * @param turnRate  the turns per second
     * @return the number of bars, {@code 1}..{@link ScrRoomClient#MAXIMUM_LATENCY_BARS}
     */
    public static int getLatencyBars(int roundTrip, int turnRate) {
        int[] thresholds = LATENCY_THRESHOLDS[0];
        int bars = ScrRoomClient.MAXIMUM_LATENCY_BARS;

        for (int index = 0; index < LATENCY_RATES.length; index++) {
            if (LATENCY_RATES[index] == turnRate) {
                thresholds = LATENCY_THRESHOLDS[index];
            }
        }

        for (int threshold : thresholds) {
            if (Integer.compareUnsigned(roundTrip, threshold) < 0) {
                break;
            }

            bars--;
        }

        return bars;
    }

    /**
     * Returns the low {@code 32} bits of the system network clock ({@link NetworkClock#SYSTEM}), the monotonic nanosecond clock in
     * milliseconds.
     *
     * @return the time in milliseconds
     */
    public static int getCurrentTick() {
        return (int) NetworkClock.SYSTEM.getMillis();
    }


    private NetworkTimingUtils() {
    }
}
