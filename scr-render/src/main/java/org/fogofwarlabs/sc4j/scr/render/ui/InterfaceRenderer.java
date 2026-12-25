package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * Draws RGBA images, solid rectangles and text in the shared interface fonts on a window's graphics device through the device's engine canvas
 * ({@link GraphicsDevice#createCanvas}).
 * <p>
 * Coordinates use a top-left framebuffer origin and colours use packed {@code 0xRRGGBBAA}. Drawing follows the end of the world renderer's frame.
 */
public final class InterfaceRenderer implements DeviceCanvas {
    private final @NotNull GraphicsDevice device;
    private final @NotNull DeviceCanvas canvas;

    private @Nullable InterfaceFonts textFonts;

    /**
     * Creates an {@link InterfaceRenderer} instance on a graphics device. Text is drawn once fonts are shared ({@link #setTextFonts}).
     *
     * @param device the graphics device of the window
     */
    public InterfaceRenderer(@NotNull GraphicsDevice device) {
        this.device = device;
        this.canvas = device.createCanvas();

        this.textFonts = null;
    }

    /**
     * @return the graphics device the renderer draws on
     */
    public @NotNull GraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    @Override
    public int getWidth() {
        return this.canvas.getWidth();
    }

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    @Override
    public int getHeight() {
        return this.canvas.getHeight();
    }

    /**
     * Sets the shared interface font slots ({@link InterfaceFonts}) that {@link #measureText} and {@link #drawText} use. Without them no text is
     * drawn.
     *
     * @param fonts the shared fonts (owned by the caller)
     */
    public void setTextFonts(@NotNull InterfaceFonts fonts) {
        this.textFonts = fonts;
    }

    /**
     * Stops using a shared font set; {@link #drawText} draws nothing until another set is shared.
     *
     * @param fonts the shared fonts
     */
    public void releaseTextFonts(@NotNull InterfaceFonts fonts) {
        if (this.textFonts == fonts) {
            this.textFonts = null;
        }
    }


    /**
     * Uploads an RGBA image, sampled linearly when minified and by nearest texel when magnified.
     *
     * @param width      the image width
     * @param height     the image height
     * @param rgbaPixels the row-major RGBA bytes, top row first
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixel array does not match the dimensions
     */
    public @NotNull Texture createTexture(int width, int height, byte @NotNull [] rgbaPixels) {
        if (width <= 0 || height <= 0 || rgbaPixels.length != TextureFormat.RGBA8.getDataSize(width, height)) {
            throw Exceptions.newIllegalArgumentException("RGBA pixels do not match {0} by {1}.", width, height);
        }

        ByteBuffer texels = ByteBuffer.allocateDirect(rgbaPixels.length);
        Texture texture = this.device.createTexture(width, height, TextureFormat.RGBA8, TextureSampling.PICTURE);

        texels.put(0, rgbaPixels);
        texture.write(0, 0, width, height, texels);

        return texture;
    }

    /**
     * Uploads an image as an {@link TextureFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        return this.canvas.uploadTexture(width, height, colors);
    }

    /**
     * Creates an empty RGBA texture whose texels are replaced from packed {@code 0xRRGGBBAA} ints ({@link Texture#writePixels},
     * {@link Texture#writeRows}).
     *
     * @param width               the texture width
     * @param height              the texture height
     * @param linearMagnification whether magnification filters linearly (minification always does)
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if the size is not positive
     */
    public @NotNull Texture createDynamicTexture(int width, int height, boolean linearMagnification) {
        TextureFilter magnification = linearMagnification ? TextureFilter.LINEAR : TextureFilter.NEAREST;

        return this.device.createTexture(width, height, TextureFormat.RGBA8,
                                         TextureSampling.of(TextureFilter.LINEAR, magnification, TextureWrap.CLAMP));
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
        this.canvas.begin(width, height);
    }

    /**
     * Begins drawing over the whole window as {@link #begin(int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param width      the window framebuffer width in pixels
     * @param height     the window framebuffer height in pixels
     * @param clipX      the left coordinate of the drawing's clip
     * @param clipY      the top coordinate of the drawing's clip
     * @param clipWidth  the width of the drawing's clip, a negative width counting as none
     * @param clipHeight the height of the drawing's clip, a negative height counting as none
     * @throws UnsupportedOperationException if the device's canvas does not limit a whole drawing to a clip
     */
    @Override
    public void begin(int width, int height, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.canvas.begin(width, height, clipX, clipY, clipWidth, clipHeight);
    }

    /**
     * Begins drawing into colour target {@code 0} of a render target; drawing coordinates of {@code coordinateWidth} by
     * {@code coordinateHeight} map onto the whole target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws UnsupportedOperationException if the canvas draws into no render target
     * @throws IllegalArgumentException      if the target belongs to another device or has no colour target {@code 0}
     * @throws IllegalStateException         if the renderer is closed
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        this.canvas.begin(target, coordinateWidth, coordinateHeight);
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws UnsupportedOperationException if the canvas draws into no render target
     * @throws IllegalArgumentException      if the target belongs to another device or has no colour target {@code 0}
     * @throws IllegalStateException         if the renderer is closed
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.canvas.begin(target, coordinateWidth, coordinateHeight, clipX, clipY, clipWidth, clipHeight);
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(int, int, int, int, int, int)}, {@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that
     * clip, and lifting the limit returns to it.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
        this.canvas.setClip(x, y, width, height);
    }

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.canvas.drawTexture(texture, x, y, width, height, color);
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param left    the left texture coordinate, {@code 0} to {@code 1}
     * @param top     the top texture coordinate
     * @param right   the right texture coordinate
     * @param bottom  the bottom texture coordinate
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        this.canvas.drawTexture(texture, x, y, width, height, left, top, right, bottom, color);
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TextureFormat#R8}) as a glyph filled with the colour, with an optional drop
     * shadow. The field value {@value #DISTANCE_FIELD_EDGE} is the outline, smoothed over the texels around it.
     * <p>
     * This renderer draws through the device's canvas.
     *
     * @param page         the page texture, of the canvas's device
     * @param x            the left coordinate
     * @param y            the top coordinate
     * @param width        the drawn width
     * @param height       the drawn height
     * @param left         the left texture coordinate, {@code 0} to {@code 1}
     * @param top          the top texture coordinate
     * @param right        the right texture coordinate
     * @param bottom       the bottom texture coordinate
     * @param color        the packed glyph colour
     * @param shadowOffset the drop shadow offset in texels right and down, or {@code 0}
     * @param shadowPower  the drop shadow weight, or {@code 0} for none
     */
    @Override
    public void drawDistanceField(@NotNull Texture page,
                                  float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color,
                                  float shadowOffset, float shadowPower) {
        this.canvas.drawDistanceField(page, x, y, width, height, left, top, right, bottom, color, shadowOffset, shadowPower);
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     *
     * @param mode the blend mode
     * @throws UnsupportedOperationException if the canvas does not blend in that mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.canvas.setBlendMode(mode);
    }

    /**
     * Fills a rectangle.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @param color  the packed colour
     */
    @Override
    public void fillRectangle(float x, float y, float width, float height, int color) {
        this.canvas.fillRectangle(x, y, width, height, color);
    }

    /**
     * Draws a rectangle outline inside the rectangle.
     *
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        this.canvas.drawRectangle(x, y, width, height, thickness, color);
    }

    /**
     * Draws a straight line of the given thickness.
     *
     * @param sourceX      the start x
     * @param sourceY      the start y
     * @param destinationX the end x
     * @param destinationY the end y
     * @param thickness    the line thickness
     * @param color        the packed colour
     */
    @Override
    public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        this.canvas.drawLine(sourceX, sourceY, destinationX, destinationY, thickness, color);
    }

    /**
     * Fills a convex quadrilateral.
     * <p>
     * An axis-aligned rectangle fills as {@link #fillRectangle}. This renderer fills through the device's canvas.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        this.canvas.fillQuadrilateral(corners, color);
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
        this.canvas.end();
    }


    /**
     * Measures a single line of text in the shared {@code font10} ({@link #drawText}).
     *
     * @param text   the text
     * @param height the text height in pixels
     * @return the advance width in pixels
     */
    public float measureText(@NotNull String text, float height) {
        InterfaceFonts fonts = this.textFonts;
        InterfaceFont font = fonts == null ? null : fonts.getFont(InterfaceFonts.NORMAL);

        if (font == null) {
            return 0;
        }

        float scale = height / font.getTextHeight(text);

        return font.measure(text, true) * scale;
    }

    /**
     * Draws a single line of text with its top at the given coordinate in the shared {@code font10} (slot {@link InterfaceFonts#NORMAL}), scaled to
     * the requested text height.
     * <p>
     * The glyphs are the {@code .fnt} bitmaps or the TrueType chain of the locale, as for the in-game text.
     *
     * @param text   the text
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param height the text height in pixels
     * @param color  the packed {@code 0xRRGGBBAA} colour
     * @return the pen position after the text
     */
    public float drawText(@NotNull String text, float x, float y, float height, int color) {
        InterfaceFonts fonts = this.textFonts;
        InterfaceFont font = fonts == null ? null : fonts.getFont(InterfaceFonts.NORMAL);

        if (font == null || text.isEmpty()) {
            return x;
        }

        float scale = height / font.getTextHeight(text);

        return font.draw(this, text, x, y, color, TextStyle.builder(font.getDefaultStyle()).setScale(scale).build());
    }


    /**
     * Disposes resources: releases the canvas's own programs, buffers and textures. Closing again does nothing.
     */
    @Override
    public void close() {
        this.canvas.close();
    }
}
