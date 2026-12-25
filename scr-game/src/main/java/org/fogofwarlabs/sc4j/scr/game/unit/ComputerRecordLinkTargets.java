package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordPools;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the computer record links of a unit pool ({@link ComputerUnitRecord#UNIT_COLUMN}) through the record pools of the game, once the unit
 * pool is bound to them ({@link UnitPool#bindComputerRecords}), as {@link LinkTargetPool} resolves the object links: a link holds the reference of
 * the record ({@link ComputerUnitRecord#encodeReference}), {@code 0} for none.
 */
final class ComputerRecordLinkTargets {
    /**
     * Returns the record a reference names in record pools.
     *
     * @param pools     the record pools
     * @param reference the reference, not {@code 0}
     * @return the record, or {@code null} if the reference names no record of the pools
     */
    private static @Nullable ComputerUnitRecord findPooled(@NotNull ComputerUnitRecordPools pools, int reference) {
        try {
            return ComputerUnitRecord.decodeReference(pools, reference);
        } catch (IndexOutOfBoundsException exception) {
            return null;
        }
    }


    private @Nullable ComputerUnitRecordPools pools;

    /**
     * Creates a {@link ComputerRecordLinkTargets} instance, not bound to record pools yet.
     */
    ComputerRecordLinkTargets() {
        this.pools = null;
    }

    /**
     * Binds the links to the record pools of the game.
     *
     * @param target the record pools
     * @throws IllegalStateException if the links are bound to other record pools
     */
    void bind(@NotNull ComputerUnitRecordPools target) {
        if (this.pools != null && this.pools != target) {
            throw Exceptions.newIllegalStateException("The unit links to computer records are bound to other record pools.");
        }

        this.pools = target;
    }

    /**
     * Finds the record a link names.
     *
     * @param reference the reference of the record, or {@code 0}
     * @return the record, or {@code null} for {@code 0}
     * @throws IllegalStateException     if the reference is not {@code 0} and the links are not bound to record pools
     * @throws IndexOutOfBoundsException if the reference names no record of the record pools
     */
    @Nullable ComputerUnitRecord find(int reference) {
        return reference == 0 ? null : ComputerUnitRecord.decodeReference(this.requirePools(), reference);
    }

    /**
     * Returns the value of a link to a record.
     *
     * @param record the record, or {@code null} for none
     * @return the reference of the record, or {@code 0} for none
     * @throws IllegalStateException    if the record is not {@code null} and the links are not bound to record pools
     * @throws IllegalArgumentException if the record is not in the record pools the links are bound to
     */
    int referenceOf(@Nullable ComputerUnitRecord record) {
        if (record == null) {
            return 0;
        }

        int reference = ComputerUnitRecord.encodeReference(record);

        if (findPooled(this.requirePools(), reference) != record) {
            throw Exceptions.newIllegalArgumentException("The computer record {0} of kind {1} is not in the bound record pools.",
                                                         record.getPoolIndex(), record.getKind());
        }

        return reference;
    }

    /**
     * @param reference the value of a link
     * @return {@code true} if the value is {@code 0} or the reference of a record of the record pools the links are bound to, {@code false} otherwise
     */
    boolean canResolve(int reference) {
        if (reference == 0) {
            return true;
        }

        ComputerUnitRecordPools bound = this.pools;

        if (bound == null) {
            return false;
        }

        ComputerUnitRecord record = findPooled(bound, reference);

        return record != null && ComputerUnitRecord.encodeReference(record) == reference;
    }

    private @NotNull ComputerUnitRecordPools requirePools() {
        ComputerUnitRecordPools bound = this.pools;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The unit links to computer records are not bound to record pools.");
        }

        return bound;
    }
}
