package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

/**
 * Checks that a presentation effect key compares its kind, operands, text and occurrence.
 */
final class EffectKeyTest {
    private static final int FIRST_OPERAND = 7;
    private static final int SECOND_OPERAND = -1;

    private static final byte @NotNull [] SOUND_PATH = "sound\\first.wav".getBytes(StandardCharsets.US_ASCII);
    private static final byte @NotNull [] OTHER_SOUND_PATH = "sound\\second.wav".getBytes(StandardCharsets.US_ASCII);

    @Test
    void equal_content_makes_equal_keys() {
        EffectKey first = EffectKey.of(EffectKey.Kind.MINIMAP_PING, FIRST_OPERAND, SECOND_OPERAND);
        EffectKey second = EffectKey.of(EffectKey.Kind.MINIMAP_PING, FIRST_OPERAND, SECOND_OPERAND);
        EffectKey sound = new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{FIRST_OPERAND}, SOUND_PATH, 0);
        EffectKey sameSound = new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{FIRST_OPERAND}, SOUND_PATH.clone(), 0);

        Assertions.assertEquals(first, second);
        Assertions.assertEquals(first.hashCode(), second.hashCode());
        Assertions.assertEquals(sound, sameSound);
        Assertions.assertEquals(sound.hashCode(), sameSound.hashCode());
        Assertions.assertNotEquals(first, EffectKey.of(EffectKey.Kind.ATTACK_ALERT, FIRST_OPERAND, SECOND_OPERAND), "another kind");
        Assertions.assertNotEquals(first, EffectKey.of(EffectKey.Kind.MINIMAP_PING, SECOND_OPERAND, FIRST_OPERAND), "other operands");
    }

    @Test
    void occurrence_tells_equal_events_apart() {
        EffectKey first = EffectKey.of(EffectKey.Kind.NOTIFICATION, FIRST_OPERAND);
        EffectKey second = first.withOccurrence(1);

        Assertions.assertEquals(0, first.getOccurrence());
        Assertions.assertEquals(1, second.getOccurrence());
        Assertions.assertNotEquals(first, second);
        Assertions.assertEquals(second, EffectKey.of(EffectKey.Kind.NOTIFICATION, FIRST_OPERAND).withOccurrence(1));
        Assertions.assertEquals(first, second.withOccurrence(0));
    }

    @Test
    void other_text_makes_another_key() {
        EffectKey sound = new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{FIRST_OPERAND}, SOUND_PATH, 0);
        EffectKey otherSound = new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{FIRST_OPERAND}, OTHER_SOUND_PATH, 0);
        EffectKey noSound = new EffectKey(EffectKey.Kind.TRIGGER_SOUND, new int[]{FIRST_OPERAND}, null, 0);

        Assertions.assertNotEquals(sound, otherSound);
        Assertions.assertNotEquals(sound, noSound);
        Assertions.assertArrayEquals(SOUND_PATH, sound.getText());
        Assertions.assertEquals(0, noSound.getText().length);
    }
}
