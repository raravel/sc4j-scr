package org.fogofwarlabs.sc4j.scr.game.unit;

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
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the unit registry of one SC:R game ({@link UnitRegistry}), which world initialization installs before the units are populated.
 * <p>
 * The SC:R game creates its unit registry system with itself, and the engine game registers that instance under {@link #KEY}, so the engine
 * state hash and the state snapshot hold the unit registry through this system. The system is of the machine's scope ({@link StateScope#MACHINE}):
 * no game rule reads the registry, so the full state hash holds it and the shared state hash leaves it out.
 */
public final class ScrUnitRegistrySystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the unit registry system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrUnitRegistrySystem> KEY = SystemKey.of("scr-unit-registry", ScrUnitRegistrySystem.class);

    private @Nullable UnitRegistry registry;

    /**
     * The SC:R game, bound on {@link #attach}, whose unit type table the registry binds again on a restore.
     */
    private @Nullable Game game;

    /**
     * Creates a {@link ScrUnitRegistrySystem} instance without unit registry, before world initialization.
     */
    public ScrUnitRegistrySystem() {
        this.registry = null;

        this.game = null;
    }

    /**
     * @return the unit registry, or {@code null} before world initialization installs it
     */
    public @Nullable UnitRegistry getRegistry() {
        return this.registry;
    }

    /**
     * Returns the unit registry of an initialized world.
     *
     * @return the unit registry
     * @throws UnsupportedOperationException if the unit registry is not initialized
     */
    public @NotNull UnitRegistry requireRegistry() {
        UnitRegistry unitRegistry = this.registry;

        if (unitRegistry == null) {
            throw Exceptions.newUnsupportedOperationException("The unit registry is not initialized.");
        }

        return unitRegistry;
    }

    /**
     * Sets the unit registry once, before owner population.
     *
     * @param registry the unit registry
     * @throws IllegalStateException if a unit registry is already installed
     */
    public void setRegistry(@NotNull UnitRegistry registry) {
        if (this.registry != null) {
            throw Exceptions.newIllegalStateException("Native registry storage is already initialized.");
        }

        this.registry = registry;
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
     * Mixes whether the unit registry is installed, then its state ({@link UnitRegistry#computeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        UnitRegistry unitRegistry = this.registry;

        hash.mixBoolean(unitRegistry != null);

        if (unitRegistry != null) {
            hash.mix(unitRegistry.computeStateHash(0));
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It
     * never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
     * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after
     * every part before it and before every part after it, as a single writer writes it.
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
     * Writes whether the unit registry is installed, then its state ({@link UnitRegistry#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        UnitRegistry unitRegistry = this.registry;

        if (writer.writePresence(unitRegistry)) {
            unitRegistry.writeSnapshot(writer);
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
        UnitRegistry unitRegistry = this.registry;

        if (reader.readPresence(unitRegistry, "unit registry")) {
            Game attached = this.game;
            GameData gameData = attached == null ? null : attached.getGameData();

            unitRegistry.readSnapshot(reader, gameData == null ? null : gameData.getUnitTypes());
        }
    }
}
