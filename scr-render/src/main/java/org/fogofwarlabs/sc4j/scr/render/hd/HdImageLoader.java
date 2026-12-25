package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.CompressedTexture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TextureSheet;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Reads and prepares HD image textures on a limited view of the background lane for upload on the render thread: the view leaves one thread of
 * the lane to the other background work, so that work never waits behind a whole HD load.
 * <p>
 * Preparing an image reads its {@code .anim} from CASC, parses it and copies the level-{@code 0} data of the diffuse, team-color and (for the lit
 * path) emissive, normal, specular and AO/depth layers into native buffers in their upload format (compressed blocks when the driver supports S3TC,
 * decoded RGBA otherwise). The upload stays on the render thread. Results are keyed by image and lighting path.
 */
final class HdImageLoader {
    /**
     * The emissive, normal, specular and AO/depth layer names of the lit path.
     */
    static final @NotNull String @NotNull [] LIGHTING_LAYERS = {"emissive", "normal", "specular", "ao_depth"};
    /**
     * The positions of the normal, specular and AO/depth layers in {@link #LIGHTING_LAYERS}.
     */
    static final int LIGHTING_NORMAL = 1;
    static final int LIGHTING_SPECULAR = 2;
    static final int LIGHTING_AO_DEPTH = 3;

    /**
     * The sprite layer: the diffuse layer, or in the lit path the bright layer where the anim has one.
     */
    static final int SPRITE_LAYER = 0;
    /**
     * The team color layer.
     */
    static final int TEAM_COLOR_LAYER = 1;
    /**
     * The first lit-path layer, followed by the other {@link #LIGHTING_LAYERS}.
     */
    static final int FIRST_LIGHTING_LAYER = 2;
    /**
     * The lit-path layer that holds the diffuse layer for frames without lighting data when the sprite layer is the bright layer; absent when every
     * frame has lighting data.
     */
    static final int UNLIT_LAYER = FIRST_LIGHTING_LAYER + LIGHTING_LAYERS.length;

    /**
     * The anim frame flag of frames without lighting data.
     */
    static final int FRAME_UNLIT = 8;

    /**
     * The layers of the forward path: the sprite and team color layers.
     */
    private static final int FORWARD_LAYER_COUNT = 2;
    /**
     * The anim layer names of the diffuse, bright and team color layers.
     */
    private static final @NotNull String DIFFUSE_LAYER_NAME = "diffuse";
    private static final @NotNull String BRIGHT_LAYER_NAME = "bright";
    private static final @NotNull String TEAM_COLOR_LAYER_NAME = "teamcolor";

    /**
     * The name of the loader's view of the background lane.
     */
    private static final @NotNull String LANE_NAME = "hd-images";
    /**
     * The threads of the background lane that the loader leaves to the other background work.
     */
    private static final int RESERVED_THREADS = 1;
    /**
     * The fewest tasks the loader runs at a time, unless the background lane runs fewer.
     */
    private static final int MINIMUM_WORKERS = 2;

    /**
     * The native upload buffers a load sequence keeps prepared ahead of the uploads before it waits for them.
     */
    private static final long SEQUENCE_PREPARED_BYTES = 512L << HdImageSet.MEBIBYTE_SHIFT;
    /**
     * The override sheets whose preparations are kept until they are taken; past it, the one requested first is dropped.
     */
    private static final int MAXIMUM_PENDING_SHEETS = 16;

    /**
     * One prepared image: the texture sheet and the native upload buffers of its layers.
     */
    static final class Prepared {
        private final @Nullable TextureSheet sheet;

        private final @Nullable ByteBuffer @NotNull [] data;
        private final @Nullable TextureFormat @NotNull [] formats;
        private final int @NotNull [] widths;
        private final int @NotNull [] heights;

        private final float textureWidth;
        private final float textureHeight;
        private final long byteSize;
        private final boolean bright;

        /**
         * Whether the buffers count toward the load sequence's prepared bytes until they are taken.
         */
        private boolean sequenced;

        private Prepared(@Nullable TextureSheet sheet,
                         @Nullable ByteBuffer @NotNull [] data, @Nullable TextureFormat @NotNull [] formats,
                         int @NotNull [] widths, int @NotNull [] heights,
                         float textureWidth, float textureHeight,
                         long byteSize,
                         boolean bright) {
            this.sheet = sheet;

            this.data    = data;
            this.formats = formats;
            this.widths  = widths;
            this.heights = heights;

            this.textureWidth  = textureWidth;
            this.textureHeight = textureHeight;
            this.byteSize      = byteSize;
            this.bright        = bright;

            this.sequenced = false;
        }

