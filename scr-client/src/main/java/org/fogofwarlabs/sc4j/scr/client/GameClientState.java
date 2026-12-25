package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.ScreenInput;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.command.HotkeyPress;
import org.fogofwarlabs.sc4j.scr.client.ui.console.*;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.CompositionState;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.input.GameAccelerators;
import org.fogofwarlabs.sc4j.scr.client.ui.input.VirtualKeys;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.AllianceDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.NetworkWaitDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ReplaySideBar;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrInputModifiers;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrMouseInput;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Routes window input through the running game, replay or loading interface. The client owns the session and interface resources used by
 * this state. The steps before the dialogs run as a client-wide input handler ({@link #handleLeadingInput}), the console dialogs act on the
 * dialog the layer stack hands an event ({@link #handleDialogInput}), and the game screen's route takes the rest ({@link #createInputRoute}).
 * The drags of the interface run on the pointer capture of the client's layers.
 */
final class GameClientState implements ClientState {
    private static final @NotNull Logger LOGGER = Logger.of(GameClientState.class);

    /**
     * The menu button of the console dialog {@code stat_f10}.
     */
    private static final int CONSOLE_MENU_BUTTON = 1;
    /**
     * The last cargo slot of the selection panel {@code statdata} ({@code 18..32}); the group grid follows ({@code 33..44}).
     */
    private static final int LAST_CARGO_CONTROL = 32;
    /**
     * The minimap terrain button (minimap control {@code 2}).
     */
    private static final int MINIMAP_TERRAIN_BUTTON = 2;
    /**
     * The minimap Diplomacy button of a network game (minimap control {@code 4}), which opens the alliance dialog.
     */
    private static final int MINIMAP_DIPLOMACY_BUTTON = 4;
    /**
     * The minimap Message button of a network game (minimap control {@code 3}).
     */
    private static final int MINIMAP_MESSAGE_BUTTON = 3;

    /**
     * The target zoom factor of one mouse-wheel step.
     */
    private static final double WHEEL_ZOOM_STEP = 1.2;

    /**
     * The asset warning prefix of a failed pointer move or map interaction.
     */
    private static final @NotNull String POINTER_WARNING_PREFIX = "Pointer: ";
    /**
     * The asset warning prefix of a failed dialog update.
     */
    private static final @NotNull String DIALOGS_WARNING_PREFIX = "Dialogs: ";

    private static final int REPLAY_SEEK_CONTROL = 10;
    private static final int REPLAY_SEEK_LEFT_PADDING = 2;
    private static final int REPLAY_SEEK_RIGHT_PADDING = 3;

    private static final int TILE_ROUNDING_BIAS = TerrainTileset.TILE_SIZE - 1;
    private static final int VIEW_HALF_DIVISOR = 2;

    /**
     * Reads the client's pointer for the camera drag.
     */
    private static final class ClientPointer implements CameraPanDrag.Pointer {
        private final @NotNull Main main;

        /**
         * Creates a {@link ClientPointer} instance.
         *
         * @param main the client that records the pointer
         */
        private ClientPointer(@NotNull Main main) {
            this.main = main;
        }

        /**
         * @return the client's pointer column in framebuffer pixels
         */
        @Override
        public float getX() {
            return this.main.pointerHorizontal;
        }

        /**
         * @return the client's pointer row in framebuffer pixels
         */
        @Override
        public float getY() {
            return this.main.pointerVertical;
        }
    }


    /**
     * Converts the modifier mask of a window input event to the modifier mask game plugins see.
     *
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return the held Shift, Control and Alt keys ({@link ScrInputModifiers} bits)
     */
    private static int toPluginModifiers(int modifiers) {
        int converted = 0;

        if (KeyModifier.SHIFT.isIn(modifiers)) {
            converted |= ScrInputModifiers.SHIFT;
        }

        if (KeyModifier.CONTROL.isIn(modifiers)) {
            converted |= ScrInputModifiers.CONTROL;
        }

        if (KeyModifier.ALT.isIn(modifiers)) {
            converted |= ScrInputModifiers.ALT;
        }

        return converted;
    }

    /**
     * @param button a window pointer button
     * @return the button game plugins see, or {@code null} for a button they do not see
     */
    private static ScrMouseInput.@Nullable Button toPluginButton(@NotNull PointerButton button) {
        return switch (button) {
            case LEFT -> ScrMouseInput.Button.LEFT;
            case RIGHT -> ScrMouseInput.Button.RIGHT;
            case MIDDLE -> ScrMouseInput.Button.MIDDLE;
            default -> null;
        };
    }

    /**
     * @param event an input event
     * @return the button of a button press or release, or {@code null} for another event or a press or release without button
     */
    private static @Nullable PointerButton findButton(@NotNull InputEvent event) {
        InputEvent.Type type = event.getType();

        return type == InputEvent.Type.BUTTON_PRESSED || type == InputEvent.Type.BUTTON_RELEASED ? event.getButton() : null;
    }


    /**
     * The in-game dialogs this state put on the client's dialog stack, bottom first.
     */
    private final @NotNull List<ScrDialog> gameDialogLayers;
    /**
     * The console dialog of each console dialog among {@link #gameDialogLayers}.
     */
    private final @NotNull Map<ScrDialog, ConsoleDialog> consoleDialogs;

    private final @NotNull Main main;

    private final @NotNull UnitInspection inspection;
    private final @NotNull ChatPrompt chatPrompt;
    /**
     * The key and mouse button presses delivered to the game's plugins.
     */
    private final @NotNull GamePluginInput pluginInput;

    /**
     * The drags of the game interface, which run on the pointer capture of the client's layers ({@link #findCapture}): button releases go to the
     * running one first, and a modal dialog over the game or the window's focus loss cancels it.
     */
    private final @NotNull MinimapDrag minimapDrag;
    private final @NotNull SelectionBoxDrag selectionBoxDrag;
    private final @NotNull CameraPanDrag cameraPanDrag;

    /**
     * The input route while no game screen is built: the key step, the console step without a HUD and the map step ({@link #getInputRoute}).
     */
    private final @NotNull ScreenInput route;

    /**
     * Whether the game view's current left press was a double press.
     */
    private boolean pendingDoubleClick;
    /**
     * Whether the last press was a double press of the game's detector.
     */
    private boolean lastPressDouble;

    /**
     * The {@code /zoom on|off} choice of the mouse-wheel zoom (a client feature), or {@code null} until a command chooses: the wheel then zooms in
     * the replay viewer and not in live games.
     */
    private @Nullable Boolean wheelZoom;
    /**
     * Whether a middle or right press over the game view drags the camera ({@code /pan on}, a client feature; off by default).
     */
    private boolean dragPan;

    /**
     * Creates a {@link GameClientState} instance.
     *
     * @param main          the client that still owns the session and the interface objects
     * @param chatCaretKeys whether the open chat line takes Left, Right, Home and End ({@link ChatPrompt#ChatPrompt(boolean, CompositionState)})
     */
    GameClientState(@NotNull Main main, boolean chatCaretKeys) {
        this.gameDialogLayers = new ArrayList<>();
        this.consoleDialogs   = new IdentityHashMap<>();

        this.main = main;

        this.inspection  = new UnitInspection();
        this.chatPrompt  = new ChatPrompt(chatCaretKeys, main::isComposing);
        this.pluginInput = new GamePluginInput();

        this.minimapDrag      = new MinimapDrag(this::followMinimapDrag);
        this.selectionBoxDrag = new SelectionBoxDrag(this::selectWithBox, this::closeSelectionBox);
        this.cameraPanDrag    = new CameraPanDrag(this::panCamera, new ClientPointer(main));

        this.route = this.createRoute(null);

        this.pendingDoubleClick = false;
        this.lastPressDouble    = false;

        this.wheelZoom = null;
        this.dragPan   = false;
    }

    /**
     * @return the typed line (chat box or client command prompt)
     */
    @NotNull ChatPrompt getChatPrompt() {
        return this.chatPrompt;
    }

    /**
     * @return the developer inspection of the clicked map placement
     */
    @NotNull UnitInspection getInspection() {
        return this.inspection;
    }

    /**
     * Returns the input route while no game screen is built ({@link #createInputRoute}): the game interface's steps without the screen's HUD
     * step.
     *
     * @return the input route without a game screen
     */
    @NotNull ScreenInput getInputRoute() {
        return this.route;
    }

    /**
     * Creates the input route of a game screen, the game interface's steps in this order: the keys and typed characters ({@link #onKeyEvent},
     * {@link #onCharacterTyped}), the buttons the screen's HUD step hands to the HUD parts under the pointer, the cover of a game popup, the
     * replay side bar and the console plate among them ({@link #handleConsoleStep}), and the map step ({@link #handleMapStep}). A step takes the
     * events it used; a pointer move only follows.
     *
     * @param context the context of the screen being built
     * @return the input route of the game screen
     */
    @NotNull ScreenInput createInputRoute(GameScreen.@NotNull PartContext context) {
        return this.createRoute(context.getHudStep());
    }

    /**
     * Creates an input route with the game interface's steps: the key step, the console step and the map step.
     *
     * @param hudStep the HUD step of the game screen the console step runs, or {@code null} for a route without a game screen
     * @return the input route
     */
    private @NotNull ScreenInput createRoute(@Nullable InputHandler hudStep) {
        ScreenInput created = new ScreenInput();

        created.addHandler(this::handleKeyStep);
        created.addHandler(event -> this.handleConsoleStep(event, hudStep));
        created.addHandler(this::handleMapStep);

        return created;
    }

    /**
     * @return the pointer capture of the client's layers, which runs the drags of the game interface, or {@code null} without the client's context
     */
    private @Nullable PointerCapture findCapture() {
        ClientContext context = this.main.clientContext;

        return context == null ? null : context.getLayers().getPointerCapture();
    }

    /**
     * @return {@code true} if the running drag confines the pointer (the minimap drag or the selection box), {@code false} otherwise
     */
    boolean isPointerConfined() {
        PointerCapture capture = this.findCapture();
        PointerDrag drag = capture == null ? null : capture.getDrag();

        return drag == this.minimapDrag || drag == this.selectionBoxDrag;
    }

    /**
     * Cancels the running drag of the game interface without its release action; a cancelled selection box selects nothing.
     */
    void cancelPointerCapture() {
        PointerCapture capture = this.findCapture();

        if (capture != null && this.isInterfaceDrag(capture.getDrag())) {
            capture.cancel();
        }
    }

    /**
     * @param drag a drag of the pointer capture
     * @return {@code true} if the drag is one of the game interface's, {@code false} otherwise
     */
    private boolean isInterfaceDrag(@Nullable PointerDrag drag) {
        return drag == this.minimapDrag || drag == this.selectionBoxDrag || drag == this.cameraPanDrag;
    }

    /**
     * Cancels a running selection box without its release action: it selects nothing.
     */
    void cancelSelectionBox() {
        this.cancelDrag(this.selectionBoxDrag);
    }

    /**
     * @return {@code true} if the mouse wheel zooms the game view (as {@code /zoom on|off} chose, else in the replay viewer only), {@code false} otherwise
     */
    boolean isWheelZoom() {
        Boolean chosen = this.wheelZoom;

        if (chosen != null) {
            return chosen;
        }

        return this.main.session != null && !this.main.requireSession().isLive();
    }

    /**
     * Sets whether the mouse wheel zooms the game view.
     *
     * @param wheelZoom whether the mouse wheel zooms the game view
     */
    void setWheelZoom(boolean wheelZoom) {
        this.wheelZoom = wheelZoom;
    }

    /**
     * @return {@code true} if a middle or right drag pans the camera, {@code false} otherwise
     */
    boolean isDragPan() {
        return this.dragPan;
    }

    /**
     * Sets whether a middle or right drag pans the camera; switching it off ends a running drag.
     *
     * @param dragPan whether a middle or right drag pans the camera
     */
    void setDragPan(boolean dragPan) {
        this.dragPan = dragPan;

        if (!dragPan) {
            this.cancelDrag(this.cameraPanDrag);
        }
    }


    /**
     * Runs the steps the native order puts before the dialogs, after the client's hotkeys.
     * <p>
     * A pointer move gives the game and the console the pointer and refreshes the dialogs ({@link #followPointer}); a button notes the double press
     * and the console's pointer, ends a press a plugin consumed, refreshes the dialogs while a drag runs (a modal dialog cancels it), and while the
     * console is shown seeks on the replay seek bar and presses the open list of the Messaging dialog ({@link #handleLeadingButton}); a key press
     * goes to the game's plugins ({@link #pressPluginKey}) and a key release ends a key they hold.
     *
     * @param event the event, pointer positions in framebuffer pixels
     * @return {@code true} if a step took the event, so neither the layers nor the state's other steps see it, {@code false} otherwise
     */
    @Override
    public boolean handleLeadingInput(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case POINTER_MOVED -> {
                this.followPointer();

                yield false;
            }
            case BUTTON_PRESSED, BUTTON_RELEASED -> this.handleLeadingButton(event);
            case KEY_PRESSED -> this.pressPluginKey(event.getKey(), VirtualKeys.of(event.getKey()), event.getModifiers());
            case KEY_RELEASED -> {
                this.releasePluginKey(VirtualKeys.of(event.getKey()), event.getModifiers());

                yield false;
            }
            default -> false;
        };
    }

    /**
     * Handles an input event the layer stack hands an open dialog: a left button goes to the dialog's control while the console takes input
     * ({@link #handleDialogButton}), and what the dialog does not take, and every other event, goes on through the game screen ({@link #onInput}).
     *
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack hands the event to
     * @param dialogEvent the event in the dialog's space
     */
    @Override
    public void handleDialogInput(@NotNull InputEvent event, @NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        if (findButton(event) == PointerButton.LEFT && this.handleDialogButton(event, dialog, dialogEvent)) {
            return;
        }

        this.onInput(event);
    }

    /**
     * Hovers the control under a pointer move in the dialog the layer stack hands the move to while the console takes input, nothing while the
     * pointer is outside the game view, and stores the hovered command card slot (statbtn controls {@code 1..9}) whose tooltip shows.
     *
     * @param dialog      the dialog the layer stack hands the move to
     * @param dialogEvent the move in the dialog's space
     */
    @Override
    public void hoverDialog(@NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        ConsoleLayout layout = this.findInteractiveConsoleLayout();

        if (layout == null) {
            return;
        }

        if (this.isPointerInView()) {
            dialog.hoverControl(dialogEvent);
        } else {
            dialog.setHovered(null);
        }

        Widget control = dialog.getHovered();
        ConsoleDialog hovered = this.consoleDialogs.get(dialog);

        if (hovered != null && hovered.getLayout() == layout.getCommandButtons() && control != null && control.getId() >= 1 &&
            control.getId() <= CommandCard.SLOT_COUNT) {
            this.main.requireConsoleView().setHoveredSlot(control.getId() - 1);
        }
    }

    /**
     * Handles one input event.
     *
     * @param event the event
     */
    @Override
    public void onInput(@NotNull InputEvent event) {
        GameScreen screen = this.main.getGameScreen();

        if (screen != null) {
            screen.handleInput(event);
        } else {
            this.route.handleInput(event);
        }
    }

    /**
     * Hands the key events to {@link #onKeyEvent} and the typed characters to {@link #onCharacterTyped}, the key step of the input route.
     *
     * @param event the event
     * @return {@code true} if the game interface used the key or the character, {@code false} otherwise
     */
    private boolean handleKeyStep(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case KEY_PRESSED, KEY_REPEATED, KEY_RELEASED -> this.onKeyEvent(event);
            case CHARACTER_TYPED -> this.onCharacterTyped(event.getCodePoint());
            default -> false;
        };
    }

    /**
     * Hands the pointer buttons no dialog took to the screen's HUD step while the console is shown, the console step of the input route: the HUD's
     * parts take the buttons on them ({@link ScrHudLayer}), the cover of a game popup every button, the replay side bar a left button, the console
     * plate every button on the console art ({@link ScrConsolePlate}) while the play view ends at the console, also while the game's plugins hide
     * the console, and the minimap of the drawn console the buttons on its bitmap ({@link Main#findMinimapGeometry}); the other buttons go on to
     * the map step. While no game popup is open, a press on the minimap goes on to the map step's minimap, and the middle button to the map
     * step's camera pan, which starts anywhere in the window. Without a game screen there is no HUD: an open game popup takes every button, and
     * the other buttons go on to the map step, which has no map view then ({@link Main#isOnMapView}).
     *
     * @param event   the event
     * @param hudStep the HUD step of the game screen, or {@code null} without a game screen
     * @return {@code true} if a HUD part or, without a game screen, an open game popup took the button, {@code false} otherwise
     */
    private boolean handleConsoleStep(@NotNull InputEvent event, @Nullable InputHandler hudStep) {
        PointerButton button = findButton(event);

        if (button == null || !this.main.isConsoleShown()) {
            return false;
        }

        boolean popupOpen = this.main.isGamePopupOpen();

        if (hudStep == null) {
            return popupOpen;
        }

        int[] minimap = this.main.findMinimapGeometry(this.main.pointerHorizontal, this.main.pointerVertical);
        boolean minimapPress = event.getType() == InputEvent.Type.BUTTON_PRESSED && ConsoleView.isInsideMinimap(minimap);

        if (!popupOpen && (button == PointerButton.MIDDLE || minimapPress)) {
            return false;
        }

        return hudStep.handleInput(event);
    }

    /**
     * Takes a pointer movement, a button or a wheel movement on the map, the map step of the input route: a pointer move follows the map pointer
     * ({@link #moveMapPointer}), a button goes to the minimap and the map while the console is shown ({@link #handleInterfaceButton}), else
     * starts a camera pan or selects ({@link #handleViewButton}), and a wheel movement scrolls the messages or zooms ({@link #onScrolled}).
     *
     * @param event the event
     * @return {@code true} if the map took the event, {@code false} otherwise and for a pointer move
     */
    private boolean handleMapStep(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case POINTER_MOVED -> {
                this.moveMapPointer();

                yield false;
            }
            case BUTTON_PRESSED, BUTTON_RELEASED -> {
                PointerButton button = event.getButton();
                boolean pressed = event.getType() == InputEvent.Type.BUTTON_PRESSED;

                yield button != null && (this.handleInterfaceButton(button, pressed, event.getModifiers()) || this.handleViewButton(button, pressed));
            }
            case WHEEL_SCROLLED -> this.onScrolled(event.getVerticalOffset());
            default -> false;
        };
    }

    /**
     * Starts a camera pan or selects at the pointer for a button the interface did not take: with {@code /pan} on, a middle press drags the camera
     * (a client feature), and a right press too without the game console, unless the game's plugins block the edge scroll; otherwise a left press
     * selects at the pointer, or seeks on the developer timeline.
     *
     * @param button  the button
     * @param pressed whether the button went down, else up
     * @return {@code true} if the press started a camera pan, selected or seeked, {@code false} otherwise
     */
    private boolean handleViewButton(@NotNull PointerButton button, boolean pressed) {
        boolean panning = this.dragPan && !this.main.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL);

        // With /pan on, the middle button drags the camera (a client feature); the right button only without the game console:
        // with the console, a right press the interface did not take has no action on the console panel.
        if (panning && (button == PointerButton.MIDDLE || button == PointerButton.RIGHT && !this.main.isConsoleShown())) {
            if (pressed && this.main.pointerHorizontal < this.main.gameViewport.getWindowWidth() &&
                this.main.pointerVertical < this.main.gameViewport.getWindowHeight()) {
                this.cameraPanDrag.start(button);
                this.beginDrag(this.cameraPanDrag);

                return true;
            }
        } else if (button == PointerButton.LEFT && pressed) {
            if (this.main.debugView && this.main.seekOnTimeline()) {
                return true;
            }

            if (this.main.session != null) {
                this.main.requireSession().selectAtScreen(this.main.pointerHorizontal, this.main.pointerVertical);
                this.inspection.clear();

                return true;
            }
        }

        return false;
    }

    /**
     * Handles a window key press, repeat or release; the game's plugins saw a play key before ({@link #handleLeadingInput}). A release only ends
     * the chat line's hold of the key and is never used.
     *
     * @param event the key event
     * @return {@code true} if the game interface used the key (the typed line, an accelerator, a popup, a hotkey or a key of the interface), {@code false} otherwise
     */
    boolean onKeyEvent(@NotNull InputEvent event) {
        Key key = event.getKey();
        InputEvent.Type type = event.getType();
        int modifiers = event.getModifiers();

        // A press or a release ends the chat line's hold of the key; the line holds it again only if it takes the press.
        if (type != InputEvent.Type.KEY_REPEATED) {
            this.chatPrompt.releaseKey(key);
        }

        if (type == InputEvent.Type.KEY_RELEASED) {
            return false;
        }

        // Open chat editing takes text-input edit operations before the accelerators.
        TextEditOperation operation = TextEditOperation.ofKey(key, modifiers);

        if (this.chatPrompt.isOpen() && operation != null) {
            this.chatPrompt.apply(operation, this.main.getClipboard(), this.main.getSceneTime());

            return true;
        }

        // Routes accelerators before dialogs and the typed line.
        if (this.main.session != null && this.main.acceleratorHandler.handle(key, modifiers, type == InputEvent.Type.KEY_REPEATED)) {
            return true;
        }

        if (type != InputEvent.Type.KEY_PRESSED) {
            // A held editing key repeats in the chat line (the key-down repeats reach the edit control).
            boolean editing = this.chatPrompt.isOpen();

            if (editing) {
                this.chatPrompt.pressKey(key, modifiers, this.main.getSceneTime());
            }

            return editing;
        }

        // The client's own features have no keys: they are chat-line commands (/help lists them).
        // In-game popups (game menu, outcome box) take keys first, in games and in the replay viewer.
        if (!this.chatPrompt.isOpen() && this.main.session != null && (this.main.isGamePopupOpen() || key == Key.F10) &&
            this.main.handleGameMenuKey(key)) {
            return true;
        }

        if (this.handlePromptKey(key, modifiers)) {
            return true;
        }

        if (this.main.pressCommandHotkey(key, modifiers)) {
            return true;
        }

        if (this.main.handleGameMenuKey(key)) {
            return true;
        }

        if (this.pressSideBarKey(key, modifiers)) {
            return true;
        }

        if (this.main.handleLiveKey(key)) {
            return true;
        }

        // Applies the active game or replay escape action.
        if (key == Key.ESCAPE) {
            if (this.main.session != null) {
                this.main.pressEscape();
            }

            return true;
        }

        if (key == Key.TAB) {
            // Tab toggles terrain; Shift+Tab cycles the player colour mode.
            if (this.main.consoleView != null && !KeyModifier.SHIFT.isIn(modifiers)) {
                this.main.consoleView.toggleMinimapTerrain();
            } else if (this.main.consoleView != null && this.main.session != null) {
                this.main.consoleView.cycleMinimapColorMode(this.main.requireSession().getView().getLocalVision().isReplayOrObserver());
            }

            return true;
        }

        if (key == Key.SPACE) {
            // Centers on the active unit before changing replay playback.
            boolean centered = this.main.consoleReplayControls && this.main.worldInterface != null && this.main.worldInterface.centerOnActiveUnit();

            if (!centered) {
                this.main.playing = this.main.session != null && this.main.requireSession().canStep() && !this.main.playing;
            }

            return true;
        }

        return false;
    }

    /**
     * Handles a typed Unicode character.
     *
     * @param codePoint the Unicode code point
     * @return {@code true} if the game menu, a command hotkey or the open typed line took the character, {@code false} otherwise
     */
    boolean onCharacterTyped(int codePoint) {
        if (!this.chatPrompt.isOpen() && this.main.pressGameMenuCharacter(codePoint)) {
            return true;
        }

        // A hotkey bound to a character the key path does not map (punctuation, a non-ASCII letter).
        if (!this.chatPrompt.isOpen() && this.main.pressCommandCharacter(codePoint)) {
            return true;
        }

        boolean typing = this.chatPrompt.isOpen();

        this.chatPrompt.type(codePoint, this.main.getSceneTime());

        return typing;
    }

    /**
     * Handles a mouse wheel movement.
     *
     * @param verticalOffset the vertical wheel offset, negative toward the user
     * @return {@code true} if the message history scrolled or the camera zoomed, {@code false} otherwise
     */
    boolean onScrolled(double verticalOffset) {
        // The open message history consumes wheel events first.
        if (verticalOffset != 0 && this.main.scrollChatHistory(verticalOffset < 0)) {
            return true;
        }

        // Enabled client wheel zoom animates about the pointer, unless the game's plugins block the zoom.
        if (this.isWheelZoom() && !this.main.isCameraInputBlocked(ScrCameraInput.ZOOM) && this.main.session != null && this.isPointerInView()) {
            this.main.requireSession().getCamera().zoomToward((float) Math.pow(WHEEL_ZOOM_STEP, verticalOffset),
                                                              this.main.pointerHorizontal, this.main.pointerVertical);

            return true;
        }

        return false;
    }

    /**
     * @return {@code true} if the pointer lies inside the game view, {@code false} otherwise
     */
    private boolean isPointerInView() {
        return this.main.pointerHorizontal < this.main.viewWidth && this.main.pointerVertical < this.main.viewHeight;
    }

    /**
     * Opens, edits, submits or closes the typed line according to the current session and modifier keys; the line does not open while the game's
     * plugins hide the text box ({@link Main#isTextBoxHidden}).
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the prompt took the key, {@code false} otherwise
     */
    private boolean handlePromptKey(@NotNull Key key, int modifiers) {
        if (!this.chatPrompt.isOpen()) {
            // Both Enter keys open the typed line, unless the text box is hidden.
            if ((key != Key.ENTER && key != Key.KEYPAD_ENTER) || this.main.isTextBoxHidden()) {
                return false;
            }

            ClientSession opening = this.main.session;
            int mode;

            if (opening != null && !opening.isLive()) {
                mode = ChatPrompt.MODE_OBSERVERS;
            } else if (opening != null && opening.isNetworkGame()) {
                mode = ChatPrompt.chooseMode(true, opening.isLocalObserver(), modifiers, opening.areAlliancesAllowed(), opening.getChatRecipient());
            } else {
                mode = ChatPrompt.MODE_SINGLE_PLAYER;
            }

            this.chatPrompt.open("", mode, opening != null && opening.isLive());
            this.main.showChatLabel(mode);

            return true;
        }

        switch (key) {
            case ESCAPE -> this.chatPrompt.close();
            case ENTER, KEYPAD_ENTER -> this.submitTypedLine(this.chatPrompt.take());
            default -> this.chatPrompt.pressKey(key, modifiers, this.main.getSceneTime());
        }

        return true;
    }

    /**
     * Routes community commands to the session's channel chat, client commands locally and live-game text to the session; dropped lines perform no
     * action.
     *
     * @param line the submitted line
     */
    private void submitTypedLine(@NotNull String line) {
        ClientSession session = this.main.session;

        switch (ChatPrompt.route(line, session != null && session.isLive(), session != null && session.hasCommunityChat())) {
            case COMMUNITY -> this.main.requireSession().submitCommunityCommand(line);
            case COMMAND -> this.main.runTypedCommand(line);
            case GAME_TEXT -> this.submitGameText(this.main.requireSession(), line);
            case DROPPED -> {
            }
        }
    }

    /**
     * Submits live-game text and sends discarded network text through chat, unless one of the game's plugins consumes the line
     * ({@link ScrGamePlugin#onChatInput}). Discarded single-player text may choose a campaign mission while {@link GameCheats#OPHELIA} is set
     * ({@link Main#chooseTypedMission}); the music-only cheat switches the music ({@link Main#switchRadioFreeZerg}).
     *
     * @param session the active session
     * @param line    the submitted text
     */
    private void submitGameText(@NotNull ClientSession session, @NotNull String line) {
        boolean consumed = false;

        for (ScrGamePlugin plugin : session.getView().getPlugins()) {
            if (plugin.onChatInput(line)) {
                consumed = true;
                break;
            }
        }

        this.main.applyLocalViewWrite();

        if (consumed) {
            return;
        }

        int mode = this.chatPrompt.getLastMode();
        int result = session.submitChat(line);

        if (result == LiveGame.TEXT_DISCARDED && session.isNetworkGame()) {
            session.sendNetworkChat(line, mode);
        } else if (result == LiveGame.TEXT_DISCARDED && (session.getView().getCheatFlags() & GameCheats.OPHELIA) != 0) {
            this.main.chooseTypedMission(line);
        } else if (result == LiveGame.TEXT_CHEAT_UNCHANGED) {
            this.main.switchRadioFreeZerg();
        }

        LOGGER.debug("CHAT: \"" + line + "\" -> " + result);
    }

    /**
     * Delivers a key press to the game's plugins while the game takes play keys ({@link GameAccelerators.Mode#PLAY}: the chat box closed, no game
     * menu, dialog or trigger pause) and no network wait holds the game; the keys that open the chat box and the game menu and the presses that
     * run an interface accelerator ({@link GameAcceleratorHandler#isInterfaceAccelerator}) are not delivered. While only the triggers pause the
     * game ({@link GameAcceleratorHandler#isTriggerPauseOnly}) the press goes to the plugins that take keys then, except the presses that run a
     * popup accelerator.
     *
     * @param key        the key
     * @param virtualKey the key's Windows virtual-key code, or a negative value for a key without one
     * @param modifiers  the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the press, {@code false} otherwise
     */
    private boolean pressPluginKey(@NotNull Key key, int virtualKey, int modifiers) {
        ClientSession session = this.main.session;
        GameAcceleratorHandler accelerators = this.main.acceleratorHandler;
        boolean triggerPaused = accelerators.isTriggerPauseOnly();

        if (session == null || virtualKey < 0 || key == Key.ENTER || key == Key.KEYPAD_ENTER || key == Key.F10 || !this.main.isConsoleShown() ||
            this.main.isNetworkWaitDialogOpen() || accelerators.getMode() != GameAccelerators.Mode.PLAY && !triggerPaused) {
            return false;
        }

        ScrGamePlugin[] plugins = session.getView().getPlugins();
        boolean accelerator = triggerPaused ? GameAccelerators.find(GameAccelerators.Mode.POPUP, key, modifiers, false) != null
                                            : accelerators.isInterfaceAccelerator(key, modifiers);

        if (plugins.length == 0 || accelerator) {
            return false;
        }

        boolean consumed = this.pluginInput.pressKey(plugins, virtualKey, toPluginModifiers(modifiers), triggerPaused);

        this.main.applyLocalViewWrite();

        return consumed;
    }

    /**
     * Delivers a key release to the game's plugins if the key's press was delivered.
     *
     * @param virtualKey the key's Windows virtual-key code, or a negative value for a key without one
     * @param modifiers  the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    private void releasePluginKey(int virtualKey, int modifiers) {
        ClientSession session = this.main.session;

        if (session == null || virtualKey < 0) {
            return;
        }

        ScrGamePlugin[] plugins = session.getView().getPlugins();

        if (plugins.length == 0) {
            return;
        }

        this.pluginInput.releaseKey(plugins, virtualKey, toPluginModifiers(modifiers));
        this.main.applyLocalViewWrite();
    }

    /**
     * Delivers a mouse button press to the game's plugins while the pointer is on the map view ({@link Main#isOnMapView()}), with the map position
     * under the pointer.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the press, {@code false} otherwise
     */
    private boolean pressPluginButton(@NotNull PointerButton button, int modifiers) {
        ClientSession session = this.main.session;
        ScrMouseInput.Button pluginButton = toPluginButton(button);

        if (session == null || pluginButton == null || !this.main.isOnMapView()) {
            return false;
        }

        ScrGamePlugin[] plugins = session.getView().getPlugins();

        if (plugins.length == 0) {
            return false;
        }

        ClientCamera camera = session.getCamera();
        boolean consumed = this.pluginInput.pressButton(plugins, pluginButton, toPluginModifiers(modifiers),
                                                        camera.getMapPixelX(this.main.pointerHorizontal),
                                                        camera.getMapPixelY(this.main.pointerVertical));

        this.main.applyLocalViewWrite();

        return consumed;
    }

    /**
     * Delivers a mouse button release to the game's plugins if the button's press was delivered.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the button's press, so the game does not see the release, {@code false} otherwise
     */
    private boolean releasePluginButton(@NotNull PointerButton button, int modifiers) {
        ClientSession session = this.main.session;
        ScrMouseInput.Button pluginButton = toPluginButton(button);

        if (session == null || pluginButton == null) {
            return false;
        }

        ScrGamePlugin[] plugins = session.getView().getPlugins();

        if (plugins.length == 0) {
            return false;
        }

        ClientCamera camera = session.getCamera();
        boolean consumed = this.pluginInput.releaseButton(plugins, pluginButton, toPluginModifiers(modifiers),
                                                          camera.getMapPixelX(this.main.pointerHorizontal),
                                                          camera.getMapPixelY(this.main.pointerVertical));

        this.main.applyLocalViewWrite();

        return consumed;
    }

    /**
     * Starts over for a new game: no minimap or camera drag, no pending double press, the chat line closed.
     */
    void resetGameInterface() {
        this.cancelPointerCapture();

        this.pendingDoubleClick = false;
        this.lastPressDouble    = false;

        this.chatPrompt.close();
        this.pluginInput.reset();
    }

    /**
     * Takes this state's dialogs off the client's dialog stack (the console closes).
     */
    void closeDialogs() {
        ClientContext context = this.main.clientContext;

        if (context != null) {
            for (ScrDialog layer : this.gameDialogLayers) {
                context.closeDialog(layer);
            }
        }

        this.gameDialogLayers.clear();
        this.consoleDialogs.clear();
    }

    /**
     * Starts a drag in the pointer capture of the client's layers; a drag that holds the capture already keeps it.
     *
     * @param drag the drag
     */
    private void beginDrag(@NotNull PointerDrag drag) {
        PointerCapture capture = this.findCapture();

        if (capture != null && capture.getDrag() != drag) {
            capture.begin(drag);
        }
    }

    /**
     * Cancels a drag if it holds the pointer capture of the client's layers.
     *
     * @param drag the drag
     */
    private void cancelDrag(@NotNull PointerDrag drag) {
        PointerCapture capture = this.findCapture();

        if (capture != null && capture.getDrag() == drag) {
            capture.cancel();
        }
    }

    /**
     * Updates the camera from the minimap drag; the pointer clip keeps the pointer on the minimap bitmap ({@link #getPointerClip}).
     */
    private void followMinimapDrag() {
        if (this.main.consoleView == null || this.main.session == null) {
            return;
        }

        this.followMinimap();
    }

    /**
     * Moves the session's camera by a screen distance for the camera drag; nothing happens without a session, and the game's plugins that block
     * the edge scroll end the camera drag.
     *
     * @param horizontal the horizontal distance in framebuffer pixels
     * @param vertical   the vertical distance in framebuffer pixels
     */
    private void panCamera(float horizontal, float vertical) {
        ClientSession session = this.main.session;

        if (session == null) {
            return;
        }

        if (this.main.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL)) {
            this.cancelDrag(this.cameraPanDrag);

            return;
        }

        session.getCamera().pan(horizontal, vertical);
    }

    /**
     * Returns the clip of the captured pointer: the minimap bitmap of the drawn console during a minimap drag, the play view of the game screen
     * during a selection box, the game screen otherwise.
     *
     * @param screenClip the game screen's clip
     * @return the clip in screen pixels
     */
    @NotNull PointerClip getPointerClip(@NotNull PointerClip screenClip) {
        PointerCapture capture = this.findCapture();
        PointerDrag drag = capture == null ? null : capture.getDrag();
        ConsoleView console = this.main.consoleView;
        PointerClip minimapClip = drag == this.minimapDrag && console != null && this.main.isConsoleDrawn() ? console.getMinimapClip() : null;

        if (minimapClip != null) {
            return minimapClip;
        }

        return drag == this.selectionBoxDrag ? this.main.gameViewport.getPlayClip() : screenClip;
    }

    /**
     * Follows the minimap pointer with the camera, rounding view dimensions up and snapping its target to whole tiles; a Center View scroll and
     * the game's plugins that block the minimap camera moves end the minimap drag.
     */
    private void followMinimap() {
        if (this.main.cameraDriver.isCenterViewActive() || this.main.isCameraInputBlocked(ScrCameraInput.MINIMAP)) {
            this.cancelDrag(this.minimapDrag);

            return;
        }

        int[] minimap = this.main.findMinimapGeometry(this.main.pointerHorizontal, this.main.pointerVertical);

        if (minimap == null) {
            return;
        }

        ClientCamera camera = this.main.requireSession().getCamera();
        GameViewport viewport = this.main.gameViewport;
        int viewWidth = viewport.getViewTileWidth(camera.getZoom());
        int viewHeight = viewport.getViewTileHeight(camera.getZoom());
        int tileWidth = ((viewWidth + TILE_ROUNDING_BIAS) / TerrainTileset.TILE_SIZE) << minimap[ConsoleView.MINIMAP_VIEW_SHIFT_INDEX];
        int tileHeight = ((viewHeight + TILE_ROUNDING_BIAS) / TerrainTileset.TILE_SIZE) << minimap[ConsoleView.MINIMAP_VIEW_SHIFT_INDEX];
        int halfWidth = tileWidth / (VIEW_HALF_DIVISOR * minimap[ConsoleView.MINIMAP_VIEW_SCALE_INDEX]);
        int halfHeight = tileHeight / (VIEW_HALF_DIVISOR * minimap[ConsoleView.MINIMAP_VIEW_SCALE_INDEX]);
        int localX = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_X_INDEX] - halfWidth, 0, minimap[ConsoleView.MINIMAP_WIDTH_INDEX] - 1);
        int localY = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_Y_INDEX] - halfHeight, 0, minimap[ConsoleView.MINIMAP_HEIGHT_INDEX] - 1);
        int targetX = (localX * minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX] >> TerrainTileset.TILE_SHIFT) << TerrainTileset.TILE_SHIFT;
        int targetY = (localY * minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX] >> TerrainTileset.TILE_SHIFT) << TerrainTileset.TILE_SHIFT;
        float left = camera.screenToWorldX(viewport.getGameLeft());

        camera.pan((targetX - left) * camera.getZoom(), (targetY - camera.getY()) * camera.getZoom());
    }

    /**
     * Gives the game and the console the pointer and refreshes the game's dialogs for a pointer move, before the layers route it: a modal dialog
     * that opened cancels the running drag before it follows the pointer, and the hovered command card slot is cleared until a dialog hovers it
     * ({@link #hoverDialog}).
     */
    private void followPointer() {
        this.main.supplyInterfacePointer();

        ConsoleView console = this.main.consoleView;

        if (console == null) {
            return;
        }

        console.setPointer(this.main.pointerHorizontal, this.main.pointerVertical);
        console.setHoveredSlot(-1);

        this.syncDialogs();
    }

    /**
     * Runs the button steps before the dialogs: notes whether a press is a double press and the console's pointer at a left button, ends a press
     * a plugin consumed, refreshes the dialogs while a drag runs (a modal dialog cancels it, else the drag takes a release), and while the console
     * is shown seeks on the replay seek bar, which lies over the replay command buttons, and refreshes the dialogs for a left button, whose open
     * Messaging list takes a press first.
     *
     * @param event the button press or release
     * @return {@code true} if a plugin consumed the button's press, the seek bar or the Messaging list took the button, {@code false} otherwise
     */
    private boolean handleLeadingButton(@NotNull InputEvent event) {
        PointerButton button = event.getButton();

        if (button == null) {
            return false;
        }

        boolean pressed = event.getType() == InputEvent.Type.BUTTON_PRESSED;

        if (pressed) {
            this.lastPressDouble = event.isDoublePress();
        }

        if (button == PointerButton.LEFT && this.main.consoleView != null) {
            this.main.consoleView.setPointer(this.main.pointerHorizontal, this.main.pointerVertical);
        }

        if (!pressed && this.releasePluginButton(button, event.getModifiers())) {
            return true;
        }

        PointerCapture capture = this.findCapture();

        // A modal dialog that opened during the drag cancels it before the drag sees the event.
        if (capture != null && capture.isCaptured()) {
            this.syncDialogs();

            if (!pressed && capture.isCaptured()) {
                return false;
            }
        }

        if (!this.main.isConsoleShown()) {
            return false;
        }

        this.main.ensureConsoleModel();

        ConsoleLayout layout = this.main.requireConsoleView().getLayout();

        if (button != PointerButton.LEFT || layout == null) {
            return false;
        }

        if (pressed && this.main.consoleReplayControls && this.isPointerInView() && this.seekOnReplayBar(layout)) {
            return true;
        }

        if (this.main.worldInterface == null) {
            return false;
        }

        this.syncDialogs();

        // The Messaging dialog's open list takes the press first (the list control keeps the capture while open).
        try {
            return pressed && this.main.consoleView.pressMessagingList(this.main.pointerHorizontal, this.main.pointerVertical);
        } catch (IOException exception) {
            this.main.setAssetWarning(DIALOGS_WARNING_PREFIX + exception.getMessage());

            return false;
        }
    }

    /**
     * Follows the map pointer while the console is shown: an open selection box follows the pointer over the console too, held inside the play
     * view ({@link #getPointerClip}), else the pointer on the map view.
     */
    private void moveMapPointer() {
        WorldInterface world = this.main.worldInterface;

        if (world == null || !this.main.isConsoleShown()) {
            return;
        }

        boolean boxOpen = world.isDragSelecting();

        if (!boxOpen && !this.main.isOnMapView()) {
            return;
        }

        try {
            ClientCamera camera = this.main.requireSession().getCamera();
            float pointerX = this.main.pointerHorizontal;
            float pointerY = this.main.pointerVertical;

            if (boxOpen) {
                PointerClip play = this.main.gameViewport.getPlayClip();

                pointerX = Math.max(play.getLeft(), Math.min(pointerX, play.getRight() - 1));
                pointerY = Math.max(play.getTop(), Math.min(pointerY, play.getBottom() - 1));
            }

            world.handlePointerMove(camera.getMapPixelX(pointerX), camera.getMapPixelY(pointerY), pointerX, -1);
        } catch (IOException exception) {
            this.main.setAssetWarning(POINTER_WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Routes a mouse button that no dialog, game popup or HUD part took to the minimap and the map while the console is shown: the game's
     * plugins see a press over the map view first, left presses select or target, right orders, middle keeps the camera drag.
     *
     * @param button    the button
     * @param pressed   whether the button went down, else up
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the interface consumed the button, {@code false} otherwise
     */
    private boolean handleInterfaceButton(@NotNull PointerButton button, boolean pressed, int modifiers) {
        if (!this.main.isConsoleShown()) {
            return false;
        }

        boolean shift = KeyModifier.SHIFT.isIn(modifiers);
        int[] minimap = this.main.findMinimapGeometry(this.main.pointerHorizontal, this.main.pointerVertical);
        boolean onMinimap = ConsoleView.isInsideMinimap(minimap);

        // The game's plugins see a press over the map view before the map interaction.
        if (pressed && !onMinimap && this.pressPluginButton(button, modifiers)) {
            return true;
        }

        if (button == PointerButton.MIDDLE) {
            return false;
        }

        ClientCamera camera = this.main.requireSession().getCamera();

        // Handles a press over the minimap; the minimap drag takes its release (MinimapDrag).
        if (onMinimap && pressed && (button == PointerButton.LEFT || button == PointerButton.RIGHT)) {
            if (this.main.isGamePopupOpen()) {
                return true;
            }

            // Converts clamped minimap coordinates to map pixels.
            int pointX = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_X_INDEX], 0, minimap[ConsoleView.MINIMAP_WIDTH_INDEX] - 1) *
                         minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX];
            int pointY = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_Y_INDEX], 0, minimap[ConsoleView.MINIMAP_HEIGHT_INDEX] - 1) *
                         minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX];
            boolean targeting = this.main.consoleModel != null && this.main.consoleModel.getMode().isTargeting();
            boolean placing = this.main.worldInterface != null && this.main.worldInterface.getPlacementType() >= 0;
            boolean alternateHeld = KeyModifier.ALT.isIn(modifiers);

            if (button == PointerButton.LEFT && targeting && this.main.worldInterface != null) {
                LOGGER.debug("UI MINIMAP TARGET: " + this.main.worldInterface.handleMinimapTarget(pointX, pointY, shift));
            } else if (button == PointerButton.LEFT && alternateHeld && this.main.worldInterface != null && this.main.requireSession().isLive()) {
                LOGGER.debug("UI MINIMAP PING: " + this.main.worldInterface.handleMinimapPing(pointX, pointY));
            } else if (button == PointerButton.LEFT || targeting || placing) {
                // A navigation press follows the pointer while the button is held.
                this.beginDrag(this.minimapDrag);
                this.followMinimap();
            } else if (this.main.worldInterface != null) {
                LOGGER.debug("UI MINIMAP ORDER: " + this.main.worldInterface.handleMinimapRightClick(pointX, pointY, shift));
            }

            return true;
        }

        int mapX = camera.getMapPixelX(this.main.pointerHorizontal);
        int mapY = camera.getMapPixelY(this.main.pointerVertical);

        try {
            if (button == PointerButton.LEFT && pressed && this.main.isOnMapView()) {
                boolean doublePress = this.lastPressDouble;

                LOGGER.debug("UI LEFT PRESS: " + this.main.requireWorldInterface().handleLeftPress(mapX, mapY, shift));

                // Keeps whether the current game-view press was a double press; the selection box drag takes the release (SelectionBoxDrag).
                this.pendingDoubleClick = this.main.worldInterface.isDragSelecting() && doublePress;

                if (this.main.worldInterface.isDragSelecting()) {
                    this.beginDrag(this.selectionBoxDrag);
                }

                return true;
            }

            if (button == PointerButton.RIGHT && pressed && this.main.isOnMapView()) {
                LOGGER.debug("UI RIGHT CLICK: " + this.main.requireWorldInterface().handleRightClick(mapX, mapY, shift));

                return true;
            }
        } catch (IOException exception) {
            this.main.setAssetWarning(POINTER_WARNING_PREFIX + exception.getMessage());

            return true;
        }

        return false;
    }

    /**
     * Selects with the open selection box at a left release: the box ends at the pointer held inside the play view, and the selection is limited
     * to the game view ({@link GameViewport}).
     *
     * @param event the left button release
     */
    private void selectWithBox(@NotNull InputEvent event) {
        boolean doubleClick = this.pendingDoubleClick;
        ClientSession session = this.main.session;
        WorldInterface world = this.main.worldInterface;

        this.pendingDoubleClick = false;

        if (session == null || world == null || !world.isDragSelecting()) {
            return;
        }

        int modifiers = event.getModifiers();
        ClientCamera camera = session.getCamera();
        GameViewport viewport = this.main.gameViewport;
        PointerClip play = viewport.getPlayClip();
        float pointerX = Math.max(play.getLeft(), Math.min(this.main.pointerHorizontal, play.getRight() - 1));
        float pointerY = Math.max(play.getTop(), Math.min(this.main.pointerVertical, play.getBottom() - 1));
        int left = camera.getMapPixelX(viewport.getGameLeft());
        int top = camera.getMapPixelY(0);

        try {
            CommandInput.Result result = world.handleLeftRelease(camera.getMapPixelX(pointerX),
                                                                 camera.getMapPixelY(pointerY),
                                                                 KeyModifier.SHIFT.isIn(modifiers),
                                                                 KeyModifier.CONTROL.isIn(modifiers),
                                                                 KeyModifier.ALT.isIn(modifiers),
                                                                 doubleClick,
                                                                 left,
                                                                 top,
                                                                 left + viewport.getViewTileWidth(camera.getZoom()),
                                                                 top + viewport.getViewTileHeight(camera.getZoom()));

            LOGGER.debug("UI SELECT: " + result);
        } catch (IOException exception) {
            this.main.setAssetWarning(POINTER_WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Closes the open selection box without a selection or a command.
     */
    private void closeSelectionBox() {
        WorldInterface world = this.main.worldInterface;

        this.pendingDoubleClick = false;

        if (world != null) {
            world.cancelDragSelection();
        }
    }

    /**
     * @return the console's layout while the console takes input: it is shown, laid out and has the game's interface, {@code null} otherwise
     */
    private @Nullable ConsoleLayout findInteractiveConsoleLayout() {
        ConsoleView console = this.main.consoleView;

        if (console == null || this.main.worldInterface == null || !this.main.isConsoleShown()) {
            return null;
        }

        return console.getLayout();
    }

    /**
     * Rebuilds the game's dialog list ({@link #syncGameDialogs}) while the console takes input, which cancels the running drag and the HUD's press
     * under a modal dialog.
     */
    private void syncDialogs() {
        if (this.findInteractiveConsoleLayout() == null) {
            return;
        }

        try {
            this.syncGameDialogs();
        } catch (IOException exception) {
            this.main.setAssetWarning(DIALOGS_WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Refreshes the in-game dialogs on the client's dialog stack in drawing order, placing open game and glue popups above the console dialogs:
     * the dialogs no longer open are closed, the open ones move to the top in order and keep their press and hover; a modal dialog on the stack
     * cancels the running drag and the press of the game screen's HUD ({@link UiLayer#cancelPress}). Nothing changes without the client's
     * context.
     *
     * @throws IOException if a dialog asset cannot be loaded
     */
    private void syncGameDialogs() throws IOException {
        ClientContext context = this.main.clientContext;

        if (context == null) {
            return;
        }

        List<ScrDialog> previous = List.copyOf(this.gameDialogLayers);

        this.gameDialogLayers.clear();
        this.consoleDialogs.clear();

        ConsoleLayout layout = this.main.consoleView == null ? null : this.main.consoleView.getLayout();

        if (layout != null) {
            this.collectGameDialogs(layout);

            context.placeConsoleDialogs(layout);
        }

        for (ScrDialog layer : previous) {
            if (!this.gameDialogLayers.contains(layer)) {
                context.closeDialog(layer);
            }
        }

        for (ScrDialog layer : this.gameDialogLayers) {
            context.openDialog(layer);
        }

        // A modal dialog over the game (a popup, the network wait dialog, a glue popup) ends the running drag and the press a part of the HUD
        // holds before it takes the release; a button still held does not resume them.
        if (context.getLayers().hasModal()) {
            this.cancelPointerCapture();

            GameScreen screen = this.main.getGameScreen();

            if (screen != null) {
                screen.getHud().cancelPress();
            }
        }
    }

    /**
     * Lists the open in-game dialogs, bottom first: the shown console dialogs, the shown text box, the replay vision, alliance and Messaging
     * dialogs, the game popup, the network wait dialog and the glue's popups over the game.
     *
     * @param layout the console's layout
     * @throws IOException if a dialog asset cannot be loaded
     */
    private void collectGameDialogs(@NotNull ConsoleLayout layout) throws IOException {
        // A dialog the console placement hides and a replay's hidden pane are not in the list (ConsoleView.isConsoleDialogShown).
        for (ConsoleDialog dialog : layout.getDialogs()) {
            if (this.main.consoleView.isConsoleDialogShown(dialog.getLayout())) {
                this.addConsoleDialog(dialog);
            }
        }

        ConsoleDialog textBox = this.main.consoleView.getTextBoxLayer(this.chatPrompt.isOpen());

        if (textBox != null && this.main.consoleView.isConsoleDialogShown(textBox.getLayout())) {
            this.addConsoleDialog(textBox);
        }

        ScrDialog vision = this.main.consoleView.getVisionLayer();

        if (vision != null) {
            this.gameDialogLayers.add(vision);
        }

        ScrDialog alliance = this.main.consoleView.getAllianceLayer();

        if (alliance != null) {
            this.gameDialogLayers.add(alliance);
        }

        ScrDialog messaging = this.main.consoleView.getMessagingLayer();

        if (messaging != null) {
            this.gameDialogLayers.add(messaging);
        }

        ScrDialog popup = this.main.getOpenGamePopup();

        if (popup != null) {
            this.gameDialogLayers.add(this.main.consoleView.getPopupLayer(popup));
        }

        // The waiting-for-players modal layer appears above the console.
        ScrDialog waiting = this.main.networkWaitDialog == null ? null : this.main.networkWaitDialog.getOpenDialog();

        if (waiting != null) {
            this.gameDialogLayers.add(this.main.consoleView.getPopupLayer(waiting));
        }

        // The glue's popups over the game (the options popup and its confirmations), modal dialogs on top.
        this.gameDialogLayers.addAll(this.main.getGluePopupLayers());
    }

    private void addConsoleDialog(@NotNull ConsoleDialog dialog) {
        this.gameDialogLayers.add(dialog.getDialog());
        this.consoleDialogs.put(dialog.getDialog(), dialog);
    }

    /**
     * Runs a left button on the dialog the layer stack hands it while the console takes input. A press inside the game view, or anywhere under a
     * modal dialog, presses the dialog's control under the pointer ({@link ScrDialog#pressControl}); a command button marks its press, a status
     * control, a cargo slot or a unit of the selection panel acts at once, and the portrait centers the view on the active unit. A release goes
     * to the press the dialog holds ({@link ScrDialog#releaseControl}): a command button acts while its press is kept, and the released controls
     * of the menu and minimap buttons, the alliance, Messaging and replay vision dialogs, the network wait dialog, the outcome box and the game
     * menu act. A release on a dialog without a press is taken only under a modal dialog.
     *
     * @param event       the left button event, its position in framebuffer pixels
     * @param layer       the dialog the layer stack hands the event to
     * @param dialogEvent the event in the dialog's space
     * @return {@code true} if the dialog took the event, {@code false} if the rest of the interface handles it
     */
    private boolean handleDialogButton(@NotNull InputEvent event, @NotNull ScrDialog layer, @NotNull InputEvent dialogEvent) {
        ConsoleLayout layout = this.findInteractiveConsoleLayout();
        ClientContext context = this.main.clientContext;

        if (layout == null || context == null) {
            return false;
        }

        boolean queued = KeyModifier.SHIFT.isIn(event.getModifiers());
        boolean modal = context.getLayers().hasModal();

        if (event.getType() == InputEvent.Type.BUTTON_PRESSED) {
            if (!this.isPointerInView() && !modal) {
                return false;
            }

            // Marks the dialog control under the pointer.
            ScrControl pressedControl = layer.pressControl(dialogEvent);
            ConsoleDialog console = this.consoleDialogs.get(layer);

            if (pressedControl != null && console != null) {
                if (console.getLayout() == layout.getCommandButtons()) {
                    // A command button marks its press and acts on release.
                    this.main.consoleView.getHotkeyPress().pressMouse(this.main.requireConsoleModel().getCommandCard()::getPressCancellations,
                                                                      pressedControl.getId() - 1);
                } else {
                    int control = pressedControl.getId();
                    DialogLayout dialog = console.getLayout();

                    if (dialog == layout.getSelectionPanel()) {
                        if (control <= CommandInput.EGG_ADDON_CONTROL) {
                            // Status controls cancel pending unit operations.
                            CommandInput commandInput = this.main.worldInterface.getCommandInput();
                            CommandInput.Result status = commandInput.activateStatusControl(control, this.main.consoleView.getStatusMode());

                            LOGGER.debug("UI STATUS BUTTON: " + control + " " + status);

                            return true;
                        }

                        Unit unit = this.main.consoleView.getPanelControlUnit(control);

                        if (unit == null) {
                            return true;
                        }

                        if (control <= LAST_CARGO_CONTROL) {
                            LOGGER.debug("UI UNLOAD: " + this.main.worldInterface.getCommandInput().unload(unit));

                            return true;
                        }

                        boolean controlHeld = this.main.isWindowKeyDown(Key.LEFT_CONTROL) || this.main.isWindowKeyDown(Key.RIGHT_CONTROL);
                        boolean alternateHeld = this.main.isWindowKeyDown(Key.LEFT_ALT) || this.main.isWindowKeyDown(Key.RIGHT_ALT);

                        CommandInput.Result selection = this.main.worldInterface.selectFromPanel(unit, this.main.consoleView.getPanelUnits(),
                                                                                                 queued, controlHeld, alternateHeld);

                        LOGGER.debug("UI PANEL SELECT: " + selection);
                    } else if (dialog == layout.getPortrait() && !this.main.consoleReplayControls && this.main.consoleModel != null &&
                               !this.main.transmissionTimer.isArmed()) {
                        this.main.worldInterface.centerOnActiveUnit();
                    }
                }
            }

            return true;
        }

        // Applies released dialog controls: the dialog holding the press releases it.
        boolean released = layer.hasPressedWidget();
        ScrControl releasedControl = released ? layer.releaseControl(dialogEvent) : null;
        ConsoleDialog releasedConsole = released ? this.consoleDialogs.get(layer) : null;

        if (releasedConsole != null && releasedConsole.getLayout() == layout.getCommandButtons()) {
            // A command action requires a retained press and the pointer over its control; Shift is read on release.
            HotkeyPress press = this.main.consoleView.getHotkeyPress();

            if (releasedControl != null &&
                press.isMousePressKept(this.main.requireConsoleModel().getCommandCard()::getPressCancellations, releasedControl.getId() - 1)) {
                int slot = releasedControl.getId() - 1;
                boolean ran = this.main.worldInterface.getCommandButtons().pressButton(slot, queued);

                LOGGER.debug("UI BUTTON: slot " + releasedControl.getId() + (ran ? " ran" : " ignored"));
            }

            press.releaseMouse();

            return true;
        }

        if (released) {
            if (releasedControl != null) {
                int control = releasedControl.getId();

                if (releasedConsole != null) {
                    if (releasedConsole.getLayout() == layout.getMenu()) {
                        if (control == CONSOLE_MENU_BUTTON && this.main.gameMenu != null && this.main.session != null) {
                            this.main.gameMenu.toggle();
                        }
                    } else if (releasedConsole.getLayout() == layout.getMinimap()) {
                        if (control == MINIMAP_TERRAIN_BUTTON) {
                            this.main.consoleView.toggleMinimapTerrain();
                        } else if (control == MINIMAP_DIPLOMACY_BUTTON && !this.main.consoleReplayControls) {
                            this.main.openAllianceDialog();
                        } else if (control == MINIMAP_MESSAGE_BUTTON) {
                            this.main.openMessagingDialog();
                        }
                    }

                    return true;
                }

                try {
                    if (layer == this.main.consoleView.getAllianceLayer()) {
                        if (this.main.consoleView.activateAllianceControl(control) && this.main.worldInterface != null) {
                            AllianceDialog alliance = this.main.consoleView.getAllianceDialog();

                            this.main.worldInterface.submitAlliances(alliance.getPackedAlliances(), alliance.getVision());
                            LOGGER.debug("UI ALLIANCE: " + Integer.toHexString(alliance.getPackedAlliances()) + " vision " +
                                         Integer.toHexString(alliance.getVision()));
                        }

                        return true;
                    }

                    if (layer == this.main.consoleView.getMessagingLayer()) {
                        int recipient = this.main.consoleView.activateMessagingControl(control);

                        if (recipient >= 0 && this.main.session != null) {
                            this.main.requireSession().setChatRecipient(recipient);
                        }

                        return true;
                    }

                    if (layer == this.main.consoleView.getVisionLayer()) {
                        if (this.main.consoleView.activateVisionControl(control) && this.main.session != null) {
                            LocalVision replayVision = this.main.requireSession().getView().getLocalVision();

                            LOGGER.debug("UI VISION: mask " + Integer.toHexString(replayVision.getReplayMask()) + " revealed " +
                                         replayVision.isRevealed());
                        }

                        return true;
                    }
                } catch (IOException exception) {
                    this.main.setAssetWarning(DIALOGS_WARNING_PREFIX + exception.getMessage());

                    return true;
                }

                NetworkWaitDialog waiting = this.main.networkWaitDialog;

                if (waiting != null && waiting.getOpenDialog() != null && layer == waiting.getOpenDialog()) {
                    // Drop Players drops the waiting players through the active session; the other controls go to the game's plugins.
                    if (this.main.session != null) {
                        waiting.press(control, this.main.requireSession().getView().getPlugins(), this.main.getNetworkRequester());
                    }

                    return true;
                }

                if (this.main.endPhase == Main.END_BOX) {
                    this.main.pressOutcomeBox(control);

                    return true;
                }

                if (this.main.gameMenu != null) {
                    this.main.applyMenuResult(this.main.gameMenu.press(control));
                }
            }

            return true;
        }

        return modal;
    }

    /**
     * Requests a replay seek from an interior point on the seek bar.
     *
     * @param layout the console layout
     * @return {@code true} if the pointer was on the seek bar, {@code false} otherwise
     */
    private boolean seekOnReplayBar(@NotNull ConsoleLayout layout) {
        if (!this.main.requireConsoleView().isConsoleDialogShown(layout.getCommandButtons())) {
            return false;
        }

        DialogLayout.Control bar;

        try {
            bar = layout.getCommandButtons().getControl(REPLAY_SEEK_CONTROL);
        } catch (RuntimeException exception) {
            return false;
        }

        float interfaceX = layout.toInterfaceX(this.main.pointerHorizontal);
        float interfaceY = layout.toInterfaceY(this.main.pointerVertical);
        int right = bar.getX() + bar.getWidth() - 1;

        if (interfaceX < bar.getX() + REPLAY_SEEK_LEFT_PADDING || interfaceX > right - REPLAY_SEEK_RIGHT_PADDING ||
            interfaceY < bar.getY() || interfaceY >= bar.getY() + bar.getHeight()) {
            return false;
        }

        long end = this.main.requireSession().getReplay().getHeader().getFrames();
        int width = right - bar.getX();
        long frame = width > 0 ? Math.min(end, (long) (end * (interfaceX - bar.getX()) / width))
                               : this.main.requireSession().getLastCompletedFrame();
        // The bar consumes the click even when the seek command is not sent.
        boolean sent = this.main.playback.canSendReplaySeek(frame, this.main.requireSession().getLastCompletedFrame(), end,
                                                            this.main.requireSession().getReplay().getHeader().getSpeed());

        if (sent) {
            this.main.requireSession().seekReplay((int) frame);
        }

        LOGGER.debug("UI SEEK: frame " + frame + (sent ? "" : " (not sent)"));

        return true;
    }

    /**
     * Applies a key to the replay side bar's hotkeys ({@link ReplaySideBar#pressKey}), only in the replay viewer's console.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the key was the bar's, {@code false} otherwise
     */
    private boolean pressSideBarKey(@NotNull Key key, int modifiers) {
        if (this.main.consoleView == null || this.main.session == null || this.main.requireSession().isLive() ||
            !this.main.consoleReplayControls || !this.main.isConsoleShown()) {
            return false;
        }

        ReplaySideBar.Action action = this.main.consoleView.getReplaySideBar().pressKey(key, modifiers);

        this.performSideBarAction(action);

        return action != ReplaySideBar.Action.NONE;
    }

    /**
     * Applies a replay side-bar action, of a released icon of the bar ({@link ScrSideBarArea}) or of a hotkey, and ends minimap dragging when its
     * pane is hidden.
     *
     * @param action the side-bar action
     */
    void performSideBarAction(ReplaySideBar.@NotNull Action action) {
        switch (action) {
            case OPEN_DIPLOMACY -> this.main.openVisionDialog();
            case OPEN_MENU -> this.main.openGameMenuPage(GameMenu.Page.GAME);
            case TOGGLED -> {
                if (!this.main.requireConsoleView().getReplaySideBar().isShown(ReplaySideBar.Pane.MINIMAP)) {
                    this.cancelDrag(this.minimapDrag);
                }

                LOGGER.debug("UI SIDE BAR: panes changed");
            }
            case NONE -> {
            }
        }
    }
}
