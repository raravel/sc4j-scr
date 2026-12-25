package org.fogofwarlabs.sc4j.scr.game.creep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the Zerg creep of one SC:R game: the creep field and the creep recession, which world initialization installs once the map is attached.
 * <p>
 * The SC:R game creates its creep system with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * mixes the shared creep state through this system and its snapshot holds that state. The creep graphics of the creep field follow the local
 * view; the local section of the snapshot holds them. The creep tiles themselves are map state.
 */
public final class ScrCreepSystem implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the creep system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrCreepSystem> KEY = SystemKey.of("scr-creep", ScrCreepSystem.class);

    private @Nullable CreepField field;
    private @Nullable CreepRecession recession;

    /**
     * Creates a {@link ScrCreepSystem} instance without creep, before world initialization.
     */
    public ScrCreepSystem() {
        this.field     = null;
        this.recession = null;
    }

    /**
     * @return the creep field, or {@code null} before world initialization installs it
     */
    public @Nullable CreepField getField() {
        return this.field;
    }

    /**
     * Sets the creep field, which is installed once.
     *
     * @param field the initialized creep field
     * @throws IllegalStateException if the creep field is already installed
     */
    public void setField(@NotNull CreepField field) {
        if (this.field != null) {
            throw Exceptions.newIllegalStateException("Native creep is already initialized.");
        }

        this.field = field;
    }

    /**
     * @return the creep recession, or {@code null} before world initialization installs it
     */
    public @Nullable CreepRecession getRecession() {
        return this.recession;
    }

    /**
     * Sets the creep recession, which is installed once.
     *
     * @param recession the initialized creep recession
     * @throws IllegalStateException if the creep recession is already installed
     */
    public void setRecession(@NotNull CreepRecession recession) {
        if (this.recession != null) {
            throw Exceptions.newIllegalStateException("Native creep recession is already initialized.");
        }

        this.recession = recession;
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
     * Mixes whether the creep field is installed and its shared state ({@link CreepField#computeStateHash}), then whether the creep recession
     * is installed and its state ({@link CreepRecession#computeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        hash.mixBoolean(creepField != null);

        if (creepField != null) {
            hash.mix(creepField.computeStateHash(0));
        }

        hash.mixBoolean(creepRecession != null);

        if (creepRecession != null) {
            hash.mix(creepRecession.computeStateHash(0));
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
     * Writing reads only this part's own state.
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
     * Writes whether the creep field is installed and its shared state ({@link CreepField#writeSnapshot}), then whether the creep recession
     * is installed and its state ({@link CreepRecession#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        if (writer.writePresence(creepField)) {
            creepField.writeSnapshot(writer);
        }

        if (writer.writePresence(creepRecession)) {
            creepRecession.writeSnapshot(writer);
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
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        if (reader.readPresence(creepField, "creep field")) {
            creepField.readSnapshot(reader);
        }

        if (reader.readPresence(creepRecession, "creep recession")) {
            creepRecession.readSnapshot(reader);
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the creep field is installed and its creep graphics ({@link CreepField#writeLocalSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        CreepField creepField = this.field;

        if (writer.writePresence(creepField)) {
            creepField.writeLocalSnapshot(writer);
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
        CreepField creepField = this.field;

        if (reader.readPresence(creepField, "creep field")) {
            creepField.readLocalSnapshot(reader);
        }
    }
}
