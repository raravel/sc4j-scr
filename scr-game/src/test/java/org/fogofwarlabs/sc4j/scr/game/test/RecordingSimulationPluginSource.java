package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.SavedGameStart;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * A simulation extension of the tests, named by the service file of the tests, that creates a plugin only while a thread records with it
 * ({@link #record}).
 * <p>
 * The plugin keeps the scenarios, map MPQ archives, replay sections and saved games its games were created with and the events, mod commands and
 * frame starts of the games the thread creates in a {@link Recording}, lets the recording's decider decide and its adjuster adjust, sets the
 * recording's replay section in its game, allows a save and a replay and supplies a pause rule as the recording says. It counts its frame starts
 * and writes the count with the game snapshot while the recording gives it a snapshot form. The extension also creates the pause rule of a live
 * game without a plugin and the saved-game layout as the recording says, and creates no plugin when the recording says so.
 */
public final class RecordingSimulationPluginSource implements ScrSimulationExtension {
    /**
     * The recording of the games the current thread creates, or {@code null} while the thread does not record.
     */
    private static final @NotNull ThreadLocal<@Nullable Recording> RECORDINGS = new ThreadLocal<>();

    /**
     * What the plugins of a recording heard.
     */
    public static final class Recording {
        private final @NotNull List<@Nullable ChkFile> scenarios;
        private final @NotNull List<@Nullable MpqArchive> mapArchives;
        private final @NotNull List<byte @Nullable []> replaySections;
        private final @NotNull List<@Nullable SavedGameStart> savedGameStarts;

        private final @NotNull List<SimulationEvent> events;

        private final @NotNull List<Player> modCommandPlayers;
        private final @NotNull List<byte[]> modCommandData;

        private final @NotNull List<Integer> frameValues;

        private @Nullable ToIntFunction<Game> frameProbe;
        private @Nullable Consumer<SimulationDecision> decider;
        private @Nullable ScrSimulationPlugin adjuster;

        private @Nullable String replaySectionTag;
        private byte @Nullable [] writtenReplaySection;

        private boolean saveAllowed;
        private boolean replayAllowed;
        private boolean snapshotForm;

        private @Nullable Supplier<@NotNull PauseRule> pauseRules;
        private @Nullable Supplier<@NotNull PauseRule> createdPauseRules;

        private @Nullable SaveLayout saveLayout;

        private boolean pluginCreated;

        /**
         * Creates a {@link Recording} instance without a frame probe, a decider, an adjuster, a replay section tag, a pause rule or a saved-game
         * layout, which creates plugins that allow a save and a replay and have no snapshot form.
         */
        public Recording() {
            this.scenarios       = new ArrayList<>();
            this.mapArchives     = new ArrayList<>();
            this.replaySections  = new ArrayList<>();
            this.savedGameStarts = new ArrayList<>();

            this.events = new ArrayList<>();

            this.modCommandPlayers = new ArrayList<>();
            this.modCommandData    = new ArrayList<>();

            this.frameValues = new ArrayList<>();

            this.frameProbe = null;
            this.decider    = null;
            this.adjuster   = null;

            this.replaySectionTag     = null;
            this.writtenReplaySection = null;

            this.saveAllowed   = true;
            this.replayAllowed = true;
            this.snapshotForm  = false;

            this.pauseRules        = null;
            this.createdPauseRules = null;

            this.saveLayout = null;

            this.pluginCreated = true;
        }

        /**
         * @return the scenarios of the games' setups when their plugins were created, in creation order
         */
        public @NotNull List<@Nullable ChkFile> getScenarios() {
            return this.scenarios;
        }

        /**
         * @return the map MPQ archives of the games' setups when their plugins were created, in creation order
         */
        public @NotNull List<@Nullable MpqArchive> getMapArchives() {
            return this.mapArchives;
        }

        /**
         * Returns the replay sections of the replay section tag ({@link #setReplaySectionTag}) that the games' setups offered when their plugins
         * were created.
         *
         * @return the replay sections in creation order, none without a tag
         */
        public @NotNull List<byte @Nullable []> getReplaySections() {
            return this.replaySections;
        }

        /**
         * @return the saved games the games' setups start from ({@link GameSetup#getSavedGameStart()}) in creation order, {@code null} for none
         */
        public @NotNull List<@Nullable SavedGameStart> getSavedGameStarts() {
            return this.savedGameStarts;
        }

        /**
         * @return the events in report order
         */
        public @NotNull List<SimulationEvent> getEvents() {
            return this.events;
        }

        /**
         * Finds the events of a kind.
         *
         * @param <E>  the event class
         * @param kind the event class
         * @return the events of the kind in report order
         */
        public <E extends SimulationEvent> @NotNull List<E> findEvents(@NotNull Class<E> kind) {
            List<E> found = new ArrayList<>();

            for (SimulationEvent event : this.events) {
                if (kind.isInstance(event)) {
                    found.add(kind.cast(event));
                }
            }

            return found;
        }

        /**
         * @return the players of the received mod commands in run order
         */
        public @NotNull List<Player> getModCommandPlayers() {
            return this.modCommandPlayers;
        }

        /**
         * @return the data of the received mod commands in run order
         */
        public @NotNull List<byte[]> getModCommandData() {
            return this.modCommandData;
        }

        /**
         * @return the values the frame probe read at each frame start, or none without a probe
         */
        public @NotNull List<Integer> getFrameValues() {
            return this.frameValues;
        }

        /**
         * Sets what the plugin reads from its game at each frame start.
         *
         * @param frameProbe the probe, or {@code null} for none
         */
        public void setFrameProbe(@Nullable ToIntFunction<Game> frameProbe) {
            this.frameProbe = frameProbe;
        }

        /**
         * Sets how the plugin decides.
         *
         * @param decider the decider, or {@code null} to leave every decision unchanged
         */
        public void setDecider(@Nullable Consumer<SimulationDecision> decider) {
            this.decider = decider;
        }

        /**
         * Sets the plugin whose adjustments the recording's plugins return.
         *
         * @param adjuster the adjuster, or {@code null} to leave every value unchanged
         */
        public void setAdjuster(@Nullable ScrSimulationPlugin adjuster) {
            this.adjuster = adjuster;
        }

        /**
         * Sets the replay section the plugins read from their game's setup when they are created and the data they then set as their game's
         * replay section of the tag.
         *
         * @param tag  the section tag, or {@code null} to read and set none
         * @param data the data each plugin sets, or {@code null} to set none
         */
        public void setReplaySection(@Nullable String tag, byte @Nullable [] data) {
            this.replaySectionTag     = tag;
            this.writtenReplaySection = data;
        }

        /**
         * Sets whether the plugins allow a save.
         *
         * @param saveAllowed whether a save is allowed
         */
        public void setSaveAllowed(boolean saveAllowed) {
            this.saveAllowed = saveAllowed;
        }

        /**
         * Sets whether the plugins allow the replay of a live game.
         *
         * @param replayAllowed whether the replay is allowed
         */
        public void setReplayAllowed(boolean replayAllowed) {
            this.replayAllowed = replayAllowed;
        }

        /**
         * Sets whether the plugins write their state with the game snapshot ({@link SnapshotContributor#canSnapshot()}); set it before the
         * games are created.
         *
         * @param snapshotForm whether the plugins' state has a snapshot form
         */
        public void setSnapshotForm(boolean snapshotForm) {
            this.snapshotForm = snapshotForm;
        }

        /**
         * Sets where the plugins take their pause rule ({@link ScrSimulationPlugin#findPauseRule()}): one new rule per created plugin.
         *
         * @param pauseRules the rule source, or {@code null} for the native rule
         */
        public void setPauseRules(@Nullable Supplier<@NotNull PauseRule> pauseRules) {
            this.pauseRules = pauseRules;
        }

        /**
         * Sets where the extension takes the pause rule it creates without a plugin ({@link ScrSimulationExtension#createPauseRule}): one new
         * rule per live game.
         *
         * @param createdPauseRules the rule source, or {@code null} for none
         */
        public void setCreatedPauseRules(@Nullable Supplier<@NotNull PauseRule> createdPauseRules) {
            this.createdPauseRules = createdPauseRules;
        }

        /**
         * Sets the saved-game layout the extension creates for every game it saves ({@link ScrSimulationExtension#createSaveLayout}) and finds
         * by its format mark ({@link ScrSimulationExtension#findSaveLayout}).
         *
         * @param saveLayout the layout, or {@code null} for the native layout
         */
        public void setSaveLayout(@Nullable SaveLayout saveLayout) {
            this.saveLayout = saveLayout;
        }

        /**
         * Sets whether the extension creates a plugin for the games.
         *
         * @param pluginCreated whether a plugin is created
         */
        public void setPluginCreated(boolean pluginCreated) {
            this.pluginCreated = pluginCreated;
        }
    }

    /**
     * The plugin of a recording's game: it records what it hears into the recording, decides, adjusts and answers as the recording says, and
     * counts its frame starts, which it writes with the game snapshot while the recording gives it a snapshot form
     * ({@link Recording#setSnapshotForm}).
     */
    public static final class RecordingPlugin implements ScrSimulationPlugin, SnapshotContributor {
        private final @NotNull Recording recording;
        private final @NotNull Game game;
        private final @Nullable PauseRule pauseRule;

        private int startedFrames;

        private RecordingPlugin(@NotNull Recording recording, @NotNull Game game, @Nullable PauseRule pauseRule) {
            this.recording = recording;
            this.game      = game;
            this.pauseRule = pauseRule;

            this.startedFrames = 0;
        }

        /**
         * @return the frame starts the plugin counted, which its snapshot state holds
         */
        public int getStartedFrames() {
            return this.startedFrames;
        }

        /**
         * Called once per frame when the frame's trigger step runs, before the triggers, with the random generator enabled as for the triggers;
         * the trigger step also runs while the game is paused.
         */
        @Override
        public void onFrameStarted() {
            this.startedFrames++;

            ToIntFunction<Game> probe = this.recording.frameProbe;

            if (probe != null) {
                this.recording.frameValues.add(probe.applyAsInt(this.game));
            }
        }

        /**
         * Called when something happens in the simulation, from inside the routine where it happens.
         *
         * @param event the event; its kind is its class
         */
        @Override
        public void onEvent(@NotNull SimulationEvent event) {
            this.recording.events.add(event);
        }

        /**
         * Called at a decision point of a simulation routine, which continues with the values the plugins leave in the decision; the plugins
         * decide in extension order, each on the values the previous one left.
         *
         * @param decision the decision; its kind is its class
         */
        @Override
        public void decide(@NotNull SimulationDecision decision) {
            Consumer<SimulationDecision> decider = this.recording.decider;

            if (decider != null) {
                decider.accept(decision);
            }
        }

        /**
         * Adjusts the maximum range of a unit's weapon after the native bonuses, wherever the simulation reads the range.
         *
         * @param unit   the attacking unit or turret
         * @param weapon the weapons.dat entry
         * @param range  the range in pixels
         * @return the range in pixels, compared unsigned
         */
        @Override
        public int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
            ScrSimulationPlugin adjuster = this.recording.adjuster;

            return adjuster != null ? adjuster.adjustWeaponRange(unit, weapon, range) : range;
        }

        /**
         * Adjusts a movement speed of a unit after its speed modifiers.
         *
         * @param unit  the unit
         * @param speed the speed in {@code 1/256} pixels per frame
         * @return the speed in {@code 1/256} pixels per frame
         */
        @Override
        public int adjustMovementSpeed(@NotNull Unit unit, int speed) {
            ScrSimulationPlugin adjuster = this.recording.adjuster;

            return adjuster != null ? adjuster.adjustMovementSpeed(unit, speed) : speed;
        }

        /**
         * Adjusts the acceleration of a unit after its speed modifiers, when the unit's movement fields are recalculated.
         *
         * @param unit         the unit
         * @param acceleration the {@code flingy.dat} acceleration after the speed modifiers
         * @return the acceleration, a WORD
         */
        @Override
        public int adjustAcceleration(@NotNull Unit unit, int acceleration) {
            ScrSimulationPlugin adjuster = this.recording.adjuster;

            return adjuster != null ? adjuster.adjustAcceleration(unit, acceleration) : acceleration;
        }

        /**
         * Adjusts the maximum hit points of a unit, wherever the game reads the maximum of a unit.
         *
         * @param unit             the unit
         * @param maximumHitPoints the {@code units.dat} hit points of the unit's type in {@code 1/256} points
         * @return the maximum hit points in {@code 1/256} points
         */
        @Override
        public int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
            ScrSimulationPlugin adjuster = this.recording.adjuster;

            return adjuster != null ? adjuster.adjustMaximumHitPoints(unit, maximumHitPoints) : maximumHitPoints;
        }

        /**
         * Called when a mod command of a player runs, at its place in the command stream of the frame.
         *
         * @param player the issuing player's record
         * @param data   the command data, which every plugin of the game receives; the plugin does not change it
         */
        @Override
        public void onModCommand(@NotNull Player player, byte @NotNull [] data) {
            this.recording.modCommandPlayers.add(player);
            this.recording.modCommandData.add(data);
        }

        /**
         * Tells whether the game can be saved while this plugin runs it; a game is saved only when every plugin allows it.
         *
         * @return {@code true} if the game can be saved, {@code false} otherwise
         */
        @Override
        public boolean allowsSave() {
            return this.recording.saveAllowed;
        }

        /**
         * Tells whether the replay of the live game is recorded while this plugin runs it; a replay is recorded only when every plugin allows it
         * ({@link Game#isReplayAllowed()}), so a plugin whose game a replay would not play back returns {@code false}. The SC:R mod asks when it
         * writes the replay of a live game.
         *
         * @return {@code true} if the replay is recorded, {@code false} otherwise
         */
        @Override
        public boolean allowsReplay() {
            return this.recording.replayAllowed;
        }

        /**
         * Finds the rule that decides the Pause and Resume commands of the game instead of the native rule.
         *
         * @return the rule, or {@code null} for the native rule
         */
        @Override
        public @Nullable PauseRule findPauseRule() {
            return this.pauseRule;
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
            return this.recording.snapshotForm;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.startedFrames);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.startedFrames = reader.readInt();
        }
    }

    /**
     * Runs an action with this extension's plugin in every game the current thread creates.
     *
     * @param recording the recording the plugins write
     * @param action    the action
     * @throws Throwable if the action fails
     */
    public static void record(@NotNull Recording recording, @NotNull Executable action) throws Throwable {
        RECORDINGS.set(recording);

        try {
            action.execute();
        } finally {
            RECORDINGS.remove();
        }
    }

    /**
     * Creates a plugin while the current thread records.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not record
     */
    @Override
    public @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        Recording recording = RECORDINGS.get();

        if (recording == null || !recording.pluginCreated) {
            return null;
        }

        String tag = recording.replaySectionTag;
        Supplier<PauseRule> pauseRules = recording.pauseRules;
        PauseRule pauseRule = pauseRules == null ? null : pauseRules.get();

        recording.scenarios.add(game.getSetup().getScenario());
        recording.mapArchives.add(game.getSetup().getMapArchive());
        recording.savedGameStarts.add(game.getSetup().getSavedGameStart());

        if (tag != null) {
            try {
                recording.replaySections.add(game.getSetup().readReplaySection(tag));
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }

            byte[] written = recording.writtenReplaySection;

            if (written != null) {
                game.setReplaySection(tag, written);
            }
        }

        return new RecordingPlugin(recording, game, pauseRule);
    }

    /**
     * Creates the pause rule of a live game while the current thread records with a rule source ({@link Recording#setCreatedPauseRules}).
     *
     * @param setup the creation inputs of the game
     * @return the created rule, or {@code null} while the thread does not record or the recording has no rule source
     */
    @Override
    public @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        Recording recording = RECORDINGS.get();
        Supplier<PauseRule> createdPauseRules = recording == null ? null : recording.createdPauseRules;

        return createdPauseRules == null ? null : createdPauseRules.get();
    }

    /**
     * Creates the layout a running game is saved in instead of the native layout ({@link NativeSaveLayout}), each time the game is saved
     * ({@link SaveGameUtils#write}); the first extension in extension order that creates a layout decides. A layout's format mark differs from
     * the native mark, and the extension finds the layout again by that mark ({@link #findSaveLayout}) so that its files load.
     * <p>
     * This extension creates the layout of the recording ({@link Recording#setSaveLayout}) while the current thread records.
     *
     * @param game the running game, after the save was allowed ({@link Game#isSaveAllowed()})
     * @return the created layout, or {@code null} for the next extension's layout or the native layout
     */
    @Override
    public @Nullable SaveLayout createSaveLayout(@NotNull Game game) {
        Recording recording = RECORDINGS.get();

        return recording == null ? null : recording.saveLayout;
    }

    /**
     * Finds the layout of the saved-game files whose format mark is not the native mark, when a file is read ({@link SaveGameFile#parse}); the
     * first extension in extension order that finds a layout decides.
     * <p>
     * This extension finds the layout of the recording ({@link Recording#setSaveLayout}) while the current thread records and the layout has the
     * mark.
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if the extension has none
     */
    @Override
    public @Nullable SaveLayout findSaveLayout(int formatMark) {
        Recording recording = RECORDINGS.get();
        SaveLayout layout = recording == null ? null : recording.saveLayout;

        return layout != null && layout.getFormatMark() == formatMark ? layout : null;
    }
}
