package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnExchange;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyState;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.session.setup.SavedGamePlayers;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanPresenceInformation;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPacket;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.SavedGame;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntSupplier;

/**
 * Runs the lobby of a LAN room over a {@link ProviderSession}: the lobby table, the lobby messages, the pending commands and the turn steps.
 * The lobby table holds the records of the twelve room slots: eight player slots and four observer slots. The host builds the lobby of a new
 * or saved game, places the players and sends the settings; a joiner receives the settings before it enters the lobby.
 * <p>
 * A completed turn step flushes the pending commands, advances the start countdown, sends the next turn and executes the received commands.
 * Slot requests and the ready room's ready command travel as commands in the turns; chat and map transfers travel as lobby messages.
 */
public final class LanLobby implements ScrGameRoom {
    /**
     * The minimum time between two lobby turn steps, in milliseconds.
     */
    public static final int STEP_INTERVAL = 50;
    /**
     * The time without a completed lobby turn after which the lobby times out, in milliseconds.
     */
    public static final int TIMEOUT = 20000;
    /**
     * The lobby protocol version the host requires in the joined-game command, a 16-bit number read from the resource
     * {@code lan-lobby.properties} next to this class ({@code 5} in the SC:R mod, as in StarCraft: Remastered). A host refuses a joiner with another
     * version. A mod built from the SC:R mod's sources may set its own version there; a mod whose game extensions provide memory
     * ({@link ScrGameExtensionUtils#providesMemory()}) or that has simulation extensions ({@link ScrSimulationExtensionUtils#hasExtensions()})
     * must set a version other than {@code 5}.
     */
    public static final int JOIN_VERSION = readJoinVersion();
    /**
     * The turns in transit (the provider's value clamped to {@code 2..8}; {@code 2} on a LAN).
     */
    public static final int TURNS_IN_TRANSIT = 2;
    /**
     * The least number of lobby steps of the start countdown.
     */
    public static final int START_COUNTDOWN = 120;
    /**
     * Briefing state: no ready room.
     */
    public static final int BRIEFING_NONE = 0;
    /**
     * Briefing state: the ready room runs.
     */
    public static final int BRIEFING_RUNNING = 1;
    /**
     * Briefing state: the local player pressed Start and waits for the others.
     */
    public static final int BRIEFING_READY = 2;

    /**
     * The size of a force name in message {@code 0x4b}.
     */
    public static final int FORCE_NAME_SIZE = 0x1E;
    /**
     * The slot byte of a color or race request that names the sender's own slot.
     */
    public static final int OWN_SLOT = 8;

    /**
     * The size of a player's block in the joined-game command and the slot table message.
     */
    static final int PLAYER_BLOCK_SIZE = 350;
    /**
     * The number of network player ID values in one byte.
     */
    static final int PLAYER_ID_COUNT = 0x100;

    private static final @NotNull Logger LOGGER = Logger.of(LanLobby.class);

    /**
     * The mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The mask of an unsigned WORD.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The resource next to this class that holds the lobby settings a mod may change.
     */
    private static final @NotNull String LOBBY_SETTINGS_RESOURCE = "lan-lobby.properties";
    /**
     * The key of {@link #JOIN_VERSION} in the lobby settings.
     */
    private static final @NotNull String JOIN_VERSION_KEY = "joinVersion";
    /**
     * The lobby protocol version of the SC:R mod and StarCraft: Remastered.
     */
    private static final int SCR_JOIN_VERSION = 5;

    /**
     * The ready command of the ready room ({@code 0x54}, handled inline by the lobby dispatcher).
     */
    private static final int READY_COMMAND = ReplayCommandIds.BRIEFING_START;
    /**
     * The move request {@code 0x38} (the replay command list names the id voice enable).
     */
    private static final int MOVE_REQUEST_COMMAND = ReplayCommandIds.VOICE_ENABLE;
    /**
     * The host's slot state command {@code 0x44} (the replay command list names the id melee team).
     */
    private static final int SLOT_STATE_COMMAND = ReplayCommandIds.MELEE_TEAM;
    /**
     * A color request {@code {slot, color}}.
     */
    private static final int COLOR_REQUEST_COMMAND = 0x67;
    /**
     * The host's color of a slot {@code {slot, color}}.
     */
    private static final int COLOR_COMMAND = 0x68;
    /**
     * The host's lobby data.
     */
    private static final int LOBBY_DATA_COMMAND = 0x69;

    /**
     * The sizes of the lobby commands: no, one or two argument bytes, the move request, slot change, new net player, saved data.
     */
    private static final int NO_ARGUMENT_COMMAND_SIZE = 1;
    private static final int ONE_ARGUMENT_COMMAND_SIZE = 2;
    private static final int TWO_ARGUMENT_COMMAND_SIZE = 3;
    private static final int MOVE_REQUEST_SIZE = 4;
    private static final int SLOT_COMMAND_SIZE = 6;
    private static final int NEW_NET_PLAYER_SIZE = 8;
    private static final int SAVED_DATA_SIZE = 13;
    /**
     * The lobby data command: the id and the {@code 153} lobby data bytes.
     */
    private static final int LOBBY_DATA_COMMAND_SIZE = 1 + LobbyTable.LOBBY_DATA_SIZE;
    /**
     * The joined-game command: the id, the {@code 13} bytes of fields and the player's block.
     */
    private static final int JOIN_COMMAND_FIELDS_SIZE = 13;
    private static final int JOIN_COMMAND_SIZE = 1 + JOIN_COMMAND_FIELDS_SIZE + PLAYER_BLOCK_SIZE;

    /**
     * The joined-game command layout: lobby slot, record slot, random state, flags WORD, WORD, version WORD, flag byte, block.
     */
    private static final int JOIN_ROOM_SLOT_OFFSET = 1;
    private static final int JOIN_RECORD_SLOT_OFFSET = 2;
    private static final int JOIN_RANDOM_STATE_OFFSET = 3;
    private static final int JOIN_FLAGS_OFFSET = 7;
    private static final int JOIN_SECOND_WORD_OFFSET = 9;
    private static final int JOIN_VERSION_OFFSET = 11;
    private static final int JOIN_FLAG_BYTE_OFFSET = 13;
    private static final int JOIN_BLOCK_OFFSET = 14;
    /**
     * The bits of the flags WORD the host keeps, and the bit the flag byte sets.
     */
    private static final int JOIN_FLAGS_MASK = 0xFF03;
    private static final int JOIN_FLAG_BYTE_BIT = 0x100;

    /**
     * The offset of a lobby command's second argument byte.
     */
    private static final int SECOND_ARGUMENT_OFFSET = 2;
    /**
     * The new net player command layout: network player ID, then three version WORDs.
     */
    private static final int NEW_NET_PLAYER_VERSIONS_OFFSET = 2;
    private static final int PLAYER_VERSION_WORDS = 3;
    /**
     * The version states of a player index: no versions yet, versions held (the player joined), the player left.
     */
    private static final int VERSIONS_NONE = 0;
    private static final int VERSIONS_PRESENT = 1;
    private static final int VERSIONS_LEFT = 2;
    /**
     * The slot change command layout: slot, network player ID, type, race, force.
     */
    private static final int SLOT_COMMAND_PLAYER_OFFSET = 2;
    private static final int SLOT_COMMAND_TYPE_OFFSET = 3;
    private static final int SLOT_COMMAND_RACE_OFFSET = 4;
    private static final int SLOT_COMMAND_FORCE_OFFSET = 5;
    /**
     * The move request layout: force, observer flag, slot of the request.
     */
    private static final int MOVE_REQUEST_OBSERVER_OFFSET = 2;
    private static final int MOVE_REQUEST_SLOT_OFFSET = 3;
    /**
     * The saved data layout: the seed, then the eight per-slot bytes.
     */
    private static final int SAVED_DATA_SLOTS_OFFSET = 1 + Integer.BYTES;

    /**
     * The lobby messages (class {@code 1}).
     */
    static final int MESSAGE_PLAYER_INFORMATION = 0x3A;
    private static final int MESSAGE_PLAYER_JOINED = 0x49;
    private static final int MESSAGE_FORCE_NAMES = 0x4B;
    private static final int MESSAGE_CHAT = 0x4C;
    private static final int MESSAGE_REFUSAL = 0x4E;
    private static final int MESSAGE_MAP_TRANSFER = 0x4F;
    private static final int MESSAGE_SETTINGS_END = 0x50;
    private static final int MESSAGE_SLOT_TABLE = 0x5E;
    /**
     * The message targets: every player including the local one, every other player.
     */
    private static final int ALL_PLAYERS = -1;
    private static final int OTHER_PLAYERS = -2;

    /**
     * The player information message {@code 0x3a}: size, region and name offsets, name limit with its NUL.
     */
    private static final int PLAYER_INFORMATION_SIZE = 0x196;
    private static final int PLAYER_INFORMATION_REGION_OFFSET = 0x6A;
    static final int PLAYER_INFORMATION_NAME_OFFSET = 0xCE;
    private static final int PLAYER_INFORMATION_NAME_LIMIT = 100;
    /**
     * The size of the player joined message {@code 0x49}: the id and the player DWORD.
     */
    private static final int PLAYER_JOINED_SIZE = 1 + Integer.BYTES;
    /**
     * The size of the refusal message {@code 0x4e}: the id and the reason.
     */
    private static final int REFUSAL_MESSAGE_SIZE = 2;
    /**
     * The size of the header of the map transfer message {@code 0x4f}: the message ID and the WORD length.
     */
    private static final int MAP_TRANSFER_HEADER_SIZE = 3;
    private static final int MAP_TRANSFER_LENGTH_OFFSET = 1;
    /**
     * The bytes of the provider's largest message the game keeps out of a map transfer message.
     */
    static final int MAP_TRANSFER_RESERVE = 4;
    /**
     * The transfer bytes the lobby logs of a message.
     */
    private static final int LOGGED_TRANSFER_BYTES = 16;
    /**
     * The slot table message {@code 0x5e}: the network player ID and its block, padded to {@code 352} bytes.
     */
    private static final int SLOT_TABLE_SIZE = 0x160;
    private static final int SLOT_TABLE_BLOCK_OFFSET = 2;
    /**
     * The order in which the host sends the slot tables to a new player: slots {@code 7..0}, then the observers.
     */
    private static final int @NotNull [] SLOT_TABLE_ORDER = {7, 6, 5, 4, 3, 2, 1, 0, 8, 9, 10, 11};

    /**
     * Diagnostics: the unknown lobby commands reported at most.
     */
    private static final int UNKNOWN_COMMAND_REPORTS = 20;
    /**
     * The last sent download percent while none counts as sent ({@code 0x3d}): the next percent then goes out.
     */
    private static final int DOWNLOAD_UNKNOWN = 0xFF;
    /**
     * The highest download percent a {@code 0x3d} command carries; a received percent above it reads {@code 0}.
     */
    private static final int MAXIMUM_DOWNLOAD_PERCENT = 100;
    /**
     * The copies of a boot's refusal message.
     */
    private static final int BOOT_REFUSAL_COPIES = 3;
    /**
     * The provider departure reason of a booted player.
     */
    private static final int BOOT_DROP_REASON = 3;
    /**
     * The force byte of a move request {@code 0x38} to the observers, which names no force.
     */
    private static final int NO_FORCE = 0xFF;
    /**
     * The countdown steps reserved before the saved data phase.
     */
    private static final int COUNTDOWN_DISPLAY_STEPS = 4;
    /**
     * The times the start countdown covers the turns in transit before its display steps.
     */
    private static final int COUNTDOWN_TRANSIT_ROUNDS = 2;
    /**
     * The countdown steps past the turns in transit at which the host queues the saved data.
     */
    private static final int SAVED_DATA_STEPS = 2;
    /**
     * The initial capacity of a flushed turn.
     */
    private static final int TURN_CAPACITY = 256;
    /**
     * The milliseconds of a second, for the default seed source.
     */
    private static final long MILLISECONDS_PER_SECOND = 1000L;

    /**
     * What the host supplies to open a lobby: the lobby table with the map's game settings message and the initial records, the map's force
     * names and the saved game a lobby loads.
     */
    public static final class Setup {
        /**
         * Creates a {@link Setup} instance of the host's lobby from a map and game options: the lobby table of the map
         * ({@link LobbyTable#create}) in which the host takes a slot like every joining player ({@link LobbyTable#placePlayer}), and under
         * Use Map Settings the map's force names ({@link LobbyTable#readForceNames}).
         *
         * @param map         the scenario
         * @param options     the game options
         * @param hostName    the host's name
         * @param mapFileName the map file name
         * @param mapFileSize the map file size
         * @param mapChecksum the map checksum
         * @return the created {@link Setup} instance
         * @throws IllegalArgumentException if the map has no open slot for the host
         */
        public static @NotNull Setup create(@NotNull ChkFile map, @NotNull RoomGameOptions options,
                                            @NotNull String hostName,
                                            @NotNull String mapFileName, int mapFileSize, int mapChecksum) {
            LobbyTable table = LobbyTable.create(map, options);
            int hostSlot = table.placePlayer(options, new boolean[LobbyTable.RECORDS], null, null, LobbyTable.HOST_PLAYER_ID, hostName, 0, 0);

            if (hostSlot < 0) {
                throw Exceptions.newIllegalArgumentException("The map has no open slot for the host in this game type.");
            }

            Setup setup = new Setup(table, mapFileName, mapFileSize, mapChecksum);

            // The force names go out when Use Map Settings holds.
            if (options.isUseMapSettings()) {
                setup = setup.withForceNames(LobbyTable.readForceNames(map));
            }

            return setup;
        }

        /**
         * Creates a {@link Setup} instance of a saved game lobby from the map settings and the resolved records of a saved game
         * ({@link SavedGame#getRecords()}).
         * <ul>
         * <li>Neither a team game nor Use Map Settings: the saved humans' records become open slots packed from slot
         * {@code 0} in slot order, followed by the computer, rescuable and neutral records (types {@code 3}, {@code 4},
         * {@code 5} and {@code 7}; a computer is type {@code 5} again), each of which keeps its own saved slot.</li>
         * <li>A team game or Use Map Settings: every slot in place from the saved lobby types (a human becomes open, an
         * open slot closed) and races; team forces from the team layout, Use Map Settings forces from the map; the
         * occupied slots keep their own saved slot.</li>
         * </ul>
         * Every record has no network player ID; the template is the table ({@link LobbyTable#createWithTemplate}); the observer slots are
         * closed. The host then takes its slot like every joining player of the saved game ({@link LobbyTable#placePlayer}).
         *
         * @param savedGame   the host's saved game
         * @param hostName    the host's name
         * @param mapFileName the map file name
         * @param mapFileSize the map file size, {@code 0} without the file
         * @param mapChecksum the map checksum, {@code 0} without the file
         * @return the created {@link Setup} instance
         * @throws IllegalArgumentException if the host has no slot
         */
        public static @NotNull Setup createSaved(@NotNull SavedGame savedGame,
                                                 @NotNull String hostName,
                                                 @NotNull String mapFileName, int mapFileSize, int mapChecksum) {
            MeleeGameSetup saved = savedGame.getSetup();
            RoomGameOptions options = savedGame.getOptions();
            MeleeGameSetup.PlayerRecord[] resolved = savedGame.getRecords();
            SaveGameInformation information = savedGame.getInformation();
            Setup base = create(saved.getMap(), options, hostName, mapFileName, mapFileSize, mapChecksum);
            int[] lobbyTypes = saved.getLobbyTypes();
            int[] slotRaces = saved.getResolvedSlotRaces();
            MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[LobbyTable.RECORDS];
            byte[] savedSlots = new byte[LobbyTable.RECORDS];
            byte[] savedRaces = new byte[LobbyTable.RECORDS];

            Arrays.fill(savedSlots, (byte) LobbyTable.NO_SAVED_SLOT);

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slotRaces != null; slot++) {
                savedRaces[slot] = (byte) slotRaces[slot];
            }

