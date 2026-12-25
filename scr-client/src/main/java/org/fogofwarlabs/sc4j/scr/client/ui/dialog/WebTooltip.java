package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Draws the web pages' tooltip ({@code .ToolTip}): a black box with a {@code 1} px border in the pages' border colour, corners rounded by
 * {@code 4} and a padding of {@code 5}, holding text in the pages' text colour with its shadow. The sizes are CSS pixels; a scale gives the
 * interface units of one CSS pixel (the glue pages draw one CSS pixel as one interface unit).
 * <p>
 * A plain text tooltip ({@link #draw}) holds the text wrapped at a maximum width ({@link #wrap}), left-aligned, in a box as wide as its widest
 * line; it stands above the text it belongs to, or below it when it does not fit above, inside the interface.
 */
public final class WebTooltip {
    /**
     * The padding inside the border.
     */
    public static final float PADDING = 5;
    /**
     * The border width.
     */
    public static final float BORDER = 1;
    /**
     * The corner radius.
     */
    public static final float RADIUS = 4;
    /**
     * The font size of the tooltip's own font ({@code eurostile-reg}).
     */
    public static final float FONT_SIZE = 8;
    /**
     * The text colour {@code #a2b1f5}.
     */
    public static final int TEXT = WebPanelStyleUtils.TEXT;
    /**
     * The font slot of the tooltip's own font on a glue page ({@link #getFontSlot} at scale {@code 1}).
     */
    public static final int FONT = getFontSlot(1);
    /**
     * The gap between a plain text tooltip and the text it belongs to.
     */
    public static final float ANCHOR_GAP = 2;

    private static final @NotNull String LINE_BREAK = "\r?\n";
    private static final @NotNull String SPACE = " ";
    /**
     * Keeps the empty strings between separators when a text is split.
     */
    private static final int KEEP_EMPTY = -1;
    private static final int TEXT_WIDTH_PADDING = 1;

    /**
     * Returns the font slot of the tooltip's own font.
     *
     * @param scale the interface units of one CSS pixel
     * @return the font slot
     */
    public static int getFontSlot(float scale) {
        return WebPanelStyleUtils.getFontSlot(TrueTypeText.WEB_REGULAR_FAMILY, FONT_SIZE * scale, 0);
    }

    /**
     * Returns the distance from the box's edge to its content: the border and the padding.
     *
     * @param scale the interface units of one CSS pixel
     * @return the inset in interface units
     */
    public static float getInset(float scale) {
        return (PADDING + BORDER) * scale;
    }

    /**
     * Draws the box: the black fill inside the rounded border.
     *
     * @param painter the painter
     * @param left    the box's left
     * @param top     the box's top
     * @param width   the box's width
     * @param height  the box's height
     * @param scale   the interface units of one CSS pixel
     */
    public static void drawBox(@NotNull DialogPainter painter, float left, float top, float width, float height, float scale) {
        WebPanelStyleUtils.drawBox(painter,
                                   left, top, width, height,
                                   RADIUS * scale,
                                   WebPanelStyleUtils.BORDER, WebPanelStyleUtils.BACKGROUND,
                                   true, true,
                                   true, true);
    }

    /**
     * Wraps a text into the lines of a plain text tooltip: every line feed ends a line, words go on a line while they fit the maximum width,
     * and a word wider than the maximum breaks between characters.
     *
     * @param text         the text
     * @param measure      the width of a text in the tooltip's font
     * @param maximumWidth the widest line in the same units
     * @return the lines
     */
    public static @NotNull List<@NotNull String> wrap(@NotNull String text, @NotNull ToDoubleFunction<String> measure, float maximumWidth) {
        List<String> lines = new ArrayList<>();

        for (String paragraph : text.split(LINE_BREAK, KEEP_EMPTY)) {
            StringBuilder row = new StringBuilder();

            for (String word : paragraph.split(SPACE, KEEP_EMPTY)) {
                String longer = row.isEmpty() ? word : row + SPACE + word;

                if (measure.applyAsDouble(longer) <= maximumWidth) {
                    row.setLength(0);
                    row.append(longer);

                    continue;
                }

                if (!row.isEmpty()) {
                    lines.add(row.toString());
                    row.setLength(0);
                }

                String rest = word;

                while (!rest.isEmpty() && measure.applyAsDouble(rest) > maximumWidth) {
                    int end = findFittingEnd(rest, measure, maximumWidth);

                    lines.add(rest.substring(0, end));
                    rest = rest.substring(end);
                }

                row.append(rest);
            }

            lines.add(row.toString());
        }

        return lines;
    }

    /**
     * Returns the end of the longest start of a word that fits a width, at least its first character.
     */
    private static int findFittingEnd(@NotNull String word, @NotNull ToDoubleFunction<String> measure, float maximumWidth) {
        int end = word.offsetByCodePoints(0, 1);

        while (end < word.length()) {
            int next = word.offsetByCodePoints(end, 1);

            if (measure.applyAsDouble(word.substring(0, next)) > maximumWidth) {
                break;
            }

            end = next;
        }

        return end;
    }

    /**
     * Returns the left of a plain text tooltip: at the left of the text it belongs to, moved left to end inside the interface, never left of
     * {@code 0}.
     *
     * @param anchorLeft     the left of the text the tooltip belongs to
     * @param width          the box's width
     * @param interfaceWidth the interface width
     * @return the box's left
     */
    public static float placeLeft(float anchorLeft, float width, float interfaceWidth) {
        return Math.max(0, Math.min(anchorLeft, interfaceWidth - width));
    }

    /**
     * Returns the top of a plain text tooltip: {@link #ANCHOR_GAP} above the text it belongs to, or that gap below it when the box does not
     * fit above, kept inside the interface.
     *
     * @param anchorTop       the top of the text the tooltip belongs to
     * @param anchorBottom    the bottom of that text
     * @param height          the box's height
     * @param interfaceHeight the interface height
     * @return the box's top
     */
    public static float placeTop(float anchorTop, float anchorBottom, float height, float interfaceHeight) {
        float above = anchorTop - ANCHOR_GAP - height;

        if (above >= 0) {
            return above;
        }

        return Math.max(0, Math.min(anchorBottom + ANCHOR_GAP, interfaceHeight - height));
    }

    /**
     * Draws a plain text tooltip on a glue page (scale {@code 1}): the lines left-aligned in a box as wide as the widest line, placed by
     * {@link #placeLeft} and {@link #placeTop}.
     *
     * @param painter         the painter
     * @param slot            the font slot of the text
     * @param lines           the lines ({@link #wrap})
     * @param anchorLeft      the left of the text the tooltip belongs to
     * @param anchorTop       the top of that text
     * @param anchorBottom    the bottom of that text
     * @param interfaceWidth  the interface width
     * @param interfaceHeight the interface height
     */
    public static void draw(@NotNull DialogPainter painter, int slot, @NotNull List<@NotNull String> lines,
                            float anchorLeft, float anchorTop, float anchorBottom,
                            float interfaceWidth, float interfaceHeight) {
        float inset = getInset(1);
        float contentWidth = 0;
        float contentHeight = 0;

        for (String line : lines) {
            contentWidth = Math.max(contentWidth, painter.measure(slot, line));
            contentHeight += painter.getLineHeight(slot, line);
        }

        float width = contentWidth + 2 * inset;
        float height = contentHeight + 2 * inset;
        float left = placeLeft(anchorLeft, width, interfaceWidth);
        float top = placeTop(anchorTop, anchorBottom, height, interfaceHeight);

        drawBox(painter, left, top, width, height, 1);

        float y = top + inset;

        for (String line : lines) {
            float lineHeight = painter.getLineHeight(slot, line);

            WebPanelStyleUtils.drawText(painter, slot, line, left + inset, y, contentWidth + TEXT_WIDTH_PADDING, lineHeight,
                                        InterfaceText.LEFT | InterfaceText.TOP, TEXT);
            y += lineHeight;
        }
    }


    private WebTooltip() {
    }
}
