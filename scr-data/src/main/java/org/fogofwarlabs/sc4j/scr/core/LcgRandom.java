package org.fogofwarlabs.sc4j.scr.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomFactory;
import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Holds the shared 32-bit random state and the call counters of an SC:R game.
 * <p>
 * Generation advances the state as {@code state = state * 22695477 + 1} and returns bits 16-30. A call while the enable
 * flag is set also increments the total counter and, for a native call site, its source counter. A call while the enable
 * flag is zero returns zero (the lowest value of a range) without advancing them. Arithmetic uses 32-bit overflow.
 * <p>
 * Instances start enabled. The callers clear and restore the enable flag around the same calls as the native routines do.
 * A call source is {@code 0} to {@code SOURCE_COUNT - 1}.
 * <p>
 * As the {@link DeterministicRandom} of the SC:R mod, the enable flag is game state (an EUD write can give it any value) and
 * the active flag is the tick runner's: {@link #setActive} records the runner's range without changing the enable flag, and
 * a draw depends on the enable flag only. A draw through the engine contract ({@link #next()}, {@link #nextRange(int, int)})
 * counts toward the total only. The saved state holds the state, the enable flag, the total call count and the source
 * counts, in this order; the state hash holds the state and the enable flag.
 */
public final class LcgRandom implements DeterministicRandom {
    /**
     * The number of random-source call counters.
     */
    public static final int SOURCE_COUNT = 256;

    /**
     * Creates the generators of SC:R games: the low {@code 32} bits of the seed are the initial state.
     */
    public static final @NotNull RandomFactory FACTORY = seed -> new LcgRandom((int) seed);

    private static final int MULTIPLIER = 22695477;
    private static final int INCREMENT = 1;

    private static final int OUTPUT_SHIFT = 16;
    private static final int OUTPUT_MASK = 0x7FFF;
    private static final int OUTPUT_BITS = 15;

    /**
     * The enable flag of a new generator.
     */
    private static final int ENABLED = 1;
    /**
     * The enable flag that disables generation.
     */
    private static final int DISABLED = 0;

    /**
     * The position of the state in the saved words.
     */
    private static final int STATE_WORD = 0;
    /**
     * The position of the enable flag in the saved words.
     */
    private static final int ENABLED_WORD = 1;
    /**
     * The position of the total call count in the saved words.
     */
    private static final int TOTAL_WORD = 2;
    /**
     * The position of the first source count in the saved words.
     */
    private static final int FIRST_COUNT_WORD = 3;
    /**
     * The number of saved words.
     */
    private static final int STATE_WORD_COUNT = FIRST_COUNT_WORD + SOURCE_COUNT;

    private final int @NotNull [] randomCounts;

    private int state;
    private int totalRandomCounts;
    private int enabled;

    private boolean active;

    /**
     * Creates a {@link LcgRandom} instance with the given seed.
     *
     * @param seed the initial state
     */
    public LcgRandom(int seed) {
        this.randomCounts = new int[SOURCE_COUNT];

        this.state             = seed;
        this.totalRandomCounts = 0;
        this.enabled           = ENABLED;

        this.active = false;
    }

    /**
     * @return the number of bits of a value of {@link #next}: its values are {@code 0} up to {@code (1 << getOutputBits()) - 1}
     */
    @Override
    public int getOutputBits() {
        return OUTPUT_BITS;
    }

    /**
     * @return the current 32-bit state
     */
    public int getState() {
        return this.state;
    }

    /**
     * Sets the state and resets the total and per-source call counters.
     *
     * @param state the new 32-bit state
     */
    public void setState(int state) {
        this.state             = state;
        this.totalRandomCounts = 0;

        Arrays.fill(this.randomCounts, 0);
    }

    /**
     * Draws follow the enable flag ({@link #getEnabled()}), not this flag.
     *
     * @return {@code true} inside the tick runner's active range, {@code false} otherwise
     */
    @Override
    public boolean isActive() {
        return this.active;
    }

    /**
     * Records the tick runner's active range. The enable flag stays as it is.
     *
     * @param active whether the runner's active range is open
     * @return the previous value
     */
    @Override
    public boolean setActive(boolean active) {
        boolean previousActive = this.active;

        this.active = active;

        return previousActive;
    }

    /**
     * @return the enable flag; zero disables generation, any other value enables it
     */
    public int getEnabled() {
        return this.enabled;
    }

    /**
     * Replaces the enable flag without changing the state or counters.
     *
     * @param enabled the new enable flag
     * @return the previous enable flag
     */
    public int setEnabled(int enabled) {
        int previousEnabled = this.enabled;

        this.enabled = enabled;

        return previousEnabled;
    }

    /**
     * Returns the number of enabled calls of one source.
     * <p>
     * {@link #setState} resets the count to zero; {@link #restoreState} sets it to the saved count.
     *
     * @param source the call source, {@code 0} to {@code SOURCE_COUNT - 1}
     * @return the number of enabled calls of the source
     */
    public int getCallCount(int source) {
        return this.randomCounts[source];
    }

    /**
     * @return the total call count over all sources
     */
    public int getTotalRandomCounts() {
        return this.totalRandomCounts;
    }


    /**
     * Replaces the state without changing the call counters.
     *
     * @param state the new 32-bit state
     */
    public void writeState(int state) {
        this.state = state;
    }

    /**
     * Draws the next value.
     * <p>
     * Returns {@code 0} while the enable flag is zero. The draw counts toward the total call count only.
     *
     * @return the drawn value, {@code 0} up to {@code (1 << getOutputBits()) - 1}
     */
    @Override
    public int next() {
        if (this.enabled == DISABLED) {
            return 0;
        }

        this.totalRandomCounts++;

        return this.advance();
    }

    /**
     * Draws the next value and counts the draw toward the total and the source's call count.
     * <p>
     * Returns {@code 0} without counting while the enable flag is zero.
     *
     * @param source the call source, {@code 0} to {@code SOURCE_COUNT - 1}
     * @return the drawn value, {@code 0} up to {@code 32767}
     */
    public int next(int source) {
        if (this.enabled == DISABLED) {
            return 0;
        }

        this.randomCounts[source]++;
        this.totalRandomCounts++;

        return this.advance();
    }

    /**
     * Draws the next value of an inclusive range and counts it as {@link #next(int)} does.
     * <p>
     * Returns {@code from} while the enable flag is zero.
     *
     * @param source the call source, {@code 0} to {@code SOURCE_COUNT - 1}
     * @param from   the lowest value
     * @param to     the highest value, at least {@code from}
     * @return the drawn value, {@code from} up to {@code to}
     */
    public int next(int source, int from, int to) {
        return from + ((this.next(source) * (to - from + 1)) >>> OUTPUT_BITS);
    }

    /**
     * Draws the next value of an inclusive range. One call draws exactly one value of {@link #next}.
     * <p>
     * Returns {@code minimum} while the enable flag is zero. The draw counts toward the total call count only.
     *
     * @param minimum the lowest value
     * @param maximum the highest value, at least {@code minimum}
     * @return the drawn value, {@code minimum} up to {@code maximum}
     */
    @Override
    public int nextRange(int minimum, int maximum) {
        return minimum + ((this.next() * (maximum - minimum + 1)) >>> OUTPUT_BITS);
    }

    /**
     * Saves the generator state, without the active flag.
     * <p>
     * The saved state holds the generator state, the enable flag and the call counters.
     *
     * @return the saved state
     */
    @Override
    public @NotNull RandomState saveState() {
        int[] words = new int[STATE_WORD_COUNT];

        words[STATE_WORD]   = this.state;
        words[ENABLED_WORD] = this.enabled;
        words[TOTAL_WORD]   = this.totalRandomCounts;

        System.arraycopy(this.randomCounts, 0, words, FIRST_COUNT_WORD, SOURCE_COUNT);

        return RandomState.of(words);
    }

    /**
     * Restores a state saved by a generator of the same implementation; the active flag stays as it is.
     *
     * @param state the saved state
     * @throws IllegalArgumentException if the state was not saved by a generator of this implementation
     */
    @Override
    public void restoreState(@NotNull RandomState state) {
        if (state.getWordCount() != STATE_WORD_COUNT) {
            throw Exceptions.newIllegalArgumentException("An SC:R random state has {0} words: {1}", STATE_WORD_COUNT, state.getWordCount());
        }

        this.state             = state.getWord(STATE_WORD);
        this.enabled           = state.getWord(ENABLED_WORD);
        this.totalRandomCounts = state.getWord(TOTAL_WORD);

        for (int source = 0; source < SOURCE_COUNT; source++) {
            this.randomCounts[source] = state.getWord(FIRST_COUNT_WORD + source);
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the state and the enable flag; the call counters are not mixed.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.state);
        hash.mix(this.enabled);
    }

    /**
     * Advances the state once.
     *
     * @return the output bits of the new state
     */
    private int advance() {
        this.state = this.state * MULTIPLIER + INCREMENT;

        return (this.state >>> OUTPUT_SHIFT) & OUTPUT_MASK;
    }
}
