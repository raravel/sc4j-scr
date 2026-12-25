package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrOrderTypeView;
import org.fogofwarlabs.sc4j.scr.game.save.SaveReferences;
import org.fogofwarlabs.sc4j.scr.game.state.GameRulesVersion;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.ScrSnapshotUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * Owns the reusable orders of a game and their shared intrusive links: a free list and the order queue of each unit.
 * <p>
 * The orders are the slots of an engine order pool ({@link Order#KIND}, {@link OrderPoolLayout}): the game's pool, or a pool of its own outside an
 * engine game. Its slot policy keeps the native free list in the pool's links ({@link OrderSlotPolicy}), and the queue of each unit lives in the
 * links of its allocated orders. The game establishes the pool with its order limit ({@link GameSetup#ORDER_LIMIT}). Allocation commits the
 * free-list head; a freed order is inserted after the head, so the free list is not in index order. The pool is created before its slots: it is
 * bound to the allocator of its slots ({@link #bind}) and then grows to its capacity ({@link #establishCapacity}). The engine pool snapshots the
 * orders and their links; the native capacity and the units of the orders are the pool's snapshot side ({@link #writeSnapshot}).
 */
public final class OrderPool {
    /**
     * The size of a saved order record, the classic {@code 20}-byte order ({@link #writeSaveRecord}).
     */
    public static final int SAVE_RECORD_SIZE = 0x14;

    /**
     * The entity index of the first order: {@code 0}, as in the native order table.
     */
    static final int INDEX_BASE = 0;

    /**
     * The offset of the previous-order link in a saved order record.
     */
    private static final int RECORD_PREVIOUS = 0x00;
    /**
     * The offset of the next-order link in a saved order record.
     */
    private static final int RECORD_NEXT = 0x04;
    /**
     * The offset of the order ID BYTE in a saved order record.
     */
    private static final int RECORD_ORDER = 0x08;
    /**
     * The offset of the target unit type WORD in a saved order record.
     */
    private static final int RECORD_UNIT_TYPE = 0x0A;
    /**
     * The offset of the target X coordinate WORD in a saved order record.
     */
    private static final int RECORD_POSITION_X = 0x0C;
    /**
     * The offset of the target Y coordinate WORD in a saved order record.
     */
    private static final int RECORD_POSITION_Y = 0x0E;
    /**
     * The offset of the target unit reference in a saved order record.
     */
    private static final int RECORD_TARGET = 0x10;

    /**
     * The highlighted order count BYTE after a decrement below zero; removal clamps it to {@code 0}.
     */
    private static final int HIGHLIGHTED_COUNT_UNDERFLOW = 0xFF;

    /**
     * The fraction of the native capacity that a nearly full pool keeps free ({@link #isNearlyFull()}).
     */
    private static final double NEARLY_FULL_RESERVE_FRACTION = 0.1;

    /**
     * The mask of an unsigned BYTE: the stored order ID and the highlighted order count.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The mask of an unsigned WORD: the stored target unit type and coordinates.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Holds one pooled order: the order type, the target point and the target unit, with the native order BYTE, the target unit type WORD and the
     * queue owner.
     * <p>
     * The order is an engine {@link Entity} of an order pool ({@link #KIND}): its index is the pool index, and its links of the free list or queue
     * are the links of its pool's slot ({@link OrderSlotPolicy}). The snapshot of the order is its order BYTE, target unit type and target point;
     * its owner and target unit are references that saved games carry and the pool's snapshot side writes ({@link OrderPool#writeSnapshot}). The
     * state hash of the order holds these fields and its previous link, which the pool's state hash leaves out.
     */
    public static final class Order extends Entity {
        /**
         * The entity kind of the orders: the slots of a game's order pool ({@link OrderPoolLayout}). An order names its pool, so only the pool's
         * factory creates orders ({@link OrderPool}); the kind's own factory refuses.
         */
        public static final @NotNull EntityKind<Order> KIND = new EntityKind<>("orders", Order::refuseCreation);

        /**
         * Refuses to create an order outside its pool, as the factory of the order kind.
         *
         * @param index the entity index
         * @return never
         * @throws UnsupportedOperationException always
         */
        private static @NotNull Order refuseCreation(int index) {
            throw Exceptions.newUnsupportedOperationException("The order {0} is created by its order pool.", index);
        }

        private final @NotNull OrderPool pool;

        private @Nullable Unit owner;

        private int orderId;
        private int unitType;
        private @Nullable OrderType type;

        private int targetX;
        private int targetY;
        private @Nullable Unit targetUnit;

        private Order(@NotNull OrderPool pool, int poolIndex) {
            super(poolIndex);

            this.pool = pool;

            this.owner = null;

            this.orderId  = 0;
            this.unitType = 0;
            this.type     = null;

            this.targetX    = 0;
            this.targetY    = 0;
            this.targetUnit = null;
        }

        /**
         * @return the zero-based slot of the order in the pool: the entity index
         */
        public int getPoolIndex() {
            return this.getIndex();
        }

        /**
         * @return {@code true} if this slot is allocated, {@code false} otherwise
         */
        public boolean isAllocated() {
            return this.pool.requireSlots().pool.isAllocated(this.getIndex());
        }

        /**
         * @return the queue owner, or {@code null}
         */
        public @Nullable Unit getOwner() {
            return this.owner;
        }

        /**
         * @return the unsigned BYTE order ID
         */
        public int getOrderId() {
            return this.orderId;
        }

        /**
         * @return the unsigned WORD target unit type
         */
        public int getUnitType() {
            return this.unitType;
        }

        /**
         * @return the preceding member of the free list or queue, or {@code null}
         */
        public @Nullable Order getPrevious() {
            return this.pool.getOrderAt(this.pool.requireSlots().links.getPrevious(this.getIndex() + 1));
        }

        /**
         * @return the following member of the free list or queue, or {@code null}
         */
        public @Nullable Order getNext() {
            return this.pool.getOrderAt(this.pool.requireSlots().links.getNext(this.getIndex() + 1));
        }

        /**
         * @return the order type, or {@code null} for an order BYTE outside {@code orders.dat}
         */
        public @Nullable OrderType getType() {
            return this.type;
        }

        /**
         * @return the horizontal map position of the target
         */
        public int getTargetX() {
            return this.targetX;
        }

        /**
         * @return the vertical map position of the target
         */
        public int getTargetY() {
            return this.targetY;
        }

        /**
         * @return the target unit, or {@code null} for a point target
         */
        public @Nullable Unit getTargetUnit() {
            return this.targetUnit;
        }

        /**
         * Sets the target unit.
         *
         * @param targetUnit the target unit, or {@code null} for a point target
         */
        public void setTargetUnit(@Nullable Unit targetUnit) {
            this.targetUnit = targetUnit;
        }

        /**
         * Sets the horizontal map position of the target, narrowed to its native WORD.
         *
         * @param targetX the position, truncated to sixteen bits
         */
        public void setTargetX(int targetX) {
            this.targetX = targetX & WORD_MASK;
        }

        /**
         * Sets the vertical map position of the target, narrowed to its native WORD.
         *
         * @param targetY the position, truncated to sixteen bits
         */
        public void setTargetY(int targetY) {
            this.targetY = targetY & WORD_MASK;
        }

        /**
         * Sets the order type and the target of the order, the target point narrowed to its native WORDs.
         *
         * @param type       the order type, or {@code null} if the order names no order type of the content
         * @param targetX    the horizontal map position of the target, truncated to sixteen bits
         * @param targetY    the vertical map position of the target, truncated to sixteen bits
         * @param targetUnit the target unit, or {@code null} for a point target
         */
        public void set(@Nullable OrderType type, int targetX, int targetY, @Nullable Unit targetUnit) {
            this.type       = type;
            this.targetX    = targetX & WORD_MASK;
            this.targetY    = targetY & WORD_MASK;
            this.targetUnit = targetUnit;
        }

        /**
         * Sets the preceding member of the free list or queue.
         *
         * @param previous the preceding member, or {@code null} for the first one
         */
        private void setPrevious(@Nullable Order previous) {
            this.pool.requireSlots().links.setPrevious(this.getIndex() + 1, toPosition(previous));
        }

        /**
         * Sets the following member of the free list or queue.
         *
         * @param next the following member, or {@code null} for the last one
         */
        private void setNext(@Nullable Order next) {
            this.pool.requireSlots().links.setNext(this.getIndex() + 1, toPosition(next));
        }

        /**
         * Sets the native order BYTE and the order type of the entry ({@code null} outside {@code orders.dat}).
         *
         * @param orderId the order ID, truncated to a BYTE
         */
        private void setOrderId(int orderId) {
            this.orderId = orderId & BYTE_MASK;

            this.type = ScrNativeIds.orderOf(this.orderId);
        }


        /**
         * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
         * <p>
         * Mixes the order BYTE, the target unit type, the target point, the previous link (the slot position, {@link SlotList#NONE} for none), and
         * the indices of the owner and the target unit ({@code 0} for none).
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            Unit owner = this.owner;
            Unit targetUnit = this.targetUnit;

            hash.mix(this.orderId);
            hash.mix(this.unitType);
            hash.mix(this.targetX);
            hash.mix(this.targetY);
            hash.mix(this.pool.requireSlots().links.getPrevious(this.getIndex() + 1));
            hash.mix(owner == null ? 0 : owner.getIndex());
            hash.mix(targetUnit == null ? 0 : targetUnit.getIndex());
        }

        /**
         * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
         * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
         * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It
         * never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
         * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after
         * every part before it and before every part after it, as a single writer writes it.
         * <p>
         * Writing reads only the fields of this entity.
         *
         * @return {@code true}
         */
        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        /**
         * Writes this part of the simulation state.
         * <p>
         * Writes the order BYTE, the target unit type and the target point.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.orderId);
            writer.writeInt(this.unitType);
            writer.writeInt(this.targetX);
            writer.writeInt(this.targetY);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         * <p>
         * Reads the order BYTE, the target unit type and the target point; the order type follows the order BYTE.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.setOrderId(reader.readInt());

            this.unitType = reader.readInt() & WORD_MASK;
            this.setTargetX(reader.readInt());
            this.setTargetY(reader.readInt());
        }
    }

    /**
     * The slots of a pool on its engine allocator: the allocator, the read view of its pool and its links.
     */
    private static final class Slots {
        private final @NotNull EntityAllocator<Order> allocator;
        private final @NotNull EntityPool<Order> pool;
        /**
         * The links of the free list and the queues, by slot position (order index {@code + 1}).
         */
        private final @NotNull SlotList links;

        /**
         * Creates a {@link Slots} instance over an allocator.
         *
         * @param allocator the allocator of the pool
         * @param links     the links of the pool, kept by the pool's slot policy
         */
        private Slots(@NotNull EntityAllocator<Order> allocator, @NotNull SlotList links) {
            this.allocator = allocator;
            this.pool      = allocator.getPool();
            this.links     = links;
        }
    }

    /**
     * Converts an order to its slot position, the link value that names it.
     *
     * @param order the order, or {@code null}
     * @return the slot position (order index {@code + 1}), or {@link SlotList#NONE} for {@code null}
     */
    private static int toPosition(@Nullable Order order) {
        return order == null ? SlotList.NONE : order.getIndex() + 1;
    }

    private final @NotNull OrderSlotPolicy slotPolicy;

    private @Nullable Slots slots;
    /**
     * The capacity the pool was established with: the initial order limit, unchanged by {@link #expandFreeList(int)}.
     */
    private int nativeCapacity;

    /**
     * Creates an {@link OrderPool} instance outside an engine game, over a pool of its own, with zeroed orders, all free: each order after the first
     * is inserted after the free-list head, so the free list runs {@code 0, capacity - 1, ..., 1}.
     *
     * @param capacity the order limit, positive
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public OrderPool(int capacity) {
        this();

        this.bind(new EntityAllocator<>(0, INDEX_BASE, this.createFactory(), this.slotPolicy, PoolGrowth.ON_REQUEST, List.of()));
        this.establishCapacity(capacity);
    }

    /**
     * Creates an {@link OrderPool} instance for an engine order pool that does not exist yet: the pool's factory ({@link #createFactory()}) and slot
     * policy ({@link #getSlotPolicy()}) create its slots, then the pool is bound to its allocator ({@link #bind}).
     */
    OrderPool() {
        this.slotPolicy = new OrderSlotPolicy();

        this.slots          = null;
        this.nativeCapacity = 0;
    }

    /**
     * @return the current number of order slots, including entries a free-list commit added
     */
    public int getCapacity() {
        return this.requireSlots().pool.getCapacity();
    }

    /**
     * @return the order limit the pool was established with; entries a free-list commit added do not raise it
     */
    public int getNativeCapacity() {
        return this.nativeCapacity;
    }

    /**
     * @return the number of allocated orders
     */
    public int getAllocatedCount() {
        return this.requireSlots().pool.getAllocatedCount();
    }

    /**
     * Returns the native capacity ({@link #getNativeCapacity()}) minus the allocated orders ({@link #getAllocatedCount()}). The result is negative
     * when more orders are allocated than the native capacity, which the entries added by a free-list commit allow.
     *
     * @return the free order count
     */
    public int getFreeCount() {
        return this.nativeCapacity - this.getAllocatedCount();
    }

    /**
     * @return the free head, or {@code null}
     */
    public @Nullable Order getFirstFreeOrder() {
        return this.getOrderAt(this.requireSlots().links.getFirst());
    }

    /**
     * @return the free tail, or {@code null}
     */
    public @Nullable Order getLastFreeOrder() {
        return this.getOrderAt(this.requireSlots().links.getLast());
    }

    /**
     * @param poolIndex the zero-based slot
     * @return the order in that slot
     */
    public @NotNull Order getOrder(int poolIndex) {
        return this.requireSlots().pool.get(poolIndex);
    }

    /**
     * @return the native slot policy of this pool, which keeps the links of the pool it initializes
     */
    @NotNull SlotPolicy getSlotPolicy() {
        return this.slotPolicy;
    }


    /**
     * Replaces the free list with {@code count + 1} fresh zeroed entries appended to the pool, as the EUD emulation's free-list commit does when a
     * map writes the classic free-list head: the pool grows by these entries, the first one becomes head and tail, then each further entry is
     * inserted after the head, giving {@code new[0], new[count], ..., new[1]} ({@link OrderSlotPolicy#append}). The entries free before leave the
     * free list; allocated entries return to the new list when freed.
     *
     * @param count the length of the classic chain the map built
     * @return the pool index of {@code new[0]}
     */
    public int expandFreeList(int count) {
        Slots bound = this.requireSlots();
        int first = bound.pool.getCapacity();

        bound.allocator.grow(first + count + 1);

        return first;
    }

    /**
     * Checks whether the pool is nearly full: the allocated orders reach the native capacity less its reserve, a tenth of the native capacity
     * truncated toward zero.
     *
     * @return {@code true} if at least {@code capacity - (int) (capacity * 0.1)} orders are allocated, {@code false} otherwise
     */
    public boolean isNearlyFull() {
        return this.getAllocatedCount() >= this.nativeCapacity - (int) (this.nativeCapacity * NEARLY_FULL_RESERVE_FRACTION);
    }

    /**
     * Checks whether a unit can still queue the Die order: it holds fewer than {@link GameRulesVersion#HIGHLIGHTED_ORDER_CAPACITY} highlighted queued
     * orders and the pool has a free order ({@link #getFreeCount()} is not zero).
     *
     * @param unit the unit
     * @return {@code true} if the unit can queue the Die order, {@code false} otherwise
     */
    public boolean canQueueDieOrder(@NotNull Unit unit) {
        return unit.getHighlightedOrderCount() < GameRulesVersion.HIGHLIGHTED_ORDER_CAPACITY && this.getFreeCount() != 0;
    }

    /**
     * Allocates the free-list head ({@link OrderSlotPolicy#unlink}) and copies the target fields of the order into it, masked to their stored
     * widths.
     *
     * @param orderId    the BYTE order ID
     * @param unitType   the WORD target unit type
     * @param positionX  the WORD target X coordinate
     * @param positionY  the WORD target Y coordinate
     * @param targetUnit the target unit, or {@code null}
     * @return the allocated order, or {@code null} when the pool is exhausted
     */
    public @Nullable Order allocate(int orderId, int unitType, int positionX, int positionY, @Nullable Unit targetUnit) {
        Order order = this.requireSlots().allocator.allocate();

        if (order == null) {
            return null;
        }

        order.setOrderId(orderId);
        order.unitType = unitType & WORD_MASK;
        order.setTargetX(positionX);
        order.setTargetY(positionY);
        order.setTargetUnit(targetUnit);

        return order;
    }

    /**
     * Appends an allocated order to a unit's queue, or inserts it after a queued predecessor, and counts it as highlighted when its
     * {@code orders.dat} highlight names a command icon.
     *
     * @param unit       the owning unit
     * @param order      the detached allocated order
     * @param after      the predecessor, or {@code null} to append
     * @param orderTypes the {@code orders.dat} columns
     * @throws IllegalStateException if the order is not allocated in this pool or already queued, or the predecessor belongs to another queue
     */
    public void enqueue(@NotNull Unit unit, @NotNull Order order, @Nullable Order after, @NotNull ScrOrderTypeView orderTypes) {
        this.requireAllocated(order);

        if (order.owner != null) {
            throw Exceptions.newIllegalStateException("The native order is already queued.");
        }

        if (after != null && after.owner != unit) {
            throw Exceptions.newIllegalStateException("The native order predecessor belongs to another queue.");
        }

        if (orderTypes.getHighlight(order.orderId) != ScrOrderTypeView.NO_HIGHLIGHT) {
            unit.setHighlightedOrderCount(unit.getHighlightedOrderCount() + 1);
        }

        Order predecessor = after == null ? unit.getLastOrder() : after;

        if (predecessor == null) {
            unit.setFirstOrder(order);
            unit.setLastOrder(order);

            order.setPrevious(null);
            order.setNext(null);
        } else {
            Order next = predecessor.getNext();

            order.setPrevious(predecessor);
            order.setNext(next);

            if (next == null) {
                unit.setLastOrder(order);
            } else {
                next.setPrevious(order);
            }

            predecessor.setNext(order);
        }

        order.owner = unit;
    }

    /**
     * Inserts an allocated order at the queue head, preserving reciprocal links.
     *
     * @param unit       the owning unit
     * @param order      the detached allocated order
     * @param orderTypes the {@code orders.dat} columns
     * @throws IllegalStateException if the order is not allocated in this pool or already queued
     */
    public void enqueueFront(@NotNull Unit unit, @NotNull Order order, @NotNull ScrOrderTypeView orderTypes) {
        this.requireAllocated(order);

        if (order.owner != null) {
            throw Exceptions.newIllegalStateException("The native order is already queued.");
        }

        if (orderTypes.getHighlight(order.orderId) != ScrOrderTypeView.NO_HIGHLIGHT) {
            unit.setHighlightedOrderCount(unit.getHighlightedOrderCount() + 1);
        }

        Order next = unit.getFirstOrder();

        order.setPrevious(null);
        order.setNext(next);

        if (next == null) {
            unit.setLastOrder(order);
        } else {
            next.setPrevious(order);
        }

        unit.setFirstOrder(order);

        order.owner = unit;
    }

    /**
     * Unlinks one queue member and returns it to the free list after the head ({@link OrderSlotPolicy#release}); the highlighted order count clamps
     * an underflow to {@code 0}.
     *
     * @param unit       the owning unit
     * @param order      the queued order
     * @param orderTypes the {@code orders.dat} columns
     * @throws IllegalStateException if the order is not allocated in this pool or does not belong to the unit
     */
    public void remove(@NotNull Unit unit, @NotNull Order order, @NotNull ScrOrderTypeView orderTypes) {
        this.requireAllocated(order);

        if (order.owner != unit) {
            throw Exceptions.newIllegalStateException("The native order does not belong to the unit.");
        }

        int highlightedCount = unit.getHighlightedOrderCount();

        if (orderTypes.getHighlight(order.orderId) != ScrOrderTypeView.NO_HIGHLIGHT) {
            highlightedCount = (highlightedCount - 1) & BYTE_MASK;
        }

        unit.setHighlightedOrderCount(highlightedCount == HIGHLIGHTED_COUNT_UNDERFLOW ? 0 : highlightedCount);

        Order previous = order.getPrevious();
        Order next = order.getNext();

        if (unit.getFirstOrder() == order) {
            unit.setFirstOrder(next);
        }

        if (unit.getLastOrder() == order) {
            unit.setLastOrder(previous);
        }

        if (previous != null) {
            previous.setNext(next);
        }

        if (next != null) {
            next.setPrevious(previous);
        }

        order.owner = null;

        this.requireSlots().allocator.free(order);
    }

    /**
     * Writes an order into its saved record, the classic {@code 20}-byte order of the order section, which keeps every slot, allocated or free, with
     * its stale fields and links.
     *
     * @param poolIndex  the zero-based slot
     * @param record     the record, little-endian, at offset {@code 0}
     * @param references the reference conversions of the game
     */
    public void writeSaveRecord(int poolIndex, @NotNull ByteBuffer record, @NotNull SaveReferences references) {
        Order order = this.getOrder(poolIndex);

        record.putInt(RECORD_PREVIOUS, references.encodeOrder(order.getPrevious()));
        record.putInt(RECORD_NEXT, references.encodeOrder(order.getNext()));
        record.put(RECORD_ORDER, (byte) order.orderId);
        record.putShort(RECORD_UNIT_TYPE, (short) order.unitType);
        record.putShort(RECORD_POSITION_X, (short) order.getTargetX());
        record.putShort(RECORD_POSITION_Y, (short) order.getTargetY());
        record.putInt(RECORD_TARGET, references.encodeUnit(order.getTargetUnit()));
    }

    /**
     * Reads an order from its saved record ({@link #writeSaveRecord}).
     *
     * @param poolIndex  the zero-based slot
     * @param record     the record, little-endian, at offset {@code 0}
     * @param references the reference conversions of the game
     */
    public void readSaveRecord(int poolIndex, @NotNull ByteBuffer record, @NotNull SaveReferences references) {
        Order order = this.getOrder(poolIndex);

        order.setPrevious(references.decodeOrder(record.getInt(RECORD_PREVIOUS)));
        order.setNext(references.decodeOrder(record.getInt(RECORD_NEXT)));
        order.setOrderId(Byte.toUnsignedInt(record.get(RECORD_ORDER)));
        order.unitType = Short.toUnsignedInt(record.getShort(RECORD_UNIT_TYPE));
        order.setTargetX(Short.toUnsignedInt(record.getShort(RECORD_POSITION_X)));
        order.setTargetY(Short.toUnsignedInt(record.getShort(RECORD_POSITION_Y)));
        order.setTargetUnit(references.decodeUnit(record.getInt(RECORD_TARGET)));
    }

    /**
     * Restores the free-list ends, allocation flags and queue ownership of a saved game: an order is allocated unless the free list holds it, and an
     * allocated order belongs to the unit whose queue holds it. The read links of every order are kept.
     *
     * @param firstFreeOrder the first free order, or {@code null}
     * @param lastFreeOrder  the last free order, or {@code null}
     * @param units          the unit pool, whose units' queues were read
     */
    public void restoreSavedLists(@Nullable Order firstFreeOrder, @Nullable Order lastFreeOrder, @NotNull UnitPool units) {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();
        int[] previousPositions = new int[capacity];
        int[] nextPositions = new int[capacity];
        boolean[] free = new boolean[capacity];

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            previousPositions[poolIndex] = bound.links.getPrevious(poolIndex + 1);
            nextPositions[poolIndex]     = bound.links.getNext(poolIndex + 1);
        }

        for (Order order = firstFreeOrder; order != null && !free[order.getIndex()]; order = order.getNext()) {
            free[order.getIndex()] = true;
        }

        bound.allocator.clear();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            Order order = bound.pool.get(poolIndex);

            if (!free[poolIndex]) {
                bound.allocator.restoreAllocated(poolIndex);
            }

            bound.links.setPrevious(poolIndex + 1, previousPositions[poolIndex]);
            bound.links.setNext(poolIndex + 1, nextPositions[poolIndex]);

            order.owner = null;
        }

        bound.links.setFirst(toPosition(firstFreeOrder));
        bound.links.setLast(toPosition(lastFreeOrder));

        for (int poolIndex = 1; poolIndex <= units.getCapacity(); poolIndex++) {
            Unit unit = units.getUnit(poolIndex);

            if (!units.isAllocated(poolIndex)) {
                continue;
            }

            for (Order order = unit.getFirstOrder(); order != null && order.owner == null; order = order.getNext()) {
                order.owner = unit;
            }
        }
    }

    /**
     * Writes the state of the pool that its orders and links do not hold: the native capacity, and the owner and target unit of every order.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();

        writer.writeInt(this.nativeCapacity);
        writer.writeInt(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            Order order = bound.pool.get(poolIndex);

            ScrSnapshotUtils.writeUnit(writer, order.owner);
            ScrSnapshotUtils.writeUnit(writer, order.targetUnit);
        }
    }

    /**
     * Reads the state written by {@link #writeSnapshot} into the pool, after its orders and the units were read.
     *
     * @param reader the reader of the snapshot
     * @param units  the unit pool of the game, or {@code null} if the game has none
     * @throws IOException if the snapshot ends, its native capacity or capacity differs from the pool's, or a unit names no unit of the game
     */
    void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable UnitPool units) throws IOException {
        Slots bound = this.requireSlots();
        int savedNativeCapacity = reader.readInt();

        if (savedNativeCapacity != this.nativeCapacity) {
            throw Exceptions.newIOException("The state snapshot has an order limit of {0}, the game {1}.", savedNativeCapacity, this.nativeCapacity);
        }

        int capacity = bound.pool.getCapacity();

        reader.readLength(capacity);

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            Order order = bound.pool.get(poolIndex);

            order.owner      = ScrSnapshotUtils.readUnit(reader, units);
            order.targetUnit = ScrSnapshotUtils.readUnit(reader, units);
        }
    }

    /**
     * Creates an {@link EntityFactory} instance of the orders of the pool's slots, each an order of this pool.
     *
     * @return the created {@link EntityFactory} instance
     */
    @NotNull EntityFactory<Order> createFactory() {
        return index -> new Order(this, index);
    }

    /**
     * Binds this pool to the allocator of its slots, created with this pool's factory and slot policy.
     *
     * @param allocator the allocator of the pool
     * @throws IllegalStateException if the pool is already bound
     */
    void bind(@NotNull EntityAllocator<Order> allocator) {
        if (this.slots != null) {
            throw Exceptions.newIllegalStateException("The order pool is already bound to its slots.");
        }

        this.slots = new Slots(allocator, this.slotPolicy.getLinks());
    }

    /**
     * Grows the empty slots of a bound pool to the order limit in the retained free-list order: slot {@code 0} heads the free list
     * {@code 0, capacity - 1, ..., 1}.
     *
     * @param capacity the order limit, positive
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the pool is not bound or already has slots
     */
    public void establishCapacity(int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Native order capacity must be positive.");
        }

        Slots bound = this.requireSlots();

        if (bound.pool.getCapacity() != 0) {
            throw Exceptions.newIllegalStateException("The native order capacity is established once.");
        }

        bound.allocator.grow(capacity);

        this.nativeCapacity = capacity;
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
            throw Exceptions.newIllegalStateException("The order pool is not bound to its slots yet.");
        }

        return bound;
    }

    /**
     * Returns the order a link names.
     *
     * @param position the slot position (order index {@code + 1}), or {@link SlotList#NONE}
     * @return the order, or {@code null} for {@link SlotList#NONE}
     */
    private @Nullable Order getOrderAt(int position) {
        return position == SlotList.NONE ? null : this.requireSlots().pool.get(position - 1);
    }

    private void requireAllocated(@NotNull Order order) {
        Slots bound = this.requireSlots();

        if (!bound.pool.contains(order) || !bound.pool.isAllocated(order.getIndex())) {
            throw Exceptions.newIllegalStateException("The native order is not allocated in this pool.");
        }
    }
}
