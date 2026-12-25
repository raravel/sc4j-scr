package org.fogofwarlabs.sc4j.scr.client.debug;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the Selection and Orders rows that the development panel shows for the console's active unit.
 */
final class DebugUnitRowUtilsTest {
    private static final int POOL_CAPACITY = 3;
    private static final int UNIT_INDEX = 1;
    private static final int TARGET_INDEX = 2;

    private static final int OWNER = 2;
    private static final int POSITION_X = 1000;
    private static final int POSITION_Y = 2000;
    private static final int HEADING = 64;
    private static final int TARGET_POSITION_X = 1500;
    private static final int TARGET_POSITION_Y = 2500;

    /**
     * The stored hit points, 35 whole points and one 1/256; the panel rounds them up to 36.
     */
    private static final int RAW_HIT_POINTS = 8961;
    private static final int RAW_SHIELD_POINTS = 5120;
    private static final int RAW_ENERGY = 12800;
    private static final int STATUS = 0x00010001;

    private static final int PRIMARY_ORDER = 6;
    private static final int PRIMARY_ORDER_STATE = 1;
    private static final int SECONDARY_ORDER = 23;
    private static final int MOVEMENT_FLAGS = 0x0B;
    private static final int CURRENT_SPEED = 1280;
    private static final int TOP_SPEED = 1408;
    private static final int VELOCITY_X = 640;
    private static final int VELOCITY_Y = -320;
    private static final int MOVEMENT_DIRECTION = 128;
    private static final int PATH_INDEX = 3;

    private static @NotNull Unit createUnit(@NotNull UnitPool pool) {
        Unit unit = pool.getUnit(UNIT_INDEX);

        unit.setUnitId(ScrUnitIds.ZERG_DRONE);
        unit.setOwnerIndex(OWNER);
        unit.setPositionX(POSITION_X);
        unit.setPositionY(POSITION_Y);
        unit.setHeading(HEADING);
        unit.setHitPoints(RAW_HIT_POINTS);
        unit.setShieldPoints(RAW_SHIELD_POINTS);
        unit.setEnergy(RAW_ENERGY);
        unit.setStatus(STATUS);
        unit.setPrimaryOrder(PRIMARY_ORDER);
        unit.setPrimaryOrderState(PRIMARY_ORDER_STATE);
        unit.setSecondaryOrder(SECONDARY_ORDER);
        unit.setOrderTargetX(TARGET_POSITION_X);
        unit.setOrderTargetY(TARGET_POSITION_Y);
        unit.setMovementFlags(MOVEMENT_FLAGS);
        unit.setCurrentSpeed(CURRENT_SPEED);
        unit.setTopSpeed(TOP_SPEED);
        unit.setVelocityX(VELOCITY_X);
        unit.setVelocityY(VELOCITY_Y);
        unit.setMovementDirection(MOVEMENT_DIRECTION);

        return unit;
    }

    private static @NotNull List<String> listRows(@NotNull DebugPanel.Section section) {
        List<String> rows = new ArrayList<>();

        for (int row = 0; row < section.getRowCount(); row++) {
            rows.add(section.getLabel(row) + "=" + section.getValue(row));
        }

        return rows;
    }

    @Test
    void add_selection_rows_should_list_identity_position_vitals_and_status() {
        Unit unit = createUnit(new UnitPool(POOL_CAPACITY));
        DebugPanel.Section selection = new DebugPanel.Section(DebugPanel.Page.SELECTION, "Selection");

        DebugUnitRowUtils.addSelectionRows(selection, unit);

        Assertions.assertEquals(List.of("Unit=index 1  type " + ScrUnitIds.ZERG_DRONE + "  owner 2",
                                        "Position=1000, 2000  heading 64",
                                        "Vitals=hp 36  shield 20  energy 50",
                                        "=raw 8961  5120  12800",
                                        "Status=0x00010001"),
                                listRows(selection));
    }

    @Test
    void add_order_rows_should_list_orders_targets_movement_and_path() {
        UnitPool pool = new UnitPool(POOL_CAPACITY);
        Unit unit = createUnit(pool);
        Unit target = pool.getUnit(TARGET_INDEX);
        DebugPanel.Section orders = new DebugPanel.Section(DebugPanel.Page.ORDERS, "Orders / paths");

        target.setUnitId(ScrUnitIds.ZERG_HATCHERY);
        target.setPositionX(TARGET_POSITION_X);
        target.setPositionY(TARGET_POSITION_Y);
        unit.setOrderTargetUnit(target);
        unit.setPathIndex(PATH_INDEX);

        DebugUnitRowUtils.addOrderRows(orders, unit);

        Assertions.assertEquals(List.of("Order=6 state 1  secondary 23",
                                        "Target=1500, 2500",
                                        "Target unit=index 2  type " + ScrUnitIds.ZERG_HATCHERY + "  at 1500, 2500",
                                        "Move target=none",
                                        "Movement=flags 0x0B  speed 1280  top 1408",
                                        "Velocity=640, -320  direction 128",
                                        "Path=slot 3"),
                                listRows(orders));
    }

    @Test
    void add_order_rows_should_show_none_without_target_units_or_path() {
        Unit unit = createUnit(new UnitPool(POOL_CAPACITY));
        DebugPanel.Section orders = new DebugPanel.Section(DebugPanel.Page.ORDERS, "Orders / paths");

        unit.setPathIndex(-1);

        DebugUnitRowUtils.addOrderRows(orders, unit);

        List<String> rows = listRows(orders);

        Assertions.assertEquals("Target unit=none", rows.get(2));
        Assertions.assertEquals("Move target=none", rows.get(3));
        Assertions.assertEquals("Path=none", rows.get(6));
    }
}
