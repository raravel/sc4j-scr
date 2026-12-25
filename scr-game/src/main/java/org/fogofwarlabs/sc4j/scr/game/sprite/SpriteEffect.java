package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Retains a standalone animated sprite and its pooled effect lifetime storage.
 * <p>
 * The sprite effect is an engine {@link Entity} of a sprite effect pool ({@link #KIND}, or {@link #SECONDARY_KIND} for the fog sprites): its index
 * is the pool index. In the shared pool ({@link #KIND}) the snapshot and the state hash of the sprite effect are its life, and its sprite is a
 * reference the SC:R state hash and saved games carry and the pool's snapshot side writes ({@link SpriteEffectPool#writeSnapshot}); the local
 * pool ({@link #SECONDARY_KIND}) stays out of both state hashes and the shared part of the snapshot; the local section of the snapshot and saved
 * games carry it.
 */
public final class SpriteEffect extends Entity {
    /**
     * The entity kind of the sprite effects: the slots of a game's sprite effect pool ({@link SpriteEffectPoolLayout#INSTANCE}).
     */
    public static final @NotNull EntityKind<SpriteEffect> KIND = new EntityKind<>("sprite-effects", SpriteEffect::new);
    /**
     * The entity kind of the secondary sprite effects, which keep the fog sprites that follow the local player's vision: the slots of a game's local
     * secondary sprite effect pool ({@link SpriteEffectPoolLayout#SECONDARY}).
     */
    public static final @NotNull EntityKind<SpriteEffect> SECONDARY_KIND = new EntityKind<>("secondary-sprite-effects", SpriteEffect::new);

    private @Nullable Sprite sprite;
    private int life;

    /**
     * Creates a {@link SpriteEffect} instance for one zeroed pool slot without a sprite.
     *
     * @param poolIndex the storage index the owning pool assigns
     */
    SpriteEffect(int poolIndex) {
        super(poolIndex);

        this.sprite = null;
        this.life   = 0;
    }

    /**
     * @return the storage index assigned by its owning pool: the entity index
     */
    public int getPoolIndex() {
        return this.getIndex();
    }

    /**
     * @return the retained sprite, or {@code null} if the slot has none
     */
    public @Nullable Sprite getSpriteOrNull() {
        return this.sprite;
    }

    /**
     * @return the sprite
     * @throws IllegalStateException if the slot has no sprite
     */
    public @NotNull Sprite getSprite() {
        if (this.sprite == null) {
            throw Exceptions.newIllegalStateException("The sprite effect storage has no sprite.");
        }

        return this.sprite;
    }

    /**
     * @return the retained life DWORD
     */
    public int getLife() {
        return this.life;
    }

    /**
     * Sets the sprite; only the owning pool attaches and clears it.
     *
     * @param sprite the sprite, or {@code null}
     */
    void setSprite(@Nullable Sprite sprite) {
        this.sprite = sprite;
    }

    /**
     * Sets the life DWORD; a remembered fog sprite keeps its unit type in the low WORD.
     *
     * @param life the life DWORD
     */
    public void setLife(int life) {
        this.life = life;
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the life DWORD.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.life);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only the fields of this entity.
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
     * Writes the life DWORD.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.life);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.life = reader.readInt();
    }
}
