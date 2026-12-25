package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.NetworkTimingUtils;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Exercises lobby latency bars and round-trip measurements between in-memory clients.
 */
final class LanLatencyTest {
    private static final int TURN_RATE = 24;

    private static final int LATENCY = 30;
    private static final int SLOWER_LATENCY = 70;

    private static final int MEASURE_MILLISECONDS = 12_000;
    private static final int JOIN_LIMIT_MILLISECONDS = 5000;
    private static final int ANSWER_MILLISECONDS = 200;

    private static final int MAXIMUM_LATENCY_BARS = 5;

    private static final int TWO_CLIENTS = 2;
    private static final int THREE_CLIENTS = 3;
    private static final int HOST_CLIENT = 0;
    private static final int JOINER_CLIENT = 1;
    private static final int SECOND_JOINER_CLIENT = 2;

    private static final int JOINER_PLAYER = 1;
    private static final int NO_PLAYER = -1;

    private static @NotNull ProviderPeer requirePeer(@NotNull ProviderSession session, int player) {
        ProviderPeer peer = session.findPeer(player);

        Assertions.assertNotNull(peer, "no peer of player " + player);

        return peer;
    }


    /**
     * Checks that a player whose first ping has no answer yet shows one bar; the answer {@code 60} milliseconds later shows five.
     */
    @Test
    void get_latency_bars_should_return_one_bar_for_a_player_without_an_answer() {
        InMemoryLanScenario network = new InMemoryLanScenario(TWO_CLIENTS);

        network.latency = LATENCY;
        network.host(LanMapTransferTest.createOpenLobbySetup(TWO_CLIENTS, "map.scm", 0, 0), RoomGameOptions.MELEE.encode(), null);
        network.sessions[JOINER_CLIENT].beginJoin(network.addresses[HOST_CLIENT], "joiner", "", "");

        Assertions.assertEquals(0, NetworkTimingUtils.getLatencyBars(network.sessions[HOST_CLIENT], JOINER_PLAYER, TURN_RATE), "no player 1 yet");

        network.runUntil(JOIN_LIMIT_MILLISECONDS, lan -> {
            lan.sessions[JOINER_CLIENT].pollJoin();

            return lan.sessions[HOST_CLIENT].findPeer(JOINER_PLAYER) != null;
        });

        Assertions.assertFalse(requirePeer(network.sessions[HOST_CLIENT], JOINER_PLAYER).hasRoundTripTime());
        Assertions.assertEquals(1, NetworkTimingUtils.getLatencyBars(network.sessions[HOST_CLIENT], JOINER_PLAYER, TURN_RATE));

        network.run(ANSWER_MILLISECONDS);

        Assertions.assertEquals(MAXIMUM_LATENCY_BARS, NetworkTimingUtils.getLatencyBars(network.sessions[HOST_CLIENT], JOINER_PLAYER, TURN_RATE));
    }

    /**
     * Checks three clients with {@code 30} milliseconds between any two: a new peer is pinged at once (its ping time starts at {@code 0}), so
     * every client shows the round trip of {@code 60} milliseconds (five bars at rate {@code 24}) for every other player; none for the own
     * slot. With {@code 70} milliseconds the next keep-alive shows {@code 140} milliseconds: three bars, on every client. A player without an
     * answer yet shows one bar.
     */
    @Test
    void every_client_measures_every_other_player_and_the_bars_follow_the_link() {
        int clients = THREE_CLIENTS;
        InMemoryLanScenario network = new InMemoryLanScenario(clients);
        int[] players = new int[clients];

        network.latency = LATENCY;
        network.host(LanMapTransferTest.createOpenLobbySetup(clients, "map.scm", 0, 0), RoomGameOptions.MELEE.encode(), null);
        network.join(JOINER_CLIENT, null, null);
        network.join(SECOND_JOINER_CLIENT, null, null);

        for (int index = 0; index < clients; index++) {
            players[index] = network.sessions[index].getLocalId();
        }

        network.run(MEASURE_MILLISECONDS);

        for (int index = 0; index < clients; index++) {
            ProviderSession session = network.sessions[index];

            Assertions.assertEquals(0, NetworkTimingUtils.getLatencyBars(session, players[index], TURN_RATE), "no bars for the own slot");
            Assertions.assertEquals(0, NetworkTimingUtils.getLatencyBars(session, NO_PLAYER, TURN_RATE), "no bars without a player");

            for (int other = 0; other < clients; other++) {
                if (other == index) {
                    continue;
                }

                ProviderPeer peer = requirePeer(session, players[other]);

                Assertions.assertTrue(peer.hasRoundTripTime(), "client " + index + " measured player " + players[other]);
                Assertions.assertEquals(2 * LATENCY, peer.getRoundTripTime(), "client " + index + " to player " + players[other]);
                Assertions.assertEquals(MAXIMUM_LATENCY_BARS, NetworkTimingUtils.getLatencyBars(session, players[other], TURN_RATE));
            }
        }

        network.latency = SLOWER_LATENCY;
        network.run(MEASURE_MILLISECONDS);

        for (int index = 0; index < clients; index++) {
            for (int other = 0; other < clients; other++) {
                if (other == index) {
                    continue;
                }

                Assertions.assertEquals(2 * SLOWER_LATENCY,
                                        requirePeer(network.sessions[index], players[other]).getRoundTripTime(),
                                        "client " + index + " to player " + players[other]);
                Assertions.assertEquals(3, NetworkTimingUtils.getLatencyBars(network.sessions[index], players[other], TURN_RATE));
            }
        }
    }
}
