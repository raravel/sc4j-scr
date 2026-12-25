package org.fogofwarlabs.sc4j.scr.client.ui.menu;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.WaitingPlayer;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Checks waiting player lines, countdown visibility, drop eligibility by the waiting state rather than the countdown, local waiting stamps
 * and the presses that go to the plugins.
 */
final class NetworkWaitDialogTest {
    private static final int COUNTDOWN = -30;
    private static final int FIRST_NAME = -10;
    private static final int NAME_LINES = PlayerTable.PLAYER_SLOTS;

    private static final int DIALOG_LEFT = 184;
    private static final int DIALOG_TOP = 32;
    private static final int DIALOG_WIDTH = 264;
    private static final int DIALOG_HEIGHT = 288;
    private static final int BUTTON_LEFT = 20;
    private static final int BUTTON_WIDTH = 224;
    private static final int BUTTON_HEIGHT = 28;
    private static final int DROP_TOP = 252;
    private static final int COUNTDOWN_TOP = 222;
    private static final int NAME_LEFT = 28;
    private static final int FIRST_NAME_TOP = 20;
    private static final int NAME_PITCH = 15;
    private static final int NAME_WIDTH = 220;
    private static final int NAME_HEIGHT = 14;

    /**
     * A button a mod adds to the dialog, and a control no plugin takes.
     */
    private static final int LEAVE_CONTROL = 3;
    private static final int UNUSED_CONTROL = 4;

    private static final int NOT_WAITING = -1;
    private static final int WAIT_SECONDS = 45;
    private static final int AUTOMATIC_DROP_SECONDS = 58;
    private static final int OPEN_CLOCK = 1000;
    private static final int WAIT_CLOCK = 5000;
    private static final int DROP_CLOCK = 50000;
    private static final int CLOSE_CLOCK = 51000;

