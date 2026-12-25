package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Creates native command requests for player action tests.
 */
public final class NativeCommandScenario {
    /**
     * Creates an {@link ActionRequest} instance for a player's native command.
     *
     * @param game      the SC:R game
     * @param player    the player slot
     * @param commandId the native command type byte
     * @return the created {@link ActionRequest} instance
     */
    public static @NotNull ActionRequest createRequest(@NotNull Game game, int player, int commandId) {
        return ActionRequest.ofCommand(game.getEngineGame().getPlayer(player), new ReplayCommandExecutor().getCommandTypes().get(commandId));
    }


    private NativeCommandScenario() {
    }
}
