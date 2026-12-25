package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSource;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.fogofwarlabs.sc4j.engine.session.StateHashHistory;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.PresentationSink;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayInitialization;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.session.setup.SavedGamePlayers;
import org.fogofwarlabs.sc4j.scr.game.state.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.function.IntSupplier;

/**
 * Owns a live game's outgoing turns, executed-command history and recorded replay.
 * <p>
 * Live play, the saved replay and playback use the common replay runtime and one command path. A single-player
 * command queued at the current frame executes and is recorded in the following frame.
 */
public final class LiveGame implements ScrModCommandSubmitter, ScrPauseRequester {
    /**
     * The frame count stored in the running header; the saved header receives the real count.
     */
    public static final long RUNNING_FRAMES = 0x7FFFFFFFL;

    /**
     * The network player ID of the local human in the header and in command blocks.
     */
    public static final int HUMAN_PLAYER_ID = 0;

    /**
     * The initial pause count for every player.
     */
    public static final int INITIAL_PAUSES = GameContext.INITIAL_PAUSES;

    /**
     * The fixed text-byte region after the sender byte in a recorded chat command.
     */
    public static final int CHAT_TEXT_BYTES = ReplayFile.CHAT_MESSAGE_SIZE;

    /**
     * The single-player loopback turns kept in transit.
     */
    public static final int LATENCY_TURNS = 1;

    /**
     * The highest latency setting (extra high).
     */
    public static final int MAXIMUM_LATENCY = 2;

    /**
     * Game flags bit {@code 5}: the Dynamic Turn Rate, which adjusts the turns per second and the latency from the turn stalls.
     */
    public static final int DYNAMIC_TURN_RATE_FLAG = 0x20;

    /**
     * The maximum bytes in a single-player outgoing turn.
     */
    public static final int MAXIMUM_TURN_BYTES = 0x1F0;

    /**
     * {@link #submitText} result: the text was discarded; it was no cheat, or cheats are not allowed.
     */
    public static final int TEXT_DISCARDED = 0;

    /**
     * {@link #submitText} result: the text was a cheat and the Cheat command was queued.
     */
    public static final int TEXT_CHEAT = 1;

    /**
     * {@link #submitText} result: the text was a cheat that leaves the flags unchanged ({@code radio free zerg}).
     */
    public static final int TEXT_CHEAT_UNCHANGED = 2;

    /**
     * The departure reason when leaving a running network game, code {@code 3}.
     */
    public static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(3);

    /**
     * The departure reason of a dropped participant, code {@code 0x40000006}, whose low byte {@code 6} the Leave Game command of a drop carries.
     */
    public static final @NotNull DepartureReason DROP_REASON = DepartureReason.of(0x40000006);

    /**
     * The Sync mismatches logged one by one before the log thins out to one in {@link #MISMATCH_LOG_INTERVAL}.
     */
    private static final int MISMATCH_LOG_FIRST = 16;
    private static final int MISMATCH_LOG_INTERVAL = 24;

    /**
     * The Sync mismatches whose local record is described with its hash inputs ({@link SyncRing#describe}).
     */
    private static final int MISMATCH_DETAIL_FIRST = 2;

    /**
     * The Latency command's silent bit (the Network Health start's {@code 55 80}).
     */
    private static final int SILENT_LATENCY = 0x80;

    /**
     * The Dynamic Turn Rate command's bytes after the type byte: the sub-command, the turns per second and the latency.
     */
    private static final int DYNAMIC_TURN_RATE_PAYLOAD = 3;

    /**
     * The minimum provider turns in transit.
     */
    private static final int NETWORK_MINIMUM_LATENCY_TURNS = 2;

    /**
     * The maximum provider turns in transit.
     */
    private static final int NETWORK_MAXIMUM_LATENCY_TURNS = 8;

    /**
     * The game and provider turns per second of a session game, the LAN start value.
     */
    private static final int SESSION_TURNS_PER_SECOND = 24;
    /**
     * The {@link TurnRate} of a session game: the LAN start values, with the minimum provider turns in transit.
     */
    private static final @NotNull TurnRate SESSION_TURN_RATE = new TurnRate(SESSION_TURNS_PER_SECOND, SESSION_TURNS_PER_SECOND,
                                                                            NETWORK_MINIMUM_LATENCY_TURNS);

    /**
     * The most players the waiting-for-players dialog lists.
     */
    private static final int WAITING_LIST_LIMIT = 8;
    /**
     * The milliseconds of one second of the waiting-for-players countdown.
     */
    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * The number of this machine's state hashes of a session game kept for the desync dump, each with the hash of every part of its state.
     */
    private static final int SESSION_HASH_HISTORY_CAPACITY = 32;

    private static final int HEADER_ENGINE_STARCRAFT = 0;
    private static final int HEADER_ENGINE_BROOD_WAR = 1;
    /**
     * The game information byte at header {@code 0x3b}: {@code 1} for a game created here, {@code 0} for a joined game.
     */
    private static final int HEADER_CREATED_GAME_STATE = 1;
    private static final int HEADER_JOINED_GAME_STATE = 0;
    private static final int HEADER_SAVED_FLAG = 1;
    private static final int HEADER_COMPUTER_COUNT = 0;

    /**
     * The command type bytes of a turn.
     */
    private static final int COMMAND_TYPE_COUNT = 1 << Byte.SIZE;

    /**
     * The log labels of a game over a network turn stream and of a session game.
     */
    static final @NotNull String LAN_LOG_LABEL = "LAN GAME";
    static final @NotNull String SESSION_LOG_LABEL = "SESSION GAME";

    private static final @NotNull Logger LOGGER = Logger.of(LiveGame.class);

    /**
     * Receives the Save Game and Load Game commands that a turn executes ({@link #setSavedGameHandler}).
     */
    public interface SavedGameHandler {
        /**
         * Captures the running game as a saved game on every machine executing the Save Game command, at the command's execution; the
         * returned write stores it. The live game runs the write once the tick that executed the command is confirmed.
         *
         * @param time the command's time DWORD, {@code time(0)} of the issuing machine
         * @param name the command's name bytes without terminator, as received: the file name without extension
         * @return the write of the captured saved game
         */
        @NotNull Runnable saveGame(int time, byte @NotNull [] name);

        /**
         * Ends the running single-player game and starts the saved game.
         *
         * @param time the command's time DWORD
         * @param name the command's name bytes without terminator, as received: the file name without extension
         */
        void loadGame(int time, byte @NotNull [] name);
    }

    /**
     * Provides the view of this game that its Dynamic Turn Rate rules adjust.
     */
    private final class TurnRateSession implements DynamicTurnRate.Session {
        /**
         * @return the game's turns per second
         */
        @Override
        public int getTurnRate() {
            return LiveGame.this.turnRate;
        }

        /**
         * @return the game's latency setting, {@code 0} Low through {@code 2} Extra High
         */
        @Override
        public int getLatency() {
            return LiveGame.this.latency;
        }

        /**
         * @return {@code true} if the local player is the present player with the lowest network player ID below {@code 8}, {@code false} otherwise
         */
        @Override
        public boolean isLowestPresentPlayer() {
            return LiveGame.this.lowestPresentPlayer;
        }

        /**
         * Queues a command into the local outgoing turn.
         *
         * @param command the command bytes, type byte first
         */
        @Override
        public void queueCommand(byte @NotNull [] command) {
            LiveGame.this.outgoingTurn.queue(command);
        }
    }

    /**
     * Sends the turns of a network game through its transport.
     */
    private static final class TransportTurnSender implements OutgoingTurnBuffer.TurnSender {
        private final @NotNull LockstepTransport transport;

        /**
         * Creates a {@link TransportTurnSender} instance.
         *
         * @param transport the network turn stream
         */
        private TransportTurnSender(@NotNull LockstepTransport transport) {
            this.transport = transport;
        }

        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return this.transport.getTurnsInTransit();
        }

        /**
         * Sends the local player's next turn.
         *
         * @param turn the turn bytes
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            this.transport.sendTurn(turn);
        }
    }

    /**
     * Sends the turns of a session game: hands a turn sent early to the session's outgoing sink at once, so no turn stays in transit.
     */
    private final class SessionTurnSender implements OutgoingTurnBuffer.TurnSender {
        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return 0;
        }

        /**
         * Sends the local player's next turn, unless a tick runs again: a tick that runs again queues into a scratch turn, which is not sent.
         *
         * @param turn the turn bytes
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            if (!LiveGame.this.isRerunning()) {
                LiveGame.this.submitSessionTurn(turn);
            }
        }
    }

    /**
     * Carries one command of a session game's outgoing turn to the session's outgoing sink: its type byte as the id and its payload bytes as
     * they are. The session decodes the sent commands with the command types of the game, so a carried command never executes.
     */
    private static final class TurnCommandType implements CommandType<byte @NotNull []> {
        private final int id;

        /**
         * Creates a {@link TurnCommandType} instance.
         *
         * @param id the command type byte
         */
        private TurnCommandType(int id) {
            this.id = id;
        }

        /**
         * @return the id of the type in the mod's command stream, {@code 0} or more
         */
        @Override
        public int getId() {
            return this.id;
        }

        /**
         * Reads a command from its encoded payload.
         *
         * @param input the payload of one command, positioned at its first byte
         * @return the command
         * @throws IOException if the payload is not a well-formed command of this type
         */
        @Override
        public byte @NotNull [] read(@NotNull CommandInput input) throws IOException {
            return input.readBytes(input.getRemaining());
        }

        /**
         * Writes the encoded payload of a command.
         *
         * @param command the command
         * @param output  the output the payload is appended to
         */
        @Override
        public void write(byte @NotNull [] command, @NotNull CommandOutput output) {
            output.writeBytes(command);
        }

        /**
         * Applies a command of a player to the game.
         *
         * @param game    the game
         * @param player  the issuing player
         * @param command the command
         * @throws UnsupportedOperationException always: the game's own command types execute the sent commands
         */
        @Override
        public void execute(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, org.fogofwarlabs.sc4j.engine.player.@NotNull Player player,
                            byte @NotNull [] command) {
            throw Exceptions.newUnsupportedOperationException("The outgoing turn command 0x{0} executes through the game's command types.",
                                                              HexFormat.of().withUpperCase().toHexDigits((byte) this.id));
        }
    }

    /**
     * Reads the latency setting a Latency command sets: its byte without the silent bit, at most {@link #MAXIMUM_LATENCY}.
     *
     * @param value the command's unsigned latency byte
     * @return the latency setting: {@code 0} Low, {@code 1} High or {@code 2} Extra High
     */
    public static int readLatency(int value) {
        return Math.min(value & ~SILENT_LATENCY, MAXIMUM_LATENCY);
    }

    private static byte @NotNull [] encodeSavedGameCommand(int typeId, int time, byte @NotNull [] name) {
        byte[] text = TerminatedStringUtils.cutText(name, ReplayFile.SAVED_GAME_NAME_SIZE);
        // The name ends with its terminator, the last byte of the command.
        byte[] command = new byte[1 + Integer.BYTES + text.length + 1];

        command[0] = (byte) typeId;
        LittleEndianUtils.writeInt32(command, 1, time);

        System.arraycopy(text, 0, command, 1 + Integer.BYTES, text.length);

        return command;
    }

    /**
     * Finds the pause rule of a game's session: the first rule of its simulation plugins in extension order
     * ({@link ScrSimulationPlugin#findPauseRule()}), otherwise the first rule the simulation extensions create for the game's setup
     * ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule over the game context's pause counts.
     *
     * @param game the game's state
     * @return the rule
     */
    private static @NotNull PauseRule findPauseRule(@NotNull Game game) {
        ScrSimulationPlugins plugins = game.getSimulationPlugins();

        if (plugins != null) {
            for (ScrSimulationPlugin plugin : plugins.getPlugins()) {
                PauseRule rule = plugin.findPauseRule();

                if (rule != null) {
                    return rule;
                }
            }
        }

        PauseRule created = ScrSimulationExtensionUtils.createPauseRule(game.getSetup());

        return created != null ? created : new NativePauseRule(game.getGameContext().getContextPauses());
    }

