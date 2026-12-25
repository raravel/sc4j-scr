package org.fogofwarlabs.sc4j.scr.client.ui.portrait;

import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.PortdataDat;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.PortraitTypeTable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the portrait tables read the portrait definitions and directory strings of the installation once per resource provider.
 */
@RequiresInstallation
final class PortraitTablesTest {
    @Test
    void load_should_read_the_portrait_tables_once_per_resource_provider() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            PortraitTables tables = PortraitTables.load(resources);
            PortraitTypeTable portraits = tables.getPortraits();
            StringTable paths = tables.getPaths();
            PortraitTables again = PortraitTables.load(resources);

            Assertions.assertEquals(PortdataDat.PORTRAIT_COUNT, portraits.getCount());
            Assertions.assertSame(portraits, again.getPortraits());
            Assertions.assertSame(paths, again.getPaths());

            for (int portrait = 0; portrait < portraits.getCount(); portrait++) {
                Assertions.assertTrue(portraits.getIdleDirectory(portrait) <= paths.getSize(), "portrait " + portrait);
                Assertions.assertTrue(portraits.getTalkingDirectory(portrait) <= paths.getSize(), "portrait " + portrait);
            }
        }
    }
}
