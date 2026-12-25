package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.extension.RecordingTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.ChatHistory;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * Checks that the message area draws the shown texts of other players' chat and of map texts in place of their lines while the lines keep
 * their bytes, styles and deadlines, which texts are presented, and that every line shows its bytes while the presenter shows the original
 * texts.
 */
final class MessageAreaTextsTest {
    /**
     * The layout that keeps every text on one line.
     */
    private static final MessageLines.@NotNull TextLayout SINGLE_LINE = text -> new int[]{text.length};
    /**
     * The piece length of the layout that breaks a text every {@value} bytes.
     */
    private static final int PIECE_LENGTH = 10;
    /**
     * The layout that breaks a text every {@link #PIECE_LENGTH} bytes.
     */
    private static final MessageLines.@NotNull TextLayout FIXED_PIECES = text -> {
        int[] ends = new int[(text.length + PIECE_LENGTH - 1) / PIECE_LENGTH];

        for (int index = 0; index < ends.length; index++) {
            ends[index] = Math.min((index + 1) * PIECE_LENGTH, text.length);
        }

        return ends;
    };
    /**
     * The layout that ends a piece after each line feed.
     */
    private static final MessageLines.@NotNull TextLayout LINE_FEED_PIECES = text -> {
        int count = 0;

        for (int index = 0; index < text.length; index++) {
            if (text[index] == '\n' || index == text.length - 1) {
                count++;
            }
        }

        int[] ends = new int[count];
        int piece = 0;

        for (int index = 0; index < text.length; index++) {
            if (text[index] == '\n' || index == text.length - 1) {
                ends[piece++] = index + 1;
            }
        }

        return ends;
    };
    /**
     * A menu a map lays out in eleven centered rows with blank rows between them and a colour code at the start of each row.
     */
    private static final @NotNull String SPEED_MENU = "\u0013\u00071배속\r\n\r\n\r\n\r\n\u0013\u0003게임 배속을 선택하세요!\r\n" +
                                                      "\u0013\u00074배속\r\n\r\n" +
                                                      "\u0013\u00044배속은 렉 때문에 적용이 잘 안될 수 있습니다.\r\n\r\n\r\n\u0013\u00073배속";
    /**
     * The rows of {@link #SPEED_MENU} counted from its first row.
     */
    private static final int FIRST_SPEED_ROW = 0;
    private static final int TITLE_ROW = 4;
    private static final int SPEED_ROW = 5;
    private static final int WARNING_ROW = 7;
    private static final int LAST_SPEED_ROW = 10;
    private static final int MESSAGE_ROWS = 13;

    /**
     * The first message line of a game, then the line the next piece takes.
     */
    private static final int FIRST_LINE = 10;
    private static final int SECOND_LINE = 0;
    /**
     * A rotating line no message has written yet.
     */
    private static final int MEMORY_LINE = 3;
    private static final int FIRST_PLAYER = 0;
    private static final int SECOND_PLAYER = 1;
    private static final int NAME_COLOR = 0x11223344;
    private static final int HOST_CLOCK = 500;
    private static final int SETTLED = HOST_CLOCK + MessageAreaTexts.SETTLED_LINE_MILLISECONDS;
    private static final int FRAME_MILLISECONDS = 42;
    private static final int CHAT_TEXT_STYLE = 2;
    private static final int TRIGGER_TEXT_STYLE = 2;
    private static final @NotNull Locale TARGET = Locale.ENGLISH;
    private static final @NotNull IntPredicate EVERY_SENDER = sender -> true;

    private static @NotNull MessageLines createLines(MessageLines.@NotNull TextLayout layout) {
        MessageLines lines = new MessageLines();

        lines.setLayout(layout);
        lines.setHostClock(() -> HOST_CLOCK);
        lines.setPlayerNames(new byte[][]{"Alpha".getBytes(StandardCharsets.UTF_8), "Bravo".getBytes(StandardCharsets.UTF_8)});
        lines.setNameColors(sender -> NAME_COLOR);
        lines.setLocalPlayer(SECOND_PLAYER);

        return lines;
    }

