package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decides the Pause and Resume commands of a live game: who may pause and resume, what a pause takes, and when the game resumes by itself. A live
 * game takes its rule once at its session start, from its simulation plugins ({@link ScrSimulationPlugin#findPauseRule()}), else from the
 * simulation extensions ({@link ScrSimulationExtension#createPauseRule}), else the native rule ({@link NativePauseRule}).
 * <p>
 * The game asks the queries ({@link #mayPause}, {@link #mayResume}, {@link #getPausesLeft}) also from its menu at any time; they do not change
 * the rule's state. The state changes only in {@link #onPaused}, {@link #onResumed} and {@link #shouldResume}, which run when a turn step executes,
 * in the same order on every peer. A rule that changes its state only there and decides only on its state and the {@link PauseState} decides the
 * same on every peer. Pause and Resume are not recorded, and the rule's state is not part of the game's state hash, saved games or replays.
 * <p>
 * A session game whose ticks may run again keeps the rule's state in its state snapshot ({@link #writeSnapshot}, {@link #readSnapshot}). A rule
 * has no snapshot form unless it says so ({@link #canSnapshot()}); a session game with such a rule takes no snapshots and never runs a tick again.
 */
public interface PauseRule extends SnapshotContributor {
    /**
     * Tells whether a player's Pause command pauses the running game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} if the player may pause, {@code false} otherwise
     */
    boolean mayPause(@NotNull PauseState state, int slot);

    /**
     * Tells whether a player's Resume command resumes the paused game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} if the player may resume, {@code false} otherwise
     */
    boolean mayResume(@NotNull PauseState state, int slot);

    /**
     * Called when a player's Pause command paused the game; the view names the player as the pausing slot.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender
     */
    void onPaused(@NotNull PauseState state, int slot);

    /**
     * Called when the game resumed, before the view clears the pausing slot.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the player whose Resume command resumed the game, {@code -1} for an observer or a resume by the rule ({@link #shouldResume})
     */
    void onResumed(@NotNull PauseState state, int slot);

    /**
     * Tells whether the game resumes by itself, asked once per executed turn step while a Pause command's pause is in effect, after the step's
     * commands.
     *
     * @param state the game's pause view, counting the step
     * @return {@code true} if the game resumes now, {@code false} otherwise
     */
    boolean shouldResume(@NotNull PauseState state);

    /**
     * @param slot the player slot
     * @return the pauses the player has left, or {@link PauseNotice#UNCOUNTED} for a rule without a count
     */
    int getPausesLeft(int slot);

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     * @implSpec {@code false}.
     */
    @Override
    default boolean canSnapshot() {
        return false;
    }

    /**
     * Writes this part of the simulation state.
     *
     * @param writer the writer of the snapshot
     * @implSpec Writes nothing.
     */
    @Override
    default void writeSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     * @implSpec Reads nothing.
     */
    @Override
    default void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
    }
}
