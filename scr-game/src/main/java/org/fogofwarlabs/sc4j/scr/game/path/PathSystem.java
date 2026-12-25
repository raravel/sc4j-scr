package org.fogofwarlabs.sc4j.scr.game.path;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.RegionPathSearch;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainRegions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Owns the path storage of one game: the terrain contours (collision boundaries and regions), the persistent path pool, the local path search and
 * unit path workspaces and the region path search of resource queries.
 * <p>
 * World initialization installs the terrain and unit path storage. Resource queries allocate their region search workspace lazily. Contours
 * built again for changed map tiles ({@link #replaceTerrainContours}) replace the current ones; the contours the game started with stay for the
 * computer players ({@link #getStartTerrainContours}).
 * <p>
 * The SC:R game creates its path system, and the engine game registers that instance under {@link #KEY}, so the engine state hash and the
 * state snapshot hold the path state through this system.
 */
public final class PathSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the path system of an SC:R game.
     */
    public static final @NotNull SystemKey<PathSystem> KEY = SystemKey.of("scr-paths", PathSystem.class);

    private @Nullable TerrainContours terrainContours;
    private @Nullable TerrainContours startTerrainContours;

    private @Nullable PathPool pathPool;
    private @Nullable LocalPathSearch localPathSearch;
    private @Nullable UnitPath unitPath;

    private @Nullable RegionPathSearch resourcePathSearch;

    /**
     * The SC:R game of the path system, whose unit pool the unit path workspace refers to, or {@code null} before it attaches.
     */
    private @Nullable Game game;

    /**
     * Creates a {@link PathSystem} instance without storage.
     */
    public PathSystem() {
        this.terrainContours      = null;
        this.startTerrainContours = null;

        this.pathPool        = null;
        this.localPathSearch = null;
        this.unitPath        = null;

        this.resourcePathSearch = null;

        this.game = null;
    }

    /**
     * @return the terrain contour storage, or {@code null} before initialization
     */
    public @Nullable TerrainContours getTerrainContours() {
        return this.terrainContours;
    }

    /**
     * @return the terrain contours the game started with, which the computer players' regional records index, or {@code null} before initialization
     */
    public @Nullable TerrainContours getStartTerrainContours() {
        return this.startTerrainContours;
    }

    /**
     * Returns the terrain contour storage of an initialized world.
     *
     * @return the terrain contour storage
     * @throws UnsupportedOperationException if the terrain contours are not initialized
     */
    public @NotNull TerrainContours requireTerrainContours() {
        TerrainContours terrainContours = this.terrainContours;

        if (terrainContours == null) {
            throw Exceptions.newUnsupportedOperationException("The terrain contours are not initialized.");
        }

        return terrainContours;
    }

    /**
     * Sets the terrain contours the game starts with, once.
     *
     * @param terrainContours the terrain contours of the map
     * @throws IllegalStateException if the contours are already installed
     */
    public void setTerrainContours(@NotNull TerrainContours terrainContours) {
        if (this.terrainContours != null) {
            throw Exceptions.newIllegalStateException("Native terrain collision is already initialized.");
        }

        this.terrainContours      = terrainContours;
        this.startTerrainContours = terrainContours;
    }

    /**
     * Replaces the current terrain contours with contours built for changed map tiles; the start contours stay.
     *
     * @param terrainContours the terrain contours of the changed map
     * @throws IllegalStateException if no contours are installed
     */
    public void replaceTerrainContours(@NotNull TerrainContours terrainContours) {
        if (this.terrainContours == null) {
            throw Exceptions.newIllegalStateException("Native terrain collision is not initialized.");
        }

        this.terrainContours    = terrainContours;
        this.resourcePathSearch = null;
    }

    /**
     * @return the persistent path storage, or {@code null} before initialization
     */
    public @Nullable PathPool getPathPool() {
        return this.pathPool;
    }

    /**
     * Returns the persistent path storage of an initialized world.
     *
     * @return the persistent path storage
     * @throws UnsupportedOperationException if the path pool is not initialized
     */
    public @NotNull PathPool requirePathPool() {
        PathPool pathPool = this.pathPool;

        if (pathPool == null) {
            throw Exceptions.newUnsupportedOperationException("The path pool is not initialized.");
        }

        return pathPool;
    }

    /**
     * Sets the persistent path storage.
     *
     * @param pathPool the initialized persistent path storage
     */
    public void setPathPool(@NotNull PathPool pathPool) {
        this.pathPool = pathPool;
    }

    /**
     * @return the retained local route workspace, or {@code null}
     */
    public @Nullable LocalPathSearch getLocalPathSearch() {
        return this.localPathSearch;
    }

    /**
     * Returns the local route workspace of an initialized world.
     *
     * @return the local route workspace
     * @throws UnsupportedOperationException if the local path search is not initialized
     */
    public @NotNull LocalPathSearch requireLocalPathSearch() {
        LocalPathSearch localPathSearch = this.localPathSearch;

        if (localPathSearch == null) {
            throw Exceptions.newUnsupportedOperationException("The local path search is not initialized.");
        }

        return localPathSearch;
    }

    /**
     * Sets the retained local route workspace.
     *
     * @param localPathSearch the initialized route workspace
     */
    public void setLocalPathSearch(@NotNull LocalPathSearch localPathSearch) {
        this.localPathSearch = localPathSearch;
    }

    /**
     * @return the retained unit path request workspace, or {@code null}
     */
    public @Nullable UnitPath getUnitPath() {
        return this.unitPath;
    }

    /**
     * Returns the unit path request workspace of an initialized world.
     *
     * @return the unit path request workspace
     * @throws UnsupportedOperationException if the unit path workspace is not initialized
     */
    public @NotNull UnitPath requireUnitPath() {
        UnitPath unitPath = this.unitPath;

        if (unitPath == null) {
            throw Exceptions.newUnsupportedOperationException("The unit path workspace is not initialized.");
        }

        return unitPath;
    }

    /**
     * Sets the retained unit path request workspace.
     *
     * @param unitPath the initialized request workspace
     */
    public void setUnitPath(@NotNull UnitPath unitPath) {
        this.unitPath = unitPath;
    }

    /**
     * Returns the region path search of resource queries over this game's terrain regions, creating it on first use.
     *
     * @return the reusable region path search of resource queries
     * @throws IllegalStateException if the terrain contours are not installed
     */
    public @NotNull RegionPathSearch getResourcePathSearch() {
        if (this.terrainContours == null) {
            throw Exceptions.newIllegalStateException("Resource path search requires terrain regions.");
        }

        if (this.resourcePathSearch == null) {
            this.resourcePathSearch = new RegionPathSearch(this.terrainContours.getRegions());
        }

        return this.resourcePathSearch;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the path pool is installed and its state ({@link PathPool#computeStateHash}), the same for the local path search
     * ({@link LocalPathSearch#computeStateHash}) and for the unit path workspace ({@link UnitPath#computeStateHash}), then whether the terrain
     * contours are installed, their boundaries of every direction, their controls and the state of their regions
     * ({@link TerrainRegions#computeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        PathPool paths = this.pathPool;

        hash.mixBoolean(paths != null);

        if (paths != null) {
            hash.mix(paths.computeStateHash(0));
        }

        LocalPathSearch search = this.localPathSearch;

        hash.mixBoolean(search != null);

        if (search != null) {
            hash.mix(search.computeStateHash(0));
        }

        UnitPath path = this.unitPath;

        hash.mixBoolean(path != null);

        if (path != null) {
            hash.mix(path.computeStateHash(0));
        }

        TerrainContours contours = this.terrainContours;

        hash.mixBoolean(contours != null);

        if (contours == null) {
            return;
        }

        for (int direction = 0; direction < TerrainContours.DIRECTION_COUNT; direction++) {
            int boundaryCount = contours.getBoundaryCount(direction);

            hash.mix(boundaryCount);

            for (int boundaryIndex = 0; boundaryIndex < boundaryCount; boundaryIndex++) {
                hash.mixLong(contours.getBoundary(direction, boundaryIndex));
            }
        }

        for (int controlIndex = 0; controlIndex < TerrainContours.CONTROL_COUNT; controlIndex++) {
            hash.mix(contours.getControl(controlIndex));
        }

        hash.mixLong(contours.getRegions().computeStateHash(0));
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
     * Writes whether the path pool is installed and its records ({@link PathPool#writeSnapshot}), the same for the local path search
     * ({@link LocalPathSearch#writeSnapshot}) and for the unit path workspace ({@link UnitPath#writeSnapshot}), then whether the terrain contours
     * are installed, whether they are the contours the game started with and their footprint controls
     * ({@link TerrainContours#writeFootprintControls}). The contour boundaries and the regions are built from the map once and are not written.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        PathPool paths = this.pathPool;

        if (writer.writePresence(paths)) {
            paths.writeSnapshot(writer);
        }

        LocalPathSearch search = this.localPathSearch;

        if (writer.writePresence(search)) {
            search.writeSnapshot(writer);
        }

        UnitPath path = this.unitPath;

        if (writer.writePresence(path)) {
            path.writeSnapshot(writer);
        }

        TerrainContours contours = this.terrainContours;

        if (writer.writePresence(contours)) {
            writer.writeBoolean(contours == this.startTerrainContours);
            contours.writeFootprintControls(writer);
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
        PathPool paths = this.pathPool;

        if (reader.readPresence(paths, "path pool")) {
            paths.readSnapshot(reader);
        }

        LocalPathSearch search = this.localPathSearch;

        if (reader.readPresence(search, "local path search")) {
            search.readSnapshot(reader);
        }

        UnitPath path = this.unitPath;

        if (reader.readPresence(path, "unit path workspace")) {
            Game attached = this.game;

            path.readSnapshot(reader, attached != null ? attached.getUnitSystem().getUnitPool() : null);
        }

        this.readContours(reader);
    }

    /**
     * Reads the terrain contours written by {@link #writeSnapshot}: whether they are installed and whether they are the start contours, then their
     * footprint controls. A snapshot of the start contours while replaced contours are current makes the start contours current again and drops
     * the region path search of resource queries.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early, the game and the snapshot differ in whether the terrain contours are installed, or the snapshot holds replaced contours while the game holds the start contours
     * @throws IllegalStateException if the terrain contours are installed without start contours
     */
    private void readContours(@NotNull StateSnapshotReader reader) throws IOException {
        TerrainContours contours = this.terrainContours;

        if (!reader.readPresence(contours, "terrain contours")) {
            return;
        }

        TerrainContours startContours = this.startTerrainContours;

        if (startContours == null) {
            throw Exceptions.newIllegalStateException("The terrain contours are installed without start contours.");
        }

        boolean start = reader.readBoolean();

        if (!start && contours == startContours) {
            throw Exceptions.newIOException("The state snapshot holds replaced terrain contours, which the game does not hold.");
        }

        if (start && contours != startContours) {
            this.terrainContours    = startContours;
            this.resourcePathSearch = null;
        }

        (start ? startContours : contours).readFootprintControls(reader);
    }
}
