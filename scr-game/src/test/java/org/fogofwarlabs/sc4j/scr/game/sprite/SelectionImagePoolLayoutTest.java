package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the selection nodes of a game are the slots of its local engine circle and health bar pools.
 */
final class SelectionImagePoolLayoutTest {
    /**
     * The random seed of the game.
     */
    private static final int SEED = 0;

    @Test
    void the_selection_nodes_of_a_game_are_the_slots_of_its_local_engine_pools() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), SEED);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        SpriteImagePool circles = game.getSelectionImages().getCirclePool();
        SpriteImagePool healthBars = game.getSelectionImages().getHealthBarPool();
        long hash = engineGame.computeStateHash();

        Assertions.assertEquals(StateScope.LOCAL, engineGame.getPoolScope(SpriteImage.SELECTION_CIRCLE_KIND));
        Assertions.assertEquals(StateScope.LOCAL, engineGame.getPoolScope(SpriteImage.HEALTH_BAR_KIND));
        Assertions.assertEquals(StateScope.MACHINE, engineGame.getPoolScope(SpriteImage.KIND));
        Assertions.assertEquals(SelectionImages.CIRCLE_CAPACITY, circles.getCapacity());
        Assertions.assertEquals(SelectionImages.HEALTH_BAR_CAPACITY, healthBars.getCapacity());
        Assertions.assertSame(engineGame.getPool(SpriteImage.SELECTION_CIRCLE_KIND), circles.getVisualState().getPool());
        Assertions.assertSame(engineGame.getPool(SpriteImage.HEALTH_BAR_KIND), healthBars.getVisualState().getPool());

        SpriteImage circle = circles.allocate();
        SpriteImage healthBar = healthBars.allocate();

        Assertions.assertNotNull(circle);
        Assertions.assertNotNull(healthBar);
        Assertions.assertSame(engineGame.getPool(SpriteImage.SELECTION_CIRCLE_KIND).get(circle.getIndex()), circle);
        Assertions.assertSame(engineGame.getPool(SpriteImage.HEALTH_BAR_KIND).get(healthBar.getIndex()), healthBar);
        Assertions.assertEquals(hash, engineGame.computeStateHash(), "The local pools stay out of the engine state hash.");
    }
}
