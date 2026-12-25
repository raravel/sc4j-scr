package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.IntUnaryOperator;

/**
 * Checks the colours players are shown in under the player colour modes, on a player table with the installed player colour tables.
 */
@RequiresInstallation
final class PlayerColorUtilsTest {
    private static final int LOCAL_PLAYER = 0;
    private static final int ALLY_PLAYER = 4;
    private static final int ENEMY_PLAYER = 5;
    private static final int RESCUABLE_PLAYER = 6;
    private static final int LAST_PLAYABLE_PLAYER = 7;

    /**
     * The colour IDs of teal, yellow, red and white.
     */
    private static final int TEAL = 2;
    private static final int YELLOW = 7;
    private static final int RED = 0;
    private static final int WHITE = 6;

    /**
     * The colour of each playable slot: teal in slot 1, red in slot 2 and yellow in slot 3; no colour ID names the slot that holds it.
     */
    private static final int @NotNull [] SLOT_COLORS = {5, TEAL, RED, YELLOW, 1, 3, 4, WHITE};
    /**
     * The colours of {@link #SLOT_COLORS} with colour {@code 9} in place of yellow.
     */
    private static final int @NotNull [] SLOT_COLORS_WITHOUT_YELLOW = {5, TEAL, RED, 9, 1, 3, 4, WHITE};
    /**
     * The team of each playable slot.
     */
    private static final int @NotNull [] SLOT_TEAMS = {1, 1, 2, 2, 3, 3, 4, 0};
    /**
     * The team colours of {@link #SLOT_TEAMS}: red, red, blue, blue, teal, teal, purple and yellow for team zero.
     */
    private static final int @NotNull [] SLOT_TEAM_COLORS = {0xF40404FF, 0xF40404FF, 0x0C48CCFF, 0x0C48CCFF,
                                                             0x2CB494FF, 0x2CB494FF, 0x88409CFF, 0xFCFC38FF};
    private static final int NO_TEAM_COLOR = 0xFCFC38FF;
    /**
     * The team colour IDs of {@link #SLOT_TEAMS}: red, red, blue, blue, teal, teal, purple and yellow for team zero.
     */
    private static final int @NotNull [] SLOT_TEAM_COLOR_IDS = {0, 0, 1, 1, 2, 2, 3, 7};
    private static final int NO_TEAM_COLOR_ID = 7;

    /**
     * The palette of the checks, which maps each palette index to itself.
     */
    private static final @NotNull IntUnaryOperator PALETTE = index -> index;

    /**
     * Creates a player table of a human in slot {@code 0}, computers in the other playable slots but a rescuable one in slot {@code 6}, with the
     * given colours; the local player is allied with slot {@code 4}.
     *
     * @param gameData the game data
     * @param colors   the colour of each playable slot
     * @return the created {@link PlayerTable} instance
     */
    private static @NotNull PlayerTable createPlayers(@NotNull GameData gameData, int @NotNull [] colors) {
        PlayerTable players = new PlayerTable(gameData);
        int[] types = new int[PlayerTable.PLAYER_SLOTS];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            types[slot] = slot == LOCAL_PLAYER ? PlayerTypes.HUMAN : slot == RESCUABLE_PLAYER ? PlayerTypes.RESCUE_PASSIVE : PlayerTypes.COMPUTER;

            Player player = new Player(slot, slot, types[slot], ScrRaceIds.TERRAN, SLOT_TEAMS[slot]);

            player.setColor(colors[slot]);
            players.setPlayer(slot, player);
        }

        PlayerRelations relations = new PlayerRelations(types, false, false, false);

        relations.setAlliance(LOCAL_PLAYER, ALLY_PLAYER, PlayerRelations.ALLIED);
        players.setPlayerRelations(relations);

