package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.jetbrains.annotations.NotNull;

/**
 * Names a player the waiting-for-players dialog shows: the player's name and the state of the connection to the player.
 */
public final class WaitingPlayer {
    private final @NotNull String name;
    private final @NotNull ConnectionState connectionState;

    /**
     * Creates a {@link WaitingPlayer} instance.
     *
     * @param name            the player's name
     * @param connectionState the state of the connection to the player
     */
    public WaitingPlayer(@NotNull String name, @NotNull ConnectionState connectionState) {
        this.name            = name;
        this.connectionState = connectionState;
    }

    /**
     * @return the player's name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the state of the connection to the player
     */
    public @NotNull ConnectionState getConnectionState() {
        return this.connectionState;
    }
}
