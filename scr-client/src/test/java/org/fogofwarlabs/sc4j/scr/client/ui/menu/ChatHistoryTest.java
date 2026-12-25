package org.fogofwarlabs.sc4j.scr.client.ui.menu;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.client.extension.RecordingTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatText;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ListBox;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Checks colour-preserving message wrapping, closed history, live appends, row limits and scrolling, and that records wrap again once their
 * shown text comes.
 */
final class ChatHistoryTest {
    /**
     * Every character is {@code 10} pixels wide.
     */
    private static final double CHARACTER_WIDTH = 10.0;
    private static final @NotNull ToDoubleFunction<String> MEASURE = text -> text.length() * CHARACTER_WIDTH;
    /**
     * Measures every code point but an unpaired surrogate {@code 10} pixels wide.
     */
    private static final @NotNull ToDoubleFunction<String> CODE_POINT_MEASURE = text -> text.codePoints()
                                                                                            .filter(codePoint -> codePoint < Character.MIN_SURROGATE ||
                                                                                                                 codePoint > Character.MAX_SURROGATE)
                                                                                            .count() * CHARACTER_WIDTH;
    private static final @NotNull String EMOJI = "\uD83D\uDE00";
    private static final int CODE = 2;
    private static final int SENDER = 0xF40404FF;
    /**
     * A row width of four characters.
     */
    private static final float NARROW_WIDTH = 40;
    /**
     * A row width of ten characters.
     */
    private static final float SHORT_TEXT_WIDTH = 100;
    /**
     * The row width of the list control: its right edge {@code 16 + 370 - 1} less {@code 50}.
     */
    private static final float ROW_WIDTH = 335;
    private static final int SHOWN_ROWS = 3;
    private static final int MANY_SHOWN_ROWS = 10;
    private static final int EXTRA_LINES = 10;
    /**
     * The first shown row of a scrolled full list.
     */
    private static final int SCROLLED_ROW = 100;
    /**
     * The most rows that the history fills into its list.
     */
    private static final int MAXIMUM_ROWS = 0xFF;
    private static final int LIST_CONTROL = 1;
    private static final int LIST_LEFT = 16;
    private static final int LIST_TOP = 40;
    private static final int LIST_WIDTH = 370;
    private static final int LIST_HEIGHT = 220;

    /**
     * The sender prefix of a chat line.
     */
    private static final @NotNull String PREFIX = "Other: ";
    /**
     * A shown text that takes three rows after {@link #PREFIX} at {@link #ROW_WIDTH}, and one that takes two.
     */
    private static final @NotNull String THREE_ROW_TEXT = "x".repeat(80);
    private static final @NotNull String TWO_ROW_TEXT = "x".repeat(40);
    private static final int SHORT_LINES = 10;
    private static final int PRESENTED_LINE = 1;
    private static final int SCROLLED_TOP_ROW = 4;
    private static final int SELECTED_ROW = 5;

    private static @NotNull ShownChatText present(@NotNull RecordingTextPresenter presenter, @NotNull String text) {
        return ShownChatText.present(presenter, new ScrChatText(text, 0, ScrChatKind.SAY, ScrChatSurface.GAME, Locale.ENGLISH));
    }

