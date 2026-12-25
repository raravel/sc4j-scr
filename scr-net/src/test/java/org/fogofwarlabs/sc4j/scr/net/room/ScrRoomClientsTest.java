package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/**
 * Verifies the switch of the network play: without an extension that creates session rules for a network, {@link ScrRoomClients#open} opens
 * the native {@link LanClient} for the local network and for the Beacon.Link network; an extension creates session rules only for the
 * networks it answers; a network it answers that plays no engine rooms keeps the native client.
 */
final class ScrRoomClientsTest {
    private static final @NotNull String PLAYER_NAME = "player";

    private static void assertOpensNativeClient(@NotNull NetworkProvider provider, @NotNull Path folder) {
        ScrRoomClient client = ScrRoomClients.open(TestWorkUtils.getScope(), PLAYER_NAME, provider, new MapFolders(List.of(folder), folder));

        try {
            Assertions.assertInstanceOf(LanClient.class, client);
        } finally {
            client.close();
        }
    }

    @Test
    void opens_the_native_client_for_the_local_network(@TempDir @NotNull Path folder) {
        NetworkProvider provider = new ScrRoomTestProvider(false);

        Assertions.assertNull(ScrNetworkExtensionUtils.createSessionRules(provider));
        assertOpensNativeClient(provider, folder);
    }

    @Test
    void opens_the_native_client_for_the_beacon_link_network(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            SessionIdentity identity = ClientScenario.createIdentity("1.0.0");
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));

            NetworkProvider provider = new BeaconLinkProvider(session);

            Assertions.assertNull(ScrNetworkExtensionUtils.createSessionRules(provider));
            assertOpensNativeClient(provider, folder);
        }
    }

    @Test
    void creates_session_rules_for_the_networks_an_extension_answers() {
        SessionRules rules = ScrNetworkExtensionUtils.createSessionRules(new ScrRoomTestProvider(true));

        Assertions.assertNotNull(rules);
        Assertions.assertNotNull(rules.getTurnSchedule());
        Assertions.assertFalse(ScrNetworkExtensionUtils.allowsComputersInHumanSlots());
    }

    @Test
    void creates_waiting_times_for_the_networks_an_extension_answers() {
        Assertions.assertSame(ScrRoomTestExtension.WAITING_TIMES, ScrNetworkExtensionUtils.createWaitingTimes(new ScrRoomTestProvider(true)));
        Assertions.assertNull(ScrNetworkExtensionUtils.createWaitingTimes(new ScrRoomTestProvider(false)));
    }

    @Test
    void takes_the_longest_map_length_the_extensions_give() {
        long answered = ScrNetworkExtensionUtils.getMaximumMapLength(new ScrRoomTestProvider(true));
        long unanswered = ScrNetworkExtensionUtils.getMaximumMapLength(new ScrRoomTestProvider(false));

        Assertions.assertEquals(ScrRoomTestExtension.MAXIMUM_MAP_LENGTH, answered);
        Assertions.assertEquals(FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH, unanswered,
                                "a network the extension does not answer keeps the engine's length");
    }

    @Test
    void opens_the_native_client_for_an_answered_network_without_engine_rooms(@TempDir @NotNull Path folder) {
        NetworkProvider provider = new ScrRoomTestProvider(true);

        Assertions.assertNotNull(ScrNetworkExtensionUtils.createSessionRules(provider));
        assertOpensNativeClient(provider, folder);
    }
}
