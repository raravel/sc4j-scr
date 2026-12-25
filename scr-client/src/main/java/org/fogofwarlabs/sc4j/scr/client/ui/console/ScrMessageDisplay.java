package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.MessageDisplay;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the message display role of SC:R's HUD: its area takes the rows of the console's message lines across the interface ({@link ScrHudLayout}),
 * where {@link ConsoleView} draws the lines from its own layout. A message is a game message line and the status the system line of the game's
 * message lines, which the game's display path expires on the host clock after each frame. The area takes no presses: the world under the
 * lines stays reachable.
 */
public final class ScrMessageDisplay implements MessageDisplay {
    /**
     * The message lines a {@link ScrMessageDisplay} writes to.
     */
    public interface Lines {
        /**
         * Shows a game message line in the game message colour for the default duration.
         *
         * @param text the text
         */
        void showMessage(@NotNull String text);

        /**
         * Shows the system line for its default duration; an empty text clears the line.
         *
         * @param text the text
         */
        void showStatus(@NotNull String text);
    }

    /**
     * Holds the place of the message rows, which take no presses and which the console draws.
     */
    private static final class MessageArea extends Widget {
        /**
         * Draws the widget itself, without its children.
         * <p>
         * Does nothing.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            // The console draws the lines.
        }
    }


    private final @NotNull MessageArea area;
    private final @NotNull Lines lines;

    /**
     * Creates a {@link ScrMessageDisplay} instance with an empty area.
     *
     * @param lines the message lines the display writes to
     */
    public ScrMessageDisplay(@NotNull Lines lines) {
        this.area  = new MessageArea();
        this.lines = lines;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * Shows a message line, the oldest line making room.
     *
     * @param message the message
     */
    @Override
    public void addMessage(@NotNull String message) {
        this.lines.showMessage(message);
    }

    /**
     * Sets the status line.
     *
     * @param status the status line, empty for none
     */
    @Override
    public void setStatus(@NotNull String status) {
        this.lines.showStatus(status);
    }

    /**
     * Lets time pass for the lines, for example their fading.
     * <p>
     * Does nothing.
     *
     * @param milliseconds the time since the last frame
     */
    @Override
    public void update(long milliseconds) {
        // The lines expire on the host clock after each frame.
    }
}
