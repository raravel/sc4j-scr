package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/**
 * Holds the lobby table of an SC:R room: the records of the twelve room slots (eight player slots and four observer slots), the game settings message
 * {@code 0x4a} with the map's template, and the lobby data {@code 0x69} with the slot colors and locks.
 * <p>
 * It derives both messages from a map and game options ({@link #create}), checks the slot requests (races, colors, computers, forces,
 * observers), applies the host's slot changes and gives the table the game start resolves
 * ({@link #createResolutionTable(RoomGameOptions)}). The room that holds it sends the changed slots to its players.
 */
public final class LobbyTable {
    /**
     * The number of room slots: eight player slots and four observer slots.
     */
    public static final int RECORDS = PlayerTable.PLAYABLE_PLAYER_SLOTS + PlayerTable.OBSERVER_SLOTS;
    /**
     * The per-slot byte without a saved slot, its reset value. The byte names the saved record slot a room slot's player
     * plays in a saved game; {@code 0x48} carries the eight player bytes to every machine.
     */
    public static final int NO_SAVED_SLOT = 8;
    /**
     * The network player ID of the room's host.
     */
    public static final int HOST_PLAYER_ID = 0;

    /**
     * The player type of an open slot.
     */
    public static final int TYPE_OPEN = PlayerTypes.EITHER_PREFER_HUMAN;
    /**
     * The player type of an observer.
     */
    public static final int TYPE_OBSERVER = PlayerTypes.OBSERVER;
    /**
     * The player type of an open observer slot.
     */
    public static final int TYPE_OBSERVER_OPEN = 0x0C;

    /**
     * The number of forces.
     */
    public static final int FORCES = 4;

    /**
     * The color of a slot without a chosen color (the value of an unset entry).
     */
    public static final int COLOR_DEFAULT = LobbyResolution.COLOR_NONE;
    /**
     * The number of color values the request check accepts: {@code 0..0x16}.
     */
    public static final int COLOR_COUNT = 0x17;
    /**
     * The color of a slot whose map sets an RGB color of its own ({@code MapSpecified}).
     */
    public static final int COLOR_MAP_SPECIFIED = 0x17;

    /**
     * The slot state of the host's slot command {@code 0x44}: computer.
     */
    public static final int SLOT_COMPUTER = 0;
    /**
     * The slot state of the host's slot command {@code 0x44}: open.
     */
    public static final int SLOT_OPEN = 1;
    /**
     * The slot state of the host's slot command {@code 0x44}: closed.
     */
    public static final int SLOT_CLOSED = 2;

    /**
     * The game settings message {@code 0x4a}: its id, its size and the offsets of its fields.
     */
    static final int MESSAGE_GAME_SETTINGS = 0x4A;
    static final int GAME_SETTINGS_SIZE = 63;
    private static final int SETTINGS_TILESET_OFFSET = 1;
    private static final int SETTINGS_TEMPLATE_TYPES_OFFSET = 7;
    private static final int SETTINGS_TEMPLATE_RACES_OFFSET = 0x13;
    private static final int SETTINGS_SAVED_TYPES_OFFSET = 0x1F;
    private static final int SETTINGS_FORCES_OFFSET = 0x2B;
    private static final int SETTINGS_FORCE_FLAGS_OFFSET = 0x33;
    private static final int SETTINGS_SELECTABLE_RACES_OFFSET = 0x37;

    /**
     * The size of the lobby data, the {@code 0x69} command after its id.
     */
    static final int LOBBY_DATA_SIZE = 0x99;
    /**
     * Lobby data: the custom color flag.
     */
    private static final int LOBBY_DATA_CUSTOM_COLOR_FLAG = 0;
    /**
     * Lobby data: the per-slot bytes that keep a slot's map color out of the color pass.
     */
    private static final int LOBBY_DATA_COLOR_KEPT = 1;
    /**
     * Lobby data: the per-slot color locks.
     */
    private static final int LOBBY_DATA_COLOR_LOCKS = 9;
    /**
     * Lobby data: the eight slot colors.
     */
    static final int LOBBY_DATA_COLORS = 17;
    /**
     * Lobby data: the custom color table of the eight slots, which holds the map color of a slot whose {@code CRGB} section fixes its own color.
     */
    private static final int LOBBY_DATA_CUSTOM_COLORS = 25;

    /**
     * The {@code FORC} section: eight force bytes, four force name string WORDs, four force flags.
     */
    private static final int FORC_SIZE = 20;
    private static final int FORC_NAMES_OFFSET = 8;
    private static final int FORC_FLAGS_OFFSET = 16;
    /**
     * The forces of Top vs Bottom's top and bottom slots.
     */
    private static final int TOP_FORCE = 1;
    private static final int BOTTOM_FORCE = 2;

    /**
     * The color that is never available.
     */
    private static final int COLOR_RESERVED = 0xE;
    /**
     * The last color index a {@code CRGB} slot may name.
     */
    private static final int COLOR_LAST_INDEX = 0x15;
    /**
     * The {@code CRGB} section: eight RGB triples, then eight color modes.
     */
    private static final int CRGB_SIZE = 32;
    private static final int CRGB_MODES = 24;
    private static final int CRGB_TRIPLE_SIZE = 3;
    /**
     * The byte of a triple that names a color index.
     */
    private static final int CRGB_INDEX_BYTE = 2;
    private static final int CRGB_RANDOM = 0;
    private static final int CRGB_PLAYER_CHOICE = 1;
    private static final int CRGB_MAP_COLOR = 2;
    /**
     * The tileset bits of the map's tileset value.
     */
    private static final int TILESET_MASK = 7;
    /**
     * The colors each tileset hides (badlands, platform, installation, ashworld, jungle, desert, ice, twilight).
     */
    private static final int @NotNull [] @NotNull [] HIDDEN_COLORS = {{}, {0x15, 0x14}, {}, {0x15, 0x14}, {}, {4}, {6}, {0xD}};
    /**
     * Groups of colors too similar to share a lobby.
     */
    private static final int @NotNull [] @NotNull [] SIMILAR_COLORS = {{1, 0xD, 0x12}, {2, 8, 0xC}, {7, 9, 0x11}};

    /**
     * The mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The mask of an unsigned WORD.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Creates a {@link LobbyTable} instance of a new game's lobby from a map and game options, before any player takes a slot.
     * <p>
     * The template records come from {@code OWNR} and {@code SIDE} (a selectable race {@code 5} becomes {@code 7} and sets the slot's
     * settings byte) with the map forces; slots {@code 8..11} are cleared. Outside Use Map Settings the playable types become open slots and
     * the forces clear. The types are saved, the game type's teams are applied, and the live records are the template records with closed
     * observer slots. The lobby data takes the map's colors from its {@code CRGB} section.
     *
     * @param map     the scenario
     * @param options the game options
     * @return the created {@link LobbyTable} instance
     */
    public static @NotNull LobbyTable create(@NotNull ChkFile map, @NotNull RoomGameOptions options) {
        byte[] owners = map.getSection(ChkFile.OWNER_SECTION);
        byte[] sides = map.getSection(ChkFile.RACE_SECTION);
        byte[] forceSection = readForceSection(map);

        int[] type = new int[RECORDS];
        int[] race = new int[RECORDS];
        int[] force = new int[RECORDS];
        byte[] settings = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            type[slot] = owners != null && slot < owners.length ? owners[slot] & BYTE_MASK : 0;
            race[slot] = sides != null && slot < sides.length ? sides[slot] & BYTE_MASK : 0;

            if (race[slot] == ScrRaceIds.USER_SELECTABLE) {
                race[slot]     = LobbyResolution.SELECTABLE_RACE;
                settings[slot] = 1;
            }
        }

