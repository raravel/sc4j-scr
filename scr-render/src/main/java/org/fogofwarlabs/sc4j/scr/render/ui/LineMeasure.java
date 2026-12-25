package org.fogofwarlabs.sc4j.scr.render.ui;

import org.jetbrains.annotations.NotNull;

/**
 * Measures the first characters of a line as the whole line draws them, in interface pixels.
 */
@FunctionalInterface
public interface LineMeasure {
    /**
     * Measures the characters of a line before an end index as the whole line draws them.
     *
     * @param line the line
     * @param end  the UTF-16 index after the measured characters
     * @return the advance of the characters in interface pixels
     */
    float measure(@NotNull String line, int end);
}
