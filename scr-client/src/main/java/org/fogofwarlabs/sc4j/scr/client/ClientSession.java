package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.render.DisplayColors;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSource;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientSoundPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.ScrSoundPlayer;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.FileBrowserScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.GameTemplates;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorMode;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ScrDisplayPanels;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ForceNamesUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqCryptoUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrSoundFiles;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.*;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.session.*;
import org.fogofwarlabs.sc4j.scr.game.session.setup.CampaignMissions;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.SavedGamePlayers;
import org.fogofwarlabs.sc4j.scr.game.sprite.SelectionImages;
import org.fogofwarlabs.sc4j.scr.game.state.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.NativeCodeConstants;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.render.OverlayPass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.*;
import java.util.stream.IntStream;

/**
 * Runs one game of the client over the common replay runtime: a replay, a single-player melee game, a campaign mission, a saved game or a network
 * game. It owns the game's assets, the runtime, the camera and a map inspection selection that reads the map's records; map records never stand
 * in for the units of the started game.
 */
public final class ClientSession implements AutoCloseable {
    /**
     * The locales with their own unit voice dub.
     */
    private static final @NotNull Set<String> DUBBED_LOCALES = Set.of("enUS", "deDE", "esES", "frFR", "itIT");
    /**
     * The locale of the original unit voices.
     */
    private static final @NotNull String ORIGINAL_VOICE_LOCALE = "enUS";

    /**
     * The network text table the localized computer nation names are read from.
     */
    private static final @NotNull String NETWORK_TEXT_FILE = "network.json";
    /**
     * The network text key prefix of a computer nation name, followed by the race and the name index.
     */
    private static final @NotNull String NATION_NAME_KEY_PREFIX = "strNATION_";
    /**
     * The separator between the race and the name index of a computer nation name key.
     */
    private static final @NotNull String NATION_NAME_KEY_SEPARATOR = "_";
    /**
     * The network text key of the received whisper format.
     */
    private static final @NotNull String WHISPER_FROM_KEY = "strWHISPER_FROM";
    /**
     * The placeholder of the recipient name in the chat label format.
     */
    private static final @NotNull String CHAT_LABEL_PLACEHOLDER = "%s";

    /**
     * The separator between the campaign directory and a map file name.
     */
    private static final @NotNull String CAMPAIGN_PATH_SEPARATOR = "\\";
    /**
     * The runtime phase reported before the runtime exists.
     */
    private static final @NotNull String CONSTRUCTION_PHASE = "construction";

    /**
     * The ordinary chat message kind byte.
     */
    private static final int CHAT_KIND = 0;
    /**
     * The whisper message kind byte.
     */
    private static final int WHISPER_KIND = 1;
    /**
     * All sixteen chat recipient bits.
     */
    private static final int CHAT_ALL_RECIPIENTS_MASK = 0xFFFF;
    /**
     * The chat mask bit selecting observer recipients.
     */
    private static final int CHAT_OBSERVER_RECIPIENT_MASK = 0x8000;
    /**
     * The player ID nibble used for chat recipient bits.
     */
    private static final int CHAT_PLAYER_ID_MASK = 0xF;
    /**
     * The two prefix bytes preceding network chat text.
     */
    private static final int CHAT_TEXT_OFFSET = 2;
    /**
     * The prefix plus one zero terminator in a chat packet.
     */
    private static final int CHAT_PACKET_OVERHEAD = CHAT_TEXT_OFFSET + 1;
    /**
     * The exclusive ordinary player recipient ID limit.
     */
    private static final int CHAT_PLAYER_RECIPIENT_LIMIT = 15;
    /**
     * The receive text byte limit, including its terminator.
     */
    private static final int CHAT_RECEIVE_LIMIT = 0x50;

    /**
     * The least input delay in ticks of a session game at the Low latency: the native turns in transit at Low, one turn step a tick.
     */
    private static final int SESSION_BASE_DELAY = 2;

    /**
     * The script, movement and local animation invocation budget.
     */
    private static final int INSTRUCTION_LIMIT = 100000;
    /**
     * The inspection pointer padding in screen pixels.
     */
    private static final float INSPECTION_PADDING_PIXELS = 4.0f;

    /**
     * The time the stall stamp lies before the interface clock at a start, in milliseconds.
     */
    private static final int STALL_STAMP_OFFSET_MILLISECONDS = 120000;
    /**
     * The minimum host time between network save requests.
     */
    private static final long MULTIPLAYER_SAVE_INTERVAL_MILLISECONDS = 120000;
    /**
     * The host tick of no save sent yet.
     */
    private static final long NO_SAVE_TICK = Long.MIN_VALUE;
    /**
     * The milliseconds of a second, for the {@code time(0)} DWORDs of the saved game commands.
     */
    private static final long MILLISECONDS_PER_SECOND = 1000L;
    /**
     * The nanoseconds of a millisecond, for the monotonic interface clock of a session that is not given one.
     */
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;

    /**
     * The speed configuration mode byte of a playing replay.
     */
    private static final int PLAYING_TIMING_MODE = 0;
    /**
     * The speed configuration mode byte of a paused replay.
     */
    private static final int PAUSED_TIMING_MODE = 1;
    /**
     * The speed configuration factor a replay starts with.
     */
    private static final int START_TIMING_FACTOR = 1;

    /**
     * The unsigned 16-bit shared vision mask bits.
     */
    private static final int SHARED_VISION_MASK = 0xFFFF;

    private static final @NotNull Logger LOGGER = Logger.of(ClientSession.class);

    /**
     * The name of the session's work scope.
     */
    private static final @NotNull String WORK_SCOPE_NAME = "session";

    /**
     * Runs the game loops of the started game as the ticks of its engine game session ({@link #getGameSession()}) over the runtime's
     * simulation ({@link ClientSession#runFrame()}).
     */
    private final class FrameDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        /**
         * Creates a {@link FrameDriver} instance over the runtime's simulation.
         *
         * @param simulation the simulation of the runtime's game
         */
        private FrameDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        /**
         * @return the simulation the driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        /**
         * Sets the compute lane of the driver's data-parallel work, such as the captures of its timeline. The game session that holds the
         * driver sets the lane of its work scope and clears it when it closes.
         * <p>
         * The runtime's replay player, if any, writes the captures of its timeline through the lane ({@link ReplayPlayer#setCompute}).
         *
         * @param compute the compute lane, or {@code null} to run that work on the calling thread
         */
        @Override
        public void setCompute(@Nullable ComputeLane compute) {
            ReplayPlayer player = ClientSession.this.getReplayPlayer();

            if (player != null) {
                player.setCompute(compute);
            }
        }


