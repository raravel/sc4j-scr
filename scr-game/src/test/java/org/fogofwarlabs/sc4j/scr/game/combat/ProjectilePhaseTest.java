package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayLimits;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrFlingyTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMapScenario;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.stream.IntStream;

/**
 * Checks the list updates, creation limits, miss chance, braking, creation, detonation and held bullets of {@link ProjectilePhase} and its bullets
 * as the slots of an engine projectile pool.
 */
final class ProjectilePhaseTest {
    /**
     * The bullet capacity of the extended limits.
     */
    private static final int EXTENDED_BULLET_CAPACITY = 400;
    /**
     * A bullet capacity whose eight tenths are not a whole number.
     */
    private static final int UNEVEN_BULLET_CAPACITY = 399;
    /**
     * The Halo Rockets creation limit of the classic bullet capacity.
     */
    private static final int CLASSIC_HALO_ROCKETS_LIMIT = 80;
    /**
     * The Halo Rockets creation limit of the extended bullet capacity.
     */
    private static final int EXTENDED_HALO_ROCKETS_LIMIT = 320;
    /**
     * The Halo Rockets creation limit of the uneven bullet capacity.
     */
    private static final int UNEVEN_HALO_ROCKETS_LIMIT = 319;
    /**
     * The length of the classic chain of the free-list commit in the Halo Rockets limit test.
     */
    private static final int COMMITTED_CHAIN_LENGTH = 10;

    /**
     * The state hash seed of the list update test.
     */
    private static final int STATE_HASH_SEED = 1;
    /**
     * The generation a restore gives the bullet storage.
     */
    private static final long RESTORED_GENERATION = 0x1_0000_0002L;
    /**
     * A target X outside the signed WORD the target field keeps, and a negative target Y.
     */
    private static final int WRAPPED_TARGET_X = 70000;
    private static final int NEGATIVE_TARGET_Y = -5;
    /**
     * A remaining time outside the BYTE the field keeps.
     */
    private static final int WRAPPED_REMAINING_TIME = 300;

    /**
     * The miss chance, out of {@code 256}, against a target on higher ground.
     */
    private static final int MISS_CHANCE_COVERED = 119;
    /**
     * The rows of the cover tile test: the cover tiles lie in row seven, the target stands past the right edge of row six and left of the left edge
     * of row eight.
     */
    private static final int ROW_SIX = 6;
    private static final int ROW_SEVEN = 7;
    private static final int ROW_EIGHT = 8;
    /**
     * The distance of the target position past a tile edge in the cover tile test.
     */
    private static final int IN_TILE_OFFSET = 5;

    /**
     * The order state of a moving bullet.
     */
    private static final int MOVE_STATE = 1;
    /**
     * The remaining lifetime of the braking bullet, which keeps it alive through the update.
     */
    private static final int BULLET_LIFETIME = 100;
    /**
     * The coordinate of the braking bullet's waypoint, far from its launch position.
     */
    private static final int FAR_WAYPOINT = 1000;
    /**
     * A speed whose square exceeds the signed DWORD range: its halt distance wraps to a negative DWORD.
     */
    private static final int OVERFLOWING_SPEED = 50000;
    private static final int OVERFLOWING_ACCELERATION = 1;
    /**
     * The speed after one braking update: {@link #OVERFLOWING_SPEED} less {@link #OVERFLOWING_ACCELERATION}.
     */
    private static final int BRAKED_SPEED = 49999;

    /**
     * The target position and heading a created bullet is given, and the order state of a dying bullet.
     */
    private static final int GIVEN_TARGET_X = 300;
    private static final int GIVEN_TARGET_Y = 260;
    private static final int GIVEN_HEADING = 96;
    private static final int DYING_STATE = 5;

    /**
     * A small bullet capacity, its native free-list order and the entries a free-list commit adds to it, with their order.
     */
    private static final int SMALL_BULLET_CAPACITY = 4;
    private static final int @NotNull [] SMALL_FREE_ORDER = {0, 3, 2, 1};
    private static final int ADDED_CHAIN_LENGTH = 2;
    private static final int @NotNull [] ADDED_FREE_ORDER = {4, 6, 5};

    /**
     * A heading outside the BYTE a bullet keeps.
     */
    private static final int WRAPPED_HEADING = 0x1FF;

