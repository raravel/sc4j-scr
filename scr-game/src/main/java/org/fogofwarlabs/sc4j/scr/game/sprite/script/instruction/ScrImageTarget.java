package org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecution;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Gives the iscript instructions of one game the image they run on: the image, its sprite, the unit context and the bounded
 * invocation of the current update, and through them the game.
 * <p>
 * The interpreter enters the image of each update before it runs and leaves it afterwards ({@link #enter}, {@link #leave}). An
 * instruction may start a nested update (an image it creates runs its Init script at once), which enters and leaves its own
 * image, so the entries form a stack and an instruction reads its image before it starts nested work.
 * <p>
 * The target is the {@link Animated} entity of every iscript context: the image of the current update. The iscript programs
 * hold only SC:R instructions, which act on the game through this target; the game registers no engine effect service for them.
 */
public final class ScrImageTarget implements Animated {
    /**
     * The number of nested updates the target holds before it grows.
     */
    private static final int INITIAL_DEPTH = 8;

    private final @NotNull Game game;

    private @Nullable SpriteImage image;
    private @Nullable Sprite sprite;
    private @Nullable Unit unit;
    private @Nullable IscriptExecution execution;

    private @Nullable SpriteImage @NotNull [] savedImages;
    private @Nullable Sprite @NotNull [] savedSprites;
    private @Nullable Unit @NotNull [] savedUnits;
    private @Nullable IscriptExecution @NotNull [] savedExecutions;
    private int depth;

    /**
     * Creates a {@link ScrImageTarget} instance for one game.
     *
     * @param game the game whose images the instructions run on
     */
    public ScrImageTarget(@NotNull Game game) {
        this.game = game;

        this.image     = null;
        this.sprite    = null;
        this.unit      = null;
        this.execution = null;

        this.savedImages     = new SpriteImage[INITIAL_DEPTH];
        this.savedSprites    = new Sprite[INITIAL_DEPTH];
        this.savedUnits      = new Unit[INITIAL_DEPTH];
        this.savedExecutions = new IscriptExecution[INITIAL_DEPTH];
        this.depth           = 0;
    }

    /**
     * @return the game whose images the instructions run on
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the iscript interpreter of the game
     */
    public @NotNull IscriptExecutor getExecutor() {
        return this.game.getIscriptExecutor();
    }

    /**
     * Returns the image of the current update.
     *
     * @return the image
     * @throws IllegalStateException if no update runs
     */
    public @NotNull SpriteImage getImage() {
        SpriteImage current = this.image;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No iscript update runs.");
        }

        return current;
    }

    /**
     * Returns the sprite of the image of the current update.
     *
     * @return the sprite
     * @throws IllegalStateException if no update runs
     */
    public @NotNull Sprite getSprite() {
        Sprite current = this.sprite;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No iscript update runs.");
        }

        return current;
    }

    /**
     * @return the unit context of the current update, or {@code null} for a unit-free animation or when no update runs
     */
    public @Nullable Unit getUnit() {
        return this.unit;
    }

    /**
     * @return the bounded invocation of the current update, or {@code null} for an unbounded update or when no update runs
     */
    public @Nullable IscriptExecution getExecution() {
        return this.execution;
    }

    /**
     * Returns whether an entity is the image of the current update.
     *
     * @param entity the entity
     * @return {@code true} if an update runs and the entity is its image, {@code false} otherwise
     */
    public boolean isCurrentImage(@NotNull Entity entity) {
        return this.image == entity;
    }

    /**
     * @return the animated entity
     * @throws IllegalStateException if no update runs
     */
    @Override
    public @NotNull Entity getEntity() {
        return this.getImage();
    }

    /**
     * @return the visual type the entity shows, or {@code null} for none
     * @throws IllegalStateException if no update runs
     */
    @Override
    public @Nullable VisualType getVisualType() {
        return this.getImage().getType();
    }

    /**
     * @return the frame the entity's visual shows
     * @throws IllegalStateException if no update runs
     */
    @Override
    public int getFrame() {
        return this.getImage().getFrameIndex();
    }


    /**
     * Enters the image of an update; the image stays current until the matching {@link #leave}, which makes the image of the
     * enclosing update current again.
     *
     * @param execution the bounded invocation, or {@code null} for an unbounded update
     * @param image     the image
     * @param sprite    the sprite the image belongs to
     * @param unit      the unit context, or {@code null}
     */
    public void enter(@Nullable IscriptExecution execution, @NotNull SpriteImage image, @NotNull Sprite sprite, @Nullable Unit unit) {
        int level = this.depth;

        if (level == this.savedImages.length) {
            int length = level * 2;

            this.savedImages     = Arrays.copyOf(this.savedImages, length);
            this.savedSprites    = Arrays.copyOf(this.savedSprites, length);
            this.savedUnits      = Arrays.copyOf(this.savedUnits, length);
            this.savedExecutions = Arrays.copyOf(this.savedExecutions, length);
        }

        this.savedImages[level]     = this.image;
        this.savedSprites[level]    = this.sprite;
        this.savedUnits[level]      = this.unit;
        this.savedExecutions[level] = this.execution;

        this.depth = level + 1;

        this.image     = image;
        this.sprite    = sprite;
        this.unit      = unit;
        this.execution = execution;
    }

    /**
     * Leaves the image of the update entered last, making the image of the enclosing update current again.
     *
     * @throws IllegalStateException if no update runs
     */
    public void leave() {
        if (this.depth == 0) {
            throw Exceptions.newIllegalStateException("No iscript update runs.");
        }

        int level = --this.depth;

        this.image     = this.savedImages[level];
        this.sprite    = this.savedSprites[level];
        this.unit      = this.savedUnits[level];
        this.execution = this.savedExecutions[level];

        this.savedImages[level]     = null;
        this.savedSprites[level]    = null;
        this.savedUnits[level]      = null;
        this.savedExecutions[level] = null;
    }

    /**
     * Shows a frame on the entity's visual. Changes nothing else and draws no random value.
     *
     * @param frame the frame number of the visual
     * @throws IllegalStateException if no update runs
     */
    @Override
    public void showFrame(int frame) {
        this.getImage().showFrame(frame);
    }
}