    private static @NotNull MessageAreaTexts install(@NotNull MessageLines lines, MessageLines.@NotNull TextLayout layout,
                                                     @NotNull ScrTextPresenter presenter, @NotNull IntPredicate humanSenders) {
        GameChatTexts chatTexts = new GameChatTexts(presenter, TARGET, ScrChatSurface.GAME, humanSenders, new ChatHistory());
        MessageAreaTexts texts = new MessageAreaTexts(lines, layout, presenter, TARGET, chatTexts);

        lines.setChatListener(chatTexts);
        lines.setTextListener(texts);

        return texts;
    }

    private static int getRowLine(int row) {
        return (FIRST_LINE + row) % MessageLines.ROTATING_LINES;
    }

    private static @Nullable String findText(@NotNull MessageAreaTexts texts, @NotNull MessageLines lines, int line, int hostTime) {
        MessageSubstitute substitute = texts.findSubstitute(line, lines.getLine(line), hostTime);

        return substitute == null ? null : substitute.getText();
    }

    private static @Nullable String findRowText(@NotNull MessageAreaTexts texts, @NotNull MessageLines lines, int row) {
        return findText(texts, lines, getRowLine(row), HOST_CLOCK);
    }

    private static void writeMemory(@NotNull MessageLines lines, int line, @NotNull String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        for (int index = 0; index < bytes.length; index++) {
            lines.writeByte(line * MessageLines.LINE_SIZE + index, bytes[index]);
        }
    }

    private static @NotNull List<String> getLineMapTexts(@NotNull RecordingTextPresenter presenter) {
        return presenter.getLineMapTexts().stream().map(RecordingTextPresenter.LineMapText::getText).toList();
    }

    @Test
    void another_players_chat_shows_its_shown_text_while_the_line_keeps_its_bytes() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeChat(FIRST_PLAYER, "안녕".getBytes(StandardCharsets.UTF_8));

        byte[] written = lines.getLine(FIRST_LINE);
        int deadline = lines.getDeadline(FIRST_LINE);

        Assertions.assertEquals(1, presenter.getChats().size());
        Assertions.assertEquals("안녕", presenter.getChats().getFirst().getText(), "Only the text is presented, without the sender prefix.");
        Assertions.assertNull(texts.findSubstitute(FIRST_LINE, written, HOST_CLOCK), "The line shows its bytes until the shown text comes.");

        presenter.getChats().getFirst().show("hello");

