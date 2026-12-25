package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;

/**
 * Tests whether a unit of a type fits inside the map at its creation position, before its unit slot is initialized.
 */
public final class UnitCreationBoundsUtils {
    /**
     * The mask of the WORD map size in map pixels.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Tests the four bounds of a unit type's extents, read as signed WORDs, at a position: the left and upper edges lie at {@code 0} or more, the
     * right and lower edges lie below the map width and height in map pixels, truncated to a WORD.
     * <p>
     * The checks against {@code 0} test the sign of the subtraction, including integer overflow.
     *
     * @param unitTypes the unit type table
     * @param map       the game map
     * @param unitType  the unit type id
     * @param positionX the horizontal creation coordinate in map pixels
     * @param positionY the vertical creation coordinate in map pixels
     * @return {@code true} if all four bounds hold, {@code false} otherwise
     */
    public static boolean isWithinCreationBounds(@NotNull ScrUnitTypeView unitTypes, @NotNull GameMap map,
                                                 int unitType, int positionX, int positionY) {
        int leftExtent = (short) unitTypes.getDimensionLeft(unitType);
        int upperExtent = (short) unitTypes.getDimensionUp(unitType);
        int rightExtent = (short) unitTypes.getDimensionRight(unitType);
        int lowerExtent = (short) unitTypes.getDimensionDown(unitType);
        int mapWidthPixels = (map.getWidth() << TerrainTileset.TILE_SHIFT) & WORD_MASK;
        int mapHeightPixels = (map.getHeight() << TerrainTileset.TILE_SHIFT) & WORD_MASK;

        return positionX - leftExtent >= 0 && positionX + rightExtent < mapWidthPixels &&
               positionY - upperExtent >= 0 && positionY + lowerExtent < mapHeightPixels;
    }


    private UnitCreationBoundsUtils() {
    }
}
