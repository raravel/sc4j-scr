package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.command.StandardCommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonAction;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Verifies that the interface mode waits in the engine targeting mode, which the engine translator issues, keeps and cancels, and that a
 * placement carries the construction order of its action.
 */
final class InterfaceModeTest {
    private static final int UNIT_ORDER = 10;
    private static final int GROUND_ORDER = 6;
    private static final int ALTERNATE_ORDER = 7;
    private static final int BUILDING_TYPE = 109;

    private static final int PRESS_X = 40;
    private static final int PRESS_Y = 30;

    /**
     * The construction orders of the placement actions.
     */
    private static final int DRONE_START_BUILD_ORDER = 25;
    private static final int PLACE_BUILDING_ORDER = 30;
    private static final int PLACE_PROTOSS_BUILDING_ORDER = 31;
    private static final int PLACE_ADDON_ORDER = 36;
    private static final int BUILD_NYDUS_EXIT_ORDER = 46;
    private static final int BUILDING_LAND_ORDER = 71;
    private static final int CTFCOP2_ORDER = 155;

    /**
     * Records the handled clicks and refuses the first targeting click.
     */
    private static final class RecordingHandler implements InterfaceMode.TargetHandler {
        private final @NotNull InterfaceMode mode;
        private final @NotNull List<String> clicks;

        private RecordingHandler(@NotNull InterfaceMode mode) {
            this.mode   = mode;
            this.clicks = new ArrayList<>();
        }

        /**
         * Issues the targeting mode's order at a pressed point.
         * <p>
         * Records the click, refuses the first one and ends the mode at a later one.
         *
         * @param issuer the map input's issuer, which submits the order
         * @param target the pressed map point and the unit picked there
         * @param queued whether Shift is held
         * @return {@code true} if the order was sent and the mode ended, {@code false} if the mode stays (for example a refused target)
         */
        @Override
        public boolean clickTarget(@NotNull CommandIssuer issuer, @NotNull CommandTarget target, boolean queued) {
            this.clicks.add("target " + this.mode.getUnitTargetOrder() + " at " + target.getX() + "," + target.getY());

            if (this.clicks.size() == 1) {
                return false;
            }

            this.mode.clear();

            return true;
        }

        /**
         * Places the building of the placement mode at a pressed point.
         * <p>
         * Records the click.
         *
         * @param issuer the map input's issuer, which submits the placement
         * @param target the pressed map point
         * @return {@code true} if the placement was sent and the mode ended, {@code false} if the mode stays (for example an invalid spot)
         */
        @Override
        public boolean clickPlacement(@NotNull CommandIssuer issuer, @NotNull CommandTarget target) {
            this.clicks.add("place " + this.mode.getPlacementType());

            return true;
        }
    }

    /**
     * Fails if the translator submits a command itself: the SC:R clicks submit through the command input.
     */
    private static final class FailingSink implements CommandSink {
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            Assertions.fail("no engine command expected");
        }
    }

    private static @NotNull InputEvent createPress(@NotNull PointerButton button) {
        return InputEvent.createButtonPressed(button, 0, PRESS_X, PRESS_Y, false);
    }

    @Test
    void the_engine_translator_should_issue_and_cancel_the_waiting_mode() {
        InterfaceMode mode = new InterfaceMode();
        RecordingHandler handler = new RecordingHandler(mode);
        OrderedSelection selection = new OrderedSelection(InterfaceSelection.CAPACITY);
        CommandIssuer translator = new StandardCommandIssuer(new Player(0), new FailingSink(), selection, new KeyBindingTable<>(),
                                                             (x, y) -> CommandTarget.at((int) x, (int) y, null), mode.getTargeting());

        mode.setTargetHandler(handler);
        selection.select(new Unit(1));

        Assertions.assertFalse(translator.handleInput(createPress(PointerButton.LEFT)), "a normal mode leaves the press to the selection box");

        mode.startTargeting(UNIT_ORDER, GROUND_ORDER, ALTERNATE_ORDER);

        Assertions.assertTrue(mode.getTargeting().isActive());
        Assertions.assertTrue(translator.handleInput(createPress(PointerButton.LEFT)));
        Assertions.assertEquals(UNIT_ORDER, mode.getUnitTargetOrder(), "a refused target keeps the mode");
        Assertions.assertTrue(translator.handleInput(createPress(PointerButton.LEFT)));
        Assertions.assertEquals(-1, mode.getUnitTargetOrder(), "a sent order ends the mode");
        Assertions.assertEquals(-1, mode.getGroundTargetOrder());

        mode.startPlacement(ButtonAction.TERRAN_BUILD, BUILDING_TYPE, null);

        Assertions.assertEquals(BUILDING_TYPE, mode.getPlacementType());
        Assertions.assertTrue(translator.handleInput(createPress(PointerButton.RIGHT)), "a right press cancels");
        Assertions.assertEquals(-1, mode.getPlacementType());
        Assertions.assertSame(ButtonAction.TERRAN_BUILD, mode.getPlacementAction(), "the placing action is kept");

        mode.startPlacement(ButtonAction.PROTOSS_BUILD, BUILDING_TYPE, null);

        Assertions.assertTrue(translator.handleInput(createPress(PointerButton.LEFT)));
        Assertions.assertFalse(mode.getTargeting().isActive(), "an issued placement ends the mode");

        mode.startPlacement(ButtonAction.TERRAN_BUILD, -1, null);

        Assertions.assertFalse(mode.getTargeting().isActive(), "no building type stays normal");
        Assertions.assertEquals(List.of("target " + UNIT_ORDER + " at " + PRESS_X + "," + PRESS_Y,
                                        "target " + UNIT_ORDER + " at " + PRESS_X + "," + PRESS_Y,
                                        "place " + BUILDING_TYPE), handler.clicks);
    }

    @Test
    void get_placement_order_should_follow_the_placing_action() {
        InterfaceMode mode = new InterfaceMode();

        Assertions.assertEquals(-1, mode.getPlacementOrder(), "the normal mode has no placement order");

        Map<ButtonAction, Integer> orders = Map.of(ButtonAction.ZERG_BUILD, DRONE_START_BUILD_ORDER,
                                                   ButtonAction.TERRAN_BUILD, PLACE_BUILDING_ORDER,
                                                   ButtonAction.PROTOSS_BUILD, PLACE_PROTOSS_BUILDING_ORDER,
                                                   ButtonAction.BUILD_ADDON, PLACE_ADDON_ORDER,
                                                   ButtonAction.PLACE_NYDUS_EXIT, BUILD_NYDUS_EXIT_ORDER,
                                                   ButtonAction.LAND, BUILDING_LAND_ORDER,
                                                   ButtonAction.PLACE_BEACON, CTFCOP2_ORDER);

        for (Map.Entry<ButtonAction, Integer> entry : orders.entrySet()) {
            mode.startPlacement(entry.getKey(), BUILDING_TYPE, null);

            Assertions.assertEquals(entry.getValue(), mode.getPlacementOrder(), entry.getKey().name());
        }

        mode.clear();

        Assertions.assertEquals(-1, mode.getPlacementOrder(), "a left placement has no order");
        Assertions.assertEquals(-1, ButtonAction.ATTACK.getPlacementOrder());
    }
}
