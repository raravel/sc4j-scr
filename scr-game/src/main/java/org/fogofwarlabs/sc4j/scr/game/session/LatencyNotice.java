package org.fogofwarlabs.sc4j.scr.game.session;

/**
 * Reports an executed latency setting for the interface's game messages.
 */
public final class LatencyNotice {
    private final int slot;
    private final int latency;

    /**
     * Creates a {@link LatencyNotice} instance.
     *
     * @param slot    the player slot whose Latency command executed, {@code -1} for an observer
     * @param latency the new latency setting
     */
    public LatencyNotice(int slot, int latency) {
        this.slot    = slot;
        this.latency = latency;
    }

    /**
     * @return the player slot whose Latency command executed, {@code -1} for an observer
     */
    public int getSlot() {
        return this.slot;
    }

    /**
     * @return the new latency setting
     */
    public int getLatency() {
        return this.latency;
    }
}
