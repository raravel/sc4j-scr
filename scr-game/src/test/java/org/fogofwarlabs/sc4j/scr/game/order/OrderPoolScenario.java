package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.jetbrains.annotations.NotNull;

/**
 * Creates order pools whose orders the units of a unit pool can queue.
 */
public final class OrderPoolScenario {
    /**
     * Creates a {@link OrderPool} instance in a new game without game data and binds the order links of a unit pool to it.
     *
     * @param units    the unit pool whose order links name the orders of the created pool
     * @param capacity the positive capacity of the created pool
     * @return the created {@link OrderPool} instance
     * @throws IllegalStateException if the order links of the unit pool are bound to another pool
     */
    public static @NotNull OrderPool createBoundPool(@NotNull UnitPool units, int capacity) {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);

        game.initializeOrderPool(capacity);
        UnitPoolScenario.bindOrders(units, game);

        return game.requireOrderPool();
    }


    /**
     * Creates a {@link OrderPoolScenario} instance.
     */
    private OrderPoolScenario() {
    }
}
