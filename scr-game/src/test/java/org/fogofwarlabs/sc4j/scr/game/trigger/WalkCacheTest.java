package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the walk cache reads a walk position as an unsigned int: a position at or past {@code 2^31} is neither held nor stored.
 */
final class WalkCacheTest {
    private static final int REGION_BASE = 0x58A364;
    private static final int REGION_SIZE = 0x100;

    private static final int LINK = REGION_BASE + 0x10;
    private static final int LAYOUT_VERSION = 1;
    private static final int HELD_POSITION = 3;

    private static final int @NotNull [] WRAPPED_POSITIONS = {Integer.MIN_VALUE, -1, Integer.MIN_VALUE + HELD_POSITION};

    private static @NotNull WalkCache createCache() {
        WalkCache cache = new WalkCache();

        cache.validate(LAYOUT_VERSION);

        return cache;
    }

    private static @NotNull ScrRunningTrigger createNode() {
        TriggerDefinition definition = new TriggerDefinition(new TriggerDefinition.Condition[0], new TriggerDefinition.Action[0], new byte[0]);

        return new ScrRunningTrigger(definition, 0, 0, 0);
    }

    @Test
    void holds_should_return_false_when_the_position_wrapped_to_a_negative_int() {
        WalkCache cache = createCache();
        ClassicRegion region = new ClassicStorageRegion(REGION_BASE, REGION_SIZE);

        cache.storeRecord(HELD_POSITION, LINK, region);

        for (int position : WRAPPED_POSITIONS) {
            Assertions.assertFalse(cache.holds(position, LINK), Integer.toUnsignedString(position));
        }
    }

    @Test
    void store_record_should_hold_nothing_when_the_position_wrapped_to_a_negative_int() {
        WalkCache cache = createCache();
        ClassicRegion region = new ClassicStorageRegion(REGION_BASE, REGION_SIZE);

        for (int position : WRAPPED_POSITIONS) {
            cache.storeRecord(position, LINK, region);

            Assertions.assertFalse(cache.holds(position, LINK), Integer.toUnsignedString(position));
        }

        Assertions.assertFalse(cache.holds(HELD_POSITION, LINK));
    }

    @Test
    void store_node_should_return_false_when_the_position_wrapped_to_a_negative_int() {
        WalkCache cache = createCache();
        ClassicRegion region = new ClassicStorageRegion(REGION_BASE, REGION_SIZE);
        ScrRunningTrigger node = createNode();

        for (int position : WRAPPED_POSITIONS) {
            Assertions.assertFalse(cache.storeNode(position, LINK, region, node), Integer.toUnsignedString(position));
            Assertions.assertFalse(cache.holds(position, LINK), Integer.toUnsignedString(position));
        }

        Assertions.assertFalse(cache.holds(HELD_POSITION, LINK));
    }

    @Test
    void positions_below_the_limit_hold_their_records_and_nodes() {
        WalkCache cache = createCache();
        ClassicRegion region = new ClassicStorageRegion(REGION_BASE, REGION_SIZE);
        ScrRunningTrigger node = createNode();

        cache.storeRecord(0, LINK, region);

        Assertions.assertTrue(cache.storeNode(HELD_POSITION, LINK, region, node));

        Assertions.assertTrue(cache.holds(0, LINK));
        Assertions.assertSame(region, cache.getRegion(0));
        Assertions.assertNull(cache.getNode(0));
        Assertions.assertEquals(LINK - REGION_BASE, cache.getLinkOffset(0));

        Assertions.assertTrue(cache.holds(HELD_POSITION, LINK));
        Assertions.assertSame(node, cache.getNode(HELD_POSITION));
        Assertions.assertFalse(cache.holds(HELD_POSITION, LINK + Integer.BYTES));
    }
}
