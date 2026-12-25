package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicSpriteTableRegion;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Creates pooled sprites and images for tests that do not run the complete sprite creation, and finds instruction sequences in script
 * contents.
 */
public final class SpriteScenario {
    /**
     * The capacity of a one-slot pool.
     */
    private static final int SINGLE_SLOT_CAPACITY = 1;
    /**
     * The sprite capacity created for a game that has no sprite pool yet: the entry count of the classic sprite table.
     */
    private static final int GAME_SPRITE_POOL_CAPACITY = ClassicSpriteTableRegion.ENTRY_COUNT;
    /**
     * The image capacity created for a game that has no image pool yet.
     */
    private static final int GAME_IMAGE_POOL_CAPACITY = 512;

    /**
     * The owner player of the created sprites.
     */
    private static final int CREATED_SPRITE_OWNER = 0;
    /**
     * The sprite flags of the created sprites: none.
     */
    private static final int CREATED_SPRITE_FLAGS = 0;
    /**
     * The image flags of the created images: none.
     */
    private static final int CREATED_IMAGE_FLAGS = 0;
    /**
     * The draw function of the created images: the normal one.
     */
    private static final int NORMAL_MODIFIER = 0;

    /**
     * The first script content offset that {@link #findSequence} searches.
     */
    private static final int FIRST_SEARCH_OFFSET = 1;

    /**
     * Creates a {@link Sprite} instance in a new one-slot pool.
     *
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @return the created {@link Sprite} instance
     */
    public static @NotNull Sprite createSprite(int type, int horizontalPosition, int verticalPosition, int elevation) {
        return createSprite(new SpritePool(SINGLE_SLOT_CAPACITY), type, horizontalPosition, verticalPosition, elevation);
    }

    /**
     * Creates a {@link Sprite} instance at the requested index of a new pool; the slots the pool hands out first stay allocated.
     *
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @param poolIndex          the requested pool index
     * @return the created {@link Sprite} instance
     */
    public static @NotNull Sprite createSprite(int type, int horizontalPosition, int verticalPosition, int elevation, int poolIndex) {
        return createSprite(new SpritePool(poolIndex + 1), type, horizontalPosition, verticalPosition, elevation, poolIndex);
    }

    /**
     * Creates a {@link Sprite} instance in a pool, for example one {@link #createBoundPool} created.
     *
     * @param pool               the pool
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @return the created {@link Sprite} instance
     * @throws AssertionError if the pool is exhausted
     */
    public static @NotNull Sprite createSprite(@NotNull SpritePool pool, int type, int horizontalPosition, int verticalPosition, int elevation) {
        Sprite sprite = allocateSprite(pool);

        initializeSprite(sprite, type, horizontalPosition, verticalPosition, elevation);

        return sprite;
    }

    /**
     * Creates a {@link Sprite} instance at the requested index of a pool, for example one {@link #createBoundPool} created; the slots the pool
     * hands out first stay allocated.
     *
     * @param pool               the pool, whose capacity exceeds the requested pool index
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @param poolIndex          the requested pool index
     * @return the created {@link Sprite} instance
     * @throws AssertionError if the pool is exhausted before it hands out the requested pool index
     */
    public static @NotNull Sprite createSprite(@NotNull SpritePool pool, int type, int horizontalPosition, int verticalPosition, int elevation,
                                               int poolIndex) {
        Sprite sprite;

        do {
            sprite = allocateSprite(pool);
        } while (sprite.getPoolIndex() != poolIndex);

        initializeSprite(sprite, type, horizontalPosition, verticalPosition, elevation);

        return sprite;
    }

    /**
     * Creates a {@link Sprite} instance in the game's sprite pool ({@link #allocateSprite(Game)}) and attaches it to the row of its vertical
     * position.
     *
     * @param game               the game
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @return the created {@link Sprite} instance, allocated from the game's sprite pool
     * @throws AssertionError if the game's sprite pool is exhausted
     */
    public static @NotNull Sprite createSprite(@NotNull Game game, int type, int horizontalPosition, int verticalPosition, int elevation) {
        Sprite sprite = allocateSprite(game);

        initializeSprite(sprite, type, horizontalPosition, verticalPosition, elevation);

        int row = Math.max(0, Math.min((short) verticalPosition / TerrainTileset.TILE_SIZE, game.getMap().getHeight() - 1));

        game.getSpriteSystem().requireSpritePool().attachToRow(sprite, row);

        return sprite;
    }

    /**
     * Creates a {@link Sprite} instance for a unit of the game in the game's sprite pool ({@link #allocateSprite(Game)}) without attaching it to a
     * row.
     *
     * @param game               the game
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position
     * @param verticalPosition   the vertical position
     * @param elevation          the elevation level
     * @return the created {@link Sprite} instance, allocated from the game's sprite pool
     * @throws AssertionError if the game's sprite pool is exhausted
     */
    public static @NotNull Sprite createUnitSprite(@NotNull Game game, int type, int horizontalPosition, int verticalPosition, int elevation) {
        Sprite sprite = allocateSprite(game);

        initializeSprite(sprite, type, horizontalPosition, verticalPosition, elevation);

        return sprite;
    }

