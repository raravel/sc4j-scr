package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualColumns;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrImages;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptRunner;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the images of one image pool with their native free-list order and recycling.
 * <p>
 * The images are the slots of an engine image pool: the game's image pool ({@link SpriteImage#KIND}, {@link SpriteImagePoolLayout}), one of the
 * game's local pools of the selection circles and health bars ({@link SpriteImage#SELECTION_CIRCLE_KIND}, {@link SpriteImage#HEALTH_BAR_KIND},
 * {@link SelectionImagePoolLayout}), or a pool of its own outside an engine game. Its slot policy keeps the native free list in the
 * pool's links ({@link ImageSlotPolicy}); an allocation commits the free head, a recycled image is freed through the allocator, and the EUD
 * emulation's free-list commit grows the pool ({@link #expandFreeList}). The pool is created before its slots, because its images name it: it is
 * bound to the allocator of its slots ({@link #bind}) and then grows to its capacity ({@link #establishCapacity}). Every slot a growth adds starts
 * with a cleared script state.
 * <p>
 * The visual type and the iscript state of the images are the engine {@link VisualState} of the pool ({@link #getVisualState()}), over the visual
 * columns of the image kind ({@link #getVisualColumns()}): one call stack entry, kept on reallocation ({@link ColumnReset#KEEP}), as a native
 * image slot keeps its values until it is initialized. The game declares the columns for its image kinds; a pool outside an engine game is
 * created with their keys ({@link VisualColumns#getKeys()}). The visual types are the {@code images.dat} entries in their native order
 * ({@link ScrImages}), the same frozen registry for every pool, inside an engine game or not, because a game without game data has no image
 * content. The game's iscript interpreter ({@link IscriptRunner}) runs the state raw, with WORD offsets of {@code iscript.bin} as positions; the
 * state has no animation library.
 * <p>
 * Every allocation advances the generation of its slot ({@link #getGeneration(int)}), which tells apart the images that reuse a slot. No
 * simulation rule reads the generations; the SC:R state hash and saved games leave them out, the engine pool hashes and snapshots them.
 * <p>
 * The engine pool snapshots the slots with their columns; the pool writes the references the images do not write, their sprites and graphics,
 * itself ({@link #writeSnapshot}); the sprite system calls it after every pool.
 * <p>
 * The caller supplies the capacity. The pool holds image storage only; it does not create graphics tables, sprites or the viewport.
 */
public final class SpriteImagePool {
    /**
     * The entity index of the first image: the native table index.
     */
    static final int INDEX_BASE = 0;
    /**
     * The state snapshot value of a reference to no image ({@link #writeImage}).
     */
    static final int NO_IMAGE = -1;

    /**
     * The visual columns of the image kind: one call stack entry, the return address, kept when a slot is allocated again.
     */
    private static final @NotNull VisualColumns VISUAL_COLUMNS = new VisualColumns(IscriptRunner.CALL_STACK_CAPACITY, ColumnReset.KEEP);
    /**
     * The name of the visual type registry of the visual state.
     */
    private static final @NotNull String VISUAL_TYPE_REGISTRY_NAME = "images";
    /**
     * The visual types of the visual state: the {@code images.dat} entries in their native order, so the registry index of a type is its entry.
     */
    private static final @NotNull TypeRegistry<VisualType> VISUAL_TYPES = TypeRegistry.of(VISUAL_TYPE_REGISTRY_NAME, ScrImages.getTypes());

    /**
     * The slots of a pool on its engine allocator: the allocator, the read view of its pool and its free list.
     */
    private static final class Slots {
        private final @NotNull EntityAllocator<SpriteImage> allocator;
        private final @NotNull EntityPool<SpriteImage> pool;
        /**
         * The free list of the pool, by slot position (image index {@code + 1}).
         */
        private final @NotNull SlotList freeSlots;

        /**
         * Creates a {@link Slots} instance over an allocator.
         *
         * @param allocator the allocator of the pool
         * @param freeSlots the free list of the pool, kept by the pool's slot policy
         */
        private Slots(@NotNull EntityAllocator<SpriteImage> allocator, @NotNull SlotList freeSlots) {
            this.allocator = allocator;
            this.pool      = allocator.getPool();
            this.freeSlots = freeSlots;
        }
    }

    /**
     * Returns the visual columns of the image kind, which a game declares for its image kinds.
     *
     * @return the visual columns
     */
    public static @NotNull VisualColumns getVisualColumns() {
        return VISUAL_COLUMNS;
    }

    /**
     * Writes a reference to an image of an image pool as its pool index, {@code -1} for none.
     *
     * @param writer the writer of the snapshot
     * @param image  the image, or {@code null} for none
     */
    static void writeImage(@NotNull StateSnapshotWriter writer, @Nullable SpriteImage image) {
        writer.writeInt(image == null ? NO_IMAGE : image.getIndex());
    }

    /**
     * Reads a reference written by {@link #writeImage}: the image of the pool index in an image pool.
     *
     * @param reader the reader of the snapshot
     * @param images the image pool of the game, or {@code null} if the game has none
     * @return the image, or {@code null} if the reference names none
     * @throws IOException if the snapshot ends or the index names no image of the pool
     */
    static @Nullable SpriteImage readImage(@NotNull StateSnapshotReader reader, @Nullable SpriteImagePool images) throws IOException {
        int poolIndex = reader.readInt();

        if (poolIndex == NO_IMAGE) {
            return null;
        }

        if (images == null || poolIndex < 0 || poolIndex >= images.getCapacity()) {
            throw Exceptions.newIOException("The state snapshot names the image {0}, which the game does not have.", poolIndex);
        }

        return images.getImage(poolIndex);
    }

    /**
     * Loads the frames of an image whose snapshot says it has graphics: the frames of its {@code images.dat} ID.
     *
     * @param gameData    the game data, or {@code null} for a game without game data
     * @param imageTypeId the {@code images.dat} ID of the image
     * @return the frames
     * @throws IOException if the game has no game data or the frames cannot be loaded
     */
    private static @NotNull GrpFile loadGraphics(@Nullable GameData gameData, int imageTypeId) throws IOException {
        if (gameData == null) {
            throw Exceptions.newIOException("The state snapshot holds the graphics of the image type {0}, which the game has no game data for.",
                                            imageTypeId);
        }

        return gameData.getGrpFile(imageTypeId);
    }

    private final @NotNull ImageSlotPolicy slotPolicy;

    private @Nullable Slots slots;
    private @Nullable VisualState visualState;

    /**
     * Creates a {@link SpriteImagePool} instance outside an engine game, over a pool of its own, with zeroed image storage.
     * <p>
     * The free list runs {@code 0, capacity - 1, ..., 1} ({@link #establishCapacity}).
     *
     * @param capacity the capacity, positive
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public SpriteImagePool(int capacity) {
        this();

        this.bind(new EntityAllocator<>(0, INDEX_BASE, this.createFactory(), this.slotPolicy, PoolGrowth.ON_REQUEST, VISUAL_COLUMNS.getKeys()));
        this.establishCapacity(capacity);
    }

    /**
     * Creates a {@link SpriteImagePool} instance for an engine image pool that does not exist yet: the pool's factory ({@link #createFactory()})
     * and slot policy ({@link #getSlotPolicy()}) create its slots, then the pool is bound to its allocator ({@link #bind}).
     */
    SpriteImagePool() {
        this.slotPolicy = new ImageSlotPolicy();

        this.slots       = null;
        this.visualState = null;
    }

    /**
     * Returns the visual type and the iscript state of every slot: the visual state of the pool.
     *
     * @return the visual state
     * @throws IllegalStateException if the pool is not bound to its slots yet
     */
    public @NotNull VisualState getVisualState() {
        VisualState state = this.visualState;

        if (state == null) {
            throw Exceptions.newIllegalStateException("The image pool is not bound to its slots yet.");
        }

        return state;
    }

    /**
     * @return the pool capacity, including the entries {@link #expandFreeList(int)} appended
     */
    public int getCapacity() {
        return this.requireSlots().pool.getCapacity();
    }

    /**
     * @return the allocated slot count
     */
    public int getAllocatedCount() {
        return this.requireSlots().pool.getAllocatedCount();
    }

    /**
     * @return the next allocation index, or {@code -1} when exhausted
     */
    public int getFirstFreeIndex() {
        return this.requireSlots().freeSlots.getFirst() - 1;
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the image of the slot, free or allocated; a recycled image keeps its fields except its graphics
     */
    public @NotNull SpriteImage getImage(int poolIndex) {
        return this.requireSlots().pool.get(poolIndex);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return {@code true} if the slot is allocated, {@code false} otherwise
     */
    public boolean isAllocated(int poolIndex) {
        return this.requireSlots().pool.isAllocated(poolIndex);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the number of allocations of the slot, {@code 0} if the slot was never allocated or holds a saved game's image
     */
    public int getGeneration(int poolIndex) {
        return this.requireSlots().pool.getGeneration(poolIndex);
    }

    /**
     * Sets the number of allocations of a slot, for a restore; the free list and the slot's image stay as they are.
     *
     * @param poolIndex  the zero-based storage index
     * @param generation the number of allocations
     */
    public void setGeneration(int poolIndex, int generation) {
        this.requireSlots().allocator.setGeneration(poolIndex, generation);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the following free index, or {@code -1} at the end
     */
    public int getNextFreeIndex(int poolIndex) {
        return this.requireSlots().freeSlots.getNext(poolIndex + 1) - 1;
    }

    /**
     * @return the native slot policy of this pool, which keeps the free list of the pool it initializes
     */
    @NotNull SlotPolicy getSlotPolicy() {
        return this.slotPolicy;
    }


    /**
     * Replaces the free list with {@code count + 1} fresh zeroed entries appended to the pool, as the EUD emulation's free-list commit does when a
     * map writes the classic free-list head: the pool grows by these entries, the first one becomes the head, then each further entry is inserted
     * after the head, giving {@code new[0], new[count], ..., new[1]} ({@link ImageSlotPolicy#append}). The entries free before leave the free
     * list; allocated entries return to the new list when freed.
     *
     * @param count the length of the classic chain the map built
     * @return the pool index of {@code new[0]}
     */
    public int expandFreeList(int count) {
        Slots bound = this.requireSlots();
        int first = bound.pool.getCapacity();

        this.grow(bound, first + count + 1);

        return first;
    }

    /**
     * Zeroes every slot: no slot is allocated and the free list is empty until {@link #rebuildFreeList}. It runs before a saved game's images are
     * read into the slots, as the image pool reader clears the whole array first, and before a restore rebuilds the selection nodes
     * ({@link SelectionImages#rebuildNodes}).
     */
    public void clear() {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            bound.pool.get(poolIndex).clearStorage();
        }

        bound.allocator.clear();
    }

    /**
     * Marks a slot that a saved game's image was read into as allocated.
     *
     * @param poolIndex the zero-based storage index
     * @throws IllegalStateException if the slot is already allocated
     */
    public void markLoaded(int poolIndex) {
        Slots bound = this.requireSlots();

        if (bound.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("The saved image slot {0} is loaded twice.", poolIndex);
        }

        bound.allocator.restoreAllocated(poolIndex);
    }

    /**
     * Links the slots without graphics into the free list, as the image pool reader does after a saved game's images were read and a restore does
     * after it cleared the selection node pools: the first such slot is the head, and every later one is linked after the one before it, so the
     * free list runs in ascending slot order.
     */
    public void rebuildFreeList() {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();
        int lastFree = SlotList.NONE;

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            if (bound.pool.get(poolIndex).hasGraphics()) {
                continue;
            }

            int slot = poolIndex + 1;

            if (lastFree == SlotList.NONE) {
                bound.freeSlots.setFirst(slot);
            } else {
                bound.freeSlots.setNext(lastFree, slot);
            }

            lastFree = slot;
        }
    }

    /**
     * Allocates the free head ({@link ImageSlotPolicy#unlink}). The caller initializes the image.
     *
     * @return the image of the slot, with the fields of its last use except its graphics, or {@code null} when no slot is free
     */
    public @Nullable SpriteImage allocate() {
        return this.requireSlots().allocator.allocate();
    }

    /**
     * Frees an image that is already unlinked from its sprite's image list: clears its graphics and links its slot right after the free head
     * ({@link ImageSlotPolicy#release}).
     * <p>
     * The free head stays. The other image fields and the sprite's main image stay as they are; a later allocation reuses this object.
     *
     * @param image the image already unlinked from its sprite's image list
     * @throws IllegalStateException if the image is not an allocated image of this pool
     */
    public void recycle(@NotNull SpriteImage image) {
        Slots bound = this.requireSlots();

        if (!bound.pool.contains(image) || !bound.pool.isAllocated(image.getIndex())) {
            throw Exceptions.newIllegalStateException("The image is not allocated in this native pool.");
        }

        image.setGraphics(null);

        bound.allocator.free(image);
    }

    /**
     * Writes the references of every slot that the slot's image does not write itself: whether it has graphics and its sprite. The graphics are
     * the frames of the image's {@code images.dat} ID, which a read loads again.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();

        writer.writeInt(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            SpriteImage image = bound.pool.get(poolIndex);

            writer.writePresence(image.getGraphics());
            SpritePool.writeSprite(writer, image.getSprite());
        }
    }

    /**
     * Reads the references written by {@link #writeSnapshot} into the slots, after the slots and the sprites were read. An image that has
     * graphics keeps the graphics it holds, which are the frames of its {@code images.dat} ID ({@link SpriteImage#readSnapshot}); an image
     * without graphics loads them. The snapshot fits the pool when its capacity is the pool's, the references name sprites the game has and the
     * game data loads the graphics.
     *
     * @param reader   the reader of the snapshot
     * @param sprites  the sprite pool of the game, or {@code null} if the game has none
     * @param gameData the game data that loads the graphics, or {@code null} for a game without game data
     * @throws IOException if the snapshot ends early or does not fit the pool
     */
    void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable SpritePool sprites, @Nullable GameData gameData) throws IOException {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();

        reader.readLength(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            SpriteImage image = bound.pool.get(poolIndex);
            boolean graphics = reader.readBoolean();

            image.setSprite(SpritePool.readSprite(reader, sprites));

            if (!graphics) {
                image.setGraphics(null);
            } else if (image.getGraphics() == null) {
                image.setGraphics(loadGraphics(gameData, image.getImageTypeId()));
            }
        }
    }

    /**
     * Creates an {@link EntityFactory} instance of the images of the pool's slots, each an image of this pool.
     *
     * @return the created {@link EntityFactory} instance
     */
    @NotNull EntityFactory<SpriteImage> createFactory() {
        return index -> new SpriteImage(this, index);
    }

    /**
     * Binds this pool to the allocator of its slots, created with this pool's factory and slot policy and holding the visual columns
     * ({@link #getVisualColumns()}): the visual state is created over them.
     *
     * @param allocator the allocator of the pool
     * @throws IllegalStateException    if the pool is already bound
     * @throws IllegalArgumentException if the pool lacks a visual column
     */
    void bind(@NotNull EntityAllocator<SpriteImage> allocator) {
        if (this.slots != null) {
            throw Exceptions.newIllegalStateException("The image pool is already bound to its slots.");
        }

        EntityPool<SpriteImage> pool = allocator.getPool();

        this.slots       = new Slots(allocator, this.slotPolicy.getLinks());
        this.visualState = new VisualState(pool, VISUAL_TYPES, AnimationLibrary.EMPTY, VISUAL_COLUMNS);
    }

    /**
     * Grows the empty slots of a bound pool to its capacity in the native free-list order: slot {@code 0} heads the free list
     * {@code 0, capacity - 1, ..., 1}.
     *
     * @param capacity the capacity, positive
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the pool is not bound or already has slots
     */
    void establishCapacity(int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Native image pool capacity must be positive.");
        }

        Slots bound = this.requireSlots();

        if (bound.pool.getCapacity() != 0) {
            throw Exceptions.newIllegalStateException("The native image capacity is established once.");
        }

        this.grow(bound, capacity);
    }

    /**
     * Returns the slots of a bound pool.
     *
     * @return the slots
     * @throws IllegalStateException if the pool is not bound to its slots yet
     */
    private @NotNull Slots requireSlots() {
        Slots bound = this.slots;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The image pool is not bound to its slots yet.");
        }

        return bound;
    }

    /**
     * Grows the slots of a bound pool to a capacity and clears the script state of every added slot, whose visual columns hold the defaults of the
     * engine columns.
     *
     * @param bound    the slots of the pool
     * @param capacity the capacity after the growth, above the current one
     */
    private void grow(@NotNull Slots bound, int capacity) {
        int previousCapacity = bound.pool.getCapacity();

        bound.allocator.grow(capacity);

        for (int poolIndex = previousCapacity; poolIndex < capacity; poolIndex++) {
            bound.pool.get(poolIndex).clearScriptState();
        }
    }
}
