package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Loads the render assets and maps of an installation for the renderer tests, with the content definition of the installed data: the
 * content the games of the installation use, built once.
 */
public final class RenderInstallationTestUtils {
    private static @Nullable ContentDefinition content;

    /**
     * Returns the content definition of the installed data, built from the tables of a storage on the first call.
     *
     * @param storage the open storage of the installation, which stays open
     * @return the content definition
     * @throws IOException if a table cannot be read
     */
    public static synchronized @NotNull ContentDefinition getContent(@NotNull CascStorage storage) throws IOException {
        ContentDefinition loaded = content;

        if (loaded == null) {
            loaded  = GameData.load(storage).getGameDefinition().getContentDefinition();
            content = loaded;
        }

        return loaded;
    }

    /**
     * Loads the SD render assets of a tileset from a storage.
     *
     * @param storage the open storage of the installation, which stays open
     * @param tileset the tileset index
     * @return the loaded {@link RenderAssets} instance
     * @throws IOException if a file cannot be read
     */
    public static @NotNull RenderAssets loadAssets(@NotNull CascStorage storage, int tileset) throws IOException {
        return RenderAssets.load(ScrResourceProvider.borrow(storage), getContent(storage), tileset);
    }

    /**
     * Loads the HD render assets of a tileset and quality from a storage.
     *
     * @param storage the open storage of the installation, which stays open
     * @param tileset the tileset index
     * @param quality the asset quality
     * @return the loaded {@link HdRenderAssets} instance
     * @throws IOException if a file cannot be read
     */
    public static @NotNull HdRenderAssets loadHdAssets(@NotNull CascStorage storage, int tileset, HdRenderAssets.@NotNull Quality quality) throws IOException {
        return HdRenderAssets.load(ScrResourceProvider.borrow(storage), getContent(storage), tileset, quality);
    }

    /**
     * Loads a map into a world renderer from a storage.
     *
     * @param renderer the world renderer
     * @param storage  the open storage of the installation, which stays open
     * @param tileset  the tileset index
     * @param width    the map width in tiles
     * @param height   the map height in tiles
     * @param tileIds  the tile IDs, row by row
     * @throws IOException if a file cannot be read
     */
    public static void loadMap(@NotNull WorldRenderer renderer, @NotNull CascStorage storage,
                               int tileset, int width, int height, int @NotNull [] tileIds) throws IOException {
        renderer.loadMap(ScrResourceProvider.borrow(storage), getContent(storage), tileset, width, height, tileIds);
    }

    private RenderInstallationTestUtils() {
    }
}
