package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the inputs of unit creation and completion.
 */
public final class UnitCreationContext {
    /**
     * The multiplier of the state hash.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link UnitCreationContext} instance from the creation inputs a state snapshot holds ({@link #writeSnapshot}).
     *
     * @param reader the reader of the snapshot
     * @return the created {@link UnitCreationContext} instance
     * @throws IOException if the snapshot ends early or a flag is no {@code boolean}
     */
    static @NotNull UnitCreationContext readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        boolean preserveNegativeTypeCounts = reader.readBoolean();
        boolean registryPresent = reader.readBoolean();
        boolean foliageEnabled = reader.readBoolean();
        boolean completionRefreshSuppressed = reader.readBoolean();
        int localPlayer = reader.readInt();

        return new UnitCreationContext(preserveNegativeTypeCounts, registryPresent, foliageEnabled, completionRefreshSuppressed, localPlayer);
    }


    private final boolean preserveNegativeTypeCounts;
    private final boolean registryPresent;
    private final boolean foliageEnabled;
    private final boolean completionRefreshSuppressed;

    private final int localPlayer;

    /**
     * Creates a {@link UnitCreationContext} instance with the creation inputs.
     *
     * @param preserveNegativeTypeCounts  whether negative accounting type counts are preserved
     * @param registryPresent             whether the unit registry exists
     * @param foliageEnabled              whether foliage is enabled
     * @param completionRefreshSuppressed whether the completion refresh is suppressed
     * @param localPlayer                 the native local player comparison DWORD
     */
    public UnitCreationContext(boolean preserveNegativeTypeCounts,
                               boolean registryPresent,
                               boolean foliageEnabled,
                               boolean completionRefreshSuppressed,
                               int localPlayer) {
        this.preserveNegativeTypeCounts  = preserveNegativeTypeCounts;
        this.registryPresent             = registryPresent;
        this.foliageEnabled              = foliageEnabled;
        this.completionRefreshSuppressed = completionRefreshSuppressed;

        this.localPlayer = localPlayer;
    }

    /**
     * @return {@code true} if negative accounting type counts are preserved, {@code false} otherwise
     */
    public boolean preservesNegativeTypeCounts() {
        return this.preserveNegativeTypeCounts;
    }

    /**
     * @return {@code true} if the unit registry exists, {@code false} otherwise
     */
    public boolean isRegistryPresent() {
        return this.registryPresent;
    }

    /**
     * @return {@code true} if foliage is enabled, {@code false} otherwise
     */
    public boolean isFoliageEnabled() {
        return this.foliageEnabled;
    }

    /**
     * @return {@code true} if completion refresh is suppressed, {@code false} otherwise
     */
    public boolean isCompletionRefreshSuppressed() {
        return this.completionRefreshSuppressed;
    }

    /**
     * @return the native local player comparison DWORD
     */
    public int getLocalPlayer() {
        return this.localPlayer;
    }


    /**
     * Mixes the creation inputs that are the same on every machine into a state hash; the local player and the completion refresh
     * suppression flag stay out.
     *
     * @param hash the preceding state hash
     * @return the hash including the creation inputs
     */
    public int computeStateHash(int hash) {
        hash = HASH_MULTIPLIER * hash + (this.preserveNegativeTypeCounts ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.registryPresent ? 1 : 0);

        return HASH_MULTIPLIER * hash + (this.foliageEnabled ? 1 : 0);
    }

    /**
     * Writes all creation inputs to a state snapshot, in the order of the constructor.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.preserveNegativeTypeCounts);
        writer.writeBoolean(this.registryPresent);
        writer.writeBoolean(this.foliageEnabled);
        writer.writeBoolean(this.completionRefreshSuppressed);
        writer.writeInt(this.localPlayer);
    }
}
