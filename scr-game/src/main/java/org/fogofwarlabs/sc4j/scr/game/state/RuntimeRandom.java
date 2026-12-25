package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputSource;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the C runtime random generator ({@code srand}/{@code rand}) that a game and its interface share, distinct from the simulation
 * generator {@link LcgRandom}.
 * <p>
 * The start-up draws, the creep tile variants, the player-list orders, the cheat input and the unit responses draw from and reseed this one
 * state in the order they run. The state is local to this machine: it is not synchronized and replays do not record it.
 * <p>
 * The state is a machine input of the game ({@link #writeMachineInputs}): a repeated run of an engine tick starts from the state its first run
 * started from. The local section of the game's snapshot also holds it ({@link #writeSnapshot}).
 */
public final class RuntimeRandom implements MachineInputSource {
    /**
     * The state of a generator that nothing has seeded yet.
     */
    public static final int DEFAULT_SEED = 1;

    private static final int HASH_MULTIPLIER = 31;

    private int state;
    private int drawCount;

    /**
     * Creates a {@link RuntimeRandom} instance seeded as {@link #seed} does.
     *
     * @param seed the seed
     */
    public RuntimeRandom(int seed) {
        this.state     = seed;
        this.drawCount = 0;
    }

    /**
     * @return the state the last seed or draw left
     */
    public int getState() {
        return this.state;
    }

    /**
     * @return the number of draws since this generator was created; a reseed keeps it
     */
    public int getDrawCount() {
        return this.drawCount;
    }

    /**
     * Seeds the generator: the next draw advances from {@code seed}.
     *
     * @param seed the seed
     */
    public void seed(int seed) {
        this.state = seed;
    }

    /**
     * Draws the next value, advancing the state once ({@link RuntimeRandomUtils#advance}).
     *
     * @return the drawn value, {@code 0..0x7FFF}
     */
    public int draw() {
        this.state = RuntimeRandomUtils.advance(this.state);
        this.drawCount++;

        return RuntimeRandomUtils.getValue(this.state);
    }

    /**
     * Folds the state and the draw count into a state hash.
     *
     * @param hash the preceding state hash
     * @return the hash including the state and the draw count
     */
    public int computeStateHash(int hash) {
        hash = HASH_MULTIPLIER * hash + this.state;
        hash = HASH_MULTIPLIER * hash + this.drawCount;

        return hash;
    }

    /**
     * Writes the state and the draw count into a state snapshot.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.state);
        writer.writeInt(this.drawCount);
    }

    /**
     * Reads the state and the draw count that {@link #writeSnapshot} wrote back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.state     = reader.readInt();
        this.drawCount = reader.readInt();
    }

    /**
     * Writes the current values that the next tick reads.
     * <p>
     * Writes the state and the draw count.
     *
     * @param writer the writer of the values
     */
    @Override
    public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
        this.writeSnapshot(writer);
    }

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
     * <p>
     * Reads the state and the draw count.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    @Override
    public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
        this.readSnapshot(reader);
    }
}
