package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Prepares a computer unit of the running game ({@link RunningGameScenario}) whose move out of its region starts a transport pickup: no route out
 * of the region is safe, the unit has a guard record, and an own transport waits out of loading range.
 */
public final class ComputerPickupScenario {
    /**
     * A position of the computer unit on the map of the running game.
     */
    public static final int UNIT_X = 3560;
    public static final int UNIT_Y = 2160;
    /**
     * The distance in tiles of a destination east of {@link #UNIT_X}, beyond the regions next to the unit.
     */
    private static final int DISTANT_TILES = 14;
    /**
     * The horizontal position of the destination beyond the regions next to the unit.
     */
    public static final int DISTANT_X = UNIT_X + DISTANT_TILES * TerrainTileset.TILE_SIZE;
    /**
     * The distance in tiles of the transport west of the unit, out of its loading range.
     */
    private static final int TRANSPORT_DISTANCE_TILES = 4;

    /**
     * Makes every route out of the region of a computer unit unsafe, with a human Marine at the unit as the ground target of every region next to
     * it, gives the unit a guard record and creates an own transport west of the unit, out of its loading range.
     *
     * @param game          the running game
     * @param unit          the computer unit
     * @param transportType the transport type
     * @return the created transport
     */
    public static @NotNull Unit prepareUnsafeRoute(@NotNull Game game, @NotNull Unit unit, int transportType) {
        Sprite sprite = unit.requireSprite();
        Unit threat = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, sprite.getX(), sprite.getY(), RunningGameScenario.HUMAN);
        Unit transport = RunningGameScenario.createUnit(game,
                                                        transportType,
                                                        sprite.getX() - TRANSPORT_DISTANCE_TILES * TerrainTileset.TILE_SIZE, sprite.getY(),
                                                        RunningGameScenario.COMPUTER);

        ComputerRegionScenario.setNeighborGroundTargets(game, unit, threat);
        ComputerUnitRecordScenario.ensureGuardRecord(game, unit);

        return transport;
    }


    /**
     * Creates a {@link ComputerPickupScenario} instance.
     */
    private ComputerPickupScenario() {
    }
}
