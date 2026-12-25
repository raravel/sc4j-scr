package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Owns the sprite storage of one game: the image, sprite, sprite-effect and secondary sprite-effect pools and the sprite effect that startup
 * creates.
 * <p>
 * The pools are created with the established capacities and stay {@code null} until then. The image, sprite and sprite effect pools are the slots
 * of the game's engine image, sprite and sprite effect pools ({@link SpriteImagePoolLayout}, {@link SpritePoolLayout},
 * {@link SpriteEffectPoolLayout#INSTANCE}); the setup's limits establish them when the engine pools are created, otherwise world initialization
 * does. The image storage and the others are created in different orders because an image names its pool and a sprite or sprite effect does not:
 * the image storage exists before its engine pool, whose factory creates the images of the storage, and is bound to the pool when it is created and
 * established later; the sprite and sprite effect storages are created over the allocators of their engine pools once their capacities are
 * established.
 * <p>
 * The secondary sprite effects keep the fog sprites, which follow the local player's vision: they are the slots of the game's local engine pool
 * ({@link SpriteEffectPoolLayout#SECONDARY}), which the state hash and the shared part of the snapshot leave out; the local section of the
 * snapshot holds them ({@link #writeLocalSnapshot}), and a restore that leaves the local section unread rebuilds them
 * ({@link #rebuildSecondarySpriteEffects}); the setup's limits establish it when the engine pool is created. The view marks of the sprites,
 * which also follow the local player, are machine columns of the engine sprite pool ({@link SpriteViewMarks}); they exist before the pool,
 * because its sprites name them, and are bound to it when it is created ({@link #setSpriteAllocator}).
 * <p>
 * The SC:R game creates its sprite system with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * mixes the sprite state through this system. The fog sprites of the local vision take sprites and images from the shared pools in local order,
 * so the image and sprite pools and this system are of the machine's scope ({@link StateScope#MACHINE}): the full state hash and the snapshot
 * hold them, the shared state hash leaves them out. The engine game snapshots the slots and columns of the pools; this system's snapshot writes
 * the rest of the sprite state, the startup sprite effect and the snapshot sides of the pools ({@link #writeSnapshot}), and reads it after the
 * pools.
 */
public final class SpriteSystem implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the sprite system of an SC:R game.
     */
    public static final @NotNull SystemKey<SpriteSystem> KEY = SystemKey.of("scr-sprites", SpriteSystem.class);

    private @Nullable Game game;

    private @Nullable SpriteImagePool imageStorage;
    private @Nullable SpriteImagePool imagePool;

    private @Nullable EntityAllocator<Sprite> spriteAllocator;
    private @Nullable SpritePool spritePool;

    private @Nullable EntityAllocator<SpriteEffect> spriteEffectAllocator;
    private @Nullable SpriteEffectPool spriteEffectPool;

    private @Nullable EntityAllocator<SpriteEffect> secondarySpriteEffectAllocator;
    private @Nullable SpriteEffectPool secondarySpriteEffectPool;

    private @Nullable SpriteEffect startupSpriteEffect;

    /**
     * Whether the local section of a restore brought the secondary sprite effects back, so the restore's rebuild keeps them.
     */
    private boolean secondarySpriteEffectsRestored;

    private final @NotNull SpriteViewMarks spriteViewMarks;

    /**
     * Creates a {@link SpriteSystem} instance without storage, with view marks that are not bound to a sprite pool yet.
     */
    public SpriteSystem() {
        this.game = null;

        this.imageStorage = null;
        this.imagePool    = null;

        this.spriteAllocator = null;
        this.spritePool      = null;

        this.spriteEffectAllocator = null;
        this.spriteEffectPool      = null;

        this.secondarySpriteEffectAllocator = null;
        this.secondarySpriteEffectPool      = null;

        this.startupSpriteEffect = null;

        this.secondarySpriteEffectsRestored = false;

        this.spriteViewMarks = new SpriteViewMarks();
    }

    /**
     * @return the image pool, or {@code null} before {@link #initializeImagePool(int)} creates it
     */
    public @Nullable SpriteImagePool getImagePool() {
        return this.imagePool;
    }

    /**
     * Returns the image pool of an initialized world.
     *
     * @return the image pool
     * @throws UnsupportedOperationException if the image pool is not initialized
     */
    public @NotNull SpriteImagePool requireImagePool() {
        SpriteImagePool imagePool = this.imagePool;

        if (imagePool == null) {
            throw Exceptions.newUnsupportedOperationException("The image pool is not initialized.");
        }

        return imagePool;
    }

    /**
     * @return the sprite pool, or {@code null} before {@link #initializeSpritePool(int)} creates it
     */
    public @Nullable SpritePool getSpritePool() {
        return this.spritePool;
    }

    /**
     * Returns the sprite pool of an initialized world.
     *
     * @return the sprite pool
     * @throws UnsupportedOperationException if the sprite pool is not initialized
     */
    public @NotNull SpritePool requireSpritePool() {
        SpritePool spritePool = this.spritePool;

        if (spritePool == null) {
            throw Exceptions.newUnsupportedOperationException("The sprite pool is not initialized.");
        }

        return spritePool;
    }

    /**
     * @return the sprite effect pool, or {@code null} before {@link #initializeSpriteEffectPool(int)} creates it
     */
    public @Nullable SpriteEffectPool getSpriteEffectPool() {
        return this.spriteEffectPool;
    }

    /**
     * Returns the secondary sprite effect pool of the fog sprites of an initialized world.
     *
     * @return the secondary sprite effect pool
     * @throws UnsupportedOperationException if the secondary sprite effect pool is not initialized
     */
    public @NotNull SpriteEffectPool requireSecondarySpriteEffectPool() {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (secondaryPool == null) {
            throw Exceptions.newUnsupportedOperationException("The secondary sprite effect pool is not initialized.");
        }

        return secondaryPool;
    }

    /**
     * @return the sprite effect that startup created, or {@code null} before {@link #setStartupSpriteEffect(SpriteEffect)} retains it
     */
    public @Nullable SpriteEffect getStartupSpriteEffect() {
        return this.startupSpriteEffect;
    }

    /**
     * Sets the sprite effect that startup created, which is retained once.
     *
     * @param spriteEffect the created startup sprite effect
     * @throws IllegalStateException if a startup sprite effect is already retained
     */
    public void setStartupSpriteEffect(@NotNull SpriteEffect spriteEffect) {
        if (this.startupSpriteEffect != null) {
            throw Exceptions.newIllegalStateException("The startup sprite effect is already initialized.");
        }

        this.startupSpriteEffect = spriteEffect;
    }

    /**
     * @return the view marks of the sprites of the game's engine sprite pool, which the pool's factory gives every sprite ({@link SpritePoolLayout})
     */
    @NotNull SpriteViewMarks getSpriteViewMarks() {
        return this.spriteViewMarks;
    }


    /**
     * Sets the allocator of the game's empty engine sprite pool, when the engine game creates the pool ({@link SpritePoolLayout}), and binds the
     * view marks of the sprites to its columns; the sprite storage is created over it ({@link #initializeSpritePool}).
     *
     * @param spriteAllocator the allocator of the empty sprite pool
     * @throws IllegalStateException    if the sprite storage already has an allocator
     * @throws IllegalArgumentException if the pool lacks a column of the view marks ({@link SpriteViewMarks#COLUMNS})
     */
    public void setSpriteAllocator(@NotNull EntityAllocator<Sprite> spriteAllocator) {
        if (this.spriteAllocator != null || this.spritePool != null) {
            throw Exceptions.newIllegalStateException("Native sprite storage already has its slots.");
        }

        this.spriteViewMarks.bind(spriteAllocator.getPool());

        this.spriteAllocator = spriteAllocator;
    }

    /**
     * Sets the allocator of the game's empty engine sprite effect pool, when the engine game creates the pool
     * ({@link SpriteEffectPoolLayout#INSTANCE}); the sprite effect storage is created over it ({@link #initializeSpriteEffectPool}).
     *
     * @param spriteEffectAllocator the allocator of the empty sprite effect pool
     * @throws IllegalStateException if the sprite effect storage already has an allocator
     */
    public void setSpriteEffectAllocator(@NotNull EntityAllocator<SpriteEffect> spriteEffectAllocator) {
        if (this.spriteEffectAllocator != null || this.spriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native sprite effect storage already has its slots.");
        }

        this.spriteEffectAllocator = spriteEffectAllocator;
    }

    /**
     * Sets the allocator of the game's empty local secondary sprite effect pool, when the engine game creates the pool
     * ({@link SpriteEffectPoolLayout#SECONDARY}); the secondary sprite effect storage is created over it
     * ({@link #initializeSecondarySpriteEffectPool}).
     *
     * @param secondarySpriteEffectAllocator the allocator of the empty secondary sprite effect pool
     * @throws IllegalStateException if the secondary sprite effect storage already has an allocator
     */
    public void setSecondarySpriteEffectAllocator(@NotNull EntityAllocator<SpriteEffect> secondarySpriteEffectAllocator) {
        if (this.secondarySpriteEffectAllocator != null || this.secondarySpriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native secondary sprite effect storage already has its slots.");
        }

        this.secondarySpriteEffectAllocator = secondarySpriteEffectAllocator;
    }


    /**
     * Initializes the image pool with the established capacity: the image storage over the game's engine image pool.
     *
     * @param capacity the established runtime image capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the image pool is already initialized or the engine image pool is not laid out yet
     */
    public void initializeImagePool(int capacity) {
        if (this.imagePool != null) {
            throw Exceptions.newIllegalStateException("Native image storage is already initialized.");
        }

        SpriteImagePool pool = this.requireImageStorage();

        pool.establishCapacity(capacity);

        this.imagePool = pool;
    }

    /**
     * Initializes the sprite pool with the established capacity: over the allocator of the game's engine sprite pool.
     *
     * @param capacity the established runtime sprite capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the sprite pool is already initialized or the engine sprite pool does not exist yet
     */
    public void initializeSpritePool(int capacity) {
        if (this.spritePool != null) {
            throw Exceptions.newIllegalStateException("Native sprite storage is already initialized.");
        }

        EntityAllocator<Sprite> allocator = this.spriteAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine sprite pool of the game does not exist yet.");
        }

        this.spritePool = new SpritePool(allocator, capacity);
    }

    /**
     * Initializes the sprite effect pool with the established capacity: over the allocator of the game's engine sprite effect pool.
     *
     * @param capacity the established runtime sprite effect capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the sprite effect pool is already initialized or the engine sprite effect pool does not exist yet
     */
    public void initializeSpriteEffectPool(int capacity) {
        if (this.spriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native sprite effect storage is already initialized.");
        }

        EntityAllocator<SpriteEffect> allocator = this.spriteEffectAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine sprite effect pool of the game does not exist yet.");
        }

        this.spriteEffectPool = new SpriteEffectPool(allocator, capacity);
    }

    /**
     * Initializes the secondary sprite effect pool of the fog sprites with the established capacity: over the allocator of the game's local engine
     * secondary sprite effect pool.
     *
     * @param capacity the established runtime secondary sprite effect capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the secondary sprite effect pool is already initialized or its engine pool does not exist yet
     */
    public void initializeSecondarySpriteEffectPool(int capacity) {
        if (this.secondarySpriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native secondary sprite effect storage is already initialized.");
        }

        EntityAllocator<SpriteEffect> allocator = this.secondarySpriteEffectAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine secondary sprite effect pool of the game does not exist yet.");
        }

        this.secondarySpriteEffectPool = new SpriteEffectPool(allocator, capacity);
    }

    /**
     * Rebuilds the secondary sprite effects from the fog sprites of the sprite pool, after the game was restored from a snapshot: the restore brings
     * the sprite pool back with its fog sprites and, unless it read the local section ({@link #readLocalSnapshot}), leaves the local secondary pool
     * as it is. Every fog sprite has fog metadata, which the fog registration and the saved game reader write
     * ({@link SpritePool#registerFogMetadata}). Every secondary slot is cleared and free in ascending slot order ({@link SpriteEffectPool#clear},
     * {@link SpriteEffectPool#rebuildLists}), then every allocated sprite with fog metadata, in slot order, takes the free head with the unit type of
     * its metadata as life ({@link SpritePool#getFogUnitType}), while a slot is free. Nothing happens before the secondary pool exists; without a
     * sprite pool every secondary slot stays free. A restore whose local section brought the secondary sprite effects back keeps them as read.
     */
    public void rebuildSecondarySpriteEffects() {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (this.secondarySpriteEffectsRestored) {
            this.secondarySpriteEffectsRestored = false;

            return;
        }

        if (secondaryPool == null) {
            return;
        }

        secondaryPool.clear();
        secondaryPool.rebuildLists();

        SpritePool sprites = this.spritePool;

        if (sprites == null) {
            return;
        }

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            if (!sprites.isAllocated(poolIndex) || !sprites.hasFogMetadata(poolIndex)) {
                continue;
            }

            SpriteEffect spriteEffect = secondaryPool.allocate(false);

            if (spriteEffect == null) {
                return;
            }

            spriteEffect.setLife(sprites.getFogUnitType(poolIndex));
            secondaryPool.finishInitialization(spriteEffect, sprites.getSprite(poolIndex));
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads this part's state and the sprites and images, and changes only a scratch array of the sprite pool that nothing else reads.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the startup sprite effect ({@link SpriteEffectPool#writeSpriteEffect}), then for the sprite effect, sprite and image pools whether each
     * is created and its snapshot side: the ends of the active list and the sprites of the sprite effects ({@link SpriteEffectPool#writeSnapshot}),
     * the native capacity, the row lists and the image lists of the sprites ({@link SpritePool#writeSnapshot}), and the graphics and the sprites of
     * the images ({@link SpriteImagePool#writeSnapshot}). The slots and columns of the pools are the engine pools' part. The local pools stay out:
     * the secondary sprite effects, which the local section holds ({@link #writeLocalSnapshot}), and the selection images, which a restore rebuilds
     * from the restored game.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        SpriteEffectPool spriteEffects = this.spriteEffectPool;
        SpritePool sprites = this.spritePool;
        SpriteImagePool images = this.imagePool;

        SpriteEffectPool.writeSpriteEffect(writer, this.startupSpriteEffect);

        if (writer.writePresence(spriteEffects)) {
            spriteEffects.writeSnapshot(writer);
        }

        if (writer.writePresence(sprites)) {
            sprites.writeSnapshot(writer, images);
        }

        if (writer.writePresence(images)) {
            images.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the startup sprite effect and the snapshot sides of the pools, after the engine game read their slots and columns.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        SpriteEffectPool spriteEffects = this.spriteEffectPool;
        SpritePool sprites = this.spritePool;
        SpriteImagePool images = this.imagePool;

        this.startupSpriteEffect = SpriteEffectPool.readSpriteEffect(reader, spriteEffects);

        if (reader.readPresence(spriteEffects, "sprite effect pool")) {
            spriteEffects.readSnapshot(reader, sprites);
        }

        if (reader.readPresence(sprites, "sprite pool")) {
            sprites.readSnapshot(reader, images);
        }

        if (reader.readPresence(images, "image pool")) {
            Game attached = this.game;

            images.readSnapshot(reader, sprites, attached == null ? null : attached.getGameData());
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the secondary sprite effect pool is created, then its slots and its snapshot side ({@link SpriteEffectPool#writeLocalSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (writer.writePresence(secondaryPool)) {
            secondaryPool.writeLocalSnapshot(writer);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * Reads the slots and the snapshot side of the secondary sprite effect pool ({@link SpriteEffectPool#readLocalSnapshot}), after the shared
     * part read the sprite pool. The restore's rebuild keeps the read secondary sprite effects ({@link #rebuildSecondarySpriteEffects}).
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (reader.readPresence(secondaryPool, "secondary sprite effect pool")) {
            secondaryPool.readLocalSnapshot(reader, this.spritePool);

            this.secondarySpriteEffectsRestored = true;
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the slot of the startup sprite effect ({@code -1} for none), then for the sprite effect, sprite and image pools whether each is
     * created, its free list and slot state and the hashed fields of every slot. The secondary sprite effects and the selection images stay
     * out. The shared state hash leaves this system out: its sprite and image sections follow the fog sprites of the local vision.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        SpriteEffect startup = this.startupSpriteEffect;

        hash.mix(startup == null ? -1 : startup.getPoolIndex());

        this.contributeSpriteEffectHash(hash);
        this.contributeSpriteHash(hash);
        this.contributeImageHash(hash);
    }

    private void contributeSpriteEffectHash(@NotNull StateHash hash) {
        SpriteEffectPool spriteEffects = this.spriteEffectPool;

        hash.mixBoolean(spriteEffects != null);

        if (spriteEffects == null) {
            return;
        }

        hash.mix(spriteEffects.getCapacity());
        hash.mix(spriteEffects.getAllocatedCount());
        hash.mix(spriteEffects.getFirstFreeIndex());
        hash.mix(spriteEffects.getLastFreeIndex());
        hash.mix(spriteEffects.getFirstActiveIndex());
        hash.mix(spriteEffects.getLastActiveIndex());

        for (int poolIndex = 0; poolIndex < spriteEffects.getCapacity(); poolIndex++) {
            SpriteEffect spriteEffect = spriteEffects.getSpriteEffect(poolIndex);
            Sprite sprite = spriteEffect.getSpriteOrNull();

            hash.mix(spriteEffects.getPreviousIndex(poolIndex));
            hash.mix(spriteEffects.getNextIndex(poolIndex));
            hash.mixBoolean(spriteEffects.isAllocated(poolIndex));
            hash.mixBoolean(spriteEffects.isActive(poolIndex));
            hash.mix(spriteEffect.getLife());
            hash.mix(sprite == null ? -1 : sprite.getPoolIndex());
        }
    }

    private void contributeSpriteHash(@NotNull StateHash hash) {
        SpritePool sprites = this.spritePool;

        hash.mixBoolean(sprites != null);

        if (sprites == null) {
            return;
        }

        hash.mix(sprites.getCapacity());
        hash.mix(sprites.getFirstFreeIndex());
        hash.mix(sprites.getAllocatedCount());

        for (int rowIndex = 0; rowIndex < GameMap.MAXIMUM_DIMENSION; rowIndex++) {
            hash.mix(sprites.getFirstRowIndex(rowIndex));
            hash.mix(sprites.getLastRowIndex(rowIndex));
        }

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            Sprite sprite = sprites.getSprite(poolIndex);
            SpriteImage mainImage = sprite.getMainImage();

            hash.mixBoolean(sprites.isAllocated(poolIndex));
            hash.mix(sprites.getNextFreeIndex(poolIndex));
            hash.mix(sprites.getNextRowIndex(poolIndex));
            hash.mix(sprites.getPreviousRowIndex(poolIndex));
            hash.mix(sprites.getRowIndex(poolIndex));
            hash.mixBoolean(sprites.isRegistered(poolIndex));
            hash.mix(sprites.getRegistrationValue(poolIndex));
            hash.mix(sprite.getSpriteTypeId());
            hash.mix(sprite.getX());
            hash.mix(sprite.getY());
            hash.mix(sprite.getElevationLevel());
            hash.mix(sprite.getVisibilityFlags());
            hash.mix(sprite.getSharedFlags());
            hash.mix(sprite.getOwner());
            hash.mix(sprite.getWidth());
            hash.mix(sprite.getHeight());

            hash.mix(mainImage == null ? -1 : mainImage.getIndex());

            // The selection images come from their own pools and follow the local player; a save leaves them out too.
            int imageCount = 0;

            for (SpriteImage image : sprite.getImages()) {
                if (!SelectionImages.isSelectionImage(image)) {
                    imageCount++;
                }
            }

            hash.mix(imageCount);

            for (SpriteImage image : sprite.getImages()) {
                if (!SelectionImages.isSelectionImage(image)) {
                    hash.mix(image.getIndex());
                }
            }
        }
    }

    private void contributeImageHash(@NotNull StateHash hash) {
        SpriteImagePool images = this.imagePool;

        hash.mixBoolean(images != null);

        if (images == null) {
            return;
        }

        hash.mix(images.getCapacity());
        hash.mix(images.getFirstFreeIndex());
        hash.mix(images.getAllocatedCount());

        for (int poolIndex = 0; poolIndex < images.getCapacity(); poolIndex++) {
            SpriteImage image = images.getImage(poolIndex);

            hash.mix(images.getNextFreeIndex(poolIndex));
            hash.mixBoolean(images.isAllocated(poolIndex));
            hash.mix(image.getImageTypeId());
            hash.mixBoolean(image.hasGraphics());
            hash.mix(image.getScriptId());
            hash.mix(image.getColorRemappingIndex());
            hash.mix(image.getFrameIndex());
            hash.mix(image.getFrameIndexOffset());
            hash.mix(image.getOffsetX());
            hash.mix(image.getOffsetY());
            hash.mix(image.getFlags());
            hash.mix(image.getModifier());
            hash.mix(image.getModifierData1());
            hash.mix(image.getModifierData2());
            hash.mix(image.getAnimationType());
            hash.mix(image.getProgramCounter());
            hash.mix(image.getReturnAddress());
            hash.mix(image.getWait());
        }
    }

    /**
     * Creates the image storage of the game's engine image pool before that pool exists, when the layout creates the pool's factory
     * ({@link SpriteImagePoolLayout#createFactory}).
     *
     * @return the created image storage, not bound to its slots yet
     * @throws IllegalStateException if the image storage of the game already exists
     */
    @NotNull SpriteImagePool createImageStorage() {
        if (this.imageStorage != null || this.imagePool != null) {
            throw Exceptions.newIllegalStateException("Native image storage is already initialized.");
        }

        SpriteImagePool pool = new SpriteImagePool();

        this.imageStorage = pool;

        return pool;
    }

    /**
     * Returns the image storage of the game's engine image pool, which the layout created with the pool's factory.
     *
     * @return the image storage, whose capacity may not be established yet
     * @throws IllegalStateException if the engine image pool of the game is not laid out yet
     */
    @NotNull SpriteImagePool requireImageStorage() {
        SpriteImagePool pool = this.imageStorage;

        if (pool == null) {
            throw Exceptions.newIllegalStateException("The engine image pool of the game is not laid out yet.");
        }

        return pool;
    }
}
