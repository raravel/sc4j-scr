package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that the full state hash of a game depends on its inputs only: an EUD replay whose triggers read the local screen plays back on two
 * machines with the same local inputs and other machine settings (the path of the replay file, and a replay player that plays forward only
 * against one that captures snapshots to seek back), and the two games keep the same full state hash every {@value #CHECK_INTERVAL} frames for
 * {@value #TICK_LIMIT} frames.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class MachineSettingsStateHashTest {
    private static final int CHECK_INTERVAL = 8;
    private static final int TICK_LIMIT = 2400;

    private static final @NotNull String FORWARD_REPLAY = "replays/worm.rep";
    private static final @NotNull String SEEKING_REPLAY = "other replays/worm growing.rep";

    private static @NotNull Path copyReplay(@NotNull Path replay, @NotNull Path folder, @NotNull String name) throws IOException {
        Path copy = folder.resolve(name);

        Files.createDirectories(copy.getParent());

        return Files.copy(replay, copy);
    }

    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeStateHash();
    }

    @Test
    void the_same_local_inputs_keep_the_same_full_state_hash_on_other_machine_settings(@NotNull InstallationTestResources resources,
                                                                                       @TempDir @NotNull Path folder) throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_EUD_WORM_GROWING);
        Path forwardReplay = copyReplay(replay, folder, FORWARD_REPLAY);
        Path seekingReplay = copyReplay(replay, folder, SEEKING_REPLAY);

        try (ReplayRuntime forward = RunningGameScenario.startMachineClientReplay(resources.getGameData(), forwardReplay, false);
             ReplayRuntime seeking = RunningGameScenario.startMachineClientReplay(resources.getGameData(), seekingReplay, true)) {
            for (int tick = 0; tick < TICK_LIMIT; tick++) {
                if (tick % CHECK_INTERVAL == 0) {
                    Assertions.assertEquals(computeStateHash(forward), computeStateHash(seeking), "the full state hash at tick " + tick);
                }

                Assertions.assertTrue(forward.runTick(), "the forward game runs tick " + tick);
                Assertions.assertTrue(seeking.runTick(), "the seeking game runs tick " + tick);
            }

            Assertions.assertEquals(computeStateHash(forward), computeStateHash(seeking), "the full state hash at the end");
        }
    }
}
