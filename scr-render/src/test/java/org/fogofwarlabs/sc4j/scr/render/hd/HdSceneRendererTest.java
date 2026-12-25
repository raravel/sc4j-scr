package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.render.HiddenContextScenario;
import org.fogofwarlabs.sc4j.scr.render.RenderInstallationTestUtils;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests that {@link HdSceneRenderer} places SD-scaled frames by their GRP offset, rejects selection circle draws of sprite images and missing
 * frames, makes every image resident by a preload, refuses every draw once closed, and keeps the team colour mask of lit frames without
 * lighting data.
 */
@RequiresInstallation
final class HdSceneRendererTest {
    /**
     * The system property that enables the GPU checks and the message of a skipped check.
     */
    private static final @NotNull String RENDER_SMOKE_PROPERTY = "sc4j.render.smoke";
    private static final @NotNull String RENDER_SMOKE_MESSAGE = "Pass -Psc4j.render.smoke=true to run the GPU check.";
    /**
     * The width and height of the hidden window in pixels, and the width and height of the map in tiles.
     */
    private static final int SIZE = 128;
    private static final int MAP_TILES = 4;
    /**
     * Two screen pixels per map pixel.
     */
    private static final int SCREEN_SCALE = 2;
    /**
     * The frame units per map pixel of an HD anim.
     */
    private static final int HD_FRAME_SCALE = 4;
    /**
     * The Jungle tileset and a tile ID of it (CV5 group {@code 2}, megatile {@code 0}).
     */
    private static final int JUNGLE_TILESET = 4;
    private static final int TILE = 0x20;

    /**
     * The number of SD frames that the checked count of the SD frame placement must exceed.
     */
    private static final int MINIMUM_CHECKED_FRAMES = 500;
    /**
     * Images: the Zealot and its shadow.
     */
    private static final int ZEALOT = 151;
    private static final int ZEALOT_SHADOW = 152;
    /**
     * The world position of the drawn sprites and a frame index past the Zealot frames.
     */
    private static final int SPRITE_X = 32;
    private static final int SPRITE_Y = 32;
    private static final int MISSING_FRAME = 100000;

    /**
     * The images whose HD frames have a team colour mask but no lighting data: the Archon Swirl, the Dark Archon Being and the Dark Archon Swirl.
     */
    private static final int @NotNull [] UNLIT_TEAM_COLOR_IMAGES = {136, 926, 927};
    /**
     * The HD2 anim path of an image and the anim layer names of the sprite and team colour textures.
     */
    private static final @NotNull String HD2_ANIMATION_PATH = "HD2/anim/main_%03d.anim";
    private static final @NotNull String DIFFUSE_LAYER = "diffuse";
    private static final @NotNull String TEAM_COLOR_LAYER = "teamcolor";
    /**
     * The texture units of the sprite and team colour textures of an image draw.
     */
    private static final int SPRITE_UNIT = 0;
    private static final int TEAM_COLOR_UNIT = 1;

    /**
     * The preload step limit, the upload time budget of one step and the minimum resident texture size in megabytes.
     */
    private static final int MAXIMUM_PRELOAD_STEPS = 10_000;
    private static final long PRELOAD_BUDGET_NANOSECONDS = 20_000_000L;
    private static final long MINIMUM_RESIDENT_MEGABYTES = 200L;
    private static final int MEGABYTE_SHIFT = 20;

    private interface Scene {
        void draw(@NotNull HdSceneRenderer scene) throws IOException;
    }

    /**
     * Records the sizes of the sprite and team colour textures bound at each draw; everything else is the wrapped device's.
     */
    private static final class TextureBindingDevice implements GraphicsDevice {
        private final @NotNull GraphicsDevice device;

        private final @NotNull List<int[]> draws;

        private TextureBindingDevice(@NotNull GraphicsDevice device) {
            this.device = device;

            this.draws = new ArrayList<>();
        }

        /**
         * @return the limits of the device
         */
        @Override
        public @NotNull GraphicsCapabilities getCapabilities() {
            return this.device.getCapabilities();
        }

