package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFont;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

final class DisplayColorsTest {
    @Test
    void frameOverridesOnlyPatchedCodes() {
        int original = InterfaceFont.getCodeColor(0x19);
        DisplayColors.bind((address, fallback) -> switch (address) {
            case 0xDCB691 -> 8;
            case 0xDCB6A9 -> 9;
            case 0xDCB742 -> 12;
            default -> fallback;
        }, index -> index << 8 | 255, (address, fallback) -> fallback);
        try {
            Assertions.assertEquals(0x08FF, InterfaceFont.getCodeColor(0x19));
            Assertions.assertEquals(0x09FF, InterfaceFont.getCodeColor(0x1D));
            Assertions.assertEquals(0xFFFFFFFF, InterfaceFont.getCodeColor(4));
            Assertions.assertEquals(0x0CFF, DisplayColors.misc(0x12, 0));
        } finally {
            DisplayColors.clear();
        }
        Assertions.assertEquals(original, InterfaceFont.getCodeColor(0x19));
    }
}