    /**
     * Finds the wait policy of a game's session: the first policy of its plugins in extension order ({@link ScrGamePlugin#findWaitPolicy()}).
     *
     * @param game the game's state
     * @return the policy, or {@code null} for the transport's own policy
     */
    private static @Nullable WaitPolicy findWaitPolicy(@NotNull Game game) {
        for (ScrGamePlugin plugin : game.getPlugins()) {
            WaitPolicy policy = plugin.findWaitPolicy();

            if (policy != null) {
                return policy;
            }
        }

        return null;
    }

    private final @NotNull MeleeGameSetup setup;
    private final int seed;
    private final int @NotNull [] colors;
    private final MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records;
    /**
     * The slot of the record each player holds, rebuilt from the eight player records of the game start.
     */
    private final @NotNull PlayerSlots playerSlots;

    /**
     * The slot each room slot's commands act on.
     */
    private final int @NotNull [] commandSlots;
    private final int localPlayer;
    private final int localSlot;
    private final int localPlayerId;

    private final @NotNull OutgoingTurnBuffer outgoingTurn;
    /**
     * The single-player game's sent turns on their way back to the local player.
     */
    private final @NotNull LoopbackTurns loopbackTurns;

    /**
     * Guards the recorded commands and chat lines: the game thread appends them, and a replay write may copy them from another
     * thread ({@link #writeReplay}).
     */
    private final @NotNull Object replayLock;
    private final @NotNull List<ReplayCommand> history;
    /**
     * The commands a written replay holds: the history itself, or in a session game the history of the confirmed ticks
     * ({@link #recordConfirmedCommands}).
     */
    private @NotNull List<ReplayCommand> recordedCommands;
    /**
     * The completed frames of the last confirmed tick in a session game, which bound the frame count of a written replay; unbounded outside
     * a session game.
     */
    private long confirmedFrames;
    private final @NotNull List<ReplayCommand> chatRecords;
    private final @NotNull ReplayFile replay;

    private int localOutcome;

    private @Nullable Game game;
    /**
     * The game's speed configuration, whose turn-wait budget tells whether a frame exchanges a turn.
     */
    private @Nullable GameSpeed timing;

    /**
     * The rule of the Pause and Resume commands: a native rule until the session start takes the game's rule ({@link #startSession}).
     */
    private @NotNull PauseRule pauseRule;
    private final @NotNull LivePauseState pauseState;
    /**
     * Whether a Pause command's pause is in effect, which the rule may end at a turn step ({@link PauseRule#shouldResume}).
     */
    private boolean commandPaused;

    private @Nullable SavedGameHandler savedGameHandler;

    private @Nullable LockstepTransport transport;
    /**
     * The turn exchange of a network game over its transport ({@link #attachNetwork}), or {@code null} outside one.
     */
    private @Nullable TurnExchange turnExchange;
    /**
     * The local participant's departure from the network session ({@link LockstepTransport#getLocalDeparture()}), kept once a receive found
     * it; {@code null} while it takes part.
     */
    private @Nullable PeerDeparture localDeparture;

    /**
     * The status of a session game's network session ({@link #attachSession}), or {@code null} outside one.
     */
    private @Nullable SessionStatus sessionStatus;
    /**
     * The sink of the local commands a session game's turn steps send, or {@code null} outside a session game.
     */
    private @Nullable CommandSink sessionOutgoing;
    /**
     * The network player IDs of a session game's participants, or {@code null} outside a session game.
     */
    private @Nullable NativePeerIds peerIds;
    /**
     * The loop that runs a session game's ticks ({@link #attachSessionLoop}), or {@code null} outside a session game.
     */
    private @Nullable ScrSessionLoop sessionLoop;
    /**
     * The wait policy of a session game's plugins until the session's waiting state takes it, or {@code null} once taken or without one.
     */
    private @Nullable WaitPolicy pendingWaitPolicy;
    /**
     * The local participant's leave of a session game ({@link #leaveNetwork()}), or {@code null} while it takes part.
     */
    private @Nullable PeerDeparture sessionLeave;
    /**
     * The desyncs the network session of a session game detected ({@link #onSessionDesync}).
     */
    private int sessionMismatches;
    /**
     * This machine's state hashes of a session game's network session for the desync dump ({@link #getSessionHashes()}).
     */
    private final @NotNull StateHashHistory sessionHashes;
    /**
     * The carriers of a session game's outgoing commands by type byte, each created at its first use.
     */
    private final @Nullable TurnCommandType @NotNull [] turnCommandTypes;

    private int turnsInTransit;
    private int baseTurnsInTransit;
    private int latency;

    /**
     * The network game's turns per second, which the Turn Rate and Dynamic Turn Rate commands change.
     */
    private int turnRate;
    /**
     * The game flags of the network game ({@link #DYNAMIC_TURN_RATE_FLAG}).
     */
    private int gameFlags;
    /**
     * The Dynamic Turn Rate rules of the network game, from its session start; {@code null} before and outside a network game.
     */
    private @Nullable DynamicTurnRate dynamicTurnRate;
    /**
     * Whether the local player was the present player with the lowest network player ID below {@code 8} at the last completed turn step.
     */
    private boolean lowestPresentPlayer;

    private boolean networkStarted;
    /**
     * The number of commands the startup turn recorded, the first commands of the history.
     */
    private int startupTurnCommandCount;

    private @Nullable SyncRing syncRing;
    private @Nullable Game syncGame;
    private @Nullable IntSupplier cameraRow;
    /**
     * Checks the received Sync commands against the local records and counts the mismatches.
     */
    private final @NotNull DesyncMonitor syncMonitor;

    /**
     * Writes the desync dump at the first Sync mismatch or session desync.
     */
    private final @NotNull DesyncReport desyncReport;

    private boolean localCheatsAllowed;

    /**
     * Creates a {@link LiveGame} instance, resolving the game setup with the seed.
     *
     * @param setup the game setup
     * @param seed  the game seed
     * @throws IOException if the header cannot be decoded
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed) throws IOException {
        this(setup, seed, HUMAN_PLAYER_ID);
    }

    /**
     * Creates a {@link LiveGame} instance for a network player of the resolved game setup.
     *
     * @param setup         the game setup
     * @param seed          the game seed
     * @param localPlayerId the local player's network player ID in the resolved records, or an observer's network player ID in the observer records ({@link MeleeGameSetup#getObserverSlot})
     * @throws IOException if the header cannot be decoded
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed, int localPlayerId) throws IOException {
        this(setup, seed, localPlayerId, null);
    }

    /**
     * Creates a {@link LiveGame} instance, optionally restoring human network player IDs and names from saved slots.
     *
     * @param setup         the game setup
     * @param seed          the game seed
     * @param localPlayerId the local player's network player ID in the resolved records, or an observer's ID ({@link MeleeGameSetup#getObserverSlot})
     * @param players       the new game's players of the saved slots, or {@code null} to keep the resolved IDs
     * @throws IOException           if the header cannot be decoded
     * @throws IllegalStateException if neither a resolved record nor an observer record holds {@code localPlayerId}
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed, int localPlayerId, @Nullable SavedGamePlayers players) throws IOException {
        this.setup   = setup;
        this.seed    = seed;
        this.colors  = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.records = setup.resolve(seed, this.colors);

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (players == null || this.records[slot].getType() != MeleeGameSetup.TYPE_HUMAN) {
                continue;
            }

            MeleeGameSetup.PlayerRecord resolved = this.records[slot];

            this.records[slot] = players.getPlayerId(slot) == SavedGamePlayers.ABSENT
                                 ? new MeleeGameSetup.PlayerRecord(-1, 0, 0, 0, "")
                                 : new MeleeGameSetup.PlayerRecord(players.getPlayerId(slot), resolved.getType(), resolved.getRace(),
                                                                   resolved.getTeam(), players.getName(slot));
        }

        this.playerSlots = new PlayerSlots();

        this.playerSlots.update(this.records, PlayerTable.PLAYABLE_PLAYER_SLOTS);

        int local = this.findSlot(localPlayerId);
        int observer = local < 0 ? setup.getObserverSlot(localPlayerId) : PlayerSlots.NO_SLOT;

        if (local < 0 && observer < 0) {
            throw Exceptions.newIllegalStateException("The resolved lobby lost the human player.");
        }

        this.commandSlots  = setup.getResolvedCommandSlots();
        this.localPlayer   = local < 0 ? observer : this.commandSlots[local];
        this.localSlot     = local < 0 ? observer : local;
        this.localPlayerId = localPlayerId;

        this.outgoingTurn  = new OutgoingTurnBuffer(MAXIMUM_TURN_BYTES);
        this.loopbackTurns = new LoopbackTurns(this.outgoingTurn);

        this.outgoingTurn.setTurnSender(this.loopbackTurns, LATENCY_TURNS);

        if (this.isLocalObserver()) {
            this.outgoingTurn.useObserverTurns();
        }

        this.replayLock       = new Object();
        this.history          = new ArrayList<>();
        this.recordedCommands = this.history;
        this.confirmedFrames  = Long.MAX_VALUE;
        this.chatRecords      = new ArrayList<>();
        this.replay           = ReplayFile.create(this.buildHeader(RUNNING_FRAMES, true), this.history, setup.getMapData(),
                                                  this.getLimits(), ReplayWriter.encodeVersionBlock(GameRulesVersion.CURRENT_BUILD, 0),
                                                  ReplayWriter.CURRENT_FIX_FLAGS);

        SavedGameStart savedGameStart = setup.getSavedGameStart();

        if (savedGameStart != null) {
            this.replay.markSavedGameStart(savedGameStart);
        }

        // The name table keeps the records' name bytes (computer nation names, non-ASCII players).
        this.replay.setPlayerNames(this.readNameBytes());
        this.replay.setSpeedOverrideIndex(setup.getSpeedOverrideIndex());
        this.replay.setCustomColors(PlayerColorRows.encodeCustomColors(setup.getResolvedCustomColors()));

        int[] teamSlotRaces = this.getTeamSlotRaces();

        if (teamSlotRaces != null) {
            this.replay.setTeamSlotRaces(teamSlotRaces);
        }

        MpqArchive mapArchive = setup.getMapArchive();

        if (mapArchive != null) {
            this.replay.setMapArchive(mapArchive);
        }

        this.localOutcome = 0;

        this.game   = null;
        this.timing = null;

        this.pauseRule     = new NativePauseRule(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        this.pauseState    = new LivePauseState();
        this.commandPaused = false;

        this.savedGameHandler = null;

        this.transport      = null;
        this.turnExchange   = null;
        this.localDeparture = null;

        this.sessionStatus     = null;
        this.sessionOutgoing   = null;
        this.peerIds           = null;
        this.sessionLoop       = null;
        this.pendingWaitPolicy = null;
        this.sessionLeave      = null;
        this.sessionMismatches = 0;
        this.sessionHashes     = new StateHashHistory(SESSION_HASH_HISTORY_CAPACITY);
        this.turnCommandTypes  = new TurnCommandType[COMMAND_TYPE_COUNT];

        this.turnsInTransit     = 0;
        this.baseTurnsInTransit = 0;
        this.latency            = 0;

        this.turnRate            = 0;
        this.gameFlags           = 0;
        this.dynamicTurnRate     = null;
        this.lowestPresentPlayer = false;

        this.networkStarted          = false;
        this.startupTurnCommandCount = 0;

        this.syncRing    = null;
        this.syncGame    = null;
        this.cameraRow   = null;
        this.syncMonitor = new DesyncMonitor(this::checkSyncTurn, this::logSyncMismatch);

        this.desyncReport = new DesyncReport(this.records, this.commandSlots, this.localPlayerId, this.localPlayer, this.getLocalName());

        this.localCheatsAllowed = false;

        this.updatePauseState();
    }

    /**
     * @return a team game's room slot races for its bases, or {@code null} outside team games
     */
    public int @Nullable [] getTeamSlotRaces() {
        return this.setup.getTemplate().hasTeams() ? this.setup.getResolvedSlotRaces() : null;
    }

