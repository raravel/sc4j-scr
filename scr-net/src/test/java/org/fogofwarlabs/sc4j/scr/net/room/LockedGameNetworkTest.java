package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Verifies that a {@link LockedGameNetwork} carries the datagrams of the ports it opens and that closing it closes only those ports: the
 * network and the ports its owner opened stay open.
 */
final class LockedGameNetworkTest {
    private static final @NotNull String TEXT = "lobby";
    private static final int RECEIVE_ATTEMPTS = 100;

    private static @NotNull String receive(@NotNull GameNetwork<InetSocketAddress> network, @NotNull DatagramLink<InetSocketAddress> link) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(link.getMaximumDatagramLength());

        for (int attempt = 0; attempt < RECEIVE_ATTEMPTS; attempt++) {
            network.poll();

            if (link.receive(buffer) != null) {
                buffer.flip();

                return StandardCharsets.UTF_8.decode(buffer).toString();
            }
        }

        return "";
    }

    private static void send(@NotNull DatagramLink<InetSocketAddress> link, @NotNull InetSocketAddress target) throws IOException {
        link.send(ByteBuffer.wrap(TEXT.getBytes(StandardCharsets.UTF_8)), target);
    }

    @Test
    void closes_only_the_ports_it_opened() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        Object lock = new Object();

        try (LanNetwork owner = new LanNetwork(memory.open()); LanNetwork other = new LanNetwork(memory.open())) {
            LockedGameNetwork<InetSocketAddress> view = new LockedGameNetwork<>(owner, lock);
            DatagramLink<InetSocketAddress> ownerPort = owner.openPort(GameNetwork.FIRST_MOD_PORT);
            DatagramLink<InetSocketAddress> viewPort = view.openPort(GameNetwork.LOBBY_PORT);
            DatagramLink<InetSocketAddress> otherLobbyPort = other.openPort(GameNetwork.LOBBY_PORT);
            DatagramLink<InetSocketAddress> otherModPort = other.openPort(GameNetwork.FIRST_MOD_PORT);

            Assertions.assertEquals(owner.getLocalAddress(), view.getLocalAddress());

            send(otherLobbyPort, owner.getLocalAddress());

            Assertions.assertEquals(TEXT, receive(view, viewPort));

            view.close();

            Assertions.assertThrows(IllegalStateException.class, () -> view.openPort(GameNetwork.GAME_PORT));

            // The view's port is closed and free again; the owner's port and the network still carry datagrams.
            DatagramLink<InetSocketAddress> reopened = owner.openPort(GameNetwork.LOBBY_PORT);

            send(otherModPort, owner.getLocalAddress());

            Assertions.assertEquals(TEXT, receive(owner, ownerPort));

            send(otherLobbyPort, owner.getLocalAddress());

            Assertions.assertEquals(TEXT, receive(owner, reopened));
        }
    }
}
