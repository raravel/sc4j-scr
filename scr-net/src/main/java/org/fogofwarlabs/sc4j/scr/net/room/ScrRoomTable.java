package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.SlotState;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaces;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Holds the lobby table of an SC:R game room on the engine lobby: the {@link LobbyTable} the room's map and game options give before any
 * player takes a slot, and the mapping between its twelve records and the room's slots. The room has a slot of every record, of the
 * same index: the player slots {@code 0..7} and the observer slots {@code 8..11}.
 * <p>
 * A slot holds what its record's type names: a member (a human, or an observer in an observer slot), an open slot, a computer (the types a
 * machine plays: computer, either prefer computer, rescuable, neutral) or a closed slot (every other type). The slot's team is the record's
 * force, its color index the record's lobby color and its faction the record's race, none for a race that is not Zerg, Terran or Protoss.
 * <p>
 * The table of a room ({@link #createTable}) is this table with every record taken from its slot: the member's player ID and name, the record
 * type of the slot's state (the map's own type while the slot is in the state the map gives it, else the type the host's slot change gives:
 * computer {@code 5}, open {@code 6} or closed {@code 8}), the force, the color and the race. A slot without faction has the map's race when
 * that is no playable race, else {@link ScrRaceIds#RANDOM}. Every machine with the map derives the same table from the same room; the room
 * carries no lobby table of its own.
 */
public final class ScrRoomTable {
    /**
     * The number of slots of a room: the records of a lobby table.
     */
    public static final int SLOT_COUNT = LobbyTable.RECORDS;

    /**
     * Creates a {@link ScrRoomTable} instance of a room's map and game options ({@link LobbyTable#create}); the map's force names hold under Use
     * Map Settings only.
     *
     * @param map                   the scenario
     * @param options               the game options of the game type
     * @param computersInHumanSlots {@code true} if the host may give computers the slots a Use Map Settings map leaves to humans, {@code false} otherwise
     * @return the created {@link ScrRoomTable} instance
     */
    public static @NotNull ScrRoomTable create(@NotNull ChkFile map, @NotNull RoomGameOptions options, boolean computersInHumanSlots) {
        LobbyTable base = LobbyTable.create(map, options);
        byte[][] forceNameBytes = LobbyTable.readForceNames(map);
        String[] forceNames = new String[LobbyTable.FORCES];

        for (int force = 0; force < LobbyTable.FORCES; force++) {
            byte[] name = Arrays.copyOf(forceNameBytes[force], LanLobby.FORCE_NAME_SIZE);

            forceNames[force] = options.isUseMapSettings() ? LegacyTextUtils.decodeTerminated(name, 0, LanLobby.FORCE_NAME_SIZE) : "";
        }

        base.setComputersInHumanSlotsAllowed(computersInHumanSlots);

        return new ScrRoomTable(base, options, forceNames, map.getWidth(), map.getHeight());
    }

    /**
     * Creates a {@link ScrRoomTable} instance of a room whose map this machine does not have yet: the records of
     * {@link LobbyTable#createEmpty()}, no game settings and no force names.
     *
     * @param options the game options of the game type
     * @return the created {@link ScrRoomTable} instance
     */
    public static @NotNull ScrRoomTable createUnknown(@NotNull RoomGameOptions options) {
        String[] forceNames = new String[LobbyTable.FORCES];

        Arrays.fill(forceNames, "");

        return new ScrRoomTable(LobbyTable.createEmpty(), options, forceNames, 0, 0);
    }

    /**
     * Gives the state of a slot whose record holds no player: open for an open player or observer slot (and a human or observer type), a
     * computer for a type a machine plays, else closed.
     *
     * @param type the record type
     * @return the slot state
     */
    public static @NotNull SlotState getSlotState(int type) {
        return switch (type) {
            case LobbyTable.TYPE_OPEN, LobbyTable.TYPE_OBSERVER_OPEN, PlayerTypes.HUMAN, LobbyTable.TYPE_OBSERVER -> SlotState.OPEN;
            case PlayerTypes.COMPUTER, PlayerTypes.RESCUE_PASSIVE, PlayerTypes.RESCUE_ACTIVE, PlayerTypes.EITHER_PREFER_COMPUTER,
                 PlayerTypes.NEUTRAL -> SlotState.COMPUTER;
            default -> SlotState.CLOSED;
        };
    }

    /**
     * Finds the faction of a race byte.
     *
     * @param race the race byte
     * @return the race's faction, or {@code null} for a race that is not Zerg, Terran or Protoss
     */
    public static @Nullable Faction findFaction(int race) {
        return race >= 0 && race < ScrRaces.COUNT ? ScrRaces.get(race) : null;
    }

    /**
     * Gives the race byte a request names by a faction.
     *
     * @param faction the faction, or {@code null} for Random
     * @return the faction's race, or {@link ScrRaceIds#RANDOM} for none
     */
    public static int getRace(@Nullable Faction faction) {
        int race = faction == null ? -1 : ScrRaces.getTypes().indexOf(faction);

        return race < 0 ? ScrRaceIds.RANDOM : race;
    }


    private final @NotNull LobbyTable base;
    private final @NotNull RoomGameOptions options;

    private final @NotNull String @NotNull [] forceNames;
    private final int mapWidth;
    private final int mapHeight;

    private ScrRoomTable(@NotNull LobbyTable base, @NotNull RoomGameOptions options,
                         @NotNull String @NotNull [] forceNames, int mapWidth, int mapHeight) {
        this.base    = base;
        this.options = options;

        this.forceNames = forceNames;
        this.mapWidth   = mapWidth;
        this.mapHeight  = mapHeight;
    }

    /**
     * @return the game options of the game type
     */
    public @NotNull RoomGameOptions getOptions() {
        return this.options;
    }

    /**
     * @return {@code true} if the table is of the room's map, {@code false} while this machine does not have the map ({@link #createUnknown})
     */
    public boolean isMapKnown() {
        return this.base.hasGameSettings();
    }

    /**
     * Returns the name of a force.
     *
     * @param force the force, {@code 0..3}
     * @return the force name the map gives under Use Map Settings, empty when the map names none or is not known
     */
    public @NotNull String getForceName(int force) {
        return this.forceNames[force];
    }

    /**
     * @return the map width in tiles, {@code 0} while the map is not known
     */
    public int getMapWidth() {
        return this.mapWidth;
    }

    /**
     * @return the map height in tiles, {@code 0} while the map is not known
     */
    public int getMapHeight() {
        return this.mapHeight;
    }


    /**
     * Creates the slots of a new room, none held by a member: a slot of every record of the table.
     *
     * @return the created slots in index order
     */
    public @NotNull List<@NotNull RoomSlot> createSlots() {
        List<RoomSlot> slots = new ArrayList<>(SLOT_COUNT);

        for (int index = 0; index < SLOT_COUNT; index++) {
            MeleeGameSetup.PlayerRecord record = this.base.getRecord(index);
            boolean player = index < PlayerTable.PLAYABLE_PLAYER_SLOTS;
            int color = player ? this.base.getColor(index) : LobbyTable.COLOR_DEFAULT;
            Faction faction = player ? findFaction(record.getRace()) : null;

            slots.add(new RoomSlot(index, getSlotState(record.getType()), null, record.getTeam(), color, faction));
        }

        return slots;
    }

    /**
     * Creates a new room of the table without members: a slot of every record ({@link #createSlots()}), as many members as slots.
     *
     * @param map     the room's map, the table's map
     * @param options the room's options
     * @param rules   the rules of the room's session
     * @return the created {@link RoomState} instance
     */
    public @NotNull RoomState createRoom(@NotNull MapReference map, @NotNull ScrLobbyOptions options, @NotNull SessionRules rules) {
        return RoomState.create(map, this.createSlots(), SLOT_COUNT, options.createOptions(), rules);
    }

    /**
     * Creates the lobby table of a room, whose records name each member by its peer number.
     *
     * @param room the room
     * @return the created {@link LobbyTable} instance
     */
    public @NotNull LobbyTable createTable(@NotNull RoomState room) {
        return this.createTable(room, LockstepPeer::getNumber);
    }

    /**
     * Creates the lobby table of a room: this table with every record of a slot of the room taken from the slot.
     *
     * @param room      the room
     * @param playerIds the function that gives a member's participant its player ID
     * @return the created {@link LobbyTable} instance
     */
    public @NotNull LobbyTable createTable(@NotNull RoomState room, @NotNull ToIntFunction<@NotNull LockstepPeer> playerIds) {
        LobbyTable table = this.base.copy();

        for (RoomSlot slot : room.getSlots()) {
            int index = slot.getIndex();

            if (index >= SLOT_COUNT) {
                continue;
            }

            LockstepPeer peer = slot.getMember();
            RoomMember member = peer == null ? null : room.findMember(peer);
            int playerId = member == null ? -1 : playerIds.applyAsInt(member.getPeer());
            String name = member == null ? "" : member.getName();
            int race = this.getRecordRace(index, slot.getFaction());

            table.setRecord(index, new MeleeGameSetup.PlayerRecord(playerId, this.getRecordType(index, slot.getState()), race, slot.getTeam(), name));

            if (index < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                table.setColor(index, slot.getColorIndex());
            }
        }

        return table;
    }

    /**
     * Gives the record type of a slot's state: a human ({@code 2}) or an observer ({@code 9}), an open player ({@code 6}) or observer
     * ({@code 0xC}) slot, the map's type of a slot in the state the map gives it, else a computer ({@code 5}) or a closed slot ({@code 8}).
     *
     * @param index the slot index
     * @param state the slot's state
     * @return the record type
     */
    public int getRecordType(int index, @NotNull SlotState state) {
        boolean player = index < PlayerTable.PLAYABLE_PLAYER_SLOTS;
        int mapType = this.base.getRecord(index).getType();

        return switch (state) {
            case HUMAN -> player ? PlayerTypes.HUMAN : LobbyTable.TYPE_OBSERVER;
            case OPEN -> player ? LobbyTable.TYPE_OPEN : LobbyTable.TYPE_OBSERVER_OPEN;
            case COMPUTER -> getSlotState(mapType) == SlotState.COMPUTER ? mapType : PlayerTypes.EITHER_PREFER_COMPUTER;
            case CLOSED -> getSlotState(mapType) == SlotState.CLOSED ? mapType : PlayerTypes.CLOSED;
        };
    }

    /**
     * Gives the record race of a slot's faction: the faction's race; without faction the map's race of an observer slot or of a player slot
     * whose map race is no playable race, else {@link ScrRaceIds#RANDOM}.
     *
     * @param index   the slot index
     * @param faction the slot's faction, or {@code null}
     * @return the record race
     */
    public int getRecordRace(int index, @Nullable Faction faction) {
        if (faction != null) {
            return getRace(faction);
        }

        int mapRace = this.base.getRecord(index).getRace();

        return index >= PlayerTable.PLAYABLE_PLAYER_SLOTS || findFaction(mapRace) == null ? mapRace : ScrRaceIds.RANDOM;
    }

    /**
     * Gives the slot state the map gives a slot: the state of its record in this table.
     *
     * @param index the slot index
     * @return the slot state of the map's record type ({@link #getSlotState})
     */
    public @NotNull SlotState getMapSlotState(int index) {
        return getSlotState(this.base.getRecord(index).getType());
    }
}
