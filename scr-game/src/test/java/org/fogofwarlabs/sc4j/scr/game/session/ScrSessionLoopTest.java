package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.state.RuntimeRandom;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Checks melee games of several peers over engine network sessions through {@link ScrSessionLoop}: commands, tick hashes, history and replay,
 * leave and drop, pause, the turn steps of a speed override and the waiting-for-players dialog.
 */
@RequiresInstallation
final class ScrSessionLoopTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "session";
    /**
     * A game name with a speed override of 21 milliseconds a frame: at 24 turns per second the turn-wait budget runs out about every second
     * game loop.
     */
    private static final @NotNull String OVERRIDE_GAME_NAME = "session #X3";
    private static final int SEED = 0x5E5510;

    private static final int COMMAND_TICK = 40;
    private static final int MOVING_TICK = 100;
    private static final int LAST_TICK = 240;
    /**
     * The target of the moves: a walkable point, each player's row apart.
     */
    private static final int MOVE_X = 1000;
    private static final int MOVE_Y = 1000;
    private static final int MOVE_ROW = 100;
    /**
     * The most units of one selection.
     */
    private static final int SELECTION_LIMIT = 12;
    /**
     * The right-click command: x, y, target handle, target unit type, queued flag.
     */
    private static final int RIGHT_CLICK_SIZE = 11;

    private static final int LEAVE_TICK = 60;
    private static final int PAUSE_TICK = 50;
    private static final int PAUSED_TICK = 120;

    /**
     * The ticks the faster peers may run ahead of a silent peer, past the delay of their sessions.
     */
    private static final int AHEAD_TICKS = 32;
    private static final long WAITED_MILLIS = SessionMapGameScenario.OVERDUE_MILLIS + 1000L;
    /**
     * A wait far beyond the native drop countdown, which the session's own waiting does not cut.
     */
    private static final long LONG_WAIT_MILLIS = 120_000L;

    /**
     * The Leave Game reason byte of a leave and of a drop.
     */
    private static final byte LEAVE_REASON_BYTE = 3;
    private static final byte DROP_REASON_BYTE = 6;

    private static @NotNull SessionMapGameScenario start(@NotNull GameData gameData, int @NotNull [] playerIds, @NotNull String gameName) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);

        return SessionMapGameScenario.startMelee(gameData, mapPath, playerIds, SEED, gameName, InputMode.DELAY);
    }

    /**
     * Checks that every peer hashed every tick alike, recorded the same history and replay and saw no desync.
     *
     * @param scenario the scenario, every peer at the same tick
     */
    private static void assertSameGames(@NotNull SessionMapGameScenario scenario) {
        LiveGame first = scenario.getLiveGame(0);
        long frames = scenario.getGame(0).getCurrentFrame();

        for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
            LiveGame live = scenario.getLiveGame(peer);

            Assertions.assertEquals(scenario.getSharedHashes(0), scenario.getSharedHashes(peer), "peer " + peer);
            Assertions.assertEquals(scenario.getTurnCounts(0), scenario.getTurnCounts(peer), "peer " + peer);
            Assertions.assertEquals(describe(first), describe(live), "peer " + peer);
            Assertions.assertArrayEquals(first.writeReplay(frames, 0), live.writeReplay(frames, 0), "peer " + peer);
            Assertions.assertEquals(0, live.getSyncMismatches(), "peer " + peer);
        }
    }

    /**
     * Selects the local player's workers and orders them to the move target, in the player's own row.
     *
     * @param live the live game of the player's peer
     * @param game the game of the player's peer
     */
    private static void moveWorkers(@NotNull LiveGame live, @NotNull Game game) {
        UnitPool pool = game.getUnitSystem().getUnitPool();
        List<Integer> handles = new ArrayList<>();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0 && handles.size() < SELECTION_LIMIT; index = pool.getNextCreatedIndex(index)) {
            Unit unit = pool.getUnit(index);

            if (unit.getOwnerIndex() == live.getLocalPlayer() && isWorker(unit)) {
                handles.add(pool.getHandle(index));
            }
        }

        Assertions.assertFalse(handles.isEmpty(), "the local player has workers");

        ByteBuffer select = ByteBuffer.allocate(Byte.BYTES + Integer.BYTES * handles.size()).order(ByteOrder.LITTLE_ENDIAN);

        select.put((byte) handles.size());

        for (int handle : handles) {
            select.putInt(handle);
        }

        Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, select.array()));

        ByteBuffer order = ByteBuffer.allocate(RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        order.putShort((short) MOVE_X).putShort((short) (MOVE_Y + MOVE_ROW * live.getLocalPlayer())).putInt(0).putShort((short) ScrUnitIds.NONE)
             .put((byte) 0);

        Assertions.assertTrue(live.submit(ReplayCommandIds.RIGHT_CLICK_121, order.array()));
    }

    /**
     * @return {@code true} if a worker of the player runs a move order, {@code false} otherwise
     */
    private static boolean isMovingWorkers(@NotNull Game game, int player) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0; index = pool.getNextCreatedIndex(index)) {
            Unit unit = pool.getUnit(index);

            if (unit.getOwnerIndex() == player && isWorker(unit) && unit.getPrimaryOrder() == ScrOrderIds.MOVE) {
                return true;
            }
        }

        return false;
    }

    private static boolean isWorker(@NotNull Unit unit) {
        int type = unit.getUnitId();

        return type == ScrUnitIds.TERRAN_SCV || type == ScrUnitIds.ZERG_DRONE || type == ScrUnitIds.PROTOSS_PROBE;
    }

    /**
     * @return the history of a live game, one line per command: its frame, network id, type and payload
     */
    private static @NotNull List<@NotNull String> describe(@NotNull LiveGame live) {
        List<String> lines = new ArrayList<>();

        for (ReplayCommand command : live.getHistory()) {
            lines.add(command.getFrame() + " " + command.getPlayerId() + " " + command.getTypeId() + " " + HexFormat.of().formatHex(command.getPayload()));
        }

        return lines;
    }

    private static int countRightClicks(@NotNull LiveGame live, int playerId) {
        int count = 0;

        for (ReplayCommand command : live.getHistory()) {
            if (command.getTypeId() == ReplayCommandIds.RIGHT_CLICK_121 && command.getPlayerId() == playerId) {
                count++;
            }
        }

        return count;
    }

    private static @NotNull ReplayCommand findLeaveGame(@NotNull LiveGame live, int playerId) {
        for (ReplayCommand command : live.getHistory()) {
            if (command.getTypeId() == ReplayCommandIds.LEAVE_GAME && command.getPlayerId() == playerId) {
                return command;
            }
        }

        return Assertions.fail("No Leave Game command of player " + playerId);
    }


    @Test
    void two_peers_command_their_own_players_and_hash_every_tick_alike() throws IOException {
        this.playMoves(new int[]{1, 0});
    }

    @Test
    void four_peers_command_their_own_players_and_hash_every_tick_alike() throws IOException {
        this.playMoves(new int[]{2, 0, 3, 1});
    }

    @Test
    void a_leave_records_leave_game_at_the_same_frame_on_every_other_peer() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData, new int[]{0, 2, 1}, GAME_NAME);
            int leaving = 1;
            int leavingId = scenario.getLiveGame(leaving).getLocalPlayerId();

            scenario.runTicks(LEAVE_TICK);
            scenario.getLiveGame(leaving).leaveNetwork();
            scenario.runTicks(LAST_TICK);

            PeerDeparture departure = scenario.getLiveGame(leaving).getLocalDeparture();

            Assertions.assertTrue(scenario.isEnded(leaving));
            Assertions.assertEquals(GameEnd.LEFT_NETWORK, scenario.getGame(leaving).getEnd());
            Assertions.assertNotNull(departure);
            Assertions.assertEquals(LiveGame.LEAVE_REASON, departure.getReason());

            List<ReplayCommand> leaves = new ArrayList<>();

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                if (peer == leaving) {
                    continue;
                }

                ReplayCommand leave = findLeaveGame(scenario.getLiveGame(peer), leavingId);

                Assertions.assertArrayEquals(new byte[]{LEAVE_REASON_BYTE}, leave.getPayload(), "peer " + peer);
                Assertions.assertEquals(LAST_TICK, scenario.getSharedHashes(peer).size(), "peer " + peer);
                leaves.add(leave);
            }

            Assertions.assertEquals(leaves.getFirst().getFrame(), leaves.getLast().getFrame());
            Assertions.assertEquals(scenario.getSharedHashes(0), scenario.getSharedHashes(2));
            Assertions.assertEquals(describe(scenario.getLiveGame(0)), describe(scenario.getLiveGame(2)));
        }
    }

    @Test
    void a_pause_and_its_resume_hold_every_peer_at_the_same_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData, new int[]{1, 0}, GAME_NAME);

            scenario.runTicks(PAUSE_TICK);
            scenario.getLiveGame(1).requestPause();
            scenario.runTicks(PAUSED_TICK);

            int pausedFrame = scenario.getGame(0).getCurrentFrame();

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                Assertions.assertTrue(scenario.getLiveGame(peer).isPaused(), "peer " + peer);
                Assertions.assertEquals(pausedFrame, scenario.getGame(peer).getCurrentFrame(), "peer " + peer);
            }

            Assertions.assertTrue(pausedFrame < PAUSED_TICK, "the pause holds the frames");

            scenario.getLiveGame(1).requestResume();
            scenario.runTicks(LAST_TICK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                Assertions.assertFalse(scenario.getLiveGame(peer).isPaused(), "peer " + peer);
                Assertions.assertTrue(scenario.getGame(peer).getCurrentFrame() > pausedFrame, "peer " + peer);
            }

            assertSameGames(scenario);
        }
    }

    @Test
    void a_speed_override_runs_the_turn_steps_of_the_native_turn_wait_budget() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData, new int[]{0, 1}, OVERRIDE_GAME_NAME);

            scenario.runTicks(LAST_TICK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                GameSpeed timing = scenario.getFrameTiming(peer);
                int timeout = timing.getTimeouts()[timing.getSpeedIndex()];
                List<Integer> turnCounts = scenario.getTurnCounts(peer);
                int loops = turnCounts.size() - 1;
                int turnSteps = turnCounts.getLast() - turnCounts.getFirst();

                Assertions.assertTrue(timeout > GameSpeed.FRAME_BUDGET && timeout <= 2 * GameSpeed.FRAME_BUDGET, "peer " + peer);

                for (int tick = 1; tick < turnCounts.size(); tick++) {
                    int steps = turnCounts.get(tick) - turnCounts.get(tick - 1);

                    Assertions.assertTrue(steps == 0 || steps == 1, "peer " + peer + " tick " + tick);
                }

                for (int tick = 2; tick < turnCounts.size(); tick++) {
                    Assertions.assertTrue(turnCounts.get(tick) - turnCounts.get(tick - 2) >= 1, "peer " + peer + " tick " + tick);
                }

                Assertions.assertTrue(Math.abs((long) turnSteps * timeout - (long) loops * GameSpeed.FRAME_BUDGET) <= timeout, "peer " + peer);
            }

            assertSameGames(scenario);
        }
    }

    @Test
    void the_waiting_dialog_shows_a_silent_peer_until_drop_players_drops_it() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData, new int[]{0, 1}, GAME_NAME);
            LiveGame waiting = scenario.getLiveGame(0);
            int silentId = scenario.getLiveGame(1).getLocalPlayerId();

            scenario.runTicks(COMMAND_TICK);
            scenario.setSilent(1, true);

            for (int loop = 0; loop < AHEAD_TICKS; loop++) {
                scenario.step(0);
            }

            Assertions.assertEquals(WaitCountdown.CLOSED, waiting.getWaitCountdown(), "no turn is overdue yet");

            scenario.advanceClock(WAITED_MILLIS);
            Assertions.assertFalse(scenario.step(0));

            List<WaitingPlayer> players = waiting.getWaitingPlayers(new RuntimeRandom(SEED));

            Assertions.assertTrue(waiting.getWaitCountdown() >= 0);
            Assertions.assertEquals(1, players.size());
            Assertions.assertEquals(SessionMapGameScenario.getPlayerName(silentId), players.getFirst().getName());

            scenario.advanceClock(LONG_WAIT_MILLIS);
            Assertions.assertFalse(scenario.step(0));
            Assertions.assertTrue(waiting.getWaitCountdown() >= 0, "the session drops no player by itself");
            Assertions.assertTrue(scenario.getSession(0).getDepartures().isEmpty());

            int waitingTicks = scenario.getSharedHashes(0).size();

            waiting.dropWaitingPlayers();
            scenario.runTicks(waitingTicks + COMMAND_TICK);

            ReplayCommand leave = findLeaveGame(waiting, silentId);

            Assertions.assertArrayEquals(new byte[]{DROP_REASON_BYTE}, leave.getPayload());
            Assertions.assertEquals(DepartureKind.DROPPED, scenario.getSession(0).getDepartures().getFirst().getKind());
            Assertions.assertEquals(WaitCountdown.CLOSED, waiting.getWaitCountdown());
        }
    }


    /**
     * Plays a melee game whose peers each move their workers at the same tick and checks that the commands acted for each peer's player and
     * that the peers ran the same game.
     *
     * @param playerIds the network id of each peer's human, in peer order
     * @throws IOException if the installation cannot be read
     */
    private void playMoves(int @NotNull [] playerIds) throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SessionMapGameScenario scenario = start(gameData, playerIds, GAME_NAME);

            scenario.runTicks(COMMAND_TICK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                moveWorkers(scenario.getLiveGame(peer), scenario.getGame(peer));
            }

            scenario.runTicks(MOVING_TICK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                LiveGame live = scenario.getLiveGame(peer);
                Game game = scenario.getGame(peer);

                for (int other = 0; other < scenario.getPeerCount(); other++) {
                    int otherPlayer = scenario.getLiveGame(other).getLocalPlayer();

                    Assertions.assertTrue(isMovingWorkers(game, otherPlayer), "peer " + peer + " moves the workers of peer " + other);
                    Assertions.assertEquals(1, countRightClicks(live, scenario.getLiveGame(other).getLocalPlayerId()), "peer " + peer);
                }
            }

            scenario.runTicks(LAST_TICK);
            assertSameGames(scenario);
        }
    }
}
