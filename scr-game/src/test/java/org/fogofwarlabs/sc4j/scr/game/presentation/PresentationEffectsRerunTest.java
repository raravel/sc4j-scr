package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.test.CampaignMissionScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that {@link PresentationEffects} presents each effect of campaign mission ticks that run again after a restore once and takes back the
 * effects that the run again lacks.
 */
@RequiresInstallation
final class PresentationEffectsRerunTest {
    /**
     * The campaign mission, played as StarCraft, whose first transmission plays its sound at {@link #TRANSMISSION_TICK}.
     */
    private static final @NotNull String MISSION = "terran-1";
    /**
     * The tick of the mission's first transmission, with its trigger sound and its text.
     */
    private static final int TRANSMISSION_TICK = 156;
    /**
     * The tick of the capture, a few ticks before {@link #TRANSMISSION_TICK}.
     */
    private static final int CAPTURE_TICK = 150;
    /**
     * The ticks that run after the capture: past the transmission and the match window of its trigger sound.
     */
    private static final int RERUN_TICKS = 48;
    /**
     * The ticks after the capture before the chat line is written.
     */
    private static final int TICKS_BEFORE_CHAT = 2;
    /**
     * The ticks of a run that holds output at its end.
     */
    private static final int HELD_RUN_TICKS = 8;

    /**
     * The sender of the chat line, a slot past the playable players, whose line has no name prefix.
     */
    private static final int CHAT_SENDER = PlayerTable.PLAYABLE_PLAYER_SLOTS;
    private static final byte @NotNull [] CHAT_TEXT = "late line".getBytes(StandardCharsets.US_ASCII);

    /**
     * Runs the started mission with its effects presented to {@link #CAPTURE_TICK}, confirming each tick.
     *
     * @param game the started mission
     * @param live the runtime of the mission
     * @return the scenario at the capture tick
     */
    private static @NotNull RerunScenario startAtCapture(@NotNull LiveGame game, @NotNull ReplayRuntime live) {
        RerunScenario.prepareMessageLines(live.getGame());

        RerunScenario scenario = new RerunScenario(live, game, GameSpeed.FASTEST_DURATION);

        while (scenario.getTick() < CAPTURE_TICK) {
            scenario.runTick();
            scenario.confirm();
        }

        return scenario;
    }

    private static void restore(@NotNull RerunScenario scenario) {
        try {
            scenario.restore();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    private static @NotNull List<String> findPlayed(@NotNull RerunScenario scenario, @NotNull String prefix) {
        return scenario.getSink().getPlayed().stream().filter(line -> line.startsWith(prefix)).toList();
    }

    private static byte @NotNull [] @NotNull [] captureLines(@NotNull MessageLines lines) {
        byte[][] captured = new byte[MessageLines.LINE_COUNT][];

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            captured[line] = lines.getLine(line);
        }

        return captured;
    }


    @Test
    void rerun_plays_no_effect_twice() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);

            scenario.capture();

            long[] first = scenario.runTicks(RERUN_TICKS);
            List<String> played = scenario.getSink().getPlayed();

            Assertions.assertTrue(scenario.getSink().countPlayed(RerunScenario.TRIGGER_SOUND) > 0, "the run plays a trigger sound");
            Assertions.assertTrue(scenario.getSink().countPlayed(RerunScenario.TRANSMISSION) > 0, "the run shows a transmission");
            Assertions.assertTrue(scenario.getSink().countPlayed(RerunScenario.TEXT) > 0, "the run presents text");

            restore(scenario);

