package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Represents the kind of one presentation effect of a tick ({@link PresentationEffects}), compared by its content: the kind, the operands, the
 * text bytes and the occurrence among the effects of equal content in the same run of the tick. A rerun of the tick makes equal keys for the
 * effects it raises again, which the effect journal skips as duplicates ({@link TickEffects#submit}).
 */
public final class EffectKey {
    /**
     * The text bytes of an effect without text.
     */
    private static final byte @NotNull [] NO_TEXT = new byte[0];

    /**
     * The kinds of presentation effects.
     */
    public enum Kind {
        /**
         * A text report of the message lines ({@link TextReport}).
         */
        TEXT_REPORT,
        /**
         * A request of the simulation to the local interface's cursor modes ({@link LocalModeRequests.Request}).
         */
        MODE_REQUEST,
        /**
         * A completed frame.
         */
        FRAME_PLAYED,
        /**
         * A write to the local interface values that the client supplies.
         */
        INTERFACE_WRITE,
        /**
         * A write to the local view.
         */
        VIEW_WRITE,
        /**
         * A trigger event other than a sound or a transmission.
         */
        TRIGGER_EVENT,
        /**
         * The sound of a trigger.
         */
        TRIGGER_SOUND,
        /**
         * The talking portrait of a transmission.
         */
        TRANSMISSION,
        /**
         * A minimap ping command.
         */
        MINIMAP_PING,
        /**
         * A command error.
         */
        COMMAND_ERROR,
        /**
         * An under-attack alert.
         */
        ATTACK_ALERT,
        /**
         * A unit notification.
         */
        NOTIFICATION,
        /**
         * A pause or resume.
         */
        PAUSE_NOTICE,
        /**
         * A latency setting.
         */
        LATENCY_NOTICE,
        /**
         * The outcome screen of the local player.
         */
        OUTCOME
    }


    /**
     * Creates an {@link EffectKey} instance without text bytes, the first of its content.
     *
     * @param kind     the kind of the effect
     * @param operands the values of the effect
     * @return the created {@link EffectKey} instance
     */
    public static @NotNull EffectKey of(@NotNull Kind kind, int @NotNull ... operands) {
        return new EffectKey(kind, operands, null, 0);
    }


    private final @NotNull Kind kind;
    private final int @NotNull [] operands;
    private final byte @NotNull [] text;

    private final int occurrence;

    /**
     * Creates an {@link EffectKey} instance.
     *
     * @param kind       the kind of the effect
     * @param operands   the values of the effect, kept
     * @param text       the text bytes of the effect, kept, or {@code null} for none
     * @param occurrence the effects of equal content before this one in the same run of the tick
     */
    public EffectKey(@NotNull Kind kind, int @NotNull [] operands, byte @Nullable [] text, int occurrence) {
        this.kind     = kind;
        this.operands = operands;
        this.text     = text == null ? NO_TEXT : text;

        this.occurrence = occurrence;
    }

    /**
     * @return the kind of the effect
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the number of values of the effect
     */
    public int getOperandCount() {
        return this.operands.length;
    }

    /**
     * @param index the value position
     * @return the value of the effect
     * @throws IndexOutOfBoundsException if the index is negative or not below {@link #getOperandCount()}
     */
    public int getOperand(int index) {
        return this.operands[index];
    }

    /**
     * @return a copy of the text bytes of the effect, empty for none
     */
    public byte @NotNull [] getText() {
        return this.text.clone();
    }

    /**
     * @return the effects of equal content before this one in the same run of the tick
     */
    public int getOccurrence() {
        return this.occurrence;
    }


    /**
     * Creates an {@link EffectKey} instance with the content of this key and another occurrence.
     *
     * @param occurrence the effects of equal content before the effect in the same run of the tick
     * @return the created {@link EffectKey} instance
     */
    public @NotNull EffectKey withOccurrence(int occurrence) {
        return new EffectKey(this.kind, this.operands, this.text, occurrence);
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a key of the same kind, values, text bytes and occurrence, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof EffectKey key &&
               this.kind == key.kind &&
               this.occurrence == key.occurrence &&
               Arrays.equals(this.operands, key.operands) &&
               Arrays.equals(this.text, key.text);
    }

    /**
     * @return the hash code of the kind, the values, the text bytes and the occurrence
     */
    @Override
    public int hashCode() {
        int hash = this.kind.hashCode();

        hash = 31 * hash + Arrays.hashCode(this.operands);
        hash = 31 * hash + Arrays.hashCode(this.text);
        hash = 31 * hash + this.occurrence;

        return hash;
    }

    /**
     * @return the kind, the values, the number of text bytes and the occurrence
     */
    @Override
    public @NotNull String toString() {
        return this.kind + Arrays.toString(this.operands) + (this.text.length == 0 ? "" : " " + this.text.length + " text bytes") + " #" +
               this.occurrence;
    }
}
