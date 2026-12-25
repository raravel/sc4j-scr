package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The graphics choices of {@code /graphics}, {@code --renderer} and the option {@code graphics.renderer}. The option keeps the user's choice of
 * SD or HD graphics, which F5 and the options popup toggle; HD graphics of the option show the quality the graphics device takes
 * ({@link #selectHdQuality}), and a kept {@code hd2} reads as HD. {@code /graphics} and {@code --renderer} name an exact quality. HD is the
 * default.
 */
public enum GraphicsChoice {
    /**
     * The SD graphics.
     */
    SD(null, "the SD graphics"),
    /**
     * The HD2 graphics: the HD graphics at half resolution.
     */
    HD2(HdRenderAssets.Quality.HD2, "the remastered graphics at half resolution"),
    /**
     * The HD graphics at full resolution.
     */
    HD(HdRenderAssets.Quality.HD, "the remastered graphics at full resolution");

    /**
     * The least video memory a graphics device reports to take the full resolution HD quality: 1500 MiB.
     */
    public static final long HD_VIDEO_MEMORY = 1500L << HdImageSet.MEBIBYTE_SHIFT;

    /**
     * Selects the HD quality of a graphics device: {@link HdRenderAssets.Quality#HD} with at least {@link #HD_VIDEO_MEMORY} of reported video
     * memory, {@link HdRenderAssets.Quality#HD2} with less and when the device reports none.
     *
     * @param videoMemory the video memory the device reports in bytes, {@code 0} if it reports none
     * @return the HD quality the device takes
     */
    public static HdRenderAssets.@NotNull Quality selectHdQuality(long videoMemory) {
        return videoMemory >= HD_VIDEO_MEMORY ? HdRenderAssets.Quality.HD : HdRenderAssets.Quality.HD2;
    }


    private final HdRenderAssets.@Nullable Quality quality;
    private final @NotNull String description;

    /**
     * Creates a {@link GraphicsChoice} instance.
     *
     * @param quality     the asset quality, or {@code null} for the SD graphics
     * @param description the displayed choice description
     */
    GraphicsChoice(HdRenderAssets.@Nullable Quality quality, @NotNull String description) {
        this.quality     = quality;
        this.description = description;
    }

    /**
     * @return the HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getQuality() {
        return this.quality;
    }

    /**
     * @return the choice's name in commands, for example {@code hd2}
     */
    public @NotNull String getName() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return what the choice shows, for the command help
     */
    public @NotNull String getDescription() {
        return this.description;
    }
}
