package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueInterface;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreenSwitch;
import org.jetbrains.annotations.NotNull;

/**
 * Switches the glue's current screen through the engine client's scenes: each glue screen becomes a {@link GlueScene}, and the game a
 * {@link GameScene}. While the loading scene covers a scene ({@link LoadingScene}), the switches replace the covered scene
 * ({@link SceneSwitcher#cover}).
 */
final class GlueScenes implements GlueScreenSwitch {
    private final @NotNull Main main;
    private final @NotNull GlueState glue;
    private final @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> scenes;

    /**
     * Creates a {@link GlueScenes} instance.
     *
     * @param main   the client, which the scenes share
     * @param glue   the client's glue
     * @param scenes the engine client's scenes
     */
    GlueScenes(@NotNull Main main, @NotNull GlueState glue, @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> scenes) {
        this.main   = main;
        this.glue   = glue;
        this.scenes = scenes;
    }

    /**
     * Makes a screen current at the start of the next frame, replacing a screen requested before.
     *
     * @param screen the next screen
     * @implSpec Replaces the engine client's scene at the start of its next frame ({@link SceneSwitcher#replace}), the covered scene while the
     *         loading scene covers one.
     */
    @Override
    public void replace(@NotNull GlueScreen screen) {
        this.scenes.replace(new GlueScene(this.main, this.glue, screen));
    }

    /**
     * Makes a screen current now: enters it, then leaves the current screen. When the screen cannot be entered the current screen stays.
     *
     * @param screen the next screen
     * @return {@code true} if the screen became current, {@code false} if it could not be entered
     * @implSpec Switches the engine client's scene ({@link SceneSwitcher#switchTo}), the covered scene while the loading scene covers one; the
     *         switcher logs a screen that cannot be entered.
     */
    @Override
    public boolean switchTo(@NotNull GlueScreen screen) {
        return this.scenes.switchTo(new GlueScene(this.main, this.glue, screen));
    }

    /**
     * Drops the screen requested with {@link #replace}, if any.
     *
     * @implSpec Drops the engine client's pending scene ({@link SceneSwitcher#clearPendingScene}), also a covered scene requested while the
     *         loading scene covers one.
     */
    @Override
    public void clearPendingScreen() {
        this.scenes.clearPendingScene();
    }

    /**
     * Shows the game in place of the glue's screens as a game starts: drops the screen requested with {@link #replace} and leaves the current
     * screen, if any. The glue's empty screen stays entered over the game ({@link GlueInterface#enterGame}).
     *
     * @implSpec Drops the pending scene and shows a game scene ({@link GameScene}) unless the window shows the game scene
     *         ({@link Main#findGameScene}: the glue opened over a game of the launch options).
     */
    @Override
    public void showGame() {
        this.clearPendingScreen();

        if (this.main.findGameScene() == null) {
            this.scenes.switchTo(new GameScene(this.main));
        }
    }
}
