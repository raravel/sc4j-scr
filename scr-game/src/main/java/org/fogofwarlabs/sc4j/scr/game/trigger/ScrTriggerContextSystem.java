package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.*;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the trigger context of one SC:R game: the trigger scheduling and record state ({@link ScrTriggerContext}), which world initialization
 * installs.
 * <p>
 * The engine game registers the instance under {@link #KEY}. The engine state hash and the state snapshot hold the trigger context through this
 * system, its state that follows the machine included ({@link ScrTriggerContext#computeMachineStateHash}); the local section of the snapshot holds
 * the context's values that follow the local player ({@link ScrTriggerContext#writeLocalSnapshot}). A state hash breakdown names the parts of the
 * context's hash ({@link ScrTriggerContext#contributeStateHashParts}).
 */
public final class ScrTriggerContextSystem implements GameSystem, StateHashPartContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the trigger context system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrTriggerContextSystem> KEY = SystemKey.of("scr-trigger-context", ScrTriggerContextSystem.class);

    private @Nullable ScrTriggerContext context;

    /**
     * Creates a {@link ScrTriggerContextSystem} instance without trigger context, before world initialization.
     */
    public ScrTriggerContextSystem() {
        this.context = null;
    }

    /**
     * @return the trigger context, or {@code null} before world initialization installs it
     */
    public @Nullable ScrTriggerContext getContext() {
        return this.context;
    }

    /**
     * Sets the trigger context.
     *
     * @param context the trigger scheduling and record state
     */
    public void setContext(@NotNull ScrTriggerContext context) {
        this.context = context;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the trigger context is installed, then its state ({@link ScrTriggerContext#computeStateHash}) and its state that follows
     * the machine ({@link ScrTriggerContext#computeMachineStateHash}), the same in every pass. The game holds this system as
     * {@link StateScope#MACHINE} state, so only the full pass reaches it.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ScrTriggerContext triggerContext = this.context;

        hash.mixBoolean(triggerContext != null);

        if (triggerContext != null) {
            hash.mix(triggerContext.computeStateHash(0));
            hash.mix(triggerContext.computeMachineStateHash(0));
        }
    }

    /**
     * Adds the named parts of this part's hash to a breakdown under construction.
     * <p>
     * Adds the parts of the trigger context ({@link ScrTriggerContext#contributeStateHashParts}) in the pass of the breakdown's scope; before
     * world initialization there are none.
     *
     * @param parts the parts of the breakdown
     */
    @Override
    public void contributeStateHashParts(@NotNull StateHashParts parts) {
        ScrTriggerContext triggerContext = this.context;

        if (triggerContext != null) {
            triggerContext.contributeStateHashParts(parts);
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Writing reads this part's state, and the units and sprites its memory regions show, and changes only a memo of this part.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the trigger context is installed, then its state ({@link ScrTriggerContext#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrTriggerContext triggerContext = this.context;

        if (writer.writePresence(triggerContext)) {
            triggerContext.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ScrTriggerContext triggerContext = this.context;

        if (reader.readPresence(triggerContext, "trigger context")) {
            triggerContext.readSnapshot(reader);
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the trigger context is installed, then its values that follow the local player ({@link ScrTriggerContext#writeLocalSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrTriggerContext triggerContext = this.context;

        if (writer.writePresence(triggerContext)) {
            triggerContext.writeLocalSnapshot(writer);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ScrTriggerContext triggerContext = this.context;

        if (reader.readPresence(triggerContext, "trigger context")) {
            triggerContext.readLocalSnapshot(reader);
        }
    }
}
