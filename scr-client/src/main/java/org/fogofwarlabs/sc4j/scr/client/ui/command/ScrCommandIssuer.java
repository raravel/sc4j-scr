package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodec;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Issues the commands of the SC:R game interface as an engine {@link CommandIssuer}: the native command types of a command registry
 * ({@link #getCommandType}), submitted for the player whose console is shown. The steps from input to command are those of one engine
 * {@link StandardCommandIssuer} over the console's selection, the interface mode's targeting and the SC:R picker. The standard issuer asks for
 * the shown player at each use, so it follows the console when the console shows another player (a replay viewer switching players).
 * <p>
 * The command card, the map clicks, the hotkeys, the minimap pings and the selections submit through it; the sink decides where the commands
 * go (the outgoing turn of a live game, the replay viewer's refusal).
 */
public final class ScrCommandIssuer implements CommandIssuer {
    private final @NotNull ConsoleModel console;
    private final @NotNull CommandRegistry<ScrCommandType<?>> commandTypes;

    private final @NotNull StandardCommandIssuer issuer;

    /**
     * Creates a {@link ScrCommandIssuer} instance without a default action.
     *
     * @param console      the console whose shown player issues, whose selection the commands are for and whose mode holds the pending action
     * @param sink         the receiver of the commands
     * @param commandTypes the native command types by type byte
     * @param picker       the finder of the target the player points at
     */
    public ScrCommandIssuer(@NotNull ConsoleModel console,
                            @NotNull CommandSink sink,
                            @NotNull CommandRegistry<ScrCommandType<?>> commandTypes,
                            @NotNull TargetPicker picker) {
        this.console      = console;
        this.commandTypes = commandTypes;

        this.issuer = StandardCommandIssuer.ofPlayerSupplier(this::getPlayer,
                                                             sink,
                                                             console.getSelection(),
                                                             new KeyBindingTable<>(),
                                                             picker,
                                                             console.getMode().getTargeting());
    }

    /**
     * @return the local player who issues the commands, or {@code null} for an observer
     * @implSpec The engine player of the console's shown player slot, or {@code null} if the game has no player in the slot.
     */
    @Override
    public @Nullable Player getPlayer() {
        return this.console.getView().findPlayer(this.console.getPlayer());
    }

    /**
     * @return the player's selection
     */
    @Override
    public @NotNull Selection getSelection() {
        return this.console.getSelection();
    }

    /**
     * @return the key bindings of the actions
     */
    @Override
    public @NotNull KeyBindingTable<CommandAction> getBindings() {
        return this.issuer.getBindings();
    }

    /**
     * @return the action of a right press on the map, or {@code null} if a right press issues nothing
     */
    @Override
    public @Nullable CommandAction getDefaultAction() {
        return this.issuer.getDefaultAction();
    }

    /**
     * Sets the action of a right press on the map.
     *
     * @param defaultAction the action, or {@code null} if a right press issues nothing
     */
    @Override
    public void setDefaultAction(@Nullable CommandAction defaultAction) {
        this.issuer.setDefaultAction(defaultAction);
    }

    /**
     * @return the receiver of the refusals of the actions the player tries to run, or {@code null} for none
     */
    @Override
    public @Nullable Consumer<@NotNull ActionVerdict> getRefusalListener() {
        return this.issuer.getRefusalListener();
    }

    /**
     * Sets the receiver of the refusals of the actions the player tries to run.
     *
     * @param refusalListener the receiver, or {@code null} for none
     */
    @Override
    public void setRefusalListener(@Nullable Consumer<@NotNull ActionVerdict> refusalListener) {
        this.issuer.setRefusalListener(refusalListener);
    }

    /**
     * @return the targeted action waiting for its target, or {@code null} if none
     */
    @Override
    public @Nullable CommandAction getPendingAction() {
        return this.console.getMode().getTargeting().getAction();
    }

    /**
     * Returns the native command type of a type byte with the command class of its payload codec.
     *
     * @param <C>    the command class
     * @param typeId the command type byte
     * @param codec  the payload codec of the type byte ({@link ReplayCommandCodecs#find})
     * @return the command type
     * @throws IllegalArgumentException if the codec is not the type byte's codec or the registry has no type of the type byte
     */
    public <C> @NotNull ScrCommandType<C> getCommandType(int typeId, @NotNull ReplayCommandCodec<C> codec) {
        if (ReplayCommandCodecs.find(typeId) != codec) {
            throw Exceptions.newIllegalArgumentException("The command type {0} does not write its payload with the given codec.", typeId);
        }

        // A registered type writes with the codec of its type byte, so its command class is the codec's.
        @SuppressWarnings("unchecked")
        ScrCommandType<C> type = (ScrCommandType<C>) this.commandTypes.get(typeId);

        return type;
    }

    /**
     * Submits one command of the local player to the command receiver. An issuer without a player submits nothing.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull CommandType<C> type, @NotNull C command) {
        this.issuer.submit(type, command);
    }

    /**
     * Runs an action for the selected units. An action without a target issues its commands at once and a targeted one becomes the pending
     * action; a refused action does neither and its verdict goes to the refusal listener.
     *
     * @param action the action
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action ran, waits for its target or was refused, {@code false} if the selection is empty or the issuer has no player
     */
    @Override
    public boolean run(@NotNull CommandAction action, boolean queued) {
        return this.issuer.run(action, queued);
    }

    /**
     * Drops the pending action.
     *
     * @return {@code true} if an action was pending, {@code false} otherwise
     */
    @Override
    public boolean cancel() {
        return this.issuer.cancel();
    }

    /**
     * Handles an input event: a bound key runs its action, Escape or a right press cancels the pending action, a left press on the map issues
     * the pending action and a right press on the map issues the default action.
     *
     * @param event the event
     * @return {@code true} if the event ran, issued or cancelled an action or a pending action refused the target, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.issuer.handleInput(event);
    }
}
