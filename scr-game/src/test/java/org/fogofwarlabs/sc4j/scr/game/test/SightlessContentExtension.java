package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrContentExtension;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

/**
 * A content extension of the tests, named by the service file of the tests, that marks unit types sightless in the games the current thread
 * creates while it runs an action with them ({@link #mark}). Without an action it changes nothing.
 */
public final class SightlessContentExtension implements ScrContentExtension {
    /**
     * The unit types the games of the current thread mark sightless, or {@code null} while the thread runs no action.
     */
    private static final @NotNull ThreadLocal<int @Nullable []> MARKED_TYPES = new ThreadLocal<>();

    /**
     * Runs an action in which every game the current thread creates marks unit types sightless.
     *
     * @param unitTypes the unit types to mark
     * @param action    the action
     * @throws Throwable if the action fails
     */
    public static void mark(int @NotNull [] unitTypes, @NotNull Executable action) throws Throwable {
        MARKED_TYPES.set(unitTypes.clone());

        try {
            action.execute();
        } finally {
            MARKED_TYPES.remove();
        }
    }


    /**
     * Creates a {@link SightlessContentExtension} instance.
     */
    public SightlessContentExtension() {
    }

    /**
     * Marks the unit types of the current thread's action sightless in a created game.
     *
     * @param game the game's own data
     */
    @Override
    public void extendGameData(@NotNull GameData game) {
        int[] unitTypes = MARKED_TYPES.get();

        if (unitTypes == null) {
            return;
        }

        for (int unitType : unitTypes) {
            game.getUnitTypes().setSightless(unitType, true);
        }
    }
}
