package org.fogofwarlabs.sc4j.scr.client.glue;

import org.jetbrains.annotations.NotNull;

/**
 * Switches the current screen of the glue: the client shows each glue screen as a scene of its own and enters it into the glue when the scene
 * opens ({@link GlueInterface#enter}) and leaves it when the scene closes ({@link GlueInterface#leave}). The game is a scene of its own as well
 * ({@link #showGame}).
 */
public interface GlueScreenSwitch {
    /**
     * Makes a screen current at the start of the next frame, replacing a screen requested before.
     *
     * @param screen the next screen
     */
    void replace(@NotNull GlueScreen screen);

    /**
     * Makes a screen current now: enters it, then leaves the current screen. When the screen cannot be entered the current screen stays.
     *
     * @param screen the next screen
     * @return {@code true} if the screen became current, {@code false} if it could not be entered
     */
    boolean switchTo(@NotNull GlueScreen screen);

    /**
     * Drops the screen requested with {@link #replace}, if any.
     */
    void clearPendingScreen();

    /**
     * Shows the game in place of the glue's screens as a game starts: drops the screen requested with {@link #replace} and leaves the current
     * screen, if any. The glue's empty screen stays entered over the game ({@link GlueInterface#enterGame}).
     */
    void showGame();
}
