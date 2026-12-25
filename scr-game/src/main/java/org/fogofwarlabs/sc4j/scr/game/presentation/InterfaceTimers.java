package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Schedules the repeating interface timers shared by the client's dialogs, controls and briefing slots. Owners are compared by identity and can
 * remove all their timers when they close.
 * <p>
 * Arming replaces the owner's timer of that id or creates one. Armed timers are ordered by due time: the start (the clock of the timer's arming
 * or last run) plus the interval, in wrapping {@code int} milliseconds. A timer armed later precedes timers with the same due time. A pump
 * runs each timer strictly past its due time at most once, restarts its interval at the pump's clock and sorts it back in after the pass. The
 * pass ends early when a callback kills the next timer.
 */
public final class InterfaceTimers {
    /**
     * The callback of one timer.
     */
    public interface Callback {
        /**
         * Runs when the timer is due.
         *
         * @param hostTimeMilliseconds the host millisecond clock of the pump
         */
        void onTimer(int hostTimeMilliseconds);
    }

    /**
     * One repeating timer node.
     */
    private static final class Timer {
        private final @NotNull Object owner;
        private final int id;
        private @NotNull Callback callback;

        private int start;
        private int interval;

        private @Nullable Timer next;

        private Timer(@NotNull Object owner, int id, @NotNull Callback callback) {
            this.owner    = owner;
            this.id       = id;
            this.callback = callback;

            this.start    = 0;
            this.interval = 0;

            this.next = null;
        }
    }

    private static @Nullable Timer find(@Nullable Timer head, @NotNull Object owner) {
        for (Timer current = head; current != null; current = current.next) {
            if (current.owner == owner) {
                return current;
            }
        }

        return null;
    }

    private static @Nullable Timer find(@Nullable Timer head, @NotNull Object owner, int id) {
        for (Timer current = head; current != null; current = current.next) {
            if (current.owner == owner && current.id == id) {
                return current;
            }
        }

        return null;
    }


    private @Nullable Timer pendingHead;
    private @Nullable Timer firedHead;

    /**
     * Creates an {@link InterfaceTimers} instance with empty timer lists.
     */
    public InterfaceTimers() {
        this.pendingHead = null;
        this.firedHead   = null;
    }

    /**
     * @param owner the owning dialog or control
     * @param id    the timer id
     * @return {@code true} if the timer is armed, {@code false} otherwise
     */
    public boolean isArmed(@NotNull Object owner, int id) {
        return find(this.pendingHead, owner, id) != null || find(this.firedHead, owner, id) != null;
    }

    /**
     * @param owner the owning dialog or control
     * @param id    the timer id
     * @return the start of the armed timer (the clock of its arming or last firing)
     * @throws IllegalStateException if the timer is not armed
     */
    public int getStart(@NotNull Object owner, int id) {
        Timer timer = find(this.pendingHead, owner, id);

        if (timer == null) {
            timer = find(this.firedHead, owner, id);
        }

        if (timer == null) {
            throw Exceptions.newIllegalStateException("The timer {0} of {1} is not armed.", id, owner);
        }

        return timer.start;
    }


    /**
     * Arms or re-arms a repeating timer.
     *
     * @param owner                the owning dialog or control
     * @param id                   the timer id
     * @param interval             the interval in milliseconds
     * @param hostTimeMilliseconds the host millisecond clock
     * @param callback             the callback the timer runs
     */
    public void arm(@NotNull Object owner, int id, int interval, int hostTimeMilliseconds, @NotNull Callback callback) {
        Timer timer = this.unlinkPending(owner, id);

        if (timer == null) {
            timer = this.unlinkFired(owner, id);
        }

        if (timer == null) {
            timer = new Timer(owner, id, callback);
        }

        timer.callback = callback;
        timer.interval = interval;
        timer.start    = hostTimeMilliseconds;

        this.insertSorted(timer);
    }

    /**
     * Kills a timer; ignores a timer that is not armed.
     *
     * @param owner the owning dialog or control
     * @param id    the timer id
     */
    public void kill(@NotNull Object owner, int id) {
        if (this.unlinkPending(owner, id) == null) {
            this.unlinkFired(owner, id);
        }
    }

    /**
     * Kills every timer of an owner (a dialog or control that closes).
     *
     * @param owner the owning dialog or control
     */
    public void killAll(@NotNull Object owner) {
        Timer timer;

        while ((timer = find(this.pendingHead, owner)) != null) {
            this.unlinkPending(timer);
        }

        while ((timer = find(this.firedHead, owner)) != null) {
            this.unlinkFired(owner, timer.id);
        }
    }

    /**
     * Runs the due timers and sorts them back in with their new start.
     *
     * @param hostTimeMilliseconds the host millisecond clock of the pump
     */
    public void pump(int hostTimeMilliseconds) {
        Timer timer = this.pendingHead;

        while (timer != null) {
            if (hostTimeMilliseconds - timer.interval - timer.start <= 0) {
                break;
            }

            Timer successor = timer.next;

            timer.start = hostTimeMilliseconds;

            timer.callback.onTimer(hostTimeMilliseconds);

            if (this.unlinkPending(timer)) {
                timer.next     = this.firedHead;
                this.firedHead = timer;
            }

            if (successor == null) {
                break;
            }

            boolean successorPending = false;

            for (Timer current = this.pendingHead; current != null; current = current.next) {
                if (current == successor) {
                    successorPending = true;

                    break;
                }
            }

            if (!successorPending) {
                break;
            }

            timer = successor;
        }

        while (this.firedHead != null) {
            Timer fired = this.firedHead;

            this.firedHead = fired.next;

            this.insertSorted(fired);
        }
    }

    private void insertSorted(@NotNull Timer timer) {
        int key = -(timer.interval + timer.start);
        Timer previous = null;
        Timer current = this.pendingHead;

        while (current != null && key < -(current.interval + current.start)) {
            previous = current;
            current  = current.next;
        }

        timer.next = current;

        if (previous == null) {
            this.pendingHead = timer;
        } else {
            previous.next = timer;
        }
    }

    private @Nullable Timer unlinkPending(@NotNull Object owner, int id) {
        Timer timer = find(this.pendingHead, owner, id);

        if (timer != null) {
            this.unlinkPending(timer);
        }

        return timer;
    }

    private boolean unlinkPending(@NotNull Timer timer) {
        Timer previous = null;

        for (Timer current = this.pendingHead; current != null; current = current.next) {
            if (current == timer) {
                if (previous == null) {
                    this.pendingHead = current.next;
                } else {
                    previous.next = current.next;
                }

                return true;
            }

            previous = current;
        }

        return false;
    }

    private @Nullable Timer unlinkFired(@NotNull Object owner, int id) {
        Timer previous = null;

        for (Timer current = this.firedHead; current != null; current = current.next) {
            if (current.owner == owner && current.id == id) {
                if (previous == null) {
                    this.firedHead = current.next;
                } else {
                    previous.next = current.next;
                }

                return current;
            }

            previous = current;
        }

        return null;
    }
}
