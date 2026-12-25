package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.GenerationTiming;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the native free list of one sprite or image pool in the links of the pool's free list: a new pool links its slots as a growth links the
 * slots it adds ({@link #append}), and every allocation advances the generation of its slot by one ({@link GenerationTiming#ON_INITIALIZE}), so
 * the generation tells apart the sprites or images that reuse a slot. The pool hashes and snapshots the generations with its other slot state.
 * <p>
 * One instance serves one pool: it keeps the free list the pool gives it when it is initialized, through which the pool's storage reads and
 * writes its links ({@link SpritePool}, {@link SpriteImagePool}).
 */
abstract class NativeFreeListPolicy implements SlotPolicy {
    private @Nullable SlotList links;

    /**
     * Creates a {@link NativeFreeListPolicy} instance for one pool, before the pool initializes it.
     */
    NativeFreeListPolicy() {
        this.links = null;
    }

    /**
     * Returns the free list of the pool this policy initialized.
     *
     * @return the free list
     * @throws IllegalStateException if no pool initialized this policy yet
     */
    final @NotNull SlotList getLinks() {
        SlotList list = this.links;

        if (list == null) {
            throw Exceptions.newIllegalStateException("The native slot policy has no pool yet.");
        }

        return list;
    }

    /**
     * @return when the pool advances the generation of a slot: {@link GenerationTiming#ON_INITIALIZE}
     */
    @Override
    public final @NotNull GenerationTiming getGenerationTiming() {
        return GenerationTiming.ON_INITIALIZE;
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
    public final void initialize(@NotNull SlotList freeSlots, int capacity) {
        this.links = freeSlots;

        freeSlots.setFirst(SlotList.NONE);
        freeSlots.setLast(SlotList.NONE);

        if (capacity > 0) {
            this.append(freeSlots, 1, capacity);
        }
    }
}
