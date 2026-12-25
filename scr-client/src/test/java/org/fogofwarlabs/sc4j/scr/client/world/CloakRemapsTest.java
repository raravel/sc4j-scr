package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImagePool;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;

/**
 * Verifies when a unit with a cloak status takes a cloak remap and which images of its sprite the remap turns into a cloaked variant.
 */
final class CloakRemapsTest {
    private static final int IMAGE_CAPACITY = 8;

    private static final int UNIT_INDEX = 5;
    private static final int UNIT_GENERATION = 2;

    private static final int OWNER_VIEW_MASK = 0x01;
    private static final int OTHER_VIEW_MASK = 0x02;
    private static final int BOTH_VIEW_MASK = OWNER_VIEW_MASK | OTHER_VIEW_MASK;

    private static final int CLOAK_VIEW_VISIBLE = 1;
    private static final int CLOAK_VIEW_HIDDEN = 2;

    private static @NotNull SpriteImage allocateImage(@NotNull SpriteImagePool pool, int modifier) {
        SpriteImage image = Objects.requireNonNull(pool.allocate());

        image.setModifier(modifier);

        return image;
    }

    @Test
    void check_remap_should_follow_the_detection_of_the_view_players_and_the_view_players() {
        CloakRemaps remaps = new CloakRemaps();

        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, OWNER_VIEW_MASK, OWNER_VIEW_MASK), "a unit that takes a cloak status");
        Assertions.assertFalse(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, OWNER_VIEW_MASK, OWNER_VIEW_MASK), "no change");
        Assertions.assertFalse(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, BOTH_VIEW_MASK, OWNER_VIEW_MASK), "a change for another player");
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, OTHER_VIEW_MASK, OWNER_VIEW_MASK), "the view player lost detection");
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, OTHER_VIEW_MASK, BOTH_VIEW_MASK), "the view players changed");
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, Unit.DETECTION_FLAGS_UNDETECTED, BOTH_VIEW_MASK));
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION, 0, BOTH_VIEW_MASK), "a change from the undetected value");
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION + 1, 0, 0), "another unit in the slot");
        Assertions.assertTrue(remaps.forget(UNIT_INDEX, UNIT_GENERATION + 1));
        Assertions.assertFalse(remaps.forget(UNIT_INDEX, UNIT_GENERATION + 1));
        Assertions.assertTrue(remaps.checkRemap(UNIT_INDEX, UNIT_GENERATION + 1, 0, 0), "a unit that takes a cloak status again");
    }

    @Test
    void seen_remap_should_turn_the_normal_images_of_the_moment_and_leave_an_overlay_made_later() {
        CloakRemaps remaps = new CloakRemaps();
        SpriteImagePool pool = new SpriteImagePool(IMAGE_CAPACITY);
        SpriteImage body = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);
        SpriteImage cloaked = allocateImage(pool, SpriteImage.MODIFIER_CLOAKED);

        remaps.remap(List.of(body, cloaked), true, false);

        SpriteImage overlay = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);

        remaps.clear(List.of(body, cloaked, overlay), false);

        Assertions.assertTrue(remaps.isRemapped(body));
        Assertions.assertFalse(remaps.isRemapped(cloaked), "a cloaked image draws its own variant");
        Assertions.assertFalse(remaps.isRemapped(overlay));
        Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_CLOAKED,
                                WorldSceneExtraction.getViewModifier(body.getModifier(), CLOAK_VIEW_VISIBLE, false, remaps.isRemapped(body)));
        Assertions.assertEquals(SpriteImage.MODIFIER_NORMAL,
                                WorldSceneExtraction.getViewModifier(overlay.getModifier(), CLOAK_VIEW_VISIBLE, false, remaps.isRemapped(overlay)),
                                "the owner sees the later overlay normally");
    }

    @Test
    void unseen_remap_should_keep_the_remap_and_a_seen_burrowed_remap_should_drop_it() {
        CloakRemaps remaps = new CloakRemaps();
        SpriteImagePool pool = new SpriteImagePool(IMAGE_CAPACITY);
        SpriteImage body = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);

        remaps.remap(List.of(body), true, false);
        remaps.remap(List.of(body), false, false);

        Assertions.assertTrue(remaps.isRemapped(body));
        Assertions.assertEquals(SpriteImage.MODIFIER_CLOAKED,
                                WorldSceneExtraction.getViewModifier(body.getModifier(), CLOAK_VIEW_HIDDEN, false, remaps.isRemapped(body)));

        remaps.remap(List.of(body), true, true);

        Assertions.assertFalse(remaps.isRemapped(body));
    }

    @Test
    void remap_should_end_when_the_draw_function_leaves_the_normal_one_or_the_image_is_made_again() {
        CloakRemaps remaps = new CloakRemaps();
        SpriteImagePool pool = new SpriteImagePool(IMAGE_CAPACITY);
        SpriteImage body = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);

        remaps.remap(List.of(body), true, false);
        body.setModifier(SpriteImage.MODIFIER_CLOAKING);
        remaps.clear(List.of(body), false);
        body.setModifier(SpriteImage.MODIFIER_NORMAL);

        Assertions.assertFalse(remaps.isRemapped(body), "an image cloaked again");

        remaps.remap(List.of(body), true, false);
        pool.recycle(body);

        SpriteImage again = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);

        while (again != body) {
            again = allocateImage(pool, SpriteImage.MODIFIER_NORMAL);
        }

        Assertions.assertFalse(remaps.isRemapped(again), "a new image in the slot");

        remaps.remap(List.of(again), true, false);
        remaps.clear(List.of(again), true);

        Assertions.assertFalse(remaps.isRemapped(again), "a unit without a cloak status");
    }
}
