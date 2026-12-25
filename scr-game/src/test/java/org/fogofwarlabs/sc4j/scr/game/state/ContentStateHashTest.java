package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerProgressColumns;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Tests that the content columns that only the display, the sounds, the scores or EUD read stay out of the shared state hash and are in the full
 * state hash.
 */
final class ContentStateHashTest {
    /**
     * The value the tests write into a column that starts at zero.
     */
    private static final int CHANGED_VALUE = 1;

    private static long computeStateHash(@NotNull GameContent content, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        content.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    private static @NotNull Set<String> getMachineFields(@NotNull ScrDatKind kind) {
        Set<String> fields = new HashSet<>();

        for (String field : kind.getPropertyFields()) {
            if (kind.getProperty(field).getScope() == StateScope.MACHINE) {
                fields.add(field);
            }
        }

        return fields;
    }

    private static @NotNull IntColumn getDatColumn(@NotNull GameContent content, @NotNull ScrDatKind kind, @NotNull String field) {
        return content.getTable(kind.getContentKind()).getColumn((IntProperty) kind.getProperty(field));
    }

    /**
     * Writes the first entry of a column of a new content and checks how both state hashes follow.
     *
     * @param part   the changed column, for the messages
     * @param column selects the column of a content
     * @param shared whether the shared state hash holds the column
     */
    private static void assertColumnScope(@NotNull String part, @NotNull Function<GameContent, IntColumn> column, boolean shared) {
        GameContent content = PlayerProgressTestUtils.createGameContent();
        long sharedHash = computeStateHash(content, StateScope.SHARED);
        long fullHash = computeStateHash(content, StateScope.MACHINE);

        column.apply(content).set(0, CHANGED_VALUE);

        Assertions.assertEquals(shared, sharedHash != computeStateHash(content, StateScope.SHARED), part + " in the shared state hash");
        Assertions.assertNotEquals(fullHash, computeStateHash(content, StateScope.MACHINE), part + " in the full state hash");
    }


    @Test
    void dat_fields_only_the_display_the_sounds_the_scores_or_eud_read_are_machine_columns() {
        Assertions.assertEquals(Set.of(UnitsDat.SUBLABEL, UnitsDat.READY_SOUND, UnitsDat.WHAT_SOUND_START, UnitsDat.WHAT_SOUND_END,
                                       UnitsDat.ANNOYED_SOUND_START, UnitsDat.ANNOYED_SOUND_END, UnitsDat.YES_SOUND_START, UnitsDat.YES_SOUND_END,
                                       UnitsDat.PORTRAIT, UnitsDat.REQUIREMENT_INDEX, UnitsDat.BUILD_SCORE, UnitsDat.DESTROY_SCORE,
                                       UnitsDat.MAP_STRING_INDEX, UnitsDat.BROOD_WAR_FLAG),
                                getMachineFields(ScrDatKind.UNITS));
        Assertions.assertEquals(Set.of(WeaponsDat.LABEL, WeaponsDat.TARGET_ERROR_MESSAGE, WeaponsDat.ICON), getMachineFields(ScrDatKind.WEAPONS));
        Assertions.assertEquals(Set.of(FlingyDat.UNUSED), getMachineFields(ScrDatKind.FLINGY));
        Assertions.assertEquals(Set.of(SpritesDat.HEALTH_BAR_WIDTH, SpritesDat.UNUSED, SpritesDat.SELECTION_CIRCLE,
                                       SpritesDat.SELECTION_CIRCLE_OFFSET),
                                getMachineFields(ScrDatKind.SPRITES));
        Assertions.assertEquals(Set.of(ImagesDat.COLOR_SHIFT), getMachineFields(ScrDatKind.IMAGES));
        Assertions.assertEquals(Set.of(UpgradesDat.REQUIREMENT_INDEX, UpgradesDat.ICON, UpgradesDat.LABEL, UpgradesDat.BROOD_WAR_FLAG),
                                getMachineFields(ScrDatKind.UPGRADES));
        Assertions.assertEquals(Set.of(TechdataDat.RESEARCH_REQUIREMENT_INDEX, TechdataDat.USE_REQUIREMENT_INDEX, TechdataDat.ICON,
                                       TechdataDat.LABEL, TechdataDat.RESEARCHED_FLAG, TechdataDat.BROOD_WAR_FLAG),
                                getMachineFields(ScrDatKind.TECHDATA));
        Assertions.assertEquals(Set.of(OrdersDat.LABEL, OrdersDat.UNUSED1, OrdersDat.UNUSED2, OrdersDat.UNUSED3, OrdersDat.UNUSED4,
                                       OrdersDat.REQUIREMENT_INDEX),
                                getMachineFields(ScrDatKind.ORDERS));
        Assertions.assertEquals(Set.copyOf(ScrDatKind.SOUNDS.getPropertyFields()), getMachineFields(ScrDatKind.SOUNDS));
    }

    @Test
    void shared_state_hash_leaves_out_the_machine_columns_of_the_dat_tables() {
        for (ScrDatKind kind : ScrDatKind.values()) {
            for (String field : getMachineFields(kind)) {
                assertColumnScope(kind + " " + field, content -> getDatColumn(content, kind, field), false);
            }
        }

        assertColumnScope("units.dat flags", content -> getDatColumn(content, ScrDatKind.UNITS, UnitsDat.FLAGS), true);
    }

    @Test
    void shared_state_hash_leaves_out_the_legacy_upgrading_and_researching_bytes() {
        assertColumnScope("legacy upgrading", content -> content.getPlayerTable(UpgradeType.KIND).getColumn(PlayerProgressColumns.LEGACY_UPGRADING),
                          false);
        assertColumnScope("legacy researching", content -> content.getPlayerTable(TechType.KIND).getColumn(PlayerProgressColumns.LEGACY_RESEARCHING),
                          false);
        assertColumnScope("upgrading", content -> content.getPlayerTable(UpgradeType.KIND).getColumn(PlayerProgressColumns.UPGRADING), true);
    }
}