    /**
     * Creates the definition of {@code timeout.ui.json}: Drop ({@code 2}), the countdown ({@code -30}) and the twelve name lines.
     *
     * @return the created {@link DialogDefinition} instance
     */
    private static @NotNull DialogDefinition createTimeoutDialogDefinition() {
        List<ControlDefinition> controls = new ArrayList<>();

        controls.add(ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.PUSHBUTTON), NetworkWaitDialog.DROP,
                                                         BUTTON_LEFT, DROP_TOP, BUTTON_WIDTH, BUTTON_HEIGHT,
                                                         Set.of("WS_VISIBLE"), "", List.of()));
        controls.add(ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.CTEXT), COUNTDOWN,
                                                         BUTTON_LEFT, COUNTDOWN_TOP, BUTTON_WIDTH, BUTTON_HEIGHT,
                                                         Set.of("WS_VISIBLE"), "", List.of()));

        for (int line = 0; line < NAME_LINES; line++) {
            controls.add(ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.LTEXT), FIRST_NAME - line,
                                                             NAME_LEFT, FIRST_NAME_TOP + NAME_PITCH * line, NAME_WIDTH, NAME_HEIGHT,
                                                             Set.of("WS_VISIBLE"), "", List.of()));
        }

        return new DialogDefinition(NetworkWaitDialog.FILE, DIALOG_LEFT, DIALOG_TOP, DIALOG_WIDTH, DIALOG_HEIGHT, controls);
    }

    @Test
    void update_should_show_waited_players_and_countdown_until_drop_is_allowed() {
        DialogDefinition definition = createTimeoutDialogDefinition();
        NetworkWaitDialog wait = new NetworkWaitDialog(definition);
        LocalInterfaceState local = new LocalInterfaceState();

        wait.update(NOT_WAITING, false, List.of(), local, OPEN_CLOCK);

        Assertions.assertNull(wait.getOpenDialog());

        wait.update(WAIT_SECONDS, false, List.of("Player B"), local, WAIT_CLOCK);

        ScrDialog dialog = wait.getOpenDialog();

        Assertions.assertNotNull(dialog);
        Assertions.assertEquals("0:45", dialog.requireControl(COUNTDOWN).getReplacedText());
        Assertions.assertEquals("Player B", dialog.requireControl(FIRST_NAME).getReplacedText());
        Assertions.assertEquals("", dialog.requireControl(FIRST_NAME - 1).getReplacedText());

        ControlDefinition countdownControl = definition.findControl(COUNTDOWN);

        Assertions.assertNotNull(countdownControl);
        Assertions.assertTrue(dialog.isVisible(countdownControl));

        ControlDefinition dropControl = definition.findControl(NetworkWaitDialog.DROP);

        Assertions.assertNotNull(dropControl);
        Assertions.assertFalse(dialog.isEnabled(dropControl));
        Assertions.assertEquals(WAIT_SECONDS, local.getStallCountdown());

        wait.update(0, true, List.of("Player B"), local, DROP_CLOCK);

        Assertions.assertFalse(dialog.isVisible(countdownControl));
        Assertions.assertTrue(dialog.isEnabled(dropControl));

        // Closing stores the host clock in the waiting stamp.
        wait.update(NOT_WAITING, false, List.of(), local, CLOSE_CLOCK);

        Assertions.assertNull(wait.getOpenDialog());
        Assertions.assertEquals(CLOSE_CLOCK, local.getStallStamp());
    }

    @Test
    void update_should_enable_drop_while_a_player_may_be_dropped_before_the_countdown_ends() {
        DialogDefinition definition = createTimeoutDialogDefinition();
        NetworkWaitDialog wait = new NetworkWaitDialog(definition);
        LocalInterfaceState local = new LocalInterfaceState();

        // A disconnected player may be dropped at once while the countdown runs to its automatic drop.
        wait.update(AUTOMATIC_DROP_SECONDS, true, List.of("Player B"), local, WAIT_CLOCK);

        ScrDialog dialog = wait.getOpenDialog();
        ControlDefinition countdownControl = definition.findControl(COUNTDOWN);
        ControlDefinition dropControl = definition.findControl(NetworkWaitDialog.DROP);

        Assertions.assertNotNull(dialog);
        Assertions.assertNotNull(countdownControl);
        Assertions.assertNotNull(dropControl);
        Assertions.assertEquals("0:58", dialog.requireControl(COUNTDOWN).getReplacedText());
        Assertions.assertTrue(dialog.isVisible(countdownControl));
        Assertions.assertTrue(dialog.isEnabled(dropControl));
        Assertions.assertEquals(AUTOMATIC_DROP_SECONDS, local.getStallCountdown());

        // A countdown at 0 without a player a person may drop keeps Drop Players disabled.
        wait.update(0, false, List.of("Player B"), local, DROP_CLOCK);

        Assertions.assertFalse(dialog.isVisible(countdownControl));
        Assertions.assertFalse(dialog.isEnabled(dropControl));
    }

    @Test
    void press_should_drop_with_drop_players_and_give_other_controls_to_the_plugins() {
        NetworkWaitDialog wait = new NetworkWaitDialog(createTimeoutDialogDefinition());
        List<Integer> pressed = new ArrayList<>();
        int[] drops = {0};
        int[] leaves = {0};
        ScrNetworkRequester requester = new ScrNetworkRequester() {
            @Override
            public void leaveGame() {
                leaves[0]++;
            }

            @Override
            public void dropWaitingPlayers() {
                drops[0]++;
            }
        };
        ScrGamePlugin ignoring = new ScrGamePlugin() {
            @Override
            public boolean onWaitDialogPress(int control, @NotNull ScrNetworkRequester networkRequester) {
                pressed.add(-control);

                return false;
            }
        };
        ScrGamePlugin leaving = new ScrGamePlugin() {
            @Override
            public boolean onWaitDialogPress(int control, @NotNull ScrNetworkRequester networkRequester) {
                pressed.add(control);

                if (control != LEAVE_CONTROL) {
                    return false;
                }

                networkRequester.leaveGame();

                return true;
            }
        };
        ScrGamePlugin[] plugins = {ignoring, leaving};

        Assertions.assertTrue(wait.press(NetworkWaitDialog.DROP, plugins, requester));
        Assertions.assertEquals(1, drops[0]);
        Assertions.assertEquals(List.of(), pressed, "Drop Players is the dialog's own");

        Assertions.assertTrue(wait.press(LEAVE_CONTROL, plugins, requester));
        Assertions.assertEquals(List.of(-LEAVE_CONTROL, LEAVE_CONTROL), pressed, "the plugins see the press in extension order");
        Assertions.assertEquals(1, leaves[0]);

        Assertions.assertFalse(wait.press(UNUSED_CONTROL, plugins, requester), "a control no plugin takes");
        Assertions.assertEquals(1, drops[0]);
    }

    @Test
    void describe_players_should_take_the_first_plugin_line_or_the_name() {
        ScrGamePlugin states = new ScrGamePlugin() {
            @Override
            public @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull ConnectionState connectionState, @NotNull Locale target) {
                return connectionState == ConnectionState.CONNECTED ? null : name + " (" + connectionState + ")";
            }
        };
        List<WaitingPlayer> players = List.of(new WaitingPlayer("Player B", ConnectionState.CONNECTING),
                                              new WaitingPlayer("Player C", ConnectionState.CONNECTED));

        Assertions.assertEquals(List.of("Player B", "Player C"), NetworkWaitDialog.describePlayers(players, new ScrGamePlugin[0], Locale.US),
                                "the native lines are the names");
        Assertions.assertEquals(List.of("Player B (CONNECTING)", "Player C"),
                                NetworkWaitDialog.describePlayers(players, new ScrGamePlugin[]{states}, Locale.US));
    }

    @Test
    void describe_players_should_give_the_plugins_the_text_language_of_the_client() {
        List<Locale> targets = new ArrayList<>();
        ScrGamePlugin recording = new ScrGamePlugin() {
            @Override
            public @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull ConnectionState connectionState, @NotNull Locale target) {
                targets.add(target);

                return null;
            }
        };
        List<WaitingPlayer> players = List.of(new WaitingPlayer("Player B", ConnectionState.DISCONNECTED));

        NetworkWaitDialog.describePlayers(players, new ScrGamePlugin[]{recording}, Locale.KOREA);

        Assertions.assertEquals(List.of(Locale.KOREA), targets);
    }
}
