package org.fogofwarlabs.sc4j.scr.game.unit.finder;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBoundsFactory;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the bounds of SC:R units for the engine parts of an SC:R game ({@link Game#getUnitBounds()}): the
 * sprite position as signed WORDs and the collision shape of the unit's type in the game's content, which holds the {@code units.dat}
 * dimensions of the game; a unit whose type WORD lies outside the content has no extent. A unit with a hidden sprite is not placed. Every position
 * read requires the unit sprite.
 * <p>
 * The SC:R unit finder measures with its own bounds over the game's {@code units.dat} view, which reads the DAT memory around the table for a
 * type outside it.
 */
public final class ScrGameUnitBounds implements UnitBounds {
    /**
     * Creates the bounds of each game from its content; the SC:R game definition registers it.
     */
    public static final @NotNull UnitBoundsFactory FACTORY = game -> new ScrGameUnitBounds(game.getContent());

    private final @NotNull IntColumn collisions;

    /**
     * Creates a {@link ScrGameUnitBounds} instance over the unit types of a game's content.
     *
     * @param content the content of the game
     */
    public ScrGameUnitBounds(@NotNull GameContent content) {
        this.collisions = content.getTable(UnitType.KIND).getColumn(UnitProperties.COLLISION);
    }

    /**
     * @param unit the unit
     * @return the left edge of the unit
     */
    @Override
    public int getLeft(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getX() - this.getExtent(unit, CollisionShapeProperty.LEFT_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the top edge of the unit
     */
    @Override
    public int getTop(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getY() - this.getExtent(unit, CollisionShapeProperty.UP_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the right edge of the unit, inclusive
     */
    @Override
    public int getRight(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getX() + this.getExtent(unit, CollisionShapeProperty.RIGHT_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the bottom edge of the unit, inclusive
     */
    @Override
    public int getBottom(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getY() + this.getExtent(unit, CollisionShapeProperty.DOWN_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the width of the unit's bounds in world units
     */
    @Override
    public int getWidth(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) (this.getExtent(unit, CollisionShapeProperty.LEFT_OFFSET) + 1 + this.getExtent(unit, CollisionShapeProperty.RIGHT_OFFSET));
    }

    /**
     * @param unit the unit
     * @return the height of the unit's bounds in world units
     */
    @Override
    public int getHeight(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) (this.getExtent(unit, CollisionShapeProperty.UP_OFFSET) + 1 + this.getExtent(unit, CollisionShapeProperty.DOWN_OFFSET));
    }

    /**
     * @param unit the unit
     * @return the x coordinate of the point a nearest search measures the unit from
     */
    @Override
    public int getCenterX(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getX();
    }

    /**
     * @param unit the unit
     * @return the y coordinate of the point a nearest search measures the unit from
     */
    @Override
    public int getCenterY(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (short) Unit.of(unit).requireSprite().getY();
    }

    /**
     * Checks whether a unit is placed in the world. A search around a placed unit starts at its own edges, around a hidden one at its center point.
     *
     * @param unit the unit
     * @return {@code true} if the unit is placed in the world, {@code false} if it is hidden
     */
    @Override
    public boolean isPlaced(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit) {
        return (Unit.of(unit).requireSprite().getFlags() & Sprite.FLAG_HIDDEN) == 0;
    }

    /**
     * Reads one dimension of the collision shape of a unit's type as a signed WORD.
     *
     * @param unit     the unit
     * @param position the value of the collision shape row ({@link CollisionShapeProperty#LEFT_OFFSET} and the like)
     * @return the dimension, {@code 0} for a unit whose type lies outside the content
     */
    private int getExtent(@NotNull org.fogofwarlabs.sc4j.engine.entity.Unit unit, int position) {
        int typeIndex = unit.getTypeIndex();

        return typeIndex == TypeRegistry.NO_INDEX ? 0 : (short) this.collisions.get(typeIndex * CollisionShapeProperty.VALUE_COUNT + position);
    }
}
