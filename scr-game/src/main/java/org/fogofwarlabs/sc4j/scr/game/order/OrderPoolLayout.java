package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool.Order;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the engine order pool of each SC:R game ({@link Order#KIND}): its slots are the game's orders, zero-based as the native order table, and
 * its slot policy keeps the native free list and the unit queues in the pool's links ({@link OrderSlotPolicy}). The pool's factory creates the
 * order storage of the game ({@link OrderPool}), which is then bound to the created pool. The pool starts empty and grows on request: to the order
 * limit when the game's order storage is established ({@link Game#initializeOrderPool}), and by the entries the EUD emulation adds to the free
 * list. When the setup has its limits, the storage is established at once.
 */
public final class OrderPoolLayout implements PoolLayout<Order> {
    /**
     * The layout of the order pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull OrderPoolLayout INSTANCE = new OrderPoolLayout();

    private OrderPoolLayout() {
    }

    /**
     * Returns the index of the first slot's entity of the pool: the entity indices run from it up to it plus the capacity minus one.
     * <p>
     * The default returns {@code 1}: a one-based pool.
     *
     * @return {@code 0}
     */
    @Override
    public int getIndexBase() {
        return OrderPool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     * @throws IllegalStateException if the game has no SC:R game system or its order storage already exists
     */
    @Override
    public @NotNull EntityFactory<? extends Order> createFactory(@NotNull SystemContext context) {
        OrderPool storage = new OrderPool();

        context.require(Game.SYSTEM_KEY).setOrderStorage(storage);

        return storage.createFactory();
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     * @throws IllegalStateException if the game has no SC:R game system or no order storage yet
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return context.require(Game.SYSTEM_KEY).requireOrderStorage().getSlotPolicy();
    }

    /**
     * Creates how the pool of one game grows while the game runs, from the pool capacity of the setup or the definition. The growth may read the
     * state of a system of that game when the pool grows.
     * <p>
     * The default returns {@link PoolGrowth#FIXED}: the pool never grows.
     *
     * @param context the setup, the map and the systems of the new game
     * @return {@link PoolGrowth#ON_REQUEST}
     */
    @Override
    public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
        return PoolGrowth.ON_REQUEST;
    }

    /**
     * Called when the pool of one game is created, before any system is attached. The layout may hand the allocator to the part of its game that
     * restores or writes the slot state; the owner of the kind claims the same allocator
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#claimAllocator}).
     * <p>
     * The default does nothing.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     * @throws IllegalStateException if the game has no SC:R game system or no order storage
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Order> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        int[] limits = game.getSetup().getLimits();

        game.requireOrderStorage().bind(allocator);

        if (limits != null) {
            game.initializeOrderPool(limits[GameSetup.ORDER_LIMIT]);
        }
    }
}
