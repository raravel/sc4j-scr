package org.fogofwarlabs.sc4j.scr.client.ui.menu;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.TimerTextUtils;
import org.fogofwarlabs.sc4j.scr.game.session.WaitingPlayer;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Updates the waiting-for-players dialog from the transport countdown and overdue player names.
 * While open it publishes the countdown to local interface state. Closing after a wait records the supplied host clock.
 * Drop Players is enabled while a person may drop an overdue player, which the native transport allows at zero; a press of it, or of another
 * control a mod adds to the dialog through its overlay of the dialog file ({@link ScrDialogImportUtils}), goes through {@link #press}.
 */
public final class NetworkWaitDialog {
    /**
     * The dialog file.
     */
    public static final @NotNull String FILE = "timeout";
    /**
     * Drop Players.
     */
    public static final int DROP = 2;
    private static final int COUNTDOWN = -30;
    private static final int FIRST_NAME = -10;
    private static final int NAME_LINES = PlayerTable.PLAYER_SLOTS;

    /**
     * Describes the name lines of the awaited players: the line of the first game plugin in extension order that has one
     * ({@link ScrGamePlugin#findWaitingPlayerText}), otherwise the player's name.
     *
     * @param players the awaited players
     * @param plugins the game's plugins
     * @param target  the text language of the client
     * @return the lines in the players' order
     */
    public static @NotNull List<@NotNull String> describePlayers(@NotNull List<@NotNull WaitingPlayer> players,
                                                                 @NotNull ScrGamePlugin @NotNull [] plugins, @NotNull Locale target) {
        List<String> lines = new ArrayList<>(players.size());

        for (WaitingPlayer player : players) {
            String line = null;

            for (int index = 0; index < plugins.length && line == null; index++) {
                line = plugins[index].findWaitingPlayerText(player.getName(), player.getConnectionState(), target);
            }

            lines.add(line == null ? player.getName() : line);
        }

        return lines;
    }

    private final @NotNull ScrDialog dialog;
    private boolean open;

    /**
     * Creates a {@link NetworkWaitDialog} instance.
     *
     * @param resources the resource provider of the installation
     * @throws IOException if the dialog cannot be read
     */
    public NetworkWaitDialog(@NotNull ScrResourceProvider resources) throws IOException {
        this(resources.readDialog(FILE));
    }

    /**
     * Creates a {@link NetworkWaitDialog} instance over a loaded definition.
     *
     * @param definition the {@code timeout} dialog
     */
    NetworkWaitDialog(@NotNull DialogDefinition definition) {
        this.dialog = new ScrDialog(definition, true);
        this.open   = false;
    }

    /**
     * @return the dialog while it is open, else {@code null}
     */
    public @Nullable ScrDialog getOpenDialog() {
        return this.open ? this.dialog : null;
    }

    /**
     * Runs the press of a dialog control: Drop Players presses the requester's drop ({@link ScrNetworkRequester#dropWaitingPlayers()}); any
     * other control goes to the game plugins in extension order until one consumes it ({@link ScrGamePlugin#onWaitDialogPress}).
     *
     * @param control   the pressed control's ID
     * @param plugins   the game's plugins
     * @param requester the network actions of the local player
     * @return {@code true} if Drop Players or a plugin took the press, {@code false} otherwise
     */
    public boolean press(int control, @NotNull ScrGamePlugin @NotNull [] plugins, @NotNull ScrNetworkRequester requester) {
        if (control == DROP) {
            requester.dropWaitingPlayers();

            return true;
        }

        for (ScrGamePlugin plugin : plugins) {
            if (plugin.onWaitDialogPress(control, requester)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Follows the transport's waiting state once per frame.
     *
     * @param countdown the countdown in seconds, {@code -1} while turns arrive
     * @param droppable whether a person may drop an overdue player, which enables Drop Players
     * @param players   the names of the players waited for
     * @param local     the game's local interface state
     * @param hostClock the host clock in milliseconds
     */
    public void update(int countdown, boolean droppable, @NotNull List<String> players, @NotNull LocalInterfaceState local, int hostClock) {
        if (countdown < 0) {
            if (this.open) {
                local.setStallStamp(hostClock);
            }

            this.open = false;

            return;
        }

        this.open = true;

        local.setStallCountdown(countdown);

        for (int line = 0; line < NAME_LINES; line++) {
            this.dialog.requireControl(FIRST_NAME - line).setReplacedText(line < players.size() ? players.get(line) : "");
        }

        this.dialog.requireControl(COUNTDOWN).setReplacedText(TimerTextUtils.formatCountdown(countdown));
        this.dialog.requireControl(COUNTDOWN).setVisible(countdown != 0);
        this.dialog.requireControl(DROP).setEnabled(droppable);
    }
}
