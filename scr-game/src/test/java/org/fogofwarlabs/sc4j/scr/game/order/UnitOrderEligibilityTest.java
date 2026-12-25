package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.combat.CombatGameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.production.ProductionScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that {@link UnitOrderEligibility} lets a unit receive and target itself with the orders that the order table allows for its state, and
 * take a construction order for the building types its requirements allow.
 */
@RequiresInstallation
final class UnitOrderEligibilityTest {
    private static final int SCV_X = 200;
    private static final int SCV_Y = 200;

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            gameData.close();
        }
    }


    private static @NotNull Game createDuelGame(int firstUnitType, int secondUnitType) {
        Assertions.assertNotNull(gameData);

        return CombatGameScenario.createDuelGame(gameData, firstUnitType, secondUnitType);
    }


    @Test
    void order_eligibility_follows_order_table() {
        Game game = createDuelGame(ScrUnitIds.PROTOSS_PROBE, ScrUnitIds.PROTOSS_PROBE);
        UnitPool unitPool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(unitPool);

        Unit unit = unitPool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);

        Assertions.assertTrue(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.ATTACK_UNIT, 0));
        Assertions.assertTrue(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.PLACE_PROTOSS_BUILDING, 0));
        Assertions.assertFalse(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.PLACE_BUILDING, 0));
        Assertions.assertFalse(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.RALLY_POINT_UNIT, 0));

        unit.setStatus(unit.getStatus() | UnitStatusFlags.GROUNDED_BUILDING);

        Assertions.assertFalse(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.ATTACK_UNIT, 0));
        Assertions.assertFalse(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.ATTACK_DEFAULT, 0));
        Assertions.assertTrue(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.RALLY_POINT_UNIT, 0));
        Assertions.assertTrue(game.getUnitOrderEligibility().canTargetSelf(unit, ScrOrderIds.RALLY_POINT_TILE));

        unit.setStatus(unit.getStatus() & ~UnitStatusFlags.GROUNDED_BUILDING | UnitStatusFlags.HALLUCINATION);

        Assertions.assertFalse(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.PLACE_PROTOSS_BUILDING, 0));
        Assertions.assertTrue(game.getUnitOrderEligibility().canReceiveOrder(unit, ScrOrderIds.ATTACK_UNIT, 0));
    }

    @Test
    void can_place_should_follow_the_construction_order_and_the_requirements() {
        Game game = ProductionScenario.createConstructionGame(gameData);
        UnitOrderEligibility eligibility = game.getUnitOrderEligibility();
        int player = ProductionScenario.PLAYER;
        Unit scv = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_SCV, SCV_X, SCV_Y, player);

        Assertions.assertTrue(eligibility.canPlace(scv, ScrOrderIds.PLACE_BUILDING, ScrUnitIds.TERRAN_SUPPLY_DEPOT, player));
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.PLACE_BUILDING, ScrUnitIds.TERRAN_SUPPLY_DEPOT, ProductionScenario.ENEMY_PLAYER),
                               "another player cannot place with the SCV");
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.PLACE_PROTOSS_BUILDING, ScrUnitIds.TERRAN_SUPPLY_DEPOT, player),
                               "an SCV does not take the Probe's construction order");
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.PLACE_BUILDING, ScrUnitIds.TERRAN_BARRACKS, player),
                               "a Barracks needs a Command Center");

        UnitAccounting accounting = game.getPlayerTable().getUnitAccounting();

        Assertions.assertNotNull(accounting);

        ProductionScenario.registerCompletedPrerequisite(gameData, accounting, ScrUnitIds.TERRAN_COMMAND_CENTER);

        Assertions.assertTrue(eligibility.canPlace(scv, ScrOrderIds.PLACE_BUILDING, ScrUnitIds.TERRAN_BARRACKS, player));
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.BUILD_NYDUS_EXIT, ScrUnitIds.ZERG_NYDUS_CANAL, player),
                               "a Nydus exit needs a Nydus Canal of the placed type");
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.BUILDING_LAND, ScrUnitIds.TERRAN_SCV, player),
                               "an SCV does not land");
        Assertions.assertFalse(eligibility.canPlace(scv, ScrOrderIds.MOVE, ScrUnitIds.TERRAN_SUPPLY_DEPOT, player),
                               "an order outside the construction orders fails");
    }
}
