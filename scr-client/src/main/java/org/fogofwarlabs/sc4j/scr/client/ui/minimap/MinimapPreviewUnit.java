package org.fogofwarlabs.sc4j.scr.client.ui.minimap;

/**
 * Retains one map-preview unit position, type and owning player slot.
 */
public final class MinimapPreviewUnit {
    private final int x;
    private final int y;

    private final int type;

    private final int owner;

    /**
     * Creates a {@link MinimapPreviewUnit} instance.
     *
     * @param x     the horizontal position in map pixels
     * @param y     the vertical position in map pixels
     * @param type  the unit type id
     * @param owner the owning player slot
     */
    public MinimapPreviewUnit(int x, int y, int type, int owner) {
        this.x = x;
        this.y = y;

        this.type = type;

        this.owner = owner;
    }

    /**
     * @return the horizontal position in map pixels
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the vertical position in map pixels
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the unit type id
     */
    public int getType() {
        return this.type;
    }

    /**
     * @return the owning player slot
     */
    public int getOwner() {
        return this.owner;
    }
}
