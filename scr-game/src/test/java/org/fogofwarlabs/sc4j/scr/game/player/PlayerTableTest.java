package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Function;

/**
 * Checks that the state snapshot of the player table restores the per-player state of a running game: the state hashes are equal after the read
 * and on the following frames.
 */
@RequiresInstallation
final class PlayerTableTest {
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        Function<Game, PlayerTable> part = Game::getPlayerTable;

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, part, SnapshotRoundTripScenario.copyFromLaterGame(gameData, part));
        }
    }
}