            Assertions.assertArrayEquals(first, scenario.runTicks(RERUN_TICKS), "the state hashes of the run again");
            Assertions.assertEquals(played, scenario.getSink().getPlayed(), "the run again plays no effect");
            Assertions.assertEquals(List.of(), scenario.getSink().getCancelled(), "the run again takes no effect back");
        });
    }

    @Test
    void rerun_cancels_a_trigger_wav_its_new_run_no_longer_has() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);

            List<String> earlier = findPlayed(scenario, RerunScenario.TRIGGER_SOUND);

            scenario.capture();
            scenario.runTicks(RERUN_TICKS);

            List<String> sounds = findPlayed(scenario, RerunScenario.TRIGGER_SOUND);

            Assertions.assertEquals(earlier.size() + 1, sounds.size(), "the run plays the sound of the transmission");

            restore(scenario);

            ScrTriggerContext triggers = live.getGame().getTriggerContext();

            Assertions.assertNotNull(triggers);
            // A game paused before the transmission runs no trigger and plays no trigger sound.
            Assertions.assertTrue(triggers.pauseGame());

            scenario.runTicks(RERUN_TICKS);

            Assertions.assertEquals(sounds, findPlayed(scenario, RerunScenario.TRIGGER_SOUND), "the sound plays once");
            Assertions.assertEquals(1, scenario.getSink().getCancelled().stream().filter(sounds.getLast()::equals).count(),
                                    "the sound that the new course no longer has stops once");
        });
    }

    @Test
    void rerun_presents_a_late_chat_line_once() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            MessageLines lines = live.getGame().getInterfaceLink().getMessageLines();
            List<byte[]> chats = new ArrayList<>();

            lines.setChatListener((line, style, color, sender, textStart, source) -> chats.add(line.clone()));
            scenario.capture();

            long[] first = scenario.runTicks(TICKS_BEFORE_CHAT);

            lines.writeChat(CHAT_SENDER, CHAT_TEXT);

            long[] later = scenario.runTicks(RERUN_TICKS - TICKS_BEFORE_CHAT);
            byte[][] firstLines = captureLines(lines);

            Assertions.assertEquals(1, chats.size(), "the chat line is presented when it is written");

            restore(scenario);

            Assertions.assertArrayEquals(first, scenario.runTicks(TICKS_BEFORE_CHAT));
            Assertions.assertArrayEquals(later, scenario.runTicks(RERUN_TICKS - TICKS_BEFORE_CHAT));
            Assertions.assertEquals(1, chats.size(), "the run again writes the chat line without presenting it");
            Assertions.assertArrayEquals(firstLines, captureLines(lines), "the lines after the run again");
            Assertions.assertTrue(findPlayed(scenario, RerunScenario.TEXT + TextReport.Kind.CHAT).isEmpty(), "no tick presents the chat line");
        });
    }

    @Test
    void restore_drops_the_events_of_the_discarded_run() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);
            InterfaceLink link = live.getGame().getInterfaceLink();

            scenario.capture();
            scenario.runTicks(HELD_RUN_TICKS);

            List<String> played = scenario.getSink().getPlayed();

            // The discarded run holds output that no tick submitted yet.
            link.getPauseNotices().add(new PauseNotice(0, true, PauseNotice.UNCOUNTED));
            link.getModeRequests().leavePlacement();

            restore(scenario);

            Assertions.assertEquals(0, link.getPauseNotices().getCount());
            Assertions.assertEquals(0, link.getModeRequests().getCount());
            Assertions.assertEquals(0, link.getAttackAlertEvents().getCount());
            Assertions.assertEquals(0, link.getCommandErrorEvents().getCount());
            Assertions.assertEquals(0, link.getNotificationEvents().getCount());
            Assertions.assertEquals(List.of(), link.getMessageLines().takeTextReports());

            scenario.runTicks(HELD_RUN_TICKS);

            Assertions.assertEquals(played, scenario.getSink().getPlayed(), "the run again plays no output of the discarded run");
        });
    }

    @Test
    void rerun_ends_a_cursor_mode_once() throws IOException {
        CampaignMissionScenario.run(ExternalInput.INSTALLATION.getPath(), MISSION, false, (game, live) -> {
            RerunScenario scenario = startAtCapture(game, live);

            int earlier = scenario.getSink().countPlayed(RerunScenario.MODE);

            scenario.capture();
            scenario.runTicks(RERUN_TICKS);

            int requests = scenario.getSink().countPlayed(RerunScenario.MODE);

            // Without a selected unit every tick ends the cursor modes.
            Assertions.assertEquals(earlier + RERUN_TICKS, requests);

            restore(scenario);
            scenario.runTicks(RERUN_TICKS);

            Assertions.assertEquals(requests, scenario.getSink().countPlayed(RerunScenario.MODE), "the run again ends no mode again");
        });
    }
}
