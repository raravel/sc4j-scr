package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Declares the view marks of a sprite as machine sprite pool columns ({@link #COLUMNS}) and holds the columns of one pool: the selection flags
 * ({@link SelectionImages#LOCAL_SPRITE_FLAGS}), the flash timer and the selection index, which follow the local player. They are of the machine's
 * scope ({@link StateScope#MACHINE}): the shared state hash leaves them out, the full state hash and the snapshot hold them, and a restore reads
 * them back, so the frames that run again read the marks of their first run. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native sprite keeps its fields until it is initialized.
 * <p>
 * The marks of a pool are created before the pool, because its sprites name them, and are bound to the columns of the pool once it exists
 * ({@link #bind}), before the pool creates its sprites; each sprite keeps the columns and reads and writes them through its accessors
 * ({@link Sprite#getFlags()}, {@link Sprite#getFlashTimer()}, {@link Sprite#getSelectionIndex()}).
 */
public final class SpriteViewMarks {
    /**
     * The selection flags of a sprite ({@link SelectionImages#LOCAL_SPRITE_FLAGS}).
     */
    public static final @NotNull ColumnKey<IntColumn> SELECTION_FLAGS_COLUMN = ColumnKey.ofInt("spriteSelectionFlags", 0, ColumnReset.KEEP)
                                                                                        .withScope(StateScope.MACHINE);
    /**
     * The flash timer BYTE of a sprite ({@link Sprite#getFlashTimer()}).
     */
    public static final @NotNull ColumnKey<IntColumn> FLASH_TIMER_COLUMN = ColumnKey.ofInt("spriteFlashTimer", 0, ColumnReset.KEEP)
                                                                                    .withScope(StateScope.MACHINE);
    /**
     * The selection index BYTE of a sprite ({@link Sprite#getSelectionIndex()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SELECTION_INDEX_COLUMN = ColumnKey.ofInt("spriteSelectionIndex", 0, ColumnReset.KEEP)
                                                                                        .withScope(StateScope.MACHINE);
    /**
     * The machine sprite pool columns of the view marks, in declaration order: the selection flags, the flash timer and the selection index.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(SELECTION_FLAGS_COLUMN, FLASH_TIMER_COLUMN, SELECTION_INDEX_COLUMN);

    /**
     * Returns a column of the marks once they are bound to their pool.
     *
     * @param column the column, {@code null} before {@link #bind}
     * @return the column
     * @throws IllegalStateException if the marks are not bound to their pool yet
     */
    private static @NotNull IntColumn requireBound(@Nullable IntColumn column) {
        if (column == null) {
            throw Exceptions.newIllegalStateException("The sprite view marks are not bound to their pool yet.");
        }

        return column;
    }

    private @Nullable IntColumn selectionFlags;
    private @Nullable IntColumn flashTimers;
    private @Nullable IntColumn selectionIndices;

    /**
     * Creates a {@link SpriteViewMarks} instance for a sprite pool that does not exist yet, not bound to its columns.
     */
    SpriteViewMarks() {
        this.selectionFlags   = null;
        this.flashTimers      = null;
        this.selectionIndices = null;
    }

    /**
     * @return the selection flags of every sprite of the pool
     * @throws IllegalStateException if the marks are not bound to their pool yet
     */
    @NotNull IntColumn getSelectionFlags() {
        return requireBound(this.selectionFlags);
    }

    /**
     * @return the flash timer of every sprite of the pool
     * @throws IllegalStateException if the marks are not bound to their pool yet
     */
    @NotNull IntColumn getFlashTimers() {
        return requireBound(this.flashTimers);
    }

    /**
     * @return the selection index of every sprite of the pool
     * @throws IllegalStateException if the marks are not bound to their pool yet
     */
    @NotNull IntColumn getSelectionIndices() {
        return requireBound(this.selectionIndices);
    }

    /**
     * Binds the marks to the columns of their pool, once the pool exists and before it creates its sprites.
     *
     * @param pool the sprite pool, which holds the columns of the view marks ({@link #COLUMNS})
     * @throws IllegalStateException    if the marks are already bound
     * @throws IllegalArgumentException if the pool lacks a column of the view marks
     */
    void bind(@NotNull EntityPool<Sprite> pool) {
        if (this.selectionFlags != null) {
            throw Exceptions.newIllegalStateException("The sprite view marks are already bound to their pool.");
        }

        this.selectionFlags   = pool.getColumn(SELECTION_FLAGS_COLUMN);
        this.flashTimers      = pool.getColumn(FLASH_TIMER_COLUMN);
        this.selectionIndices = pool.getColumn(SELECTION_INDEX_COLUMN);
    }
}
