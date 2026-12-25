package org.fogofwarlabs.sc4j.scr.game.presentation;

import java.io.IOException;

/**
 * Hears the refreshes of the local interface's display panels that a game requests ({@link InterfaceLink#setDisplayRefreshListener}): the fresh
 * panels at the game's start, the refresh of the display state when a building's power or the second of the display clock changes, and the end
 * of the host display frame after each game loop. The listener holds the panels; the game holds none of their state.
 */
public interface DisplayRefreshListener {
    /**
     * Starts the display panels fresh, after the game's startup resources loaded and before its startup phases: the replay status buttons right
     * of the classic console, the statistics panel and the replay controls of the local player at the game speed.
     *
     * @param panelOffset the columns the viewport reaches right of the classic console
     * @param localPlayer the local player
     * @param speedIndex  the index of the game speed
     * @throws IOException                   if a resource of the panels cannot be read
     * @throws UnsupportedOperationException if the listener refuses the start
     */
    void onDisplayStart(int panelOffset, int localPlayer, int speedIndex) throws IOException;

    /**
     * Refreshes the display state: the panels redraw, the portrait and the statistics refresh, and the tooltip clears.
     *
     * @throws UnsupportedOperationException if the listener refuses the refresh
     */
    void onDisplayRefresh();

    /**
     * Finishes the host display frame of a game loop: the statistics of the empty selection refresh and the replay panel shows the frame.
     *
     * @param frame       the game's current frame
     * @param totalFrames the recorded frame count of the replay
     * @param framePeriod the frame duration of the recorded speed
     * @throws UnsupportedOperationException if the listener refuses the frame
     */
    void onDisplayFrame(int frame, int totalFrames, int framePeriod);
}
