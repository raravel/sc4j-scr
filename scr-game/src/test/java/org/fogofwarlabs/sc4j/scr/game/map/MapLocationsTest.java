package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Checks the locations of a map: the slots the {@code MRGN} sections fill in file order, the sections left out and the unsigned WORD bounds of
 * a location.
 */
final class MapLocationsTest {
    /**
     * The size of a CHK section header: the four-character name and the payload size.
     */
    private static final int SECTION_HEADER_SIZE = 8;
    /**
     * A payload size that is neither the short nor the full section size.
     */
    private static final int INVALID_SECTION_SIZE = MapLocations.LOCATION_RECORD_SIZE;

    private static final int FIRST_INDEX = 0;
    private static final int FULL_ONLY_INDEX = 100;
    private static final int EMPTY_INDEX = 200;

    private static final int FULL_LEFT = 320;
    private static final int FULL_TOP = 640;
    private static final int FULL_RIGHT = 351;
    private static final int FULL_BOTTOM = 671;
    private static final int FULL_STRING = 12;
    private static final int FULL_ELEVATION = 0x3F;

    private static final int SHORT_LEFT = 32;
    private static final int SHORT_TOP = 64;
    private static final int SHORT_RIGHT = 95;
    private static final int SHORT_BOTTOM = 127;
    private static final int SHORT_STRING = 3;
    private static final int SHORT_ELEVATION = 0x8;

    /**
     * A bound DWORD whose high WORD is set: its unsigned low WORD is {@link #HIGH_LEFT_WORD}.
     */
    private static final int HIGH_LEFT = 0x0001_0010;
    private static final int HIGH_LEFT_WORD = 0x10;
    private static final int INSIDE = 20;

    /**
     * Writes one {@code MRGN} record.
     *
     * @param payload        the little-endian section payload
     * @param index          the zero-based index of the record
     * @param left           the left bound DWORD
     * @param top            the top bound DWORD
     * @param right          the right bound DWORD
     * @param bottom         the bottom bound DWORD
     * @param stringIndex    the location-name string WORD
     * @param elevationFlags the elevation flag WORD
     */
    private static void putRecord(@NotNull ByteBuffer payload, int index,
                                  int left, int top, int right, int bottom,
                                  int stringIndex, int elevationFlags) {
        int record = index * MapLocations.LOCATION_RECORD_SIZE;

        payload.putInt(record + MapLocations.LOCATION_LEFT_OFFSET, left);
        payload.putInt(record + MapLocations.LOCATION_TOP_OFFSET, top);
        payload.putInt(record + MapLocations.LOCATION_RIGHT_OFFSET, right);
        payload.putInt(record + MapLocations.LOCATION_BOTTOM_OFFSET, bottom);
        payload.putShort(record + MapLocations.LOCATION_STRING_OFFSET, (short) stringIndex);
        payload.putShort(record + MapLocations.LOCATION_ELEVATION_OFFSET, (short) elevationFlags);
    }

    /**
     * Creates an empty little-endian {@code MRGN} payload.
     *
     * @param locations the number of records
     * @return the created payload of the records
     */
    private static @NotNull ByteBuffer createPayload(int locations) {
        return ByteBuffer.allocate(locations * MapLocations.LOCATION_RECORD_SIZE).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Creates a CHK map of {@code MRGN} sections.
     *
     * @param payloads the payloads of the {@code MRGN} sections, in file order
     * @return the created CHK map of the sections
     * @throws IOException if the map cannot be parsed
     */
    private static @NotNull ChkFile createMap(byte @NotNull [] @NotNull ... payloads) throws IOException {
        int size = 0;

        for (byte[] payload : payloads) {
            size += SECTION_HEADER_SIZE + payload.length;
        }

        ByteBuffer map = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);

        for (byte[] payload : payloads) {
            map.put(ChkFile.LOCATION_SECTION.getBytes(StandardCharsets.US_ASCII)).putInt(payload.length).put(payload);
        }

        return ChkFile.parseTolerant(map.array());
    }

