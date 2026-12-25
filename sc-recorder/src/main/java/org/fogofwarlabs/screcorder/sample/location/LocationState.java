package org.fogofwarlabs.screcorder.sample.location;

/**
 * Contains one location rectangle, string ID and elevation flags.
 */
public final class LocationState {
    private final int id;

    private final long left;
    private final long top;
    private final long right;
    private final long bottom;

    private final int stringId;
    private final int flags;

    /**
     * Creates a {@link LocationState} instance.
     *
     * @param id       the one-based location ID
     * @param left     the unsigned left edge
     * @param top      the unsigned top edge
     * @param right    the unsigned right edge
     * @param bottom   the unsigned bottom edge
     * @param stringId the unsigned string ID
     * @param flags    the unsigned location flags
     */
    public LocationState(int id, long left, long top, long right, long bottom, int stringId, int flags) {
        this.id = id;

        this.left   = left;
        this.top    = top;
        this.right  = right;
        this.bottom = bottom;

        this.stringId = stringId;
        this.flags    = flags;
    }


    /**
     * @return the one-based location ID
     */
    public int getId() {
        return this.id;
    }

    /**
     * @return the unsigned left edge
     */
    public long getLeft() {
        return this.left;
    }

    /**
     * @return the unsigned top edge
     */
    public long getTop() {
        return this.top;
    }

    /**
     * @return the unsigned right edge
     */
    public long getRight() {
        return this.right;
    }

    /**
     * @return the unsigned bottom edge
     */
    public long getBottom() {
        return this.bottom;
    }

    /**
     * @return the unsigned string ID
     */
    public int getStringId() {
        return this.stringId;
    }

    /**
     * @return the unsigned location flags
     */
    public int getFlags() {
        return this.flags;
    }
}