    /**
     * Allocates a {@link Sprite} instance from the game's sprite pool, which is created first with the classic sprite capacity
     * ({@link ClassicSpriteTableRegion#ENTRY_COUNT}) when the game has none, without initializing it or attaching it to a row.
     *
     * @param game the game
     * @return the allocated {@link Sprite} instance
     * @throws AssertionError if the game's sprite pool is exhausted
     */
    public static @NotNull Sprite allocateSprite(@NotNull Game game) {
        SpriteSystem sprites = game.getSpriteSystem();

        if (sprites.getSpritePool() == null) {
            sprites.initializeSpritePool(GAME_SPRITE_POOL_CAPACITY);
        }

        return allocateSprite(sprites.requireSpritePool());
    }

    private static @NotNull Sprite allocateSprite(@NotNull SpritePool pool) {
        Sprite sprite = pool.allocate();

        if (sprite == null) {
            throw Exceptions.newAssertionError("The fixture sprite pool is exhausted.");
        }

        return sprite;
    }

    private static void initializeSprite(@NotNull Sprite sprite, int type, int horizontalPosition, int verticalPosition, int elevation) {
        sprite.initializeNativeStorage(type, horizontalPosition, verticalPosition, CREATED_SPRITE_OWNER, false);
        sprite.setElevationLevel(elevation);
        sprite.setFlags(CREATED_SPRITE_FLAGS);
    }

    /**
     * Creates the {@link SpritePool} instance of a new game without game data ({@link SpriteSystem#initializeSpritePool}) and binds the sprite
     * links of a unit pool to it ({@link UnitPoolScenario#bindSprites}).
     *
     * @param units    the unit pool whose sprite links name the sprites of the created pool
     * @param capacity the positive capacity of the created pool
     * @return the created {@link SpritePool} instance
     * @throws IllegalStateException if the sprite links of the unit pool are bound to another pool
     */
    public static @NotNull SpritePool createBoundPool(@NotNull UnitPool units, int capacity) {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);

        game.getSpriteSystem().initializeSpritePool(capacity);
        UnitPoolScenario.bindSprites(units, game);

        return game.getSpriteSystem().requireSpritePool();
    }

    /**
     * Creates a {@link Unit} instance in the last slot of a new unit pool, as {@link UnitTestUtils#createUnit(int)} does, with a new sprite in a
     * one-slot pool bound to that unit pool ({@link #createBoundPool}).
     *
     * @param unitIndex          the positive slot index of the unit
     * @param type               the sprite type ID
     * @param horizontalPosition the horizontal position of the sprite
     * @param verticalPosition   the vertical position of the sprite
     * @param elevation          the elevation level of the sprite
     * @return the created {@link Unit} instance
     */
    public static @NotNull Unit createUnitWithSprite(int unitIndex, int type, int horizontalPosition, int verticalPosition, int elevation) {
        UnitPool units = new UnitPool(unitIndex);
        Unit unit = units.getUnit(unitIndex);

        unit.setSprite(createSprite(createBoundPool(units, SINGLE_SLOT_CAPACITY), type, horizontalPosition, verticalPosition, elevation));

        return unit;
    }

    /**
     * Creates a {@link SpriteImage} instance in a new one-slot pool.
     *
     * @param type             the image type ID
     * @param horizontalOffset the horizontal image offset
     * @param verticalOffset   the vertical image offset
     * @return the created {@link SpriteImage} instance
     */
    public static @NotNull SpriteImage createImage(int type, int horizontalOffset, int verticalOffset) {
        SpriteImage image = new SpriteImagePool(SINGLE_SLOT_CAPACITY).allocate();

        Assertions.assertNotNull(image);

        image.initializeNativeStorage(type, horizontalOffset, verticalOffset, CREATED_IMAGE_FLAGS, NORMAL_MODIFIER);

        return image;
    }

    /**
     * Creates a {@link SpriteImage} instance in the game's image pool, which is created first when the game has none.
     *
     * @param game             the game
     * @param type             the image type ID
     * @param horizontalOffset the horizontal image offset
     * @param verticalOffset   the vertical image offset
     * @return the created {@link SpriteImage} instance, allocated from the game's image pool
     * @throws AssertionError if the game's image pool is exhausted
     */
    public static @NotNull SpriteImage createImage(@NotNull Game game, int type, int horizontalOffset, int verticalOffset) {
        if (game.getSpriteSystem().getImagePool() == null) {
            game.getSpriteSystem().initializeImagePool(GAME_IMAGE_POOL_CAPACITY);
        }

        SpriteImagePool observedImagePool = game.getSpriteSystem().getImagePool();

        Assertions.assertNotNull(observedImagePool);

        SpriteImage image = observedImagePool.allocate();

        if (image == null) {
            throw Exceptions.newAssertionError("The fixture image pool is exhausted.");
        }

        image.initializeNativeStorage(type, horizontalOffset, verticalOffset, CREATED_IMAGE_FLAGS, NORMAL_MODIFIER);

        return image;
    }


    /**
     * Finds the first occurrence of a byte sequence in script contents, searching from offset {@code 1}.
     *
     * @param contents the script contents
     * @param sequence the bytes to find
     * @return the offset of the first match
     * @throws AssertionError if the contents do not contain the sequence
     */
    public static int findSequence(byte @NotNull [] contents, byte @NotNull [] sequence) {
        for (int offset = FIRST_SEARCH_OFFSET; offset <= contents.length - sequence.length; offset++) {
            int matched = 0;

            while (matched < sequence.length && contents[offset + matched] == sequence[matched]) {
                matched++;
            }

            if (matched == sequence.length) {
                return offset;
            }
        }

        throw Exceptions.newAssertionError("The installed script does not contain the required opcode byte fixture.");
    }


    private SpriteScenario() {
    }
}
