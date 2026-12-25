package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the player slot of a classic player record whose commands act for the force leader's slot.
 */
final class ClassicPlayerInfoRegionTest {
    private static final int TEAMMATE_SLOT = 0;
    private static final int LEADER_SLOT = 3;
    private static final int WRITTEN_SLOT = 5;

    private static final int TEAMMATE_ID = 1;
    private static final int TEAM = 1;

    private static @NotNull Player @NotNull [] createPlayers() {
        Player[] players = new Player[PlayerTable.PLAYER_SLOTS];

        for (int slot = 0; slot < players.length; slot++) {
            players[slot] = new Player(slot, -1, PlayerTypes.NONE, 0, 0);
        }

        Player teammate = new Player(LEADER_SLOT, TEAMMATE_ID, PlayerTypes.HUMAN, ScrRaceIds.TERRAN, TEAM);

        teammate.setSlotIndex(TEAMMATE_SLOT);

        players[TEAMMATE_SLOT] = teammate;

        return players;
    }

    @Test
    void record_should_name_its_own_slot_while_its_commands_act_for_the_force_leader() {
        ClassicPlayerInfoRegion region = new ClassicPlayerInfoRegion(createPlayers(), null);
        int record = TEAMMATE_SLOT * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

        Assertions.assertEquals(TEAMMATE_SLOT, region.readByte(record));
        Assertions.assertEquals(TEAMMATE_ID, region.readByte(record + ReplayHeaderBuilder.PLAYER_ID_OFFSET));
    }

    @Test
    void written_slot_index_should_leave_the_command_player_index() {
        Player[] players = createPlayers();
        ClassicPlayerInfoRegion region = new ClassicPlayerInfoRegion(players, null);
        int record = TEAMMATE_SLOT * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

        region.writeByte(record, WRITTEN_SLOT);
        region.writeByte(record + ReplayHeaderBuilder.PLAYER_TEAM_OFFSET, TEAM + 1);

        Assertions.assertEquals(WRITTEN_SLOT, players[TEAMMATE_SLOT].getSlotIndex());
        Assertions.assertEquals(WRITTEN_SLOT, region.readByte(record));
        Assertions.assertEquals(LEADER_SLOT, players[TEAMMATE_SLOT].getCommandPlayerIndex(), "commands still act for the force leader");
        Assertions.assertEquals(TEAM + 1, players[TEAMMATE_SLOT].getTeam());
    }
}
