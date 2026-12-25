package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Orders the free sprite effect slots as the native sprite effect list does, in the links of the pool's free list, which also hold the active list
 * of the sprite effects that have a sprite: each sprite effect has one previous and one next link, of the free list while it is free and of the
 * active list while it is active. Sprite effect indices are zero-based; a link is the slot position (index {@code + 1}), {@link SlotList#NONE} for
 * none.
 * <p>
 * The free list is doubly linked with a head and a tail: a commit removes the head, a freed slot goes right after the head (or becomes head and
 * tail of an empty list), and the slots of a new pool are linked with the first one as head and every further one inserted right after it, so the
 * list runs {@code 0, capacity - 1, ..., 1} with tail {@code 1}. The pool keeps the active list's ends itself ({@link SpriteEffectPool}).
 * <p>
 * One instance serves one pool: it keeps the free list the pool gives it when it is initialized, through which the sprite effect storage reads and
 * writes its links.
 */
final class SpriteEffectSlotPolicy implements SlotPolicy {
    private @Nullable SlotList links;

    /**
     * Creates a {@link SpriteEffectSlotPolicy} instance for one pool, before the pool initializes it.
     */
    SpriteEffectSlotPolicy() {
        this.links = null;
    }

    /**
     * Returns the links of the pool this policy initialized: the free list, whose links of an active slot are its active-list links.
     *
     * @return the links
     * @throws IllegalStateException if no pool initialized this policy yet
     */
    @NotNull SlotList getLinks() {
        SlotList list = this.links;

        if (list == null) {
            throw Exceptions.newIllegalStateException("The sprite effect slot policy has no pool yet.");
        }

        return list;
    }


    /**
     * Links every slot of a new pool into the empty free list.
     * <p>
     * Links the slots as {@link #append} links added slots.
     *
     * @param freeSlots the empty free list
     * @param capacity  the pool capacity; the slots are {@code 1} up to it
     */
    @Override
    public void initialize(@NotNull SlotList freeSlots, int capacity) {
        this.links = freeSlots;

        if (capacity > 0) {
            this.append(freeSlots, 1, capacity);
        }
    }

    /**
     * Links a freed slot into the free list.
     * <p>
     * Links the slot right after the head; into an empty list the slot becomes head and tail.
     *
     * @param freeSlots the free list
     * @param index     the freed slot, not linked
     */
    @Override
    public void release(@NotNull SlotList freeSlots, int index) {
        int first = freeSlots.getFirst();

        if (first == SlotList.NONE) {
            freeSlots.addFirst(index);
        } else {
            freeSlots.addAfter(first, index);
        }
    }

    /**
     * Links the slots a growth of the pool adds into the free list ({@link PoolGrowth}). By default
     * they are linked after the last free slot, in ascending order.
     * <p>
     * The first added slot goes in front of the free list, then every further one is inserted right after it; an empty list then runs from the
     * first added slot, then from the last one down to the second, which is the tail.
     *
     * @param freeSlots  the free list
     * @param firstIndex the first added slot, the previous capacity plus one
     * @param lastIndex  the last added slot, the new capacity
     */
    @Override
    public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
        freeSlots.addFirst(firstIndex);

        for (int index = firstIndex + 1; index <= lastIndex; index++) {
            freeSlots.addAfter(firstIndex, index);
        }
    }
}
