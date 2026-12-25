package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Places SC:R's HUD at the native console, SC:R's {@link HudLayout}. It places the console's dialogs and gives the console the placed layout it
 * draws and hits ({@link Console#setLayout}): the dialogs of the race console move with the remastered art for the interface width
 * ({@link HdConsoleLayout}) and then to where the game's plugins place them ({@link ScrConsolePlacement}); the dialogs of the observer console
 * stand where its frames put them. The placed layout fits the window's interface surface ({@link ConsoleLayout#setViewport}).
 * <p>
 * The HUD's parts take the screen rectangles of what shows them: the console plate the console strip below the play view, the resource display,
 * the minimap, the selection display and the command display their console dialogs, the replay controls the replay pane of the observer console
 * (its command card dialog) through the queue region, and the message display the rows of the message lines. A part whose dialog is hidden, by
 * the placement or a closed pane of the observer console ({@link Console#findShownDialog}), is hidden, and so is every other part while the
 * console is not drawn; the observer console shows no resource display and no command display. The console plate, whose hit is the console
 * art's mask ({@link ScrConsolePlate}), is shown while the console is drawn, and while the game's plugins hide it and the play view still ends
 * at it; a hidden console under a play view of the whole window height
 * ({@link GameViewport#isFullHeightView}) has no plate, and its art takes no press. The view insets are the edges of the window outside the
 * game view's columns and below the play view's rows ({@link GameViewport#getViewInsetRight}, {@link GameViewport#getViewInsetBottom}). The
 * command grid is the native card's columns and rows ({@link CommandCard#COLUMNS}, {@link CommandCard#ROWS}).
 */
public final class ScrHudLayout implements HudLayout {
    /**
     * The interface rows of the message area: from the first rotating line to the bottom of the status line.
     */
    private static final int MESSAGE_AREA_HEIGHT = MessageAreaUtils.STATUS_ROW + MessageAreaUtils.ROW_STEP - MessageAreaUtils.FIRST_ROW;

    /**
     * The placement's names of the console layout's dialogs, in the order of {@link ConsoleLayout#createPlacedLayout}.
     */
    private static final ScrConsolePlacement.@NotNull Dialog @NotNull [] PLACED_DIALOGS = {
            ScrConsolePlacement.Dialog.COMMAND_CARD, ScrConsolePlacement.Dialog.SELECTION, ScrConsolePlacement.Dialog.RESOURCES,
            ScrConsolePlacement.Dialog.PORTRAIT, ScrConsolePlacement.Dialog.MINIMAP, ScrConsolePlacement.Dialog.MENU
    };

    /**
     * The console that the layout places: its installed dialogs, how they are placed, and the placed layout it draws.
     */
    public interface Console {
        /**
         * Finds the dialogs of the shown console before the placement: the race console's dialogs as installed, or the observer console's
         * dialogs where its frames put them for the interface width.
         *
         * @return the dialogs, or {@code null} while the console has loaded none
         */
        @Nullable ConsoleLayout findInstalledLayout();

        /**
         * @return {@code true} if the installed dialogs are the observer console's, {@code false} otherwise
         */
        boolean isObserverConsole();

        /**
         * @return {@code true} if the race console shows the remastered art, whose dialogs move for a wide interface, {@code false} otherwise
         */
        boolean isRemastered();

        /**
         * @return the arrangement of the remastered race console in a wide interface
         */
        HdConsoleLayout.@NotNull Variant getHdVariant();

        /**
         * @return how the game's plugins place the race console's dialogs, or {@code null} for the installed console
         */
        @Nullable ScrConsolePlacement getPlacement();

        /**
         * Sets the placed layout the console draws and hits.
         *
         * @param layout the placed layout, fitted to the window
         */
        void setLayout(@NotNull ConsoleLayout layout);

        /**
         * Finds a dialog of the placed layout while the console shows it.
         *
         * @param dialog the dialog
         * @return the placed dialog, or {@code null} if the placement hides it, a closed pane of the observer console hides it, or no layout is placed
         */
        @Nullable DialogLayout findShownDialog(ScrConsolePlacement.@NotNull Dialog dialog);
    }

    /**
     * Places one dialog and its controls: a moved dialog or control at its place in the classic screen, which stands where the dialog's anchor
     * puts it in the interface width ({@link ScrConsolePlacement.Anchor#computeClassicLeft}), a hidden dialog past the interface's right edge; the
     * controls of a hidden dialog are hidden with it, and the console neither draws nor hits a hidden dialog
     * ({@link ConsoleView#isConsoleDialogShown}). A hidden control keeps its place, and the console neither draws nor hits it nor lets it take a
     * hotkey ({@link ConsoleView#isConsoleControlShown}); a dialog with a placed control is a new layout, whose runtime state the console hides
     * the control in ({@link ConsoleDialog#hideControls}). The minimap dialog first grows or shrinks with its area to the minimap size of the
     * placement, its bottom-left corner kept ({@link DialogLayout#createResizedLayout}), so that a moved dialog keeps its top left and an unmoved
     * one the bottom of its area.
     *
     * @param layout         the dialog
     * @param dialog         the dialog's name in the placement
     * @param placement      the placement
     * @param interfaceWidth the interface width
     * @return the placed dialog, or {@code layout} when neither it nor a control of it is placed and its size is the installed one
     */
    static @NotNull DialogLayout placeDialog(@NotNull DialogLayout layout,
                                             ScrConsolePlacement.@NotNull Dialog dialog,
                                             @NotNull ScrConsolePlacement placement,
                                             float interfaceWidth) {
        int minimapSize = placement.getMinimapSize();
        DialogLayout sized = dialog == ScrConsolePlacement.Dialog.MINIMAP && minimapSize != ScrConsolePlacement.MINIMAP_SIZE
                             ? layout.createResizedLayout(ScrConsolePlacement.MINIMAP_AREA_CONTROL, minimapSize, minimapSize)
                             : layout;
        int classicLeft = placement.getDialogAnchor(dialog).computeClassicLeft(interfaceWidth);
        int hiddenLeft = (int) Math.ceil(interfaceWidth);
        int[] controls = placement.getPlacedControls(dialog);
        int left = sized.getX();
        int top = sized.getY();

        if (placement.isDialogHidden(dialog)) {
            return sized.createPlacedLayout(hiddenLeft, top, id -> null);
        }

        if (placement.isDialogMoved(dialog)) {
            left = placement.getDialogLeft(dialog) + classicLeft;
            top  = placement.getDialogTop(dialog);
        } else if (controls.length == 0) {
            return sized;
        }

        return sized.createPlacedLayout(left, top, id -> {
            if (placement.isControlMoved(dialog, id)) {
                return new int[]{placement.getControlLeft(dialog, id) + classicLeft, placement.getControlTop(dialog, id)};
            }

            return null;
        });
    }

    /**
     * Sets a widget's bounds to the screen rectangle of a placed dialog.
     *
     * @param widget the widget
     * @param placed the placed layout, fitted to the window
     * @param dialog the placed dialog
     */
    private static void setDialogBounds(@NotNull Widget widget, @NotNull ConsoleLayout placed, @NotNull DialogLayout dialog) {
        float scale = placed.getScale();

        widget.setBounds(placed.toScreenX(dialog.getX()), placed.toScreenY(dialog.getY()), dialog.getWidth() * scale, dialog.getHeight() * scale);
    }


    private final @NotNull GameViewport viewport;
    private final @NotNull Console console;
    private final @NotNull BooleanSupplier consoleShown;
    private final @NotNull BooleanSupplier consoleDrawn;

    /**
     * The race console's dialogs moved for the interface width, the installed dialogs, the interface width and the arrangement they were moved
     * for.
     */
    private @Nullable ConsoleLayout wideLayout;
    private @Nullable ConsoleLayout wideBase;
    private float wideWidth;
    private HdConsoleLayout.@Nullable Variant wideVariant;

    /**
     * The layout with the placement's dialog and control moves, the layout it was moved from, the placement and its change count.
     */
    private @Nullable ConsoleLayout placedLayout;
    private @Nullable ConsoleLayout placedBase;
    private @Nullable ScrConsolePlacement placedFrom;
    private long placedChange;

    /**
     * Creates a {@link ScrHudLayout} instance.
     *
     * @param viewport     the client's screen geometry: the window, the interface and the game view
     * @param console      the console whose dialogs the layout places
     * @param consoleShown whether the console is shown, also while the game's plugins hide it
     * @param consoleDrawn whether the console is drawn
     */
    public ScrHudLayout(@NotNull GameViewport viewport, @NotNull Console console,
                        @NotNull BooleanSupplier consoleShown, @NotNull BooleanSupplier consoleDrawn) {
        this.viewport     = viewport;
        this.console      = console;
        this.consoleShown = consoleShown;
        this.consoleDrawn = consoleDrawn;

        this.wideLayout  = null;
        this.wideBase    = null;
        this.wideWidth   = -1;
        this.wideVariant = null;

        this.placedLayout = null;
        this.placedBase   = null;
        this.placedFrom   = null;
        this.placedChange = -1;
    }

    /**
     * @return the number of button columns of the command display, positive
     */
    @Override
    public int getCommandColumns() {
        return CommandCard.COLUMNS;
    }

    /**
     * @return the number of button rows of the command display, positive
     */
    @Override
    public int getCommandRows() {
        return CommandCard.ROWS;
    }


    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    @Override
    public void layOut(@NotNull HudLayer hud, float width, float height) {
        float playRows = this.viewport.getPlayRows();
        boolean drawn = this.consoleDrawn.getAsBoolean();
        ConsoleLayout placed = this.placeConsole();
        boolean observer = placed != null && this.console.isObserverConsole();
        HudPart plate = hud.getConsolePlate();

        hud.setViewInsets(this.viewport.getGameLeft(), 0, this.viewport.getViewInsetRight(width), this.viewport.getViewInsetBottom(height));

        if (plate != null) {
            Widget widget = plate.getWidget();

            widget.setBounds(0, Math.min(playRows, height), width, Math.max(0, height - playRows));
            widget.setVisible(this.consoleShown.getAsBoolean() && (drawn || !this.viewport.isFullHeightView()));
        }

        this.placePart(hud.getResourceDisplay(), placed, drawn && !observer, ScrConsolePlacement.Dialog.RESOURCES);
        this.placePart(hud.getMinimapDisplay(), placed, drawn, ScrConsolePlacement.Dialog.MINIMAP);
        this.placePart(hud.getSelectionDisplay(), placed, drawn, ScrConsolePlacement.Dialog.SELECTION);
        this.placePart(hud.getCommandDisplay(), placed, drawn && !observer, ScrConsolePlacement.Dialog.COMMAND_CARD);
        this.placeReplayControls(hud, placed, drawn && observer);
        this.placeMessages(hud.getMessageDisplay(), placed, drawn);
    }

    /**
     * Places the shown console's dialogs and gives the console the placed layout, fitted to the window.
     *
     * @return the placed layout, or {@code null} while the console has loaded no dialogs
     */
    private @Nullable ConsoleLayout placeConsole() {
        ConsoleLayout installed = this.console.findInstalledLayout();

        if (installed == null) {
            return null;
        }

        ConsoleLayout placed = this.console.isObserverConsole() ? installed : this.placeDialogs(this.widenLayout(installed));

        placed.setViewport(this.viewport);
        this.console.setLayout(placed);

        return placed;
    }

    /**
     * Moves the race console's installed dialogs for the interface width while the console shows the remastered art.
     *
     * @param installed the installed dialogs
     * @return the moved dialogs, the same layout while the width and the arrangement are unchanged, or {@code installed} for the classic art
     */
    private @NotNull ConsoleLayout widenLayout(@NotNull ConsoleLayout installed) {
        if (!this.console.isRemastered()) {
            return installed;
        }

        float interfaceWidth = this.viewport.getInterfaceWidth();
        HdConsoleLayout.Variant variant = this.console.getHdVariant();
        ConsoleLayout wide = this.wideLayout;

        if (wide == null || this.wideBase != installed || this.wideWidth != interfaceWidth || this.wideVariant != variant) {
            wide             = HdConsoleLayout.createLayout(installed, interfaceWidth, variant);
            this.wideLayout  = wide;
            this.wideBase    = installed;
            this.wideWidth   = interfaceWidth;
            this.wideVariant = variant;
        }

        return wide;
    }

    /**
     * Moves the dialogs of a layout and their controls to the places the placement gives them, in the classic screen at each dialog's anchor,
     * and the hidden dialogs out of the interface.
     *
     * @param base the layout of the interface width
     * @return the layout with the dialogs placed, the same layout while the placement is unchanged, or {@code base} without a placed dialog
     */
    private @NotNull ConsoleLayout placeDialogs(@NotNull ConsoleLayout base) {
        ScrConsolePlacement placement = this.console.getPlacement();

        if (placement == null) {
            return base;
        }

        ConsoleLayout placed = this.placedLayout;

        if (placed != null && this.placedBase == base && this.placedFrom == placement && this.placedChange == placement.getChangeCount()) {
            return placed;
        }

        DialogLayout[] dialogs = {base.getCommandButtons(), base.getSelectionPanel(), base.getResources(),
                                  base.getPortrait(), base.getMinimap(), base.getMenu()};
        boolean moved = false;

        for (int index = 0; index < dialogs.length; index++) {
            DialogLayout dialog = placeDialog(dialogs[index], PLACED_DIALOGS[index], placement, base.getInterfaceWidth());

            moved |= dialog != dialogs[index];

            dialogs[index] = dialog;
        }

        placed            = moved ? base.createPlacedLayout(dialogs[0], dialogs[1], dialogs[2], dialogs[3], dialogs[4], dialogs[5]) : base;
        this.placedLayout = placed;
        this.placedBase   = base;
        this.placedFrom   = placement;
        this.placedChange = placement.getChangeCount();

        return placed;
    }

    /**
     * Places a part at the screen rectangle of its console dialog, or hides it while the dialog is not shown.
     *
     * @param part   the part, or {@code null} if the HUD has none in the role
     * @param placed the placed layout, or {@code null} while the console has loaded no dialogs
     * @param shown  whether the part may be shown
     * @param dialog the part's console dialog
     */
    private void placePart(@Nullable HudPart part, @Nullable ConsoleLayout placed, boolean shown, ScrConsolePlacement.@NotNull Dialog dialog) {
        if (part == null) {
            return;
        }

        Widget widget = part.getWidget();
        DialogLayout shownDialog = placed != null && shown ? this.console.findShownDialog(dialog) : null;

        if (placed == null || shownDialog == null) {
            widget.setVisible(false);

            return;
        }

        setDialogBounds(widget, placed, shownDialog);
        widget.setVisible(true);
    }

    /**
     * Places the queue region with the replay controls at the replay pane of the observer console, its command card dialog, or hides the region.
     *
     * @param hud    the HUD layer
     * @param placed the placed layout, or {@code null} while the console has loaded no dialogs
     * @param shown  whether the replay controls may be shown
     */
    private void placeReplayControls(@NotNull HudLayer hud, @Nullable ConsoleLayout placed, boolean shown) {
        Panel region = hud.getQueueRegion();
        ReplayControls controls = hud.getReplayControls();
        DialogLayout pane = placed != null && shown && controls != null
                            ? this.console.findShownDialog(ScrConsolePlacement.Dialog.COMMAND_CARD)
                            : null;

        if (placed == null || controls == null || pane == null) {
            region.setVisible(false);

            return;
        }

        setDialogBounds(region, placed, pane);
        region.setVisible(true);
        controls.getWidget().setBounds(0, 0, region.getWidth(), region.getHeight());
    }

    /**
     * Places the message display over the rows of the message lines across the interface width, or hides it.
     *
     * @param messages the message display, or {@code null} if the HUD has none
     * @param placed   the placed layout, or {@code null} while the console has loaded no dialogs
     * @param shown    whether the message display may be shown
     */
    private void placeMessages(@Nullable MessageDisplay messages, @Nullable ConsoleLayout placed, boolean shown) {
        if (messages == null) {
            return;
        }

        Widget widget = messages.getWidget();

        if (placed == null || !shown) {
            widget.setVisible(false);

            return;
        }

        float scale = placed.getScale();

        widget.setBounds(placed.toScreenX(0), placed.toScreenY(MessageAreaUtils.FIRST_ROW),
                         placed.getInterfaceWidth() * scale, MESSAGE_AREA_HEIGHT * scale);
        widget.setVisible(true);
    }
}