            if (LobbyTable.isSavedInPlace(options)) {
                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    int lobbyType = lobbyTypes == null ? 0 : lobbyTypes[slot];
                    int type = lobbyType == PlayerTypes.HUMAN ? LobbyTable.TYPE_OPEN
                                                              : lobbyType == LobbyTable.TYPE_OPEN ? PlayerTypes.CLOSED : lobbyType;
                    int force = options.isUseMapSettings() ? base.table.getMapForce(slot) : 0;

                    records[slot] = new MeleeGameSetup.PlayerRecord(-1, type, savedRaces[slot] & BYTE_MASK, force, "");

                    if (type != PlayerTypes.NONE && type != LobbyTable.TYPE_OPEN && type != PlayerTypes.CLOSED) {
                        savedSlots[slot] = (byte) slot;
                    }
                }

                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    int teamForce = options.getTeamForce(slot);

                    if (teamForce != 0) {
                        MeleeGameSetup.PlayerRecord record = records[slot];

                        records[slot] = new MeleeGameSetup.PlayerRecord(-1, record.getType(), record.getRace(), teamForce, "");
                    }
                }
            } else {
                int next = 0;

                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    if (resolved[slot].getType() == PlayerTypes.HUMAN) {
                        records[next++] = new MeleeGameSetup.PlayerRecord(-1, LobbyTable.TYPE_OPEN, resolved[slot].getRace(), 0, "");
                    }
                }

                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    int type = resolved[slot].getType() == PlayerTypes.COMPUTER ? PlayerTypes.EITHER_PREFER_COMPUTER : resolved[slot].getType();

                    if (type >= PlayerTypes.RESCUE_PASSIVE && type <= PlayerTypes.EITHER_PREFER_COMPUTER || type == PlayerTypes.NEUTRAL) {
                        records[next]      = new MeleeGameSetup.PlayerRecord(-1, type, resolved[slot].getRace(), 0, resolved[slot].getName());
                        savedSlots[next++] = (byte) slot;
                    }
                }

                while (next < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                    records[next++] = new MeleeGameSetup.PlayerRecord(-1, PlayerTypes.NONE, 0, 0, "");
                }
            }

            for (int slot = PlayerTable.PLAYABLE_PLAYER_SLOTS; slot < LobbyTable.RECORDS; slot++) {
                records[slot] = new MeleeGameSetup.PlayerRecord(-1, PlayerTypes.CLOSED, 0, 0, "");
            }

            LobbyTable table = base.table.createWithTemplate(records, LobbyTable.createSavedLobbyData());

            // The host's own joined-game command takes its slot like any joiner of the saved game.
            int hostSlot = table.placePlayer(options,
                                             new boolean[LobbyTable.RECORDS],
                                             savedSlots, savedRaces,
                                             LobbyTable.HOST_PLAYER_ID, hostName,
                                             information.getRoomSlot(), information.getRecordSlot());

            if (hostSlot < 0) {
                throw Exceptions.newIllegalArgumentException("The saved game has no slot for the host (record slot {0}).",
                                                             information.getRecordSlot());
            }

            Setup setup = new Setup(table, mapFileName, mapFileSize, mapChecksum);

            if (base.forceNames != null) {
                setup = setup.withForceNames(base.forceNames);
            }

            return setup.withSavedGame(information, savedSlots, savedRaces);
        }


        /**
         * The lobby table the host's lobby starts from; a lobby takes a copy.
         */
        private final @NotNull LobbyTable table;

        private final @NotNull String mapFileName;
        private final int mapFileSize;
        private final int mapChecksum;

        private byte @Nullable [] @NotNull [] forceNames;

        /**
         * The host's saved game identity of a lobby that loads a saved game, else {@code null}.
         */
        private @Nullable SaveGameInformation savedGame;
        /**
         * The initial per-slot bytes: the saved slot of each lobby slot, {@link LobbyTable#NO_SAVED_SLOT} for none.
         */
        private byte @NotNull [] savedSlots;
        /**
         * The saved game's lobby races by saved lobby slot: every player of the saved game takes its own.
         */
        private byte @NotNull [] savedRaces;

        /**
         * Creates a {@link Setup} instance.
         *
         * @param tileset        the map tileset
         * @param width          the map width
         * @param height         the map height
         * @param templateTypes  the twelve template types of message {@code 0x4a}
         * @param templateRaces  the twelve template races
         * @param templateOwners the twelve saved template types
         * @param forces         the twelve force bytes of the map (eight force bytes and four more)
         * @param settings       the eight settings bytes (the selectable races)
         * @param lobbyData      the {@code 0x69} command's {@code 153} bytes after its id: the custom color flag, eight bytes that keep the map colors, the eight color locks, the eight slot colors, {@code 128} more bytes
         * @param records        the records of the twelve room slots, the host in its slot
         * @param mapFileName    the map file name
         * @param mapFileSize    the map file size
         * @param mapChecksum    the map checksum ({@code map_crc})
         */
        public Setup(int tileset,
                     int width, int height,
                     byte @NotNull [] templateTypes, byte @NotNull [] templateRaces, byte @NotNull [] templateOwners,
                     byte @NotNull [] forces, byte @NotNull [] settings,
                     byte @NotNull [] lobbyData,
                     @NotNull MeleeGameSetup.PlayerRecord @NotNull [] records,
                     @NotNull String mapFileName, int mapFileSize, int mapChecksum) {
            this(new LobbyTable(tileset,
                                records,
                                LobbyTable.createGameSettings(tileset, width, height, templateTypes, templateRaces, templateOwners, forces, settings),
                                lobbyData),
                 mapFileName, mapFileSize, mapChecksum);
        }

        private Setup(@NotNull LobbyTable table, @NotNull String mapFileName, int mapFileSize, int mapChecksum) {
            this.table = table;

            this.mapFileName = mapFileName;
            this.mapFileSize = mapFileSize;
            this.mapChecksum = mapChecksum;

            this.forceNames = null;

            this.savedGame  = null;
            this.savedSlots = new byte[LobbyTable.RECORDS];
            this.savedRaces = new byte[LobbyTable.RECORDS];

            Arrays.fill(this.savedSlots, (byte) LobbyTable.NO_SAVED_SLOT);
        }

        private Setup(@NotNull Setup base, byte @NotNull [] @NotNull [] forceNames) {
            this(base.table, base.mapFileName, base.mapFileSize, base.mapChecksum);

            this.forceNames = new byte[LobbyTable.FORCES][];

            for (int force = 0; force < LobbyTable.FORCES; force++) {
                this.forceNames[force] = Arrays.copyOf(forceNames[force], FORCE_NAME_SIZE);
            }

            this.savedGame  = base.savedGame;
            this.savedSlots = base.savedSlots.clone();
            this.savedRaces = base.savedRaces.clone();
        }

        private Setup(@NotNull Setup base, @NotNull SaveGameInformation savedGame, byte @NotNull [] savedSlots, byte @NotNull [] savedRaces) {
            this(base.table, base.mapFileName, base.mapFileSize, base.mapChecksum);

            this.forceNames = base.forceNames;

            this.savedGame  = savedGame;
            this.savedSlots = Arrays.copyOf(savedSlots, LobbyTable.RECORDS);
            this.savedRaces = Arrays.copyOf(savedRaces, LobbyTable.RECORDS);
        }

        /**
         * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots)
         * @return the room slot's initial record
         */
        public MeleeGameSetup.@NotNull PlayerRecord getRecord(int index) {
            return this.table.getRecord(index);
        }

        /**
         * @param index the record index, {@code 0..11}
         * @return the template type of message {@code 0x4a}
         */
        public int getTemplateType(int index) {
            return this.table.getTemplateType(index);
        }

        /**
         * @return the game settings message {@code 0x4a} the host sends to a new player
         */
        public byte @NotNull [] getGameSettings() {
            return this.table.getGameSettings();
        }

        /**
         * @return the force names of message {@code 0x4b}, or {@code null} when the setup sends none
         */
        public byte @Nullable [] @NotNull [] getForceNames() {
            return this.forceNames == null ? null : this.forceNames.clone();
        }


        /**
         * Creates a {@link Setup} instance that copies this setup with the map's force names, which the host sends to a new
         * player as message {@code 0x4b} before the game settings.
         *
         * @param forceNames the four force names, each at most {@value #FORCE_NAME_SIZE} bytes with its NUL
         * @return the created {@link Setup} instance
         */
        public @NotNull Setup withForceNames(byte @NotNull [] @NotNull [] forceNames) {
            return new Setup(this, forceNames);
        }

        /**
         * Creates a {@link Setup} instance that copies this setup as the lobby of a saved game (the game creation with an
         * open saved game file): joiners must bring the same saved game (refusal {@code 5}) and each player's slot carries
         * its saved slot.
         *
         * @param savedGame  the host's saved game identity
         * @param savedSlots the twelve initial per-slot bytes ({@link LobbyTable#NO_SAVED_SLOT} for none)
         * @param savedRaces the saved game's twelve lobby races
         * @return the created {@link Setup} instance
         */
        public @NotNull Setup withSavedGame(@NotNull SaveGameInformation savedGame, byte @NotNull [] savedSlots, byte @NotNull [] savedRaces) {
            return new Setup(this, savedGame, savedSlots, savedRaces);
        }
    }

    /**
     * Creates the slot change command {@code 0x3e}: slot, network player ID byte, type, race, force.
     *
     * @param index  the record index
     * @param record the record
     * @return the command
     */
    private static byte @NotNull [] createSlotCommand(int index, MeleeGameSetup.@NotNull PlayerRecord record) {
        return new byte[]{(byte) ReplayCommandIds.CHANGE_GAME_SLOT,
                          (byte) LobbyTable.getSlotId(index), (byte) record.getPlayerId(), (byte) record.getType(),
                          (byte) record.getRace(), (byte) record.getTeam()};
    }

    /**
     * Reads a zero-terminated UTF-8 string that ends at its terminator, the array end or a limit.
     *
     * @param data   the bytes
     * @param offset the offset of the string
     * @param limit  the most bytes read
     * @return the string
     */
    private static @NotNull String readString(byte @NotNull [] data, int offset, int limit) {
        return new String(data, offset, TerminatedStringUtils.getTextLength(data, offset, limit), StandardCharsets.UTF_8);
    }

    /**
     * Reads the join version from the lobby settings: a decimal or {@code 0x} hexadecimal number.
     *
     * @return the join version
     * @throws IllegalStateException if the lobby settings are missing or cannot be read, or the join version is not a 16-bit number
     */
    private static int readJoinVersion() {
        Properties settings = new Properties();

        try (InputStream input = LanLobby.class.getResourceAsStream(LOBBY_SETTINGS_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The LAN lobby settings {0} are missing.", LOBBY_SETTINGS_RESOURCE);
            }

            settings.load(input);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The LAN lobby settings {0} cannot be read.", LOBBY_SETTINGS_RESOURCE);
        }

        String text = settings.getProperty(JOIN_VERSION_KEY, "").strip();
        int version;

        try {
            version = Integer.decode(text);
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalStateException(exception, "The {0} of {1} is not a number: {2}",
                                                      JOIN_VERSION_KEY, LOBBY_SETTINGS_RESOURCE, text);
        }

        if (version < 0 || version > WORD_MASK) {
            throw Exceptions.newIllegalStateException("The {0} of {1} is not a 16-bit number: {2}", JOIN_VERSION_KEY, LOBBY_SETTINGS_RESOURCE, text);
        }

        if (version == SCR_JOIN_VERSION && ScrGameExtensionUtils.providesMemory()) {
            throw Exceptions.newIllegalStateException("The game extensions provide memory, so the {0} of {1} must differ from the SC:R version {2}.",
                                                      JOIN_VERSION_KEY, LOBBY_SETTINGS_RESOURCE, SCR_JOIN_VERSION);
        }

        if (version == SCR_JOIN_VERSION && ScrSimulationExtensionUtils.hasExtensions()) {
            throw Exceptions.newIllegalStateException("The mod has simulation extensions, so the {0} of {1} must differ from the SC:R version {2}.",
                                                      JOIN_VERSION_KEY, LOBBY_SETTINGS_RESOURCE, SCR_JOIN_VERSION);
        }

        return version;
    }


    private final @NotNull ProviderSession session;
    private final @NotNull IntSupplier clock;

    private final boolean host;
    private final @NotNull String localName;
    private final byte @NotNull [] localBlock;

    /**
     * The lobby's turn transport over the session and its turn exchanges: a lobby step sends the flushed commands ({@link #takeLobbyTurn()}), a
     * ready room step the ready command or Keep Alive ({@link #takeBriefingTurn()}).
     */
    private final @NotNull LobbyTurnTransport turnTransport;
    private final @NotNull TurnExchange lobbyTurns;
    private final @NotNull TurnExchange briefingTurns;

    private final @Nullable Setup setup;

    /**
     * The lobby table: the twelve records, the game settings {@code 0x4a} and the lobby data {@code 0x69}.
     */
    private final @NotNull LobbyTable table;
    /**
     * The slot of the record each player holds: rebuilt from the records after they changed ({@link PlayerSlots#update})
     * and removed for a player who left.
     */
    private final @NotNull PlayerSlots playerSlots;

    /**
     * The players' blocks of the joined-game command, by player index.
     */
    private final byte @NotNull [] @NotNull [] playerBlocks;
    /**
     * The players' version WORDs of the joined-game command, by player index; valid while the player's version state is
     * {@link #VERSIONS_PRESENT}.
     */
    private final int @NotNull [] @NotNull [] playerVersions;
    /**
     * The players' version states, by player index: {@link #VERSIONS_NONE}, {@link #VERSIONS_PRESENT} or
     * {@link #VERSIONS_LEFT}.
     */
    private final int @NotNull [] playerVersionStates;

    private final @NotNull String @NotNull [] forceNames;

    /**
     * The players' map download percents, by player index.
     */
    private final int @NotNull [] downloadPercents;
    private int sentDownloadPercent;

    /**
     * The map transfer (messages {@code 0x4f}).
     */
    private final @NotNull LanMapTransfer mapTransfer;
    /**
     * The host's shared map, {@code null} on a joiner or before {@link #shareMap}.
     */
    private LanMapTransfer.@Nullable SharedFile sharedMap;

    private final byte @NotNull [] @Nullable [] slotCommands;
    /**
     * The pending new net player commands {@code 0x3f}, by player index.
     */
    private final byte @NotNull [] @Nullable [] playerCommands;
    private byte @Nullable [] startCommand;
    private byte @Nullable [] pendingDownload;
    private byte @Nullable [] raceCommand;
    private byte @Nullable [] forceCommand;
    /**
     * The host's slot state change {@code 0x44}.
     */
    private byte @Nullable [] slotStateCommand;
    /**
     * The host's slot swap {@code 0x45}.
     */
    private byte @Nullable [] swapCommand;
    /**
     * A player's move request {@code 0x38}.
     */
    private byte @Nullable [] moveRequestCommand;
    private byte @Nullable [] savedDataCommand;
    private byte @Nullable [] colorCommand;
    private byte @Nullable [] lobbyDataCommand;
    private byte @Nullable [] joinCommand;

    /**
     * The host's request flags, by player index: set while a move request of the player is under way.
     */
    private final boolean @NotNull [] pendingRequests;
    /**
     * The host's pending slot flags (slots {@code 0..7}, observers {@code 8..11}): set when a move, a swap or a join picks
     * the slot, clear once its slot change {@code 0x3e} executes.
     */
    private final boolean @NotNull [] pendingSlots;

    /**
     * A joiner's slot changes {@code 0x3e} of human players it does not know yet, by record index: each executes once its player is known,
     * unless another slot change of the record came first.
     */
    private final byte @NotNull [] @Nullable [] deferredSlotCommands;

    private boolean started;
    private int lastCompletedStep;

    private boolean timedOut;
    private boolean left;
    private boolean hostLeft;

    /**
     * The game information's turns per second ({@code net_turn_rate}), {@code 0} when not given.
     */
    private int turnRate;
    /**
     * The game information's present player count ({@code players_current}): {@code 1} for the host, the advertised count for a joiner.
     */
    private int playersCurrent;

    private @NotNull State state;
    private @Nullable LobbyError lobbyError;

    private int countdown;
    private int seed;
    private @NotNull IntSupplier seedSource;

    /**
     * The per-slot bytes: the saved slot each slot's player plays.
     */
    private final byte @NotNull [] startBytes;
    /**
     * The saved game this machine brings to the lobby: the host's from its setup, a joiner's from {@link #setSavedGame};
     * {@code null} for a new game.
     */
    private @Nullable SaveGameInformation savedGame;
    /**
     * The host's saved lobby races by saved lobby slot: every player of the saved game takes its own.
     */
    private final byte @NotNull [] savedRaces;

    /**
     * Diagnostics: the lobby turns ended by an unknown command that were reported.
     */
    private int unknownCommandReports;

    private int briefing;
    /**
     * The ready flags, by player index.
     */
    private final boolean @NotNull [] briefingReady;
    private boolean readyQueued;

    private final @NotNull ArrayDeque<Chat> chat;
    private final @NotNull ArrayDeque<Notice> notices;

    /**
     * Creates a {@link LanLobby} instance for a joined or created session.
     *
     * @param session the provider session, already joined or created
     * @param clock   the session clock in milliseconds
     * @param setup   the host's setup, or {@code null} on a joiner (the host's messages fill the table)
     * @param name    the local player's name
     * @param block   the local player's opaque {@code 350}-byte block in the joined-game command
     */
    public LanLobby(@NotNull ProviderSession session, @NotNull IntSupplier clock,
                    @Nullable Setup setup,
                    @NotNull String name, byte @NotNull [] block) {
        this.session = session;
        this.clock   = clock;

        this.host       = setup != null;
        this.localName  = name;
        this.localBlock = Arrays.copyOf(block, PLAYER_BLOCK_SIZE);

        this.turnTransport = new LobbyTurnTransport(session);
        this.lobbyTurns    = new TurnExchange(this.turnTransport, this::takeLobbyTurn);
        this.briefingTurns = new TurnExchange(this.turnTransport, this::takeBriefingTurn);

        this.setup = setup;

        this.table       = setup != null ? setup.table.copy() : LobbyTable.createEmpty();
        this.playerSlots = new PlayerSlots();

        this.playerBlocks        = new byte[PlayerSlots.PLAYER_INDEXES][PLAYER_BLOCK_SIZE];
        this.playerVersions      = new int[PlayerSlots.PLAYER_INDEXES][PLAYER_VERSION_WORDS];
        this.playerVersionStates = new int[PlayerSlots.PLAYER_INDEXES];

        this.forceNames = new String[]{"", "", "", ""};

        this.downloadPercents    = new int[PlayerSlots.PLAYER_INDEXES];
        this.sentDownloadPercent = DOWNLOAD_UNKNOWN;

        // The host's force names are its own map's (read at map load); joiners get them in 0x4b.
        if (setup != null && setup.forceNames != null) {
            for (int force = 0; force < LobbyTable.FORCES; force++) {
                this.forceNames[force] = LegacyTextUtils.decodeTerminated(setup.forceNames[force], 0, FORCE_NAME_SIZE);
            }
        }

        Arrays.fill(this.playerVersionStates, VERSIONS_NONE);
        Arrays.fill(this.downloadPercents, -1);

        this.mapTransfer = new LanMapTransfer(session.getLocalId(),
                                              this::sendMapTransfer,
                                              ProviderSession.MAXIMUM_MESSAGE_SIZE - MAP_TRANSFER_RESERVE);
        this.sharedMap   = null;

        this.slotCommands       = new byte[LobbyTable.RECORDS][];
        this.playerCommands     = new byte[PlayerSlots.PLAYER_INDEXES][];
        this.startCommand       = null;
        this.pendingDownload    = null;
        this.raceCommand        = null;
        this.forceCommand       = null;
        this.slotStateCommand   = null;
        this.swapCommand        = null;
        this.moveRequestCommand = null;
        this.savedDataCommand   = null;
        this.colorCommand       = null;
        this.lobbyDataCommand   = null;
        this.joinCommand        = null;

        this.pendingRequests = new boolean[PlayerSlots.PLAYER_INDEXES];
        this.pendingSlots    = new boolean[LobbyTable.RECORDS];

        this.deferredSlotCommands = new byte[LobbyTable.RECORDS][];

        this.started           = false;
        this.lastCompletedStep = 0;

        this.timedOut = false;
        this.left     = false;
        this.hostLeft = false;

        this.turnRate       = 0;
        this.playersCurrent = 1;

        this.state      = setup != null ? State.LOBBY : State.JOINING;
        this.lobbyError = null;

        this.countdown  = 0;
        this.seed       = 0;
        this.seedSource = () -> (int) (System.currentTimeMillis() / MILLISECONDS_PER_SECOND);

        this.startBytes = new byte[LobbyTable.RECORDS];
        this.savedGame  = setup == null ? null : setup.savedGame;
        this.savedRaces = setup == null ? new byte[LobbyTable.RECORDS] : setup.savedRaces.clone();

        this.unknownCommandReports = 0;

        Arrays.fill(this.startBytes, (byte) LobbyTable.NO_SAVED_SLOT);

        if (setup != null) {
            System.arraycopy(setup.savedSlots, 0, this.startBytes, 0, LobbyTable.RECORDS);
        }

        this.briefing      = BRIEFING_NONE;
        this.briefingReady = new boolean[PlayerSlots.PLAYER_INDEXES];
        this.readyQueued   = false;

        this.chat    = new ArrayDeque<>();
        this.notices = new ArrayDeque<>();

        if (setup != null) {
            int index = PlayerSlots.getPlayerIndex(session.getLocalId());

            this.setPlayerVersions(session.getLocalId(), 0, 1, JOIN_VERSION);
            this.playerBlocks[index] = this.localBlock.clone();
            this.playerSlots.update(this.table.getRecords(), LobbyTable.RECORDS);
            this.updateSlotCounts();
        }
    }

    /**
     * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots {@code 0x80..0x83})
     * @return the room slot's record
     */
    @Override
    public @NotNull MeleeGameSetup.PlayerRecord getRecord(int index) {
        return this.table.getRecord(index);
    }

    /**
     * @param player the network player ID
     * @return the record index of the slot the player holds, {@code -1} when it holds none
     */
    @Override
    public int getPlayerSlot(int player) {
        return this.playerSlots.getSlot(player);
    }

    /**
     * @return the record index of the slot the local player holds, {@code -1} when it holds none
     */
    @Override
    public int getLocalPlayerSlot() {
        return this.getPlayerSlot(this.session.getLocalId());
    }

    /**
     * @param playerId the network player ID
     * @return {@code true} if the player is this machine's player, {@code false} otherwise
     */
    @Override
    public boolean isLocalPlayer(int playerId) {
        return playerId == this.session.getLocalId();
    }

    /**
     * @return {@code true} if no lobby turn completed for {@link #TIMEOUT} milliseconds, {@code false} otherwise
     */
    @Override
    public boolean isTimedOut() {
        return this.timedOut;
    }

    /**
     * @return the room state
     */
    @Override
    public @NotNull State getState() {
        return this.state;
    }

    /**
     * @return {@code true} if this machine hosts the room, {@code false} if it joined
     */
    public boolean isHost() {
        return this.host;
    }

    /**
     * @return the room's state at this machine
     * @implSpec A lobby error ({@link #getLobbyError()}) is {@link LobbyState#REFUSED}; the game state ({@link State#GAME}) is
     *         {@link LobbyState#STARTED}; a lobby the local player left ({@link #hasLeft()}), whose host left ({@link #hasHostLeft()}) or that timed
     *         out ({@link #isTimedOut()}) is {@link LobbyState#CLOSED}; from the start command's countdown on it is {@link LobbyState#STARTED}, in
     *         the lobby {@link LobbyState#OPEN}, and before it {@link LobbyState#JOINING}.
     */
    public @NotNull LobbyState getLobbyState() {
        if (this.lobbyError != null) {
            return LobbyState.REFUSED;
        }

        if (this.state == State.GAME) {
            return LobbyState.STARTED;
        }

        if (this.left || this.hostLeft || this.timedOut) {
            return LobbyState.CLOSED;
        }

        if (this.state.compareTo(State.COUNTDOWN) >= 0) {
            return LobbyState.STARTED;
        }

        return this.state == State.LOBBY ? LobbyState.OPEN : LobbyState.JOINING;
    }

    /**
     * @return the remaining countdown steps
     */
    public int getCountdown() {
        return this.countdown;
    }

    /**
     * @return the game seed of the saved data {@code 0x48}, valid once {@link #getState()} is {@link State#GAME}
     */
    public int getSeed() {
        return this.seed;
    }

    /**
     * Sets the seed source of the host's saved data.
     *
     * @param seedSource the seed source
     */
    public void setSeedSource(@NotNull IntSupplier seedSource) {
        this.seedSource = seedSource;
    }

    /**
     * @return the saved game this client brings to the room, or {@code null} for a new game
     */
    @Override
    public @Nullable SaveGameInformation getSavedGame() {
        return this.savedGame;
    }

    /**
     * Sets the saved game a joiner brings (the file the advertised save id names, pre-loaded); its joined-game command
     * then carries the saved slots and the random state. Takes effect for the joined-game command not yet queued.
     *
     * @param savedGame the saved game identity, or {@code null} for a new game
     */
    public void setSavedGame(@Nullable SaveGameInformation savedGame) {
        this.savedGame = savedGame;
    }

    /**
     * Returns the saved slot of a record's player. After the game start the host's saved data {@code 0x48} sets the eight player bytes on
     * every machine.
     *
     * @param index the record index, {@code 0..11}
     * @return the saved slot of the record's player, {@link LobbyTable#NO_SAVED_SLOT} for none
     */
    public int getSavedSlot(int index) {
        return this.startBytes[index] & BYTE_MASK;
    }

    /**
     * @return the lobby error that ended the room for this client, or {@code null} while none occurred
     */
    @Override
    public @Nullable LobbyError getLobbyError() {
        return this.lobbyError;
    }

    /**
     * @return {@code true} if the host left or was dropped, {@code false} otherwise
     */
    @Override
    public boolean hasHostLeft() {
        return this.hostLeft;
    }

    /**
     * @return the turns per second of the game information ({@code net_turn_rate}), {@code 0} when the game names none
     */
    public int getTurnRate() {
        return this.turnRate;
    }

    /**
     * Sets the turns per second of the game information ({@code net_turn_rate}), which the join and create path copies to
     * the game.
     *
     * @param turnRate the turns per second, {@code 0} when the game names none
     */
    public void setTurnRate(int turnRate) {
        this.turnRate = turnRate;
    }

    /**
     * Sets the present player count of the game information a joiner joined ({@code players_current}), which the join path copies to
     * the game; the host's game counts {@code 1}.
     *
     * @param playersCurrent the advertised present player count
     */
    public void setPlayersCurrent(int playersCurrent) {
        this.playersCurrent = playersCurrent;
    }

    /**
     * Sets whether the host may give a computer the player slots a Use Map Settings map leaves to humans ({@link #isComputerSlotAllowed}).
     * The host's slot command then gives such a slot a computer of the slot's map race, {@link ScrRaceIds#RANDOM} where the player chooses
     * the race, and opens or closes it again with the slot's map race. Without it a Use Map Settings slot is only open or closed.
     *
     * @param allowed {@code true} to allow computers in those slots, {@code false} otherwise
     */
    public void setComputersInHumanSlotsAllowed(boolean allowed) {
        this.table.setComputersInHumanSlotsAllowed(allowed);
    }

    /**
     * @return the game options of the session's game data ({@link RoomGameOptions#parse}); Melee when the data is short
     */
    @Override
    public @NotNull RoomGameOptions getOptions() {
        byte[] data = this.session.getGameData();

        return data.length >= RoomGameOptions.SIZE ? RoomGameOptions.parse(data) : RoomGameOptions.MELEE;
    }

    /**
     * @return {@code true} if the room's timeout made the local player leave the game, {@code false} otherwise
     */
    @Override
    public boolean hasLeft() {
        return this.left;
    }

    /**
     * Returns a player's map download percent from its {@code 0x3d} commands, kept by player index: the host's command precedes the slot
     * changes that name it.
     *
     * @param player the network player ID
     * @return the player's map download percent, {@code -1} if none arrived
     */
    @Override
    public int getDownloadPercent(int player) {
        int index = PlayerSlots.getPlayerIndex(player);

        return index < 0 ? -1 : this.downloadPercents[index];
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return the slot's color; {@link LobbyTable#COLOR_DEFAULT} when none was chosen
     */
    @Override
    public int getColor(int slot) {
        return this.table.getColor(slot);
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map fixes the slot's color (the lock table that {@code CRGB} sets; the color request check then refuses every change), {@code false} otherwise
     */
    @Override
    public boolean isColorLocked(int slot) {
        return this.table.isColorLocked(slot);
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map lets the slot's player choose the race ({@code SIDE} {@code 5}, the game settings' byte of the slot; Use Map Settings allows a race change only then), {@code false} otherwise
     */
    @Override
    public boolean isRaceSelectable(int slot) {
        return this.table.isRaceSelectable(slot);
    }

    /**
     * Checks whether the host may set a player slot to a computer by the game type and the map: outside Use Map Settings every player slot;
     * in Use Map Settings a slot the map leaves to humans (template type {@link LobbyTable#TYPE_OPEN}) while the lobby allows computers there
     * ({@link #setComputersInHumanSlotsAllowed}). The force rule of a team game is not part of it.
     *
     * @param index the record index
     * @return {@code true} if the slot may hold a computer, {@code false} otherwise
     */
    @Override
    public boolean isComputerSlotAllowed(int index) {
        return this.table.isComputerSlotAllowed(this.getOptions(), index);
    }

    /**
     * @return the briefing state: {@link #BRIEFING_NONE}, {@link #BRIEFING_RUNNING} or {@link #BRIEFING_READY}
     */
    public int getBriefingState() {
        return this.briefing;
    }

    /**
     * @param player the network player ID, {@code 0x80..0x83} for an observer
     * @return {@code true} if the player's ready command ({@code 0x54}) executed in the ready room, {@code false} otherwise
     */
    public boolean isBriefingReady(int player) {
        int index = PlayerSlots.getPlayerIndex(player);

        return index >= 0 && this.briefingReady[index];
    }

    /**
     * @param force the force, {@code 0..3}
     * @return the force name: the host's map {@code FORC} string, a joiner's from message {@code 0x4b}; empty when the map names none or nothing arrived (the caller then uses {@code strFORCE1..4})
     */
    @Override
    public @NotNull String getForceName(int force) {
        return this.forceNames[force];
    }

    /**
     * @return the map transfer
     */
    public @NotNull LanMapTransfer getMapTransfer() {
        return this.mapTransfer;
    }

    /**
     * @return the local map file of the game: the host's shared map, or the joiner's copy once its transfer from the host holds the whole file (found in the map folders or downloaded), or {@code null} otherwise
     */
    public @Nullable Path getMapFile() {
        LanMapTransfer.SharedFile shared = this.sharedMap;

        if (shared != null) {
            return shared.getPath();
        }

        for (LanMapTransfer.Transfer transfer : this.mapTransfer.getTransfers()) {
            if (transfer.getOwner() == LobbyTable.HOST_PLAYER_ID && transfer.getFlags() == LanMapTransfer.FLAG_READY &&
                transfer.getBytes() == transfer.getSize() && transfer.getFile() != null) {
                return transfer.getFile();
            }
        }

        return null;
    }

    /**
     * Sets the map folders of the transfer ({@link LanMapTransfer#setFolders}).
     *
     * @param folders the map folders searched for a received map's information, with the folder a downloaded map is written to
     */
    public void setMapFolders(@NotNull MapFolders folders) {
        this.mapTransfer.setFolders(folders);
    }

    /**
     * Sets the mod's downloader of the lobby's maps ({@link LanMapTransfer#setDownloader}); the lobby updates it with every update.
     *
     * @param downloader the downloader, or {@code null} for the transfer of message {@code 0x4f}
     */
    public void setMapDownloader(@Nullable LanMapDownloader downloader) {
        this.mapTransfer.setDownloader(downloader);
    }


    /**
     * Starts the game as the host: the room refuses later joins and counts down.
     * <p>
     * Sets the session's started state bit and queues the start command. Every machine then counts down and takes the host's saved data and
     * seed.
     *
     * @return {@code true} if the host queued the start command in the lobby state, {@code false} otherwise
     */
    @Override
    public boolean startGame() {
        if (!this.host || this.state != State.LOBBY) {
            return false;
        }

        this.session.setGameState(this.session.getGameState() | ProviderSession.STATE_STARTED);
        this.startCommand = new byte[]{ReplayCommandIds.START_GAME};

        return true;
    }

    /**
     * Creates a {@link SavedGamePlayers} instance of who plays each saved slot once a saved game starts: every human of the
     * player slots {@code 0..7} moves, with its network player ID and name, to the saved slot its per-slot byte names.
     *
     * @return the created {@link SavedGamePlayers} instance
     * @throws IllegalStateException if the lobby does not load a saved game
     */
    public @NotNull SavedGamePlayers createSavedGamePlayers() {
        if (this.savedGame == null) {
            throw Exceptions.newIllegalStateException("The lobby does not load a saved game.");
        }

        SavedGamePlayers players = new SavedGamePlayers();

        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            MeleeGameSetup.PlayerRecord record = this.table.getRecord(index);
            int savedSlot = this.startBytes[index] & BYTE_MASK;

            if (record.getType() == PlayerTypes.HUMAN && record.getPlayerId() >= 0 && savedSlot < LobbyTable.NO_SAVED_SLOT) {
                players.setPlayer(savedSlot, record.getPlayerId(), record.getName());
            }
        }

        return players;
    }

    /**
     * Creates a {@link LobbyResolution.Table} instance of the lobby table the game start resolves ({@link LobbyResolution}),
     * from what every machine holds alike: the live records, the game settings message {@code 0x4a} (template types and
     * races, saved types, the map forces and flags, the selectable-race bytes, the tileset) and the lobby data
     * {@code 0x69} (colors, locks, kept bytes), and the game options.
     *
     * @return the created {@link LobbyResolution.Table} instance
     * @throws IllegalStateException if the game settings are not known yet
     */
    public LobbyResolution.@NotNull Table createResolutionTable() {
        return this.table.createResolutionTable(this.getOptions());
    }

    /**
     * Creates a {@link MeleeGameSetup} instance for the game start ({@link State#GAME}): the lobby table, the game options
     * and the host's name; {@link MeleeGameSetup#resolve} resolves it using {@link #getSeed()}.
     *
     * @param mapData   the map's scenario bytes (the local copy of the lobby's map)
     * @param speed     the game speed, {@code 0..6}
     * @param expansion whether the game is played as Brood War
     * @return the created {@link MeleeGameSetup} instance
     * @throws IOException if the map data is not a valid scenario
     */
    public @NotNull MeleeGameSetup createGameSetup(byte @NotNull [] mapData, int speed, boolean expansion) throws IOException {
        int hostSlot = this.getPlayerSlot(LobbyTable.HOST_PLAYER_ID);
        String hostName = hostSlot >= 0 ? this.table.getRecord(hostSlot).getName() : "";
        MeleeGameSetup game = MeleeGameSetup.createNetwork(mapData, hostName,
                                                           this.createResolutionTable(), this.createResolutionOptions(),
                                                           this.getOptions().createTemplate(),
                                                           speed, expansion);

        // The game information's name, turn rate and, for a joiner, present player count head the game header.
        game.setNetworkGameInformation(this.session.getGameName(), this.turnRate);

        if (!this.host) {
            game.setJoinedGame(this.playersCurrent);
        }

        return game;
    }

    /**
     * Creates a {@link LobbyResolution.Options} instance of this network game's options.
     *
     * @return the created {@link LobbyResolution.Options} instance
     */
    public LobbyResolution.@NotNull Options createResolutionOptions() {
        return LobbyTable.createResolutionOptions(this.getOptions());
    }


    /**
     * Asks for another race for the local player's own slot ({@link #changeRace(int, int)} with {@link #OWN_SLOT}).
     *
     * @param race the race byte
     */
    public void changeRace(int race) {
        this.changeRace(OWN_SLOT, race);
    }

    /**
     * Asks for another race for a slot, as the lobby screen's race choice does: command
     * {@code 0x41} {@code {slot, race}} in the next turn, the slot {@link #OWN_SLOT} when it is the local player's own. The
     * host checks and applies the request ({@link #requestRace}) and answers with the slot's {@code 0x3e}; it may change a
     * computer slot's race this way.
     *
     * @param slot the slot {@code 0..7}, or {@link #OWN_SLOT}
     * @param race the race byte
     */
    @Override
    public void changeRace(int slot, int race) {
        int own = this.getPlayerSlot(this.session.getLocalId());
        int target = own >= 0 && slot == LobbyTable.getSlotId(own) ? OWN_SLOT : slot;

        this.raceCommand = new byte[]{ReplayCommandIds.CHANGE_RACE, (byte) target, (byte) race};
    }

    /**
     * Asks to move the local player into a force or team.
     * <p>
     * Sends what a press on a force's header in the lobby screen sends. In Use Map Settings, when the force has no computer, it queues
     * command {@code 0x43} {@code {force}}. Otherwise, unless the player already is in that force outside the observers, it queues the move
     * request {@code 0x38} {@code {force, 0, own slot}}. A player without a slot sends nothing.
     *
     * @param force the force or team, {@code 1..4}
     */
    @Override
    public void requestForce(int force) {
        int own = this.getPlayerSlot(this.session.getLocalId());

        if (own < 0) {
            return;
        }

        if (this.getOptions().isUseMapSettings() && !this.table.hasComputerSlot(force)) {
            this.forceCommand = new byte[]{ReplayCommandIds.UMS_TEAM, (byte) force};

            return;
        }

        if (own < PlayerTable.PLAYABLE_PLAYER_SLOTS && this.table.getRecord(own).getTeam() == force) {
            return;
        }

        this.moveRequestCommand = new byte[]{MOVE_REQUEST_COMMAND, (byte) force, 0, (byte) LobbyTable.getSlotId(own)};
    }

    /**
     * Asks to move the local player to the observers, as the lobby screen's observer request does: a player
     * outside the observer slots sends the move request {@code 0x38} {@code {0xFF, 1, own slot}}.
     */
    @Override
    public void requestObserver() {
        int own = this.getPlayerSlot(this.session.getLocalId());

        if (own < 0 || own >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return;
        }

        this.moveRequestCommand = new byte[]{MOVE_REQUEST_COMMAND, (byte) NO_FORCE, 1, (byte) LobbyTable.getSlotId(own)};
    }


    /**
     * Sets a slot open, closed or to a computer, as the host's slot menu does: nothing for the host's own slot or a slot already in that state; a
     * player in the slot is booted first ({@link #boot}); then the slot command {@code 0x44} {@code {slot, state}}, which the host
     * applies in its turn.
     *
     * @param index the record index
     * @param state {@link LobbyTable#SLOT_COMPUTER}, {@link LobbyTable#SLOT_OPEN} or {@link LobbyTable#SLOT_CLOSED}
     * @return {@code true} if the command was queued, {@code false} otherwise
     */
    @Override
    public boolean setSlotState(int index, int state) {
        int own = this.getPlayerSlot(this.session.getLocalId());

        if (!this.host || index == own || state < LobbyTable.SLOT_COMPUTER || state > LobbyTable.SLOT_CLOSED ||
            index >= PlayerTable.PLAYABLE_PLAYER_SLOTS && state == LobbyTable.SLOT_COMPUTER) {
            return false;
        }

        int type = this.table.getRecord(index).getType();
        int target = LobbyTable.getSlotType(index, state);

        if (type == target) {
            return false;
        }

        if (type == PlayerTypes.HUMAN || type == LobbyTable.TYPE_OBSERVER) {
            this.boot(index, false);
        }

        this.slotStateCommand = new byte[]{SLOT_STATE_COMMAND, (byte) LobbyTable.getSlotId(index), (byte) state};

        return true;
    }


    /**
     * Boots or bans the player of a slot, as the host's slot menu does: the refusal {@code 0x4e}
     * ({@code 0} booted or {@code 1} banned) three times to the player, then the provider drops it with reason {@code 3}.
     * Not the host's own slot.
     *
     * @param index the record index
     * @param ban   whether the player is banned
     * @return {@code true} if a player was booted, {@code false} otherwise
     */
    @Override
    public boolean boot(int index, boolean ban) {
        MeleeGameSetup.PlayerRecord record = this.table.getRecord(index);
        int own = this.getPlayerSlot(this.session.getLocalId());

        if (!this.host || index == own || !PlayerSlots.isPlayerRecord(record)) {
            return false;
        }

        byte[] refusal = {MESSAGE_REFUSAL, (byte) (ban ? LobbyError.BANNED : LobbyError.BOOTED).getCode()};

        for (int copy = 0; copy < BOOT_REFUSAL_COPIES; copy++) {
            this.session.sendMessage(record.getPlayerId(), refusal);
        }

        this.session.dropPlayer(record.getPlayerId(), BOOT_DROP_REASON);

        return true;
    }

    /**
     * Swaps two slots, as the host's slot menu entries "Switch with" and "Move to" do: the swap
     * command {@code 0x45} {@code {slot, slot}}, which marks both slots pending.
     *
     * @param from the first record index
     * @param to   the second record index
     */
    @Override
    public void swapSlots(int from, int to) {
        if (!this.host || from == to) {
            return;
        }

        this.queueSwap(LobbyTable.getSlotId(from), LobbyTable.getSlotId(to));
    }

    /**
     * Asks for another color: command {@code 0x67} {@code {slot, color}} in the next turn (called by the lobby screen's
     * color picker). The host checks the request and answers with {@code 0x68}. The request shares its pending buffer with
     * {@code 0x68}: a later one replaces it.
     *
     * @param slot  the slot, or {@link #OWN_SLOT} for the sender's own slot
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     */
    @Override
    public void changeColor(int slot, int color) {
        this.colorCommand = new byte[]{COLOR_REQUEST_COMMAND, (byte) slot, (byte) color};
    }

    /**
     * Runs the lobby: session events, lobby messages, and a turn step at most every {@link #STEP_INTERVAL} milliseconds.
     * The caller runs it after {@link ProviderSession#update()}.
     */
    public void update() {
        LanMapDownloader downloader = this.mapTransfer.getDownloader();

        if (downloader != null) {
            downloader.update();
        }

        for (ProviderSession.Event event = this.session.pollEvent(); event != null; event = this.session.pollEvent()) {
            if (event.getType() == ProviderSession.EVENT_PLAYER_JOINED && this.host) {
                this.sendGameSettings(event.getPlayerId());
            } else if (event.getType() == ProviderSession.EVENT_PLAYER_LEFT) {
                // Adds the chat panel's line of a player that left or was dropped, named by its slot's record before the removal.
                int player = event.getPlayerId();
                byte[] reason = event.getData();
                boolean dropped = reason.length >= Integer.BYTES && LittleEndianUtils.readInt32(reason, 0) == LiveGame.DROP_REASON.getCode();
                int slot = this.getPlayerSlot(player);
                String name = slot >= 0 ? this.table.getRecord(slot).getName() : "";

                if (player != LobbyTable.HOST_PLAYER_ID && !name.isEmpty()) {
                    this.notices.add(new Notice(dropped ? Notice.Kind.DROPPED : Notice.Kind.LEFT, name));
                }

                this.removePlayer(player);
            }
        }

        for (ProviderSession.Message message = this.session.receiveMessage(); message != null; message = this.session.receiveMessage()) {
            this.receiveMessage(message.getSender(), message.getData());
        }

        this.executeDeferredSlotCommands();

        if (this.left) {
            return;
        }

        int now = this.clock.getAsInt();

        if (!this.started) {
            this.started           = true;
            this.lastCompletedStep = now;

            // The first two turns go out before any step completes: two turns in transit.
            this.turnTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            this.turnTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

            return;
        }

        if (Integer.compareUnsigned(now - this.lastCompletedStep, STEP_INTERVAL) < 0) {
            return;
        }

        // The turn sent at a step carries the commands queued before it (takeLobbyTurn); the commands of the consumed turns are executed
        // afterwards (the host's joined-game handling goes out in the turn of the next step).
        List<PeerTurn> turns = this.lobbyTurns.exchange(TURNS_IN_TRANSIT);

        if (turns == null) {
            if (Integer.compareUnsigned(now - this.lastCompletedStep, TIMEOUT) >= 0) {
                this.timedOut = true;
                this.handleTimeout(this.turnTransport.getLastBatch());
            }

            return;
        }

        this.lastCompletedStep = now;

        for (PeerTurn turn : turns) {
            this.executeTurn(turn.getPeer().getNumber(), turn.getTurn());
        }

        if (this.countdown == 1) {
            this.countDown();
        }

        // In the lobby state the transfers' download percent goes out when it changed; a failed transfer ends the lobby
        // with the file error.
        if (this.state == State.LOBBY) {
            if (this.mapTransfer.hasFailed()) {
                if (this.lobbyError == null) {
                    LOGGER.warning("LAN LOBBY MAP TRANSFER FAILED: the lobby ends");
                }

                this.lobbyError = LobbyError.FILE_ERROR;
            } else {
                int percent = this.mapTransfer.getDownloadPercent();

                if (percent != this.sentDownloadPercent) {
                    this.sentDownloadPercent = percent;
                    this.pendingDownload     = new byte[]{ReplayCommandIds.DOWNLOAD_PERCENTAGE, (byte) percent};
                }
            }
        }
    }

    /**
     * Opens the ready room of a network game (from the room's setup): briefing state {@link #BRIEFING_RUNNING}, every
     * ready flag clear, and the own turns in transit topped up to {@link #TURNS_IN_TRANSIT} with ready room turns, without receiving
     * ({@link TurnExchange#sendMissingTurns}). The turn stream goes on through the room ({@link #updateBriefing()}).
     *
     * @throws IllegalStateException if the lobby's game has not started
     */
    public void beginBriefing() {
        if (this.state != State.GAME) {
            throw Exceptions.newIllegalStateException("The ready room follows the game start.");
        }

        this.briefing = BRIEFING_RUNNING;
        Arrays.fill(this.briefingReady, false);
        this.readyQueued = false;

        this.briefingTurns.sendMissingTurns(TURNS_IN_TRANSIT);
    }

    /**
     * Presses the ready room's Start: queues the ready command {@code 0x54} into the next turn and waits for the others
     * ({@link #BRIEFING_READY}). Does nothing unless the room runs.
     */
    public void readyBriefing() {
        if (this.briefing != BRIEFING_RUNNING) {
            return;
        }

        this.readyQueued = true;
        this.briefing    = BRIEFING_READY;
    }

    /**
     * Runs one turn step of the ready room: at most every {@link #STEP_INTERVAL} milliseconds after the last completed step, the next turn
     * of every player; once it arrived, the own turns are topped up (the queued ready command in the first) and every player's turn runs
     * through the lobby dispatcher. After the local Start, the room ends when every present player (turn status {@code 0x10000}) is ready:
     * briefing state {@link #BRIEFING_NONE}, and the game's first frame takes the next turn on every machine alike.
     *
     * @return {@code true} if every player is ready and the game starts, {@code false} otherwise
     */
    public boolean updateBriefing() {
        for (ProviderSession.Event event = this.session.pollEvent(); event != null; event = this.session.pollEvent()) {
            if (event.getType() == ProviderSession.EVENT_PLAYER_LEFT) {
                LOGGER.info("LAN BRIEFING PLAYER LEFT: player " + event.getPlayerId());
            }
        }

        if (this.briefing == BRIEFING_NONE) {
            return false;
        }

        int now = this.clock.getAsInt();

        if (Integer.compareUnsigned(now - this.lastCompletedStep, STEP_INTERVAL) < 0) {
            return false;
        }

        List<PeerTurn> turns = this.briefingTurns.exchange(TURNS_IN_TRANSIT);

        if (turns == null) {
            return false;
        }

        this.lastCompletedStep = now;

        for (PeerTurn turn : turns) {
            this.executeTurn(turn.getPeer().getNumber(), turn.getTurn());
        }

        if (this.briefing != BRIEFING_READY) {
            return false;
        }

        ProviderSession.TurnBatch batch = this.turnTransport.getLastBatch();
        StringBuilder present = new StringBuilder();

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            if ((batch.getStatus(index) & ProviderSession.TURN_PRESENT) != 0 && !this.briefingReady[index]) {
                return false;
            }

            if ((batch.getStatus(index) & ProviderSession.TURN_PRESENT) != 0) {
                present.append(' ').append(LobbyTable.getSlotId(index));
            }
        }

        this.briefing = BRIEFING_NONE;
        LOGGER.info("LAN BRIEFING END: every present player ready (" + present.toString().trim() + "), own turn " +
                    this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence());

        return true;
    }

    /**
     * Sends a chat line to every player: message {@code 0x4c} with the NUL-terminated text; a text of more than
     * {@value #CHAT_LIMIT} bytes with its NUL is not sent.
     *
     * @param text the text
     * @return {@code true} if the text fits and was sent, {@code false} otherwise
     */
    @Override
    public boolean sendChat(@NotNull String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        if (bytes.length + 1 > CHAT_LIMIT) {
            return false;
        }

        byte[] message = new byte[1 + bytes.length + 1];

        message[0] = MESSAGE_CHAT;
        System.arraycopy(bytes, 0, message, 1, bytes.length);
        this.session.sendMessage(ALL_PLAYERS, message);

        return true;
    }

    /**
     * Returns the next received chat line.
     *
     * @return the next received chat line, or {@code null}
     */
    @Override
    public @Nullable Chat pollChat() {
        return this.chat.poll();
    }

    /**
     * Returns the next room notice.
     *
     * @return the next room notice, or {@code null}
     */
    @Override
    public @Nullable Notice pollNotice() {
        return this.notices.poll();
    }


    /**
     * Checks the race request (slot, race, sender): the sender is a player or an observer, the slot is a player slot, the
     * race is Zerg, Terran, Protoss, {@link ScrRaceIds#RANDOM} ({@code 6}) or {@link LobbyResolution#SELECTABLE_RACE}
     * ({@code 7}); outside Use Map Settings any slot, in Use Map Settings only a slot whose {@code SIDE} lets the player
     * choose ({@link #isRaceSelectable}); no saved game is open (a saved game keeps its races). Then the owner rule of the
     * color request: the host in a team game another force only when it has a computer, else its own slot or a computer
     * slot; another player in a team game a slot of its own force, else its own slot.
     *
     * @param slot        the slot {@code 0..7}
     * @param race        the race byte
     * @param senderIndex the sender's record index
     * @return {@code true} if the request passes, {@code false} otherwise
     */
    public boolean isRaceChangeAllowed(int slot, int race, int senderIndex) {
        return this.table.isRaceChangeAllowed(this.getOptions(), slot, race, senderIndex, this.savedGame != null);
    }

    /**
     * Checks whether a slot may take a color: not the reserved color, not a color the map's tileset hides, neither the
     * color of another slot of type {@code 1}, {@code 2}, {@code 5} or {@code 6} nor one similar to it. The lobby screen's
     * color picker grays out the colors that are not.
     *
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     * @param slot  the slot, {@code 0..7}
     * @return {@code true} if the slot may take the color, {@code false} otherwise
     */
    @Override
    public boolean isColorAvailable(int color, int slot) {
        return this.table.isColorAvailable(color, slot);
    }

    /**
     * Checks the host's map transfer for the lobby's start ({@code chatFILETRANSFERRING} unless every player's transfer
     * entry is in state {@code 1}, the map present).
     *
     * @return {@code true} if every player the host sent the map information to answered that it has the map, {@code false} otherwise
     */
    @Override
    public boolean isMapTransferComplete() {
        LanMapTransfer.SharedFile shared = this.sharedMap;

        return shared == null || this.mapTransfer.isComplete(shared);
    }


    /**
     * Shares the hosted game's map and adds the host itself: its own information returns through the message queue and its
     * transfer then holds the whole file.
     *
     * @param file the map file
     * @return {@code true} if the file is shared, {@code false} otherwise
     */
    public boolean shareMap(@NotNull Path file) {
        if (!this.host || this.sharedMap != null) {
            return false;
        }

        LanMapTransfer.SharedFile shared = this.mapTransfer.share(file);

        if (shared == null) {
            LOGGER.warning("LAN LOBBY MAP NOT SHARED: " + file);

            return false;
        }

        this.sharedMap = shared;
        this.mapTransfer.addPlayer(shared, this.session.getLocalId());

        return true;
    }

    /**
     * Ends the map transfer when the local player leaves: the hosted game's shared map is cancelled for its players ({@link LanMapTransfer#close}).
     */
    public void closeMapTransfer() {
        this.mapTransfer.close(this.sharedMap);
        this.sharedMap = null;
    }

    /**
     * Closes the mod's downloader of the lobby's maps, if any ({@link LanMapTransfer#closeDownloader}).
     */
    public void closeMapDownloader() {
        this.mapTransfer.closeDownloader();
    }

    /**
     * Updates the provider session with the host's slot counts ({@link ProviderSession#setSlotCounts}) after lobby creation, player
     * changes, slot state changes or swaps. Over the eight player slots the computers (types {@code 1} and {@code 5}) are the reserved slots,
     * the humans ({@code 2}) the human players and the closed ones ({@code 8}) the closed slots; over the four observer slots the
     * observers present ({@code 9}), and the observer limit is four less the observer slots that are closed ({@code 8}) or none
     * ({@code 0}), or {@code 0} for a replay or a saved game.
     * <p>
     * The session's game statistics take the human players, the observers present, the observer limit and the closed slots
     * ({@link LanGameStatistics#createWithSlotCounts}); statistics that cannot be parsed stay as they are.
     */
    private void updateSlotCounts() {
        if (!this.host) {
            return;
        }

        int reserved = 0;
        int humans = 0;
        int closed = 0;

        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            int type = this.table.getRecord(index).getType();

            if (type == PlayerTypes.COMPUTER || type == PlayerTypes.EITHER_PREFER_COMPUTER) {
                reserved++;
            } else if (type == PlayerTypes.HUMAN) {
                humans++;
            } else if (type == PlayerTypes.CLOSED) {
                closed++;
            }
        }

        int observers = 0;
        int observerLimit = LobbyTable.RECORDS - PlayerTable.PLAYABLE_PLAYER_SLOTS;

        for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS; index < LobbyTable.RECORDS; index++) {
            int type = this.table.getRecord(index).getType();

            if (type == PlayerTypes.NONE || type == PlayerTypes.CLOSED) {
                observerLimit--;
            } else if (type == LobbyTable.TYPE_OBSERVER) {
                observers++;
            }
        }

        LanGameStatistics statistics = LanGameStatistics.parse(this.session.getGameStatistics());

        if ((statistics != null && statistics.isReplay()) || this.savedGame != null) {
            observerLimit = 0;
        }

        this.session.setSlotCounts(reserved, observers, observerLimit);

        if (statistics != null) {
            this.session.setGameStatistics(statistics.createWithSlotCounts(humans, observers, observerLimit, closed).encode());
        }
    }

    /**
     * Queues the swap {@code 0x45} of two slot bytes and sets both slots' pending flags. A source byte that names no record
     * index ({@link PlayerSlots#getPlayerIndex}) sets no flag; the swap's execution refuses it ({@link #applySwap}).
     *
     * @param sourceSlot      the source slot byte
     * @param destinationSlot the destination slot ID
     */
    private void queueSwap(int sourceSlot, int destinationSlot) {
        int sourceIndex = PlayerSlots.getPlayerIndex(sourceSlot);

        this.swapCommand = new byte[]{ReplayCommandIds.SWAP_PLAYERS, (byte) sourceSlot, (byte) destinationSlot};

        if (sourceIndex >= 0) {
            this.pendingSlots[sourceIndex] = true;
        }

        this.pendingSlots[PlayerSlots.getPlayerIndex(destinationSlot)] = true;
    }

    /**
     * Takes the turn a lobby step sends: the pending commands ({@link #flushCommands()}); the countdown advances after the flush, before the turn
     * goes out, and its final step follows the received commands ({@link #update()}).
     *
     * @return the turn
     */
    private byte @NotNull [] takeLobbyTurn() {
        byte[] outgoing = this.flushCommands();

        this.countDown();

        return outgoing;
    }

    /**
     * Takes the turn a ready room step sends: the queued ready command once, otherwise Keep Alive.
     *
     * @return the turn
     */
    private byte @NotNull [] takeBriefingTurn() {
        byte[] turn = this.readyQueued ? new byte[]{READY_COMMAND} : new byte[]{ReplayCommandIds.KEEP_ALIVE};

        this.readyQueued = false;

        return turn;
    }

    /**
     * Handles a player that left or was dropped: the host leaving ends the lobby; any other player's slot
     * returns to its template record (the table the game settings {@code 0x4a} set up) keeping the race and force it had,
     * and its type when that was closed or computer; the player loses its slot ({@link #getPlayerSlot}) and its block,
     * and its version state becomes {@link #VERSIONS_LEFT}, held slot or not: a record that still names the player queues
     * zero versions and sends no slot table ({@link #joinPlayer}). No command is sent. The map transfer forgets the player
     * ({@link LanMapTransfer#removePlayer}), and its deferred slot changes are dropped.
     *
     * @param player the player's network player ID
     */
    private void removePlayer(int player) {
        if (player == LobbyTable.HOST_PLAYER_ID) {
            this.hostLeft = true;

            return;
        }

        int index = this.getPlayerSlot(player);
        int playerIndex = PlayerSlots.getPlayerIndex(player);

        for (int record = 0; record < LobbyTable.RECORDS; record++) {
            byte[] deferred = this.deferredSlotCommands[record];

            if (deferred != null && (deferred[SLOT_COMMAND_PLAYER_OFFSET] & BYTE_MASK) == player) {
                this.deferredSlotCommands[record] = null;
            }
        }

        if (playerIndex >= 0) {
            this.playerVersionStates[playerIndex] = VERSIONS_LEFT;
            this.downloadPercents[playerIndex]    = -1;
        }

        this.mapTransfer.removePlayer(player);
        LOGGER.info("LAN LOBBY PLAYER LEFT: player " + player + ", slot " + index + ", lobby state " + this.state);

        if (index < 0) {
            return;
        }

        this.table.releaseSlot(index);
        // The departed player's slot gives up its saved slot.
        this.startBytes[index] = (byte) LobbyTable.NO_SAVED_SLOT;

        this.playerSlots.remove(player);
        this.playerBlocks[playerIndex] = new byte[PLAYER_BLOCK_SIZE];
        this.updateSlotCounts();
    }

    /**
     * Runs the lobby timeout (on every step attempt once no step completed for {@link #TIMEOUT} milliseconds): of the
     * eight player slots' turn statuses, the present ones that are not responsive are the stalled ones. With fewer
     * responsive than stalled players the local player leaves; otherwise every present, unresponsive player and observer
     * is dropped ({@link ProviderSession#dropPlayer}). Both use reason {@link LiveGame#DROP_REASON}.
     *
     * @param batch the incomplete turn batch with the turn statuses
     */
    private void handleTimeout(ProviderSession.@NotNull TurnBatch batch) {
        int present = 0;
        int stalled = 0;

        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            int status = batch.getStatus(index);

            if ((status & ProviderSession.TURN_PRESENT) != 0) {
                present++;

                if ((status & ProviderSession.TURN_RESPONSIVE) == 0) {
                    stalled++;
                }
            }
        }

        if (present - stalled < stalled) {
            this.session.leave(LiveGame.DROP_REASON.getCode());
            this.left = true;

            return;
        }

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            int status = batch.getStatus(index);

            if ((status & ProviderSession.TURN_PRESENT) != 0 && (status & ProviderSession.TURN_RESPONSIVE) == 0) {
                this.session.dropPlayer(LobbyTable.getSlotId(index), LiveGame.DROP_REASON.getCode());
            }
        }
    }

    /**
     * Collects the pending commands into the next turn: download percent ({@code 0x3d}), slot changes ({@code 0x3e}) of
     * slots {@code 7..0} and observers {@code 0x80..0x83}, new net players ({@code 0x3f}) of network player IDs in the same order,
     * race ({@code 0x41}), force ({@code 0x43}), slot state ({@code 0x44}), swap ({@code 0x45}), move request
     * ({@code 0x38}), the saved data ({@code 0x48}), color ({@code 0x67}/{@code 0x68}), lobby data ({@code 0x69}) and last
     * the joined game ({@code 0x40}), with the start ({@code 0x3c}) first. An empty turn is the Keep Alive command {@code 0x05}.
     *
     * @return the turn
     */
    private byte @NotNull [] flushCommands() {
        // SAVED_DATA_QUEUED (the host queued 0x48) flushes once more and becomes WAITING_FOR_SAVED_DATA; later turns are Keep Alive only.
        if (this.state == State.SAVED_DATA_QUEUED) {
            this.state = State.WAITING_FOR_SAVED_DATA;
        } else if (this.state.compareTo(State.SAVED_DATA_QUEUED) > 0) {
            return new byte[]{ReplayCommandIds.KEEP_ALIVE};
        }

        ByteArrayOutputStream turn = new ByteArrayOutputStream(TURN_CAPACITY);

        if (this.startCommand != null) {
            turn.writeBytes(this.startCommand);
            this.startCommand = null;
        }

        if (this.pendingDownload != null) {
            turn.writeBytes(this.pendingDownload);
            this.pendingDownload = null;
        }

        for (byte[][] group : new byte[][][]{this.slotCommands, this.playerCommands}) {
            for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; index >= 0; index--) {
                if (group[index] != null) {
                    turn.writeBytes(group[index]);
                    group[index] = null;
                }
            }

            for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS; index < LobbyTable.RECORDS; index++) {
                if (group[index] != null) {
                    turn.writeBytes(group[index]);
                    group[index] = null;
                }
            }
        }

        for (byte[] command : new byte[][]{this.raceCommand, this.forceCommand, this.slotStateCommand, this.swapCommand, this.moveRequestCommand,
                                           this.savedDataCommand, this.colorCommand, this.lobbyDataCommand, this.joinCommand}) {
            if (command != null) {
                turn.writeBytes(command);
            }
        }

        this.raceCommand        = null;
        this.forceCommand       = null;
        this.slotStateCommand   = null;
        this.swapCommand        = null;
        this.moveRequestCommand = null;
        this.savedDataCommand   = null;
        this.colorCommand       = null;
        this.lobbyDataCommand   = null;
        this.joinCommand        = null;

        return turn.size() == 0 ? new byte[]{ReplayCommandIds.KEEP_ALIVE} : turn.toByteArray();
    }

    /**
     * Dispatches a lobby message: each id needs its exact length.
     *
     * @param sender  the sending player
     * @param message the message
     */
    private void receiveMessage(int sender, byte @NotNull [] message) {
        if (message.length == 0) {
            return;
        }

        int messageType = message[0] & BYTE_MASK;

        switch (messageType) {
            case MESSAGE_PLAYER_INFORMATION -> {
                if (message.length == PLAYER_INFORMATION_SIZE) {
                    LOGGER.info("LAN LOBBY PLAYER INFORMATION: player " + sender + " name " +
                                readString(message, PLAYER_INFORMATION_NAME_OFFSET, PLAYER_INFORMATION_NAME_LIMIT));
                }
            }
            case MESSAGE_PLAYER_JOINED -> {
                // From the host, a player joined; everyone announces itself to all others.
                if (message.length == PLAYER_JOINED_SIZE && sender == LobbyTable.HOST_PLAYER_ID) {
                    this.sendPlayerInformation();

                    // Another player's join is the chat panel's line strPLAYER_JOINED.
                    int joined = LittleEndianUtils.readInt32(message, 1);
                    String name = this.getPlayerName(joined);

                    if (joined != this.session.getLocalId() && !name.isEmpty()) {
                        this.notices.add(new Notice(Notice.Kind.JOINED, name));
                    }
                }
            }
            case LobbyTable.MESSAGE_GAME_SETTINGS -> {
                if (message.length == LobbyTable.GAME_SETTINGS_SIZE && sender == LobbyTable.HOST_PLAYER_ID) {
                    this.receiveGameSettings(message);
                }
            }
            case MESSAGE_FORCE_NAMES -> {
                // Joiners receive one map force name per force.
                if (message.length == 1 + LobbyTable.FORCES * FORCE_NAME_SIZE && !this.host) {
                    for (int force = 0; force < LobbyTable.FORCES; force++) {
                        this.forceNames[force] = LegacyTextUtils.decodeTerminated(message, 1 + force * FORCE_NAME_SIZE, FORCE_NAME_SIZE);
                    }
                }
            }
            case MESSAGE_CHAT -> {
                // The text must end within the chat limit without a control byte, and the sender must hold a slot.
                int length = TerminatedStringUtils.getTerminatedLength(message, 1, CHAT_LIMIT);

                if (length > 0 && this.getPlayerSlot(sender) >= 0) {
                    this.chat.add(new Chat(sender, new String(message, 1, length - 1, StandardCharsets.UTF_8)));
                }
            }
            case MESSAGE_REFUSAL -> {
                if (message.length == REFUSAL_MESSAGE_SIZE && sender == LobbyTable.HOST_PLAYER_ID) {
                    LOGGER.warning("LAN LOBBY REFUSED: reason " + (message[1] & BYTE_MASK));

                    // Ends the lobby with the host's refusal reason.
                    this.lobbyError = LobbyError.fromCode(message[1] & BYTE_MASK);
                }
            }
            case MESSAGE_MAP_TRANSFER -> {
                if (message.length >= MAP_TRANSFER_HEADER_SIZE) {
                    int length = LittleEndianUtils.readUnsigned16(message, MAP_TRANSFER_LENGTH_OFFSET);

                    this.receiveMapTransfer(sender, Arrays.copyOfRange(message, MAP_TRANSFER_HEADER_SIZE,
                                                                       Math.min(message.length, MAP_TRANSFER_HEADER_SIZE + length)));
                }
            }
            case MESSAGE_SLOT_TABLE -> {
                if (message.length == SLOT_TABLE_SIZE && sender == LobbyTable.HOST_PLAYER_ID) {
                    int index = PlayerSlots.getPlayerIndex(message[1] & BYTE_MASK);

                    if (index >= 0) {
                        System.arraycopy(message, SLOT_TABLE_BLOCK_OFFSET, this.playerBlocks[index], 0, PLAYER_BLOCK_SIZE);
                    }
                }
            }
            default -> {
                // Message 0x50 and the other messages need no answer.
            }
        }
    }

    /**
     * Handles message {@code 0x4a} on a joiner: the template table and the map settings; the joiner answers with its
     * joined-game command ({@code 0x40}).
     *
     * @param message the game settings message
     */
    private void receiveGameSettings(byte @NotNull [] message) {
        this.table.setGameSettings(message);
        this.joinCommand = this.createJoinCommand();

        // The joined-game command is queued: JOINED (a repeated 0x4a returns to JOINED too).
        this.state = State.JOINED;
        LOGGER.info("LAN LOBBY STATE: joined-game command queued (state 3)");
    }

    /**
     * Creates the joined-game command: byte the saved game's lobby slot, byte its record slot, DWORD its random state (all
     * three zero without a saved game, {@link #setSavedGame}), WORD {@code 0}, WORD {@code 1}, WORD {@link #JOIN_VERSION},
     * byte {@code 0}, and the local {@code 350}-byte block.
     *
     * @return the command
     */
    private byte @NotNull [] createJoinCommand() {
        SaveGameInformation saved = this.savedGame;
        int roomSlot = saved == null ? 0 : saved.getRoomSlot();
        int recordSlot = saved == null ? 0 : saved.getRecordSlot();
        int randomState = saved == null ? 0 : saved.getRandomState();
        ByteBuffer command = ByteBuffer.allocate(JOIN_COMMAND_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        command.put((byte) ReplayCommandIds.JOINED_GAME).put((byte) roomSlot).put((byte) recordSlot).putInt(randomState);
        command.putShort((short) 0).putShort((short) 1).putShort((short) JOIN_VERSION).put((byte) 0);
        command.put(this.localBlock);

        return command.array();
    }

    /**
     * Handles the map transfer messages ({@code 0x4f}) by {@link LanMapTransfer}.
     *
     * @param sender the sending player
     * @param data   the transfer message after the message header
     */
    private void receiveMapTransfer(int sender, byte @NotNull [] data) {
        if (data.length > 0 && (data[0] & BYTE_MASK) != LanMapTransfer.CHUNK && (data[0] & BYTE_MASK) != LanMapTransfer.ACKNOWLEDGE) {
            LOGGER.info("LAN LOBBY MAP TRANSFER: from player " + sender + ", type " + (data[0] & BYTE_MASK) + ", " +
                        HexFormat.of().formatHex(data, 0, Math.min(data.length, LOGGED_TRANSFER_BYTES)));
        }

        this.mapTransfer.receive(sender, data);
    }

    private void sendMapTransfer(int target, byte @NotNull [] data) {
        ByteBuffer message = ByteBuffer.allocate(MAP_TRANSFER_HEADER_SIZE + data.length).order(ByteOrder.LITTLE_ENDIAN);

        message.put((byte) MESSAGE_MAP_TRANSFER).putShort((short) data.length).put(data);
        this.session.sendMessage(target, message.array());
    }

    /**
     * Sends player information with the local network player ID, unknown region and LAN name, the name bytes cut as the name buffer holds
     * them ({@link TerminatedStringUtils#putText}), leaving the opaque BattleTag and trailing fields zero-filled.
     */
    private void sendPlayerInformation() {
        ByteBuffer message = ByteBuffer.allocate(PLAYER_INFORMATION_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        byte[] name = this.localName.getBytes(StandardCharsets.UTF_8);

        message.put((byte) MESSAGE_PLAYER_INFORMATION).put((byte) 0).putInt(this.session.getLocalId());
        message.position(PLAYER_INFORMATION_REGION_OFFSET);
        message.put(LanPresenceInformation.UNKNOWN_REGION.getBytes(StandardCharsets.UTF_8));
        TerminatedStringUtils.putText(name, 0, name.length, message.array(), PLAYER_INFORMATION_NAME_OFFSET, PLAYER_INFORMATION_NAME_LIMIT);
        this.session.sendMessage(OTHER_PLAYERS, message.array());
    }

    /**
     * Sends the host's answer to a new player (from the player-joined handler): the force names ({@code 0x4b}) when the
     * setup has them, the game settings ({@code 0x4a}) and {@code 0x50}.
     *
     * @param player the new player
     */
    private void sendGameSettings(int player) {
        Setup hostSetup = this.setup;

        if (hostSetup != null && hostSetup.forceNames != null) {
            ByteBuffer names = ByteBuffer.allocate(1 + LobbyTable.FORCES * FORCE_NAME_SIZE);

            names.put((byte) MESSAGE_FORCE_NAMES);

            for (byte[] name : hostSetup.forceNames) {
                names.put(name);
            }

            this.session.sendMessage(player, names.array());
        }

        if (this.table.hasGameSettings()) {
            this.session.sendMessage(player, this.table.getGameSettings());
        }

        this.session.sendMessage(player, new byte[]{MESSAGE_SETTINGS_END});
    }

    /**
     * Executes one player's turn in the lobby: the lobby command dispatcher with its lengths; an unknown or truncated
     * command ends the turn.
     *
     * @param slotPlayer the network player ID of the turn's slot
     * @param turn       the turn's commands
     */
    private void executeTurn(int slotPlayer, byte @NotNull [] turn) {
        int offset = 0;

        while (offset < turn.length) {
            int commandType = turn[offset] & BYTE_MASK;
            int length = switch (commandType) {
                case ReplayCommandIds.KEEP_ALIVE, ReplayCommandIds.VOICE_DISABLE, ReplayCommandIds.START_GAME, READY_COMMAND,
                     ReplayCommandIds.MAKE_GAME_PUBLIC -> NO_ARGUMENT_COMMAND_SIZE;
                case ReplayCommandIds.DOWNLOAD_PERCENTAGE, ReplayCommandIds.TEAM_GAME_TEAM, ReplayCommandIds.UMS_TEAM -> ONE_ARGUMENT_COMMAND_SIZE;
                case ReplayCommandIds.CHANGE_RACE, SLOT_STATE_COMMAND, ReplayCommandIds.SWAP_PLAYERS, COLOR_REQUEST_COMMAND,
                     COLOR_COMMAND -> TWO_ARGUMENT_COMMAND_SIZE;
                case MOVE_REQUEST_COMMAND -> MOVE_REQUEST_SIZE;
                case ReplayCommandIds.CHANGE_GAME_SLOT -> SLOT_COMMAND_SIZE;
                case ReplayCommandIds.NEW_NET_PLAYER -> NEW_NET_PLAYER_SIZE;
                case ReplayCommandIds.SAVED_DATA -> SAVED_DATA_SIZE;
                case LOBBY_DATA_COMMAND -> LOBBY_DATA_COMMAND_SIZE;
                case ReplayCommandIds.JOINED_GAME -> JOIN_COMMAND_SIZE;
                default -> -1;
            };

            if (length < 0 || offset + length > turn.length) {
                if (this.unknownCommandReports++ < UNKNOWN_COMMAND_REPORTS) {
                    LOGGER.warning("LAN LOBBY TURN: player " + slotPlayer + " command 0x" + Integer.toHexString(commandType) + " at byte " +
                                   offset + " of " + turn.length + " ends the turn");
                }

                return;
            }

            this.executeCommand(slotPlayer, Arrays.copyOfRange(turn, offset, offset + length));
            offset += length;
        }
    }

    private void executeCommand(int player, byte @NotNull [] command) {
        int playerIndex = PlayerSlots.getPlayerIndex(player);

        switch (command[0] & BYTE_MASK) {
            case READY_COMMAND -> {
                if (playerIndex >= 0) {
                    this.briefingReady[playerIndex] = true;
                    LOGGER.info("LAN BRIEFING READY: player " + player + " (own turn " +
                                this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence() + ")");
                }
            }
            case ReplayCommandIds.DOWNLOAD_PERCENTAGE -> {
                int percent = command[1] & BYTE_MASK;

                if (playerIndex >= 0) {
                    this.downloadPercents[playerIndex] = percent > MAXIMUM_DOWNLOAD_PERCENT ? 0 : percent;
                }
            }
            case ReplayCommandIds.CHANGE_GAME_SLOT -> {
                if (player == LobbyTable.HOST_PLAYER_ID) {
                    this.executeSlotCommand(command);
                }
            }
            case ReplayCommandIds.NEW_NET_PLAYER -> this.executeNewNetPlayer(command);
            case ReplayCommandIds.JOINED_GAME -> {
                if (this.host) {
                    this.joinPlayer(player, command);
                }
            }
            case ReplayCommandIds.CHANGE_RACE -> {
                if (this.host) {
                    this.requestRace(player, command[1] & BYTE_MASK, command[SECOND_ARGUMENT_OFFSET] & BYTE_MASK);
                }
            }
            case ReplayCommandIds.TEAM_GAME_TEAM -> {
                if (this.host) {
                    this.moveToTeam(player, command[1] & BYTE_MASK);
                }
            }
            case ReplayCommandIds.UMS_TEAM -> {
                if (this.host) {
                    this.moveToForce(player, command[1] & BYTE_MASK);
                }
            }
            case MOVE_REQUEST_COMMAND -> {
                if (this.host) {
                    this.handleMoveRequest(player, command);
                }
            }
            case SLOT_STATE_COMMAND -> {
                if (this.host && player == LobbyTable.HOST_PLAYER_ID) {
                    this.applySlotState(command[1] & BYTE_MASK, command[SECOND_ARGUMENT_OFFSET] & BYTE_MASK);
                }
            }
            case ReplayCommandIds.SWAP_PLAYERS -> {
                if (this.host && player == LobbyTable.HOST_PLAYER_ID) {
                    this.applySwap(command[1] & BYTE_MASK, command[SECOND_ARGUMENT_OFFSET] & BYTE_MASK);
                }
            }
            case ReplayCommandIds.START_GAME -> {
                // Outside the lobby state the start ends the lobby as unjoinable; in it the host's start begins the countdown.
                if (this.state != State.LOBBY) {
                    LOGGER.warning("LAN LOBBY START IN STATE " + this.state + ": unjoinable (lobby error 4)");
                    this.lobbyError = LobbyError.UNJOINABLE;
                } else if (player == LobbyTable.HOST_PLAYER_ID) {
                    this.state     = State.COUNTDOWN;
                    this.countdown = Math.max(TURNS_IN_TRANSIT * COUNTDOWN_TRANSIT_ROUNDS + COUNTDOWN_DISPLAY_STEPS, START_COUNTDOWN);
                }
            }
            case ReplayCommandIds.SAVED_DATA -> {
                // While waiting, every machine takes the host's seed and saved-slot bytes.
                if (player == LobbyTable.HOST_PLAYER_ID && this.state == State.WAITING_FOR_SAVED_DATA) {
                    this.seed = LittleEndianUtils.readInt32(command, 1);
                    System.arraycopy(command, SAVED_DATA_SLOTS_OFFSET, this.startBytes, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
                }
            }
            case COLOR_REQUEST_COMMAND -> {
                if (this.host) {
                    this.requestColor(player, command[1] & BYTE_MASK, command[SECOND_ARGUMENT_OFFSET] & BYTE_MASK);
                }
            }
            case COLOR_COMMAND -> {
                // Applies the host's color on the other machines; the host set it when it queued the command. The slot's type and
                // player name are not checked.
                if (player == LobbyTable.HOST_PLAYER_ID && !this.host && (command[1] & BYTE_MASK) < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                    this.table.setColor(command[1] & BYTE_MASK, command[SECOND_ARGUMENT_OFFSET]);
                }
            }
            case LOBBY_DATA_COMMAND -> {
                // From the host, on the other machines.
                if (player == LobbyTable.HOST_PLAYER_ID && !this.host) {
                    this.table.setLobbyData(command, 1);
                }
            }
            default -> {
                // Keep Alive (0x05) and the lobby commands this lobby does not handle.
            }
        }
    }

    /**
     * Executes the host's slot change command {@code 0x3e}.
     * <p>
     * The whole command is ignored unless its slot is a player or observer slot ID and its network player ID is one too or
     * {@link ProviderPeer#UNKNOWN_ID} ({@link PlayerSlots#isPlayerId}). It clears the slot's pending flag and the player's request flag. A
     * joiner then takes the record; the host's records are already its own. A human record of a player the session does not know yet,
     * unless the ID is an observer's, waits until the player is known ({@link #executeDeferredSlotCommands}). A joiner takes records from
     * its first one after its joined-game command ({@link State#JOINED} to {@link State#LOBBY}) and none before. The record keeps the
     * network player ID of the command, an open slot's too. It takes the player's name only as a human or in an observer slot. The players'
     * slots follow ({@link PlayerSlots#update}).
     *
     * @param command the slot change command
     */
    private void executeSlotCommand(byte @NotNull [] command) {
        int slot = command[1] & BYTE_MASK;
        int id = command[SLOT_COMMAND_PLAYER_OFFSET] & BYTE_MASK;

        if (!PlayerSlots.isPlayerId(slot) || (!PlayerSlots.isPlayerId(id) && id != ProviderPeer.UNKNOWN_ID)) {
            return;
        }

        int index = PlayerSlots.getPlayerIndex(slot);

        this.pendingSlots[index]         = false;
        this.deferredSlotCommands[index] = null;

        int playerIndex = PlayerSlots.getPlayerIndex(id);

        if (playerIndex >= 0) {
            this.pendingRequests[playerIndex] = false;
        }

        int playerId = id == ProviderPeer.UNKNOWN_ID ? -1 : id;
        int type = command[SLOT_COMMAND_TYPE_OFFSET] & BYTE_MASK;
        boolean known = this.isSessionPlayer(playerId);

        if (this.host) {
            return;
        }

        if (type == PlayerTypes.HUMAN && !known && playerIndex >= 0 && playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            this.deferredSlotCommands[index] = command.clone();

            return;
        }

        if (this.state == State.JOINED) {
            this.state = State.LOBBY;
            LOGGER.info("LAN LOBBY STATE: first slot record after the joined-game command (state 4)");
        } else if (this.state.compareTo(State.JOINED) < 0) {
            return;
        }

        String name = type == PlayerTypes.HUMAN || index >= PlayerTable.PLAYABLE_PLAYER_SLOTS ? this.getPlayerName(playerId) : "";

        this.table.setRecord(index, new MeleeGameSetup.PlayerRecord(playerId,
                                                                    type, command[SLOT_COMMAND_RACE_OFFSET] & BYTE_MASK,
                                                                    command[SLOT_COMMAND_FORCE_OFFSET] & BYTE_MASK,
                                                                    name));
        this.playerSlots.update(this.table.getRecords(), LobbyTable.RECORDS);
    }

    /**
     * Executes the deferred slot changes {@code 0x3e} whose players the session knows.
     */
    private void executeDeferredSlotCommands() {
        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            byte[] command = this.deferredSlotCommands[index];

            if (command != null && this.isSessionPlayer(command[SLOT_COMMAND_PLAYER_OFFSET] & BYTE_MASK)) {
                this.executeSlotCommand(command);
            }
        }
    }

    /**
     * Executes a new net player command {@code 0x3f} {@code {network player ID, flags WORD, WORD, version WORD}} on a joiner from
     * its first slot change on ({@link State#LOBBY}): the player's versions are set ({@link #setPlayerVersions}, nothing for a
     * player that is not in the session), the flags WORD keeping the bits of the versions the player already has. The host
     * keeps the versions of the joined-game commands.
     *
     * @param command the new net player command
     */
    private void executeNewNetPlayer(byte @NotNull [] command) {
        int player = command[1] & BYTE_MASK;
        int index = PlayerSlots.getPlayerIndex(player);

        if (this.host || this.state.compareTo(State.LOBBY) < 0 || index < 0) {
            return;
        }

        ByteBuffer words = ByteBuffer.wrap(command, NEW_NET_PLAYER_VERSIONS_OFFSET, PLAYER_VERSION_WORDS * Short.BYTES)
                                     .order(ByteOrder.LITTLE_ENDIAN);
        int flags = words.getShort() & JOIN_FLAGS_MASK;

        if (this.hasPlayerVersions(player)) {
            flags |= this.playerVersions[index][0];
        }

        this.setPlayerVersions(player, flags, words.getShort() & WORD_MASK, words.getShort() & WORD_MASK);
    }

    /**
     * Decrements the countdown after a completed step. At {@link #TURNS_IN_TRANSIT} plus {@link #SAVED_DATA_STEPS}, the
     * host queues the seed and saved-slot bytes while joiners wait for them. At zero, the game starts.
     */
    private void countDown() {
        if (this.countdown == 0) {
            return;
        }

        this.countdown--;

        if (this.countdown == TURNS_IN_TRANSIT + SAVED_DATA_STEPS) {
            if (this.host) {
                this.state = State.SAVED_DATA_QUEUED;

                ByteBuffer command = ByteBuffer.allocate(SAVED_DATA_SIZE).order(ByteOrder.LITTLE_ENDIAN);

                command.put((byte) ReplayCommandIds.SAVED_DATA).putInt(this.seedSource.getAsInt())
                       .put(this.startBytes, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
                this.savedDataCommand = command.array();
            } else {
                this.state = State.WAITING_FOR_SAVED_DATA;
            }
        }

        if (this.countdown == 0) {
            this.state = State.GAME;
        }
    }

    /**
     * Handles the host's color request after the request check: a color that is not available
     * ({@link #isColorAvailable}) sets the slot to {@link LobbyTable#COLOR_DEFAULT}, otherwise the slot takes it; the host sets the
     * color and queues {@code 0x68} for the other machines.
     * <p>
     * In a team game the check compares forces instead of slots, and a force with a computer takes the color on every
     * slot; the pending buffer holds one {@code 0x68}, so other machines learn only the last slot's color.
     * Requests are refused when a saved game is open.
     *
     * @param player the requesting player
     * @param slot   the requested slot, or {@link #OWN_SLOT}
     * @param color  the requested color
     */
    private void requestColor(int player, int slot, int color) {
        int senderIndex = this.getPlayerSlot(player);

        if (senderIndex < 0) {
            return;
        }

        int senderSlot = LobbyTable.getSlotId(senderIndex);
        int target = slot == OWN_SLOT ? senderSlot : slot;
        int changed = this.table.applyColorRequest(this.getOptions(), target, color, senderIndex, this.savedGame != null);

        if (changed >= 0) {
            this.colorCommand = new byte[]{COLOR_COMMAND, (byte) changed, (byte) this.table.getColor(changed)};
        }
    }

    /**
     * Handles the host's race request (command {@code 0x41} {@code {slot, race}}, in the lobby state): the slot
     * {@link #OWN_SLOT} is the sender's own; the request check {@link #isRaceChangeAllowed} must pass; in a team game
     * whose target force has a computer every slot of that force takes the race, otherwise the slot alone; each changed
     * slot's record is queued as its {@code 0x3e}.
     *
     * @param player the requesting player
     * @param slot   the requested slot, or {@link #OWN_SLOT}
     * @param race   the requested race byte
     */
    private void requestRace(int player, int slot, int race) {
        int senderIndex = this.getPlayerSlot(player);

        if (this.state.compareTo(State.LOBBY) < 0 || senderIndex < 0) {
            return;
        }

        int target = slot == OWN_SLOT ? LobbyTable.getSlotId(senderIndex) : slot;

        if (!this.isRaceChangeAllowed(target, race, senderIndex)) {
            return;
        }

        for (int member : this.table.applyRaceRequest(this.getOptions(), target, race)) {
            this.slotCommands[member] = createSlotCommand(member, this.table.getRecord(member));
        }
    }

    /**
     * Handles the host's force change of Use Map Settings (command {@code 0x43}), in the lobby state: the sender moves to the slot
     * the table reserves for the force ({@link LobbyTable#reserveForceSlot}); the move ({@link #moveSlot}) queues a slot change for
     * both slots.
     *
     * @param player the requesting player
     * @param force  the requested force
     */
    private void moveToForce(int player, int force) {
        if (this.state.compareTo(State.LOBBY) < 0) {
            return;
        }

        int sourceIndex = this.getPlayerSlot(player);
        int target = this.table.reserveForceSlot(this.getOptions(), sourceIndex, force, this.pendingSlots);

        if (target < 0) {
            return;
        }

        this.moveSlot(sourceIndex, target);
    }

    /**
     * Handles the host's move request (command {@code 0x38} {@code {force, observer, slot}}), in the lobby state only:
     * <ul>
     * <li>to a force (observer byte {@code 0}): unless the sender has a request under way, the slot the table reserves
     * ({@link LobbyTable#reserveMoveSlot}); the request flag is set and the swap {@code 0x45} {@code {sender slot, slot}} queued;</li>
     * <li>to the observers (observer byte nonzero): the observer slot the table reserves ({@link LobbyTable#reserveObserverMoveSlot}) by
     * the swap {@code 0x45} {@code {slot of the request, observer slot}}; the request's slot byte goes into the swap as it came, so a
     * byte that names no slot makes a swap that no machine executes ({@link #applySwap}).</li>
     * </ul>
     *
     * @param player  the requesting player
     * @param command the move request command
     */
    private void handleMoveRequest(int player, byte @NotNull [] command) {
        if (this.state != State.LOBBY) {
            return;
        }

        int sourceIndex = this.getPlayerSlot(player);
        int playerIndex = PlayerSlots.getPlayerIndex(player);

        if (sourceIndex < 0) {
            return;
        }

        if (command[MOVE_REQUEST_OBSERVER_OFFSET] == 0) {
            int force = command[1] & BYTE_MASK;

            if (this.pendingRequests[playerIndex]) {
                return;
            }

            int target = this.table.reserveMoveSlot(sourceIndex, force, this.pendingSlots);

            if (target < 0) {
                return;
            }

            this.pendingRequests[playerIndex] = true;
            this.queueSwap(LobbyTable.getSlotId(sourceIndex), LobbyTable.getSlotId(target));

            return;
        }

        int target = this.table.reserveObserverMoveSlot(sourceIndex, this.pendingSlots);

        // The swap carries the request's slot byte as it came.
        if (target >= 0) {
            this.queueSwap(command[MOVE_REQUEST_SLOT_OFFSET] & BYTE_MASK, LobbyTable.getSlotId(target));
        }
    }

    /**
     * Applies the host's slot state command ({@code 0x44} {@code {slot, state}}) from the host, in the lobby, for a slot
     * byte that is a player or observer slot ID ({@link PlayerSlots#isPlayerId}): the table applies the state
     * ({@link LobbyTable#applySlotState}, never to the host's own slot); each changed slot's change {@code 0x3e} and, while
     * the slot's color is not locked, its color back to the default ({@code 0x68} {@code {slot, 0x16}}) are queued.
     *
     * @param slot  the slot byte
     * @param state the slot state
     */
    private void applySlotState(int slot, int state) {
        int index = PlayerSlots.getPlayerIndex(slot);

        if (this.state.compareTo(State.LOBBY) < 0 || !PlayerSlots.isPlayerId(slot)) {
            return;
        }

        List<Integer> changed = this.table.applySlotState(this.getOptions(), index, state, this.getPlayerSlot(LobbyTable.HOST_PLAYER_ID));

        if (changed == null) {
            return;
        }

        for (int member : changed) {
            this.slotCommands[member] = createSlotCommand(member, this.table.getRecord(member));

            if (member < PlayerTable.PLAYABLE_PLAYER_SLOTS && !this.table.isColorLocked(member)) {
                this.colorCommand = new byte[]{COLOR_COMMAND, (byte) member, (byte) LobbyTable.COLOR_DEFAULT};
            }
        }

        this.updateSlotCounts();
    }

    /**
     * Applies the host's swap ({@code 0x45} {@code {slot, slot}}) in the lobby when the table allows it
     * ({@link LobbyTable#isSwapAllowed}): the two slots exchange their occupants; each slot
     * keeps its race and force. A player moving between a player slot and an observer slot becomes a human ({@code 2}) or
     * an observer ({@code 9}), an open slot open ({@code 6}) or an open observer slot ({@code 0xC}) ({@link LobbyTable#swapSlots}).
     * Both slots' changes {@code 0x3e} are queued.
     *
     * @param first  the first slot byte
     * @param second the second slot byte
     */
    private void applySwap(int first, int second) {
        if (this.state.compareTo(State.LOBBY) < 0 || !LobbyTable.isSwapAllowed(first, second)) {
            return;
        }

        int firstIndex = PlayerSlots.getPlayerIndex(first);
        int secondIndex = PlayerSlots.getPlayerIndex(second);

        this.table.swapSlots(firstIndex, secondIndex);
        this.playerSlots.update(this.table.getRecords(), LobbyTable.RECORDS);

        this.slotCommands[firstIndex]  = createSlotCommand(firstIndex, this.table.getRecord(firstIndex));
        this.slotCommands[secondIndex] = createSlotCommand(secondIndex, this.table.getRecord(secondIndex));
        this.updateSlotCounts();
    }


    /**
     * Handles the host's team change of a team game (command {@code 0x42}), in the lobby state: the sender moves to the slot the
     * table finds in the team ({@link LobbyTable#findTeamSlot}).
     *
     * @param player the requesting player
     * @param team   the requested team
     */
    private void moveToTeam(int player, int team) {
        if (this.state.compareTo(State.LOBBY) < 0) {
            return;
        }

        int sourceIndex = this.getPlayerSlot(player);
        int target = this.table.findTeamSlot(this.getOptions(), sourceIndex, team);

        if (target >= 0) {
            this.moveSlot(sourceIndex, target);
        }
    }

    /**
     * Moves a player's record to another slot: the target takes the record with its own race and force; the source
     * returns to its released type ({@link LobbyTable#moveSlot}) keeping its race and force. Between a player slot and an observer slot the type
     * follows the slot kind (human {@code 2} and observer {@code 9}). Both slots' changes {@code 0x3e} are queued.
     *
     * @param sourceIndex      the record index of the moving player
     * @param destinationIndex the record index of the target slot
     */
    private void moveSlot(int sourceIndex, int destinationIndex) {
        this.table.moveSlot(sourceIndex, destinationIndex);
        this.playerSlots.update(this.table.getRecords(), LobbyTable.RECORDS);

        this.slotCommands[sourceIndex]      = createSlotCommand(sourceIndex, this.table.getRecord(sourceIndex));
        this.slotCommands[destinationIndex] = createSlotCommand(destinationIndex, this.table.getRecord(destinationIndex));
    }


    /**
     * @param playerId the network player ID, {@code -1} for none
     * @return {@code true} if the player is the local player or a remote peer of the session, {@code false} otherwise
     */
    private boolean isSessionPlayer(int playerId) {
        if (playerId < 0) {
            return false;
        }

        if (playerId == this.session.getLocalId()) {
            return true;
        }

        return this.session.findPeer(playerId) != null;
    }

    /**
     * @param playerId the network player ID, {@code -1} for none
     * @return the name of the local player or a remote peer of the session, empty for any other player
     */
    private @NotNull String getPlayerName(int playerId) {
        if (playerId < 0) {
            return "";
        }

        if (playerId == this.session.getLocalId()) {
            return this.localName;
        }

        ProviderPeer peer = this.session.findPeer(playerId);

        return peer != null ? peer.getName() : "";
    }

    /**
     * @param player the network player ID, {@code -1} for none
     * @return {@code true} if the player's version state is {@link #VERSIONS_PRESENT}, {@code false} otherwise
     */
    private boolean hasPlayerVersions(int player) {
        int index = PlayerSlots.getPlayerIndex(player);

        return index >= 0 && this.playerVersionStates[index] == VERSIONS_PRESENT;
    }

    /**
     * Sets a player's version WORDs when the player is in the session ({@link #isSessionPlayer}); its version state becomes
     * {@link #VERSIONS_PRESENT}. Nothing changes for any other player.
     *
     * @param player     the network player ID
     * @param flags      the flags WORD
     * @param secondWord the second WORD
     * @param version    the lobby protocol version WORD
     */
    private void setPlayerVersions(int player, int flags, int secondWord, int version) {
        int index = PlayerSlots.getPlayerIndex(player);

        if (index < 0 || !this.isSessionPlayer(player)) {
            return;
        }

        this.playerVersions[index]      = new int[]{flags, secondWord, version};
        this.playerVersionStates[index] = VERSIONS_PRESENT;
    }


    /**
     * Handles the host's processing of a joined-game command: outside the lobby state the lobby error {@code 4}
     * ({@link LobbyError#UNJOINABLE}), the version check (refusal {@code 7}), with a saved game the saved game check (refusal
     * {@code 5}), then the player's placement ({@link LobbyTable#placePlayer}, refusal {@code 2}), the player's block, the players'
     * slots ({@link PlayerSlots#update}) and the player's version WORDs ({@link #setPlayerVersions}), then slot changes for
     * every slot, a new net player {@code 0x3f} {@code {network player ID, versions}} for every player a record names (zero
     * versions for a player without versions, one that left), {@code 0x49} to everyone, the slot tables
     * ({@link #sendSlotTable}) of every record's player to the new one (a player named by two records gets two) and the new
     * one's to the others, the lobby data command, the download percent again and the map information.
     *
     * @param player  the joining player
     * @param command the joined-game command
     */
    private void joinPlayer(int player, byte @NotNull [] command) {
        if (this.state != State.LOBBY) {
            LOGGER.info("LAN LOBBY JOIN REFUSED: player " + player + ", lobby state " + this.state + " (0x4e 4)");
            this.session.sendMessage(player, new byte[]{MESSAGE_REFUSAL, (byte) LobbyError.UNJOINABLE.getCode()});

            return;
        }

        ByteBuffer fields = ByteBuffer.wrap(command).order(ByteOrder.LITTLE_ENDIAN);

        if ((fields.getShort(JOIN_VERSION_OFFSET) & WORD_MASK) != JOIN_VERSION) {
            this.session.sendMessage(player, new byte[]{MESSAGE_REFUSAL, (byte) LobbyError.VERSION_MISMATCH.getCode()});

            return;
        }

        // With a saved game the joiner's lobby slot and record slot must be player slots and its file's random state the
        // host's, otherwise refusal 5 (chatINVALIDSAVE).
        SaveGameInformation saved = this.savedGame;
        int roomSlot = command[JOIN_ROOM_SLOT_OFFSET] & BYTE_MASK;
        int recordSlot = command[JOIN_RECORD_SLOT_OFFSET] & BYTE_MASK;

        if (saved != null && (roomSlot >= PlayerTable.PLAYABLE_PLAYER_SLOTS || recordSlot >= PlayerTable.PLAYABLE_PLAYER_SLOTS ||
                              fields.getInt(JOIN_RANDOM_STATE_OFFSET) != saved.getRandomState())) {
            LOGGER.info("LAN LOBBY JOIN REFUSED: player " + player + ", another saved game (0x4e 5)");
            this.session.sendMessage(player, new byte[]{MESSAGE_REFUSAL, (byte) LobbyError.INVALID_SAVE.getCode()});

            return;
        }

        int index = this.table.placePlayer(this.getOptions(),
                                           this.pendingSlots,
                                           saved == null ? null : this.startBytes, saved == null ? null : this.savedRaces,
                                           player, this.getPlayerName(player),
                                           roomSlot, recordSlot);

        if (index < 0) {
            LOGGER.info("LAN LOBBY JOIN REFUSED: player " + player + ", no slot (0x4e 2)");
            this.session.sendMessage(player, new byte[]{MESSAGE_REFUSAL, (byte) LobbyError.SLOT_CLOSED.getCode()});

            return;
        }

        int playerIndex = PlayerSlots.getPlayerIndex(player);

        System.arraycopy(command, JOIN_BLOCK_OFFSET, this.playerBlocks[playerIndex], 0, PLAYER_BLOCK_SIZE);

        int flags = fields.getShort(JOIN_FLAGS_OFFSET) & JOIN_FLAGS_MASK | (command[JOIN_FLAG_BYTE_OFFSET] != 0 ? JOIN_FLAG_BYTE_BIT : 0);

        this.playerSlots.update(this.table.getRecords(), LobbyTable.RECORDS);
        this.setPlayerVersions(player, flags, fields.getShort(JOIN_SECOND_WORD_OFFSET) & WORD_MASK, fields.getShort(JOIN_VERSION_OFFSET) & WORD_MASK);

        for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
            int owner = this.table.getRecord(slot).getPlayerId();
            int ownerIndex = PlayerSlots.getPlayerIndex(owner);

            this.slotCommands[slot] = createSlotCommand(slot, this.table.getRecord(slot));

            // Every record that names a player queues that player's one command, a record the player released too, with zero
            // versions once the player left.
            if (ownerIndex >= 0) {
                int[] versions = this.hasPlayerVersions(owner) ? this.playerVersions[ownerIndex] : new int[PLAYER_VERSION_WORDS];
                ByteBuffer newPlayer = ByteBuffer.allocate(NEW_NET_PLAYER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

                newPlayer.put((byte) ReplayCommandIds.NEW_NET_PLAYER).put((byte) owner);

                for (int word : versions) {
                    newPlayer.putShort((short) word);
                }

                this.playerCommands[ownerIndex] = newPlayer.array();
            }
        }

        ByteBuffer joinedMessage = ByteBuffer.allocate(PLAYER_JOINED_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        joinedMessage.put((byte) MESSAGE_PLAYER_JOINED).putInt(player);
        this.session.sendMessage(ALL_PLAYERS, joinedMessage.array());

        for (int slot : SLOT_TABLE_ORDER) {
            this.sendSlotTable(player, this.table.getRecord(slot).getPlayerId());
        }

        this.sendSlotTable(OTHER_PLAYERS, player);

        if (this.setup != null) {
            byte[] data = new byte[LOBBY_DATA_COMMAND_SIZE];

            data[0] = LOBBY_DATA_COMMAND;
            System.arraycopy(this.table.getLobbyData(), 0, data, 1, LobbyTable.LOBBY_DATA_SIZE);
            this.lobbyDataCommand    = data;
            this.sentDownloadPercent = DOWNLOAD_UNKNOWN;

            // Sends the shared map's information to the player.
            LanMapTransfer.SharedFile shared = this.sharedMap;

            if (shared != null) {
                this.mapTransfer.addPlayer(shared, player);
            }
        }

        this.updateSlotCounts();
        LOGGER.info("LAN LOBBY JOINED: player " + player + " takes slot " + index + " (type " + this.table.getRecord(index).getType() + ", race " +
                    this.table.getRecord(index).getRace() + ", force " + this.table.getRecord(index).getTeam() + ")");
    }

    /**
     * Sends message {@code 0x5e}, the network player ID and its {@code 350}-byte block padded to {@code 352} bytes, when the player has versions
     * ({@link #hasPlayerVersions}) and the target is every player, every other player or a player with versions.
     *
     * @param target the target's network player ID, {@link #ALL_PLAYERS} or {@link #OTHER_PLAYERS}
     * @param player the network player ID whose block is sent, {@code -1} for none
     */
    private void sendSlotTable(int target, int player) {
        if (!this.hasPlayerVersions(player) || (target != ALL_PLAYERS && target != OTHER_PLAYERS && !this.hasPlayerVersions(target))) {
            return;
        }

        byte[] message = new byte[SLOT_TABLE_SIZE];

        message[0] = MESSAGE_SLOT_TABLE;
        message[1] = (byte) player;
        System.arraycopy(this.playerBlocks[PlayerSlots.getPlayerIndex(player)], 0, message, SLOT_TABLE_BLOCK_OFFSET, PLAYER_BLOCK_SIZE);
        this.session.sendMessage(target, message);
    }
}