        /**
         * @return the target of the window, sized like the window's framebuffer
         */
        @Override
        public @NotNull RenderTarget getWindowTarget() {
            return this.device.getWindowTarget();
        }


        /**
         * Creates a {@link DeviceCanvas} instance that draws the device's textures into its targets.
         *
         * @return the created {@link DeviceCanvas} instance, closed by the caller
         * @throws IllegalStateException if the canvas's shaders cannot be created
         */
        @Override
        public @NotNull DeviceCanvas createCanvas() {
            return this.device.createCanvas();
        }

        /**
         * Creates a {@link Texture} instance with undefined texels.
         *
         * @param width    the width in texels
         * @param height   the height in texels
         * @param format   the texel format
         * @param sampling the sampling
         * @return the created {@link Texture} instance, closed by the caller
         * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull Texture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
            return this.device.createTexture(width, height, format, sampling);
        }

        /**
         * Creates a {@link TextureArray} instance with undefined texels.
         *
         * @param width      the width of a layer in texels
         * @param height     the height of a layer in texels
         * @param layerCount the number of layers
         * @param format     the texel format
         * @param sampling   the sampling
         * @return the created {@link TextureArray} instance, closed by the caller
         * @throws IllegalArgumentException if a dimension or the layer count is not positive, or the device does not take the format
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull TextureArray createTextureArray(int width, int height, int layerCount,
                                                        @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
            return this.device.createTextureArray(width, height, layerCount, format, sampling);
        }

        /**
         * Creates an empty {@link TextureBuffer} instance.
         *
         * @param format the uncompressed texel format
         * @return the created {@link TextureBuffer} instance, closed by the caller
         * @throws IllegalArgumentException if the format is compressed
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull TextureBuffer createTextureBuffer(@NotNull TextureFormat format) {
            return this.device.createTextureBuffer(format);
        }

        /**
         * Creates a {@link RenderTarget} instance without colour targets.
         *
         * @return the created {@link RenderTarget} instance, closed by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull RenderTarget createRenderTarget() {
            return this.device.createRenderTarget();
        }

        /**
         * Creates a {@link ShaderProgram} instance: compiles a vertex and a fragment stage and links them. A failing step leaves no GPU object
         * behind.
         *
         * @param name   the program name that the failure messages start with
         * @param source the sources of the stages, in a language of {@link GraphicsCapabilities#getShaderLanguages}
         * @return the created {@link ShaderProgram} instance, closed by the caller
         * @throws IllegalArgumentException if the device does not compile the language of the sources
         * @throws IllegalStateException    if a stage does not compile or the program does not link
         */
        @Override
        public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source) {
            return this.device.createShaderProgram(name, source);
        }

        /**
         * Creates a {@link VertexBuffer} instance without storage.
         *
         * @param layout the layout of the vertices
         * @param usage  how often the vertices change
         * @return the created {@link VertexBuffer} instance, closed by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
            return this.device.createVertexBuffer(layout, usage);
        }

        /**
         * Creates a {@link GpuTimestamps} instance.
         *
         * @param count the number of timestamp slots
         * @return the created {@link GpuTimestamps} instance, closed by the caller
         */
        @Override
        public @NotNull GpuTimestamps createTimestamps(int count) {
            return this.device.createTimestamps(count);
        }

        /**
         * Creates a {@link SharedGraphicsContext} instance for a loader thread.
         *
         * @return the created {@link SharedGraphicsContext} instance, closed by the caller, or {@code null} if the device has none to share
         */
        @Override
        public @Nullable SharedGraphicsContext createSharedContext() {
            return this.device.createSharedContext();
        }


