package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that {@link FrameTextureCache} returns the cached texture of each frame key and {@code null} for keys without one.
 */
final class FrameTextureCacheTest {
    /**
     * The positions of the frame, the relation and the flip in a frame key, as {@link ClassicSceneRenderer} packs them.
     */
    private static final int KEY_FRAME_SHIFT = 16;
    private static final int KEY_RELATION_SHIFT = 32;
    private static final int KEY_FLIP_SHIFT = 34;

    /**
     * The images, frames and relations of the cached keys: more keys than the initial table holds.
     */
    private static final int IMAGE_COUNT = 40;
    private static final int FRAME_COUNT = 17;
    private static final int RELATION_COUNT = 3;

    private static long createKey(int image, int frame, int relation, boolean flipped) {
        return (long) image | (long) frame << KEY_FRAME_SHIFT | (long) relation << KEY_RELATION_SHIFT | (flipped ? 1L << KEY_FLIP_SHIFT : 0);
    }


    @Test
    void get_texture_should_return_cached_textures_and_null_for_missing_keys() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(1, 1);
        FrameTextureCache cache = new FrameTextureCache();
        List<Texture> textures = new ArrayList<>();

        Assertions.assertNull(cache.getTexture(createKey(0, 0, 0, false)));

        for (int image = 0; image < IMAGE_COUNT; image++) {
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                for (int relation = 0; relation < RELATION_COUNT; relation++) {
                    Texture texture = device.createTexture(1, 1, TextureFormat.RGBA8, TextureSampling.NEAREST);

                    textures.add(texture);
                    cache.putTexture(createKey(image, frame, relation, frame % 2 == 0), texture);
                }
            }
        }

        int texture = 0;

        for (int image = 0; image < IMAGE_COUNT; image++) {
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                for (int relation = 0; relation < RELATION_COUNT; relation++) {
                    Assertions.assertSame(textures.get(texture++), cache.getTexture(createKey(image, frame, relation, frame % 2 == 0)));
                    Assertions.assertNull(cache.getTexture(createKey(image, frame, relation, frame % 2 != 0)));
                }
            }
        }

        Assertions.assertNull(cache.getTexture(createKey(IMAGE_COUNT, 0, 0, true)));
    }
}
