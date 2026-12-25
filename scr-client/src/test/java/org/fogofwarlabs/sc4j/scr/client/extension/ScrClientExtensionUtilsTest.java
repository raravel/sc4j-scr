package org.fogofwarlabs.sc4j.scr.client.extension;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Checks that the client finds a mod's keyed text in the text language it asks for, and no text for a key the mod lacks.
 */
final class ScrClientExtensionUtilsTest {
    @Test
    void find_text_should_give_the_mod_text_of_the_language() {
        String key = TextGivingClientExtension.TEXT_KEY;

        Assertions.assertEquals(TextGivingClientExtension.ENGLISH_TEXT, ScrClientExtensionUtils.findText(key, Locale.US));
        Assertions.assertEquals(TextGivingClientExtension.KOREAN_TEXT, ScrClientExtensionUtils.findText(key, Locale.KOREA));
        Assertions.assertNull(ScrClientExtensionUtils.findText("quit2mnu-1", Locale.US));
    }
}
