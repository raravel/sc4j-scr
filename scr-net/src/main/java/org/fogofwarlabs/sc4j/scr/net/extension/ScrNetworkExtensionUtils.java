package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapDownloader;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Calls the {@link ScrNetworkExtension} implementations that the jar of the running mod names. They are found once per class loader, with the
 * class loader of {@link ScrNetworkExtension}, so a mod jar in its own class loader finds its own implementations.
 */
public final class ScrNetworkExtensionUtils {
    private static final @NotNull List<@NotNull ScrNetworkExtension> EXTENSIONS;

    static {
        EXTENSIONS = ServiceLoader.load(ScrNetworkExtension.class, ScrNetworkExtension.class.getClassLoader())
                                  .stream()
                                  .map(ServiceLoader.Provider::get)
                                  .toList();
    }

    /**
     * Creates the rules of the engine session the games of a network run on: the first rules an extension creates
     * ({@link ScrNetworkExtension#createSessionRules}).
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created session rules, or {@code null} when no extension creates them: the network keeps the native lobby and session
     */
    public static @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            SessionRules rules = extension.createSessionRules(provider);

            if (rules != null) {
                return rules;
            }
        }

        return null;
    }

    /**
     * Creates the waiting times of the engine games of a network: the first times an extension creates
     * ({@link ScrNetworkExtension#createWaitingTimes}).
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created waiting times, or {@code null} when no extension creates them: the games keep the native waiting dialog's times
     */
    public static @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            WaitingTimes times = extension.createWaitingTimes(provider);

            if (times != null) {
                return times;
            }
        }

        return null;
    }

    /**
     * Creates the map downloader of a lobby: the first one an extension creates ({@link ScrNetworkExtension#createMapDownloader}).
     *
     * @param client the client, with its network and session
     * @param lobby  the lobby
     * @return the created downloader, or {@code null} when no extension creates one
     */
    public static @Nullable LanMapDownloader createMapDownloader(@NotNull LanClient client, @NotNull LanLobby lobby) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            LanMapDownloader downloader = extension.createMapDownloader(client, lobby);

            if (downloader != null) {
                return downloader;
            }
        }

        return null;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network receives: the longest an extension returns
     * ({@link ScrNetworkExtension#getMaximumMapLength}), at least {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH}.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the longest map in bytes
     */
    public static long getMaximumMapLength(@NotNull NetworkProvider provider) {
        long maximumLength = FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH;

        for (ScrNetworkExtension extension : EXTENSIONS) {
            maximumLength = Math.max(maximumLength, extension.getMaximumMapLength(provider));
        }

        return maximumLength;
    }

    /**
     * Tells whether an extension allows computers in the human slots of a Use Map Settings lobby
     * ({@link ScrNetworkExtension#allowsComputersInHumanSlots()}).
     *
     * @return {@code true} if an extension allows them, {@code false} otherwise
     */
    public static boolean allowsComputersInHumanSlots() {
        return EXTENSIONS.stream().anyMatch(ScrNetworkExtension::allowsComputersInHumanSlots);
    }


    private ScrNetworkExtensionUtils() {
    }
}
