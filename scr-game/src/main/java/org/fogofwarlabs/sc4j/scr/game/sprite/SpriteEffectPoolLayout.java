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
 * Lays out an engine sprite effect pool of each SC:R game: its slots are sprite effects, zero-based as the native sprite effect table, and its slot
 * policy keeps the native free list and the active list in the pool's links ({@link SpriteEffectSlotPolicy}). The pool starts empty and grows once,
 * to its limit, when the game's sprite effect storage over it is created ({@link SpriteEffectPool}). The created allocator goes to the game's sprite
 * system, which creates the storage at once when the setup has its limits.
 * <p>
 * {@link #INSTANCE} lays out the sprite effects ({@link SpriteEffect#KIND}, {@link SpriteSystem#setSpriteEffectAllocator}, limit
 * {@link GameSetup#SPRITE_EFFECT_LIMIT}); {@link #SECONDARY} lays out the secondary sprite effects of the fog sprites, which follow the local
 * player's vision, in the game's local pool ({@link SpriteEffect#SECONDARY_KIND}, {@link SpriteSystem#setSecondarySpriteEffectAllocator},
 * limit {@link GameSetup#SECONDARY_SPRITE_EFFECT_LIMIT}).
 */
public final class SpriteEffectPoolLayout implements PoolLayout<SpriteEffect> {
    /**
     * The layout of the sprite effect pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull SpriteEffectPoolLayout INSTANCE = new SpriteEffectPoolLayout(false);
    /**
     * The layout of the local secondary sprite effect pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull SpriteEffectPoolLayout SECONDARY = new SpriteEffectPoolLayout(true);

    private final boolean secondary;

    private SpriteEffectPoolLayout(boolean secondary) {
        this.secondary = secondary;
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
        return SpriteEffectPool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     */
    @Override
    public @NotNull EntityFactory<? extends SpriteEffect> createFactory(@NotNull SystemContext context) {
        return SpriteEffect::new;
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return new SpriteEffectSlotPolicy();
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
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<SpriteEffect> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        SpriteSystem sprites = game.getSpriteSystem();
        int[] limits = game.getSetup().getLimits();

        if (this.secondary) {
            sprites.setSecondarySpriteEffectAllocator(allocator);

            if (limits != null) {
                sprites.initializeSecondarySpriteEffectPool(limits[GameSetup.SECONDARY_SPRITE_EFFECT_LIMIT]);
            }

            return;
        }

        sprites.setSpriteEffectAllocator(allocator);

        if (limits != null) {
            sprites.initializeSpriteEffectPool(limits[GameSetup.SPRITE_EFFECT_LIMIT]);
        }
    }
}
