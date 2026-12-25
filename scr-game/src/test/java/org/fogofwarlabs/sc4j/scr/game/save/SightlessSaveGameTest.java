package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.SightlessContentExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the sightless mark a content extension gives a unit type holds in the game a saved game is loaded into.
 */
@RequiresInstallation
final class SightlessSaveGameTest {
    private static final int SAVE_FRAME = 500;

    /**
     * The unit type the content extension marks sightless.
     */
    private static final int MARKED_TYPE = ScrUnitIds.TERRAN_MARINE;

    @Test
    void sightless_mark_of_a_content_extension_should_hold_after_save_and_load() throws Throwable {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayFile replay = ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE));

            SightlessContentExtension.mark(new int[]{MARKED_TYPE}, () -> {
                ReplayRuntime saved = SaveGameRoundTripScenario.startReplay(gameData, replay);

                SaveGameRoundTripScenario.advanceToFrame(saved, SAVE_FRAME);

                Assertions.assertTrue(saved.getGame().requireGameData().getUnitTypes().isSightless(MARKED_TYPE));

                SaveGameDescription description = SaveGameRoundTripScenario.createDescription(false, "sightless");
                SaveGameFile file = SaveGameFile.parse(SaveGameUtils.write(new SaveGameContext(saved, null), description).toByteArray());
                ReplayRuntime loaded = SaveGameRoundTripScenario.startSavedGame(gameData, file, replay, SAVE_FRAME);

                SaveGameUtils.read(file, new SaveGameContext(loaded, null));

                ScrUnitTypeView loadedTypes = loaded.getGame().requireGameData().getUnitTypes();

                Assertions.assertTrue(loadedTypes.isSightless(MARKED_TYPE), "the loaded game marks the type sightless");
                Assertions.assertTrue(loadedTypes.isSightless(ScrUnitIds.TERRAN_NUCLEAR_MISSILE), "the native sightless type stays sightless");
                Assertions.assertFalse(loadedTypes.isSightless(ScrUnitIds.ZERG_ZERGLING), "the other types keep their sight");
            });

            Assertions.assertFalse(gameData.getUnitTypes().isSightless(MARKED_TYPE), "the installed data keeps the type's sight");
        }
    }
}
