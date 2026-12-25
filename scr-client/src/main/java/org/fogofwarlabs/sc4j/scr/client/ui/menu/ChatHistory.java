package org.fogofwarlabs.sc4j.scr.client.ui.menu;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ListBox;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFont;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Keeps formatted message records and appends wrapped rows while the history list is open.
 * Rows retain the message colour and continuation colour codes and fit the list's row width ({@link #getRowWidth}).
 * A full list drops its first row and keeps its shown rows in view.
 * Appending selects the new last row when the list was already at its end.
 * <p>
 * A record's text shows as its {@link ShownChatText} does: once the text presenter's shown text for it comes, the open list wraps its rows
 * again ({@link #update}) and keeps its top record and selection in view; a closed list takes the shown texts at the next {@link #open}.
 */
public final class ChatHistory {
    /**
     * The most rows a list holds: the list keeps its row count in a byte.
     */
    public static final int MAXIMUM_ROWS = 0xFF;
    /**
     * The interface units a row keeps clear before the list's right edge.
     */
    private static final int ROW_RIGHT_MARGIN = 50;

    /**
     * One kept message record: its sender prefix with its colour codes, its shown text, its colour code, its starting colour, its index in the
     * records and the text its rows were last wrapped from.
     */
    private static final class Entry {
        private final @NotNull String prefix;
        private final @NotNull ShownChatText text;

        private final int code;
        private final int color;

        private final int index;

        private @NotNull String wrappedText;

        private Entry(@NotNull String prefix, @NotNull ShownChatText text, int code, int color, int index) {
            this.prefix = prefix;
            this.text   = text;

            this.code  = code;
            this.color = color;

            this.index = index;

            this.wrappedText = text.getText();
        }
    }

    /**
     * A row of the open list: the record it shows and its index among the record's rows.
     */
    private static final class Row {
        private final @NotNull Entry entry;
        private final int part;

        private Row(@NotNull Entry entry, int part) {
            this.entry = entry;
            this.part  = part;
        }
    }

    /**
     * Returns the row width of a history list: the list's right edge relative to its dialog (its left plus its width less one) less
     * {@link #ROW_RIGHT_MARGIN}, for rows measured from a pen at {@code 0}.
     *
     * @param control the list control
     * @return the row width in interface units
     */
    public static float getRowWidth(@NotNull ControlDefinition control) {
        return control.getX() + control.getWidth() - 1 - ROW_RIGHT_MARGIN;
    }

    /**
     * Wraps text before a code point exceeds the row width. Continuation rows retain the preceding row's last colour code
     * ({@link InterfaceFont#isColorCode}).
     *
     * @param text    the text
     * @param measure measures a text in the list's font
     * @param width   the row width; {@code 0} or less keeps one row
     * @return the rows
     */
    public static @NotNull List<String> wrap(@NotNull String text, @NotNull ToDoubleFunction<String> measure, float width) {
        List<String> rows = new ArrayList<>();

        if (width <= 0 || measure.applyAsDouble(text) <= width) {
            rows.add(text);

            return rows;
        }

        StringBuilder row = new StringBuilder();
        int rowStart = 0;
        char carried = 0;
        int index = 0;

        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int length = row.length();

            row.appendCodePoint(codePoint);

            // A row keeps at least one code point after its carried colour code.
            if (length > rowStart && measure.applyAsDouble(row.toString()) > width) {
                row.setLength(length);

                String finished = row.toString();

                rows.add(finished);

                for (int colorIndex = 0; colorIndex < finished.length(); colorIndex++) {
                    char colorCharacter = finished.charAt(colorIndex);

                    if (InterfaceFont.isColorCode(colorCharacter)) {
                        carried = colorCharacter;
                    }
                }

                row.setLength(0);

                if (carried != 0) {
                    row.append(carried);
                }

                rowStart = row.length();
                row.appendCodePoint(codePoint);
            }

            index += Character.charCount(codePoint);
        }

        if (!row.isEmpty()) {
            rows.add(row.toString());
        }

        return rows;
    }

    private final @NotNull List<Entry> entries;
    /**
     * The records' rows of the open list, in list order.
     */
    private final @NotNull List<Row> listedRows;

    private @Nullable ListBox list;
    private @Nullable ToDoubleFunction<String> measure;
    private float width;
    private int rows;

    /**
     * Creates a {@link ChatHistory} instance without message records for a new game.
     */
    public ChatHistory() {
        this.entries    = new ArrayList<>();
        this.listedRows = new ArrayList<>();

        this.list    = null;
        this.measure = null;
        this.width   = 0;
        this.rows    = 0;
    }

    /**
     * @return the number of kept message records
     */
    public int getEntryCount() {
        return this.entries.size();
    }

    /**
     * @return the open dialog's list, or {@code null} while the dialog is closed
     */
    public @Nullable ListBox getList() {
        return this.list;
    }


    /**
     * Keeps a message record without a starting colour whose text shows as it is.
     *
     * @param text the formatted line
     * @param code the line's colour code
     */
    public void add(@NotNull String text, int code) {
        this.add(text, code, ListBox.NO_COLOR);
    }

    /**
     * Keeps a message record whose text shows as it is.
     *
     * @param text  the formatted line
     * @param code  the line's colour code
     * @param color the packed {@code 0xRRGGBBAA} starting colour of the line (the sender's player colour), or {@link ListBox#NO_COLOR}
     */
    public void add(@NotNull String text, int code, int color) {
        this.add("", ShownChatText.of(text), code, color);
    }

    /**
     * Keeps a message record and, while the dialog is open, appends its rows to the list.
     *
     * @param prefix the sender prefix of the formatted line, colour codes included, empty for a line without one
     * @param text   the text of the line after the prefix, as it shows
     * @param code   the line's colour code
     * @param color  the packed {@code 0xRRGGBBAA} starting colour of the line (the sender's player colour), or {@link ListBox#NO_COLOR}
     */
    public void add(@NotNull String prefix, @NotNull ShownChatText text, int code, int color) {
        Entry entry = new Entry(prefix, text, code, color, this.entries.size());

        this.entries.add(entry);

        if (this.list != null && this.measure != null) {
            this.append(this.list, this.measure, this.width, entry);
        }
    }

    /**
     * Opens the dialog's list: the rows of every kept record are added at the list's row width ({@link #getRowWidth}), the last row in
     * view.
     *
     * @param list    the dialog's list control (control {@code 1})
     * @param measure measures a text in the list's font, in interface units
     * @param rows    the rows the list shows
     */
    public void open(@NotNull ListBox list, @NotNull ToDoubleFunction<String> measure, int rows) {
        this.list    = list;
        this.measure = measure;
        this.width   = getRowWidth(list.getDefinition());
        this.rows    = rows;

        for (Entry entry : this.entries) {
            entry.text.update();
        }

        this.fill(list, measure);
    }

    /**
     * Wraps the rows of the open list again when the shown text of a record with rows in the list changed since its rows were wrapped, such
     * as when the text presenter's shown text came; the top record's row and the selected record's row stay in view, and a list at its end
     * stays at its end. It runs once per frame while the list is open; a closed list does nothing.
     */
    public void update() {
        ListBox open = this.list;
        ToDoubleFunction<String> measurement = this.measure;

        if (open == null || measurement == null) {
            return;
        }

        boolean changed = false;
        int first = this.listedRows.isEmpty() ? this.entries.size() : this.listedRows.getFirst().entry.index;

        for (int index = first; index < this.entries.size(); index++) {
            Entry entry = this.entries.get(index);

            entry.text.update();

            if (!entry.text.getText().equals(entry.wrappedText)) {
                changed = true;
            }
        }

        if (!changed) {
            return;
        }

        int top = open.getTopRow();
        int selection = open.getSelection();
        boolean atEnd = top + this.rows >= open.getCount();
        boolean lastSelected = selection >= 0 && selection == open.getCount() - 1;
        Row topRow = top < this.listedRows.size() ? this.listedRows.get(top) : null;
        Row selectedRow = selection >= 0 && selection < this.listedRows.size() ? this.listedRows.get(selection) : null;

        // The fill selects the last row and shows the end; a selection elsewhere and a list scrolled up keep their record's row.
        this.fill(open, measurement);

        if (!lastSelected) {
            open.select(selectedRow == null ? ListBox.NO_SELECTION : this.findRow(selectedRow), this.rows);
        }

        open.scrollTo(atEnd || topRow == null ? open.getCount() - this.rows : this.findRow(topRow), this.rows);
    }

    /**
     * Fills the list with the rows of every kept record, the last row selected and in view.
     */
    private void fill(@NotNull ListBox list, @NotNull ToDoubleFunction<String> measure) {
        list.setItems(List.of());
        this.listedRows.clear();

        for (Entry entry : this.entries) {
            this.append(list, measure, this.width, entry);
        }
    }

    private void append(@NotNull ListBox list, @NotNull ToDoubleFunction<String> measure, float width, @NotNull Entry entry) {
        String text = entry.text.getText();
        List<String> wrapped = wrap(entry.prefix + text, measure, width);

        entry.wrappedText = text;

        for (int part = 0; part < wrapped.size(); part++) {
            // Select and keep the new row in view when the list was at its end before the row.
            boolean atEnd = list.getTopRow() + this.rows >= list.getCount();

            if (list.getCount() >= MAXIMUM_ROWS) {
                list.removeItem(0);
                this.listedRows.removeFirst();

                // The shown rows stay in view.
                if (list.getTopRow() > 0) {
                    list.scrollTo(list.getTopRow() - 1, this.rows);
                }
            }

            list.addItem(wrapped.get(part), entry.code, entry.color);
            this.listedRows.add(new Row(entry, part));

            if (atEnd) {
                list.select(list.getCount() - 1, this.rows);
            }
        }
    }

    /**
     * Finds the list row that shows a row of a record after the rows were wrapped again: the same row of the record, or its last row when it
     * has fewer rows now.
     *
     * @param row the row before the rows were wrapped again
     * @return the list row, or {@code 0} when the record has no row in the list any more
     */
    private int findRow(@NotNull Row row) {
        int found = 0;

        for (int index = 0; index < this.listedRows.size(); index++) {
            Row listed = this.listedRows.get(index);

            if (listed.entry == row.entry && listed.part <= row.part) {
                found = index;
            }
        }

        return found;
    }


    /**
     * Detaches the open list and its measurement state while retaining message records.
     */
    public void close() {
        this.listedRows.clear();

        this.list    = null;
        this.measure = null;
        this.width   = 0;
        this.rows    = 0;
    }
}
