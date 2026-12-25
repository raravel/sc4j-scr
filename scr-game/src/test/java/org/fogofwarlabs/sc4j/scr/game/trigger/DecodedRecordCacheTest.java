package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicDynamicRegionsUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

/**
 * Checks that the decode of a record in the string section follows the changed fields of its bytes, compared in place with the section.
 */
final class DecodedRecordCacheTest {
    private static final int STRINGS_SIZE = 0x2000;
    /**
     * An unaligned record offset, so the record's fields cross the change blocks of the section.
     */
    private static final int RECORD_OFFSET = 0x123;

    private static final int FIRST_AMOUNT = 7;
    private static final int SECOND_AMOUNT = 9;
    private static final int CHANGED_AMOUNT = 11;
    private static final int CHANGED_CURSOR = 1;

    private static final int ROUND_COUNT = 200;
    private static final int MAXIMUM_WRITES = 4;
    private static final int VALUE_COUNT = 4;
    private static final int RANDOM_SEED = 0x2400;

    /**
     * The offset of the secondary operand of the second action.
     */
    private static final int SECOND_AMOUNT_OFFSET = RECORD_OFFSET + TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_SIZE +
                                                    TriggerRecordCodec.ACTION_SECONDARY_FIELD;

    /**
     * The string section holding one record and its region.
     */
    private static final class Fixture {
        private final @NotNull MapStringSection strings;
        private final @NotNull ClassicRegion region;

        Fixture() {
            byte[] bytes = new byte[STRINGS_SIZE];
            ByteBuffer record = TriggerRecordScenario.createRecordAt(bytes, RECORD_OFFSET);

            writeSetDeaths(record, 0, FIRST_AMOUNT);
            writeSetDeaths(record, 1, SECOND_AMOUNT);
            record.putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_PRESERVE);
            record.put(TriggerRecordCodec.OWNERS_OFFSET, (byte) 1);

            this.strings = new MapStringSection(bytes, false);
            this.region  = findStringRegion(this.strings);

            Assertions.assertNotNull(this.region.getPlainBytes());
        }

