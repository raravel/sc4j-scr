package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the scr-net tests: test networks of engine sessions ({@link ScrRoomTestProvider}) and Beacon.Link networks of
 * the mods {@value #ENGINE_MOD_ID} and {@value #TIMED_MOD_ID} run turn-based engine sessions, and test networks of engine sessions and
 * Beacon.Link networks of {@value #TIMED_MOD_ID} take {@link #WAITING_TIMES} and {@link #MAXIMUM_MAP_LENGTH}.
 * <p>
 * Every other network keeps the native lobby, session, waiting times and the engine's longest map.
 */
public final class ScrRoomTestExtension implements ScrNetworkExtension {
    /**
     * The mod id of the session identity of a Beacon.Link network whose games run on engine sessions.
     */
    public static final @NotNull String ENGINE_MOD_ID = "scr-room-engine";
    /**
     * The mod id of the session identity of a Beacon.Link network whose games run on engine sessions and wait by {@link #WAITING_TIMES}.
     */
    public static final @NotNull String TIMED_MOD_ID = "scr-room-engine-timed";
    /**
     * The waiting times of the games of a test network of engine sessions and of a Beacon.Link network of {@value #TIMED_MOD_ID}.
     */
    public static final @NotNull WaitingTimes WAITING_TIMES = WaitingTimes.STANDARD;
    /**
     * The longest map a joiner of a game of a test network of engine sessions and of a Beacon.Link network of {@value #TIMED_MOD_ID}
     * receives.
     */
    public static final long MAXIMUM_MAP_LENGTH = 2L << 30;

    /**
     * Checks for a Beacon.Link network whose session identity is of a mod id.
     */
    private static boolean isLinkOf(@NotNull NetworkProvider provider, @NotNull String modId) {
        SessionIdentity identity = provider instanceof BeaconLinkProvider link ? link.getSessionIdentity() : null;

        return identity != null && modId.equals(identity.getModId());
    }

    /**
     * Checks for a test network of engine sessions.
     */
    private static boolean isEngineTestNetwork(@NotNull NetworkProvider provider) {
        return provider instanceof ScrRoomTestProvider testProvider && testProvider.hasEngineSessions();
    }


    /**
     * Creates a {@link ScrRoomTestExtension} instance.
     */
    public ScrRoomTestExtension() {
    }

    /**
     * Creates the rules of the engine session the games of a network run on.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return turn-based rules for a test network of engine sessions or a Beacon.Link network of {@value #ENGINE_MOD_ID} or {@value #TIMED_MOD_ID}, {@code null} otherwise
     */
    @Override
    public @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        if (isEngineTestNetwork(provider) || isLinkOf(provider, ENGINE_MOD_ID) || isLinkOf(provider, TIMED_MOD_ID)) {
            return SessionRules.turnBased(new TurnSchedule(ScrRoomTestUtils.TICKS_PER_TURN, ScrRoomTestUtils.LATENCY_TURNS));
        }

        return null;
    }

    /**
     * Creates the waiting times of the engine games of a network.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return {@link #WAITING_TIMES} for a test network of engine sessions or a Beacon.Link network of {@value #TIMED_MOD_ID}, {@code null} otherwise
     */
    @Override
    public @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        return isEngineTestNetwork(provider) || isLinkOf(provider, TIMED_MOD_ID) ? WAITING_TIMES : null;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network receives.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return {@link #MAXIMUM_MAP_LENGTH} for a test network of engine sessions or a Beacon.Link network of {@value #TIMED_MOD_ID}, {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH} otherwise
     */
    @Override
    public long getMaximumMapLength(@NotNull NetworkProvider provider) {
        return isEngineTestNetwork(provider) || isLinkOf(provider, TIMED_MOD_ID) ? MAXIMUM_MAP_LENGTH : FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH;
    }
}
