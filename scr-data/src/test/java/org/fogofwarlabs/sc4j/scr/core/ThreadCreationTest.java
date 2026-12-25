package org.fogofwarlabs.sc4j.scr.core;

import org.fogofwarlabs.sc4j.base.work.ThreadCreationCheck;
import org.fogofwarlabs.sc4j.scr.core.test.TestResourceUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks that the main sources of the SC:R modules create threads, timers, executors, parallel streams, default-executor futures and HTTP
 * clients only through the engine's work service ({@code org.fogofwarlabs.sc4j.base.work}).
 */
final class ThreadCreationTest {
    /**
     * The checked source folders: the main sources of every module.
     */
    private static final @NotNull List<@NotNull String> SOURCE_FOLDERS = List.of("*/src/main/java");
    /**
     * The sources outside the work service's rule: the standalone recorder tool, and the console's shutdown hook, which is no work.
     */
    private static final @NotNull List<@NotNull String> ALLOWED = List.of(
            "sc-recorder/",
            "scr-client/src/main/java/org/fogofwarlabs/sc4j/scr/client/ConsoleOutputUtils.java"
    );

    @Test
    void main_sources_create_threads_only_through_the_work_service() throws IOException {
        ThreadCreationCheck check = new ThreadCreationCheck(TestResourceUtils.getSourceRoot(), SOURCE_FOLDERS, ALLOWED);

        Assertions.assertEquals(List.of(), check.findThreadCreations(),
                                "threads created outside the engine's work service (org.fogofwarlabs.sc4j.base.work)");
    }
}
