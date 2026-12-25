package org.fogofwarlabs.screcorder.sample.trigger;

/**
 * Holds one player's trigger waiting byte and unsigned wait timer.
 */
public final class TriggerWaitState {
    private final int playerId;
    private final int waiting;
    private final long timer;

    /**
     * Creates a {@link TriggerWaitState} instance.
     *
     * @param playerId the player slot
     * @param waiting  the unsigned waiting byte
     * @param timer    the unsigned wait timer
     */
    public TriggerWaitState(int playerId, int waiting, long timer) {
        this.playerId = playerId;
        this.waiting  = waiting;
        this.timer    = timer;
    }


    /**
     * @return the player slot
     */
    public int getPlayerId() {
        return this.playerId;
    }

    /**
     * @return the unsigned waiting byte
     */
    public int getWaiting() {
        return this.waiting;
    }

    /**
     * @return the unsigned wait timer
     */
    public long getTimer() {
        return this.timer;
    }
}
