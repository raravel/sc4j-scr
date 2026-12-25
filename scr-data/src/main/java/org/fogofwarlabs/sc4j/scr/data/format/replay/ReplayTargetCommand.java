package org.fogofwarlabs.sc4j.scr.data.format.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a decoded right-click or targeted-order request without executing it.
 * <p>
 * Coordinates, target handles, unit types and queue flags preserve their encoded unsigned values. A target handle is not a CHK serial
 * number or a Java unit index. Decoding does not resolve targets, validate map bounds or choose the resulting order.
 */
public final class ReplayTargetCommand {
    /**
     * The right-click payload bytes besides the handle: the x, y and unit type WORDs and the queue byte.
     */
    private static final int RIGHT_CLICK_FIELDS_SIZE = 7;
    /**
     * The targeted order payload bytes besides the handle: the right-click fields and the order byte.
     */
    private static final int TARGETED_ORDER_FIELDS_SIZE = 8;

    /**
     * Identifies whether the request supplies an explicit order ID.
     */
    public enum Operation {
        /**
         * Requests context-dependent right-click behavior.
         */
        RIGHT_CLICK,
        /**
         * Supplies an explicit targeted order.
         */
        TARGETED_ORDER
    }

    /**
     * Checks whether the command type carries a supported target payload.
     *
     * @param typeId the command type ID
     * @return {@code true} if the type is one of the four target command types, {@code false} otherwise
     */
    public static boolean supports(int typeId) {
        return switch (typeId) {
            case ReplayCommandIds.RIGHT_CLICK, ReplayCommandIds.TARGETED_ORDER,
                 ReplayCommandIds.RIGHT_CLICK_121, ReplayCommandIds.TARGETED_ORDER_121 -> true;
            default -> false;
        };
    }

    /**
     * Creates a {@link ReplayTargetCommand} instance from the command payload.
     * <p>
     * Payloads exclude the type byte and use one of the four supported target layouts. The coordinate words are kept unsigned as encoded.
     *
     * @param command the source command
     * @return the created {@link ReplayTargetCommand} instance
     * @throws IOException if the type is unsupported or the payload has an incorrect length
     */
    public static @NotNull ReplayTargetCommand parse(@NotNull ReplayCommand command) throws IOException {
        return read(command.getTypeId(), new CommandInput(command.getPayload()));
    }

    /**
     * Creates the codec of one target command type: a read is {@link #read}, a write {@link #write}.
     *
     * @param typeId the command type byte, a target command type ({@link #supports})
     * @return the created codec
     */
    public static @NotNull ReplayCommandCodec<ReplayTargetCommand> createCodec(int typeId) {
        return new ReplayCommandCodec<>() {
            @Override
            public @NotNull ReplayTargetCommand read(@NotNull CommandInput input) throws IOException {
                return ReplayTargetCommand.read(typeId, input);
            }

            @Override
            public void write(@NotNull ReplayTargetCommand command, @NotNull CommandOutput output) {
                command.write(output);
            }
        };
    }

    /**
     * Creates a {@link ReplayTargetCommand} instance of a right-click request.
     *
     * @param x                the target x coordinate
     * @param y                the target y coordinate
     * @param targetHandle     the target unit handle, {@code 0} for none
     * @param handleWidthBytes the handle width of the command type in bytes
     * @param unitTypeId       the unit type of the remembered building under the click
     * @param queueFlags       the queue flags BYTE
     * @return the created {@link ReplayTargetCommand} instance
     */
    public static @NotNull ReplayTargetCommand createRightClick(int x, int y,
                                                                long targetHandle, int handleWidthBytes,
                                                                int unitTypeId, int queueFlags) {
        return new ReplayTargetCommand(Operation.RIGHT_CLICK, x, y, targetHandle, handleWidthBytes, unitTypeId, -1, queueFlags);
    }

    /**
     * Creates a {@link ReplayTargetCommand} instance of a targeted order request.
     *
     * @param x                the target x coordinate
     * @param y                the target y coordinate
     * @param targetHandle     the target unit handle, {@code 0} for none
     * @param handleWidthBytes the handle width of the command type in bytes
     * @param unitTypeId       the unit type of the remembered building under the click
     * @param orderId          the order BYTE
     * @param queueFlags       the queue flags BYTE
     * @return the created {@link ReplayTargetCommand} instance
     */
    public static @NotNull ReplayTargetCommand createTargetedOrder(int x, int y,
                                                                   long targetHandle, int handleWidthBytes,
                                                                   int unitTypeId, int orderId, int queueFlags) {
        return new ReplayTargetCommand(Operation.TARGETED_ORDER, x, y, targetHandle, handleWidthBytes, unitTypeId, orderId, queueFlags);
    }

