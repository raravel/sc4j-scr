package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Gives the units of the tests a computer unit record: a record taken out of the free list of the record pools of a game, or a record of test
 * pools outside a game.
 */
public final class ComputerUnitRecordScenario {
    /**
     * The records of the pool of each kind.
     */
    private static final int POOL_SIZE = 1000;

    /**
     * Takes a record of a kind out of the free list of the record pools of a game: the last record of the list that still follows its pool order,
     * which the computer player takes last. The record is in no list and names no unit afterwards.
     *
     * @param phase the computer-player phase of the game
     * @param kind  the record kind ({@link ComputerUnitRecord#getKind()})
     * @return the record
     */
    public static @NotNull ComputerUnitRecord takeFreeRecord(@NotNull ComputerPlayerPhase phase, int kind) {
        for (int poolIndex = POOL_SIZE - 1; poolIndex > 0; poolIndex--) {
            ComputerUnitRecord record = phase.getUnitRecord(kind, poolIndex);
            ComputerUnitRecord previous = phase.getUnitRecord(kind, poolIndex - 1);

            if (record.next == null && record.previous == previous && previous.next == record && record.unit == null) {
                previous.next   = null;
                record.previous = null;

                return record;
            }
        }

        return Assertions.fail("The record pool of kind " + kind + " has no free record left.");
    }

    /**
     * Sets a free military record of the record pools of a game ({@link #takeFreeRecord}) on a unit that has no computer record.
     *
     * @param game the game of the unit
     * @param unit the unit
     */
    static void ensureMilitaryRecord(@NotNull Game game, @NotNull Unit unit) {
        if (unit.getComputerRecord() == null) {
            unit.setComputerRecord(takeFreeRecord(game.requireComputerPlayerPhase(), ComputerUnitRecord.KIND_MILITARY));
        }
    }

    /**
     * Sets a free guard record of the record pools of a game ({@link #takeFreeRecord}) on a unit that has no computer record.
     *
     * @param game the game of the unit
     * @param unit the unit
     */
    static void ensureGuardRecord(@NotNull Game game, @NotNull Unit unit) {
        if (unit.getComputerRecord() == null) {
            unit.setComputerRecord(takeFreeRecord(game.requireComputerPlayerPhase(), ComputerUnitRecord.KIND_GUARD));
        }
    }

    /**
     * Creates record pools outside a game that hold test records, each named by its kind and pool index.
     *
     * @param records the records
     * @return the created record pools
     */
    public static @NotNull ComputerUnitRecordPools createRecordPools(@NotNull ComputerUnitRecord @NotNull ... records) {
        return (kind, poolIndex) -> {
            for (ComputerUnitRecord record : records) {
                if (record.getKind() == kind && record.getPoolIndex() == poolIndex) {
                    return record;
                }
            }

            throw Exceptions.newIndexOutOfBoundsException("The test record pools hold no record {0} of kind {1}.", poolIndex, kind);
        };
    }


    /**
     * Creates a {@link ComputerUnitRecordScenario} instance.
     */
    private ComputerUnitRecordScenario() {
    }
}