        MessageSubstitute substitute = texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK);

        Assertions.assertNotNull(substitute);
        Assertions.assertEquals("Alpha:\u0002 hello", substitute.getText());
        Assertions.assertEquals(CHAT_TEXT_STYLE, substitute.getStyle());
        Assertions.assertEquals(NAME_COLOR, substitute.getColor());
        Assertions.assertArrayEquals(written, lines.getLine(FIRST_LINE), "The line keeps its bytes.");
        Assertions.assertEquals(deadline, lines.getDeadline(FIRST_LINE), "The line keeps its deadline.");
        Assertions.assertEquals(CHAT_TEXT_STYLE, lines.getStyle(FIRST_LINE));
        Assertions.assertEquals(NAME_COLOR, lines.getColor(FIRST_LINE));
        Assertions.assertEquals(1, presenter.getChats().size(), "The message area and the chat history share one shown text.");
    }

    @Test
    void overwritten_bytes_stop_the_substitution() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeChat(FIRST_PLAYER, "gg".getBytes(StandardCharsets.UTF_8));
        presenter.getChats().getFirst().show("good game");

        Assertions.assertNotNull(texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK));

        int offset = FIRST_LINE * MessageLines.LINE_SIZE;
        int original = lines.readByte(offset);

        lines.writeByte(offset, 'X');

        Assertions.assertNull(texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK), "A line written over shows its bytes.");

        lines.writeByte(offset, original);

        Assertions.assertNull(texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK), "The substitution stays stopped.");
    }

    @Test
    void a_shown_chat_text_takes_the_rotating_lines_of_its_message() {
        MessageLines lines = createLines(FIXED_PIECES);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, FIXED_PIECES, presenter, EVERY_SENDER);

        lines.writeChat(FIRST_PLAYER, "abcdefghijkl".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(1, presenter.getChats().size(), "A chat message is presented as one unit.");

        presenter.getChats().getFirst().show("xy");

        MessageSubstitute first = texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK);
        MessageSubstitute second = texts.findSubstitute(SECOND_LINE, lines.getLine(SECOND_LINE), HOST_CLOCK);

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(second);
        Assertions.assertEquals("Alpha:\u0002 xy", first.getText());
        Assertions.assertEquals("", second.getText(), "A line without a piece of the shown text shows nothing.");
    }

    @Test
    void received_whispers_show_their_shown_text() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeWhisper("<From: %s>", "Zeratul#abcd12", "en taro".getBytes(StandardCharsets.UTF_8), true);
        presenter.getChats().getFirst().show("honor");

        Assertions.assertEquals("en taro", presenter.getChats().getFirst().getText());
        Assertions.assertEquals("<From: Zeratul#abcd12> honor", findText(texts, lines, FIRST_LINE, HOST_CLOCK));
    }

    @Test
    void own_lines_and_sent_whispers_keep_their_bytes() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeChat(SECOND_PLAYER, "mine".getBytes(StandardCharsets.UTF_8));
        lines.writeWhisper("<To: %s>", "Zeratul#abcd12", "sent".getBytes(StandardCharsets.UTF_8), false);

        Assertions.assertEquals(List.of(), presenter.getChats());
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));
    }

    @Test
    void texts_of_senders_that_are_not_human_keep_their_bytes() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, sender -> sender != FIRST_PLAYER);

        lines.writeChat(FIRST_PLAYER, "attack".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(List.of(), presenter.getChats());
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));
    }

    @Test
    void trigger_text_shows_its_shown_text_while_the_line_keeps_its_bytes() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeTriggerText("\u0004Défendez la base".getBytes(StandardCharsets.UTF_8), true, 0);

        byte[] written = lines.getLine(FIRST_LINE);
        int deadline = lines.getDeadline(FIRST_LINE);

        Assertions.assertEquals(List.of("\u0004Défendez la base"), getLineMapTexts(presenter));
        Assertions.assertEquals(TARGET, presenter.getLineMapTexts().getFirst().getTarget());
        Assertions.assertNull(texts.findSubstitute(FIRST_LINE, written, HOST_CLOCK));

        presenter.getLineMapTexts().getFirst().show("\u0004Defend the base");

        MessageSubstitute substitute = texts.findSubstitute(FIRST_LINE, lines.getLine(FIRST_LINE), HOST_CLOCK);

        Assertions.assertNotNull(substitute);
        Assertions.assertEquals("\u0004Defend the base", substitute.getText());
        Assertions.assertEquals(TRIGGER_TEXT_STYLE, substitute.getStyle());
        Assertions.assertEquals(0, substitute.getColor());
        Assertions.assertArrayEquals(written, lines.getLine(FIRST_LINE), "The line keeps its bytes.");
        Assertions.assertEquals(deadline, lines.getDeadline(FIRST_LINE), "The line keeps its deadline.");
        Assertions.assertTrue(lines.isTriggerText(FIRST_LINE), "The line keeps its trigger flag.");
    }

    @Test
    void the_unchanged_presenter_watches_no_line_and_changes_nothing() {
        MessageLines lines = createLines(SINGLE_LINE);

        writeMemory(lines, MessageLines.SYSTEM_LINE, "Tenez bon");

        MessageAreaTexts texts = install(lines, SINGLE_LINE, ScrTextPresenter.UNCHANGED, EVERY_SENDER);

        lines.writeChat(FIRST_PLAYER, "gg".getBytes(StandardCharsets.UTF_8));
        lines.writeTriggerText("Défendez la base".getBytes(StandardCharsets.UTF_8), true, 0);
        writeMemory(lines, MEMORY_LINE, "Tenez bon");

        for (int line = 0; line < MessageLines.LINE_COUNT; line++) {
            if (lines.getLine(line).length > 0) {
                Assertions.assertNull(texts.findSubstitute(line, lines.getLine(line), HOST_CLOCK));
                Assertions.assertNull(texts.findSubstitute(line, lines.getLine(line), SETTLED), "Line " + line + " shows its bytes.");
            }
        }
    }

    @Test
    void a_line_written_by_memory_is_presented_once_its_bytes_settle() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        writeMemory(lines, MEMORY_LINE, "Tenez bon");

        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED - 1));
        Assertions.assertEquals(List.of(), getLineMapTexts(presenter), "Bytes that have not settled are not presented.");
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED));
        Assertions.assertEquals(List.of("Tenez bon"), getLineMapTexts(presenter));

        presenter.getLineMapTexts().getFirst().show("Hold on");

        Assertions.assertEquals("Hold on", findText(texts, lines, MEMORY_LINE, SETTLED));
        Assertions.assertArrayEquals("Tenez bon".getBytes(StandardCharsets.UTF_8), lines.getLine(MEMORY_LINE), "The line keeps its bytes.");

        writeMemory(lines, MEMORY_LINE, "Tenez fort");

        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED), "Changed bytes show as they are.");
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED + 1));
        Assertions.assertEquals(1, presenter.getLineMapTexts().size(), "The changed bytes wait until they settle again.");
    }

    @Test
    void a_message_written_over_a_memory_line_is_not_presented() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        writeMemory(lines, FIRST_LINE, "Tenez bon");

        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));

        lines.writeGameMessage("Nuclear launch detected.".getBytes(StandardCharsets.UTF_8), 0);

        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, SETTLED));
        Assertions.assertEquals(List.of(), getLineMapTexts(presenter));
    }

    @Test
    void the_system_line_written_by_memory_is_presented_until_the_game_writes_it() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        writeMemory(lines, MessageLines.SYSTEM_LINE, "Tenez bon");

        Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED));
        Assertions.assertEquals(List.of("Tenez bon"), getLineMapTexts(presenter));

        presenter.getLineMapTexts().getFirst().show("Hold on");

        Assertions.assertEquals("Hold on", findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED));

        lines.writeSystemLine("Invalid location.".getBytes(StandardCharsets.UTF_8), HOST_CLOCK);

        Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED), "A text the game writes shows its bytes.");
        Assertions.assertEquals(1, presenter.getLineMapTexts().size());
    }

    @Test
    void a_memory_line_whose_shown_text_is_known_shows_it_at_once() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        writeMemory(lines, MEMORY_LINE, "Vague 3");

        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED));

        presenter.getLineMapTexts().getFirst().show("Wave 3");

        Assertions.assertEquals("Wave 3", findText(texts, lines, MEMORY_LINE, SETTLED));

        writeMemory(lines, MEMORY_LINE, "Vague 4");

        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED + 1), "A text not presented yet shows its bytes until it settles.");

        writeMemory(lines, MEMORY_LINE, "Vague 3");

        Assertions.assertEquals("Wave 3", findText(texts, lines, MEMORY_LINE, SETTLED + 2),
                                "A known shown text does not wait for the bytes to settle.");
        Assertions.assertEquals(1, presenter.getLineMapTexts().size());
    }

    @Test
    void the_system_line_a_map_writes_over_the_games_text_in_each_frame_is_presented() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        for (int time = HOST_CLOCK; time < SETTLED + FRAME_MILLISECONDS; time += FRAME_MILLISECONDS) {
            lines.writeSystemLine("Invalid location.".getBytes(StandardCharsets.UTF_8), time);
            writeMemory(lines, MessageLines.SYSTEM_LINE, "Tenez bon\0");

            Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, time));
        }

        Assertions.assertEquals(List.of("Tenez bon"), getLineMapTexts(presenter));

        presenter.getLineMapTexts().getFirst().show("Hold on");
        lines.writeSystemLine("Invalid location.".getBytes(StandardCharsets.UTF_8), SETTLED);
        writeMemory(lines, MessageLines.SYSTEM_LINE, "Tenez bon\0");

        Assertions.assertEquals("Hold on", findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED));
    }

    @Test
    void lines_written_before_the_message_area_existed_are_presented_once_their_bytes_settle() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();

        writeMemory(lines, MessageLines.SYSTEM_LINE, "Tenez bon");
        lines.writeTriggerText("Gardez la base".getBytes(StandardCharsets.UTF_8), 0);

        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED));
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, SETTLED));
        Assertions.assertEquals(List.of("Tenez bon", "Gardez la base"), getLineMapTexts(presenter));

        presenter.getLineMapTexts().get(0).show("Hold on");
        presenter.getLineMapTexts().get(1).show("Guard the base");

        Assertions.assertEquals("Hold on", findText(texts, lines, MessageLines.SYSTEM_LINE, SETTLED));
        Assertions.assertEquals("Guard the base", findText(texts, lines, FIRST_LINE, SETTLED));
    }

    @Test
    void lines_written_without_notice_are_presented_after_a_redraw() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.setTextListener(null);
        lines.writeTriggerText("Gardez la base".getBytes(StandardCharsets.UTF_8), 0);

        Assertions.assertNull(findText(texts, lines, FIRST_LINE, SETTLED));
        Assertions.assertEquals(List.of(), getLineMapTexts(presenter), "A line written without notice shows its bytes.");

        texts.redraw();

        Assertions.assertNull(findText(texts, lines, FIRST_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, FIRST_LINE, SETTLED));
        Assertions.assertEquals(List.of("Gardez la base"), getLineMapTexts(presenter));

        presenter.getLineMapTexts().getFirst().show("Guard the base");

        Assertions.assertEquals("Guard the base", findText(texts, lines, FIRST_LINE, SETTLED));
    }

    @Test
    void a_trigger_text_laid_out_in_lines_is_presented_line_by_line_and_keeps_its_rows() {
        MessageLines lines = createLines(LINE_FEED_PIECES);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, LINE_FEED_PIECES, presenter, EVERY_SENDER);

        lines.writeTriggerText(SPEED_MENU.getBytes(StandardCharsets.UTF_8), true, 0);

        Assertions.assertEquals(List.of("\u0013\u00071배속\r\n",
                                        "\u0013\u0003게임 배속을 선택하세요!\r\n",
                                        "\u0013\u00074배속\r\n",
                                        "\u0013\u00044배속은 렉 때문에 적용이 잘 안될 수 있습니다.\r\n",
                                        "\u0013\u00073배속"),
                                getLineMapTexts(presenter),
                                "Each line with letters is presented by itself; blank lines are not presented.");

        List<RecordingTextPresenter.LineMapText> presented = presenter.getLineMapTexts();

        presented.get(1).show("\u0013\u0003Choose the game speed!\r\n");

        Assertions.assertEquals("\u0013\u0003Choose the game speed!\r\n", findRowText(texts, lines, TITLE_ROW));
        Assertions.assertNull(findRowText(texts, lines, FIRST_SPEED_ROW), "A line shows its bytes until its own shown text comes.");

        presented.get(0).show("\u0013\u00071x speed\r\n");
        presented.get(2).show("\u0013\u00074x speed\r\n");
        presented.get(3).show("\u0013\u00044x speed may not apply well because of lag.\r\n");
        presented.get(4).show("\u0013\u00073x speed");

        Assertions.assertEquals("\u0013\u00071x speed\r\n", findRowText(texts, lines, FIRST_SPEED_ROW));
        Assertions.assertEquals("\u0013\u00074x speed\r\n", findRowText(texts, lines, SPEED_ROW));
        Assertions.assertEquals("\u0013\u00044x speed may not apply well because of lag.\r\n", findRowText(texts, lines, WARNING_ROW));
        Assertions.assertEquals("\u0013\u00073x speed", findRowText(texts, lines, LAST_SPEED_ROW));

        for (int row = FIRST_SPEED_ROW + 1; row < TITLE_ROW; row++) {
            Assertions.assertNull(findRowText(texts, lines, row), "A blank row shows its bytes.");
        }

        Assertions.assertEquals(5, presenter.getLineMapTexts().size(), "The shown texts ask for nothing more.");
    }

    @Test
    void a_trigger_text_longer_than_the_rotating_lines_presents_the_rows_still_shown() {
        MessageLines lines = createLines(LINE_FEED_PIECES);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, LINE_FEED_PIECES, presenter, EVERY_SENDER);
        StringBuilder text = new StringBuilder();

        for (int row = 0; row < MESSAGE_ROWS; row++) {
            text.append("Ligne ").append((char) ('a' + row)).append(row + 1 < MESSAGE_ROWS ? "\n" : "");
        }

        lines.writeTriggerText(text.toString().getBytes(StandardCharsets.UTF_8), true, 0);

        int hiddenRows = MESSAGE_ROWS - MessageLines.ROTATING_LINES;
        List<RecordingTextPresenter.LineMapText> presented = presenter.getLineMapTexts();

        Assertions.assertEquals(MessageLines.ROTATING_LINES, presented.size(), "Only the rows still shown are presented.");
        Assertions.assertEquals("Ligne " + (char) ('a' + hiddenRows) + "\n", presented.getFirst().getText());

        for (RecordingTextPresenter.LineMapText row : presented) {
            row.show(row.getText().replace("Ligne", "Line"));
        }

        for (int row = hiddenRows; row < MESSAGE_ROWS; row++) {
            String expected = "Line " + (char) ('a' + row) + (row + 1 < MESSAGE_ROWS ? "\n" : "");

            Assertions.assertEquals(expected, findRowText(texts, lines, row));
        }
    }

    @Test
    void every_line_shows_its_bytes_while_the_presenter_shows_the_original_texts() {
        MessageLines lines = createLines(SINGLE_LINE);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        MessageAreaTexts texts = install(lines, SINGLE_LINE, presenter, EVERY_SENDER);

        lines.writeChat(FIRST_PLAYER, "gg".getBytes(StandardCharsets.UTF_8));
        lines.writeTriggerText("Défendez la base".getBytes(StandardCharsets.UTF_8), true, 0);
        writeMemory(lines, MEMORY_LINE, "Tenez bon");

        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, HOST_CLOCK));
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED));

        presenter.getChats().getFirst().show("good game");
        presenter.getLineMapTexts().get(0).show("Defend the base");
        presenter.getLineMapTexts().get(1).show("Hold on");

        int chatLine = FIRST_LINE;
        int triggerLine = SECOND_LINE;

        Assertions.assertEquals("Alpha:\u0002 good game", findText(texts, lines, chatLine, SETTLED));
        Assertions.assertEquals("Defend the base", findText(texts, lines, triggerLine, SETTLED));
        Assertions.assertEquals("Hold on", findText(texts, lines, MEMORY_LINE, SETTLED));

        presenter.setOriginalTextsShown(true);

        Assertions.assertNull(findText(texts, lines, chatLine, SETTLED));
        Assertions.assertNull(findText(texts, lines, triggerLine, SETTLED));
        Assertions.assertNull(findText(texts, lines, MEMORY_LINE, SETTLED));

        presenter.setOriginalTextsShown(false);

        Assertions.assertEquals("Alpha:\u0002 good game", findText(texts, lines, chatLine, SETTLED));
        Assertions.assertEquals("Defend the base", findText(texts, lines, triggerLine, SETTLED));
        Assertions.assertEquals("Hold on", findText(texts, lines, MEMORY_LINE, SETTLED));
        Assertions.assertEquals(1, presenter.getChats().size());
        Assertions.assertEquals(2, presenter.getLineMapTexts().size(), "Showing the originals asks for nothing again.");
    }
}
