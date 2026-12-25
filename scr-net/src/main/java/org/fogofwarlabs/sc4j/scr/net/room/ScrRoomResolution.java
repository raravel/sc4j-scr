package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.SlotState;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds the native game start of a started SC:R game room, which every machine derives alike from the room, its lobby table and the seed:
 * <ul>
 * <li>the network player IDs: the members of the player slots get {@code 0..7} and the members of the observer slots {@code 8..11}, each in
 * participant number order (the host first);</li>
 * <li>the lobby table the start resolves ({@link LobbyResolution.Table}), whose records name each member by its network player ID, and the
 * game setup of it ({@link MeleeGameSetup});</li>
 * <li>the resolved room: the started room whose player slots are the resolved records, each member in its own resolved slot and the
 * observers in none.</li>
 * </ul>
 */
public final class ScrRoomResolution {
    /**
     * The first network player ID of an observer.
     */
    private static final int FIRST_OBSERVER_PLAYER_ID = PlayerTable.PLAYABLE_PLAYER_SLOTS;

    /**
     * Creates the network player IDs of a room's members: the members of the player slots, then those of the observer slots, each in
     * participant number order.
     */
    private static @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> createPlayerIds(@NotNull RoomState room) {
        List<LockstepPeer> players = new ArrayList<>();
        List<LockstepPeer> observers = new ArrayList<>();

        for (RoomSlot slot : room.getSlots()) {
            LockstepPeer peer = slot.getMember();

            if (peer != null && slot.getIndex() < ScrRoomTable.SLOT_COUNT) {
                (slot.getIndex() < PlayerTable.PLAYABLE_PLAYER_SLOTS ? players : observers).add(peer);
            }
        }

        players.sort(Comparator.comparingInt(LockstepPeer::getNumber));
        observers.sort(Comparator.comparingInt(LockstepPeer::getNumber));

        Map<LockstepPeer, Integer> playerIds = new LinkedHashMap<>();

        for (int index = 0; index < players.size(); index++) {
            playerIds.put(players.get(index), index);
        }

        for (int index = 0; index < observers.size(); index++) {
            playerIds.put(observers.get(index), FIRST_OBSERVER_PLAYER_ID + index);
        }

        return Collections.unmodifiableMap(playerIds);
    }

    /**
     * Gives the slot state of a resolved record no member holds: a computer for a type a machine plays, else a closed slot.
     */
    private static @NotNull SlotState getResolvedState(int type) {
        return switch (type) {
            case PlayerTypes.COMPUTER, PlayerTypes.RESCUE_PASSIVE, PlayerTypes.RESCUE_ACTIVE, PlayerTypes.NEUTRAL -> SlotState.COMPUTER;
            default -> SlotState.CLOSED;
        };
    }


    private final @NotNull RoomState room;
    private final @NotNull ScrRoomTable table;
    private final int seed;

    private final @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> playerIds;

    /**
     * Creates a {@link ScrRoomResolution} instance.
     *
     * @param room  the started room
     * @param table the lobby table of the room's map and game options
     * @param seed  the game seed
     * @throws IllegalArgumentException if the table is not of the room's map ({@link ScrRoomTable#isMapKnown()})
     */
    public ScrRoomResolution(@NotNull RoomState room, @NotNull ScrRoomTable table, int seed) {
        if (!table.isMapKnown()) {
            throw Exceptions.newIllegalArgumentException("The lobby table of a game start must be of the room's map.");
        }

        this.room  = room;
        this.table = table;
        this.seed  = seed;

        this.playerIds = createPlayerIds(room);
    }

    /**
     * @return the started room
     */
    public @NotNull RoomState getRoom() {
        return this.room;
    }

    /**
     * @return the game seed
     */
    public int getSeed() {
        return this.seed;
    }

    /**
     * @return the network player ID of every member that holds a slot, players first, in participant number order within each
     */
    public @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> getPlayerIds() {
        return this.playerIds;
    }

    /**
     * Returns the network player ID of a member.
     *
     * @param peer a member's participant
     * @return the member's network player ID, {@code -1} when it holds no slot
     */
    public int getPlayerId(@NotNull LockstepPeer peer) {
        Integer playerId = this.playerIds.get(peer);

        return playerId == null ? -1 : playerId;
    }

