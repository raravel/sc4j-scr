package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Receives engine commands as an engine {@link CommandSink} and hands them on in their native form: each command is written with its type's
 * codec and handed to an {@link Output} as the player slot, the type byte and the payload (for example the outgoing turn of a live game or the
 * replay viewer's refusal).
 */
public final class EncodedCommandSink implements CommandSink {
    /**
     * Receives encoded commands.
     */
    @FunctionalInterface
    public interface Output {
        /**
         * Submits an encoded command.
         *
         * @param player  the submitting player slot
         * @param typeId  the command type byte
         * @param payload the command payload without the type byte
         */
        void submit(int player, int typeId, byte @NotNull [] payload);
    }

    private final @NotNull Output output;

    private final @NotNull CommandOutput encoder;

    /**
     * Creates an {@link EncodedCommandSink} instance.
     *
     * @param output the receiver of the encoded commands
     */
    public EncodedCommandSink(@NotNull Output output) {
        this.output = output;

        this.encoder = new CommandOutput();
    }

    /**
     * Submits one command of a player.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        this.encoder.clear();
        type.write(command, this.encoder);
        this.output.submit(player.getIndex(), type.getId(), this.encoder.toByteArray());
    }
}
