package org.fogofwarlabs.sc4j.scr.client.ui;

/**
 * Holds the player colour mode of one client process, which Shift+Tab cycles: player colours, ally colours on the minimap, or ally colours on the
 * minimap and in every player colour ({@link PlayerColorUtils#getShownColor}).
 * <p>
 * The mode starts at {@link #PLAYER_COLORS}, stays when a game ends and a new one starts, and is never saved. The client keeps one instance for its
 * whole run.
 */
public final class PlayerColorMode {
    /**
     * Every player in its player colour.
     */
    public static final int PLAYER_COLORS = 0;
    /**
     * The minimap dots in ally colours (allies yellow, enemies red); every other player colour unchanged.
     */
    public static final int MINIMAP_ALLY_COLORS = 1;
    /**
     * The minimap dots and every player colour in ally colours (own teal, allies yellow, enemies red), or in team colours in a replay or for an
     * observer.
     */
    public static final int ALLY_COLORS = 2;

    private static final int MODE_COUNT = 3;

    private int mode;

    /**
     * Creates a {@link PlayerColorMode} instance in {@link #PLAYER_COLORS}.
     */
    public PlayerColorMode() {
        this.mode = PLAYER_COLORS;
    }

    /**
     * @return {@link #PLAYER_COLORS}, {@link #MINIMAP_ALLY_COLORS} or {@link #ALLY_COLORS}
     */
    public int getMode() {
        return this.mode;
    }

    /**
     * Advances the mode to the next one, wrapping after {@link #ALLY_COLORS}; in a replay or for an observer a mode other than
     * {@link #PLAYER_COLORS} becomes {@link #ALLY_COLORS}.
     *
     * @param replayOrObserver whether the local view is a replay or an observer's
     */
    public void cycle(boolean replayOrObserver) {
        int next = (this.mode + 1) % MODE_COUNT;

        this.mode = replayOrObserver && next != PLAYER_COLORS ? ALLY_COLORS : next;
    }
}