        /**
         * @return the texture sheet, or {@code null} when the image has no HD anim
         */
        @Nullable TextureSheet getSheet() {
            return this.sheet;
        }

        /**
         * @return {@code true} if layer {@code 0} is the anim's bright layer instead of the diffuse layer, {@code false} otherwise
         */
        boolean isBright() {
            return this.bright;
        }

        /**
         * @return the layer count: the sprite layer, team color, then in the lit path the lighting layers and {@link #UNLIT_LAYER}; {@code 0} without an HD anim
         */
        int getLayerCount() {
            return this.data.length;
        }

        /**
         * @param layer the layer index
         * @return the native level-{@code 0} data, or {@code null} when the layer is absent
         */
        @Nullable ByteBuffer getData(int layer) {
            return this.data[layer];
        }

        /**
         * @param layer the layer index
         * @return the texture format, or {@code null} when the layer is absent
         */
        @Nullable TextureFormat getFormat(int layer) {
            return this.formats[layer];
        }

        /**
         * @param layer the layer index
         * @return the texture width in texels
         */
        int getWidth(int layer) {
            return this.widths[layer];
        }

        /**
         * @param layer the layer index
         * @return the texture height in texels
         */
        int getHeight(int layer) {
            return this.heights[layer];
        }

        /**
         * @return the diffuse texture width in scale-{@code 4} frame units
         */
        float getTextureWidth() {
            return this.textureWidth;
        }

        /**
         * @return the diffuse texture height in scale-{@code 4} frame units
         */
        float getTextureHeight() {
            return this.textureHeight;
        }

        /**
         * @return the texture memory the uploaded layers use
         */
        long getByteSize() {
            return this.byteSize;
        }

        /**
         * Frees the native buffers.
         */
        void free() {
            for (int layer = 0; layer < this.data.length; layer++) {
                if (this.data[layer] != null) {
                    MemoryUtil.memFree(this.data[layer]);
                    this.data[layer] = null;
                }
            }
        }
    }

    /**
     * Returns the texture format a texture is uploaded in.
     *
     * @param texture            the texture
     * @param compressedTextures whether S3TC blocks can be uploaded compressed
     * @return the compressed format of the texture's blocks, or {@link TextureFormat#RGBA8} for decoded pixels
     */
    static @NotNull TextureFormat getInternalFormat(@NotNull DdsFile texture, boolean compressedTextures) {
        if (!compressedTextures) {
            return TextureFormat.RGBA8;
        }

        return switch (texture.getFormat()) {
            case DXT1 -> TextureFormat.BC1;
            case DXT3 -> TextureFormat.BC2;
            case DXT5 -> TextureFormat.BC3;
            default -> TextureFormat.RGBA8;
        };
    }

    /**
     * Returns the texture format a texture sheet layer is uploaded in.
     *
     * @param texture            the layer
     * @param compressedTextures whether S3TC blocks can be uploaded compressed
     * @return the compressed format of the layer's blocks, or {@link TextureFormat#RGBA8} for decoded pixels
     */
    static @NotNull TextureFormat getInternalFormat(@NotNull CompressedTexture texture, boolean compressedTextures) {
        if (!compressedTextures) {
            return TextureFormat.RGBA8;
        }

        return switch (texture.getFormat()) {
            case BC1 -> TextureFormat.BC1;
            case BC2 -> TextureFormat.BC2;
            case BC3 -> TextureFormat.BC3;
            case BC7 -> TextureFormat.RGBA8;
        };
    }

    /**
     * Decodes level {@code 0} of a layer to RGBA bytes, for drivers that cannot upload S3TC blocks.
     *
     * @param texture the layer
     * @return the row-major RGBA bytes
     * @throws IOException if the layer's compression cannot be decoded
     */
    private static byte @NotNull [] decodeRgba(@NotNull CompressedTexture texture) throws IOException {
        DdsFile.Format format = AnimTextureUtils.toDdsFormat(texture.getFormat());

        if (format == null) {
            throw Exceptions.newIOException("The {0} layer cannot be decoded.", texture.getFormat());
        }

        ByteBuffer blocks = ByteBuffer.allocate(texture.getLevelSize(0));

        texture.copyLevel(0, blocks);

        return DdsFile.decodeBlocks(format, texture.getWidth(), texture.getHeight(), blocks.array(), 0);
    }