        return players;
    }

    private static @NotNull PlayerColorRows requireRows(@NotNull PlayerTable players) {
        PlayerColorRows rows = players.getPlayerColorRows();

        Assertions.assertNotNull(rows);

        return rows;
    }

    private static byte @NotNull [] copyShownRows(@NotNull PlayerTable players, int @NotNull [] @NotNull [] tables,
                                                  int colorMode, boolean replayOrObserver) {
        byte[] shown = new byte[PlayerColorRows.UNIT_ROW * PlayerTable.PLAYER_SLOTS];

        PlayerColorUtils.copyShownRows(players, requireRows(players), tables, colorMode, replayOrObserver, LOCAL_PLAYER, shown);

        return shown;
    }

    private static void assertRow(int @NotNull [] expected, byte @NotNull [] shown, int player) {
        for (int index = 0; index < PlayerColorRows.UNIT_ROW; index++) {
            Assertions.assertEquals(expected[index], Byte.toUnsignedInt(shown[player * PlayerColorRows.UNIT_ROW + index]),
                                    "player " + player + ", index " + index);
        }
    }

    private static int getAllyColor(@NotNull PlayerTable players, int player) {
        return PlayerColorUtils.getShownColor(players, requireRows(players), PALETTE, PlayerColorMode.ALLY_COLORS, false, LOCAL_PLAYER, player);
    }

    @Test
    void ally_colors_show_the_local_player_teal_its_allies_yellow_and_the_other_players_red() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();

            Assertions.assertEquals(tables[TEAL][0], getAllyColor(players, LOCAL_PLAYER), "the local player");
            Assertions.assertEquals(tables[YELLOW][0], getAllyColor(players, ALLY_PLAYER), "an ally");
            Assertions.assertEquals(tables[RED][0], getAllyColor(players, ENEMY_PLAYER), "an enemy");
            Assertions.assertEquals(tables[RED][0], getAllyColor(players, LAST_PLAYABLE_PLAYER), "an enemy");
        }
    }

    @Test
    void ally_colors_show_the_neutral_player_and_a_rescuable_player_yellow() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();

            Assertions.assertEquals(tables[YELLOW][0], getAllyColor(players, PlayerTable.NEUTRAL_PLAYER_ID), "the neutral player");
            Assertions.assertEquals(tables[YELLOW][0], getAllyColor(players, RESCUABLE_PLAYER), "a rescuable player");
        }
    }

    @Test
    void ally_colors_take_the_row_the_color_id_names_when_no_slot_has_that_color() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS_WITHOUT_YELLOW);
            int[][] tables = gameData.getPlayerColorTables();

            // Yellow is the colour ID 7, so the ally takes the row of slot 7, which is white.
            Assertions.assertEquals(tables[WHITE][0], getAllyColor(players, ALLY_PLAYER));
            Assertions.assertEquals(tables[TEAL][0], getAllyColor(players, LOCAL_PLAYER));
        }
    }

    @Test
    void ally_colors_show_team_colors_in_a_replay_or_for_an_observer() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            PlayerColorRows rows = requireRows(players);

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                Assertions.assertEquals(SLOT_TEAM_COLORS[slot],
                                        PlayerColorUtils.getShownColor(players, rows, PALETTE, PlayerColorMode.ALLY_COLORS, true, LOCAL_PLAYER, slot),
                                        "slot " + slot);
            }

            Assertions.assertEquals(NO_TEAM_COLOR,
                                    PlayerColorUtils.getShownColor(players, rows, PALETTE, PlayerColorMode.ALLY_COLORS, true, LOCAL_PLAYER,
                                                                   PlayerTable.NEUTRAL_PLAYER_ID));
        }
    }

    @Test
    void player_colors_and_minimap_ally_colors_show_the_player_color() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            PlayerColorRows rows = requireRows(players);

            for (int mode : new int[]{PlayerColorMode.PLAYER_COLORS, PlayerColorMode.MINIMAP_ALLY_COLORS}) {
                for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
                    int playerColor = rows.getPlayerColor(slot, PALETTE);

                    Assertions.assertEquals(playerColor, PlayerColorUtils.getShownColor(players, rows, PALETTE, mode, false, LOCAL_PLAYER, slot),
                                            "mode " + mode + ", slot " + slot);
                    Assertions.assertEquals(playerColor, PlayerColorUtils.getShownColor(players, rows, PALETTE, mode, true, LOCAL_PLAYER, slot),
                                            "mode " + mode + " in a replay, slot " + slot);
                }
            }
        }
    }

    @Test
    void ally_color_rows_show_the_local_player_teal_its_allies_yellow_and_the_other_players_red() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();
            byte[] shown = copyShownRows(players, tables, PlayerColorMode.ALLY_COLORS, false);

            assertRow(tables[TEAL], shown, LOCAL_PLAYER);
            assertRow(tables[YELLOW], shown, ALLY_PLAYER);
            assertRow(tables[YELLOW], shown, RESCUABLE_PLAYER);
            assertRow(tables[YELLOW], shown, PlayerTable.NEUTRAL_PLAYER_ID);
            assertRow(tables[RED], shown, ENEMY_PLAYER);
            assertRow(tables[RED], shown, LAST_PLAYABLE_PLAYER);

            // The first byte of every shown row gives the colour the player is shown in.
            for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
                Assertions.assertEquals(getAllyColor(players, slot), Byte.toUnsignedInt(shown[slot * PlayerColorRows.UNIT_ROW]), "slot " + slot);
            }
        }
    }

    @Test
    void ally_color_rows_take_the_row_the_color_id_names_when_no_slot_has_that_color() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS_WITHOUT_YELLOW);
            int[][] tables = gameData.getPlayerColorTables();
            byte[] shown = copyShownRows(players, tables, PlayerColorMode.ALLY_COLORS, false);

            // Yellow is the colour ID 7, so the ally takes the row of slot 7, which is white.
            assertRow(tables[WHITE], shown, ALLY_PLAYER);
            assertRow(tables[TEAL], shown, LOCAL_PLAYER);
        }
    }

    @Test
    void ally_color_rows_show_team_color_rows_in_a_replay_or_for_an_observer() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();
            byte[] shown = copyShownRows(players, tables, PlayerColorMode.ALLY_COLORS, true);

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                assertRow(tables[SLOT_TEAM_COLOR_IDS[slot]], shown, slot);
            }

            assertRow(tables[NO_TEAM_COLOR_ID], shown, PlayerTable.NEUTRAL_PLAYER_ID);
        }
    }

    @Test
    void player_colors_and_minimap_ally_colors_keep_the_player_color_rows() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();
            byte[] own = new byte[PlayerColorRows.UNIT_ROW * PlayerTable.PLAYER_SLOTS];

            requireRows(players).copyUnitRows(own);

            for (int mode : new int[]{PlayerColorMode.PLAYER_COLORS, PlayerColorMode.MINIMAP_ALLY_COLORS}) {
                Assertions.assertArrayEquals(own, copyShownRows(players, tables, mode, false), "mode " + mode);
                Assertions.assertArrayEquals(own, copyShownRows(players, tables, mode, true), "mode " + mode + " in a replay");
            }
        }
    }

    @Test
    void ally_color_rows_leave_the_player_color_rows_unchanged() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            PlayerTable players = createPlayers(gameData, SLOT_COLORS);
            int[][] tables = gameData.getPlayerColorTables();
            byte[] before = new byte[PlayerColorRows.UNIT_ROW * PlayerTable.PLAYER_SLOTS];
            byte[] after = new byte[before.length];

            requireRows(players).copyUnitRows(before);
            copyShownRows(players, tables, PlayerColorMode.ALLY_COLORS, false);
            copyShownRows(players, tables, PlayerColorMode.ALLY_COLORS, true);
            requireRows(players).copyUnitRows(after);

            Assertions.assertArrayEquals(before, after);
        }
    }
}
