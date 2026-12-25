package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.computer.ComputerController;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.ScrFramePhase;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.SaveReferences;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Runs the SC:R computer players: the native computer step of the frame, the scheduler of the game's {@link ComputerPlayerPhase} with the
 * frame's player types and the elapsed trigger clock.
 * <p>
 * This is the game's engine {@link ComputerPlayerSystem}: its frame phase is the computer step of the world phases
 * ({@link ScrFramePhase#COMPUTER_PLAYERS}), which runs {@link #update} with the frame of the world step, at the native position of the step
 * in the frame. The controllers are the {@link ScrComputerController}s of the computer-player phase, one per playable slot; the scheduler
 * runs the per-player update of a slot through its controller. The computer players hear the simulation through their hooks
 * ({@link ComputerHooks}), outside this step.
 * <p>
 * The engine state hash mixes the state of the computer-player phase through this system ({@link #contributeStateHash}), and the state snapshot
 * holds it through this system ({@link #writeSnapshot}).
 */
public final class ScrComputerPlayerSystem implements ComputerPlayerSystem, StateHashContributor, SnapshotContributor {
    /**
     * Returns the SC:R computer player system of a game.
     *
     * @param game the engine game
     * @return the game's computer player system
     * @throws IllegalStateException if the game's computer player system is not the SC:R one
     */
    public static @NotNull ScrComputerPlayerSystem of(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        if (!(game.getSystem(ComputerPlayerSystem.KEY) instanceof ScrComputerPlayerSystem computerPlayers)) {
            throw Exceptions.newIllegalStateException("The game has no SC:R computer player system.");
        }

        return computerPlayers;
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrComputerPlayerSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrComputerPlayerSystem() {
        this.game = null;
    }

    /**
     * Finds the controller of a player.
     * <p>
     * A player of a playable slot that is a computer player has a controller once world initialization installed the computer-player phase.
     *
     * @param player the player
     * @return the controller that plays the player, or {@code null} if no computer plays it
     */
    @Override
    public @Nullable ComputerController getController(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player) {
        Game attached = this.requireGame();
        ComputerPlayerPhase phase = attached.getComputerPlayerPhase();
        int index = player.getIndex();

        if (phase == null || index >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return null;
        }

        Player record = attached.getPlayerTable().getPlayer(index);

        return record != null && record.getType() == PlayerTypes.COMPUTER ? phase.getController(index) : null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Checks whether the game has what the computer step needs before a frame starts: its computer player phase, which world initialization
     * installs. A frame whose phases are not all ready fails before any phase runs.
     *
     * @return {@code true} if the step can run, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    public boolean isReady() {
        return this.requireGame().getComputerPlayerPhase() != null;
    }

    /**
     * Runs the computer step of a frame: the scheduler of the computer-player phase with the frame's player types, the elapsed trigger clock
     * and the frame's instruction limit. A game with an initialized world must have its trigger clock; before that, the elapsed clock is
     * zero.
     *
     * @param frame the frame, with this frame's inputs
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the world is initialized without a trigger context or the computer-player phase is not initialized
     */
    public void update(@NotNull GameFrame frame) {
        Game attached = this.requireGame();
        ScrTriggerContext triggers = attached.getTriggerContext();

        if (triggers == null && attached.hasInitializedWorldState()) {
            throw Exceptions.newUnsupportedOperationException("Regular game phases require the established trigger clock.");
        }

        ComputerPlayerPhase computerPhase = attached.requireComputerPlayerPhase();

        computerPhase.update(frame.getPlayerTypes(), triggers == null ? 0 : triggers.getElapsedClockTicks(), frame.getInstructionLimit());
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Writing reads this part's state and the units, and changes only a scratch buffer of this part.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the computer-player phase exists, then its state ({@link ComputerPlayerPhase#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        Game attached = this.requireGame();
        ComputerPlayerPhase computerPhase = attached.getComputerPlayerPhase();

        if (writer.writePresence(computerPhase)) {
            computerPhase.writeSnapshot(writer, new SaveReferences(attached));
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        Game attached = this.requireGame();
        ComputerPlayerPhase computerPhase = attached.getComputerPlayerPhase();

        if (reader.readPresence(computerPhase, "computer-player phase")) {
            computerPhase.readSnapshot(reader, new SaveReferences(attached));
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the computer-player phase is installed and its state ({@link ComputerPlayerPhase#computeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ComputerPlayerPhase computerPhase = this.requireGame().getComputerPlayerPhase();

        hash.mixBoolean(computerPhase != null);

        if (computerPhase != null) {
            hash.mix(computerPhase.computeStateHash(0));
        }
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R computer player system is not attached to its engine game yet.");
        }

        return attached;
    }
}
