package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.test.CampaignMissionScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerPlayerResults;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that {@link PresentationEffects} shows the outcome screen of a tick only after the tick is confirmed, once per tick that made it due.
 */
@RequiresInstallation
final class OutcomeRerunTest {
    /**
     * The campaign mission, played as StarCraft.
     */
    private static final @NotNull String MISSION = "terran-1";
    /**
     * The ticks that run before the local player wins.
     */
    private static final int START_TICKS = 8;
    /**
     * The ticks that run after the capture: more than a full victory countdown.
     */
    private static final int RERUN_TICKS = 60;

    @Test
    void speculative_victory_is_not_shown_before_its_tick_is_confirmed() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = new RerunScenario(live, game, GameSpeed.FASTEST_DURATION);
            ScrTriggerContext triggers = live.getGame().getTriggerContext();
            Player local = live.getGame().getPlayerTable().getPlayer(game.getLocalPlayer());

            Assertions.assertNotNull(triggers);
            Assertions.assertNotNull(local);

            while (scenario.getTick() < START_TICKS) {
                scenario.runTick();
                scenario.confirm();
            }

            local.setVictoryState(TriggerPlayerResults.VICTORY);
            scenario.capture();

            int due = 0;

            for (int tick = 0; tick < RERUN_TICKS; tick++) {
                scenario.runTick();

                if (triggers.getOutcomeDisplay() == ScrTriggerContext.OUTCOME_VICTORY_SCREEN) {
                    due++;
                }
            }

            Assertions.assertTrue(due > 0, "the victory screen is due in the run");
            Assertions.assertEquals(0, scenario.getSink().countPlayed(RerunScenario.OUTCOME), "an unconfirmed tick shows no outcome");

            try {
                scenario.restore();
            } catch (IOException exception) {
                Assertions.fail(exception);
            }

            scenario.runTicks(RERUN_TICKS);

            Assertions.assertEquals(0, scenario.getSink().countPlayed(RerunScenario.OUTCOME), "the run again shows no outcome");

            scenario.confirm();

            Assertions.assertEquals(due, scenario.getSink().countPlayed(RerunScenario.OUTCOME), "each confirmed tick shows its outcome once");
        });
    }
}
