package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.scr.client.extension.TextGivingClientExtension;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that the installed control strings answer a key they lack with the running mod's text in their own language, and keep their own
 * strings.
 */
@RequiresInstallation
final class GluTextModTextTest {
    private static final @NotNull String CONTROL_TABLE = "RC3.json";
    private static final @NotNull String NATIVE_KEY = "quit2mnu-1";

    @Test
    void control_strings_should_give_the_mod_text_in_their_language() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            GluText english = GluText.load(resources, "enUS", CONTROL_TABLE);
            GluText korean = GluText.load(resources, "koKR", CONTROL_TABLE);

            Assertions.assertEquals(TextGivingClientExtension.ENGLISH_TEXT, english.get(TextGivingClientExtension.TEXT_KEY));
            Assertions.assertEquals(TextGivingClientExtension.KOREAN_TEXT, korean.get(TextGivingClientExtension.TEXT_KEY));
            Assertions.assertFalse(english.get(NATIVE_KEY).isEmpty(), "the installed string");
            Assertions.assertFalse(english.contains(TextGivingClientExtension.TEXT_KEY), "the mod text is not part of the table");
        }
    }
}
