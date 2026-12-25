package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsGrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Draws animated water or heat distortion over masked HD terrain tiles.
 */
final class HdTerrainEffect implements AutoCloseable {
    /**
     * The values of one masked tile of {@link #draw}: left and top in framebuffer pixels, then the tile size.
     */
    static final int TILE_VALUES = 3;
    static final int TILE_LEFT = 0;
    static final int TILE_TOP = 1;
    static final int TILE_EXTENT = 2;

    /**
     * The water map-coordinate scale.
     */
    private static final float WATER_SCALE = 5;
    /**
     * The heat-distortion map-coordinate scale.
     */
    private static final float HEAT_SCALE = 2;

    /**
     * The largest time step in milliseconds added per update.
     */
    private static final int MAXIMUM_TIME_STEP = 16;
    /**
     * The foliage frames of one effect frame.
     */
    private static final long FOLIAGE_FRAMES_PER_EFFECT_FRAME = 2L;
    private static final float MILLISECONDS_PER_SECOND = 1000.0f;

    /**
     * The width and height of clip space.
     */
    private static final float CLIP_SPACE_SIZE = 2.0f;

    /**
     * The renderer name of the shader failure messages.
     */
    private static final @NotNull String SHADER_PROGRAM_NAME = "Terrain effect";

    /**
     * The texture units of the samplers: the source, then the normal and detail arrays or the noise texture.
     */
    private static final int SOURCE_UNIT = 0;
    private static final int NORMAL_UNIT = 1;
    private static final int DETAIL_UNIT = 2;
    private static final int NOISE_UNIT = 1;

    /**
     * The vertex attributes: position, texture coordinates and the two map coordinates, two floats each.
     */
    private static final int VERTEX_ATTRIBUTES = 4;
    private static final int VECTOR_COMPONENTS = 2;
    private static final int VERTEX_FLOATS = VERTEX_ATTRIBUTES * VECTOR_COMPONENTS;

