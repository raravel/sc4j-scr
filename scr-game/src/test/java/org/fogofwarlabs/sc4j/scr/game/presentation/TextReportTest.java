package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

/**
 * Checks that the effect key of a text report is its kind, sender and text, and also its line for a line that an EUD write changed.
 */
final class TextReportTest {
    private static final byte @NotNull [] TEXT = "player3 has left the game.".getBytes(StandardCharsets.US_ASCII);
    private static final byte @NotNull [] OTHER_TEXT = "player2 has left the game.".getBytes(StandardCharsets.US_ASCII);

    private static final int SENDER = 2;
    private static final int OTHER_SENDER = 3;

    private static final int FIRST_LINE = 4;
    private static final int OTHER_FIRST_LINE = 9;
    private static final int TEXT_START = 9;

    private static @NotNull TextReport createReport(@NotNull TextReport.Kind kind, int sender, byte @NotNull [] text, int firstLine) {
        return createReport(kind, sender, text, firstLine, 0, 1);
    }

    private static @NotNull TextReport createReport(@NotNull TextReport.Kind kind, int sender, byte @NotNull [] text,
                                                    int firstLine, int textStart, int lineCount) {
        return new TextReport(kind, MessageLines.TextSource.TRIGGER_TEXT, sender,
                              text, 0, 0, textStart, firstLine, lineCount,
                              new int[]{firstLine}, new byte[][]{text}, new int[]{0}, new int[]{0}, new int[]{0});
    }


    @Test
    void create_key_should_leave_out_the_rotating_line_positions() {
        EffectKey key = createReport(TextReport.Kind.TEXT, SENDER, TEXT, FIRST_LINE).createKey();

        Assertions.assertEquals(key, createReport(TextReport.Kind.TEXT, SENDER, TEXT.clone(), OTHER_FIRST_LINE).createKey());
        Assertions.assertEquals(key, createReport(TextReport.Kind.TEXT, SENDER, TEXT, FIRST_LINE, TEXT_START, 2).createKey());
        Assertions.assertNotEquals(key, createReport(TextReport.Kind.TEXT, SENDER, OTHER_TEXT, FIRST_LINE).createKey(), "another text");
        Assertions.assertNotEquals(key, createReport(TextReport.Kind.TEXT, OTHER_SENDER, TEXT, FIRST_LINE).createKey(), "another sender");
        Assertions.assertNotEquals(key, createReport(TextReport.Kind.CHAT, SENDER, TEXT, FIRST_LINE).createKey(), "another kind");
    }

    @Test
    void create_key_should_keep_the_line_of_a_memory_write() {
        EffectKey key = createReport(TextReport.Kind.LINE_MEMORY, SENDER, TEXT, FIRST_LINE).createKey();

        Assertions.assertEquals(key, createReport(TextReport.Kind.LINE_MEMORY, SENDER, TEXT, FIRST_LINE).createKey());
        Assertions.assertNotEquals(key, createReport(TextReport.Kind.LINE_MEMORY, SENDER, TEXT, OTHER_FIRST_LINE).createKey(), "another line");
    }
}
