package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verifies that a replay seek back restores the local state of its target and drops the viewer's actions and values after the target.
 */
@RequiresInstallation
final class ReplaySeekBackTest {
    /**
     * The melee replay, whose replay player keeps a snapshot every 1000 ticks.
     */
    private static final @NotNull String REPLAY = GameTestResources.REPLAY_TERRAN_VS_COMPUTER;

    /**
     * The frame the replay plays to before the seek back, and the frame of the seek back, after the first snapshot.
     */
    private static final int SEEK_BACK_FROM_FRAME = 2400;
    private static final int SEEK_BACK_FRAME = 1200;
    /**
     * The most game loops the seek may run.
     */
    private static final int MAXIMUM_SEEK_LOOPS = 1000;

    /**
     * The tick that writes a message line, after the snapshot the seek restores and before the seek's target, the line, and how long it shows.
     */
    private static final int MESSAGE_TICK = 1150;
    private static final byte @NotNull [] MESSAGE = "seek line".getBytes(StandardCharsets.US_ASCII);
    private static final int MESSAGE_MILLISECONDS = 60000;

    /**
     * The frame of the viewer's first choice in the vision dialog, before the snapshot the seek restores, and of the viewer's second choice,
     * after the seek's target; the players each choice shows and whether it reveals the map.
     */
    private static final int FIRST_CHOICE_FRAME = 500;
    private static final int SECOND_CHOICE_FRAME = 1800;
    private static final int FIRST_CHOICE_MASK = 0x01;
    private static final int SECOND_CHOICE_MASK = 0x02;

    /**
     * The viewer's screen and mouse positions while the replay plays to {@link #SEEK_BACK_FROM_FRAME}, and at the seek.
     */
    private static final int PLAYED_SCREEN_X = 64;
    private static final int PLAYED_SCREEN_Y = 96;
    private static final int PLAYED_MOUSE_X = 10;
    private static final int PLAYED_MOUSE_Y = 20;
    private static final int SEEK_SCREEN_X = 640;
    private static final int SEEK_SCREEN_Y = 480;
    private static final int SEEK_MOUSE_X = 300;
    private static final int SEEK_MOUSE_Y = 200;
    private static final int PLAYED_MOUSE_BUTTONS = 1;
    private static final int SEEK_MOUSE_BUTTONS = 2;

    /**
     * The frame after the seek's target at which the viewer's playback pauses, and the ticks it runs held paused there.
     */
    private static final int HELD_FRAME = 1600;
    private static final int HELD_TICKS = 4;

    /**
     * The frame the playback reaches again after the seek back, past the viewer's second choice.
     */
    private static final int REPLAYED_FRAME = 2000;

