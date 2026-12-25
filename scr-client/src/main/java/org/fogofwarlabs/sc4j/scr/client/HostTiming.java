package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.scr.game.replay.HostTickSource;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the host clock of a game's frames on the host the client runs on: the elapsed tick difference that the unit phase compares with its
 * host-timing diagnostic range.
 * <p>
 * The elapsed tick difference is the uptime clock minus an earlier reading of the same clock: {@code 0} or a few host ticks on every host,
 * outside the diagnostic range.
 */
public interface HostTiming extends HostTickSource {
    /**
     * Creates a {@link HostTiming} instance of the host the client runs on.
     *
     * @param clock the host uptime clock of the client platform
     * @return the created {@link HostTiming} instance: a {@link WindowsHostTiming} on Windows x64, a {@link PortableHostTiming} otherwise
     */
    static @NotNull HostTiming create(@NotNull HostTickClock clock) {
        return WindowsHostTiming.isSupported() ? new WindowsHostTiming(clock) : new PortableHostTiming(clock);
    }
}