    private static final @NotNull String VERTEX_SHADER = """
                                                         #version 330 core
                                                         layout(location = 0) in vec2 position;
                                                         layout(location = 1) in vec2 coordinates;
                                                         layout(location = 2) in vec2 map1;
                                                         layout(location = 3) in vec2 map2;
                                                         out vec2 texCoord;
                                                         out vec2 mapCoord;
                                                         out vec2 mapCoord2;
                                                         void main() {
                                                             gl_Position = vec4(position, 0.0, 1.0);
                                                             texCoord = coordinates;
                                                             mapCoord = map1;
                                                             mapCoord2 = map2;
                                                         }
                                                         """;
    private static final @NotNull String WATER_SHADER = """
                                                        #version 330 core
                                                        in vec2 texCoord;
                                                        in vec2 mapCoord;
                                                        in vec2 mapCoord2;
                                                        layout(location = 0) out vec4 frag_color;
                                                        // water.glsl DEFERRED (lit pass 0x21): specular and normal targets (attachments 3 and 4 of the lit scene).
                                                        layout(location = 3) out vec4 frag_specular;
                                                        layout(location = 4) out vec4 frag_normal;
                                                        uniform sampler2D spriteTex;
                                                        uniform sampler2DArray normalTex;
                                                        uniform sampler2DArray detailTex;
                                                        uniform vec4 data;
                                                        uniform vec4 frames;
                                                        vec3 scale(vec3 v) { return v * 2.0 - 1.0; }
                                                        vec2 scale(vec2 v) { return v * 2.0 - 1.0; }
                                                        vec3 WaterSample(float time, float animTime) {
                                                            float t = time / 20.0;
                                                            vec2 mappedUV1 = mapCoord;
                                                            mappedUV1.x -= (t / 2.0);
                                                            mappedUV1.y -= (t / 1.0);
                                                            vec2 mappedUV2 = mapCoord2;
                                                            mappedUV2.x -= t * 2.0;
                                                            mappedUV2.y -= t * 1.8;
                                                            vec3 normalFrameOne = texture(normalTex, vec3(mappedUV1, frames.x)).rgb;
                                                            vec3 normalFrameTwo = texture(normalTex, vec3(mappedUV1, frames.y)).rgb;
                                                            vec3 normal = mix(normalFrameOne, normalFrameTwo, animTime);
                                                            vec3 normal2FrameOne = texture(detailTex, vec3(mappedUV2, frames.z)).rgb;
                                                            vec3 normal2FrameTwo = texture(detailTex, vec3(mappedUV2, frames.w)).rgb;
                                                            vec3 normalDetail = mix(normal2FrameOne, normal2FrameTwo, animTime);
                                                            float detailScale = 0.6;
                                                            normal = scale(normal);
                                                            normalDetail = scale(normalDetail) * detailScale;
                                                            return normalize(vec3(vec2(normal.xy + normalDetail.xy) * detailScale, normal.z));
                                                        }
                                                        float WaterSpecPower(vec3 normal, vec2 uv, float gameX) {
                                                            vec2 specUV = scale(uv);
                                                            float lightX = mix(-0.1, 0.1, 1.0 - clamp(gameX, 0.0, 1.0));
                                                            float xDistance = clamp(1.0 - distance(specUV.x, lightX), 0, 1);
                                                            float yDistance = clamp(1.0 - distance(specUV.y, -0.2), 0, 1);
                                                            return yDistance * pow(xDistance, 3) * 0.6;
                                                        }
                                                        void main() {
                                                            float gameX = data.x;
                                                            float textureFade = data.y;
                                                            float time = data.z;
                                                            vec4 tex = texture(spriteTex, texCoord);
                                                            vec3 groundColor = tex.rgb;
                                                            vec3 normal = WaterSample(time, textureFade);
                                                            vec2 uv = texCoord;
                                                            uv.x += normal.x * 0.019;
                                                            uv.y += normal.y * 0.029;
                                                            vec4 texColor = texture(spriteTex, uv);
                                                            float destMask = min(tex.a, texColor.a);
                                                            float sourceMask = tex.a;
                                                            vec3 result = mix(texColor.rgb, groundColor, 1.0 - destMask);
                                                            float spower = WaterSpecPower(normal, texCoord, gameX);
                                                            float specValue = ((normal.x * 1.2 + normal.y + normal.z) / 3.0) * spower;
                                                            vec3 waterColor = result + specValue;
                                                            groundColor = mix(groundColor, groundColor + specValue, sourceMask);
                                                            frag_specular = vec4(vec3(0.0), 1.0);
                                                            frag_normal = vec4((normal + 1.0) / 2.0, destMask);
                                                            frag_color = vec4(mix(groundColor, waterColor, destMask), 1.0);
                                                        }
                                                        """;
    private static final @NotNull String HEAT_SHADER = """
                                                       #version 330 core
                                                       in vec2 texCoord;
                                                       in vec2 mapCoord;
                                                       layout(location = 0) out vec4 frag_color;
                                                       // heat_distortion.glsl DEFERRED (lit pass 0x23): emissive, specular and normal targets (attachments 2..4).
                                                       layout(location = 2) out vec4 frag_emissive;
                                                       layout(location = 3) out vec4 frag_specular;
                                                       layout(location = 4) out vec4 frag_normal;
                                                       uniform vec2 invResolution;
                                                       uniform vec4 data;
                                                       uniform sampler2D spriteTex;
                                                       uniform sampler2D sampleTex;
                                                       #define PI (3.14)
                                                       void main() {
                                                           float time = data.z;
                                                           vec2 noiseUV = vec2(mapCoord.x, mapCoord.y + (time / 10.0));
                                                           noiseUV.x = noiseUV.x + (cos(time / 10.0) * 0.3);
                                                           vec4 noise = texture(sampleTex, noiseUV);
                                                           vec4 baseColor = texture(spriteTex, texCoord);
                                                           vec2 sOffset;
                                                           sOffset.x = cos(noise.r * PI + time * 0.5) * 1.9;
                                                           sOffset.y = sin(noise.g * PI + time * 0.5) * 0.5;
                                                           sOffset *= invResolution;
                                                           float redBleed = 1.2;
                                                           vec2 uv = texCoord + sOffset;
                                                           vec4 offsetColor = texture(spriteTex, uv);
                                                           float intensity = min((offsetColor.r * redBleed) * 2.0, 1);
                                                           intensity *= mix(offsetColor.a, 0, step(offsetColor.r, 0.2));
                                                           frag_color.rgb = mix(baseColor.rgb, offsetColor.rgb, intensity);
                                                           frag_color.a = 1.0;
                                                           frag_emissive = vec4(max(offsetColor.r - 0.5, 0.0) * 4.0, 0.0, 0.0, 1.0);
                                                           frag_specular = frag_color;
                                                           // normal_default(): the flat normal.
                                                           frag_normal = vec4(0.5, 0.5, 0.0, 1.0);
                                                       }
                                                       """;

