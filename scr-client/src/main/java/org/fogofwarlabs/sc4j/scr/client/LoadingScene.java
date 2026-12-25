package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the SC:R client's loading over the scene it interrupts, which it covers on the switcher ({@link SceneSwitcher#cover}).
 * <p>
 * While the client's loading runs ({@link LoadingService}), the pass advances it within its budget and updates the glue's loading panel, and the
 * frame draws the covered scene's loading look (the glue's screen with its loading panel, the panel over the game frame, or the loading bar).
 * The covered scene ({@link SceneSwitcher#getCoveredScene}) stays open and takes the window's input and the frame limit; the switcher's switches
 * while the loading runs replace it. Once the loading finished, the scene uncovers the covered scene, which runs the rest of the pass.
 */
final class LoadingScene extends ScrClientScene {
    /**
     * Creates a {@link LoadingScene} instance of an SC:R client.
     *
     * @param main the client, which the scenes share
     */
    LoadingScene(@NotNull Main main) {
        super(main);
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     *
     * @return the frame context of the scene
     * @implSpec The covered scene's frame context.
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return this.requireCovered().getFrameContext();
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     * @implSpec The covered scene's client state.
     */
    @Override
    @NotNull ClientState getInputState() {
        return this.requireCovered().getInputState();
    }

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     * @implSpec Whether the covered scene shows them.
     */
    @Override
    boolean isShowingMenus() {
        return this.requireCovered().isShowingMenus();
    }

    /**
     * @return the scene the window shows: the scene itself, or the scene the loading scene covers ({@link LoadingScene})
     * @implSpec The covered scene.
     */
    @Override
    @NotNull ScrClientScene getShownScene() {
        return this.requireCovered();
    }

    /**
     * @return the scene the loading scene covers on the switcher ({@link SceneSwitcher#getCoveredScene})
     * @throws IllegalStateException if the scene covers no scene of the SC:R client
     */
    private @NotNull ScrClientScene requireCovered() {
        ClientScene covered = this.requireClient().getScenes().getCoveredScene();

        if (!(covered instanceof ScrClientScene scene)) {
            throw Exceptions.newIllegalStateException("The loading scene covers no scene of the client.");
        }

        return scene;
    }


    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @implSpec Does nothing: the covered scene shows what the loading frame draws.
     */
    @Override
    void enter() {
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link Main#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current hands the rest of the pass over to it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     * @implSpec While the client's loading runs, advances it ({@link Main#advanceLoading}) and updates the glue's loading panel
     *         ({@link Main#updateGlue}); input and simulation wait. Once the loading finished, uncovers the covered scene
     *         ({@link SceneSwitcher#uncover}), which closes this scene, and hands the rest of the pass over to it.
     */
    @Override
    void runPass(long time) {
        Main main = this.getMain();

        if (!main.prepareLoading()) {
            this.requireClient().getScenes().uncover();
            this.handOver(time);

            return;
        }

        main.advanceLoading();
        main.updateGlue(time, true);
    }

    /**
     * Renders the scene's frame of the pass into the window's target, completed with the status overlay and the cursor.
     *
     * @return {@code false}: a loading frame never ends the run
     * @implSpec Renders the covered scene's loading frame ({@link #drawLoadingFrame}) with the screenshots due on it
     *         ({@link Main#renderLoadingFrame}).
     */
    @Override
    boolean renderFrame() {
        this.getMain().renderLoadingFrame(this.requireCovered());

        return false;
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     *
     * @implSpec Draws the covered scene's frame.
     */
    @Override
    void drawFrame() {
        this.requireCovered().drawFrame();
    }

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     *
     * @implSpec Draws the covered scene's loading frame.
     */
    @Override
    void drawLoadingFrame() {
        this.requireCovered().drawLoadingFrame();
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Does nothing: the covered scene stays open and closes on its own.
     */
    @Override
    void leave() {
    }
}
