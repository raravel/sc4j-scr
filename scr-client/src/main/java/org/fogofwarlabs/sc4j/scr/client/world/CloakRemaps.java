package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

/**
 * Keeps the viewer's cloak remaps of the images of units with a cloak status. The game state keeps the shared cloak draw functions; the viewer
 * draws the seen or the unseen variant of them. A unit takes a remap when its detection changes for a player of the view, when it takes a cloak
 * status (its detection then counts as changed for every player), and when the players of the view change. A seen remap of a unit that is not
 * burrowed turns its images with the normal draw function into the seen cloaked variant, a seen remap of a burrowed unit turns them back, and an
 * unseen remap draws a remapped image in the unseen cloaked variant. An image made after the last remap keeps the normal draw function.
 */
final class CloakRemaps {
    /**
     * The key of an untracked unit or an image without a remap; a key is the generation plus one.
     */
    private static final int NO_KEY = 0;

    /**
     * Per unit pool slot: the key of the tracked unit, and its detection flags and view players at the last remap check.
     */
    private int @NotNull [] unitKeys;
    private int @NotNull [] detectionFlags;
    private int @NotNull [] viewMasks;

    /**
     * Per image pool slot: the key of an image the last seen remap turned into the cloaked variant.
     */
    private int @NotNull [] imageKeys;

    /**
     * Creates a {@link CloakRemaps} instance that tracks no unit yet.
     */
    CloakRemaps() {
        this.unitKeys       = new int[0];
        this.detectionFlags = new int[0];
        this.viewMasks      = new int[0];

        this.imageKeys = new int[0];
    }

    /**
     * Tests whether a unit with a cloak status takes a remap and keeps its detection for the next test. A unit not tracked yet takes one, as a unit
     * that takes a cloak status does; a tracked unit takes one when the players of the view changed, or when its detection changed for a player
     * of the view or from the undetected value ({@link Unit#DETECTION_FLAGS_UNDETECTED}).
     *
     * @param unitIndex      the unit's pool slot
     * @param unitGeneration the unit's generation
     * @param detectionFlags the players that detect the unit
     * @param viewMask       the players whose vision the view shows
     * @return {@code true} if the unit takes a remap, {@code false} otherwise
     */
    boolean checkRemap(int unitIndex, int unitGeneration, int detectionFlags, int viewMask) {
        if (unitIndex >= this.unitKeys.length) {
            int capacity = Math.max(unitIndex + 1, this.unitKeys.length * 2);

            this.unitKeys       = Arrays.copyOf(this.unitKeys, capacity);
            this.detectionFlags = Arrays.copyOf(this.detectionFlags, capacity);
            this.viewMasks      = Arrays.copyOf(this.viewMasks, capacity);
        }

        int key = unitGeneration + 1;
        int previous = this.detectionFlags[unitIndex];
        boolean changed = previous != detectionFlags &&
                          (previous == Unit.DETECTION_FLAGS_UNDETECTED || ((previous ^ detectionFlags) & viewMask) != 0);
        boolean remap = this.unitKeys[unitIndex] != key || this.viewMasks[unitIndex] != viewMask || changed;

        this.unitKeys[unitIndex]       = key;
        this.detectionFlags[unitIndex] = detectionFlags;
        this.viewMasks[unitIndex]      = viewMask;

        return remap;
    }

    /**
     * Stops tracking a unit without a cloak status.
     *
     * @param unitIndex      the unit's pool slot
     * @param unitGeneration the unit's generation
     * @return {@code true} if the unit was tracked, {@code false} otherwise
     */
    boolean forget(int unitIndex, int unitGeneration) {
        if (unitIndex >= this.unitKeys.length || this.unitKeys[unitIndex] != unitGeneration + 1) {
            return false;
        }

        this.unitKeys[unitIndex] = NO_KEY;

        return true;
    }

    /**
     * Remaps the images of a sprite. An image with the normal draw function turns into the seen cloaked variant in a seen remap of a sprite that
     * is not burrowed and back in a seen remap of a burrowed sprite; an unseen remap keeps it. Every other image loses its remap.
     *
     * @param images   the images of the sprite
     * @param seen     whether a player of the view detects the unit
     * @param burrowed whether the sprite is burrowed
     */
    void remap(@NotNull List<SpriteImage> images, boolean seen, boolean burrowed) {
        for (SpriteImage image : images) {
            if (image.getModifier() != SpriteImage.MODIFIER_NORMAL || seen && burrowed) {
                this.setRemapped(image, false);
            } else if (seen) {
                this.setRemapped(image, true);
            }
        }
    }

    /**
     * Drops the remap of every image of a sprite whose draw function left the normal one, or of every image.
     *
     * @param images the images of the sprite
     * @param all    whether every image loses its remap
     */
    void clear(@NotNull List<SpriteImage> images, boolean all) {
        for (SpriteImage image : images) {
            if (all || image.getModifier() != SpriteImage.MODIFIER_NORMAL) {
                this.setRemapped(image, false);
            }
        }
    }

    /**
     * Tests whether an image with the normal draw function is drawn in a cloaked variant: the last seen remap of its unit turned it.
     *
     * @param image the image
     * @return {@code true} if the image is remapped, {@code false} otherwise
     */
    boolean isRemapped(@NotNull SpriteImage image) {
        int index = image.getIndex();

        return image.getModifier() == SpriteImage.MODIFIER_NORMAL && index >= 0 && index < this.imageKeys.length &&
               this.imageKeys[index] == image.getPool().getGeneration(index) + 1;
    }

    private void setRemapped(@NotNull SpriteImage image, boolean remapped) {
        int index = image.getIndex();

        if (index < 0) {
            return;
        }

        if (index >= this.imageKeys.length) {
            if (!remapped) {
                return;
            }

            this.imageKeys = Arrays.copyOf(this.imageKeys, Math.max(index + 1, this.imageKeys.length * 2));
        }

        this.imageKeys[index] = remapped ? image.getPool().getGeneration(index) + 1 : NO_KEY;
    }
}
