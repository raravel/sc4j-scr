package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that the replay progress textures of the display panels are read from the installation through the client's resource provider.
 */
@RequiresInstallation
final class PanelResourceUtilsTest {
    private static final @NotNull String CONSOLE_FOLDER = "SD/game/consoles/";
    private static final @NotNull List<@NotNull String> CONSOLE_RACES = List.of("zerg", "terran", "protoss");
    private static final @NotNull String FULL_TEXTURE_FILE = "/pbrfull.DDS";
    private static final @NotNull String EMPTY_TEXTURE_FILE = "/pbrempt.DDS";

    /**
     * The textures of one console race: the full and the empty progress bar.
     */
    private static final int TEXTURES_PER_RACE = 2;
    /**
     * The bytes of a full and of an empty progress bar texture.
     */
    private static final int FULL_TEXTURE_SIZE = 776;
    private static final int EMPTY_TEXTURE_SIZE = 4016;

    @Test
    void read_replay_progress_resources_should_return_copies_of_all_race_console_textures() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            byte[][] textures = PanelResourceUtils.readReplayProgressResources(resources);

            Assertions.assertEquals(CONSOLE_RACES.size() * TEXTURES_PER_RACE, textures.length);

            for (int raceIndex = 0; raceIndex < CONSOLE_RACES.size(); raceIndex++) {
                String folder = CONSOLE_FOLDER + CONSOLE_RACES.get(raceIndex);

                Assertions.assertArrayEquals(storage.readFile(folder + FULL_TEXTURE_FILE), textures[raceIndex * TEXTURES_PER_RACE]);
                Assertions.assertArrayEquals(storage.readFile(folder + EMPTY_TEXTURE_FILE), textures[raceIndex * TEXTURES_PER_RACE + 1]);
                Assertions.assertEquals(FULL_TEXTURE_SIZE, textures[raceIndex * TEXTURES_PER_RACE].length);
                Assertions.assertEquals(EMPTY_TEXTURE_SIZE, textures[raceIndex * TEXTURES_PER_RACE + 1].length);
            }

            textures[0][0] = 0;

            Assertions.assertEquals('D', PanelResourceUtils.readReplayProgressResources(resources)[0][0]);
        }
    }
}
