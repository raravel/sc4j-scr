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

/**
 * Extends the network play of the SC:R mod. A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension} of its jar;
 * {@link ScrNetworkExtensionUtils} calls the named implementations in the order of that file. The SC:R mod itself names none, so its lobbies
 * keep the native map transfer and the native slot rules, and its games run on the native Storm session.
 */
public interface ScrNetworkExtension {
    /**
     * Creates the rules of the engine session the games of a network run on. A network with session rules hosts and joins its games in the
     * engine's room lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created session rules, or {@code null} to keep the native lobby and session on the network
     */
    default @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        return null;
    }

    /**
     * Creates the waiting times of the engine games of a network that has session rules ({@link #createSessionRules}): when an awaited
     * participant is overdue, when a person may drop it and when it is dropped by itself, per connection state.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created waiting times, or {@code null} to keep the native waiting dialog's times
     */
    default @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        return null;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network that has session rules ({@link #createSessionRules}) receives. The
     * native lobby's map transfer keeps its own limit.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the longest map in bytes; {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH} by default
     */
    default long getMaximumMapLength(@NotNull NetworkProvider provider) {
        return FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH;
    }

    /**
     * Creates the map downloader of a lobby the client opened: a hosted game, a hosted saved game or a joined game, on the client's network
     * and provider session. The players of a lobby all run the same mod, as a host refuses a joiner of another LAN join version
     * ({@link LanLobby#JOIN_VERSION}).
     *
     * @param client the client, with its network and session
     * @param lobby  the lobby
     * @return the created downloader, or {@code null} to keep the transfer of message {@code 0x4f}
     */
    default @Nullable LanMapDownloader createMapDownloader(@NotNull LanClient client, @NotNull LanLobby lobby) {
        return null;
    }

    /**
     * Tells whether the host of a Use Map Settings lobby may give a computer the player slots the map leaves to humans
     * ({@link LanLobby#setComputersInHumanSlotsAllowed}). The extension answers the same for every lobby; when no extension allows them, those
     * slots stay open or closed as in the SC:R lobby.
     *
     * @return {@code true} if the host may give computers those slots, {@code false} otherwise
     */
    default boolean allowsComputersInHumanSlots() {
        return false;
    }
}
