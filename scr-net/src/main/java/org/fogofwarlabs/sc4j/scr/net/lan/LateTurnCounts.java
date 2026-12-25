package org.fogofwarlabs.sc4j.scr.net.lan;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Counts per peer the turns that arrived after the turn step that takes them was due: a turn counts once, at the first receive that
 * misses it, however many receives wait for it.
 */
final class LateTurnCounts {
    /**
     * The turn of no receive, below every unsigned 16-bit turn.
     */
    private static final int NO_TURN = -1;

    /**
     * Per network player ID, the late turns since the last {@link #take(int)}.
     */
    private final int @NotNull [] counts;
    /**
     * Per network player ID, the last turn counted late, or {@link #NO_TURN}.
     */
    private final int @NotNull [] lastTurns;

    /**
     * Creates a {@link LateTurnCounts} instance without late turns.
     *
     * @param idCount the number of network player IDs
     */
    LateTurnCounts(int idCount) {
        this.counts    = new int[idCount];
        this.lastTurns = new int[idCount];

        Arrays.fill(this.lastTurns, NO_TURN);
    }

    /**
     * Records a receive that missed a peer's turn, counting the turn late unless an earlier receive already missed it.
     *
     * @param id   the network player ID
     * @param turn the missed turn
     */
    void recordMissing(int id, int turn) {
        if (this.lastTurns[id] == turn) {
            return;
        }

        this.lastTurns[id] = turn;
        this.counts[id]++;
    }

    /**
     * Takes a peer's late turns since the previous call.
     *
     * @param id the network player ID
     * @return the number of late turns
     */
    int take(int id) {
        int count = this.counts[id];

        this.counts[id] = 0;

        return count;
    }
}