        /**
         * Runs the next tick of the simulation if it may run now.
         *
         * @return {@code true} if a new tick ran, {@code false} otherwise
         */
        @Override
        public boolean runTick() {
            return ClientSession.this.runFrame();
        }
    }

    /**
     * The engine network game of a session game: the live game's session status and outgoing sink, and the runtime's driver, over the network
     * session that the network game creates once the room client handed the game over ({@link #take}). Before the network session exists it
     * runs no tick, tells no departure and no waiting state, and holds a leave until the hand-over. After the local leave it keeps polling the
     * network game until the other machines took the departure ({@link #update()}), then closes it.
     *
     * @param <A> the type of the network's addresses
     */
    private static final class SessionNetwork<A> implements SimulationDriver, SessionStatus, CommandSink {
        private final @NotNull EngineRoomClient<A> client;
        private final @NotNull NativePeerIds peerIds;

        private @Nullable NetworkGame<A> game;
        private @Nullable DepartureReason heldLeave;
        private boolean closed;

        /**
         * Creates a {@link SessionNetwork} instance before the hand-over.
         *
         * @param client  the room client whose network game started
         * @param peerIds the native network ids of the game's participants
         */
        private SessionNetwork(@NotNull EngineRoomClient<A> client, @NotNull NativePeerIds peerIds) {
            this.client  = client;
            this.peerIds = peerIds;

            this.game      = null;
            this.heldLeave = null;
            this.closed    = false;
        }

        /**
         * Sets the least input delay of this machine's delay policy.
         *
         * @param minimumDelay the least delay in ticks
         */
        private void setMinimumDelay(int minimumDelay) {
            ScrNetworkGameFactory<A> factory = this.client.getGameFactory();

            if (factory != null) {
                factory.setMinimumDelay(minimumDelay);
            }
        }

        /**
         * Takes the room's network game over to the game thread and attaches the started runtime with its session loop: the next poll creates the
         * network session on the runtime's simulation. A leave held before leaves now.
         *
         * @param runtime the started runtime, in session mode
         * @param live    the runtime's live game
         * @return the game messages of the network game
         * @throws IllegalStateException if the room's game has not started or was taken already
         */
        private @NotNull ScrGameChat take(@NotNull ReplayRuntime runtime, @NotNull LiveGame live) {
            ScrNetworkGameFactory<A> factory = this.client.getGameFactory();

            if (factory == null) {
                throw Exceptions.newIllegalStateException("The room client has no network game.");
            }

            ScrSessionLoop loop = new ScrSessionLoop(live, runtime, this.peerIds);
            NetworkGame<A> taken = this.client.takeNetworkGame();
            DepartureReason held = this.heldLeave;

            factory.attachGame(runtime, loop, live::onSessionDesync, live.getSessionHashes());

            this.game = taken;

            if (held != null) {
                taken.leave(held);
            }

            return new EngineGameChat<>(taken, this.peerIds);
        }

        /**
         * @return the network session, or {@code null} before it exists
         */
        private @Nullable NetworkSession findSession() {
            NetworkGame<A> current = this.game;

            return current == null ? null : current.getNetworkSession();
        }

        /**
         * @return the pacer of the network game's new ticks, or {@code null} before the network session exists
         */
        private @Nullable SimulationPacer findPacer() {
            NetworkGame<A> current = this.game;

            return current == null ? null : current.getPacer();
        }

        /**
         * @return the network session
         * @throws IllegalStateException if the network session does not exist yet
         */
        private @NotNull NetworkSession requireSession() {
            NetworkSession session = this.findSession();

            if (session == null) {
                throw Exceptions.newIllegalStateException("The network session does not exist yet.");
            }

            return session;
        }

        /**
         * @return {@code true} once the network game closed, {@code false} before
         */
        private boolean isClosed() {
            return this.closed;
        }

        /**
         * @return {@code true} if this machine left the network game or holds a leave for the hand-over, {@code false} otherwise
         */
        private boolean isLeft() {
            NetworkGame<A> current = this.game;

            return this.heldLeave != null || current != null && current.isLeft();
        }

        /**
         * Polls the network game until its network session exists, unless this machine left or the game is closed.
         *
         * @return {@code true} once the network session exists, {@code false} before
         * @throws UncheckedIOException if the network fails
         */
        private boolean pollStart() {
            NetworkGame<A> current = this.game;

            if (current == null) {
                return false;
            }

            if (!current.isStarted() && !current.isLeft() && !this.closed) {
                try {
                    current.poll();
                } catch (IOException exception) {
                    throw Exceptions.newUncheckedIOException(exception);
                }
            }

            return current.isStarted();
        }

        /**
         * Runs the new ticks due after some client time through the network game's pacer ({@link NetworkGame#runDueTicks}) once the network
         * session exists, unless the network game is closed: paced by the time, or unpaced as the pass asks.
         *
         * @param elapsedMilliseconds the client time since the previous pass in milliseconds
         * @param unpaced             whether the pacer runs ticks regardless of the time
         * @param tick                runs one new tick with the client's work around it: {@code true} if it ran, {@code false} if the pass stops
         * @return the new ticks that ran
         * @throws UncheckedIOException if the network fails
         */
        private int runDueTicks(long elapsedMilliseconds, boolean unpaced, @NotNull BooleanSupplier tick) {
            NetworkGame<A> current = this.game;

            if (current == null || this.closed || !this.pollStart()) {
                return 0;
            }

            SimulationPacer pacer = current.getPacer();

            if (pacer != null && pacer.isUnpaced() != unpaced) {
                pacer.setUnpaced(unpaced);
            }

            return current.runDueTicks(elapsedMilliseconds, tick);
        }

        /**
         * Carries out the network game's work between the ticks; after the local leave closes it once the other machines took the departure
         * ({@link NetworkGame#isFinished()}). A failing network is logged.
         */
        private void update() {
            NetworkGame<A> current = this.game;

            if (current == null || this.closed) {
                return;
            }

            try {
                current.poll();
            } catch (IOException | UncheckedIOException exception) {
                LOGGER.warning("SESSION GAME NETWORK: " + exception.getMessage());
            }

            if (current.isFinished()) {
                this.close();
            }
        }

        /**
         * Closes the network game once: unless its departure finished, leaves it if this machine has not left yet and answers the other
         * machines until they took the departure, for {@value NetworkGame#DEPARTURE_MILLIS} ms at most.
         */
        private void close() {
            NetworkGame<A> current = this.game;

            if (this.closed) {
                return;
            }

            this.closed = true;

            if (current != null) {
                try {
                    if (!current.isFinished()) {
                        current.finish();
                    }
                } finally {
                    current.close();
                }
            }
        }

        /**
         * @return the simulation the driver runs
         * @throws IllegalStateException if the network session does not exist yet
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.requireSession().getSimulation();
        }

        /**
         * Runs the next tick of the simulation if it may run now.
         *
         * @return {@code true} if a new tick ran, {@code false} otherwise
         * @throws UncheckedIOException if the network fails
         */
        @Override
        public boolean runTick() {
            NetworkGame<A> current = this.game;

            if (current == null || this.closed || !this.pollStart()) {
                return false;
            }

            return current.runTick();
        }

        /**
         * @return the participants of the session in execution order, the local one included
         * @throws IllegalStateException if the network session does not exist yet
         */
        @Override
        public @NotNull SessionRoster getRoster() {
            return this.requireSession().getRoster();
        }

        /**
         * @return the departures the session took from its transport so far, in their order
         */
        @Override
        public @NotNull List<@NotNull PeerDeparture> getDepartures() {
            NetworkSession session = this.findSession();

            return session == null ? List.of() : session.getDepartures();
        }

        /**
         * Returns {@code null} before the network session exists.
         *
         * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
         */
        @Override
        public @Nullable WaitingState getWaitingState() {
            NetworkSession session = this.findSession();

            return session == null ? null : session.getWaitingState();
        }

        /**
         * @return what the session counted and measured so far
         * @throws IllegalStateException if the network session does not exist yet
         */
        @Override
        public @NotNull SessionStatistics getStatistics() {
            return this.requireSession().getStatistics();
        }

        /**
         * Returns {@code false} before the network session exists.
         *
         * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
         */
        @Override
        public boolean isSettled() {
            NetworkSession session = this.findSession();

            return session != null && session.isSettled();
        }

        /**
         * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
         * <p>
         * Does nothing before the network session exists.
         */
        @Override
        public void dropWaitingPeers() {
            NetworkSession session = this.findSession();

            if (session != null) {
                session.dropWaitingPeers();
            }
        }

        /**
         * Leaves the session through its transport ({@link LockstepTransport#leave}).
         * <p>
         * Before the hand-over, holds the leave until the hand-over.
         *
         * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
         */
        @Override
        public void leave(@NotNull DepartureReason reason) {
            NetworkGame<A> current = this.game;

            if (current != null) {
                current.leave(reason);
            } else if (this.heldLeave == null) {
                this.heldLeave = reason;
            }
        }

        /**
         * Submits one command of a player.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         * @throws IllegalStateException if the network session does not exist yet
         */
        @Override
        public <C> void submit(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.requireSession().getOutgoingSink().submit(player, type, command);
        }
    }

    /**
     * Executes the Save Game and Load Game commands of the live session's turns.
     */
    private final class SavedGameCommands implements LiveGame.SavedGameHandler {
        /**
         * Captures the running game as a saved game on every machine executing the Save Game command ({@link #captureSavedGame}).
         *
         * @param time the command's time DWORD, {@code time(0)} of the issuing machine
         * @param name the command's name bytes without terminator, as received: the file name without extension
         * @return the write of the captured saved game
         */
        @Override
        public @NotNull Runnable saveGame(int time, byte @NotNull [] name) {
            return ClientSession.this.captureSavedGame(name, time);
        }

        /**
         * Ends the running single-player game and starts the saved game.
         *
         * @param time the command's time DWORD
         * @param name the command's name bytes without terminator, as received: the file name without extension
         */
        @Override
        public void loadGame(int time, byte @NotNull [] name) {
            Path directory = ClientSession.this.saveDirectory;

            if (directory == null || !ClientSession.this.isValidSavedGameName(name)) {
                return;
            }

            String fileName = FileNameUtils.readFileName(name);

            if (fileName == null) {
                return;
            }

            Path file = directory.resolve(fileName + ClientSession.this.getSaveGameKind().getExtension());

            if (Files.isRegularFile(file)) {
                ClientSession.this.requestedLoad = file;
            }
        }
    }

    /**
     * Follows the game loops and restores of the simulation of the runtime's replay player ({@link ClientSession#followGame}).
     */
    private final class LoopFollower implements TickListener {
        /**
         * Creates a {@link LoopFollower} instance.
         */
        private LoopFollower() {
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Notes the game loop that ran ({@link ClientSession#onTick}).
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            ClientSession.this.onTick(game, tick);
        }

        /**
         * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
         * <p>
         * Drops what the session derived from the game loops after the restored tick and tells the restore listener
         * ({@link ClientSession#onRestore}).
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            ClientSession.this.onRestore();
        }
    }


    /**
     * Creates a {@link ClientSession} instance for a replay and its embedded map from a local game installation.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param replayPath    the local replay file
     * @return the created {@link ClientSession} instance
     * @throws IOException if the assets, replay, or embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull Path replayPath) throws IOException {
        return load(work, gameDirectory, replayPath, null);
    }

    /**
     * Creates a {@link ClientSession} instance for a replay and its embedded map in a game locale.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param replayPath    the local replay file
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale ({@link GameLocaleUtils#select})
     * @return the created {@link ClientSession} instance
     * @throws IOException if the assets, replay, or embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull Path replayPath, @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = load(work, gameDirectory, installation, replayPath, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    /**
     * Creates a {@link ClientSession} instance on a borrowed installation.
     * The session does not close it; each game copies the data tables it writes.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param replayPath    the local replay file
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance
     * @throws IOException if the replay or its embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                              @NotNull Path replayPath,
                                              @Nullable String locale) throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(replayPath));
        ClientSession session = new ClientSession(work, installation, replay, replayPath.toAbsolutePath().normalize());

        try {
            session.applyLocale(locale, gameDirectory);

            int mission = replay.getHeader().getCampaignMission();

            if (mission != 0) {
                String directory = CampaignMissions.load(installation.getResources()).getDirectory(mission);

                session.campaignDirectory = directory.isEmpty() ? null : directory;
            }
        } catch (IOException | RuntimeException | Error exception) {
            session.close();

            throw exception;
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a single-player melee game in a game locale through the common replay runtime.
     * The caller sizes the viewport and calls {@link #startReplay()}; executed commands can be saved as a replay.
     * The startup seed is read from the clock after localized computer names are prepared.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the assets or the map cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory,
                                                    @NotNull Path mapPath, @NotNull MeleeGameSetup setup,
                                                    @Nullable String locale) throws IOException {
        return startMelee(work, gameDirectory, mapPath, setup, false, 0, locale);
    }

    /**
     * Creates a {@link ClientSession} instance for a single-player melee game with the supplied startup seed.
     * The seed initializes lobby resolution and the replay header before the caller starts the runtime.
     * This session owns the installation it opens; every {@code int} seed, including {@code 0}, is used as supplied.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param gameSeed      the startup game seed and replay-header DWORD bits
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the installation or embedded map assets cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory,
                                                    @NotNull Path mapPath, @NotNull MeleeGameSetup setup, int gameSeed,
                                                    @Nullable String locale) throws IOException {
        return startMelee(work, gameDirectory, mapPath, setup, true, gameSeed, locale);
    }

    /**
     * Creates a {@link ClientSession} instance on the client's installation (see {@link #load(WorkScope, Path, ScrInstallation, Path, String)});
     * the session does not close it.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the map cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                    @NotNull Path mapPath, @NotNull MeleeGameSetup setup,
                                                    @Nullable String locale) throws IOException {
        return startMelee(work, gameDirectory, installation, mapPath, setup, false, 0, locale);
    }

    /**
     * Creates a {@link ClientSession} instance for a single-player melee game on a borrowed installation with the supplied startup seed.
     * The seed initializes lobby resolution and the replay header; the session does not close the borrowed installation.
     * Every {@code int} seed, including {@code 0}, is used as supplied.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param gameSeed      the startup game seed and replay-header DWORD bits
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if installed assets or the embedded map cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                    @NotNull Path mapPath, @NotNull MeleeGameSetup setup, int gameSeed,
                                                    @Nullable String locale) throws IOException {
        return startMelee(work, gameDirectory, installation, mapPath, setup, true, gameSeed, locale);
    }

    private static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory,
                                                     @NotNull Path mapPath, @NotNull MeleeGameSetup setup,
                                                     boolean hasGameSeed, int gameSeed, @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = startMelee(work, gameDirectory, installation, mapPath, setup, hasGameSeed, gameSeed, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    private static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                     @NotNull Path mapPath, @NotNull MeleeGameSetup setup,
                                                     boolean hasGameSeed, int gameSeed, @Nullable String locale) throws IOException {
        ClientSession session = startLive(work, gameDirectory, installation, mapPath, setup, hasGameSeed, gameSeed, locale);

        if (FileBrowserScreen.isMapFile(mapPath)) {
            session.mapArchive       = mapPath.toAbsolutePath().normalize();
            session.mapCompatibility = setup.isMapCompatibility();
            session.openedMapArchive = setup.getMapArchive();
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a campaign mission with the supplied startup seed.
     * The seed initializes lobby resolution and the replay header before the caller starts the runtime.
     * This session owns the installation it opens; every {@code int} seed, including {@code 0}, is used as supplied.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param mission       the mission index, launch name or directory ({@link CampaignMissions#resolve})
     * @param humanName     the human player's name
     * @param speed         the game speed from {@code 0} through {@link GameSpeed#FASTEST}
     * @param gameSeed      the startup game seed and replay-header DWORD bits
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the mission is unknown or its assets cannot be loaded
     */
    public static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull Path gameDirectory,
                                                       @NotNull String mission, @NotNull String humanName, int speed, int gameSeed,
                                                       @Nullable String locale) throws IOException {
        return startCampaign(work, gameDirectory, mission, humanName, speed, true, gameSeed, locale);
    }

    /**
     * Creates a {@link ClientSession} instance for a campaign mission on a borrowed installation.
     * The clock seed is read after localized computer names are prepared. The session does not close the borrowed installation.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mission       the mission index, launch name or directory ({@link CampaignMissions#resolve})
     * @param humanName     the human player's name
     * @param speed         the game speed from {@code 0} through {@link GameSpeed#FASTEST}
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the mission is unknown or its scenario cannot be loaded
     */
    public static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                       @NotNull String mission, @NotNull String humanName, int speed,
                                                       @Nullable String locale) throws IOException {
        return startCampaign(work, gameDirectory, installation, mission, humanName, speed, false, 0, locale);
    }

    private static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull Path gameDirectory,
                                                        @NotNull String mission, @NotNull String humanName, int speed,
                                                        boolean hasGameSeed, int gameSeed, @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = startCampaign(work, gameDirectory, installation, mission, humanName, speed, hasGameSeed, gameSeed, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    private static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                        @NotNull String mission, @NotNull String humanName, int speed,
                                                        boolean hasGameSeed, int gameSeed, @Nullable String locale) throws IOException {
        ScrResourceProvider resources = installation.getResources();
        CampaignMissions missions = CampaignMissions.load(resources);
        int index = missions.resolve(mission);

        if (index < 0) {
            throw Exceptions.newIOException("Unknown campaign mission \"{0}\".", mission);
        }

        byte[] scenario = missions.readScenario(resources, index, resources.selectLocale(locale, gameDirectory));
        MeleeGameSetup setup = MeleeGameSetup.createCampaign(scenario, humanName, index, speed, missions.isExpansion(index));
        ClientSession session = startLive(work, gameDirectory, installation, Path.of(missions.getName(index)), setup, hasGameSeed, gameSeed, locale);

        session.campaignDirectory = missions.getDirectory(index);

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a saved single-player game on a borrowed installation.
     * The caller sizes the viewport and calls {@link #startReplay()}, which restores the saved parts before the first frame.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param file          the saved game file
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the file is not a supported saved game or holds a network game
     */
    public static @NotNull ClientSession startSavedGame(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                        @NotNull Path file,
                                                        @Nullable String locale) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(Files.readAllBytes(file));
        SaveGameSession savedSession = SaveGameSession.read(saved);
        MeleeGameSetup setup = savedSession.getSetup();

        if (setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is a network game, which loads from a multiplayer lobby.", file.getFileName());
        }

        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        ClientSession session = startRestored(work, gameDirectory, installation, file, saved, savedSession.createLiveGame(), locale);

        if (setup.getCampaignMission() > 0) {
            CampaignMissions missions = CampaignMissions.load(installation.getResources());

            session.campaignDirectory = missions.getDirectory(setup.getCampaignMission());
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance from the local saved game and the lobby's player assignments.
     * Turns use the supplied transport, and startup restores the saved parts before the first frame.
     *
     * @param work           the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory  the game installation directory
     * @param installation   the client's installation
     * @param file           the local player's own saved game file
     * @param players        the new game's players of the saved slots
     * @param gameName       the full name of the lobby's game, whose speed override the game takes
     * @param turnRate       the turns per second of the lobby's game information
     * @param localPlayerId  the local player's network player ID in the new game
     * @param transport      the turn stream, continuing the lobby's
     * @param turnsInTransit the own turns kept in transit
     * @param locale         the requested locale, or {@code null}
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the file is not a network saved game of this client
     */
    public static @NotNull ClientSession startNetworkSavedGame(@NotNull WorkScope work,
                                                               @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                               @NotNull Path file, @NotNull SavedGamePlayers players,
                                                               @NotNull String gameName, int turnRate,
                                                               int localPlayerId,
                                                               @NotNull LockstepTransport transport,
                                                               int turnsInTransit,
                                                               @Nullable String locale) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(Files.readAllBytes(file));
        SaveGameSession savedSession = SaveGameSession.read(saved);
        MeleeGameSetup setup = savedSession.getSetup();

        if (!setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is not a network game.", file.getFileName());
        }

        nameComputers(setup, installation.getResources(), gameDirectory, locale);
        setup.setNetworkGameInformation(gameName, turnRate);

        LiveGame liveGame = savedSession.createLiveGame(players, localPlayerId);

        liveGame.attachNetwork(transport, turnsInTransit);
        LOGGER.info("LAN SAVED GAME RESOLVED: " + file.getFileName() + ", local slot " + liveGame.getLocalPlayer() + ", " + players);

        return startRestored(work, gameDirectory, installation, file, saved, liveGame, locale);
    }

    /**
     * Creates a {@link ClientSession} instance for a saved game: the map file, the parts to restore once the runtime started, and the file's
     * folder as the save folder.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param file          the saved game file, used as the session path when the setup has no map path
     * @param saved         the parsed saved game, restored once the runtime started
     * @param liveGame      the live game created from the saved game
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the live game's replay has no embedded map or it cannot be parsed
     */
    private static @NotNull ClientSession startRestored(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                        @NotNull Path file, @NotNull SaveGameFile saved, @NotNull LiveGame liveGame,
                                                        @Nullable String locale) throws IOException {
        MeleeGameSetup setup = liveGame.getSetup();
        Path mapPath = setup.getMapPath();
        ClientSession session = startLive(work, gameDirectory, installation, mapPath == null ? file : mapPath, liveGame, locale);

        if (mapPath != null && FileBrowserScreen.isMapFile(mapPath)) {
            session.mapArchive       = mapPath.toAbsolutePath().normalize();
            session.mapCompatibility = setup.isMapCompatibility();
        }

        session.restoredGame  = saved;
        session.savedGame     = true;
        session.saveDirectory = file.toAbsolutePath().normalize().getParent();

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance from the lobby table ({@link MeleeGameSetup#createNetwork}); the seed is supplied by the host, the
     * local player plays its own room slot, and every frame exchanges turns over the transport ({@link LiveGame#attachNetwork}). As for a melee game,
     * the caller sizes the camera viewport and calls {@link #startReplay()}.
     *
     * @param work           the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory  the game installation directory
     * @param installation   the client's installation
     * @param mapPath        the local copy of the game's map
     * @param setup          the network setup
     * @param seed           the game seed
     * @param localPlayerId  the local player's network player ID
     * @param transport      the turn stream, continuing the lobby's
     * @param turnsInTransit the own turns kept in transit
     * @param locale         the requested locale, or {@code null}
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the header cannot be decoded
     */
    public static @NotNull ClientSession startNetwork(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                      @NotNull Path mapPath, @NotNull MeleeGameSetup setup, int seed,
                                                      int localPlayerId,
                                                      @NotNull LockstepTransport transport,
                                                      int turnsInTransit,
                                                      @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        LiveGame liveGame = new LiveGame(setup, seed, localPlayerId);

        liveGame.attachNetwork(transport, turnsInTransit);

        StringBuilder records = new StringBuilder();
        ReplayHeader header = liveGame.getReplay().getHeader();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < header.getPlayers().size(); slot++) {
            ReplayHeader.ReplayPlayer player = header.getPlayers().get(slot);

            if (player.getType() != PlayerTypes.NONE) {
                records.append(String.format(" [slot %d id %d type %d race %d team %d]",
                                             slot, player.getId(), player.getType(), player.getRace(), player.getTeam()));
            }
        }

        LOGGER.info("LAN GAME RESOLVED: local slot " + liveGame.getLocalPlayer() + ", colours " + Arrays.toString(header.getColors()) + records);

        ClientSession session = startLive(work, gameDirectory, installation, mapPath, liveGame, locale);

        session.mapArchive       = mapPath.toAbsolutePath().normalize();
        session.mapCompatibility = setup.isMapCompatibility();
        session.openedMapArchive = setup.getMapArchive();

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance of an engine room's started network game: the live game runs on the network session of the
     * room's network game ({@link LiveGame#attachSession}), whose game messages carry the chat. The start of the runtime ({@link #startReplay()})
     * takes the network game over from the room client and attaches the runtime ({@link ScrNetworkGameFactory#attachGame}); the next poll
     * creates the network session. As for a melee game, the caller sizes the camera viewport and calls {@link #startReplay()}.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mapPath       the local copy of the game's map
     * @param setup         the network setup of the room's resolution
     * @param seed          the game seed of the room's resolution
     * @param client        the room client whose network game started
     * @param peerIds       the native network ids of the game's participants
     * @param locale        the requested locale, or {@code null}
     * @param <A>           the type of the network's addresses
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the header cannot be decoded
     */
    public static <A> @NotNull ClientSession startSession(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                          @NotNull Path mapPath, @NotNull MeleeGameSetup setup, int seed,
                                                          @NotNull EngineRoomClient<A> client, @NotNull NativePeerIds peerIds,
                                                          @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        LiveGame liveGame = new LiveGame(setup, seed, peerIds.getLocalPlayerId());
        SessionNetwork<A> network = new SessionNetwork<>(client, peerIds);

        liveGame.attachSession(network, network, peerIds);
        network.setMinimumDelay(SESSION_BASE_DELAY + liveGame.getLatency());
        LOGGER.info("SESSION GAME RESOLVED: local slot " + liveGame.getLocalPlayer() + ", local peer " + peerIds.getLocalPeer() + ", " +
                    peerIds.getPeers().size() + " participants");

        ClientSession session = startLive(work, gameDirectory, installation, mapPath, liveGame, locale);

        session.mapArchive       = mapPath.toAbsolutePath().normalize();
        session.mapCompatibility = setup.isMapCompatibility();
        session.openedMapArchive = setup.getMapArchive();

        session.roomClient     = client;
        session.sessionNetwork = network;
        session.sessionLatency = liveGame.getLatency();

        session.selectChatRecipient();

        return session;
    }

    private static @NotNull ClientSession startLive(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                    @NotNull Path sessionPath, @NotNull MeleeGameSetup setup,
                                                    boolean hasGameSeed, int gameSeed, @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        return startLive(work, gameDirectory, installation, sessionPath, new LiveGame(setup, hasGameSeed ? gameSeed : readUnixTime()), locale);
    }

    private static @NotNull ClientSession startLive(@NotNull WorkScope work, @NotNull Path gameDirectory, @NotNull ScrInstallation installation,
                                                    @NotNull Path sessionPath, @NotNull LiveGame liveGame,
                                                    @Nullable String locale) throws IOException {
        ClientSession session = new ClientSession(work, installation, liveGame.getReplay(), sessionPath.toAbsolutePath().normalize());

        try {
            session.applyLocale(locale, gameDirectory);
        } catch (RuntimeException | Error exception) {
            session.close();

            throw exception;
        }

        session.liveGame = liveGame;
        liveGame.setSavedGameHandler(session.new SavedGameCommands());

        return session;
    }

    /**
     * Gives computer players localized nation names from the session's network text table.
     *
     * @param setup         the lobby whose computer players are named
     * @param resources     the resource provider of the client's installation
     * @param gameDirectory the game installation directory
     * @param locale        the requested locale, or {@code null} for the installed locale
     */
    private static void nameComputers(@NotNull MeleeGameSetup setup,
                                      @NotNull ScrResourceProvider resources, @NotNull Path gameDirectory,
                                      @Nullable String locale) {
        try {
            GluText network = GluText.load(resources, resources.selectLocale(locale, gameDirectory), NETWORK_TEXT_FILE);

            setup.setNationNames((race, index) -> {
                String name = network.get(NATION_NAME_KEY_PREFIX + race + NATION_NAME_KEY_SEPARATOR + index);

                return name.isEmpty() ? null : name;
            });
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("NATION NAMES UNAVAILABLE: " + exception.getMessage());
        }
    }

    /**
     * Describes the innermost cause of a stopping failure and logs its whole stack.
     *
     * @param failure the stopping failure
     * @return the exception type, throwing method and message of the innermost cause
     */
    private static @NotNull String describeBoundary(@NotNull Throwable failure) {
        Throwable cause = failure;

        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }

        StackTraceElement[] trace = cause.getStackTrace();
        String location = trace.length == 0 ? "" : " at " + trace[0].getClassName().substring(trace[0].getClassName().lastIndexOf('.') + 1) +
                                                   "." + trace[0].getMethodName();
        // The whole stack of the innermost cause; the returned line names only its top frame.
        StringBuilder stack = new StringBuilder();

        for (StackTraceElement element : trace) {
            stack.append(System.lineSeparator()).append("    at ").append(element);
        }

        LOGGER.warning("SIMULATION STOP: " + cause + stack);

        return cause.getClass().getSimpleName() + location + ": " + cause.getMessage();
    }

    /**
     * Reads the host clock in whole seconds, as {@code time(0)} returns it for the game seed, the cheat input's C runtime reseed
     * and the saved game commands.
     *
     * @return the current Unix time in seconds, truncated to an {@code int}
     */
    private static int readUnixTime() {
        return (int) (System.currentTimeMillis() / MILLISECONDS_PER_SECOND);
    }

    /**
     * Starts the selection panels of the local interface over, as at a start: no interface selection copy, a portrait refresh and no cached
     * status panel hit points.
     *
     * @param localInterface the local interface
     */
    private static void resetSelectionPanels(@NotNull LocalInterfaceState localInterface) {
        localInterface.setInterfaceSelection(new int[InterfaceSelection.CAPACITY]);
        localInterface.setPortraitRefresh(1);
        localInterface.setStatusPanelCache(new int[LocalInterfaceState.STATUS_PANEL_CACHE_DWORDS]);
    }

    /**
     * Returns the colour a player is shown in under a player colour mode ({@link PlayerColorUtils#getShownColor}): the colour a chat line names its
     * sender in and the HD team colour of the player's units.
     *
     * @param target    the game state
     * @param palette   the packed {@code 0xRRGGBBAA} colour of each palette index of the tileset
     * @param colorMode the player colour mode ({@link PlayerColorMode#getMode})
     * @param slot      the player slot
     * @return the packed {@code 0xRRGGBBAA} colour, or {@code 0} if unavailable
     */
    private static int getShownColor(@NotNull Game target, @NotNull IntUnaryOperator palette, int colorMode, int slot) {
        PlayerColorRows rows = slot >= 0 && slot < PlayerTable.PLAYER_SLOTS ? target.getPlayerTable().getPlayerColorRows() : null;

        if (rows == null) {
            return 0;
        }

        UnitCreationContext creation = target.getUnitSystem().getUnitCreationContext();
        int localPlayer = creation != null ? creation.getLocalPlayer() : -1;

        return PlayerColorUtils.getShownColor(target.getPlayerTable(), rows, palette, colorMode, target.getLocalVision().isReplayOrObserver(),
                                              localPlayer, slot);
    }

    private final @NotNull ScrInstallation installation;
    private final @NotNull GameData gameData;
    /**
     * Whether the session opened its installation itself (headless runs) and closes it.
     */
    private boolean ownsInstallation;

    /**
     * The work scope of the session, opened in the scope the session was created in and closed with the session: the scope of the engine game
     * session's work and of the live game's desync dumps.
     */
    private final @NotNull WorkScope work;

    private final @NotNull ReplayFile replay;
    private final @NotNull Path replayPath;
    private final @NotNull ChkFile mapFile;
    private final @NotNull List<ChkUnit> placements;
    private final @NotNull List<GameLoader.InitializationRequest> initializationRequests;

    private @NotNull Game state;
    private @NotNull ScrGameView view;
    private @NotNull ScrPresentation presentation;
    private final @NotNull ClientCamera camera;
    private @Nullable ChkUnit selectedPlacement;

    private boolean closed;
    private @Nullable ReplayRuntime runtime;
    /**
     * The engine game session of the started game over the runtime's replay player ({@link #getGameSession()}), or {@code null} before the start.
     */
    private @Nullable GameSession gameSession;

    /**
     * The host uptime clock of the client platform, which the host timing of each start reads ({@link #setHostTickClock}).
     */
    private @NotNull HostTickClock hostTickClock;
    /**
     * The clock of the game's interface in milliseconds, which the interface tick, the stall stamp and the message lines read
     * ({@link #setInterfaceClock}).
     */
    private @NotNull LongSupplier interfaceClock;
    /**
     * The decoder of the sound files of the client platform, which the sound playback of the next start decodes with ({@link #setSoundDecoder}).
     */
    private @NotNull SoundDecoder soundDecoder;

    private @Nullable HostTiming hostTiming;
    /**
     * The client's watchdog of the frames, or {@code null} when the frames are not watched.
     */
    private @Nullable SimulationWatchdog watchdog;

    private @Nullable String playbackFailure;
    private @Nullable String failureBoundary;

    private boolean playbackRequested;
    private @Nullable LiveGame liveGame;
    private boolean interactiveReplay;
    /**
     * The options' speed setting that the interactive viewer starts a replay at.
     */
    private int replaySpeedSetting;
    /**
     * The replay viewer's playback that every runtime of the session takes ({@link #setReplayPlaybackControl}), or {@code null} for none.
     */
    private ReplayCommandExecutor.@Nullable PlaybackControl playbackControl;

    private @NotNull MusicRotation musicRotation;
    /**
     * The cheat flags of the previous game of the client process, of which each start of the session keeps {@link GameCheats#KEPT_FLAGS}.
     */
    private int previousCheatFlags;
    /**
     * The client's player colour mode, which the chat names and the HD team colours follow.
     */
    private @NotNull PlayerColorMode playerColorMode;
    /**
     * The packed {@code 0xRRGGBBAA} colour of each palette index of the map's tileset, or {@code null} before the first startup.
     */
    private @Nullable IntUnaryOperator tilesetColors;

    private int screenWidth;
    private int screenHeight;

    private boolean replayPaused;
    private int pausedMode;
    private boolean waitingForTurns;

    /**
     * Whether the simulation ran a game loop that the session did not follow yet ({@link #onTick}, {@link #followLoop}).
     */
    private boolean loopPending;
    /**
     * Whether a seek of the replay ran when the session last looked ({@link #followSeekEnd}).
     */
    private boolean seekRunning;

    /**
     * The client side that presents the output of the game's ticks ({@link #setPresentationSink}), or {@code null} for none.
     */
    private @Nullable PresentationSink presentationSink;
    /**
     * The cursor modes of the local interface ({@link #setLocalInterfaceMode}), {@link LocalInterfaceMode#NONE} for none.
     */
    private @NotNull LocalInterfaceMode localInterfaceMode;
    /**
     * The listener of the game's changes that were not presented ({@link #setResyncListener}), or {@code null} for none.
     */
    private @Nullable Runnable resyncListener;

    /**
     * The tick effect journal of the started game's simulation, which the session plays after each loop ({@link #followLoop}), or {@code null}
     * before the game started.
     */
    private @Nullable TickEffects tickEffects;
    /**
     * The player of the game's sounds, which the session mutes for the loops it presents without sound ({@link #setLoopsAudible}), or
     * {@code null} before the game started.
     */
    private @Nullable ScrSoundPlayer soundPlayer;

    /**
     * Test harness: called with the frame about to exchange its turn ({@link #setTurnListener}), or {@code null}.
     */
    private @Nullable LongConsumer turnListener;

    private @NotNull String locale;
    private @NotNull SoundPathResolver.AudioSet audioSet;
    /**
     * Original Unit Voice Overs: the game's sounds come from {@code enUS} ({@link #setOriginalUnitVoices}).
     */
    private boolean originalUnitVoices;
    private boolean soundEffectsEnabled;
    private boolean gameSubtitles;

    /**
     * The client audio the session plays on ({@link #setAudio}); without it the session plays no sound.
     */
    private @Nullable ClientAudio audio;
    private @Nullable ClientSoundPlayback soundPlayback;
    /**
     * The installed sound files the session's sounds play from, under the sound locale and the audio set.
     */
    private final @NotNull ScrSoundFiles soundFiles;

    /**
     * The profile section that the sound work of every frame is measured in ({@link #setSoundSection}), or {@code null}.
     */
    private @Nullable ProfileSection soundSection;

    private MessageLines.@Nullable TextLayout messageLayout;
    private @Nullable TextTables textTables;

    private @Nullable NativeCodeConstants codeConstants;
    /**
     * The display palette of the shown game's tileset, which the colour cycle cycles ({@link #findCyclingPalette}): created before a runtime
     * starts ({@link #createDisplayPalette}) and set once it started, {@code null} while the session has no started runtime.
     */
    private @Nullable PaletteAnimation displayPalette;

    private @Nullable Path mapArchive;
    private boolean mapCompatibility;
    private @Nullable String campaignDirectory;
    /**
     * The opened MPQ archive of the map file {@link #mapArchive}: the archive a live game's setup opened
     * ({@link MeleeGameSetup#getMapArchive()}), else read once by the first map file read ({@link #readMapFile}), or {@code null} before it.
     */
    private @Nullable MpqArchive openedMapArchive;
    /**
     * The lookup of map files in the storage under the session locale and audio set, replaced when either changes.
     */
    private @NotNull SoundPathResolver mapFilePaths;

    /**
     * The saved game this session restores once its runtime started ({@link #startSavedGame}), or {@code null}.
     */
    private @Nullable SaveGameFile restoredGame;
    /**
     * Whether the session started from a saved game ({@link #startSavedGame}).
     */
    private boolean savedGame;
    /**
     * The folder this game's saved games are written into and listed from: the restored saved game's own folder, else the folder the client sets
     * ({@link #setSaveDirectory}), or {@code null} without one.
     */
    private @Nullable Path saveDirectory;
    /**
     * The saved game an executed Load Game command asked for, until the client takes it ({@link #takeRequestedLoad}).
     */
    private @Nullable Path requestedLoad;
    /**
     * The {@code network.json} key of the last failed Save Game command, until the interface takes it.
     */
    private @Nullable String saveFailure;
    /**
     * The host tick of the last Save Game request.
     */
    private long lastSaveTick;

    /**
     * The room client of a network game, whose monitor the community chat is attached under.
     */
    private @Nullable ScrRoomClient roomClient;
    private @Nullable ScrGameChat gameChat;
    private @Nullable GameCommunityChat communityChat;
    private int gameFlags;
    /**
     * The engine network game of a session game ({@link #startSession}), or {@code null} for every other game.
     */
    private @Nullable SessionNetwork<?> sessionNetwork;
    /**
     * The Latency menu's choice of a session game, which only this machine's input delay follows.
     */
    private int sessionLatency;

    /**
     * The recipient slot, force or special chat target.
     */
    private int chatRecipient;
    /**
     * The formatted chat recipient label.
     */
    private @NotNull String chatLabel;

    private @Nullable ReplayCommandIssuer pendingCommandIssuer;
    private @Nullable ReplayCommand pendingCommand;
    private @Nullable ReplaySelectionCommand pendingSelection;
    private @Nullable ReplayTargetCommand pendingTarget;
    private @Nullable String pendingCommandError;

    /**
     * Creates a {@link ClientSession} instance for the replay and embedded map.
     *
     * @param work         the scope the session's work scope is opened in, such as the client's scope
     * @param installation the shared installation
     * @param replay       the replay or live game command stream
     * @param replayPath   the absolute session path
     * @throws IOException if the replay has no embedded map or it cannot be parsed
     */
    private ClientSession(@NotNull WorkScope work, @NotNull ScrInstallation installation, @NotNull ReplayFile replay, @NotNull Path replayPath) throws IOException {
        byte[] mapData = replay.getMapData();

        if (mapData == null || mapData.length == 0) {
            throw Exceptions.newIOException("The replay does not contain map data.");
        }

        this.installation     = installation;
        this.gameData         = installation.getGameData();
        this.ownsInstallation = false;

        this.replay                 = replay;
        this.replayPath             = replayPath;
        this.mapFile                = ChkFile.parseTolerant(mapData);
        this.placements             = List.copyOf(this.mapFile.getUnits());
        this.initializationRequests = GameLoader.createInitializationLedger(replay.getHeader().getSettings(), this.mapFile);

        this.state             = ReplayLoaderUtils.createReplayInspectionState(replay, this.mapFile, this.gameData);
        this.view              = new ScrGameView(this.state, installation.getResources());
        this.presentation      = new ScrPresentation(this.state);
        this.camera            = new ClientCamera(this.state.getMap().getWidth() * TerrainTileset.TILE_SIZE,
                                                  this.state.getMap().getHeight() * TerrainTileset.TILE_SIZE);
        this.selectedPlacement = null;

        this.closed      = false;
        this.runtime     = null;
        this.gameSession = null;

        this.hostTickClock  = new MonotonicHostTickClock();
        this.interfaceClock = () -> System.nanoTime() / NANOSECONDS_PER_MILLISECOND;
        this.soundDecoder   = SoundDecoder.WAVE;

        this.hostTiming = null;
        this.watchdog   = null;

        this.playbackFailure = null;
        this.failureBoundary = null;

        this.playbackRequested  = false;
        this.liveGame           = null;
        this.interactiveReplay  = false;
        this.replaySpeedSetting = GameSpeed.PRISTINE_SPEED;
        this.playbackControl    = null;

        this.musicRotation      = new MusicRotation();
        this.previousCheatFlags = 0;
        this.playerColorMode    = new PlayerColorMode();
        this.tilesetColors      = null;

        this.screenWidth  = StartScreenUtils.DEFAULT_SCREEN_WIDTH;
        this.screenHeight = StartScreenUtils.DEFAULT_SCREEN_HEIGHT;

        this.replayPaused    = false;
        this.pausedMode      = PLAYING_TIMING_MODE;
        this.waitingForTurns = false;

        this.loopPending = false;
        this.seekRunning = false;

        this.presentationSink   = null;
        this.localInterfaceMode = LocalInterfaceMode.NONE;
        this.resyncListener     = null;

        this.tickEffects = null;
        this.soundPlayer = null;

        this.turnListener = null;

        this.locale              = GameLocaleUtils.FALLBACK;
        this.audioSet            = SoundPathResolver.AudioSet.REMASTERED;
        this.originalUnitVoices  = false;
        this.soundEffectsEnabled = true;
        this.gameSubtitles       = true;

        this.audio         = null;
        this.soundPlayback = null;
        this.soundFiles    = new ScrSoundFiles(this.installation.getResources());

        this.soundSection = null;

        this.messageLayout = null;
        this.textTables    = null;

        this.codeConstants  = null;
        this.displayPalette = null;

        this.mapArchive        = null;
        this.mapCompatibility  = false;
        this.campaignDirectory = null;
        this.openedMapArchive  = null;
        this.mapFilePaths      = this.installation.getResources().createSoundPaths(this.locale, this.audioSet);

        this.restoredGame  = null;
        this.savedGame     = false;
        this.saveDirectory = null;
        this.requestedLoad = null;
        this.saveFailure   = null;
        this.lastSaveTick  = NO_SAVE_TICK;

        this.roomClient     = null;
        this.gameChat       = null;
        this.communityChat  = null;
        this.gameFlags      = 0;
        this.sessionNetwork = null;
        this.sessionLatency = 0;

        this.chatRecipient = ChatPrompt.RECIPIENT_ALL;
        this.chatLabel     = "";

        this.pendingCommandIssuer = null;
        this.pendingCommand       = null;
        this.pendingSelection     = null;
        this.pendingTarget        = null;
        this.pendingCommandError  = null;

        this.refreshPendingCommand();

        // Opens the session's work scope after every step that can fail.
        this.work = work.openChild(WORK_SCOPE_NAME);
    }

    /**
     * @return the resource provider of the installation; an installation the session opened closes with it, while a borrowed one remains open
     */
    public @NotNull ScrResourceProvider getResources() {
        return this.installation.getResources();
    }

    /**
     * @return the installed sound files the session's sounds play from, under the sound locale ({@link #getSoundLocale()}) and the audio set
     */
    public @NotNull ScrSoundFiles getSoundFiles() {
        return this.soundFiles;
    }

    /**
     * @return the shared game data, valid until this session is closed
     */
    public @NotNull GameData getGameData() {
        return this.gameData;
    }

    /**
     * @return the session locale driving interface text and speech, for example {@code koKR}
     */
    public @NotNull String getLocale() {
        return this.locale;
    }

    /**
     * @return the selected audio set
     */
    public @NotNull SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * Sets the sound set independently of the graphics mode.
     * Changing the setting invalidates the uploaded sounds; the next plays load from the new set.
     *
     * @param audioSet the audio set
     */
    public void setAudioSet(@NotNull SoundPathResolver.AudioSet audioSet) {
        if (audioSet == this.audioSet) {
            return;
        }

        this.audioSet     = audioSet;
        this.mapFilePaths = this.installation.getResources().createSoundPaths(this.locale, audioSet);
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), audioSet));

        if (this.soundPlayback != null) {
            this.soundPlayback.invalidate();
        }
    }

    /**
     * Sets whether locales without their own dub use the original English unit voices. Changing the setting invalidates uploaded sounds.
     *
     * @param originalUnitVoices whether the unit voices are the original English ones
     */
    public void setOriginalUnitVoices(boolean originalUnitVoices) {
        if (originalUnitVoices == this.originalUnitVoices) {
            return;
        }

        this.originalUnitVoices = originalUnitVoices;
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), this.audioSet));

        if (this.soundPlayback != null) {
            this.soundPlayback.invalidate();
        }
    }

    /**
     * @return the locale the game's sounds are looked up under ({@link #setOriginalUnitVoices})
     */
    private @NotNull String getSoundLocale() {
        return this.originalUnitVoices && !DUBBED_LOCALES.contains(this.locale) ? ORIGINAL_VOICE_LOCALE : this.locale;
    }

    /**
     * Sets whether game, interface and map sound effects start.
     *
     * @param enabled whether sound effects start
     */
    public void setSoundEffectsEnabled(boolean enabled) {
        this.soundEffectsEnabled = enabled;

        if (this.soundPlayback != null) {
            this.soundPlayback.setEnabled(enabled);
        }
    }

    /**
     * Sets whether trigger text without the always-display flag is shown, including transmission text. Applies to the running game immediately.
     *
     * @param gameSubtitles whether trigger text without the always-display flag shows
     */
    public void setGameSubtitles(boolean gameSubtitles) {
        this.gameSubtitles = gameSubtitles;

        this.state.getInterfaceLink().getMessageLines().setSubtitles(gameSubtitles);
    }

    /**
     * @param soundId the sfxdata index
     * @return the sound length in milliseconds from its decoded WAV data, or {@code 0} if unavailable
     */
    public int getSoundLength(int soundId) {
        return this.soundPlayback == null ? 0 : this.soundPlayback.getLength(this.gameData.getSoundTypes(), soundId);
    }

    /**
     * Sets the local message text layout for every state this session creates before the first frame.
     *
     * @param messageLayout the layout, or {@code null} when no display exists (headless runs)
     */
    public void setMessageLayout(MessageLines.@Nullable TextLayout messageLayout) {
        this.messageLayout = messageLayout;

        if (messageLayout != null) {
            this.state.getInterfaceLink().getMessageLines().setLayout(messageLayout);
        }
    }

    /**
     * Sets the client's localized text tables ({@link ClientContext#getTextTables}), loaded once for the client run; they are installed into every
     * game state this session creates, before the first frame.
     *
     * @param textTables the tables, or {@code null} without a client (the message lines then stay unknown after a localized write)
     */
    public void setTextTables(@Nullable TextTables textTables) {
        this.textTables = textTables;

        if (textTables != null) {
            textTables.install(this.state.getInterfaceLink().getMessageLines());
        }
    }


    /**
     * @return the parsed replay
     */
    public @NotNull ReplayFile getReplay() {
        return this.replay;
    }

    /**
     * @return the absolute local replay path
     */
    public @NotNull Path getReplayPath() {
        return this.replayPath;
    }

    /**
     * Returns immutable scenario initialization inputs in THG2-before-UNIT order.
     * These records do not establish constructor outcomes, allocations or RNG state.
     *
     * @return the initialization input ledger
     */
    public @NotNull List<GameLoader.InitializationRequest> getInitializationRequests() {
        return this.initializationRequests;
    }

    /**
     * @return immutable CHK UNIT inputs, including records which may not create a unit in this game mode
     */
    public @NotNull List<ChkUnit> getPlacements() {
        return this.placements;
    }

    /**
     * Returns a map string of the game's scenario as trigger text and sound events reference it: through the live string section of the
     * presentation's game ({@link MessageLines#getMapString}), which includes its registered strings, or else the scenario's {@code STR } or
     * {@code STRx} section.
     *
     * @param index the one-based string index ({@code 0} is no string)
     * @return the decoded string, or an empty string for {@code 0} or an index outside the table
     */
    public @NotNull String getMapString(int index) {
        if (index <= 0) {
            return "";
        }

        String resolved = this.presentation.getInterfaceLink().getMessageLines().getMapString(index);

        if (resolved != null) {
            return resolved;
        }

        List<String> strings = this.mapFile.getStrings();

        return index <= strings.size() ? strings.get(index - 1) : "";
    }

    /**
     * Returns the scenario's force name for the requested force.
     *
     * @param force the force index from {@code 0} through {@code 3}
     * @return the force name, or {@code null} when no name is recorded
     */
    public @Nullable String getForceName(int force) {
        return ForceNamesUtils.getMapForceName(this.mapFile, force + 1);
    }

    /**
     * @param force a force from {@code 1} through {@code 4}
     * @return the force's name ({@link ForceNamesUtils}): {@code strTEAMn} in a team game, else the map's {@code FORC} string or {@code strFORCEn}
     */
    public @NotNull String getForceDisplayName(int force) {
        return ForceNamesUtils.resolveForceName(key -> {
            TextTables tables = this.textTables;

            return tables == null ? "" : tables.getNetwork().get(key);
        }, this.isTeamGame(), this.getForceName(force - 1), force);
    }

    /**
     * @return the authoritative runtime world when constructed, otherwise the map inspection state
     */
    public @NotNull Game getGame() {
        return this.state;
    }

    /**
     * @return the read-only view of {@link #getGame()} the client reads, one per game state, replaced when the session's game state changes
     */
    public @NotNull ScrGameView getView() {
        return this.view;
    }

    /**
     * @return the SC:R presentation state of {@link #getView()}'s game that the client writes, one per game state, replaced with the view
     */
    public @NotNull ScrPresentation getPresentation() {
        return this.presentation;
    }

    /**
     * Resolves a recorded replay command issuer to the player record of the session's game.
     *
     * @param recordedIssuer the recorded issuer byte
     * @return the resolution
     * @throws IllegalArgumentException if the issuer is outside the unsigned byte range
     */
    public @NotNull ReplayCommandIssuer resolveCommandIssuer(int recordedIssuer) {
        return ReplayCommandIssuer.resolve(this.state, recordedIssuer);
    }

    /**
     * @return the client inspection camera
     */
    public @NotNull ClientCamera getCamera() {
        return this.camera;
    }

    /**
     * @return the selected map placement for read-only inspection, or {@code null} if nothing is selected
     */
    public @Nullable ChkUnit getSelectedPlacement() {
        return this.selectedPlacement;
    }


    /**
     * Returns the next decoded command without consuming or applying it.
     * <p>
     * If the parser skipped unknown command blocks, this may not be the first recorded command.
     * Explicit map inspection never consumes commands; replay execution advances this cursor.
     *
     * @return the pending decoded command for read-only inspection, or {@code null} if none was decoded
     */
    public @Nullable ReplayCommand getPendingCommand() {
        return this.pendingCommand;
    }

    /**
     * Returns issuer diagnostics for the pending command without changing player records. Unresolved records receive no fallback slot.
     *
     * @return the initial resolution, or {@code null} if no command was decoded
     */
    public @Nullable ReplayCommandIssuer getPendingCommandIssuer() {
        return this.pendingCommandIssuer;
    }

    /**
     * @return the pending selection payload with raw handles, or {@code null} for another opcode or malformed payload
     */
    public @Nullable ReplaySelectionCommand getPendingSelection() {
        return this.pendingSelection;
    }

    /**
     * @return the pending target payload with unresolved unit handle, or {@code null} for another opcode or malformed payload
     */
    public @Nullable ReplayTargetCommand getPendingTarget() {
        return this.pendingTarget;
    }

    /**
     * @return the command decoding error, or {@code null} if the pending payload did not fail decoding
     */
    public @Nullable String getPendingCommandError() {
        return this.pendingCommandError;
    }


    /**
     * @return the startup phase, playback progress or stopping reason
     */
    public @NotNull String getStatus() {
        if (this.closed) {
            return "Session closed.";
        }

        if (this.playbackFailure != null) {
            return this.playbackFailure;
        }

        if (this.runtime != null) {
            ReplaySession replaySession = this.runtime.getSession();

            if (replaySession != null && replaySession.isFinished()) {
                return "Replay finished; completed frame " + this.getLastCompletedFrame() + ".";
            }

            if (replaySession != null && replaySession.getEnd() == GameEnd.EUD_FAILURE) {
                return "Game ended by an EUD failure; completed frame " + this.getLastCompletedFrame() + ".";
            }

            if (replaySession != null && replaySession.getEnd() == GameEnd.RESTART) {
                return "Game ended by a Restart Game command; completed frame " + this.getLastCompletedFrame() + ".";
            }

            return "Replay " + this.runtime.getPhase() + "; completed frame " + this.getLastCompletedFrame() + ".";
        }

        return "Map input inspection only; verified world initialization is required before replay execution.";
    }

    /**
     * Checks whether a failure stopped the playback: {@link #getStatus()} holds it until a restart ({@link #reset()}) or a seek back that ends
     * it ({@link #canSeekBackPastFailure()}).
     *
     * @return {@code true} if a failure stopped the playback, {@code false} otherwise
     */
    public boolean hasPlaybackFailure() {
        return this.playbackFailure != null;
    }

    /**
     * Checks whether a seek back ({@link #requestSeek}) ends the failure that stopped the playback: a game loop that failed in the simulation's
     * tick runner of a replay player that seeks back ({@link ReplayRuntime#canSeekBackPastFailure()}). The seek back restores a snapshot taken
     * before the failed loop, which ends the failure.
     *
     * @return {@code true} if a seek back ends the playback failure, {@code false} otherwise
     */
    public boolean canSeekBackPastFailure() {
        return !this.closed && this.playbackFailure != null && this.runtime != null && this.runtime.canSeekBackPastFailure();
    }

    /**
     * @return the runtime phase, or {@code construction} before the runtime exists
     */
    public @NotNull String getRuntimePhase() {
        return this.runtime == null ? CONSTRUCTION_PHASE : this.runtime.getPhase();
    }

    /**
     * @return the exception type, message and throwing method of the stopping failure, or {@code null} without failure
     */
    public @Nullable String getFailureBoundary() {
        return this.failureBoundary;
    }

    /**
     * @return {@code true} if replay startup was requested, {@code false} otherwise
     */
    public boolean isPlaybackRequested() {
        return this.playbackRequested;
    }

    /**
     * @return {@code true} if playback consumed its final frame without failure, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.playbackFailure == null && this.runtime != null && this.runtime.getSession() != null && this.runtime.getSession().isFinished();
    }

    /**
     * @return {@code true} if the game ended before its last frame ({@link ReplaySession#isEnded()}), {@code false} otherwise
     */
    public boolean isEnded() {
        return this.runtime != null && this.runtime.getSession() != null && this.runtime.getSession().isEnded();
    }

    /**
     * @return why the game ended before its last frame ({@link ReplaySession#getEnd()}), or {@code null} while it runs or without a session
     */
    public @Nullable GameEnd getEnd() {
        return this.runtime == null || this.runtime.getSession() == null ? null : this.runtime.getSession().getEnd();
    }

    /**
     * @return the local participant's departure that ended the game ({@link GameEnd#LEFT_NETWORK}), or {@code null} while it takes part or outside a network game
     */
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.liveGame == null ? null : this.liveGame.getLocalDeparture();
    }

    /**
     * @return the last successfully completed frame, or {@code -1} before successful startup
     */
    public long getLastCompletedFrame() {
        return this.runtime == null || this.runtime.getSession() == null ? -1 : this.runtime.getSession().getLastCompletedFrame();
    }

    /**
     * @return {@code true} if the established replay can attempt another frame, {@code false} otherwise
     */
    public boolean canStep() {
        return !this.closed && this.playbackFailure == null && this.runtime != null &&
               this.runtime.getSession() != null && !this.runtime.getSession().isFinished() && !this.runtime.getSession().isEnded();
    }

    /**
     * @return {@code true} if the runtime duration table exists, {@code false} otherwise
     */
    public boolean hasFrameTiming() {
        return this.runtime != null;
    }

    /**
     * @return the speed configuration of the running replay or game, whose setting and factor the replay viewer shows
     * @throws IllegalStateException if replay construction has not completed
     */
    public @NotNull GameSpeed getFrameTiming() {
        if (this.runtime == null) {
            throw Exceptions.newIllegalStateException("Replay timing is unavailable before construction.");
        }

        return this.runtime.getFrameTiming();
    }

    /**
     * Returns the current host milliseconds per frame from the runtime duration table.
     * A live game uses its live frame duration ({@link ReplayFrameRunner#getLiveDuration()}); replay playback uses the viewer's speed, also for a
     * replay with a speed override, which only the simulation's timing takes.
     *
     * @return the frame duration in milliseconds
     * @throws IllegalStateException if replay construction has not completed
     */
    public int getFrameDuration() {
        GameSpeed timing = this.getFrameTiming();

        if (this.liveGame != null) {
            return this.state.requireReplayFrameRunner().getLiveDuration();
        }

        return timing.getTableDuration(timing.getSpeedIndex());
    }

    /**
     * @return {@code true} if a live game's speed override throttles drawing ({@link GameSpeed#isDrawThrottled()}), {@code false} otherwise
     */
    public boolean isDrawThrottled() {
        return this.liveGame != null && this.runtime != null && this.runtime.getFrameTiming().isDrawThrottled();
    }

    /**
     * @return the live frame schedule of the running game ({@link ReplayFrameRunner#getLivePacing()})
     * @throws UnsupportedOperationException if the game's frame runner is not established
     */
    public @NotNull LivePacing getLivePacing() {
        return this.state.requireReplayFrameRunner().getLivePacing();
    }

    /**
     * Sets the replay pause state while preserving the current speed and multiplier.
     * Pausing saves the mode; resuming restores mode {@code 0} only when the saved mode was {@code 0}.
     * A changed state rebuilds the duration table and discards its prior writes.
     *
     * @param paused whether the replay is paused
     */
    public void setReplayPaused(boolean paused) {
        if (this.runtime == null || this.liveGame != null || paused == this.replayPaused) {
            return;
        }

        this.replayPaused = paused;

        GameSpeed timing = this.runtime.getFrameTiming();
        ReplayPlayer player = this.runtime.getPlayer();

        if (player != null) {
            player.setPaused(paused);
        }

        if (paused) {
            this.pausedMode = timing.getMode();
            timing.configure(timing.getSpeedIndex(), timing.getFactor(), PAUSED_TIMING_MODE);
        } else if (this.pausedMode == PLAYING_TIMING_MODE) {
            timing.configure(timing.getSpeedIndex(), timing.getFactor(), PLAYING_TIMING_MODE);
        }
    }

    /**
     * Sets the replay viewer's playback that recorded Pause and Resume commands pause and continue and the received turns' Replay Speed and Replay
     * Seek commands pause, continue and seek ({@link ReplayRuntime#setPlaybackControl}): on the started runtime and on every runtime the session
     * starts later.
     *
     * @param playbackControl the viewer's playback, or {@code null} for none
     */
    public void setReplayPlaybackControl(ReplayCommandExecutor.@Nullable PlaybackControl playbackControl) {
        this.playbackControl = playbackControl;

        if (this.runtime != null) {
            this.runtime.setPlaybackControl(playbackControl);
        }
    }

    /**
     * Sets whether the next startup uses the replay viewer's local-player presentation.
     * Headless and comparison runs retain their existing player selection.
     *
     * @param interactiveReplay whether the session plays a replay in the interactive viewer
     */
    public void setInteractiveReplay(boolean interactiveReplay) {
        this.interactiveReplay = interactiveReplay;
    }

    /**
     * Sets the options' speed setting that the interactive viewer starts the next replay at, with factor {@code 1}; a replay without it starts at
     * {@link GameSpeed#PRISTINE_SPEED}.
     *
     * @param replaySpeedSetting the speed setting, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @throws IllegalArgumentException if the speed setting is out of range
     */
    public void setReplaySpeedSetting(int replaySpeedSetting) {
        if (replaySpeedSetting < 0 || replaySpeedSetting > GameSpeed.FASTEST) {
            throw Exceptions.newIllegalArgumentException("Replay speed setting must be 0 through 6: {0}", replaySpeedSetting);
        }

        this.replaySpeedSetting = replaySpeedSetting;
    }

    /**
     * Sets the music rotation of the client process, which the next startup advances when it is not a campaign game. A
     * session that is not given one starts as the first game of a process.
     *
     * @param musicRotation the client process's music rotation
     */
    public void setMusicRotation(@NotNull MusicRotation musicRotation) {
        this.musicRotation = musicRotation;
    }

    /**
     * Sets the cheat flags of the previous game of the client process, of which the game keeps {@link GameCheats#KEPT_FLAGS}
     * ({@link ReplayInitialization#setPreviousCheatFlags}). A session that is not given them starts as the first game of a process; a restart
     * of the session keeps them from the game it restarts.
     *
     * @param previousCheatFlags the cheat flags at the end of the previous game
     */
    public void setPreviousCheatFlags(int previousCheatFlags) {
        this.previousCheatFlags = previousCheatFlags;
    }

    /**
     * Sets the player colour mode of the client process, which the chat names and the HD team colours follow. A session that is not given one keeps
     * its own, starting with player colours.
     *
     * @param playerColorMode the client process's player colour mode
     */
    public void setPlayerColorMode(@NotNull PlayerColorMode playerColorMode) {
        this.playerColorMode = playerColorMode;
    }

    /**
     * @return the host uptime clock of the client platform ({@link #setHostTickClock})
     */
    public @NotNull HostTickClock getHostTickClock() {
        return this.hostTickClock;
    }

    /**
     * Sets the host uptime clock of the client platform, which the host timing of the next replay startup reads. A session that is not given one
     * reads the monotonic clock of the process ({@link MonotonicHostTickClock}).
     *
     * @param hostTickClock the platform's host tick clock
     */
    public void setHostTickClock(@NotNull HostTickClock hostTickClock) {
        this.hostTickClock = hostTickClock;
    }

    /**
     * Sets the clock of the game's interface, which the interface tick, the stall stamp and the message lines of the next replay startup read
     * ({@link #stampInterfaceClock}). A session that is not given one reads the monotonic clock of the process.
     *
     * @param interfaceClock the clock of the client's frames in milliseconds
     */
    public void setInterfaceClock(@NotNull LongSupplier interfaceClock) {
        this.interfaceClock = interfaceClock;
    }

    /**
     * Sets the decoder of the sound files of the client platform (WAVE, Ogg Vorbis), which the sound playback of the next replay startup decodes
     * with. A session that is not given one decodes WAVE files only ({@link SoundDecoder#WAVE}).
     *
     * @param soundDecoder the platform's sound decoder
     */
    public void setSoundDecoder(@NotNull SoundDecoder soundDecoder) {
        this.soundDecoder = soundDecoder;
    }

    /**
     * Sets the profile section that the sound work of the session is measured in.
     *
     * @param soundSection the section, or {@code null} to measure nothing
     */
    public void setSoundSection(@Nullable ProfileSection soundSection) {
        this.soundSection = soundSection;

        if (this.soundPlayback != null) {
            this.soundPlayback.setSoundSection(soundSection);
        }
    }

    /**
     * Returns the engine game session of the started game, which the runtime's replay player drives: a replay session for replay playback and an
     * observer, a local or network session of the local player's command path otherwise.
     *
     * @return the game session, or {@code null} before a successful start
     */
    public @Nullable GameSession getGameSession() {
        return this.gameSession;
    }

    /**
     * @return the session's work scope, which closes with the session: the parent of the engine game session's scope and the scope of the live game's desync dumps
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the replay player of the started game, which runs its game loops, or {@code null} before a successful start
     */
    public @Nullable ReplayPlayer getReplayPlayer() {
        return this.runtime == null ? null : this.runtime.getPlayer();
    }

    /**
     * @return the pacer of the started game's replay player, or {@code null} before a successful start and for a session game ({@link #findSessionPacer()})
     */
    public @Nullable SimulationPacer getPacer() {
        ReplayPlayer player = this.getReplayPlayer();

        return player == null ? null : player.getPacer();
    }

    /**
     * @return the pacer of a session game's network game ({@link NetworkGame#getPacer()}), or {@code null} for any other game and before the network session exists
     */
    public @Nullable SimulationPacer findSessionPacer() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network == null ? null : network.findPacer();
    }

    /**
     * Finds the pacer that runs the game's frames: the pacer of a session game's network game once it exists ({@link #findSessionPacer()}), else
     * the pacer of the replay player ({@link #getPacer()}).
     *
     * @return the pacer that runs the game's frames, or {@code null} without one
     */
    public @Nullable SimulationPacer findActivePacer() {
        SimulationPacer sessionPacer = this.findSessionPacer();

        return sessionPacer == null ? this.getPacer() : sessionPacer;
    }

    /**
     * @return the network session of a session game once it exists, or {@code null} for any other game and before
     */
    public @Nullable NetworkSession findNetworkSession() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network == null ? null : network.findSession();
    }

    /**
     * @return the profile source of a live network game's turn stream ({@link LiveGame#findTransportProfileSource()}), or {@code null} without one
     */
    public @Nullable ProfileSource findTransportProfileSource() {
        return this.liveGame == null ? null : this.liveGame.findTransportProfileSource();
    }

    /**
     * Sets the client audio the session's sounds play on, from the next replay startup on. A session that is not given one plays no sound.
     *
     * @param audio the client audio, or {@code null} for none
     */
    public void setAudio(@Nullable ClientAudio audio) {
        this.audio = audio;
    }

    /**
     * Sets the displayed game screen size with which the next startup, also a replay restart ({@link #reset}), places the start
     * screen of a replay ({@link ReplayRuntime#setScreenSize}). A session that is not given one uses the default screen size.
     *
     * @param screenWidth  the game screen width in map pixels
     * @param screenHeight the game screen height in map pixels
     * @throws IllegalArgumentException if a screen dimension is not positive
     */
    public void setScreenSize(int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("The screen size {0} x {1} is not positive.", screenWidth, screenHeight);
        }

        this.screenWidth  = screenWidth;
        this.screenHeight = screenHeight;
    }

    /**
     * @return the race the game music starts with ({@link ReplayInitialization#findMusicRace}), or {@link ReplayInitialization#NO_MUSIC_RACE}
     */
    public int getMusicRace() {
        ReplayRuntime current = this.runtime;

        return current == null ? ReplayInitialization.NO_MUSIC_RACE : current.getInitialization().findMusicRace(this.state.getPlayerTable());
    }

    /**
     * Sets the test harness listener called in a live game with the frame whose turn is about to be exchanged, before the exchange; the listener
     * may queue local commands ({@link #submitLocalCommand}) into that turn.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setTurnListener(@Nullable LongConsumer listener) {
        this.turnListener = listener;
    }

    /**
     * Sets the client side that presents the output of the game's ticks ({@link ReplayRuntime#setPresentationSink}): the output of each tick
     * that runs after this call is an effect of the tick that plays at the session's play step after it ({@link #followLoop}), also after a replay
     * restart. The startup phases and the loops that ran before are not presented; the loops of a seek are not presented either
     * ({@link TickEffects#setPresenting}).
     *
     * @param presentationSink the client side
     * @throws IllegalStateException if a presentation sink is already set
     */
    public void setPresentationSink(@NotNull PresentationSink presentationSink) {
        if (this.presentationSink != null) {
            throw Exceptions.newIllegalStateException("The presentation sink is set once.");
        }

        this.presentationSink = presentationSink;

        if (this.runtime != null) {
            this.runtime.setPresentationSink(presentationSink);
        }
    }

    /**
     * Sets the cursor modes of the local interface, which the client owns: the game's interface link reaches them through its own path
     * ({@link InterfaceLink#setLocalInterfaceMode}), and a seek back of the session ends them ({@link #requestSeek}).
     *
     * @param localInterfaceMode the cursor modes, or {@code null} for {@link LocalInterfaceMode#NONE}
     */
    public void setLocalInterfaceMode(@Nullable LocalInterfaceMode localInterfaceMode) {
        this.localInterfaceMode = localInterfaceMode != null ? localInterfaceMode : LocalInterfaceMode.NONE;

        this.state.getInterfaceLink().setLocalInterfaceMode(localInterfaceMode);
    }

    /**
     * Sets the listener that hears the changes of the game that the presentation sink did not present: every restore of the game, after the
     * session dropped what it derived from the game loops after the restored tick ({@link #onRestore}), such as a seek back, and the end of a
     * seek, whose game loops are not presented ({@link #followSeekEnd}).
     *
     * @param resyncListener the listener, or {@code null} for none
     */
    public void setResyncListener(@Nullable Runnable resyncListener) {
        this.resyncListener = resyncListener;
    }

    /**
     * @return the live game, or {@code null} for replay playback
     */
    public @Nullable LiveGame getLiveGame() {
        return this.liveGame;
    }

    /**
     * @return the live game of this session
     * @throws IllegalStateException if this session plays a replay
     */
    private @NotNull LiveGame requireLiveGame() {
        if (this.liveGame == null) {
            throw Exceptions.newIllegalStateException("This session plays a replay, not a live game.");
        }

        return this.liveGame;
    }

    /**
     * @return the runtime of the started session
     * @throws IllegalStateException if the session has not started
     */
    private @NotNull ReplayRuntime requireRuntime() {
        ReplayRuntime current = this.runtime;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The session has not started.");
        }

        return current;
    }

    /**
     * Sets the watchdog that watches this session's frames ({@link SimulationWatchdog#begin}, {@link SimulationWatchdog#end}).
     *
     * @param watchdog the watchdog, or {@code null} to watch no frame
     */
    void setSimulationWatchdog(@Nullable SimulationWatchdog watchdog) {
        this.watchdog = watchdog;
    }

    /**
     * @return {@code true} if this session plays a live game, {@code false} otherwise
     */
    public boolean isLive() {
        return this.liveGame != null;
    }

    /**
     * @return {@code true} if this session plays a live game whose replay is recorded ({@link Game#isReplayAllowed()}), {@code false} otherwise
     */
    public boolean isReplayRecorded() {
        return this.liveGame != null && this.state.isReplayAllowed();
    }

    /**
     * @return {@code true} if this session runs a live network game, {@code false} otherwise
     */
    public boolean isNetworkGame() {
        return this.liveGame != null && this.liveGame.isNetworkGame();
    }

    /**
     * @return {@code true} if the local player of the live game is an observer ({@link LiveGame#isLocalObserver()}), {@code false} otherwise
     */
    public boolean isLocalObserver() {
        return this.liveGame != null && this.liveGame.isLocalObserver();
    }

    /**
     * @return {@code true} if the last step awaited a network player's turn without running a frame, {@code false} otherwise
     */
    public boolean isWaitingForTurns() {
        return this.waitingForTurns;
    }

    /**
     * @return the local human's player slot (owner and start slot)
     * @throws IllegalStateException if this session has no live game
     */
    public int getLocalPlayer() {
        return this.requireLiveGame().getLocalPlayer();
    }

    /**
     * @return {@code true} if a human other than the local player participates, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean hasOtherHuman() {
        return this.requireLiveGame().hasOtherHuman();
    }

    /**
     * @return the current game seed
     */
    public int getGameSeed() {
        return this.state.getGameContext().getGameSeed();
    }

    /**
     * @return the current live game speed from {@code 0} through {@code 6} ({@link ReplayFrameRunner#getLiveSpeed()})
     * @throws IllegalStateException if this session has no live game
     */
    public int getGameSpeed() {
        this.requireLiveGame();

        return this.state.requireReplayFrameRunner().getLiveSpeed();
    }

    /**
     * @return the outcome screen shown to the local player: {@code 0} running, {@code 2} defeat, {@code 3} victory or draw
     * @throws IllegalStateException if this session has no live game
     */
    public int getLiveOutcome() {
        return this.requireLiveGame().getLocalOutcome();
    }

    /**
     * @return the running game's trigger local player, or {@code -1} before startup
     */
    public int getTriggerLocalPlayer() {
        return this.state.getTriggerContext() == null ? -1 : this.state.getTriggerContext().getLocalPlayer();
    }

    /**
     * Returns the colour a player is shown in under the client's player colour mode ({@link PlayerColorUtils#getShownColor}).
     *
     * @param player the player slot
     * @return the packed {@code 0xRRGGBBAA} colour, or {@code 0} before the first startup or without player colour rows
     */
    public int getShownColor(int player) {
        IntUnaryOperator colors = this.tilesetColors;

        return colors == null ? 0 : getShownColor(this.state, colors, this.playerColorMode.getMode(), player);
    }

    /**
     * Copies the unit colour rows the player slots are shown with under the client's player colour mode ({@link PlayerColorUtils#copyShownRows}).
     *
     * @param destination the array receiving the eight palette indices of every player slot, left unchanged without player colour rows
     * @throws IOException if the {@code tunit.pcx} rows cannot be read
     */
    public void copyShownRows(byte @NotNull [] destination) throws IOException {
        PlayerTable players = this.state.getPlayerTable();
        PlayerColorRows rows = players.getPlayerColorRows();

        if (rows == null) {
            return;
        }

        UnitCreationContext creation = this.state.getUnitSystem().getUnitCreationContext();
        int localPlayer = creation != null ? creation.getLocalPlayer() : -1;

        PlayerColorUtils.copyShownRows(players, rows, this.gameData.getPlayerColorTables(),
                                       this.playerColorMode.getMode(), this.state.getLocalVision().isReplayOrObserver(), localPlayer,
                                       destination);
    }

    /**
     * @return {@code true} if a trigger phase gate pauses frame advancement, {@code false} otherwise
     */
    public boolean isGamePaused() {
        return this.state.getTriggerContext() != null && this.state.getTriggerContext().getPhaseGate() != 0;
    }

    /**
     * @return {@code true} if triggers are enabled while the phase gate is held, {@code false} otherwise
     */
    public boolean isTriggerPaused() {
        return this.state.getTriggerContext() != null && this.state.getTriggerContext().getTriggersEnabledWhileGated() != 0;
    }

    /**
     * @return the session's interface game flags; recorded replay flags are not applied
     */
    public int getGameFlags() {
        return this.gameFlags;
    }

    /**
     * Sets the game flags of a network game (the host's, which its advertisement carries), which its live game takes before its session
     * starts ({@link LiveGame#setGameFlags}).
     *
     * @param gameFlags the flags
     */
    public void setGameFlags(int gameFlags) {
        this.gameFlags = gameFlags;

        if (this.liveGame != null) {
            this.liveGame.setGameFlags(gameFlags);
        }
    }

    /**
     * @return the waiting-for-players countdown in seconds, or {@code -1} when not waiting
     */
    public int getNetworkWaitCountdown() {
        return this.liveGame == null ? -1 : this.liveGame.getWaitCountdown();
    }

    /**
     * @return {@code true} if the waiting dialog's Drop Players may drop a player ({@link LiveGame#canDropWaitingPlayers}), {@code false} otherwise
     */
    public boolean canDropNetworkWaitingPlayers() {
        return this.liveGame != null && this.liveGame.canDropWaitingPlayers();
    }

    /**
     * Lists the players the waiting-for-players dialog shows; the shuffle reseeds and advances the game's C runtime generator.
     *
     * @return the players whose turns are overdue, with their connection states ({@link LiveGame#getWaitingPlayers})
     */
    public @NotNull List<@NotNull WaitingPlayer> getNetworkWaitingPlayers() {
        return this.liveGame == null ? List.of() : this.liveGame.getWaitingPlayers(this.state.getRuntimeRandom());
    }


    /**
     * Lists the players of the active-player walk ({@link ScrTriggerContext#getActivePlayers}) for the alliance and messaging dialogs: in a team
     * network game the force leaders in force order, otherwise slots {@code 0}-{@code 7}, either way without players out of the game.
     *
     * @return the active player slots in walk order, empty before the game's triggers exist
     */
    public int @NotNull [] getActivePlayers() {
        ScrTriggerContext triggers = this.state.getTriggerContext();

        return triggers == null ? new int[0] : triggers.getActivePlayers();
    }

    /**
     * @param slot a slot
     * @return the player record's type
     */
    public int getPlayerType(int slot) {
        return this.state.getPlayerTable().requirePlayer(slot).getType();
    }

    /**
     * @param slot a slot
     * @return the player record's force
     */
    public int getPlayerForce(int slot) {
        return this.state.getPlayerTable().requirePlayer(slot).getTeam();
    }

    /**
     * @param slot a slot
     * @return the player's name
     */
    public @NotNull String getPlayerName(int slot) {
        List<String> names = this.replay.getPlayerNames();

        return slot >= 0 && slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < names.size() ? names.get(slot) : "";
    }

    /**
     * @return {@code true} if a network game has its template teams option set, {@code false} otherwise
     */
    public boolean isTeamGame() {
        LiveGame game = this.liveGame;

        return game != null && game.isNetworkGame() && game.getSetup().getTemplateOptions()[GameTemplate.TEAMS] != 0;
    }

    /**
     * @return {@code true} if the allies option is enabled and the tournament option is clear, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean areAlliancesAllowed() {
        int[] options = this.requireLiveGame().getSetup().getTemplateOptions();

        return PlayerRelations.areAlliancesAllowed(options[GameTemplate.ALLIES], options[GameTemplate.TOURNAMENT]);
    }

    /**
     * @return the local player's alliance values for every player slot
     * @throws IllegalStateException if this session has no live game
     */
    public int @NotNull [] getLocalAlliances() {
        int local = this.requireLiveGame().getLocalPlayer();
        int[] alliances = new int[PlayerTable.PLAYER_SLOTS];

        for (int player = 0; player < alliances.length; player++) {
            alliances[player] = this.state.getPlayerTable().requirePlayerRelations().getAlliance(local, player);
        }

        return alliances;
    }

    /**
     * @return the local player's unsigned 16-bit shared vision mask
     * @throws IllegalStateException if this session has no live game
     */
    public int getLocalSharedVision() {
        return this.state.getPlayerTable().requirePlayerRelations().getSharedVision(this.requireLiveGame().getLocalPlayer()) & SHARED_VISION_MASK;
    }

    /**
     * @return the current chat recipient slot, force or special recipient value
     */
    public int getChatRecipient() {
        return this.chatRecipient;
    }

    /**
     * Sets the chat recipient slot, force or special recipient value.
     *
     * @param recipient the recipient: a slot {@code 0} through {@code 7} (a force in a team game), all {@code 8}, allies {@code 9}
     */
    public void setChatRecipient(int recipient) {
        this.chatRecipient = recipient;
    }

    /**
     * @return the formatted label of the chosen recipient
     */
    public @NotNull String getChatLabel() {
        return this.chatLabel;
    }

    /**
     * Builds the chat mode's unsigned 16-bit recipient mask. In a team game the recipients are forces, which expand to their human members;
     * bit {@code 15} selects observers.
     *
     * @param mode the chat mode
     * @return the mask
     * @throws IllegalStateException if this session has no live game
     */
    public int getRecipientMask(int mode) {
        LiveGame game = this.requireLiveGame();
        int local = game.getLocalPlayer();
        boolean team = game.getSetup().getTemplateOptions()[GameTemplate.TEAMS] != 0;
        int mask = 0;

        switch (mode) {
            case ChatPrompt.MODE_ALL -> mask = CHAT_ALL_RECIPIENTS_MASK;
            case ChatPrompt.MODE_OBSERVERS -> mask = CHAT_OBSERVER_RECIPIENT_MASK;
            case ChatPrompt.MODE_ALLIES -> {
                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    if (this.state.getPlayerTable().requirePlayerRelations().getAlliance(local, slot) == 0) {
                        continue;
                    }

                    if (team) {
                        mask |= this.getForceMask(this.state.getPlayerTable().requirePlayer(slot).getTeam());
                    } else {
                        mask |= 1 << (this.state.getPlayerTable().requirePlayer(slot).getId() & CHAT_PLAYER_ID_MASK);
                    }
                }
            }
            case ChatPrompt.MODE_RECIPIENT -> {
                if (team) {
                    mask = this.getForceMask(this.state.getPlayerTable().requirePlayer(local).getTeam()) | this.getForceMask(this.chatRecipient);
                } else {
                    mask = 1 << (this.state.getPlayerTable().requirePlayer(local).getId() & CHAT_PLAYER_ID_MASK);

                    if (this.chatRecipient < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                        mask |= 1 << (this.state.getPlayerTable().requirePlayer(this.chatRecipient).getId() & CHAT_PLAYER_ID_MASK);
                    }
                }
            }
            default -> {
            }
        }

        return mask & CHAT_ALL_RECIPIENTS_MASK;
    }

    /**
     * Builds the chat recipient mask of the human players belonging to a force.
     *
     * @param force the force
     * @return the recipient bits of the force's human players
     */
    private int getForceMask(int force) {
        int mask = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player player = this.state.getPlayerTable().requirePlayer(slot);

            if (player.getType() == MeleeGameSetup.TYPE_HUMAN && player.getTeam() == force) {
                mask |= 1 << (player.getId() & CHAT_PLAYER_ID_MASK);
            }
        }

        return mask;
    }

    /**
     * @return {@code true} if a network Top vs Bottom game or a network game with more than one known player runs, {@code false} otherwise
     */
    public boolean hasMultiplayerMinimapButtons() {
        ScrGameChat chat = this.gameChat;
        LiveGame game = this.liveGame;

        if (chat == null || game == null || !game.isNetworkGame()) {
            return false;
        }

        if (game.getSetup().getGameType() == GameTemplate.TYPE_TOP_VS_BOTTOM) {
            return true;
        }

        return chat.getPlayerCount() > 1;
    }


    /**
     * @return {@code true} if this session started from a saved game ({@link #startSavedGame}), {@code false} otherwise
     */
    public boolean isSavedGame() {
        return this.savedGame;
    }

    /**
     * @return the folder this game's saved games are written into and listed from, or {@code null} without one
     */
    public @Nullable Path getSaveDirectory() {
        return this.saveDirectory;
    }

    /**
     * Sets the folder this game's saved games are written into and listed from.
     *
     * @param saveDirectory the folder, or {@code null} without one (Save Game and Load Game are then unavailable)
     */
    public void setSaveDirectory(@Nullable Path saveDirectory) {
        this.saveDirectory = saveDirectory == null ? null : saveDirectory.toAbsolutePath().normalize();
    }

    /**
     * @return the expansion and network variant of this game's saved files
     * @throws IllegalStateException if this session has no live game
     */
    public @NotNull SaveGameKind getSaveGameKind() {
        LiveGame game = this.requireLiveGame();

        return SaveGameKind.of(game.getSetup().isExpansion(), game.isNetworkGame());
    }

    /**
     * Checks whether a live game with a save folder and no extended SetDeaths mode may show Save Game. The local player must be first, and the
     * game's simulation plugins must allow a save ({@link Game#isSaveAllowed()}).
     *
     * @return {@code true} if Save Game is shown, {@code false} otherwise
     */
    public boolean isSaveGameShown() {
        LiveGame game = this.liveGame;

        if (game == null || this.saveDirectory == null || !game.isLocalPlayerFirst() || !this.state.isSaveAllowed()) {
            return false;
        }

        ScrTriggerContext triggers = this.state.getTriggerContext();

        return triggers == null || (triggers.getExtendedDeathsMode() & ScrTriggerContext.EXTENDED_SET_DEATHS_MODE) == 0;
    }

    /**
     * Checks save availability, tournament restrictions and the interval since the last network save.
     *
     * @param hostTick the host clock in milliseconds
     * @return {@code true} if the save dialog opens, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean canOpenSaveDialog(long hostTick) {
        if (!this.isSaveGameShown()) {
            return false;
        }

        LiveGame game = this.requireLiveGame();

        if (game.getSetup().getTemplate().getOption(GameTemplate.TOURNAMENT) != 0) {
            return false;
        }

        return !game.isNetworkGame() || this.lastSaveTick == NO_SAVE_TICK || hostTick > this.lastSaveTick + MULTIPLAYER_SAVE_INTERVAL_MILLISECONDS;
    }

    /**
     * Checks for a live single-player game with a save folder.
     *
     * @return {@code true} if the load dialog opens, {@code false} otherwise
     */
    public boolean canOpenLoadDialog() {
        return this.liveGame != null && !this.liveGame.isNetworkGame() && this.saveDirectory != null;
    }

    /**
     * Returns the characters a saved game name must not hold: the {@link FileNameUtils#BAD_CHARACTERS_KEY} network text of the client's locale,
     * or {@link FileNameUtils#BAD_CHARACTERS} without text tables.
     *
     * @return the characters
     */
    private @NotNull String getBadFileCharacters() {
        TextTables tables = this.textTables;

        return tables == null ? FileNameUtils.BAD_CHARACTERS : tables.getNetwork().get(FileNameUtils.BAD_CHARACTERS_KEY);
    }

    /**
     * Checks the name bytes of a Save Game or Load Game command as the name of a saved game file.
     *
     * @param name the name bytes without terminator: the file name without extension
     * @return {@code true} if the name is a valid nonempty saved game file name ({@link FileNameUtils#isValidFileName}), {@code false} otherwise
     */
    private boolean isValidSavedGameName(byte @NotNull [] name) {
        return name.length != 0 && FileNameUtils.isValidFileName(name, ReplayFile.SAVED_GAME_NAME_SIZE, this.getBadFileCharacters());
    }


    /**
     * Starts the common replay runtime with the measured host timing ({@link HostTiming}).
     * Retains startup failures for inspection without publishing an executable world.
     *
     * @throws IllegalStateException if the session is closed or startup was already requested
     */
    public void startReplay() {
        this.startReplay(null);
    }

    /**
     * Stamps the started game's interface clock at the time of the interface clock ({@link #setInterfaceClock}): the interface tick starts
     * there, and the stall stamp lies two minutes before it. The start stamps them; a client whose clock stood still during the start stamps
     * them again on its next client frame.
     */
    public void stampInterfaceClock() {
        this.stampInterfaceClock(this.state);
    }

    /**
     * Stamps a game's interface clock at the time of the interface clock ({@link #stampInterfaceClock()}).
     *
     * @param game the game
     */
    private void stampInterfaceClock(@NotNull Game game) {
        LocalInterfaceState localInterface = game.getInterfaceLink().getLocalInterface();
        int now = (int) this.interfaceClock.getAsLong();

        localInterface.startInterfaceTick(now);
        localInterface.setStallStamp(now - STALL_STAMP_OFFSET_MILLISECONDS);
    }

    /**
     * Starts the common replay runtime with the measured host timing; a restart applies the viewer's choice of the vision before it to the new
     * world before it runs ({@link LocalVision#keepViewerChoice}). Retains startup failures for inspection without publishing an executable
     * world. The replay player of replay playback seeks back through the snapshots of its timeline ({@link #requestSeek}), or by a restart for a
     * game that cannot snapshot; a live game's plays forward only.
     *
     * @param previousVision the vision of the replay before a restart, or {@code null} for a first start
     * @throws IllegalStateException if the session is closed or startup was already requested
     */
    private void startReplay(@Nullable LocalVision previousVision) {
        if (this.closed || this.playbackRequested) {
            throw Exceptions.newIllegalStateException("Replay startup is unavailable for this session.");
        }

        this.playbackRequested = true;
        this.selectedPlacement = null;

        try {
            this.hostTiming = HostTiming.create(this.hostTickClock);

            // One set of sound channels per session; a restart reuses it.
            if (this.soundPlayback == null) {
                this.soundPlayback = new ClientSoundPlayback(this.soundDecoder, this.soundFiles, this.audio);
                this.soundPlayback.setSoundSection(this.soundSection);
            }

            this.soundPlayback.setEnabled(this.soundEffectsEnabled);

            this.runtime = this.createRuntime();

            this.useGame(this.runtime.getGame());
            this.prepareRuntime(this.runtime, this.hostTiming, previousVision);

            PaletteAnimation displayPalette = this.createDisplayPalette();
            ScrSoundPlayer soundPlayer = this.listenToSounds(this.runtime);

            this.runtime.setSeekBack(this.liveGame == null);
            this.runtime.start(this.hostTiming.readElapsedTicks());

            this.displayPalette = displayPalette;

            SaveGameFile saved = this.restoredGame;

            if (saved != null && this.liveGame != null && this.runtime.getFailure() == null) {
                this.restoredGame = null;
                SaveGameUtils.read(saved, new SaveGameContext(this.runtime, this.liveGame));
            }

            if (this.liveGame != null && this.runtime.getSession() != null) {
                this.liveGame.attachReplaySession(this.runtime.getSession());
            }

            ReplayPlayer player = this.runtime.getPlayer();
            CommandRegistry<ScrCommandType<?>> commandTypes = this.runtime.getCommandTypes();
            SessionNetwork<?> network = this.sessionNetwork;

            if (player != null && commandTypes != null) {
                this.followGame(player.getSimulation(), commandTypes, soundPlayer);
            }

            if (network != null && this.liveGame != null && commandTypes != null && this.runtime.getFailure() == null) {
                this.gameChat = network.take(this.runtime, this.liveGame);
                this.followGame(this.runtime.getSimulation(), commandTypes, soundPlayer);
            }

            this.configureViewerSpeed(this.runtime);

            if (this.presentationSink != null) {
                this.runtime.setPresentationSink(this.presentationSink);
            }

            if (this.runtime.getFailure() != null) {
                this.playbackFailure = "Startup " + this.runtime.getPhase() + ": " + this.runtime.getFailure().getMessage();
                this.failureBoundary = describeBoundary(this.runtime.getFailure());
            }
        } catch (IOException | RuntimeException exception) {
            this.playbackFailure = "Startup " + (this.runtime == null ? CONSTRUCTION_PHASE : this.runtime.getPhase()) + ": " + exception.getMessage();
            this.failureBoundary = describeBoundary(exception);
        }

        this.refreshPendingCommand();
    }

    /**
     * Creates the runtime of a new game of the session: a replay's or a live game's.
     *
     * @return the created runtime, neither set up nor started
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private @NotNull ReplayRuntime createRuntime() throws IOException {
        LiveGame live = this.liveGame;

        if (live == null) {
            return new ReplayRuntime(this.replay,
                                     this.mapFile,
                                     this.gameData,
                                     this.musicRotation,
                                     this.camera.getViewportWidth(), this.camera.getViewportHeight(),
                                     INSTRUCTION_LIMIT);
        }

        return ReplayRuntime.createLiveGame(this.replay,
                                            this.mapFile,
                                            this.gameData,
                                            live.getLocalPlayer(),
                                            live.getLocalSlot(),
                                            live.isNetworkGame(),
                                            live.getTeamSlotRaces(),
                                            this.musicRotation,
                                            this.camera.getViewportWidth(), this.camera.getViewportHeight(),
                                            INSTRUCTION_LIMIT);
    }

    /**
     * Sets up a created runtime for its start: the screen size of its start screen, its host timing, the replay viewer's local player, the
     * session's code constants, the viewer's choice of the vision before a restart ({@link LocalVision#keepViewerChoice}), the message lines,
     * the source file, a live game's session, the interface clock stamp, the local interface, the HUD's display panels ({@link ScrDisplayPanels})
     * and the replay viewer's playback.
     *
     * @param created        the created runtime
     * @param timing         the host timing of the runtime's game
     * @param previousVision the vision of the replay before a restart, or {@code null} for a first start
     * @throws IOException if the terrain palette or the source file cannot be read
     */
    private void prepareRuntime(@NotNull ReplayRuntime created, @NotNull HostTiming timing, @Nullable LocalVision previousVision) throws IOException {
        Game game = created.getGame();

        created.setScreenSize(this.screenWidth, this.screenHeight);
        created.setHostTickSource(timing);
        created.getInitialization().setPreviousCheatFlags(this.previousCheatFlags);

        if (this.liveGame == null && this.interactiveReplay) {
            created.useNativeReplayLocalPlayer();
        }

        this.attachCodeConstants(game);

        if (previousVision != null) {
            game.getLocalVision().keepViewerChoice(previousVision.isRevealed(), previousVision.getHiddenPlayers());
        }

        // The message lines are written from the first trigger pass on, before any console exists: the localized
        // texts, the host clock, the subtitle option and the local layout are session inputs.
        MessageLines messageLines = game.getInterfaceLink().getMessageLines();

        messageLines.setHostClock(() -> (int) this.interfaceClock.getAsLong());
        messageLines.setSubtitles(this.gameSubtitles);

        if (this.messageLayout != null) {
            messageLines.setLayout(this.messageLayout);
        }

        if (this.textTables != null) {
            this.textTables.install(messageLines);
        }

        Palette palette = this.getResources().load(ResourceTypes.PALETTE, ScrResourceKeys.ofTilesetPalette(this.mapFile.getTileset()));
        // The palette's colours are 0xAARRGGBB; the chat and the scene take them as 0xRRGGBBAA.
        IntUnaryOperator tilesetColors = index -> {
            int rgba = palette.getColor(index) << Byte.SIZE | Byte.toUnsignedInt(OverlayPass.OPAQUE_ALPHA);
            ScrTriggerContext context = game.getTriggerContext();
            return context == null ? rgba : context.getColorWait().rgba(index, rgba);
        };

        this.tilesetColors = tilesetColors;

        messageLines.setNameColors(slot -> getShownColor(game, tilesetColors, this.playerColorMode.getMode(), slot));
        messageLines.setTeamForceNames(slot -> this.isTeamGame()
                                               ? this.getForceDisplayName(game.getPlayerTable().requirePlayer(slot).getTeam())
                                               : null);

        // The game loads from the replay file or the map file; a network setup comes from the lobby without a path, and its
        // session keeps the local copy of the map.
        Path sourcePath = this.liveGame == null ? this.replayPath
                                                : this.liveGame.getSetup().getMapPath() != null
                                                  ? this.liveGame.getSetup().getMapPath()
                                                  : this.mapArchive;

        if (sourcePath != null) {
            created.setSourceFile(GameSourceFile.read(sourcePath));
        }

        if (this.sessionNetwork != null) {
            created.setSimulationDriver(this.sessionNetwork);
        }

        if (this.liveGame != null) {
            this.liveGame.startSession(game, created.getFrameTiming());
        }

        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            ClientCamera view = this.camera;

            this.liveGame.setSyncSource(game, () -> Math.max(0, (int) view.getY() / TerrainTileset.TILE_SIZE));
        }

        this.stampInterfaceClock(game);

        LocalInterfaceState localInterface = game.getInterfaceLink().getLocalInterface();

        resetSelectionPanels(localInterface);
        localInterface.setChatLabel(new byte[LocalInterfaceState.CHAT_LABEL_SIZE]);

        // The HUD's native display panels follow the refreshes the game requests from its start on.
        game.getInterfaceLink().setDisplayRefreshListener(new ScrDisplayPanels(this.getResources()));

        created.setPlaybackControl(this.playbackControl);
    }

    /**
     * Adds the engine sound listener ({@link SoundEffectListener}) to the simulation of a runtime before the start, which also hears the startup
     * phases. The listener submits the sounds of the runtime's game to the tick effect journal of the simulation; they play through a sound
     * player of the session at the session's play steps, the sounds of the startup phases at the first, before the sounds of the first loop, also
     * when the first loop's frame step is without sound ({@link #stepFrame(boolean)}). The sound player places the sounds with the session's
     * view and presentation of the runtime's game.
     *
     * @param created the created runtime, not started, whose game the session shows
     * @return the sound player of the added listener
     * @throws IllegalStateException if the session has no sound playback
     */
    private @NotNull ScrSoundPlayer listenToSounds(@NotNull ReplayRuntime created) {
        ClientSoundPlayback sounds = this.soundPlayback;

        if (sounds == null) {
            throw Exceptions.newIllegalStateException("The session's sound playback is created at the replay's start.");
        }

        Simulation simulation = created.getSimulation();
        ScrSoundPlayer soundPlayer = new ScrSoundPlayer(sounds, this.view, this.presentation, this.camera);

        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), soundPlayer));

        return soundPlayer;
    }

    /**
     * Follows the game of the runtime's simulation: the engine game session over the simulation ({@link #createGameSession}), the tick effect
     * journal of the simulation with the player of the sounds the sound listener submits to it ({@link #listenToSounds}), and the session's own
     * tick listener ({@link #onTick}, {@link #onRestore}).
     *
     * @param simulation   the simulation of the runtime's game: its replay player's, or the one the network session runs
     * @param commandTypes the native command types of the runtime's command dispatcher
     * @param soundPlayer  the player of the sounds of the simulation's game, whose listener was added before the game's start
     */
    private void followGame(@NotNull Simulation simulation, @NotNull CommandRegistry<ScrCommandType<?>> commandTypes,
                            @NotNull ScrSoundPlayer soundPlayer) {
        this.closeGameSession();

        this.gameSession = this.createGameSession(new FrameDriver(simulation), commandTypes);
        this.tickEffects = simulation.getEffects();
        this.soundPlayer = soundPlayer;

        simulation.addTickListener(new LoopFollower());
    }

    /**
     * Creates the engine game session of the started game through the engine {@link SessionFactory}, over the driver of the runtime's replay
     * player, which runs the game loops of the replay session as the simulation's ticks. Replay playback and an observer's game, which have no
     * engine player of their own, are replay sessions; a player's live game is a local or network session of its own command path, the local
     * player's commands queued into the outgoing turn ({@link LocalCommandSink}), which the native turns bring back to the replay session. A network
     * session tells no engine status: the native waiting dialog reads the live game. The session keeps the native command types of the runtime's
     * command dispatcher as the game's command types.
     *
     * @param driver       the driver of the runtime's simulation
     * @param commandTypes the native command types of the runtime's command dispatcher
     * @return the created {@link GameSession} instance
     */
    private @NotNull GameSession createGameSession(@NotNull FrameDriver driver, @NotNull CommandRegistry<ScrCommandType<?>> commandTypes) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.state.getEngineGame();
        LiveGame live = this.liveGame;

        if (live == null || live.isLocalObserver()) {
            return SessionFactory.createReplay(this.work, driver, commandTypes);
        }

        org.fogofwarlabs.sc4j.engine.player.Player localPlayer = engineGame.getPlayer(live.getLocalPlayer());
        CommandSink local = new LocalCommandSink(live, localPlayer);

        if (live.isNetworkGame()) {
            return SessionFactory.createNetwork(this.work, driver, commandTypes, localPlayer, local, null);
        }

        return SessionFactory.createLocal(this.work, driver, commandTypes, localPlayer, local);
    }

    /**
     * Resolves the session locale once ({@link GameLocaleUtils#select}) and applies it to speech.
     *
     * @param requested     the requested locale, or {@code null} for the installed locale
     * @param gameDirectory the game installation directory
     */
    private void applyLocale(@Nullable String requested, @NotNull Path gameDirectory) {
        // The game data read the executable once; each new game state copies the parsed constants.
        this.codeConstants = this.gameData.getCodeConstants();

        if (!this.codeConstants.isKnown()) {
            LOGGER.warning("NATIVE CODE CONSTANTS unknown: " +
                           gameDirectory.resolve(GameData.EXECUTABLE_DIRECTORY).resolve(GameData.EXECUTABLE_FILE_NAME));
        }

        this.attachCodeConstants(this.state);

        this.locale       = this.installation.getResources().selectLocale(requested, gameDirectory);
        this.mapFilePaths = this.installation.getResources().createSoundPaths(this.locale, this.audioSet);
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), this.audioSet));
    }

    /**
     * Copies the session's parsed code constants into a game state. Unknown constants do not prevent startup.
     *
     * @param target the game state
     */
    private void attachCodeConstants(@NotNull Game target) {
        if (this.codeConstants != null) {
            target.getGameContext().getCodeConstants().copyFrom(this.codeConstants);
        }
    }

    /**
     * Creates the display palette of the session's map that the colour cycle cycles: the {@code .wpe} palette of the map's tileset
     * ({@link ScrResourceKeys#ofTilesetPalette}) from the resource provider, with the colour cycles of the tileset
     * ({@link PaletteAnimation#createForTileset}).
     *
     * @return the created {@link PaletteAnimation} instance, its colours packed {@code 0x00BBGGRR}
     * @throws IOException                   if the tileset's palette cannot be read
     * @throws UnsupportedOperationException if the tileset is not one of the eight native tilesets
     */
    private @NotNull PaletteAnimation createDisplayPalette() throws IOException {
        int tileset = this.mapFile.getTileset();
        Palette palette = this.getResources().load(ResourceTypes.PALETTE, ScrResourceKeys.ofTilesetPalette(tileset));
        int[] colors = new int[PaletteAnimation.COLOR_COUNT];

        // The palette's colours are 0xAARRGGBB; the display palette holds them as 0x00BBGGRR.
        for (int index = 0; index < colors.length; index++) {
            colors[index] = Integer.reverseBytes(palette.getColor(index)) >>> Byte.SIZE;
        }

        return PaletteAnimation.createForTileset(tileset, colors, 0);
    }

    private void refreshPendingCommand() {
        ReplaySession replaySession = this.runtime == null ? null : this.runtime.getSession();
        List<ReplayCommand> commands = this.replay.getCommands();
        ReplayCommand nextCommand;

        if (replaySession != null) {
            nextCommand = replaySession.getPendingCommand();
        } else {
            nextCommand = commands.isEmpty() ? null : commands.getFirst();
        }

        this.pendingCommandIssuer = nextCommand == null ? null : ReplayCommandIssuer.resolve(this.state, nextCommand.getPlayerId());

        if (nextCommand == this.pendingCommand) {
            return;
        }

        this.pendingCommand = nextCommand;

        ReplaySelectionCommand selection = null;
        ReplayTargetCommand target = null;
        String commandError = null;

        if (this.pendingCommand != null) {
            try {
                if (ReplaySelectionCommand.supports(this.pendingCommand.getTypeId())) {
                    selection = ReplaySelectionCommand.parse(this.pendingCommand);
                } else if (ReplayTargetCommand.supports(this.pendingCommand.getTypeId())) {
                    target = ReplayTargetCommand.parse(this.pendingCommand);
                }
            } catch (IOException exception) {
                commandError = exception.getMessage();
            }
        }

        this.pendingSelection    = selection;
        this.pendingTarget       = target;
        this.pendingCommandError = commandError;
    }


    /**
     * Selects the nearest unit center whose DAT bounds cover the pointer.
     * <p>
     * Bounds receive four screen pixels of inspection padding. This is a client selection policy, not the native selection,
     * visibility or ownership rules.
     *
     * @param horizontal the pointer position from the left viewport edge in screen pixels
     * @param vertical   the pointer position from the top viewport edge in screen pixels
     * @return the selected unit, or {@code null} if the viewport position does not hit a unit
     * @throws NullPointerException if the world was built without game data
     */
    public @Nullable ChkUnit selectAtScreen(float horizontal, float vertical) {
        this.selectedPlacement = null;

        if (this.closed || this.playbackRequested || !Float.isFinite(horizontal) || !Float.isFinite(vertical) ||
            horizontal < 0 || vertical < 0 || horizontal >= this.camera.getViewportWidth() || vertical >= this.camera.getViewportHeight()) {
            return null;
        }

        int worldHorizontal = this.camera.getMapPixelX(horizontal);
        int worldVertical = this.camera.getMapPixelY(vertical);
        float padding = INSPECTION_PADDING_PIXELS / this.camera.getZoom();
        float closestDistance = Float.POSITIVE_INFINITY;
        ScrUnitTypeView units = this.state.requireGameData().getUnitTypes();
        List<ChkUnit> currentUnits = this.getPlacements();

        for (int unitIndex = currentUnits.size() - 1; unitIndex >= 0; unitIndex--) {
            ChkUnit unit = currentUnits.get(unitIndex);
            int unitType = unit.getUnitId();

            if (unitType >= units.getCount()) {
                continue;
            }

            float relativeHorizontal = worldHorizontal - unit.getX();
            float relativeVertical = worldVertical - unit.getY();

            if (relativeHorizontal < -units.getDimensionLeft(unitType) - padding ||
                relativeHorizontal > units.getDimensionRight(unitType) + padding ||
                relativeVertical < -units.getDimensionUp(unitType) - padding ||
                relativeVertical > units.getDimensionDown(unitType) + padding) {
                continue;
            }

            float distance = relativeHorizontal * relativeHorizontal + relativeVertical * relativeVertical;

            if (distance < closestDistance) {
                closestDistance        = distance;
                this.selectedPlacement = unit;
            }
        }

        return this.selectedPlacement;
    }

    /**
     * Selects an exact CHK UNIT record for local inspection.
     * <p>
     * This index is not a game unit handle and never issues a gameplay command.
     * Unlike pointer hit testing, this also distinguishes units at the same position.
     *
     * @param unitIndex the zero-based index in the map input list
     * @return the selected unit
     * @throws IllegalStateException     if the session is closed
     * @throws IndexOutOfBoundsException if the index is outside the current unit list
     */
    public @NotNull ChkUnit selectPlacementForInspection(int unitIndex) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The session is closed.");
        }

        this.selectedPlacement = this.getPlacements().get(unitIndex);

        return this.selectedPlacement;
    }

    /**
     * Clears the client inspection selection without changing simulation state.
     */
    public void clearSelection() {
        this.selectedPlacement = null;
    }


    /**
     * Executes one replay frame with measured host ticks and retains the first failure.
     * Partial state remains visible, but cannot be retried as a completed frame.
     *
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    public boolean stepFrame() {
        return this.stepFrame(true);
    }

    /**
     * Executes one replay frame, optionally without its sounds, as when running unpaced: the next tick of the engine game session
     * ({@link GameSession#runTick()}). After the loop's tick the session follows the loop ({@link #followLoop}), where the loop's effects play,
     * its presentation through the presentation sink ({@link #setPresentationSink}). A stopped or finished game and a missing network player's
     * turn do not complete a frame ({@link #isWaitingForTurns()}). A step without sound first plays the effects queued before it, such as the
     * sounds of the startup phases ({@link #playQueuedEffects}); a failure of one runs no loop.
     *
     * @param audible whether the frame's sound events are played
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    public boolean stepFrame(boolean audible) {
        this.waitingForTurns = false;

        GameSession current = this.gameSession;

        if (current == null || !this.canStep()) {
            return false;
        }

        if (!audible && !this.playQueuedEffects()) {
            return false;
        }

        boolean completed;
        boolean followed;

        this.loopPending = false;
        this.setLoopsAudible(audible);

        try {
            completed = current.runTick();
            followed  = this.followLoop();
        } finally {
            this.refreshPendingCommand();
        }

        return followed && completed;
    }

    /**
     * Runs the game loops of the replay that some host time allows while the viewer's playback is paused, through the update of the replay
     * player ({@link ReplayRuntime#update}) at the pace of its pacer ({@link #getPacer()}): held paused ticks, each running the replay commands
     * of the current frame and the turn step, whose received turn runs the viewer's controls, without a frame. The session follows each loop
     * after its tick ({@link #followLoop}), before the gate is asked for the next one and after the update. The update stops at a loop the gate
     * refuses, when the playback resumes ({@link #setReplayPaused}, which the gate may call) and at the game's end. A finished replay runs paused
     * loops too; a stopped or ended replay, a replay whose playback is not paused and a live game run none.
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            asked before each loop: {@code true} if the loop may run, {@code false} if the update stops
     * @return the loops that ran
     */
    public int updatePausedReplay(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        ReplaySession replaySession = this.findReplaySession();

        if (this.closed || this.playbackFailure != null || replaySession == null || replaySession.isEnded() || !this.replayPaused) {
            return 0;
        }

        return this.updatePlayer(elapsedMilliseconds, tickGate);
    }

    /**
     * @return {@code true} if a seek of the replay runs ({@link #requestSeek}), {@code false} otherwise
     */
    public boolean isSeeking() {
        return this.runtime != null && this.runtime.isSeeking();
    }

    /**
     * Starts a seek of the replay to a frame, which {@link #updateSeek()} runs ({@link ReplayRuntime#requestSeek}): the game loops up to the frame
     * run without presentation and their sounds are discarded. A frame before the last completed frame first restores the game from the nearest
     * snapshot of the replay player's timeline, also at the replay's end, and the seek runs the replay's own frames from there, without the game
     * loops the playback ran paused. The restored game shows its captured vision and message lines, and the session drops what it derived from
     * the later loops: their queued effects. What the viewer chose carries over, as at a restart: the local selection is emptied after the
     * restore with no selection circle marked and the cursor modes end ({@link #clearLocalSelection}), the reveal and the players the vision
     * dialog unchecked stay ({@link LocalVision#keepViewerChoice}), and the playback goes on unpaused at the speed setting and factor it played
     * at. A new seek replaces the running one, and the end of a seek goes to the listener of the changes that were not presented
     * ({@link #followSeekEnd}). A seek back after a game loop that failed in the simulation's tick runner ({@link #canSeekBackPastFailure()})
     * restores a snapshot before the failed loop, which ends the failure, and the session drops the stopping reason. A seek forward of a session
     * that cannot step and any other seek after a failure start none; only a restart ({@link #reset()}) leaves such a failure. A failed restore is
     * retained as the stopping reason.
     * <p>
     * A replay whose game cannot snapshot ({@link ReplayRuntime#canSeekBack()}, a simulation plugin without a snapshot form) seeks back by a
     * restart instead ({@link #reset()}): the restarted replay keeps what the viewer chose as every restart does, and the seek runs forward from
     * the replay's start to the frame. A failed restart is retained as the stopping reason.
     *
     * @param frame the frame to reach
     */
    public void requestSeek(long frame) {
        ReplaySession replaySession = this.findReplaySession();
        ReplayRuntime current = this.runtime;

        if (this.closed || replaySession == null || current == null) {
            return;
        }

        boolean back = frame < replaySession.getLastCompletedFrame();

        if (this.playbackFailure != null && !(back && this.canSeekBackPastFailure())) {
            return;
        }

        if (!back && !this.canStep()) {
            return;
        }

        if (back && this.liveGame == null && !current.canSeekBack()) {
            this.seekFromRestart(frame);
            this.followSeekEnd();

            return;
        }

        LocalVision vision = this.state.getLocalVision();
        GameSpeed timing = current.getFrameTiming();
        boolean revealed = vision.isRevealed();
        int hiddenPlayers = vision.getHiddenPlayers();
        int speedSetting = timing.getSpeedIndex();
        int speedFactor = timing.getFactor();

        try {
            current.requestSeek(frame);
        } catch (IOException | RuntimeException exception) {
            this.retainStepFailure(exception);
            this.followSeekEnd();

            return;
        }

        // The restore before the failed game loop ended the runtime's failure.
        if (this.playbackFailure != null && current.getFailure() == null) {
            this.playbackFailure = null;
            this.failureBoundary = null;
        }

        if (back) {
            this.clearLocalSelection();
            vision.keepViewerChoice(revealed, hiddenPlayers);
            this.resumeAfterSeekBack(speedSetting, speedFactor);
        }

        this.followSeekEnd();
    }

    /**
     * Seeks back a replay whose game cannot snapshot ({@link ReplayRuntime#canSeekBack()}): restarts the replay ({@link #reset()}) and seeks
     * forward from its start to the frame.
     *
     * @param frame the frame to reach
     */
    private void seekFromRestart(long frame) {
        try {
            this.reset();
        } catch (IOException exception) {
            this.playbackFailure = "Seek restart: " + exception.getMessage();
            this.failureBoundary = describeBoundary(exception);

            return;
        }

        ReplayRuntime restarted = this.runtime;

        if (restarted == null || !this.canStep()) {
            return;
        }

        try {
            restarted.requestSeek(frame);
        } catch (IOException | RuntimeException exception) {
            this.retainStepFailure(exception);
        }
    }

    /**
     * Empties the local selection after a seek back restored the game, as a start leaves it, marks the selection circles again for the empty
     * selection ({@link SelectionImages#rebuildNodes}) and ends the cursor modes of the local interface.
     */
    private void clearLocalSelection() {
        LocalSelection selection = this.state.getInterfaceLink().getLocalSelection();

        for (int position = 0; position < LocalSelection.CAPACITY; position++) {
            selection.setSelectedPoolIndexRaw(position, LocalSelection.EMPTY_SLOT);
        }

        this.presentation.getSelectionImages().rebuildNodes();
        this.localInterfaceMode.leaveModes();
    }

    /**
     * Lets the playback go on unpaused after a seek back, as a restarted replay starts: the replay player runs, the restored game's timing
     * takes the playing mode, and the speed setting and factor the viewer played at come back. A viewer that holds the playback paused pauses
     * it again ({@link #setReplayPaused}).
     *
     * @param setting the speed setting the viewer played at
     * @param factor  the factor the viewer played at
     */
    private void resumeAfterSeekBack(int setting, int factor) {
        ReplayRuntime current = this.requireRuntime();
        ReplayPlayer player = current.getPlayer();
        GameSpeed timing = current.getFrameTiming();

        this.replayPaused = false;
        this.pausedMode   = PLAYING_TIMING_MODE;

        if (player != null) {
            player.setPaused(false);
        }

        if (timing.getMode() != PLAYING_TIMING_MODE) {
            timing.configure(timing.getSpeedIndex(), timing.getFactor(), PLAYING_TIMING_MODE);
        }

        this.restoreReplaySpeed(setting, factor);
    }

    /**
     * Runs the game loops of the seek ({@link #requestSeek}) for at most the replay player's seek budget, at least one loop
     * ({@link ReplayRuntime#update}). The session follows each loop after its tick ({@link #followLoop}); nothing presents the loops, the
     * replay player does not present their effects and their sounds are discarded. A failed loop ends the seek and is retained as the stopping
     * reason. The end of the seek goes to the listener of the changes that were not presented ({@link #followSeekEnd}).
     *
     * @return the loops that ran
     */
    public int updateSeek() {
        if (!this.isSeeking()) {
            return 0;
        }

        if (!this.canStep()) {
            this.cancelSeek();

            return 0;
        }

        int ran = this.updatePlayer(0, () -> true);

        if (this.playbackFailure != null) {
            this.cancelSeek();
        }

        return ran;
    }

    /**
     * Ends the seek of the replay where it is ({@link ReplayRuntime#cancelSeek()}); no later update runs its loops. The listener of the
     * changes that were not presented hears its end ({@link #followSeekEnd}); without a seek nothing changes.
     */
    public void cancelSeek() {
        if (this.runtime != null) {
            this.runtime.cancelSeek();
        }

        this.followSeekEnd();
    }

    /**
     * Notes whether a seek of the replay runs. When a seek that ran at the session's last look runs no more, the listener of the changes that
     * were not presented hears its end ({@link #setResyncListener}).
     */
    private void followSeekEnd() {
        boolean seeking = this.isSeeking();
        boolean ended = this.seekRunning && !seeking;

        this.seekRunning = seeking;

        if (ended && this.resyncListener != null) {
            this.resyncListener.run();
        }
    }

    /**
     * Updates the replay player of the runtime while it seeks or its playback is paused ({@link ReplayRuntime#update}), following each loop it
     * runs after the loop's tick: before the gate is asked for the next loop and after the update. Each loop the gate lets run is watched by the
     * watchdog until the next gate or the end of the update. A failure of a loop or of following one is retained as the stopping reason, and no
     * further loop runs.
     * <p>
     * The paused loops play their sounds. The loops of a seek play none: the replay player does not present them
     * ({@link ReplayPlayer#requestSeek}) and the tick effect journal neither queues nor plays their effects ({@link TickEffects#setPresenting}).
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            asked before each loop once the loop before it was followed
     * @return the loops that ran
     */
    private int updatePlayer(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        SimulationWatchdog loopWatchdog = this.watchdog;
        BooleanSupplier gate = () -> {
            if (loopWatchdog != null) {
                loopWatchdog.end();
            }

            this.followLoop();

            boolean runs = this.playbackFailure == null && tickGate.getAsBoolean();

            if (runs && loopWatchdog != null) {
                loopWatchdog.begin(this.state.getCurrentFrame());
            }

            return runs;
        };

        this.loopPending = false;
        this.setLoopsAudible(true);

        try {
            return this.requireRuntime().update(elapsedMilliseconds, gate);
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return 0;
        } finally {
            if (loopWatchdog != null) {
                loopWatchdog.end();
            }

            this.followLoop();
            this.followSeekEnd();
            this.refreshPendingCommand();
        }
    }

    /**
     * Sets whether the game loops that run next play their sounds ({@link ScrSoundPlayer#setAudible}), for loops the session presents: a frame
     * step without sound mutes the game's sound player and still presents its loop's other effects ({@link #setPresentationSink}). The
     * player mutes a sound when it plays; the step plays the effects queued before it first ({@link #playQueuedEffects}).
     *
     * @param audible whether the loops' sounds play
     */
    private void setLoopsAudible(boolean audible) {
        if (this.soundPlayer != null) {
            this.soundPlayer.setAudible(audible);
        }
    }

    /**
     * Plays the effects the tick effect journal queued before the next loop ({@link TickEffects#play()}), such as the sounds of the startup
     * phases, before a frame step without sound mutes the game's sound player ({@link #setLoopsAudible}); the step then mutes only the sounds
     * of its own loop. A failure of an effect is retained as the stopping reason.
     *
     * @return {@code true} if the queued effects played, {@code false} if one failed
     */
    private boolean playQueuedEffects() {
        TickEffects effects = this.tickEffects;

        if (effects == null) {
            return true;
        }

        try {
            effects.play();
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }

        return true;
    }

    /**
     * Runs the next game loop with a frame as the engine game session's tick ({@link FrameDriver}): a live game's loop runs once the players'
     * turns for its frame arrived, under the watchdog ({@link ReplayRuntime#runTick()}). A session game's loop runs through its network game once
     * the network session exists and the participants' inputs let it; until then it waits as for a turn. A failed loop is retained as the
     * stopping reason.
     *
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    private boolean runFrame() {
        try {
            SessionNetwork<?> network = this.sessionNetwork;

            if (this.liveGame != null && this.turnListener != null) {
                this.turnListener.accept(this.state.getCurrentFrame());
            }

            // Until the network session exists a session game waits, unless the local participant left: its live game then ends.
            if (network != null && !network.pollStart() && !network.isLeft()) {
                return this.waitForTurns();
            }

            if (this.liveGame != null && !this.liveGame.exchangeTurn(this.state.getCurrentFrame())) {
                // A session game's live game refuses a frame only after the local departure, which ended the game.
                if (network != null) {
                    return false;
                }

                return this.waitForTurns();
            }

            SimulationWatchdog frameWatchdog = this.watchdog;

            if (frameWatchdog != null) {
                frameWatchdog.begin(this.state.getCurrentFrame());
            }

            try {
                ReplayRuntime current = this.requireRuntime();

                if (current.runTick()) {
                    return true;
                }

                // A session game whose tick did not run and did not end waits for a participant's inputs.
                if (network != null && current.getGame().getEnd() == null) {
                    return this.waitForTurns();
                }

                return false;
            } finally {
                if (frameWatchdog != null) {
                    frameWatchdog.end();
                }
            }
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }
    }

    /**
     * Notes that the live game waits for a network player's turn ({@link #isWaitingForTurns()}).
     *
     * @return {@code false}: no frame completed
     */
    private boolean waitForTurns() {
        this.waitingForTurns = true;

        return false;
    }

    /**
     * Notes a game loop that the simulation ran, which the session follows after the loop's tick ({@link #followLoop}). The listener only reads
     * the game.
     *
     * @param game the engine game after the loop
     * @param tick the tick of the loop
     */
    private void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        this.loopPending = true;
    }

    /**
     * Drops what the session derived from the game loops after the tick a restore brought the game back to: the noted loop and the effects
     * queued for the next play step ({@link TickEffects#dropQueued}). The HUD shows the restored game: its selection panels start over, as at a
     * start, and the display panels refresh ({@link InterfaceLink#requestDisplayRefresh}). Then the listener of the changes that were not
     * presented hears the restore ({@link #setResyncListener}).
     */
    private void onRestore() {
        this.loopPending = false;

        TickEffects effects = this.tickEffects;

        if (effects != null) {
            effects.dropQueued();
        }

        InterfaceLink link = this.state.getInterfaceLink();

        resetSelectionPanels(link.getLocalInterface());
        link.requestDisplayRefresh();

        if (this.resyncListener != null) {
            this.resyncListener.run();
        }
    }

    /**
     * Follows the game loop that the simulation ran last ({@link #onTick}), after the loop's tick and outside it: the loop's effects play
     * ({@link TickEffects#play()}), its sounds when it was audible and its presentation through the presentation sink
     * ({@link #setPresentationSink}). A failure, also one of an effect, is retained as the stopping reason.
     *
     * @return {@code true} if the session followed a loop, {@code false} if no loop ran or following it failed
     */
    private boolean followLoop() {
        if (!this.loopPending) {
            return false;
        }

        this.loopPending = false;

        try {
            TickEffects effects = this.tickEffects;

            if (effects != null) {
                effects.play();
            }

            return true;
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }
    }

    /**
     * Retains the failure of a game loop step as the stopping reason, with the runtime phase, the last completed frame and the
     * state frame, and its boundary.
     *
     * @param exception the failure of the step
     */
    private void retainStepFailure(@NotNull Exception exception) {
        this.playbackFailure = "Blocked in " + this.requireRuntime().getPhase() + " after completed frame " + this.getLastCompletedFrame() +
                               ", state frame " + this.state.getCurrentFrame() + ": " + exception.getMessage();
        this.failureBoundary = describeBoundary(exception);
    }

    /**
     * Recreates the current inspection or replay startup state and clears selection while retaining the camera. A restarted replay keeps the speed
     * setting and factor its viewer played at.
     *
     * @throws IOException                   if the embedded map cannot be loaded
     * @throws IllegalStateException         if the session is closed
     * @throws UnsupportedOperationException if this session has a live game
     */
    public void reset() throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The session is closed.");
        }

        if (this.liveGame != null) {
            throw Exceptions.newUnsupportedOperationException("A live game cannot be restarted; start a new game instead.");
        }

        Game initialState = ReplayLoaderUtils.createReplayInspectionState(this.replay, this.mapFile, this.gameData);
        boolean restartPlayback = this.playbackRequested;
        LocalVision previousVision = this.state.getLocalVision();
        GameSpeed previousTiming = this.runtime == null ? null : this.runtime.getFrameTiming();

        // The restarted game keeps cheat flags of the game it replaces.
        this.previousCheatFlags = this.state.getCheatFlags();

        this.clearRestartState();
        this.closeGameSession();
        this.useGame(initialState);
        this.attachCodeConstants(initialState);

        this.runtime           = null;
        this.displayPalette    = null;
        this.tickEffects       = null;
        this.soundPlayer       = null;
        this.hostTiming        = null;
        this.playbackRequested = false;

        if (restartPlayback) {
            this.startReplay(previousVision);
        }

        if (previousTiming != null) {
            this.restoreReplaySpeed(previousTiming.getSpeedIndex(), previousTiming.getFactor());
        }

        this.refreshPendingCommand();
    }

    /**
     * Clears what the session keeps of the game before a restart: the replay pause, the failure and the selected placement.
     */
    private void clearRestartState() {
        this.replayPaused      = false;
        this.pausedMode        = PLAYING_TIMING_MODE;
        this.playbackFailure   = null;
        this.failureBoundary   = null;
        this.selectedPlacement = null;
    }

    /**
     * Makes a game the session's game state, with a new view and presentation over it; the simulation plugins of the game it replaces close
     * ({@link Game#closeSimulationPlugins()}). A failing close is logged and the game still replaces the old one.
     *
     * @param game the game
     */
    private void useGame(@NotNull Game game) {
        if (this.state != game) {
            IgnoreException.execute(
                    this.state::closeSimulationPlugins
            );
        }

        this.state        = game;
        this.view         = new ScrGameView(game, this.getResources());
        this.presentation = new ScrPresentation(game);
    }

    /**
     * Configures the speed a started replay's viewer starts at: the viewer's speed setting with factor {@code 1}, which is the replay's speed and
     * the speed its trigger Waits count down with. A live game, a replay without the interactive viewer and a failed start keep their speed.
     *
     * @param started the started runtime
     */
    private void configureViewerSpeed(@NotNull ReplayRuntime started) {
        if (this.liveGame == null && this.interactiveReplay && started.getFailure() == null) {
            started.configureSpeed(this.replaySpeedSetting, START_TIMING_FACTOR, PLAYING_TIMING_MODE);
        }
    }

    /**
     * Restores the speed of a restarted replay or of a game a seek back restored: an unchanged setting and factor leave the duration table
     * intact; a change rebuilds it and, in the interactive viewer, makes the setting the game speed option.
     *
     * @param setting the speed setting from {@code 0} through {@code 6}
     * @param factor  the factor
     */
    private void restoreReplaySpeed(int setting, int factor) {
        if (this.runtime == null || this.liveGame != null) {
            return;
        }

        GameSpeed timing = this.runtime.getFrameTiming();

        if (timing.getSpeedIndex() == setting && timing.getFactor() == factor) {
            return;
        }

        if (this.interactiveReplay && this.runtime.getSession() != null) {
            this.runtime.configureSpeed(setting, factor, timing.getMode());
        } else {
            timing.configure(setting, factor, timing.getMode());
        }
    }


    /**
     * Presses the replay viewer's Slow Down: queues its Replay Speed command ({@link ReplaySession#decreaseSpeed()}).
     * Without a replay session nothing happens.
     */
    public void decreaseReplaySpeed() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.decreaseSpeed();
        }
    }

    /**
     * Presses the replay viewer's Speed Up: queues its Replay Speed command ({@link ReplaySession#increaseSpeed()}).
     * Without a replay session nothing happens.
     */
    public void increaseReplaySpeed() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.increaseSpeed();
        }
    }

    /**
     * Presses the replay viewer's Play/Pause: queues its Replay Speed command ({@link ReplaySession#playOrPause()}).
     * Without a replay session nothing happens.
     */
    public void playOrPauseReplay() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.playOrPause();
        }
    }

    /**
     * Clicks the replay viewer's seek bar: queues its Replay Seek command ({@link ReplaySession#seek(int)}).
     * Without a replay session nothing happens.
     *
     * @param frame the frame to seek to
     */
    public void seekReplay(int frame) {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.seek(frame);
        }
    }

    /**
     * @return the runtime of the started game, a replay's or a live game's, or {@code null} before its startup
     */
    @Nullable ReplayRuntime findRuntime() {
        return this.runtime;
    }

    /**
     * @return the session of the replay that plays, or {@code null} before its startup and in a live game
     */
    private @Nullable ReplaySession findReplaySession() {
        return this.runtime == null || this.liveGame != null ? null : this.runtime.getSession();
    }

    /**
     * Places the game start's screen in the local view ({@link StartScreenUtils#placeStartScreen}): a replay start already placed
     * it with the set screen size ({@link #setScreenSize}), a live player's start places it now with the displayed screen size on
     * the local player's start location, and a world without a start places it on the start location of the replay's first
     * human.
     *
     * @param screenWidth  the game screen width in map pixels of a live player's start or a world without a start
     * @param screenHeight the game screen height in map pixels of a live player's start or a world without a start
     * @return the placed screen top-left {@code {x, y}} in map pixels, or {@code null} without a human player or a start location
     */
    public int @Nullable [] placeStartScreen(int screenWidth, int screenHeight) {
        LocalView view = this.state.getInterfaceLink().getLocalView();
        int player = this.runtime != null ? this.runtime.getInitialization().findStartScreenPlayer()
                                          : ReplayInitialization.findNativeReplayLocalPlayer(this.replay.getHeader());

        if (!view.isKnown() && !StartScreenUtils.placeStartScreen(this.state, player, screenWidth, screenHeight)) {
            return null;
        }

        return new int[]{view.getScreenX(), view.getScreenY()};
    }


    /**
     * Stops playing game, interface and map sound effects without throwing.
     */
    public void stopSoundEffects() {
        if (this.soundPlayback != null) {
            this.soundPlayback.stopAll();
        }
    }

    /**
     * Plays a sound through the session's sound channels outside the simulation without throwing.
     *
     * @param soundId        the sfxdata index
     * @param sourceUnitType the unit type for per-unit channel rules, or {@code -1}
     * @param volume         the volume from {@code 0} through {@code 100}
     * @return {@code true} if a channel started, {@code false} otherwise
     */
    public boolean playInterfaceSound(int soundId, int sourceUnitType, int volume) {
        return this.soundPlayback != null && this.soundPlayback.playInterface(this.gameData.getSoundTypes(), soundId, sourceUnitType, volume);
    }

    /**
     * Reads a file inside the session's map file named by the raw bytes of a map string, such as the sound path of a trigger action.
     * <p>
     * The storage and the map's MPQ archive are searched with the undecoded bytes, so CP949 and Windows-1252 names resolve in the archive.
     * Never throws.
     *
     * @param rawPath the raw file name bytes
     * @return the file contents, or {@code null} if neither the storage nor the map file holds the file
     */
    public byte @Nullable [] readMapFile(byte @NotNull [] rawPath) {
        return this.readMapFile(LegacyTextUtils.decode(rawPath, 0, rawPath.length), rawPath);
    }

    private byte @Nullable [] readMapFile(@NotNull String path, byte @NotNull [] rawPath) {
        try {
            byte[] name = rawPath;

            if (this.campaignDirectory != null) {
                byte[] directory = MpqCryptoUtils.toNameBytes(this.campaignDirectory + CAMPAIGN_PATH_SEPARATOR);

                name = Arrays.copyOf(directory, directory.length + rawPath.length);
                System.arraycopy(rawPath, 0, name, directory.length, rawPath.length);
            }

            if (this.openedMapArchive == null && this.mapArchive != null) {
                this.openedMapArchive = MpqArchive.open(this.mapArchive, this.mapCompatibility);
            }

            return this.mapFilePaths.readAsset(name, this.openedMapArchive);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("MAP FILE UNAVAILABLE: " + path + ": " + exception.getMessage());
        }

        return null;
    }

    /**
     * Plays a map sound ({@link #readMapFile}) on the session's map sound channels, outside the installed sound definitions. Never throws.
     *
     * @param wave   the WAVE file
     * @param volume the volume from {@code 0} through {@code 100}
     * @return the playing sound, or {@code null} if nothing started
     */
    public @Nullable PlayingSound playMapSound(byte @NotNull [] wave, int volume) {
        return this.soundPlayback == null ? null : this.soundPlayback.playData(wave, volume);
    }

    /**
     * Stops a sound started by {@link #playMapSound}; a finished or replaced sound does nothing. Never throws.
     *
     * @param sound the playing sound
     */
    public void stopMapSound(@NotNull PlayingSound sound) {
        if (this.soundPlayback != null) {
            this.soundPlayback.stopData(sound);
        }
    }


    /**
     * Attaches the game messages of a network game and its room client, whose monitor the community chat is attached under.
     * Then selects the allies as the chat recipient in an alliance-enabled Top vs Bottom or team game, otherwise all players.
     *
     * @param client the room client whose network the game runs on
     * @param chat   the game messages of the game
     * @throws IllegalStateException if this session has no live game
     */
    public void attachNetworkChat(@NotNull ScrRoomClient client, @NotNull ScrGameChat chat) {
        this.roomClient = client;
        this.gameChat   = chat;

        this.selectChatRecipient();
    }

    /**
     * Selects allies for an alliance-enabled Top vs Bottom or team game, otherwise all players.
     *
     * @throws IllegalStateException if this session has no live game
     */
    private void selectChatRecipient() {
        LiveGame game = this.requireLiveGame();
        int[] options = game.getSetup().getTemplateOptions();
        boolean teams = game.getSetup().getGameType() == GameTemplate.TYPE_TOP_VS_BOTTOM || options[GameTemplate.TEAMS] != 0;

        this.chatRecipient = teams && this.areAlliancesAllowed() ? ChatPrompt.RECIPIENT_ALLIES : ChatPrompt.RECIPIENT_ALL;
    }

    /**
     * Attaches the Beacon.Link community to the network game's message area and chat box, under the room client's monitor
     * ({@link #attachNetworkChat} or {@link #startSession} first).
     *
     * @param chat the community part of the game
     * @throws IllegalStateException if this session has no room client
     */
    public void attachCommunityChat(@NotNull GameCommunityChat chat) {
        ScrRoomClient client = this.roomClient;

        if (client == null) {
            throw Exceptions.newIllegalStateException("The community chat needs the room client.");
        }

        synchronized (client) {
            chat.attach();
        }

        this.communityChat = chat;
    }

    /**
     * @return {@code true} if the Beacon.Link community is attached to this session's game, {@code false} otherwise
     */
    public boolean hasCommunityChat() {
        return this.communityChat != null;
    }

    /**
     * Runs a typed community command ({@link GameCommunityChat#isCommand}) in the attached channel chat; without one it does nothing.
     *
     * @param line the typed line
     */
    public void submitCommunityCommand(@NotNull String line) {
        ScrRoomClient client = this.roomClient;
        GameCommunityChat chat = this.communityChat;

        if (client == null || chat == null) {
            return;
        }

        synchronized (client) {
            chat.submit(line);
        }
    }

    /**
     * Formats the chosen recipient's player or force name and copies the label into the local interface buffer.
     *
     * @param format the box's format
     */
    public void formatChatLabel(@NotNull String format) {
        String recipient = this.isTeamGame() ? this.getForceDisplayName(this.chatRecipient) : this.getPlayerName(this.chatRecipient);

        this.chatLabel = format.replace(CHAT_LABEL_PLACEHOLDER, recipient);

        byte[] bytes = this.chatLabel.getBytes(StandardCharsets.UTF_8);
        byte[] live = this.state.getInterfaceLink().getLocalInterface().getChatLabel();

        // The buffer is the readable start of the game's longer label buffer; a label that fills it is cut at a byte, without a terminator.
        Arrays.fill(live, (byte) 0);
        System.arraycopy(bytes, 0, live, 0, Math.min(bytes.length, live.length));
    }

    /**
     * @return the log label of the game messages: {@code SESSION GAME} for a session game, {@code LAN GAME} otherwise
     */
    private @NotNull String getChatLogLabel() {
        return this.sessionNetwork != null ? "SESSION GAME" : "LAN GAME";
    }

    /**
     * Sends the typed UTF-8 line to the mode's recipients and shows it locally as chat. Ordinary chat is recorded; a whisper is not.
     *
     * @param line the typed line
     * @param mode the chat mode the box was open in
     */
    public void sendNetworkChat(@NotNull String line, int mode) {
        ScrGameChat chat = this.gameChat;
        LiveGame game = this.liveGame;

        if (chat == null || game == null) {
            return;
        }

        byte[] text = line.getBytes(StandardCharsets.UTF_8);
        int kind = mode == ChatPrompt.MODE_RECIPIENT ? WHISPER_KIND : CHAT_KIND;
        byte[] message = new byte[text.length + CHAT_PACKET_OVERHEAD];

        message[0] = (byte) kind;
        System.arraycopy(text, 0, message, CHAT_TEXT_OFFSET, text.length);

        int local = game.getLocalPlayer();
        // Bit 15 stands for the observers (IDs 0x80..0x83).
        int mask = this.getRecipientMask(mode);
        boolean sent = mask == CHAT_ALL_RECIPIENTS_MASK ? chat.sendToAll(message) : chat.send(message, getRecipientIds(mask));

        if (!sent) {
            return;
        }

        LOGGER.info(this.getChatLogLabel() + " CHAT SENT: kind " + kind + ", mode " + mode + ", " + text.length + " bytes");

        MessageLines lines = this.state.getInterfaceLink().getMessageLines();

        lines.writeChat(local, text);

        if (kind == WHISPER_KIND) {
            return;
        }

        game.recordChat(local, text, this.state.getCurrentFrame());
    }

    /**
     * Lists the network player IDs of a chat recipient mask: those of bits {@code 0} to {@code 14} and, for bit {@code 15}, the observers' IDs.
     *
     * @param mask the recipient mask ({@link #getRecipientMask})
     * @return the ids in ascending order
     */
    private static int @NotNull [] getRecipientIds(int mask) {
        IntStream players = IntStream.range(0, CHAT_PLAYER_RECIPIENT_LIMIT).filter(playerId -> (mask >> playerId & 1) != 0);
        IntStream observers = (mask & CHAT_OBSERVER_RECIPIENT_MASK) == 0
                              ? IntStream.empty()
                              : IntStream.range(PlayerTable.FIRST_OBSERVER_SLOT, PlayerTable.FIRST_OBSERVER_SLOT + PlayerTable.OBSERVER_SLOTS);

        return IntStream.concat(players, observers).toArray();
    }

    /**
     * Receives chat and whispers with a known sender and a terminated nonempty text within the receive limit, then shows the attached
     * community's whispers and command answers ({@link GameCommunityChat#takeWrites}).
     * Ordinary chat is recorded with bounded text; whispers are displayed without recording.
     */
    public void receiveNetworkChat() {
        ScrRoomClient client = this.roomClient;
        ScrGameChat chat = this.gameChat;
        LiveGame game = this.liveGame;
        GameCommunityChat community = this.communityChat;

        if (client == null || chat == null || game == null) {
            return;
        }

        List<Consumer<MessageLines>> communityWrites;

        synchronized (client) {
            communityWrites = community == null ? List.of() : community.takeWrites();
        }

        List<ScrGameChat.Message> messages = chat.receive();
        MessageLines lines = this.state.getInterfaceLink().getMessageLines();
        String label = this.getChatLogLabel();

        for (Consumer<MessageLines> write : communityWrites) {
            write.accept(lines);
        }

        for (ScrGameChat.Message message : messages) {
            byte[] data = message.getData();
            // Diagnostics without the text: the kind and X bytes, the length and the sender of every game message.
            String received = "kind " + (data.length > 0 ? Byte.toUnsignedInt(data[0]) : -1) + ", " +
                              "x " + (data.length > 1 ? Byte.toUnsignedInt(data[1]) : -1) + ", " +
                              data.length + " bytes from player " + message.getSender();

            if (data.length < CHAT_TEXT_OFFSET || (data[0] != CHAT_KIND && data[0] != WHISPER_KIND)) {
                LOGGER.info(label + " MESSAGE DROPPED (not chat or whisper): " + received);

                continue;
            }

            int end = CHAT_TEXT_OFFSET;

            while (end < data.length && end - CHAT_TEXT_OFFSET < CHAT_RECEIVE_LIMIT && data[end] != 0) {
                end++;
            }

            int slot = game.findSlot(message.getSender());

            if (end >= data.length || data[end] != 0 || end == CHAT_TEXT_OFFSET || slot < 0) {
                LOGGER.info(label + " MESSAGE DROPPED (" + (slot < 0 ? "unknown sender" : "no terminated text") + "): " + received);

                continue;
            }

            byte[] text = Arrays.copyOfRange(data, CHAT_TEXT_OFFSET, end);

            LOGGER.info(label + " CHAT: " + received + " (slot " + slot + "), text " + text.length + " bytes, shown as " +
                        (data[0] == WHISPER_KIND ? "whisper" : "chat"));

            if (data[0] == WHISPER_KIND) {
                TextTables tables = this.textTables;

                lines.writeWhisper(tables == null ? "" : tables.getNetwork().get(WHISPER_FROM_KEY), slot, text);
            } else {
                lines.writeChat(slot, text);
                game.recordChat(slot, text, this.state.getCurrentFrame());
            }
        }
    }

    /**
     * Leaves an active network game. Closing the session also leaves it.
     */
    public void leaveNetwork() {
        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            this.liveGame.leaveNetwork();
        }
    }

    /**
     * Requests that the live game drop players whose turns are overdue.
     */
    public void dropWaitingPlayers() {
        if (this.liveGame != null) {
            this.liveGame.dropWaitingPlayers();
        }
    }


    /**
     * Queues a local player's command into the next outgoing turn for execution and recording.
     * Pause and Resume commands remain outside the recorded command stream.
     *
     * @param player  the issuing player slot; must be the local player
     * @param opcode  the command type byte
     * @param payload the command bytes after the type byte
     * @return {@code true} if queued, {@code false} otherwise
     * @throws IllegalArgumentException if the player is not the local player
     * @throws IllegalStateException    if this session has no live game
     */
    public boolean submitLocalCommand(int player, int opcode, byte @NotNull [] payload) {
        LiveGame game = this.requireLiveGame();

        if (player != game.getLocalPlayer()) {
            throw Exceptions.newIllegalArgumentException("Only the local player {0} issues commands, not {1}.", game.getLocalPlayer(), player);
        }

        return game.submit(opcode, payload);
    }

    /**
     * Toggles the local cheat setting of the live network game.
     *
     * @return {@code true} if enabled after the toggle, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean toggleLocalCheats() {
        LiveGame game = this.requireLiveGame();

        game.setLocalCheatsAllowed(!game.isLocalCheatsAllowed());

        return game.isLocalCheatsAllowed();
    }

    /**
     * Handles text entered between frames in a live single-player game.
     * Queues recognized cheats or discards other text; text checked as a cheat reseeds the game's C runtime generator from
     * the current time ({@link LiveGame#submitText}).
     *
     * @param text the typed line
     * @return {@link LiveGame#TEXT_CHEAT}, {@link LiveGame#TEXT_CHEAT_UNCHANGED} or {@link LiveGame#TEXT_DISCARDED}
     * @throws IllegalStateException if this session has no live game or has not started
     */
    public int submitChat(@NotNull String text) {
        LiveGame game = this.requireLiveGame();

        if (this.state.getFrame() == null || this.state.getCreepField() == null) {
            throw Exceptions.newIllegalStateException("Chat input requires a started game.");
        }

        return game.submitText(text, this.state.getCheatFlags(), this.state.areCheatsEnabled(), this.state.getRuntimeRandom(), readUnixTime());
    }

    /**
     * Applies the local critter effect between frames. It is not a command and is not recorded.
     *
     * @param poolIndex the clicked critter's pool slot in the unit pool
     * @return {@code true} if a live critter was killed, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean killCritterFromInterface(int poolIndex) {
        this.requireLiveGame();

        if (this.state.getUnitSystem().getUnitPool() == null || poolIndex <= 0 ||
            poolIndex > this.state.getUnitSystem().getUnitPool().getCapacity()) {
            return false;
        }

        Unit unit = this.state.getUnitSystem().getUnitPool().getUnit(poolIndex);
        int type = unit.getUnitId();
        boolean critter = type == ScrUnitIds.CRITTER_RHYNADON ||
                          type == ScrUnitIds.CRITTER_BENGALAAS ||
                          type >= ScrUnitIds.CRITTER_SCANTID && type <= ScrUnitIds.CRITTER_URSADON;

        if (!this.state.getUnitSystem().getUnitPool().isAllocated(poolIndex) || unit.getSpriteOrNull() == null || !critter) {
            return false;
        }

        this.state.getLocalInterfaceEffects().killCritter(unit, INSTRUCTION_LIMIT);

        return true;
    }

    /**
     * Completes the trigger local player's Center View wait after the camera reaches its target. Call between frames.
     *
     * @throws IllegalStateException if the session has no started game
     */
    public void completeCenterView() {
        if (this.state.getTriggerContext() == null) {
            throw Exceptions.newIllegalStateException("Center View completion requires a started game.");
        }

        this.state.getTriggerContext().completeCenterView();
    }

    /**
     * Completes the trigger local player's transmission wait when the local portrait timer expires.
     * Call between frames; this local input is not recorded.
     *
     * @throws IllegalStateException if the session has no started game
     */
    public void completeTransmission() {
        if (this.state.getTriggerContext() == null) {
            throw Exceptions.newIllegalStateException("Transmission completion requires a started game.");
        }

        this.state.getTriggerContext().completeTransmission();
    }

    /**
     * @return the started game's display palette, or {@code null} before the start and after a runtime failure
     */
    public @Nullable PaletteAnimation findCyclingPalette() {
        ReplayRuntime current = this.runtime;

        return current == null || current.getFailure() != null ? null : this.displayPalette;
    }

    /**
     * Copies the current display palette of the game, colour cycling applied.
     *
     * @param colors receives {@code 256} packed {@code 0x00BBGGRR} colours
     * @return {@code true} if the colours were copied, {@code false} if the game has no display palette
     * @throws IndexOutOfBoundsException if the array holds fewer than {@code 256} colours
     */
    public boolean copyDisplayPalette(int @NotNull [] colors) {
        PaletteAnimation palette = this.displayPalette;

        if (palette == null) {
            return false;
        }

        for (int index = 0; index < PaletteAnimation.COLOR_COUNT; index++) {
            colors[index] = palette.getColor(index);
            ScrTriggerContext context = this.state.getTriggerContext();
            if (context != null) {
                colors[index] = context.getColorWait().palette(index, colors[index]);
            }
        }

        return true;
    }

    void bindDisplayColors() {
        ScrTriggerContext context = this.state.getTriggerContext();
        if (context != null && this.tilesetColors != null && !context.getColorWait().isEmpty()) {
            DisplayColors.bind(context.getColorWait()::component, this.tilesetColors, context.getColorWait()::filter);
        }
    }

    /**
     * Applies the selected live game speed immediately without sending or recording a command.
     *
     * @param speed the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @throws IllegalArgumentException if the speed is out of range
     * @throws IllegalStateException    if the speed is valid but this session has no live game
     */
    public void applyGameSpeedSetting(int speed) {
        if (speed < 0 || speed > GameSpeed.FASTEST) {
            throw Exceptions.newIllegalArgumentException("Game speed must be 0 through 6: {0}", speed);
        }

        this.requireLiveGame();
        this.state.setRequestedGameSpeed(speed);
    }

    /**
     * Requests a pause from the live game.
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestPause() {
        this.requireLiveGame().requestPause();
    }

    /**
     * Requests a resume from the live game.
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestResume() {
        this.requireLiveGame().requestResume();
    }

    /**
     * Requests a restart of the live game ({@link LiveGame#requestRestartGame}).
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestRestartGame() {
        this.requireLiveGame().requestRestartGame();
    }

    /**
     * Queues the live game's selected network latency. A session game sends nothing: its latency is the least input delay of this machine
     * ({@link ScrNetworkGameFactory#setMinimumDelay}), the native turns in transit of the latency.
     *
     * @param latency the latency {@code 0} low, {@code 1} high, {@code 2} extra high
     * @throws IllegalStateException if this session has no live game
     */
    public void requestLatency(int latency) {
        LiveGame live = this.requireLiveGame();
        SessionNetwork<?> network = this.sessionNetwork;

        if (network == null) {
            live.requestLatency(latency);

            return;
        }

        this.sessionLatency = latency;
        network.setMinimumDelay(SESSION_BASE_DELAY + latency);
        LOGGER.info("SESSION GAME LATENCY: " + latency + ", least input delay " + (SESSION_BASE_DELAY + latency) + " ticks");
    }

    /**
     * @return the live game's network latency ({@link LiveGame#getLatency()}); a session game's is the Latency menu's local choice
     * @throws IllegalStateException if this session has no live game
     */
    public int getLatency() {
        LiveGame live = this.requireLiveGame();

        return this.sessionNetwork == null ? live.getLatency() : this.sessionLatency;
    }

    /**
     * Returns whether a session game's network game closed: the other machines took the local departure, or this session closed.
     *
     * @return {@code true} if a session game's network game closed, {@code false} otherwise or for any other game
     */
    public boolean isNetworkGameClosed() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network != null && network.isClosed();
    }

    /**
     * @return {@code true} if this session runs a session game on an engine network game ({@link #startSession}), {@code false} otherwise
     */
    public boolean isSessionGame() {
        return this.sessionNetwork != null;
    }

    /**
     * Runs the frames of a session game due after some client time through its network game's pacer ({@link NetworkGame#runDueTicks}): each
     * through the frame, which runs one frame by {@link #stepFrame} with the client's work around it. The pacer runs the live game loop's frame
     * schedule at the game's frame duration ({@link ScrNetworkGameFactory#createPacer}): a frame that waits for a player's turn keeps its time
     * within the lag limit of the live speed, and the frames a rollback runs again are not paced. An unpaced pass runs frames regardless of the
     * time. Before the network session exists and after the network game closed, no frame runs.
     *
     * @param elapsedMilliseconds the client time since the previous pass in milliseconds
     * @param unpaced             whether the frames run regardless of the time
     * @param frame               runs one frame ({@link #stepFrame}): {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     * @throws IllegalStateException if this session runs no session game
     * @throws UncheckedIOException  if the network fails
     */
    public int runSessionFrames(long elapsedMilliseconds, boolean unpaced, @NotNull BooleanSupplier frame) {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network == null) {
            throw Exceptions.newIllegalStateException("This session runs no session game.");
        }

        return network.runDueTicks(elapsedMilliseconds, unpaced, frame);
    }

    /**
     * Carries out the work of a session game's network game between the frames: after the local leave it answers the other machines until
     * they took the departure, then closes the network game. Any other game does nothing.
     */
    public void updateNetworkGame() {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network != null) {
            network.update();
        }
    }


    /**
     * Queues a save command with the current Unix time, then stores the host tick. The file is written when the command executes.
     *
     * @param name     the name bytes without terminator: the file name without extension
     * @param hostTick the host clock in milliseconds
     * @throws IllegalStateException if this session has no live game
     */
    public void requestSaveGame(byte @NotNull [] name, long hostTick) {
        this.requireLiveGame().requestSaveGame(readUnixTime(), name);
        this.lastSaveTick = hostTick;
    }

    /**
     * Queues a load command with the listed file's time and name.
     *
     * @param file the listed saved game
     * @throws IllegalStateException if this session has no live game
     */
    public void requestLoadGame(@NotNull Path file) {
        String fileName = file.getFileName() == null ? "" : file.getFileName().toString();
        String name = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        int time;

        try {
            time = (int) (Files.getLastModifiedTime(file).toMillis() / MILLISECONDS_PER_SECOND);
        } catch (IOException exception) {
            time = 0;
        }

        this.requireLiveGame().requestLoadGame(time, name.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Takes the saved game an executed Load Game command asked for: the client ends this game and starts that one.
     *
     * @return the saved game file, or {@code null} when none was asked for since the last call
     */
    public @Nullable Path takeRequestedLoad() {
        Path load = this.requestedLoad;

        this.requestedLoad = null;

        return load;
    }

    /**
     * Takes the failure of the last executed Save Game command.
     *
     * @return the {@code network.json} key of the failure, or {@code null} when none occurred since the last call
     */
    public @Nullable String takeSaveFailure() {
        String failure = this.saveFailure;

        this.saveFailure = null;

        return failure;
    }

    /**
     * Captures the current game as a saved game, whose write stores it in a temporary file that replaces its destination
     * ({@link AtomicFileUtils#write}). A name whose bytes do not convert to a file name ({@link FileNameUtils#readFileName}) captures nothing,
     * and its write opens no file and records the save error, as a capture or write failure does.
     *
     * @param name the command's name bytes without terminator: the file name without extension
     * @param time the command's time DWORD
     * @return the write of the captured saved game
     */
    private @NotNull Runnable captureSavedGame(byte @NotNull [] name, int time) {
        Path directory = this.saveDirectory;
        ReplayRuntime running = this.runtime;
        LiveGame game = this.liveGame;

        if (directory == null || running == null || game == null || running.getSession() == null) {
            return () -> this.saveFailure = GlueSavePopup.SAVE_ERROR_KEY;
        }

        if (!this.isValidSavedGameName(name)) {
            return () -> this.saveFailure = GlueSavePopup.RESERVED_FILE_NAME_KEY;
        }

        String baseName = FileNameUtils.readFileName(name);

        if (baseName == null) {
            return () -> {
                LOGGER.warning("SAVE GAME FAILED: the name " + TerminatedStringUtils.readText(name) + " is no file name");
                this.saveFailure = GlueSavePopup.SAVE_ERROR_KEY;
            };
        }

        Path target = directory.resolve(baseName + this.getSaveGameKind().getExtension());
        int frame = this.state.getCurrentFrame();
        byte[] data;

        try {
            data = SaveGameUtils.write(new SaveGameContext(running, game), this.describeSavedGame(name), time).toByteArray();
        } catch (RuntimeException exception) {
            return () -> {
                LOGGER.warning("SAVE GAME FAILED: " + target + ": " + exception.getMessage());
                this.saveFailure = GlueSavePopup.SAVE_ERROR_KEY;
            };
        }

        return () -> {
            try {
                AtomicFileUtils.write(target, data);
                LOGGER.info("SAVE GAME: " + target + " (" + data.length + " bytes, frame " + frame + ")");
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("SAVE GAME FAILED: " + target + ": " + exception.getMessage());
                this.saveFailure = GlueSavePopup.SAVE_ERROR_KEY;
            }
        };
    }

    /**
     * Builds the saved game banner from the client version, human names, game type, scenario, map path and EUD mode.
     *
     * @param name the saved game name bytes without terminator
     * @return the banner of the saved game
     * @throws IllegalStateException if this session has no live game
     */
    private @NotNull SaveGameDescription describeSavedGame(byte @NotNull [] name) {
        LiveGame game = this.requireLiveGame();
        MeleeGameSetup setup = game.getSetup();
        List<String> names = game.getReplay().getPlayerNames();
        List<String> humans = new ArrayList<>();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < names.size(); slot++) {
            if (game.getPlayerId(slot) >= 0) {
                humans.add(names.get(slot));
            }
        }

        String gameType = SaveGameDescription.CUSTOM_GAME_TYPE;

        try {
            GameTemplates.Template template = GameTemplates.find(GameTemplates.load(this.installation.getResources()),
                                                                 setup.getTemplate().getTypeId(), setup.getTemplate().getSubTypeId());

            if (template != null && !template.getName().isEmpty()) {
                gameType = template.getName();
            }
        } catch (IOException exception) {
            LOGGER.debug("SAVE GAME: no template names: " + exception.getMessage());
        }

        ScrTriggerContext triggers = this.state.getTriggerContext();
        Path mapPath = setup.getMapPath();

        return new SaveGameDescription(SaveGameDescription.CLIENT_VERSION,
                                       game.isNetworkGame(),
                                       name,
                                       humans,
                                       gameType,
                                       setup.getScenarioName(),
                                       mapPath == null ? "" : mapPath.toString(),
                                       triggers == null ? 0 : triggers.getExtendedDeathsMode());
    }

    /**
     * Writes the live game's recorded commands through its last completed frame to a replay file, through a temporary file
     * that replaces it ({@link AtomicFileUtils#write}).
     * <p>
     * The game thread at the end of the game and the stall watchdog's thread both write the replay: one write runs at a time, and each copies the
     * recorded commands when it runs ({@link LiveGame#writeReplay}), so the last file written holds the newest commands.
     *
     * @param path the destination file
     * @throws IOException           if the file cannot be written
     * @throws IllegalStateException if this session has no live game
     */
    public synchronized void saveReplay(@NotNull Path path) throws IOException {
        LiveGame game = this.requireLiveGame();
        long frames = Math.max(0, this.getLastCompletedFrame());

        AtomicFileUtils.write(path, game.writeReplay(frames, System.currentTimeMillis() / MILLISECONDS_PER_SECOND));
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes the session once, leaves an active network game (a session game's network game answers the other machines until they took the
     * departure, {@value NetworkGame#DEPARTURE_MILLIS} ms at most), closes the simulation plugins of the current game
     * ({@link Game#closeSimulationPlugins()}), releases its sound playback, closes the engine game session and the session's work scope, which
     * waits for a desync dump still being written. The installation is closed only when this session opened it; a borrowed installation remains
     * open. A failing step is logged and the later steps still run.
     */
    @Override
    public void close() {
        if (!this.closed) {
            this.closed            = true;
            this.selectedPlacement = null;

            IgnoreException.execute(
                    this::leaveNetworkGame,
                    this::closeSessionNetwork,
                    this::detachCommunityChat,
                    this.state::closeSimulationPlugins,
                    this::closeSoundPlayback,
                    this::closeGameSession,
                    this.work::close,
                    this::closeOwnedInstallation
            );
        }
    }

    /**
     * Closes the engine game session of the started game, if one was created, which closes its work scope.
     */
    private void closeGameSession() {
        GameSession current = this.gameSession;

        if (current != null) {
            this.gameSession = null;

            current.close();
        }
    }

    /**
     * Leaves the live game if it is a network game.
     */
    private void leaveNetworkGame() {
        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            this.liveGame.leaveNetwork();
        }
    }

    /**
     * Closes a session game's network game: answers the other machines until they took the local departure, for
     * {@value NetworkGame#DEPARTURE_MILLIS} ms at most.
     */
    private void closeSessionNetwork() {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network != null) {
            network.close();
        }
    }

    /**
     * Detaches the community chat from the room client, if both exist.
     */
    private void detachCommunityChat() {
        ScrRoomClient client = this.roomClient;
        GameCommunityChat community = this.communityChat;

        if (client != null && community != null) {
            synchronized (client) {
                community.detach();
            }

            this.communityChat = null;
        }
    }

    /**
     * Closes the sound playback, if one was created.
     */
    private void closeSoundPlayback() {
        if (this.soundPlayback != null) {
            this.soundPlayback.close();
        }
    }

    /**
     * Closes the installation if this session opened it.
     */
    private void closeOwnedInstallation() {
        if (this.ownsInstallation) {
            this.installation.close();
        }
    }
}