    private static int getRequestKey(int image, boolean lighting) {
        return image << 1 | (lighting ? 1 : 0);
    }

    private static boolean hasUnlitFrame(@NotNull TextureSheet sheet) {
        for (int frame = 0; frame < sheet.getFrameCount(); frame++) {
            if ((sheet.getFrame(frame).getFlags() & FRAME_UNLIT) != 0) {
                return true;
            }
        }

        return false;
    }

    /**
     * Cancels a preparation, or frees its buffers if it has finished.
     *
     * @param future the preparation
     */
    private static void discard(@NotNull Future<Prepared> future) {
        if (!future.cancel(false) && future.isDone()) {
            try {
                future.get().free();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | CancellationException ignored) {
                // A failed preparation holds no buffers.
            }
        }
    }


    private final @NotNull HdAnimations animations;
    private final boolean compressedTextures;

    /**
     * The most preparations that run at a time, and the view of the background lane that runs them.
     */
    private final int workerCount;
    private final @NotNull WorkLane lane;

    private final @NotNull Map<Integer, Future<Prepared>> pending;
    private final @NotNull Map<Integer, HdFrameGeometry> geometries;
    /**
     * The preparations of override sheets by sheet instance, in the order they were requested; guarded by itself.
     */
    private final @NotNull Map<TextureSheet, Future<Prepared>> pendingSheets;
    private volatile int generation;

    /**
     * The images a load prepares in order ({@link #startSequence}), or {@code null}; guarded by {@code this}.
     */
    private int @Nullable [] sequence;
    private boolean sequenceLighting;
    private int sequenceNext;
    private int sequenceRunning;
    private long sequencePreparedBytes;

    /**
     * Creates an {@link HdImageLoader} instance that prepares on a view of a background lane, which runs at most one task fewer than the lane
     * and at least two tasks, or as many as the lane if it runs fewer.
     *
     * @param animations         the HD anims read
     * @param compressedTextures whether layers are kept in their S3TC blocks
     * @param background         the background lane of the loader's scope
     */
    HdImageLoader(@NotNull HdAnimations animations, boolean compressedTextures, @NotNull WorkLane background) {
        this.animations         = animations;
        this.compressedTextures = compressedTextures;

        int parallelism = background.getParallelism();

        this.workerCount = Math.min(parallelism, Math.max(MINIMUM_WORKERS, parallelism - RESERVED_THREADS));
        this.lane        = background.createLimited(LANE_NAME, this.workerCount);

        this.pending       = new ConcurrentHashMap<>();
        this.geometries    = new ConcurrentHashMap<>();
        this.pendingSheets = new LinkedHashMap<>();
        this.generation    = 0;

        this.sequence              = null;
        this.sequenceLighting      = false;
        this.sequenceNext          = 0;
        this.sequenceRunning       = 0;
        this.sequencePreparedBytes = 0L;
    }

    /**
     * @param image the image ID
     * @return the frame placement of an image that has been read (prepared), or {@code null} before
     */
    @Nullable HdFrameGeometry getGeometry(int image) {
        return this.geometries.get(image);
    }


    /**
     * Queues an image for preparation unless it is already queued or prepared.
     *
     * @param image    the image ID
     * @param lighting whether the lighting layers are prepared
     */
    void request(int image, boolean lighting) {
        this.request(image, lighting, false);
    }

    private @NotNull Future<Prepared> request(int image, boolean lighting, boolean sequenced) {
        int requested = this.generation;

        return this.pending.computeIfAbsent(getRequestKey(image, lighting), unused -> this.lane.submit(LANE_NAME, () -> {
            Prepared prepared = null;

            try {
                prepared = this.prepare(image, lighting);

                if (requested != this.generation) {
                    // A preparation dropped by clear() is never taken.
                    prepared.free();
                }

                return prepared;
            } finally {
                if (sequenced) {
                    this.finishSequenced(requested, prepared);
                }
            }
        }));
    }

    /**
     * Starts preparing images in order on the loader's lane, independent of the render thread. The lane keeps up to
     * {@link #SEQUENCE_PREPARED_BYTES} of buffers prepared ahead of the images taken. Replaces a previous sequence.
     *
     * @param images   the images in the order they will be taken
     * @param lighting whether the lighting layers are prepared
     */
    synchronized void startSequence(int @NotNull [] images, boolean lighting) {
        this.sequence         = images;
        this.sequenceLighting = lighting;
        this.sequenceNext     = 0;

        this.fillSequence();
    }

