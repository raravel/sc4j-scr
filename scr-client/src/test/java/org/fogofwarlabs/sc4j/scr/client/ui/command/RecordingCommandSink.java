package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.input.UnitPicker;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A command sink for input tests: it records every submitted command in submission order, in its native form, instead of executing it.
 */
public final class RecordingCommandSink implements CommandSink {
    /**
     * One submitted command.
     */
    public static final class Command {
        private final int player;
        private final int opcode;
        private final byte @NotNull [] payload;

        /**
         * Creates a {@link Command} instance.
         *
         * @param player  the submitting player
         * @param opcode  the command opcode
         * @param payload the command payload without the opcode
         */
        private Command(int player, int opcode, byte @NotNull [] payload) {
            this.player  = player;
            this.opcode  = opcode;
            this.payload = payload;
        }

        /**
         * @return the submitting player
         */
        public int getPlayer() {
            return this.player;
        }

        /**
         * @return the command opcode
         */
        public int getOpcode() {
            return this.opcode;
        }

        /**
         * @return the command payload without the opcode
         */
        public byte @NotNull [] getPayload() {
            return this.payload;
        }
    }

    private final @NotNull List<Command> commands;

    private final @NotNull CommandRegistry<ScrCommandType<?>> commandTypes;
    private final @NotNull EncodedCommandSink encoder;

    /**
     * Creates a {@link RecordingCommandSink} instance that has recorded nothing.
     */
    public RecordingCommandSink() {
        this.commands = new ArrayList<>();

        this.commandTypes = new ReplayCommandExecutor().getCommandTypes();
        this.encoder      = new EncodedCommandSink((player, opcode, payload) -> this.commands.add(new Command(player, opcode, payload)));
    }

    /**
     * @return the submitted commands, in submission order
     */
    public @NotNull List<Command> getCommands() {
        return this.commands;
    }

    /**
     * @return the native command types by type byte
     */
    public @NotNull CommandRegistry<ScrCommandType<?>> getCommandTypes() {
        return this.commandTypes;
    }

    /**
     * Creates a {@link ScrCommandIssuer} instance that issues the commands of a console into this sink.
     *
     * @param console the console whose shown player issues
     * @return the created {@link ScrCommandIssuer} instance
     */
    public @NotNull ScrCommandIssuer createIssuer(@NotNull ConsoleModel console) {
        return new ScrCommandIssuer(console, this, this.commandTypes, new UnitPicker(console.getView()));
    }

    /**
     * Submits one command of a player.
     * <p>
     * Records the command in its native form.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        this.encoder.submit(player, type, command);
    }
}
