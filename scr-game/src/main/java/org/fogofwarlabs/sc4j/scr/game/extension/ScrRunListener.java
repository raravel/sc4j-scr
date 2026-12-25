package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;

/**
 * Hears a run of the SC:R mod open and close, so an extension keeps what the games of the run share and gives its plugins the run's work scope.
 * The game and the simulation extensions are listeners ({@link ScrGameExtension}, {@link ScrSimulationExtension}); {@link ScrExtensionRunUtils}
 * tells them. Both methods do nothing by default.
 */
public interface ScrRunListener {
    /**
     * Called once when a run of the mod opens, before the run creates a game. The tasks and threads that the extension and its plugins start
     * for the run belong in the run's work scope, which closes after the run.
     *
     * @param work the work scope of the run
     */
    default void onRunOpened(@NotNull WorkScope work) {
    }

    /**
     * Called once when the run of the mod closes, after its games and before its work scope closes.
     */
    default void onRunClosed() {
    }
}
