package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Orders the free bullet slots as the native bullet list does, in the links of the pool's free list, which also hold the active list of the
 * allocated bullets: each bullet has one previous and one next link, of the free list while it is free and of the active list while it is
 * allocated. Bullet indices are zero-based; a link is the slot position (index {@code + 1}), {@link SlotList#NONE} for no bullet.
 * <p>
 * Every list write is a raw link write: the free list has a head and no tail, a commit moves the head to the slot's next link, a
 * freed slot goes right after the head (or becomes the head of an empty list), and added slots replace the free list with the first added slot
 * as head and every further one inserted right after it. The size and the tail of the engine free list are not kept.
 * <p>
 * One instance serves one pool: it keeps the free list the pool gives it when it is initialized, through which the bullet lists read and write
 * their links ({@link ProjectilePhase.Context}).
 */
final class BulletSlotPolicy implements SlotPolicy {
    private @Nullable SlotList links;

    /**
     * Creates a {@link BulletSlotPolicy} instance for one pool, before the pool initializes it.
     */
    BulletSlotPolicy() {
        this.links = null;
    }

    /**
     * Returns the links of the pool this policy initialized: the free list, whose links of an allocated slot are its active-list links.
     *
     * @return the links
     * @throws IllegalStateException if no pool initialized this policy yet
     */
    @NotNull SlotList getLinks() {
        SlotList list = this.links;

        if (list == null) {
            throw Exceptions.newIllegalStateException("The bullet slot policy has no pool yet.");
        }

        return list;
    }


    /**
     * Links every slot of a new pool into the empty free list.
     *
     * @param freeSlots the empty free list
     * @param capacity  the pool capacity; the slots are {@code 1} up to it
     */
    @Override
    public void initialize(@NotNull SlotList freeSlots, int capacity) {
        this.links = freeSlots;

        freeSlots.setFirst(SlotList.NONE);
        freeSlots.setLast(SlotList.NONE);

        if (capacity > 0) {
            this.append(freeSlots, 1, capacity);
        }
    }

    /**
     * Unlinks the first free slot when an allocation commits it. By default the slot is removed from the list and its neighbors are linked.
     * <p>
     * The slot keeps its links until the active list links it.
     *
     * @param freeSlots the free list
     * @param index     the first free slot
     */
    @Override
    public void unlink(@NotNull SlotList freeSlots, int index) {
        int next = freeSlots.getNext(index);

        freeSlots.setFirst(next);

        if (next != SlotList.NONE) {
            freeSlots.setPrevious(next, SlotList.NONE);
        }
    }

    /**
     * Links a freed slot into the free list.
     * <p>
     * Links the slot right after the head, or as the head without links into an empty list.
     *
     * @param freeSlots the free list
     * @param index     the freed slot, not linked
     */
    @Override
    public void release(@NotNull SlotList freeSlots, int index) {
        int first = freeSlots.getFirst();

        if (first == SlotList.NONE) {
            freeSlots.setPrevious(index, SlotList.NONE);
            freeSlots.setNext(index, SlotList.NONE);
            freeSlots.setFirst(index);

            return;
        }

        int following = freeSlots.getNext(first);

        freeSlots.setPrevious(index, first);
        freeSlots.setNext(index, following);

        if (following != SlotList.NONE) {
            freeSlots.setPrevious(following, index);
        }

        freeSlots.setNext(first, index);
    }

    /**
     * Links the slots a growth of the pool adds into the free list ({@link org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth}). By default
     * they are linked after the last free slot, in ascending order.
     * <p>
     * Replaces the free list with the added slots: the first added slot becomes the head without links, and every further one is linked
     * right after the head, so the list runs from the first added slot to the last one in descending order. The slots of the previous free
     * list stay free and unlinked from the head.
     *
     * @param freeSlots  the free list
     * @param firstIndex the first added slot, the previous capacity plus one
     * @param lastIndex  the last added slot, the new capacity
     */
    @Override
    public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
        freeSlots.setPrevious(firstIndex, SlotList.NONE);
        freeSlots.setNext(firstIndex, SlotList.NONE);
        freeSlots.setFirst(firstIndex);

        for (int index = firstIndex + 1; index <= lastIndex; index++) {
            int following = freeSlots.getNext(firstIndex);

            freeSlots.setPrevious(index, firstIndex);
            freeSlots.setNext(index, following);

            if (following != SlotList.NONE) {
                freeSlots.setPrevious(following, index);
            }

            freeSlots.setNext(firstIndex, index);
        }
    }
}
