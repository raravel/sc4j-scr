package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Holds the {@code stat_txt} strings a plugin shows instead of those of the game's table, by their 1-based ids. An overridden string wins over
 * the installed table and over the table the EUD emulation commits; an overridden unit name also wins over the map's name of the unit type
 * ({@link Game#getUnitDisplayName}). The change count grows with every change.
 * <p>
 * The strings are local state of the game that its frames may write: the local section of the game's snapshot holds them
 * ({@link #writeLocalSnapshot}).
 */
public final class StatTextOverrides implements LocalSnapshotContributor {
    private final @NotNull Map<Integer, String> texts;

    private long changeCount;

    /**
     * Creates a {@link StatTextOverrides} instance without overridden strings.
     */
    public StatTextOverrides() {
        this.texts = new TreeMap<>();

        this.changeCount = 0;
    }

    /**
     * @return the number of changes so far
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * Finds the overridden text of a string.
     *
     * @param id the 1-based string id
     * @return the text, or {@code null} if the string is not overridden
     */
    public @Nullable String find(int id) {
        return this.texts.get(id);
    }

    /**
     * Sets or removes the overridden text of a string.
     *
     * @param id   the 1-based string id
     * @param text the text, or {@code null} to show the game's string again
     */
    public void set(int id, @Nullable String text) {
        String previous = text == null ? this.texts.remove(id) : this.texts.put(id, text);

        if (previous == null ? text != null : !previous.equals(text)) {
            this.changeCount++;
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the number of overridden strings, then the id and the UTF-8 bytes of each, by ascending id.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.texts.size());

        for (Map.Entry<Integer, String> entry : this.texts.entrySet()) {
            writer.writeInt(entry.getKey());
            writer.writeBytes(entry.getValue().getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * The change count grows when the strings differ.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int count = reader.readCount(Integer.BYTES);
        Map<Integer, String> read = new TreeMap<>();

        for (int index = 0; index < count; index++) {
            int id = reader.readInt();

            read.put(id, new String(reader.readByteArray(), StandardCharsets.UTF_8));
        }

        if (read.equals(this.texts)) {
            return;
        }

        this.texts.clear();
        this.texts.putAll(read);

        this.changeCount++;
    }
}
