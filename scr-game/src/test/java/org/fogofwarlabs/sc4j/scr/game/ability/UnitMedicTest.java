package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.SelectionRequest;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPickupScenario;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTechnology;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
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
 * Verifies Medic target eligibility and healing orders.
 */
@RequiresInstallation
final class UnitMedicTest {
    private static final int INSTRUCTION_LIMIT = 10000;
    private static final int FIXED_POINT_FRACTION_BITS = 8;

    private static final int MEDIC_INDEX = 1;
    private static final int PATIENT_INDEX = 2;
    private static final int MEDIC_POSITION_X = 200;
    private static final int PATIENT_POSITION_X = 220;
    private static final int UNIT_POSITION_Y = 200;
    /**
     * The distance in pixels of the Heal Move destination east of the Medic.
     */
    private static final int HEAL_MOVE_DISTANCE = 64;

    /**
     * The team size of the selection outside a team game.
     */
    private static final int NO_TEAM_SIZE = 0;
    private static final int HANDLE_WIDTH_BYTES = 2;

    private static final int DAMAGE = 10;
    private static final int MEDIC_ENERGY = 50;
    private static final int MEDIC_HEAL_ORDER = 176;
    private static final int HEAL_STATE_HEALING = 1;
    private static final int MAXIMUM_HEAL_AMOUNT = 200;
    private static final int HIT_POINTS_PER_ENERGY = 2;
    private static final int HEALING_STATE_HEALED = 1;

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

    private static @NotNull Game createState(int patientType) {
        Game game = TwoUnitGameScenario.createGame(gameData);
        int medicType = ScrUnitIds.TERRAN_MEDIC;

        TwoUnitGameScenario.initializeUnit(game, MEDIC_INDEX, medicType, MEDIC_POSITION_X, UNIT_POSITION_Y, ScrOrderIds.MEDIC_IDLE);
        TwoUnitGameScenario.initializeUnit(game, PATIENT_INDEX, patientType, PATIENT_POSITION_X, UNIT_POSITION_Y, ScrOrderIds.MEDIC_IDLE);

        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        UnitSelection selection = new UnitSelection(pool, false, NO_TEAM_SIZE, PlayerTable.PLAYABLE_PLAYER_SLOTS);

        game.setSelection(selection);
        selection.execute(game,
                          new SelectionRequest(SelectionRequest.Operation.REPLACE,
                                               HANDLE_WIDTH_BYTES,
                                               new long[]{Integer.toUnsignedLong(pool.getHandle(MEDIC_INDEX))}),
                          TwoUnitGameScenario.PLAYER);

        return game;
    }

    /**
     * Creates a completed computer Medic at {@link ComputerPickupScenario#UNIT_X}, {@link ComputerPickupScenario#UNIT_Y} whose owner has Healing.
     *
     * @param game the running game
     * @return the created Medic
     */
    private static @NotNull Unit createHealingMedic(@NotNull Game game) {
        PlayerTechnology technology = game.getPlayerTable().getPlayerTechnology();

        Assertions.assertNotNull(technology);

        technology.setResearched(RunningGameScenario.COMPUTER, ScrTechIds.HEALING, true);

        return RunningGameScenario.createUnit(game,
                                              ScrUnitIds.TERRAN_MEDIC,
                                              ComputerPickupScenario.UNIT_X, ComputerPickupScenario.UNIT_Y,
                                              RunningGameScenario.COMPUTER);
    }


    @Test
    void can_heal_should_accept_only_damaged_real_target_other_than_medic() {
        Game game = createState(ScrUnitIds.TERRAN_MARINE);
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        Unit medic = pool.getUnit(MEDIC_INDEX);
        Unit marine = pool.getUnit(PATIENT_INDEX);

        Assertions.assertFalse(game.getUnitMedic().canHeal(medic, marine));

        marine.setHitPoints(marine.getHitPoints() - (DAMAGE << FIXED_POINT_FRACTION_BITS));

        Assertions.assertTrue(game.getUnitMedic().canHeal(medic, marine));
        Assertions.assertFalse(game.getUnitMedic().canHeal(medic, medic));
        Assertions.assertFalse(game.getUnitMedic().canHeal(medic, null));

        marine.setStatus(marine.getStatus() | UnitStatusFlags.HALLUCINATION);

        Assertions.assertFalse(game.getUnitMedic().canHeal(medic, marine));
    }

    @Test
    void idle_medic_heals_nearby_damaged_unit_at_half_energy_per_hit_point() {
        Game game = createState(ScrUnitIds.TERRAN_MARINE);
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        Unit medic = pool.getUnit(MEDIC_INDEX);
        Unit marine = pool.getUnit(PATIENT_INDEX);

        Assertions.assertNotNull(gameData);

        int maximum = gameData.getUnits().get("Hit Points", ScrUnitIds.TERRAN_MARINE);

        marine.setHitPoints(maximum - (DAMAGE << FIXED_POINT_FRACTION_BITS));
        medic.setEnergy(MEDIC_ENERGY << FIXED_POINT_FRACTION_BITS);

        int randomCount = game.getRandom().getTotalRandomCounts();

        game.getUnitMedic().updateIdle(medic, INSTRUCTION_LIMIT);

        Assertions.assertEquals(MEDIC_HEAL_ORDER, medic.getPrimaryOrder());
        Assertions.assertSame(marine, medic.getOrderTargetUnit());

        medic.setPrimaryOrderState(HEAL_STATE_HEALING);

        game.getUnitMedic().updateHeal(medic, INSTRUCTION_LIMIT);

        int healed = Math.min(DAMAGE << FIXED_POINT_FRACTION_BITS, MAXIMUM_HEAL_AMOUNT);

        Assertions.assertEquals(maximum - (DAMAGE << FIXED_POINT_FRACTION_BITS) + healed, marine.getHitPoints());
        Assertions.assertEquals((MEDIC_ENERGY << FIXED_POINT_FRACTION_BITS) - healed / HIT_POINTS_PER_ENERGY, medic.getEnergy());
        Assertions.assertEquals(HEALING_STATE_HEALED, marine.getHealingState());
        Assertions.assertEquals(randomCount, game.getRandom().getTotalRandomCounts());
    }

