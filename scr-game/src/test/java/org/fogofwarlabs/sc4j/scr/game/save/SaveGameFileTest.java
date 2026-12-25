package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.game.save.section.GameInformationSection;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.test.RecordingSimulationPluginSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Checks saved-file startup headers, the save ID read from the information section alone, the layout a file's format mark names and the layout
 * reader's malformed-header boundary.
 */
final class SaveGameFileTest {
    private static final int SAVING_PLAYER_SLOT = 3;

    private static final @NotNull String LAYOUT_FAILURE_PREFIX = "Cannot split the saved game header: ";
    private static final @NotNull String MISSING_BANNER_MESSAGE = "The file has no saved game banner.";
    private static final @NotNull String TRUNCATED_MESSAGE_PREFIX = "The saved game is truncated at ";

    /**
     * The format and version WORDs of the game information part.
     */
    private static final int INFORMATION_FORMAT = 109;
    private static final int INFORMATION_VERSION = 4;
    /**
     * The offset of the save ID in the game information part and the save ID of the test headers.
     */
    private static final int SAVE_GAME_ID_OFFSET = 0x28;
    private static final int SAVE_GAME_ID = 0x6ABFE919;
    /**
     * The sizes of the player records and of the game structure.
     */
    private static final int PLAYERS_SIZE = 432;
    private static final int GAME_STRUCTURE_SIZE = 0x17700;
    /**
     * The bytes after the game information section of a header whose save ID is read.
     */
    private static final int LATER_SECTIONS_SIZE = 64;
    /**
     * The format mark of the layout the test extension finds.
     */
    private static final int EXTENSION_FORMAT_MARK = 'T' | 'E' << Byte.SIZE | 'S' << Short.SIZE | 'T' << (Integer.SIZE - Byte.SIZE);

    /**
     * The layout of {@link #EXTENSION_FORMAT_MARK} with the native game parts.
     */
    private static final class ExtensionLayout implements SaveLayout {
        @Override
        public int getFormatMark() {
            return EXTENSION_FORMAT_MARK;
        }

        @Override
        public @NotNull List<@NotNull SaveSection> createWorldParts() {
            return new NativeSaveLayout().createWorldParts();
        }
    }

    /**
     * Creates a startup header without game parts.
     *
     * @param formatMark              the plain format DWORD
     * @param version                 the information section version WORD
     * @param trailerOffsetAdjustment the displacement from the end of the header
     * @return the encoded saved-game header
     */
    private static byte @NotNull [] createHeader(int formatMark, int version, int trailerOffsetAdjustment) {
        SaveFileWriter output = createInformationHeader(formatMark, version);
        int trailerOffsetPosition = output.getPosition();

        output.writeDword(0);
        output.writeSection(new byte[SaveGameFile.PLAYERS_SIZE]);
        output.writeSection(new byte[GameContext.CONTEXT_SIZE]);
        output.writeDword(SAVING_PLAYER_SLOT);
        output.patchDword(trailerOffsetPosition, output.getPosition() + trailerOffsetAdjustment);

        return output.toByteArray();
    }

    /**
     * Creates the start of a header: the banner, the format mark and the game information section with {@link #SAVE_GAME_ID}.
     *
     * @param formatMark the plain format DWORD
     * @param version    the information section version WORD
     * @return the writer holding the start of the header
     */
    private static @NotNull SaveFileWriter createInformationHeader(int formatMark, int version) {
        SaveGameDescription description = SaveGameRoundTripScenario.createDescription(false, "header");
        ByteBuffer information = ByteBuffer.allocate(GameInformationSection.SIZE).order(ByteOrder.LITTLE_ENDIAN);

        information.putShort(0, (short) GameInformationSection.FORMAT);
        information.putShort(Short.BYTES, (short) version);
        information.putInt(SAVE_GAME_ID_OFFSET, SAVE_GAME_ID);

        SaveFileWriter output = new SaveFileWriter();

        output.writeBytes(description.toBannerBytes());
        output.writeBytes(new byte[]{(byte) SaveGameDescription.END_OF_BANNER});
        output.writeDword(formatMark);
        output.writeSection(information.array());

        return output;
    }


