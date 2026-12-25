package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Receives the presentation effects of a game's ticks on the client side ({@link PresentationEffects}): each call is the play of one effect at
 * the client's play step ({@link TickEffects#play()}), outside the ticks, with the values its tick had. An effect that a restore removed again
 * is not played, and a sound or a transmission that already plays is taken back through its handle ({@link Handle#cancel()}).
 */
public interface PresentationSink {
    /**
     * Represents a presentation that goes on after its play and can be taken back, such as a playing sound.
     */
    @FunctionalInterface
    interface Handle {
        /**
         * A handle of a presentation that nothing takes back.
         */
        @NotNull Handle NONE = () -> {
        };

        /**
         * Takes the presentation back, such as stopping a sound that still plays.
         */
        void cancel();
    }

    /**
     * Presents a notification of the message lines.
     *
     * @param report the notification with the values of its write
     */
    void presentText(@NotNull TextReport report);

    /**
     * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
     * building type ({@link LocalInterfaceMode#recheckPlacement}).
     */
    void recheckPlacement();

    /**
     * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
     */
    void leavePlacement();

    /**
     * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
     */
    void leaveModes();

    /**
     * Presents a completed frame.
     *
     * @param frame the frame
     */
    void framePlayed(int frame);

    /**
     * Applies a write of the simulation to the local interface values that the client supplies before every tick.
     *
     * @param mouseButtons       the mouse button state
     * @param chatMode           the chat mode
     * @param gluePalette        the glue palette
     * @param displayedButtonSet the displayed button set
     */
    void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet);

    /**
     * Moves the local view after a write of the simulation to it.
     *
     * @param screenX the horizontal screen position
     * @param screenY the vertical screen position
     * @param mouseX  the horizontal mouse position
     * @param mouseY  the vertical mouse position
     */
    void moveView(int screenX, int screenY, int mouseX, int mouseY);

    /**
     * Presents a trigger event other than a sound ({@link #playTriggerSound}) or a transmission ({@link #showTransmission}).
     *
     * @param kind   the event kind ({@link TriggerEvents})
     * @param first  the first value
     * @param second the second value
     * @param third  the third value
     * @param fourth the fourth value
     */
    void presentTriggerEvent(int kind, int first, int second, int third, int fourth);

    /**
     * Plays the sound of a trigger ({@link TriggerEvents#WAV}).
     *
     * @param path the sound file path
     * @return the handle that stops the sound
     */
    @NotNull Handle playTriggerSound(byte @NotNull [] path);

    /**
     * Shows the talking portrait of a transmission ({@link TriggerEvents#TRANSMISSION}).
     *
     * @param unitType             the unit type of the portrait
     * @param positionX            the horizontal position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param positionY            the vertical position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param durationMilliseconds the duration of the transmission
     * @return the handle that ends the transmission
     */
    @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds);

    /**
     * Presents a minimap ping command.
     *
     * @param player    the player who pinged
     * @param positionX the horizontal map position
     * @param positionY the vertical map position
     */
    void presentMinimapPing(int player, int positionX, int positionY);

    /**
     * Presents a command error.
     *
     * @param event the error
     * @param unit  the unit of the error, or {@code null} for an error without an allocated unit or without a unit pool
     */
    void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit);

    /**
     * Presents an under-attack alert.
     *
     * @param owner     the owner of the damaged unit
     * @param poolIndex the pool slot of the damaged unit
     * @param unit      the damaged unit, also one that a later hit of the tick killed, or {@code null} when the game has no unit pool
     * @param positionX the horizontal map position of the alert
     * @param positionY the vertical map position of the alert
     */
    void presentAttackAlert(int owner, int poolIndex, @Nullable PresentedUnit unit, int positionX, int positionY);

    /**
     * Presents a unit notification.
     *
     * @param event the notification
     * @param unit  the unit of the notification, or {@code null} when its slot is no longer allocated or the game has no unit pool
     */
    void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit);

    /**
     * Presents a pause or resume.
     *
     * @param notice the pause or resume
     */
    void presentPauseNotice(@NotNull PauseNotice notice);

    /**
     * Presents a latency setting.
     *
     * @param notice the latency setting
     */
    void presentLatencyNotice(@NotNull LatencyNotice notice);

    /**
     * Presents the outcome screen of the local player, once the tick that made it due is confirmed.
     *
     * @param outcome the outcome screen ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN})
     */
    void presentOutcome(int outcome);
}
