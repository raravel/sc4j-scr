package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkSection;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The locations of a map ({@link MapLocation}), one for each location slot ({@link #LOCATION_COUNT}), which the map keeps in its data
 * ({@link ScrMapModelUtils#LOCATIONS}). The class also owns the layout of the {@code MRGN} section, which a location record of the game context
 * shares.
 * <p>
 * The {@code MRGN} sections fill the slots in file order: a section of the short ({@link #SHORT_LOCATION_COUNT} records) or the full size
 * replaces the records it holds, a section of another size or without its whole payload is left out, and a slot no section fills holds an empty
 * location. The game load of a map that uses its own settings copies the same sections into the game's locations, but refuses a section of
 * another size instead of leaving it out.
 */
public final class MapLocations {
    /**
     * The number of locations of the full {@code MRGN} section: the location slots of a map and of a game.
     */
    public static final int LOCATION_COUNT = 255;
    /**
     * The number of locations of the short {@code MRGN} section.
     */
    public static final int SHORT_LOCATION_COUNT = 64;
    /**
     * The size of one {@code MRGN} record: four bound DWORDs, a string WORD and an elevation-flag WORD.
     */
    public static final int LOCATION_RECORD_SIZE = 20;
    /**
     * The offsets of the bound DWORDs in an {@code MRGN} record.
     */
    public static final int LOCATION_LEFT_OFFSET = 0;
    public static final int LOCATION_TOP_OFFSET = 4;
    public static final int LOCATION_RIGHT_OFFSET = 8;
    public static final int LOCATION_BOTTOM_OFFSET = 12;
    /**
     * The offset of the location-name string WORD in an {@code MRGN} record.
     */
    public static final int LOCATION_STRING_OFFSET = 16;
    /**
     * The offset of the elevation-flag WORD in an {@code MRGN} record.
     */
    public static final int LOCATION_ELEVATION_OFFSET = 18;

    /**
     * The size of the full {@code MRGN} section.
     */
    private static final int SECTION_SIZE = LOCATION_COUNT * LOCATION_RECORD_SIZE;
    /**
     * The size of the short {@code MRGN} section.
     */
    private static final int SHORT_SECTION_SIZE = SHORT_LOCATION_COUNT * LOCATION_RECORD_SIZE;

    /**
     * Creates a {@link MapLocations} instance from the {@code MRGN} sections of a map.
     *
     * @param mapFile the parsed map
     * @return the created {@link MapLocations} instance
     */
    public static @NotNull MapLocations read(@NotNull ChkFile mapFile) {
        MapLocation[] locations = new MapLocation[LOCATION_COUNT];

        for (ChkSection section : mapFile.getSections(ChkFile.LOCATION_SECTION)) {
            if (!section.hasCompletePayload() || !isSectionSize(section.getDeclaredSize())) {
                continue;
            }

            byte[] payload = section.getPayload();

            for (int index = 0; index < payload.length / LOCATION_RECORD_SIZE; index++) {
                locations[index] = readLocation(payload, index);
            }
        }

        for (int index = 0; index < locations.length; index++) {
            if (locations[index] == null) {
                locations[index] = new MapLocation(index, 0, 0, 0, 0, 0, 0);
            }
        }

        return new MapLocations(List.of(locations));
    }

    /**
     * Checks whether a payload has the size of an {@code MRGN} section: the short or the full section.
     *
     * @param length the payload size in bytes
     * @return {@code true} if the size is the short or the full section size, {@code false} otherwise
     */
    public static boolean isSectionSize(int length) {
        return length == SHORT_SECTION_SIZE || length == SECTION_SIZE;
    }

    /**
     * Creates a {@link MapLocation} instance from one record of an {@code MRGN} payload: four bound DWORDs, a string WORD and an elevation-flag WORD.
     *
     * @param payload the section payload
     * @param index   the zero-based index of the record
     * @return the created {@link MapLocation} instance
     * @throws IndexOutOfBoundsException if the payload ends before the record
     */
    public static @NotNull MapLocation readLocation(byte @NotNull [] payload, int index) {
        int record = index * LOCATION_RECORD_SIZE;

        return new MapLocation(index,
                               LittleEndianUtils.readInt32(payload, record + LOCATION_LEFT_OFFSET),
                               LittleEndianUtils.readInt32(payload, record + LOCATION_TOP_OFFSET),
                               LittleEndianUtils.readInt32(payload, record + LOCATION_RIGHT_OFFSET),
                               LittleEndianUtils.readInt32(payload, record + LOCATION_BOTTOM_OFFSET),
                               LittleEndianUtils.readUnsigned16(payload, record + LOCATION_STRING_OFFSET),
                               LittleEndianUtils.readUnsigned16(payload, record + LOCATION_ELEVATION_OFFSET));
    }


    private final @NotNull List<@NotNull MapLocation> locations;

    /**
     * Creates a {@link MapLocations} instance.
     *
     * @param locations the location of each slot, in slot order
     */
    private MapLocations(@NotNull List<@NotNull MapLocation> locations) {
        this.locations = locations;
    }

    /**
     * @return the location of each slot, in slot order; the list cannot be modified
     */
    public @NotNull List<@NotNull MapLocation> getLocations() {
        return this.locations;
    }

    /**
     * Returns the location of a slot.
     *
     * @param index the zero-based location index
     * @return the location of the slot
     * @throws IndexOutOfBoundsException if the index is outside the location slots
     */
    public @NotNull MapLocation getLocation(int index) {
        return this.locations.get(index);
    }
}
