package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests which aligned DWORD writes reach the write observers of an address space and in which order.
 */
final class ClassicWriteObserversTest {
    private static final int RANGE_BASE = 0x00580010;
    private static final int RANGE_SIZE = 0x10;
    private static final int HIGH_BASE = 0xFFFFFF00;
    private static final int LAST_DWORD = 0xFFFFFFFC;
    private static final int PAGE_SIZE = 0x10000;

    @Test
    void is_observed_should_accept_dwords_with_a_byte_in_a_range() {
        ClassicWriteObservers observers = new ClassicWriteObservers();

        observers.add(RANGE_BASE + 1, RANGE_SIZE, (address, value) -> {
        });

        Assertions.assertFalse(observers.isObserved(RANGE_BASE - Integer.BYTES));
        Assertions.assertTrue(observers.isObserved(RANGE_BASE));
        Assertions.assertTrue(observers.isObserved(RANGE_BASE + RANGE_SIZE));
        Assertions.assertFalse(observers.isObserved(RANGE_BASE + RANGE_SIZE + Integer.BYTES));
    }

    @Test
    void is_observed_should_accept_every_range_when_ranges_overlap_or_lie_apart() {
        ClassicWriteObservers observers = new ClassicWriteObservers();

        observers.add(HIGH_BASE, RANGE_SIZE, (address, value) -> {
        });
        observers.add(RANGE_BASE, RANGE_SIZE, (address, value) -> {
        });
        observers.add(RANGE_BASE + RANGE_SIZE / 2, RANGE_SIZE, (address, value) -> {
        });

        Assertions.assertTrue(observers.isObserved(RANGE_BASE + RANGE_SIZE + RANGE_SIZE / 2 - Integer.BYTES));
        Assertions.assertFalse(observers.isObserved(RANGE_BASE + RANGE_SIZE + RANGE_SIZE / 2));
        Assertions.assertTrue(observers.isObserved(HIGH_BASE));
        Assertions.assertFalse(observers.isObserved(HIGH_BASE - Integer.BYTES));
        Assertions.assertFalse(observers.isObserved(0));
    }

    @Test
    void is_observed_should_accept_ranges_over_several_pages_and_the_end_of_the_address_space() {
        ClassicWriteObservers observers = new ClassicWriteObservers();

        observers.add(PAGE_SIZE - Integer.BYTES, 2 * PAGE_SIZE, (address, value) -> {
        });
        observers.add(LAST_DWORD, RANGE_SIZE, (address, value) -> {
        });

        Assertions.assertTrue(observers.isObserved(PAGE_SIZE * 2));
        Assertions.assertTrue(observers.isObserved(PAGE_SIZE * 3 - 2 * Integer.BYTES));
        Assertions.assertFalse(observers.isObserved(PAGE_SIZE * 3 - Integer.BYTES));
        Assertions.assertTrue(observers.isObserved(LAST_DWORD));
        Assertions.assertFalse(observers.isObserved(0));
    }

    @Test
    void is_observed_should_reject_every_dword_when_empty() {
        ClassicWriteObservers observers = new ClassicWriteObservers();

        Assertions.assertTrue(observers.isEmpty());
        Assertions.assertFalse(observers.isObserved(RANGE_BASE));
    }

    @Test
    void notify_write_should_call_the_observers_of_the_dword_in_added_order() {
        ClassicWriteObservers observers = new ClassicWriteObservers();
        List<String> calls = new ArrayList<>();

        observers.add(RANGE_BASE + RANGE_SIZE / 2, RANGE_SIZE, (address, value) -> calls.add("second " + value));
        observers.add(HIGH_BASE, RANGE_SIZE, (address, value) -> calls.add("high " + value));
        observers.add(RANGE_BASE, RANGE_SIZE, (address, value) -> calls.add("first " + value));

        observers.notifyWrite(RANGE_BASE + RANGE_SIZE / 2, 7);
        observers.notifyWrite(RANGE_BASE + RANGE_SIZE * 2, 8);

        Assertions.assertEquals(List.of("second 7", "first 7"), calls);
    }
}
