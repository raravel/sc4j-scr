package org.fogofwarlabs.sc4j.scr.core.test;

import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;

/**
 * Gives the tests one shared work service with the default pools of this computer, whose daemon threads start when work needs them. The service
 * stays open for the whole test run.
 */
public final class TestWorkUtils {
    private static final @NotNull WorkService SERVICE = WorkService.create(WorkSettings.createDefault());

    /**
     * @return the root scope of the shared work service
     */
    public static @NotNull WorkScope getScope() {
        return SERVICE.getRoot();
    }

    /**
     * @return the compute lane of the shared work service's root scope
     */
    public static @NotNull ComputeLane getCompute() {
        return SERVICE.getRoot().getCompute();
    }


    /**
     * Creates a {@link TestWorkUtils} instance.
     */
    private TestWorkUtils() {
    }
}
