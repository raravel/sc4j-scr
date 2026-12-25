package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the latency settings that the commands of the game's frames made, in execution order, until the local interface takes them. They are
 * presentation only: neither the state hash nor the state snapshot covers them.
 */
public final class LatencyNotices {
    private final @NotNull List<@NotNull LatencyNotice> notices;

    /**
     * Creates a {@link LatencyNotices} instance without notices.
     */
    public LatencyNotices() {
        this.notices = new ArrayList<>();
    }

    /**
     * Adds a notice after the held ones.
     *
     * @param notice the notice
     */
    public void add(@NotNull LatencyNotice notice) {
        this.notices.add(notice);
    }

    /**
     * Takes the held notices and clears them.
     *
     * @return the notices in execution order
     */
    public @NotNull List<@NotNull LatencyNotice> take() {
        if (this.notices.isEmpty()) {
            return List.of();
        }

        List<LatencyNotice> taken = List.copyOf(this.notices);

        this.notices.clear();

        return taken;
    }

    /**
     * Clears the held notices.
     */
    public void clear() {
        this.notices.clear();
    }
}
