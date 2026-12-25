package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the unit of a presentation effect as it was when the effect was submitted: its pool slot with the slot's generation, its type and
 * its position. The unit itself is found only while the slot still holds it ({@link #findUnit()}). A freed slot keeps its generation and the
 * fields of its last unit until it holds another unit.
 */
public final class PresentedUnit {
    /**
     * Creates a {@link PresentedUnit} instance of the unit a pool slot holds now, or of the last unit a freed slot held.
     *
     * @param pool      the unit pool
     * @param poolIndex the pool slot
     * @return the created {@link PresentedUnit} instance
     * @throws IndexOutOfBoundsException if the index does not identify a pool slot
     */
    public static @NotNull PresentedUnit of(@NotNull UnitPool pool, int poolIndex) {
        Unit unit = pool.getUnit(poolIndex);

        return new PresentedUnit(pool, unit, pool.getGeneration(poolIndex), unit.getUnitId(), unit.getPositionX(), unit.getPositionY());
    }


    private final @NotNull UnitPool pool;
    private final @NotNull Unit unit;
    private final int generation;

    private final int type;
    private final int positionX;
    private final int positionY;

    private PresentedUnit(@NotNull UnitPool pool, @NotNull Unit unit, int generation, int type, int positionX, int positionY) {
        this.pool       = pool;
        this.unit       = unit;
        this.generation = generation;

        this.type      = type;
        this.positionX = positionX;
        this.positionY = positionY;
    }

    /**
     * @return the pool slot of the unit
     */
    public int getPoolIndex() {
        return this.unit.getIndex();
    }

    /**
     * @return the unit type when the effect was submitted
     */
    public int getType() {
        return this.type;
    }

    /**
     * @return the horizontal position when the effect was submitted
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the vertical position when the effect was submitted
     */
    public int getPositionY() {
        return this.positionY;
    }

    /**
     * Finds the unit while its pool slot holds no other unit: the slot's generation is still the one of the effect's submission.
     *
     * @return the unit, also a freed one whose fields its slot keeps, or {@code null} once the slot holds another unit
     */
    public @Nullable Unit findUnit() {
        return this.pool.getGeneration(this.unit.getIndex()) == this.generation ? this.unit : null;
    }
}
