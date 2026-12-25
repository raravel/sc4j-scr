package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Holds the replay production records of the units of the replay owners.
 * <p>
 * The registry starts without owners and populates them after the map units are created ({@link #populateReplayOwners}). It flags the
 * subscriber effects that are not delivered ({@link #hasPendingSubscriberEffects}).
 */
public final class UnitRegistry {
    /**
     * The unit types below {@code 32} that the registry skips: the Goliath turret, the Siege Tank turret, the sieged
     * Siege Tank and its turret.
     */
    private static final int SKIPPED_TYPES = 0xC0000050;
    /**
     * The last unit type that {@link #SKIPPED_TYPES} covers.
     */
    private static final int SKIPPED_TYPES_LAST = 31;

    /**
     * The bus node of the replay subscriber.
     */
    private static final int REPLAY_BUS_NODE = 1;
    /**
     * The record flag that enables the bound replay subscriber.
     */
    private static final int SUBSCRIBER_ENABLED_FLAG = 0x80;
    /**
     * The mask of the decoded record ID and type WORDs.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The multiplier of the state hash.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The number of values a production event is written as in the state snapshot.
     */
    private static final int EVENT_VALUES = 5;

    /**
     * Holds the numeric fields of a production event ({@code OnBuildingUnitUpdated}).
     * <p>
     * The event keeps its durations in frames; the millisecond durations are the frames times the registry's frame duration.
     */
    public static final class ProductionEvent {
        private final int handle;
        private final int owner;
        private final int unitType;

        private final int totalFrames;
        private final int remainingFrames;
        private final int frameDuration;

        private ProductionEvent(int handle, int owner, int unitType, int totalFrames, int remainingFrames, int frameDuration) {
            this.handle   = handle;
            this.owner    = owner;
            this.unitType = unitType;

            this.totalFrames     = totalFrames;
            this.remainingFrames = remainingFrames;
            this.frameDuration   = frameDuration;
        }

        /**
         * @return the unit handle
         */
        public int getHandle() {
            return this.handle;
        }

        /**
         * @return the player slot of the owner
         */
        public int getOwner() {
            return this.owner;
        }

        /**
         * @return the produced unit type
         */
        public int getUnitType() {
            return this.unitType;
        }

        /**
         * @return {@code true} if the event is completed, which every retained event is, {@code false} otherwise
         */
        public boolean isDone() {
            return true;
        }

        /**
         * @return the signed total duration in milliseconds: the build time in frames times the frame duration
         */
        public int getTotalMilliseconds() {
            return this.totalFrames * this.frameDuration;
        }

        /**
         * @return the signed remaining duration in milliseconds: the remaining build time in frames times the frame duration
         */
        public int getRemainingMilliseconds() {
            return this.remainingFrames * this.frameDuration;
        }
    }

    /**
     * Holds the completed production events in completion order, as {@link #EVENT_VALUES} values each.
     * <p>
     * The events fill blocks of {@link #BLOCK_EVENTS} events. A full block is sealed and never changes again: a state snapshot keeps it by
     * reference ({@link StateSnapshotWriter#writeConstantBytes}), and the state hash mixes the hash of its values computed when it was sealed. The
     * events after the last sealed block stay in the open block.
     */
    private static final class ProductionEventSequence {
        /**
         * The number of events of a block.
         */
        private static final int BLOCK_EVENTS = 4096;
        /**
         * The number of values of a block.
         */
        private static final int BLOCK_VALUES = BLOCK_EVENTS * EVENT_VALUES;
        /**
         * The number of bytes of a sealed block.
         */
        private static final int BLOCK_BYTES = BLOCK_VALUES * Integer.BYTES;
        /**
         * The factor of the hash preceding a sealed block: {@link #HASH_MULTIPLIER} to the power of {@link #BLOCK_VALUES}.
         */
        private static final int BLOCK_HASH_FACTOR = computePower(HASH_MULTIPLIER, BLOCK_VALUES);

        /**
         * Big-endian {@code int} access to the values of a sealed block.
         */
        private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);

        /**
         * Computes a power in {@code int} arithmetic, which wraps as the state hash does.
         *
         * @param base     the base
         * @param exponent the exponent, {@code 0} or more
         * @return the base to the power of the exponent
         */
        private static int computePower(int base, int exponent) {
            int power = 1;

            for (int step = 0; step < exponent; step++) {
                power *= base;
            }

            return power;
        }

        /**
         * Computes the hash of the values of a sealed block as {@link #mixInto} mixes them into a hash of {@code 0}.
         *
         * @param values the values of the block
         * @return the hash of the values
         */
        private static int computeBlockHash(byte @NotNull [] values) {
            int hash = 0;

            for (int offset = 0; offset < values.length; offset += Integer.BYTES) {
                hash = HASH_MULTIPLIER * hash + (int) INTS.get(values, offset);
            }

            return hash;
        }


        /**
         * The sealed blocks, {@link #BLOCK_BYTES} bytes of values each, and the hash of the values of each ({@link #computeBlockHash}).
         */
        private final @NotNull List<byte @NotNull []> blocks;
        private int @NotNull [] blockHashes;

        /**
         * The values of the open block and the number of them in use.
         */
        private final int @NotNull [] openValues;
        private int openLength;

        /**
         * Creates a {@link ProductionEventSequence} instance without events.
         */
        ProductionEventSequence() {
            this.blocks      = new ArrayList<>();
            this.blockHashes = new int[0];

            this.openValues = new int[BLOCK_VALUES];
            this.openLength = 0;
        }

        /**
         * @return the number of events
         */
        int size() {
            return this.blocks.size() * BLOCK_EVENTS + this.openLength / EVENT_VALUES;
        }

        /**
         * @return {@code true} if the sequence has no event, {@code false} otherwise
         */
        boolean isEmpty() {
            return this.blocks.isEmpty() && this.openLength == 0;
        }

        /**
         * Returns an event.
         *
         * @param index         the event index
         * @param frameDuration the frame duration of the returned event
         * @return the event
         * @throws IndexOutOfBoundsException if the index is not below the number of events
         */
        @NotNull ProductionEvent get(int index, int frameDuration) {
            Objects.checkIndex(index, this.size());

            int block = index / BLOCK_EVENTS;
            int offset = (index % BLOCK_EVENTS) * EVENT_VALUES;

            if (block == this.blocks.size()) {
                int[] open = this.openValues;

                return new ProductionEvent(open[offset], open[offset + 1], open[offset + 2], open[offset + 3], open[offset + 4], frameDuration);
            }

            byte[] values = this.blocks.get(block);
            int position = offset * Integer.BYTES;

            return new ProductionEvent((int) INTS.get(values, position), (int) INTS.get(values, position + Integer.BYTES),
                                       (int) INTS.get(values, position + 2 * Integer.BYTES), (int) INTS.get(values, position + 3 * Integer.BYTES),
                                       (int) INTS.get(values, position + 4 * Integer.BYTES), frameDuration);
        }


        /**
         * Appends an event, and seals the open block once it is full.
         *
         * @param event the event
         */
        void add(@NotNull ProductionEvent event) {
            int offset = this.openLength;

            this.openValues[offset]     = event.handle;
            this.openValues[offset + 1] = event.owner;
            this.openValues[offset + 2] = event.unitType;
            this.openValues[offset + 3] = event.totalFrames;
            this.openValues[offset + 4] = event.remainingFrames;

            this.openLength = offset + EVENT_VALUES;

            if (this.openLength == BLOCK_VALUES) {
                this.sealOpenBlock();
            }
        }

        /**
         * Mixes the values of the events in order into a hash, each as {@code HASH_MULTIPLIER * hash + value}.
         *
         * @param hash the preceding hash
         * @return the hash including the events
         */
        int mixInto(int hash) {
            for (int block = 0; block < this.blocks.size(); block++) {
                hash = BLOCK_HASH_FACTOR * hash + this.blockHashes[block];
            }

            for (int offset = 0; offset < this.openLength; offset++) {
                hash = HASH_MULTIPLIER * hash + this.openValues[offset];
            }

            return hash;
        }

        /**
         * Writes the sealed blocks as constant arrays and the values of the open block.
         *
         * @param writer the writer of the snapshot
         */
        void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.blocks.size());

            for (byte[] block : this.blocks) {
                writer.writeConstantBytes(block);
            }

            writer.writeInt(this.openLength);

            for (int offset = 0; offset < this.openLength; offset++) {
                writer.writeInt(this.openValues[offset]);
            }
        }

        /**
         * Reads the events written by {@link #writeSnapshot} back, replacing the current events. A sealed block that is the block this sequence
         * holds at the same index keeps its hash.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends or holds a malformed block or open block
         */
        void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            int blockCount = reader.readInt();

            if (blockCount < 0) {
                throw Exceptions.newIOException("The state snapshot holds {0} production event blocks.", blockCount);
            }

            List<byte[]> readBlocks = new ArrayList<>();
            int[] readHashes = new int[blockCount];

            for (int block = 0; block < blockCount; block++) {
                byte[] values = reader.readConstantBytes();

                if (values.length != BLOCK_BYTES) {
                    throw Exceptions.newIOException("The state snapshot holds a production event block of {0} bytes.", values.length);
                }

                boolean held = block < this.blocks.size() && this.blocks.get(block) == values;

                readBlocks.add(values);
                readHashes[block] = held ? this.blockHashes[block] : computeBlockHash(values);
            }

            int[] open = reader.readIntArray();

            if (open.length % EVENT_VALUES != 0 || open.length >= BLOCK_VALUES) {
                throw Exceptions.newIOException("The state snapshot holds an open production event block of {0} values.", open.length);
            }

            this.blocks.clear();
            this.blocks.addAll(readBlocks);
            this.blockHashes = readHashes;

            System.arraycopy(open, 0, this.openValues, 0, open.length);
            this.openLength = open.length;
        }

        /**
         * Seals the full open block: encodes its values as a constant array and computes their hash.
         */
        private void sealOpenBlock() {
            byte[] block = new byte[BLOCK_BYTES];

            for (int offset = 0; offset < BLOCK_VALUES; offset++) {
                INTS.set(block, offset * Integer.BYTES, this.openValues[offset]);
            }

            int count = this.blocks.size();

            this.blocks.add(block);
            this.blockHashes        = Arrays.copyOf(this.blockHashes, count + 1);
            this.blockHashes[count] = computeBlockHash(block);

            this.openLength = 0;
        }
    }


    /**
     * Encodes production events as {@link #EVENT_VALUES} values each: handle, owner, unit type, total and remaining build time in frames.
     *
     * @param events the events
     * @return the encoded values
     */
    private static int @NotNull [] encodeEvents(@NotNull List<@NotNull ProductionEvent> events) {
        int[] values = new int[events.size() * EVENT_VALUES];

        for (int index = 0; index < events.size(); index++) {
            ProductionEvent event = events.get(index);
            int offset = index * EVENT_VALUES;

            values[offset]     = event.handle;
            values[offset + 1] = event.owner;
            values[offset + 2] = event.unitType;
            values[offset + 3] = event.totalFrames;
            values[offset + 4] = event.remainingFrames;
        }

        return values;
    }

    /**
     * Decodes production events encoded by {@link #encodeEvents}, replacing the events of a list.
     *
     * @param values        the encoded values
     * @param frameDuration the frame duration of the decoded events
     * @param events        receives the events
     * @throws IOException if the values are no whole number of events
     */
    private static void decodeEvents(int @NotNull [] values, int frameDuration, @NotNull List<@NotNull ProductionEvent> events) throws IOException {
        if (values.length % EVENT_VALUES != 0) {
            throw Exceptions.newIOException("The state snapshot holds a production event list of {0} values.", values.length);
        }

        events.clear();

        for (int offset = 0; offset < values.length; offset += EVENT_VALUES) {
            events.add(new ProductionEvent(values[offset], values[offset + 1], values[offset + 2], values[offset + 3], values[offset + 4], frameDuration));
        }
    }


    private final @NotNull UnitPool unitPool;

    private @Nullable ScrUnitTypeView units;
    private int frameDuration;

    private boolean initializationActive;
    private boolean replayOwnersInitialized;
    private final boolean @NotNull [] owners;

    private final @NotNull List<@NotNull List<@NotNull ProductionEvent>> pendingUnits;
    private final @NotNull ProductionEventSequence productionEvents;

    private boolean pendingSubscriberEffects;
    private boolean replaySubscriberBound;
    private int subscriberRecordFlags;
    private int subscriberRecordType;

    /**
     * Creates a {@link UnitRegistry} instance without owners, in its initialization phase.
     *
     * @param unitPool the unit pool of the game
     */
    public UnitRegistry(@NotNull UnitPool unitPool) {
        this.unitPool = unitPool;

        this.units         = null;
        this.frameDuration = 0;

        this.initializationActive    = true;
        this.replayOwnersInitialized = false;
        this.owners                  = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        this.pendingUnits     = new ArrayList<>();
        this.productionEvents = new ProductionEventSequence();

        this.pendingSubscriberEffects = false;
        this.replaySubscriberBound    = false;
        this.subscriberRecordFlags    = 0;
        this.subscriberRecordType     = 0;

        for (int owner = 0; owner < PlayerTable.PLAYABLE_PLAYER_SLOTS; owner++) {
            this.pendingUnits.add(new ArrayList<>());
        }
    }

    /**
     * @return {@code true} if the initialization phase is active, {@code false} otherwise
     */
    public boolean isInitializationActive() {
        return this.initializationActive;
    }

    /**
     * @return {@code true} if the replay owner records have been populated, {@code false} otherwise
     */
    public boolean hasReplayOwners() {
        return this.replayOwnersInitialized;
    }

    /**
     * @param owner the player slot
     * @return the number of pending production records
     */
    public int getPendingProductionCount(int owner) {
        return this.pendingUnits.get(owner).size();
    }

    /**
     * @return the number of stored completed production events
     */
    public int getProductionEventCount() {
        return this.productionEvents.size();
    }

    /**
     * @param index the event sequence index
     * @return the stored production event
     */
    public @NotNull ProductionEvent getProductionEvent(int index) {
        return this.productionEvents.get(index, this.frameDuration);
    }

    /**
     * @return {@code true} if the replay subscriber has a decoded UI record, {@code false} otherwise
     */
    public boolean isReplaySubscriberBound() {
        return this.replaySubscriberBound;
    }

    /**
     * @return the bound UI record flags with the enable flag set
     * @throws IllegalStateException if no UI record is bound
     */
    public int getSubscriberRecordFlags() {
        if (!this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("The replay subscriber has no bound UI record.");
        }

        return this.subscriberRecordFlags;
    }

    /**
     * @return the bound UI record type that selects the dispatched events
     * @throws IllegalStateException if no UI record is bound
     */
    public int getSubscriberRecordType() {
        if (!this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("The replay subscriber has no bound UI record.");
        }

        return this.subscriberRecordType;
    }

    /**
     * @return {@code true} if subscriber initialization, name resolution or delivery remains pending, {@code false} otherwise
     */
    public boolean hasPendingSubscriberEffects() {
        return this.pendingSubscriberEffects;
    }


    /**
     * Ends the initialization phase, after which the registry accepts units only once its owners are populated.
     */
    public void finishInitialization() {
        this.initializationActive = false;
    }

    /**
     * Registers a stored unit of a replay owner as a pending production record.
     *
     * @param unit             the stored unit
     * @param includeCompleted whether a completed unit is registered too
     * @throws IllegalStateException    if the owners were not populated after the initialization phase ended
     * @throws IllegalArgumentException if the unit does not belong to the registry's pool
     */
    public void registerStoredUnit(@NotNull Unit unit, boolean includeCompleted) {
        if (!this.initializationActive && !this.replayOwnersInitialized) {
            throw Exceptions.newIllegalStateException("The game start populates the registry owners before the first frame.");
        }

        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) != 0 && !includeCompleted) {
            return;
        }

        if (this.unitPool.getUnit(unit.getIndex()) != unit) {
            throw Exceptions.newIllegalArgumentException("The unit does not belong to the registry's unit pool.");
        }

        int handle = this.unitPool.getHandle(unit.getIndex());
        int owner = unit.getOwnerIndex();

        if (!this.replayOwnersInitialized || owner >= this.owners.length || !this.owners[owner]) {
            return;
        }

        ScrUnitTypeView units = this.units;

        if (units == null) {
            throw Exceptions.newIllegalStateException("The replay owners are populated together with the unit type table.");
        }

        int unitType = UnitQueries.getDisplayedType(units, unit);

        if (units.isEgg(unitType)) {
            unitType = UnitQueries.getQueuedType(unit);
        }

        if (unitType <= SKIPPED_TYPES_LAST && (SKIPPED_TYPES & 1 << unitType) != 0) {
            return;
        }

        this.pendingUnits.get(owner).add(new ProductionEvent(handle, owner, unitType,
                                                             UnitQueries.getBuildTime(units, unit), unit.getRemainingBuildTime(),
                                                             this.frameDuration));
    }

    /**
     * Moves a matching pending production record to the completed event sequence.
     *
     * @param unit the completed unit
     * @throws IllegalStateException    if the owners were not populated after the initialization phase ended
     * @throws IllegalArgumentException if the unit does not belong to the registry's pool
     */
    public void completeUnit(@NotNull Unit unit) {
        if (!this.initializationActive && !this.replayOwnersInitialized) {
            throw Exceptions.newIllegalStateException("The game start populates the registry owners before the first frame.");
        }

        if (this.unitPool.getUnit(unit.getIndex()) != unit) {
            throw Exceptions.newIllegalArgumentException("The unit does not belong to the registry's unit pool.");
        }

        int handle = this.unitPool.getHandle(unit.getIndex());
        int owner = unit.getOwnerIndex();

        if (!this.replayOwnersInitialized || owner >= this.owners.length || !this.owners[owner]) {
            return;
        }

        List<ProductionEvent> pending = this.pendingUnits.get(owner);

        for (int recordIndex = 0; recordIndex < pending.size(); recordIndex++) {
            if (pending.get(recordIndex).handle != handle) {
                continue;
            }

            this.productionEvents.add(pending.remove(recordIndex));

            this.pendingSubscriberEffects = true;

            return;
        }
    }

    /**
     * Initializes replay owner records from the completed initial world before the first frame.
     * <p>
     * The registry must still be in its initialization phase and use the game's unit pool. Research, upgrades,
     * construction, repair and training must not have started.
     *
     * @param game          the game containing the initial player records and created units
     * @param frameDuration the duration of one frame in milliseconds
     * @throws IllegalStateException if the registry is already initialized, uses a different unit pool, or research, upgrades, construction, repair or training is active
     * @throws NullPointerException  if the world was built without game data
     */
    public void populateReplayOwners(@NotNull Game game, int frameDuration) {
        if (!this.initializationActive || this.replayOwnersInitialized || game.getUnitSystem().getUnitPool() != this.unitPool) {
            throw Exceptions.newIllegalStateException("Replay owner population requires the initialization phase and the game's unit pool.");
        }

        int unitIndex = this.unitPool.getFirstCreatedIndex(true);

        while (unitIndex != 0) {
            Unit unit = this.unitPool.getUnit(unitIndex);

            if (UnitQueries.isGroundedBuilding(unit) &&
                (unit.getResearchType() != ScrTechIds.NONE || unit.getUpgradeType() != ScrUpgradeIds.NONE)) {
                throw Exceptions.newIllegalStateException("No research or upgrade runs before the first frame.");
            }

            int primary = unit.getPrimaryOrder();
            int secondary = unit.getSecondaryOrder();

            if ((primary == ScrOrderIds.PLACE_BUILDING || primary == ScrOrderIds.CONSTRUCTING_BUILDING ||
                 primary == ScrOrderIds.REPAIR ||
                 primary == ScrOrderIds.PLACE_PROTOSS_BUILDING && UnitQueries.isGroundedBuilding(unit)) &&
                unit.hasOrderTarget()) {
                throw Exceptions.newIllegalStateException("No construction or repair runs before the first frame.");
            }

            if ((secondary == ScrOrderIds.TRAIN || secondary == ScrOrderIds.TRAIN_FIGHTER ||
                 secondary == ScrOrderIds.BUILD_ADDON && UnitQueries.isGroundedBuilding(unit)) &&
                unit.hasCurrentBuildUnit()) {
                throw Exceptions.newIllegalStateException("No training runs before the first frame.");
            }

            unitIndex = this.unitPool.getNextCreatedIndex(unitIndex);
        }

        for (int owner = 0; owner < this.owners.length; owner++) {
            Player player = game.getPlayerTable().getPlayer(owner);

            this.owners[owner] = player != null && (player.getType() == PlayerTypes.COMPUTER || player.getType() == PlayerTypes.HUMAN);
        }

        this.units                    = game.requireGameData().getUnitTypes();
        this.frameDuration            = frameDuration;
        this.replayOwnersInitialized  = true;
        this.initializationActive     = false;
        this.pendingSubscriberEffects = true;
    }

    /**
     * Binds the replay bus node to its decoded BroadcastObserver UI record.
     * <p>
     * The binding registers node {@code 1}, matches the record ID WORD and sets the record's enable flag. The caller decodes the record.
     *
     * @param recordId    the decoded record ID WORD
     * @param recordType  the decoded record type WORD
     * @param recordFlags the decoded record flags DWORD
     * @throws IllegalStateException    if the owners are not populated or the bus node is already bound
     * @throws IllegalArgumentException if the record does not match bus node {@code 1}
     */
    public void bindReplaySubscriber(int recordId, int recordType, int recordFlags) {
        if (!this.replayOwnersInitialized || this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("Replay subscriber binding requires populated owners and an unbound bus node.");
        }

        if ((recordId & WORD_MASK) != REPLAY_BUS_NODE) {
            throw Exceptions.newIllegalArgumentException("The decoded BroadcastObserver record does not match replay bus node {0}.", REPLAY_BUS_NODE);
        }

        this.subscriberRecordFlags    = recordFlags | SUBSCRIBER_ENABLED_FLAG;
        this.subscriberRecordType     = recordType & WORD_MASK;
        this.replaySubscriberBound    = true;
        this.pendingSubscriberEffects = !this.productionEvents.isEmpty();
    }

    /**
     * Writes the registry state: whether the unit types are bound, the frame duration, the registry phase, the owner flags, the pending and the
     * completed production events and the subscriber state.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writePresence(this.units);
        writer.writeInt(this.frameDuration);

        writer.writeBoolean(this.initializationActive);
        writer.writeBoolean(this.replayOwnersInitialized);
        writer.writeBooleans(this.owners);

        for (List<ProductionEvent> pending : this.pendingUnits) {
            writer.writeInts(encodeEvents(pending));
        }

        this.productionEvents.writeSnapshot(writer);

        writer.writeBoolean(this.pendingSubscriberEffects);
        writer.writeBoolean(this.replaySubscriberBound);
        writer.writeInt(this.subscriberRecordFlags);
        writer.writeInt(this.subscriberRecordType);
    }

    /**
     * Reads the registry state written by {@link #writeSnapshot} back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @param units  the unit type table of the game, bound again if the snapshot holds bound unit types, or {@code null} if the game has none
     * @throws IOException if the snapshot ends, holds bound unit types without a unit type table or holds a malformed production event list
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable ScrUnitTypeView units) throws IOException {
        boolean unitsBound = reader.readBoolean();

        if (unitsBound && units == null) {
            throw Exceptions.newIOException("The state snapshot holds bound unit types, which the game does not have.");
        }

        this.units         = unitsBound ? units : null;
        this.frameDuration = reader.readInt();

        this.initializationActive    = reader.readBoolean();
        this.replayOwnersInitialized = reader.readBoolean();
        reader.readBooleans(this.owners);

        for (List<ProductionEvent> pending : this.pendingUnits) {
            decodeEvents(reader.readIntArray(), this.frameDuration, pending);
        }

        this.productionEvents.readSnapshot(reader);

        this.pendingSubscriberEffects = reader.readBoolean();
        this.replaySubscriberBound    = reader.readBoolean();
        this.subscriberRecordFlags    = reader.readInt();
        this.subscriberRecordType     = reader.readInt();
    }

    /**
     * Mixes the registry phase, the subscriber state, the owner flags and the production records into a state hash.
     * <p>
     * The records are mixed with their build times in frames. The frame duration, which depends on the game speed or the playback speed, stays
     * out.
     *
     * @param hash the preceding state hash
     * @return the hash including the registry state
     */
    public int computeStateHash(int hash) {
        hash = HASH_MULTIPLIER * (HASH_MULTIPLIER * (HASH_MULTIPLIER * hash)) + (this.initializationActive ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.replayOwnersInitialized ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.pendingSubscriberEffects ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.replaySubscriberBound ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + this.subscriberRecordFlags;
        hash = HASH_MULTIPLIER * hash + this.subscriberRecordType;

        for (int owner = 0; owner < this.owners.length; owner++) {
            hash = HASH_MULTIPLIER * hash + (this.owners[owner] ? 1 : 0);
            hash = HASH_MULTIPLIER * hash + this.pendingUnits.get(owner).size();

            for (ProductionEvent pending : this.pendingUnits.get(owner)) {
                hash = HASH_MULTIPLIER * hash + pending.handle;
                hash = HASH_MULTIPLIER * hash + pending.totalFrames;
                hash = HASH_MULTIPLIER * hash + pending.remainingFrames;
                hash = HASH_MULTIPLIER * hash + pending.unitType;
            }
        }

        return this.productionEvents.mixInto(hash);
    }
}
