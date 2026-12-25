package org.fogofwarlabs.sc4j.scr.game.path;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Retains the route request owned by {@link UnitPath} and reused by every {@link LocalPathSearch} call.
 * <p>
 * The package-private fields form the search workspace and keep partial search results between calls: a search reads some of them, such as the
 * exclusion rectangle of a target unit, before it writes them. The path system writes the request into the state snapshot ({@link #writeSnapshot}).
 */
final class PathRequest {
    /**
     * The region slots of a path request (slots {@code 0} through {@code 49}).
     */
    static final int REGION_CAPACITY = 50;
    /**
     * The waypoint slots of a path request (slots {@code 0} through {@code 49}).
     */
    static final int WAYPOINT_CAPACITY = 50;

    /**
     * The multiplier that combines the fields of {@link #computeStateHash(int)}.
     */
    private static final int HASH_MULTIPLIER = 31;

    int sourcePosition;
    int destinationPosition;
    long targetUnitIndex;
    long exclusionRectangle;
    int adjustedDestination;

    byte incompleteRegionRoute;
    byte limitedLocalSearch;
    byte destinationReached;
    byte destinationAdjusted;

    short collisionLeft;
    short collisionTop;
    short collisionRight;
    short collisionBottom;

    short sourceRegion;
    short destinationRegion;
    short regionIndex;
    short regionCount;
    byte fullRegionCount;
    final short @NotNull [] regions;

    short waypointIndex;
    short waypointCount;
    final int @NotNull [] waypoints;

    short regionNodeCount;
    short localNodeCount;
    short regionMaximumHeapCount;
    short localMaximumHeapCount;

    /**
     * Creates a {@link PathRequest} instance with cleared fields and empty route slots.
     */
    PathRequest() {
        this.sourcePosition      = 0;
        this.destinationPosition = 0;
        this.targetUnitIndex     = 0L;
        this.exclusionRectangle  = 0L;
        this.adjustedDestination = 0;

        this.incompleteRegionRoute = 0;
        this.limitedLocalSearch    = 0;
        this.destinationReached    = 0;
        this.destinationAdjusted   = 0;

        this.collisionLeft   = 0;
        this.collisionTop    = 0;
        this.collisionRight  = 0;
        this.collisionBottom = 0;

        this.sourceRegion      = 0;
        this.destinationRegion = 0;
        this.regionIndex       = 0;
        this.regionCount       = 0;
        this.fullRegionCount   = 0;
        this.regions           = new short[REGION_CAPACITY];

        this.waypointIndex = 0;
        this.waypointCount = 0;
        this.waypoints     = new int[WAYPOINT_CAPACITY];

        this.regionNodeCount        = 0;
        this.localNodeCount         = 0;
        this.regionMaximumHeapCount = 0;
        this.localMaximumHeapCount  = 0;
    }

    /**
     * @param index the region slot from {@code 0} through {@code 49}
     * @return the retained signed region WORD
     * @throws ArrayIndexOutOfBoundsException if the slot is outside the region route
     */
    int getRegion(int index) {
        return this.regions[index];
    }

    /**
     * Sets a region slot, narrowed to a WORD.
     *
     * @param index the region slot from {@code 0} through {@code 49}
     * @param value the region
     * @throws ArrayIndexOutOfBoundsException if the slot is outside the region route
     */
    void setRegion(int index, int value) {
        this.regions[index] = (short) value;
    }

    /**
     * @param index the waypoint slot from {@code 0} through {@code 49}
     * @return the packed horizontal and vertical WORD coordinates
     * @throws ArrayIndexOutOfBoundsException if the slot is outside the waypoint route
     */
    int getWaypoint(int index) {
        return this.waypoints[index];
    }

    /**
     * Sets a waypoint slot.
     *
     * @param index the waypoint slot from {@code 0} through {@code 49}
     * @param value the packed horizontal and vertical WORD coordinates
     * @throws ArrayIndexOutOfBoundsException if the slot is outside the waypoint route
     */
    void setWaypoint(int index, int value) {
        this.waypoints[index] = value;
    }

    /**
     * Writes every field of the request.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.sourcePosition);
        writer.writeInt(this.destinationPosition);
        writer.writeLong(this.targetUnitIndex);
        writer.writeLong(this.exclusionRectangle);
        writer.writeInt(this.adjustedDestination);

        writer.writeInt(this.incompleteRegionRoute);
        writer.writeInt(this.limitedLocalSearch);
        writer.writeInt(this.destinationReached);
        writer.writeInt(this.destinationAdjusted);

        writer.writeInt(this.collisionLeft);
        writer.writeInt(this.collisionTop);
        writer.writeInt(this.collisionRight);
        writer.writeInt(this.collisionBottom);

        writer.writeInt(this.sourceRegion);
        writer.writeInt(this.destinationRegion);
        writer.writeInt(this.regionIndex);
        writer.writeInt(this.regionCount);
        writer.writeInt(this.fullRegionCount);
        writer.writeShorts(this.regions);

        writer.writeInt(this.waypointIndex);
        writer.writeInt(this.waypointCount);
        writer.writeInts(this.waypoints);

        writer.writeInt(this.regionNodeCount);
        writer.writeInt(this.localNodeCount);
        writer.writeInt(this.regionMaximumHeapCount);
        writer.writeInt(this.localMaximumHeapCount);
    }

    /**
     * Reads the fields written by {@link #writeSnapshot} back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds route slots of another capacity
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.sourcePosition      = reader.readInt();
        this.destinationPosition = reader.readInt();
        this.targetUnitIndex     = reader.readLong();
        this.exclusionRectangle  = reader.readLong();
        this.adjustedDestination = reader.readInt();

        this.incompleteRegionRoute = (byte) reader.readInt();
        this.limitedLocalSearch    = (byte) reader.readInt();
        this.destinationReached    = (byte) reader.readInt();
        this.destinationAdjusted   = (byte) reader.readInt();

        this.collisionLeft   = (short) reader.readInt();
        this.collisionTop    = (short) reader.readInt();
        this.collisionRight  = (short) reader.readInt();
        this.collisionBottom = (short) reader.readInt();

        this.sourceRegion      = (short) reader.readInt();
        this.destinationRegion = (short) reader.readInt();
        this.regionIndex       = (short) reader.readInt();
        this.regionCount       = (short) reader.readInt();
        this.fullRegionCount   = (byte) reader.readInt();
        reader.readShorts(this.regions);

        this.waypointIndex = (short) reader.readInt();
        this.waypointCount = (short) reader.readInt();
        reader.readInts(this.waypoints);

        this.regionNodeCount        = (short) reader.readInt();
        this.localNodeCount         = (short) reader.readInt();
        this.regionMaximumHeapCount = (short) reader.readInt();
        this.localMaximumHeapCount  = (short) reader.readInt();
    }

    /**
     * Adds every field written by {@link #writeSnapshot} to a diagnostic hash, in the same order.
     *
     * @param hash the previous hash
     * @return the updated hash
     */
    int computeStateHash(int hash) {
        hash = HASH_MULTIPLIER * hash + this.sourcePosition;
        hash = HASH_MULTIPLIER * hash + this.destinationPosition;
        hash = HASH_MULTIPLIER * hash + Long.hashCode(this.targetUnitIndex);
        hash = HASH_MULTIPLIER * hash + Long.hashCode(this.exclusionRectangle);
        hash = HASH_MULTIPLIER * hash + this.adjustedDestination;

        hash = HASH_MULTIPLIER * hash + this.incompleteRegionRoute;
        hash = HASH_MULTIPLIER * hash + this.limitedLocalSearch;
        hash = HASH_MULTIPLIER * hash + this.destinationReached;
        hash = HASH_MULTIPLIER * hash + this.destinationAdjusted;

        hash = HASH_MULTIPLIER * hash + this.collisionLeft;
        hash = HASH_MULTIPLIER * hash + this.collisionTop;
        hash = HASH_MULTIPLIER * hash + this.collisionRight;
        hash = HASH_MULTIPLIER * hash + this.collisionBottom;

        hash = HASH_MULTIPLIER * hash + this.sourceRegion;
        hash = HASH_MULTIPLIER * hash + this.destinationRegion;
        hash = HASH_MULTIPLIER * hash + this.regionIndex;
        hash = HASH_MULTIPLIER * hash + this.regionCount;
        hash = HASH_MULTIPLIER * hash + this.fullRegionCount;

        for (short region : this.regions) {
            hash = HASH_MULTIPLIER * hash + region;
        }

        hash = HASH_MULTIPLIER * hash + this.waypointIndex;
        hash = HASH_MULTIPLIER * hash + this.waypointCount;
        hash = LocalPathSearch.hashInts(hash, this.waypoints);

        hash = HASH_MULTIPLIER * hash + this.regionNodeCount;
        hash = HASH_MULTIPLIER * hash + this.localNodeCount;
        hash = HASH_MULTIPLIER * hash + this.regionMaximumHeapCount;

        return HASH_MULTIPLIER * hash + this.localMaximumHeapCount;
    }
}
