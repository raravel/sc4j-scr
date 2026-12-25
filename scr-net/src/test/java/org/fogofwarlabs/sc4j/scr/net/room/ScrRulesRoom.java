package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Holds a room on {@link ScrRoomRules} and the native lobby table the same placements and requests change: a member's player id is its
 * participant number.
 */
final class ScrRulesRoom {
    private static final @NotNull String MAP_NAME = "rules.chk";

    /**
     * Creates a {@link ScrRulesRoom} instance of the forces scenario under Use Map Settings.
     *
     * @param computersInHumanSlots {@code true} if the host may give computers the slots the map leaves to humans, {@code false} otherwise
     * @return the created {@link ScrRulesRoom} instance
     * @throws IOException if the scenario cannot be parsed
     */
    static @NotNull ScrRulesRoom createForcesRoom(boolean computersInHumanSlots) throws IOException {
        byte[] scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.FORCES_OWNERS, ScrRoomTestUtils.FORCES_RACES,
                                                              ScrRoomTestUtils.FORCES_FORCES);

        return new ScrRulesRoom(scenario, ScrRoomTestUtils.parseScenario(scenario), RoomGameOptions.USE_MAP_SETTINGS, computersInHumanSlots);
    }

    /**
     * Creates a {@link ScrRulesRoom} instance of the melee scenario.
     *
     * @param options the game options of the game type
     * @return the created {@link ScrRulesRoom} instance
     * @throws IOException if the scenario cannot be parsed
     */
    static @NotNull ScrRulesRoom createMeleeRoom(@NotNull RoomGameOptions options) throws IOException {
        byte[] scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES,
                                                              ScrRoomTestUtils.MELEE_FORCES);

        return new ScrRulesRoom(scenario, ScrRoomTestUtils.parseScenario(scenario), options, false);
    }

    /**
     * Creates a {@link ScrRulesRoom} instance of a map's scenario.
     *
     * @param scenario the scenario bytes
     * @param map      the parsed scenario
     * @param options  the game options of the game type
     * @return the created {@link ScrRulesRoom} instance
     */
    static @NotNull ScrRulesRoom createMapRoom(byte @NotNull [] scenario, @NotNull ChkFile map, @NotNull RoomGameOptions options) {
        return new ScrRulesRoom(scenario, map, options, false);
    }


    private final @NotNull RoomGameOptions options;
    private final @NotNull ScrRoomRules rules;
    private final @NotNull LobbyTable nativeTable;

    private final @NotNull Map<@NotNull Integer, @NotNull LockstepPeer> peers;
    private @NotNull RoomState room;

    private ScrRulesRoom(byte @NotNull [] scenario, @NotNull ChkFile map, @NotNull RoomGameOptions options, boolean computersInHumanSlots) {
        ScrRoomTable table = ScrRoomTable.create(map, options, computersInHumanSlots);

        this.options     = options;
        this.rules       = new ScrRoomRules(table, "");
        this.nativeTable = LobbyTable.create(map, options);

        this.peers = new HashMap<>();
        this.room  = ScrRoomTestUtils.createRoom(MapReference.create(MAP_NAME, scenario), table);

        this.nativeTable.setComputersInHumanSlotsAllowed(computersInHumanSlots);
    }

    @NotNull RoomGameOptions getOptions() {
        return this.options;
    }

    @NotNull ScrRoomRules getRules() {
        return this.rules;
    }

    @NotNull LobbyTable getNativeTable() {
        return this.nativeTable;
    }

    @NotNull RoomState getRoom() {
        return this.room;
    }

    @NotNull LockstepPeer getPeer(int number) {
        LockstepPeer peer = this.peers.get(number);

        Assertions.assertNotNull(peer);

        return peer;
    }

    int getSlotIndex(int number) {
        RoomMember member = this.room.findMember(this.getPeer(number));
        RoomSlot slot = member == null ? null : this.room.findSlot(member);

        return slot == null ? -1 : slot.getIndex();
    }

    @NotNull RoomSlot getSlot(int index) {
        RoomSlot slot = this.room.findSlot(index);

        Assertions.assertNotNull(slot);

        return slot;
    }


    /**
     * Joins a member of a participant number to the room and places it, and the native table places the player of the same id.
     *
     * @param number the participant number
     */
    void join(int number) {
        LockstepPeer peer = new LockstepPeer(number);
        String name = "player " + number;

        this.peers.put(number, peer);
        this.room = this.room.withJoined(new RoomMember(peer, name, false, LobbyMapState.PRESENT));

        boolean placed = this.rules.placeMember(this.room, peer);

        this.applyFollowUps();

        int nativeIndex = this.nativeTable.placePlayer(this.options, new boolean[LobbyTable.RECORDS], null, null, number, name, 0, 0);

        Assertions.assertEquals(nativeIndex >= 0, placed);
    }

    /**
     * Removes a member from the room and releases its slot.
     *
     * @param number the participant number
     */
    void leave(int number) {
        int index = this.getSlotIndex(number);

        this.room = this.room.withoutMember(this.getPeer(number));
        this.rules.releaseSlot(this.room, index);
        this.applyFollowUps();
    }

    /**
     * Requests a change of a member as the host applies it, and the follow-ups after it.
     *
     * @param number the participant number
     * @param change the change
     * @return {@code true} if the change was applied, {@code false} if the rules refused it
     */
    boolean request(int number, @NotNull RoomChange change) {
        RoomMember member = this.room.findMember(this.getPeer(number));

        Assertions.assertNotNull(member);

        if (!this.rules.allows(this.room, member, change)) {
            return false;
        }

        RoomChange resolved = this.rules.resolve(this.room, member, change);

        if (resolved == null) {
            return false;
        }

        this.room = resolved.apply(this.room, member);
        this.applyFollowUps();

        return true;
    }

    private void applyFollowUps() {
        for (RoomChange followUp = this.rules.pollFollowUp(); followUp != null; followUp = this.rules.pollFollowUp()) {
            RoomMember host = this.room.getHost();

            Assertions.assertNotNull(host);
            Assertions.assertTrue(this.rules.allows(this.room, host, followUp));

            RoomChange resolved = this.rules.resolve(this.room, host, followUp);

            Assertions.assertSame(followUp, resolved);

            this.room = followUp.apply(this.room, host);
        }
    }

    /**
     * Finds an open slot of a team in which no human plays.
     *
     * @return the record index, or {@code -1} if there is none
     */
    int findTeamWithoutMember() {
        for (int index = 0; index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            int team = this.nativeTable.getRecord(index).getTeam();
            boolean held = false;

            for (int other = 0; other < PlayerTable.PLAYABLE_PLAYER_SLOTS; other++) {
                held |= this.nativeTable.getRecord(other).getTeam() == team && this.nativeTable.getRecord(other).getType() == PlayerTypes.HUMAN;
            }

            if (!held && this.nativeTable.getRecord(index).getType() == LobbyTable.TYPE_OPEN) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Asserts that the room's lobby table equals the native table.
     */
    void assertSameTable() {
        ScrRoomTestUtils.assertSameTable(this.nativeTable, this.rules.getTable().createTable(this.room));
    }
}
