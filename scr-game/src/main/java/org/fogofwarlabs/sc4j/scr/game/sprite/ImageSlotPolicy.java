package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.jetbrains.annotations.NotNull;

/**
 * Orders the free image slots as the native image pool does, in the next links of the pool's free list. Image indices are zero-based; a link is
 * the slot position (index {@code + 1}), {@link SlotList#NONE} for no image.
 * <p>
 * The free list is singly linked with a head, written as natively: a commit moves the head to the slot's next link and clears that link; a freed
 * slot goes right after the head, or becomes the head of an empty list with its link unchanged; added slots replace the free list with the first
 * added slot as head, every further one inserted right after the head. The previous links, the tail and the size of the engine free list are not
 * kept.
 */
final class ImageSlotPolicy extends NativeFreeListPolicy {
    /**
     * Creates an {@link ImageSlotPolicy} instance for one pool, before the pool initializes it.
     */
    ImageSlotPolicy() {
    }

    /**
     * Unlinks the first free slot when an allocation commits it. By default the slot is removed from the list and its neighbors are linked.
     * <p>
     * Moves the head to the slot's next link and clears that link.
     *
     * @param freeSlots the free list
     * @param index     the first free slot
     */
    @Override
    public void unlink(@NotNull SlotList freeSlots, int index) {
        freeSlots.setFirst(freeSlots.getNext(index));
        freeSlots.setNext(index, SlotList.NONE);
    }

    /**
     * Links a freed slot into the free list.
     * <p>
     * Links the slot right after the head; into an empty list the slot becomes the head with its link unchanged.
     *
     * @param freeSlots the free list
     * @param index     the freed slot, not linked
     */
    @Override
    public void release(@NotNull SlotList freeSlots, int index) {
        int first = freeSlots.getFirst();

        if (first == SlotList.NONE) {
            freeSlots.setFirst(index);

            return;
        }

        freeSlots.setNext(index, freeSlots.getNext(first));
        freeSlots.setNext(first, index);
    }

    /**
     * Links the slots a growth of the pool adds into the free list ({@link PoolGrowth}). By default
     * they are linked after the last free slot, in ascending order.
     * <p>
     * Replaces the free list with the added slots: the first one becomes the head without a link, then every further one is inserted right after
     * the head, so the list runs from the first added slot, then from the last one down to the second. The slots of the previous free list stay
     * free and unlinked from the head.
     *
     * @param freeSlots  the free list
     * @param firstIndex the first added slot, the previous capacity plus one
     * @param lastIndex  the last added slot, the new capacity
     */
    @Override
    public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
        freeSlots.setNext(firstIndex, SlotList.NONE);
        freeSlots.setFirst(firstIndex);

        for (int index = firstIndex + 1; index <= lastIndex; index++) {
            freeSlots.setNext(index, freeSlots.getNext(firstIndex));
            freeSlots.setNext(firstIndex, index);
        }
    }
}
