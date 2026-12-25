package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the room clients of the multiplayer screens.
 */
public final class ScrRoomClients {
    private static final @NotNull Logger LOGGER = Logger.of(ScrRoomClients.class);

    /**
     * Creates a {@link ScrRoomClient} instance for a player on a network, which publishes the player's presence; the client owns the
     * network and closes it.
     * <p>
     * The client is an {@link EngineRoomClient} when an extension gives session rules for the network
     * ({@link ScrNetworkExtensionUtils#createSessionRules}) and the network is a Beacon.Link network of a known session identity. It uses the
     * waiting times an extension gives ({@link ScrNetworkExtensionUtils#createWaitingTimes}), else {@link ScrNetworkGameFactory#WAITING_TIMES},
     * and the longest map an extension allows ({@link ScrNetworkExtensionUtils#getMaximumMapLength}). Otherwise the client is a
     * {@link LanClient}.
     *
     * @param work       the scope the client's work scopes are opened in, such as the client's scope
     * @param playerName the player's name
     * @param network    the network
     * @param mapFolders the map folders a joiner searches for the game's map and saved game and downloads a missing map into
     * @return the created {@link ScrRoomClient} instance
     */
    public static @NotNull ScrRoomClient open(@NotNull WorkScope work,
                                              @NotNull String playerName,
                                              @NotNull NetworkProvider network,
                                              @NotNull MapFolders mapFolders) {
        SessionRules rules = ScrNetworkExtensionUtils.createSessionRules(network);

        if (rules == null) {
            return LanClient.open(work, playerName, network, mapFolders);
        }

        if (network instanceof BeaconLinkProvider provider) {
            SessionIdentity identity = provider.getSessionIdentity();

            if (identity != null) {
                WaitingTimes times = ScrNetworkExtensionUtils.createWaitingTimes(network);
                ScrLobbyMaps maps = new ScrLobbyMaps(mapFolders, ScrNetworkExtensionUtils.getMaximumMapLength(network));

                return EngineRoomClient.open(work, playerName, provider, identity, rules,
                                             times == null ? ScrNetworkGameFactory.WAITING_TIMES : times, maps);
            }
        }

        LOGGER.warning("ENGINE ROOM: the network {0} plays no engine rooms; its games use the native lobby.", network);

        return LanClient.open(work, playerName, network, mapFolders);
    }


    private ScrRoomClients() {
    }
}
