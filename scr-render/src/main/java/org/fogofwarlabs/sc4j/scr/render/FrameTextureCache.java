package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Caches frame textures by a {@code long} frame key without boxing the key: an open-addressing table with linear probing. An empty slot holds no
 * texture.
 */
final class FrameTextureCache {
    /**
     * The initial number of slots, a power of two.
     */
    private static final int INITIAL_CAPACITY = 64;
    /**
     * The table doubles its slots once more than one slot in {@link #LOAD_DIVISOR} holds a texture.
     */
    private static final int CAPACITY_GROWTH = 2;
    private static final int LOAD_DIVISOR = 2;

    /**
     * The shift that folds the upper half of a key hash into its lower half, as {@link java.util.HashMap} spreads its hashes.
     */
    private static final int HASH_SPREAD_SHIFT = 16;

    private static int getHash(long key) {
        int hash = Long.hashCode(key);

        return hash ^ (hash >>> HASH_SPREAD_SHIFT);
    }


    private long @NotNull [] keys;
    private @Nullable Texture @NotNull [] textures;
    private int size;

    /**
     * Creates an empty {@link FrameTextureCache} instance.
     */
    FrameTextureCache() {
        this.keys     = new long[INITIAL_CAPACITY];
        this.textures = new Texture[INITIAL_CAPACITY];
        this.size     = 0;
    }

    /**
     * @param key the frame key
     * @return the cached texture of the key, or {@code null} if none is cached
     */
    @Nullable Texture getTexture(long key) {
        int mask = this.keys.length - 1;

        for (int slot = getHash(key) & mask; this.textures[slot] != null; slot = (slot + 1) & mask) {
            if (this.keys[slot] == key) {
                return this.textures[slot];
            }
        }

        return null;
    }

    /**
     * Caches the texture of a key that has no cached texture yet.
     *
     * @param key     the frame key
     * @param texture the texture, owned by the cache
     */
    void putTexture(long key, @NotNull Texture texture) {
        if ((this.size + 1) * LOAD_DIVISOR > this.keys.length) {
            this.grow();
        }

        this.insert(key, texture);
        this.size++;
    }

    private void grow() {
        long[] oldKeys = this.keys;
        Texture[] oldTextures = this.textures;

        this.keys     = new long[oldKeys.length * CAPACITY_GROWTH];
        this.textures = new Texture[oldTextures.length * CAPACITY_GROWTH];

        for (int slot = 0; slot < oldTextures.length; slot++) {
            Texture texture = oldTextures[slot];

            if (texture != null) {
                this.insert(oldKeys[slot], texture);
            }
        }
    }

    private void insert(long key, @NotNull Texture texture) {
        int mask = this.keys.length - 1;
        int slot = getHash(key) & mask;

        while (this.textures[slot] != null) {
            slot = (slot + 1) & mask;
        }

        this.keys[slot]     = key;
        this.textures[slot] = texture;
    }

    /**
     * Closes every cached texture. The cache is not used afterwards.
     */
    void closeTextures() {
        for (Texture texture : this.textures) {
            if (texture != null) {
                texture.close();
            }
        }
    }
}
