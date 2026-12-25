package org.fogofwarlabs.sc4j.scr.game.terrain;

import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Searches region routes for movement and for resource area distances: the SC:R view of {@link RegionRouteSearch} over the SC:R regions, with
 * the SC:R argument order of the distance.
 */
public final class RegionPathSearch {
    /**
     * The route count of a direct route, which holds only the start and the end region.
     */
    public static final int DIRECT_ROUTE_COUNT = RegionRouteSearch.DIRECT_ROUTE_COUNT;

    /**
     * Approximates the distance between two points with 32-bit overflow ({@link IntegerMathUtils#getApproximateDistance}). The arguments come in
     * the SC:R order: both horizontal coordinates, then both vertical coordinates.
     *
     * @param firstHorizontal  the first horizontal coordinate
     * @param secondHorizontal the second horizontal coordinate
     * @param firstVertical    the first vertical coordinate
     * @param secondVertical   the second vertical coordinate
     * @return the distance DWORD
     */
    public static int calculateDistance(int firstHorizontal, int secondHorizontal, int firstVertical, int secondVertical) {
        return IntegerMathUtils.getApproximateDistance(firstHorizontal, firstVertical, secondHorizontal, secondVertical);
    }

    private final @NotNull RegionRouteSearch search;

    /**
     * Creates a {@link RegionPathSearch} instance with reusable search storage.
     *
     * @param regions the terrain regions
     */
    public RegionPathSearch(@NotNull TerrainRegions regions) {
        this.search = new RegionRouteSearch(regions);
    }

    /**
     * Sets whether searches skip a region when traversing neighbor lists. The retained lists remain unchanged.
     *
     * @param region   the region index
     * @param excluded whether searches skip the region as a neighbor
     */
    public void setExcludedRegion(int region, boolean excluded) {
        this.search.setExcludedRegion(region, excluded);
    }

    /**
     * @param index the zero-based position below {@link #getRouteCount()}
     * @return the region index at the requested route position
     * @throws IndexOutOfBoundsException if the position is outside the current route
     */
    public int getRouteRegion(int index) {
        return this.search.getRouteRegion(index);
    }

    /**
     * @return the number of route regions kept, the full route count clamped to the route capacity {@code 50}
     */
    public int getRouteCount() {
        return this.search.getRouteCount();
    }

    /**
     * @return the number of regions of the whole route
     */
    public int getFullRouteCount() {
        return this.search.getFullRouteCount();
    }

    /**
     * @return the number of nodes the last search allocated
     */
    public int getNodeCount() {
        return this.search.getNodeCount();
    }

    /**
     * @return the largest number of heap entries of the last search
     */
    public int getMaximumHeapCount() {
        return this.search.getMaximumHeapCount();
    }

    /**
     * @return {@code true} if the last search emptied its heap before the goal and routed to the discovered region nearest to it, {@code false} otherwise
     */
    public boolean isIncomplete() {
        return this.search.isIncomplete();
    }


    /**
     * Searches a route between the regions of two positions ({@link RegionRouteSearch#search(int, int, int, int)}), including the backward
     * search and the reachable-component fallback, with the native heap tie order, the {@code 125}-entry stop and the {@code 350}-node stop.
     *
     * @param sourceHorizontal      the source x coordinate in map pixels, a signed WORD
     * @param sourceVertical        the source y coordinate in map pixels, a signed WORD
     * @param destinationHorizontal the destination x coordinate in map pixels, a signed WORD
     * @param destinationVertical   the destination y coordinate in map pixels, a signed WORD
     * @return {@code true} if the search produces a nonempty route, {@code false} otherwise
     */
    public boolean search(int sourceHorizontal, int sourceVertical, int destinationHorizontal, int destinationVertical) {
        return this.search.search(sourceHorizontal, sourceVertical, destinationHorizontal, destinationVertical);
    }

    /**
     * Searches a route between explicit source and destination regions, the request's region WORDs.
     * <p>
     * The regions need not contain the given positions.
     *
     * @param source                the source region WORD
     * @param sourceHorizontal      the source x coordinate in map pixels, a signed WORD
     * @param sourceVertical        the source y coordinate in map pixels, a signed WORD
     * @param destination           the destination region WORD
     * @param destinationHorizontal the destination x coordinate in map pixels, a signed WORD
     * @param destinationVertical   the destination y coordinate in map pixels, a signed WORD
     * @return {@code true} if the search produces a nonempty route, {@code false} otherwise
     */
    public boolean search(int source, int sourceHorizontal, int sourceVertical, int destination, int destinationHorizontal, int destinationVertical) {
        return this.search.search(source, sourceHorizontal, sourceVertical, destination, destinationHorizontal, destinationVertical);
    }
}
