package org.fogofwarlabs.sc4j.scr.game.session;

/**
 * Reports an executed pause or resume for the interface's game messages.
 */
public final class PauseNotice {
    /**
     * The pauses left of a rule without a count ({@link PauseRule#getPausesLeft}), of an observer and of a resume by the rule.
     */
    public static final int UNCOUNTED = -1;

    private final int slot;

    private final boolean paused;
    private final boolean automatic;
    private final int pausesLeft;

    /**
     * Creates a {@link PauseNotice} instance of a player's Pause or Resume command.
     *
     * @param slot       the player slot whose command executed, {@code -1} for an observer
     * @param paused     whether the command paused the game; {@code false} for a resume
     * @param pausesLeft the pauses the player has left, or {@link #UNCOUNTED}
     */
    public PauseNotice(int slot, boolean paused, int pausesLeft) {
        this(slot, paused, false, pausesLeft);
    }

    /**
     * Creates a {@link PauseNotice} instance.
     *
     * @param slot       the player slot whose command executed, {@code -1} for an observer or a resume by the rule
     * @param paused     whether the game paused; {@code false} for a resume
     * @param automatic  whether the game's pause rule resumed the game ({@link PauseRule#shouldResume})
     * @param pausesLeft the pauses the player has left, or {@link #UNCOUNTED}
     */
    public PauseNotice(int slot, boolean paused, boolean automatic, int pausesLeft) {
        this.slot = slot;

        this.paused     = paused;
        this.automatic  = automatic;
        this.pausesLeft = pausesLeft;
    }

    /**
     * @return the player slot whose command executed, {@code -1} for an observer or a resume by the rule
     */
    public int getSlot() {
        return this.slot;
    }

    /**
     * @return {@code true} if the game paused, {@code false} if it resumed
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * @return {@code true} if the game's pause rule resumed the game, without a player's command, {@code false} otherwise
     */
    public boolean isAutomatic() {
        return this.automatic;
    }

    /**
     * @return the pauses the player has left, or {@link #UNCOUNTED} for a rule without a count, an observer and a resume by the rule
     */
    public int getPausesLeft() {
        return this.pausesLeft;
    }
}
