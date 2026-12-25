package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the object links of one kind of a unit pool ({@link UnitObjectLinks}) through the pool of the linked objects, once the unit pool is
 * bound to it ({@link UnitPool#bindSprites}, {@link UnitPool#bindSpriteEffects}, {@link UnitPool#bindOrders}): a link holds the entity index of
 * the object, {@link UnitObjectLinks#NONE} for none, and reads the object of that slot whether or not it is allocated.
 *
 * @param <E> the entity type of the linked objects
 */
final class LinkTargetPool<E extends Entity> {
    private final @NotNull EntityKind<E> kind;

    private @Nullable EntityPool<E> pool;

    /**
     * Creates a {@link LinkTargetPool} instance of a kind, not bound to its pool yet.
     *
     * @param kind the kind of the linked objects
     */
    LinkTargetPool(@NotNull EntityKind<E> kind) {
        this.kind = kind;

        this.pool = null;
    }

    /**
     * Binds the links to the pool of the linked objects.
     *
     * @param target the pool of the linked objects
     * @throws IllegalStateException if the links are bound to another pool
     */
    void bind(@NotNull EntityPool<E> target) {
        if (this.pool != null && this.pool != target) {
            throw Exceptions.newIllegalStateException("The unit links to {0} are bound to another pool.", this.kind);
        }

        this.pool = target;
    }

    /**
     * Finds the object a link names.
     *
     * @param index the entity index of the object, or {@link UnitObjectLinks#NONE}
     * @return the object of the slot, or {@code null} for {@link UnitObjectLinks#NONE}
     * @throws IllegalStateException if the index is not {@link UnitObjectLinks#NONE} and the links are not bound to a pool
     */
    @Nullable E find(int index) {
        return index == UnitObjectLinks.NONE ? null : this.requirePool().get(index);
    }

    /**
     * Returns the value of a link to an object.
     *
     * @param object the object, or {@code null} for none
     * @return the entity index of the object, or {@link UnitObjectLinks#NONE} for none
     * @throws IllegalStateException    if the object is not {@code null} and the links are not bound to a pool
     * @throws IllegalArgumentException if the object is not in the pool the links are bound to
     */
    int indexOf(@Nullable E object) {
        if (object == null) {
            return UnitObjectLinks.NONE;
        }

        if (!this.requirePool().contains(object)) {
            throw Exceptions.newIllegalArgumentException("The {0} {1} is not in the pool the unit links are bound to.", this.kind, object.getIndex());
        }

        return object.getIndex();
    }

    private @NotNull EntityPool<E> requirePool() {
        EntityPool<E> bound = this.pool;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The unit links to {0} are not bound to a pool.", this.kind);
        }

        return bound;
    }
}
