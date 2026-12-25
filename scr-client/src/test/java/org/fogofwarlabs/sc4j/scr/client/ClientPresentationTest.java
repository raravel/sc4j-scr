package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitLifecycle;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verifies that a client session that presents its game's ticks through a presentation sink presents the same events at the same frame steps as
 * a client that reads the game's presentation output after each frame step itself, on the same input: a campaign replay with transmissions and
 * trigger texts, a melee replay, and a live campaign game with commands of the local player.
 */
@RequiresInstallation
final class ClientPresentationTest {
    /**
     * The name the campaign replay is played under, which names its mission.
     */
    private static final @NotNull String CAMPAIGN_REPLAY_FILE_NAME = "campaign-bw-zerg-2-transmissions.rep";
    /**
     * The frame steps each replay is played for.
     */
    private static final int REPLAY_STEPS = 2400;

    private static final @NotNull String CAMPAIGN_MISSION = "bw-terran-1";
    private static final @NotNull String PLAYER_NAME = "Tester";
    private static final @NotNull String LOCALE = "enUS";
    private static final int FASTEST_SPEED = 6;

    /**
     * The frame steps of the live game, the step at which the local player selects its Command Center and trains an SCV, the step at which it
     * pings the minimap, and the step at which it tries to train an SCV without minerals.
     */
    private static final int LIVE_STEPS = 900;
    private static final int TRAIN_STEP = 8;
    private static final int PING_STEP = 40;
    private static final int REJECTED_TRAIN_STEP = 80;
    /**
     * The frame step in whose tick an SCV of the local player is alerted and then destroyed, which frees its pool slot, and the instruction
     * budget of its destruction.
     */
    private static final int FREED_ALERT_STEP = 120;
    private static final int DESTRUCTION_INSTRUCTION_LIMIT = 100_000;
    /**
     * The minimap position of the local player's ping.
     */
    private static final int PING_X = 640;
    private static final int PING_Y = 480;

    /**
     * The payload of a one-unit Select command: the unit count and one handle.
     */
    private static final int SELECT_PAYLOAD_SIZE = 5;
    private static final int MINIMAP_PING_PAYLOAD_SIZE = 4;
    private static final int MINIMAP_PING_VERTICAL_OFFSET = Short.BYTES;

    /**
     * Records the presented events of each frame step: the step the events belong to and the events of each step.
     */
    private static final class Recording implements MessageLines.ChatListener, MessageLines.TextListener {
        private final @NotNull List<@NotNull List<@NotNull String>> steps;
        private int step;

        private Recording() {
            this.steps = new ArrayList<>();
            this.step  = 0;

            this.steps.add(new ArrayList<>());
        }

        /**
         * Starts the events of the next frame step.
         */
        private void nextStep() {
            this.steps.add(new ArrayList<>());
            this.step++;
        }

        /**
         * Records an event of the current frame step.
         *
         * @param event the event
         */
        private void add(@NotNull String event) {
            this.steps.get(this.step).add(event);
        }

        /**
         * Called when a formatted chat or whisper line is written.
         *
         * @param line      the formatted line bytes, the same array the {@link MessageLines.TextListener} receives next
         * @param style     the line's colour code ({@link MessageLines#STYLE_CHAT_TEXT} or {@link MessageLines#STYLE_WHISPER})
         * @param color     the packed {@code 0xRRGGBBAA} starting colour (the sender's player colour), or {@code 0}
         * @param sender    the sender slot, or {@link MessageLines#NO_SENDER_SLOT} for a whisper of a player outside the game
         * @param textStart the index of the text in the line, after the sender prefix
         * @param source    the kind of the text the {@link MessageLines.TextListener} receives, or {@code null} for a line it does not receive
         */
        @Override
        public void onChatWritten(byte @NotNull [] line, int style, int color, int sender, int textStart, MessageLines.@Nullable TextSource source) {
            this.add("CHAT " + sender + " " + style + " " + color + " " + textStart + " " + source + " " + new String(line, StandardCharsets.UTF_8));
        }

