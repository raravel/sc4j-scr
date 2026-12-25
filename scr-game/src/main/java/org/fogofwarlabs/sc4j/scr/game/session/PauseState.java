package org.fogofwarlabs.sc4j.scr.game.session;

/**
 * Provides the read-only view of a live game that its {@link PauseRule} decides on: whether the game runs over a network, its human slots,
 * the slot whose pause is in effect, the turn steps executed since the session start, the current frame and the turns per second. The live game
 * updates the view at every executed turn step and before it asks its rule: every peer sees the same values at the same turn step.
 */
public interface PauseState {
    /**
     * The pausing slot while no command pause is in effect ({@link #getPausingSlot()}).
     */
    int NO_SLOT = -1;

    /**
     * @return {@code true} if the game runs over a network turn stream, {@code false} otherwise
     */
    boolean isNetworkGame();

    /**
     * @param slot the player slot
     * @return {@code true} if the slot is one of {@code 0..7} and its record at the game start is a human, {@code false} otherwise
     */
    boolean isHumanSlot(int slot);

    /**
     * @param slot the player slot
     * @return {@code true} if the slot is one of {@code 0..7} and its player is a human still in the game, {@code false} otherwise
     */
    boolean isHumanPresent(int slot);

    /**
     * @return the number of slots {@code 0..7} whose player is a human still in the game
     */
    int getPresentHumanCount();

    /**
     * @return the command slot of the player whose Pause command paused the game, or {@link #NO_SLOT} while no command pause is in effect
     */
    int getPausingSlot();

    /**
     * @return the turn steps the game executed since its session started; they continue while the game is paused
     */
    long getTurnSteps();

    /**
     * @return the game's current frame; frames do not run while the game is paused
     */
    int getFrame();

    /**
     * @return the network game's turns per second, as the Turn Rate and Dynamic Turn Rate commands set them; {@code 0} outside a network game
     */
    int getTurnRate();
}
