package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.order.FollowTargetHook;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns a Follow of a Nydus Canal the unit can enter ({@link UnitNydus#canEnter}) into EnterNydusCanal: the SC:R implementation of the follow
 * target point ({@link OrderSystem#FOLLOW_TARGET}), asked first. The hook holds no state of its own; it finds the SC:R game when it is attached.
 */
public final class NydusFollowHook implements FollowTargetHook, GameSystem {
    private @Nullable Game game;

    /**
     * Creates a {@link NydusFollowHook} instance; it calls the SC:R game it finds when it is attached.
     */
    public NydusFollowHook() {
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
     * Checks whether a following unit uses its target. A hook that returns {@code true} has given the unit the order that uses the target.
     * <p>
     * Gives the unit the EnterNydusCanal order on a Nydus Canal target the unit can enter.
     *
     * @param unit   the following unit
     * @param target the followed unit
     * @return {@code true} if the unit uses its target, {@code false} if this hook does not decide
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the hook is not attached
     * @throws UnsupportedOperationException if the unit enters the canal and the frame contexts are not initialized
     */
    @Override
    public boolean useTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit target) {
        Unit follower = Unit.of(unit);
        Unit canal = Unit.of(target);

        if (canal.getUnitId() != ScrUnitIds.ZERG_NYDUS_CANAL) {
            return false;
        }

        Game attached = this.requireGame();

        if (!attached.getUnitNydus().canEnter(follower, canal)) {
            return false;
        }

        attached.getOrders().issue(follower, ScrOrderIds.ENTER_NYDUS_CANAL, canal, 0, 0, ScrUnitIds.NONE, false,
                                   attached.requireFrame().getInstructionLimit());

        return true;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R Nydus follow hook is not attached.");
        }

        return attached;
    }
}
