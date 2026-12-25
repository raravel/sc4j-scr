package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;

/**
 * Verifies the size check of the game data that {@link RoomGameOptions} parses and the team forces of a team game.
 */
final class RoomGameOptionsTest {
    private static final int SHORT_DATA_SIZE = 10;
    private static final @NotNull String SHORT_DATA_MESSAGE = "The game data holds 10 bytes, not 32.";

    /**
     * The game data of {@code Templates/Team Melee(1).got} with two teams, and the offset of its options.
     */
    private static final @NotNull String TEAM_MELEE_DATA = "0b0001000200000001010102020001010201000000000032000000" + "0000000000";
    private static final int GAME_DATA_OPTIONS_OFFSET = 8;

    private static @NotNull RoomGameOptions createTeamMeleeOptions(int teams) {
        byte[] data = HexFormat.of().parseHex(TEAM_MELEE_DATA);

        data[GAME_DATA_OPTIONS_OFFSET + GameTemplate.TEAMS] = (byte) teams;

        return RoomGameOptions.parse(data);
    }

    private static int @NotNull [] getTeamForces(@NotNull RoomGameOptions options) {
        int[] forces = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int slot = 0; slot < forces.length; slot++) {
            forces[slot] = options.getTeamForce(slot);
        }

        return forces;
    }

    @Test
    void parse_should_report_the_received_and_required_sizes_of_short_data() {
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                                                                     () -> RoomGameOptions.parse(new byte[SHORT_DATA_SIZE]));

        Assertions.assertEquals(SHORT_DATA_MESSAGE, exception.getMessage());
    }

    @Test
    void get_team_force_should_fill_the_slots_team_by_team() {
        Assertions.assertArrayEquals(new int[]{1, 1, 1, 1, 2, 2, 2, 2}, getTeamForces(createTeamMeleeOptions(2)));
        Assertions.assertArrayEquals(new int[]{1, 1, 1, 2, 2, 2, 3, 3}, getTeamForces(createTeamMeleeOptions(3)));
        Assertions.assertArrayEquals(new int[]{1, 1, 2, 2, 3, 3, 4, 4}, getTeamForces(createTeamMeleeOptions(4)));
        Assertions.assertArrayEquals(new int[PlayerTable.PLAYABLE_PLAYER_SLOTS], getTeamForces(RoomGameOptions.MELEE), "no teams outside a team game");
    }
}
