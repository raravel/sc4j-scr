package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.jetbrains.annotations.NotNull;

import java.io.*;

/**
 * Copies the state snapshot of one game system into another through an engine snapshot buffer, and captures and restores the snapshot of a
 * system as bytes.
 * <p>
 * A system is any part that writes its state with the game snapshot, such as a plugin. The bytes of a snapshot are its wire form
 * ({@link #writeSnapshot}), also for the snapshot of a whole game.
 */
public final class SystemSnapshotScenario {
    /**
     * The content of a system snapshot, which names no type.
     */
    private static final @NotNull TypeResolver NO_TYPES = new TypeResolver() {
        /**
         * Returns the registry of a kind.
         *
         * @param <T>  the identity type
         * @param kind the kind, such as {@link org.fogofwarlabs.sc4j.engine.content.type.UnitType#KIND}
         * @return the registry
         * @throws IllegalArgumentException if the content has no registry of the kind
         */
        @Override
        public <T extends ContentType> @NotNull TypeRegistry<T> getTypes(@NotNull ContentKind<T> kind) {
            throw Exceptions.newIllegalArgumentException("A system snapshot has no registry of {0}.", kind);
        }
    };

    /**
     * The snapshot subject of one system: the system's state, without a tick, content or players.
     */
    private static final class SystemSubject implements SnapshotSubject {
        private final @NotNull SnapshotContributor system;

        private SystemSubject(@NotNull SnapshotContributor system) {
            this.system = system;
        }

        /**
         * @return the tick the state is at, between two ticks
         */
        @Override
        public int getTick() {
            return 0;
        }

        /**
         * @return the content whose registries the type references of the state name
         */
        @Override
        public @NotNull TypeResolver getTypes() {
            return NO_TYPES;
        }

        /**
         * @return the number of players the player references of the state name
         */
        @Override
        public int getPlayerCount() {
            return 0;
        }

        /**
         * Returns the player of a slot index.
         *
         * @param index the player slot index, {@code 0} up to {@link #getPlayerCount()} minus one
         * @return the player
         */
        @Override
        public @NotNull Player getPlayer(int index) {
            throw Exceptions.newIndexOutOfBoundsException("A system snapshot has no player {0}.", index);
        }

        /**
         * Computes the state hash of the state.
         *
         * @return the state hash
         */
        @Override
        public long computeStateHash() {
            StateHash hash = new StateHash();

            if (this.system instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash, StateScope.MACHINE);
            }

            return hash.getValue();
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.system.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.system.readSnapshot(reader);
        }
    }

    /**
     * Captures the state snapshot of a system and restores it into another system of the same kind.
     *
     * @param source the system whose state is captured
     * @param target the system whose state is replaced
     * @throws IOException if the captured values do not fit the target or the target does not read every captured value
     */
    public static void copySnapshot(@NotNull SnapshotContributor source, @NotNull SnapshotContributor target) throws IOException {
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(new SystemSubject(source), true);
        buffer.restore(new SystemSubject(target), false);
    }

    /**
     * Captures the state snapshot of a system as bytes, which equal for two systems of equal state.
     *
     * @param system the system whose state is captured
     * @return the bytes of the captured snapshot
     * @throws IOException if the snapshot cannot be written
     */
    public static byte @NotNull [] captureSnapshot(@NotNull SnapshotContributor system) throws IOException {
        return writeSnapshot(StateSnapshot.capture(new SystemSubject(system)));
    }

    /**
     * Writes a snapshot in its wire form ({@link StateSnapshot#write}), whose bytes equal for two snapshots of equal state.
     *
     * @param snapshot the snapshot of a system or a game
     * @return the bytes of the wire form
     * @throws IOException if the snapshot cannot be written
     */
    public static byte @NotNull [] writeSnapshot(@NotNull StateSnapshot snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(snapshot.getSize() + Long.BYTES + 2 * Integer.BYTES);

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            snapshot.write(output);
        }

        return bytes.toByteArray();
    }

    /**
     * Restores a system from the bytes of a snapshot captured earlier ({@link #captureSnapshot}), as the restore of a game does for each of its
     * systems.
     *
     * @param snapshot the bytes of the captured snapshot
     * @param system   the system whose state is replaced
     * @throws IOException if the bytes are no snapshot, or the captured values do not fit the system or the system does not read every value
     */
    public static void restoreSnapshot(byte @NotNull [] snapshot, @NotNull SnapshotContributor system) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(snapshot))) {
            StateSnapshot.read(input).restore(new SystemSubject(system));
        }
    }


    /**
     * Creates a {@link SystemSnapshotScenario} instance.
     */
    private SystemSnapshotScenario() {
    }
}
