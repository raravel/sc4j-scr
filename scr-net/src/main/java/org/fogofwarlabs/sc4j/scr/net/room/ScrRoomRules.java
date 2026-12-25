package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.ScrRoomData;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Holds the slot rules of an SC:R game room on the engine lobby: the host checks and applies each change by the native lobby table
 * ({@link LobbyTable}) of the room ({@link ScrRoomTable#createTable}).
 * <ul>
 * <li>{@link RoomChange.SetTeam} of the member's own slot asks to move into a force: under Use Map Settings, when the force has no computer
 * slot, the slot the force change reserves ({@link LobbyTable#reserveForceSlot}), else the force's open slot of a move request
 * ({@link LobbyTable#reserveMoveSlot}); it resolves into taking that slot.</li>
 * <li>{@link RoomChange.Observe} takes the open observer slot of a move to the observers ({@link LobbyTable#reserveObserverMoveSlot}).</li>
 * <li>{@link RoomChange.SetFaction} and {@link RoomChange.SetColor} are the race and color requests ({@link LobbyTable#isRaceChangeAllowed},
 * {@link LobbyTable#applyColorRequest}); a slot without faction asks for Random.</li>
 * <li>The host's {@link RoomChange.SetSlotState} is the slot state change ({@link LobbyTable#applySlotState}) and its
 * {@link RoomChange.SwapSlots} the swap ({@link LobbyTable#swapSlots}).</li>
 * <li>{@link RoomChange.SetReady} follows the engine's default check; every other change is refused.</li>
 * </ul>
 * <p>
 * A change the lobby table applies to more slots than the resolved change names (a team game's whole force, a computer's Random race, a
 * changed slot's default color) leaves follow-up changes that bring the room to the table: the host takes each by {@link #pollFollowUp()} and
 * requests it, and the rules apply it as it is. Later changes are checked against the room with the pending follow-ups applied. The host
 * also places each joined member by the native placement ({@link #placeMember}) and returns a departed member's slot to the state the map
 * gives it ({@link #releaseSlot}).
 * <p>
 * A room is ready to start when every member has the map and holds a slot. The setup names the members and computers of the player slots
 * {@code 0..7}, the room's description is the encoded {@link ScrRoomData}, and the room lists its map by the map title the native lobby shows,
 * cut to fit a room listing ({@link #limitListedName}).
 */
public final class ScrRoomRules implements RoomRules {
    /**
     * Cuts a text to the longest prefix of whole characters whose UTF-8 form fits a name of a room listing: at most
     * {@value HostedRoom#MAXIMUM_NAME_LENGTH} bytes, the least listing limit.
     *
     * @param text the text
     * @return the prefix
     */
    public static @NotNull String limitListedName(@NotNull String text) {
        String limited = text;

        while (limited.getBytes(StandardCharsets.UTF_8).length > HostedRoom.MAXIMUM_NAME_LENGTH) {
            limited = limited.substring(0, limited.offsetByCodePoints(limited.length(), -1));
        }

        return limited;
    }


    private final @NotNull ScrRoomTable table;
    private final @NotNull String mapTitle;

    private final @NotNull List<@NotNull RoomChange> followUps;
    private final @NotNull Set<@NotNull RoomChange> granted;

    /**
     * Creates a {@link ScrRoomRules} instance.
     *
     * @param table    the lobby table of the room's map and game options
     * @param mapTitle the title of the room's map, the scenario name the native lobby shows, or an empty text for none
     */
    public ScrRoomRules(@NotNull ScrRoomTable table, @NotNull String mapTitle) {
        this.table    = table;
        this.mapTitle = mapTitle;

        this.followUps = new ArrayList<>();
        this.granted   = Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * @return the lobby table of the room's map and game options
     */
    public @NotNull ScrRoomTable getTable() {
        return this.table;
    }

    /**
     * @return the title of the room's map, or an empty text for none
     */
    public @NotNull String getMapTitle() {
        return this.mapTitle;
    }


    /**
     * Checks a change a member asks for. A host change ({@link RoomChange#isHostChange()}) of another member than the host is refused by the
     * lobby before the rules see it.
     * <p>
     * Allows a follow-up the host took ({@link #pollFollowUp()}) always, any other change when the lobby table of the room with the pending
     * follow-ups applies it.
     *
     * @param room   the room
     * @param member the member that asks
     * @param change the change
     * @return {@code true} if the host applies the change, {@code false} otherwise
     */
    @Override
    public boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        if (this.granted.contains(change)) {
            return true;
        }

        RoomState pending = this.applyFollowUps(room);

        return this.applyChange(this.table.createTable(pending), pending, member, change) != null;
    }

    /**
     * Resolves an allowed change into the change the host applies for the member, for example a request of a team into the slot of that team
     * the host picks, or into a swap of two slots ({@link RoomChange#swapSlots}). The host applies the resolved change without another check.
     * <p>
     * Resolves a follow-up the host took into itself, any other change as the lobby table applies it; its further effects become pending
     * follow-ups.
     *
     * @param room   the room
     * @param member the member that asks
     * @param change the change, which the rules allow
     * @return the change the host applies, by default the change itself, or {@code null} to apply none
     */
    @Override
    public @Nullable RoomChange resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        if (this.granted.remove(change)) {
            return change;
        }

        RoomState pending = this.applyFollowUps(room);
        LobbyTable changedTable = this.table.createTable(pending);
        RoomChange resolved = this.applyChange(changedTable, pending, member, change);

        if (resolved != null) {
            this.followUps.addAll(this.createFollowUps(resolved.apply(pending, member), changedTable));
        }

        return resolved;
    }

    /**
     * Checks whether the room's game can start as far as the room goes; the lobby also waits until every member reaches every other.
     * <p>
     * The room can start when every member has the map and holds a slot.
     *
     * @param room the room
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    @Override
    public boolean isReadyToStart(@NotNull RoomState room) {
        for (RoomMember member : room.getMembers()) {
            if (member.getMapState() != LobbyMapState.PRESENT || room.findSlot(member) == null) {
                return false;
            }
        }

        return true;
    }

    /**
     * Creates the game setup of the room at the start.
     * <p>
     * The setup has a player of every member or computer of the player slots {@code 0..7}, the room's options and the seed.
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance, with a player slot for every slot a member plays
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(room.getMap());

        for (RoomSlot slot : room.getSlots()) {
            if (slot.getIndex() < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot.isPlayed()) {
                builder.addPlayer(slot.createPlayerSlot(null));
            }
        }

        return builder.setOptions(room.getOptions()).setSeed(seed).build();
    }

    /**
     * Creates the mod's data of the room's published description, for example its game type, which a room list shows before a room guest joins the
     * room.
     * <p>
     * The data is the encoded {@link ScrRoomData} of the room's game type, speed and map size.
     *
     * @param room the room
     * @return the data, at most {@value org.fogofwarlabs.sc4j.net.discovery.RoomDescription#MAXIMUM_MOD_DATA_LENGTH} bytes
     */
    @Override
    public byte @NotNull [] describe(@NotNull RoomState room) {
        ScrLobbyOptions options = ScrLobbyOptions.read(room.getOptions());
        RoomGameOptions gameOptions = options.getGameOptions();

        return new ScrRoomData(gameOptions.getTypeId(), gameOptions.getSubTypeId(), options.getSpeed(),
                               this.table.getMapWidth(), this.table.getMapHeight()).encode();
    }

    /**
     * Names the room's map in the room's published description, which a room list shows, for example the title the map file holds. The host
     * refuses a change whose listed name the directory's room listing does not take ({@link PublishedRoom#update}).
     * <p>
     * Names the map title, else the name of the map reference, cut to fit a room listing ({@link #limitListedName}).
     *
     * @param room the room
     * @return the listed map name, by default the name of the room's map reference ({@link MapReference#getName()})
     */
    @Override
    public @NotNull String describeMap(@NotNull RoomState room) {
        return limitListedName(this.mapTitle.isEmpty() ? room.getMap().getName() : this.mapTitle);
    }


    /**
     * Takes the next pending follow-up: the rules allow it as it is when the host requests it.
     *
     * @return the next follow-up, or {@code null} when none is pending
     */
    public @Nullable RoomChange pollFollowUp() {
        if (this.followUps.isEmpty()) {
            return null;
        }

        RoomChange followUp = this.followUps.removeFirst();

        this.granted.add(followUp);

        return followUp;
    }

    /**
     * Places a member that joined the room by the native placement ({@link LobbyTable#placePlayer}): when the slot it takes differs from the
     * one the room gave it, a swap into that slot becomes a pending follow-up.
     *
     * @param room the room
     * @param peer the joined member's participant
     * @return {@code true} if the member has a slot, {@code false} if the native placement finds none for it
     */
    public boolean placeMember(@NotNull RoomState room, @NotNull LockstepPeer peer) {
        RoomState pending = this.applyFollowUps(room);
        RoomMember member = pending.findMember(peer);

        if (member == null) {
            return false;
        }

        RoomSlot held = pending.findSlot(member);
        LobbyTable changedTable = this.table.createTable(pending.withoutMember(peer));
        int index = changedTable.placePlayer(this.table.getOptions(), new boolean[LobbyTable.RECORDS], null, null, peer.getNumber(),
                                             member.getName(), 0, 0);

        if (index < 0 || held == null) {
            return false;
        }

        RoomSlot target = pending.findSlot(index);

        if (target != null && target != held) {
            this.followUps.add(RoomChange.swapSlots(held, target));
        }

        return true;
    }

    /**
     * Returns the slot a departed member held to the state the map gives it when that is not open ({@link LobbyTable#releaseSlot}): the change
     * becomes a pending follow-up.
     *
     * @param room  the room without the member
     * @param index the index of the slot the member held
     */
    public void releaseSlot(@NotNull RoomState room, int index) {
        RoomSlot slot = this.applyFollowUps(room).findSlot(index);

        if (slot == null || slot.getState() != SlotState.OPEN || index >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return;
        }

        SlotState mapState = this.table.getMapSlotState(index);

        if (mapState != SlotState.OPEN) {
            this.followUps.add(RoomChange.slotState(slot, mapState));
        }
    }

    /**
     * Applies the pending follow-ups to a room as the host.
     */
    private @NotNull RoomState applyFollowUps(@NotNull RoomState room) {
        RoomMember host = room.getHost();
        RoomState changed = room;

        if (host == null) {
            return changed;
        }

        for (RoomChange followUp : this.followUps) {
            changed = followUp.apply(changed, host);
        }

        return changed;
    }

    /**
     * Applies a change to the room's lobby table.
     *
     * @return the change the host applies to the room, or {@code null} when the table refuses it
     */
    private @Nullable RoomChange applyChange(@NotNull LobbyTable changedTable, @NotNull RoomState room, @NotNull RoomMember member,
                                             @NotNull RoomChange change) {
        RoomSlot own = room.findSlot(member);
        int ownIndex = own == null ? -1 : own.getIndex();

        if (change instanceof RoomChange.SetTeam team) {
            return team.getSlotIndex() == ownIndex ? this.applyForce(changedTable, room, ownIndex, team.getTeam()) : null;
        }

        if (change instanceof RoomChange.Observe) {
            int target = ownIndex < 0 ? -1 : changedTable.reserveObserverMoveSlot(ownIndex, new boolean[LobbyTable.RECORDS]);
            RoomSlot slot = target < 0 ? null : room.findSlot(target);

            if (slot == null) {
                return null;
            }

            changedTable.swapSlots(ownIndex, target);

            return RoomChange.takeSlot(slot);
        }

        if (change instanceof RoomChange.SetFaction faction) {
            return this.applyFaction(changedTable, room, ownIndex, faction);
        }

        if (change instanceof RoomChange.SetColor color) {
            return this.applyColor(changedTable, room, ownIndex, color);
        }

        if (change instanceof RoomChange.SetSlotState slotState) {
            return this.applySlotState(changedTable, room, ownIndex, slotState);
        }

        if (change instanceof RoomChange.SwapSlots swap) {
            int first = swap.getFirstSlotIndex();
            int second = swap.getSecondSlotIndex();

            if (first >= ScrRoomTable.SLOT_COUNT || second >= ScrRoomTable.SLOT_COUNT ||
                !LobbyTable.isSwapAllowed(LobbyTable.getSlotId(first), LobbyTable.getSlotId(second))) {
                return null;
            }

            changedTable.swapSlots(first, second);

            return swap;
        }

        return change instanceof RoomChange.SetReady && change.isAllowed(room, member) ? change : null;
    }

    /**
     * Applies a member's request to move into a force.
     */
    private @Nullable RoomChange applyForce(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex, int force) {
        RoomGameOptions options = this.table.getOptions();
        boolean[] pendingSlots = new boolean[LobbyTable.RECORDS];
        int target;

        if (options.isUseMapSettings() && !changedTable.hasComputerSlot(force)) {
            target = changedTable.reserveForceSlot(options, ownIndex, force, pendingSlots);

            if (target >= 0) {
                changedTable.moveSlot(ownIndex, target);
            }
        } else {
            target = changedTable.reserveMoveSlot(ownIndex, force, pendingSlots);

            if (target >= 0) {
                changedTable.swapSlots(ownIndex, target);
            }
        }

        RoomSlot slot = target < 0 ? null : room.findSlot(target);

        return slot == null ? null : RoomChange.takeSlot(slot);
    }

    /**
     * Applies a member's race request.
     */
    private @Nullable RoomChange applyFaction(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                              @NotNull RoomChange.SetFaction change) {
        RoomSlot slot = room.findSlot(change.getSlotIndex());
        int race = ScrRoomTable.getRace(change.getFaction());

        if (slot == null || ownIndex < 0 || !changedTable.isRaceChangeAllowed(this.table.getOptions(), slot.getIndex(), race, ownIndex, false)) {
            return null;
        }

        changedTable.applyRaceRequest(this.table.getOptions(), slot.getIndex(), race);

        return RoomChange.faction(slot, change.getFaction());
    }

    /**
     * Applies a member's color request.
     */
    private @Nullable RoomChange applyColor(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                            @NotNull RoomChange.SetColor change) {
        RoomSlot slot = room.findSlot(change.getSlotIndex());

        if (slot == null || ownIndex < 0 ||
            changedTable.applyColorRequest(this.table.getOptions(), slot.getIndex(), change.getColorIndex(), ownIndex, false) < 0) {
            return null;
        }

        return RoomChange.color(slot, changedTable.getColor(slot.getIndex()));
    }

    /**
     * Applies the host's slot state change.
     */
    private @Nullable RoomChange applySlotState(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                                @NotNull RoomChange.SetSlotState change) {
        int state = switch (change.getState()) {
            case COMPUTER -> LobbyTable.SLOT_COMPUTER;
            case OPEN -> LobbyTable.SLOT_OPEN;
            case CLOSED -> LobbyTable.SLOT_CLOSED;
            case HUMAN -> -1;
        };

        if (state < 0 || change.getSlotIndex() >= ScrRoomTable.SLOT_COUNT) {
            return null;
        }

        List<Integer> changed = changedTable.applySlotState(this.table.getOptions(), change.getSlotIndex(), state, ownIndex);

        if (changed == null || changed.isEmpty()) {
            return null;
        }

        int index = changed.contains(change.getSlotIndex()) ? change.getSlotIndex() : changed.getFirst();
        RoomSlot slot = room.findSlot(index);

        return slot == null ? null : RoomChange.slotState(slot, ScrRoomTable.getSlotState(changedTable.getRecord(index).getType()));
    }

    /**
     * Creates the changes that bring a room to a lobby table: the state of each slot no member holds, and the faction and color of each
     * player slot.
     */
    private @NotNull List<@NotNull RoomChange> createFollowUps(@NotNull RoomState room, @NotNull LobbyTable changedTable) {
        List<RoomChange> changes = new ArrayList<>();

        for (RoomSlot slot : room.getSlots()) {
            int index = slot.getIndex();

            if (index >= ScrRoomTable.SLOT_COUNT) {
                continue;
            }

            MeleeGameSetup.PlayerRecord record = changedTable.getRecord(index);
            boolean held = record.getType() == PlayerTypes.HUMAN || record.getType() == LobbyTable.TYPE_OBSERVER;
            SlotState state = ScrRoomTable.getSlotState(record.getType());

            if (!held && slot.getState() != SlotState.HUMAN && slot.getState() != state) {
                changes.add(RoomChange.slotState(slot, state));
            }

            if (index >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                continue;
            }

            Faction faction = ScrRoomTable.findFaction(record.getRace());

            if (!Objects.equals(faction, slot.getFaction())) {
                changes.add(RoomChange.faction(slot, faction));
            }

            if (changedTable.getColor(index) != slot.getColorIndex()) {
                changes.add(RoomChange.color(slot, changedTable.getColor(index)));
            }
        }

        return changes;
    }
}
