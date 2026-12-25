package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.replay.ReplayAutosave;
import org.fogofwarlabs.sc4j.engine.session.SimulationWatchdog;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Chooses the replay files of the client's live games and writes them through the engine {@link ReplayAutosave}.
 * <p>
 * The automatic file (the launch's explicit save file, else {@value #LAST_REPLAY_FILE} in the replay folder; none for a campaign mission) is
 * written at the end of a game and from the stall watchdog's thread while a frame stalls ({@link SimulationWatchdog}); a game whose replay is not
 * recorded ({@link ClientSession#isReplayRecorded()}) writes none. The replays are written in the SC:R mod's replay format
 * ({@link ClientSession#saveReplay}); the score screen's Save Replay copies the written file ({@link ReplayAutosave#saveCopy}).
 */
final class LiveReplayWriter {
    /**
     * The automatic replay file of the last non-campaign game, a file of the SC:R mod's replay format ({@link ScrReplayFormat}).
     */
    static final @NotNull String LAST_REPLAY_FILE = "LastReplay." + ScrReplayFormat.FILE_EXTENSION;

    private final @NotNull ClientOptions options;
    private final @NotNull ReplayAutosave autosave;

    /**
     * Creates a {@link LiveReplayWriter} instance.
     *
     * @param options the launch options: the explicit save file, the campaign and the install layout's replay folder
     */
    LiveReplayWriter(@NotNull ClientOptions options) {
        this.options  = options;
        this.autosave = new ReplayAutosave();
    }

    /**
     * @return the replay file written at the end of the last live game, or {@code null} if none was written
     */
    @Nullable Path getLastWritten() {
        return this.autosave.getLastWritten();
    }

    /**
     * @return the install layout's replay folder ({@link InstallLayout#getReplayDirectory()})
     */
    @NotNull Path getReplayDirectory() {
        return this.options.getInstallLayout().getReplayDirectory();
    }

    /**
     * @return {@code true} if the launch setup names a built-in campaign mission, {@code false} otherwise
     */
    boolean isCampaignGame() {
        ClientOptions.Melee melee = this.options.getMelee();

        return melee != null && melee.getCampaign() != null;
    }

    /**
     * @return the launch's explicit save file, else {@value #LAST_REPLAY_FILE} in the replay folder, or {@code null} for a campaign mission
     */
    private @Nullable Path getAutomaticFile() {
        ClientOptions.Melee melee = this.options.getMelee();
        Path explicit = melee == null ? null : melee.getSave();

        if (explicit != null) {
            return explicit;
        }

        return this.isCampaignGame() ? null : this.getReplayDirectory().resolve(LAST_REPLAY_FILE);
    }


    /**
     * Marks a new session's game as not yet written.
     */
    void startSession() {
        this.autosave.startGame();
    }

    /**
     * Writes the automatic replay of a live game whose replay is recorded at its end, once per game.
     *
     * @param session the running session, or {@code null} for none
     */
    void saveAtEnd(@Nullable ClientSession session) {
        if (session == null || !session.isReplayRecorded()) {
            return;
        }

        this.autosave.saveAtEnd(this.getAutomaticFile(), session::saveReplay);
    }

    /**
     * Writes the running live game's replay to the automatic file from the stall watchdog's thread ({@link SimulationWatchdog}), with the
     * commands executed so far, if the replay is recorded; the end of the game writes it again if the frame returns.
     *
     * @param running the running session, or {@code null} for none
     */
    void saveStalled(@Nullable ClientSession running) {
        if (running == null || !running.isReplayRecorded()) {
            return;
        }

        this.autosave.saveStalled(this.getAutomaticFile(), running::saveReplay);
    }
}
