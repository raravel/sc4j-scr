package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RerunScenario;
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
import java.util.List;

/**
 * Checks that melee session games over links with mixed latencies, jitter and loss, in delay, rollback and mixed modes, confirm the same state
 * hashes, write the same replay and present the same effects as on a perfect network, also after a leave or a drop.
 */
@RequiresInstallation
final class LossyNetworkSessionTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "lossy";
    private static final int SEED = 0x1055;
    private static final int @NotNull [] PLAYER_IDS = {1, 0, 2};

    private static final long BASE_LATENCY_MILLIS = 10L;
    private static final long LATENCY_STEP_MILLIS = 20L;
    private static final int LATENCY_STEPS = 4;
    private static final long JITTER_MILLIS = 25L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0x0F_2026_1209L;

    private static final long RESEND_MILLIS = 40L;
    /**
     * The transport timeouts: the native overdue time and no automatic drop.
     */
    private static final @NotNull TransportTimeouts TIMEOUTS = new TransportTimeouts(
            RESEND_MILLIS, new WaitingTimes(SessionMapGameScenario.OVERDUE_MILLIS, 0L, WaitingTimes.NEVER)
    );

    private static final int SELECT_FRAME = 30;
    private static final int FIRST_MOVE_FRAME = 60;
    private static final int MOVE_FRAME_STEP = 25;
    private static final int MOVE_COUNT = 6;
    private static final int LATENCY_FRAME = 110;
    private static final int LEAVE_FRAME = 150;
    private static final int LAST_TICK = 300;

    private static final int SELECTION_LIMIT = 12;
    /**
     * The right-click command: x, y, target handle, target unit type, queued flag.
     */
    private static final int RIGHT_CLICK_SIZE = 11;
    private static final int MOVE_X = 800;
    private static final int MOVE_Y = 900;
    private static final int MOVE_ROW = 64;

    private static final int LEAVING_PEER = 2;
    private static final int DROPPED_PEER = 2;
    private static final int DROP_TICK = 150;
    /**
     * The ticks past the drop tick that the remaining peers run only once the dropped player's departure is taken: more than a peer predicts.
     */
    private static final int PAST_DROP_TICKS = 32;
    private static final byte LEAVE_REASON_BYTE = 3;
    private static final byte DROP_REASON_BYTE = 6;

    /**
     * The start of the record of a presented frame ({@link RerunScenario.RecordingSink#framePlayed}).
     */
    private static final @NotNull String FRAME_PREFIX = "frame ";

    private static @NotNull SessionMapGameScenario startOverLinks(@NotNull GameData gameData, @NotNull List<@NotNull DelayChoice> choices,
                                                                  SessionMapGameScenario.@NotNull PeerSetup setup) throws IOException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
        SessionMapGameScenario scenario = SessionMapGameScenario.startMeleeOverLinks(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, choices, TIMEOUTS,
                                                                                     LINK_SEED, setup);
        SimulatedLockstepNetwork network = scenario.getNetwork();
        List<LockstepPeer> peers = network.getPeers();

        for (int source = 0; source < peers.size(); source++) {
            for (int target = 0; target < peers.size(); target++) {
                if (source != target) {
                    long latencyMillis = BASE_LATENCY_MILLIS + LATENCY_STEP_MILLIS * ((source + 2 * target) % LATENCY_STEPS);

                    network.setConditions(peers.get(source), peers.get(target), new LinkConditions(latencyMillis, JITTER_MILLIS, LOSS_PERCENT));
                }
            }
        }

        return scenario;
    }

    /**
     * Gives a peer's runtime a recording sink, before its game starts.
     *
     * @param runtime the peer's runtime
     * @param sinks   the recording sinks of the peers so far, which the new sink joins
     */
    private static void record(@NotNull ReplayRuntime runtime, @NotNull List<RerunScenario.@NotNull RecordingSink> sinks) {
        RerunScenario.RecordingSink sink = new RerunScenario.RecordingSink();

        runtime.setPresentationSink(sink);
        sinks.add(sink);
    }

    /**
     * Plays the scenario's commands up to the last tick and settles the sessions; every peer plays its effects into its sink.
     *
     * @param scenario the scenario to play
     * @param leave    whether the last peer's player leaves the game
     */
    private static void play(@NotNull SessionMapGameScenario scenario, boolean leave) {
        scenario.setFrameAction((peer, frame) -> {
            command(scenario, peer, frame);

            if (leave && peer == LEAVING_PEER && frame == LEAVE_FRAME) {
                scenario.getLiveGame(peer).leaveNetwork();
            }
        });
        scenario.runTicks(LAST_TICK);
        scenario.settle();
    }

    /**
     * Submits the commands of a peer's player at a frame: the selection of its workers, then their moves, and a latency change of the first
     * peer's player.
     */
    private static void command(@NotNull SessionMapGameScenario scenario, int peer, int frame) {
        LiveGame live = scenario.getLiveGame(peer);

        if (frame == SELECT_FRAME) {
            selectWorkers(scenario, peer);
        }

        int move = (frame - FIRST_MOVE_FRAME) / MOVE_FRAME_STEP;

        if (frame >= FIRST_MOVE_FRAME && (frame - FIRST_MOVE_FRAME) % MOVE_FRAME_STEP == 0 && move < MOVE_COUNT) {
            ByteBuffer order = ByteBuffer.allocate(RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

            order.putShort((short) (MOVE_X + MOVE_ROW * move)).putShort((short) (MOVE_Y + MOVE_ROW * peer)).putInt(0)
                 .putShort((short) ScrUnitIds.NONE).put((byte) 0);

            Assertions.assertTrue(live.submit(ReplayCommandIds.RIGHT_CLICK_121, order.array()));
        }

        if (frame == LATENCY_FRAME && peer == 0) {
            Assertions.assertTrue(live.requestLatency(LiveGame.MAXIMUM_LATENCY));
        }
    }

    /**
     * Selects the workers of a peer's player.
     */
    private static void selectWorkers(@NotNull SessionMapGameScenario scenario, int peer) {
        LiveGame live = scenario.getLiveGame(peer);
        UnitPool pool = scenario.getGame(peer).getUnitSystem().getUnitPool();
        List<Integer> handles = new ArrayList<>();

        Assertions.assertNotNull(pool);

        for (int index = pool.getFirstCreatedIndex(true); index != 0 && handles.size() < SELECTION_LIMIT; index = pool.getNextCreatedIndex(index)) {
            Unit unit = pool.getUnit(index);

            if (unit.getOwnerIndex() == live.getLocalPlayer() && unit.getUnitId() == ScrUnitIds.TERRAN_SCV) {
                handles.add(pool.getHandle(index));
            }
        }

        ByteBuffer select = ByteBuffer.allocate(Byte.BYTES + Integer.BYTES * handles.size()).order(ByteOrder.LITTLE_ENDIAN);

        select.put((byte) handles.size());

        for (int handle : handles) {
            select.putInt(handle);
        }

        Assertions.assertFalse(handles.isEmpty(), "the player has workers");
        Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, select.array()));
    }

    /**
     * Lists the frame effects (presented frames and mode changes) or the other effects a sink played and did not take back, in play order;
     * each taken back effect removes its latest play.
     *
     * @param sink   a recording sink
     * @param frames {@code true} for the frame effects, {@code false} for the other effects
     * @return the effects
     */
    private static @NotNull List<@NotNull String> presentEffects(RerunScenario.@NotNull RecordingSink sink, boolean frames) {
        List<String> effects = sink.getPlayed();

        for (String cancelled : sink.getCancelled()) {
            int index = effects.lastIndexOf(cancelled);

            Assertions.assertTrue(index >= 0, "a taken back effect played: " + cancelled);
            effects.remove(index);
        }

        effects.removeIf(effect -> (effect.startsWith(FRAME_PREFIX) || effect.startsWith(RerunScenario.MODE)) != frames);

        return effects;
    }

    private static @NotNull ReplayCommand findLeaveGame(@NotNull LiveGame live, int playerId) {
        ReplayCommand leave = null;

        for (ReplayCommand command : live.getHistory()) {
            if (command.getTypeId() == ReplayCommandIds.LEAVE_GAME && command.getPlayerId() == playerId) {
                leave = command;
            }
        }

        Assertions.assertNotNull(leave, "a Leave Game command of player " + playerId);

        return leave;
    }


    @Test
    void delay_mode_over_lossy_links_plays_as_on_a_perfect_network() throws IOException {
        this.playAlike(List.of(new DelayChoice(2, InputMode.DELAY), new DelayChoice(3, InputMode.DELAY), new DelayChoice(4, InputMode.DELAY)),
                       false);
    }

    @Test
    void rollback_mode_over_lossy_links_plays_as_on_a_perfect_network() throws IOException {
        this.playAlike(List.of(new DelayChoice(1, InputMode.ROLLBACK), new DelayChoice(2, InputMode.ROLLBACK), new DelayChoice(1, InputMode.ROLLBACK)),
                       false);
    }

    @Test
    void mixed_modes_over_lossy_links_play_as_on_a_perfect_network() throws IOException {
        this.playAlike(List.of(new DelayChoice(1, InputMode.ROLLBACK), new DelayChoice(3, InputMode.DELAY), new DelayChoice(2, InputMode.ROLLBACK)),
                       false);
    }

    @Test
    void a_leave_over_lossy_links_plays_as_on_a_perfect_network() throws IOException {
        this.playAlike(List.of(new DelayChoice(1, InputMode.ROLLBACK), new DelayChoice(3, InputMode.DELAY), new DelayChoice(2, InputMode.ROLLBACK)),
                       true);
    }

    @Test
    void the_remaining_peers_of_a_drop_over_lossy_links_play_alike() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            List<DelayChoice> choices = List.of(new DelayChoice(1, InputMode.ROLLBACK), new DelayChoice(3, InputMode.DELAY),
                                                new DelayChoice(2, InputMode.ROLLBACK));
            SessionMapGameScenario scenario = startOverLinks(gameData, choices, SessionMapGameScenario.PeerSetup.NONE);
            LiveGame waiting = scenario.getLiveGame(0);
            int droppedId = scenario.getLiveGame(DROPPED_PEER).getLocalPlayerId();

            scenario.setFrameAction((peer, frame) -> command(scenario, peer, frame));
            scenario.runTicks(DROP_TICK);
            scenario.disconnect(DROPPED_PEER);
            scenario.runAhead(DROP_TICK + PAST_DROP_TICKS, round -> {
                if (waiting.getWaitCountdown() >= 0) {
                    waiting.dropWaitingPlayers();
                }
            });
            scenario.runTicks(LAST_TICK);
            scenario.settle();

            ReplayCommand drop = findLeaveGame(waiting, droppedId);
            int frames = scenario.getGame(0).getCurrentFrame();

            Assertions.assertArrayEquals(new byte[]{DROP_REASON_BYTE}, drop.getPayload());
            Assertions.assertTrue(scenario.getNetwork().getLostCount() > 0, "the links lose datagrams");

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                if (peer != DROPPED_PEER) {
                    LiveGame live = scenario.getLiveGame(peer);

                    Assertions.assertEquals(drop.getFrame(), findLeaveGame(live, droppedId).getFrame(), "peer " + peer);
                    Assertions.assertEquals(frames, scenario.getGame(peer).getCurrentFrame(), "peer " + peer);
                    Assertions.assertEquals(scenario.getConfirmedHashes(0), scenario.getConfirmedHashes(peer), "peer " + peer);
                    Assertions.assertArrayEquals(waiting.writeReplay(frames, 0), live.writeReplay(frames, 0), "peer " + peer);
                    Assertions.assertEquals(0, live.getSyncMismatches(), "peer " + peer);
                }
            }
        }
    }


    /**
     * Plays the same commands on lossy links and on a perfect network, whose sessions run in delay mode with the same delays, and checks that
     * every peer confirmed the same hashes, wrote the same replay and presented the same effects on both.
     *
     * @param choices the delay and mode of each peer's session on the lossy links
     * @param leave   whether the last peer's player leaves the game
     */
    private void playAlike(@NotNull List<@NotNull DelayChoice> choices, boolean leave) throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
            List<DelayChoice> delays = new ArrayList<>();

            for (DelayChoice choice : choices) {
                delays.add(new DelayChoice(choice.getDelay(), InputMode.DELAY));
            }

            List<RerunScenario.RecordingSink> lossySinks = new ArrayList<>();
            List<RerunScenario.RecordingSink> perfectSinks = new ArrayList<>();
            SessionMapGameScenario lossy = startOverLinks(gameData, choices, (peer, runtime) -> record(runtime, lossySinks));
            SessionMapGameScenario perfect = SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, delays,
                                                                               (peer, runtime) -> record(runtime, perfectSinks));

            play(lossy, leave);
            play(perfect, leave);

            Assertions.assertTrue(lossy.getNetwork().getLostCount() > 0, "the links lose datagrams");

            for (int peer = 0; peer < lossy.getPeerCount(); peer++) {
                if (leave && peer == LEAVING_PEER) {
                    Assertions.assertTrue(lossy.isEnded(peer));

                    continue;
                }

                LiveGame live = lossy.getLiveGame(peer);
                int frames = perfect.getGame(peer).getCurrentFrame();

                Assertions.assertEquals(frames, lossy.getGame(peer).getCurrentFrame(), "peer " + peer);
                Assertions.assertEquals(perfect.getConfirmedHashes(peer), lossy.getConfirmedHashes(peer), "peer " + peer);
                Assertions.assertArrayEquals(perfect.getLiveGame(peer).writeReplay(frames, 0), live.writeReplay(frames, 0), "peer " + peer);
                Assertions.assertEquals(presentEffects(perfectSinks.get(peer), true), presentEffects(lossySinks.get(peer), true), "peer " + peer);
                Assertions.assertEquals(presentEffects(perfectSinks.get(peer), false), presentEffects(lossySinks.get(peer), false), "peer " + peer);
                Assertions.assertEquals(perfectSinks.get(peer).countPlayed(RerunScenario.TEXT), lossySinks.get(peer).countPlayed(RerunScenario.TEXT),
                                        "the texts peer " + peer + " presents");
                Assertions.assertEquals(0, live.getSyncMismatches(), "peer " + peer);

                if (choices.get(peer).getMode() == InputMode.ROLLBACK) {
                    Assertions.assertTrue(lossy.getSession(peer).getStatistics().getRollbackCount() > 0, "peer " + peer + " ran ticks again");
                }

                if (leave) {
                    int leavingId = lossy.getLiveGame(LEAVING_PEER).getLocalPlayerId();

                    Assertions.assertTrue(perfectSinks.get(peer).countPlayed(RerunScenario.TEXT) > 0, "peer " + peer + " presents the leave text");
                    Assertions.assertArrayEquals(new byte[]{LEAVE_REASON_BYTE}, findLeaveGame(live, leavingId).getPayload(), "peer " + peer);
                }
            }
        }
    }
}