    /**
     * Creates a {@link ReplayTargetCommand} instance from the payload of a target command, as {@link #parse} does.
     *
     * @param typeId the command type byte
     * @param input  the payload, of which every byte left belongs to the command
     * @return the created {@link ReplayTargetCommand} instance
     * @throws IOException if the type is unsupported or the payload has an incorrect length
     */
    public static @NotNull ReplayTargetCommand read(int typeId, @NotNull CommandInput input) throws IOException {
        Operation operation = switch (typeId) {
            case ReplayCommandIds.RIGHT_CLICK, ReplayCommandIds.RIGHT_CLICK_121 -> Operation.RIGHT_CLICK;
            case ReplayCommandIds.TARGETED_ORDER, ReplayCommandIds.TARGETED_ORDER_121 -> Operation.TARGETED_ORDER;
            default -> throw Exceptions.newIOException("The replay command is not a target command: {0}", typeId);
        };

        int handleWidthBytes = typeId < ReplayCommandIds.RIGHT_CLICK_121 ? ReplayCommandUtils.LEGACY_HANDLE_WIDTH
                                                                         : ReplayCommandUtils.HANDLE_WIDTH_121;
        boolean targetedOrder = operation == Operation.TARGETED_ORDER;
        int expectedLength = handleWidthBytes + (targetedOrder ? TARGETED_ORDER_FIELDS_SIZE : RIGHT_CLICK_FIELDS_SIZE);

        if (input.getRemaining() != expectedLength) {
            throw Exceptions.newIOException("The target command payload has an incorrect length: expected {0}, got {1}.",
                                            expectedLength, input.getRemaining());
        }

        int x = input.readUnsignedShort();
        int y = input.readUnsignedShort();
        long targetHandle = input.readUnsigned(handleWidthBytes);
        int unitTypeId = input.readUnsignedShort();
        int orderId = targetedOrder ? input.readUnsignedByte() : -1;
        int queueFlags = input.readUnsignedByte();

        return new ReplayTargetCommand(operation, x, y, targetHandle, handleWidthBytes, unitTypeId, orderId, queueFlags);
    }


    private final @NotNull Operation operation;

    private final int x;
    private final int y;

    private final long targetHandle;
    private final int handleWidthBytes;

    private final int unitTypeId;
    private final int orderId;
    private final int queueFlags;

    private ReplayTargetCommand(@NotNull Operation operation,
                                int x, int y,
                                long targetHandle, int handleWidthBytes,
                                int unitTypeId, int orderId, int queueFlags) {
        this.operation = operation;

        this.x = x;
        this.y = y;

        this.targetHandle     = targetHandle;
        this.handleWidthBytes = handleWidthBytes;

        this.unitTypeId = unitTypeId;
        this.orderId    = orderId;
        this.queueFlags = queueFlags;
    }

    /**
     * @return the requested target operation
     */
    public @NotNull Operation getOperation() {
        return this.operation;
    }

    /**
     * @return the raw unsigned {@code 16}-bit horizontal coordinate
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the raw unsigned {@code 16}-bit vertical coordinate
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the raw unsigned target handle, including zero without resolving its meaning
     */
    public long getTargetHandle() {
        return this.targetHandle;
    }

    /**
     * @return the encoded target handle width in bytes, either {@code 2} or {@code 4}
     */
    public int getHandleWidthBytes() {
        return this.handleWidthBytes;
    }

    /**
     * @return the raw unsigned {@code 16}-bit target unit type ID
     */
    public int getUnitTypeId() {
        return this.unitTypeId;
    }

    /**
     * @return the unsigned {@code 8}-bit explicit order ID, or {@code -1} for a right-click request
     */
    public int getOrderId() {
        return this.orderId;
    }

    /**
     * @return the raw unsigned {@code 8}-bit queue flags without reducing them to a boolean
     */
    public int getQueueFlags() {
        return this.queueFlags;
    }


    /**
     * Writes the payload of the command: the bytes {@link #read} reads it from.
     *
     * @param output the output the payload is appended to
     */
    public void write(@NotNull CommandOutput output) {
        output.writeShort(this.x).writeShort(this.y).writeUnsigned(this.targetHandle, this.handleWidthBytes).writeShort(this.unitTypeId);

        if (this.operation == Operation.TARGETED_ORDER) {
            output.writeByte(this.orderId);
        }

        output.writeByte(this.queueFlags);
    }
}
