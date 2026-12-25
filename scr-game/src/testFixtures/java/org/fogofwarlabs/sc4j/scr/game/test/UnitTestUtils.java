package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitCollisionRules;
import org.jetbrains.annotations.NotNull;

/**
 * Creates units and collision rules for tests that run outside a game.
 * <p>
 * Each created unit lives in its own {@link UnitPool}. A unit links only units of its own pool.
 */
public final class UnitTestUtils {
    /**
     * Creates a {@link Unit} instance in the last slot of a new pool whose capacity is the slot index.
     * <p>
     * Every slot of the pool is free and every field of the unit has its initial value. The unit cannot be linked to a unit of another pool.
     *
     * @param index the positive slot index of the unit
     * @return the created {@link Unit} instance
     * @throws IllegalArgumentException if the index is less than {@code 1} or past the largest unit pool capacity
     */
    public static @NotNull Unit createUnit(int index) {
        if (index < 1) {
            throw Exceptions.newIllegalArgumentException("Unit pool index must be positive: {0}", index);
        }

        return new UnitPool(index).getUnit(index);
    }

    /**
     * Creates a {@link UnitCollisionRules} instance with the SC:R collision rules and hooks of a game without game data.
     *
     * @return the created {@link UnitCollisionRules} instance
     */
    public static @NotNull UnitCollisionRules createCollisionRules() {
        return Game.create(null, new GameMap(1, 1, 0, new int[1]), 0).getHooks().getCollisionRules();
    }


    private UnitTestUtils() {
    }
}
