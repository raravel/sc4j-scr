package org.fogofwarlabs.sc4j.scr.game.session.setup;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the team placement: teammates command the resolved leader slot and the network colors stay with the slots.
 */
final class LobbyResolutionTeamTest {
    private static final int TEMPLATE_START_SLOT_COUNT = 4;
    private static final int TEAM_COUNT = 2;
    private static final int HUMAN_TEAM = 1;
    private static final int COMPUTER_TEAM = 2;
    private static final int COMPUTER_SLOT = 4;
    private static final int SEED = 12345;

    /**
     * Creates a lobby with four open start slots: two humans (network player IDs 0 and 1) in slots 0 and 1 form team 1, a computer in slot 4
     * forms team 2, and the other slots are open.
     *
     * @return the lobby table
     */
    private static LobbyResolution.@NotNull Table createTable() {
        LobbyResolution.Table table = new LobbyResolution.Table();

        for (int slot = 0; slot < TEMPLATE_START_SLOT_COUNT; slot++) {
            table.templateType[slot] = LobbyResolution.TYPE_OPEN;
            table.savedType[slot]    = LobbyResolution.TYPE_OPEN;
        }

        table.playerId[0] = 0;
        table.type[0]     = MeleeGameSetup.TYPE_HUMAN;
        table.team[0]     = HUMAN_TEAM;
        table.playerId[1] = 1;
        table.type[1]     = MeleeGameSetup.TYPE_HUMAN;
        table.team[1]     = HUMAN_TEAM;

        table.type[COMPUTER_SLOT] = LobbyResolution.TYPE_COMPUTER;
        table.team[COMPUTER_SLOT] = COMPUTER_TEAM;

        for (int slot : new int[]{2, 3, 5, 6, 7}) {
            table.type[slot] = LobbyResolution.TYPE_OPEN;
        }

        return table;
    }

    private static LobbyResolution.@NotNull Options createOptions() {
        return new LobbyResolution.Options(true, false, TEAM_COUNT, false, false);
    }

    private static int findPlayerSlot(LobbyResolution.@NotNull Result result, int playerId) {
        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (result.getRecords()[slot].getPlayerId() == playerId) {
                return slot;
            }
        }

        return -1;
    }


    @Test
    void resolve_should_make_teammates_command_their_leader_slot() {
        LobbyResolution.Result result = LobbyResolution.resolve(createTable(), createOptions(), SEED);
        int leader = findPlayerSlot(result, 0);
        int follower = findPlayerSlot(result, 1);

        Assertions.assertTrue(leader >= 0 && follower >= 0, "both humans keep a record");
        Assertions.assertEquals(leader, result.getCommandSlots()[leader], "the leader commands itself");
        Assertions.assertEquals(leader, result.getCommandSlots()[follower], "the teammate commands the leader's slot");
    }

    @Test
    void resolve_should_keep_the_network_colors_in_the_slots_when_teams_are_placed() {
        LobbyResolution.Table table = createTable();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            table.lobbyColor[slot] = slot;
        }

        LobbyResolution.Result result = LobbyResolution.resolve(table, createOptions(), SEED);
        int computer = -1;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (result.getRecords()[slot].getType() == PlayerTypes.COMPUTER) {
                computer = slot;
            }
        }

        Assertions.assertTrue(computer >= 0 && computer != COMPUTER_SLOT, "the computer leader leaves its lobby slot");

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(slot, result.getColorIds()[slot], "slot " + slot + " keeps its network color");
            Assertions.assertEquals(LobbyResolution.getColorRgb(slot), result.getCustomColors()[slot], "slot " + slot + " keeps its custom color");
        }
    }
}
