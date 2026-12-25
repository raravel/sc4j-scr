package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The graphics a run starts with: the exact graphics {@code --renderer} names, or the SD or HD graphics of the options, whose HD quality
 * is the one the graphics device takes ({@link GraphicsChoice#selectHdQuality}).
 */
abstract class GraphicsRequest {
    /**
     * The exact graphics {@code --renderer} names, which keep their HD quality.
     */
    private static final class Exact extends GraphicsRequest {
        /**
         * Creates an {@link Exact} instance.
         *
         * @param choice the named graphics
         */
        private Exact(@NotNull GraphicsChoice choice) {
            super(choice);
        }

        /**
         * Resolves the HD scene asset quality of the request on a graphics device.
         *
         * @param videoMemory the video memory the graphics device reports in bytes, {@code 0} if it reports none
         * @return the HD quality, or {@code null} for the SD graphics
         */
        @Override
        HdRenderAssets.@Nullable Quality resolveQuality(long videoMemory) {
            return super.choice.getQuality();
        }
    }

    /**
     * The SD or HD graphics of the options; HD graphics show the quality the graphics device takes, and a kept {@code hd2} reads as HD.
     */
    private static final class Chosen extends GraphicsRequest {
        /**
         * Creates a {@link Chosen} instance.
         *
         * @param choice the graphics of the options
         */
        private Chosen(@NotNull GraphicsChoice choice) {
            super(choice);
        }

        /**
         * Resolves the HD scene asset quality of the request on a graphics device.
         *
         * @param videoMemory the video memory the graphics device reports in bytes, {@code 0} if it reports none
         * @return the HD quality, or {@code null} for the SD graphics
         */
        @Override
        HdRenderAssets.@Nullable Quality resolveQuality(long videoMemory) {
            return super.choice == GraphicsChoice.SD ? null : GraphicsChoice.selectHdQuality(videoMemory);
        }
    }

    /**
     * Creates a {@link GraphicsRequest} instance for the exact graphics {@code --renderer} names.
     *
     * @param choice the named graphics
     * @return the created {@link GraphicsRequest} instance
     */
    static @NotNull GraphicsRequest createExact(@NotNull GraphicsChoice choice) {
        return new Exact(choice);
    }

    /**
     * Creates a {@link GraphicsRequest} instance for the SD or HD graphics of the options.
     *
     * @param choice the graphics of the options
     * @return the created {@link GraphicsRequest} instance
     */
    static @NotNull GraphicsRequest createChosen(@NotNull GraphicsChoice choice) {
        return new Chosen(choice);
    }


    private final @NotNull GraphicsChoice choice;

    /**
     * Creates a {@link GraphicsRequest} instance.
     *
     * @param choice the requested graphics
     */
    private GraphicsRequest(@NotNull GraphicsChoice choice) {
        this.choice = choice;
    }

    /**
     * Resolves the HD scene asset quality of the request on a graphics device.
     *
     * @param videoMemory the video memory the graphics device reports in bytes, {@code 0} if it reports none
     * @return the HD quality, or {@code null} for the SD graphics
     */
    abstract HdRenderAssets.@Nullable Quality resolveQuality(long videoMemory);
}