        // The FORC force plus one for slots of the playable types (rescuable to neutral), else 0; then the four flags.
        byte[] forces = new byte[RECORDS];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (type[slot] >= PlayerTypes.RESCUE_PASSIVE && type[slot] <= PlayerTypes.NEUTRAL) {
                forces[slot] = (byte) ((forceSection[slot] & BYTE_MASK) + 1);
                force[slot]  = forces[slot];
            }
        }

        System.arraycopy(forceSection, FORC_FLAGS_OFFSET, forces, PlayerTable.PLAYABLE_PLAYER_SLOTS, FORCES);

        if (!options.isUseMapSettings()) {
            for (int slot = 0; slot < RECORDS; slot++) {
                if (type[slot] == PlayerTypes.RESCUE_PASSIVE || type[slot] == PlayerTypes.RESCUE_ACTIVE ||
                    type[slot] == PlayerTypes.EITHER_PREFER_COMPUTER || type[slot] == PlayerTypes.NEUTRAL) {
                    type[slot] = TYPE_OPEN;
                }

                force[slot] = 0;
            }
        }

        byte[] savedTypes = new byte[RECORDS];

        for (int slot = 0; slot < RECORDS; slot++) {
            savedTypes[slot] = (byte) type[slot];
        }

        applyTeams(options, type, race, force);

        byte[] templateTypes = new byte[RECORDS];
        byte[] templateRaces = new byte[RECORDS];
        MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[RECORDS];

        for (int slot = 0; slot < RECORDS; slot++) {
            templateTypes[slot] = (byte) type[slot];
            templateRaces[slot] = (byte) race[slot];
            records[slot]       = slot < PlayerTable.PLAYABLE_PLAYER_SLOTS
                                  ? new MeleeGameSetup.PlayerRecord(-1, type[slot], race[slot], force[slot], "")
                                  : new MeleeGameSetup.PlayerRecord(-1, PlayerTypes.CLOSED, 0, 0, "");
        }

        byte[] gameSettings = createGameSettings(map.getTileset(),
                                                 map.getWidth(), map.getHeight(),
                                                 templateTypes, templateRaces, savedTypes,
                                                 forces, settings);

        return new LobbyTable(map.getTileset(), records, gameSettings, createLobbyData(map, options));
    }

    /**
     * Creates a {@link LobbyTable} instance of a joiner's lobby before the host's messages fill it: empty records ({@link PlayerTypes#NONE}),
     * no game settings, every slot color {@link #COLOR_DEFAULT} and the tileset {@code 0}.
     *
     * @return the created {@link LobbyTable} instance
     */
    public static @NotNull LobbyTable createEmpty() {
        MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[RECORDS];
        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        for (int index = 0; index < RECORDS; index++) {
            records[index] = new MeleeGameSetup.PlayerRecord(-1, PlayerTypes.NONE, 0, 0, "");
        }

        Arrays.fill(lobbyData, LOBBY_DATA_COLORS, LOBBY_DATA_COLORS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) COLOR_DEFAULT);

        return new LobbyTable(0, records, new byte[0], lobbyData);
    }

    /**
     * Reads the four force names of a map's {@code FORC} section (a {@code STR} index, {@code 0} for none, which reads empty).
     *
     * @param map the scenario
     * @return the four force names as the map stores them
     */
    public static byte @NotNull [] @NotNull [] readForceNames(@NotNull ChkFile map) {
        byte[] forceSection = readForceSection(map);
        List<byte[]> strings = map.getStringBytes();
        byte[][] names = new byte[FORCES][];

        for (int index = 0; index < FORCES; index++) {
            int nameOffset = FORC_NAMES_OFFSET + index * Short.BYTES;
            int stringNumber = LittleEndianUtils.readUnsigned16(forceSection, nameOffset);

            names[index] = stringNumber >= 1 && stringNumber <= strings.size() ? strings.get(stringNumber - 1) : new byte[0];
        }

        return names;
    }

    /**
     * Reads a map's {@code FORC} section, padded with zeros to its {@code 20} bytes.
     *
     * @param map the scenario
     * @return the section bytes
     */
    private static byte @NotNull [] readForceSection(@NotNull ChkFile map) {
        byte[] mapForceSection = map.getSection(ChkFile.FORCE_SECTION);
        byte[] forceSection = new byte[FORC_SIZE];

        if (mapForceSection != null) {
            System.arraycopy(mapForceSection, 0, forceSection, 0, Math.min(mapForceSection.length, forceSection.length));
        }

        return forceSection;
    }

    /**
     * Applies the game type's teams to the template records: a team game fills slots {@code 0..} team by team (slots per
     * team) as open slots with slot {@code 0}'s race; Top vs Bottom gives the first {@link RoomGameOptions#getSubTypeId()} playable slots
     * force {@code 1} and the others force {@code 2}, every used slot becoming open with slot {@code 0}'s race.
     *
     * @param options the game options
     * @param type    the twelve template types, updated in place
     * @param race    the twelve template races, updated in place
     * @param force   the twelve template forces, updated in place
     */
    private static void applyTeams(@NotNull RoomGameOptions options, int @NotNull [] type, int @NotNull [] race, int @NotNull [] force) {
        int firstRace = race[0];

        if (options.isTeamGame()) {
            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                int teamForce = options.getTeamForce(slot);

                if (teamForce != 0) {
                    type[slot]  = TYPE_OPEN;
                    race[slot]  = firstRace;
                    force[slot] = teamForce;
                }
            }
        } else if (options.isTopVsBottom()) {
            int[] team = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
            int topSlotCount = options.getSubTypeId();

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                if (type[slot] >= PlayerTypes.RESCUE_PASSIVE && type[slot] <= PlayerTypes.NEUTRAL) {
                    team[slot] = topSlotCount > 0 ? TOP_FORCE : BOTTOM_FORCE;
                    topSlotCount--;
                }
            }

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                if (type[slot] != PlayerTypes.NONE) {
                    type[slot]  = TYPE_OPEN;
                    race[slot]  = firstRace;
                    force[slot] = team[slot];
                }
            }
        }
    }

    /**
     * Creates the lobby data of a new game from the map's {@code CRGB} section: eight RGB triples, then a color mode per slot. Mode
     * {@code 1} leaves the color to the player; mode {@code 0} fixes it to Random, mode {@code 2} to the map's own RGB color
     * ({@link #COLOR_MAP_SPECIFIED}), any other mode to the color index of the triple's third byte (Random above {@code 0x15}). Every fixed
     * color is locked, so the color request check refuses changes. A map color also keeps the slot out of the network color pass, and a
     * loaded {@code CRGB} section sets the custom color flag. Without the section a Use Map Settings lobby keeps and locks every slot's map
     * color.
     *
     * @param map     the scenario
     * @param options the game options
     * @return the lobby data of {@code 0x69} after its id
     */
    private static byte @NotNull [] createLobbyData(@NotNull ChkFile map, @NotNull RoomGameOptions options) {
        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        Arrays.fill(lobbyData, LOBBY_DATA_COLORS, LOBBY_DATA_COLORS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) COLOR_DEFAULT);

        byte[] colorSection = map.getSection(ChkFile.PLAYER_COLORS_SECTION);

        if (colorSection != null && colorSection.length == CRGB_SIZE) {
            int[] mapColors = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

            Arrays.fill(mapColors, -1);

            lobbyData[LOBBY_DATA_CUSTOM_COLOR_FLAG] = 1;

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                int mode = colorSection[CRGB_MODES + slot] & BYTE_MASK;

                if (mode == CRGB_PLAYER_CHOICE) {
                    continue;
                }

                int index = colorSection[slot * CRGB_TRIPLE_SIZE + CRGB_INDEX_BYTE] & BYTE_MASK;

                lobbyData[LOBBY_DATA_COLORS + slot]      = (byte) (mode == CRGB_RANDOM ? COLOR_DEFAULT
                                                                                       : mode == CRGB_MAP_COLOR ? COLOR_MAP_SPECIFIED
                                                                                                                : index <= COLOR_LAST_INDEX ? index : COLOR_DEFAULT);
                lobbyData[LOBBY_DATA_COLOR_LOCKS + slot] = 1;

                if (mode == CRGB_MAP_COLOR) {
                    int triple = slot * CRGB_TRIPLE_SIZE;

                    lobbyData[LOBBY_DATA_COLOR_KEPT + slot] = 1;
                    mapColors[slot]                         = (colorSection[triple] & BYTE_MASK) << Short.SIZE |
                                                              (colorSection[triple + 1] & BYTE_MASK) << Byte.SIZE |
                                                              colorSection[triple + 2] & BYTE_MASK;
                }
            }

            System.arraycopy(PlayerColorRows.encodeCustomColors(mapColors), 0,
                             lobbyData, LOBBY_DATA_CUSTOM_COLORS,
                             PlayerTable.PLAYABLE_PLAYER_SLOTS * PlayerColorRows.CUSTOM_COLOR_ENTRY_SIZE);
        } else if (options.getTypeId() == GameTemplate.TYPE_USE_MAP_SETTINGS) {
            Arrays.fill(lobbyData, LOBBY_DATA_COLOR_KEPT, LOBBY_DATA_COLOR_KEPT + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) 1);
            Arrays.fill(lobbyData, LOBBY_DATA_COLOR_LOCKS, LOBBY_DATA_COLOR_LOCKS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) 1);
            Arrays.fill(lobbyData, LOBBY_DATA_COLORS, LOBBY_DATA_COLORS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) COLOR_MAP_SPECIFIED);
        }

        return lobbyData;
    }

    /**
     * Creates the lobby data of a saved game, which keeps its colors: every slot's color is locked, so the color requests are refused, and
     * every slot shows {@link #COLOR_DEFAULT}.
     *
     * @return the lobby data of {@code 0x69} after its id
     */
    public static byte @NotNull [] createSavedLobbyData() {
        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        Arrays.fill(lobbyData, LOBBY_DATA_COLOR_LOCKS, LOBBY_DATA_COLOR_LOCKS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) 1);
        Arrays.fill(lobbyData, LOBBY_DATA_COLORS, LOBBY_DATA_COLORS + PlayerTable.PLAYABLE_PLAYER_SLOTS, (byte) COLOR_DEFAULT);

        return lobbyData;
    }

    /**
     * Creates the game settings message {@code 0x4a}: tileset, width, height, template types and races, the twelve saved template types,
     * the map forces, the eight settings bytes.
     *
     * @param tileset       the map tileset
     * @param width         the map width
     * @param height        the map height
     * @param templateTypes the twelve template types
     * @param templateRaces the twelve template races
     * @param savedTypes    the twelve saved template types
     * @param forces        the twelve force bytes of the map (eight force bytes and four force flags)
     * @param settings      the eight settings bytes (the selectable races)
     * @return the game settings message
     */
    public static byte @NotNull [] createGameSettings(int tileset,
                                                      int width, int height,
                                                      byte @NotNull [] templateTypes, byte @NotNull [] templateRaces, byte @NotNull [] savedTypes,
                                                      byte @NotNull [] forces, byte @NotNull [] settings) {
        ByteBuffer message = ByteBuffer.allocate(GAME_SETTINGS_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        message.put((byte) MESSAGE_GAME_SETTINGS).putShort((short) tileset).putShort((short) width).putShort((short) height);
        message.put(templateTypes, 0, RECORDS).put(templateRaces, 0, RECORDS).put(savedTypes, 0, RECORDS).put(forces, 0, RECORDS);
        message.put(settings, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);

        return message.array();
    }

    /**
     * Creates a {@link LobbyResolution.Table} instance of the lobby table the game start resolves from a game settings message, the records
     * of the room slots and the lobby data. Every record keeps its network player ID, also an open record that names the player who released
     * it. The observer slots' records keep the network player IDs and names of their observers. The template forces a reset restores are a
     * team game's team forces ({@link RoomGameOptions#getTeamForce}), else the map forces of {@code 0x4a}. The table is a new game's: a saved
     * game's start gives a network player ID only to a human.
     *
     * @param options      the game options
     * @param gameSettings the game settings message {@code 0x4a}
     * @param records      the records of the twelve room slots
     * @param lobbyData    the lobby data of {@code 0x69} after its id
     * @return the created {@link LobbyResolution.Table} instance
     */
    public static LobbyResolution.@NotNull Table createResolutionTable(@NotNull RoomGameOptions options, byte @NotNull [] gameSettings,
                                                                       MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records,
                                                                       byte @NotNull [] lobbyData) {
        LobbyResolution.Table table = new LobbyResolution.Table();
        ByteBuffer settings = ByteBuffer.wrap(gameSettings).order(ByteOrder.LITTLE_ENDIAN);

        table.tileset = settings.getShort(SETTINGS_TILESET_OFFSET) & WORD_MASK;

        for (int index = 0; index < RECORDS; index++) {
            // Header slots 8..11 are player slots; the lobby's observers (records 8..11 here) do not take part.
            MeleeGameSetup.PlayerRecord record = index < PlayerTable.PLAYABLE_PLAYER_SLOTS
                                                 ? records[index]
                                                 : new MeleeGameSetup.PlayerRecord(-1, PlayerTypes.NONE, 0, 0, "");
            int mapForce = index < PlayerTable.PLAYABLE_PLAYER_SLOTS ? gameSettings[SETTINGS_FORCES_OFFSET + index] & BYTE_MASK : 0;

            table.playerId[index]     = record.getPlayerId();
            table.type[index]         = record.getType();
            table.race[index]         = record.getRace();
            table.team[index]         = record.getTeam();
            table.name[index]         = record.getName();
            table.templateType[index] = gameSettings[SETTINGS_TEMPLATE_TYPES_OFFSET + index] & BYTE_MASK;
            table.templateRace[index] = gameSettings[SETTINGS_TEMPLATE_RACES_OFFSET + index] & BYTE_MASK;
            table.savedType[index]    = gameSettings[SETTINGS_SAVED_TYPES_OFFSET + index] & BYTE_MASK;
            table.templateTeam[index] = options.isTeamGame() ? options.getTeamForce(index) : mapForce;
        }

        for (int observer = 0; observer < PlayerTable.OBSERVER_SLOTS; observer++) {
            MeleeGameSetup.PlayerRecord record = records[PlayerTable.PLAYABLE_PLAYER_SLOTS + observer];

            if (record.getType() == PlayerTypes.OBSERVER) {
                table.observerId[observer]   = record.getPlayerId();
                table.observerName[observer] = record.getName();
            }
        }

        byte[] customColors = Arrays.copyOfRange(lobbyData, LOBBY_DATA_CUSTOM_COLORS, LOBBY_DATA_SIZE);

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            table.selectableRace[slot] = gameSettings[SETTINGS_SELECTABLE_RACES_OFFSET + slot] != 0;
            table.lobbyColor[slot]     = lobbyData[LOBBY_DATA_COLORS + slot] & BYTE_MASK;
            table.colorLock[slot]      = lobbyData[LOBBY_DATA_COLOR_LOCKS + slot] != 0;
            table.colorKept[slot]      = lobbyData[LOBBY_DATA_COLOR_KEPT + slot] != 0;
            // A kept slot's custom color entry holds its map color.
            table.mapColor[slot] = table.colorKept[slot] ? PlayerColorRows.decodeCustomColor(customColors, slot) >>> Byte.SIZE : -1;
        }

        for (int force = 0; force < FORCES; force++) {
            table.forceFlags[force] = gameSettings[SETTINGS_FORCE_FLAGS_OFFSET + force] & BYTE_MASK;
        }

        table.customColorFlag = lobbyData[LOBBY_DATA_CUSTOM_COLOR_FLAG] != 0;

        return table;
    }

    /**
     * Creates a {@link LobbyResolution.Options} instance of a network game's options.
     *
     * @param options the game options
     * @return the created {@link LobbyResolution.Options} instance
     */
    public static LobbyResolution.@NotNull Options createResolutionOptions(@NotNull RoomGameOptions options) {
        byte[] bytes = options.getOptions();

        return new LobbyResolution.Options(true,
                                           options.isUseMapSettings(),
                                           bytes[GameTemplate.TEAMS],
                                           bytes[GameTemplate.START_POSITIONS] != 0,
                                           bytes[GameTemplate.TOURNAMENT] != 0);
    }

    /**
     * Checks whether a saved game's lobby keeps every slot in place: team games and Use Map Settings do; the others pack
     * their open slots.
     *
     * @param options the game options
     * @return {@code true} if the game is a team game or uses Use Map Settings, {@code false} otherwise
     */
    public static boolean isSavedInPlace(@NotNull RoomGameOptions options) {
        return options.isTeamGame() || options.isUseMapSettings();
    }

    /**
     * Gives a lobby slot its saved slot unless taken: no slot may hold the saved slot already and the lobby slot must hold
     * none.
     *
     * @param savedSlots the twelve per-slot bytes
     * @param index      the record index
     * @param savedSlot  the saved slot {@code 0..7}
     * @return {@code true} if the slot took the saved slot, {@code false} otherwise
     */
    public static boolean assignSavedSlot(byte @NotNull [] savedSlots, int index, int savedSlot) {
        for (byte held : savedSlots) {
            if ((held & BYTE_MASK) == savedSlot) {
                return false;
            }
        }

        if ((savedSlots[index] & BYTE_MASK) != NO_SAVED_SLOT) {
            return false;
        }

        savedSlots[index] = (byte) savedSlot;

        return true;
    }

    /**
     * Returns the slot ID of a room slot: a player slot keeps its index and the observer slots follow
     * {@link PlayerTable#FIRST_OBSERVER_SLOT}.
     *
     * @param index the record index
     * @return the slot ID
     */
    public static int getSlotId(int index) {
        return index >= PlayerTable.PLAYABLE_PLAYER_SLOTS ? PlayerTable.FIRST_OBSERVER_SLOT + index - PlayerTable.PLAYABLE_PLAYER_SLOTS : index;
    }

    /**
     * Reads the record type of a slot state: computer {@code 5}, open {@code 6} (an observer slot {@code 0xC}), closed
     * {@code 8}.
     *
     * @param index the record index
     * @param state {@link #SLOT_COMPUTER}, {@link #SLOT_OPEN} or {@link #SLOT_CLOSED}
     * @return the record type
     */
    public static int getSlotType(int index, int state) {
        return switch (state) {
            case SLOT_COMPUTER -> PlayerTypes.EITHER_PREFER_COMPUTER;
            case SLOT_OPEN -> index >= PlayerTable.PLAYABLE_PLAYER_SLOTS ? TYPE_OBSERVER_OPEN : TYPE_OPEN;
            default -> PlayerTypes.CLOSED;
        };
    }

    /**
     * Checks whether a swap command names two slots that can swap: both bytes are player or observer slot IDs ({@link PlayerSlots#isPlayerId})
     * and they differ.
     *
     * @param first  the first slot byte
     * @param second the second slot byte
     * @return {@code true} if the two slots can swap, {@code false} otherwise
     */
    public static boolean isSwapAllowed(int first, int second) {
        return PlayerSlots.isPlayerId(first) && PlayerSlots.isPlayerId(second) && first != second;
    }

    /**
     * Reads the type an occupant's record takes in a slot: a human or an observer follows the slot kind, and so does an
     * open player or observer slot; any other type stays.
     *
     * @param type  the occupant's record type
     * @param index the record index of the slot
     * @return the record type in the slot
     */
    private static int getOccupantType(int type, int index) {
        boolean observer = index >= PlayerTable.PLAYABLE_PLAYER_SLOTS;

        return switch (type) {
            case PlayerTypes.HUMAN, TYPE_OBSERVER -> observer ? TYPE_OBSERVER : PlayerTypes.HUMAN;
            case TYPE_OPEN, TYPE_OBSERVER_OPEN -> observer ? TYPE_OBSERVER_OPEN : TYPE_OPEN;
            default -> type;
        };
    }


    /**
     * The tileset whose hidden colors no slot may take.
     */
    private final int tileset;

    private final @NotNull MeleeGameSetup.PlayerRecord @NotNull [] records;
    /**
     * The template types of the game settings: the type a player slot returns to when its player leaves it.
     */
    private final byte @NotNull [] templateTypes;

    private byte @NotNull [] gameSettings;
    private final byte @NotNull [] lobbyData;

    /**
     * Whether the host may give a computer the player slots a Use Map Settings map leaves to humans.
     */
    private boolean computersInHumanSlots;

    /**
     * Creates a {@link LobbyTable} instance from copies of its parts; the template types are the game settings' while they are known.
     *
     * @param tileset      the map tileset, whose hidden colors no slot may take
     * @param records      the records of the twelve room slots
     * @param gameSettings the game settings message {@code 0x4a}, or an empty array while it is not known
     * @param lobbyData    the lobby data of {@code 0x69} after its id: the custom color flag, eight bytes that keep the map colors, the eight color locks, the eight slot colors, {@code 128} more bytes
     */
    public LobbyTable(int tileset,
                      @NotNull MeleeGameSetup.PlayerRecord @NotNull [] records,
                      byte @NotNull [] gameSettings, byte @NotNull [] lobbyData) {
        this.tileset = tileset;

        this.records       = records.clone();
        this.templateTypes = new byte[RECORDS];

        this.gameSettings = gameSettings.clone();
        this.lobbyData    = Arrays.copyOf(lobbyData, LOBBY_DATA_SIZE);

        this.computersInHumanSlots = false;

        if (gameSettings.length == GAME_SETTINGS_SIZE) {
            System.arraycopy(gameSettings, SETTINGS_TEMPLATE_TYPES_OFFSET, this.templateTypes, 0, RECORDS);
        }
    }

    /**
     * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots {@code 0x80..0x83})
     * @return the room slot's record
     */
    public @NotNull MeleeGameSetup.PlayerRecord getRecord(int index) {
        return this.records[index];
    }

    /**
     * Sets the record of a room slot.
     *
     * @param index  the record index, {@code 0..11}
     * @param record the record
     */
    public void setRecord(int index, @NotNull MeleeGameSetup.PlayerRecord record) {
        this.records[index] = record;
    }

    /**
     * @return a copy of the records of the twelve room slots
     */
    public @NotNull MeleeGameSetup.PlayerRecord @NotNull [] getRecords() {
        return this.records.clone();
    }

    /**
     * @param index the record index, {@code 0..11}
     * @return the template type of the game settings, {@code 0} while they are not known
     */
    public int getTemplateType(int index) {
        return this.templateTypes[index] & BYTE_MASK;
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return the map force of the game settings: the {@code FORC} force plus one of a slot of a playable type, else {@code 0}
     */
    public int getMapForce(int slot) {
        return this.gameSettings[SETTINGS_FORCES_OFFSET + slot] & BYTE_MASK;
    }

    /**
     * @return a copy of the game settings message {@code 0x4a}, empty while it is not known
     */
    public byte @NotNull [] getGameSettings() {
        return this.gameSettings.clone();
    }

    /**
     * Sets the game settings message {@code 0x4a} a joiner received and takes its template types.
     *
     * @param gameSettings the game settings message
     */
    public void setGameSettings(byte @NotNull [] gameSettings) {
        this.gameSettings = gameSettings.clone();
        System.arraycopy(gameSettings, SETTINGS_TEMPLATE_TYPES_OFFSET, this.templateTypes, 0, RECORDS);
    }

    /**
     * @return {@code true} if the game settings message {@code 0x4a} is known, {@code false} otherwise
     */
    public boolean hasGameSettings() {
        return this.gameSettings.length == GAME_SETTINGS_SIZE;
    }

    /**
     * @return a copy of the lobby data of {@code 0x69} after its id
     */
    public byte @NotNull [] getLobbyData() {
        return this.lobbyData.clone();
    }

    /**
     * Sets the lobby data from the host's {@code 0x69} command.
     *
     * @param data   the bytes that hold the lobby data
     * @param offset the offset of the lobby data in the bytes
     */
    public void setLobbyData(byte @NotNull [] data, int offset) {
        System.arraycopy(data, offset, this.lobbyData, 0, LOBBY_DATA_SIZE);
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return the slot's color; {@link #COLOR_DEFAULT} when none was chosen
     */
    public int getColor(int slot) {
        return this.lobbyData[LOBBY_DATA_COLORS + slot] & BYTE_MASK;
    }

    /**
     * Sets a slot's color.
     *
     * @param slot  the slot, {@code 0..7}
     * @param color the color, {@code 0..}{@link #COLOR_DEFAULT}
     */
    public void setColor(int slot, int color) {
        this.lobbyData[LOBBY_DATA_COLORS + slot] = (byte) color;
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map fixes the slot's color (the lock table that {@code CRGB} sets; the color request check then refuses every change), {@code false} otherwise
     */
    public boolean isColorLocked(int slot) {
        return this.lobbyData[LOBBY_DATA_COLOR_LOCKS + slot] != 0;
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map lets the slot's player choose the race ({@code SIDE} {@code 5}, the game settings' byte of the slot; Use Map Settings allows a race change only then), {@code false} otherwise
     */
    public boolean isRaceSelectable(int slot) {
        return this.gameSettings.length == GAME_SETTINGS_SIZE && this.gameSettings[SETTINGS_SELECTABLE_RACES_OFFSET + slot] != 0;
    }

    /**
     * Sets whether the host may give a computer the player slots a Use Map Settings map leaves to humans ({@link #isComputerSlotAllowed}).
     * The host's slot state change then gives such a slot a computer of the slot's map race, {@link ScrRaceIds#RANDOM} where the player
     * chooses the race, and opens or closes it again with the slot's map race. Without it a Use Map Settings slot is only open or closed.
     *
     * @param allowed {@code true} to allow computers in those slots, {@code false} otherwise
     */
    public void setComputersInHumanSlotsAllowed(boolean allowed) {
        this.computersInHumanSlots = allowed;
    }


    /**
     * Creates a {@link LobbyTable} instance that copies this table.
     *
     * @return the created {@link LobbyTable} instance
     */
    public @NotNull LobbyTable copy() {
        LobbyTable copy = new LobbyTable(this.tileset, this.records, this.gameSettings, this.lobbyData);

        System.arraycopy(this.templateTypes, 0, copy.templateTypes, 0, RECORDS);
        copy.computersInHumanSlots = this.computersInHumanSlots;

        return copy;
    }

    /**
     * Creates a {@link LobbyTable} instance with this table's map (the tileset, size, forces and selectable races of {@code 0x4a}) and other
     * records, whose types and races become the template types and races and the saved types.
     *
     * @param records   the records of the twelve room slots
     * @param lobbyData the lobby data of {@code 0x69} after its id
     * @return the created {@link LobbyTable} instance
     * @throws IllegalStateException if the game settings are not known
     */
    public @NotNull LobbyTable createWithTemplate(@NotNull MeleeGameSetup.PlayerRecord @NotNull [] records, byte @NotNull [] lobbyData) {
        if (this.gameSettings.length != GAME_SETTINGS_SIZE) {
            throw Exceptions.newIllegalStateException("The game settings (0x4a) are not known.");
        }

        byte[] gameSettings = this.gameSettings.clone();

        for (int slot = 0; slot < RECORDS; slot++) {
            gameSettings[SETTINGS_TEMPLATE_TYPES_OFFSET + slot] = (byte) records[slot].getType();
            gameSettings[SETTINGS_TEMPLATE_RACES_OFFSET + slot] = (byte) records[slot].getRace();
            gameSettings[SETTINGS_SAVED_TYPES_OFFSET + slot]    = (byte) records[slot].getType();
        }

        return new LobbyTable(this.tileset, records, gameSettings, lobbyData);
    }

    /**
     * Creates a {@link LobbyResolution.Table} instance of the lobby table the game start resolves ({@link LobbyResolution}),
     * from what every machine holds alike: the live records, the game settings message {@code 0x4a} (template types and
     * races, saved types, the map forces and flags, the selectable-race bytes, the tileset) and the lobby data
     * {@code 0x69} (colors, locks, kept bytes), and the game options.
     *
     * @param options the game options
     * @return the created {@link LobbyResolution.Table} instance
     * @throws IllegalStateException if the game settings are not known yet
     */
    public LobbyResolution.@NotNull Table createResolutionTable(@NotNull RoomGameOptions options) {
        if (this.gameSettings.length != GAME_SETTINGS_SIZE) {
            throw Exceptions.newIllegalStateException("The game settings (0x4a) are not known yet.");
        }

        return createResolutionTable(options, this.gameSettings, this.records, this.lobbyData);
    }


    /**
     * Checks whether the host may set a player slot to a computer by the game type and the map: outside Use Map Settings every player slot;
     * in Use Map Settings a slot the map leaves to humans (template type {@link #TYPE_OPEN}) while the table allows computers there
     * ({@link #setComputersInHumanSlotsAllowed}). The force rule of a team game is not part of it.
     *
     * @param options the game options
     * @param index   the record index
     * @return {@code true} if the slot may hold a computer, {@code false} otherwise
     */
    public boolean isComputerSlotAllowed(@NotNull RoomGameOptions options, int index) {
        if (index >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return false;
        }

        return !options.isUseMapSettings() || this.isHumanSlotOpenToComputers(options, index);
    }

    /**
     * Checks the race request (slot, race, sender): the sender is a player or an observer, the slot is a player slot, the
     * race is Zerg, Terran, Protoss, {@link ScrRaceIds#RANDOM} ({@code 6}) or {@link LobbyResolution#SELECTABLE_RACE}
     * ({@code 7}); outside Use Map Settings any slot, in Use Map Settings only a slot whose {@code SIDE} lets the player
     * choose ({@link #isRaceSelectable}); no saved game is open (a saved game keeps its races). Then the owner rule of the
     * color request: the host in a team game another force only when it has a computer, else its own slot or a computer
     * slot; another player in a team game a slot of its own force, else its own slot.
     *
     * @param options     the game options
     * @param slot        the slot {@code 0..7}
     * @param race        the race byte
     * @param senderIndex the sender's record index
     * @param saved       {@code true} if the lobby loads a saved game, {@code false} otherwise
     * @return {@code true} if the request passes, {@code false} otherwise
     */
    public boolean isRaceChangeAllowed(@NotNull RoomGameOptions options, int slot, int race, int senderIndex, boolean saved) {
        if (slot >= PlayerTable.PLAYABLE_PLAYER_SLOTS ||
            !(race < ScrRaceIds.PLAYABLE_COUNT || race == ScrRaceIds.RANDOM || race == LobbyResolution.SELECTABLE_RACE) ||
            options.isUseMapSettings() && !this.isRaceSelectable(slot) || saved) {
            return false;
        }

        return this.canChangeSlot(slot, senderIndex, options.isTeamGame(), this.records[slot].getTeam());
    }

    /**
     * Checks the owner rule of the color and race requests: the host in a team game another force only when it has a
     * computer, else its own slot or a computer slot; another player in a team game a slot of its own force, else its own
     * slot.
     *
     * @param slot        the slot {@code 0..7}
     * @param senderIndex the sender's record index
     * @param teamGame    {@code true} if the game is a team game, {@code false} otherwise
     * @param targetForce the force of the slot
     * @return {@code true} if the sender may change the slot, {@code false} otherwise
     */
    private boolean canChangeSlot(int slot, int senderIndex, boolean teamGame, int targetForce) {
        boolean sameForce = this.records[senderIndex].getTeam() == targetForce;

        if (this.records[senderIndex].getPlayerId() == HOST_PLAYER_ID) {
            if (teamGame && !sameForce && !this.hasComputer(targetForce)) {
                return false;
            }

            return teamGame || slot == getSlotId(senderIndex) || this.records[slot].getType() == PlayerTypes.EITHER_PREFER_COMPUTER;
        }

        return teamGame ? sameForce : slot == getSlotId(senderIndex);
    }

    /**
     * Checks whether a slot may take a color: not the reserved color, not a color the tileset hides, neither the color of another slot of
     * type {@code 1}, {@code 2}, {@code 5} or {@code 6} nor one similar to it.
     *
     * @param color the color, {@code 0..}{@link #COLOR_DEFAULT}
     * @param slot  the slot, {@code 0..7}
     * @return {@code true} if the slot may take the color, {@code false} otherwise
     */
    public boolean isColorAvailable(int color, int slot) {
        Set<Integer> taken = new HashSet<>();

        taken.add(COLOR_RESERVED);

        for (int hidden : HIDDEN_COLORS[this.tileset & TILESET_MASK]) {
            taken.add(hidden);
        }

        for (int other = 0; other < PlayerTable.PLAYABLE_PLAYER_SLOTS; other++) {
            if (other == slot) {
                continue;
            }

            int playerType = this.records[other].getType();

            if (playerType != PlayerTypes.COMPUTER && playerType != PlayerTypes.HUMAN && playerType != PlayerTypes.EITHER_PREFER_COMPUTER &&
                playerType != PlayerTypes.EITHER_PREFER_HUMAN) {
                continue;
            }

            int used = this.getColor(other);

            if (used != COLOR_DEFAULT) {
                taken.add(used);
            }

            for (int[] group : SIMILAR_COLORS) {
                if (Arrays.stream(group).anyMatch(member -> member == used)) {
                    Arrays.stream(group).forEach(taken::add);
                }
            }
        }

        return !taken.contains(color);
    }

    /**
     * Checks whether a force has a computer slot of type {@code 5}.
     *
     * @param force the force
     * @return {@code true} if a player slot of the force has type {@code 5}, {@code false} otherwise
     */
    public boolean hasComputerSlot(int force) {
        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (this.records[slot].getTeam() == force && this.records[slot].getType() == PlayerTypes.EITHER_PREFER_COMPUTER) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether a force has a computer slot (type {@code 1} or {@code 5}).
     *
     * @param force the force
     * @return {@code true} if a player slot of the force has type {@code 1} or {@code 5}, {@code false} otherwise
     */
    public boolean hasComputer(int force) {
        for (int slot = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; slot >= 0; slot--) {
            int type = this.records[slot].getType();

            if (this.records[slot].getTeam() == force && (type == PlayerTypes.COMPUTER || type == PlayerTypes.EITHER_PREFER_COMPUTER)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether a slot is a Use Map Settings slot the map leaves to humans (template type {@link #TYPE_OPEN}) while the table allows
     * computers there ({@link #setComputersInHumanSlotsAllowed}).
     *
     * @param options the game options
     * @param index   the record index
     * @return {@code true} if the slot is such a slot, {@code false} otherwise
     */
    private boolean isHumanSlotOpenToComputers(@NotNull RoomGameOptions options, int index) {
        return this.computersInHumanSlots && index < PlayerTable.PLAYABLE_PLAYER_SLOTS && options.isUseMapSettings() &&
               (this.templateTypes[index] & BYTE_MASK) == TYPE_OPEN;
    }

    /**
     * Gives the type a slot takes when its player leaves it: an observer slot is an open observer slot ({@link #TYPE_OBSERVER_OPEN}), a
     * player slot its template type.
     *
     * @param index the record index
     * @return the type
     */
    private int getReleasedType(int index) {
        return index >= PlayerTable.PLAYABLE_PLAYER_SLOTS ? TYPE_OBSERVER_OPEN : this.templateTypes[index] & BYTE_MASK;
    }


    /**
     * Places a joining player in the table, as the host does for every joined-game command it accepts, its own included:
     * <ol>
     * <li>the slot choice: in Use Map Settings outside a saved game the first open slot of the force with the most open slots, in a saved
     * game that keeps its slots in place the player's saved lobby slot, otherwise the first open slot of the game type;</li>
     * <li>every record the player already holds becomes an open slot of its kind ({@link #TYPE_OPEN}, an observer slot
     * {@link #TYPE_OBSERVER_OPEN}) and gives up its saved slot; it keeps the player's network player ID and name, its race and force;</li>
     * <li>a choice that is not an open player slot falls back to the first open observer slot that is not pending
     * ({@link #reserveObserverSlot}), so a player slot the player released takes the player again;</li>
     * <li>in a saved game the chosen slot takes the player's record slot as its saved slot ({@link #assignSavedSlot}); a
     * player slot that cannot take it refuses the player;</li>
     * <li>the chosen record takes the player, a human in a player slot or an observer in an observer slot, with the slot's
     * force and race; in a saved game the race is the player's saved lobby race.</li>
     * </ol>
     * A pending flag that the choice set stays set, for a refused player too, until the slot's change reaches the players; the host's own
     * placement leaves the lobby with every flag clear.
     *
     * @param options      the game options
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @param savedSlots   the twelve per-slot saved slots of a saved game, updated in place, or {@code null} for a new game
     * @param savedRaces   the saved game's lobby races by saved lobby slot, or {@code null} for a new game
     * @param playerId     the player's network player ID
     * @param name         the player's name
     * @param roomSlot     the player's saved room slot {@code 0..7}, unused in a new game
     * @param recordSlot   the player's saved record slot {@code 0..7}, unused in a new game
     * @return the record index the player took, or {@code -1} when no slot is free
     */
    public int placePlayer(@NotNull RoomGameOptions options,
                           boolean @NotNull [] pendingSlots,
                           byte @Nullable [] savedSlots, byte @Nullable [] savedRaces,
                           int playerId, @NotNull String name,
                           int roomSlot, int recordSlot) {
        int index = this.chooseSlot(options, pendingSlots, savedRaces != null, roomSlot);

        for (int heldIndex = 0; heldIndex < RECORDS; heldIndex++) {
            MeleeGameSetup.PlayerRecord record = this.records[heldIndex];

            if (record.getPlayerId() == playerId) {
                this.records[heldIndex] = new MeleeGameSetup.PlayerRecord(playerId,
                                                                          getOccupantType(TYPE_OPEN, heldIndex), record.getRace(),
                                                                          record.getTeam(),
                                                                          record.getName());

                if (savedSlots != null) {
                    savedSlots[heldIndex] = (byte) NO_SAVED_SLOT;
                }
            }
        }

        if (index < 0 || (index < PlayerTable.PLAYABLE_PLAYER_SLOTS && this.records[index].getType() != TYPE_OPEN)) {
            index = this.reserveObserverSlot(pendingSlots);
        }

        // An observer slot that cannot take the saved slot still takes the player.
        if (index >= 0 && savedSlots != null && !assignSavedSlot(savedSlots, index, recordSlot) && index < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            index = -1;
        }

        if (index < 0) {
            return -1;
        }

        MeleeGameSetup.PlayerRecord open = this.records[index];
        int type = index < PlayerTable.PLAYABLE_PLAYER_SLOTS ? PlayerTypes.HUMAN : TYPE_OBSERVER;
        int race = savedRaces != null ? savedRaces[roomSlot] & BYTE_MASK : open.getRace();

        this.records[index] = new MeleeGameSetup.PlayerRecord(playerId, type, race, open.getTeam(), name);

        return index;
    }

    /**
     * Chooses a joining player's slot; a slot found by a search is reserved (its pending flag set):
     * <ul>
     * <li>Use Map Settings outside a saved game: of the forces {@code 1..4}, the one with the most open slots that are not
     * pending (a tie keeps the lower force), and its first such slot ({@link #reserveOpenSlot});</li>
     * <li>a saved game that keeps its slots in place ({@link #isSavedInPlace}): the player's saved lobby slot;</li>
     * <li>otherwise the first open slot of the game type ({@link #reserveFirstOpenSlot}).</li>
     * </ul>
     * The choice need not be open: {@link #placePlayer} checks it after releasing the player's records. No slot is chosen
     * by the player's name.
     *
     * @param options      the game options
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @param saved        {@code true} if the lobby loads a saved game, {@code false} otherwise
     * @param roomSlot     the player's saved room slot {@code 0..7}, unused in a new game
     * @return the record index {@code 0..7}, or {@code -1} when the search found no slot
     */
    private int chooseSlot(@NotNull RoomGameOptions options, boolean @NotNull [] pendingSlots, boolean saved, int roomSlot) {
        int slot;

        if (options.isUseMapSettings() && !saved) {
            int bestOpen = 0;
            int bestForce = 0;

            for (int force = 1; force <= FORCES; force++) {
                int open = 0;

                for (int candidate = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; candidate >= 0; candidate--) {
                    if (this.records[candidate].getTeam() == force && this.records[candidate].getType() == TYPE_OPEN && !pendingSlots[candidate]) {
                        open++;
                    }
                }

                if (open > bestOpen) {
                    bestOpen  = open;
                    bestForce = force;
                }
            }

            slot = bestForce == 0 ? -1 : this.reserveOpenSlot(pendingSlots, bestForce);
        } else if (saved && isSavedInPlace(options)) {
            slot = roomSlot;
        } else {
            slot = this.reserveFirstOpenSlot(options, pendingSlots);
        }

        return slot;
    }

    /**
     * Reserves a joining player's first open slot of the game type: in a team game, of the team with the most open slots
     * ({@link #findTeamWithMostOpenSlots}), the first open slot that is not pending; otherwise the first open slot that is
     * not pending.
     *
     * @param options      the game options
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @return the record index {@code 0..7}, or {@code -1} when there is none
     */
    private int reserveFirstOpenSlot(@NotNull RoomGameOptions options, boolean @NotNull [] pendingSlots) {
        if (options.isTeamGame()) {
            int team = this.findTeamWithMostOpenSlots(options);

            return team == 0 ? -1 : this.reserveOpenSlot(pendingSlots, team);
        }

        for (int candidate = 0; candidate < PlayerTable.PLAYABLE_PLAYER_SLOTS; candidate++) {
            if (this.records[candidate].getType() == TYPE_OPEN && !pendingSlots[candidate]) {
                pendingSlots[candidate] = true;

                return candidate;
            }
        }

        return -1;
    }

    /**
     * Finds the team of a team game with the most open slots (open player or observer types, pending or not); a tie goes
     * to the team with fewer humans, a further tie to the lower team.
     *
     * @param options the game options
     * @return the team {@code 1..}, or {@code 0} when no team has an open slot
     */
    private int findTeamWithMostOpenSlots(@NotNull RoomGameOptions options) {
        int bestTeam = 0;
        int bestOpen = 0;
        int bestHumans = 0;

        for (int team = 1; team <= options.getTeamCount(); team++) {
            int open = 0;
            int humans = 0;

            for (int candidate = 0; candidate < PlayerTable.PLAYABLE_PLAYER_SLOTS; candidate++) {
                if (this.records[candidate].getTeam() == team) {
                    if (this.records[candidate].getType() == TYPE_OPEN || this.records[candidate].getType() == TYPE_OBSERVER_OPEN) {
                        open++;
                    } else if (this.records[candidate].getType() == PlayerTypes.HUMAN) {
                        humans++;
                    }
                }
            }

            if (open > bestOpen || (open == bestOpen && open > 0 && humans < bestHumans)) {
                bestTeam   = team;
                bestOpen   = open;
                bestHumans = humans;
            }
        }

        return bestTeam;
    }

    /**
     * Reserves the first open slot {@code 0..7} of a force whose pending flag is clear.
     *
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @param force        the force
     * @return the record index, or {@code -1} when there is none
     */
    public int reserveOpenSlot(boolean @NotNull [] pendingSlots, int force) {
        for (int candidate = 0; candidate < PlayerTable.PLAYABLE_PLAYER_SLOTS; candidate++) {
            if (this.records[candidate].getTeam() == force && this.records[candidate].getType() == TYPE_OPEN && !pendingSlots[candidate]) {
                pendingSlots[candidate] = true;

                return candidate;
            }
        }

        return -1;
    }

    /**
     * Reserves the first open observer slot ({@link #TYPE_OBSERVER_OPEN}) whose pending flag is clear.
     *
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @return the record index {@code 8..11}, or {@code -1} when there is none
     */
    public int reserveObserverSlot(boolean @NotNull [] pendingSlots) {
        for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS; index < RECORDS; index++) {
            if (this.records[index].getType() == TYPE_OBSERVER_OPEN && !pendingSlots[index]) {
                pendingSlots[index] = true;

                return index;
            }
        }

        return -1;
    }

    /**
     * Reserves the slot a move request to a force takes: a player that already holds a player slot of that force is refused; otherwise the
     * force's first open slot whose pending flag is clear ({@link #reserveOpenSlot}).
     *
     * @param sourceIndex  the record index of the moving player
     * @param force        the requested force
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @return the record index of the target slot, or {@code -1} when the player cannot move there
     */
    public int reserveMoveSlot(int sourceIndex, int force, boolean @NotNull [] pendingSlots) {
        if (sourceIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS && this.records[sourceIndex].getTeam() == force) {
            return -1;
        }

        return this.reserveOpenSlot(pendingSlots, force);
    }

    /**
     * Reserves the slot a move request to the observers takes: a player in a player slot takes the first open observer slot whose pending
     * flag is clear ({@link #reserveObserverSlot}); a player in an observer slot is refused.
     *
     * @param sourceIndex  the record index of the moving player
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @return the record index {@code 8..11} of the target slot, or {@code -1} when the player cannot move there
     */
    public int reserveObserverMoveSlot(int sourceIndex, boolean @NotNull [] pendingSlots) {
        if (sourceIndex >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return -1;
        }

        return this.reserveObserverSlot(pendingSlots);
    }

    /**
     * Reserves the slot a Use Map Settings force change moves a player to: only under Use Map Settings, for a force from {@code 1} to
     * {@link #FORCES} without a computer slot ({@link #hasComputerSlot}); the player holds a slot and is a human or an observer; within its
     * own force (a player slot whose force is the requested one) the next open slot after its own, going round the eight slots, whose
     * pending flag is clear; into another force, or from an observer slot, the force's first open slot whose pending flag is clear
     * ({@link #reserveOpenSlot}). The chosen slot's pending flag is set.
     *
     * @param options      the game options
     * @param sourceIndex  the record index of the moving player, {@code -1} when it holds none
     * @param force        the requested force
     * @param pendingSlots the twelve pending slot flags, updated in place
     * @return the record index of the target slot, or {@code -1} when the player cannot move there
     */
    public int reserveForceSlot(@NotNull RoomGameOptions options, int sourceIndex, int force, boolean @NotNull [] pendingSlots) {
        if (!options.isUseMapSettings() || force < 1 || force > FORCES || this.hasComputerSlot(force) || sourceIndex < 0) {
            return -1;
        }

        int type = this.records[sourceIndex].getType();

        if (type != PlayerTypes.HUMAN && type != TYPE_OBSERVER) {
            return -1;
        }

        boolean withinForce = sourceIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS && this.records[sourceIndex].getTeam() == force;

        if (!withinForce) {
            return this.reserveOpenSlot(pendingSlots, force);
        }

        int target = -1;

        for (int step = 0; step < PlayerTable.PLAYABLE_PLAYER_SLOTS && target < 0; step++) {
            int candidate = (sourceIndex + 1 + step) % PlayerTable.PLAYABLE_PLAYER_SLOTS;

            if (this.records[candidate].getTeam() == force && this.records[candidate].getType() == TYPE_OPEN && !pendingSlots[candidate]) {
                target = candidate;
            }
        }

        if (target >= 0) {
            pendingSlots[target] = true;
        }

        return target;
    }

    /**
     * Finds the slot a team game's team change moves a player to: only in a team game, for a team from {@code 1} to the team count without a
     * computer ({@link #hasComputer}); a human in another team takes the team's first open slot.
     *
     * @param options     the game options
     * @param sourceIndex the record index of the moving player, {@code -1} when it holds none
     * @param team        the requested team
     * @return the record index of the target slot, or {@code -1} when the player cannot move there
     */
    public int findTeamSlot(@NotNull RoomGameOptions options, int sourceIndex, int team) {
        if (!options.isTeamGame() || team == 0 || team > options.getTeamCount() || this.hasComputer(team) || sourceIndex < 0) {
            return -1;
        }

        if (this.records[sourceIndex].getTeam() == team || this.records[sourceIndex].getType() != PlayerTypes.HUMAN) {
            return -1;
        }

        for (int candidate = 0; candidate < PlayerTable.PLAYABLE_PLAYER_SLOTS; candidate++) {
            if (this.records[candidate].getTeam() == team && this.records[candidate].getType() == TYPE_OPEN) {
                return candidate;
            }
        }

        return -1;
    }


    /**
     * Applies a color request when it passes its check: the slot is a player slot, the color one of the {@link #COLOR_COUNT} values, the
     * slot's color is not locked, no saved game is open, and the owner rule holds (the host in a team game another force only when it has a
     * computer, else its own slot or a computer slot; another player in a team game a slot of its own force, else its own slot). A color
     * that is not available ({@link #isColorAvailable}) sets the slot to {@link #COLOR_DEFAULT}, otherwise the slot takes it; in a team game
     * a force with a computer takes the color on every slot.
     *
     * @param options     the game options
     * @param slot        the slot
     * @param color       the requested color
     * @param senderIndex the sender's record index
     * @param saved       {@code true} if the lobby loads a saved game, {@code false} otherwise
     * @return the last slot whose color was set, or {@code -1} when the request is refused
     */
    public int applyColorRequest(@NotNull RoomGameOptions options, int slot, int color, int senderIndex, boolean saved) {
        // No color changes in a saved game.
        if (slot >= PlayerTable.PLAYABLE_PLAYER_SLOTS || color >= COLOR_COUNT || this.isColorLocked(slot) || saved) {
            return -1;
        }

        boolean teamGame = options.isTeamGame();
        int targetForce = this.records[slot].getTeam();

        if (!this.canChangeSlot(slot, senderIndex, teamGame, targetForce)) {
            return -1;
        }

        if (!this.isColorAvailable(color, slot)) {
            this.setColor(slot, COLOR_DEFAULT);

            return slot;
        }

        if (teamGame && this.hasComputer(targetForce)) {
            int changed = -1;

            for (int member = 0; member < PlayerTable.PLAYABLE_PLAYER_SLOTS; member++) {
                if (this.records[member].getTeam() == targetForce) {
                    this.setColor(member, color);
                    changed = member;
                }
            }

            return changed;
        }

        this.setColor(slot, color);

        return slot;
    }

    /**
     * Applies a race request that passed its check ({@link #isRaceChangeAllowed}): in a team game whose target force has a computer every
     * slot of that force takes the race, otherwise the slot alone.
     *
     * @param options the game options
     * @param slot    the slot {@code 0..7}
     * @param race    the race byte
     * @return the record indexes whose records changed, in slot order
     */
    public @NotNull List<Integer> applyRaceRequest(@NotNull RoomGameOptions options, int slot, int race) {
        List<Integer> changed = new ArrayList<>();
        int force = this.records[slot].getTeam();
        boolean wholeForce = options.isTeamGame() && this.hasComputer(force);

        for (int member = 0; member < PlayerTable.PLAYABLE_PLAYER_SLOTS; member++) {
            if (wholeForce ? this.records[member].getTeam() == force : member == slot) {
                MeleeGameSetup.PlayerRecord record = this.records[member];

                this.records[member] = new MeleeGameSetup.PlayerRecord(record.getPlayerId(),
                                                                       record.getType(), race,
                                                                       record.getTeam(),
                                                                       record.getName());
                changed.add(member);
            }
        }

        return changed;
    }

    /**
     * Applies a slot state to a slot that is not the host's own: the state {@link #SLOT_COMPUTER} (type {@code 5}, race Random, never in an
     * observer slot), {@link #SLOT_OPEN} (type {@code 6}, an observer slot {@code 0xC}) or {@link #SLOT_CLOSED} (type {@code 8}); a slot
     * held by a player (type {@code 2} or {@code 9}) or already in the state is left; the slot returns to its template record keeping its
     * race (a computer takes Random) and force. A Use Map Settings slot the map leaves to humans, while the table allows computers there
     * ({@link #setComputersInHumanSlotsAllowed}), takes the slot's map race instead, and a computer Random only where the player chooses the
     * race. A changed player slot whose color is not locked returns to {@link #COLOR_DEFAULT}. In a team game the whole force changes (a
     * computer only when no human is in it).
     * <p>
     * The state is refused for an unknown state, a computer in an observer slot, the host's slot, or a human in the force for a computer.
     *
     * @param options   the game options
     * @param index     the record index
     * @param state     the slot state
     * @param hostIndex the record index of the host's slot, {@code -1} when the host holds none
     * @return the record indexes whose records changed, in slot order, or {@code null} when the state is refused
     */
    public @Nullable List<Integer> applySlotState(@NotNull RoomGameOptions options, int index, int state, int hostIndex) {
        if (state > SLOT_CLOSED || index >= PlayerTable.PLAYABLE_PLAYER_SLOTS && state == SLOT_COMPUTER || index == hostIndex) {
            return null;
        }

        List<Integer> slots = new ArrayList<>();
        int force = this.records[index].getTeam();

        if (options.isTeamGame() && index < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            for (int member = 0; member < PlayerTable.PLAYABLE_PLAYER_SLOTS; member++) {
                if (this.records[member].getTeam() == force) {
                    if (state == SLOT_COMPUTER && this.records[member].getType() == PlayerTypes.HUMAN) {
                        return null;
                    }

                    slots.add(member);
                }
            }
        } else {
            slots.add(index);
        }

        List<Integer> changed = new ArrayList<>();

        for (int member : slots) {
            MeleeGameSetup.PlayerRecord record = this.records[member];
            int type = getSlotType(member, state);

            if (record.getType() == type || record.getType() == PlayerTypes.HUMAN || record.getType() == TYPE_OBSERVER) {
                continue;
            }

            int race = state == SLOT_COMPUTER ? ScrRaceIds.RANDOM : record.getRace();

            if (this.isHumanSlotOpenToComputers(options, member) && !(state == SLOT_COMPUTER && this.isRaceSelectable(member))) {
                race = this.gameSettings[SETTINGS_TEMPLATE_RACES_OFFSET + member] & BYTE_MASK;
            }

            this.records[member] = new MeleeGameSetup.PlayerRecord(-1, type, race, record.getTeam(), "");

            if (member < PlayerTable.PLAYABLE_PLAYER_SLOTS && !this.isColorLocked(member)) {
                this.setColor(member, COLOR_DEFAULT);
            }

            changed.add(member);
        }

        return changed;
    }

    /**
     * Swaps the occupants of two slots; each slot keeps its race and force. A player moving between a player slot and an observer slot
     * becomes a human ({@code 2}) or an observer ({@code 9}), an open slot open ({@code 6}) or an open observer slot ({@code 0xC}).
     *
     * @param firstIndex  the first record index
     * @param secondIndex the second record index
     */
    public void swapSlots(int firstIndex, int secondIndex) {
        MeleeGameSetup.PlayerRecord firstRecord = this.records[firstIndex];
        MeleeGameSetup.PlayerRecord secondRecord = this.records[secondIndex];

        this.records[firstIndex]  = new MeleeGameSetup.PlayerRecord(secondRecord.getPlayerId(),
                                                                    getOccupantType(secondRecord.getType(), firstIndex), firstRecord.getRace(),
                                                                    firstRecord.getTeam(),
                                                                    secondRecord.getName());
        this.records[secondIndex] = new MeleeGameSetup.PlayerRecord(firstRecord.getPlayerId(),
                                                                    getOccupantType(firstRecord.getType(), secondIndex), secondRecord.getRace(),
                                                                    secondRecord.getTeam(),
                                                                    firstRecord.getName());
    }

    /**
     * Moves a player's record to another slot: the target takes the record with its own race and force; the source returns to its released
     * type (an observer slot {@link #TYPE_OBSERVER_OPEN}, a player slot its template type) keeping its race and force. Between a player slot
     * and an observer slot the type follows the slot kind (human {@code 2} and observer {@code 9}).
     *
     * @param sourceIndex      the record index of the moving player
     * @param destinationIndex the record index of the target slot
     */
    public void moveSlot(int sourceIndex, int destinationIndex) {
        MeleeGameSetup.PlayerRecord moving = this.records[sourceIndex];
        MeleeGameSetup.PlayerRecord target = this.records[destinationIndex];
        int type = moving.getType();

        if (sourceIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS && destinationIndex >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            type = TYPE_OBSERVER;
        } else if (sourceIndex >= PlayerTable.PLAYABLE_PLAYER_SLOTS && destinationIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            type = PlayerTypes.HUMAN;
        }

        this.records[destinationIndex] = new MeleeGameSetup.PlayerRecord(moving.getPlayerId(),
                                                                         type, target.getRace(),
                                                                         target.getTeam(),
                                                                         moving.getName());
        this.records[sourceIndex]      = new MeleeGameSetup.PlayerRecord(-1,
                                                                         this.getReleasedType(sourceIndex), moving.getRace(),
                                                                         moving.getTeam(),
                                                                         "");
    }

    /**
     * Releases the slot of a player who left: the slot returns to its released type (an observer slot {@link #TYPE_OBSERVER_OPEN}, a player
     * slot its template type) keeping its race and force, or keeps its type when it is closed or a computer.
     *
     * @param index the record index
     */
    public void releaseSlot(int index) {
        MeleeGameSetup.PlayerRecord previous = this.records[index];
        int type = previous.getType() == PlayerTypes.CLOSED || previous.getType() == PlayerTypes.EITHER_PREFER_COMPUTER
                   ? previous.getType()
                   : this.getReleasedType(index);

        this.records[index] = new MeleeGameSetup.PlayerRecord(-1, type, previous.getRace(), previous.getTeam(), "");
    }
}
