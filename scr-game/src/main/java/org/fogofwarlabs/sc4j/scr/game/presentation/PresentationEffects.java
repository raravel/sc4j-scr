package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Submits the presentation effects of a game's ticks to the effect journal of its simulation ({@link TickEffects}) as a tick listener: a tick
 * that runs again after a restore presents nothing twice and takes back what its new run no longer has. The client plays them through a
 * {@link PresentationSink}. After every setup tick and every run of a tick, it submits in this order:
 * <ul>
 *     <li>the text reports of the message lines ({@link MessageLines#takeTextReports()}) and the cursor mode requests
 *     ({@link LocalModeRequests});</li>
 *     <li>the completed frame, the writes to the local interface values and to the local view;</li>
 *     <li>the trigger events, which it acknowledges ({@link TriggerEvents#present}), and the executed minimap ping commands;</li>
 *     <li>the command errors, the under-attack alerts, which it clears, the unit notifications, the pause notices ({@link PauseNotices}) and the
 *     latency notices ({@link LatencyNotices});</li>
 *     <li>the outcome screen of the local player ({@link ScrTriggerContext#getOutcomeDisplay()}) after a completed frame, as a confirmed-only
 *     effect ({@link TickEffects#submitConfirmed}).</li>
 * </ul>
 * Each effect takes its values when it is submitted, its key is its content with its occurrence in the run ({@link EffectKey}), and its source
 * is the game's {@link InterfaceLink}. A trigger sound and a transmission keep the handle of their play and cancel it when a restore removed
 * them. A restore clears the held presentation output that the state snapshot does not cover.
 */
public final class PresentationEffects implements TickListener {
    /**
     * The ticks after its own within which a later trigger sound of the same path takes over a trigger sound that a rerun of its tick no longer
     * plays ({@link TickEffects#submit(int, Object, Object, TickEffect, int)}): one second of game time at the fastest speed.
     */
    public static final int TRIGGER_SOUND_MATCH_WINDOW = 24;

    /**
     * The payload size of a minimap ping command: two unsigned 16-bit map coordinates.
     */
    private static final int MINIMAP_PING_PAYLOAD_BYTES = 4;
    /**
     * The payload offset of the vertical coordinate of a minimap ping command.
     */
    private static final int MINIMAP_PING_VERTICAL_OFFSET = Short.BYTES;
    /**
     * The pool index of a command error without a unit.
     */
    private static final int NO_POOL_INDEX = 0;

    /**
     * Holds an effect that goes on after its play and keeps its handle, which its cancel takes back.
     */
    private static final class HandleEffect implements TickEffect {
        private final @NotNull Supplier<PresentationSink.@NotNull Handle> start;

        private PresentationSink.@Nullable Handle handle;

        private HandleEffect(@NotNull Supplier<PresentationSink.@NotNull Handle> start) {
            this.start = start;

            this.handle = null;
        }

        /**
         * Plays the effect.
         */
        @Override
        public void play() {
            this.handle = this.start.get();
        }

        /**
         * Cancels the effect after a rollback removed it from its tick, such as a sound that still plays.
         * <p>
         * Takes back the presentation through the handle of its play.
         */
        @Override
        public void cancel() {
            PresentationSink.Handle current = this.handle;

            this.handle = null;

            if (current != null) {
                current.cancel();
            }
        }
    }


    private final @NotNull ReplayRuntime runtime;
    private final @NotNull PresentationSink sink;

    private final @NotNull Map<@NotNull EffectKey, @NotNull Integer> occurrences;

    /**
     * Creates a {@link PresentationEffects} instance for the game of a runtime.
     *
     * @param runtime the runtime, whose simulation's effect journal the effects go to
     * @param sink    the client side, which plays the effects
     */
    public PresentationEffects(@NotNull ReplayRuntime runtime, @NotNull PresentationSink sink) {
        this.runtime = runtime;
        this.sink    = sink;

        this.occurrences = new HashMap<>();
    }

    /**
     * Called after a setup tick ran, before the first tick ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#setupTick}). A setup tick never runs again; its effects are
     * submitted with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Submits the effects of the setup tick that a setup tick can raise: those of every tick without the completed frame, the minimap pings and
     * the outcome.
     *
     * @param game the game in its state after the setup tick
     */
    @Override
    public void onSetupTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.submitEffects(TickEffects.SETUP_TICK, false);
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Submits the effects of the tick.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        this.submitEffects(tick, true);
    }

    /**
     * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
     * <p>
     * Clears the held presentation output of the discarded run that the state snapshot does not cover: the trigger events, the under-attack
     * alerts, the command errors, the unit notifications, the unit sounds, the text reports, the cursor mode requests, the pause notices and the
     * latency notices.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     */
    @Override
    public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        Game current = this.runtime.getGame();
        InterfaceLink link = current.getInterfaceLink();
        ScrTriggerContext triggers = current.getTriggerContext();

        if (triggers != null) {
            triggers.getEvents().clear();
        }

        link.getAttackAlertEvents().clear();
        link.getCommandErrorEvents().clear();
        link.getNotificationEvents().clear();
        current.getUnitSounds().clear();
        link.getMessageLines().clearTextReports();
        link.getModeRequests().clear();
        link.getPauseNotices().clear();
        link.getLatencyNotices().clear();
    }

    /**
     * Submits the effects of a setup tick or of a run of a tick in presentation order.
     *
     * @param tick    the tick, or {@link TickEffects#SETUP_TICK}
     * @param regular whether a regular tick ran, which has a frame, its executed commands and an outcome
     */
    private void submitEffects(int tick, boolean regular) {
        Game game = this.runtime.getGame();
        InterfaceLink link = game.getInterfaceLink();
        TickEffects effects = this.runtime.getSimulation().getEffects();
        boolean completed = regular && game.requireReplayFrameRunner().isFrameCompleted();

        this.occurrences.clear();

        this.submitTextReports(effects, link, tick);
        this.submitModeRequests(effects, link, tick);

        if (completed) {
            int frame = game.getCurrentFrame();

            this.submit(effects, link, tick, EffectKey.of(EffectKey.Kind.FRAME_PLAYED, frame), () -> this.sink.framePlayed(frame));
        }

        this.submitInterfaceWrite(effects, link, tick);
        this.submitViewWrite(effects, link, tick);
        this.submitTriggerEvents(effects, game, tick);

        if (regular) {
            this.submitMinimapPings(effects, game, tick);
        }

        this.submitCommandErrors(effects, game, tick);
        this.submitAttackAlerts(effects, game, tick);
        this.submitNotifications(effects, game, tick);
        this.submitPauseNotices(effects, link, tick);
        this.submitLatencyNotices(effects, link, tick);

        ScrTriggerContext triggers = game.getTriggerContext();
        int outcome = triggers == null ? 0 : triggers.getOutcomeDisplay();

        if (completed && outcome != 0) {
            EffectKey key = this.countKey(EffectKey.of(EffectKey.Kind.OUTCOME, outcome));

            effects.submitConfirmed(tick, link, key, () -> this.sink.presentOutcome(outcome));
        }
    }

    private void submitTextReports(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        for (TextReport report : link.getMessageLines().takeTextReports()) {
            this.submit(effects, link, tick, report.createKey(), () -> this.sink.presentText(report));
        }
    }

    private void submitModeRequests(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        LocalModeRequests requests = link.getModeRequests();

        for (int index = 0; index < requests.getCount(); index++) {
            LocalModeRequests.Request request = requests.get(index);
            EffectKey key = EffectKey.of(EffectKey.Kind.MODE_REQUEST, request.ordinal());

            switch (request) {
                case RECHECK_PLACEMENT -> this.submit(effects, link, tick, key, this.sink::recheckPlacement);
                case LEAVE_PLACEMENT -> this.submit(effects, link, tick, key, this.sink::leavePlacement);
                case LEAVE_MODES -> this.submit(effects, link, tick, key, this.sink::leaveModes);
            }
        }

        requests.clear();
    }

    private void submitInterfaceWrite(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        LocalInterfaceState local = link.getLocalInterface();

        if (!local.takeWritten()) {
            return;
        }

        int mouseButtons = local.getMouseButtons();
        int chatMode = local.getChatMode();
        int gluePalette = local.getGluePalette();
        int displayedButtonSet = local.getDisplayedButtonSet();
        EffectKey key = EffectKey.of(EffectKey.Kind.INTERFACE_WRITE, mouseButtons, chatMode, gluePalette, displayedButtonSet);

        this.submit(effects, link, tick, key, () -> this.sink.applyInterfaceWrite(mouseButtons, chatMode, gluePalette, displayedButtonSet));
    }

    private void submitViewWrite(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        LocalView view = link.getLocalView();

        if (!view.takeWritten()) {
            return;
        }

        int screenX = view.getScreenX();
        int screenY = view.getScreenY();
        int mouseX = view.getMouseX();
        int mouseY = view.getMouseY();

        this.submit(effects, link, tick, EffectKey.of(EffectKey.Kind.VIEW_WRITE, screenX, screenY, mouseX, mouseY),
                    () -> this.sink.moveView(screenX, screenY, mouseX, mouseY));
    }

    /**
     * Submits the trigger events of the tick and acknowledges them: a sound with its handle and the match window of trigger sounds, a
     * transmission with its handle, the other events as they are.
     */
    private void submitTriggerEvents(@NotNull TickEffects effects, @NotNull Game game, int tick) {
        ScrTriggerContext triggers = game.getTriggerContext();

        if (triggers == null) {
            return;
        }

        InterfaceLink link = game.getInterfaceLink();

        triggers.getEvents().present((kind, first, second, third, fourth, path) -> {
            if (kind == TriggerEvents.WAV && path != null) {
                byte[] sound = path.clone();
                EffectKey key = this.countKey(new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{first}, sound, 0));

                effects.submit(tick, link, key, new HandleEffect(() -> this.sink.playTriggerSound(sound)), TRIGGER_SOUND_MATCH_WINDOW);
            } else if (kind == TriggerEvents.TRANSMISSION) {
                EffectKey key = this.countKey(EffectKey.of(EffectKey.Kind.TRANSMISSION, first, second, third, fourth));

                effects.submit(tick, link, key, new HandleEffect(() -> this.sink.showTransmission(first, second, third, fourth)));
            } else {
                this.submit(effects, link, tick, EffectKey.of(EffectKey.Kind.TRIGGER_EVENT, kind, first, second, third, fourth),
                            () -> this.sink.presentTriggerEvent(kind, first, second, third, fourth));
            }
        });
    }

    /**
     * Submits the minimap ping commands the tick executed whose issuer resolves to a player.
     */
    private void submitMinimapPings(@NotNull TickEffects effects, @NotNull Game game, int tick) {
        ReplaySession session = this.runtime.getSession();

        if (session == null) {
            return;
        }

        InterfaceLink link = game.getInterfaceLink();

        for (ReplayCommand command : session.getExecutedCommands()) {
            byte[] payload = command.getPayload();

            if (command.getTypeId() != ReplayCommandIds.MINIMAP_PING || payload.length != MINIMAP_PING_PAYLOAD_BYTES) {
                continue;
            }

            ReplayCommandIssuer issuer = ReplayCommandIssuer.resolve(game, command.getPlayerId());

            if (issuer.getStatus() != ReplayCommandIssuer.Status.RESOLVED) {
                continue;
            }

            int player = issuer.getCommandPlayerIndex();
            int positionX = LittleEndianUtils.readInt(payload, 0, Short.BYTES);
            int positionY = LittleEndianUtils.readInt(payload, MINIMAP_PING_VERTICAL_OFFSET, Short.BYTES);

            this.submit(effects, link, tick, EffectKey.of(EffectKey.Kind.MINIMAP_PING, player, positionX, positionY),
                        () -> this.sink.presentMinimapPing(player, positionX, positionY));
        }
    }

    private void submitCommandErrors(@NotNull TickEffects effects, @NotNull Game game, int tick) {
        InterfaceLink link = game.getInterfaceLink();
        CommandErrorEvents errors = link.getCommandErrorEvents();
        UnitPool pool = game.getUnitSystem().getUnitPool();

        for (int index = 0; index < errors.getCount(); index++) {
            CommandErrorEvents.Event event = errors.get(index);
            int poolIndex = event.getPoolIndex();
            PresentedUnit unit = poolIndex == NO_POOL_INDEX || pool == null || !pool.isAllocated(poolIndex) ? null : PresentedUnit.of(pool, poolIndex);
            String textKey = event.getTextKey();
            int[] operands = {event.getPlayer(), event.getTextId(), event.getSound().ordinal(), event.getRace(), poolIndex};
            EffectKey key = new EffectKey(EffectKey.Kind.COMMAND_ERROR, operands, textKey == null ? null : textKey.getBytes(StandardCharsets.UTF_8), 0);

            this.submit(effects, link, tick, key, () -> this.sink.presentCommandError(event, unit));
        }
    }

    /**
     * Submits the under-attack alerts of the tick and clears them. The damaged unit of an alert is taken from its slot also when a later hit of
     * the tick killed it and freed the slot: the freed slot keeps the unit's fields until it holds another unit, and the alert's speech and its
     * alert mark check read them.
     */
    private void submitAttackAlerts(@NotNull TickEffects effects, @NotNull Game game, int tick) {
        InterfaceLink link = game.getInterfaceLink();
        AttackAlertEvents alerts = link.getAttackAlertEvents();
        UnitPool pool = game.getUnitSystem().getUnitPool();

        for (int index = 0; index < alerts.getCount(); index++) {
            int owner = alerts.getOwner(index);
            int poolIndex = alerts.getPoolIndex(index);
            int positionX = alerts.getPositionX(index);
            int positionY = alerts.getPositionY(index);
            PresentedUnit unit = pool == null ? null : PresentedUnit.of(pool, poolIndex);
            EffectKey key = EffectKey.of(EffectKey.Kind.ATTACK_ALERT, owner, poolIndex, alerts.getUnitType(index), positionX, positionY);

            this.submit(effects, link, tick, key, () -> this.sink.presentAttackAlert(owner, poolIndex, unit, positionX, positionY));
        }

        alerts.clear();
    }

    private void submitNotifications(@NotNull TickEffects effects, @NotNull Game game, int tick) {
        InterfaceLink link = game.getInterfaceLink();
        NotificationEvents notifications = link.getNotificationEvents();
        UnitPool pool = game.getUnitSystem().getUnitPool();

        for (int index = 0; index < notifications.getCount(); index++) {
            NotificationEvents.Event event = notifications.get(index);
            int poolIndex = event.getPoolIndex();
            PresentedUnit unit = pool == null || !pool.isAllocated(poolIndex) ? null : PresentedUnit.of(pool, poolIndex);
            EffectKey key = EffectKey.of(EffectKey.Kind.NOTIFICATION, event.getKind().ordinal(), poolIndex, event.getOwner());

            this.submit(effects, link, tick, key, () -> this.sink.presentNotification(event, unit));
        }
    }

    private void submitPauseNotices(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        for (PauseNotice notice : link.getPauseNotices().take()) {
            EffectKey key = EffectKey.of(EffectKey.Kind.PAUSE_NOTICE, notice.getSlot(), notice.isPaused() ? 1 : 0, notice.isAutomatic() ? 1 : 0,
                                         notice.getPausesLeft());

            this.submit(effects, link, tick, key, () -> this.sink.presentPauseNotice(notice));
        }
    }

    private void submitLatencyNotices(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick) {
        for (LatencyNotice notice : link.getLatencyNotices().take()) {
            EffectKey key = EffectKey.of(EffectKey.Kind.LATENCY_NOTICE, notice.getSlot(), notice.getLatency());

            this.submit(effects, link, tick, key, () -> this.sink.presentLatencyNotice(notice));
        }
    }

    /**
     * Submits an effect without a match window under the key of its content and its occurrence in the run.
     */
    private void submit(@NotNull TickEffects effects, @NotNull InterfaceLink link, int tick, @NotNull EffectKey content, @NotNull TickEffect effect) {
        effects.submit(tick, link, this.countKey(content), effect);
    }

    /**
     * Counts a key of an effect's content among the effects of this run and returns it with its occurrence.
     *
     * @param content the key of the content, the first of its content
     * @return the key with the effects of equal content before it in this run as its occurrence
     */
    private @NotNull EffectKey countKey(@NotNull EffectKey content) {
        int occurrence = this.occurrences.merge(content, 1, Integer::sum) - 1;

        return occurrence == 0 ? content : content.withOccurrence(occurrence);
    }
}