    /**
     * The frames a held bullet stays held, and the most frames the released bullet takes to hit its target next to the source.
     */
    private static final int HELD_FRAMES = 30;
    private static final int RELEASED_FRAMES = 60;

    /**
     * The sprite effects that the iscripts of the aimed bullets may create.
     */
    private static final int SPRITE_EFFECT_CAPACITY = 16;

    private static int @NotNull [] readFreeOrder(ProjectilePhase.@NotNull Context context) {
        return IntStream.iterate(context.getFirstFree(), index -> index >= 0, context::getNext).toArray();
    }

    /**
     * Creates a Gemini Missiles bullet of the first unit of a duel game at the second unit.
     *
     * @param game the duel game ({@link CombatGameScenario#createDuelGame})
     * @param pool the unit pool of the game
     * @return the created bullet
     */
    private static ProjectilePhase.@NotNull Bullet createAimedBullet(@NotNull Game game, @NotNull UnitPool pool) {
        Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
        Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
        boolean active = game.getRandom().setActive(true);
        ProjectilePhase.Bullet bullet = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                         CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                         target, 0, 0,
                                                                         ProjectilePhase.WEAPON_FLINGY, source.getHeading(),
                                                                         CombatGameScenario.INSTRUCTION_LIMIT);

        game.getRandom().setActive(active);

        Assertions.assertNotNull(bullet);