    @Test
    void heal_move_should_give_the_heal_target_to_the_pickup_wait_that_its_move_starts() throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.start(gameData);

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = runtime.getGame();
            Unit medic = createHealingMedic(game);
            Unit patient = RunningGameScenario.createUnit(game,
                                                          ScrUnitIds.TERRAN_MARINE,
                                                          ComputerPickupScenario.DISTANT_X, ComputerPickupScenario.UNIT_Y,
                                                          RunningGameScenario.COMPUTER);
            Unit transport = ComputerPickupScenario.prepareUnsafeRoute(game, medic, ScrUnitIds.TERRAN_DROPSHIP);
            Sprite medicSprite = medic.requireSprite();
            int destinationX = medicSprite.getX() + HEAL_MOVE_DISTANCE;
            int destinationY = medicSprite.getY();

            patient.setHitPoints(patient.getHitPoints() - (DAMAGE << FIXED_POINT_FRACTION_BITS));
            medic.setPrimaryOrder(ScrOrderIds.HEAL_MOVE);
            medic.setOrderTargetX(destinationX);
            medic.setOrderTargetY(destinationY);
            medic.setMovementDestinationX(destinationX);
            medic.setMovementDestinationY(destinationY);
            medic.setOrderTimer(0);

            game.getUnitMedic().updateHealMove(medic, RunningGameScenario.INSTRUCTION_LIMIT);

            OrderPool.Order heal = medic.getFirstOrder();

            Assertions.assertEquals(ScrOrderIds.PICKUP4, medic.getPrimaryOrder(), "The move to the heal target starts a pickup.");
            Assertions.assertSame(patient, medic.getOrderTargetUnit(), "The pickup wait takes the heal target as its order target.");
            Assertions.assertNotNull(heal);
            Assertions.assertEquals(MEDIC_HEAL_ORDER, heal.getOrderId());
            Assertions.assertNull(heal.getTargetUnit(), "The heal order keeps the previous order target.");
            Assertions.assertEquals(destinationX, heal.getTargetX());
            Assertions.assertEquals(destinationY, heal.getTargetY());

            game.getComputerCombat().updatePickupWait(medic, RunningGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertNull(medic.getOrderTargetUnit(), "The wait forgets an order target that is no transport.");
            Assertions.assertNotEquals(ScrOrderIds.PICKUP_TRANSPORT, transport.getPrimaryOrder());

            game.getComputerCombat().updatePickupWait(medic, RunningGameScenario.INSTRUCTION_LIMIT);

            Assertions.assertSame(transport, medic.getOrderTargetUnit(), "The next wait update finds the Dropship.");
            Assertions.assertEquals(ScrOrderIds.PICKUP_TRANSPORT, transport.getPrimaryOrder());
            Assertions.assertSame(medic, transport.getOrderTargetUnit());
        });
    }

    @Test
    void heal_move_should_wait_for_the_pickup_that_its_destination_starts() throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.start(gameData);

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = runtime.getGame();
            Unit medic = createHealingMedic(game);
            Sprite medicSprite = medic.requireSprite();

            ComputerPickupScenario.prepareUnsafeRoute(game, medic, ScrUnitIds.TERRAN_DROPSHIP);
            medic.setPrimaryOrder(ScrOrderIds.HEAL_MOVE);
            medic.setOrderTargetX(ComputerPickupScenario.DISTANT_X);
            medic.setOrderTargetY(ComputerPickupScenario.UNIT_Y);
            medic.setMovementDestinationX(medicSprite.getX());
            medic.setMovementDestinationY(medicSprite.getY());
            medic.setMovementDestinationCountdown(0);
            medic.setOrderTimer(0);

            game.getUnitMedic().updateHealMove(medic, RunningGameScenario.INSTRUCTION_LIMIT);

            OrderPool.Order move = medic.getFirstOrder();

            Assertions.assertEquals(ScrOrderIds.PICKUP4, medic.getPrimaryOrder(), "The pickup wait that the destination starts stays the order.");
            Assertions.assertEquals(ComputerPickupScenario.DISTANT_X, medic.getOrderTargetX());
            Assertions.assertNotNull(move);
            Assertions.assertEquals(ScrOrderIds.HEAL_MOVE, move.getOrderId(), "The Heal Move waits behind the pickup.");
            Assertions.assertEquals(ComputerPickupScenario.DISTANT_X, move.getTargetX());
        });
    }
}