    /**
     * @return the in-memory replay whose command list receives the executed commands
     */
    public @NotNull ReplayFile getReplay() {
        return this.replay;
    }

    /**
     * @return the game seed
     */
    public int getSeed() {
        return this.seed;
    }

    /**
     * @return the local player's network player ID in the resolved records
     */
    public int getLocalPlayerId() {
        return this.localPlayerId;
    }

    /**
     * @return the command slot of the local human, or the observer slot of an observer
     */
    public int getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * @return the local human's record and selection slot, or the observer slot of an observer; a human's command slot may instead be its team leader's
     */
    public int getLocalSlot() {
        return this.localSlot;
    }

    /**
     * @return {@code true} if the local player is an observer, whose local slot is an observer slot ({@link PlayerTable#isObserverSlot}), {@code false} otherwise
     */
    public boolean isLocalObserver() {
        return PlayerTable.isObserverSlot(this.localSlot);
    }

    /**
     * @return the game setup
     */
    public @NotNull MeleeGameSetup getSetup() {
        return this.setup;
    }

    /**
     * Returns the recorded commands in execution order: in a session game those of the ticks its session confirmed
     * ({@link #recordConfirmedCommands}), otherwise every executed one. The list only grows.
     *
     * @return the recorded commands of the confirmed ticks
     */
    public @NotNull List<ReplayCommand> getHistory() {
        return this.recordedCommands;
    }

    /**
     * @return the number of executed recorded commands, those of a session game's ticks that its session did not confirm yet included
     */
    int getExecutedCommandCount() {
        return this.history.size();
    }

    /**
     * @return the outcome screen shown to the local player: {@code 0} running, {@code 2} defeat, {@code 3} victory or draw
     */
    public int getLocalOutcome() {
        return this.localOutcome;
    }

    /**
     * @param slot the player slot {@code 0}..{@code 7}
     * @return the network player ID of the human in the slot, or {@code -1}
     */
    public int getPlayerId(int slot) {
        MeleeGameSetup.PlayerRecord record = this.records[slot];

        return record.getType() == MeleeGameSetup.TYPE_HUMAN ? record.getPlayerId() : -1;
    }

    /**
     * @return the outgoing turn buffer also served by EUD emulation
     */
    public @NotNull OutgoingTurnBuffer getOutgoingTurn() {
        return this.outgoingTurn;
    }

    /**
     * @return {@code true} if the local cheat toggle permits typed cheats in this network game, {@code false} otherwise
     */
    public boolean isLocalCheatsAllowed() {
        return this.localCheatsAllowed;
    }

    /**
     * Sets the client's {@code /cheat} toggle; it only takes effect in a network game without another human.
     *
     * @param allowed whether typed cheat codes are cheats in this network game
     */
    public void setLocalCheatsAllowed(boolean allowed) {
        this.localCheatsAllowed = allowed;
    }

    /**
     * @return {@code true} if a human other than the local player takes part: the start header counts more human players than the local one ({@link ReplayInitialization#countHumanPlayers}), {@code false} otherwise
     */
    public boolean hasOtherHuman() {
        int localHumans = this.isLocalObserver() ? 0 : 1;

        return ReplayInitialization.countHumanPlayers(this.replay.getHeader()) > localHumans;
    }

    /**
     * @return the network game's turns per second: the room's, then as the Turn Rate and Dynamic Turn Rate commands set it; {@code 0} outside a network game
     */
    public int getTurnRate() {
        return this.isNetworkGame() ? this.turnRate : 0;
    }

    /**
     * @return the game flags of the network game
     */
    public int getGameFlags() {
        return this.gameFlags;
    }

    /**
     * Sets the game flags of the network game (the host's, which its advertisement carries) before its session starts; with
     * {@link #DYNAMIC_TURN_RATE_FLAG} the session adjusts the turns per second and the latency.
     *
     * @param gameFlags the flags
     */
    public void setGameFlags(int gameFlags) {
        this.gameFlags = gameFlags;
    }

    /**
     * @return {@code true} if the Dynamic Turn Rate's scan runs, {@code false} otherwise
     */
    public boolean isTurnRateScanning() {
        DynamicTurnRate rules = this.dynamicTurnRate;

        return rules != null && rules.isScanning();
    }

    /**
     * @return the latency setting, {@code 0} Low through {@code 2} Extra High: the local turns kept in transit beyond the provider's base count
     */
    public int getLatency() {
        return this.latency;
    }

    /**
     * @return {@code true} if a Pause command or single-player trigger paused the game, {@code false} otherwise
     */
    public boolean isPaused() {
        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        return triggers != null && triggers.getPhaseGate() != 0;
    }

    /**
     * Tests whether a player's Pause command would pause the game, as the game's pause rule decides ({@link PauseRule#mayPause}) on the rule's
     * view updated from the game first; with the native rule always in single player, or a human network player with pauses left. The test
     * changes nothing but the view.
     *
     * @param slot the player slot
     * @return {@code true} if the player may pause, {@code false} otherwise
     */
    public boolean canPause(int slot) {
        this.updatePauseState();

        return this.pauseRule.mayPause(this.pauseState, slot);
    }

    /**
     * Returns a player's remaining pause count, as the game's pause rule tells it ({@link PauseRule#getPausesLeft}) after the rule's view was
     * updated from the game.
     *
     * @param slot the player slot
     * @return the player's remaining pause count, or {@link PauseNotice#UNCOUNTED} for a pause rule without a count
     */
    public int getPausesLeft(int slot) {
        this.updatePauseState();

        return this.pauseRule.getPausesLeft(slot);
    }

    /**
     * Returns the rule of the Pause and Resume commands from the session start: the rule of the game's simulation plugins
     * ({@link ScrSimulationPlugin#findPauseRule()}), otherwise the rule of its simulation extensions
     * ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule.
     *
     * @return the rule of the Pause and Resume commands
     */
    public @NotNull PauseRule getPauseRule() {
        return this.pauseRule;
    }

    /**
     * Sets the receiver of the executed Save Game and Load Game commands.
     *
     * @param savedGameHandler the receiver, or {@code null} to execute neither
     */
    public void setSavedGameHandler(@Nullable SavedGameHandler savedGameHandler) {
        this.savedGameHandler = savedGameHandler;
    }

