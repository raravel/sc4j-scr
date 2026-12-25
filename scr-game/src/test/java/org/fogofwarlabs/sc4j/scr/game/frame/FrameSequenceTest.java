package org.fogofwarlabs.sc4j.scr.game.frame;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPlayerPhase;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepRecession;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitMovement;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.visibility.MapVisibility;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the frame sequence of an SC:R game: the world steps run as engine tick phases between the world brackets, and a world step that throws
 * ends the frame phase of the execution scope without advancing the phase index.
 */
final class FrameSequenceTest {
    /**
     * The tile groups of the empty fixture tileset.
     */
    private static final int TERRAIN_GROUP_COUNT = 3;
    /**
     * The bytes of one fixture megatile: its minitile words.
     */
    private static final int TERRAIN_MEGATILE_BYTES = TerrainTileset.MINI_TILES_PER_ROW * TerrainTileset.MINI_TILES_PER_ROW * Short.BYTES;
    /**
     * The controls of the map visibility: the shared mode, the cheats, the display, the graphics refresh and the display refresh.
     */
    private static final int VISIBILITY_CONTROL_COUNT = 5;

    /**
     * The values of a frame viewport: horizontal and vertical tile, width and height in pixels.
     */
    private static final int VIEWPORT_VALUE_COUNT = 4;
    private static final int INSTRUCTION_LIMIT = 4096;

    private static final int SPRITE_EFFECT_CAPACITY = 1;
    private static final int SCHEDULER_COUNTER_COUNT = 8;
    private static final int REGION_COUNT = 1;

    /**
     * The receding tiles of the first neighbor list of a creep recession without records, which cannot remove them.
     */
    private static final int RECEDING_TILE_COUNT = 1;
    /**
     * The recession countdown after a recession update with no free records starts a new period.
     */
    private static final int RESTARTED_COUNTDOWN = 1;
    /**
     * The frame phase of an execution scope outside a frame phase.
     */
    private static final int NO_FRAME_PHASE = -1;

    @Test
    void world_step_that_throws_ends_the_frame_phase_without_advancing_the_phase_index() throws IOException {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);
        int[] recedingCounts = new int[CreepRecession.LIST_COUNT];

        recedingCounts[0] = RECEDING_TILE_COUNT;

        // A recession that counts a receding tile without records cannot remove it, so the creep step throws after the world began.
        CreepRecession recession = new CreepRecession(0, 0, recedingCounts);

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYER_SLOTS; playerIndex++) {
            game.getPlayerTable().setPlayer(playerIndex, new Player(playerIndex, playerIndex, PlayerTypes.HUMAN, 0, playerIndex));
        }

        game.initializeExecutionScope();
        game.requireExecutionScope().finishInitialization();
        game.requestBuildingPowerRefresh();
        game.setCreepRecession(recession);
        game.setComputerPlayerPhase(new ComputerPlayerPhase(game, REGION_COUNT, new int[SCHEDULER_COUNTER_COUNT],
                                                            new int[PlayerTable.PLAYABLE_PLAYER_SLOTS]));
        game.getSpriteSystem().initializeSecondarySpriteEffectPool(SPRITE_EFFECT_CAPACITY);

        UnitPhase.Context units = new UnitPhase.Context(UnitPhase.INITIAL_PRIMARY_REDISTRIBUTION_TIMER,
                                                        UnitPhase.INITIAL_SECONDARY_REDISTRIBUTION_TIMER);
        GameFrame frame = new GameFrame(units,
                                        new UnitMovement.Context(0, 0),
                                        new ProjectilePhase.Context(),
                                        game.getSpriteSystem(),
                                        new MapVisibility(TerrainTileset.parse(new byte[TERRAIN_GROUP_COUNT * TerrainTileset.CV5_RECORD_SIZE],
                                                                               new byte[TERRAIN_MEGATILE_BYTES]),
                                                          new int[VISIBILITY_CONTROL_COUNT]));

        game.setFrame(frame);
        frame.prepare(0, new int[VIEWPORT_VALUE_COUNT], INSTRUCTION_LIMIT);

        Simulation simulation = new Simulation(game.getEngineGame());

        Assertions.assertThrows(UnsupportedOperationException.class, simulation::setupTick);
        Assertions.assertEquals(RESTARTED_COUNTDOWN, recession.getCountdown());
        Assertions.assertEquals(NO_FRAME_PHASE, game.requireExecutionScope().getFramePhase());
        Assertions.assertEquals(0, frame.getPhaseIndex());
    }
}
