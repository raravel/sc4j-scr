package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;

/**
 * A game extension of the tests, named by the service file of the tests, that creates a plugin only while a thread counts with it
 * ({@link #count}).
 * <p>
 * The plugin observes every write of the EUD address space, reads the memory around each written DWORD, counts the writes it heard and writes its
 * count with the game snapshot unless the counting gives it no snapshot form.
 */
public final class MemoryReadingPluginSource implements ScrGameExtension {
    /**
     * The bytes read around each written DWORD.
     */
    private static final int READ_LENGTH = 64;
    /**
     * The two halves of the 32-bit address space, each an observed range.
     */
    private static final int HALF_SPACE = Integer.MIN_VALUE;
    private static final int HALF_SPACE_SIZE = Integer.MAX_VALUE;

    /**
     * The counting of the games the current thread creates, or {@code null} while the thread does not count.
     */
    private static final @NotNull ThreadLocal<@Nullable Counting> COUNTINGS = new ThreadLocal<>();

    /**
     * The writes the plugins of the games a thread creates heard, and whether the plugins have a snapshot form.
     */
    public static final class Counting {
        private final boolean snapshotForm;

        private long writes;

        /**
         * Creates a {@link Counting} instance without heard writes.
         *
         * @param snapshotForm whether the plugins write their count with the game snapshot
         */
        public Counting(boolean snapshotForm) {
            this.snapshotForm = snapshotForm;

            this.writes = 0;
        }

        /**
         * @return the writes every plugin of the counting heard
         */
        public long getWrites() {
            return this.writes;
        }
    }

    /**
     * The plugin of a counting in one game.
     */
    public static final class MemoryReadingPlugin implements ScrGamePlugin, SnapshotContributor {
        private final @NotNull Counting counting;

        private long writes;

        private MemoryReadingPlugin(@NotNull Counting counting) {
            this.counting = counting;

            this.writes = 0;
        }

        /**
         * @return the writes the plugin heard in its game, as the game's restored state has them
         */
        public long getWrites() {
            return this.writes;
        }

        /**
         * Hears that the game's EUD address space was created: observes every write and reads the memory around it.
         *
         * @param memory the read-only view of the address space
         */
        @Override
        public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
            byte[] bytes = new byte[READ_LENGTH];

            for (int base : new int[]{0, HALF_SPACE}) {
                memory.observeWrites(base, HALF_SPACE_SIZE, (address, value) -> {
                    this.writes++;
                    this.counting.writes++;

                    memory.read(address - READ_LENGTH / 2, bytes, 0, READ_LENGTH);
                });
            }
        }

        /**
         * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
         * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
         * change once the game's systems are attached.
         *
         * @return {@code true} if this part can write and read its state, {@code false} otherwise
         */
        @Override
        public boolean canSnapshot() {
            return this.counting.snapshotForm;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         * @throws IllegalStateException if the counting gives the plugin no snapshot form
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            if (!this.counting.snapshotForm) {
                throw Exceptions.newIllegalStateException("The counting gives the plugin no snapshot form.");
            }

            writer.writeLong(this.writes);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException           if the snapshot ends early or its values do not fit this part
         * @throws IllegalStateException if the counting gives the plugin no snapshot form
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            if (!this.counting.snapshotForm) {
                throw Exceptions.newIllegalStateException("The counting gives the plugin no snapshot form.");
            }

            this.writes = reader.readLong();
        }
    }

    /**
     * Runs an action with this extension's plugin, which writes its count with the game snapshot, in every game the current thread creates.
     *
     * @param action the action
     * @return the writes the plugins heard
     * @throws Throwable if the action fails
     */
    public static long count(@NotNull Executable action) throws Throwable {
        Counting counting = new Counting(true);

        count(counting, action);

        return counting.getWrites();
    }

    /**
     * Runs an action with this extension's plugin of a counting in every game the current thread creates.
     *
     * @param counting the counting
     * @param action   the action
     * @throws Throwable if the action fails
     */
    public static void count(@NotNull Counting counting, @NotNull Executable action) throws Throwable {
        COUNTINGS.set(counting);

        try {
            action.execute();
        } finally {
            COUNTINGS.remove();
        }
    }

    /**
     * Creates a plugin while the current thread counts.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not count
     */
    @Override
    public @Nullable ScrGamePlugin createPlugin(@NotNull Game game) {
        Counting counting = COUNTINGS.get();

        return counting == null ? null : new MemoryReadingPlugin(counting);
    }
}
