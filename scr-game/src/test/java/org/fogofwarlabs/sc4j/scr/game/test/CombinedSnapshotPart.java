package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Joins parts of a game into one snapshot part, which writes and reads the parts in their order, for example the entities of a pool before the
 * system that resolves references to them.
 */
public final class CombinedSnapshotPart implements SnapshotContributor {
    private final @NotNull List<SnapshotContributor> parts;

    /**
     * Creates a {@link CombinedSnapshotPart} instance over parts in their snapshot order.
     *
     * @param parts the parts, in the order they are written and read
     */
    public CombinedSnapshotPart(@NotNull List<? extends SnapshotContributor> parts) {
        this.parts = new ArrayList<>(parts);
    }

    /**
     * Writes this part of the simulation state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (SnapshotContributor part : this.parts) {
            part.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (SnapshotContributor part : this.parts) {
            part.readSnapshot(reader);
        }
    }
}