        return bullet;
    }


    @Test
    void set_generation_should_restore_the_generation_of_the_context_and_of_a_bullet() {
        ProjectilePhase.Context context = new ProjectilePhase.Context();
        ProjectilePhase.Bullet bullet = context.getBullet(0);

        Assertions.assertEquals(0, context.getGeneration());

        context.setGeneration(RESTORED_GENERATION);
        bullet.setGeneration(RESTORED_GENERATION - 1);

        Assertions.assertEquals(RESTORED_GENERATION, context.getGeneration());
        Assertions.assertEquals(RESTORED_GENERATION - 1, bullet.getGeneration());
    }

    @Test
    void bullet_and_flingy_updates_require_established_lists_and_context() {
        ProjectilePhase.Context context = new ProjectilePhase.Context();

        Assertions.assertThrows(UnsupportedOperationException.class, () -> ProjectilePhase.updateEmptyBullets(context));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> ProjectilePhase.updateFlingies(context));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> ProjectilePhase.updateEmptyBullets(null));
    }

    @Test
    void bullet_and_flingy_updates_keep_established_empty_lists_unchanged() {
        ProjectilePhase.Context context = new ProjectilePhase.Context();

        context.initializeEmptyLists();

        int initialHash = context.computeStateHash(STATE_HASH_SEED);

        ProjectilePhase.updateEmptyBullets(context);
        ProjectilePhase.updateFlingies(context);

        Assertions.assertEquals(0, context.getActiveCount());
        Assertions.assertEquals(initialHash, context.computeStateHash(STATE_HASH_SEED));

        ProjectilePhase.updateEmptyBullets(context);
        ProjectilePhase.updateFlingies(context);

        Assertions.assertEquals(initialHash, context.computeStateHash(STATE_HASH_SEED));
    }

    @Test
    void get_halo_rockets_limit_should_take_eight_tenths_of_the_created_bullet_capacity() {
        ProjectilePhase.Context extended = new ProjectilePhase.Context(EXTENDED_BULLET_CAPACITY);

        Assertions.assertEquals(CLASSIC_HALO_ROCKETS_LIMIT, new ProjectilePhase.Context(ReplayLimits.CLASSIC_BULLET_CAPACITY).getHaloRocketsLimit());
        Assertions.assertEquals(UNEVEN_HALO_ROCKETS_LIMIT, new ProjectilePhase.Context(UNEVEN_BULLET_CAPACITY).getHaloRocketsLimit());
        Assertions.assertEquals(EXTENDED_HALO_ROCKETS_LIMIT, extended.getHaloRocketsLimit());

        extended.expandFreeList(COMMITTED_CHAIN_LENGTH);

        Assertions.assertEquals(EXTENDED_HALO_ROCKETS_LIMIT, extended.getHaloRocketsLimit(), "A free-list commit keeps the created capacity.");
    }

    @RequiresInstallation
    @Test
    void get_miss_chance_should_read_the_cover_tile_under_a_target_sprite_off_the_map() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameMap map = game.getMap();
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            Unit attacker = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            Sprite targetSprite = target.getSpriteOrNull();
            int firstTileOfRowSeven = ROW_SEVEN * map.getWidth();
            int lastTileOfRowSeven = firstTileOfRowSeven + map.getWidth() - 1;
            int pastRightEdgeX = map.getWidth() * TerrainTileset.TILE_SIZE + IN_TILE_OFFSET;
            int leftOfLeftEdgeX = -TerrainTileset.TILE_SIZE - IN_TILE_OFFSET;
            int rowSixY = ROW_SIX * TerrainTileset.TILE_SIZE + IN_TILE_OFFSET;
            int rowEightY = ROW_EIGHT * TerrainTileset.TILE_SIZE + IN_TILE_OFFSET;

            Assertions.assertNotNull(targetSprite);

            GameMapScenario.setFlags(map, firstTileOfRowSeven, map.getTileFlags(firstTileOfRowSeven) | MapTileFlags.PROVIDES_COVER);
            GameMapScenario.setFlags(map, lastTileOfRowSeven, map.getTileFlags(lastTileOfRowSeven) | MapTileFlags.PROVIDES_COVER);
            target.setPositionX(pastRightEdgeX);
            target.setPositionY(rowSixY);
            targetSprite.setX(pastRightEdgeX);
            targetSprite.setY(rowSixY);

            Assertions.assertEquals(MISS_CHANCE_COVERED, game.getProjectilePhase().getMissChance(attacker, target),
                                    "The column past the right edge of row six reads the first tile of row seven.");

            target.setPositionX(leftOfLeftEdgeX);
            target.setPositionY(rowEightY);
            targetSprite.setX(leftOfLeftEdgeX);
            targetSprite.setY(rowEightY);

            Assertions.assertEquals(MISS_CHANCE_COVERED, game.getProjectilePhase().getMissChance(attacker, target),
                                    "Column -1 of row eight reads the last tile of row seven.");
        }
    }

    @RequiresInstallation
    @Test
    void update_bullets_should_brake_when_the_wrapped_halt_distance_reaches_the_waypoint_unsigned() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(frame);
            Assertions.assertNotNull(pool);

            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            ProjectilePhase.Bullet bullet = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                             CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                             CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertNotNull(bullet);

            bullet.orderState    = MOVE_STATE;
            bullet.remainingTime = BULLET_LIFETIME;
            bullet.setMovementControl(ScrFlingyTypeView.MOVEMENT_CONTROL_FLINGY);
            bullet.setMovementFlags(0);
            bullet.setMovementDestinationX(FAR_WAYPOINT);
            bullet.setMovementDestinationY(FAR_WAYPOINT);
            bullet.setMovementWaypointX(FAR_WAYPOINT);
            bullet.setMovementWaypointY(FAR_WAYPOINT);
            bullet.setTopSpeed(OVERFLOWING_SPEED);
            bullet.setCurrentSpeed(OVERFLOWING_SPEED);
            bullet.setNextSpeed(OVERFLOWING_SPEED);
            bullet.setAcceleration(OVERFLOWING_ACCELERATION);

            game.getProjectilePhase().updateBullets(frame.getProjectiles(), CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertEquals(BRAKED_SPEED, bullet.getCurrentSpeed(),
                                    "The wrapped halt distance is compared with the waypoint distance unsigned.");
        }
    }

    @RequiresInstallation
    @Test
    void a_created_bullet_takes_the_next_generation_and_its_field_writes_keep_the_native_widths() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(frame);
            Assertions.assertNotNull(pool);

            ProjectilePhase.Context context = frame.getProjectiles();
            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            ProjectilePhase.Bullet first = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                            CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                            CombatGameScenario.INSTRUCTION_LIMIT);
            ProjectilePhase.Bullet second = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                             CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                             CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertNotNull(first);
            Assertions.assertNotNull(second);
            Assertions.assertTrue(first.isActive());
            Assertions.assertSame(first, context.getBullet(first.getPoolIndex()));
            Assertions.assertEquals(first.getGeneration() + 1, second.getGeneration());
            Assertions.assertEquals(ScrWeaponIds.GEMINI_MISSILES, first.getWeapon());
            Assertions.assertSame(source, first.getSourceUnit());

            context.setGeneration(RESTORED_GENERATION);

            ProjectilePhase.Bullet restored = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                               CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                               CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertNotNull(restored);
            Assertions.assertEquals(RESTORED_GENERATION + 1, restored.getGeneration(), "the next bullet continues from a restored generation");

            long hash = game.getEngineGame().computeStateHash();

            first.setTargetPosition(WRAPPED_TARGET_X, NEGATIVE_TARGET_Y);
            first.setRemainingTime(WRAPPED_REMAINING_TIME);

            Assertions.assertEquals((short) WRAPPED_TARGET_X, first.getTargetX());
            Assertions.assertEquals(NEGATIVE_TARGET_Y, first.getTargetY());
            Assertions.assertEquals(Byte.toUnsignedInt((byte) WRAPPED_REMAINING_TIME), first.getRemainingTime());
            Assertions.assertNotEquals(hash, game.getEngineGame().computeStateHash(), "the writes are game state");
        }
    }

    @RequiresInstallation
    @Test
    void create_with_the_source_inputs_should_create_the_bullet_the_source_gives() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            long[] hashes = new long[2];

            for (int run = 0; run < hashes.length; run++) {
                Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
                UnitPool pool = game.getUnitSystem().getUnitPool();

                Assertions.assertNotNull(pool);

                Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
                ProjectilePhase phase = game.getProjectilePhase();
                ProjectilePhase.Bullet bullet = run == 0
                                                ? phase.create(source, ScrWeaponIds.GEMINI_MISSILES, CombatGameScenario.FIRST_UNIT_X,
                                                               CombatGameScenario.FIRST_UNIT_Y, CombatGameScenario.INSTRUCTION_LIMIT)
                                                : phase.create(source, ScrWeaponIds.GEMINI_MISSILES, CombatGameScenario.FIRST_UNIT_X,
                                                               CombatGameScenario.FIRST_UNIT_Y, source.getOrderTargetUnit(),
                                                               (short) source.getOrderTargetX(), (short) source.getOrderTargetY(),
                                                               ProjectilePhase.WEAPON_FLINGY, source.getHeading(),
                                                               CombatGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNotNull(bullet);

                hashes[run] = game.getEngineGame().computeStateHash();
            }

            Assertions.assertEquals(hashes[0], hashes[1]);
        }
    }

    @RequiresInstallation
    @Test
    void create_should_take_the_given_target_flingy_and_heading() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            int otherFlingy = gameData.getWeaponTypes().getFlingyType(ScrWeaponIds.ARCLITE_SHOCK_CANNON);
            ProjectilePhase.Bullet atPosition = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                                 CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                                 null, GIVEN_TARGET_X, GIVEN_TARGET_Y,
                                                                                 otherFlingy, GIVEN_HEADING,
                                                                                 CombatGameScenario.INSTRUCTION_LIMIT);
            ProjectilePhase.Bullet atUnit = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                             CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                             target, GIVEN_TARGET_X, GIVEN_TARGET_Y,
                                                                             ProjectilePhase.WEAPON_FLINGY, GIVEN_HEADING,
                                                                             CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertNotNull(atPosition);
            Assertions.assertNotNull(atUnit);
            Assertions.assertNull(atPosition.getTargetUnit());
            Assertions.assertEquals(otherFlingy, atPosition.getFlingyType());
            Assertions.assertEquals(GIVEN_HEADING, atPosition.getHeading());
            Assertions.assertSame(target, atUnit.getTargetUnit());
            Assertions.assertEquals(gameData.getWeaponTypes().getFlingyType(ScrWeaponIds.GEMINI_MISSILES), atUnit.getFlingyType());
            Assertions.assertEquals(CombatGameScenario.SECOND_UNIT_X, atUnit.getTargetX(), "a target unit gives the target position");
        }
    }

    @RequiresInstallation
    @Test
    void detonate_should_start_the_death_and_apply_the_hit_at_once() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            int hitPoints = target.getHitPoints();
            boolean active = game.getRandom().setActive(true);
            ProjectilePhase.Bullet bullet = game.getProjectilePhase().create(source, ScrWeaponIds.GEMINI_MISSILES,
                                                                             CombatGameScenario.FIRST_UNIT_X, CombatGameScenario.FIRST_UNIT_Y,
                                                                             target, 0, 0,
                                                                             ProjectilePhase.WEAPON_FLINGY, source.getHeading(),
                                                                             CombatGameScenario.INSTRUCTION_LIMIT);

            game.getRandom().setActive(active);

            Assertions.assertNotNull(bullet);

            game.getProjectilePhase().detonate(bullet, CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertEquals(DYING_STATE, bullet.getState());
            Assertions.assertTrue(target.getHitPoints() < hitPoints, "the Death animation's damage command hits at once");

            int damaged = target.getHitPoints();

            game.getProjectilePhase().detonate(bullet, CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertEquals(damaged, target.getHitPoints(), "a dying bullet stays as it is");
        }
    }

    @RequiresInstallation
    @Test
    void update_bullets_should_skip_the_image_script_and_the_order_of_a_held_bullet() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(frame);
            Assertions.assertNotNull(pool);

            game.getSpriteSystem().initializeSpriteEffectPool(SPRITE_EFFECT_CAPACITY);

            ProjectilePhase.Bullet bullet = createAimedBullet(game, pool);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            Sprite sprite = bullet.getSprite();

            Assertions.assertNotNull(sprite);

            SpriteImage image = sprite.getMainImage();

            Assertions.assertNotNull(image);
            Assertions.assertFalse(bullet.isHeld(), "a created bullet starts released");

            int hitPoints = target.getHitPoints();
            int positionX = bullet.getPositionX();
            int positionY = bullet.getPositionY();
            int state = bullet.getState();
            int remainingTime = bullet.getRemainingTime();
            int programCounter = image.getProgramCounter();
            int wait = image.getWait();

            bullet.setHeld(true);

            for (int index = 0; index < HELD_FRAMES; index++) {
                game.getProjectilePhase().updateBullets(frame.getProjectiles(), CombatGameScenario.INSTRUCTION_LIMIT);
            }

            Assertions.assertTrue(bullet.isActive());
            Assertions.assertSame(sprite, bullet.getSprite());
            Assertions.assertEquals(positionX, bullet.getPositionX());
            Assertions.assertEquals(positionY, bullet.getPositionY());
            Assertions.assertEquals(state, bullet.getState());
            Assertions.assertEquals(remainingTime, bullet.getRemainingTime());
            Assertions.assertEquals(programCounter, image.getProgramCounter(), "the image script does not run");
            Assertions.assertEquals(wait, image.getWait());
            Assertions.assertEquals(hitPoints, target.getHitPoints(), "a held bullet does not hit");

            bullet.setHeld(false);

            for (int index = 0; index < RELEASED_FRAMES && target.getHitPoints() == hitPoints; index++) {
                game.getProjectilePhase().updateBullets(frame.getProjectiles(), CombatGameScenario.INSTRUCTION_LIMIT);
            }

            Assertions.assertTrue(target.getHitPoints() < hitPoints, "the released bullet goes on to its hit");
        }
    }

    @RequiresInstallation
    @Test
    void a_held_bullet_is_game_state_that_the_snapshot_keeps_and_a_new_bullet_of_its_entry_drops() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(frame);
            Assertions.assertNotNull(pool);

            game.getSpriteSystem().initializeSpriteEffectPool(SPRITE_EFFECT_CAPACITY);

            ProjectilePhase.Context context = frame.getProjectiles();
            ProjectilePhase.Bullet held = createAimedBullet(game, pool);
            ProjectilePhase.Bullet copy = createAimedBullet(game, pool);
            long hash = game.getEngineGame().computeStateHash();

            held.setHeld(true);

            Assertions.assertNotEquals(hash, game.getEngineGame().computeStateHash(), "the flag is game state");

            SystemSnapshotScenario.copySnapshot(held, copy);

            Assertions.assertTrue(copy.isHeld(), "the snapshot keeps the flag");

            copy.setHeld(false);
            held.setHeld(false);

            Assertions.assertEquals(hash, game.getEngineGame().computeStateHash(), "a game without held bullets keeps its hash");

            held.setHeld(true);

            // The dying bullet without a sprite is released at the next update, held or not.
            held.orderState = DYING_STATE;
            held.sprite     = null;

            game.getProjectilePhase().updateBullets(context, CombatGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertFalse(held.isActive());

            int entry = held.getPoolIndex();
            ProjectilePhase.Bullet reused = null;

            for (int index = 0; index < context.getCapacity() && reused == null; index++) {
                ProjectilePhase.Bullet created = createAimedBullet(game, pool);

                if (created.getPoolIndex() == entry) {
                    reused = created;
                }
            }

            Assertions.assertNotNull(reused);
            Assertions.assertFalse(reused.isHeld(), "a new bullet of the entry starts released");
        }
    }

    @Test
    void the_bullets_are_the_slots_of_an_engine_projectile_pool_in_the_native_free_order() {
        EntityAllocator<Projectile> allocator = BulletPoolLayout.createAllocator();
        ProjectilePhase.Context context = new ProjectilePhase.Context(allocator, SMALL_BULLET_CAPACITY);
        EntityPool<Projectile> pool = allocator.getPool();

        Assertions.assertEquals(SMALL_BULLET_CAPACITY, pool.getCapacity());

        for (int index = 0; index < SMALL_BULLET_CAPACITY; index++) {
            Assertions.assertSame(pool.get(index), context.getBullet(index));
            Assertions.assertEquals(index, context.getBullet(index).getIndex());
        }

        Assertions.assertArrayEquals(SMALL_FREE_ORDER, readFreeOrder(context));
        Assertions.assertSame(pool.getFirstFree(), context.getBullet(context.getFirstFree()));

        int first = context.expandFreeList(ADDED_CHAIN_LENGTH);

        Assertions.assertEquals(SMALL_BULLET_CAPACITY, first);
        Assertions.assertEquals(SMALL_BULLET_CAPACITY + ADDED_CHAIN_LENGTH + 1, pool.getCapacity());
        Assertions.assertArrayEquals(ADDED_FREE_ORDER, readFreeOrder(context));
        Assertions.assertSame(pool.getFirstFree(), context.getBullet(first));
        Assertions.assertThrows(IllegalStateException.class, () -> new ProjectilePhase.Context(allocator, SMALL_BULLET_CAPACITY));
    }

    @Test
    void the_bullets_keep_their_flingy_motion_in_the_columns_of_their_pool() {
        ProjectilePhase.Context context = new ProjectilePhase.Context(SMALL_BULLET_CAPACITY);
        ProjectilePhase.Bullet bullet = context.getBullet(1);

        bullet.setHeading(WRAPPED_HEADING);

        int first = context.expandFreeList(ADDED_CHAIN_LENGTH);

        Assertions.assertEquals(Byte.toUnsignedInt((byte) WRAPPED_HEADING), bullet.getHeading());
        Assertions.assertEquals(Byte.toUnsignedInt((byte) WRAPPED_HEADING), bullet.getFlingyMotion().getHeading(bullet.getIndex()));
        Assertions.assertEquals(0, context.getBullet(0).getHeading());
        Assertions.assertSame(bullet.getFlingyMotion(), context.getBullet(0).getFlingyMotion());
        Assertions.assertSame(bullet.getFlingyMotion(), context.getBullet(first).getFlingyMotion(), "an added bullet shares the columns");

        bullet.resetMotion();

        Assertions.assertEquals(0, bullet.getHeading());
        Assertions.assertNull(bullet.getMotionProfile());
    }

    @Test
    void bullets_that_a_growth_of_the_pool_adds_share_the_flingy_motion_columns() {
        EntityAllocator<Projectile> allocator = BulletPoolLayout.createAllocator();
        ProjectilePhase.Context context = new ProjectilePhase.Context(allocator, SMALL_BULLET_CAPACITY);
        ProjectilePhase.Bullet bullet = context.getBullet(0);

        allocator.grow(SMALL_BULLET_CAPACITY + ADDED_CHAIN_LENGTH);

        ProjectilePhase.Bullet added = context.getBullet(SMALL_BULLET_CAPACITY + ADDED_CHAIN_LENGTH - 1);

        added.setHeading(WRAPPED_HEADING);

        Assertions.assertSame(bullet.getFlingyMotion(), added.getFlingyMotion());
        Assertions.assertEquals(Byte.toUnsignedInt((byte) WRAPPED_HEADING), added.getHeading());
        Assertions.assertEquals(0, bullet.getHeading());
    }
}
