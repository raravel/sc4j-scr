package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocation;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * One location of a game: the current pixel rectangle, name string and elevation flags of a map location ({@link MapLocation}), which Move
 * Location and EUD writes change.
 * <p>
 * Bounds are the raw DWORDs of the record and may be inverted or out of the map; callers apply their masks. It is the {@link WorldRegion} that
 * {@link TriggerLocations#resolve} returns for the map location of the same index, and it reads its current bounds on every query.
 */
public final class TriggerLocation implements WorldRegion {
    /**
     * The mask of the low WORD.
     */
    private static final int WORD_MASK = 0xFFFF;

    private final int index;

    private int left;
    private int top;
    private int right;
    private int bottom;

    private int stringIndex;
    private int elevationFlags;

    /**
     * Creates a {@link TriggerLocation} instance with empty bounds, string and flags.
     *
     * @param index the zero-based index of the location in the {@code MRGN} section
     */
    TriggerLocation(int index) {
        this.index = index;

        this.left   = 0;
        this.top    = 0;
        this.right  = 0;
        this.bottom = 0;

        this.stringIndex    = 0;
        this.elevationFlags = 0;
    }

    /**
     * @return the zero-based index of the location in the {@code MRGN} section
     */
    public int getIndex() {
        return this.index;
    }

    /**
     * @return the left bound DWORD
     */
    public int getLeft() {
        return this.left;
    }

    void setLeft(int left) {
        this.left = left;
    }

    /**
     * @return the top bound DWORD
     */
    public int getTop() {
        return this.top;
    }

    void setTop(int top) {
        this.top = top;
    }

    /**
     * @return the right bound DWORD
     */
    public int getRight() {
        return this.right;
    }

    void setRight(int right) {
        this.right = right;
    }

    /**
     * @return the bottom bound DWORD
     */
    public int getBottom() {
        return this.bottom;
    }

    void setBottom(int bottom) {
        this.bottom = bottom;
    }

    /**
     * @return the x coordinate of the point units are created at in the region, usually its center
     */
    @Override
    public int getCenterX() {
        return (this.left + this.right) / 2;
    }

    /**
     * @return the y coordinate of the point units are created at in the region, usually its center
     */
    @Override
    public int getCenterY() {
        return (this.top + this.bottom) / 2;
    }

    /**
     * @return the location-name string WORD of the record
     */
    public int getStringIndex() {
        return this.stringIndex;
    }

    void setStringIndex(int stringIndex) {
        this.stringIndex = stringIndex & WORD_MASK;
    }

    /**
     * @return the elevation flag WORD of the record
     */
    public int getElevationFlags() {
        return this.elevationFlags;
    }

    /**
     * Sets the elevation flag WORD, as an EUD write of the location table does: a set bit leaves the units at its elevation out of the
     * location (bits {@code 0..2} the low, middle and high ground, bits {@code 3..5} the air above them).
     *
     * @param elevationFlags the flags, truncated to a WORD
     */
    public void setElevationFlags(int elevationFlags) {
        this.elevationFlags = elevationFlags & WORD_MASK;
    }


    /**
     * Checks whether a point lies in the region.
     *
     * @param x the x coordinate
     * @param y the y coordinate
     * @return {@code true} if the point lies in the region, {@code false} otherwise
     */
    @Override
    public boolean contains(int x, int y) {
        return MapLocation.containsPoint(this.left, this.top, this.right, this.bottom, x, y);
    }

    /**
     * Sets the four bound DWORDs as given, without masking or clamping. Loading the {@code MRGN} section and Move Location
     * ({@link TriggerLocations#moveLocation}) write the bounds here.
     *
     * @param left   the left bound DWORD
     * @param top    the top bound DWORD
     * @param right  the right bound DWORD
     * @param bottom the bottom bound DWORD
     */
    public void setBounds(int left, int top, int right, int bottom) {
        this.left   = left;
        this.top    = top;
        this.right  = right;
        this.bottom = bottom;
    }

    /**
     * Writes the bounds, the string and the elevation flags.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.left);
        writer.writeInt(this.top);
        writer.writeInt(this.right);
        writer.writeInt(this.bottom);

        writer.writeInt(this.stringIndex);
        writer.writeInt(this.elevationFlags);
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.left   = reader.readInt();
        this.top    = reader.readInt();
        this.right  = reader.readInt();
        this.bottom = reader.readInt();

        this.stringIndex    = reader.readInt();
        this.elevationFlags = reader.readInt();
    }
}
