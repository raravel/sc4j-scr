package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Shows a screen of the SC:R client's glue: the scene enters the screen into the glue when it opens and leaves it when it closes; while the
 * scene is current, its pass updates the glue and its frame draws it, and the glue takes the window's input until it asks for a game.
 */
final class GlueScene extends ScrClientScene {
    private final @NotNull GlueState glue;
    private final @NotNull GlueScreen screen;

    /**
     * Creates a {@link GlueScene} instance of an SC:R client.
     *
     * @param main   the client, which the scenes share
     * @param glue   the client's glue
     * @param screen the screen the scene shows
     */
    GlueScene(@NotNull Main main, @NotNull GlueState glue, @NotNull GlueScreen screen) {
        super(main);

        this.glue   = glue;
        this.screen = screen;
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     * @implSpec The glue while it shows its menus, else the client state over the game the glue asked for ({@link Main#getGameInputState}).
     */
    @Override
    @NotNull ClientState getInputState() {
        return this.isShowingMenus() ? this.glue : this.getMain().getGameInputState();
    }

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     * @implSpec Whether no game the glue asked for loads or runs ({@link Main#isGamePending}).
     */
    @Override
    boolean isShowingMenus() {
        return !this.getMain().isGamePending();
    }


    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @throws IOException if the screen's dialog, palette or assets cannot be read
     * @implSpec Enters the screen as the glue's current screen ({@link GlueState#enterScreen}).
     */
    @Override
    void enter() throws IOException {
        this.glue.enterScreen(this.screen);
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link Main#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current hands the rest of the pass over to it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     * @implSpec A game the glue asked for that started at the start of the pass makes the glue enter the game ({@link GlueState#enterGame}),
     *         which shows the game scene, and the game scene runs the pass. Otherwise shows the loading scene while the client's loading runs,
     *         or runs the client's steps without a game ({@link Main#updateClient}) and updates the glue ({@link Main#updateGlue}).
     */
    @Override
    void runPass(long time) {
        Main main = this.getMain();

        if (main.session != null) {
            this.glue.enterGame();

            if (this.handOver(time)) {
                return;
            }
        }

        if (main.prepareLoading()) {
            this.showLoading(time);

            return;
        }

        if (main.updateClient(time)) {
            main.updateGlue(time, false);
        }
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     *
     * @implSpec Draws the glue's current screen and its popups ({@link Main#drawGlue}).
     */
    @Override
    void drawFrame() {
        this.getMain().drawGlue();
    }

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     *
     * @implSpec Draws the glue's current screen with its loading panel ({@link Main#drawGlue}).
     */
    @Override
    void drawLoadingFrame() {
        this.getMain().drawGlue();
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Leaves the screen ({@link GlueState#leaveScreen}).
     */
    @Override
    void leave() {
        this.glue.leaveScreen(this.screen);
    }
}