    /**
     * Creates an {@link HdTerrainEffect} instance for animated water.
     *
     * @param device     the graphics device
     * @param masks      the tileset water-mask frames
     * @param normals    the first normal set ({@code water_normal_2})
     * @param details    the detail normal set ({@code water_normal_1})
     * @param compressed whether S3TC textures can be uploaded compressed
     * @return the created {@link HdTerrainEffect} instance
     * @throws IOException if a frame is invalid
     */
    static @NotNull HdTerrainEffect createWater(@NotNull GraphicsDevice device,
                                                @NotNull DdsGrpFile masks,
                                                @NotNull DdsGrpFile normals, @NotNull DdsGrpFile details,
                                                boolean compressed) throws IOException {
        return new HdTerrainEffect(device, masks, normals, details, null, compressed);
    }

    /**
     * Creates an {@link HdTerrainEffect} instance for heat distortion.
     *
     * @param device     the graphics device
     * @param masks      the tileset mask frames
     * @param noise      the {@code effect/noise.dds} texture
     * @param compressed whether S3TC textures can be uploaded compressed
     * @return the created {@link HdTerrainEffect} instance
     * @throws IOException if a frame is invalid
     */
    static @NotNull HdTerrainEffect createHeatDistortion(@NotNull GraphicsDevice device,
                                                         @NotNull DdsGrpFile masks,
                                                         @NotNull DdsFile noise,
                                                         boolean compressed) throws IOException {
        return new HdTerrainEffect(device, masks, null, null, noise, compressed);
    }

    private static @NotNull TextureArray uploadArray(@NotNull GraphicsDevice device, @NotNull DdsGrpFile frames,
                                                     boolean compressed, @NotNull TextureWrap wrap) throws IOException {
        DdsFile firstFrame = frames.getFrame(0);
        boolean compressedUpload = compressed && firstFrame.getFormat() == DdsFile.Format.DXT1;
        int frameCount = frames.getFrameCount();
        TextureFormat format = compressedUpload ? TextureFormat.BC1 : TextureFormat.RGBA8;
        TextureArray texture = device.createTextureArray(firstFrame.getWidth(), firstFrame.getHeight(), frameCount, format,
                                                         TextureSampling.of(TextureFilter.LINEAR, TextureFilter.LINEAR, wrap));

        // A frame that cannot be uploaded closes the texture array.
        try {
            for (int frame = 0; frame < frameCount; frame++) {
                DdsFile frameTexture = frames.getFrame(frame);

                if (frameTexture.getWidth() != firstFrame.getWidth() || frameTexture.getHeight() != firstFrame.getHeight()) {
                    throw Exceptions.newIOException("DDS container frame {0} size differs from frame 0.", frame);
                }

                ByteBuffer upload;

                if (compressedUpload) {
                    upload = ByteBuffer.allocateDirect(frameTexture.getLevelSize(0));
                    frameTexture.copyLevel(0, upload);
                    upload.flip();
                } else {
                    upload = ByteBuffer.wrap(frameTexture.decodeRgba());
                }

                texture.writeLayer(frame, upload);
            }
        } catch (IOException | RuntimeException exception) {
            texture.close();

            throw exception;
        }

        return texture;
    }

    private static @NotNull Texture uploadTexture(@NotNull GraphicsDevice device, @NotNull DdsFile texture) {
        Texture uploaded = device.createTexture(texture.getWidth(), texture.getHeight(), TextureFormat.RGBA8,
                                                TextureSampling.of(TextureFilter.LINEAR, TextureFilter.LINEAR, TextureWrap.REPEAT));

        uploaded.write(0, 0, texture.getWidth(), texture.getHeight(), ByteBuffer.wrap(texture.decodeRgba()));

        return uploaded;
    }


    private final @NotNull GraphicsDevice device;
    private final boolean heat;

    private final @NotNull ShaderProgram program;
    private final @NotNull Vector4Uniform dataUniform;
    private final @NotNull Vector4Uniform framesUniform;
    private final @NotNull Vector2Uniform inverseResolutionUniform;

    private final @NotNull VertexBuffer vertexBuffer;
    private @NotNull FloatBuffer vertices;