        byte @NotNull [] readRecord() {
            byte[] bytes = new byte[TriggerRecordCodec.RECORD_SIZE];

            this.strings.read(RECORD_OFFSET, bytes, 0, bytes.length);

            return bytes;
        }
    }

    /**
     * Writes a Set Deaths action of a record.
     *
     * @param record the record view
     * @param index  the action index
     * @param amount the secondary operand
     */
    private static void writeSetDeaths(@NotNull ByteBuffer record, int index, int amount) {
        int base = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.put(base + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_DEATHS);
        record.put(base + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);
        record.putInt(base + TriggerRecordCodec.ACTION_PLAYER_FIELD, index);
        record.putInt(base + TriggerRecordCodec.ACTION_SECONDARY_FIELD, amount);
    }

    /**
     * Finds the string section region of the regions the section gives.
     *
     * @param strings the string section
     * @return the string section region
     */
    private static @NotNull ClassicRegion findStringRegion(@NotNull MapStringSection strings) {
        return ClassicDynamicRegionsUtils.create(strings).stream().filter(ClassicDynamicRegionsUtils::isStringSection).findFirst().orElseThrow();
    }


    @Test
    void find_current_should_decode_action_changed_inside_window() {
        Fixture fixture = new Fixture();
        DecodedRecordCache cache = new DecodedRecordCache();
        DecodedRecordCache.DecodedRecord decoded = cache.findCurrent(fixture.region, RECORD_OFFSET);
        TriggerDefinition definition = decoded.getDefinition();

        fixture.region.writeDword(SECOND_AMOUNT_OFFSET, CHANGED_AMOUNT);

        Assertions.assertSame(decoded, cache.findCurrent(fixture.region, RECORD_OFFSET));

        TriggerDefinition changed = decoded.getDefinition();

        Assertions.assertNotSame(definition, changed);
        Assertions.assertSame(definition.getAction(0), changed.getAction(0));
        Assertions.assertEquals(FIRST_AMOUNT, changed.getAction(0).getSecondaryOperand());
        Assertions.assertEquals(CHANGED_AMOUNT, changed.getAction(1).getSecondaryOperand());
        Assertions.assertArrayEquals(fixture.readRecord(), decoded.bytes);
    }

    @Test
    void find_current_should_keep_definition_when_stamped_window_is_equal() {
        Fixture fixture = new Fixture();
        DecodedRecordCache cache = new DecodedRecordCache();
        DecodedRecordCache.DecodedRecord decoded = cache.findCurrent(fixture.region, RECORD_OFFSET);
        TriggerDefinition definition = decoded.getDefinition();
        byte[] image = decoded.bytes.clone();
        long changeCount = fixture.strings.getChangeCount();

        // Change the second action's amount and put it back: the window is stamped, its bytes are equal.
        fixture.region.writeDword(SECOND_AMOUNT_OFFSET, CHANGED_AMOUNT);
        fixture.region.writeDword(SECOND_AMOUNT_OFFSET, SECOND_AMOUNT);

        Assertions.assertTrue(fixture.strings.findChangeSince(RECORD_OFFSET, TriggerRecordCodec.RECORD_SIZE, changeCount) >= 0);
        Assertions.assertSame(decoded, cache.findCurrent(fixture.region, RECORD_OFFSET));
        Assertions.assertSame(definition, decoded.getDefinition());
        Assertions.assertArrayEquals(image, decoded.bytes);
        Assertions.assertEquals(TriggerFlags.EXECUTION_PRESERVE, decoded.executionFlags);
    }

    @Test
    void find_current_should_take_execution_state_from_changed_window() {
        Fixture fixture = new Fixture();
        DecodedRecordCache cache = new DecodedRecordCache();
        DecodedRecordCache.DecodedRecord decoded = cache.findCurrent(fixture.region, RECORD_OFFSET);
        TriggerDefinition definition = decoded.getDefinition();
        int flags = TriggerFlags.EXECUTION_PRESERVE | TriggerFlags.EXECUTION_ACTIONS_RUNNING;

        fixture.region.writeDword(RECORD_OFFSET + TriggerRecordCodec.FLAGS_OFFSET, flags);
        fixture.region.writeByte(RECORD_OFFSET + TriggerRecordCodec.ACTION_INDEX_OFFSET, CHANGED_CURSOR);

        Assertions.assertSame(decoded, cache.findCurrent(fixture.region, RECORD_OFFSET));
        Assertions.assertSame(definition, decoded.getDefinition());
        Assertions.assertEquals(flags, decoded.executionFlags);
        Assertions.assertEquals(CHANGED_CURSOR, decoded.currentActionIndex);
        Assertions.assertArrayEquals(fixture.readRecord(), decoded.bytes);
    }

    @Test
    void find_current_should_match_fresh_decode_after_random_writes() {
        Fixture fixture = new Fixture();
        DecodedRecordCache cache = new DecodedRecordCache();
        Random random = new Random(RANDOM_SEED);

        for (int round = 0; round < ROUND_COUNT; round++) {
            for (int write = random.nextInt(MAXIMUM_WRITES); write >= 0; write--) {
                fixture.region.writeByte(RECORD_OFFSET + random.nextInt(TriggerRecordCodec.RECORD_SIZE), random.nextInt(VALUE_COUNT));
            }

            DecodedRecordCache.DecodedRecord decoded = cache.findCurrent(fixture.region, RECORD_OFFSET);
            byte[] bytes = fixture.readRecord();
            TriggerDefinition fresh = TriggerRecordCodec.decodeDefinition(bytes, 0);

            Assertions.assertArrayEquals(bytes, decoded.bytes, "round " + round);
            Assertions.assertEquals(fresh.computeStateHash(0), decoded.getDefinition().computeStateHash(0), "round " + round);
            Assertions.assertEquals(ScrRunningTrigger.collectStartedActions(fresh), decoded.startedActions, "round " + round);
        }

        Assertions.assertFalse(Arrays.equals(new Fixture().readRecord(), fixture.readRecord()));
    }
}