    /**
     * Asserts the bounds, the string and the elevation flags of a location.
     *
     * @param location       the location
     * @param left           the expected left bound DWORD
     * @param top            the expected top bound DWORD
     * @param right          the expected right bound DWORD
     * @param bottom         the expected bottom bound DWORD
     * @param stringIndex    the expected string WORD
     * @param elevationFlags the expected elevation flag WORD
     */
    private static void assertRecord(@NotNull MapLocation location, int left, int top, int right, int bottom, int stringIndex, int elevationFlags) {
        Assertions.assertEquals(left, location.getLeft());
        Assertions.assertEquals(top, location.getTop());
        Assertions.assertEquals(right, location.getRight());
        Assertions.assertEquals(bottom, location.getBottom());
        Assertions.assertEquals(stringIndex, location.getStringIndex());
        Assertions.assertEquals(elevationFlags, location.getElevationFlags());
    }


    @Test
    void read_should_fill_the_slots_from_the_sections_in_file_order() throws IOException {
        ByteBuffer full = createPayload(MapLocations.LOCATION_COUNT);
        ByteBuffer shortSection = createPayload(MapLocations.SHORT_LOCATION_COUNT);
        ByteBuffer invalid = ByteBuffer.allocate(INVALID_SECTION_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        putRecord(full, FIRST_INDEX, FULL_LEFT, FULL_TOP, FULL_RIGHT, FULL_BOTTOM, FULL_STRING, FULL_ELEVATION);
        putRecord(full, FULL_ONLY_INDEX, FULL_LEFT, FULL_TOP, FULL_RIGHT, FULL_BOTTOM, FULL_STRING, FULL_ELEVATION);
        putRecord(shortSection, FIRST_INDEX, SHORT_LEFT, SHORT_TOP, SHORT_RIGHT, SHORT_BOTTOM, SHORT_STRING, SHORT_ELEVATION);
        putRecord(invalid, FIRST_INDEX, FULL_LEFT, FULL_TOP, FULL_RIGHT, FULL_BOTTOM, FULL_STRING, FULL_ELEVATION);

        MapLocations locations = MapLocations.read(createMap(full.array(), shortSection.array(), invalid.array()));

        Assertions.assertEquals(MapLocations.LOCATION_COUNT, locations.getLocations().size());

        for (int index = 0; index < MapLocations.LOCATION_COUNT; index++) {
            Assertions.assertEquals(index, locations.getLocation(index).getIndex());
        }

        assertRecord(locations.getLocation(FIRST_INDEX), SHORT_LEFT, SHORT_TOP, SHORT_RIGHT, SHORT_BOTTOM, SHORT_STRING, SHORT_ELEVATION);
        assertRecord(locations.getLocation(FULL_ONLY_INDEX), FULL_LEFT, FULL_TOP, FULL_RIGHT, FULL_BOTTOM, FULL_STRING, FULL_ELEVATION);
        assertRecord(locations.getLocation(EMPTY_INDEX), 0, 0, 0, 0, 0, 0);
        Assertions.assertThrows(UnsupportedOperationException.class, () -> locations.getLocations().clear());
    }

    @Test
    void read_should_give_empty_locations_to_a_map_without_a_section() throws IOException {
        MapLocations locations = MapLocations.read(createMap());

        Assertions.assertEquals(MapLocations.LOCATION_COUNT, locations.getLocations().size());
        assertRecord(locations.getLocation(FIRST_INDEX), 0, 0, 0, 0, 0, 0);
    }

    @Test
    void contains_should_include_the_points_of_its_unsigned_word_bounds() {
        MapLocation location = new MapLocation(FIRST_INDEX, HIGH_LEFT, SHORT_TOP, SHORT_RIGHT, SHORT_BOTTOM, 0, 0);
        MapLocation inverted = new MapLocation(FIRST_INDEX, SHORT_RIGHT, SHORT_TOP, SHORT_LEFT, SHORT_BOTTOM, 0, 0);

        Assertions.assertTrue(location.contains(HIGH_LEFT_WORD, SHORT_TOP));
        Assertions.assertTrue(location.contains(SHORT_RIGHT, SHORT_BOTTOM));
        Assertions.assertFalse(location.contains(HIGH_LEFT_WORD - 1, SHORT_TOP));
        Assertions.assertFalse(location.contains(SHORT_RIGHT, SHORT_BOTTOM + 1));
        Assertions.assertFalse(inverted.contains(INSIDE + SHORT_LEFT, INSIDE + SHORT_TOP));
        Assertions.assertEquals((HIGH_LEFT + SHORT_RIGHT) / 2, location.getCenterX());
        Assertions.assertEquals((SHORT_TOP + SHORT_BOTTOM) / 2, location.getCenterY());
    }
}
