package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs ticks of a started runtime again after a restore, as a rollback does: captures the game between two ticks, runs ticks without confirming
 * them, restores the capture and runs the ticks again.
 * <p>
 * A recording sink takes the presentation effects of the runtime ({@link ReplayRuntime#setPresentationSink}), whose play step runs after every
 * tick. A live game exchanges a turn before every tick that runs for the first time; a tick that runs again reads the commands its first run
 * received.
 */
public final class RerunScenario {
    /**
     * The prefix of a played trigger sound in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String TRIGGER_SOUND = "sound ";
    /**
     * The prefix of a shown transmission in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String TRANSMISSION = "transmission ";
    /**
     * The prefix of a presented text report in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String TEXT = "text ";
    /**
     * The prefix of a cursor mode request in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String MODE = "mode ";
    /**
     * The prefix of a presented outcome screen in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String OUTCOME = "outcome ";
    /**
     * The prefix of a presented latency setting in the record of a {@link RecordingSink}.
     */
    public static final @NotNull String LATENCY = "latency ";

    /**
     * Records every presentation effect it plays as a line of text, in play order, and every effect taken back through its handle.
     */
    public static final class RecordingSink implements PresentationSink {
        private final @NotNull List<@NotNull String> played;
        private final @NotNull List<@NotNull String> cancelled;

        /**
         * Creates a {@link RecordingSink} instance without records.
         */
        public RecordingSink() {
            this.played    = new ArrayList<>();
            this.cancelled = new ArrayList<>();
        }

        /**
         * @return a copy of the played effects, in play order
         */
        public @NotNull List<@NotNull String> getPlayed() {
            return new ArrayList<>(this.played);
        }

        /**
         * @return a copy of the effects taken back through their handles, in cancel order
         */
        public @NotNull List<@NotNull String> getCancelled() {
            return new ArrayList<>(this.cancelled);
        }

        /**
         * Counts the played effects whose record starts with a prefix, such as {@link #TRIGGER_SOUND}.
         *
         * @param prefix the prefix
         * @return the played effects with the prefix
         */
        public int countPlayed(@NotNull String prefix) {
            return (int) this.played.stream().filter(line -> line.startsWith(prefix)).count();
        }

        /**
         * Presents a notification of the message lines.
         *
         * @param report the notification with the values of its write
         */
        @Override
        public void presentText(@NotNull TextReport report) {
            this.played.add(TEXT + report.getKind() + " " + report.getFirstLine() + " " + new String(report.getText(), StandardCharsets.ISO_8859_1));
        }

        /**
         * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
         * building type ({@link LocalInterfaceMode#recheckPlacement}).
         */
        @Override
        public void recheckPlacement() {
            this.played.add(MODE + "recheck placement");
        }

        /**
         * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
         */
        @Override
        public void leavePlacement() {
            this.played.add(MODE + "leave placement");
        }

        /**
         * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
         */
        @Override
        public void leaveModes() {
            this.played.add(MODE + "leave modes");
        }

        /**
         * Presents a completed frame.
         *
         * @param frame the frame
         */
        @Override
        public void framePlayed(int frame) {
            this.played.add("frame " + frame);
        }

        /**
         * Applies a write of the simulation to the local interface values that the client supplies before every tick.
         *
         * @param mouseButtons       the mouse button state
         * @param chatMode           the chat mode
         * @param gluePalette        the glue palette
         * @param displayedButtonSet the displayed button set
         */
        @Override
        public void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet) {
            this.played.add("interface " + mouseButtons + " " + chatMode + " " + gluePalette + " " + displayedButtonSet);
        }

        /**
         * Moves the local view after a write of the simulation to it.
         *
         * @param screenX the horizontal screen position
         * @param screenY the vertical screen position
         * @param mouseX  the horizontal mouse position
         * @param mouseY  the vertical mouse position
         */
        @Override
        public void moveView(int screenX, int screenY, int mouseX, int mouseY) {
            this.played.add("view " + screenX + " " + screenY + " " + mouseX + " " + mouseY);
        }

        /**
         * Presents a trigger event other than a sound ({@link #playTriggerSound}) or a transmission ({@link #showTransmission}).
         *
         * @param kind   the event kind ({@link TriggerEvents})
         * @param first  the first value
         * @param second the second value
         * @param third  the third value
         * @param fourth the fourth value
         */
        @Override
        public void presentTriggerEvent(int kind, int first, int second, int third, int fourth) {
            this.played.add("trigger " + kind + " " + first + " " + second + " " + third + " " + fourth);
        }

        /**
         * Plays the sound of a trigger ({@link TriggerEvents#WAV}).
         *
         * @param path the sound file path
         * @return the handle that stops the sound
         */
        @Override
        public @NotNull Handle playTriggerSound(byte @NotNull [] path) {
            String line = TRIGGER_SOUND + new String(path, StandardCharsets.ISO_8859_1);

            this.played.add(line);

            return () -> this.cancelled.add(line);
        }

        /**
         * Shows the talking portrait of a transmission ({@link TriggerEvents#TRANSMISSION}).
         *
         * @param unitType             the unit type of the portrait
         * @param positionX            the horizontal position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
         * @param positionY            the vertical position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
         * @param durationMilliseconds the duration of the transmission
         * @return the handle that ends the transmission
         */
        @Override
        public @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds) {
            String line = TRANSMISSION + unitType + " " + positionX + " " + positionY + " " + durationMilliseconds;

            this.played.add(line);

            return () -> this.cancelled.add(line);
        }

        /**
         * Presents a minimap ping command.
         *
         * @param player    the player who pinged
         * @param positionX the horizontal map position
         * @param positionY the vertical map position
         */
        @Override
        public void presentMinimapPing(int player, int positionX, int positionY) {
            this.played.add("ping " + player + " " + positionX + " " + positionY);
        }

        /**
         * Presents a command error.
         *
         * @param event the error
         * @param unit  the unit of the error, or {@code null} for an error without an allocated unit or without a unit pool
         */
        @Override
        public void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
            this.played.add("command error " + event.getPlayer() + " " + event.getTextId() + " " + event.getPoolIndex());
        }

        /**
         * Presents an under-attack alert.
         *
         * @param owner     the owner of the damaged unit
         * @param poolIndex the pool slot of the damaged unit
         * @param unit      the damaged unit, also one that a later hit of the tick killed, or {@code null} when the game has no unit pool
         * @param positionX the horizontal map position of the alert
         * @param positionY the vertical map position of the alert
         */
        @Override
        public void presentAttackAlert(int owner, int poolIndex, @Nullable PresentedUnit unit, int positionX, int positionY) {
            this.played.add("attack alert " + owner + " " + poolIndex + " " + positionX + " " + positionY);
        }

        /**
         * Presents a unit notification.
         *
         * @param event the notification
         * @param unit  the unit of the notification, or {@code null} when its slot is no longer allocated or the game has no unit pool
         */
        @Override
        public void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
            this.played.add("notification " + event.getKind() + " " + event.getPoolIndex() + " " + event.getOwner());
        }

        /**
         * Presents a pause or resume.
         *
         * @param notice the pause or resume
         */
        @Override
        public void presentPauseNotice(@NotNull PauseNotice notice) {
            this.played.add("pause " + notice.getSlot() + " " + notice.isPaused());
        }

        /**
         * Presents a latency setting.
         *
         * @param notice the latency setting
         */
        @Override
        public void presentLatencyNotice(@NotNull LatencyNotice notice) {
            this.played.add(LATENCY + notice.getSlot() + " " + notice.getLatency());
        }

        /**
         * Presents the outcome screen of the local player, once the tick that made it due is confirmed.
         *
         * @param outcome the outcome screen ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN})
         */
        @Override
        public void presentOutcome(int outcome) {
            this.played.add(OUTCOME + outcome);
        }
    }

    /**
     * Gives the message lines of a game the layout that keeps every text on one line and a host clock of the frames at the Fastest speed.
     *
     * @param game the game
     */
    public static void prepareMessageLines(@NotNull Game game) {
        MessageLines lines = game.getInterfaceLink().getMessageLines();

        lines.setLayout(text -> new int[]{text.length});
        lines.setHostClock(() -> game.getCurrentFrame() * GameSpeed.FASTEST_DURATION);
    }


    private final @NotNull ReplayRuntime runtime;
    private final @Nullable LiveGame liveGame;
    private final int elapsedHostTicks;

    private final @NotNull RecordingSink sink;
    private final @NotNull StateSnapshotBuffer capture;

    /**
     * Creates a {@link RerunScenario} instance for a started runtime and sets its recording sink as the runtime's presentation sink.
     *
     * @param runtime          the started runtime
     * @param liveGame         the live game of the runtime, which exchanges a turn before each first run of a tick, or {@code null} for a replay
     * @param elapsedHostTicks the host ticks each tick reads
     */
    public RerunScenario(@NotNull ReplayRuntime runtime, @Nullable LiveGame liveGame, int elapsedHostTicks) {
        this.runtime          = runtime;
        this.liveGame         = liveGame;
        this.elapsedHostTicks = elapsedHostTicks;

        this.sink    = new RecordingSink();
        this.capture = new StateSnapshotBuffer();

        runtime.setPresentationSink(this.sink);
    }

    /**
     * @return the runtime
     */
    public @NotNull ReplayRuntime getRuntime() {
        return this.runtime;
    }

    /**
     * @return the recording sink of the runtime's presentation effects
     */
    public @NotNull RecordingSink getSink() {
        return this.sink;
    }

    /**
     * @return the tick that runs next
     */
    public int getTick() {
        return this.runtime.getSimulation().getTick();
    }


    /**
     * Captures the game between two ticks, for a later {@link #restore()}.
     */
    public void capture() {
        this.capture.capture(this.runtime.getSimulation().getGame(), true);
    }

    /**
     * Restores the last capture, then runs the play step.
     *
     * @throws IOException if the capture does not fit the game
     */
    public void restore() throws IOException {
        Simulation simulation = this.runtime.getSimulation();

        simulation.restore(this.capture, false);

        Assertions.assertEquals(this.capture.getStateHash(), simulation.getGame().computeStateHash(), "the restored game");

        this.play();
    }

    /**
     * Confirms the ticks that ran, which no restore reaches any more, then runs the play step.
     */
    public void confirm() {
        Simulation simulation = this.runtime.getSimulation();

        simulation.confirm(simulation.getTick());
        this.play();
    }

    /**
     * Runs the play step of the runtime's effect journal.
     */
    public void play() {
        this.runtime.getSimulation().getEffects().play();
    }

    /**
     * Runs ticks without confirming them, each followed by the play step ({@link #runTick()}).
     *
     * @param ticks the ticks to run
     * @return the state hash after each tick
     */
    public long @NotNull [] runTicks(int ticks) {
        long[] hashes = new long[ticks];

        for (int index = 0; index < ticks; index++) {
            hashes[index] = this.runTick();
        }

        return hashes;
    }

    /**
     * Runs the next tick without confirming it, then the play step: a live game first exchanges a turn when the tick runs for the first time.
     *
     * @return the state hash after the tick
     */
    public long runTick() {
        Simulation simulation = this.runtime.getSimulation();
        ReplaySession session = this.runtime.getSession();
        LiveGame live = this.liveGame;

        Assertions.assertNotNull(session, "the runtime has not started");

        if (live != null && simulation.getTick() >= simulation.getFrontierTick()) {
            Assertions.assertTrue(live.exchangeTurn(this.runtime.getGame().getCurrentFrame()));
        }

        session.setElapsedHostTicks(this.elapsedHostTicks);
        simulation.tick();
        this.play();

        Assertions.assertNull(this.runtime.getGame().getEnd(), "the game ended");

        return simulation.getGame().computeStateHash();
    }

    /**
     * Captures the game, runs ticks without confirming them, restores the capture and runs the same ticks again; each tick of the run again has
     * the state hash of its first run.
     *
     * @param ticks the ticks to run
     * @throws IOException if the capture does not fit the game
     */
    public void checkRerun(int ticks) throws IOException {
        this.capture();

        long[] first = this.runTicks(ticks);

        this.restore();

        Assertions.assertArrayEquals(first, this.runTicks(ticks), "the state hashes of the run again");
    }
}
