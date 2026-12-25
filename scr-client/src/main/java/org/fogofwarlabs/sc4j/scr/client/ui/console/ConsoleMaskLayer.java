package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Draws console dialogs through the mask of a console placement: the dialogs are drawn into a transparent texture of the drawing coordinates' size,
 * which is then drawn over the resumed target in the runs of the mask's shown pixels only, in the classic screen centered in the interface width.
 */
final class ConsoleMaskLayer {
    /**
     * The values of one run: its classic screen row, its first column and the column after it.
     */
    private static final int RUN_VALUES = 3;
    private static final int RUN_START = 1;
    private static final int RUN_END = 2;

    /**
     * The packed colour that draws a texture unchanged.
     */
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    private @Nullable RenderTarget target;
    private @Nullable Texture texture;
    private int width;
    private int height;

    private @Nullable ScrConsolePlacement runsPlacement;
    private long runsChange;
    private int @NotNull [] runs;
    private int runCount;

    /**
     * Creates a {@link ConsoleMaskLayer} instance without a texture.
     */
    ConsoleMaskLayer() {
        this.target  = null;
        this.texture = null;
        this.width   = 0;
        this.height  = 0;

        this.runsPlacement = null;
        this.runsChange    = -1;
        this.runs          = new int[0];
        this.runCount      = 0;
    }

    /**
     * Ends the renderer's drawing and begins drawing into the cleared layer texture, in the same drawing coordinates.
     *
     * @param renderer the interface renderer, drawing
     */
    void begin(@NotNull InterfaceRenderer renderer) {
        int coordinateWidth = renderer.getWidth();
        int coordinateHeight = renderer.getHeight();

        renderer.end();

        RenderTarget layer = this.target;

        if (layer == null || coordinateWidth != this.width || coordinateHeight != this.height) {
            this.release();
            layer = this.allocate(renderer.getDevice(), coordinateWidth, coordinateHeight);
        }

        RenderPass clear = renderer.getDevice().beginPass(layer);

        clear.clear(0, 0, 0, 0, 0);
        clear.end();

        renderer.begin(layer, this.width, this.height);
    }

    /**
     * Ends the drawing into the layer, resumes the target and draws the layer over it where the placement's mask shows the console.
     *
     * @param renderer  the interface renderer, drawing into the layer
     * @param resume    begins the drawing into the target again, its clip included
     * @param console   the console layout of the drawn dialogs
     * @param placement the masked placement
     */
    void end(@NotNull InterfaceRenderer renderer, @NotNull Runnable resume, @NotNull ConsoleLayout console, @NotNull ScrConsolePlacement placement) {
        Texture layer = this.texture;

        renderer.end();
        resume.run();

        if (layer == null) {
            return;
        }

        this.updateRuns(placement);

        // The layer holds premultiplied colour.
        renderer.setBlendMode(BlendMode.PREMULTIPLIED);

        int center = InterfaceTransform.getCenteredDialogLeft(console.getInterfaceWidth());

        for (int index = 0; index < this.runCount; index++) {
            int row = this.runs[index * RUN_VALUES];
            float left = console.toScreenX(center + this.runs[index * RUN_VALUES + RUN_START]);
            float right = console.toScreenX(center + this.runs[index * RUN_VALUES + RUN_END]);
            float top = console.toScreenY(row);
            float bottom = console.toScreenY(row + 1);

            // The layer's rows run from the bottom of the texture.
            renderer.drawTexture(layer, left, top, right - left, bottom - top,
                                 left / this.width, 1 - top / this.height, right / this.width, 1 - bottom / this.height,
                                 OPAQUE_WHITE);
        }

        renderer.end();
        resume.run();
    }

    private @NotNull RenderTarget allocate(@NotNull GraphicsDevice device, int layerWidth, int layerHeight) {
        Texture layer = device.createTexture(layerWidth, layerHeight, TextureFormat.RGBA8, TextureSampling.NEAREST);
        RenderTarget layerTarget = device.createRenderTarget();

        layerTarget.setColorTarget(0, layer);

        this.texture = layer;
        this.target  = layerTarget;
        this.width   = layerWidth;
        this.height  = layerHeight;

        return layerTarget;
    }

    /**
     * Collects the runs of shown pixels of the placement's mask. The runs are kept while the placement and its change count stay the same.
     *
     * @param placement the masked placement
     */
    private void updateRuns(@NotNull ScrConsolePlacement placement) {
        if (this.runsPlacement == placement && this.runsChange == placement.getChangeCount()) {
            return;
        }

        this.runCount = 0;

        for (int row = 0; row < placement.getHeight(); row++) {
            int column = 0;

            while (column < placement.getWidth()) {
                if (!placement.isShown(column, row)) {
                    column++;
                    continue;
                }

                int start = column;

                while (column < placement.getWidth() && placement.isShown(column, row)) {
                    column++;
                }

                if ((this.runCount + 1) * RUN_VALUES > this.runs.length) {
                    this.runs = Arrays.copyOf(this.runs, Math.max(RUN_VALUES * placement.getHeight(), this.runs.length * 2));
                }

                this.runs[this.runCount * RUN_VALUES]             = row;
                this.runs[this.runCount * RUN_VALUES + RUN_START] = start;
                this.runs[this.runCount * RUN_VALUES + RUN_END]   = column;
                this.runCount++;
            }
        }

        this.runsPlacement = placement;
        this.runsChange    = placement.getChangeCount();
    }

    /**
     * Closes the layer texture and its render target.
     */
    void release() {
        if (this.target != null) {
            this.target.close();
        }

        if (this.texture != null) {
            this.texture.close();
        }

        this.target  = null;
        this.texture = null;
        this.width   = 0;
        this.height  = 0;
    }
}
