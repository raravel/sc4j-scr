package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.work.ServiceLoop;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Runs the network thread of a room client while its game loads and runs: a game work scope opened in the client's scope with one loop
 * thread that runs a step at a fixed interval. The loop owns the game work scope; stopping closes the scope, which stops and joins the
 * thread.
 */
public final class RoomNetworkLoop {
    /**
     * The pause of the network thread between two steps.
     */
    private static final @NotNull Duration INTERVAL = Duration.ofMillis(5);

    private final @NotNull WorkScope work;
    private final @NotNull String scopeName;
    private final @NotNull ThreadSpec threadSpec;

    private @Nullable WorkScope gameWork;

    /**
     * Creates a {@link RoomNetworkLoop} instance; the thread starts with {@link #start}.
     *
     * @param work       the scope the game work scope is opened in, such as the client's scope
     * @param scopeName  the name of the game work scope
     * @param threadName the name of the network thread
     */
    public RoomNetworkLoop(@NotNull WorkScope work, @NotNull String scopeName, @NotNull String threadName) {
        this.work       = work;
        this.scopeName  = scopeName;
        this.threadSpec = ThreadSpec.named(threadName);

        this.gameWork = null;
    }

    /**
     * @return {@code true} if the network thread runs, {@code false} otherwise
     */
    public synchronized boolean isRunning() {
        return this.gameWork != null;
    }

    /**
     * Opens the game work scope in the client's scope and starts the network thread in it, which runs the step at the loop's interval until
     * {@link #stop()}. Does nothing while the thread runs.
     *
     * @param step the step of the network thread
     * @throws IllegalStateException if the client's scope is closed
     */
    public synchronized void start(@NotNull ServiceLoop step) {
        if (this.gameWork != null) {
            return;
        }

        this.gameWork = this.work.openChild(this.scopeName);

        this.gameWork.startLoop(this.threadSpec, INTERVAL, step);
    }

    /**
     * Stops the network thread: closes the game work scope, which stops and joins the thread. Does nothing while no thread runs. The caller
     * holds no lock that the step takes.
     */
    public void stop() {
        WorkScope current;

        synchronized (this) {
            current       = this.gameWork;
            this.gameWork = null;
        }

        if (current != null) {
            current.close();
        }
    }
}
