package org.fogofwarlabs.screcorder.sample.ai;

import org.fogofwarlabs.screcorder.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Stores one immutable AI region memory image; embedded addresses remain process-specific.
 */
public final class AiRegionState {
    /**
     * Size of one AI region memory image.
     */
    public static final int MEMORY_BYTES = 80;

    private final int id;
    private final byte @NotNull [] memory;

    /**
     * Creates a {@link AiRegionState} instance.
     *
     * @param id     the zero-based region index
     * @param memory the exact region memory bytes, copied on construction
     * @throws IllegalArgumentException if {@code memory} is not {@link #MEMORY_BYTES} bytes long
     */
    public AiRegionState(int id, byte @NotNull [] memory) {
        if (memory.length != MEMORY_BYTES) {
            throw Exceptions.newIllegalArgumentException("Invalid AI region memory size: {0}", memory.length);
        }

        this.id     = id;
        this.memory = memory.clone();
    }


    /**
     * @return the zero-based region index
     */
    public int getId() {
        return this.id;
    }

    /**
     * @return a detached copy of the region memory
     */
    public byte @NotNull [] getMemory() {
        return this.memory.clone();
    }
}
