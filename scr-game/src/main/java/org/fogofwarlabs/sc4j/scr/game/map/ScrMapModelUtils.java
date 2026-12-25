package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.resource.ScrHarvestSystem;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Fills the engine map model ({@link MapModel}) from a parsed CHK map: the scenario name of the {@code SPRP} section, a snapshot of the game's
 * terrain ({@link ScrTerrainGrid#createTerrainGrid()}), the start locations and the preplaced units of the {@code UNIT} section, the neutral slot
 * ({@link PlayerTable#NEUTRAL_PLAYER_ID}), the owner of the resource containers, and the SC:R map data: the CHK file itself ({@link #CHK}: triggers,
 * strings, the SC:R unit properties and the rest of its sections), the locations of its {@code MRGN} sections as regions of the map
 * ({@link #LOCATIONS}) and the tileset name of the {@code ERA } section ({@link #TILESET_NAME}).
 * <p>
 * A start location record of a playable slot ({@code 0} through {@code 7}) is a start location; every other record of a unit type of the content
 * is a preplaced unit, before the game's preplacement filters (map settings, melee restrictions) the SC:R loader applies. A record of a resource
 * container ({@link ScrHarvestSystem#findContainerKind}) whose resource amount is valid holds the low WORD of its amount with the container's
 * kind, as the loader sets it, also an amount of {@code 0} (an emptied container); a container without one keeps the amount of its type.
 */
public final class ScrMapModelUtils {
    /**
     * The map data key of the parsed CHK file of the map.
     */
    public static final @NotNull MapDataKey<ChkFile> CHK = MapDataKey.of("scr:chk", ChkFile.class);
    /**
     * The map data key of the locations of the map, the regions its triggers name.
     */
    public static final @NotNull MapDataKey<MapLocations> LOCATIONS = MapDataKey.of("scr:locations", MapLocations.class);
    /**
     * The map data key of the tileset name of the map.
     */
    public static final @NotNull MapDataKey<String> TILESET_NAME = MapDataKey.of("scr:tileset-name", String.class);

    /**
     * The mask of an unsigned WORD: a CHK unit type, coordinate or resource amount.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The mask of an unsigned BYTE: a CHK owner.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The number of the first string of the string table: string indices are one-based, {@code 0} names no string.
     */
    private static final int FIRST_STRING = 1;

    /**
     * Creates a {@link MapModel} instance of a CHK map.
     *
     * @param mapFile the parsed map
     * @param terrain the live terrain of the game of the map
     * @return the created {@link MapModel} instance
     * @throws IllegalArgumentException      if the map's tileset is unsupported
     * @throws UnsupportedOperationException if the terrain has no tile flags or creep field yet
     * @throws IllegalStateException         if the tileset cannot be loaded
     */
    public static @NotNull MapModel create(@NotNull ChkFile mapFile, @NotNull ScrTerrainGrid terrain) {
        MapModel.Builder model = new MapModel.Builder(readScenarioName(mapFile), terrain.createTerrainGrid());

        model.addNeutralSlot(PlayerTable.NEUTRAL_PLAYER_ID);

        for (ChkUnit record : mapFile.getUnits()) {
            int unitType = record.getUnitId() & WORD_MASK;
            int owner = record.getOwner() & BYTE_MASK;
            int positionX = record.getX() & WORD_MASK;
            int positionY = record.getY() & WORD_MASK;

            if (unitType == ScrUnitIds.SPECIAL_START_LOCATION) {
                if (owner < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                    model.addStartLocation(new StartLocation(owner, positionX, positionY));
                }

                continue;
            }

            UnitType type = ScrNativeIds.unitOf(unitType);

            if (type == null) {
                continue;
            }

            ResourceKind resourceKind = ScrHarvestSystem.findContainerKind(unitType);
            int resourceAmount = (int) record.getResourceAmount() & WORD_MASK;

            if (resourceKind != null && (record.getValidElementsFlags() & ChkUnit.ELEMENT_RESOURCE_AMOUNT) != 0) {
                model.addPreplacedUnit(new PreplacedUnit(type, owner, positionX, positionY, resourceKind, resourceAmount));
            } else {
                model.addPreplacedUnit(new PreplacedUnit(type, owner, positionX, positionY));
            }
        }

        return model.set(CHK, mapFile)
                    .set(LOCATIONS, MapLocations.read(mapFile))
                    .set(TILESET_NAME, TerrainTileset.getTilesetName(mapFile.getTileset()))
                    .build();
    }

    /**
     * Reads the scenario name of a map: the string the first WORD of its {@code SPRP} section names.
     *
     * @param mapFile the parsed map
     * @return the scenario name, or an empty name for a map without {@code SPRP} section or with a string index outside its string table
     */
    private static @NotNull String readScenarioName(@NotNull ChkFile mapFile) {
        byte[] properties = mapFile.getSection(ChkFile.SCENARIO_PROPERTIES_SECTION);

        if (properties == null || properties.length < Short.BYTES) {
            return "";
        }

        int stringIndex = ByteBuffer.wrap(properties).order(ByteOrder.LITTLE_ENDIAN).getShort() & WORD_MASK;
        List<String> strings = mapFile.getStrings();

        return stringIndex >= FIRST_STRING && stringIndex - FIRST_STRING < strings.size() ? strings.get(stringIndex - FIRST_STRING) : "";
    }


    private ScrMapModelUtils() {
    }
}
