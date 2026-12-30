package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

final class ColorWaitTest {
    @Test
    void packedColorsFiltersAndRecoveryWritesStayLocal() {
        ScrTriggerContext context = new ScrTriggerContext(true);
        ColorWait colors = context.getColorWait();
        int[] addresses = {0xDB8754, 0xDB8838, 0xDB8BC8, 0xDB9A0C, 0xDBD2F8, 0xDBD318,
                0xD8FF44, 0xD167F8, 0xD9648C, 0xD2FD20, 0xD90B40, 0xD197EC,
                ColorWait.WIRE, ColorWait.TINT, ColorWait.CIRCLE, ColorWait.MISC, ColorWait.TEXT};
        for (int address : addresses) {
            context.beginWait((address - 0xDB8714) / 4, 0x11223344);
            Assertions.assertEquals(0x22, colors.component(address + 2, 0));
        }
        for (int address : new int[] {ColorWait.DRAG, ColorWait.SHADOW, ColorWait.SCREEN}) {
            context.beginWait((address - 0xDB8714) / 4, Float.floatToIntBits(0.5f));
            Assertions.assertEquals(0x80223344, colors.filter(address, 0x11223344));
        }
        context.beginWait((ColorWait.PALETTE - 0xDB8714) / 4, 0x00332211);
        Assertions.assertEquals(0x112233FF, colors.rgba(0, 0));
        Assertions.assertEquals(0x12345678, colors.rgba(1, 0x12345678));
        Assertions.assertTrue(new ScrTriggerContext().getColorWait().isEmpty());
    }

    @Test
    void paletteWaitDoesNotSuspendTheTriggerPlayer() {
        ScrTriggerContext context = new ScrTriggerContext(true);
        int player = (0xBA9068 - 0xDB8714) / 4 + 8;

        Assertions.assertThrows(UnsupportedOperationException.class, () -> new ScrTriggerContext(false).beginWait(player, 1));
        context.beginWait(player, 0x00FF00FF);
        Assertions.assertEquals(0x00FF00FF, context.getWaitTimer(player));
        Assertions.assertFalse(context.isWaiting(player));
        Assertions.assertFalse(context.isWaiting(0));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> context.beginWait(player - 9, 1));
    }
}
