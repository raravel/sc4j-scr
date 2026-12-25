package org.fogofwarlabs.sc4j.scr.data.type.button;

import org.fogofwarlabs.sc4j.scr.content.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Checks the offer lists read from the default button sets: trained, morphed, placed, researched and upgraded types.
 */
final class ButtonSetOffersTest {
    @Test
    void of_should_list_the_trained_units_of_a_production_building() {
        ButtonSetOffers barracks = ButtonSetOffers.of(ScrUnitIds.TERRAN_BARRACKS);

        Assertions.assertTrue(barracks.getTrains().contains(ScrUnits.get(ScrUnitIds.TERRAN_MARINE)));
        Assertions.assertEquals(List.of(), barracks.getBuilds());
        Assertions.assertEquals(List.of(), barracks.getResearches());
    }

    @Test
    void of_should_list_the_structures_of_the_menus_a_worker_opens() {
        ButtonSetOffers scv = ButtonSetOffers.of(ScrUnitIds.TERRAN_SCV);

        Assertions.assertTrue(scv.getBuilds().contains(ScrUnits.get(ScrUnitIds.TERRAN_COMMAND_CENTER)));
        Assertions.assertTrue(scv.getBuilds().contains(ScrUnits.get(ScrUnitIds.TERRAN_SUPPLY_DEPOT)));
        Assertions.assertTrue(scv.getBuilds().contains(ScrUnits.get(ScrUnitIds.TERRAN_BARRACKS)));
        Assertions.assertEquals(List.of(), scv.getTrains());
    }

    @Test
    void of_should_list_add_ons_as_builds_and_morphs_and_hangar_units_as_trains() {
        ButtonSetOffers commandCenter = ButtonSetOffers.of(ScrUnitIds.TERRAN_COMMAND_CENTER);
        ButtonSetOffers larva = ButtonSetOffers.of(ScrUnitIds.ZERG_LARVA);
        ButtonSetOffers carrier = ButtonSetOffers.of(ScrUnitIds.PROTOSS_CARRIER);

        Assertions.assertTrue(commandCenter.getBuilds().contains(ScrUnits.get(ScrUnitIds.TERRAN_COMSAT_STATION)));
        Assertions.assertTrue(larva.getTrains().contains(ScrUnits.get(ScrUnitIds.ZERG_ZERGLING)));
        Assertions.assertEquals(List.of(ScrUnits.get(ScrUnitIds.PROTOSS_INTERCEPTOR)), carrier.getTrains());
    }

    @Test
    void of_should_list_the_researches_and_upgrades_of_a_research_building() {
        ButtonSetOffers academy = ButtonSetOffers.of(ScrUnitIds.TERRAN_ACADEMY);

        Assertions.assertTrue(academy.getResearches().contains(ScrTechs.get(ScrTechIds.STIM_PACKS)));
        Assertions.assertTrue(academy.getUpgrades().contains(ScrUpgrades.get(ScrUpgradeIds.U_238_SHELLS)));
    }
}