    /**
     * Finds the member of a network player ID.
     *
     * @param playerId the network player ID
     * @return the participant of the network player ID, or {@code null} when no member has it
     */
    public @Nullable LockstepPeer findPeer(int playerId) {
        for (Map.Entry<LockstepPeer, Integer> entry : this.playerIds.entrySet()) {
            if (entry.getValue() == playerId) {
                return entry.getKey();
            }
        }

        return null;
    }


    /**
     * Creates the lobby table the game start resolves: the room's lobby table whose records name each member by its network player ID.
     *
     * @return the created {@link LobbyResolution.Table} instance
     */
    public LobbyResolution.@NotNull Table createResolutionTable() {
        return this.table.createTable(this.room, this::getPlayerId).createResolutionTable(this.table.getOptions());
    }

    /**
     * Creates the resolution options of the room's game type ({@link LobbyTable#createResolutionOptions}).
     *
     * @return the created {@link LobbyResolution.Options} instance
     */
    public LobbyResolution.@NotNull Options createResolutionOptions() {
        return LobbyTable.createResolutionOptions(this.table.getOptions());
    }

    /**
     * Creates the game setup of the start at a machine: the resolution table and options, the host's name, the speed and game name of the
     * room's options and the turns per second; a machine that joined the room counts the members that joined before it as the present players.
     *
     * @param mapData   the map's scenario bytes
     * @param localPeer this machine's participant
     * @param turnRate  the turns per second
     * @param expansion whether the game is played as Brood War
     * @return the created {@link MeleeGameSetup} instance
     * @throws IOException if the map data is not a valid scenario
     */
    public @NotNull MeleeGameSetup createGameSetup(byte @NotNull [] mapData, @NotNull LockstepPeer localPeer, int turnRate, boolean expansion) throws IOException {
        ScrLobbyOptions options = ScrLobbyOptions.read(this.room.getOptions());
        RoomMember host = this.room.getHost();
        MeleeGameSetup game = MeleeGameSetup.createNetwork(mapData, host == null ? "" : host.getName(),
                                                           this.createResolutionTable(), this.createResolutionOptions(),
                                                           this.table.getOptions().createTemplate(),
                                                           options.getSpeed(), expansion);

        game.setNetworkGameInformation(options.getGameName(), turnRate);

        if (host == null || host.getPeer() != localPeer) {
            int playersCurrent = 0;

            for (RoomMember member : this.room.getMembers()) {
                if (member.getPeer().getNumber() < localPeer.getNumber()) {
                    playersCurrent++;
                }
            }

            game.setJoinedGame(playersCurrent);
        }

        return game;
    }

    /**
     * Creates the resolved room: the started room whose player slots {@code 0..7} are the records the start resolves with the seed
     * ({@link LobbyResolution#resolve}). A human record is its member's slot, a record a machine plays a computer and every other record a
     * closed slot; each slot takes the record's race and force and the resolved color. The observer slots are not part of it.
     *
     * @return the created {@link RoomState} instance
     */
    public @NotNull RoomState createResolvedRoom() {
        LobbyResolution.Result result = LobbyResolution.resolve(this.createResolutionTable(), this.createResolutionOptions(), this.seed);
        MeleeGameSetup.PlayerRecord[] records = result.getRecords();
        int[] colors = result.getColors();
        List<RoomSlot> slots = new ArrayList<>(PlayerTable.PLAYABLE_PLAYER_SLOTS);

        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            MeleeGameSetup.PlayerRecord record = records[index];
            LockstepPeer peer = record.getType() == PlayerTypes.HUMAN ? this.findPeer(record.getPlayerId()) : null;
            SlotState state = peer != null ? SlotState.HUMAN : getResolvedState(record.getType());

            slots.add(new RoomSlot(index, state, peer, record.getTeam(), colors[index], ScrRoomTable.findFaction(record.getRace())));
        }

        return new RoomState(this.room.getMap(), slots, this.room.getMembers(), this.room.getCapacity(), this.room.getOptions(),
                             this.room.getRules());
    }
}
