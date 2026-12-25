package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Checks that the state hash of a trigger definition is the same for every decode of a record, ignores the started bit of the actions and
 * changes with the preceding hash and the other action flags.
 */
final class TriggerDefinitionTest {
    private static final long SEED = 0x7219_2026L;
    private static final int RECORD_COUNT = 6;
    private static final int @NotNull [] PRECEDING_HASHES = {0, 1, -1, 0x1234_5678, Integer.MIN_VALUE, Integer.MAX_VALUE};

    private static byte @NotNull [] createRandomRecord(@NotNull Random random) {
        byte[] record = new byte[TriggerRecordCodec.RECORD_SIZE];

        random.nextBytes(record);

        return record;
    }

    private static @NotNull TriggerDefinition decodeWithFirstActionFlag(byte @NotNull [] record, int flag) {
        byte[] changed = record.clone();

        changed[TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_FLAGS_FIELD] ^= (byte) flag;

        return TriggerRecordCodec.decodeDefinition(changed, 0);
    }

    @Test
    void compute_state_hash_should_match_a_fresh_decode_of_the_same_record() {
        Random random = new Random(SEED);

        for (int round = 0; round < RECORD_COUNT; round++) {
            byte[] record = createRandomRecord(random);
            TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(record, 0);

            for (int preceding : PRECEDING_HASHES) {
                int hash = definition.computeStateHash(preceding);

                Assertions.assertEquals(TriggerRecordCodec.decodeDefinition(record, 0).computeStateHash(preceding), hash);
                Assertions.assertEquals(hash, definition.computeStateHash(preceding));
            }
        }
    }

    @Test
    void compute_state_hash_should_differ_for_different_preceding_hashes() {
        TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(createRandomRecord(new Random(SEED)), 0);
        Set<Integer> hashes = new HashSet<>();

        for (int preceding : PRECEDING_HASHES) {
            hashes.add(definition.computeStateHash(preceding));
        }

        Assertions.assertEquals(PRECEDING_HASHES.length, hashes.size());
    }

    @Test
    void compute_state_hash_should_ignore_the_started_bit_of_the_actions() {
        byte[] record = createRandomRecord(new Random(SEED));
        TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(record, 0);
        TriggerDefinition started = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_STARTED);
        TriggerDefinition disabled = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_DISABLED);

        for (int preceding : PRECEDING_HASHES) {
            Assertions.assertEquals(definition.computeStateHash(preceding), started.computeStateHash(preceding));
            Assertions.assertNotEquals(definition.computeStateHash(preceding), disabled.computeStateHash(preceding));
        }
    }
}
