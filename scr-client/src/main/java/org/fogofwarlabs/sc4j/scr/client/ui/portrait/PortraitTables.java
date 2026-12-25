package org.fogofwarlabs.sc4j.scr.client.ui.portrait;

import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.PortdataDat;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.PortraitTypeTable;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the portrait definitions and directory strings of the installation ({@code arr\portdata.dat}, {@code arr\portdata.tbl}), read through
 * the client's resource provider. Portrait players share the returned definition and path tables.
 */
public final class PortraitTables {
    /**
     * The storage path of the portrait definitions.
     */
    private static final @NotNull String PORTRAIT_TYPES_FILE = "arr/portdata.dat";
    /**
     * The storage path of the portrait directory strings.
     */
    private static final @NotNull String PORTRAIT_PATHS_FILE = "arr/portdata.tbl";

    /**
     * Creates a {@link PortraitTables} instance from the portrait tables of the installation: the definitions from the file of the storage
     * ({@link ResourceTypes#FILE}), parsed once per storage, and the directory strings as the string table ({@link ResourceTypes#STRING_TABLE})
     * the provider keeps.
     *
     * @param resources the client's resource provider
     * @return the created {@link PortraitTables} instance
     * @throws IOException if {@code arr\portdata.dat} or {@code arr\portdata.tbl} is missing or malformed
     */
    public static @NotNull PortraitTables load(@NotNull ScrResourceProvider resources) throws IOException {
        PortraitTypeTable portraits = resources.readParsed(ScrResourceKeys.ofFile(PORTRAIT_TYPES_FILE), PortraitTypeTable.class,
                                                           contents -> PortdataDat.createTypeTable(PortdataDat.createSchema().parse(contents)));
        StringTable paths = resources.load(ResourceTypes.STRING_TABLE, ScrResourceKeys.ofTable(PORTRAIT_PATHS_FILE));

        return new PortraitTables(portraits, paths);
    }

    private final @NotNull PortraitTypeTable portraits;
    private final @NotNull StringTable paths;

    /**
     * Creates a {@link PortraitTables} instance with the portrait definitions and directory strings.
     *
     * @param portraits the portrait definitions
     * @param paths     the portrait directory strings
     */
    private PortraitTables(@NotNull PortraitTypeTable portraits, @NotNull StringTable paths) {
        this.portraits = portraits;
        this.paths     = paths;
    }

    /**
     * @return the portrait entries of {@code arr\portdata.dat}
     */
    public @NotNull PortraitTypeTable getPortraits() {
        return this.portraits;
    }

    /**
     * @return the directory strings of {@code arr\portdata.tbl}
     */
    public @NotNull StringTable getPaths() {
        return this.paths;
    }
}
