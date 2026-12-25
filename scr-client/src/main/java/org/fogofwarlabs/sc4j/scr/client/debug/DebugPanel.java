package org.fogofwarlabs.sc4j.scr.client.debug;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws the development panel of the debug view ({@code /debug}) as a column of titled sections on the left of the game screen: Performance, Camera
 * and map, Selection, Orders and paths, Game state. Rows are label/value pairs with a fixed label column in the interface font; long values are
 * clipped. It is drawn after the console, over the replay and console overlays. A page selector ({@code /debug page}) shows all
 * sections or one section at a time, and the panel never extends below the given bottom edge (the console top).
 */
public final class DebugPanel {
    /**
     * The value colour.
     */
    public static final int VALUE_COLOR = 0xE6ECF2FF;
    /**
     * A muted value colour.
     */
    public static final int MUTED_COLOR = 0x8E9BAEFF;
    /**
     * A good-state value colour.
     */
    public static final int GOOD_COLOR = 0x6FD6A0FF;
    /**
     * A warning value colour.
     */
    public static final int WARNING_COLOR = 0xEBC77AFF;
    /**
     * An error value colour.
     */
    public static final int ERROR_COLOR = 0xFF8D8DFF;

    private static final int BACKGROUND_COLOR = 0x0B1018EA;
    private static final int HEADER_COLOR = 0x1B2636F0;
    private static final int TITLE_COLOR = 0x78C6FFFF;
    private static final int LABEL_COLOR = 0x9AA7B8FF;
    private static final int RULE_COLOR = 0x2A3A50FF;
    private static final float TEXT_HEIGHT = 13;
    private static final float PAGE_LABEL_TEXT_HEIGHT = TEXT_HEIGHT - 2;
    private static final float FOOTER_TEXT_HEIGHT = TEXT_HEIGHT - 1;
    private static final float ROW_HEIGHT = 16;
    private static final float TITLE_HEIGHT = 19;
    private static final float HEADER_HEIGHT = TITLE_HEIGHT - 2;
    private static final float PADDING = 9;
    private static final float LABEL_WIDTH = 78;
    private static final float PANEL_WIDTH = 360;
    private static final float BORDER_WIDTH = 1;
    private static final float HEADER_WIDTH = PANEL_WIDTH - 2 * BORDER_WIDTH;
    private static final float PAGE_LABEL_TEXT_OFFSET = 1;
    private static final float TITLE_TEXT_OFFSET = 2;
    private static final float ROW_TEXT_OFFSET = 1;
    private static final float RULE_HEIGHT = 1;
    private static final float FOOTER_RULE_OFFSET = 2;
    private static final float FOOTER_TEXT_OFFSET = 2;
    private static final int SECTION_GAP = 5;
    private static final int TITLE_STRIPE_WIDTH = 3;
    private static final @NotNull String CLIP_MARK = "..";

    /**
     * A panel page.
     */
    public enum Page {
        /**
         * All sections.
         */
        ALL,
        /**
         * Performance only.
         */
        PERFORMANCE,
        /**
         * Camera and map only.
         */
        CAMERA,
        /**
         * Selection only.
         */
        SELECTION,
        /**
         * Orders and paths only.
         */
        ORDERS,
        /**
         * Game state only.
         */
        GAME
    }

    /**
     * One titled section of rows.
     */
    public static final class Section {
        private final @NotNull Page page;
        private final @NotNull String title;

        private final @NotNull List<String> labels;
        private final @NotNull List<String> values;
        private final @NotNull List<Integer> colors;

        /**
         * Creates a {@link Section} instance.
         *
         * @param page  the page that shows this section alone
         * @param title the section title
         */
        public Section(@NotNull Page page, @NotNull String title) {
            this.page  = page;
            this.title = title;

            this.labels = new ArrayList<>();
            this.values = new ArrayList<>();
            this.colors = new ArrayList<>();
        }

        /**
         * @return the number of rows
         */
        public int getRowCount() {
            return this.labels.size();
        }

        /**
         * @param row the row index, below {@link #getRowCount()}
         * @return the row label, empty for a continuation line
         */
        public @NotNull String getLabel(int row) {
            return this.labels.get(row);
        }

        /**
         * @param row the row index, below {@link #getRowCount()}
         * @return the row value
         */
        public @NotNull String getValue(int row) {
            return this.values.get(row);
        }

        /**
         * @param row the row index, below {@link #getRowCount()}
         * @return the packed {@code 0xRRGGBBAA} value colour
         */
        public int getColor(int row) {
            return this.colors.get(row);
        }

        /**
         * Adds a label/value row in the default value colour.
         *
         * @param label the row label
         * @param value the row value
         * @return this instance for chaining
         */
        public @NotNull Section add(@NotNull String label, @NotNull String value) {
            return this.add(label, value, VALUE_COLOR);
        }