    private static @NotNull ControlDefinition createListControl() {
        return ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.LISTBOX), LIST_CONTROL,
                                                   LIST_LEFT, LIST_TOP, LIST_WIDTH, LIST_HEIGHT,
                                                   Set.of("WS_VISIBLE"), "", List.of());
    }

    @Test
    void wrap_should_carry_last_color_code_to_next_row() {
        List<String> rows = ChatHistory.wrap("ab\u0007cdefgh", MEASURE, NARROW_WIDTH);

        Assertions.assertEquals(List.of("ab\u0007c", "\u0007def", "\u0007gh"), rows);
        Assertions.assertEquals(List.of("short"), ChatHistory.wrap("short", MEASURE, SHORT_TEXT_WIDTH));
    }

    @Test
    void row_width_should_end_before_the_list_right_edge() {
        Assertions.assertEquals(ROW_WIDTH, ChatHistory.getRowWidth(createListControl()));
    }

    @Test
    void wrap_should_carry_only_color_codes() {
        Assertions.assertEquals(List.of("ab\tc", "defg", "h"), ChatHistory.wrap("ab\tcdefgh", MEASURE, NARROW_WIDTH));
    }

    @Test
    void wrap_should_keep_surrogate_pairs_in_one_row() {
        List<String> rows = ChatHistory.wrap("a" + EMOJI.repeat(5), CODE_POINT_MEASURE, NARROW_WIDTH);

        Assertions.assertEquals(List.of("a" + EMOJI.repeat(3), EMOJI.repeat(2)), rows);
    }

    @Test
    void chat_history_keeps_records_and_appends_only_while_open() {
        ChatHistory history = new ChatHistory();

        history.add("one", CODE);
        history.add("two", CODE);

        ListBox list = new ListBox(createListControl(), "dlg");

        history.open(list, MEASURE, SHOWN_ROWS);

        Assertions.assertEquals(2, list.getCount());

        history.add("three", CODE);
        history.add("four", CODE);

        Assertions.assertEquals(4, list.getCount());
        Assertions.assertEquals(1, list.getTopRow(), "a list showing its last row keeps the new last row in view");

        history.close();

        Assertions.assertNull(history.getList());

        history.add("five", CODE);

        Assertions.assertEquals(4, list.getCount(), "a closed dialog's list takes no rows");
        Assertions.assertEquals(5, history.getEntryCount());
    }

    @Test
    void add_should_select_new_last_row_of_open_list() {
        ChatHistory history = new ChatHistory();
        ListBox list = new ListBox(createListControl(), "dlg");

        history.open(list, MEASURE, SHOWN_ROWS);
        history.add("one", CODE, SENDER);

        Assertions.assertEquals(0, list.getSelection(), "adding a line selects the new last row");

        history.add("two", CODE);

        Assertions.assertEquals(1, list.getSelection());
    }

    @Test
    void open_should_fill_list_with_at_most_maximum_rows() {
        ChatHistory history = new ChatHistory();

        for (int index = 0; index < ChatHistory.MAXIMUM_ROWS + EXTRA_LINES; index++) {
            history.add("line " + index, CODE);
        }

        ListBox list = new ListBox(createListControl(), "dlg");

        history.open(list, MEASURE, MANY_SHOWN_ROWS);

        Assertions.assertEquals(MAXIMUM_ROWS, list.getCount());
    }

    @Test
    void add_to_full_list_should_keep_shown_rows() {
        ChatHistory history = new ChatHistory();

        for (int index = 0; index < ChatHistory.MAXIMUM_ROWS; index++) {
            history.add("line " + index, CODE);
        }

        ListBox list = new ListBox(createListControl(), "dlg");

        history.open(list, MEASURE, MANY_SHOWN_ROWS);
        list.select(SCROLLED_ROW, MANY_SHOWN_ROWS);
        history.add("new", CODE);

        Assertions.assertEquals(MAXIMUM_ROWS, list.getCount());
        Assertions.assertEquals(SCROLLED_ROW - 1, list.getTopRow(), "the first row goes and the shown rows stay in view");

        list.select(list.getCount() - MANY_SHOWN_ROWS - 1, MANY_SHOWN_ROWS);

        int topRow = list.getTopRow();

        history.add("newer", CODE);

        Assertions.assertEquals(topRow - 1, list.getTopRow(), "a list one row above its end does not follow the new row");
    }

    @Test
    void update_should_rewrap_an_entry_whose_shown_text_came() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChatHistory history = new ChatHistory();
        ListBox list = new ListBox(createListControl(), "dlg");

        history.add("one", CODE);
        history.add(PREFIX, present(presenter, "hi"), CODE, SENDER);
        history.open(list, MEASURE, SHOWN_ROWS);

        Assertions.assertEquals(2, list.getCount());

        presenter.getChats().getFirst().show(THREE_ROW_TEXT);

        Assertions.assertEquals(2, list.getCount(), "The rows stay until the list updates.");

        history.update();

        Assertions.assertEquals(4, list.getCount(), "The record wraps its shown text after its prefix.");
        Assertions.assertEquals(3, list.getSelection(), "A list at its end keeps its last row selected.");
        Assertions.assertEquals(1, list.getTopRow());

        history.update();

        Assertions.assertEquals(4, list.getCount(), "A record wraps again only when its shown text changes.");
    }

    @Test
    void update_should_keep_the_top_entry_in_view() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChatHistory history = new ChatHistory();
        ListBox list = new ListBox(createListControl(), "dlg");

        for (int index = 0; index < SHORT_LINES; index++) {
            if (index == PRESENTED_LINE) {
                history.add(PREFIX, present(presenter, "hi"), CODE, SENDER);
            } else {
                history.add("line " + index, CODE);
            }
        }

        history.open(list, MEASURE, SHOWN_ROWS);
        list.scrollTo(SCROLLED_TOP_ROW, SHOWN_ROWS);
        list.select(SELECTED_ROW, SHOWN_ROWS);
        presenter.getChats().getFirst().show(TWO_ROW_TEXT);
        history.update();

        Assertions.assertEquals(SHORT_LINES + 1, list.getCount());
        Assertions.assertEquals(SCROLLED_TOP_ROW + 1, list.getTopRow(), "The top record stays the top row below the longer record.");
        Assertions.assertEquals(SELECTED_ROW + 1, list.getSelection(), "The selected record stays selected.");
    }

    @Test
    void open_should_take_shown_texts_that_came_while_closed() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChatHistory history = new ChatHistory();
        ListBox list = new ListBox(createListControl(), "dlg");

        history.add(PREFIX, present(presenter, "hi"), CODE, SENDER);
        history.open(list, MEASURE, SHOWN_ROWS);

        Assertions.assertEquals(1, list.getCount());

        history.close();
        presenter.getChats().getFirst().show(THREE_ROW_TEXT);
        history.update();
        history.open(list, MEASURE, SHOWN_ROWS);

        Assertions.assertEquals(3, list.getCount());
    }

    @Test
    void update_should_rewrap_the_original_texts_while_the_presenter_shows_them() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChatHistory history = new ChatHistory();
        ListBox list = new ListBox(createListControl(), "dlg");

        history.add(PREFIX, present(presenter, "hi"), CODE, SENDER);
        history.open(list, MEASURE, SHOWN_ROWS);
        presenter.getChats().getFirst().show(THREE_ROW_TEXT);
        history.update();

        Assertions.assertEquals(3, list.getCount());

        presenter.setOriginalTextsShown(true);
        history.update();

        Assertions.assertEquals(1, list.getCount(), "The record shows its original text.");

        presenter.setOriginalTextsShown(false);
        history.update();

        Assertions.assertEquals(3, list.getCount(), "The record shows its shown text again.");
    }
}
