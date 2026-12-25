package org.fogofwarlabs.sc4j.scr.game.replay;

/**
 * Reads the host clock of a game's frames: the elapsed host ticks that the unit phase compares with its host-timing diagnostic range. A
 * replay session reads it before each tick that runs a frame ({@link ReplaySession#setHostTickSource}).
 */
public interface HostTickSource {
    /**
     * Reads the elapsed tick difference that the unit phase compares with its host-timing diagnostic range.
     *
     * @return the wrapped 32-bit difference of the host uptime clock and an earlier reading of the same clock
     * @throws IllegalStateException if the platform call fails
     */
    int readElapsedTicks();
}
