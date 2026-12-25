package org.fogofwarlabs.sc4j.scr.game.visibility;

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
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the sight and fog state of one SC:R game that every machine shares: the sight coverage, with the shared vision masks and the sight records
 * of every radius, which world initialization installs once the map is attached. The local player's vision ({@link LocalVision}) differs between
 * machines and stays with the game.
 * <p>
 * The SC:R game creates its sight system with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * mixes the sight coverage through this system and its snapshot holds the parts of the coverage that change after world initialization: the
 * shared vision masks and the cached flags of the sight records ({@link SightCoverage#writeSnapshot}); the other record fields follow from the
 * map width.
 */
public final class ScrSightSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the sight system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrSightSystem> KEY = SystemKey.of("scr-sight", ScrSightSystem.class);

    private @Nullable SightCoverage coverage;

    /**
     * Creates a {@link ScrSightSystem} instance without sight coverage, before world initialization.
     */
    public ScrSightSystem() {
        this.coverage = null;
    }

    /**
     * @return the sight coverage, or {@code null} before world initialization installs it
     */
    public @Nullable SightCoverage getCoverage() {
        return this.coverage;
    }

    /**
     * Sets the sight coverage, which is installed once.
     *
     * @param coverage the initialized sight coverage
     * @throws IllegalStateException if the sight coverage is already installed
     */
    public void setCoverage(@NotNull SightCoverage coverage) {
        if (this.coverage != null) {
            throw Exceptions.newIllegalStateException("Native fog storage is already initialized.");
        }

        this.coverage = coverage;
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
     * Mixes whether the sight coverage is installed, then the shared vision mask of every player slot and the records of every sight radius.
     * The cached tile flags of a record leave out the temporary creep bit ({@link MapTileFlags#TEMPORARY_CREEP}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        SightCoverage sightCoverage = this.coverage;

        hash.mixBoolean(sightCoverage != null);

        if (sightCoverage == null) {
            return;
        }

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYER_SLOTS; playerIndex++) {
            hash.mix(sightCoverage.getSharedVisionMask(playerIndex));
        }

        for (int radiusIndex = 0; radiusIndex < SightCoverage.DESCRIPTOR_COUNT; radiusIndex++) {
            int count = sightCoverage.getRecordCount(radiusIndex);

            hash.mix(count);

            for (int recordIndex = 0; recordIndex < count; recordIndex++) {
                for (int fieldIndex = 0; fieldIndex < SightCoverage.RECORD_FIELD_COUNT; fieldIndex++) {
                    int value = sightCoverage.getRecordField(radiusIndex, recordIndex, fieldIndex);

                    hash.mix(fieldIndex == SightCoverage.RECORD_FIELD_CACHED_FLAGS ? value & ~MapTileFlags.TEMPORARY_CREEP : value);
                }
            }
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It
     * never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
     * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every
     * part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the sight coverage is installed, then its state ({@link SightCoverage#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        SightCoverage sightCoverage = this.coverage;

        if (writer.writePresence(sightCoverage)) {
            sightCoverage.writeSnapshot(writer);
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
        SightCoverage sightCoverage = this.coverage;

        if (reader.readPresence(sightCoverage, "sight coverage")) {
            sightCoverage.readSnapshot(reader);
        }
    }
}
