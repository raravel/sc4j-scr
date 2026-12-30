package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.scr.render.DisplayColors;

import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a table of interface text code colours as an engine {@link TextColorHook}: the codes {@link InterfaceFont#isColorCode} accepts switch to
 * the table's colour of the code (a code past the table takes the game's {@code tfontgam} colour, {@link InterfaceFont#getCodeColor}) and code
 * {@code 1} switches back to the colour before the last code.
 * <p>
 * The table is read where it is, not copied: the game table {@link InterfaceText#GAME_CODE_COLORS} or the {@code tfont.pcx} table of a glue
 * palette.
 */
public final class InterfaceCodeColors implements TextColorHook {
    private final int @NotNull [] codeColors;

    /**
     * Creates an {@link InterfaceCodeColors} instance over a code colour table.
     *
     * @param codeColors the packed {@code 0xRRGGBBAA} colours by code, usually {@code 32} entries
     */
    public InterfaceCodeColors(int @NotNull [] codeColors) {
        this.codeColors = codeColors;
    }

    /**
     * @param codePoint the character
     * @return {@code true} if the character is a colour code, {@code false} otherwise
     */
    @Override
    public boolean isColorCode(int codePoint) {
        return InterfaceFont.isColorCode(codePoint);
    }

    /**
     * Finds the pen colour after a colour code.
     * <p>
     * Returns the previous colour for the restore code, otherwise the table's colour of the code.
     *
     * @param codePoint     the colour code, one {@link #isColorCode} accepts
     * @param lineColor     the packed {@code 0xRRGGBBAA} colour the line started in
     * @param currentColor  the packed colour of the pen before the code
     * @param previousColor the packed colour of the pen before the last code, the line's colour before the first code
     * @return the packed colour of the following characters
     */
    @Override
    public int getColor(int codePoint, int lineColor, int currentColor, int previousColor) {
        if (codePoint == InterfaceFont.RESTORE_COLOR_CODE) {
            return previousColor;
        }

        int color = codePoint < this.codeColors.length ? this.codeColors[codePoint] : InterfaceFont.getCodeColor(codePoint);
        return this == InterfaceFont.GAME_COLORS || this.codeColors == InterfaceText.GAME_CODE_COLORS
                ? DisplayColors.text(codePoint, color) : color;
    }
}
