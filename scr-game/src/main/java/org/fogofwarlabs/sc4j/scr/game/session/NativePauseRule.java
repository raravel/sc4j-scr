package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Applies the native pause rule: outside a network game a player always pauses; in one a human player pauses while it has pauses left,
 * each pause takes one of its {@value GameContext#INITIAL_PAUSES}, and any player resumes. The game never resumes by itself.
 * <p>
 * The counts are the game context's pause bytes ({@link GameContext#getContextPauses()}), which the EUD emulation and the saved game serve. The
 * game context's state snapshot holds them; the rule writes no state of its own ({@link #canSnapshot()}).
 */
public final class NativePauseRule implements PauseRule {
    /**
     * The pauses every player starts with.
     */
    private static final int INITIAL_PAUSES = GameContext.INITIAL_PAUSES;

    private final byte @NotNull [] pausesLeft;

    /**
     * Creates a {@link NativePauseRule} instance over pause bytes, which it sets to {@value GameContext#INITIAL_PAUSES} each.
     *
     * @param pausesLeft the pause count of every player slot, shared and changed by the rule
     */
    public NativePauseRule(byte @NotNull [] pausesLeft) {
        this.pausesLeft = pausesLeft;

        Arrays.fill(this.pausesLeft, (byte) INITIAL_PAUSES);
    }

    /**
     * Tells whether a player's Pause command pauses the running game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} outside a network game, or for a human slot with pauses left; {@code false} otherwise
     */
    @Override
    public boolean mayPause(@NotNull PauseState state, int slot) {
        if (!state.isNetworkGame()) {
            return true;
        }

        if (slot < 0 || slot >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return false;
        }

        return state.isHumanSlot(slot) && this.pausesLeft[slot] != 0;
    }

    /**
     * Tells whether a player's Resume command resumes the paused game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} always: any player resumes
     */
    @Override
    public boolean mayResume(@NotNull PauseState state, int slot) {
        return true;
    }

    /**
     * Called when a player's Pause command paused the game; the view names the player as the pausing slot. In a network game the pause takes
     * one of the player's pauses.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender
     */
    @Override
    public void onPaused(@NotNull PauseState state, int slot) {
        if (state.isNetworkGame() && slot >= 0 && slot < this.pausesLeft.length && this.pausesLeft[slot] != 0) {
            this.pausesLeft[slot]--;
        }
    }

    /**
     * Called when the game resumed, before the view clears the pausing slot; the native rule keeps nothing.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the player whose Resume command resumed the game, {@code -1} for an observer or a resume by the rule ({@link #shouldResume})
     */
    @Override
    public void onResumed(@NotNull PauseState state, int slot) {
    }

    /**
     * Tells whether the game resumes by itself, asked once per executed turn step while a Pause command's pause is in effect, after the step's
     * commands.
     *
     * @param state the game's pause view, counting the step
     * @return {@code false} always: only a Resume command resumes
     */
    @Override
    public boolean shouldResume(@NotNull PauseState state) {
        return false;
    }

    /**
     * @param slot the player slot
     * @return the pauses the player has left
     */
    @Override
    public int getPausesLeft(int slot) {
        return Byte.toUnsignedInt(this.pausesLeft[slot]);
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true}
     */
    @Override
    public boolean canSnapshot() {
        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * The rule writes no state of its own.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }
}
