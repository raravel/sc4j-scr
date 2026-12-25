package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.presentation.DisplayRefreshListener;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Keeps the native display panels of SC:R's HUD for one game: the display state of the panels with the replay status buttons and the statistics
 * panel ({@link GameDisplayState}), and the replay overlay ({@link ReplayOverlay}). The panels follow the refreshes the game requests
 * ({@link DisplayRefreshListener}): they start fresh from the installed panel resources at the game's start, refresh when the game asks, and
 * finish the host display frame of each game loop with the empty local selection.
 * <p>
 * The panel resources are files of the installation read through the client's resource provider and checked against the SHA-256 digests of
 * their audited assets.
 */
public final class ScrDisplayPanels implements DisplayRefreshListener {
    private final @NotNull ScrResourceProvider resources;

    private final @NotNull GameDisplayState displayState;
    private final @NotNull ReplayOverlay overlay;

    /**
     * Creates a {@link ScrDisplayPanels} instance with a display state not started yet and the hidden replay overlay.
     *
     * @param resources the client's resource provider the panel resources load from
     */
    public ScrDisplayPanels(@NotNull ScrResourceProvider resources) {
        this.resources = resources;

        this.displayState = new GameDisplayState();
        this.overlay      = new ReplayOverlay(0, 0, 0);
    }

    /**
     * Starts the display panels fresh, after the game's startup resources loaded and before its startup phases: the replay status buttons right
     * of the classic console, the statistics panel and the replay controls of the local player at the game speed.
     *
     * @param panelOffset the columns the viewport reaches right of the classic console
     * @param localPlayer the local player
     * @param speedIndex  the index of the game speed
     * @throws IOException                   if a resource of the panels cannot be read
     * @throws UnsupportedOperationException if a resource of the panels differs from the audited asset
     */
    @Override
    public void onDisplayStart(int panelOffset, int localPlayer, int speedIndex) throws IOException {
        StatusButtonPanel panel = StatusButtonPanel.createReplayAfterStartup(PanelResourceUtils.readReplayStatusButtonDefinition(this.resources),
                                                                             panelOffset,
                                                                             new int[StatusButtonPanel.REFERENCE_COUNT],
                                                                             new long[StatusButtonPanel.TOOLTIP_VALUE_COUNT],
                                                                             PanelResourceUtils.readReplayLabelInitialText(this.resources),
                                                                             PanelResourceUtils.readReplayLabelsLocalization(this.resources),
                                                                             PanelResourceUtils.readReplayProgressResources(this.resources));

        this.displayState.initializeFreshReplayPanels(panel,
                                                      PanelResourceUtils.readStatisticsPanelDefinition(this.resources),
                                                      new int[]{0, 0, 0, localPlayer, 0, speedIndex, 1, 0, 0},
                                                      0, 0);
    }

    /**
     * Refreshes the display state: the panels redraw, the portrait and the statistics refresh, and the tooltip clears.
     *
     * @throws UnsupportedOperationException if the panels have not started
     */
    @Override
    public void onDisplayRefresh() {
        this.displayState.refreshDisplayState();
    }

    /**
     * Finishes the host display frame of a game loop with the empty local selection: the statistics of the empty selection refresh, the replay
     * panel shows the frame and the hidden replay overlay draws nothing.
     *
     * @param frame       the game's current frame
     * @param totalFrames the recorded frame count of the replay
     * @param framePeriod the frame duration of the recorded speed
     * @throws UnsupportedOperationException if the local selection of the panels is not the empty one
     */
    @Override
    public void onDisplayFrame(int frame, int totalFrames, int framePeriod) {
        if (!this.displayState.isPanelSelectionInitialized() || this.displayState.getSelectionCount() != 0 ||
            this.displayState.getSelectedIdentity() != 0) {
            throw Exceptions.newUnsupportedOperationException("Native replay display requires the represented empty local UI selection.");
        }

        this.displayState.refreshEmptySelectionStatistics();
        this.displayState.finishReplayDisplayPanelFrame(frame, totalFrames, 0, framePeriod);
        this.overlay.update();
    }
}