    /**
     * Tests whether the local player has the lowest network player ID of the humans; outside a network game it always has.
     *
     * @return {@code true} if the local player is the first player, {@code false} otherwise
     */
    public boolean isLocalPlayerFirst() {
        if (!this.isNetworkGame()) {
            return true;
        }

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            if (record.getType() == MeleeGameSetup.TYPE_HUMAN && record.getPlayerId() < this.localPlayerId) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the waiting-for-players countdown in seconds: the countdown of the waiting state of the transport or the session
     * ({@link WaitingState#getCountdownMillis()}) in whole seconds, rounded up.
     *
     * @return the countdown in seconds, or {@link WaitCountdown#CLOSED} if no turns are overdue or the local participant left the network session
     */
    public int getWaitCountdown() {
        WaitingState waiting = this.localDeparture != null ? null : this.findWaitingState();

        if (waiting == null) {
            return WaitCountdown.CLOSED;
        }

        long countdownMillis = waiting.getCountdownMillis();

        return countdownMillis < 0L ? WaitCountdown.CLOSED : (int) Math.ceilDiv(countdownMillis, MILLISECONDS_PER_SECOND);
    }

    /**
     * Tells whether the waiting-for-players dialog's Drop Players may drop a player: whether a person may drop an overdue participant of the
     * waiting state of the transport or the session ({@link WaitingState#canRequestDrop}). The native waiting dialog's transport allows it
     * exactly when its countdown reaches {@code 0}; a waiting state with times per participant may allow it while the countdown still runs.
     *
     * @return {@code true} if a person may drop an overdue participant, {@code false} otherwise or if the local participant left the network session
     */
    public boolean canDropWaitingPlayers() {
        WaitingState waiting = this.localDeparture != null ? null : this.findWaitingState();

        if (waiting == null) {
            return false;
        }

        for (LockstepPeer peer : waiting.getOverduePeers()) {
            if (waiting.canRequestDrop(peer)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Lists the names of the players the waiting-for-players dialog shows ({@link #getWaitingPlayers}); the shuffle reseeds and advances the
     * game's C runtime generator while the dialog is shown.
     *
     * @param runtimeRandom the game's C runtime generator
     * @return the names of the awaited players, empty while the dialog is not shown
     */
    public @NotNull List<String> getWaitingPlayerNames(@NotNull RuntimeRandom runtimeRandom) {
        List<WaitingPlayer> players = this.getWaitingPlayers(runtimeRandom);
        List<String> names = new ArrayList<>(players.size());

        for (WaitingPlayer player : players) {
            names.add(player.getName());
        }

        return names;
    }

    /**
     * Lists the players the waiting-for-players dialog shows. The dialog is shown only while the countdown runs
     * ({@link #getWaitCountdown()} is not negative); only then is the list built, and its shuffle reseeds and advances the
     * game's C runtime generator. The list holds the player records ({@link PlayerSlots#isPlayerRecord}) with a network player ID {@code 0..7} whose
     * turns the transport or the session awaits ({@link WaitingState#getAwaitedPeers()}), at most {@value #WAITING_LIST_LIMIT}, in the order
     * the game seed shuffles them ({@link ShuffleUtils#shuffle}), each with its name and the state of the connection to it
     * ({@link WaitingState#getConnectionState}).
     *
     * @param runtimeRandom the game's C runtime generator
     * @return the awaited players, empty while the dialog is not shown
     */
    public @NotNull List<@NotNull WaitingPlayer> getWaitingPlayers(@NotNull RuntimeRandom runtimeRandom) {
        WaitingState waiting = this.findWaitingState();

        if (waiting == null || this.getWaitCountdown() < 0) {
            return List.of();
        }

        List<LockstepPeer> awaited = waiting.getAwaitedPeers();
        List<WaitingPlayer> players = new ArrayList<>();

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            int playerId = record.getPlayerId();
            LockstepPeer peer = playerId >= 0 && playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS ? this.findPeer(playerId) : null;

            if (players.size() < WAITING_LIST_LIMIT && PlayerSlots.isPlayerRecord(record) && peer != null && awaited.contains(peer)) {
                players.add(new WaitingPlayer(record.getName(), waiting.getConnectionState(peer)));
            }
        }

        return ShuffleUtils.shuffle(players, this.seed, runtimeRandom);
    }

    /**
     * @return the waiting state of the transport or of the session, or {@code null} outside a network game or while the session has none
     */
    private @Nullable WaitingState findWaitingState() {
        LockstepTransport network = this.transport;
        SessionStatus status = this.sessionStatus;

        if (network != null) {
            return network.getWaitingState();
        }

        return status == null ? null : status.getWaitingState();
    }

    /**
     * Finds the participant of a network player ID: the session's participant in a session game ({@link NativePeerIds#findPeer}), otherwise
     * the transport's peer of the ID ({@link NetworkPeerUtils#getPeer}).
     *
     * @param playerId the network player ID of a player
     * @return the participant of the ID, or {@code null} if no participant of the session holds it
     */
    private @Nullable LockstepPeer findPeer(int playerId) {
        NativePeerIds ids = this.peerIds;

        return ids == null ? NetworkPeerUtils.getPeer(playerId) : ids.findPeer(playerId);
    }

    /**
     * @return {@code true} if the game runs over a network turn stream or a network session, {@code false} otherwise
     */
    public boolean isNetworkGame() {
        return this.transport != null || this.sessionStatus != null;
    }

    /**
     * @return the network turn stream ({@link #attachNetwork}) as a profile source, or {@code null} without one that describes itself
     */
    public @Nullable ProfileSource findTransportProfileSource() {
        return this.transport instanceof ProfileSource source ? source : null;
    }

    /**
     * @return the local participant's departure from the network session, which ended the game ({@link GameEnd#LEFT_NETWORK}), or {@code null} while it takes part or outside a network game
     */
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.localDeparture;
    }

    /**
     * Sets the game and drawing-row supplier used to create the frame Sync records of a network game, whose records
     * alternate the unit and resource kinds and take drawing values.
     *
     * @param game      the game state this game runs in
     * @param cameraRow the camera's top tile row for the first drawn record row
     */
    public void setSyncSource(@NotNull Game game, @NotNull IntSupplier cameraRow) {
        this.syncGame  = game;
        this.cameraRow = cameraRow;
        this.syncRing  = new SyncRing(this.localPlayer, this.isNetworkGame());
    }

    /**
     * @return the writer of the game's desync dump, which writes nothing until it has a target ({@link DesyncReport#setTarget})
     */
    public @NotNull DesyncReport getDesyncReport() {
        return this.desyncReport;
    }

    /**
     * @return the received Sync commands that did not match the local record they name ({@link SyncRing#check}), or the desyncs the network session of a session game detected ({@link #onSessionDesync})
     */
    public int getSyncMismatches() {
        return this.syncMonitor.getMismatchCount() + this.sessionMismatches;
    }

    /**
     * @return the history of this machine's state hashes of a session game's network session, which the desync dump writes
     */
    public @NotNull StateHashHistory getSessionHashes() {
        return this.sessionHashes;
    }

    /**
     * Returns the number of commands a network game's startup turn recorded: the first commands of the history, which run as the startup turn
     * step ({@link ReplaySession#setStartupTurnCommandCount}).
     *
     * @return the startup turn command count, {@code 0} before the startup turn and without one
     */
    public int getStartupTurnCommandCount() {
        return this.startupTurnCommandCount;
    }

    /**
     * @return the classic or extended resource-limit preset selected by the game setup
     */
    private int @NotNull [] getLimits() {
        return this.setup.isClassicLimits() ? ReplayWriter.CLASSIC_LIMITS : ReplayWriter.CURRENT_LIMITS;
    }


    /**
     * Finds the slot of the record a network player ID's player holds ({@link PlayerSlots#getSlot}).
     *
     * @param playerId the network player ID
     * @return the slot {@code 0}..{@code 7} the player holds, or {@link PlayerSlots#NO_SLOT} (an observer or no player)
     */
    public int findSlot(int playerId) {
        return this.playerSlots.getSlot(playerId);
    }

    /**
     * Finds the slot a network player's commands act on: its own slot or its team leader's slot.
     *
     * @param playerId the network player ID
     * @return the command slot, or {@code -1} for an observer or no player
     */
    private int findCommandSlot(int playerId) {
        if (!this.isNetworkGame()) {
            return this.localPlayer;
        }

        int slot = this.findSlot(playerId);

        return slot < 0 ? -1 : this.commandSlots[slot];
    }

    /**
     * Records a chat line for the saved replay, keeping it apart from the executed command history.
     *
     * @param senderSlot   the sender's slot
     * @param text         the text bytes up to the terminator
     * @param currentFrame the frame the replay records
     */
    public void recordChat(int senderSlot, byte @NotNull [] text, long currentFrame) {
        byte[] payload = new byte[1 + CHAT_TEXT_BYTES];

        payload[0] = (byte) senderSlot;
        TerminatedStringUtils.putText(text, 0, text.length, payload, 1, CHAT_TEXT_BYTES);

        synchronized (this.replayLock) {
            this.chatRecords.add(new ReplayCommand(currentFrame, this.localPlayerId, ReplayCommandIds.CHAT, payload));
        }
    }

    /**
     * Queues a local command into the outgoing turn ({@link OutgoingTurnBuffer#queue}); a command that does not fit sends the turn early. A
     * command the replay excludes (pause, resume, keep-alive, save/load, latency and the other excluded types) is handled outside the command
     * stream and not queued.
     *
     * @param typeId  the command type byte
     * @param payload the command bytes after the type byte
     * @return {@code true} if queued, {@code false} for an excluded command or one that does not fit while too many turns are in transit
     */
    public boolean submit(int typeId, byte @NotNull [] payload) {
        if (!ReplayWriter.isRecorded(typeId, payload.length)) {
            return false;
        }

        byte[] command = new byte[1 + payload.length];

        command[0] = (byte) typeId;
        System.arraycopy(payload, 0, command, 1, payload.length);

        return this.outgoingTurn.queue(command);
    }

    /**
     * Queues a mod command of the local player into the outgoing turn ({@link ReplayCommandIds#MOD_COMMAND}): when it runs, the game's
     * simulation plugins receive the data ({@link ScrSimulationPlugin#onModCommand}). The turn holds a limited number of bytes, so a command is
     * refused while the commands queued for the turn leave no room for it; it can be submitted again for a later turn.
     *
     * @param data the command data, at most {@link ReplayModCommand#MAXIMUM_DATA_LENGTH} bytes; the submitter keeps a copy
     * @return {@code true} if queued, {@code false} if the outgoing turn has no room for it
     * @throws IllegalArgumentException if the data is longer than {@link ReplayModCommand#MAXIMUM_DATA_LENGTH} bytes
     */
    @Override
    public boolean submitModCommand(byte @NotNull [] data) {
        byte[] payload = ReplayCommandCodecs.encode(ReplayCommandCodecs.MOD_COMMAND, new ReplayModCommand(data.clone()));

        if (!this.outgoingTurn.hasRoom(1 + payload.length)) {
            return false;
        }

        return this.submit(ReplayCommandIds.MOD_COMMAND, payload);
    }

    /**
     * Supplies the game's player slots that resolve the issuers of its commands, outgoing turn buffer, provider turn limits,
     * timing, room state and initial pause counts, this game as the game's mod command submitter unless the local player observes, and this
     * game as the game's pause requester; a single-player game also starts its Sync records from this game. The game takes its pause rule
     * here: the first one of its simulation plugins ({@link ScrSimulationPlugin#findPauseRule()}), otherwise the first one its simulation
     * extensions create ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule over the game context's pause counts
     * ({@link NativePauseRule}). The waiting state of a network game's transport ({@link LockstepTransport#getWaitingState()}) takes
     * the first wait policy of the game's plugins ({@link ScrGamePlugin#findWaitPolicy()}), if one has one; a session game's waiting state
     * ({@link SessionStatus#getWaitingState()}) takes it once the session has one. A session game ({@link #attachSession}) runs the multiplayer
     * timing at {@value #SESSION_TURNS_PER_SECOND} turns per second with the minimum provider turns in transit, without the Dynamic Turn Rate
     * rules.
     *
     * @param game   the game's state
     * @param timing the game's speed configuration, whose turn-wait budget schedules the turn exchanges
     */
    public void startSession(@NotNull Game game, @NotNull GameSpeed timing) {
        LockstepTransport network = this.transport;
        TurnRate turnRate = this.sessionStatus != null
                            ? SESSION_TURN_RATE
                            : network instanceof TurnRateTransport rated ? rated.getTurnRate() : TurnRate.UNSPECIFIED;

        int latencyTurns = LATENCY_TURNS;

        if (this.isNetworkGame()) {
            int providerTurns = turnRate.getNetworkTurnsInTransit();
            int capped = Integer.compareUnsigned(providerTurns, NETWORK_MAXIMUM_LATENCY_TURNS) < 0 ? providerTurns : NETWORK_MAXIMUM_LATENCY_TURNS;

            latencyTurns = Integer.compareUnsigned(capped, NETWORK_MINIMUM_LATENCY_TURNS) > 0 ? capped : NETWORK_MINIMUM_LATENCY_TURNS;
        }

        game.setPlayerSlots(this.playerSlots);
        game.getInterfaceLink().setOutgoingTurn(this.outgoingTurn);
        game.getInterfaceLink().setSessionTurnLimits(latencyTurns, MAXIMUM_TURN_BYTES);
        game.getInterfaceLink().setModCommandSubmitter(this.isLocalObserver() ? null : this);
        game.getInterfaceLink().setPauseRequester(this);
        game.getGameContext().setContextLobbyColors(this.setup.getResolvedLobbyColors());

        int[] lobbyTypes = this.setup.getLobbyTypes();
        int[] lobbyRaces = this.setup.getResolvedSlotRaces();

        if (lobbyTypes != null && lobbyRaces != null) {
            byte[] types = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
            byte[] races = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                types[slot] = (byte) lobbyTypes[slot];
                races[slot] = (byte) lobbyRaces[slot];
            }

            game.getGameContext().setLobby(Math.max(this.setup.getRoomSlot(this.localPlayerId), 0), types, races);
        }

        this.game   = game;
        this.timing = timing;

        this.pauseRule = findPauseRule(game);

        // A single-player game makes its Sync records from the game state without drawing values.
        if (!this.isNetworkGame()) {
            this.syncRing = new SyncRing(this.localPlayer, false);
            this.syncGame = game;
        }

        this.updatePauseState();

        WaitingState waiting = network == null ? null : network.getWaitingState();
        WaitPolicy waitPolicy = findWaitPolicy(game);

        if (waiting != null && waitPolicy != null) {
            waiting.setWaitPolicy(waitPolicy);
        }

        if (this.sessionStatus != null) {
            this.pendingWaitPolicy = waitPolicy;

            this.takeWaitPolicy();
        }

        timing.startSession(this.isNetworkGame() ? 1 : 0, turnRate.getTurnsPerSecond(), turnRate.getNetworkTurnsPerSecond());

        if (network != null) {
            DynamicTurnRate rules = new DynamicTurnRate(new TurnRateSession(), System::nanoTime, (this.gameFlags & DYNAMIC_TURN_RATE_FLAG) != 0,
                                                        latencyTurns);

            this.dynamicTurnRate = rules;

            rules.start();
        }
    }

    /**
     * Queues a Latency command that every machine executes in the same turn.
     *
     * @param latency the latency setting: {@code 0} Low, {@code 1} High or {@code 2} Extra High
     * @return {@code true} if queued, {@code false} otherwise (outside a network game)
     */
    public boolean requestLatency(int latency) {
        if (!this.isNetworkGame()) {
            return false;
        }

        this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.LATENCY, (byte) Math.clamp(latency, 0, MAXIMUM_LATENCY)});

        return true;
    }

    /**
     * Executes the received latency setting, updates turns in transit and adds the notice of a non-silent command to the game's latency notices
     * ({@link InterfaceLink#getLatencyNotices()}), which the presentation path presents once per tick, also for a tick that runs again.
     *
     * @param payload  the command bytes after the type byte
     * @param playerId the sender's network player ID
     */
    private void executeLatency(byte @NotNull [] payload, int playerId) {
        if (payload.length == 0) {
            return;
        }

        int value = Byte.toUnsignedInt(payload[0]);

        this.latency        = readLatency(value);
        this.turnsInTransit = this.baseTurnsInTransit + this.latency;

        Game state = this.game;

        if ((value & SILENT_LATENCY) == 0 && state != null) {
            state.getInterfaceLink().getLatencyNotices().add(new LatencyNotice(this.findCommandSlot(playerId), this.latency));
        }
    }

    /**
     * Executes a received Turn Rate command ({@link #changeTurnRate}).
     *
     * @param payload the command bytes after the type byte: the turns per second
     */
    private void executeTurnRate(byte @NotNull [] payload) {
        if (payload.length > 0) {
            this.changeTurnRate(Byte.toUnsignedInt(payload[0]));
        }
    }

    /**
     * Executes a received Dynamic Turn Rate command: a scan start ({@link DynamicTurnRate#onScanStart}), or a scan result, which ends the
     * scan, sets the turns per second ({@link #changeTurnRate}) and sets the latency silently.
     *
     * @param payload  the command bytes after the type byte: the sub-command ({@code 0} scan start), the turns per second and the latency
     * @param playerId the sender's network player ID
     */
    private void executeDynamicTurnRate(byte @NotNull [] payload, int playerId) {
        DynamicTurnRate rules = this.dynamicTurnRate;

        if (payload.length < DYNAMIC_TURN_RATE_PAYLOAD) {
            return;
        }

        if (payload[0] == 0) {
            if (rules != null) {
                rules.onScanStart();
            }

            return;
        }

        if (rules != null) {
            rules.onScanResult();
        }

        this.changeTurnRate(Byte.toUnsignedInt(payload[1]));
        this.executeLatency(new byte[]{(byte) (payload[2] | SILENT_LATENCY)}, playerId);
    }

    /**
     * Sets the network game's turns per second when they differ, noting the change to the Dynamic Turn Rate rules, and refills the timing's
     * timeouts from them.
     *
     * @param turnRate the turns per second
     */
    private void changeTurnRate(int turnRate) {
        DynamicTurnRate rules = this.dynamicTurnRate;
        GameSpeed timing = this.timing;

        if (turnRate != this.turnRate) {
            this.turnRate = turnRate;

            if (rules != null) {
                rules.onTurnRateChanged();
            }
        }

        if (timing != null) {
            timing.setTurnRate(this.turnRate);
        }
    }

    /**
     * Queues a Pause command while the game is running.
     * <p>
     * The command executes in the turn and is not recorded.
     */
    @Override
    public void requestPause() {
        if (!this.isPaused()) {
            this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.PAUSE});
        }
    }

    /**
     * Queues a Resume command while the game is paused.
     */
    @Override
    public void requestResume() {
        if (this.isPaused()) {
            this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.RESUME});
        }
    }

