package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions;

/**
 * One location of a map as its CHK {@code MRGN} section defines it: a pixel rectangle, its name string and its elevation flags.
 * <p>
 * It is a region of the map ({@link WorldRegion}), which every game of the map shares, and never changes. A game keeps the current bounds of the
 * location in a location of its own with the same index, which the game's trigger regions resolve the map location to
 * ({@link TriggerRegions#resolve}). Bounds are the raw DWORDs of the record and may be inverted or out of the map: {@link #contains} takes them as
 * unsigned WORDs, and the center is the mean of the raw DWORDs.
 */
public final class MapLocation implements WorldRegion {
    /**
     * The mask of the low WORD.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Checks whether a point lies in location bounds: the bounds taken as unsigned WORDs, as the location searches take them, with the edges
     * inside. Inverted bounds contain no point.
     *
     * @param left   the left bound DWORD
     * @param top    the top bound DWORD
     * @param right  the right bound DWORD
     * @param bottom the bottom bound DWORD
     * @param x      the x coordinate of the point
     * @param y      the y coordinate of the point
     * @return {@code true} if the point lies in the bounds, {@code false} otherwise
     */
    public static boolean containsPoint(int left, int top, int right, int bottom, int x, int y) {
        return x >= (left & WORD_MASK) && x <= (right & WORD_MASK) && y >= (top & WORD_MASK) && y <= (bottom & WORD_MASK);
    }


    private final int index;

    private final int left;
    private final int top;
    private final int right;
    private final int bottom;

    private final int stringIndex;
    private final int elevationFlags;

    /**
     * Creates a {@link MapLocation} instance.
     *
     * @param index          the zero-based index of the location in the {@code MRGN} section
     * @param left           the left bound DWORD
     * @param top            the top bound DWORD
     * @param right          the right bound DWORD
     * @param bottom         the bottom bound DWORD
     * @param stringIndex    the location-name string WORD
     * @param elevationFlags the elevation flag WORD
     */
    MapLocation(int index, int left, int top, int right, int bottom, int stringIndex, int elevationFlags) {
        this.index = index;

        this.left   = left;
        this.top    = top;
        this.right  = right;
        this.bottom = bottom;

        this.stringIndex    = stringIndex & WORD_MASK;
        this.elevationFlags = elevationFlags & WORD_MASK;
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

    /**
     * @return the top bound DWORD
     */
    public int getTop() {
        return this.top;
    }

    /**
     * @return the right bound DWORD
     */
    public int getRight() {
        return this.right;
    }

    /**
     * @return the bottom bound DWORD
     */
    public int getBottom() {
        return this.bottom;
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

    /**
     * @return the elevation flag WORD of the record: a set bit leaves the units at its elevation out of the location
     */
    public int getElevationFlags() {
        return this.elevationFlags;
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
        return containsPoint(this.left, this.top, this.right, this.bottom, x, y);
    }
}
