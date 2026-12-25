package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the engine unit pool of each SC:R game ({@link org.fogofwarlabs.sc4j.engine.entity.Unit#KIND}): its slots are the SC:R units of the
 * game's {@link UnitPool}, whose slot policy keeps the native free list that EUD writes steer, so the engine pool is the only unit store.
 * <p>
 * The layout asks the game's unit system for the pool ({@link UnitSystem#createSlotPool}): a setup with pool limits gives the pool the unit limit as
 * its capacity, established at once; a setup without limits gives it {@link UnitPool#MAXIMUM_CAPACITY} slots, and the native capacity is established
 * later ({@link UnitSystem#initializeUnitPool}). The engine pool has these slots ({@link GameSetup#createEngineSetup()}) and the scratch slot of
 * the stand-in unit ({@link UnitPool#acquireScratch()}). The created allocator is bound to the pool ({@link UnitPool#bind}).
 */
public final class UnitPoolLayout implements PoolLayout<org.fogofwarlabs.sc4j.engine.entity.Unit> {
    /**
     * The layout of the unit pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull UnitPoolLayout INSTANCE = new UnitPoolLayout();

    private static @NotNull UnitSystem requireUnitSystem(@NotNull SystemContext context) {
        return context.require(Game.SYSTEM_KEY).getUnitSystem();
    }

    private UnitPoolLayout() {
    }

    /**
     * Creates the entity factory of the pool of one game.
     * <p>
     * Creates the unit pool of the game with the capacity of the setup's unit limit, or {@link UnitPool#MAXIMUM_CAPACITY} slots without
     * limits, and returns its factory.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     * @throws IllegalStateException if the game has no SC:R game system or its unit pool already exists
     */
    @Override
    public @NotNull EntityFactory<? extends org.fogofwarlabs.sc4j.engine.entity.Unit> createFactory(@NotNull SystemContext context) {
        Game game = context.require(Game.SYSTEM_KEY);
        int[] limits = game.getSetup().getLimits();
        int slotCapacity = limits != null ? limits[GameSetup.UNIT_LIMIT] : UnitPool.MAXIMUM_CAPACITY;

        return game.getUnitSystem().createSlotPool(slotCapacity, limits != null).createFactory();
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     * @throws IllegalStateException if the game's unit pool does not exist yet
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return requireUnitSystem(context).requireSlotPool().getSlotPolicy();
    }


    /**
     * Called when the pool of one game is created, before any system is attached. The layout may hand the allocator to the part of its game that
     * restores or writes the slot state; the owner of the kind claims the same allocator ({@link org.fogofwarlabs.sc4j.engine.game.Game#claimAllocator}).
     * <p>
     * Binds the allocator to the unit pool of the game ({@link UnitPool#bind}).
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     * @throws IllegalStateException if the game's unit pool does not exist yet or is already bound
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<org.fogofwarlabs.sc4j.engine.entity.Unit> allocator) {
        requireUnitSystem(context).requireSlotPool().bind(allocator);
    }
}
