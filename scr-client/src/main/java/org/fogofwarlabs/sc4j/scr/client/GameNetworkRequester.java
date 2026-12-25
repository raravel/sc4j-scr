package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * The client's network requester of a live network game ({@link ScrNetworkRequester}): leaving the game runs the game menu's Quit Mission
 * result, and the drop presses the waiting dialog's Drop Players.
 */
final class GameNetworkRequester implements ScrNetworkRequester {
    private final @NotNull Consumer<GameMenu.@NotNull Result> menuResults;
    private final @NotNull Runnable drop;

    /**
     * Creates a {@link GameNetworkRequester} instance.
     *
     * @param menuResults applies a game menu result to the running game
     * @param drop        drops the players the running game waits for
     */
    GameNetworkRequester(@NotNull Consumer<GameMenu.@NotNull Result> menuResults, @NotNull Runnable drop) {
        this.menuResults = menuResults;
        this.drop        = drop;
    }

    /**
     * Leaves the network game as the game menu's Quit Mission does: the local player leaves the network session and the game ends as a
     * defeat, with the score screen. It works at any time, also while the game waits for players.
     */
    @Override
    public void leaveGame() {
        this.menuResults.accept(GameMenu.Result.QUIT_MISSION);
    }

    /**
     * Presses the waiting dialog's Drop Players button: once the countdown reached zero the overdue players are dropped, or the local player
     * leaves when fewer players respond than stall; before, nothing happens.
     */
    @Override
    public void dropWaitingPlayers() {
        this.drop.run();
    }
}
