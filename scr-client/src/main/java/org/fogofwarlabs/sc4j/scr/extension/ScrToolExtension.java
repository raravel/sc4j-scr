package org.fogofwarlabs.sc4j.scr.extension;

import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.jetbrains.annotations.NotNull;

/**
 * Adds a command line tool to a mod built from the SC:R mod's sources: the mod registers it under its id, an entry of the manifest's
 * {@code tools}, when it loads ({@link ScrToolExtensionUtils#registerTools}), and the mod host runs it on request
 * ({@code sc4j-runtime --tool <id>}, or the launcher command {@code tool <mod id> <tool id>}).
 * <p>
 * A mod adds an implementation with a public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.extension.ScrToolExtension} of its jar. The SC:R mod itself names none.
 */
public interface ScrToolExtension extends ModTool {
    /**
     * @return the tool id, an entry of the manifest's {@code tools}
     */
    @NotNull String getToolId();
}
