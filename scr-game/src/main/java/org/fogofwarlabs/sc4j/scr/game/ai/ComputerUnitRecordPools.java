package org.fogofwarlabs.sc4j.scr.game.ai;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the computer unit-record pools of a game, one per record kind, which the computer record of a unit names by kind and index
 * ({@link ComputerUnitRecord#encodeReference}): the guard and military records of the game's {@link ComputerMilitary} and the worker and building
 * records of its {@link ComputerPlayerPhase}.
 */
@FunctionalInterface
public interface ComputerUnitRecordPools {
    /**
     * Returns the record of a kind's pool.
     *
     * @param kind      the record kind ({@link ComputerUnitRecord#getKind()})
     * @param poolIndex the zero-based index in the kind's pool
     * @return the record
     * @throws IndexOutOfBoundsException if the kind has no such record
     */
    @NotNull ComputerUnitRecord getUnitRecord(int kind, int poolIndex);
}
