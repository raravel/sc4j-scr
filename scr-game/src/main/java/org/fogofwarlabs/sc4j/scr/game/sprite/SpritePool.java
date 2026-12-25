package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Holds the sprites of one sprite pool with their native free-list order, row lists and registrations.
 * <p>
 * Positions are unsigned WORD coordinates. Each map row holds a doubly linked sprite list, up to {@link GameMap#MAXIMUM_DIMENSION} tile rows.
 * <p>
 * The sprites are the slots of an engine sprite pool ({@link Sprite#KIND}, {@link SpritePoolLayout}): the game's pool, or a pool of its own outside
 * an engine game. Its slot policy keeps the native free list in the pool's links and clears the row links a commit clears ({@link SpriteSlotPolicy});
 * the row links, rows, registrations and fog metadata are the pool's columns, and the view marks of the sprites its machine columns
 * ({@link #getColumns()}, {@link SpriteViewMarks}). An allocation commits the free head, a recycled sprite is freed through the allocator, and the
 * EUD emulation's free-list commit grows the pool ({@link #expandFreeList}). A sprite names no pool, so the storage is created over the allocator of
 * a pool that already exists.
 * <p>
 * Every allocation advances the generation of its slot ({@link #getGeneration(int)}), which tells apart the sprites that reuse a slot. No
 * simulation rule reads the generations; the SC:R state hash and saved games leave them out, the engine pool hashes and snapshots them.
 * <p>
 * The engine pool snapshots the slots with their columns; the pool writes the row heads and tails and the image lists of the sprites
 * itself ({@link #writeSnapshot}); the sprite system calls it after every pool.
 */
public final class SpritePool {
    /**
     * The entity index of the first sprite: the native table index.
     */
    static final int INDEX_BASE = 0;

    /**
     * The mask of a WORD coordinate or unit type value.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The mask of the creation-tag BYTE.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The bit position of the creation-tag BYTE in the fog metadata, just above the unit type WORD.
     */
    private static final int FOG_CREATION_TAG_SHIFT = Short.SIZE;
    /**
     * The state snapshot value of a reference to no sprite ({@link #writeSprite}).
     */
    private static final int NO_SPRITE = -1;
    /**
     * The row whose list holds a sprite, {@code -1} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> ROW_COLUMN = ColumnKey.ofInt("spriteRow", -1, ColumnReset.KEEP);
    /**
     * Whether a sprite's storage key is registered; a freed sprite keeps its registration.
     */
    private static final @NotNull ColumnKey<BooleanColumn> REGISTERED_COLUMN = ColumnKey.ofBoolean("spriteRegistered", false, ColumnReset.KEEP);
    /**
     * The DWORD registered under a sprite's storage key.
     */
    private static final @NotNull ColumnKey<IntColumn> REGISTRATION_VALUE_COLUMN = ColumnKey.ofInt("spriteRegistrationValue", 0, ColumnReset.KEEP);
    /**
     * Whether a sprite's fog metadata key is present.
     */
    private static final @NotNull ColumnKey<BooleanColumn> FOG_METADATA_PRESENT_COLUMN = ColumnKey.ofBoolean("spriteFogMetadataPresent", false,
                                                                                                             ColumnReset.KEEP);
    /**
     * A sprite's fog metadata: the unit type WORD and the creation-tag BYTE.
     */
    private static final @NotNull ColumnKey<IntColumn> FOG_METADATA_COLUMN = ColumnKey.ofInt("spriteFogMetadata", 0, ColumnReset.KEEP);
    /**
     * The sprite columns, in declaration order: the row links the slot policy clears, then the row, the registration and the fog metadata, then
     * the machine columns of the view marks.
     */
    private static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = Stream.of(
            List.of(SpriteSlotPolicy.PREVIOUS_ROW_COLUMN, SpriteSlotPolicy.NEXT_ROW_COLUMN,
                    ROW_COLUMN, REGISTERED_COLUMN, REGISTRATION_VALUE_COLUMN,
                    FOG_METADATA_PRESENT_COLUMN, FOG_METADATA_COLUMN),
            SpriteViewMarks.COLUMNS
    ).flatMap(List::stream).toList();

    /**
     * Returns the columns of the sprite pool, which a game declares for its sprite kind: the row links, the row, the registration and the fog
     * metadata of every sprite, and the machine columns of its view marks ({@link SpriteViewMarks#COLUMNS}).
     *
     * @return the column keys, in declaration order
     */
    public static @NotNull List<@NotNull ColumnKey<?>> getColumns() {
        return COLUMNS;
    }

    /**
     * Decodes the map row of a sprite's y coordinate: the coordinate read as a signed WORD, divided by the tile size and clamped to the rows of the
     * map.
     *
     * @param y         the y coordinate in pixels
     * @param mapHeight the map height in tiles
     * @return the row, from {@code 0} through {@code mapHeight - 1} for a positive map height
     */
    public static int decodeRow(int y, int mapHeight) {
        return Math.max(0, Math.min((short) y / TerrainTileset.TILE_SIZE, mapHeight - 1));
    }

    /**
     * Writes a reference to a sprite of a sprite pool as its pool index, {@code -1} for none.
     *
     * @param writer the writer of the snapshot
     * @param sprite the sprite, or {@code null} for none
     */
    public static void writeSprite(@NotNull StateSnapshotWriter writer, @Nullable Sprite sprite) {
        writer.writeInt(sprite == null ? NO_SPRITE : sprite.getPoolIndex());
    }

    /**
     * Reads a reference written by {@link #writeSprite}: the sprite of the pool index in a sprite pool.
     *
     * @param reader  the reader of the snapshot
     * @param sprites the sprite pool of the game, or {@code null} if the game has none
     * @return the sprite, or {@code null} if the reference names none
     * @throws IOException if the snapshot ends or the index names no sprite of the pool
     */
    public static @Nullable Sprite readSprite(@NotNull StateSnapshotReader reader, @Nullable SpritePool sprites) throws IOException {
        int poolIndex = reader.readInt();

        if (poolIndex == NO_SPRITE) {
            return null;
        }

        if (sprites == null || poolIndex < 0 || poolIndex >= sprites.getCapacity()) {
            throw Exceptions.newIOException("The state snapshot names the sprite {0}, which the game does not have.", poolIndex);
        }

        return sprites.getSprite(poolIndex);
    }

    /**
     * Checks the row heads or tails a state snapshot holds: every entry is a sprite of the pool or {@code -1} for none.
     *
     * @param rowIndices the row heads or tails
     * @param capacity   the capacity of the pool
     * @throws IOException if an entry names no sprite of the pool
     */
    private static void requireRowIndices(int @NotNull [] rowIndices, int capacity) throws IOException {
        for (int rowIndex = 0; rowIndex < rowIndices.length; rowIndex++) {
            int poolIndex = rowIndices[rowIndex];

            if (poolIndex < -1 || poolIndex >= capacity) {
                throw Exceptions.newIOException("The state snapshot links the sprite {0} into the row {1}, which the game does not have.",
                                                poolIndex, rowIndex);
            }
        }
    }

    private final @NotNull EntityAllocator<Sprite> allocator;
    private final @NotNull EntityPool<Sprite> pool;
    /**
     * The free list of the pool, by slot position (sprite index {@code + 1}).
     */
    private final @NotNull SlotList freeSlots;

    private final int @NotNull [] firstRowIndices;
    private final int @NotNull [] lastRowIndices;
    private final @NotNull IntColumn previousRowIndices;
    private final @NotNull IntColumn nextRowIndices;
    private final @NotNull IntColumn rowIndices;

    private final @NotNull BooleanColumn registered;
    private final @NotNull IntColumn registrationValues;

    private final @NotNull BooleanColumn fogMetadataPresent;
    private final @NotNull IntColumn fogMetadata;

    /**
     * The capacity the pool was created with: the initial array, which EUD pointer conversions cover.
     */
    private final int nativeCapacity;

    /**
     * The pool index of the next listed image of every image of the image pool, which {@link #writeSnapshot} fills and writes; kept from one
     * capture to the next.
     */
    private int @NotNull [] nextImageIndices;

    /**
     * Creates a {@link SpritePool} instance outside an engine game, over a pool of its own with the factory, policy, growth and columns of
     * {@link SpritePoolLayout}, whose sprites name the view marks of the pool.
     *
     * @param capacity the capacity, positive
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public SpritePool(int capacity) {
        SpriteViewMarks viewMarks = new SpriteViewMarks();
        EntityAllocator<Sprite> allocator = new EntityAllocator<>(0, INDEX_BASE, index -> new Sprite(index, viewMarks), new SpriteSlotPolicy(),
                                                                  PoolGrowth.ON_REQUEST, COLUMNS);

        viewMarks.bind(allocator.getPool());

        this(allocator, capacity);
    }

    /**
     * Creates a {@link SpritePool} instance over an empty sprite pool of {@link SpritePoolLayout}, which grows to the capacity in the native
     * free-list order: entry {@code 0} becomes head and tail of the free list, then every further entry is inserted right after the head, so the
     * traversal is {@code 0, capacity - 1, ..., 1}, each entry's previous link is the entry inserted after it (the head for the last one) and the
     * tail stays entry {@code 1}. Each entry stores its own index in its reserved WORD.
     *
     * @param allocator the allocator of the empty pool, for example the game's ({@link SpritePoolLayout})
     * @param capacity  the capacity, positive
     * @throws IllegalArgumentException if the capacity is not positive or the pool lacks a sprite column ({@link #getColumns()})
     * @throws IllegalStateException    if the pool is not empty or its policy is not the native sprite policy
     */
    SpritePool(@NotNull EntityAllocator<Sprite> allocator, int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Native sprite pool capacity must be positive.");
        }

        EntityPool<Sprite> spritePool = allocator.getPool();

        if (spritePool.getCapacity() != 0 || !(spritePool.getPolicy() instanceof SpriteSlotPolicy slotPolicy)) {
            throw Exceptions.newIllegalStateException("The sprite storage needs an empty pool of the sprite layout.");
        }

        this.allocator = allocator;
        this.pool      = spritePool;
        this.freeSlots = slotPolicy.getLinks();

        this.firstRowIndices    = new int[GameMap.MAXIMUM_DIMENSION];
        this.lastRowIndices     = new int[GameMap.MAXIMUM_DIMENSION];
        this.previousRowIndices = spritePool.getColumn(SpriteSlotPolicy.PREVIOUS_ROW_COLUMN);
        this.nextRowIndices     = spritePool.getColumn(SpriteSlotPolicy.NEXT_ROW_COLUMN);
        this.rowIndices         = spritePool.getColumn(ROW_COLUMN);

        this.registered         = spritePool.getColumn(REGISTERED_COLUMN);
        this.registrationValues = spritePool.getColumn(REGISTRATION_VALUE_COLUMN);

        this.fogMetadataPresent = spritePool.getColumn(FOG_METADATA_PRESENT_COLUMN);
        this.fogMetadata        = spritePool.getColumn(FOG_METADATA_COLUMN);

        this.nativeCapacity = capacity;

        this.nextImageIndices = new int[0];

        Arrays.fill(this.firstRowIndices, -1);
        Arrays.fill(this.lastRowIndices, -1);

        allocator.grow(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            spritePool.get(poolIndex).setRawDimensions(poolIndex, 0, 0);
        }
    }

    /**
     * @return the pool capacity, including the entries {@link #expandFreeList(int)} appended
     */
    public int getCapacity() {
        return this.pool.getCapacity();
    }

    /**
     * @return the capacity the pool was created with (the initial array); later entries come from {@link #expandFreeList(int)}
     */
    public int getNativeCapacity() {
        return this.nativeCapacity;
    }

    /**
     * @return the number of allocated slots
     */
    public int getAllocatedCount() {
        return this.pool.getAllocatedCount();
    }

    /**
     * @return the free head index, or {@code -1} when exhausted
     */
    public int getFirstFreeIndex() {
        return this.freeSlots.getFirst() - 1;
    }

    /**
     * @return the free tail index, or {@code -1} when exhausted
     */
    public int getLastFreeIndex() {
        return this.freeSlots.getLast() - 1;
    }

    /**
     * @param poolIndex the storage index
     * @return the sprite of the slot, free or allocated; a freed sprite keeps its fields
     */
    public @NotNull Sprite getSprite(int poolIndex) {
        return this.pool.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return {@code true} if allocated, {@code false} otherwise
     */
    public boolean isAllocated(int poolIndex) {
        return this.pool.isAllocated(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the number of allocations of the slot, {@code 0} if the slot was never allocated or holds a saved game's sprite
     */
    public int getGeneration(int poolIndex) {
        return this.pool.getGeneration(poolIndex);
    }

    /**
     * Sets the number of allocations of a slot, for a restore; the free list and the slot's sprite stay as they are.
     *
     * @param poolIndex  the storage index
     * @param generation the number of allocations
     */
    public void setGeneration(int poolIndex, int generation) {
        this.allocator.setGeneration(poolIndex, generation);
    }

    /**
     * @param poolIndex the storage index
     * @return the next free index, or {@code -1}
     */
    public int getNextFreeIndex(int poolIndex) {
        return this.freeSlots.getNext(poolIndex + 1) - 1;
    }

    /**
     * Reads a list link of a sprite (previous or next): the row list of an allocated sprite, the free list of a free one.
     *
     * @param poolIndex the storage index
     * @param next      {@code true} for the next link, {@code false} for the previous link
     * @return the linked index, or {@code -1} for none
     */
    public int getLink(int poolIndex, boolean next) {
        if (this.pool.isAllocated(poolIndex)) {
            return next ? this.nextRowIndices.get(poolIndex) : this.previousRowIndices.get(poolIndex);
        }

        return (next ? this.freeSlots.getNext(poolIndex + 1) : this.freeSlots.getPrevious(poolIndex + 1)) - 1;
    }

    /**
     * @param rowIndex the row from {@code 0} through {@code 255}
     * @return the row head index, or {@code -1}
     */
    public int getFirstRowIndex(int rowIndex) {
        return this.firstRowIndices[rowIndex];
    }

    /**
     * @param rowIndex the row from {@code 0} through {@code 255}
     * @return the row tail index, or {@code -1}
     */
    public int getLastRowIndex(int rowIndex) {
        return this.lastRowIndices[rowIndex];
    }

    /**
     * @param poolIndex the storage index
     * @return the preceding row member index, or {@code -1}
     */
    public int getPreviousRowIndex(int poolIndex) {
        return this.previousRowIndices.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the next row member index, or {@code -1}
     */
    public int getNextRowIndex(int poolIndex) {
        return this.nextRowIndices.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the attached row index, or {@code -1}
     */
    public int getRowIndex(int poolIndex) {
        return this.rowIndices.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return {@code true} if the storage key is registered, {@code false} otherwise
     */
    public boolean isRegistered(int poolIndex) {
        return this.registered.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the DWORD value registered under the key {@code poolIndex + 1}
     */
    public int getRegistrationValue(int poolIndex) {
        return this.registrationValues.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return {@code true} if the separate fog metadata key is present, {@code false} otherwise
     */
    public boolean hasFogMetadata(int poolIndex) {
        return this.fogMetadataPresent.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the unit type WORD and creation-tag BYTE packed into the low three bytes
     */
    public int getFogMetadata(int poolIndex) {
        return this.fogMetadata.get(poolIndex);
    }

    /**
     * @param poolIndex the storage index
     * @return the unit type WORD of the fog metadata
     */
    public int getFogUnitType(int poolIndex) {
        return this.fogMetadata.get(poolIndex) & WORD_MASK;
    }

    /**
     * Sets a list link of a sprite (previous or next) without relinking the neighbors: the row list of an allocated sprite, the free list of a free
     * one.
     *
     * @param poolIndex the storage index
     * @param next      {@code true} for the next link, {@code false} for the previous link
     * @param value     the linked index, or {@code -1} for none
     */
    public void setLink(int poolIndex, boolean next, int value) {
        if (this.pool.isAllocated(poolIndex)) {
            if (next) {
                this.nextRowIndices.set(poolIndex, value);
            } else {
                this.previousRowIndices.set(poolIndex, value);
            }

            return;
        }

        if (next) {
            this.freeSlots.setNext(poolIndex + 1, value + 1);
        } else {
            this.freeSlots.setPrevious(poolIndex + 1, value + 1);
        }
    }


    /**
     * Replaces the free list with {@code count + 1} fresh zeroed entries appended to the pool, as the EUD emulation's free-list commit does when a
     * map writes the classic free-list head: the pool grows by these entries, the first one becomes the head, then each further entry is inserted
     * after the head, giving {@code new[0], new[count], ..., new[1]}, with the previous links and the tail {@code new[1]} that insertion leaves
     * ({@link SpriteSlotPolicy#append}). The entries free before leave the free list; allocated entries return to the new list when freed.
     *
     * @param count the length of the classic chain the map built
     * @return the pool index of {@code new[0]}
     */
    public int expandFreeList(int count) {
        int first = this.pool.getCapacity();

        this.allocator.grow(first + count + 1);

        return first;
    }

    /**
     * Stores the unit type and creation tag in the three-byte fog metadata value.
     *
     * @param sprite      the allocated fog sprite
     * @param unitType    the unit type WORD
     * @param creationTag the unit metadata whose low BYTE is propagated
     * @throws IllegalStateException if the sprite is not allocated storage of this pool
     */
    public void registerFogMetadata(@NotNull Sprite sprite, int unitType, int creationTag) {
        int poolIndex = this.requireAllocated(sprite);

        this.fogMetadataPresent.set(poolIndex, true);
        this.fogMetadata.set(poolIndex, (unitType & WORD_MASK) | ((creationTag & BYTE_MASK) << FOG_CREATION_TAG_SHIFT));
    }

    /**
     * Removes the separate fog metadata key.
     *
     * @param sprite the allocated fog sprite being retired
     * @throws IllegalStateException if the sprite is not allocated storage of this pool
     */
    public void removeFogMetadata(@NotNull Sprite sprite) {
        int poolIndex = this.requireAllocated(sprite);

        this.fogMetadataPresent.set(poolIndex, false);
        this.fogMetadata.set(poolIndex, 0);
    }

    /**
     * Allocates the free head: unlinks it from the free list and clears its links ({@link SpriteSlotPolicy#unlink}). The caller initializes the
     * sprite.
     * <p>
     * A map's EUD write can link an allocated sprite into the free list ({@link #setLink}); when it becomes the head, the pool hands it out
     * again, as its slot policy's rule says ({@link SpriteSlotPolicy#getAllocatedSlotRule()}): it leaves the free list as a free head does, stays
     * allocated with the next generation and is returned, while the allocated count stays.
     *
     * @return the sprite of the slot, with the fields of its last use, or {@code null} when no slot is free
     */
    public @Nullable Sprite allocate() {
        return this.allocator.allocate();
    }

    /**
     * Zeroes every slot before a saved game's sprites are read into it: no slot is allocated, no row holds a sprite and the free list is empty until
     * {@link #rebuildFreeList}.
     */
    public void clear() {
        int capacity = this.pool.getCapacity();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            this.pool.get(poolIndex).clearStorage();

            this.previousRowIndices.reset(poolIndex);
            this.nextRowIndices.reset(poolIndex);
            this.rowIndices.reset(poolIndex);

            this.registered.reset(poolIndex);
            this.registrationValues.reset(poolIndex);
            this.fogMetadataPresent.reset(poolIndex);
            this.fogMetadata.reset(poolIndex);
        }

        this.allocator.clear();

        Arrays.fill(this.firstRowIndices, -1);
        Arrays.fill(this.lastRowIndices, -1);
    }

    /**
     * Marks a slot that a saved game's sprite was read into as allocated, with the row links of its record.
     *
     * @param poolIndex        the storage index
     * @param previousRowIndex the preceding row member, or {@code -1}
     * @param nextRowIndex     the next row member, or {@code -1}
     * @throws IllegalStateException if the slot is already allocated
     */
    public void markLoaded(int poolIndex, int previousRowIndex, int nextRowIndex) {
        if (this.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("The saved sprite slot {0} is loaded twice.", poolIndex);
        }

        this.allocator.restoreAllocated(poolIndex);

        this.previousRowIndices.set(poolIndex, previousRowIndex);
        this.nextRowIndices.set(poolIndex, nextRowIndex);
    }

    /**
     * Restores a row's head and tail from a saved game's row arrays, and the row of each sprite on the way from the head.
     *
     * @param rowIndex   the row from {@code 0} through {@code 255}
     * @param firstIndex the row head, or {@code -1}
     * @param lastIndex  the row tail, or {@code -1}
     */
    public void restoreRow(int rowIndex, int firstIndex, int lastIndex) {
        this.firstRowIndices[rowIndex] = firstIndex;
        this.lastRowIndices[rowIndex]  = lastIndex;

        for (int poolIndex = firstIndex; poolIndex >= 0 && this.rowIndices.get(poolIndex) < 0; poolIndex = this.nextRowIndices.get(poolIndex)) {
            this.rowIndices.set(poolIndex, rowIndex);
        }
    }

    /**
     * Links unallocated slots into the free list after a saved game's sprites were read: the first such slot is head and tail, every later one is
     * appended after the tail (ascending slot order), and every slot's reserved WORD then holds its own index.
     */
    public void rebuildFreeList() {
        int capacity = this.pool.getCapacity();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            if (!this.pool.isAllocated(poolIndex)) {
                this.allocator.restoreFree(poolIndex);
            }
        }

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            Sprite sprite = this.pool.get(poolIndex);

            sprite.setRawDimensions(poolIndex, sprite.getWidth(), sprite.getHeight());
        }
    }

    /**
     * Registers the storage key and DWORD value.
     *
     * @param sprite the allocated sprite
     * @param value  the registration value
     * @throws IllegalStateException if the sprite is not allocated storage of this pool
     */
    public void register(@NotNull Sprite sprite, int value) {
        int poolIndex = this.requireAllocated(sprite);

        this.registered.set(poolIndex, true);
        this.registrationValues.set(poolIndex, value);
    }

    /**
     * Restores a registration a saved game kept ({@code SOWN}), and a freed sprite keeps its registration.
     *
     * @param poolIndex the storage index
     * @param value     the registered DWORD value
     */
    public void restoreRegistration(int poolIndex, int value) {
        this.registered.set(poolIndex, true);
        this.registrationValues.set(poolIndex, value);
    }

    /**
     * Links an initialized sprite into a row list: right after the row head, or as head and tail of an empty row.
     *
     * @param sprite   the allocated sprite
     * @param rowIndex the established row from {@code 0} through {@code 255}
     * @throws IllegalStateException if the sprite is not allocated storage of this pool or already belongs to a row
     */
    public void attachToRow(@NotNull Sprite sprite, int rowIndex) {
        int poolIndex = this.requireAllocated(sprite);

        if (this.rowIndices.get(poolIndex) >= 0) {
            throw Exceptions.newIllegalStateException("The native sprite already belongs to a row.");
        }

        int firstIndex = this.firstRowIndices[rowIndex];

        if (firstIndex < 0) {
            this.firstRowIndices[rowIndex] = poolIndex;
            this.lastRowIndices[rowIndex]  = poolIndex;

            this.previousRowIndices.set(poolIndex, -1);
            this.nextRowIndices.set(poolIndex, -1);
        } else {
            int nextIndex = this.nextRowIndices.get(firstIndex);

            this.nextRowIndices.set(poolIndex, nextIndex);
            this.previousRowIndices.set(poolIndex, firstIndex);

            if (nextIndex < 0) {
                this.lastRowIndices[rowIndex] = poolIndex;
            } else {
                this.previousRowIndices.set(nextIndex, poolIndex);
            }

            this.nextRowIndices.set(firstIndex, poolIndex);
        }

        this.rowIndices.set(poolIndex, rowIndex);
    }

    /**
     * Moves a sprite: sets its position, moves it to the row list of the new row when the row changes and requests a redraw of its images. A
     * position equal to the current one changes nothing.
     *
     * @param sprite    the allocated sprite
     * @param positionX the new x coordinate in pixels, truncated to an unsigned WORD
     * @param positionY the new y coordinate in pixels, truncated to an unsigned WORD
     * @param mapHeight the map height in tiles, from {@code 1} through {@link GameMap#MAXIMUM_DIMENSION}
     * @throws IllegalStateException         if the sprite is not allocated storage of this pool
     * @throws IllegalArgumentException      if the map height is not positive or exceeds the row lists
     * @throws UnsupportedOperationException if the row changes and the sprite is not in the row list of its old position
     */
    public void relocate(@NotNull Sprite sprite, int positionX, int positionY, int mapHeight) {
        int poolIndex = this.requireAllocated(sprite);

        if (mapHeight <= 0 || mapHeight > GameMap.MAXIMUM_DIMENSION) {
            throw Exceptions.newIllegalArgumentException("Native sprite relocation requires a map height from 1 through {0} tiles, not {1}.",
                                                         GameMap.MAXIMUM_DIMENSION, mapHeight);
        }

        positionX &= WORD_MASK;
        positionY &= WORD_MASK;

        if ((sprite.getX() & WORD_MASK) == positionX && (sprite.getY() & WORD_MASK) == positionY) {
            return;
        }

        int previousRow = decodeRow(sprite.getY(), mapHeight);

        sprite.setX(positionX);
        sprite.setY(positionY);

        int nextRow = decodeRow(positionY, mapHeight);

        if (previousRow != nextRow) {
            if (this.rowIndices.get(poolIndex) != previousRow) {
                throw Exceptions.newUnsupportedOperationException("Native sprite row links no longer match the decoded position.");
            }

            this.detachFromRow(poolIndex, previousRow);
            this.attachToRow(sprite, nextRow);
        }

        sprite.markImagesForRedraw();
    }

    /**
     * Frees a sprite that is in no row list, such as one whose initialization failed: its slot goes right after the free head, or becomes head and
     * tail of an empty free list ({@link SpriteSlotPolicy#release}).
     * <p>
     * The scalar fields, the image references and the registration values keep their values.
     *
     * @param sprite the allocated sprite, in no row list
     * @throws IllegalStateException if the sprite is not allocated storage of this pool or already belongs to a row
     */
    public void recycleFailedInitialization(@NotNull Sprite sprite) {
        int poolIndex = this.requireAllocated(sprite);

        if (this.rowIndices.get(poolIndex) >= 0) {
            throw Exceptions.newIllegalStateException("A linked native sprite cannot use initializer-failure recycling.");
        }

        this.allocator.free(sprite);
    }

    /**
     * Frees a sprite whose last image ended: unlinks it from the row list of its position, clears its row links and frees its slot
     * ({@link #recycleFailedInitialization}).
     *
     * @param sprite    the sprite whose last image ended
     * @param mapHeight the map height in tiles
     * @return {@code true} if the sprite was freed, {@code false} if the row of its position is outside the row lists
     * @throws IllegalStateException if the sprite is not allocated storage of this pool, still has images or is not linked in its decoded row, or the map height is not positive
     */
    public boolean recycleEmptySprite(@NotNull Sprite sprite, int mapHeight) {
        int poolIndex = this.requireAllocated(sprite);

        if (!sprite.getImages().isEmpty() || mapHeight <= 0) {
            throw Exceptions.newIllegalStateException("Native sprite retirement requires an empty image list and established map height.");
        }

        int rowIndex = decodeRow(sprite.getY(), mapHeight);

        if (rowIndex >= GameMap.MAXIMUM_DIMENSION) {
            return false;
        }

        if (this.rowIndices.get(poolIndex) != rowIndex) {
            throw Exceptions.newIllegalStateException("The retiring sprite is not linked in its decoded native row.");
        }

        this.detachFromRow(poolIndex, rowIndex);

        this.previousRowIndices.set(poolIndex, -1);
        this.nextRowIndices.set(poolIndex, -1);

        this.recycleFailedInitialization(sprite);

        return true;
    }

    /**
     * Writes the state of the pool that its slots and columns do not hold: the native capacity, the head and tail of every row list, the main
     * image and the first listed image of every sprite, then the next listed image of every image of the image pool. The values have the same
     * length whatever the image lists hold. The images of an image list are the images of the image pool; the selection images of the local pools
     * are left out, as the game rebuilds them from the selections ({@link SelectionImages#rebuildNodes}).
     *
     * @param writer the writer of the snapshot
     * @param images the image pool of the game, or {@code null} if the game has none
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer, @Nullable SpriteImagePool images) {
        writer.writeInt(this.nativeCapacity);

        writer.writeInts(this.firstRowIndices);
        writer.writeInts(this.lastRowIndices);

        int capacity = this.pool.getCapacity();
        int[] nextIndices = this.clearNextImageIndices(images == null ? 0 : images.getCapacity());

        writer.writeInt(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            Sprite sprite = this.pool.get(poolIndex);

            SpriteImagePool.writeImage(writer, sprite.getMainImage());
            SpriteImagePool.writeImage(writer, sprite.linkSavedImages(images, nextIndices));
        }

        writer.writeInts(nextIndices);
    }

    /**
     * Reads the state written by {@link #writeSnapshot} into the pool, after its slots, its columns and the images were read. Every sprite's image
     * list then holds the images of the image pool; the game rebuilds the selection images of the local pools after the read. The snapshot fits
     * the pool when its native capacity and capacity are the pool's, the rows and the image lists name entries the game has and no image is
     * listed twice.
     *
     * @param reader the reader of the snapshot
     * @param images the image pool of the game, or {@code null} if the game has none
     * @throws IOException if the snapshot ends early or does not fit the pool
     */
    void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable SpriteImagePool images) throws IOException {
        int savedNativeCapacity = reader.readInt();

        if (savedNativeCapacity != this.nativeCapacity) {
            throw Exceptions.newIOException("The state snapshot has a native sprite capacity of {0}, the game {1}.",
                                            savedNativeCapacity, this.nativeCapacity);
        }

        int capacity = this.pool.getCapacity();

        reader.readInts(this.firstRowIndices);
        reader.readInts(this.lastRowIndices);

        requireRowIndices(this.firstRowIndices, capacity);
        requireRowIndices(this.lastRowIndices, capacity);

        reader.readLength(capacity);

        SpriteImage[] mainImages = new SpriteImage[capacity];
        SpriteImage[] firstImages = new SpriteImage[capacity];

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            mainImages[poolIndex]  = SpriteImagePool.readImage(reader, images);
            firstImages[poolIndex] = SpriteImagePool.readImage(reader, images);
        }

        SpriteImage[] nextImages = new SpriteImage[images == null ? 0 : images.getCapacity()];

        reader.readLength(nextImages.length);

        for (int imageIndex = 0; imageIndex < nextImages.length; imageIndex++) {
            nextImages[imageIndex] = SpriteImagePool.readImage(reader, images);
        }

        boolean[] listed = new boolean[nextImages.length];
        List<SpriteImage> spriteImages = new ArrayList<>();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            spriteImages.clear();

            for (SpriteImage image = firstImages[poolIndex]; image != null; image = nextImages[image.getIndex()]) {
                if (listed[image.getIndex()]) {
                    throw Exceptions.newIOException("The state snapshot lists the image {0} twice, in the image list of the sprite {1}.",
                                                    image.getIndex(), poolIndex);
                }

                listed[image.getIndex()] = true;

                spriteImages.add(image);
            }

            this.pool.get(poolIndex).restoreSavedImages(spriteImages, mainImages[poolIndex]);
        }
    }

    /**
     * Returns the next image indices that {@link #writeSnapshot} fills, one entry per image of the image pool, every entry
     * {@link SpriteImagePool#NO_IMAGE}.
     *
     * @param imageCapacity the capacity of the image pool
     * @return the next image indices
     */
    private int @NotNull [] clearNextImageIndices(int imageCapacity) {
        if (this.nextImageIndices.length != imageCapacity) {
            this.nextImageIndices = new int[imageCapacity];
        }

        Arrays.fill(this.nextImageIndices, SpriteImagePool.NO_IMAGE);

        return this.nextImageIndices;
    }

    /**
     * Detaches an allocated sprite from the row list it is linked in: the row head and tail move past it, its neighbors are linked to each other and
     * its row becomes {@code -1}. Its own row links keep their values.
     *
     * @param poolIndex the storage index of the sprite
     * @param rowIndex  the row the sprite is linked in
     */
    private void detachFromRow(int poolIndex, int rowIndex) {
        int previousIndex = this.previousRowIndices.get(poolIndex);
        int nextIndex = this.nextRowIndices.get(poolIndex);

        if (this.firstRowIndices[rowIndex] == poolIndex) {
            this.firstRowIndices[rowIndex] = nextIndex;
        }

        if (this.lastRowIndices[rowIndex] == poolIndex) {
            this.lastRowIndices[rowIndex] = previousIndex;
        }

        if (previousIndex >= 0) {
            this.nextRowIndices.set(previousIndex, nextIndex);
        }

        if (nextIndex >= 0) {
            this.previousRowIndices.set(nextIndex, previousIndex);
        }

        this.rowIndices.set(poolIndex, -1);
    }

    /**
     * Returns the pool index of a sprite allocated in this pool.
     *
     * @param sprite the sprite
     * @return the sprite's pool index
     * @throws IllegalStateException if the sprite is not allocated storage of this pool
     */
    private int requireAllocated(@NotNull Sprite sprite) {
        int poolIndex = sprite.getPoolIndex();

        if (!this.pool.contains(sprite) || !this.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("The sprite is not allocated in this native pool.");
        }

        return poolIndex;
    }
}