        /**
         * Begins a pass of a renderer's own drawing into a target.
         *
         * @param target the target of this device
         * @return the pass, valid until its {@link RenderPass#end}
         * @throws IllegalArgumentException if the target belongs to another device
         * @throws IllegalStateException    if a pass or a canvas drawing runs
         */
        @Override
        public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
            return new TextureBindingPass(this.device.beginPass(target), this.draws);
        }

        /**
         * Submits the commands issued so far to the GPU without waiting for them.
         */
        @Override
        public void flush() {
            this.device.flush();
        }


        /**
         * Tells whether a recorded draw bound a sprite texture and a team colour texture of the given sizes.
         *
         * @param spriteWidth     the sprite texture width
         * @param spriteHeight    the sprite texture height
         * @param teamColorWidth  the team colour texture width
         * @param teamColorHeight the team colour texture height
         * @return {@code true} if a draw bound both textures, {@code false} otherwise
         */
        private boolean hasDraw(int spriteWidth, int spriteHeight, int teamColorWidth, int teamColorHeight) {
            int[] expected = {spriteWidth, spriteHeight, teamColorWidth, teamColorHeight};

            for (int[] draw : this.draws) {
                if (Arrays.equals(draw, expected)) {
                    return true;
                }
            }

            return false;
        }

        /**
         * Forgets the recorded draws.
         */
        private void clearDraws() {
            this.draws.clear();
        }
    }

    /**
     * Records the sizes of the sprite and team colour textures bound at each draw of a wrapped pass.
     */
    private static final class TextureBindingPass implements RenderPass {
        private final @NotNull RenderPass pass;
        private final @NotNull List<int[]> draws;

        private final @Nullable SampledTexture @NotNull [] textures;

        private TextureBindingPass(@NotNull RenderPass pass, @NotNull List<int[]> draws) {
            this.pass  = pass;
            this.draws = draws;

            this.textures = new SampledTexture[GraphicsDevice.MAXIMUM_TEXTURE_UNITS];
        }

        /**
         * @return the target the pass draws into
         */
        @Override
        public @NotNull RenderTarget getTarget() {
            return this.pass.getTarget();
        }

        /**
         * Sets the rectangle of the target that the drawing coordinates ({@code -1} to {@code 1}) map onto.
         *
         * @param x      the left pixel
         * @param y      the top pixel
         * @param width  the width in pixels
         * @param height the height in pixels
         */
        @Override
        public void setViewport(int x, int y, int width, int height) {
            this.pass.setViewport(x, y, width, height);
        }

        /**
         * Limits the following drawing and clears to a rectangle of the target.
         *
         * @param x      the left pixel
         * @param y      the top pixel
         * @param width  the width in pixels
         * @param height the height in pixels
         */
        @Override
        public void setScissor(int x, int y, int width, int height) {
            this.pass.setScissor(x, y, width, height);
        }

        /**
         * Lifts the limit of {@link #setScissor}.
         */
        @Override
        public void clearScissor() {
            this.pass.clearScissor();
        }

        /**
         * Sets how the following draws combine with the present colours.
         *
         * @param mode the blend mode
         */
        @Override
        public void setBlendMode(@NotNull BlendMode mode) {
            this.pass.setBlendMode(mode);
        }

        /**
         * Sets which channels of a colour target the following draws and clears write.
         *
         * @param colorTarget the colour target, {@code 0} for the window
         * @param mask        the written channels ({@link ColorMask})
         * @throws IndexOutOfBoundsException if the colour target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
         */
        @Override
        public void setColorMask(int colorTarget, int mask) {
            this.pass.setColorMask(colorTarget, mask);
        }

        /**
         * Sets the program of the following draws.
         *
         * @param program the program of this device
         * @throws IllegalArgumentException if the program belongs to another device
         */
        @Override
        public void setProgram(@NotNull ShaderProgram program) {
            this.pass.setProgram(program);
        }

        /**
         * Binds sampled data to a texture unit for the following draws; the program reads it through a sampler uniform holding the unit.
         *
         * @param unit    the texture unit, from {@code 0} below {@link GraphicsDevice#MAXIMUM_TEXTURE_UNITS}
         * @param texture the texture, texture array or texture buffer of this device, or {@code null} to unbind the unit
         * @throws IndexOutOfBoundsException if the unit is outside the texture units
         * @throws IllegalArgumentException  if the texture belongs to another device
         */
        @Override
        public void setTexture(int unit, @Nullable SampledTexture texture) {
            this.pass.setTexture(unit, texture);
            this.textures[unit] = texture;
        }


        /**
         * Fills a colour target with a colour within the scissor and the colour mask.
         *
         * @param colorTarget the colour target, {@code 0} for the window
         * @param red         the red component, {@code 0} to {@code 1}
         * @param green       the green component
         * @param blue        the blue component
         * @param alpha       the alpha component
         * @throws IndexOutOfBoundsException if the colour target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
         */
        @Override
        public void clear(int colorTarget, float red, float green, float blue, float alpha) {
            this.pass.clear(colorTarget, red, green, blue, alpha);
        }

        /**
         * Draws vertices as triangles, three per triangle, with the program and textures set.
         *
         * @param vertices    the vertex buffer of this device
         * @param firstVertex the first vertex drawn
         * @param vertexCount the number of vertices, a multiple of {@code 3}
         * @throws IllegalStateException     if no program is set
         * @throws IndexOutOfBoundsException if the vertices are outside the buffer's storage
         * @throws IllegalArgumentException  if the buffer belongs to another device
         */
        @Override
        public void draw(@NotNull VertexBuffer vertices, int firstVertex, int vertexCount) {
            this.pass.draw(vertices, firstVertex, vertexCount);

            if (this.textures[SPRITE_UNIT] instanceof Texture sprite && this.textures[TEAM_COLOR_UNIT] instanceof Texture teamColor) {
                this.draws.add(new int[]{sprite.getWidth(), sprite.getHeight(), teamColor.getWidth(), teamColor.getHeight()});
            }
        }

        /**
         * Copies a rectangle of a colour target into a texture, keeping the target's row order.
         *
         * @param colorTarget  the colour target read, {@code 0} for the window
         * @param sourceX      the left pixel of the target
         * @param sourceY      the top pixel of the target
         * @param destination  the uncompressed texture of this device written
         * @param destinationX the left texel of the texture
         * @param destinationY the top texel of the texture
         * @param width        the width in pixels
         * @param height       the height in pixels
         * @throws IndexOutOfBoundsException if a rectangle is outside its target or texture
         * @throws IllegalArgumentException  if the texture is compressed or belongs to another device
         */
        @Override
        public void copyToTexture(int colorTarget, int sourceX, int sourceY,
                                  @NotNull Texture destination, int destinationX, int destinationY,
                                  int width, int height) {
            this.pass.copyToTexture(colorTarget, sourceX, sourceY, destination, destinationX, destinationY, width, height);
        }


        /**
         * Ends the pass; the device's state is left for the next pass or canvas drawing.
         */
        @Override
        public void end() {
            this.pass.end();
        }
    }

    private static void drawScene(@NotNull WorldRenderer world, @NotNull HdSceneRenderer scene, @NotNull Scene drawing) throws IOException {
        world.beginFrame(SIZE, SIZE, SIZE, SIZE, 0, 0, SCREEN_SCALE);

        try {
            drawing.draw(scene);
        } finally {
            scene.finishScene();
            world.endFrame();
        }
    }


    @Test
    void sd_frames_are_stored_with_their_grp_offset() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            DatTable images = ImagesDat.createSchema().parse(storage.readFile("arr/images.dat"));
            TblFile names = TblFile.parse(storage.readFile("arr/images.tbl"));
            int checked = 0;

            for (int imageId = 0; imageId < ImagesDat.IMAGE_COUNT; imageId++) {
                String path = String.format("anim/main_%03d.anim", imageId);

                if (!storage.hasFile(path)) {
                    continue;
                }

                AnimFile.Entry entry = AnimFile.parse(storage.readFile(path)).getEntry(0);

                if (entry.isReference()) {
                    continue;
                }

                GrpFile spriteFile = GrpFile.parse(
                        storage.readFile("unit/" + names.getString(images.get(ImagesDat.GRAPHICS_FILE, imageId) - 1).replace('\\', '/'))
                );

                for (int frame = 0; frame < entry.getFrameCount(); frame++) {
                    if ((entry.getFrameFlags(frame) & HdSceneRenderer.FRAME_CANVAS_PLACED) != 0) {
                        continue;
                    }

                    // A frame without the flag is the SD frame scaled by 4 and stored with the GRP offset; the renderer draws it from the
                    // image's SD map position.
                    String label = "image " + imageId + " frame " + frame;

                    Assertions.assertEquals(spriteFile.getFrameXOffset(frame), entry.getFrameXOffset(frame), label);
                    Assertions.assertEquals(spriteFile.getFrameYOffset(frame), entry.getFrameYOffset(frame), label);
                    Assertions.assertEquals(spriteFile.getFrameWidth(frame) * HD_FRAME_SCALE, entry.getFrameWidth(frame), label);
                    Assertions.assertEquals(spriteFile.getFrameHeight(frame) * HD_FRAME_SCALE, entry.getFrameHeight(frame), label);
                    checked++;
                }
            }

            Assertions.assertTrue(checked > MINIMUM_CHECKED_FRAMES, "SD frames checked: " + checked);
        }
    }

    @Test
    void draw_image_should_reject_selection_circle_draws_and_missing_frames() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        HiddenContextScenario.run(SIZE, SIZE, "HD scene verification", device -> {
            int[] tiles = new int[MAP_TILES * MAP_TILES];

            Arrays.fill(tiles, TILE);

            try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
                 WorldRenderer world = new WorldRenderer(device)) {
                RenderInstallationTestUtils.loadMap(world, storage, JUNGLE_TILESET, MAP_TILES, MAP_TILES, tiles);
                world.setRenderScaleLimit(HdRenderAssets.Quality.HD2.getScale());

                HdRenderAssets assets = RenderInstallationTestUtils.loadHdAssets(storage, JUNGLE_TILESET, HdRenderAssets.Quality.HD2);
                HdSceneRenderer scene = new HdSceneRenderer(TestWorkUtils.getScope(), world, assets);

                try {
                    Assertions.assertThrows(IOException.class,
                                            () -> drawScene(world, scene,
                                                            renderer -> renderer.drawImage(ZEALOT, 0,
                                                                                           SceneRenderer.DRAW_FUNCTION_SELECTION_CIRCLE, 0,
                                                                                           0,
                                                                                           SPRITE_X, SPRITE_Y,
                                                                                           false)));
                    Assertions.assertThrows(IOException.class,
                                            () -> drawScene(world, scene,
                                                            renderer -> renderer.drawImage(ZEALOT, MISSING_FRAME,
                                                                                           SceneRenderer.DRAW_FUNCTION_NORMAL, 0,
                                                                                           0,
                                                                                           SPRITE_X, SPRITE_Y,
                                                                                           false)));
                } finally {
                    scene.close();
                }
            }
        });
    }

    @Test
    void continue_preload_should_make_every_image_resident() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        HiddenContextScenario.run(SIZE, SIZE, "HD preload verification", device -> {
            int[] tiles = new int[MAP_TILES * MAP_TILES];

            Arrays.fill(tiles, TILE);

            try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
                 WorldRenderer world = new WorldRenderer(device)) {
                RenderInstallationTestUtils.loadMap(world, storage, JUNGLE_TILESET, MAP_TILES, MAP_TILES, tiles);
                world.setRenderScaleLimit(HdRenderAssets.Quality.HD2.getScale());

                HdRenderAssets assets = RenderInstallationTestUtils.loadHdAssets(storage, JUNGLE_TILESET, HdRenderAssets.Quality.HD2);
                HdSceneRenderer scene = new HdSceneRenderer(TestWorkUtils.getScope(), world, assets);

                try {
                    scene.setStreaming(true);
                    scene.startPreload(index -> TILE);

                    Assertions.assertTrue(scene.isPreloading());

                    float progress = 0;

                    for (int step = 0; step < MAXIMUM_PRELOAD_STEPS && scene.isPreloading(); step++) {
                        float next = scene.continuePreload(PRELOAD_BUDGET_NANOSECONDS);

                        Assertions.assertTrue(next >= progress, "the progress never goes back");

                        progress = next;
                    }

                    Assertions.assertFalse(scene.isPreloading(), "the preload completes");
                    Assertions.assertEquals(1, progress);
                    Assertions.assertTrue(scene.getTextureBytes() > MINIMUM_RESIDENT_MEGABYTES << MEGABYTE_SHIFT,
                                          "all images are resident: " + (scene.getTextureBytes() >> MEGABYTE_SHIFT) + " MB");
                } finally {
                    scene.close();
                }
            }
        });
    }

    @Test
    void draw_image_should_keep_the_team_color_mask_of_lit_frames_without_lighting_data() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        HiddenContextScenario.run(SIZE, SIZE, "HD team color verification", device -> {
            TextureBindingDevice recorder = new TextureBindingDevice(device);
            int[] tiles = new int[MAP_TILES * MAP_TILES];

            Arrays.fill(tiles, TILE);

            try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
                 WorldRenderer world = new WorldRenderer(recorder)) {
                RenderInstallationTestUtils.loadMap(world, storage, JUNGLE_TILESET, MAP_TILES, MAP_TILES, tiles);
                world.setRenderScaleLimit(HdRenderAssets.Quality.HD2.getScale());

                HdRenderAssets assets = RenderInstallationTestUtils.loadHdAssets(storage, JUNGLE_TILESET, HdRenderAssets.Quality.HD2);
                HdSceneRenderer scene = new HdSceneRenderer(TestWorkUtils.getScope(), world, assets);

                try {
                    scene.setLightingEnabled(true);

                    for (int imageId : UNLIT_TEAM_COLOR_IMAGES) {
                        AnimFile animation = AnimFile.parse(storage.readFile(String.format(HD2_ANIMATION_PATH, imageId)));
                        AnimFile.Entry entry = animation.getEntry(0);
                        int diffuseLayer = animation.findLayer(DIFFUSE_LAYER);
                        int teamColorLayer = animation.findLayer(TEAM_COLOR_LAYER);
                        String label = "image " + imageId;

                        // The lit path draws the frame from the diffuse layer with the default lighting layers.
                        Assertions.assertNotEquals(0, entry.getFrameFlags(0) & HdImageLoader.FRAME_UNLIT, label);

                        recorder.clearDraws();
                        drawScene(world, scene,
                                  renderer -> renderer.drawImage(imageId, 0, SceneRenderer.DRAW_FUNCTION_NORMAL, 0, 0, SPRITE_X, SPRITE_Y, false));

                        Assertions.assertTrue(recorder.hasDraw(entry.getLayerWidth(diffuseLayer), entry.getLayerHeight(diffuseLayer),
                                                               entry.getLayerWidth(teamColorLayer), entry.getLayerHeight(teamColorLayer)),
                                              label);
                    }
                } finally {
                    scene.close();
                }
            }
        });
    }

    @Test
    void draw_shadow_image_should_reject_a_closed_renderer_like_the_other_draws() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        HiddenContextScenario.run(SIZE, SIZE, "HD closed scene verification", device -> {
            int[] tiles = new int[MAP_TILES * MAP_TILES];

            Arrays.fill(tiles, TILE);

            try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
                 WorldRenderer world = new WorldRenderer(device)) {
                RenderInstallationTestUtils.loadMap(world, storage, JUNGLE_TILESET, MAP_TILES, MAP_TILES, tiles);
                world.setRenderScaleLimit(HdRenderAssets.Quality.HD2.getScale());

                HdRenderAssets assets = RenderInstallationTestUtils.loadHdAssets(storage, JUNGLE_TILESET, HdRenderAssets.Quality.HD2);
                HdSceneRenderer scene = new HdSceneRenderer(TestWorkUtils.getScope(), world, assets);

                scene.close();

                // A shadow that is the first draw of a frame begins the scene, which a closed renderer refuses.
                Assertions.assertThrows(IllegalStateException.class,
                                        () -> scene.drawImage(ZEALOT, 0, SceneRenderer.DRAW_FUNCTION_NORMAL, 0, 0, SPRITE_X, SPRITE_Y, false));
                Assertions.assertThrows(IllegalStateException.class, () -> scene.drawShadowImage(ZEALOT_SHADOW, 0, -1, SPRITE_X, SPRITE_Y, false));
            }
        });
    }
}
