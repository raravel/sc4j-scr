package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPlayerPhase;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Owns the unit storage of one game: the unit pool, the unit finder (spatial index) with the host's search counter and the creation inputs of
 * the current phase.
 * <p>
 * The pool of a game is its engine unit pool ({@link UnitPoolLayout}); it is returned once its native capacity is established: by the setup's
 * unit limit, or by world initialization ({@link #initializeUnitPool}). The finder is created by world initialization and stays
 * {@code null} until then.
 * <p>
 * The SC:R game creates its unit system with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * mixes the unit state through this system and the engine state snapshot writes and reads it. The slots of the unit pool and their columns are the
 * engine unit pool, which the engine game hashes and writes itself. The unit finder's query markers and search counter, which follow the queries
 * this machine ran, are in the local section of the snapshot ({@link #writeLocalSnapshot}).
 */
public final class UnitSystem implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the unit system of an SC:R game.
     */
    public static final @NotNull SystemKey<UnitSystem> KEY = SystemKey.of("scr-units", UnitSystem.class);

    /**
     * Returns a record of the record pools of an SC:R game's computer-player phase ({@link ComputerPlayerPhase#getUnitRecord}); a game holds no
     * records before world initialization installs the phase.
     *
     * @param game      the SC:R game
     * @param kind      the record kind ({@link ComputerUnitRecord#getKind()})
     * @param poolIndex the zero-based index in the kind's pool
     * @return the record
     * @throws IndexOutOfBoundsException if the game has no computer-player phase or the kind has no such record
     */
    private static @NotNull ComputerUnitRecord getComputerRecord(@NotNull Game game, int kind, int poolIndex) {
        ComputerPlayerPhase phase = game.getComputerPlayerPhase();

        if (phase == null) {
            throw Exceptions.newIndexOutOfBoundsException("The game holds no computer record {0} of kind {1} without a computer-player phase.",
                                                          poolIndex, kind);
        }

        return phase.getUnitRecord(kind, poolIndex);
    }


    private @Nullable UnitPool unitPool;
    /**
     * The unit pool over the engine unit pool of the game, before its native capacity may be established; {@code null} outside an engine game.
     */
    private @Nullable UnitPool slotPool;

    private @Nullable UnitSpatialIndex unitSpatialIndex;
    /**
     * The unit finder search counter of the host process ({@link SearchCounter}): the one of the installed data the
     * game was copied from (loaded once per process), or a fresh process's without game data.
     */
    private @NotNull SearchCounter unitFinderSearchCounter;

    private @Nullable UnitCreationContext unitCreationContext;

    /**
     * The players of the game by slot index ({@link #setPlayers}), which the pool resolves the engine owners from.
     */
    private @NotNull Player @NotNull [] players;

    /**
     * Creates a {@link UnitSystem} instance without storage.
     *
     * @param unitFinderSearchCounter the unit finder search counter of the host process
     */
    public UnitSystem(@NotNull SearchCounter unitFinderSearchCounter) {
        this.unitPool = null;
        this.slotPool = null;

        this.unitSpatialIndex        = null;
        this.unitFinderSearchCounter = unitFinderSearchCounter;

        this.unitCreationContext = null;

        this.players = new Player[0];
    }

    /**
     * @return the unit pool, or {@code null} before initialization
     */
    public @Nullable UnitPool getUnitPool() {
        return this.unitPool;
    }

    /**
     * Returns the unit pool of an initialized world.
     *
     * @return the unit pool
     * @throws UnsupportedOperationException if the unit pool is not initialized
     */
    public @NotNull UnitPool requireUnitPool() {
        UnitPool unitPool = this.unitPool;

        if (unitPool == null) {
            throw Exceptions.newUnsupportedOperationException("The unit pool is not initialized.");
        }

        return unitPool;
    }

    /**
     * @return the initialized spatial index, or {@code null} before initialization
     */
    public @Nullable UnitSpatialIndex getUnitSpatialIndex() {
        return this.unitSpatialIndex;
    }

    /**
     * Returns the unit spatial index of an initialized world.
     *
     * @return the unit spatial index
     * @throws UnsupportedOperationException if the unit spatial index is not initialized
     */
    public @NotNull UnitSpatialIndex requireUnitSpatialIndex() {
        UnitSpatialIndex unitSpatialIndex = this.unitSpatialIndex;

        if (unitSpatialIndex == null) {
            throw Exceptions.newUnsupportedOperationException("The unit spatial index is not initialized.");
        }

        return unitSpatialIndex;
    }

    /**
     * @return the unit finder search counter of the host process this game uses
     */
    public @NotNull SearchCounter getUnitFinderSearchCounter() {
        return this.unitFinderSearchCounter;
    }

    /**
     * Sets the game's finder counter and updates an initialized spatial index to use the same counter.
     *
     * @param unitFinderSearchCounter the process's counter
     */
    public void setUnitFinderSearchCounter(@NotNull SearchCounter unitFinderSearchCounter) {
        this.unitFinderSearchCounter = unitFinderSearchCounter;

        if (this.unitSpatialIndex != null) {
            this.unitSpatialIndex.setSearchCounter(unitFinderSearchCounter);
        }
    }

    /**
     * @return the unit-creation inputs of the current phase, or {@code null} if none are set
     */
    public @Nullable UnitCreationContext getUnitCreationContext() {
        return this.unitCreationContext;
    }

    /**
     * Returns the unit-creation inputs of the current phase of an initialized world.
     *
     * @return the unit-creation inputs of the current phase
     * @throws UnsupportedOperationException if the unit creation context is not established
     */
    public @NotNull UnitCreationContext requireUnitCreationContext() {
        UnitCreationContext unitCreationContext = this.unitCreationContext;

        if (unitCreationContext == null) {
            throw Exceptions.newUnsupportedOperationException("The unit creation context is not established.");
        }

        return unitCreationContext;
    }

    /**
     * Sets the unit-creation inputs of the current phase.
     *
     * @param context the creation inputs of the current phase, or {@code null} for none
     */
    public void setUnitCreationContext(@Nullable UnitCreationContext context) {
        this.unitCreationContext = context;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Sets the players of the game ({@link #setPlayers}) and binds the unit pool, once it exists, to the sprite, sprite effect and order pools
     * of the game and to the computer records of its computer-player phase.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        Player[] gamePlayers = new Player[game.getPlayerCount()];

        for (int index = 0; index < gamePlayers.length; index++) {
            gamePlayers[index] = game.getPlayer(index);
        }

        this.setPlayers(gamePlayers);

        UnitPool pool = this.slotPool;

        if (pool != null) {
            Game scrGame = game.getSystem(Game.SYSTEM_KEY);

            pool.bindSprites(game.getPool(Sprite.KIND));
            pool.bindSpriteEffects(game.getPool(SpriteEffect.KIND));
            pool.bindOrders(game.getPool(OrderPool.Order.KIND));
            pool.bindComputerRecords((kind, poolIndex) -> getComputerRecord(scrGame, kind, poolIndex));
        }
    }

    /**
     * Sets the players of the game, the engine owners of the native owner BYTEs, on this system and its unit pool.
     *
     * @param players the players of the game by slot index, kept
     */
    public void setPlayers(@NotNull Player @NotNull [] players) {
        this.players = players;

        if (this.unitPool != null) {
            this.unitPool.setPlayers(players);
        }
    }

    /**
     * Sets the engine unit lifecycle of the game and the unit types of its content on the unit pool over its engine unit pool, which announces the
     * units it commits after this call with their content types ({@link UnitPool#setLifecycle}).
     *
     * @param lifecycle the unit lifecycle of the game
     * @param unitTypes the unit types of the game's content
     * @throws IllegalStateException if the engine unit pool of the game is not laid out yet
     */
    public void setLifecycle(org.fogofwarlabs.sc4j.engine.lifecycle.@NotNull UnitLifecycle lifecycle, @NotNull TypeRegistry<UnitType> unitTypes) {
        this.requireSlotPool().setLifecycle(lifecycle, unitTypes);
    }

    /**
     * Initializes the unit pool with its native capacity and the players of the game: in an engine game it establishes the native capacity of
     * the unit pool over the engine unit pool ({@link UnitPool#establishCapacity}), at most the slots of that pool; outside one it creates a unit
     * pool of its own.
     *
     * @param capacity the runtime unit capacity
     * @throws IllegalStateException    if unit storage is already initialized
     * @throws IllegalArgumentException if the capacity exceeds the slots of the engine unit pool
     */
    public void initializeUnitPool(int capacity) {
        if (this.unitPool != null) {
            throw Exceptions.newIllegalStateException("Native unit storage is already initialized.");
        }

        UnitPool pool = this.slotPool;

        if (pool != null) {
            pool.establishCapacity(capacity);
        } else {
            pool = new UnitPool(capacity);
        }

        this.unitPool = pool;

        pool.setPlayers(this.players);
    }

    /**
     * Creates the unit pool over the engine unit pool of the game before that pool exists ({@link UnitPoolLayout}).
     *
     * @param slotCapacity the unit slots of the engine unit pool
     * @param established  whether the slot capacity is the native capacity, which a setup's unit limit establishes; otherwise world
     *                     initialization establishes it ({@link #initializeUnitPool})
     * @return the created pool, not bound to its slots yet
     * @throws IllegalStateException if the unit pool of the game already exists
     */
    @NotNull UnitPool createSlotPool(int slotCapacity, boolean established) {
        if (this.slotPool != null || this.unitPool != null) {
            throw Exceptions.newIllegalStateException("Native unit storage is already initialized.");
        }

        UnitPool pool = new UnitPool(slotCapacity, slotCapacity);

        this.slotPool = pool;

        if (established) {
            this.unitPool = pool;
        }

        return pool;
    }

    /**
     * Returns the unit pool over the engine unit pool of the game.
     *
     * @return the unit pool, whose native capacity may not be established yet
     * @throws IllegalStateException if the engine unit pool of the game is not laid out yet
     */
    @NotNull UnitPool requireSlotPool() {
        UnitPool pool = this.slotPool;

        if (pool == null) {
            throw Exceptions.newIllegalStateException("The engine unit pool is not laid out yet.");
        }

        return pool;
    }

    /**
     * Creates the unit finder over the initialized unit pool and initializes its query bounds.
     *
     * @param units the unit type table that gives the query bounds
     * @throws IllegalStateException if unit storage is absent or the index is already initialized
     */
    public void initializeUnitSpatialIndex(@NotNull ScrUnitTypeView units) {
        if (this.unitPool == null || this.unitSpatialIndex != null) {
            throw Exceptions.newIllegalStateException("Native spatial initialization requires unit storage and an uninitialized index.");
        }

        this.unitSpatialIndex = new UnitSpatialIndex(this.unitPool, this.unitFinderSearchCounter);

        this.unitSpatialIndex.initializeQueryBounds(units);
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the unit finder is created, its query bounds, its sorted edges and its flying unit counts, then whether the unit pool is
     * initialized, its lists and the slot state, hashed fields ({@link Unit#computeStateHash}) and links of every slot, then whether the creation
     * inputs of the current phase are established and their state ({@link UnitCreationContext#computeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        this.contributeSpatialIndexHash(hash);
        this.contributeUnitPoolHash(hash);

        UnitCreationContext creationContext = this.unitCreationContext;

        hash.mixBoolean(creationContext != null);

        if (creationContext != null) {
            hash.mix(creationContext.computeStateHash(0));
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
     * @return {@code true}, as this part can write its state concurrently with other parts
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the unit finder is created and its state ({@link UnitSpatialIndex#writeSnapshot}), whether the unit pool is initialized
     * and its lists and creation tags ({@link UnitPool#writeSnapshot}), then whether the creation inputs of the current phase are established
     * and their values ({@link UnitCreationContext#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        UnitSpatialIndex spatialIndex = this.unitSpatialIndex;

        if (writer.writePresence(spatialIndex)) {
            spatialIndex.writeSnapshot(writer);
        }

        UnitPool pool = this.unitPool;

        if (writer.writePresence(pool)) {
            pool.writeSnapshot(writer);
        }

        UnitCreationContext creationContext = this.unitCreationContext;

        if (writer.writePresence(creationContext)) {
            creationContext.writeSnapshot(writer);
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
        UnitSpatialIndex spatialIndex = this.unitSpatialIndex;

        if (reader.readPresence(spatialIndex, "unit finder")) {
            spatialIndex.readSnapshot(reader);
        }

        UnitPool pool = this.unitPool;

        if (reader.readPresence(pool, "unit pool")) {
            pool.readSnapshot(reader);
        }

        this.unitCreationContext = reader.readBoolean() ? UnitCreationContext.readSnapshot(reader) : null;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the unit finder is created and its query markers and search counter value ({@link UnitSpatialIndex#writeLocalSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        UnitSpatialIndex spatialIndex = this.unitSpatialIndex;

        if (writer.writePresence(spatialIndex)) {
            spatialIndex.writeLocalSnapshot(writer);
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
        UnitSpatialIndex spatialIndex = this.unitSpatialIndex;

        if (reader.readPresence(spatialIndex, "unit finder")) {
            spatialIndex.readLocalSnapshot(reader);
        }
    }

    private void contributeSpatialIndexHash(@NotNull StateHash hash) {
        UnitSpatialIndex spatialIndex = this.unitSpatialIndex;

        hash.mixBoolean(spatialIndex != null);

        if (spatialIndex == null) {
            return;
        }

        hash.mixBoolean(spatialIndex.hasQueryBounds());
        hash.mix(spatialIndex.getMinimumQueryDimension(true));
        hash.mix(spatialIndex.getMinimumQueryDimension(false));
        hash.mix(spatialIndex.getCount());

        for (int edgeIndex = 0; edgeIndex < spatialIndex.getCount(); edgeIndex++) {
            hash.mix(spatialIndex.getUnitIndex(true, edgeIndex));
            hash.mix(spatialIndex.getCoordinate(true, edgeIndex));
            hash.mix(spatialIndex.getUnitIndex(false, edgeIndex));
            hash.mix(spatialIndex.getCoordinate(false, edgeIndex));
        }

        byte[] flyingCounts = spatialIndex.getFlyingUnitCounts();

        hash.mix(flyingCounts == null ? -1 : flyingCounts.length);

        if (flyingCounts != null) {
            for (byte count : flyingCounts) {
                hash.mix(Byte.toUnsignedInt(count));
            }
        }
    }

    private void contributeUnitPoolHash(@NotNull StateHash hash) {
        UnitPool pool = this.unitPool;

        hash.mixBoolean(pool != null);

        if (pool == null) {
            return;
        }

        hash.mix(pool.getCapacity());
        hash.mix(pool.getFirstFreeIndex());
        hash.mix(pool.getAllocatedCount());
        hash.mix(pool.getFirstCreatedIndex(false));
        hash.mix(pool.getFirstCreatedIndex(true));
        hash.mix(pool.getFirstDeadIndex());
        hash.mix(pool.getLastDeadIndex());
        hash.mix(pool.getLastCreatedIndex(false));
        hash.mix(pool.getLastCreatedIndex(true));

        for (int owner = 0; owner < PlayerTable.PLAYER_SLOTS; owner++) {
            hash.mix(pool.getFirstOwnerIndex(owner));
        }

        for (int poolIndex = 1; poolIndex <= pool.getCapacity(); poolIndex++) {
            Unit unit = pool.getUnit(poolIndex);

            hash.mix(pool.getGeneration(poolIndex));
            hash.mix(pool.getNextFreeIndex(poolIndex));
            hash.mix(pool.getPreviousOwnerIndex(poolIndex));
            hash.mix(pool.getNextOwnerIndex(poolIndex));
            hash.mix(pool.getCreationTag(poolIndex));
            hash.mix(pool.getPreviousCreatedIndex(poolIndex));
            hash.mix(pool.getNextCreatedIndex(poolIndex));
            hash.mixBoolean(pool.isAllocated(poolIndex));
            hash.mixLong(unit.computeStateHash(0));

            Sprite sprite = unit.getSpriteOrNull();
            Unit subunit = unit.getSubunit();

            hash.mixBoolean(sprite != null);
            hash.mix(subunit == null ? 0 : subunit.getIndex());

            Unit targetUnit = unit.getOrderTargetUnit();
            Unit parentUnit = unit.getParentUnit();
            Unit movementTargetUnit = unit.getMovementTargetUnit();
            OrderPool.Order firstOrder = unit.getFirstOrder();
            OrderPool.Order lastOrder = unit.getLastOrder();

            hash.mix(targetUnit == null ? 0 : targetUnit.getIndex());
            hash.mix(parentUnit == null ? 0 : parentUnit.getIndex());
            hash.mix(movementTargetUnit == null ? 0 : movementTargetUnit.getIndex());
            hash.mix(unit.getPathIndex());
            hash.mix(firstOrder == null ? -1 : firstOrder.getPoolIndex());
            hash.mix(lastOrder == null ? -1 : lastOrder.getPoolIndex());
        }
    }
}