    private synchronized void finishSequenced(int requested, @Nullable Prepared prepared) {
        if (requested != this.generation) {
            return;
        }

        this.sequenceRunning--;

        if (prepared != null) {
            prepared.sequenced = true;
            this.sequencePreparedBytes += prepared.byteSize;
        }

        this.fillSequence();
    }

    private synchronized void takeSequenced(@NotNull Prepared prepared) {
        if (!prepared.sequenced) {
            return;
        }

        prepared.sequenced = false;
        this.sequencePreparedBytes -= prepared.byteSize;

        this.fillSequence();
    }

    private void fillSequence() {
        int[] images = this.sequence;

        if (images == null) {
            return;
        }

        while (this.sequenceNext < images.length && this.sequenceRunning < this.workerCount && this.sequencePreparedBytes < SEQUENCE_PREPARED_BYTES) {
            int image = images[this.sequenceNext++];

            if (this.pending.containsKey(getRequestKey(image, this.sequenceLighting))) {
                continue;
            }

            this.sequenceRunning++;
            this.request(image, this.sequenceLighting, true);
        }
    }

    /**
     * Returns a prepared image if its preparation has finished, without waiting.
     *
     * @param image    the image ID
     * @param lighting whether the lighting layers are needed
     * @return the prepared image, or {@code null} while it is still being prepared (it is queued if it was not)
     * @throws IOException if the preparation failed
     */
    @Nullable Prepared poll(int image, boolean lighting) throws IOException {
        Future<Prepared> future = this.pending.get(getRequestKey(image, lighting));

        if (future == null) {
            this.request(image, lighting);

            return null;
        }

        if (!future.isDone()) {
            return null;
        }

        return this.take(image, lighting, future);
    }

    /**
     * Returns a prepared image, waiting for its preparation.
     *
     * @param image    the image ID
     * @param lighting whether the lighting layers are needed
     * @return the prepared image
     * @throws IOException if the preparation failed
     */
    @NotNull Prepared await(int image, boolean lighting) throws IOException {
        return this.take(image, lighting, this.request(image, lighting, false));
    }

    /**
     * Returns a prepared override sheet if its preparation has finished, without waiting; the first call queues it. Past
     * {@value #MAXIMUM_PENDING_SHEETS} sheets queued or prepared and not taken, the one requested first is dropped and its buffers freed.
     *
     * @param sheet    the texture sheet of an override anim
     * @param lighting whether the lighting layers are prepared
     * @return the prepared sheet, or {@code null} while it is still being prepared
     * @throws IOException if the preparation failed
     */
    @Nullable Prepared pollSheet(@NotNull TextureSheet sheet, boolean lighting) throws IOException {
        Future<Prepared> future;

        synchronized (this.pendingSheets) {
            future = this.pendingSheets.get(sheet);

            if (future == null) {
                int requested = this.generation;

                this.pendingSheets.put(sheet, this.lane.submit(LANE_NAME, () -> {
                    Prepared prepared = this.prepare(sheet, lighting);

                    if (requested != this.generation) {
                        prepared.free();
                    }

                    return prepared;
                }));

                if (this.pendingSheets.size() > MAXIMUM_PENDING_SHEETS) {
                    Iterator<Future<Prepared>> eldest = this.pendingSheets.values().iterator();

                    discard(eldest.next());
                    eldest.remove();
                }

                return null;
            }

            if (!future.isDone()) {
                return null;
            }

            this.pendingSheets.remove(sheet);
        }

        return this.take(-1, lighting, future);
    }

    private @NotNull Prepared take(int image, boolean lighting, @NotNull Future<Prepared> future) throws IOException {
        if (image >= 0) {
            this.pending.remove(getRequestKey(image, lighting));
        }

        try {
            Prepared prepared = future.get();

            this.takeSequenced(prepared);

            return prepared;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw Exceptions.newIOException(exception, "Interrupted while preparing HD image {0}", image);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();

            if (cause instanceof IOException ioException) {
                throw ioException;
            }

            throw Exceptions.newIOException(cause, "Cannot prepare HD image {0}: {1}", image, cause);
        }
    }

    private @NotNull Prepared prepare(int image, boolean lighting) throws IOException {
        TextureSheet sheet = this.animations.loadTextureSheet(image);

        if (sheet == null) {
            return new Prepared(null, new ByteBuffer[0], new TextureFormat[0], new int[0], new int[0], 0, 0, 0, false);
        }

        this.geometries.putIfAbsent(image, HdFrameGeometry.of(sheet));

        return this.prepare(sheet, lighting);
    }