    private final @NotNull TextureArray maskTexture;
    private final @Nullable TextureArray normalTexture;
    private final @Nullable TextureArray detailTexture;
    private final @Nullable Texture noiseTexture;

    private final int normalFrames;
    private final int detailFrames;

    private int frame;
    private long frameSwitchMilliseconds;
    private long lastUpdateMilliseconds;
    private float fade;
    private float time;

    private @Nullable Texture sourceTexture;
    private int sourceWidth;
    private int sourceHeight;

    private boolean closed;

    private HdTerrainEffect(@NotNull GraphicsDevice device,
                            @NotNull DdsGrpFile masks,
                            @Nullable DdsGrpFile normals, @Nullable DdsGrpFile details,
                            @Nullable DdsFile noise,
                            boolean compressed) throws IOException {
        this.device = device;
        this.heat   = noise != null;

        // A failing step closes the effect, which releases what the steps before it created.
        try {
            ShaderSource source = new ShaderSource(ShaderLanguage.GLSL_330, VERTEX_SHADER, this.heat ? HEAT_SHADER : WATER_SHADER);

            this.program = device.createShaderProgram(SHADER_PROGRAM_NAME, source);
            this.program.getIntUniform("spriteTex").set(SOURCE_UNIT);
            this.program.getIntUniform("normalTex").set(NORMAL_UNIT);
            this.program.getIntUniform("detailTex").set(DETAIL_UNIT);
            this.program.getIntUniform("sampleTex").set(NOISE_UNIT);
            this.dataUniform              = this.program.getVector4Uniform("data");
            this.framesUniform            = this.program.getVector4Uniform("frames");
            this.inverseResolutionUniform = this.program.getVector2Uniform("invResolution");

            int[] components = new int[VERTEX_ATTRIBUTES];

            Arrays.fill(components, VECTOR_COMPONENTS);

            this.vertexBuffer = device.createVertexBuffer(VertexLayout.of(components), VertexBufferUsage.STREAM);
            this.vertices     = ByteBuffer.allocateDirect(GraphicsDevice.QUAD_VERTICES * VERTEX_FLOATS * Float.BYTES)
                                          .order(ByteOrder.nativeOrder())
                                          .asFloatBuffer();
            this.vertexBuffer.allocate(GraphicsDevice.QUAD_VERTICES);

            this.maskTexture   = uploadArray(device, masks, compressed, TextureWrap.CLAMP);
            this.normalTexture = normals != null ? uploadArray(device, normals, compressed, TextureWrap.REPEAT) : null;
            this.detailTexture = details != null ? uploadArray(device, details, compressed, TextureWrap.REPEAT) : null;
            this.noiseTexture  = noise != null ? uploadTexture(device, noise) : null;

            this.normalFrames = normals != null ? normals.getFrameCount() : 1;
            this.detailFrames = details != null ? details.getFrameCount() : 1;

            this.frame                   = 0;
            this.frameSwitchMilliseconds = 0L;
            this.lastUpdateMilliseconds  = 0L;
            this.fade                    = 0;
            this.time                    = 0;

            this.sourceTexture = null;
            this.sourceWidth   = 0;
            this.sourceHeight  = 0;

            this.closed = false;
        } catch (IOException | RuntimeException exception) {
            this.close();

            throw exception;
        }
    }

    /**
     * @return the texture array of the tile-mask frames, indexed by mask frame
     */
    @NotNull TextureArray getMaskTexture() {
        return this.maskTexture;
    }


    /**
     * Advances the effect frame, fade and elapsed time from the scene time.
     *
     * @param nowMilliseconds the scene time of the client's frame in milliseconds
     */
    void update(long nowMilliseconds) {
        if (this.lastUpdateMilliseconds == 0) {
            this.lastUpdateMilliseconds  = nowMilliseconds;
            this.frameSwitchMilliseconds = nowMilliseconds;
        }

        long period = FOLIAGE_FRAMES_PER_EFFECT_FRAME * HdFoliage.FRAME_MILLISECONDS;

        if (nowMilliseconds > this.frameSwitchMilliseconds + period) {
            this.frame++;
            this.frameSwitchMilliseconds = nowMilliseconds;
        }

        float fraction = (float) (nowMilliseconds - this.frameSwitchMilliseconds) / period;
        long step = Math.min(nowMilliseconds - this.lastUpdateMilliseconds, MAXIMUM_TIME_STEP);

        this.fade                   = Math.max(0, Math.min(1, fraction));
        this.lastUpdateMilliseconds = nowMilliseconds;
        this.time += step / MILLISECONDS_PER_SECOND;
    }

