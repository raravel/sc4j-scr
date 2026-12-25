package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks the command display of SC:R's HUD: its grid of the native card, the buttons that fit it and the buttons a changed grid keeps.
 */
final class ScrCommandDisplayTest {
    /**
     * The native card: three columns and three rows.
     */
    private static final int NATIVE_COLUMNS = 3;
    private static final int NATIVE_ROWS = 3;
    private static final int NATIVE_CELLS = 9;

    /**
     * The cells of the test buttons: the bottom right cell of the native card and a cell outside a two-by-two grid.
     */
    private static final int LAST_COLUMN = 2;
    private static final int LAST_ROW = 2;
    private static final int SMALL_COLUMNS = 2;
    private static final int SMALL_ROWS = 2;

    private static final @NotNull CommandAction NO_ACTION = new CommandAction() {
        @Override
        public boolean isTargeted() {
            return false;
        }

        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            return true;
        }
    };

    private static @NotNull CommandButton createButton(@NotNull String label) {
        return CommandButton.builder(label, NO_ACTION).build();
    }

    private static @NotNull CommandButton createButton(@NotNull String label, int column, int row) {
        return CommandButton.builder(label, NO_ACTION).setCell(column, row).build();
    }

    @Test
    void display_starts_empty_with_the_native_grid_in_a_hud_area() {
        ScrCommandDisplay display = new ScrCommandDisplay();

        Assertions.assertEquals(List.of(), display.getButtons());
        Assertions.assertEquals(NATIVE_CELLS, display.getCellCount());
        Assertions.assertInstanceOf(HudArea.class, display.getWidget());
        Assertions.assertSame(display.getWidget(), display.getWidget());
    }

    @Test
    void set_buttons_should_keep_named_and_free_buttons_in_order() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        CommandButton last = createButton("Last", LAST_COLUMN, LAST_ROW);
        CommandButton free = createButton("Free");
        CommandButton first = createButton("First", 0, 0);

        display.setButtons(List.of(last, free, first));

        Assertions.assertEquals(List.of(last, free, first), display.getButtons());
    }

    @Test
    void set_buttons_should_take_a_copy() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = new ArrayList<>(List.of(createButton("First", 0, 0)));

        display.setButtons(buttons);
        buttons.clear();

        Assertions.assertEquals(1, display.getButtons().size());
    }

    @Test
    void set_buttons_should_throw_when_two_buttons_share_a_cell() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = List.of(createButton("First", 1, 1), createButton("Second", 1, 1));

        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setButtons(buttons));
        Assertions.assertEquals(List.of(), display.getButtons());
    }

    @Test
    void set_buttons_should_throw_when_a_cell_is_outside_the_grid() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = List.of(createButton("Outside", NATIVE_COLUMNS, 0));

        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setButtons(buttons));
    }

    @Test
    void set_buttons_should_throw_when_there_are_more_buttons_than_cells() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = new ArrayList<>();

        for (int index = 0; index <= NATIVE_CELLS; index++) {
            buttons.add(createButton("Free " + index));
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setButtons(buttons));
    }

    @Test
    void set_grid_should_keep_the_buttons_when_they_fit_the_new_grid() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = List.of(createButton("First", 0, 0), createButton("Free"));

        display.setButtons(buttons);
        display.setGrid(SMALL_COLUMNS, SMALL_ROWS);

        Assertions.assertEquals(buttons, display.getButtons());
        Assertions.assertEquals(SMALL_COLUMNS * SMALL_ROWS, display.getCellCount());
    }

    @Test
    void set_grid_should_drop_the_buttons_when_they_do_not_fit_the_new_grid() {
        ScrCommandDisplay display = new ScrCommandDisplay();

        display.setButtons(List.of(createButton("First", 0, 0), createButton("Last", LAST_COLUMN, LAST_ROW)));
        display.setGrid(SMALL_COLUMNS, SMALL_ROWS);

        Assertions.assertEquals(List.of(), display.getButtons());
        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setButtons(List.of(createButton("Last", LAST_COLUMN, LAST_ROW))));
    }

    @Test
    void set_grid_should_throw_when_a_count_is_not_positive() {
        ScrCommandDisplay display = new ScrCommandDisplay();
        List<CommandButton> buttons = List.of(createButton("Last", LAST_COLUMN, LAST_ROW));

        display.setButtons(buttons);

        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setGrid(0, NATIVE_ROWS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> display.setGrid(NATIVE_COLUMNS, -1));
        Assertions.assertEquals(NATIVE_CELLS, display.getCellCount());
        Assertions.assertEquals(buttons, display.getButtons());
    }
}
