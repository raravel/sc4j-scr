package org.fogofwarlabs.sc4j.scr.extension;

import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * Checks that the tools of the tool extensions are registered under their ids and run through the mod host.
 */
final class ScrToolExtensionUtilsTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "tools", "name": {"en": "Tools"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.ToolMod", "tools": [{"id": "count"}]}
                                                    """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String MANIFEST_WITHOUT_TOOLS = """
                                                                  {"format": 1, "id": "tools", "name": {"en": "Tools"}, "version": "1.0.0", "engine": "%s",
                                                                   "entry": "org.example.ToolMod"}
                                                                  """.formatted(EngineVersion.CURRENT);

    /**
     * Counts the arguments of its run.
     */
    private static final class CountingTool implements ScrToolExtension {
        @Override
        public @NotNull String getToolId() {
            return "count";
        }

        @Override
        public int run(@NotNull ModRun run, @NotNull List<@NotNull String> arguments) {
            return arguments.size();
        }
    }

    /**
     * Registers the tools of its extensions as the SC:R mod does.
     */
    private static final class ToolMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            ScrToolExtensionUtils.registerTools(registration, List.of(new CountingTool()));
        }

        @Override
        public void close() {
        }
    }

    private static @NotNull ModManifest parseManifest(@NotNull String manifest) throws ManifestException {
        return ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void register_tools_should_let_the_mod_host_run_the_tool_of_an_extension(@TempDir @NotNull Path directory) throws Exception {
        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), new ToolMod(), directory)) {
            Assertions.assertEquals(3, host.runTool("count", List.of("a", "b", "c")));
        }
    }

    @Test
    void register_tools_should_refuse_an_extension_whose_tool_the_manifest_does_not_declare(@TempDir @NotNull Path directory) throws Exception {
        ModException failure = Assertions.assertThrows(ModException.class,
                                                       () -> TestModHost.open(parseManifest(MANIFEST_WITHOUT_TOOLS), new ToolMod(),
                                                                              directory).close());

        Assertions.assertInstanceOf(IllegalArgumentException.class, failure.getCause(), failure.getMessage());
    }
}
