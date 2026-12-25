package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.scr.data.type.DatColumn;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the values of one DAT field in the column of a property of a type table: element {@code e} is value {@code position} of the row of
 * type {@code e + firstType}, at {@code (e + firstType) * width + position} of the column.
 */
final class ScrPropertyColumn extends DatColumn {
    private final @NotNull IntColumn column;

    private final int width;
    private final int position;
    private final int firstType;

    /**
     * Creates a {@link ScrPropertyColumn} instance over a column with one value per row.
     *
     * @param column    the property column, indexed by the type index
     * @param firstType the type of element {@code 0}
     * @param length    the number of elements of the field
     */
    ScrPropertyColumn(@NotNull IntColumn column, int firstType, int length) {
        this(column, 1, 0, firstType, length);
    }

    /**
     * Creates a {@link ScrPropertyColumn} instance.
     *
     * @param column    the property column, rows of {@code width} values in type index order
     * @param width     the number of values of each row
     * @param position  the value of the row that the field holds
     * @param firstType the type of element {@code 0}
     * @param length    the number of elements of the field
     */
    ScrPropertyColumn(@NotNull IntColumn column, int width, int position, int firstType, int length) {
        super(length);

        this.column = column;

        this.width     = width;
        this.position  = position;
        this.firstType = firstType;
    }

    /**
     * Reads the value of an element.
     *
     * @param element the element, from {@code 0} to {@code getLength() - 1}
     * @return the value
     */
    @Override
    public int get(int element) {
        return this.column.get((element + this.firstType) * this.width + this.position);
    }

    /**
     * Writes the value of an element.
     *
     * @param element the element, from {@code 0} to {@code getLength() - 1}
     * @param value   the value, already narrowed to the field's width and sign
     */
    @Override
    public void set(int element, int value) {
        this.column.set((element + this.firstType) * this.width + this.position, value);
    }
}
