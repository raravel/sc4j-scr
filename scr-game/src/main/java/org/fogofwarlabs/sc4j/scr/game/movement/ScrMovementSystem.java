package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R flingy movement as the engine {@link MovementSystem}: destinations ({@link UnitPositioning#setMovementDestination}), target
 * following ({@link UnitTargetMovement#moveToTarget}), stopping ({@link UnitPointMovement#stop}), the target heading and the arrival test
 * ({@link UnitTargetMovement#isAtMovementTarget}) and the speed recalculation ({@link UnitSpeed#recalculate}). The view holds no state and is
 * no state hash contributor.
 * <p>
 * The motion step of a frame is {@link UnitMovement#update}, which the SC:R unit phase runs with its movement context; this system is no tick
 * phase of its own. The motion of the SC:R units is their native flingy state ({@link FlingyEntity}), not the engine motion state columns
 * ({@link #getMotionState} is {@code null}). Directions have {@link FlingyMotionUtils#DIRECTION_FULL_TURN} steps.
 */
public final class ScrMovementSystem implements MovementSystem {
    /**
     * The direction resolution of the SC:R units: {@link FlingyMotionUtils#DIRECTION_FULL_TURN} steps, clockwise from up.
     */
    private static final @NotNull DirectionResolution DIRECTIONS = new DirectionResolution(FlingyMotionUtils.DIRECTION_FULL_TURN);

    private @Nullable Game game;

    /**
     * Creates a {@link ScrMovementSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrMovementSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * @return the motion state of the units, with this system's direction resolution, or {@code null} if the system keeps its own motion model
     * @implSpec Returns {@code null}: the SC:R units keep their native flingy state.
     */
    @Override
    public @Nullable MotionState getMotionState() {
        return null;
    }


    /**
     * Puts a unit at a position without a motion step: its position, its place in the spatial index and its exact position in the motion state
     * change together. The destination, the speed and the heading stay.
     * <p>
     * The position is clamped to the map, and the destination of a unit that is not dying becomes the position.
     *
     * @param unit the unit in the game
     * @param x    the x coordinate in world units
     * @param y    the y coordinate in world units
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws UnsupportedOperationException if the unit has no sprite storage
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     */
    @Override
    public void place(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int x, int y) {
        this.requireGame().getUnitPositioning().move(Unit.of(unit), x, y);
    }


    /**
     * Sets the point a unit moves to; the motion starts in its next update.
     * <p>
     * The destination is clamped to the map.
     *
     * @param unit the unit
     * @param x    the x coordinate of the destination
     * @param y    the y coordinate of the destination
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the path storage is unavailable
     * @throws NullPointerException          if the world was built without game data
     */
    @Override
    public void setDestination(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int x, int y) {
        this.requireGame().getUnitPositioning().setMovementDestination(Unit.of(unit), x, y);
    }

    /**
     * Makes a unit follow another unit: the destination follows the target's position in each update.
     *
     * @param unit       the unit
     * @param targetUnit the unit to follow
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached or the target has no sprite
     * @throws UnsupportedOperationException if a retained path has no path pool
     * @throws NullPointerException          if the world was built without game data
     */
    @Override
    public void setTargetUnit(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        this.requireGame().getUnitTargetMovement().moveToTarget(Unit.of(unit), Unit.of(targetUnit));
    }

    /**
     * Stops a unit where it is: the destination becomes its position and its speed becomes {@code 0}.
     * <p>
     * The unit brakes to a stop: its destination becomes its braking point, clamped to the map.
     *
     * @param unit the unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public void stop(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        this.requireGame().getUnitPointMovement().stop(Unit.of(unit));
    }

    /**
     * Turns a unit towards a direction without moving it.
     * <p>
     * The direction becomes the target heading of the unit, which turns at its turn rate.
     *
     * @param unit      the unit
     * @param direction the direction, of the resolution of the motion state ({@link MotionState#getDirectionResolution()})
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public void turnTo(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull Direction direction) {
        Unit.of(unit).setTargetHeading(direction.toResolution(DIRECTIONS).getStep());
    }

    /**
     * Checks whether a unit stands at its destination.
     *
     * @param unit the unit
     * @return {@code true} if the unit reached its destination and does not move, {@code false} otherwise
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public boolean isAtDestination(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return UnitTargetMovement.isAtMovementTarget(Unit.of(unit));
    }

    /**
     * Recalculates the speed, acceleration and turn rate of a unit after its type or its stat modifiers changed. A movement whose speed comes
     * from the unit's walking animation runs that program to measure it.
     *
     * @param unit the unit
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if a flingy-controlled unit has no initialized execution scope
     * @throws NullPointerException          if the world was built without game data
     */
    @Override
    public void recalculateSpeed(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Game attached = this.requireGame();

        attached.getUnitSpeed().recalculate(Unit.of(unit), attached.requireFrame().getInstructionLimit());
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R movement system is not attached.");
        }

        return attached;
    }
}