    /**
     * Queues a Restart Game command; it ends a single-player game for a restart ({@link GameEnd#RESTART}) when it executes in the turn and is
     * not recorded. A network game ignores it.
     */
    public void requestRestartGame() {
        this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.RESTART_GAME});
    }

    /**
     * Queues a Save Game command when the local player is the first player ({@link #isLocalPlayerFirst()}), with the time and the name bytes
     * cut to the command's name buffer. Nothing is queued while the started game cannot be saved ({@link Game#isSaveAllowed()}).
     *
     * @param time the issuing machine's time DWORD
     * @param name the name bytes without terminator: the file name without extension
     */
    public void requestSaveGame(int time, byte @NotNull [] name) {
        Game running = this.game;

        if (this.isLocalPlayerFirst() && (running == null || running.isSaveAllowed())) {
            this.outgoingTurn.queue(encodeSavedGameCommand(ReplayCommandIds.SAVE_GAME, time, name));
        }
    }

    /**
     * Queues a Load Game command with the listed file time and the name bytes cut to the command's name buffer.
     *
     * @param time the time DWORD of the listed file
     * @param name the name bytes without terminator: the file name without extension
     */
    public void requestLoadGame(int time, byte @NotNull [] name) {
        this.outgoingTurn.queue(encodeSavedGameCommand(ReplayCommandIds.LOAD_GAME, time, name));
    }

    /**
     * Executes an unrecorded Save Game command, in a network game only the first human player's, or a Load Game command outside a network
     * game; the handler receives the name bytes as the command holds them. The handler captures a saved game at once, and its write runs at
     * once, or in a session game once the tick is confirmed ({@link ScrSessionLoop#holdSavedGame}): every run of the tick captures again, so
     * the write stores the capture of the tick's confirmed run. A tick that runs again loads no game, as its first run did.
     *
     * @param typeId   the command type byte
     * @param payload  the command bytes after the type byte
     * @param playerId the sender's network player ID
     */
    private void executeSavedGameCommand(int typeId, byte @NotNull [] payload, int playerId) {
        SavedGameHandler handler = this.savedGameHandler;

        if (handler == null || payload.length < Integer.BYTES + 1) {
            return;
        }

        int time = LittleEndianUtils.readInt32(payload, 0);
        byte[] name = Arrays.copyOfRange(payload, Integer.BYTES, payload.length - 1);

        if (typeId == ReplayCommandIds.SAVE_GAME) {
            if (this.isNetworkGame() && playerId != this.findFirstHumanPlayerId()) {
                return;
            }

            Runnable write = handler.saveGame(time, name);
            ScrSessionLoop loop = this.sessionLoop;

            if (loop != null) {
                loop.holdSavedGame(write);
            } else {
                write.run();
            }
        } else if (!this.isNetworkGame() && !this.isRerunning()) {
            handler.loadGame(time, name);
        }
    }

    /**
     * @return the lowest network player ID of the humans, or {@code -1} without a human
     */
    private int findFirstHumanPlayerId() {
        int first = -1;

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            if (record.getType() == MeleeGameSetup.TYPE_HUMAN && (first < 0 || record.getPlayerId() < first)) {
                first = record.getPlayerId();
            }
        }

        return first;
    }

    /**
     * Executes an unrecorded Pause or Resume command as the game's pause rule decides and adds its message notice to the game's pause notices
     * ({@link InterfaceLink#getPauseNotices()}): a Pause command pauses a running game when the rule lets its sender pause
     * ({@link PauseRule#mayPause}) and tells the rule ({@link PauseRule#onPaused}); a Resume command resumes a paused game when the rule lets its
     * sender resume ({@link PauseRule#mayResume}) and tells the rule ({@link PauseRule#onResumed}).
     *
     * @param typeId the command type byte
     * @param slot   the command slot of the sender
     */
    private void executePause(int typeId, int slot) {
        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        if (game == null || triggers == null) {
            return;
        }

        this.updatePauseState();

        if (typeId == ReplayCommandIds.PAUSE) {
            if (this.isPaused() || !this.pauseRule.mayPause(this.pauseState, slot) || !triggers.pauseGame()) {
                return;
            }

            this.commandPaused = true;
            this.pauseState.setPausingSlot(slot);
            this.pauseRule.onPaused(this.pauseState, slot);
            game.getInterfaceLink().getPauseNotices().add(new PauseNotice(slot, true, this.findPausesLeft(slot)));

            return;
        }

        if (!this.pauseRule.mayResume(this.pauseState, slot) || !triggers.resumeGame()) {
            return;
        }

        this.onResumed(game, slot, false);
    }

    /**
     * Tells the pause rule of the resumed game, ends the command pause and adds the resume's notice to the game's pause notices.
     *
     * @param game      the game's state
     * @param slot      the command slot of the player whose Resume command resumed the game, {@code -1} for an observer or a resume by the rule
     * @param automatic whether the rule resumed the game
     */
    private void onResumed(@NotNull Game game, int slot, boolean automatic) {
        this.pauseRule.onResumed(this.pauseState, slot);

        this.commandPaused = false;
        this.pauseState.setPausingSlot(PauseState.NO_SLOT);
        game.getInterfaceLink().getPauseNotices().add(new PauseNotice(slot, false, automatic, this.findPausesLeft(slot)));
    }

    /**
     * Counts an executed turn step for the pause rule and, while a Pause command's pause is in effect, asks the rule whether the game resumes
     * now ({@link PauseRule#shouldResume}), after the step's commands.
     */
    private void onTurnStepExecuted() {
        this.pauseState.countTurnStep();

        if (!this.commandPaused) {
            return;
        }

        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        // A pause that ended otherwise (the Unpause Game trigger action) is not the command's.
        if (game == null || triggers == null || !this.isPaused()) {
            this.commandPaused = false;
            this.pauseState.setPausingSlot(PauseState.NO_SLOT);

            return;
        }

        this.updatePauseState();

        if (this.pauseRule.shouldResume(this.pauseState) && triggers.resumeGame()) {
            this.onResumed(game, -1, true);
        }
    }

    /**
     * @param slot the command slot of a player, {@code -1} for an observer or a resume by the rule
     * @return the pauses the player has left ({@link PauseRule#getPausesLeft}), or {@link PauseNotice#UNCOUNTED} without a player slot
     */
    private int findPausesLeft(int slot) {
        return slot < 0 ? PauseNotice.UNCOUNTED : this.pauseRule.getPausesLeft(slot);
    }

    /**
     * Updates the pause rule's view from the game: the network state, the human records, the humans still in the game (the human records before
     * the session start), the current frame and the turns per second.
     */
    private void updatePauseState() {
        Game running = this.game;
        int humanSlots = 0;
        int presentHumanSlots = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            boolean human = this.records[slot].getType() == MeleeGameSetup.TYPE_HUMAN;
            Player player = running == null ? null : running.getPlayerTable().getPlayer(slot);

            if (human) {
                humanSlots |= 1 << slot;
            }

            if (player == null ? human : player.getType() == PlayerTypes.HUMAN) {
                presentHumanSlots |= 1 << slot;
            }
        }

        this.pauseState.setGame(this.isNetworkGame(), humanSlots);
        this.pauseState.update(presentHumanSlots, running == null ? 0 : running.getCurrentFrame(), this.getTurnRate());
    }

    /**
     * Executes an unrecorded Restart Game command ({@link ReplayCommandExecutor#restartGame}); nothing happens before the game started.
     */
    private void executeRestartGame() {
        Game game = this.game;

        if (game != null && game.getTriggerContext() != null) {
            ReplayCommandExecutor.restartGame(game);
        }
    }

    /**
     * Handles typed text as a cheat when allowed, queues changed flags and discards other single-player text.
     * <p>
     * A single-player game checks every line: the check reseeds the game's C runtime generator with the given time
     * ({@link CheatCodesUtils#apply(String, int, RuntimeRandom, int)}) before the cheat option is read, whether the line
     * matches or not. A network game checks a line only when the client's switch allows it, without the game's generator
     * ({@link CheatCodesUtils#apply(String, int)}).
     *
     * @param text          the typed line
     * @param currentFlags  the executed cheat flags
     * @param cheatsEnabled whether the game header enables cheats
     * @param runtimeRandom the game's C runtime generator
     * @param unixTime      the current Unix time in seconds, truncated to an {@code int}
     * @return {@link #TEXT_CHEAT}, {@link #TEXT_CHEAT_UNCHANGED} or {@link #TEXT_DISCARDED}
     */
    public int submitText(@NotNull String text, int currentFlags, boolean cheatsEnabled, @NotNull RuntimeRandom runtimeRandom, int unixTime) {
        if (this.isNetworkGame() && (!this.localCheatsAllowed || this.hasOtherHuman())) {
            return TEXT_DISCARDED;
        }

        long flags = this.isNetworkGame() ? CheatCodesUtils.apply(text, currentFlags)
                                          : CheatCodesUtils.apply(text, currentFlags, runtimeRandom, unixTime);

        if (!cheatsEnabled || flags == CheatCodesUtils.NOT_A_CHEAT) {
            return TEXT_DISCARDED;
        }

        if ((int) flags == currentFlags) {
            return TEXT_CHEAT_UNCHANGED;
        }

        this.submit(ReplayCommandIds.CHEAT, ReplayCommandCodecs.encodeValue(ReplayCommandIds.CHEAT, (int) flags));

        return TEXT_CHEAT;
    }

    /**
     * Attaches a network turn stream and configures the local turns kept in transit; the outgoing turn sends its extra turns over it.
     *
     * @param transport      the turn stream
     * @param turnsInTransit the local turns kept in transit
     */
    public void attachNetwork(@NotNull LockstepTransport transport, int turnsInTransit) {
        this.transport    = transport;
        this.turnExchange = new TurnExchange(transport, this.outgoingTurn::send);

        this.turnsInTransit     = turnsInTransit + this.latency;
        this.baseTurnsInTransit = turnsInTransit;

        this.turnRate = transport instanceof TurnRateTransport rated ? rated.getTurnRate().getTurnsPerSecond() : 0;

        this.outgoingTurn.setTurnSender(new TransportTurnSender(transport), turnsInTransit);
    }

    /**
     * Attaches a network session that runs the game's ticks: the game counts as a network game, whose session start runs the multiplayer timing
     * ({@link #startSession}), and each turn step's outgoing turn goes to the session's outgoing sink ({@link #exchangeTurn}). The session's
     * commands come back through the session's inputs, which record each turn step ({@link #recordTurnStep}). The waiting-for-players dialog,
     * Drop Players and Leave go through the session's status, and the session's desyncs through {@link #onSessionDesync}. A written replay
     * holds the commands of the confirmed ticks, which the session's loop hands over ({@link #recordConfirmedCommands}).
     *
     * @param status   the status of the network session
     * @param outgoing the sink of the local participant's commands, which the session stamps and sends
     * @param peerIds  the network player IDs of the session's participants, the local one this game's local player ID
     * @throws IllegalArgumentException if the local participant's ID is not this game's local player ID
     * @throws IllegalStateException    if a network turn stream or a session is attached already
     */
    public void attachSession(@NotNull SessionStatus status, @NotNull CommandSink outgoing, @NotNull NativePeerIds peerIds) {
        if (peerIds.getLocalPlayerId() != this.localPlayerId) {
            throw Exceptions.newIllegalArgumentException("The local participant has network id {0}, not the local player id {1}.",
                                                         peerIds.getLocalPlayerId(), this.localPlayerId);
        }

        if (this.isNetworkGame()) {
            throw Exceptions.newIllegalStateException("The game is attached to a network already.");
        }

        this.sessionStatus   = status;
        this.sessionOutgoing = outgoing;
        this.peerIds         = peerIds;

        synchronized (this.replayLock) {
            this.recordedCommands = new ArrayList<>();
            this.confirmedFrames  = 0L;
        }

        this.turnsInTransit     = NETWORK_MINIMUM_LATENCY_TURNS + this.latency;
        this.baseTurnsInTransit = NETWORK_MINIMUM_LATENCY_TURNS;

        this.turnRate = SESSION_TURNS_PER_SECOND;

        this.outgoingTurn.setTurnSender(new SessionTurnSender(), NETWORK_MINIMUM_LATENCY_TURNS);
    }

    /**
     * Attaches the loop that runs the session game's ticks, which tells whether a tick runs again ({@link ScrSessionLoop#isRerunning()}).
     *
     * @param loop the session's loop
     */
    void attachSessionLoop(@NotNull ScrSessionLoop loop) {
        this.sessionLoop = loop;
    }

    /**
     * Hands the history of the confirmed ticks to the written replay: the commands from the last handed one up to an end.
     *
     * @param historyEnd the history's length after the last confirmed tick
     */
    void recordConfirmedCommands(int historyEnd) {
        synchronized (this.replayLock) {
            this.recordedCommands.addAll(this.history.subList(this.recordedCommands.size(), historyEnd));
        }
    }

    /**
     * Notes the completed frames of the last confirmed tick, which bound the frame count of a written replay ({@link #writeReplay}).
     *
     * @param frames the completed frames after the tick
     */
    void recordConfirmedFrames(long frames) {
        synchronized (this.replayLock) {
            this.confirmedFrames = frames;
        }
    }

    /**
     * Writes the session game's state that its turn steps change outside the game: the history's length, the command pause, the pause view,
     * the pause rule's state ({@link PauseRule#writeSnapshot}), the turns in transit, the latency, the turns per second and whether the local
     * player is the lowest present player.
     *
     * @param writer the writer of the snapshot
     */
    void writeSessionSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.history.size());

        writer.writeBoolean(this.commandPaused);
        this.pauseState.writeSnapshot(writer);
        this.pauseRule.writeSnapshot(writer);

        writer.writeInt(this.turnsInTransit);
        writer.writeInt(this.latency);
        writer.writeInt(this.turnRate);
        writer.writeBoolean(this.lowestPresentPlayer);
    }

    /**
     * Reads the session game's state back ({@link #writeSessionSnapshot}): the history drops the commands recorded after the snapshot.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, the pause rule refuses its state, or the snapshot's history is longer than the history
     */
    void readSessionSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int historyLength = reader.readInt();

        if (historyLength < 0 || historyLength > this.history.size()) {
            throw Exceptions.newIOException("The snapshot holds {0} commands of a history of {1}.", historyLength, this.history.size());
        }

        synchronized (this.replayLock) {
            this.history.subList(historyLength, this.history.size()).clear();
        }

        this.commandPaused = reader.readBoolean();
        this.pauseState.readSnapshot(reader);
        this.pauseRule.readSnapshot(reader);

        this.turnsInTransit      = reader.readInt();
        this.latency             = reader.readInt();
        this.turnRate            = reader.readInt();
        this.lowestPresentPlayer = reader.readBoolean();
    }

    /**
     * @return {@code true} while a session game's tick runs again, {@code false} otherwise
     */
    private boolean isRerunning() {
        ScrSessionLoop loop = this.sessionLoop;

        return loop != null && loop.isRerunning();
    }

    /**
     * Presses the waiting-for-players dialog's Drop Players button ({@link LockstepTransport#dropWaitingPeers()},
     * {@link SessionStatus#dropWaitingPeers()}).
     */
    public void dropWaitingPlayers() {
        LockstepTransport network = this.transport;
        SessionStatus status = this.sessionStatus;

        if (network != null) {
            network.dropWaitingPeers();
        } else if (status != null) {
            status.dropWaitingPeers();
        }
    }

    /**
     * Asks the attached transport or session to leave the network game with reason {@link #LEAVE_REASON}; a session game ends at its next
     * exchange ({@link #exchangeTurn}).
     */
    public void leaveNetwork() {
        LockstepTransport network = this.transport;
        SessionStatus status = this.sessionStatus;
        NativePeerIds ids = this.peerIds;

        if (network != null) {
            network.leave(LEAVE_REASON);
        } else if (status != null && ids != null && this.sessionLeave == null) {
            this.sessionLeave = new PeerDeparture(ids.getLocalPeer(), DepartureKind.LEFT, LEAVE_REASON);

            status.leave(LEAVE_REASON);
        }
    }

    /**
     * Sets the wait policy of a session game's plugins on the session's waiting state once the session has one.
     */
    private void takeWaitPolicy() {
        WaitPolicy policy = this.pendingWaitPolicy;
        WaitingState waiting = this.findWaitingState();

        if (policy != null && waiting != null) {
            waiting.setWaitPolicy(policy);

            this.pendingWaitPolicy = null;
        }
    }

    private void updateSync() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;

        if (ring != null && game != null) {
            ring.sampleDrawing(game);
            ring.update(game);
        }
    }

    /**
     * Lets the frame's drawing take the Sync drawing values when it is the first drawing after a turn step
     * ({@link SyncRing#updateDrawing}).
     */
    private void updateSyncDrawing() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;
        IntSupplier row = this.cameraRow;

        if (ring != null && game != null && row != null) {
            ring.updateDrawing(game, row.getAsInt());
        }
    }

    /**
     * Attaches the session that runs this game's recorded commands: it makes the Sync record after the commands of each
     * step ({@link #onCommandsExecuted()}) and runs the startup turn's commands ({@link #getStartupTurnCommandCount()}) as the
     * startup turn step; the network is attached before.
     *
     * @param session the session of this game's runtime
     */
    public void attachReplaySession(@NotNull ReplaySession session) {
        session.setCommandsExecutedListener(this::onCommandsExecuted);
        session.setStartupTurnCommandCount(this::getStartupTurnCommandCount);
    }

    /**
     * Makes the sampled Sync record after commands execute and before the frame runs; ignores unsampled frames.
     */
    public void onCommandsExecuted() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;

        if (ring != null && game != null && ring.isSampled()) {
            ring.update(game);
        }
    }

    /**
     * Runs a network frame's turn exchange ({@link TurnExchange}: replenishes the outgoing turns in transit, receives every
     * player's turn and replenishes them again) and records each sender in transport order.
     *
     * @param currentFrame the frame about to execute
     * @param exchange     the turn exchange over the attached turn stream
     * @return {@code true} if the frame may run, {@code false} otherwise (while a player's turn is missing)
     */
    private boolean exchangeNetworkTurn(long currentFrame, @NotNull TurnExchange exchange) {
        if (!this.networkStarted && !this.startNetworkTurns(currentFrame, exchange)) {
            return false;
        }

        SyncRing ring = this.syncRing;
        List<PeerTurn> turns = exchange.exchange(this.turnsInTransit);

        if (this.takeLocalDeparture(exchange)) {
            return false;
        }

        if (turns == null) {
            this.onTurnMissing();

            return false;
        }

        this.onTurnsReceived(turns);

        // The frame's record is made after its commands executed (onCommandsExecuted); its drawing values are those of the
        // first drawing after the previous turn step (updateSyncDrawing).
        if (ring != null && this.syncGame != null) {
            ring.sampleDrawing(this.syncGame);
        }

        for (PeerTurn turn : turns) {
            this.syncMonitor.check(turn, (int) currentFrame);
            this.record(turn.getTurn(), turn.getPeer().getNumber(), currentFrame);
        }

        this.onTurnStepExecuted();

        return true;
    }

    /**
     * Runs the initial turn exchange without advancing a game frame, retaining Sync records before and after commands. The
     * commands it records are the startup turn's ({@link #getStartupTurnCommandCount()}).
     *
     * @param currentFrame the frame about to execute
     * @param exchange     the turn exchange over the attached turn stream
     * @return {@code true} if the startup turn ran, {@code false} otherwise (while a player's turn is missing)
     */
    private boolean startNetworkTurns(long currentFrame, @NotNull TurnExchange exchange) {
        SyncRing ring = this.syncRing;
        int firstCommand = this.history.size();

        // A start step that has to wait must not make record 1 again. The game start queues the Sync command of record 1.
        if (ring != null && ring.getUpdates() == 0) {
            this.updateSync();
            this.outgoingTurn.startSync(ring);
        }

        List<PeerTurn> turns = exchange.exchange(this.turnsInTransit);

        if (this.takeLocalDeparture(exchange)) {
            return false;
        }

        if (turns == null) {
            this.onTurnMissing();

            return false;
        }

        this.onTurnsReceived(turns);

        for (PeerTurn turn : turns) {
            this.syncMonitor.check(turn, (int) currentFrame);
            this.record(turn.getTurn(), turn.getPeer().getNumber(), currentFrame);
        }

        this.onTurnStepExecuted();

        if (ring != null && ring.getUpdates() == 1) {
            this.updateSync();
        }

        this.networkStarted          = true;
        this.startupTurnCommandCount = this.history.size() - firstCommand;

        return true;
    }

    /**
     * Ends the game once the transport reports the local participant's departure ({@link GameEnd#LEFT_NETWORK}) and keeps the departure.
     *
     * @param exchange the turn exchange of the receive just made
     * @return {@code true} if the local participant left the network session, {@code false} while it takes part
     */
    private boolean takeLocalDeparture(@NotNull TurnExchange exchange) {
        PeerDeparture departure = exchange.getTransport().getLocalDeparture();

        if (departure == null) {
            return false;
        }

        this.endByLocalDeparture(departure, LAN_LOG_LABEL);

        return true;
    }

    /**
     * Ends the game with the local participant's departure from the network session ({@link GameEnd#LEFT_NETWORK}) and keeps the departure.
     *
     * @param departure the local participant's departure
     * @param label     the log label of the game's network
     */
    private void endByLocalDeparture(@NotNull PeerDeparture departure, @NotNull String label) {
        if (this.localDeparture == null) {
            LOGGER.info("{0} LEFT NETWORK: {1}", label, departure);
        }

        this.localDeparture = departure;

        Game state = this.game;

        if (state != null) {
            state.end(GameEnd.LEFT_NETWORK);
        }
    }

    /**
     * Finds the local participant's departure from a session game's network session: its own leave ({@link #leaveNetwork()}), or its drop by the
     * others among the session's departures.
     *
     * @param status the session's status
     * @return the departure, or {@code null} while the local participant takes part
     */
    private @Nullable PeerDeparture findSessionDeparture(@NotNull SessionStatus status) {
        NativePeerIds ids = this.peerIds;

        if (this.sessionLeave != null || ids == null) {
            return this.sessionLeave;
        }

        for (PeerDeparture departure : status.getDepartures()) {
            if (departure.getPeer() == ids.getLocalPeer()) {
                return departure;
            }
        }

        return null;
    }

    /**
     * Runs a session game's exchange before a game loop: ends the game once the local participant left the session, and at a turn step sends the
     * outgoing turn to the session's outgoing sink ({@link #submitSessionTurn}). The session decides whether the loop runs, so the exchange
     * never waits.
     *
     * @param status the session's status
     * @return {@code true} if the loop may run, {@code false} once the local participant left the session
     */
    private boolean exchangeSessionTurn(@NotNull SessionStatus status) {
        GameSpeed timing = this.timing;
        PeerDeparture departure = this.findSessionDeparture(status);

        this.takeWaitPolicy();

        if (departure != null) {
            this.endByLocalDeparture(departure, SESSION_LOG_LABEL);

            return false;
        }

        if (timing == null || timing.isTurnStepDue()) {
            this.submitSessionTurn(this.outgoingTurn.send());
        }

        return true;
    }

    /**
     * Submits a sent turn of a session game to the session's outgoing sink, walked by the command lengths ({@link ReplayCommandUtils#walk}): each
     * command as the local player's with its type byte and payload; the Sync and Keep Alive commands are not submitted. A command that has no
     * dispatcher case or does not fit the turn ends the turn. An observer submits nothing.
     *
     * @param turn the sent turn
     */
    private void submitSessionTurn(byte @NotNull [] turn) {
        CommandSink outgoing = this.sessionOutgoing;
        Game state = this.game;

        if (outgoing == null || state == null || this.isLocalObserver()) {
            return;
        }

        org.fogofwarlabs.sc4j.engine.player.Player player = state.getEngineGame().getPlayer(this.localSlot);

        ReplayCommandUtils.walk(turn, 0, turn.length, (data, offset, length) -> {
            int typeId = Byte.toUnsignedInt(data[offset]);

            if (typeId != OutgoingTurnBuffer.SYNC_COMMAND && typeId != ReplayCommandIds.KEEP_ALIVE) {
                outgoing.submit(player, this.findTurnCommandType(typeId), Arrays.copyOfRange(data, offset + 1, offset + length));
            }
        });
    }

    /**
     * @param typeId the command type byte
     * @return the carrier of the outgoing commands of the type, created at its first use
     */
    private @NotNull TurnCommandType findTurnCommandType(int typeId) {
        TurnCommandType type = this.turnCommandTypes[typeId];

        if (type == null) {
            type = new TurnCommandType(typeId);

            this.turnCommandTypes[typeId] = type;
        }

        return type;
    }

    /**
     * Records a turn step of a session game: notes the present senders for the Dynamic Turn Rate rules, records each turn's commands in turn
     * order with the sender's network player ID, the peer's number ({@link ReplayCommandUtils#walk}; the Sync and Keep Alive commands are not
     * recorded), at the frame about to execute, and counts the step for the pause rule. The commands of a recorded type go to the history,
     * which the replay session runs; the others run here, as a received turn's do.
     *
     * @param turns        the step's turns in execution order, one of every present player, each peer the sender's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if a turn holds a command this session executes outside the command stream
     */
    public void recordTurnStep(@NotNull List<@NotNull PeerTurn> turns, long currentFrame) {
        this.onTurnsReceived(turns);

        for (PeerTurn turn : turns) {
            this.record(turn.getTurn(), turn.getPeer().getNumber(), currentFrame);
        }

        this.onTurnStepExecuted();
    }

    /**
     * Tells the Dynamic Turn Rate rules that a turn step misses a turn.
     */
    private void onTurnMissing() {
        DynamicTurnRate rules = this.dynamicTurnRate;

        if (rules != null) {
            rules.onTurnMissing();
        }
    }

    /**
     * Notes whether the local player is the present player with the lowest network player ID below {@code 8} among the senders of a completed
     * turn step, and tells the Dynamic Turn Rate rules, before the step's commands run.
     *
     * @param turns the step's turns
     */
    private void onTurnsReceived(@NotNull List<PeerTurn> turns) {
        DynamicTurnRate rules = this.dynamicTurnRate;
        int lowest = PlayerTable.PLAYABLE_PLAYER_SLOTS;

        for (PeerTurn turn : turns) {
            int playerId = turn.getPeer().getNumber();

            if (playerId >= 0 && playerId < lowest) {
                lowest = playerId;
            }
        }

        this.lowestPresentPlayer = lowest == this.localPlayerId;

        if (rules != null) {
            rules.onTurnReceived();
        }
    }

    /**
     * Checks a player's Sync command against the local record it names: the sync check of {@link #syncMonitor}, which reports a mismatch
     * ({@link #logSyncMismatch}) without dropping the sender. An observer's turns are not checked, since its records take its own slot masks
     * ({@link SyncChecksumUtils#calculateSlotMasks}).
     *
     * @param received the player's received turn, the peer its network player ID
     * @return the mismatch of the Sync command ({@link SyncRing#findMismatch}), or {@code null} if the turn matches, has no leading Sync command or comes from no record or an observer
     */
    private @Nullable SyncMismatch checkSyncTurn(@NotNull PeerTurn received) {
        SyncRing ring = this.syncRing;
        byte[] turn = received.getTurn();

        if (ring == null || ring.getUpdates() == 0 || this.isLocalObserver() || turn.length < OutgoingTurnBuffer.SYNC_COMMAND_LENGTH ||
            turn[0] != OutgoingTurnBuffer.SYNC_COMMAND) {
            return null;
        }

        int recordSlot = this.findSlot(received.getPeer().getNumber());

        if (recordSlot < 0) {
            return null;
        }

        return ring.findMismatch(received.getPeer(), turn, this.commandSlots[recordSlot]);
    }

    /**
     * Logs a Sync mismatch: one by one up to {@link #MISMATCH_LOG_FIRST}, then one in {@link #MISMATCH_LOG_INTERVAL}, and the local record's hash
     * inputs for the first {@link #MISMATCH_DETAIL_FIRST}. The first mismatch also writes the desync dump ({@link DesyncReport#writeSyncMismatch}).
     *
     * @param mismatch   the mismatch, whose received payload is the sent Sync command
     * @param frame      the frame about to execute
     * @param mismatches the mismatches so far, this one included
     */
    private void logSyncMismatch(@NotNull SyncMismatch mismatch, int frame, int mismatches) {
        SyncRing ring = this.syncRing;
        byte[] turn = mismatch.getReceivedPayload();
        int playerId = mismatch.getPeer().getNumber();
        int senderSlot = this.commandSlots[this.findSlot(playerId)];
        String failure = ring == null ? null : ring.check(turn, senderSlot);

        // A mismatch comes from the failed checks of the ring.
        if (ring == null || failure == null) {
            return;
        }

        if (mismatches <= MISMATCH_LOG_FIRST || mismatches % MISMATCH_LOG_INTERVAL == 0) {
            LOGGER.warning(String.format("LAN GAME SYNC MISMATCH: frame %d, player %d (slot %d) sent %s, local %s; %d mismatches",
                                         frame, playerId, senderSlot,
                                         HexFormat.of().formatHex(turn, 0, OutgoingTurnBuffer.SYNC_COMMAND_LENGTH), failure,
                                         mismatches));
        }

        if (mismatches <= MISMATCH_DETAIL_FIRST) {
            LOGGER.warning("LAN GAME SYNC MISMATCH DETAIL: frame " + frame + ", local " + ring.describe(turn));
        }

        if (mismatches == 1) {
            Game state = this.syncGame;

            if (state != null) {
                this.desyncReport.writeSyncMismatch(ring, state, mismatch, frame, senderSlot, failure);
            }
        }
    }

    /**
     * Receives a desync that the network session of a session game detected, as a {@link DesyncListener}: counts it with the Sync mismatches
     * ({@link #getSyncMismatches()}) and logs it one by one up to {@link #MISMATCH_LOG_FIRST}, then one in {@link #MISMATCH_LOG_INTERVAL}. The
     * first desync writes the desync dump of the current state and this machine's kept state hashes ({@link #getDesyncReport()},
     * {@link #getSessionHashes()}).
     *
     * @param mismatch      the detected mismatch
     * @param currentTick   the tick about to run
     * @param mismatchCount the session's desyncs so far, this one included
     */
    public void onSessionDesync(@NotNull SyncMismatch mismatch, int currentTick, int mismatchCount) {
        NativePeerIds ids = this.peerIds;
        int playerId = ids == null ? -1 : ids.getPlayerId(mismatch.getPeer());

        this.sessionMismatches = mismatchCount;

        if (mismatchCount <= MISMATCH_LOG_FIRST || mismatchCount % MISMATCH_LOG_INTERVAL == 0) {
            LOGGER.warning(String.format("SESSION GAME DESYNC: tick %d, player %d, %s; %d mismatches", currentTick, playerId,
                                         mismatch.getDescription(), mismatchCount));
        }

        if (mismatchCount == 1) {
            Game state = this.game;

            if (state != null) {
                this.desyncReport.writeSessionDesync(state, this.sessionHashes, mismatch, currentTick, playerId);
            }
        }
    }

    /**
     * @return the local player's name: its record's, or an observer's name
     */
    private @NotNull String getLocalName() {
        return this.isLocalObserver() ? this.setup.getObserverName(this.localSlot) : this.records[this.localSlot].getName();
    }

    /**
     * Receives the turn in transit, sends the queued turn and appends received commands before the frame advances; a
     * single-player game keeps {@link #LATENCY_TURNS} plus the latency setting in transit ({@link LoopbackTurns}). Once
     * the session started, only a frame whose game loop runs a turn step ({@link GameSpeed#isTurnStepDue()}) exchanges a
     * turn; any other frame runs without one. The drawing before the frame first takes the Sync drawing values when it is
     * the first after a turn step. The first exchange of a single-player game makes the Sync records of the game start
     * (record 1, whose Sync command it queues, and the startup turn step's record 2). A session game ({@link #attachSession}) sends the outgoing
     * turn of a turn step to the session's outgoing sink and never waits; the session's inputs record its turn steps ({@link #recordTurnStep}).
     * <p>
     * The frame does not run in a network game while a player's turn is missing, or once the local participant left the network session, which
     * ends the game with {@link GameEnd#LEFT_NETWORK}.
     *
     * @param currentFrame the frame about to execute
     * @return {@code true} if the frame may run, {@code false} otherwise
     * @throws UnsupportedOperationException if a received turn holds a command this session executes outside the command stream
     */
    public boolean exchangeTurn(long currentFrame) {
        GameSpeed timing = this.timing;

        this.updateSyncDrawing();

        // A game the local participant left runs no further frame.
        if (this.localDeparture != null) {
            return false;
        }

        SessionStatus status = this.sessionStatus;

        if (status != null) {
            return this.exchangeSessionTurn(status);
        }

        if (timing != null && !timing.isTurnStepDue()) {
            return true;
        }

        TurnExchange exchange = this.turnExchange;

        if (exchange != null) {
            return this.exchangeNetworkTurn(currentFrame, exchange);
        }

        SyncRing ring = this.syncRing;
        Game state = this.syncGame;

        // The game start queues the Sync command of record 1, and the startup turn step makes record 2.
        if (ring != null && state != null && ring.getUpdates() == 0) {
            this.updateSync();
            this.outgoingTurn.startSync(ring);
            this.updateSync();
        }

        byte[] received = this.loopbackTurns.exchangeTurn(LATENCY_TURNS + this.latency);

        // The turn step's record is made after its commands executed (onCommandsExecuted); without that call the records
        // stay those of the game start.
        if (ring != null && state != null && !ring.isSampled()) {
            ring.sampleDrawing(state);
        }

        this.record(received, HUMAN_PLAYER_ID, currentFrame);
        this.onTurnStepExecuted();

        return true;
    }

    /**
     * Records one player's received turn, walked by the command lengths ({@link ReplayCommandUtils#walk}): each command of
     * a recorded type goes to the history with the player's network player ID; the Sync and Keep Alive commands are not recorded. A command
     * that has no dispatcher case or does not fit the turn ends the turn: it and the commands after it are dropped.
     *
     * @param received     the player's received turn
     * @param playerId     the player's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if this session executes a walked command outside the command stream
     */
    private void record(byte @NotNull [] received, int playerId, long currentFrame) {
        ReplayCommandUtils.walk(received, 0, received.length,
                                (turn, offset, length) -> this.recordCommand(turn, offset, length, playerId, currentFrame));
    }

    /**
     * Records one walked command of a player's received turn.
     *
     * @param turn         the player's received turn
     * @param offset       the offset of the command's type byte
     * @param length       the command length, type byte included
     * @param playerId     the player's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if this session executes the command outside the command stream
     */
    private void recordCommand(byte @NotNull [] turn, int offset, int length, int playerId, long currentFrame) {
        int typeId = Byte.toUnsignedInt(turn[offset]);
        byte[] payload = Arrays.copyOfRange(turn, offset + 1, offset + length);

        if (ReplayWriter.isRecorded(typeId, payload.length)) {
            synchronized (this.replayLock) {
                this.history.add(new ReplayCommand(currentFrame, playerId, typeId, payload));
            }
        } else if (typeId == ReplayCommandIds.PAUSE || typeId == ReplayCommandIds.RESUME) {
            this.executePause(typeId, this.findCommandSlot(playerId));
        } else if (typeId == ReplayCommandIds.RESTART_GAME) {
            this.executeRestartGame();
        } else if (typeId == ReplayCommandIds.SAVE_GAME || typeId == ReplayCommandIds.LOAD_GAME) {
            this.executeSavedGameCommand(typeId, payload, playerId);
        } else if (typeId == ReplayCommandIds.LATENCY) {
            this.executeLatency(payload, playerId);
        } else if (typeId == ReplayCommandIds.TURN_RATE) {
            this.executeTurnRate(payload);
        } else if (typeId == ReplayCommandIds.DYNAMIC_TURN_RATE) {
            this.executeDynamicTurnRate(payload, playerId);
        } else if (typeId != OutgoingTurnBuffer.SYNC_COMMAND && typeId != ReplayCommandIds.KEEP_ALIVE) {
            throw Exceptions.newUnsupportedOperationException(
                    "The received turn executes command 0x{0}, which this session handles outside the command stream.",
                    HexFormat.of().withUpperCase().toHexDigits((byte) typeId)
            );
        }
    }

    /**
     * Retains the first outcome screen made due by the completed live frame ({@link #retainOutcome}).
     *
     * @param game the game after the frame
     * @return the retained outcome: {@code 0} none, {@code 2} defeat screen, {@code 3} victory screen
     */
    public int updateOutcome(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        return this.retainOutcome(triggers == null ? 0 : triggers.getOutcomeDisplay());
    }

    /**
     * Retains the first outcome screen presented to the local player, such as the outcome of a confirmed tick that the presentation sink takes
     * ({@link PresentationSink#presentOutcome}); a later one changes nothing.
     *
     * @param outcome the presented outcome: {@code 0} none, {@code 2} defeat screen, {@code 3} victory screen
     * @return the retained outcome
     */
    public int retainOutcome(int outcome) {
        if (this.localOutcome == 0 && outcome != 0) {
            this.localOutcome = outcome;
        }

        return this.localOutcome;
    }

    /**
     * Writes the played game as a replay with chat records merged in frame order: the executed commands, in a session game those of the
     * confirmed ticks ({@link #recordConfirmedCommands}) with the frames up to the last confirmed tick ({@link #recordConfirmedFrames}). The
     * commands and chat lines are copied under the lock their appends take; another thread may write the replay while the game runs. A game
     * with a speed override ({@link MeleeGameSetup#getSpeedOverrideIndex}) keeps it in the replay's {@code XSPD} section, and a team game its
     * room slot races in the {@code XTSR} section ({@link #getTeamSlotRaces}), which its playback takes. The replay sections of the started
     * game ({@link Game#setReplaySection}) follow as mod sections ({@link ReplayWriter#addModSection}).
     *
     * @param frames      the number of completed frames; a session game writes at most those of its last confirmed tick
     * @param unixSeconds the save time for the {@code GCFG} block
     * @return the replay file bytes
     * @throws IllegalStateException if the sections may take more than a replay file holds
     */
    public byte @NotNull [] writeReplay(long frames, long unixSeconds) {
        byte[][] names = this.readNameBytes();
        List<ReplayCommand> recorded;
        long recordedFrames;

        synchronized (this.replayLock) {
            int chat = 0;

            recordedFrames = Math.min(frames, this.confirmedFrames);

            recorded = new ArrayList<>(this.recordedCommands.size() + this.chatRecords.size());

            for (ReplayCommand command : this.recordedCommands) {
                while (chat < this.chatRecords.size() && this.chatRecords.get(chat).getFrame() < command.getFrame()) {
                    recorded.add(this.chatRecords.get(chat++));
                }

                recorded.add(command);
            }

            recorded.addAll(this.chatRecords.subList(chat, this.chatRecords.size()));
        }

        ReplayWriter writer = new ReplayWriter(this.buildHeader(recordedFrames, false), ReplayWriter.encodeCommands(recorded),
                                               this.setup.getMapData(), ReplayWriter.encodeNames(names), new byte[ReplayWriter.SKIN_SIZE],
                                               this.getLimits(), ReplayWriter.CURRENT_FIX_FLAGS,
                                               PlayerColorRows.encodeCustomColors(this.setup.getResolvedCustomColors()),
                                               ReplayWriter.encodeVersionBlock(GameRulesVersion.CURRENT_BUILD, unixSeconds),
                                               this.setup.getSpeedOverrideIndex());
        int[] teamSlotRaces = this.getTeamSlotRaces();
        Game running = this.game;

        if (teamSlotRaces != null) {
            writer.setTeamSlotRaces(teamSlotRaces);
        }

        if (running != null) {
            for (Map.Entry<String, byte[]> section : running.getReplaySections().entrySet()) {
                writer.addModSection(section.getKey(), section.getValue());
            }
        }

        return writer.write();
    }

    /**
     * Reads the game's name table: the records' name bytes in slot order. Outside a game loaded from a saved game, a human's
     * entry holds its network name cut to the entry on whole characters ({@link TerminatedStringUtils#cutWholeCharacters}), as
     * the room names the slot of a network player; the other records keep their name bytes.
     *
     * @return the name bytes of every player slot
     */
    private byte @NotNull [] @NotNull [] readNameBytes() {
        byte[][] names = new byte[PlayerTable.PLAYER_SLOTS][];
        boolean lobbyNames = this.setup.getSavedHeader() == null;

        for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
            MeleeGameSetup.PlayerRecord record = this.records[slot];

            names[slot] = lobbyNames && record.getType() == PlayerTypes.HUMAN
                          ? TerminatedStringUtils.cutWholeCharacters(record.getNameBytes(), ReplayWriter.NAME_RECORD_SIZE)
                          : record.getNameBytes();
        }

        return names;
    }

    /**
     * Builds the header of the resolved game setup, or updates the frame count and seed of a retained saved-game header. The records'
     * names are the single-byte conversion of a written replay's header, except that the header of the game's start holds
     * the game's player table, where a computer's record keeps its nation name's bytes
     * ({@link ReplayHeaderBuilder#setPlayerTableName}) and a human's record its UTF-8 network name cut on whole characters
     * ({@link ReplayHeaderBuilder#setPlayerTableNetworkName}). Every record names its own slot; the game start gives a team
     * game's humans their team leader's slot. The counters hold the game information's present player count and created
     * flag ({@link MeleeGameSetup#getPlayersCurrent}, {@link MeleeGameSetup#isJoinedGame}), and the melee unit flags those of
     * the map in every game type ({@link MeleeGameSetup#getMeleeUnitPlayers}).
     *
     * @param frames      the frame count the header stores
     * @param playerTable whether the header holds the game's player table (the header of the game's start)
     * @return the header bytes
     */
    private byte @NotNull [] buildHeader(long frames, boolean playerTable) {
        byte[] savedHeader = this.setup.getSavedHeader();

        if (savedHeader != null) {
            ByteBuffer fields = ByteBuffer.wrap(savedHeader).order(ByteOrder.LITTLE_ENDIAN);

            fields.putInt(ReplayHeaderBuilder.FRAMES_OFFSET, (int) frames);
            fields.putInt(ReplayHeaderBuilder.SEED_OFFSET, this.seed);

            return savedHeader;
        }

        int gameState = this.setup.isJoinedGame() ? HEADER_JOINED_GAME_STATE : HEADER_CREATED_GAME_STATE;

        // The host name field holds a network game's name or a single-player game's human, the game name field a network
        // game's human; each text field is written once.
        String gameName = this.setup.getNetworkGameName();
        ReplayHeaderBuilder header = new ReplayHeaderBuilder()
                .setEngine(this.setup.isExpansion() ? HEADER_ENGINE_BROOD_WAR : HEADER_ENGINE_STARCRAFT)
                .setFrames(frames)
                .setCampaignMission(this.setup.getCampaignMission())
                .setSeed(this.seed)
                .setHostName(gameName != null ? gameName : this.setup.getHumanName())
                .setMapSize(this.setup.getMap().getWidth(), this.setup.getMap().getHeight())
                .setCounts(this.setup.getPlayersCurrent(), this.setup.getStartSlots().size(), this.setup.getSpeed(), gameState)
                .setGameType(this.setup.getGameType(), this.setup.getSubType())
                .setTileset(this.setup.getMap().getTileset(), HEADER_SAVED_FLAG, HEADER_COMPUTER_COUNT)
                .setNames(gameName != null ? this.setup.getHumanName() : "", this.setup.getScenarioName())
                .setGameOptions(this.setup.getTemplate().encode())
                .setColors(this.colors)
                .setMeleeUnitPlayers(this.setup.getMeleeUnitPlayers());

        if (gameName != null) {
            header.setTurnRate(this.setup.getNetworkTurnRate());
        }

        for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
            MeleeGameSetup.PlayerRecord record = this.records[slot];

            header.setPlayer(slot, slot, record.getPlayerId(), record.getType(), record.getRace(), record.getTeam(), record.getName());

            if (playerTable && record.getType() == PlayerTypes.COMPUTER) {
                header.setPlayerTableName(slot, record.getNameBytes());
            } else if (playerTable && record.getType() == PlayerTypes.HUMAN) {
                header.setPlayerTableNetworkName(slot, record.getNameBytes());
            }
        }

        return header.build();
    }
}
