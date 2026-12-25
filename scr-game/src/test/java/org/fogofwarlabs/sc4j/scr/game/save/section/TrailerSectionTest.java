package org.fogofwarlabs.sc4j.scr.game.save.section;

import org.fogofwarlabs.sc4j.scr.game.save.SaveFileReader;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileWriter;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Checks the tags a saved-game layout may give its trailer parts, the read of such a part from a trailer and the refusal of malformed parts.
 */
final class TrailerSectionTest {
    private static final @NotNull String PART_TAG = "TSTP";
    private static final @NotNull String OTHER_PART_TAG = "TSTQ";
    private static final byte @NotNull [] PART_DATA = {1, 2, 3, 4, 5};
    private static final byte @NotNull [] OTHER_PART_DATA = {9};
    private static final byte @NotNull [] LIMITS = new byte[GameSetup.LIMIT_COUNT * Integer.BYTES];
    /**
     * A stored size that points back at the tag of its own part.
     */
    private static final int BACKWARD_STORED_SIZE = -2 * Integer.BYTES;

    private static byte @NotNull [] encodeDword(int value) {
        return ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array();
    }

    private static int encodeTag(@NotNull String tag) {
        return ByteBuffer.wrap(tag.getBytes(StandardCharsets.US_ASCII)).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    /**
     * Writes a part in the form of a layout's part: its tag, the stored size, a section of the data size and a section of the data.
     *
     * @param output     the trailer output
     * @param tag        the part's tag
     * @param data       the part's data
     * @param extraBytes the count of zero bytes after the sections, counted in the stored size
     */
    private static void writeModPart(@NotNull SaveFileWriter output, @NotNull String tag, byte @NotNull [] data, int extraBytes) {
        SaveFileWriter part = new SaveFileWriter();

        part.writeSection(encodeDword(data.length));
        part.writeSection(data);
        part.writeBytes(new byte[extraBytes]);

        byte[] stored = part.toByteArray();

        output.writeDword(encodeTag(tag));
        output.writeDword(stored.length);
        output.writeBytes(stored);
    }

    /**
     * Creates a trailer of a limits part, a string section and the given layout part after them.
     *
     * @param tag        the layout part's tag
     * @param data       the layout part's data
     * @param extraBytes the count of zero bytes after the layout part's sections, counted in its stored size
     * @return the input at the trailer
     */
    private static @NotNull SaveFileReader createTrailer(@NotNull String tag, byte @NotNull [] data, int extraBytes) {
        SaveFileWriter output = new SaveFileWriter();
        SaveFileWriter limits = new SaveFileWriter();

        limits.writeSection(LIMITS);

        byte[] storedLimits = limits.toByteArray();

        output.writeDword(TrailerSection.LIMITS_TAG);
        output.writeDword(storedLimits.length);
        output.writeBytes(storedLimits);
        output.writeDword(TrailerSection.STRING_TAG);
        output.writeDword(1);
        output.writeBytes(new byte[1]);
        writeModPart(output, OTHER_PART_TAG, OTHER_PART_DATA, 0);
        writeModPart(output, tag, data, extraBytes);

        return new SaveFileReader(output.toByteArray(), 0);
    }

    @Test
    void is_mod_part_tag_should_accept_four_printable_characters_other_than_the_native_tags() {
        Assertions.assertTrue(TrailerSection.isModPartTag(PART_TAG));
        Assertions.assertTrue(TrailerSection.isModPartTag("SCES"));
        Assertions.assertFalse(TrailerSection.isModPartTag("SHDR"));
        Assertions.assertFalse(TrailerSection.isModPartTag("SKIN"));
        Assertions.assertFalse(TrailerSection.isModPartTag("SOWN"));
        Assertions.assertFalse(TrailerSection.isModPartTag("LMTS"));
        Assertions.assertFalse(TrailerSection.isModPartTag("STR "));
        Assertions.assertFalse(TrailerSection.isModPartTag("STRx"));
        Assertions.assertFalse(TrailerSection.isModPartTag("TST"));
        Assertions.assertFalse(TrailerSection.isModPartTag("TSTPP"));
        Assertions.assertFalse(TrailerSection.isModPartTag("TS\tP"));
    }

    @Test
    void read_mod_part_should_find_the_part_of_its_tag_after_the_native_parts() {
        Assertions.assertArrayEquals(PART_DATA, TrailerSection.readModPart(createTrailer(PART_TAG, PART_DATA, 0), PART_TAG));
        Assertions.assertArrayEquals(OTHER_PART_DATA, TrailerSection.readModPart(createTrailer(PART_TAG, PART_DATA, 0), OTHER_PART_TAG));
        Assertions.assertArrayEquals(new byte[0], TrailerSection.readModPart(createTrailer(PART_TAG, new byte[0], 0), PART_TAG));
    }

    @Test
    void read_mod_part_should_return_null_without_a_part_of_its_tag() {
        Assertions.assertNull(TrailerSection.readModPart(createTrailer(PART_TAG, PART_DATA, 0), "TSTR"));
    }

    @Test
    void read_mod_part_should_refuse_a_part_whose_stored_size_differs_from_its_sections() {
        Assertions.assertThrows(UncheckedIOException.class, () -> TrailerSection.readModPart(createTrailer(PART_TAG, PART_DATA, 1), PART_TAG));
    }

    @Test
    void trailer_reads_refuse_a_part_whose_stored_size_is_negative() {
        SaveFileWriter output = new SaveFileWriter();

        writeModPart(output, OTHER_PART_TAG, OTHER_PART_DATA, 0);
        output.writeDword(encodeTag(PART_TAG));
        output.writeDword(BACKWARD_STORED_SIZE);

        byte[] trailer = output.toByteArray();

        Assertions.assertThrows(UncheckedIOException.class, () -> TrailerSection.readModPart(new SaveFileReader(trailer, 0), "TSTR"));
        Assertions.assertThrows(UncheckedIOException.class, () -> TrailerSection.readLimits(new SaveFileReader(trailer, 0)));
        Assertions.assertThrows(UncheckedIOException.class, () -> TrailerSection.readStrings(new SaveFileReader(trailer, 0)));
    }

    @Test
    void read_mod_part_should_refuse_a_tag_that_cannot_tag_a_part() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> TrailerSection.readModPart(createTrailer(PART_TAG, PART_DATA, 0), "STR "));
    }
}
