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
 * Lays out the engine sprite pool of each SC:R game ({@link Sprite#KIND}): its slots are the game's sprites, zero-based as the native sprite
 * table, each naming the view marks of the game's sprite system ({@link SpriteViewMarks}), and its slot policy keeps the native free list and
 * clears the row links of a committed sprite ({@link SpriteSlotPolicy}); the game declares the sprite columns ({@link SpritePool#getColumns()}).
 * The pool starts empty and grows only when asked: to the sprite limit when the game's sprite storage is created ({@link SpritePool}), and by the
 * entries the EUD emulation adds to the free list. The created allocator goes to the game's sprite system ({@link SpriteSystem#setSpriteAllocator}),
 * which binds the view marks to the pool and creates the sprite storage at once when the setup has its limits.
 */
public final class SpritePoolLayout implements PoolLayout<Sprite> {
    /**
     * The layout of the sprite pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull SpritePoolLayout INSTANCE = new SpritePoolLayout();

    private SpritePoolLayout() {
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
        return SpritePool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public @NotNull EntityFactory<? extends Sprite> createFactory(@NotNull SystemContext context) {
        SpriteViewMarks viewMarks = context.require(Game.SYSTEM_KEY).getSpriteSystem().getSpriteViewMarks();

        return index -> new Sprite(index, viewMarks);
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return new SpriteSlotPolicy();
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
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Sprite> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        SpriteSystem sprites = game.getSpriteSystem();
        int[] limits = game.getSetup().getLimits();

        sprites.setSpriteAllocator(allocator);

        if (limits != null) {
            sprites.initializeSpritePool(limits[GameSetup.SPRITE_LIMIT]);
        }
    }
}