        /**
         * Adds a label/value row.
         *
         * @param label the row label (empty for a continuation line)
         * @param value the row value
         * @param color the packed {@code 0xRRGGBBAA} value colour
         * @return this instance for chaining
         */
        public @NotNull Section add(@NotNull String label, @NotNull String value, int color) {
            this.labels.add(label);
            this.values.add(value);
            this.colors.add(color);

            return this;
        }
    }

    private static @NotNull String clip(@NotNull InterfaceRenderer renderer, @NotNull String text, float width) {
        if (renderer.measureText(text, TEXT_HEIGHT) <= width) {
            return text;
        }

        int length = text.length();

        while (length > 0 && renderer.measureText(text.substring(0, length) + CLIP_MARK, TEXT_HEIGHT) > width) {
            length--;
        }

        return text.substring(0, length) + CLIP_MARK;
    }

    private @NotNull Page page;

    /**
     * Creates a {@link DebugPanel} instance showing all sections.
     */
    public DebugPanel() {
        this.page = Page.ALL;
    }

    /**
     * @return the shown page
     */
    public @NotNull Page getPage() {
        return this.page;
    }

    /**
     * Shows the next page (all sections, then each section alone).
     */
    public void cyclePage() {
        Page[] pages = Page.values();

        this.page = pages[(this.page.ordinal() + 1) % pages.length];
    }

    /**
     * Draws the sections of the shown page and a footer line.
     *
     * @param renderer the interface renderer between {@code begin} and {@code end}
     * @param sections the sections in display order
     * @param footer   the key help line
     * @param left     the left screen edge
     * @param top      the top screen edge
     * @param bottom   the lowest screen row the panel may use (the console top)
     */
    public void draw(@NotNull InterfaceRenderer renderer,
                     @NotNull List<Section> sections,
                     @NotNull String footer,
                     float left, float top,
                     float bottom) {
        List<Section> shown = new ArrayList<>();

        for (Section section : sections) {
            if (this.page == Page.ALL || section.page == this.page) {
                shown.add(section);
            }
        }

        float height = PADDING * 2 + TITLE_HEIGHT + ROW_HEIGHT;

        for (Section section : shown) {
            height += TITLE_HEIGHT + section.getRowCount() * ROW_HEIGHT + SECTION_GAP;
        }

        height = Math.min(height, Math.max(0, bottom - top));

        if (height < TITLE_HEIGHT + PADDING * 2) {
            return;
        }

        renderer.fillRectangle(left, top, PANEL_WIDTH, height, BACKGROUND_COLOR);
        renderer.drawRectangle(left, top, PANEL_WIDTH, height, BORDER_WIDTH, RULE_COLOR);

        float limit = top + height - PADDING - ROW_HEIGHT;
        float y = top + PADDING;
        float width = PANEL_WIDTH - PADDING * 2;

        renderer.drawText("DEBUG", left + PADDING, y, TEXT_HEIGHT, TITLE_COLOR);

        String pageLabel = this.page.name().toLowerCase(Locale.ROOT) + " page  \u00b7  /debug page next  \u00b7  /debug off close";

        renderer.drawText(pageLabel,
                          left + PANEL_WIDTH - PADDING - renderer.measureText(pageLabel, PAGE_LABEL_TEXT_HEIGHT),
                          y + PAGE_LABEL_TEXT_OFFSET,
                          PAGE_LABEL_TEXT_HEIGHT,
                          MUTED_COLOR);

        y += TITLE_HEIGHT;

        for (Section section : shown) {
            if (y + TITLE_HEIGHT > limit) {
                break;
            }

            renderer.fillRectangle(left + BORDER_WIDTH, y, HEADER_WIDTH, HEADER_HEIGHT, HEADER_COLOR);
            renderer.fillRectangle(left + BORDER_WIDTH, y, TITLE_STRIPE_WIDTH, HEADER_HEIGHT, TITLE_COLOR);
            renderer.drawText(section.title, left + PADDING, y + TITLE_TEXT_OFFSET, TEXT_HEIGHT, TITLE_COLOR);

            y += TITLE_HEIGHT;

            for (int row = 0; row < section.getRowCount() && y + ROW_HEIGHT <= limit; row++) {
                renderer.drawText(section.getLabel(row), left + PADDING, y + ROW_TEXT_OFFSET, TEXT_HEIGHT, LABEL_COLOR);
                renderer.drawText(clip(renderer, section.getValue(row), width - LABEL_WIDTH),
                                  left + PADDING + LABEL_WIDTH,
                                  y + ROW_TEXT_OFFSET,
                                  TEXT_HEIGHT,
                                  section.getColor(row));

                y += ROW_HEIGHT;
            }

            y += SECTION_GAP;
        }

        renderer.fillRectangle(left + PADDING, top + height - PADDING - ROW_HEIGHT - FOOTER_RULE_OFFSET, width, RULE_HEIGHT, RULE_COLOR);
        renderer.drawText(clip(renderer, footer, width),
                          left + PADDING,
                          top + height - PADDING - ROW_HEIGHT + FOOTER_TEXT_OFFSET,
                          FOOTER_TEXT_HEIGHT,
                          MUTED_COLOR);
    }
}
