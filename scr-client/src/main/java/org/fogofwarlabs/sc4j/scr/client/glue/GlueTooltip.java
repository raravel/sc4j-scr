package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebTooltip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Draws the tooltip of a glue screen or popup ({@link GlueScreen#getTooltip}): a plain text tooltip of the web pages ({@link WebTooltip}) that the
 * screen's controls ask for while they draw, drawn over them once they are drawn. A tooltip shows only in the frame that asked for it, and
 * only while the screen takes the pointer: it takes input, no popup or open combo box is over it and the pointer is over the window.
 * <p>
 * Every method runs on the client's user interface thread.
 */
public final class GlueTooltip {
    private float pointerX;
    private float pointerY;
    private boolean pointerTaken;

    private @Nullable String text;
    private int slot;
    private float anchorLeft;
    private float anchorTop;
    private float anchorBottom;
    private float maximumWidth;

    /**
     * The lines of the last drawn text, kept while the text, its font and its width stay.
     */
    private @Nullable String wrappedText;
    private int wrappedSlot;
    private float wrappedWidth;
    private @NotNull List<@NotNull String> wrappedLines;

    /**
     * Creates a {@link GlueTooltip} instance that shows nothing and has no pointer.
     */
    GlueTooltip() {
        this.pointerX     = 0;
        this.pointerY     = 0;
        this.pointerTaken = false;

        this.text         = null;
        this.slot         = 0;
        this.anchorLeft   = 0;
        this.anchorTop    = 0;
        this.anchorBottom = 0;
        this.maximumWidth = 0;

        this.wrappedText  = null;
        this.wrappedSlot  = 0;
        this.wrappedWidth = 0;
        this.wrappedLines = List.of();
    }

    /**
     * @return the text the tooltip shows in this frame, or {@code null} while it shows none
     */
    public @Nullable String getText() {
        return this.text;
    }


    /**
     * Tells whether the pointer is in a rectangle while the screen takes it.
     *
     * @param left   the rectangle's left in interface pixels
     * @param top    the rectangle's top
     * @param width  the rectangle's width
     * @param height the rectangle's height
     * @return {@code true} if the screen takes the pointer and the pointer is in the rectangle, {@code false} otherwise
     */
    public boolean isPointerIn(float left, float top, float width, float height) {
        return this.pointerTaken && GlueCanvas.contains(this.pointerX, this.pointerY, left, top, width, height);
    }

    /**
     * Shows a text in this frame, in place of a text an earlier control asked for in it.
     *
     * @param text         the text; line feeds break lines
     * @param slot         the font slot of the text
     * @param anchorLeft   the left of the text the tooltip belongs to, in interface pixels
     * @param anchorTop    the top of that text
     * @param anchorBottom the bottom of that text
     * @param maximumWidth the widest line of the tooltip's text
     */
    public void show(@NotNull String text, int slot, float anchorLeft, float anchorTop, float anchorBottom, float maximumWidth) {
        this.text         = text;
        this.slot         = slot;
        this.anchorLeft   = anchorLeft;
        this.anchorTop    = anchorTop;
        this.anchorBottom = anchorBottom;
        this.maximumWidth = maximumWidth;
    }

    /**
     * Starts a frame: the tooltip shows nothing until a control asks for a text.
     *
     * @param pointerX     the pointer's interface x
     * @param pointerY     the pointer's interface y
     * @param pointerTaken whether the screen takes the pointer
     */
    void begin(float pointerX, float pointerY, boolean pointerTaken) {
        this.pointerX     = pointerX;
        this.pointerY     = pointerY;
        this.pointerTaken = pointerTaken;

        this.text = null;
    }

    /**
     * Draws the text of this frame, if a control asked for one, over everything drawn before it.
     *
     * @param canvas the glue canvas
     */
    void draw(@NotNull GlueCanvas canvas) {
        String shown = this.text;

        if (shown == null) {
            return;
        }

        int font = this.slot;

        if (!shown.equals(this.wrappedText) || font != this.wrappedSlot || this.maximumWidth != this.wrappedWidth) {
            this.wrappedText  = shown;
            this.wrappedSlot  = font;
            this.wrappedWidth = this.maximumWidth;
            this.wrappedLines = WebTooltip.wrap(shown, line -> canvas.measure(font, line), this.maximumWidth);
        }

        canvas.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, 0);
        WebTooltip.draw(canvas, font, this.wrappedLines, this.anchorLeft, this.anchorTop, this.anchorBottom, canvas.getInterfaceWidth(),
                        GlueCanvas.INTERFACE_HEIGHT);
    }
}
