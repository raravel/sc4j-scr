package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Orders the free order slots as the native order pool does, in the links of the pool's free list, which also hold the order queues of the units:
 * each order has one previous and one next link, of the free list while it is free and of its unit's queue while it is queued. Order indices are
 * zero-based; a link is the slot position (index {@code + 1}), {@link SlotList#NONE} for none.
 * <p>
 * The free list is doubly linked with a head and a tail, written as natively: a commit makes the slot's next link the head, takes the tail back to
 * the slot's previous link when the slot was the tail, and clears the slot's links; a freed slot goes right after the head, or becomes head and tail
 * of an empty list; added slots replace the free list with the first added slot as head and tail, every further one inserted right after the head,
 * so the list runs from the first added slot to the last one in descending order, with the second added slot as tail. The slots of a replaced free
 * list keep their links and stay free outside the list. The size of the engine free list is not kept.
 * <p>
 * One instance serves one pool: it keeps the free list the pool gives it when it is initialized, through which the order storage reads and writes
 * its links ({@link OrderPool}).
 */
final class OrderSlotPolicy implements SlotPolicy {
    /**
     * Inserts a slot right after the head of the nonempty free list; it becomes the tail when the head was the only member.
     *
     * @param freeSlots the free list
     * @param head      the head of the free list
     * @param index     the inserted slot
     */
    private static void insertAfterHead(@NotNull SlotList freeSlots, int head, int index) {
        int next = freeSlots.getNext(head);

        freeSlots.setPrevious(index, head);
        freeSlots.setNext(index, next);

        if (next == SlotList.NONE) {
            freeSlots.setLast(index);
        } else {
            freeSlots.setPrevious(next, index);
        }

        freeSlots.setNext(head, index);
    }

    private @Nullable SlotList links;

    /**
     * Creates an {@link OrderSlotPolicy} instance for one pool, before the pool initializes it.
     */
    OrderSlotPolicy() {
        this.links = null;
    }

    /**
     * Returns the links of the pool this policy initialized: the free list, whose links of a queued order are its queue links.
     *
     * @return the links
     * @throws IllegalStateException if no pool initialized this policy yet
     */
    @NotNull SlotList getLinks() {
        SlotList list = this.links;

        if (list == null) {
            throw Exceptions.newIllegalStateException("The order slot policy has no pool yet.");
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
     * Makes the slot's next link the head, takes the tail back to the slot's previous link when the slot was the tail, and clears the slot's
     * links.
     *
     * @param freeSlots the free list
     * @param index     the first free slot
     */
    @Override
    public void unlink(@NotNull SlotList freeSlots, int index) {
        int previous = freeSlots.getPrevious(index);
        int next = freeSlots.getNext(index);

        freeSlots.setFirst(next);

        if (freeSlots.getLast() == index) {
            freeSlots.setLast(previous);
        }

        if (previous != SlotList.NONE) {
            freeSlots.setNext(previous, next);
        }

        if (next != SlotList.NONE) {
            freeSlots.setPrevious(next, previous);
        }

        freeSlots.setPrevious(index, SlotList.NONE);
        freeSlots.setNext(index, SlotList.NONE);
    }

    /**
     * Links a freed slot into the free list.
     * <p>
     * Links the slot right after the head, or as head and tail without links into an empty list.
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
            freeSlots.setLast(index);

            return;
        }

        insertAfterHead(freeSlots, first, index);
    }

    /**
     * Links the slots a growth of the pool adds into the free list ({@link PoolGrowth}). By default
     * they are linked after the last free slot, in ascending order.
     * <p>
     * Replaces the free list with the added slots: the first added slot becomes head and tail without links, and every further one is linked
     * right after the head, so the list runs from the first added slot to the last one in descending order, with the second added slot as tail.
     * The slots of the previous free list keep their links and stay free outside the list.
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
        freeSlots.setLast(firstIndex);

        for (int index = firstIndex + 1; index <= lastIndex; index++) {
            insertAfterHead(freeSlots, firstIndex, index);
        }
    }
}
