package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the resource types of the SC:R models that only SC:R reads, which the {@link ScrResourceProvider} offers beside the engine types
 * ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes}).
 */
public final class ScrResourceTypes {
    /**
     * The HD skin of a quality: the anim paths of its images ({@link ScrResourceKeys#ofSkin}).
     */
    public static final @NotNull ResourceType<ScrSkin> SKIN = new ResourceType<>("scr skin", ScrSkin.class);

    private ScrResourceTypes() {
    }
}
