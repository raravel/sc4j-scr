package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells the game and the simulation extensions that the jar of the running mod names ({@link ScrGameExtensionUtils},
 * {@link ScrSimulationExtensionUtils}) when a run of the mod opens and closes ({@link ScrRunListener}): the game extensions first, then the
 * simulation extensions, each in the order of its service file; the close goes in reverse order.
 */
public final class ScrExtensionRunUtils {
    private static final @NotNull List<@NotNull ScrRunListener> LISTENERS;

    static {
        List<ScrRunListener> listeners = new ArrayList<>(ScrGameExtensionUtils.getExtensions());

        listeners.addAll(ScrSimulationExtensionUtils.getExtensions());

        LISTENERS = List.copyOf(listeners);
    }

    /**
     * Tells every extension that a run of the mod opens ({@link ScrRunListener#onRunOpened}). When an extension fails, the extensions told
     * before hear the run close in reverse order ({@link ScrRunListener#onRunClosed()}), their failures suppressed in the extension's failure.
     *
     * @param work the work scope of the run
     */
    public static void openRun(@NotNull WorkScope work) {
        openRun(work, LISTENERS);
    }

    /**
     * Tells every listener that a run of the mod opens ({@link ScrRunListener#onRunOpened}), in list order. When a listener fails, the listeners
     * told before hear the run close in reverse order ({@link ScrRunListener#onRunClosed()}), their failures suppressed in the listener's failure.
     *
     * @param work      the work scope of the run
     * @param listeners the listeners
     */
    static void openRun(@NotNull WorkScope work, @NotNull List<@NotNull ScrRunListener> listeners) {
        int opened = 0;

        try {
            for (ScrRunListener listener : listeners) {
                listener.onRunOpened(work);
                opened++;
            }
        } catch (RuntimeException | Error failure) {
            for (int index = opened - 1; index >= 0; index--) {
                try {
                    listeners.get(index).onRunClosed();
                } catch (RuntimeException exception) {
                    failure.addSuppressed(exception);
                }
            }

            throw failure;
        }
    }

    /**
     * Tells every extension that the run of the mod closes ({@link ScrRunListener#onRunClosed()}), in reverse order; the failure of an extension
     * is logged, and the extensions after it still hear the close.
     */
    public static void closeRun() {
        closeRun(LISTENERS);
    }

    /**
     * Tells every listener that the run of the mod closes ({@link ScrRunListener#onRunClosed()}), in reverse list order; the failure of a
     * listener is logged, and the listeners after it still hear the close.
     *
     * @param listeners the listeners
     */
    static void closeRun(@NotNull List<@NotNull ScrRunListener> listeners) {
        for (int index = listeners.size() - 1; index >= 0; index--) {
            IgnoreException.execute(
                    listeners.get(index)::onRunClosed
            );
        }
    }


    private ScrExtensionRunUtils() {
    }
}
