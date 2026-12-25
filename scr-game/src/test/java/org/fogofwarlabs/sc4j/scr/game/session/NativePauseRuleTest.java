package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the native pause rule: always outside a network game, three pauses per human in one, any player resumes, never by itself, on the shared
 * pause bytes.
 */
final class NativePauseRuleTest {
    private static final int INITIAL_PAUSES = 3;
    /**
     * A pause count an EUD write leaves in the shared bytes.
     */
    private static final byte WRITTEN_PAUSES = 7;

    private static final int HUMAN_SLOT = 0;
    private static final int COMPUTER_SLOT = 1;
    private static final int OBSERVER_SLOT = -1;
    /**
     * The slots whose record is a human: slot {@code 0}.
     */
    private static final int HUMAN_SLOTS = 1 << HUMAN_SLOT;

    /**
     * Creates a pause view of a game whose slot {@link #HUMAN_SLOT} is a human in the game.
     *
     * @param networkGame whether the game runs over a network
     * @return the created {@link LivePauseState} instance
     */
    private static @NotNull LivePauseState createState(boolean networkGame) {
        LivePauseState state = new LivePauseState();

        state.setGame(networkGame, HUMAN_SLOTS);
        state.update(HUMAN_SLOTS, 0, 0);

        return state;
    }


    @Test
    void native_rule_lets_every_player_pause_outside_a_network_game_without_taking_a_pause() {
        NativePauseRule rule = new NativePauseRule(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        LivePauseState state = createState(false);

        for (int pause = 0; pause <= INITIAL_PAUSES; pause++) {
            Assertions.assertTrue(rule.mayPause(state, HUMAN_SLOT));
            rule.onPaused(state, HUMAN_SLOT);
        }

        Assertions.assertTrue(rule.mayPause(state, COMPUTER_SLOT));
        Assertions.assertTrue(rule.mayPause(state, OBSERVER_SLOT));
        Assertions.assertEquals(INITIAL_PAUSES, rule.getPausesLeft(HUMAN_SLOT));
    }

    @Test
    void native_rule_gives_each_network_human_three_pauses() {
        byte[] pauses = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        NativePauseRule rule = new NativePauseRule(pauses);
        LivePauseState state = createState(true);

        Assertions.assertEquals(INITIAL_PAUSES, pauses[HUMAN_SLOT], "the rule starts every count at three");
        Assertions.assertFalse(rule.mayPause(state, COMPUTER_SLOT), "a computer slot never pauses");
        Assertions.assertFalse(rule.mayPause(state, OBSERVER_SLOT), "an observer never pauses");

        for (int pause = 0; pause < INITIAL_PAUSES; pause++) {
            Assertions.assertTrue(rule.mayPause(state, HUMAN_SLOT));
            Assertions.assertTrue(rule.mayPause(state, HUMAN_SLOT), "the query changes nothing");

            rule.onPaused(state, HUMAN_SLOT);
            rule.onResumed(state, HUMAN_SLOT);

            Assertions.assertEquals(INITIAL_PAUSES - pause - 1, rule.getPausesLeft(HUMAN_SLOT));
        }

        Assertions.assertFalse(rule.mayPause(state, HUMAN_SLOT));

        rule.onPaused(state, HUMAN_SLOT);

        Assertions.assertEquals(0, rule.getPausesLeft(HUMAN_SLOT), "no count below zero");
    }

    @Test
    void native_rule_lets_any_player_resume_and_never_resumes_by_itself() {
        NativePauseRule rule = new NativePauseRule(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        LivePauseState state = createState(true);

        rule.onPaused(state, HUMAN_SLOT);
        state.setPausingSlot(HUMAN_SLOT);

        for (int step = 0; step < INITIAL_PAUSES; step++) {
            state.countTurnStep();

            Assertions.assertFalse(rule.shouldResume(state));
        }

        Assertions.assertTrue(rule.mayResume(state, HUMAN_SLOT));
        Assertions.assertTrue(rule.mayResume(state, COMPUTER_SLOT));
        Assertions.assertTrue(rule.mayResume(state, OBSERVER_SLOT));
    }

    @Test
    void native_rule_reads_the_shared_pause_bytes() {
        byte[] pauses = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        NativePauseRule rule = new NativePauseRule(pauses);

        pauses[HUMAN_SLOT] = WRITTEN_PAUSES;

        Assertions.assertEquals(WRITTEN_PAUSES, rule.getPausesLeft(HUMAN_SLOT));

        pauses[HUMAN_SLOT] = 0;

        Assertions.assertFalse(rule.mayPause(createState(true), HUMAN_SLOT));
    }
}
