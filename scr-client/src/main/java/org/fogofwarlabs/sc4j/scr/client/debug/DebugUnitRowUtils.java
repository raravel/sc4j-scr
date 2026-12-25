package org.fogofwarlabs.sc4j.scr.client.debug;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Adds the rows of one unit to the Selection and Orders sections of the development panel ({@link DebugPanel}).
 */
public final class DebugUnitRowUtils {
    /**
     * Adds the Selection rows of a unit: its pool slot, unit type id and owner, its position and heading, its hit points, shields and energy in
     * whole points and as the stored 1/256 values, and its status bits.
     *
     * @param selection the Selection section
     * @param unit      the unit
     */
    public static void addSelectionRows(@NotNull DebugPanel.Section selection, @NotNull Unit unit) {
        selection.add("Unit", "index " + unit.getIndex() + "  type " + unit.getUnitId() + "  owner " + unit.getOwnerIndex());
        selection.add("Position", unit.getPositionX() + ", " + unit.getPositionY() + "  heading " + unit.getHeading());
        selection.add("Vitals", "hp " + UnitQueries.getHitPoints(unit) +
                                "  shield " + UnitQueries.getShieldPoints(unit) +
                                "  energy " + UnitQueries.getEnergy(unit));
        selection.add("", "raw " + unit.getHitPoints() + "  " + unit.getShieldPoints() + "  " + unit.getEnergy(), DebugPanel.MUTED_COLOR);
        selection.add("Status", String.format(Locale.ROOT, "0x%08X", unit.getStatus()));
    }

    /**
     * Adds the Orders rows of a unit: its primary order and state and its secondary order, the order target position and unit, the movement
     * target unit, the movement flags, current and top speed, the velocity and movement direction, and the path slot.
     *
     * @param orders the Orders section
     * @param unit   the unit
     */
    public static void addOrderRows(@NotNull DebugPanel.Section orders, @NotNull Unit unit) {
        orders.add("Order", unit.getPrimaryOrder() + " state " + unit.getPrimaryOrderState() + "  secondary " + unit.getSecondaryOrder());
        orders.add("Target", unit.getOrderTargetX() + ", " + unit.getOrderTargetY());
        orders.add("Target unit", describeUnit(unit.getOrderTargetUnit()));
        orders.add("Move target", describeUnit(unit.getMovementTargetUnit()));
        orders.add("Movement",
                   String.format(Locale.ROOT, "flags 0x%02X  speed %d  top %d", unit.getMovementFlags(), unit.getCurrentSpeed(), unit.getTopSpeed()));
        orders.add("Velocity", unit.getVelocityX() + ", " + unit.getVelocityY() + "  direction " + unit.getMovementDirection());
        orders.add("Path", unit.getPathIndex() < 0 ? "none" : "slot " + unit.getPathIndex(), DebugPanel.MUTED_COLOR);
    }

    private static @NotNull String describeUnit(@Nullable Unit unit) {
        return unit == null ? "none"
                            : "index " + unit.getIndex() + "  type " + unit.getUnitId() + "  at " + unit.getPositionX() + ", " + unit.getPositionY();
    }


    private DebugUnitRowUtils() {
    }
}