    /**
     * Prepares the layers of a texture sheet: the sprite layer (diffuse, or bright in the lit path where the sheet has one), team color and, for
     * the lit path, the lighting layers and the diffuse layer of frames without lighting data, each level {@code 0} in its upload format.
     *
     * @param sheet    the texture sheet
     * @param lighting whether the lighting layers are prepared
     * @return the prepared sheet
     * @throws IOException if the sheet has no diffuse layer or a layer cannot be decoded
     */
    private @NotNull Prepared prepare(@NotNull TextureSheet sheet, boolean lighting) throws IOException {
        CompressedTexture diffuse = sheet.findLayer(DIFFUSE_LAYER_NAME);

        if (diffuse == null) {
            throw Exceptions.newIOException("The HD texture sheet has no diffuse layer.");
        }

        CompressedTexture[] layers = new CompressedTexture[lighting ? UNLIT_LAYER + 1 : FORWARD_LAYER_COUNT];

        layers[SPRITE_LAYER] = diffuse;

        // Lit sprites use the bright layer when it exists.
        CompressedTexture bright = lighting ? sheet.findLayer(BRIGHT_LAYER_NAME) : null;

        if (bright != null) {
            layers[SPRITE_LAYER] = bright;
        }

        layers[TEAM_COLOR_LAYER] = sheet.findLayer(TEAM_COLOR_LAYER_NAME);

        for (int layer = FIRST_LIGHTING_LAYER; layer < FIRST_LIGHTING_LAYER + (lighting ? LIGHTING_LAYERS.length : 0); layer++) {
            layers[layer] = sheet.findLayer(LIGHTING_LAYERS[layer - FIRST_LIGHTING_LAYER]);
        }

        // The lit pass draws a frame without lighting data from the diffuse layer.
        if (bright != null && (layers[FIRST_LIGHTING_LAYER + LIGHTING_NORMAL] == null || layers[FIRST_LIGHTING_LAYER + LIGHTING_SPECULAR] == null ||
                               layers[FIRST_LIGHTING_LAYER + LIGHTING_AO_DEPTH] == null || hasUnlitFrame(sheet))) {
            layers[UNLIT_LAYER] = diffuse;
        }

        ByteBuffer[] data = new ByteBuffer[layers.length];
        TextureFormat[] formats = new TextureFormat[layers.length];
        int[] widths = new int[layers.length];
        int[] heights = new int[layers.length];
        long byteSize = 0;

        try {
            for (int layer = 0; layer < layers.length; layer++) {
                CompressedTexture texture = layers[layer];

                if (texture == null) {
                    continue;
                }

                formats[layer] = getInternalFormat(texture, this.compressedTextures);
                widths[layer]  = texture.getWidth();
                heights[layer] = texture.getHeight();

                if (formats[layer] != TextureFormat.RGBA8) {
                    data[layer] = MemoryUtil.memAlloc(texture.getLevelSize(0));
                    texture.copyLevel(0, data[layer]);
                } else {
                    byte[] pixels = decodeRgba(texture);

                    data[layer] = MemoryUtil.memAlloc(pixels.length);
                    data[layer].put(pixels);
                }

                data[layer].flip();
                byteSize += data[layer].remaining();
            }
        } catch (RuntimeException exception) {
            for (ByteBuffer buffer : data) {
                if (buffer != null) {
                    MemoryUtil.memFree(buffer);
                }
            }

            throw exception;
        }

        // Frame rectangles are in scale-4 pixels; HD2 textures hold them at half size.
        float unitsPerTexel = sheet.getUnitsPerTexel();

        return new Prepared(sheet,
                            data, formats, widths, heights,
                            diffuse.getWidth() * unitsPerTexel, diffuse.getHeight() * unitsPerTexel,
                            byteSize,
                            bright != null);
    }

    /**
     * Drops all queued and finished preparations and frees their buffers; a running preparation frees its own buffers when it ends.
     */
    void clear() {
        synchronized (this) {
            this.generation++;
            this.sequence              = null;
            this.sequenceRunning       = 0;
            this.sequencePreparedBytes = 0;
        }

        for (Future<Prepared> future : this.pending.values()) {
            discard(future);
        }

        this.pending.clear();

        synchronized (this.pendingSheets) {
            for (Future<Prepared> future : this.pendingSheets.values()) {
                discard(future);
            }

            this.pendingSheets.clear();
        }
    }
}
