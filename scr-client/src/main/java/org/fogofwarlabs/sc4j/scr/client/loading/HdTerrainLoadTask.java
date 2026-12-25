package org.fogofwarlabs.sc4j.scr.client.loading;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.scr.client.world.WorldSkin;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.jetbrains.annotations.NotNull;

/**
 * Preloads the terrain of a game's HD scene ({@link WorldSkin#openHdScene}): the megatiles of the map's tiles and the images the scene draws. The
 * task ends when the preload is complete or the skin shows another scene or none (the game ended or the graphics changed). Cancellation closes a
 * preloading scene, which opens again before the game draws.
 */
public final class HdTerrainLoadTask implements LoadingTask {
    private static final int NANOSECONDS_PER_MILLISECOND = 1_000_000;

    private static final @NotNull Logger LOGGER = Logger.of(HdTerrainLoadTask.class);

    private final @NotNull WorldSkin skin;
    private final @NotNull HdSceneRenderer scene;
    private final long startedNanoseconds;

    /**
     * Creates an {@link HdTerrainLoadTask} instance.
     *
     * @param skin  the skin that shows the scene
     * @param scene the HD scene whose preload started
     */
    public HdTerrainLoadTask(@NotNull WorldSkin skin, @NotNull HdSceneRenderer scene) {
        this.skin               = skin;
        this.scene              = scene;
        this.startedNanoseconds = System.nanoTime();
    }

    /**
     * @return the text shown on the loading screen
     */
    @Override
    public @NotNull String getTitle() {
        return "Loading terrain";
    }

    /**
     * @return {@code true} if the task is complete or cancelled, {@code false} otherwise
     */
    @Override
    public boolean isFinished() {
        return this.skin.getHdScene() != this.scene || !this.scene.isPreloading();
    }


    /**
     * Does up to about {@code budgetNanoseconds} of work on the render thread with the graphics context current.
     *
     * @param budgetNanoseconds the time budget in nanoseconds
     * @return the progress from {@code 0} to {@code 1}
     */
    @Override
    public float advance(long budgetNanoseconds) {
        if (this.isFinished()) {
            return 1;
        }

        float progress = this.scene.continuePreload(budgetNanoseconds);

        if (!this.scene.isPreloading()) {
            LOGGER.debug("HD TERRAIN: {0} ms", (System.nanoTime() - this.startedNanoseconds) / NANOSECONDS_PER_MILLISECOND);
        }

        return progress;
    }

    /**
     * Closes the scene while it preloads; afterwards {@link #isFinished()} returns {@code true}.
     */
    @Override
    public void cancel() {
        if (!this.isFinished()) {
            this.skin.closeHdScene();
        }
    }
}
