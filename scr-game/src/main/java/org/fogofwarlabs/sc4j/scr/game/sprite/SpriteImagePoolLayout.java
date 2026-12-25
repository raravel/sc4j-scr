package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the engine image pool of each SC:R game ({@link SpriteImage#KIND}): its slots are the game's images, zero-based as the native image
 * table, and its slot policy keeps the native free list ({@link ImageSlotPolicy}). The image storage of the game ({@link SpriteImagePool}) is
 * created with the pool's factory, because every image names it, and is bound to the created pool. The pool starts empty and grows only when
 * asked: to the image limit when the game's image storage is established, and by the entries the EUD emulation adds to the free list. When the
 * setup has its limits, the storage is established at once.
 */
public final class SpriteImagePoolLayout implements PoolLayout<SpriteImage> {
    /**
     * The layout of the image pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull SpriteImagePoolLayout INSTANCE = new SpriteImagePoolLayout();

    /**
     * Returns the sprite system of the game whose pool is laid out.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the sprite system
     * @throws IllegalStateException if the game has no SC:R game system
     */
    private static @NotNull SpriteSystem requireSpriteSystem(@NotNull SystemContext context) {
        return context.require(Game.SYSTEM_KEY).getSpriteSystem();
    }

    private SpriteImagePoolLayout() {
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
     * <p>
     * Creates the game's image storage, whose factory it returns.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     * @throws IllegalStateException if the game has no SC:R game system or its image storage already exists
     */
    @Override
    public @NotNull EntityFactory<? extends SpriteImage> createFactory(@NotNull SystemContext context) {
        return requireSpriteSystem(context).createImageStorage().createFactory();
    }

    /**
     * Creates the slot policy of the pool of one game.
     * <p>
     * Returns the policy of the image storage that {@link #createFactory} created, which the game calls first.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     * @throws IllegalStateException if the game has no SC:R game system or its image storage does not exist yet
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return requireSpriteSystem(context).requireImageStorage().getSlotPolicy();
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
     * @throws IllegalStateException if the game has no SC:R game system or its image storage does not exist yet
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<SpriteImage> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        SpriteSystem sprites = game.getSpriteSystem();
        int[] limits = game.getSetup().getLimits();

        sprites.requireImageStorage().bind(allocator);

        if (limits != null) {
            sprites.initializeImagePool(limits[GameSetup.IMAGE_LIMIT]);
        }
    }
}