        /**
         * Called when a line with the text of another player or of the map is written.
         *
         * @param source    the kind of the text
         * @param sender    the sender slot, or {@link MessageLines#NO_SENDER_SLOT} for a whisper from a player outside the game and for trigger text
         * @param line      the formatted line bytes
         * @param textStart the index of the text in the line, after the sender prefix
         * @param firstLine the rotating line of the first piece; each next piece is on the next rotating line
         * @param lineCount the number of pieces
         */
        @Override
        public void onTextWritten(MessageLines.@NotNull TextSource source, int sender, byte @NotNull [] line, int textStart, int firstLine,
                                  int lineCount) {
            this.add("TEXT " + source + " " + sender + " " + textStart + " " + firstLine + " " + lineCount + " " +
                     new String(line, StandardCharsets.UTF_8));
        }

        /**
         * Called when a piece of any message is written to a rotating line, before {@link #onTextWritten} reports the message, and when a
         * text is written to the system line.
         *
         * @param line the rotating line or {@link MessageLines#SYSTEM_LINE}
         */
        @Override
        public void onLineWritten(int line) {
            this.add("LINE " + line);
        }

        /**
         * Called when an EUD write ({@link MessageLines#writeByte}) changes a byte of a rotating line or of the system line.
         * <p>
         * Records a line once per frame step.
         *
         * @param line the rotating line or {@link MessageLines#SYSTEM_LINE}
         */
        @Override
        public void onLineMemoryWritten(int line) {
            String event = "MEMORY " + line;

            if (!this.steps.get(this.step).contains(event)) {
                this.add(event);
            }
        }

        /**
         * @return the events of each frame step in a fixed order
         */
        private @NotNull List<@NotNull List<@NotNull String>> describe() {
            List<List<String>> described = new ArrayList<>();

            for (List<String> events : this.steps) {
                List<String> sorted = new ArrayList<>(events);

                sorted.sort(null);
                described.add(sorted);
            }

            return described;
        }

        /**
         * @param prefix the start of an event
         * @return the number of recorded events that start with the prefix
         */
        private long count(@NotNull String prefix) {
            return this.steps.stream().flatMap(List::stream).filter(event -> event.startsWith(prefix)).count();
        }

        /**
         * @param prefix the start of an event
         * @return the first recorded event that starts with the prefix, or an empty string
         */
        private @NotNull String find(@NotNull String prefix) {
            return this.steps.stream().flatMap(List::stream).filter(event -> event.startsWith(prefix)).findFirst().orElse("");
        }
    }

    /**
     * Alerts an SCV of the local player in an armed tick and then destroys it as a hidden unit is destroyed, which frees its pool slot within the
     * tick: the alert stands for a hit before a later hit of the same tick that kills the unit. It listens to the ticks before the presentation
     * effects, which take the alert after the slot is freed.
     */
    private static final class FreedAlert implements TickListener {
        private final @NotNull ClientSession session;
        private boolean armed;

