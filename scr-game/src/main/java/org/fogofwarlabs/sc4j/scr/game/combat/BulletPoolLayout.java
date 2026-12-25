package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyMotion;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the engine projectile pool of each SC:R game ({@link Projectile#KIND}): its slots are the game's bullets
 * ({@link ProjectilePhase.Bullet}), zero-based as the native bullet table, and its slot policy keeps the native bullet lists
 * ({@link BulletSlotPolicy}); it holds the flingy motion columns of the bullets ({@link FlingyMotion#COLUMNS}), which the game declares for
 * the kind. The pool starts empty and grows only when asked: to the bullet limit when the game's projectile storage is
 * created ({@link ProjectilePhase.Context}), and by the entries the EUD emulation adds to the free list. The created allocator goes to the
 * game ({@link Game#setBulletAllocator}).
 */
public final class BulletPoolLayout implements PoolLayout<Projectile> {
    /**
     * The layout of the projectile pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull BulletPoolLayout INSTANCE = new BulletPoolLayout();

    /**
     * The entity index of the first bullet: the native table index.
     */
    private static final int INDEX_BASE = 0;

    /**
     * Creates the allocator of a projectile storage outside an engine game: an empty pool of this layout's factory, policy and growth, with the
     * flingy motion columns.
     *
     * @return the created {@link EntityAllocator} instance
     */
    static @NotNull EntityAllocator<Projectile> createAllocator() {
        return new EntityAllocator<>(0, INDEX_BASE, ProjectilePhase.Bullet::new, new BulletSlotPolicy(), PoolGrowth.ON_REQUEST, FlingyMotion.COLUMNS);
    }

    private BulletPoolLayout() {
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
        return INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     */
    @Override
    public @NotNull EntityFactory<? extends Projectile> createFactory(@NotNull SystemContext context) {
        return ProjectilePhase.Bullet::new;
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return new BulletSlotPolicy();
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
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Projectile> allocator) {
        context.require(Game.SYSTEM_KEY).setBulletAllocator(allocator);
    }
}
