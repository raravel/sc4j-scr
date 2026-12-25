package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Runs the GPU checks of the render tests on the graphics device of a hidden window of the engine's LWJGL platform.
 */
public final class HiddenContextScenario {
    /**
     * A check that runs on the hidden window's graphics device.
     */
    public interface Check {
        /**
         * Runs the check.
         *
         * @param device the graphics device of the hidden window, ready on the calling thread
         * @throws IOException if an installed asset cannot be read
         */
        void run(@NotNull GraphicsDevice device) throws IOException;
    }

    /**
     * Runs a check on the graphics device of a hidden window, then closes the host: the window and the windowing library.
     *
     * @param width  the window width in pixels
     * @param height the window height in pixels
     * @param title  the window title
     * @param check  the check
     * @throws IOException if the check cannot read an installed asset
     */
    public static void run(int width, int height, @NotNull String title, @NotNull Check check) throws IOException {
        try (ClientHost host = new LwjglPlatform(VideoDecoder.NONE).createHost()) {
            HostWindow window = host.createWindow(WindowSettings.builder(title, width, height).build());

            check.run(window.getGraphicsDevice());
        }
    }

    private HiddenContextScenario() {
    }
}
