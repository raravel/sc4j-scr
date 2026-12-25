package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Checks the Shift+Tab cycle of the player colour mode and that the mode carries from one game into the next.
 */
final class PlayerColorModeTest {
    private static final @NotNull String MELEE_MAP_FILE = "(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final int GAMES = 2;

    /**
     * Finds the slot of the computer player.
     *
     * @param players the player table
     * @return the slot of the first computer player
     */
    private static int findComputer(@NotNull PlayerTable players) {
        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player player = players.getPlayer(slot);

            if (player != null && player.getType() == PlayerTypes.COMPUTER) {
                return slot;
            }
        }

        throw Exceptions.newAssertionError("The game has no computer player.");
    }

    @Test
    void cycle_should_step_through_the_three_modes_in_play() {
        PlayerColorMode mode = new PlayerColorMode();

        Assertions.assertEquals(PlayerColorMode.PLAYER_COLORS, mode.getMode());

        mode.cycle(false);

        Assertions.assertEquals(PlayerColorMode.MINIMAP_ALLY_COLORS, mode.getMode());

        mode.cycle(false);

        Assertions.assertEquals(PlayerColorMode.ALLY_COLORS, mode.getMode());

        mode.cycle(false);

        Assertions.assertEquals(PlayerColorMode.PLAYER_COLORS, mode.getMode());
    }

    @Test
    void cycle_should_skip_minimap_ally_colors_in_a_replay_or_for_an_observer() {
        PlayerColorMode mode = new PlayerColorMode();

        mode.cycle(true);

        Assertions.assertEquals(PlayerColorMode.ALLY_COLORS, mode.getMode());

        mode.cycle(true);

        Assertions.assertEquals(PlayerColorMode.PLAYER_COLORS, mode.getMode());
    }

    @Test
    @RequiresInstallation
    void ally_colors_carry_into_the_next_game() throws IOException {
        Path gameDirectory = ExternalInput.INSTALLATION.getPath();
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP_FILE);
        PlayerColorMode mode = new PlayerColorMode();

        mode.cycle(false);
        mode.cycle(false);

        for (int game = 0; game < GAMES; game++) {
            MeleeGameSetup setup = MeleeGameSetup.load(map, PLAYER_NAME, "terran", "zerg", 0, GameSpeed.FASTEST);

            try (ClientSession session = ClientSession.startMelee(TestWorkUtils.getScope(), gameDirectory, map, setup, null)) {
                session.setPlayerColorMode(mode);
                session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
                session.startReplay();

                ScrGameView view = session.getView();
                InterfaceAssets assets = InterfaceAssets.load(session.getResources(), view.getMap().getTileset());
                int local = session.getLocalPlayer();
                int computer = findComputer(view.getPlayerTable());
                int localColor = session.getShownColor(local);
                int computerColor = session.getShownColor(computer);

                Assertions.assertEquals(PlayerColorMode.ALLY_COLORS, mode.getMode(), "game " + game);
                Assertions.assertEquals(PlayerColorUtils.getShownColor(view, assets, PlayerColorMode.ALLY_COLORS, local), localColor,
                                        "game " + game + ": the local player");
                Assertions.assertEquals(PlayerColorUtils.getShownColor(view, assets, PlayerColorMode.ALLY_COLORS, computer), computerColor,
                                        "game " + game + ": the computer");
                Assertions.assertNotEquals(localColor, computerColor, "game " + game + ": own teal and enemy red");

                // SD graphics take the rows whose first byte gives the shown colours.
                byte[] rows = new byte[PlayerColorRows.UNIT_ROW * PlayerTable.PLAYER_SLOTS];

                session.copyShownRows(rows);

                Assertions.assertEquals(localColor, assets.getPaletteColor(Byte.toUnsignedInt(rows[local * PlayerColorRows.UNIT_ROW])),
                                        "game " + game + ": the local player's row");
                Assertions.assertEquals(computerColor, assets.getPaletteColor(Byte.toUnsignedInt(rows[computer * PlayerColorRows.UNIT_ROW])),
                                        "game " + game + ": the computer's row");
            }
        }
    }
}
