package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks script directory lookup, resource identity, invalid entries and the state snapshot of the script buffers.
 */
final class ComputerScriptProgramTest {
    /**
     * The directory strides, strategy IDs and script addresses of the test resources.
     */
    private static final int MAIN_STRIDE = 16;
    private static final int EXPANSION_STRIDE = 8;
    private static final int MAIN_STRATEGY_ID = 0x78434D5A;
    private static final int EXPANSION_STRATEGY_ID = 0x78434D54;
    private static final int OTHER_STRATEGY_ID = 0x12345678;
    private static final int SCRIPT_ADDRESS = 4;
    private static final int EXPANSION_SCRIPT_ADDRESS = 5;
    /**
     * The byte a buffer write stores.
     */
    private static final byte WRITTEN_BYTE = 99;

    private static byte @NotNull [] createResource(int stride, int strategyId, int address) {
        byte[] resource = new byte[16 + stride + 4];
        ByteBuffer values = ByteBuffer.wrap(resource).order(ByteOrder.LITTLE_ENDIAN);

        values.putInt(0, 16);
        values.put(4, (byte) 3);
        values.putInt(16, strategyId);
        values.putInt(20, address);

        return resource;
    }

    private static @NotNull ComputerScriptProgram createProgram(int mainStrategyId) {
        return new ComputerScriptProgram(createResource(MAIN_STRIDE, mainStrategyId, SCRIPT_ADDRESS),
                                         createResource(EXPANSION_STRIDE, EXPANSION_STRATEGY_ID, SCRIPT_ADDRESS));
    }

    private static @NotNull ComputerScriptProgram getProgram(@NotNull Game game) {
        ComputerPlayerPhase phase = game.getComputerPlayerPhase();

        Assertions.assertNotNull(phase);

        return phase.getScripts().getProgram();
    }


    @Test
    void program_searches_main_directory_before_expansion_and_keeps_own_copy() {
        byte[] main = createResource(MAIN_STRIDE, MAIN_STRATEGY_ID, SCRIPT_ADDRESS);
        byte[] expansion = createResource(EXPANSION_STRIDE, EXPANSION_STRATEGY_ID, EXPANSION_SCRIPT_ADDRESS);
        ComputerScriptProgram program = new ComputerScriptProgram(main, expansion);

        Assertions.assertEquals(SCRIPT_ADDRESS, program.find(MAIN_STRATEGY_ID));
        Assertions.assertEquals(1L << 32 | EXPANSION_SCRIPT_ADDRESS, program.find(EXPANSION_STRATEGY_ID));
        Assertions.assertEquals(-1, program.find(OTHER_STRATEGY_ID));
        Assertions.assertEquals(3, program.readByte(false, SCRIPT_ADDRESS));

        main[SCRIPT_ADDRESS] = WRITTEN_BYTE;

        Assertions.assertEquals(3, program.readByte(false, SCRIPT_ADDRESS));
    }

    @Test
    void program_rejects_truncated_directories_and_invalid_entry_addresses() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ComputerScriptProgram(new byte[3], new byte[4]));

        byte[] main = createResource(MAIN_STRIDE, 1, 0x7000);
        ComputerScriptProgram program = new ComputerScriptProgram(main, createResource(EXPANSION_STRIDE, 2, SCRIPT_ADDRESS));

        Assertions.assertThrows(IllegalArgumentException.class, () -> program.find(1));
    }

    @Test
    void read_snapshot_should_restore_a_written_buffer_in_place() throws IOException {
        ComputerScriptProgram source = createProgram(MAIN_STRATEGY_ID);
        ComputerScriptProgram target = createProgram(MAIN_STRATEGY_ID);
        byte[] mainBuffer = target.getBuffer(false);
        byte[] expansionBuffer = target.getBuffer(true);

        source.getBuffer(false)[SCRIPT_ADDRESS] = WRITTEN_BYTE;

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertSame(mainBuffer, target.getBuffer(false));
        Assertions.assertSame(expansionBuffer, target.getBuffer(true));
        Assertions.assertArrayEquals(source.getBuffer(false), mainBuffer);
        Assertions.assertArrayEquals(source.getBuffer(true), expansionBuffer);
        Assertions.assertEquals(WRITTEN_BYTE, target.readByte(false, SCRIPT_ADDRESS));
    }

    @Test
    void read_snapshot_should_restore_an_unwritten_buffer_from_the_resource_in_place() throws IOException {
        ComputerScriptProgram source = createProgram(MAIN_STRATEGY_ID);
        ComputerScriptProgram target = createProgram(MAIN_STRATEGY_ID);
        byte[] expansionBuffer = target.getBuffer(true);

        expansionBuffer[SCRIPT_ADDRESS]             = WRITTEN_BYTE;
        expansionBuffer[expansionBuffer.length - 1] = WRITTEN_BYTE;

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertSame(expansionBuffer, target.getBuffer(true));
        Assertions.assertArrayEquals(source.getBuffer(true), expansionBuffer);
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(source), SystemSnapshotScenario.captureSnapshot(target));
    }

    @Test
    void read_snapshot_should_reject_the_mark_of_other_resources() {
        ComputerScriptProgram source = createProgram(MAIN_STRATEGY_ID);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, createProgram(OTHER_STRATEGY_ID)));
    }

    @Test
    void read_snapshot_should_accept_written_buffers_of_other_resources() throws IOException {
        ComputerScriptProgram source = createProgram(MAIN_STRATEGY_ID);
        ComputerScriptProgram target = createProgram(OTHER_STRATEGY_ID);

        source.getBuffer(false)[SCRIPT_ADDRESS] = WRITTEN_BYTE;
        source.getBuffer(true)[SCRIPT_ADDRESS]  = WRITTEN_BYTE;

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertArrayEquals(source.getBuffer(false), target.getBuffer(false));
        Assertions.assertArrayEquals(source.getBuffer(true), target.getBuffer(true));
    }

    @RequiresInstallation
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, ComputerScriptProgramTest::getProgram, target -> {
                byte[] mainBuffer = getProgram(target.getGame()).getBuffer(false);

                mainBuffer[mainBuffer.length - 1] = WRITTEN_BYTE;
            });
        }
    }
}
