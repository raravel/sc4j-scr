package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the {@link PauseState} a {@link LiveGame} keeps for its pause rule and updates at its executed turn steps.
 * <p>
 * The state snapshot holds every value ({@link #writeSnapshot}).
 */
final class LivePauseState implements PauseState, SnapshotContributor {
    private static boolean isSlotSet(int slots, int slot) {
        return slot >= 0 && slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && (slots & 1 << slot) != 0;
    }


    private boolean networkGame;
    /**
     * The slots {@code 0..7} whose record at the game start is a human, one bit per slot.
     */
    private int humanSlots;

    /**
     * The slots {@code 0..7} whose player is a human still in the game, one bit per slot.
     */
    private int presentHumanSlots;
    private int pausingSlot;
    private long turnSteps;
    private int frame;
    private int turnRate;

    /**
     * Creates a {@link LivePauseState} instance of a game outside a network with no human slot, no pause, no turn step and frame {@code 0}.
     */
    LivePauseState() {
        this.networkGame = false;
        this.humanSlots  = 0;

        this.presentHumanSlots = 0;
        this.pausingSlot       = NO_SLOT;
        this.turnSteps         = 0L;
        this.frame             = 0;
        this.turnRate          = 0;
    }

    /**
     * @return {@code true} if the game runs over a network turn stream, {@code false} otherwise
     */
    @Override
    public boolean isNetworkGame() {
        return this.networkGame;
    }

    /**
     * @param slot the player slot
     * @return {@code true} if the slot is one of {@code 0..7} and its record at the game start is a human, {@code false} otherwise
     */
    @Override
    public boolean isHumanSlot(int slot) {
        return isSlotSet(this.humanSlots, slot);
    }

    /**
     * @param slot the player slot
     * @return {@code true} if the slot is one of {@code 0..7} and its player is a human still in the game, {@code false} otherwise
     */
    @Override
    public boolean isHumanPresent(int slot) {
        return isSlotSet(this.presentHumanSlots, slot);
    }

    /**
     * @return the number of slots {@code 0..7} whose player is a human still in the game
     */
    @Override
    public int getPresentHumanCount() {
        return Integer.bitCount(this.presentHumanSlots);
    }

    /**
     * @return the command slot of the player whose Pause command paused the game, or {@link #NO_SLOT} while no command pause is in effect
     */
    @Override
    public int getPausingSlot() {
        return this.pausingSlot;
    }

    /**
     * @return the turn steps the game executed since its session started; they continue while the game is paused
     */
    @Override
    public long getTurnSteps() {
        return this.turnSteps;
    }

    /**
     * @return the game's current frame; frames do not run while the game is paused
     */
    @Override
    public int getFrame() {
        return this.frame;
    }

    /**
     * @return the network game's turns per second, as the Turn Rate and Dynamic Turn Rate commands set them; {@code 0} outside a network game
     */
    @Override
    public int getTurnRate() {
        return this.turnRate;
    }


    /**
     * Sets the game's network state and human records.
     *
     * @param networkGame whether the game runs over a network turn stream
     * @param humanSlots  the slots whose record at the game start is a human, one bit per slot
     */
    void setGame(boolean networkGame, int humanSlots) {
        this.networkGame = networkGame;
        this.humanSlots  = humanSlots;
    }

    /**
     * Sets the values that change while the game runs.
     *
     * @param presentHumanSlots the slots whose player is a human still in the game, one bit per slot
     * @param frame             the current frame
     * @param turnRate          the turns per second, {@code 0} outside a network game
     */
    void update(int presentHumanSlots, int frame, int turnRate) {
        this.presentHumanSlots = presentHumanSlots;
        this.frame             = frame;
        this.turnRate          = turnRate;
    }

    /**
     * Sets the slot whose pause is in effect.
     *
     * @param pausingSlot the command slot, or {@link #NO_SLOT} for none
     */
    void setPausingSlot(int pausingSlot) {
        this.pausingSlot = pausingSlot;
    }

    /**
     * Counts one executed turn step.
     */
    void countTurnStep() {
        this.turnSteps++;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the network state, the human records, the present humans, the pausing slot, the turn steps, the frame and the turns per second.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.networkGame);
        writer.writeInt(this.humanSlots);

        writer.writeInt(this.presentHumanSlots);
        writer.writeInt(this.pausingSlot);
        writer.writeLong(this.turnSteps);
        writer.writeInt(this.frame);
        writer.writeInt(this.turnRate);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.networkGame = reader.readBoolean();
        this.humanSlots  = reader.readInt();

        this.presentHumanSlots = reader.readInt();
        this.pausingSlot       = reader.readInt();
        this.turnSteps         = reader.readLong();
        this.frame             = reader.readInt();
        this.turnRate          = reader.readInt();
    }
}
