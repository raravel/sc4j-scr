package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;

/**
 * Provides the turns per second of a network game's turn stream ({@link LockstepTransport}): the native values of the room and the network.
 * A live game reads them from its transport when the transport offers them ({@link LiveGame#attachNetwork}); a transport without them names
 * none ({@link TurnRate#UNSPECIFIED}).
 */
public interface TurnRateTransport {
    /**
     * @return the turns per second of the session: the value the room chose and the network's defaults
     */
    @NotNull TurnRate getTurnRate();
}
