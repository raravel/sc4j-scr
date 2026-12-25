package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.EditableSelection;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.scr.client.ClientReplayScenario;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.RecordingCommandSink;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Verifies that SC:R's screen selection submits the native selection commands, picks the unit under a screen position and shows the native
 * selection box of a drag in a replay state.
 */
@RequiresInstallation
final class ScrScreenSelectionTest {
    private static final int COMMAND_CENTER = 106;
    private static final int INTERACTION_FRAME = 6000;

    private static final int GAME_SPEED_SETTING = 4;
    private static final int REPLAY_SPEED = 1;

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;

    private static final int BYTE_MASK = 0xFF;

    /**
     * The offset of the first unit handle in a selection payload, after the unit count byte.
     */
    private static final int FIRST_HANDLE_OFFSET = 1;

    /**
     * The map pixels the test drag runs right and down from its start.
     */
    private static final int DRAG_EXTENT = 64;

    private static @NotNull ClientSession startAtInteractionFrame() throws IOException {
        return ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, INTERACTION_FRAME);
    }

    private static int readHandle(byte @NotNull [] payload, int offset) {
        int handle = 0;

        for (int index = 0; index < Integer.BYTES; index++) {
            handle |= (payload[offset + index] & BYTE_MASK) << index * Byte.SIZE;
        }

        return handle;
    }

    private static @NotNull ClientCamera createCamera(@NotNull ScrGameView view) {
        GameViewport viewport = new GameViewport();
        ClientCamera camera = new ClientCamera(view.getMapWidth(), view.getMapHeight());

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);
        camera.setViewport(viewport);
        camera.setNativeZoom();

        return camera;
    }

    private static @NotNull ConsoleModel createConsole(@NotNull Game game) {
        ConsoleModel console = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));

        console.update(0, CommandCard.Perspective.PLAYER, true, GAME_SPEED_SETTING, REPLAY_SPEED);

        return console;
    }

    @Test
    void select_should_submit_the_native_selection_command_of_the_unit() throws IOException {
        try (ClientSession session = startAtInteractionFrame()) {
            Game game = session.getGame();
            ConsoleModel console = createConsole(game);
            RecordingCommandSink sink = new RecordingCommandSink();
            WorldInterface world = new WorldInterface(console, sink, sink.getCommandTypes(), true, () -> 0L);
            ScrScreenSelection selection = new ScrScreenSelection(world, console.getSelection(), createCamera(console.getView()), () -> {
            });
            Unit commandCenter = ClientReplayScenario.findCompletedUnits(game, 0, COMMAND_CENTER).getFirst();

            selection.getSelection().select(commandCenter);

            RecordingCommandSink.Command select = sink.getCommands().getLast();

            Assertions.assertEquals(ReplayCommandIds.SELECT_121, select.getOpcode());
            Assertions.assertEquals(0, select.getPlayer());
            Assertions.assertEquals(1, select.getPayload()[0], "one unit");
            Assertions.assertSame(commandCenter,
                                  game.getUnitSystem().requireUnitPool().resolveHandle(readHandle(select.getPayload(), FIRST_HANDLE_OFFSET)));
        }
    }

    @Test
    void remove_should_submit_the_native_removal_of_a_selected_unit_only() throws IOException {
        try (ClientSession session = startAtInteractionFrame()) {
            Game game = session.getGame();
            ConsoleModel console = createConsole(game);
            RecordingCommandSink sink = new RecordingCommandSink();
            List<RecordingCommandSink.Command> submitted = sink.getCommands();
            WorldInterface world = new WorldInterface(console, sink, sink.getCommandTypes(), true, () -> 0L);
            EditableSelection selection = new ScrScreenSelection(world, console.getSelection(), createCamera(console.getView()), () -> {
            }).getSelection();
            List<Unit> commandCenters = ClientReplayScenario.findCompletedUnits(game, 0, COMMAND_CENTER);
            Unit selected = commandCenters.getFirst();

            console.showLocalSelection(selected);

            int count = submitted.size();

            Assertions.assertTrue(selection.contains(selected));
            Assertions.assertFalse(selection.remove(ClientReplayScenario.findCompletedUnits(game, 1, COMMAND_CENTER).getFirst()),
                                   "a unit outside the selection");
            Assertions.assertEquals(count, submitted.size(), "no command for a unit outside the selection");
            Assertions.assertTrue(selection.remove(selected));
            Assertions.assertEquals(ReplayCommandIds.SELECT_REMOVE_121, submitted.getLast().getOpcode());
            Assertions.assertSame(selected, game.getUnitSystem().requireUnitPool()
                                                .resolveHandle(readHandle(submitted.getLast().getPayload(), FIRST_HANDLE_OFFSET)));
        }
    }

    @Test
    void picker_picks_the_unit_under_a_screen_position() throws IOException {
        try (ClientSession session = startAtInteractionFrame()) {
            Game game = session.getGame();
            ConsoleModel console = createConsole(game);
            RecordingCommandSink sink = new RecordingCommandSink();
            WorldInterface world = new WorldInterface(console, sink, sink.getCommandTypes(), true, () -> 0L);
            ClientCamera camera = createCamera(console.getView());
            ScrScreenSelection selection = new ScrScreenSelection(world, console.getSelection(), camera, () -> {
            });
            Unit commandCenter = ClientReplayScenario.findCompletedUnits(game, 0, COMMAND_CENTER).getFirst();

            camera.centerOn(commandCenter.getPositionX(), commandCenter.getPositionY());

            CommandTarget target = selection.getPicker().pick(camera.worldToScreenX(commandCenter.getPositionX()),
                                                              camera.worldToScreenY(commandCenter.getPositionY()));

            Assertions.assertNotNull(target);
            Assertions.assertSame(commandCenter, target.getUnit());
        }
    }

    @Test
    void drag_shows_the_native_selection_box_on_the_screen() throws IOException {
        try (ClientSession session = startAtInteractionFrame()) {
            Game game = session.getGame();
            ConsoleModel console = createConsole(game);
            RecordingCommandSink sink = new RecordingCommandSink();
            WorldInterface world = new WorldInterface(console, sink, sink.getCommandTypes(), true, () -> 0L);
            ClientCamera camera = createCamera(console.getView());
            ScrScreenSelection selection = new ScrScreenSelection(world, console.getSelection(), camera, world::cancelDragSelection);
            SelectionDrag drag = selection.getDrag();
            Unit commandCenter = ClientReplayScenario.findCompletedUnits(game, 0, COMMAND_CENTER).getFirst();
            int startX = commandCenter.getPositionX();
            int startY = commandCenter.getPositionY();

            camera.centerOn(startX, startY);

            Assertions.assertFalse(drag.isDragging());

            world.handleLeftPress(startX, startY, false);
            world.handlePointerMove(startX + DRAG_EXTENT, startY + DRAG_EXTENT, 0, -1);

            Assertions.assertTrue(drag.isDragging());
            Assertions.assertEquals(camera.worldToScreenX(startX), drag.getLeft());
            Assertions.assertEquals(camera.worldToScreenY(startY), drag.getTop());
            Assertions.assertEquals(camera.worldToScreenX(startX + DRAG_EXTENT), drag.getRight());
            Assertions.assertEquals(camera.worldToScreenY(startY + DRAG_EXTENT), drag.getBottom());

            selection.cancelDrag();

            Assertions.assertFalse(drag.isDragging(), "a cancelled drag ends without a selection");
        }
    }
}
