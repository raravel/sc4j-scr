package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.render.ClassicSceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.IntUnaryOperator;

/**
 * Holds the SC:R skin of the world pass: the selected graphics (SD, or an HD quality whose image set carries the HD or Carbot skin) and
 * the scene backends that draw it, the SD backend for the renderer in use and the HD backend of the loaded map. The selection reaches the
 * engine world view only through the SC:R world layers of {@link ScrWorldPass}.
 */
public final class WorldSkin {
    private HdRenderAssets.@Nullable Quality quality;
    private int lightingDebugView;

    private @Nullable ClassicSceneRenderer classicScene;
    private @Nullable HdSceneRenderer hdScene;

    /**
     * Creates a {@link WorldSkin} instance with the given graphics and no scene backend yet.
     *
     * @param quality the HD quality, or {@code null} for the SD graphics
     */
    public WorldSkin(HdRenderAssets.@Nullable Quality quality) {
        this.quality           = quality;
        this.lightingDebugView = 0;

        this.classicScene = null;
        this.hdScene      = null;
    }

    /**
     * @return the selected HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getQuality() {
        return this.quality;
    }

    /**
     * Sets the selected graphics and closes the HD scene backend of the previous selection.
     *
     * @param quality the HD quality, or {@code null} for the SD graphics
     */
    public void setQuality(HdRenderAssets.@Nullable Quality quality) {
        this.closeHdScene();
        this.quality = quality;
    }

    /**
     * @return the selected HD lighting debug view index, or {@code -1} for none
     */
    public int getLightingDebugView() {
        return this.lightingDebugView;
    }

    /**
     * Sets the HD lighting debug view index; an open HD scene backend shows it at once.
     *
     * @param view the view index, or {@code -1} for none
     */
    public void setLightingDebugView(int view) {
        this.lightingDebugView = view;

        if (this.hdScene != null) {
            this.hdScene.setLightingDebugView(view);
        }
    }

    /**
     * @return the open HD scene backend, or {@code null} when none is open
     */
    public @Nullable HdSceneRenderer getHdScene() {
        return this.hdScene;
    }

    /**
     * @return {@code true} if an HD quality is selected and its scene backend is not open yet, {@code false} otherwise
     */
    public boolean isHdScenePending() {
        return this.quality != null && this.hdScene == null;
    }


    /**
     * Returns the SD scene backend for the renderer, creating it again for the loaded map when the renderer changed.
     *
     * @param renderer  the world renderer in use
     * @param resources the game's resources, which the backend reads its images from (with the images the mods add)
     * @param tileset   the loaded map's tileset
     * @return the SD scene backend
     */
    public @NotNull ClassicSceneRenderer prepareClassicScene(@NotNull WorldRenderer renderer, @NotNull ScrResourceProvider resources, int tileset) {
        if (this.classicScene == null || !this.classicScene.isDrawingWith(renderer)) {
            this.closeClassicScene();
            this.classicScene = new ClassicSceneRenderer(renderer, resources, tileset);
        }

        return this.classicScene;
    }

    /**
     * Opens the HD scene backend of the selected quality for the loaded map and starts the preload of its terrain, which the caller advances
     * ({@link HdSceneRenderer#continuePreload}) before the scene draws.
     *
     * @param renderer      the world renderer in use
     * @param tilesetAssets the HD assets of the map's tileset
     * @param images        the HD image set of the selected quality
     * @param tileIds       the tile IDs of the loaded map by row-major tile index ({@link ScrGameView#createTileReader})
     * @param lighting      whether HD lighting is on
     * @param streaming     whether images missing from the preload stream in; a screenshot run waits for every image instead
     * @return the opened HD scene backend, preloading
     * @throws IOException if the HD backend cannot read its assets
     */
    public @NotNull HdSceneRenderer openHdScene(@NotNull WorldRenderer renderer,
                                                @NotNull HdRenderAssets tilesetAssets, @NotNull HdImageSet images,
                                                @NotNull IntUnaryOperator tileIds,
                                                boolean lighting, boolean streaming) throws IOException {
        HdSceneRenderer scene = new HdSceneRenderer(renderer, tilesetAssets, images);

        try {
            scene.setLightingEnabled(lighting);
            scene.setLightingDebugView(Math.max(this.lightingDebugView, 0));
            scene.setStreaming(streaming);

            scene.startPreload(tileIds);
        } catch (RuntimeException exception) {
            scene.close();

            throw exception;
        }

        this.hdScene = scene;

        return scene;
    }

    /**
     * Returns the open HD scene backend with the frame's graphics settings and scene time applied.
     *
     * @param smoothTurning      whether units turn smoothly
     * @param environmentEffects whether the environment effects are drawn
     * @param sceneTime          the scene time of the client's frame in milliseconds, which the terrain effect animates by
     * @return the HD scene backend
     * @throws IllegalStateException if no HD scene backend is open
     */
    public @NotNull HdSceneRenderer prepareHdScene(boolean smoothTurning, boolean environmentEffects, long sceneTime) {
        HdSceneRenderer scene = this.hdScene;

        if (scene == null) {
            throw Exceptions.newIllegalStateException("No HD scene is open.");
        }

        scene.setSmoothTurning(smoothTurning);
        scene.setEnvironmentEffects(environmentEffects);
        scene.setSceneTime(sceneTime);

        return scene;
    }

    /**
     * Closes the HD scene backend, if one is open.
     */
    public void closeHdScene() {
        if (this.hdScene != null) {
            this.hdScene.close();
            this.hdScene = null;
        }
    }

    /**
     * Closes the SD scene backend, if one is open.
     */
    public void closeClassicScene() {
        if (this.classicScene != null) {
            this.classicScene.close();
            this.classicScene = null;
        }
    }
}
