package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.CombinedSnapshotPart;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Checks the bullet launch, active count and bullet weapons of {@link ScrProjectileSystem} and the snapshot round trip of the system with its bullets.
 */
final class ScrProjectileSystemTest {
    /**
     * The map position of the source of the launched bullet, in pixels.
     */
    private static final int SOURCE_X = 3560;
    private static final int SOURCE_Y = 2160;
    /**
     * The map position of the target of the launched bullet, in pixels.
     */
    private static final int TARGET_X = 3624;
    private static final int TARGET_Y = 2160;

    /**
     * Creates the snapshot part of the bullet list of a game: every bullet, then the projectile system, whose snapshot side resolves the sprites
     * and units of the bullets.
     *
     * @param game the game
     * @return the created snapshot part
     */
    private static @NotNull CombinedSnapshotPart createSnapshotPart(@NotNull Game game) {
        GameFrame frame = game.getFrame();
        ProjectileSystem projectiles = game.getEngineGame().getSystem(ProjectileSystem.KEY);
        List<SnapshotContributor> parts = new ArrayList<>();

        Assertions.assertNotNull(frame);

        for (int index = 0; index < frame.getProjectiles().getCapacity(); index++) {
            parts.add(frame.getProjectiles().getBullet(index));
        }

        parts.add(Assertions.assertInstanceOf(ScrProjectileSystem.class, projectiles));

        return new CombinedSnapshotPart(parts);
    }

    /**
     * Creates a starter of the running game of {@link RunningGameScenario} that, after the start, launches a Gemini Missiles bullet from a new
     * Wraith at a new Marine.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the created starter
     */
    private static SnapshotRoundTripScenario.@NotNull GameStarter startWithBulletInFlight(@NotNull GameData gameData) {
        return () -> {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            Game game = runtime.getGame();

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Unit source = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_WRAITH, SOURCE_X, SOURCE_Y, RunningGameScenario.HUMAN);
                Unit target = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, TARGET_X, TARGET_Y, RunningGameScenario.COMPUTER);
                ProjectileSystem projectiles = game.getEngineGame().getSystem(ProjectileSystem.KEY);

                source.setOrderTargetUnit(target);

                Assertions.assertTrue(projectiles.launch(resolveGeminiMissiles(game), source, target));
            });

            return runtime;
        };
    }

    /**
     * Resolves the Gemini Missiles weapon of a game's content.
     *
     * @param game the game
     * @return the weapon
     */
    private static @NotNull WeaponType resolveGeminiMissiles(@NotNull Game game) {
        WeaponType weapon = game.getEngineGame().getContent().getDefinition().getTypes(WeaponType.KIND)
                                .resolve(ScrNativeIds.fromNativeWeapon(ScrWeaponIds.GEMINI_MISSILES));

        Assertions.assertNotNull(weapon);

        return weapon;
    }


    @RequiresInstallation
    @Test
    void launch_should_create_a_native_bullet_at_the_order_target_of_the_source() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().requireUnitPool();

            Assertions.assertNotNull(frame);

            frame.prepare(0, frame.getViewport(), CombatGameScenario.INSTRUCTION_LIMIT);

            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            ProjectileSystem projectiles = game.getEngineGame().getSystem(ProjectileSystem.KEY);
            WeaponType weapon = resolveGeminiMissiles(game);

            Assertions.assertInstanceOf(ScrProjectileSystem.class, projectiles);
            Assertions.assertNull(projectiles.getMotionState());
            Assertions.assertFalse(projectiles.launch(weapon, source, target), "the target is not the order target of the source");
            Assertions.assertEquals(0, projectiles.getActiveCount());

            source.setOrderTargetUnit(target);

            Assertions.assertTrue(projectiles.launch(weapon, source, target));
            Assertions.assertEquals(1, projectiles.getActiveCount());

            ProjectilePhase.Bullet bullet = frame.getProjectiles().getBullet(frame.getProjectiles().getFirstActive());

            Assertions.assertSame(weapon, projectiles.getWeapon(bullet));
            Assertions.assertSame(source, bullet.getSourceUnit());
            Assertions.assertSame(target, bullet.getTargetUnit());
            Assertions.assertNull(projectiles.getWeapon(frame.getProjectiles().getBullet(frame.getProjectiles().getFirstFree())));
        }
    }

    @RequiresInstallation
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        Function<Game, CombinedSnapshotPart> part = ScrProjectileSystemTest::createSnapshotPart;

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.GameStarter starter = startWithBulletInFlight(gameData);

            SnapshotRoundTripScenario.checkRoundTrip(starter, part, SnapshotRoundTripScenario.copyFromLaterGame(starter, part));
        }
    }
}
