package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordPools;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Commits unit pool slots, sets free slot generations, and creates and binds unit pools to the sprites, sprite effects, orders and computer
 * records of a game.
 */
public final class UnitPoolScenario {
    /**
     * The largest five-bit generation.
     */
    private static final int MAXIMUM_GENERATION = 31;

    /**
     * Commits the first available slot using the construction lifecycle.
     *
     * @param pool the unit pool
     * @return the committed pool slot, or {@code 0} if the pool is full
     */
    public static int allocate(@NotNull UnitPool pool) {
        int poolIndex = pool.getFirstFreeIndex();

        if (poolIndex == 0) {
            return 0;
        }

        Unit unit = pool.getUnit(poolIndex);

        pool.advanceGeneration(unit);
        pool.commitInitializedUnit(unit);

        return poolIndex;
    }

    /**
     * Commits the initialized units of the pool slots {@code 1} through a last slot in slot order.
     *
     * @param pool          the unit pool
     * @param lastPoolIndex the last committed pool slot
     */
    public static void commitInitializedUnits(@NotNull UnitPool pool, int lastPoolIndex) {
        for (int poolIndex = 1; poolIndex <= lastPoolIndex; poolIndex++) {
            pool.commitInitializedUnit(pool.getUnit(poolIndex));
        }
    }

    /**
     * Sets a free slot's generation through the pool lifecycle used by construction.
     *
     * @param pool       the unit pool
     * @param poolIndex  the free pool slot
     * @param generation the five-bit generation
     * @throws IllegalArgumentException if the generation is not a five-bit value or the slot is allocated
     * @throws IllegalStateException    if the slot is absent from the free list
     */
    public static void setFreeGeneration(@NotNull UnitPool pool, int poolIndex, int generation) {
        if (generation < 0 || generation > MAXIMUM_GENERATION || pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalArgumentException("Generation fixture requires a free slot and a five-bit value.");
        }

        int[] heldIndices = new int[pool.getCapacity()];
        int heldCount = 0;

        while (pool.getFirstFreeIndex() != poolIndex) {
            int firstIndex = pool.getFirstFreeIndex();

            if (firstIndex == 0) {
                throw Exceptions.newIllegalStateException("The fixture slot is absent from the free list.");
            }

            Unit first = pool.getUnit(firstIndex);

            // These advances and the one in allocate wrap the generation of the held slot back to its value.
            for (int advance = 0; advance < MAXIMUM_GENERATION; advance++) {
                pool.advanceGeneration(first);
            }

            heldIndices[heldCount++] = allocate(pool);
        }

        Unit unit = pool.getUnit(poolIndex);

        while (pool.getGeneration(poolIndex) != generation) {
            pool.advanceGeneration(unit);
        }

        for (int heldIndex = 0; heldIndex < heldCount; heldIndex++) {
            pool.recycleFinalized(heldIndices[heldIndex]);
        }
    }


    /**
     * Creates a {@link Unit} instance, as {@link UnitTestUtils#createUnit(int)} does, in the last slot of a pool from {@link #createPool}.
     *
     * @param game  the game whose sprites, sprite effects and orders the unit names
     * @param index the positive pool slot of the unit
     * @return the created {@link Unit} instance
     * @throws IllegalArgumentException if the index is less than {@code 1} or past the largest unit pool capacity
     */
    public static @NotNull Unit createUnit(@NotNull Game game, int index) {
        if (index < 1) {
            throw Exceptions.newIllegalArgumentException("Unit pool index must be positive: {0}", index);
        }

        return createPool(game, index).getUnit(index);
    }

    /**
     * Creates a {@link UnitPool} instance outside the game's unit pool with its sprite, sprite effect and order links bound to the pools of the
     * game.
     *
     * @param game     the game whose sprites, sprite effects and orders the units of the pool name
     * @param capacity the capacity of the pool
     * @return the created {@link UnitPool} instance
     * @throws IllegalArgumentException if the capacity is negative or past the largest unit pool capacity
     */
    public static @NotNull UnitPool createPool(@NotNull Game game, int capacity) {
        UnitPool pool = new UnitPool(capacity);

        pool.bindSprites(game.getEngineGame().getPool(Sprite.KIND));
        pool.bindSpriteEffects(game.getEngineGame().getPool(SpriteEffect.KIND));
        pool.bindOrders(game.getEngineGame().getPool(OrderPool.Order.KIND));

        return pool;
    }

    /**
     * Binds the sprite links of a unit pool to the sprite pool of a game.
     *
     * @param units the unit pool
     * @param game  the game whose sprites the units name
     * @throws IllegalStateException if the sprite links of the unit pool are bound to another pool
     */
    public static void bindSprites(@NotNull UnitPool units, @NotNull Game game) {
        units.bindSprites(game.getEngineGame().getPool(Sprite.KIND));
    }

    /**
     * Binds the order links of a unit pool to the order pool of a game.
     *
     * @param units the unit pool
     * @param game  the game whose orders the units queue
     * @throws IllegalStateException if the order links of the unit pool are bound to another pool
     */
    public static void bindOrders(@NotNull UnitPool units, @NotNull Game game) {
        units.bindOrders(game.getEngineGame().getPool(OrderPool.Order.KIND));
    }

    /**
     * Binds the computer records of a unit pool to record pools.
     *
     * @param units the unit pool
     * @param pools the record pools the units take their records from
     * @throws IllegalStateException if the computer records of the unit pool are bound to other record pools
     */
    public static void bindComputerRecords(@NotNull UnitPool units, @NotNull ComputerUnitRecordPools pools) {
        units.bindComputerRecords(pools);
    }


    private UnitPoolScenario() {
    }
}
