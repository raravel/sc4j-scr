package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Holds the write observers of an address space ({@link ClassicWriteObserver}) with their ranges, in the order they were added.
 * <p>
 * The aligned DWORD addresses that reach any observer are kept as sorted, disjoint spans and as the set of {@value #PAGE_SIZE}-byte pages the
 * spans touch, so a write outside every range is rejected by its page or with a binary search instead of a test of each range.
 */
final class ClassicWriteObservers {
    /**
     * The mask of an unsigned DWORD widened to a QWORD.
     */
    private static final long DWORD_MASK = 0xFFFFFFFFL;
    /**
     * The shift from an address to its page.
     */
    private static final int PAGE_SHIFT = 16;
    /**
     * The size of a page in bytes.
     */
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    /**
     * The number of pages of the 32-bit address space.
     */
    private static final int PAGE_COUNT = 1 << (Integer.SIZE - PAGE_SHIFT);
    /**
     * The shift from a page to its word of the page set.
     */
    private static final int WORD_SHIFT = 6;

    /**
     * The observers in the order they were added, with the unsigned bases and ends of their ranges.
     */
    private @NotNull ClassicWriteObserver @NotNull [] observers;
    private long @NotNull [] bases;
    private long @NotNull [] ends;

    /**
     * The sorted, disjoint spans of the unsigned DWORD addresses with a byte in a range: a start and an end past the last address.
     */
    private long @NotNull [] spanStarts;
    private long @NotNull [] spanEnds;
    /**
     * The pages the spans touch, one bit per page.
     */
    private final long @NotNull [] pages;

    /**
     * Creates an empty {@link ClassicWriteObservers} instance.
     */
    ClassicWriteObservers() {
        this.observers = new ClassicWriteObserver[0];
        this.bases     = new long[0];
        this.ends      = new long[0];

        this.spanStarts = new long[0];
        this.spanEnds   = new long[0];
        this.pages      = new long[PAGE_COUNT >>> WORD_SHIFT];
    }

    /**
     * @return {@code true} if no observer was added, {@code false} otherwise
     */
    boolean isEmpty() {
        return this.observers.length == 0;
    }

    /**
     * Adds an observer of the aligned DWORD writes to a range; it is called after the observers added before it.
     *
     * @param base     the classic address of the range
     * @param size     the size of the range in bytes, at least {@code 1}
     * @param observer the observer
     */
    void add(int base, int size, @NotNull ClassicWriteObserver observer) {
        int count = this.observers.length;

        this.observers = Arrays.copyOf(this.observers, count + 1);
        this.bases     = Arrays.copyOf(this.bases, count + 1);
        this.ends      = Arrays.copyOf(this.ends, count + 1);

        this.observers[count] = observer;
        this.bases[count]     = base & DWORD_MASK;
        this.ends[count]      = (base & DWORD_MASK) + size;

        this.buildSpans();
    }

    /**
     * Tells whether a range holds a byte of an aligned DWORD.
     *
     * @param address the aligned classic address
     * @return {@code true} if a write to the DWORD calls an observer, {@code false} otherwise
     */
    boolean isObserved(int address) {
        int page = address >>> PAGE_SHIFT;

        if ((this.pages[page >>> WORD_SHIFT] & 1L << page) == 0) {
            return false;
        }

        long target = address & DWORD_MASK;
        long[] spanStarts = this.spanStarts;
        int low = 0;
        int high = spanStarts.length - 1;

        while (low <= high) {
            int middle = (low + high) >>> 1;

            if (target < spanStarts[middle]) {
                high = middle - 1;
            } else if (target >= this.spanEnds[middle]) {
                low = middle + 1;
            } else {
                return true;
            }
        }

        return false;
    }

    /**
     * Calls the observers whose range holds a byte of an aligned DWORD write, in the order they were added.
     *
     * @param address the aligned classic address
     * @param value   the DWORD the write stores
     */
    void notifyWrite(int address, int value) {
        if (!this.isObserved(address)) {
            return;
        }

        long target = address & DWORD_MASK;

        for (int index = 0; index < this.observers.length; index++) {
            if (target + Integer.BYTES > this.bases[index] && target < this.ends[index]) {
                this.observers[index].onWrite(address, value);
            }
        }
    }

    /**
     * Builds the spans from the ranges: a range reaches the DWORDs that start up to three bytes before it.
     */
    private void buildSpans() {
        int count = this.observers.length;
        long[] spanStarts = new long[count];
        long[] spanEnds = new long[count];
        Integer[] order = new Integer[count];

        for (int index = 0; index < count; index++) {
            order[index] = index;
        }

        Arrays.sort(order, (left, right) -> Long.compare(this.bases[left], this.bases[right]));

        int spanCount = 0;

        for (int index : order) {
            long start = Math.max(0L, this.bases[index] - (Integer.BYTES - 1));
            long end = this.ends[index];

            if (spanCount > 0 && start <= spanEnds[spanCount - 1]) {
                spanEnds[spanCount - 1] = Math.max(spanEnds[spanCount - 1], end);
            } else {
                spanStarts[spanCount] = start;
                spanEnds[spanCount]   = end;
                spanCount++;
            }
        }

        this.spanStarts = Arrays.copyOf(spanStarts, spanCount);
        this.spanEnds   = Arrays.copyOf(spanEnds, spanCount);

        for (int span = 0; span < spanCount; span++) {
            // A range may end past the 32-bit address space; its pages end with the last one.
            int last = (int) Math.min((spanEnds[span] - 1) >>> PAGE_SHIFT, PAGE_COUNT - 1);

            for (int page = (int) (spanStarts[span] >>> PAGE_SHIFT); page <= last; page++) {
                this.pages[page >>> WORD_SHIFT] |= 1L << page;
            }
        }
    }
}
