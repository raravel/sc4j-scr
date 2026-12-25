package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.frame.UnitPhase;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitMovement;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayFrameRunner;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.visibility.MapVisibility;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Creates frame runners for tests that run outside a loaded game: a one-tile world without game data, empty terrain and the frame contexts of
 * a new game.
 */
public final class FrameRunnerTestUtils {
    /**
     * The seed of the fixture world. The constants below size its one-tile map, its three CV5 records and one VF4 record of terrain and the
     * runner's controls.
     */
    private static final int FIXTURE_SEED = 123;
    private static final int TERRAIN_GROUPS_SIZE = 3 * TerrainTileset.CV5_RECORD_SIZE;
    private static final int TERRAIN_MINIATURE_FLAGS_SIZE = 32;
    private static final int MAP_VISIBILITY_CONTROL_COUNT = 5;
    private static final int FRAME_RUNNER_INSTRUCTION_LIMIT = 4096;

    /**
     * Creates a {@link ReplayFrameRunner} instance over a new one-tile world whose lobby speed is Fastest and that requests no speed.
     *
     * @param timing the world's speed configuration
     * @return the created {@link ReplayFrameRunner} instance
     * @throws IOException if the terrain fixture cannot be parsed
     */
    public static @NotNull ReplayFrameRunner createFastestFrameRunner(@NotNull GameSpeed timing) throws IOException {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1], new int[1]), FIXTURE_SEED);
        UnitPhase.Context units = new UnitPhase.Context(UnitPhase.INITIAL_PRIMARY_REDISTRIBUTION_TIMER,
                                                        UnitPhase.INITIAL_SECONDARY_REDISTRIBUTION_TIMER);
        TerrainTileset terrain = TerrainTileset.parse(new byte[TERRAIN_GROUPS_SIZE], new byte[TERRAIN_MINIATURE_FLAGS_SIZE]);
        GameFrame frame = new GameFrame(units, new UnitMovement.Context(0, 0), new ProjectilePhase.Context(),
                                        game.getSpriteSystem(), new MapVisibility(terrain, new int[MAP_VISIBILITY_CONTROL_COUNT]));
        int[] viewport = {0, 0, RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT};

        return new ReplayFrameRunner(game, frame, new ScrTriggerContext(), timing,
                                     GameSpeed.FASTEST, false,
                                     viewport,
                                     FRAME_RUNNER_INSTRUCTION_LIMIT, 1, 0, 0);
    }

    private FrameRunnerTestUtils() {
    }
}
