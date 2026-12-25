package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the pauses and resumes that the commands of the game's frames made, in execution order, until the local interface takes them. They are
 * presentation only: neither the state hash nor the state snapshot covers them.
 */
public final class PauseNotices {
    private final @NotNull List<@NotNull PauseNotice> notices;

    /**
     * Creates a {@link PauseNotices} instance without notices.
     */
    public PauseNotices() {
        this.notices = new ArrayList<>();
    }

    /**
     * @return the number of held notices
     */
    public int getCount() {
        return this.notices.size();
    }


    /**
     * Adds a notice after the held ones.
     *
     * @param notice the notice
     */
    public void add(@NotNull PauseNotice notice) {
        this.notices.add(notice);
    }

    /**
     * Takes the held notices and clears them.
     *
     * @return the notices in execution order
     */
    public @NotNull List<@NotNull PauseNotice> take() {
        if (this.notices.isEmpty()) {
            return List.of();
        }

        List<PauseNotice> taken = List.copyOf(this.notices);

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
