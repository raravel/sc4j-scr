package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.InstanceModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Tests that the game scene of the SC:R client, run headless on the engine's offscreen scene client, ends a live game in the score screen when
 * its defeat box closes on its timer.
 */
@RequiresInstallation
final class GameSceneTest {
    private static final @NotNull String MELEE_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final @NotNull String GRAPHICS = "sd";

    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;
    private static final int NO_MODIFIERS = 0;

    /**
     * The game frames the live game runs before its defeat box opens.
     */
    private static final long PLAYED_GAME_FRAMES = 48L;
    /**
     * The client frames the game may take to load and to reach its played frames.
     */
    private static final int LOADING_FRAME_LIMIT = 1500;
    /**
     * The client time after the defeat box's close within which the score screen shows.
     */
    private static final long CLOSE_MARGIN_MILLISECONDS = 1000L;

    private static @NotNull ModHost openHost(@NotNull Path directory) throws IOException, ManifestException, SettingValuesException, ModException {
        ModManifest manifest = ScrModTestResources.readManifest();
        SettingValues values = SettingValues.resolve(manifest.getRunSettings(),
                                                     Map.of(ScrMod.GAME_FOLDER_SETTING, ExternalInput.INSTALLATION.getPath().toString()));
        ModHostOptions options = TestModHost.createOptions(directory.resolve("install")).setSettings(values).build();

        return ModHost.open(InstanceModSource.of(manifest, new ScrMod()), options);
    }


    private long time;

    GameSceneTest() {
        this.time = 0L;
    }

    @Test
    void a_defeat_box_that_closes_on_its_timer_ends_the_game_in_the_score_screen(@TempDir @NotNull Path directory) throws Exception {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);
        SettingValues launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA,
                                                            Map.of("melee", mapPath.toString(), "computer", COMPUTER_RACE, "renderer", GRAPHICS));
        LaunchRequest request = new LaunchRequest.Builder().setOptions(launchOptions).build();

        try (ModHost host = openHost(directory);
             SceneClient client = new SceneClient(host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                                  new AudioMixer(new SilentAudioDevice(() -> 0)))) {
            client.start(host.findClient());

            Main main = ((ScrClientScene) client.getScenes().requireScene()).getMain();

            this.runFrames(client, LOADING_FRAME_LIMIT, () -> main.session != null && main.isConsoleShown());

            // The startup tips pause the single-player game; Escape closes them.
            if (main.isSinglePlayerPaused()) {
                client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, NO_MODIFIERS));
                client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.ESCAPE, NO_MODIFIERS));
            }

            this.runFrames(client, LOADING_FRAME_LIMIT, () -> main.requireSession().getLastCompletedFrame() >= PLAYED_GAME_FRAMES);

            Assertions.assertTrue(main.requireSession().isLive(), main.requireSession().getStatus());

            main.presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            this.runFrames(client, (int) ((OutcomeBox.DEFEAT_CLOSE_MILLISECONDS + CLOSE_MARGIN_MILLISECONDS) / FRAME_MILLISECONDS),
                           () -> main.session == null);

            ClientScene shown = client.getScenes().requireScene();

            Assertions.assertNull(main.session, "the defeat box's close ends the game");
            Assertions.assertInstanceOf(GlueScene.class, shown, "the glue shows the score screen: " + shown);
            Assertions.assertFalse(client.isQuitRequested(), "the client goes on in the glue");
        }
    }

    /**
     * Runs client frames {@value #FRAME_MILLISECONDS} ms apart until the condition holds after a frame.
     *
     * @param client    the client
     * @param limit     the most frames to run
     * @param condition the condition that ends the frames
     * @throws IOException if a client frame fails
     */
    private void runFrames(@NotNull SceneClient client, int limit, @NotNull BooleanSupplier condition) throws IOException {
        for (int frame = 0; frame < limit; frame++) {
            this.time += FRAME_MILLISECONDS;
            client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);

            if (condition.getAsBoolean()) {
                return;
            }
        }

        Assertions.fail("The condition did not hold within " + limit + " frames.");
    }
}
