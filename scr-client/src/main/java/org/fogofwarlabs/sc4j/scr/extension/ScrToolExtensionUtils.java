package org.fogofwarlabs.sc4j.scr.extension;

import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Registers the tools of the {@link ScrToolExtension} implementations that the jar of the running mod names. They are found once per class
 * loader, with the class loader of {@link ScrToolExtension}: a mod jar in its own class loader finds its own implementations.
 */
public final class ScrToolExtensionUtils {
    private static final @NotNull List<@NotNull ScrToolExtension> EXTENSIONS = ServiceLoader.load(ScrToolExtension.class, ScrToolExtension.class.getClassLoader())
                                                                                            .stream()
                                                                                            .map(ServiceLoader.Provider::get)
                                                                                            .toList();

    /**
     * Registers the tool of each extension under its id ({@link ScrToolExtension#getToolId()}), in the order of the service file.
     *
     * @param registration receives the tools
     * @throws IllegalArgumentException if the manifest declares no tool with the id of an extension
     * @throws IllegalStateException    if the registration is closed or two extensions have the same id
     */
    public static void registerTools(@NotNull ModRegistration registration) {
        registerTools(registration, EXTENSIONS);
    }

    /**
     * Registers the tool of each extension under its id ({@link ScrToolExtension#getToolId()}), in list order.
     *
     * @param registration receives the tools
     * @param extensions   the extensions
     * @throws IllegalArgumentException if the manifest declares no tool with the id of an extension
     * @throws IllegalStateException    if the registration is closed or two extensions have the same id
     */
    static void registerTools(@NotNull ModRegistration registration, @NotNull List<@NotNull ScrToolExtension> extensions) {
        for (ScrToolExtension extension : extensions) {
            registration.registerTool(extension.getToolId(), extension);
        }
    }

    private ScrToolExtensionUtils() {
    }
}
