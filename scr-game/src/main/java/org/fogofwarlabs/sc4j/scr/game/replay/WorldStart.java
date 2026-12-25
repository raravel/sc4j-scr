package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.game.GameInitializer;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapPopulator;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Holds the inputs of the world initialization of a replay or live game that are not part of the rest of its setup: the unit creation
 * context, the replay and its embedded map, the shared vision and the local comparison mask, the replay flags, the team slot races, the viewport
 * and the script budget. A setup that has one ({@link GameSetup#getWorldStart()}) starts its world inside the game's creation: the initializer of
 * the SC:R definition ({@link #INITIALIZER}) builds the world and its terrain and attaches the map to the engine game, and the definition's map
 * populator ({@link #POPULATOR}), which the engine game runs right after it, creates the map objects and starting units. The random values they
 * draw come from the game's own generator, created from the setup's random seed.
 */
public final class WorldStart {
    /**
     * Runs the world initialization of a created SC:R game whose setup has a world start; a game without one is left as it is.
     */
    public static final @NotNull GameInitializer INITIALIZER = WorldStart::initialize;
    /**
     * Creates the map objects of a created SC:R game whose setup has a world start, after its world initialization; a game without one is left
     * as it is.
     */
    public static final @NotNull MapPopulator POPULATOR = WorldStart::populate;

    /**
     * Initializes the world of a created engine game whose SC:R setup has a world start ({@link ReplayLoaderUtils#initializeWorld}).
     *
     * @param engineGame the created engine game
     * @throws UncheckedIOException if an installed resource of the world start cannot be read
     */
    private static void initialize(org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame) {
        Game game = engineGame.getSystem(Game.SYSTEM_KEY);
        WorldStart start = game.getSetup().getWorldStart();

        if (start == null) {
            return;
        }

        try {
            ReplayLoaderUtils.initializeWorld(game, start);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Creates the map objects of a created engine game whose SC:R setup has a world start ({@link ReplayLoaderUtils#populateWorld}).
     *
     * @param engineGame the created engine game, its map attached by the world initialization
     * @param map        the attached map
     */
    private static void populate(org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame, @NotNull MapModel map) {
        Game game = engineGame.getSystem(Game.SYSTEM_KEY);
        WorldStart start = game.getSetup().getWorldStart();

        if (start == null) {
            return;
        }

        ReplayLoaderUtils.populateWorld(game, start);
    }


    private final @NotNull UnitCreationContext context;
    private final @NotNull ReplayFile replay;
    private final @NotNull ChkFile mapFile;

    private final int @NotNull [] sharedVision;
    private final int comparisonMask;

    private final boolean replayFlag;
    private final boolean replayOrObserver;

    private final int @Nullable [] teamSlotRaces;

    private final int viewportWidth;
    private final int viewportHeight;
    private final int instructionLimit;

    /**
     * Creates a {@link WorldStart} instance.
     *
     * @param context          the unit creation context
     * @param replay           the accepted replay
     * @param mapFile          the replay's map, with its sections in order
     * @param sharedVision     the twelve shared-vision masks
     * @param comparisonMask   the local comparison mask while the map objects are created
     * @param replayFlag       whether the session plays a replay
     * @param replayOrObserver whether the session starts a replay or observer view
     * @param teamSlotRaces    the eight slot races in lobby order, or {@code null} outside team games
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the script instruction budget
     */
    WorldStart(@NotNull UnitCreationContext context, @NotNull ReplayFile replay, @NotNull ChkFile mapFile,
               int @NotNull [] sharedVision, int comparisonMask, boolean replayFlag, boolean replayOrObserver, int @Nullable [] teamSlotRaces,
               int viewportWidth, int viewportHeight, int instructionLimit) {
        this.context = context;
        this.replay  = replay;
        this.mapFile = mapFile;

        this.sharedVision   = sharedVision;
        this.comparisonMask = comparisonMask;

        this.replayFlag       = replayFlag;
        this.replayOrObserver = replayOrObserver;

        this.teamSlotRaces = teamSlotRaces;

        this.viewportWidth    = viewportWidth;
        this.viewportHeight   = viewportHeight;
        this.instructionLimit = instructionLimit;
    }

    /**
     * @return the unit creation context
     */
    @NotNull UnitCreationContext getContext() {
        return this.context;
    }

    /**
     * @return the accepted replay
     */
    @NotNull ReplayFile getReplay() {
        return this.replay;
    }

    /**
     * @return the replay's map, with its sections in order
     */
    @NotNull ChkFile getMapFile() {
        return this.mapFile;
    }

    /**
     * @return the twelve shared-vision masks
     */
    int @NotNull [] getSharedVision() {
        return this.sharedVision;
    }

    /**
     * @return the local comparison mask while the map objects are created
     */
    int getComparisonMask() {
        return this.comparisonMask;
    }

    /**
     * @return {@code true} if the session plays a replay, {@code false} otherwise
     */
    boolean isReplayFlag() {
        return this.replayFlag;
    }

    /**
     * @return {@code true} if the session starts a replay or observer view, {@code false} otherwise
     */
    boolean isReplayOrObserver() {
        return this.replayOrObserver;
    }

    /**
     * @return the eight slot races in lobby order, or {@code null} outside team games
     */
    int @Nullable [] getTeamSlotRaces() {
        return this.teamSlotRaces;
    }

    /**
     * @return the viewport width in pixels
     */
    int getViewportWidth() {
        return this.viewportWidth;
    }

    /**
     * @return the viewport height in pixels
     */
    int getViewportHeight() {
        return this.viewportHeight;
    }

    /**
     * @return the script instruction budget
     */
    int getInstructionLimit() {
        return this.instructionLimit;
    }
}
