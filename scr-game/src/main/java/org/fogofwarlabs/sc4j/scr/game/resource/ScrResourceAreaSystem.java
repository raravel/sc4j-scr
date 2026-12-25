package org.fogofwarlabs.sc4j.scr.game.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the resource areas of one SC:R game ({@link ResourceAreas}), which the map postprocessing of world initialization installs.
 * <p>
 * The SC:R game creates its resource area system with itself, and the engine game registers that instance under {@link #KEY}, so the engine
 * state hash and the state snapshot hold the resource areas through this system.
 */
public final class ScrResourceAreaSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the resource area system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrResourceAreaSystem> KEY = SystemKey.of("scr-resource-areas", ScrResourceAreaSystem.class);

    private @Nullable ResourceAreas areas;

    /**
     * Creates a {@link ScrResourceAreaSystem} instance without resource areas, before world initialization.
     */
    public ScrResourceAreaSystem() {
        this.areas = null;
    }

    /**
     * @return the resource areas, or {@code null} before the map postprocessing installs them
     */
    public @Nullable ResourceAreas getAreas() {
        return this.areas;
    }

    /**
     * Sets the resource areas initialized by the map postprocessing; they are installed once.
     *
     * @param areas the initialized resource areas
     * @throws IllegalStateException if the resource areas are already installed
     */
    public void setAreas(@NotNull ResourceAreas areas) {
        if (this.areas != null) {
            throw Exceptions.newIllegalStateException("Native resource areas are already initialized.");
        }

        this.areas = areas;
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
     * Mixes whether the resource areas are installed, then their state ({@link ResourceAreas#contributeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ResourceAreas resourceAreas = this.areas;

        hash.mixBoolean(resourceAreas != null);

        if (resourceAreas != null) {
            resourceAreas.contributeStateHash(hash);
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
     * Writes whether the resource areas are installed, then their state ({@link ResourceAreas#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ResourceAreas resourceAreas = this.areas;

        if (writer.writePresence(resourceAreas)) {
            resourceAreas.writeSnapshot(writer);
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
        ResourceAreas resourceAreas = this.areas;

        if (reader.readPresence(resourceAreas, "resource areas")) {
            resourceAreas.readSnapshot(reader);
        }
    }
}
