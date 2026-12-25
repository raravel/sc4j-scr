package org.fogofwarlabs.sc4j.scr.game.frame;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.combat.ScrProjectileSystem;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitMovement;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffectPool;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.MapVisibility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the phase contexts and the inputs of one game frame. The world phases ({@link ScrFramePhase}) run inside the frame's execution scope and
 * random scope, which {@link #beginWorld} opens and {@link #endWorld} closes; the engine tick runs both and every world phase as tick phases
 * ({@link FrameSequence}).
 * <p>
 * The frame keeps a reference to the caller's viewport array, not a copy, until the next {@link #prepare} replaces it.
 */
public final class GameFrame {
    /**
     * The index of the horizontal viewport tile in the viewport array ({@link #getViewport()}).
     */
    static final int VIEWPORT_HORIZONTAL = 0;
    /**
     * The index of the vertical viewport tile in the viewport array.
     */
    static final int VIEWPORT_VERTICAL = 1;
    /**
     * The index of the viewport width in pixels in the viewport array.
     */
    static final int VIEWPORT_WIDTH = 2;
    /**
     * The index of the viewport height in pixels in the viewport array.
     */
    static final int VIEWPORT_HEIGHT = 3;

    /**
     * The number of viewport values: horizontal and vertical tile, width and height in pixels.
     */
    private static final int VIEWPORT_LENGTH = 4;
    /**
     * The multiplier of the diagnostic state hash.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The random enable flag of the frame's random scope.
     */
    private static final int RANDOM_ENABLED = 1;
    /**
     * The random enable flag outside the frame's random scope.
     */
    private static final int RANDOM_DISABLED = 0;
    /**
     * The world phases in native order.
     */
    private static final @NotNull ScrFramePhase @NotNull [] WORLD_PHASES = ScrFramePhase.values();

    /**
     * Checks whether every world phase is ready before a frame starts.
     *
     * @param game the game
     * @return {@code true} if every world phase can run, {@code false} otherwise
     */
    private static boolean isReady(@NotNull Game game) {
        for (ScrFramePhase phase : WORLD_PHASES) {
            if (!phase.isReady(game)) {
                return false;
            }
        }

        return true;
    }

    private final UnitPhase.@NotNull Context units;
    private final UnitMovement.@NotNull Context movement;
    private final ProjectilePhase.@NotNull Context projectiles;
    private final @NotNull SpriteSystem sprites;
    private final @NotNull MapVisibility visibility;

    private final int @NotNull [] playerTypes;
    private final int @NotNull [] ownerPlayerTypes;

    private int phaseIndex;

    private int elapsedHostTicks;
    private int @NotNull [] viewport;
    private int instructionLimit;
    private int buildingPowerRefresh;

    /**
     * Creates a {@link GameFrame} instance with initialized phase contexts and shared visibility controls.
     *
     * @param units       the unit phase context: its timers, lists and direction cache
     * @param movement    the unit movement context: the movement pulse, result and scratch
     * @param projectiles the initialized bullet phase context, with its flingy state and image alias relation
     * @param sprites     the sprite system of the game, whose pool holds the secondary sprite effects of the fog sprites
     * @param visibility  the map visibility and rendering controls
     */
    public GameFrame(UnitPhase.@NotNull Context units,
                     UnitMovement.@NotNull Context movement,
                     ProjectilePhase.@NotNull Context projectiles,
                     @NotNull SpriteSystem sprites,
                     @NotNull MapVisibility visibility) {
        this.units       = units;
        this.movement    = movement;
        this.projectiles = projectiles;
        this.sprites     = sprites;
        this.visibility  = visibility;

        this.playerTypes      = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.ownerPlayerTypes = new int[PlayerTable.PLAYER_SLOTS];

        this.phaseIndex = 0;

        this.elapsedHostTicks     = 0;
        this.viewport             = new int[VIEWPORT_LENGTH];
        this.instructionLimit     = 0;
        this.buildingPowerRefresh = 0;
    }

    /**
     * @return the unit phase context
     */
    public UnitPhase.@NotNull Context getUnits() {
        return this.units;
    }

    /**
     * @return the unit movement context: the movement pulse, result and scratch
     */
    public UnitMovement.@NotNull Context getMovement() {
        return this.movement;
    }

    /**
     * @return the bullet phase context: the bullet pool and its traversal state
     */
    public ProjectilePhase.@NotNull Context getProjectiles() {
        return this.projectiles;
    }

    /**
     * Returns the secondary sprite effect pool of the fog sprites, which the sprite system of the game holds.
     *
     * @return the secondary sprite effect pool
     * @throws UnsupportedOperationException if the secondary sprite effect pool of the game is not initialized
     */
    public @NotNull SpriteEffectPool getSecondarySpriteEffects() {
        return this.sprites.requireSecondarySpriteEffectPool();
    }

    /**
     * @return the shared visibility and cheat controls
     */
    public @NotNull MapVisibility getVisibility() {
        return this.visibility;
    }

    /**
     * @return the player types of the playable slots for the current frame
     */
    public int @NotNull [] getPlayerTypes() {
        return this.playerTypes;
    }

    /**
     * @return the player types of every slot for the current frame, the owner player types of the unit phase
     */
    public int @NotNull [] getOwnerPlayerTypes() {
        return this.ownerPlayerTypes;
    }

    /**
     * @return the number of frames whose world {@link #endWorld} closed
     */
    public int getPhaseIndex() {
        return this.phaseIndex;
    }

    /**
     * @return the measured host tick difference of the current frame
     */
    public int getElapsedHostTicks() {
        return this.elapsedHostTicks;
    }

    /**
     * @return the viewport of the current frame (horizontal and vertical tile, width and height in pixels), the array passed to {@link #prepare}
     */
    public int @NotNull [] getViewport() {
        return this.viewport;
    }

    /**
     * @return the instruction limit of each animation program run in the current frame
     */
    public int getInstructionLimit() {
        return this.instructionLimit;
    }

    /**
     * @return the game's building power refresh gate, read when the current frame started
     */
    public int getBuildingPowerRefresh() {
        return this.buildingPowerRefresh;
    }


    /**
     * Sets the caller controls and elapsed host ticks of the next frames, before the world steps of the engine tick
     * ({@link FrameSequence.Step#WORLD_BEGIN}).
     *
     * @param elapsedHostTicks the measured host tick difference used by the unit phase
     * @param viewport         the horizontal and vertical tile and the width and height in pixels; the frame keeps this array, not a copy
     * @param instructionLimit the instruction limit of each animation program run
     */
    public void prepare(int elapsedHostTicks, int @NotNull [] viewport, int instructionLimit) {
        this.elapsedHostTicks = elapsedHostTicks;
        this.viewport         = viewport;
        this.instructionLimit = instructionLimit;
    }

    /**
     * Opens the world of a frame with the prepared caller controls: takes the player types and the building power refresh gate of the frame, begins
     * the frame phase of the execution scope and enables the random generator.
     *
     * @param game the initialized game world
     * @throws UnsupportedOperationException if a phase is not ready, required frame state is missing or the viewport does not hold {@code 4} values
     */
    public void beginWorld(@NotNull Game game) {
        GameExecutionScope executionScope = game.getExecutionScope();
        Integer buildingPowerRefresh = game.getBuildingPowerRefresh();

        if (!isReady(game) || executionScope == null || buildingPowerRefresh == null || this.viewport.length != VIEWPORT_LENGTH) {
            throw Exceptions.newUnsupportedOperationException("Native frame execution requires initialized phase contexts and caller controls.");
        }

        for (int playerIndex = 0; playerIndex < this.ownerPlayerTypes.length; playerIndex++) {
            Player player = game.getPlayerTable().getPlayer(playerIndex);

            if (player == null) {
                throw Exceptions.newUnsupportedOperationException("Native frame execution requires every original player record.");
            }

            this.ownerPlayerTypes[playerIndex] = player.getType();

            if (playerIndex < this.playerTypes.length) {
                this.playerTypes[playerIndex] = player.getType();
            }
        }

        this.buildingPowerRefresh = buildingPowerRefresh;

        executionScope.beginFramePhase(this.phaseIndex);
        game.getRandom().setEnabled(RANDOM_ENABLED);
    }

    /**
     * Closes the world of a frame after its world phases: disables the random generator, advances the phase index and ends the frame phase of the
     * execution scope.
     *
     * @param game the game, whose world {@link #beginWorld} opened
     * @throws UnsupportedOperationException if the game has no execution scope
     */
    public void endWorld(@NotNull Game game) {
        GameExecutionScope executionScope = game.getExecutionScope();

        if (executionScope == null) {
            throw Exceptions.newUnsupportedOperationException("Native frame execution requires the execution scope.");
        }

        game.getRandom().setEnabled(RANDOM_DISABLED);

        this.phaseIndex++;

        executionScope.endFramePhase();
    }

    /**
     * Closes the world of a frame whose world phase threw: ends the frame phase of the execution scope without advancing the phase index.
     *
     * @param game the game, whose world {@link #beginWorld} opened
     */
    public void abortWorld(@NotNull Game game) {
        GameExecutionScope executionScope = game.getExecutionScope();

        if (executionScope != null) {
            executionScope.endFramePhase();
        }
    }

    /**
     * Writes the phase, the player types of the frame, the elapsed host ticks, the instruction limit, the building power refresh, the unit phase
     * context, the movement context and the visibility controls. Leaves out the local viewport and the projectile context, which
     * {@link ScrProjectileSystem#writeSnapshot} writes.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.phaseIndex);
        writer.writeInts(this.playerTypes);
        writer.writeInts(this.ownerPlayerTypes);

        writer.writeInt(this.elapsedHostTicks);
        writer.writeInt(this.instructionLimit);
        writer.writeInt(this.buildingPowerRefresh);

        this.units.writeSnapshot(writer);
        this.movement.writeSnapshot(writer);
        this.visibility.writeSnapshot(writer);
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values.
     *
     * @param reader   the reader of the snapshot
     * @param unitPool the unit pool of the game, or {@code null} if the game has none
     * @throws IOException if the snapshot ends early, holds tables of another size or names a unit slot the pool does not have
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable UnitPool unitPool) throws IOException {
        this.phaseIndex = reader.readInt();
        reader.readInts(this.playerTypes);
        reader.readInts(this.ownerPlayerTypes);

        this.elapsedHostTicks     = reader.readInt();
        this.instructionLimit     = reader.readInt();
        this.buildingPowerRefresh = reader.readInt();

        this.units.readSnapshot(reader, unitPool);
        this.movement.readSnapshot(reader);
        this.visibility.readSnapshot(reader);
    }

    /**
     * Mixes the phase index and the unit phase, bullet phase, visibility and movement state into a diagnostic hash, as the pass of a scope holds
     * it. Leaves out the secondary sprite effects, which depend on the local player's vision; the map visibility leaves out its machine state in
     * the shared pass ({@link MapVisibility#computeStateHash}).
     *
     * @param hash  the preceding diagnostic hash
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @return the hash including these values
     */
    public int computeStateHash(int hash, @NotNull StateScope scope) {
        hash = HASH_MULTIPLIER * hash + this.phaseIndex;
        hash = this.units.computeStateHash(hash);
        hash = this.projectiles.computeStateHash(hash);
        hash = this.visibility.computeStateHash(hash, scope);
        hash = this.movement.computeStateHash(hash);

        return hash;
    }
}
