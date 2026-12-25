package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the client's network requester leaves the game as the game menu's Quit Mission does and drops with Drop Players.
 */
final class GameNetworkRequesterTest {
    @Test
    void leave_game_should_end_the_game_as_quit_mission() {
        List<GameMenu.Result> results = new ArrayList<>();
        int[] drops = {0};
        GameNetworkRequester requester = new GameNetworkRequester(results::add, () -> drops[0]++);

        requester.leaveGame();

        Assertions.assertEquals(List.of(GameMenu.Result.QUIT_MISSION), results);
        Assertions.assertEquals(0, drops[0]);

        requester.dropWaitingPlayers();

        Assertions.assertEquals(1, drops[0]);
        Assertions.assertEquals(List.of(GameMenu.Result.QUIT_MISSION), results, "the drop runs no menu result");
    }
}
