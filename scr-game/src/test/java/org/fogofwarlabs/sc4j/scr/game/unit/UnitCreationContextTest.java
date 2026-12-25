package org.fogofwarlabs.sc4j.scr.game.unit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks which creation inputs the state hash of a {@link UnitCreationContext} holds.
 */
final class UnitCreationContextTest {
    private static final int LIVE_LOCAL_PLAYER = 1;
    private static final int REPLAY_LOCAL_PLAYER = 8;

    @Test
    void compute_state_hash_should_leave_out_the_local_player_and_the_completion_refresh_flag() {
        UnitCreationContext live = new UnitCreationContext(false, true, true, false, LIVE_LOCAL_PLAYER);
        UnitCreationContext replay = new UnitCreationContext(false, true, true, true, REPLAY_LOCAL_PLAYER);

        Assertions.assertEquals(live.computeStateHash(0), replay.computeStateHash(0));
    }

    @Test
    void compute_state_hash_should_change_with_the_shared_creation_inputs() {
        int hash = new UnitCreationContext(false, false, false, false, LIVE_LOCAL_PLAYER).computeStateHash(0);

        Assertions.assertNotEquals(hash, new UnitCreationContext(true, false, false, false, LIVE_LOCAL_PLAYER).computeStateHash(0));
        Assertions.assertNotEquals(hash, new UnitCreationContext(false, true, false, false, LIVE_LOCAL_PLAYER).computeStateHash(0));
        Assertions.assertNotEquals(hash, new UnitCreationContext(false, false, true, false, LIVE_LOCAL_PLAYER).computeStateHash(0));
    }
}