    /**
     * Starts the replay as a client plays it back, with message lines that need no client and a tick that writes {@link #MESSAGE}.
     *
     * @param gameData the installed game data
     * @param seekBack whether the replay player seeks back
     * @return the started runtime
     * @throws IOException if the replay or the installed text files cannot be read
     */
    private static @NotNull ReplayRuntime startReplay(@NotNull GameData gameData, boolean seekBack) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, REPLAY, seekBack);
        MessageLines lines = runtime.getGame().getInterfaceLink().getMessageLines();

        RerunScenario.prepareMessageLines(runtime.getGame());
        // The tick writes a message line as a trigger does.
        runtime.getSimulation().addTickListener((engineGame, tick) -> {
            if (tick == MESSAGE_TICK) {
                lines.writeGameMessage(MESSAGE, MESSAGE_MILLISECONDS);
            }
        });

        return runtime;
    }

    /**
     * Plays a replay to a frame; the viewer makes the first choice of the vision dialog and, if asked, the second one on the way.
     *
     * @param runtime      the runtime
     * @param frame        the frame to play to
     * @param secondChoice whether the viewer makes the second choice
     */
    private static void playTo(@NotNull ReplayRuntime runtime, int frame, boolean secondChoice) {
        ReplaySession session = runtime.getSession();
        LocalVision vision = runtime.getGame().getLocalVision();

        Assertions.assertNotNull(session);

        while (session.getLastCompletedFrame() < frame) {
            if (session.getLastCompletedFrame() == FIRST_CHOICE_FRAME) {
                vision.acceptDialog(FIRST_CHOICE_MASK, false);
            }

            if (secondChoice && session.getLastCompletedFrame() == SECOND_CHOICE_FRAME) {
                vision.acceptDialog(SECOND_CHOICE_MASK, true);
            }

            Assertions.assertTrue(runtime.runTick(), runtime.getPhase());
        }
    }

    /**
     * Runs the game loops of a requested seek until it reaches its frame.
     *
     * @param runtime the runtime
     */
    private static void finishSeek(@NotNull ReplayRuntime runtime) {
        for (int loop = 0; loop < MAXIMUM_SEEK_LOOPS && runtime.isSeeking(); loop++) {
            runtime.update(0, () -> true);
        }

        Assertions.assertFalse(runtime.isSeeking());
        Assertions.assertNull(runtime.getFailure());
    }


    /**
     * @param lines the message lines
     * @return the bytes and the deadline of every line
     */
    private static @NotNull String readLines(@NotNull MessageLines lines) {
        StringBuilder text = new StringBuilder();

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            text.append(Arrays.toString(lines.getLine(line))).append('@').append(lines.getDeadline(line)).append('\n');
        }

        return text.toString();
    }

    /**
     * @param vision the vision
     * @return the replay vision mask, the comparison mask, the reveal and the players the dialog unchecked
     */
    private static @NotNull String readVision(@NotNull LocalVision vision) {
        return vision.getReplayMask() + " " + vision.getComparisonMask() + " " + vision.isRevealed() + " " + vision.getHiddenPlayers();
    }

    /**
     * @param link the interface link of the game
     * @return the screen and mouse positions and the mouse buttons the tick reads
     */
    private static @NotNull String readViewerValues(@NotNull InterfaceLink link) {
        LocalView view = link.getLocalView();

        return view.getScreenX() + " " + view.getScreenY() + " " + view.getMouseX() + " " + view.getMouseY() + " " +
               link.getLocalInterface().getMouseButtons();
    }


    @Test
    void seek_back_restores_the_local_section_of_the_target() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime straight = startReplay(gameData, false);
            ReplayRuntime runtime = startReplay(gameData, true);
            ReplaySession straightSession = straight.getSession();
            ReplaySession session = runtime.getSession();

            Assertions.assertNotNull(straightSession);
            Assertions.assertNotNull(session);

            playTo(straight, SEEK_BACK_FRAME, false);
            playTo(runtime, SEEK_BACK_FROM_FRAME, true);

            runtime.requestSeek(SEEK_BACK_FRAME);
            finishSeek(runtime);

            Assertions.assertEquals(SEEK_BACK_FRAME, session.getLastCompletedFrame());
            Assertions.assertEquals(straightSession.getLastCompletedFrame(), session.getLastCompletedFrame());
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), runtime.getSimulation().getGame().computeStateHash());

            MessageLines lines = runtime.getGame().getInterfaceLink().getMessageLines();

            Assertions.assertTrue(readLines(lines).contains(Arrays.toString(MESSAGE)), "the line of the seek's ticks shows");
            Assertions.assertEquals(readLines(straight.getGame().getInterfaceLink().getMessageLines()), readLines(lines));
            Assertions.assertEquals(readVision(straight.getGame().getLocalVision()), readVision(runtime.getGame().getLocalVision()),
                                    "the vision of the target, without the choice after it");
        }
    }

    @Test
    void seek_back_over_held_ticks_reads_the_viewer_values_after_the_course_change() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime runtime = startReplay(gameData, true);
            InterfaceLink link = runtime.getGame().getInterfaceLink();
            LocalView view = link.getLocalView();
            List<String> read = new ArrayList<>();

            ReplayPlayer player = runtime.getPlayer();

            Assertions.assertNotNull(player);

            view.setView(PLAYED_SCREEN_X, PLAYED_SCREEN_Y, PLAYED_MOUSE_X, PLAYED_MOUSE_Y);
            link.getLocalInterface().setMouseButtons(PLAYED_MOUSE_BUTTONS);
            playTo(runtime, HELD_FRAME, false);

            for (int tick = 0; tick < HELD_TICKS; tick++) {
                Assertions.assertTrue(player.runPausedTick());
            }

            playTo(runtime, SEEK_BACK_FROM_FRAME, false);

            view.setView(SEEK_SCREEN_X, SEEK_SCREEN_Y, SEEK_MOUSE_X, SEEK_MOUSE_Y);
            link.getLocalInterface().setMouseButtons(SEEK_MOUSE_BUTTONS);

            String seekValues = readViewerValues(link);

            runtime.getSimulation().addTickListener((engineGame, tick) -> read.add(readViewerValues(link)));
            runtime.requestSeek(SEEK_BACK_FRAME);
            finishSeek(runtime);

            Assertions.assertFalse(read.isEmpty(), "the seek runs ticks");
            Assertions.assertEquals(List.of(seekValues), read.stream().distinct().toList(), "every tick of the seek reads the viewer's values");
            Assertions.assertEquals(seekValues, readViewerValues(link), "the viewer's values after the seek");
        }
    }

    @Test
    void seek_back_drops_the_viewer_actions_and_values_after_the_target() throws IOException {
        try (GameData gameData = GameData.load(CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute()))) {
            ReplayRuntime straight = startReplay(gameData, false);
            ReplayRuntime runtime = startReplay(gameData, true);
            InterfaceLink link = runtime.getGame().getInterfaceLink();
            LocalView view = link.getLocalView();
            List<String> read = new ArrayList<>();

            view.setView(PLAYED_SCREEN_X, PLAYED_SCREEN_Y, PLAYED_MOUSE_X, PLAYED_MOUSE_Y);
            link.getLocalInterface().setMouseButtons(PLAYED_MOUSE_BUTTONS);
            playTo(straight, REPLAYED_FRAME, false);
            playTo(runtime, SEEK_BACK_FROM_FRAME, true);

            view.setView(SEEK_SCREEN_X, SEEK_SCREEN_Y, SEEK_MOUSE_X, SEEK_MOUSE_Y);
            link.getLocalInterface().setMouseButtons(SEEK_MOUSE_BUTTONS);

            String seekValues = readViewerValues(link);

            runtime.getSimulation().addTickListener((engineGame, tick) -> read.add(readViewerValues(link)));
            runtime.requestSeek(SEEK_BACK_FRAME);
            finishSeek(runtime);
            playTo(runtime, REPLAYED_FRAME, false);

            Assertions.assertFalse(read.isEmpty(), "the seek runs ticks");
            Assertions.assertEquals(List.of(seekValues), read.stream().distinct().toList(),
                                    "every tick of the seek and of the playback after it reads the viewer's values");
            Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), runtime.getSimulation().getGame().computeStateHash());
            Assertions.assertEquals(readVision(straight.getGame().getLocalVision()), readVision(runtime.getGame().getLocalVision()),
                                    "the viewer's choice after the target does not apply again");
        }
    }
}
