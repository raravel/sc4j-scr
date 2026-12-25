package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.IntFunction;

/**
 * Checks the identity names of the unit, weapon, upgrade, tech and order tables and that the content id of each of their identities is made
 * from its identity name.
 */
final class ScrContentIdsTest {
    private static void assertIdentityNames(@NotNull List<? extends @NotNull ContentType> types, @NotNull IntFunction<@NotNull String> names) {
        for (int nativeId = 0; nativeId < types.size(); nativeId++) {
            String name = names.apply(nativeId);

            Assertions.assertEquals(types.get(nativeId).getId(), ScrContentIds.of(name), name);
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> names.apply(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> names.apply(types.size()));
    }


    @Test
    void identity_names_keep_the_native_type_names() {
        Assertions.assertEquals("Protoss Citadel of Adun", ScrUnits.getIdentityName(ScrUnitIds.PROTOSS_CITADEL_OF_ADUN));
        Assertions.assertEquals("C 10 Canister Rifle", ScrWeapons.getIdentityName(ScrWeaponIds.C_10_CANISTER_RIFLE));
        Assertions.assertEquals("Zerg Carapace", ScrUpgrades.getIdentityName(ScrUpgradeIds.ZERG_CARAPACE));
        Assertions.assertEquals("EMP Shockwave", ScrTechs.getIdentityName(ScrTechIds.EMP_SHOCKWAVE));
        Assertions.assertEquals("HoldPosition", ScrOrders.getIdentityName(ScrOrderIds.HOLD_POSITION));
    }

    @Test
    void every_identity_has_the_content_id_made_from_its_identity_name() {
        assertIdentityNames(ScrUnits.getTypes(), ScrUnits::getIdentityName);
        assertIdentityNames(ScrWeapons.getTypes(), ScrWeapons::getIdentityName);
        assertIdentityNames(ScrUpgrades.getTypes(), ScrUpgrades::getIdentityName);
        assertIdentityNames(ScrTechs.getTypes(), ScrTechs::getIdentityName);
        assertIdentityNames(ScrOrders.getTypes(), ScrOrders::getIdentityName);
    }
}