    /**
     * Draws the effect over the masked tiles into the scene target's colour target {@code 0}, within the world viewport.
     *
     * @param target            the scene target
     * @param framebufferWidth  the framebuffer width
     * @param framebufferHeight the framebuffer height
     * @param viewWidth         the world viewport width
     * @param viewHeight        the world viewport height
     * @param cameraX           the world coordinate at the viewport's left edge
     * @param cameraY           the world coordinate at the viewport's top edge
     * @param scale             the screen pixels per map pixel
     * @param mapWidth          the map width in map pixels
     * @param sourceTarget      the colour target holding the terrain colour and mask (the effect target)
     * @param deferred          whether the lit G-buffer targets are written too
     * @param tiles             per masked tile: left and top in framebuffer pixels (top-down) and the tile size
     * @param tileCount         the number of masked tiles
     */
    void draw(@NotNull RenderTarget target,
              int framebufferWidth, int framebufferHeight,
              int viewWidth, int viewHeight,
              float cameraX, float cameraY, float scale, float mapWidth,
              int sourceTarget, boolean deferred,
              float @NotNull [] tiles, int tileCount) {
        Texture source = this.sourceTexture;

        if (source == null || this.sourceWidth != framebufferWidth || this.sourceHeight != framebufferHeight) {
            if (source != null) {
                source.close();
            }

            source             = this.device.createTexture(framebufferWidth, framebufferHeight, TextureFormat.RGBA8, TextureSampling.LINEAR);
            this.sourceTexture = source;
            this.sourceWidth   = framebufferWidth;
            this.sourceHeight  = framebufferHeight;
        }

        this.dataUniform.set(mapWidth > 0 ? cameraX / mapWidth : 0, this.fade, this.time, 0);

        if (this.heat) {
            this.inverseResolutionUniform.set(1.0f / framebufferWidth, 1.0f / framebufferHeight);
        } else {
            this.framesUniform.set(this.frame % this.normalFrames, (this.frame + 1) % this.normalFrames,
                                   this.frame % this.detailFrames, (this.frame + 1) % this.detailFrames);
        }

        float mapScale = TerrainTileset.TILE_SIZE * (this.heat ? HEAT_SCALE : WATER_SCALE);
        int vertexFloatCount = tileCount * GraphicsDevice.QUAD_VERTICES * VERTEX_FLOATS;

        if (this.vertices.capacity() < vertexFloatCount) {
            this.vertices = ByteBuffer.allocateDirect(vertexFloatCount * Float.BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer();
            this.vertexBuffer.allocate(tileCount * GraphicsDevice.QUAD_VERTICES);
        }

        this.vertices.clear();

        for (int tile = 0; tile < tileCount; tile++) {
            float left = tiles[tile * TILE_VALUES + TILE_LEFT];
            float top = tiles[tile * TILE_VALUES + TILE_TOP];
            float size = tiles[tile * TILE_VALUES + TILE_EXTENT];

            float clipLeft = left * CLIP_SPACE_SIZE / framebufferWidth - 1;
            float clipRight = (left + size) * CLIP_SPACE_SIZE / framebufferWidth - 1;
            float clipTop = 1 - top * CLIP_SPACE_SIZE / framebufferHeight;
            float clipBottom = 1 - (top + size) * CLIP_SPACE_SIZE / framebufferHeight;

            float textureLeft = left / framebufferWidth;
            float textureRight = (left + size) / framebufferWidth;
            float textureTop = 1 - top / framebufferHeight;
            float textureBottom = 1 - (top + size) / framebufferHeight;

            float mapLeft = (cameraX + left / scale) / mapScale;
            float mapRight = (cameraX + (left + size) / scale) / mapScale;
            float mapTop = (cameraY + top / scale) / mapScale;
            float mapBottom = (cameraY + (top + size) / scale) / mapScale;

            this.putVertex(clipLeft, clipTop, textureLeft, textureTop, mapLeft, mapTop);
            this.putVertex(clipRight, clipTop, textureRight, textureTop, mapRight, mapTop);
            this.putVertex(clipRight, clipBottom, textureRight, textureBottom, mapRight, mapBottom);
            this.putVertex(clipLeft, clipTop, textureLeft, textureTop, mapLeft, mapTop);
            this.putVertex(clipRight, clipBottom, textureRight, textureBottom, mapRight, mapBottom);
            this.putVertex(clipLeft, clipBottom, textureLeft, textureBottom, mapLeft, mapBottom);
        }

        this.vertices.flip();
        this.vertexBuffer.write(0, this.vertices);

        RenderPass pass = this.device.beginPass(target);

        pass.copyToTexture(sourceTarget, 0, 0, source, 0, 0, viewWidth, viewHeight);
        pass.setScissor(0, 0, viewWidth, viewHeight);
        pass.setBlendMode(deferred ? BlendMode.ALPHA : BlendMode.REPLACE);

        for (int attachment = WorldRenderer.EFFECT_TARGET; attachment < HdLighting.ATTACHMENT_COUNT; attachment++) {
            boolean written = deferred && (attachment == HdLighting.SPECULAR_ATTACHMENT || attachment == HdLighting.NORMAL_ATTACHMENT ||
                                           this.heat && attachment == HdLighting.EMISSIVE_ATTACHMENT);

            pass.setColorMask(attachment, written ? ColorMask.ALL : ColorMask.NONE);
        }

        pass.setProgram(this.program);
        pass.setTexture(SOURCE_UNIT, source);
        pass.setTexture(NOISE_UNIT, this.noiseTexture);
        pass.setTexture(NORMAL_UNIT, this.normalTexture);
        pass.setTexture(DETAIL_UNIT, this.detailTexture);
        pass.draw(this.vertexBuffer, 0, tileCount * GraphicsDevice.QUAD_VERTICES);
        pass.end();
    }

    private void putVertex(float positionX, float positionY, float textureX, float textureY, float mapX, float mapY) {
        this.vertices.put(positionX).put(positionY).put(textureX).put(textureY).put(mapX).put(mapY).put(mapX).put(mapY);
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * This method is invoked automatically on objects managed by the
     * {@code try}-with-resources statement.
     *
     * @apiNote While this interface method is declared to throw {@code
     *         Exception}, implementers are <em>strongly</em> encouraged to
     *         declare concrete implementations of the {@code close} method to
     *         throw more specific exceptions, or to throw no exception at all
     *         if the close operation cannot fail.
     *
     *         <p>
     *         Cases where the close operation may fail require careful
     *         attention by implementers. It is strongly advised to relinquish
     *         the underlying resources and to internally <em>mark</em> the
     *         resource as closed, prior to throwing the exception. The {@code
     *         close} method is unlikely to be invoked more than once and so
     *         this ensures that the resources are released in a timely manner.
     *         Furthermore it reduces problems that could arise when the resource
     *         wraps, or is wrapped, by another resource.
     *
     *         <p>
     *         <em>Implementers of this interface are also strongly advised
     *         to not have the {@code close} method throw {@link
     *         InterruptedException}.</em>
     *
     *         <p>
     *         This exception interacts with a thread's interrupted status,
     *         and runtime misbehavior is likely to occur if an {@code
     *         InterruptedException} is {@linkplain Throwable#addSuppressed
     *         suppressed}.
     *
     *         <p>
     *         More generally, if it would cause problems for an
     *         exception to be suppressed, the {@code AutoCloseable.close}
     *         method should not throw it.
     *
     *         <p>
     *         Note that unlike the {@link Closeable#close close}
     *         method of {@link Closeable}, this {@code close} method
     *         is <em>not</em> required to be idempotent.  In other words,
     *         calling this {@code close} method more than once may have some
     *         visible side effect, unlike {@code Closeable.close} which is
     *         required to have no effect if called more than once.
     *
     *         <p>
     *         However, implementers of this interface are strongly encouraged
     *         to make their {@code close} methods idempotent.
     * @implSpec Releases the textures, buffers and program in the reverse order of their creation. A failing constructor closes the effect too; the
     *         objects of the steps after the failed one are not created then.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                () -> {
                    if (this.sourceTexture != null) {
                        this.sourceTexture.close();
                    }
                },
                () -> {
                    if (this.noiseTexture != null) {
                        this.noiseTexture.close();
                    }
                },
                () -> {
                    if (this.detailTexture != null) {
                        this.detailTexture.close();
                    }
                },
                () -> {
                    if (this.normalTexture != null) {
                        this.normalTexture.close();
                    }
                },
                () -> this.maskTexture.close(),
                () -> this.vertexBuffer.close(),
                () -> this.program.close()
        );
    }
}