    @Test
    void layout_parse_should_reject_a_missing_banner_with_a_retained_cause() {
        for (byte[] contents : new byte[][]{new byte[0], {1, 2, 3}}) {
            IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class, () -> SaveGameLayoutCheck.parse(contents));

            Assertions.assertInstanceOf(IOException.class, exception.getCause());
            Assertions.assertEquals(LAYOUT_FAILURE_PREFIX + MISSING_BANNER_MESSAGE, exception.getMessage());
            Assertions.assertEquals(MISSING_BANNER_MESSAGE, exception.getCause().getMessage());
        }
    }

    @Test
    void layout_parse_should_reject_a_truncated_startup_header() {
        for (int formatLength : new int[]{0, Integer.BYTES}) {
            ByteBuffer contents = ByteBuffer.allocate(Byte.BYTES + formatLength).order(ByteOrder.LITTLE_ENDIAN);

            contents.put((byte) SaveGameDescription.END_OF_BANNER);

            if (formatLength != 0) {
                contents.putInt(SaveGameFile.FORMAT_MARK);
            }

            IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                                                                         () -> SaveGameLayoutCheck.parse(contents.array()));

            Assertions.assertInstanceOf(IOException.class, exception.getCause());
            Assertions.assertEquals(TRUNCATED_MESSAGE_PREFIX + contents.capacity() + ".", exception.getCause().getMessage());
        }
    }

    @Test
    void layout_parse_should_reject_a_format_mark_of_no_known_layout() {
        byte[] contents = createHeader(SaveGameFile.FORMAT_MARK ^ 1, GameInformationSection.VERSION, 0);
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class, () -> SaveGameLayoutCheck.parse(contents));

        Assertions.assertInstanceOf(IOException.class, exception.getCause());
        Assertions.assertEquals("The file is no saved game of a known layout (mark 0x" + Integer.toHexString(SaveGameFile.FORMAT_MARK ^ 1) + ").",
                                exception.getCause().getMessage());
        Assertions.assertFalse(SaveGameFile.isSaveFile(contents));
    }

    @Test
    void parse_should_take_the_layout_a_simulation_extension_finds_by_the_format_mark() throws Throwable {
        byte[] contents = createHeader(EXTENSION_FORMAT_MARK, GameInformationSection.VERSION, 0);
        SaveLayout layout = new ExtensionLayout();
        RecordingSimulationPluginSource.Recording recording = new RecordingSimulationPluginSource.Recording();

        recording.setSaveLayout(layout);

        Assertions.assertThrows(IOException.class, () -> SaveGameFile.parse(contents), "no extension finds the mark");

        RecordingSimulationPluginSource.record(recording, () -> {
            Assertions.assertTrue(SaveGameFile.isSaveFile(contents));
            Assertions.assertSame(layout, SaveGameFile.parse(contents).getLayout());
        });
    }

    @Test
    void layout_parse_should_reject_an_unsupported_information_version() {
        byte[] contents = createHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION + 1, 0);
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class, () -> SaveGameLayoutCheck.parse(contents));

        Assertions.assertInstanceOf(IOException.class, exception.getCause());
        Assertions.assertEquals("The saved game has format " + INFORMATION_FORMAT + " version " + (INFORMATION_VERSION + 1) +
                                "; only " + INFORMATION_FORMAT + " version " + INFORMATION_VERSION + " is read.",
                                exception.getCause().getMessage());
    }

    @Test
    void layout_parse_should_reject_a_trailer_before_or_after_the_body_start() {
        for (int adjustment : new int[]{-1, 1}) {
            byte[] contents = createHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION, adjustment);
            IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class, () -> SaveGameLayoutCheck.parse(contents));

            Assertions.assertInstanceOf(IOException.class, exception.getCause());
            Assertions.assertEquals("The saved game has the trailer offset " + (contents.length + adjustment) + " outside its game parts.",
                                    exception.getCause().getMessage());
        }
    }

    @Test
    void parse_should_read_a_valid_header_without_game_parts() throws IOException {
        byte[] contents = createHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION, 0);
        SaveGameFile file = SaveGameFile.parse(contents);
        ByteBuffer information = ByteBuffer.wrap(file.getInformation()).order(ByteOrder.LITTLE_ENDIAN);

        Assertions.assertTrue(SaveGameFile.isSaveFile(contents));
        Assertions.assertInstanceOf(NativeSaveLayout.class, file.getLayout());
        Assertions.assertEquals(INFORMATION_FORMAT, Short.toUnsignedInt(information.getShort(0)));
        Assertions.assertEquals(INFORMATION_VERSION, Short.toUnsignedInt(information.getShort(Short.BYTES)));
        Assertions.assertEquals(PLAYERS_SIZE, file.getPlayers().length);
        Assertions.assertEquals(GAME_STRUCTURE_SIZE, file.getGameStructure().length);
        Assertions.assertEquals(SAVING_PLAYER_SLOT, file.getRecordSlot());
        Assertions.assertEquals(contents.length, file.openBody().getPosition());
        Assertions.assertEquals(contents.length, file.openTrailer().getPosition());
        Assertions.assertArrayEquals(contents, file.toByteArray());
        Assertions.assertEquals(SAVE_GAME_ID, file.getSaveGameId());
    }

    @Test
    void read_save_game_id_should_read_the_information_section_without_the_later_sections() throws IOException {
        SaveFileWriter output = createInformationHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION);

        output.writeBytes(new byte[LATER_SECTIONS_SIZE]);

        ByteArrayInputStream input = new ByteArrayInputStream(output.toByteArray());

        Assertions.assertEquals(SAVE_GAME_ID, SaveGameFile.readSaveGameId(input));
        Assertions.assertEquals(LATER_SECTIONS_SIZE, input.available(), "the bytes after the information section are not read");
    }

    @Test
    void read_save_game_id_should_reject_an_unknown_format_mark_and_an_unsupported_version() {
        byte[] unknownMark = createInformationHeader(SaveGameFile.FORMAT_MARK ^ 1, GameInformationSection.VERSION).toByteArray();
        byte[] unsupportedVersion = createInformationHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION + 1).toByteArray();

        Assertions.assertThrows(IOException.class, () -> SaveGameFile.readSaveGameId(new ByteArrayInputStream(unknownMark)));
        Assertions.assertThrows(IOException.class, () -> SaveGameFile.readSaveGameId(new ByteArrayInputStream(unsupportedVersion)));
        Assertions.assertThrows(IOException.class, () -> SaveGameFile.readSaveGameId(new ByteArrayInputStream(new byte[]{1, 2, 3})), "no banner");
    }

    @Test
    void layout_parse_should_preserve_the_first_missing_body_part_failure() {
        byte[] contents = createHeader(SaveGameFile.FORMAT_MARK, GameInformationSection.VERSION, 0);
        UncheckedIOException exception = Assertions.assertThrows(UncheckedIOException.class, () -> SaveGameLayoutCheck.parse(contents));

        Assertions.assertEquals(TRUNCATED_MESSAGE_PREFIX + contents.length + ".", exception.getCause().getMessage());
    }
}
