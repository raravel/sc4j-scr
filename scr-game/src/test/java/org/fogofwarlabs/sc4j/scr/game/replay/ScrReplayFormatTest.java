package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayWriter;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Verifies how {@link ScrReplayFormat} recognizes, summarizes and opens {@code .rep} files for playback.
 */
final class ScrReplayFormatTest {
    private static final int TRUNCATED_LENGTH = 10;

    /**
     * The speed override selector one past the override table.
     */
    private static final int OUTSIDE_SPEED_OVERRIDE_INDEX = 6;

    private final @NotNull ScrReplayFormat format;

    ScrReplayFormatTest() {
        this.format = new ScrReplayFormat(null);
    }


    @Test
    void read_summary_should_return_the_map_length_and_named_players_of_the_header() throws IOException {
        byte[] contents = GameTestResources.readAllBytes(GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY);
        ReplayHeader header = ReplayFile.parse(contents).getHeader();
        GameFileSummary summary = this.format.readSummary(contents);

        Assertions.assertTrue(this.format.matches(contents));
        Assertions.assertEquals("rep", this.format.getFileExtension());
        Assertions.assertEquals(header.getMap(), summary.getMapName());
        Assertions.assertEquals(header.getFrames(), summary.getTick());
        Assertions.assertEquals(2, summary.getPlayerCount());
    }

    @Test
    void is_replay_should_refuse_content_of_another_kind() throws IOException {
        byte[] contents = GameTestResources.readAllBytes(GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY);

        Assertions.assertFalse(this.format.matches("SC4R engine replay".getBytes(StandardCharsets.US_ASCII)));
        Assertions.assertFalse(this.format.matches(new byte[0]));
        Assertions.assertFalse(this.format.matches(Arrays.copyOf(contents, TRUNCATED_LENGTH)));
        Assertions.assertThrows(IOException.class, () -> this.format.readSummary("not a replay".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void read_playback_should_play_nothing_back_without_the_installed_data() throws IOException {
        byte[] contents = GameTestResources.readAllBytes(GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY);

        Assertions.assertNull(this.format.readPlayback(contents));
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void read_playback_should_reject_a_speed_override_outside_the_override_table(@NotNull InstallationTestResources resources) throws IOException {
        ReplayFile original = ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_PVP_FORTRESS));
        byte[] header = original.getHeaderSection();
        byte[] mapData = original.getMapData();

        Assertions.assertNotNull(header);
        Assertions.assertNotNull(mapData);

        byte[] contents = new ReplayWriter(header,
                                           ReplayWriter.encodeCommands(original.getCommands()),
                                           mapData,
                                           ReplayWriter.encodeNames(original.getPlayerNameBytes()),
                                           new byte[ReplayWriter.SKIN_SIZE],
                                           original.getLimits().getRequestedValues(),
                                           original.getGameVersion().getFlags(),
                                           new byte[ReplayWriter.CUSTOM_COLORS_SIZE],
                                           ReplayWriter.encodeVersionBlock(original.getGameVersion().getBuild(), 0),
                                           OUTSIDE_SPEED_OVERRIDE_INDEX).write();
        ScrReplayFormat installed = new ScrReplayFormat(resources.getGameData());

        Assertions.assertEquals(OUTSIDE_SPEED_OVERRIDE_INDEX, ReplayFile.parse(contents).getSpeedOverrideIndex());
        Assertions.assertThrows(IOException.class, () -> installed.readPlayback(contents));
    }
}
