package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Retains persistent sprite-effect slots and their intrusive free and active lists.
 * <p>
 * The sprite effects are the slots of an engine sprite effect pool ({@link SpriteEffectPoolLayout}): the game's sprite effect pool
 * ({@link SpriteEffect#KIND}), the game's local secondary sprite effect pool of the fog sprites ({@link SpriteEffect#SECONDARY_KIND}), or a pool of
 * its own outside an engine game. Its slot policy keeps the native free list in the pool's links ({@link SpriteEffectSlotPolicy});
 * the active list lives in the links of the allocated slots that have a sprite, with its ends kept here. An allocation commits the free head, and a
 * sprite effect without a sprite is freed through the allocator. The engine pool snapshots the slots and their links; the ends of the active list
 * and the sprites of the slots are the pool's snapshot side ({@link #writeSnapshot}).
 * <p>
 * The pool holds storage only; the game creates the startup sprite effect before the sprites of the map ({@code THG2}).
 */
public final class SpriteEffectPool {
    /**
     * The entity index of the first sprite effect: the native table index.
     */
    static final int INDEX_BASE = 0;

    /**
     * The life that allocation stores in a slot before sprite creation.
     */
    private static final int INITIAL_LIFE = 1;
    /**
     * The state snapshot value of a reference to no sprite effect ({@link #writeSpriteEffect}).
     */
    private static final int NO_SPRITE_EFFECT = -1;

    /**
     * Writes a reference to a sprite effect of a sprite effect pool as its pool index, {@code -1} for none.
     *
     * @param writer       the writer of the snapshot
     * @param spriteEffect the sprite effect, or {@code null} for none
     */
    static void writeSpriteEffect(@NotNull StateSnapshotWriter writer, @Nullable SpriteEffect spriteEffect) {
        writer.writeInt(spriteEffect == null ? NO_SPRITE_EFFECT : spriteEffect.getPoolIndex());
    }

    /**
     * Reads a reference written by {@link #writeSpriteEffect}: the sprite effect of the pool index in a sprite effect pool.
     *
     * @param reader        the reader of the snapshot
     * @param spriteEffects the sprite effect pool of the game, or {@code null} if the game has none
     * @return the sprite effect, or {@code null} if the reference names none
     * @throws IOException if the snapshot ends or the index names no sprite effect of the pool
     */
    static @Nullable SpriteEffect readSpriteEffect(@NotNull StateSnapshotReader reader, @Nullable SpriteEffectPool spriteEffects) throws IOException {
        int poolIndex = reader.readInt();

        if (poolIndex == NO_SPRITE_EFFECT) {
            return null;
        }

        if (spriteEffects == null || poolIndex < 0 || poolIndex >= spriteEffects.getCapacity()) {
            throw Exceptions.newIOException("The state snapshot names the sprite effect {0}, which the game does not have.", poolIndex);
        }

        return spriteEffects.getSpriteEffect(poolIndex);
    }

    private final @NotNull EntityAllocator<SpriteEffect> allocator;
    private final @NotNull EntityPool<SpriteEffect> pool;
    /**
     * The links of the free and the active list, by slot position (sprite effect index {@code + 1}).
     */
    private final @NotNull SlotList links;

    private int firstActiveIndex;
    private int lastActiveIndex;

    /**
     * Creates a {@link SpriteEffectPool} instance outside an engine game, over a pool of its own with the factory, policy and growth of
     * {@link SpriteEffectPoolLayout}.
     *
     * @param capacity the established positive runtime capacity
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public SpriteEffectPool(int capacity) {
        this(new EntityAllocator<>(0, INDEX_BASE, SpriteEffect::new, new SpriteEffectSlotPolicy(), PoolGrowth.ON_REQUEST, List.of()), capacity);
    }

    /**
     * Creates a {@link SpriteEffectPool} instance over an empty sprite effect pool of {@link SpriteEffectPoolLayout}, which grows to the capacity in
     * the native free-list insertion order: entry {@code 0} becomes head and tail of the free list, then every further entry is inserted right
     * after the head, so the traversal is {@code 0, capacity - 1, ..., 1} and the tail stays entry {@code 1}.
     *
     * @param allocator the allocator of the empty pool, for example one of the game's ({@link SpriteEffectPoolLayout})
     * @param capacity  the established positive runtime capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the pool is not empty or its policy is not the native sprite effect policy
     */
    SpriteEffectPool(@NotNull EntityAllocator<SpriteEffect> allocator, int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("The sprite effect capacity must be positive.");
        }

        EntityPool<SpriteEffect> effectPool = allocator.getPool();

        if (effectPool.getCapacity() != 0 || !(effectPool.getPolicy() instanceof SpriteEffectSlotPolicy slotPolicy)) {
            throw Exceptions.newIllegalStateException("The sprite effect storage needs an empty pool of the sprite effect layout.");
        }

        this.allocator = allocator;
        this.pool      = effectPool;
        this.links     = slotPolicy.getLinks();

        this.firstActiveIndex = -1;
        this.lastActiveIndex  = -1;

        allocator.grow(capacity);
    }

    /**
     * @return the configured storage capacity
     */
    public int getCapacity() {
        return this.pool.getCapacity();
    }

    /**
     * @param poolIndex the storage index
     * @return the retained storage object
     */
    public @NotNull SpriteEffect getSpriteEffect(int poolIndex) {
        return this.pool.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the preceding intrusive link, or {@code -1}
     */
    public int getPreviousIndex(int poolIndex) {
        return this.links.getPrevious(poolIndex + 1) - 1;
    }

    /**
     * @param poolIndex the storage index
     * @return the following intrusive link, or {@code -1}
     */
    public int getNextIndex(int poolIndex) {
        return this.links.getNext(poolIndex + 1) - 1;
    }

    /**
     * @param poolIndex the storage index
     * @return {@code true} if the slot is allocated, {@code false} otherwise
     */
    public boolean isAllocated(int poolIndex) {
        return this.pool.isAllocated(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return {@code true} if the slot belongs to the active list: it is allocated and has a sprite, {@code false} otherwise
     */
    public boolean isActive(int poolIndex) {
        return this.pool.isAllocated(poolIndex) && this.pool.get(poolIndex).getSpriteOrNull() != null;
    }

    /**
     * @return the free head index, or {@code -1}
     */
    public int getFirstFreeIndex() {
        return this.links.getFirst() - 1;
    }

    /**
     * @return the free tail index, or {@code -1}
     */
    public int getLastFreeIndex() {
        return this.links.getLast() - 1;
    }

    /**
     * @return the active head index, or {@code -1}
     */
    public int getFirstActiveIndex() {
        return this.firstActiveIndex;
    }

    /**
     * @return the active tail index, or {@code -1}
     */
    public int getLastActiveIndex() {
        return this.lastActiveIndex;
    }

    /**
     * @return the number of slots removed from the free list
     */
    public int getAllocatedCount() {
        return this.pool.getAllocatedCount();
    }


    /**
     * Zeroes every slot: every slot is free, without a sprite and in no list. It runs before a saved game's sprite effects are read into the slots,
     * as the sprite effect list reader clears the array, and before a restore rebuilds the secondary sprite effects
     * ({@link SpriteSystem#rebuildSecondarySpriteEffects}).
     */
    public void clear() {
        for (int poolIndex = 0; poolIndex < this.pool.getCapacity(); poolIndex++) {
            SpriteEffect spriteEffect = this.pool.get(poolIndex);

            spriteEffect.setSprite(null);
            spriteEffect.setLife(0);
        }

        this.allocator.clear();

        this.firstActiveIndex = -1;
        this.lastActiveIndex  = -1;
    }

    /**
     * Restores a saved sprite effect's fields into its slot.
     *
     * @param poolIndex the storage index
     * @param life      the life DWORD
     * @param sprite    the sprite, or {@code null}
     */
    public void restoreSavedSpriteEffect(int poolIndex, int life, @Nullable Sprite sprite) {
        SpriteEffect spriteEffect = this.pool.get(poolIndex);

        spriteEffect.setLife(life);
        spriteEffect.setSprite(sprite);
    }

    /**
     * Rebuilds both lists over the cleared slots ({@link #clear}), after a saved game's sprite effects were read into them or before a restore
     * allocates the secondary sprite effects again: the slots without a sprite form the free list and the slots with one the active list, each in
     * ascending slot order (the first slot head and tail, every later one appended after the tail); the saved links are not kept.
     */
    public void rebuildLists() {
        for (int poolIndex = 0; poolIndex < this.pool.getCapacity(); poolIndex++) {
            if (this.pool.get(poolIndex).getSpriteOrNull() == null) {
                this.allocator.restoreFree(poolIndex);

                continue;
            }

            int position = poolIndex + 1;
            int lastPosition = this.lastActiveIndex + 1;

            this.allocator.restoreAllocated(poolIndex);

            this.links.setPrevious(position, lastPosition);
            this.links.setNext(position, SlotList.NONE);

            if (lastPosition == SlotList.NONE) {
                this.firstActiveIndex = poolIndex;
            } else {
                this.links.setNext(lastPosition, position);
            }

            this.lastActiveIndex = poolIndex;
        }
    }

    /**
     * Removes the free head and stores life {@code 1} before sprite initialization.
     *
     * @return the allocated slot, or {@code null} when exhausted
     */
    public @Nullable SpriteEffect allocate() {
        return this.allocate(true);
    }

    /**
     * Removes the free head and, when asked, stores life {@code 1} before sprite initialization.
     *
     * @param initializeLife {@code true} to store life {@code 1} before sprite initialization, {@code false} to leave it to the caller
     * @return the allocated slot, or {@code null} when exhausted
     */
    public @Nullable SpriteEffect allocate(boolean initializeLife) {
        SpriteEffect spriteEffect = this.pool.getFirstFree();

        if (spriteEffect == null) {
            return null;
        }

        this.allocator.commit(spriteEffect);

        if (initializeLife) {
            spriteEffect.setLife(INITIAL_LIFE);
        }

        return spriteEffect;
    }

    /**
     * Stores the sprite result and links the slot after the head of the active list, or of the free list when sprite initialization failed; an empty
     * list takes the slot as its head and tail.
     *
     * @param spriteEffect the detached allocated storage
     * @param sprite       the sprite initialization result, or {@code null} on failure
     * @throws IllegalStateException if the sprite effect is not detached allocated storage of this pool
     */
    public void finishInitialization(@NotNull SpriteEffect spriteEffect, @Nullable Sprite sprite) {
        int poolIndex = spriteEffect.getPoolIndex();

        if (!this.pool.contains(spriteEffect) || !this.pool.isAllocated(poolIndex) || spriteEffect.getSpriteOrNull() != null) {
            throw Exceptions.newIllegalStateException("Sprite effect initialization requires detached allocated storage.");
        }

        if (sprite == null) {
            this.allocator.free(spriteEffect);

            return;
        }

        spriteEffect.setSprite(sprite);

        int position = poolIndex + 1;
        int firstPosition = this.firstActiveIndex + 1;
        int followingPosition = firstPosition == SlotList.NONE ? SlotList.NONE : this.links.getNext(firstPosition);

        this.links.setPrevious(position, firstPosition);
        this.links.setNext(position, followingPosition);

        if (firstPosition == SlotList.NONE) {
            this.firstActiveIndex = poolIndex;
        } else {
            this.links.setNext(firstPosition, position);
        }

        if (followingPosition == SlotList.NONE) {
            this.lastActiveIndex = poolIndex;
        } else {
            this.links.setPrevious(followingPosition, position);
        }
    }

    /**
     * Clears the expired sprite and transfers an active sprite effect after the free head.
     *
     * @param spriteEffect the active storage whose sprite has no remaining images
     * @throws IllegalStateException if the sprite effect is not active storage of this pool
     */
    public void recycle(@NotNull SpriteEffect spriteEffect) {
        int poolIndex = spriteEffect.getPoolIndex();

        if (!this.pool.contains(spriteEffect) || !this.isActive(poolIndex)) {
            throw Exceptions.newIllegalStateException("Sprite effect retirement requires active storage.");
        }

        int position = poolIndex + 1;
        int previousPosition = this.links.getPrevious(position);
        int followingPosition = this.links.getNext(position);

        if (this.firstActiveIndex == poolIndex) {
            this.firstActiveIndex = followingPosition - 1;
        }

        if (this.lastActiveIndex == poolIndex) {
            this.lastActiveIndex = previousPosition - 1;
        }

        if (previousPosition != SlotList.NONE) {
            this.links.setNext(previousPosition, followingPosition);
        }

        if (followingPosition != SlotList.NONE) {
            this.links.setPrevious(followingPosition, previousPosition);
        }

        this.links.setPrevious(position, SlotList.NONE);
        this.links.setNext(position, SlotList.NONE);

        spriteEffect.setSprite(null);

        this.allocator.free(spriteEffect);
    }

    /**
     * Writes the state of the pool that its slots do not hold: the ends of the active list and the sprite of every slot.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.firstActiveIndex);
        writer.writeInt(this.lastActiveIndex);

        int capacity = this.pool.getCapacity();

        writer.writeInt(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            SpritePool.writeSprite(writer, this.pool.get(poolIndex).getSpriteOrNull());
        }
    }

    /**
     * Reads the state written by {@link #writeSnapshot} into the pool, after its slots and the sprites were read. The snapshot fits the pool when
     * its capacity is the pool's and the ends of the active list and the sprites name entries the game has.
     *
     * @param reader  the reader of the snapshot
     * @param sprites the sprite pool of the game, or {@code null} if the game has none
     * @throws IOException if the snapshot ends early or does not fit the pool
     */
    void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable SpritePool sprites) throws IOException {
        int capacity = this.pool.getCapacity();
        int firstActive = reader.readInt();
        int lastActive = reader.readInt();

        if (firstActive < -1 || firstActive >= capacity || lastActive < -1 || lastActive >= capacity) {
            throw Exceptions.newIOException("The state snapshot gives the sprite effect active list the ends {0} and {1}, the pool has {2} slots.",
                                            firstActive, lastActive, capacity);
        }

        this.firstActiveIndex = firstActive;
        this.lastActiveIndex  = lastActive;

        reader.readLength(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            this.pool.get(poolIndex).setSprite(SpritePool.readSprite(reader, sprites));
        }
    }

    /**
     * Writes the whole pool, as the local section of a state snapshot holds a local pool: its slots and their links
     * ({@link EntityAllocator#writeSnapshot}), then its snapshot side ({@link #writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        this.allocator.writeSnapshot(writer);
        this.writeSnapshot(writer);
    }

    /**
     * Reads the pool that {@link #writeLocalSnapshot} wrote back, replacing its slots, their links and its snapshot side, after the
     * sprites were read.
     *
     * @param reader  the reader of the snapshot
     * @param sprites the sprite pool of the game, or {@code null} if the game has none
     * @throws IOException if the snapshot ends early or does not fit the pool
     */
    void readLocalSnapshot(@NotNull StateSnapshotReader reader, @Nullable SpritePool sprites) throws IOException {
        this.allocator.readSnapshot(reader);
        this.readSnapshot(reader, sprites);
    }
}
