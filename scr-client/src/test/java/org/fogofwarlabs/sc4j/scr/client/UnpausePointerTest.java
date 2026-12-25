package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the pointer moves to the middle of the game screen when the triggers resume the game unless a plugin of the game keeps it.
 */
final class UnpausePointerTest {
    @Test
    void is_pointer_recentred_at_unpause_should_hold_unless_a_plugin_keeps_the_pointer() {
        ScrGamePlugin plain = new ScrGamePlugin() {
        };
        ScrGamePlugin keeping = new ScrGamePlugin() {
            @Override
            public boolean isPointerRecentredAtUnpause() {
                return false;
            }
        };

        Assertions.assertTrue(Main.isPointerRecentredAtUnpause(new ScrGamePlugin[0]), "the native recenter");
        Assertions.assertTrue(Main.isPointerRecentredAtUnpause(new ScrGamePlugin[]{plain}));
        Assertions.assertFalse(Main.isPointerRecentredAtUnpause(new ScrGamePlugin[]{plain, keeping}));
    }
}
