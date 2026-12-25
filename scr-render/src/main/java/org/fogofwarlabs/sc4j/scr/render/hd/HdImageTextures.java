package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The uploaded textures of one HD image with the frame placement of its anim: diffuse (bright in the lit path), team colour and, for the lit
 * path, emissive, normal, specular and AO/depth.
 */
final class HdImageTextures {
    /**
     * The frame placement of the image's anim.
     */
    final @NotNull HdFrameGeometry geometry;

    /**
     * The sprite texture: the diffuse layer, or in the lit path the bright layer where the anim has one.
     */
    final @NotNull Texture diffuseTexture;
    /**
     * The team colour mask texture, or {@code null} when the anim has none.
     */
    final @Nullable Texture teamColorTexture;
    /**
     * The emissive, normal, specular and AO/depth textures of the lit path ({@code null} for an absent layer).
     */
    final @Nullable Texture @NotNull [] lightingTextures;
    /**
     * The texture of lit-path frames without lighting data: the diffuse layer (the {@link #diffuseTexture} itself when it is not the bright layer),
     * or {@code null} when every frame has lighting data.
     */
    final @Nullable Texture unlitTexture;
    /**
     * Whether the bright, normal, specular and AO/depth layers are all present.
     */
    final boolean lightingData;

    /**
     * The diffuse texture width in scale-{@code 4} frame units.
     */
    final float textureWidth;
    /**
     * The diffuse texture height in scale-{@code 4} frame units.
     */
    final float textureHeight;

    /**
     * The texture memory the uploaded layers use.
     */
    final long byteSize;

    /**
     * The scene frame of the last use, for least-recently-used eviction.
     */
    long lastUsedFrame;

    /**
     * Creates an {@link HdImageTextures} instance from uploaded textures.
     *
     * @param geometry         the frame placement of the image's anim
     * @param diffuseTexture   the sprite texture
     * @param teamColorTexture the team colour mask texture, or {@code null}
     * @param lightingTextures the emissive, normal, specular and AO/depth textures
     * @param unlitTexture     the texture of lit-path frames without lighting data, or {@code null}
     * @param lightingData     whether the bright, normal, specular and AO/depth layers are all present
     * @param textureWidth     the diffuse texture width in scale-{@code 4} frame units
     * @param textureHeight    the diffuse texture height in scale-{@code 4} frame units
     * @param byteSize         the texture memory the uploaded layers use
     */
    HdImageTextures(@NotNull HdFrameGeometry geometry,
                    @NotNull Texture diffuseTexture, @Nullable Texture teamColorTexture,
                    @Nullable Texture @NotNull [] lightingTextures, @Nullable Texture unlitTexture, boolean lightingData,
                    float textureWidth, float textureHeight,
                    long byteSize) {
        this.geometry = geometry;

        this.diffuseTexture   = diffuseTexture;
        this.teamColorTexture = teamColorTexture;
        this.lightingTextures = lightingTextures;
        this.unlitTexture     = unlitTexture;
        this.lightingData     = lightingData;

        this.textureWidth  = textureWidth;
        this.textureHeight = textureHeight;

        this.byteSize = byteSize;

        this.lastUsedFrame = 0L;
    }

    /**
     * Closes the textures.
     */
    void close() {
        this.diffuseTexture.close();

        if (this.teamColorTexture != null) {
            this.teamColorTexture.close();
        }

        if (this.unlitTexture != null && this.unlitTexture != this.diffuseTexture) {
            this.unlitTexture.close();
        }

        for (Texture texture : this.lightingTextures) {
            if (texture != null) {
                texture.close();
            }
        }
    }
}
