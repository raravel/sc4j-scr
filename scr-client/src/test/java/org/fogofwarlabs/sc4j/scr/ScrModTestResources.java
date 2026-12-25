package org.fogofwarlabs.sc4j.scr;

import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.io.InputStream;

/**
 * Reads the SC:R mod's manifest ({@link ModManifestReader#FILE_NAME}) from the class path of the {@code scr-client} tests.
 */
public final class ScrModTestResources {
    /**
     * Reads the mod's manifest from the class path.
     *
     * @return the manifest
     * @throws IOException       if the manifest cannot be read
     * @throws ManifestException if the manifest is malformed
     */
    public static @NotNull ModManifest readManifest() throws IOException, ManifestException {
        try (InputStream input = ScrModTestResources.class.getClassLoader().getResourceAsStream(ModManifestReader.FILE_NAME)) {
            Assertions.assertNotNull(input);

            return ModManifestReader.parse(input.readAllBytes());
        }
    }

    /**
     * Creates a {@link ScrModTestResources} instance.
     */
    private ScrModTestResources() {
    }
}
