package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

/**
 * Lays out a local engine pool of selection nodes of each SC:R game: the solid and dashed circles ({@link #CIRCLES},
 * {@link SpriteImage#SELECTION_CIRCLE_KIND}) or the health bars ({@link #HEALTH_BARS}, {@link SpriteImage#HEALTH_BAR_KIND}) of the game's
 * {@link SelectionImages}. Its slots are the nodes of the node storage, zero-based as the image table, and its slot policy keeps the native image
 * free list ({@link ImageSlotPolicy}). The node storage exists with the game's selection images, because every node names it; it is bound to the
 * created pool, which grows at once to the node capacity. The nodes follow the local player only, so the game registers the pools as local: the
 * state hash and the snapshot leave them out.
 */
public final class SelectionImagePoolLayout implements PoolLayout<SpriteImage> {
    /**
     * The layout of the circle node pool of every SC:R game: {@link SelectionImages#CIRCLE_CAPACITY} nodes; it keeps no state.
     */
    public static final @NotNull SelectionImagePoolLayout CIRCLES = new SelectionImagePoolLayout(SelectionImages::getCirclePool,
                                                                                                 SelectionImages.CIRCLE_CAPACITY);
    /**
     * The layout of the health bar node pool of every SC:R game: {@link SelectionImages#HEALTH_BAR_CAPACITY} nodes; it keeps no state.
     */
    public static final @NotNull SelectionImagePoolLayout HEALTH_BARS = new SelectionImagePoolLayout(SelectionImages::getHealthBarPool,
                                                                                                     SelectionImages.HEALTH_BAR_CAPACITY);

    private final @NotNull Function<@NotNull SelectionImages, @NotNull SpriteImagePool> storage;
    private final int capacity;

    private SelectionImagePoolLayout(@NotNull Function<@NotNull SelectionImages, @NotNull SpriteImagePool> storage, int capacity) {
        this.storage  = storage;
        this.capacity = capacity;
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
        return SpriteImagePool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public @NotNull EntityFactory<? extends SpriteImage> createFactory(@NotNull SystemContext context) {
        return this.requireStorage(context).createFactory();
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return this.requireStorage(context).getSlotPolicy();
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
     * restores or writes the slot state; the owner of the kind claims the same allocator ({@link org.fogofwarlabs.sc4j.engine.game.Game#claimAllocator}).
     * <p>
     * The default does nothing.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     * @throws IllegalStateException if the game has no SC:R game system or its node storage is already bound
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<SpriteImage> allocator) {
        SpriteImagePool nodes = this.requireStorage(context);

        nodes.bind(allocator);
        nodes.establishCapacity(this.capacity);
    }

    /**
     * Returns the node storage of the game whose pool is laid out.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the node storage of the game's selection images
     * @throws IllegalStateException if the game has no SC:R game system
     */
    private @NotNull SpriteImagePool requireStorage(@NotNull SystemContext context) {
        return this.storage.apply(context.require(Game.SYSTEM_KEY).getSelectionImages());
    }
}
