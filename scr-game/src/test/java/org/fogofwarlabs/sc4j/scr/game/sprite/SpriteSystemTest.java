package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.CombinedSnapshotPart;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Checks that a game's sprite and image storage are the slots of its engine sprite and image pools, its secondary sprite effect storage the slots
 * of its local engine pool, and that the state snapshot of the sprite system with the images, sprites and sprite effects restores a running game to
 * an equal state hash, also after each following frame.
 */
final class SpriteSystemTest {
    /**
     * The sprite capacity the world initialization establishes.
     */
    private static final int SPRITE_CAPACITY = 4;
    /**
     * The image capacity the world initialization establishes.
     */
    private static final int IMAGE_CAPACITY = 6;
    /**
     * The number of entries a free-list commit adds to each pool.
     */
    private static final int EXPANSION_COUNT = 2;

    /**
     * The random seed of the game.
     */
    private static final int SEED = 0;
    /**
     * The pool limits of the game with local pools, in native field order: images, sprites, sprite effects, units, bullets, orders and secondary
     * sprite effects.
     */
    private static final int @NotNull [] LIMITS = {16, 8, 4, 8, 4, 8, 3};
    /**
     * The life of the allocated secondary sprite effect: a fog sprite's unit type.
     */
    private static final int FOG_SPRITE_LIFE = 0x6A;

    /**
     * Creates the snapshot part of the sprite storage of a game: every image, sprite and sprite effect, then the sprite system, whose snapshot
     * side resolves the references between them.
     *
     * @param game the game
     * @return the created snapshot part
     */
    private static @NotNull CombinedSnapshotPart createSnapshotPart(@NotNull Game game) {
        SpriteSystem sprites = game.getSpriteSystem();
        SpriteImagePool images = sprites.requireImagePool();
        SpritePool spritePool = sprites.requireSpritePool();
        SpriteEffectPool spriteEffects = sprites.getSpriteEffectPool();
        List<SnapshotContributor> parts = new ArrayList<>();

        Assertions.assertNotNull(spriteEffects);

        for (int poolIndex = 0; poolIndex < images.getCapacity(); poolIndex++) {
            parts.add(images.getImage(poolIndex));
        }

        for (int poolIndex = 0; poolIndex < spritePool.getCapacity(); poolIndex++) {
            parts.add(spritePool.getSprite(poolIndex));
        }

        for (int poolIndex = 0; poolIndex < spriteEffects.getCapacity(); poolIndex++) {
            parts.add(spriteEffects.getSpriteEffect(poolIndex));
        }

        parts.add(sprites);

        return new CombinedSnapshotPart(parts);
    }

    @Test
    void the_sprite_and_image_storage_of_a_game_are_the_slots_of_its_engine_sprite_and_image_pools() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), SEED);
        SpriteSystem sprites = game.getSpriteSystem();
        EntityPool<Sprite> spriteSlots = game.getEngineGame().getPool(Sprite.KIND);
        EntityPool<SpriteImage> imageSlots = game.getEngineGame().getPool(SpriteImage.KIND);

        Assertions.assertEquals(0, spriteSlots.getCapacity(), "The pools stay empty until the world establishes their capacities.");
        Assertions.assertEquals(0, imageSlots.getCapacity());

        sprites.initializeSpritePool(SPRITE_CAPACITY);
        sprites.initializeImagePool(IMAGE_CAPACITY);

        SpritePool spritePool = sprites.requireSpritePool();
        SpriteImagePool imagePool = sprites.requireImagePool();
        Sprite sprite = spritePool.allocate();
        SpriteImage image = imagePool.allocate();

        Assertions.assertEquals(SPRITE_CAPACITY, spriteSlots.getCapacity());
        Assertions.assertEquals(IMAGE_CAPACITY, imageSlots.getCapacity());
        Assertions.assertNotNull(sprite);
        Assertions.assertNotNull(image);
        Assertions.assertSame(spriteSlots.get(sprite.getIndex()), sprite);
        Assertions.assertSame(imageSlots.get(image.getIndex()), image);
        Assertions.assertTrue(spriteSlots.isAllocated(sprite.getIndex()));
        Assertions.assertTrue(imageSlots.isAllocated(image.getIndex()));

        spritePool.expandFreeList(EXPANSION_COUNT);
        imagePool.expandFreeList(EXPANSION_COUNT);

        Assertions.assertEquals(SPRITE_CAPACITY + EXPANSION_COUNT + 1, spriteSlots.getCapacity());
        Assertions.assertEquals(IMAGE_CAPACITY + EXPANSION_COUNT + 1, imageSlots.getCapacity());
        Assertions.assertSame(imageSlots, imagePool.getVisualState().getPool());
    }

    @Test
    void the_secondary_sprite_effects_of_a_game_are_the_slots_of_its_local_engine_pool() {
        Game game = Game.create(new GameSetup.Builder(null, new GameMap(1, 1, 0, new int[1]), SEED).setLimits(LIMITS).build());
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        SpriteEffectPool secondaryPool = game.getSpriteSystem().requireSecondarySpriteEffectPool();
        long hash = engineGame.computeStateHash();

        Assertions.assertEquals(StateScope.LOCAL, engineGame.getPoolScope(SpriteEffect.SECONDARY_KIND));
        Assertions.assertEquals(StateScope.SHARED, engineGame.getPoolScope(SpriteEffect.KIND));
        Assertions.assertEquals(LIMITS[GameSetup.SECONDARY_SPRITE_EFFECT_LIMIT], secondaryPool.getCapacity());

        SpriteEffect spriteEffect = secondaryPool.allocate(false);

        Assertions.assertNotNull(spriteEffect);

        spriteEffect.setLife(FOG_SPRITE_LIFE);

        Assertions.assertSame(engineGame.getPool(SpriteEffect.SECONDARY_KIND).get(spriteEffect.getIndex()), spriteEffect);
        Assertions.assertEquals(hash, engineGame.computeStateHash(), "The local pool stays out of the engine state hash.");
    }

    @RequiresInstallation
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        Function<Game, CombinedSnapshotPart> part = SpriteSystemTest::createSnapshotPart;

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, part, SnapshotRoundTripScenario.copyFromLaterGame(gameData, part));
        }
    }
}
