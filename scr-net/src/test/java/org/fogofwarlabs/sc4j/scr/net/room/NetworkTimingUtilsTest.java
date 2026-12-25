package org.fogofwarlabs.sc4j.scr.net.room;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the latency bars of round trips against the native thresholds of each turns-per-second rate.
 */
final class NetworkTimingUtilsTest {
    private static final int TURN_RATE = 24;

    private static final int MAXIMUM_LATENCY_BARS = 5;
    private static final int THRESHOLDS = MAXIMUM_LATENCY_BARS - 1;

    /**
     * A turns-per-second rate without a threshold table, the rate of the first table, and a round trip to compare them at.
     */
    private static final int UNTABLED_TURN_RATE = 18;
    private static final int FIRST_TABLE_TURN_RATE = 0;
    private static final int ROUND_TRIP = 300;

    /**
     * Checks the latency thresholds of each turns-per-second rate.
     */
    @Test
    void get_latency_bars_should_follow_the_native_thresholds() {
        int[][] cases = {{0, 5}, {93, 5}, {94, 4}, {124, 4}, {125, 3}, {166, 3}, {167, 2}, {207, 2}, {208, 1}, {100_000, 1}, {-1, 1}};
        int[][] rates = {
                {0, 187, 250, 400, 625},
                {8, 281, 375, 500, 625},
                {10, 225, 300, 400, 500},
                {12, 188, 250, 333, 417},
                {14, 161, 214, 286, 357},
                {16, 141, 188, 250, 313},
                {20, 113, 150, 200, 250},
                {24, 94, 125, 167, 208}
        };

        for (int[] latencyCase : cases) {
            Assertions.assertEquals(latencyCase[1], NetworkTimingUtils.getLatencyBars(latencyCase[0], TURN_RATE),
                                    "round trip " + latencyCase[0] + " at rate 24");
        }

        for (int[] rate : rates) {
            for (int threshold = 0; threshold < THRESHOLDS; threshold++) {
                Assertions.assertEquals(MAXIMUM_LATENCY_BARS - threshold,
                                        NetworkTimingUtils.getLatencyBars(rate[1 + threshold] - 1, rate[0]),
                                        "rate " + rate[0] + " below " + rate[1 + threshold]);
                Assertions.assertEquals(THRESHOLDS - threshold,
                                        NetworkTimingUtils.getLatencyBars(rate[1 + threshold], rate[0]),
                                        "rate " + rate[0] + " at " + rate[1 + threshold]);
            }
        }

        // A rate without a table takes the first one (rate 0).
        Assertions.assertEquals(NetworkTimingUtils.getLatencyBars(ROUND_TRIP, FIRST_TABLE_TURN_RATE),
                                NetworkTimingUtils.getLatencyBars(ROUND_TRIP, UNTABLED_TURN_RATE));
    }
}
