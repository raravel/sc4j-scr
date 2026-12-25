package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a selected unit may receive an explicitly requested order, using its requirement script ({@link ScrRequirementSystem}) and the
 * self-targeting rules.
 */
public final class UnitOrderEligibility {
    /**
     * The elapsed game seconds until which a flag beacon may still be placed.
     */
    public static final int FLAG_BEACON_PLACEMENT_SECONDS = 600;

    /**
     * @param unit the unit to inspect
     * @return {@code true} if the disabled flag or a disabling status timer is active, {@code false} otherwise
     */
    public static boolean isDisabled(@NotNull Unit unit) {
        return (unit.getStatus() & UnitStatusFlags.DISABLED) != 0 ||
               unit.getLockdownTimer() != 0 || unit.getStasisTimer() != 0 || unit.getMaelstromTimer() != 0;
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link UnitOrderEligibility} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitOrderEligibility(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Applies the order test with its requirement script ({@link ScrRequirementSystem#checkOrder}): the unit may receive the order when the script
     * reports no failure.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param owner   the command player
     * @return {@code true} if the unit may receive the order, {@code false} otherwise
     */
    public boolean canReceiveOrder(@NotNull Unit unit, int orderId, int owner) {
        return this.game.getRequirements().checkOrder(unit, orderId, owner) == 0;
    }

    /**
     * Tests whether a builder may take a construction order for a building type. The construction orders ({@link ScrOrderIds#DRONE_START_BUILD},
     * {@link ScrOrderIds#PLACE_BUILDING}, {@link ScrOrderIds#PLACE_PROTOSS_BUILDING}, {@link ScrOrderIds#CREATE_PROTOSS_BUILDING},
     * {@link ScrOrderIds#PLACE_ADDON}) need the production requirements of the type and the order requirements. Landing and a Nydus exit need the
     * builder's own type and the order requirements; a flag beacon ({@link ScrOrderIds#CTFCOP2}) also needs at most
     * {@link #FLAG_BEACON_PLACEMENT_SECONDS} elapsed game seconds. Every other order fails.
     *
     * @param builder  the building unit
     * @param orderId  the construction order
     * @param unitType the building type
     * @param owner    the command player
     * @return {@code true} if the builder may take the order for the type, {@code false} otherwise
     * @throws NullPointerException if the world was built without game data
     */
    public boolean canPlace(@NotNull Unit builder, int orderId, int unitType, int owner) {
        return switch (orderId) {
            // The orders.dat requirement script of the construction order names the builder types; an EUD map may rewrite it.
            case ScrOrderIds.DRONE_START_BUILD,
                 ScrOrderIds.PLACE_BUILDING,
                 ScrOrderIds.PLACE_PROTOSS_BUILDING,
                 ScrOrderIds.CREATE_PROTOSS_BUILDING,
                 ScrOrderIds.PLACE_ADDON -> this.game.getRequirements().checkBuild(builder, unitType, owner) == 0 &&
                                            this.canReceiveOrder(builder, orderId, owner);
            case ScrOrderIds.BUILD_NYDUS_EXIT,
                 ScrOrderIds.BUILDING_LAND -> builder.getUnitId() == unitType && this.canReceiveOrder(builder, orderId, owner);
            case ScrOrderIds.CTFCOP2 -> {
                ScrTriggerContext triggers = this.game.getTriggerContext();
                int seconds = triggers == null ? 0 : triggers.getElapsedClockTicks();

                yield Integer.compareUnsigned(seconds, FLAG_BEACON_PLACEMENT_SECONDS) <= 0 && builder.getUnitId() == unitType &&
                      this.canReceiveOrder(builder, orderId, owner);
            }
            default -> false;
        };
    }

    /**
     * Checks the orders that may target the ordered unit itself: a rally point of a grounded building, Dark Swarm of a Defiler and the unloading move
     * of a transport.
     *
     * @param unit    the ordered unit and target
     * @param orderId the requested order
     * @return {@code true} if the order may target its own unit, {@code false} otherwise
     */
    public boolean canTargetSelf(@NotNull Unit unit, int orderId) {
        if (UnitQueries.isGroundedBuilding(unit) &&
            (orderId == ScrOrderIds.RALLY_POINT_UNIT || orderId == ScrOrderIds.RALLY_POINT_TILE)) {
            return true;
        }

        if ((this.game.getBaseType(unit) == ScrUnitIds.ZERG_DEFILER || this.game.getBaseType(unit) == ScrUnitIds.HERO_UNCLEAN_ONE) &&
            orderId == ScrOrderIds.CAST_DARK_SWARM) {
            return true;
        }

        return this.game.getUnitQueries().isTransport(unit) && orderId == ScrOrderIds.MOVE_UNLOAD;
    }
}
