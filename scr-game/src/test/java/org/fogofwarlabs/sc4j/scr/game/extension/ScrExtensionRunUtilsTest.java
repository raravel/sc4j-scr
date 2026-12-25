package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Checks that the run listeners hear the run open in list order and close in reverse order, and that a failed open closes the listeners opened
 * before it.
 */
final class ScrExtensionRunUtilsTest {
    /**
     * Writes each open and close it hears to a shared list of events and fails on the events of a shared set.
     */
    private static final class RecordingListener implements ScrRunListener {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> events;
        private final @NotNull Set<@NotNull String> failingEvents;

        private RecordingListener(@NotNull String name, @NotNull List<@NotNull String> events, @NotNull Set<@NotNull String> failingEvents) {
            this.name          = name;
            this.events        = events;
            this.failingEvents = failingEvents;
        }

        @Override
        public void onRunOpened(@NotNull WorkScope work) {
            this.hear("open " + this.name);
        }

        @Override
        public void onRunClosed() {
            this.hear("close " + this.name);
        }

        private void hear(@NotNull String event) {
            this.events.add(event);

            if (this.failingEvents.contains(event)) {
                throw Exceptions.newIllegalStateException(event);
            }
        }
    }


    @Test
    void open_run_and_close_run_should_tell_the_listeners_in_order_and_in_reverse_order() {
        List<String> events = new ArrayList<>();
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, Set.of()), new RecordingListener("second", events, Set.of()));

        ScrExtensionRunUtils.openRun(TestWorkUtils.getScope(), listeners);
        ScrExtensionRunUtils.closeRun(listeners);

        Assertions.assertEquals(List.of("open first", "open second", "close second", "close first"), events);
    }

    @Test
    void open_run_should_close_the_opened_listeners_in_reverse_order_when_a_listener_fails() {
        List<String> events = new ArrayList<>();
        Set<String> failingEvents = Set.of("close second", "open third");
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, failingEvents),
                                                 new RecordingListener("second", events, failingEvents),
                                                 new RecordingListener("third", events, failingEvents),
                                                 new RecordingListener("fourth", events, failingEvents));

        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class,
                                                                () -> ScrExtensionRunUtils.openRun(TestWorkUtils.getScope(), listeners));

        Assertions.assertEquals("open third", failure.getMessage());
        Assertions.assertEquals(List.of("close second"), Arrays.stream(failure.getSuppressed()).map(Throwable::getMessage).toList());
        Assertions.assertEquals(List.of("open first", "open second", "open third", "close second", "close first"), events);
    }

    @Test
    void close_run_should_close_every_listener_when_a_listener_fails() {
        List<String> events = new ArrayList<>();
        Set<String> failingEvents = Set.of("close second");
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, failingEvents),
                                                 new RecordingListener("second", events, failingEvents));

        ScrExtensionRunUtils.closeRun(listeners);

        Assertions.assertEquals(List.of("close second", "close first"), events);
    }
}
