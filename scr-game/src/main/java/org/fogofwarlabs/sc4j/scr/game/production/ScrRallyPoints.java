package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrders;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R rally points as the engine {@link RallyPoints} over the native rally fields of a producer: its rally position and rally
 * target unit ({@link Unit#getRallyPositionX()}, {@link Unit#getRallyTargetUnit()}). A producer of a type with the rally trait has a rally point
 * when its rally position is set and its rally target is not the producer itself, as the native rally order of a made unit reads it
 * ({@link UnitRally#hasRallyPoint}). Setting a point is the native rally-to-point order of one producer, checked by the native order rules
 * with the point as its target, so a point outside the map is refused; setting a unit is the native rally-to-unit order, which keeps the unit and
 * its position; clearing it restores the fields of a new unit. A made unit goes to the rally point by the native rally order. A rally target
 * that leaves the game leaves its last position as the rally point (the native unit removal).
 */
public final class ScrRallyPoints implements RallyPoints {
    private final @NotNull MutableOrderTarget target;

    private @Nullable Game game;

    /**
     * Creates a {@link ScrRallyPoints} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrRallyPoints() {
        this.target = new MutableOrderTarget();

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
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public boolean getRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull MutablePoint point) {
        Unit scrProducer = Unit.of(producer);

        if (!this.requireGame().getUnitRally().hasRallyPoint(scrProducer)) {
            return false;
        }

        point.set(scrProducer.getRallyPositionX(), scrProducer.getRallyPositionY());

        return true;
    }

    /**
     * Finds the unit a producer's rally point targets.
     *
     * @param producer the producing unit
     * @return the target unit, or {@code null} if the producer has no rally point, a point rally point or a target that left the game
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findRallyTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit scrProducer = Unit.of(producer);

        return this.requireGame().getUnitRally().hasRallyPoint(scrProducer) ? scrProducer.getRallyTargetUnit() : null;
    }


    /**
     * Checks whether a producer may have a rally point, for the producer's owner.
     * <p>
     * Checks the native order rules of the rally-to-point order ({@link ScrOrderSystem#checkNativeOrder}), then the rally trait of the
     * producer's type; a type without the trait gets {@link ActionVerdict#UNSUPPORTED}.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.checkRallyPoint(producer, ScrOrders.get(ScrOrderIds.RALLY_POINT_TILE), OrderTarget.NONE);
    }

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}).
     * <p>
     * A point outside the map is refused ({@link ActionVerdict#INVALID_TARGET}). Setting the point clears the rally target unit.
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict setRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int x, int y) {
        ActionVerdict verdict = this.checkRallyPoint(producer, ScrOrders.get(ScrOrderIds.RALLY_POINT_TILE), this.target.setPoint(x, y));

        if (!verdict.isAllowed()) {
            return verdict;
        }

        Unit scrProducer = Unit.of(producer);

        scrProducer.setRallyTargetUnit(null);
        scrProducer.setRallyPositionX(x);
        scrProducer.setRallyPositionY(y);

        return verdict;
    }

    /**
     * Sets the rally point of a producer to a unit after checking it ({@link #checkRallyPoint}).
     * <p>
     * The check takes the unit as the target of the rally-to-unit order; the native rally-to-unit order keeps the unit as the rally target unit
     * and its position as the rally position.
     *
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached or the target unit has no sprite
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict setRallyTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                                 org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit target) {
        Unit scrTarget = Unit.of(target);
        ActionVerdict verdict = this.checkRallyPoint(producer, ScrOrders.get(ScrOrderIds.RALLY_POINT_UNIT), this.target.setUnit(scrTarget));

        if (!verdict.isAllowed()) {
            return verdict;
        }

        this.requireGame().getUnitRally().setRallyTarget(Unit.of(producer), scrTarget);

        return verdict;
    }

    /**
     * Removes the rally point of a producer.
     *
     * @param producer the producing unit
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public void clearRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit scrProducer = Unit.of(producer);

        scrProducer.setRallyTargetUnit(null);
        scrProducer.setRallyPositionX(0);
        scrProducer.setRallyPositionY(0);
    }

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void sendToRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Game attached = this.requireGame();

        attached.getUnitRally().issueRallyOrder(Unit.of(producer), Unit.of(unit), attached.requireFrame().getInstructionLimit());
    }


    /**
     * Checks the native order rules of a rally order with its target ({@link ScrOrderSystem#checkNativeOrder}), then the rally trait of the
     * producer's type.
     *
     * @param producer    the producing unit
     * @param rallyOrder  the rally order
     * @param rallyTarget the target of the rally order
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, the verdict of the order rules, or {@link ActionVerdict#UNSUPPORTED} for a type without the rally trait
     */
    private @NotNull ActionVerdict checkRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                                   @NotNull OrderType rallyOrder, @NotNull OrderTarget rallyTarget) {
        Game attached = this.requireGame();
        ActionVerdict verdict = ScrOrderSystem.of(attached.getEngineGame()).checkNativeOrder(producer, rallyOrder, rallyTarget, false);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        return attached.requireGameData().getUnitTypes().isRallyProducer(Unit.of(producer).getUnitId()) ? ActionVerdict.ALLOWED
                                                                                                        : ActionVerdict.UNSUPPORTED;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R rally points are not attached.");
        }

        return attached;
    }
}