        private FreedAlert(@NotNull ClientSession session) {
            this.session = session;
            this.armed   = false;
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Alerts and destroys the SCV in an armed tick.
         *
         * @param engineGame the game in its state after the tick
         * @param tick       the tick, {@code 0} for the first
         */
        @Override
        public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame, int tick) {
            if (!this.armed) {
                return;
            }

            this.armed = false;

            Game game = this.session.getGame();
            Unit unit = findUnit(game, this.session.getLocalPlayer(), ScrUnitIds.TERRAN_SCV);
            UnitLifecycle lifecycle = game.getUnitLifecycle();

            game.getInterfaceLink().getAttackAlertEvents().add(unit);
            lifecycle.hide(unit, true);
            lifecycle.destroyHidden(unit, DESTRUCTION_INSTRUCTION_LIMIT);
            lifecycle.updateDead(unit, false, DESTRUCTION_INSTRUCTION_LIMIT);

            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);
            Assertions.assertFalse(pool.isAllocated(unit.getIndex()), "The destroyed SCV's slot is freed.");
        }
    }

    /**
     * Presents the effects of the ticks into a recording, as a client sink does: the outcome is retained by the live game.
     */
    private static final class RecordingSink implements PresentationSink {
        private final @NotNull Recording recording;
        private final @NotNull ClientSession session;

        private RecordingSink(@NotNull Recording recording, @NotNull ClientSession session) {
            this.recording = recording;
            this.session   = session;
        }

        /**
         * Presents a notification of the message lines.
         *
         * @param report the notification with the values of its write
         */
        @Override
        public void presentText(@NotNull TextReport report) {
            report.deliver(this.recording, this.recording);
        }

        /**
         * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
         * building type ({@link LocalInterfaceMode#recheckPlacement}).
         */
        @Override
        public void recheckPlacement() {
            this.recording.add("MODE RECHECK_PLACEMENT");
        }

        /**
         * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
         */
        @Override
        public void leavePlacement() {
            this.recording.add("MODE LEAVE_PLACEMENT");
        }

        /**
         * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
         */
        @Override
        public void leaveModes() {
            this.recording.add("MODE LEAVE_MODES");
        }

        /**
         * Presents a completed frame.
         *
         * @param frame the frame
         */
        @Override
        public void framePlayed(int frame) {
            this.recording.add("FRAME " + frame);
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
            this.recording.add("INTERFACE " + mouseButtons + " " + chatMode + " " + gluePalette + " " + displayedButtonSet);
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
            this.recording.add("VIEW " + screenX + " " + screenY + " " + mouseX + " " + mouseY);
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
            this.recording.add("TRIGGER " + kind + " " + first + " " + second + " " + third + " " + fourth);
        }

        /**
         * Plays the sound of a trigger ({@link TriggerEvents#WAV}).
         *
         * @param path the sound file path
         * @return {@link Handle#NONE}
         */
        @Override
        public @NotNull Handle playTriggerSound(byte @NotNull [] path) {
            this.recording.add("SOUND " + Arrays.toString(path));

            return Handle.NONE;
        }

        /**
         * Shows the talking portrait of a transmission ({@link TriggerEvents#TRANSMISSION}).
         *
         * @param unitType             the unit type of the portrait
         * @param positionX            the horizontal position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
         * @param positionY            the vertical position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
         * @param durationMilliseconds the duration of the transmission
         * @return {@link Handle#NONE}
         */
        @Override
        public @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds) {
            this.recording.add("TRANSMISSION " + unitType + " " + positionX + " " + positionY + " " + durationMilliseconds);

            return Handle.NONE;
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
            this.recording.add("PING " + player + " " + positionX + " " + positionY);
        }

        /**
         * Presents a command error.
         *
         * @param event the error
         * @param unit  the unit of the error, or {@code null} for an error without an allocated unit or without a unit pool
         */
        @Override
        public void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
            this.recording.add(describeError(event, unit != null));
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
            UnitPool pool = this.session.getGame().getUnitSystem().getUnitPool();
            boolean allocated = pool != null && pool.isAllocated(poolIndex);

            this.recording.add(describeAlert(owner, poolIndex, allocated, positionX, positionY, unit == null ? null : unit.findUnit()));
        }

        /**
         * Presents a unit notification.
         *
         * @param event the notification
         * @param unit  the unit of the notification, or {@code null} when its slot is no longer allocated or the game has no unit pool
         */
        @Override
        public void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
            this.recording.add("NOTIFY " + event.getKind() + " " + event.getOwner() + " " + event.getPoolIndex() + " " + (unit != null));
        }

        /**
         * Presents a pause or resume.
         *
         * @param notice the pause or resume
         */
        @Override
        public void presentPauseNotice(@NotNull PauseNotice notice) {
            this.recording.add(describePause(notice));
        }

        /**
         * Presents a latency setting.
         *
         * @param notice the latency setting
         */
        @Override
        public void presentLatencyNotice(@NotNull LatencyNotice notice) {
            this.recording.add("LATENCY " + notice.getSlot() + " " + notice.getLatency());
        }

        /**
         * Presents the outcome screen of the local player, once the tick that made it due is confirmed.
         * <p>
         * Records the outcome that the live game retains as its first one.
         *
         * @param outcome the outcome screen ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN})
         */
        @Override
        public void presentOutcome(int outcome) {
            LiveGame live = this.session.getLiveGame();

            if (live != null && live.getLocalOutcome() == 0 && live.retainOutcome(outcome) != 0) {
                this.recording.add("OUTCOME " + outcome);
            }
        }
    }

    /**
     * Describes a command error with whether its unit was allocated.
     *
     * @param event     the error
     * @param allocated whether the error has an allocated unit
     * @return the description
     */
    private static @NotNull String describeError(CommandErrorEvents.@NotNull Event event, boolean allocated) {
        return "ERROR " + event.getPlayer() + " " + event.getTextId() + " " + event.getTextKey() + " " + event.getSound() + " " +
               event.getRace() + " " + event.getPoolIndex() + " " + allocated;
    }

    /**
     * Describes an under-attack alert with what its speech reads of the damaged unit: its type, whether it is a grounded building and its alert
     * mark. An alert whose unit a later hit of its tick killed is marked as freed.
     *
     * @param owner     the owner of the damaged unit
     * @param poolIndex the pool slot of the damaged unit
     * @param allocated whether the slot is allocated
     * @param positionX the horizontal map position of the alert
     * @param positionY the vertical map position of the alert
     * @param speaker   the damaged unit the speech reads, or {@code null} for none
     * @return the description
     */
    private static @NotNull String describeAlert(int owner, int poolIndex, boolean allocated, int positionX, int positionY,
                                                 @Nullable Unit speaker) {
        String speech = speaker == null ? "none" : speaker.getUnitId() + " " + UnitQueries.isGroundedBuilding(speaker) + " " + speaker.getAlertMark();

        return (allocated ? "ALERT " : "ALERT FREED ") + owner + " " + poolIndex + " " + positionX + " " + positionY + " " + speech;
    }

    /**
     * Describes a pause or resume.
     *
     * @param notice the pause or resume
     * @return the description
     */
    private static @NotNull String describePause(@NotNull PauseNotice notice) {
        return "PAUSE " + notice.getSlot() + " " + notice.isPaused() + " " + notice.isAutomatic() + " " + notice.getPausesLeft();
    }

    /**
     * Prepares a session as the client does before its start: the screen size, a message layout of one piece per message and a host clock of
     * the game's frames.
     *
     * @param session the session
     */
    private static void prepare(@NotNull ClientSession session) {
        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.setMessageLayout(text -> new int[]{text.length});
        session.setInterfaceClock(() -> (long) session.getGame().getCurrentFrame() * GameSpeed.FASTEST_DURATION);
    }

    /**
     * Reads the presentation output of the last frame step after the step, as a client without a presentation sink does: the frame played,
     * the local interface and view writes, the trigger events, the minimap pings the step executed, the command errors, the under-attack
     * alerts with the unit of their slot, also a freed one, the unit notifications, the pause and latency notices, and a live game's first
     * outcome. The texts and the cursor mode requests were heard during the step.
     *
     * @param session   the session
     * @param recording the recording
     * @param completed whether the step completed a frame
     */
    private static void readStepOutput(@NotNull ClientSession session, @NotNull Recording recording, boolean completed) {
        Game game = session.getGame();
        InterfaceLink link = game.getInterfaceLink();
        UnitPool pool = game.getUnitSystem().getUnitPool();

        if (completed) {
            recording.add("FRAME " + game.getCurrentFrame());
        }

        LocalInterfaceState local = link.getLocalInterface();

        if (local.takeWritten()) {
            recording.add("INTERFACE " + local.getMouseButtons() + " " + local.getChatMode() + " " + local.getGluePalette() + " " +
                          local.getDisplayedButtonSet());
        }

        LocalView view = link.getLocalView();

        if (view.takeWritten()) {
            recording.add("VIEW " + view.getScreenX() + " " + view.getScreenY() + " " + view.getMouseX() + " " + view.getMouseY());
        }

        ScrTriggerContext triggers = game.getTriggerContext();

        if (triggers != null) {
            triggers.getEvents().present((kind, first, second, third, fourth, path) -> {
                if (kind == TriggerEvents.WAV && path != null) {
                    recording.add("SOUND " + Arrays.toString(path));
                } else if (kind == TriggerEvents.TRANSMISSION) {
                    recording.add("TRANSMISSION " + first + " " + second + " " + third + " " + fourth);
                } else {
                    recording.add("TRIGGER " + kind + " " + first + " " + second + " " + third + " " + fourth);
                }
            });
        }

        ReplayRuntime runtime = session.findRuntime();
        ReplaySession replaySession = runtime == null ? null : runtime.getSession();

        if (replaySession != null) {
            for (ReplayCommand command : replaySession.getExecutedCommands()) {
                byte[] payload = command.getPayload();

                if (command.getTypeId() != ReplayCommandIds.MINIMAP_PING || payload.length != MINIMAP_PING_PAYLOAD_SIZE) {
                    continue;
                }

                ReplayCommandIssuer issuer = ReplayCommandIssuer.resolve(game, command.getPlayerId());

                if (issuer.getStatus() == ReplayCommandIssuer.Status.RESOLVED) {
                    recording.add("PING " + issuer.getCommandPlayerIndex() + " " + LittleEndianUtils.readInt(payload, 0, Short.BYTES) + " " +
                                  LittleEndianUtils.readInt(payload, MINIMAP_PING_VERTICAL_OFFSET, Short.BYTES));
                }
            }
        }

        CommandErrorEvents errors = link.getCommandErrorEvents();

        for (int index = 0; index < errors.getCount(); index++) {
            CommandErrorEvents.Event event = errors.get(index);
            int poolIndex = event.getPoolIndex();

            recording.add(describeError(event, poolIndex != 0 && pool != null && pool.isAllocated(poolIndex)));
        }

        AttackAlertEvents alerts = link.getAttackAlertEvents();

        for (int index = 0; index < alerts.getCount(); index++) {
            int poolIndex = alerts.getPoolIndex(index);
            boolean allocated = pool != null && pool.isAllocated(poolIndex);
            Unit speaker = pool == null ? null : pool.getUnit(poolIndex);

            recording.add(describeAlert(alerts.getOwner(index), poolIndex, allocated, alerts.getPositionX(index), alerts.getPositionY(index),
                                        speaker));
        }

        NotificationEvents notifications = link.getNotificationEvents();

        for (int index = 0; index < notifications.getCount(); index++) {
            NotificationEvents.Event event = notifications.get(index);
            boolean allocated = pool != null && pool.isAllocated(event.getPoolIndex());

            recording.add("NOTIFY " + event.getKind() + " " + event.getOwner() + " " + event.getPoolIndex() + " " + allocated);
        }

        for (PauseNotice notice : link.getPauseNotices().take()) {
            recording.add(describePause(notice));
        }

        for (LatencyNotice notice : link.getLatencyNotices().take()) {
            recording.add("LATENCY " + notice.getSlot() + " " + notice.getLatency());
        }

        LiveGame live = session.getLiveGame();

        if (completed && live != null && live.getLocalOutcome() == 0 && live.updateOutcome(game) != 0) {
            recording.add("OUTCOME " + live.getLocalOutcome());
        }
    }

    /**
     * Plays a replay for a number of frame steps and records what it presents, through a presentation sink or by reading the output after each
     * step.
     *
     * @param replay the replay file
     * @param steps  the frame steps
     * @param sink   whether the session presents through a presentation sink
     * @return the recording
     * @throws IOException if the replay cannot be loaded
     */
    private static @NotNull Recording playReplay(@NotNull Path replay, int steps, boolean sink) throws IOException {
        Recording recording = new Recording();

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(), replay)) {
            prepare(session);
            session.setInteractiveReplay(true);
            session.startReplay();
            listen(session, recording, sink);

            for (int step = 0; step < steps; step++) {
                recording.nextStep();

                boolean completed = session.stepFrame(true);

                if (!sink) {
                    readStepOutput(session, recording, completed);
                }
            }

            Assertions.assertFalse(session.hasPlaybackFailure(), session.getStatus());
        }

        return recording;
    }

    /**
     * Plays the live campaign game for {@link #LIVE_STEPS} frame steps with the local player's commands and records what it presents, through a
     * presentation sink or by reading the output after each step.
     *
     * @param sink whether the session presents through a presentation sink
     * @return the recording
     * @throws IOException if the mission cannot be loaded
     */
    private static @NotNull Recording playLiveGame(boolean sink) throws IOException {
        Recording recording = new Recording();

        try (ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), ExternalInput.INSTALLATION.getPath(),
                                                                 CAMPAIGN_MISSION, PLAYER_NAME, FASTEST_SPEED, ClientSessionScenario.GAME_SEED,
                                                                 LOCALE)) {
            prepare(session);
            session.startReplay();

            FreedAlert freedAlert = new FreedAlert(session);
            ReplayRuntime runtime = session.findRuntime();

            Assertions.assertNotNull(runtime);
            runtime.getSimulation().addTickListener(freedAlert);
            listen(session, recording, sink);

            for (int step = 0; step < LIVE_STEPS; step++) {
                submitLocalCommands(session, step);
                freedAlert.armed = step == FREED_ALERT_STEP;
                recording.nextStep();

                boolean completed = session.stepFrame(false);

                if (!sink) {
                    readStepOutput(session, recording, completed);
                }
            }

            Assertions.assertFalse(session.hasPlaybackFailure(), session.getStatus());
        }

        return recording;
    }

    /**
     * Makes a started session present into a recording: through a presentation sink, or through the listeners of its message lines and its
     * cursor modes, which hear the texts and the mode requests during the ticks.
     *
     * @param session   the started session
     * @param recording the recording
     * @param sink      whether the session presents through a presentation sink
     */
    private static void listen(@NotNull ClientSession session, @NotNull Recording recording, boolean sink) {
        if (sink) {
            session.setPresentationSink(new RecordingSink(recording, session));

            return;
        }

        InterfaceLink link = session.getGame().getInterfaceLink();

        link.getMessageLines().setChatListener(recording);
        link.getMessageLines().setTextListener(recording);
        session.setLocalInterfaceMode(new LocalInterfaceMode() {
            /**
             * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for
             * its building type. Nothing happens outside placement.
             * <p>
             * Records the request.
             */
            @Override
            public void recheckPlacement() {
                recording.add("MODE RECHECK_PLACEMENT");
            }

            /**
             * Leaves building placement. Nothing happens outside placement.
             * <p>
             * Records the request.
             */
            @Override
            public void leavePlacement() {
                recording.add("MODE LEAVE_PLACEMENT");
            }

            /**
             * Leaves building placement and targeting.
             * <p>
             * Records the request.
             */
            @Override
            public void leaveModes() {
                recording.add("MODE LEAVE_MODES");
            }
        });
    }

    /**
     * Submits the local player's commands of a frame step of the live game: a Select of its Command Center and a Train of an SCV, a minimap ping,
     * and a Train without minerals.
     *
     * @param session the running session
     * @param step    the frame step
     */
    private static void submitLocalCommands(@NotNull ClientSession session, int step) {
        Game game = session.getGame();
        int player = session.getLocalPlayer();

        if (step == TRAIN_STEP) {
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            int handle = pool.getHandle(findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER).getIndex());
            byte[] select = new byte[SELECT_PAYLOAD_SIZE];

            select[0] = 1;
            LittleEndianUtils.writeInt32(select, 1, handle);

            session.submitLocalCommand(player, ReplayCommandIds.SELECT_121, select);
            session.submitLocalCommand(player, ReplayCommandIds.TRAIN, new byte[]{(byte) ScrUnitIds.TERRAN_SCV, 0});
        }

        if (step == PING_STEP) {
            byte[] ping = new byte[MINIMAP_PING_PAYLOAD_SIZE];

            LittleEndianUtils.writeInt16(ping, 0, PING_X);
            LittleEndianUtils.writeInt16(ping, MINIMAP_PING_VERTICAL_OFFSET, PING_Y);

            session.submitLocalCommand(player, ReplayCommandIds.MINIMAP_PING, ping);
        }

        if (step == REJECTED_TRAIN_STEP) {
            Player local = game.getPlayerTable().getPlayer(player);

            Assertions.assertNotNull(local);

            local.setMinerals(0);
            session.submitLocalCommand(player, ReplayCommandIds.TRAIN, new byte[]{(byte) ScrUnitIds.TERRAN_SCV, 0});
        }
    }

    /**
     * Finds the first allocated unit of a type and owner.
     *
     * @param game  the initialized world
     * @param owner the owner
     * @param type  the unit type
     * @return the unit
     */
    private static @NotNull Unit findUnit(@NotNull Game game, int owner, int type) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == owner && pool.getUnit(index).getUnitId() == type) {
                return pool.getUnit(index);
            }
        }

        return Assertions.fail("No unit of type " + type);
    }

    @TempDir
    @Nullable Path temporaryDirectory;

    /**
     * A campaign replay and a melee replay present the same events at the same frame steps through the presentation sink as a client that reads
     * the presentation output after each step: the campaign replay's transmissions and texts among them.
     */
    @Test
    void replay_presents_the_events_of_the_frame_steps_through_the_sink() throws IOException {
        Path folder = this.temporaryDirectory;

        Assertions.assertNotNull(folder);

        Path campaign = folder.resolve(CAMPAIGN_REPLAY_FILE_NAME);

        Files.copy(GameTestResources.getPath(GameTestResources.REPLAY_CAMPAIGN_ZERG), campaign);

        Recording read = playReplay(campaign, REPLAY_STEPS, false);
        Recording presented = playReplay(campaign, REPLAY_STEPS, true);

        Assertions.assertEquals(read.describe(), presented.describe());
        Assertions.assertTrue(read.count("TRANSMISSION") > 0, "The campaign replay shows transmissions.");
        Assertions.assertTrue(read.count("TEXT") > 0, "The campaign replay writes trigger texts.");

        Path melee = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);

        Assertions.assertEquals(playReplay(melee, REPLAY_STEPS, false).describe(), playReplay(melee, REPLAY_STEPS, true).describe());
    }

    /**
     * A live campaign game presents the same events at the same frame steps through the presentation sink as a client that reads the
     * presentation output after each step: its transmissions and texts, the local player's minimap ping, the mineral error of a rejected Train,
     * the unit-ready notification of a trained SCV and the alert speech of an SCV whose slot a later death in the alert's tick freed among them.
     */
    @Test
    void live_game_presents_the_events_of_the_frame_steps_through_the_sink() throws IOException {
        Recording read = playLiveGame(false);
        Recording presented = playLiveGame(true);

        Assertions.assertEquals(read.describe(), presented.describe());
        Assertions.assertTrue(read.count("TRANSMISSION") > 0, "The mission shows transmissions.");
        Assertions.assertTrue(read.count("PING") > 0, "The local player's ping is presented.");
        Assertions.assertTrue(read.count("ERROR") > 0, "The rejected Train shows an error.");
        Assertions.assertTrue(read.count("NOTIFY UNIT_READY") > 0, "The trained SCV is ready.");
        Assertions.assertEquals(1, read.count("ALERT FREED"), "The SCV freed in its alert's tick is alerted.");
        Assertions.assertFalse(read.find("ALERT FREED").endsWith(" none"), "The speech reads the freed SCV.");
    }
}
