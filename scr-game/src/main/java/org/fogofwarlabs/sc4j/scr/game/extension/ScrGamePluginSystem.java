package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContextSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the state of the game plugins of one SC:R game ({@link Game#getPlugins()}) in the game snapshot: in the shared part the state of every
 * plugin that is also a {@link SnapshotContributor}, and in the local section the state of every plugin that is also a
 * {@link LocalSnapshotContributor}, each in extension order ({@link ScrGamePlugin}). The state hash covers none of it; it covers the state of
 * the game's simulation plugins that hash their state ({@link ScrSimulationPlugins#contributeStateHash}), which this system mixes as the last
 * part of the game's shared state hash, and nothing for a game without them.
 * <p>
 * The SC:R game creates this system with itself, and the engine game registers that instance under {@link #KEY} after the systems of the
 * simulation state ({@link Game#register}), so a plugin reads its state after the rest of the game is restored, the EUD address space of the
 * trigger context included ({@link ScrTriggerContextSystem}).
 */
public final class ScrGamePluginSystem implements GameSystem, SnapshotContributor, LocalSnapshotContributor, StateHashContributor {
    /**
     * The key of the game plugin system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrGamePluginSystem> KEY = SystemKey.of("scr-game-plugins", ScrGamePluginSystem.class);

    /**
     * Returns the part of the game snapshot a game plugin writes and reads.
     *
     * @param plugin the plugin
     * @return the plugin if it writes its state with the snapshot, {@code null} otherwise
     */
    private static @Nullable SnapshotContributor findSnapshotPart(@NotNull ScrGamePlugin plugin) {
        return plugin instanceof SnapshotContributor contributor ? contributor : null;
    }

    /**
     * Returns the part of the local section of the game snapshot a game plugin writes and reads.
     *
     * @param plugin the plugin
     * @return the plugin if it writes local state with the snapshot, {@code null} otherwise
     */
    private static @Nullable LocalSnapshotContributor findLocalSnapshotPart(@NotNull ScrGamePlugin plugin) {
        return plugin instanceof LocalSnapshotContributor contributor ? contributor : null;
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link ScrGamePluginSystem} instance for the plugins of an SC:R game.
     *
     * @param game the SC:R game
     */
    public ScrGamePluginSystem(@NotNull Game game) {
        this.game = game;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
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
        for (ScrGamePlugin plugin : this.game.getPlugins()) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (contributor != null && !contributor.canSnapshot()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Every plugin must be ready ({@link SnapshotContributor#isConcurrentCaptureReady}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (ScrGamePlugin plugin : this.game.getPlugins()) {
            if (!SnapshotContributor.isConcurrentCaptureReady(plugin)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of plugins, then in extension order whether each plugin writes its state and its state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrGamePlugin[] plugins = this.game.getPlugins();

        writer.writeInt(plugins.length);

        for (ScrGamePlugin plugin : plugins) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (writer.writePresence(contributor)) {
                contributor.writeSnapshot(writer);
            }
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
        ScrGamePlugin[] plugins = this.game.getPlugins();

        reader.readLength(plugins.length);

        for (ScrGamePlugin plugin : plugins) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (reader.readPresence(contributor, "game plugin state")) {
                contributor.readSnapshot(reader);
            }
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the number of plugins, then in extension order whether each plugin writes local state and its local state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrGamePlugin[] plugins = this.game.getPlugins();

        writer.writeInt(plugins.length);

        for (ScrGamePlugin plugin : plugins) {
            LocalSnapshotContributor contributor = findLocalSnapshotPart(plugin);

            if (writer.writePresence(contributor)) {
                contributor.writeLocalSnapshot(writer);
            }
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ScrGamePlugin[] plugins = this.game.getPlugins();

        reader.readLength(plugins.length);

        for (ScrGamePlugin plugin : plugins) {
            LocalSnapshotContributor contributor = findLocalSnapshotPart(plugin);

            if (reader.readPresence(contributor, "game plugin local state")) {
                contributor.readLocalSnapshot(reader);
            }
        }
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the state of the game's simulation plugins that hash their state ({@link ScrSimulationPlugins#contributeStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ScrSimulationPlugins plugins = this.game.getSimulationPlugins();

        if (plugins != null) {
            plugins.contributeStateHash(hash, scope);
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks the game's simulation plugins ({@link ScrSimulationPlugins#hasMachineState()}).
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        ScrSimulationPlugins plugins = this.game.getSimulationPlugins();

        return plugins != null && plugins.hasMachineState();
    }
}
