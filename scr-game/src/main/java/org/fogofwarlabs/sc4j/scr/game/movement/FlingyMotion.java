package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.scr.content.ScrFlingies;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the flingy motion state of the SC:R units or bullets of one pool ({@link FlingyEntity}): their motion profile, movement control and
 * flags, heading, directions, turn rate, speeds, acceleration, velocity, fixed-point position, destination, waypoint and direction target. The
 * values are columns of the pool ({@link #COLUMNS}), which the unit pool and the bullet pool declare; an entity reads and writes them at its
 * entity index. The position itself is the engine position of the entity.
 * <p>
 * Every column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit or bullet keeps its fields until it
 * is initialized. The columns keep every value they are set to; an entity whose native fields are narrower narrows them in its setters. The
 * motion profile column holds the {@code flingy.dat} entry of the profile ({@link ScrFlingies}), {@code -1} for none.
 */
public final class FlingyMotion {
    /**
     * The motion profile column value of an entity without motion profile.
     */
    private static final int NO_MOTION_PROFILE = -1;

    private static final @NotNull ColumnKey<IntColumn> MOTION_PROFILE_COLUMN = ColumnKey.ofInt("motionProfile", NO_MOTION_PROFILE, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_CONTROL_COLUMN = ColumnKey.ofInt("movementControl", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_FLAGS_COLUMN = ColumnKey.ofInt("movementFlags", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> HEADING_COLUMN = ColumnKey.ofInt("heading", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> TARGET_HEADING_COLUMN = ColumnKey.ofInt("targetHeading", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> TURN_RATE_COLUMN = ColumnKey.ofInt("turnRate", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DIRECTION_COLUMN = ColumnKey.ofInt("movementDirection", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> DESIRED_MOVEMENT_DIRECTION_COLUMN = ColumnKey.ofInt("desiredMovementDirection", 0, ColumnReset.KEEP);

    private static final @NotNull ColumnKey<IntColumn> TOP_SPEED_COLUMN = ColumnKey.ofInt("topSpeed", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> CURRENT_SPEED_COLUMN = ColumnKey.ofInt("currentSpeed", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> NEXT_SPEED_COLUMN = ColumnKey.ofInt("nextSpeed", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> ACCELERATION_COLUMN = ColumnKey.ofInt("acceleration", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> VELOCITY_X_COLUMN = ColumnKey.ofInt("velocityX", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> VELOCITY_Y_COLUMN = ColumnKey.ofInt("velocityY", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> FIXED_POSITION_X_COLUMN = ColumnKey.ofInt("fixedPositionX", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> FIXED_POSITION_Y_COLUMN = ColumnKey.ofInt("fixedPositionY", 0, ColumnReset.KEEP);

    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DESTINATION_X_COLUMN = ColumnKey.ofInt("movementDestinationX", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DESTINATION_Y_COLUMN = ColumnKey.ofInt("movementDestinationY", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_WAYPOINT_X_COLUMN = ColumnKey.ofInt("movementWaypointX", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_WAYPOINT_Y_COLUMN = ColumnKey.ofInt("movementWaypointY", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> DIRECTION_TARGET_X_COLUMN = ColumnKey.ofInt("directionTargetX", 0, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> DIRECTION_TARGET_Y_COLUMN = ColumnKey.ofInt("directionTargetY", 0, ColumnReset.KEEP);

    /**
     * The flingy motion columns in declaration order, which the pool of every flingy entity declares.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            MOTION_PROFILE_COLUMN, MOVEMENT_CONTROL_COLUMN, MOVEMENT_FLAGS_COLUMN, HEADING_COLUMN, TARGET_HEADING_COLUMN, TURN_RATE_COLUMN,
            MOVEMENT_DIRECTION_COLUMN, DESIRED_MOVEMENT_DIRECTION_COLUMN, TOP_SPEED_COLUMN, CURRENT_SPEED_COLUMN, NEXT_SPEED_COLUMN,
            ACCELERATION_COLUMN, VELOCITY_X_COLUMN, VELOCITY_Y_COLUMN, FIXED_POSITION_X_COLUMN, FIXED_POSITION_Y_COLUMN,
            MOVEMENT_DESTINATION_X_COLUMN, MOVEMENT_DESTINATION_Y_COLUMN, MOVEMENT_WAYPOINT_X_COLUMN, MOVEMENT_WAYPOINT_Y_COLUMN,
            DIRECTION_TARGET_X_COLUMN, DIRECTION_TARGET_Y_COLUMN
    );

    private final @NotNull IntColumn motionProfiles;
    private final @NotNull IntColumn movementControls;
    private final @NotNull IntColumn movementFlags;
    private final @NotNull IntColumn headings;
    private final @NotNull IntColumn targetHeadings;
    private final @NotNull IntColumn turnRates;
    private final @NotNull IntColumn movementDirections;
    private final @NotNull IntColumn desiredMovementDirections;

    private final @NotNull IntColumn topSpeeds;
    private final @NotNull IntColumn currentSpeeds;
    private final @NotNull IntColumn nextSpeeds;
    private final @NotNull IntColumn accelerations;
    private final @NotNull IntColumn velocityXs;
    private final @NotNull IntColumn velocityYs;
    private final @NotNull IntColumn fixedPositionXs;
    private final @NotNull IntColumn fixedPositionYs;

    private final @NotNull IntColumn movementDestinationXs;
    private final @NotNull IntColumn movementDestinationYs;
    private final @NotNull IntColumn movementWaypointXs;
    private final @NotNull IntColumn movementWaypointYs;
    private final @NotNull IntColumn directionTargetXs;
    private final @NotNull IntColumn directionTargetYs;

    /**
     * Creates a {@link FlingyMotion} instance over the flingy motion columns of a pool ({@link #COLUMNS}).
     *
     * @param pool the pool whose kind declares the flingy motion columns
     * @throws IllegalArgumentException if the pool lacks a flingy motion column
     */
    public FlingyMotion(@NotNull EntityPool<?> pool) {
        this.motionProfiles            = pool.getColumn(MOTION_PROFILE_COLUMN);
        this.movementControls          = pool.getColumn(MOVEMENT_CONTROL_COLUMN);
        this.movementFlags             = pool.getColumn(MOVEMENT_FLAGS_COLUMN);
        this.headings                  = pool.getColumn(HEADING_COLUMN);
        this.targetHeadings            = pool.getColumn(TARGET_HEADING_COLUMN);
        this.turnRates                 = pool.getColumn(TURN_RATE_COLUMN);
        this.movementDirections        = pool.getColumn(MOVEMENT_DIRECTION_COLUMN);
        this.desiredMovementDirections = pool.getColumn(DESIRED_MOVEMENT_DIRECTION_COLUMN);

        this.topSpeeds       = pool.getColumn(TOP_SPEED_COLUMN);
        this.currentSpeeds   = pool.getColumn(CURRENT_SPEED_COLUMN);
        this.nextSpeeds      = pool.getColumn(NEXT_SPEED_COLUMN);
        this.accelerations   = pool.getColumn(ACCELERATION_COLUMN);
        this.velocityXs      = pool.getColumn(VELOCITY_X_COLUMN);
        this.velocityYs      = pool.getColumn(VELOCITY_Y_COLUMN);
        this.fixedPositionXs = pool.getColumn(FIXED_POSITION_X_COLUMN);
        this.fixedPositionYs = pool.getColumn(FIXED_POSITION_Y_COLUMN);

        this.movementDestinationXs = pool.getColumn(MOVEMENT_DESTINATION_X_COLUMN);
        this.movementDestinationYs = pool.getColumn(MOVEMENT_DESTINATION_Y_COLUMN);
        this.movementWaypointXs    = pool.getColumn(MOVEMENT_WAYPOINT_X_COLUMN);
        this.movementWaypointYs    = pool.getColumn(MOVEMENT_WAYPOINT_Y_COLUMN);
        this.directionTargetXs     = pool.getColumn(DIRECTION_TARGET_X_COLUMN);
        this.directionTargetYs     = pool.getColumn(DIRECTION_TARGET_Y_COLUMN);
    }

    /**
     * Returns the motion profile that drives the motion of an entity.
     *
     * @param index the entity index
     * @return the motion profile, or {@code null} for none
     */
    public @Nullable MotionProfile getMotionProfile(int index) {
        return ScrNativeIds.flingyOf(this.motionProfiles.get(index));
    }

    /**
     * Sets the motion profile that drives the motion of an entity to the profile of a {@code flingy.dat} entry ({@link ScrFlingies}).
     *
     * @param index the entity index
     * @param entry the {@code flingy.dat} entry; any other value sets no motion profile
     */
    public void setMotionProfileEntry(int index, int entry) {
        this.motionProfiles.set(index, entry >= 0 && entry < ScrFlingies.COUNT ? entry : NO_MOTION_PROFILE);
    }

    /**
     * Returns the movement control.
     *
     * @param index the entity index
     * @return the movement control of the motion
     */
    public int getMovementControl(int index) {
        return this.movementControls.get(index);
    }

    /**
     * Sets the movement control.
     *
     * @param index           the entity index
     * @param movementControl the movement control
     */
    public void setMovementControl(int index, int movementControl) {
        this.movementControls.set(index, movementControl);
    }

    /**
     * Returns the movement flags.
     *
     * @param index the entity index
     * @return the movement flags ({@link FlingyMovementFlags})
     */
    public int getMovementFlags(int index) {
        return this.movementFlags.get(index);
    }

    /**
     * Sets the movement flags.
     *
     * @param index         the entity index
     * @param movementFlags the movement flags
     */
    public void setMovementFlags(int index, int movementFlags) {
        this.movementFlags.set(index, movementFlags);
    }

    /**
     * Returns the direction the object faces.
     *
     * @param index the entity index
     * @return the direction the object faces, in direction steps clockwise from up
     */
    public int getHeading(int index) {
        return this.headings.get(index);
    }

    /**
     * Sets the direction the object faces.
     *
     * @param index   the entity index
     * @param heading the direction
     */
    public void setHeading(int index, int heading) {
        this.headings.set(index, heading);
    }

    /**
     * Returns the direction the object turns to.
     *
     * @param index the entity index
     * @return the direction the object turns to
     */
    public int getTargetHeading(int index) {
        return this.targetHeadings.get(index);
    }

    /**
     * Sets the direction the object turns to.
     *
     * @param index         the entity index
     * @param targetHeading the direction
     */
    public void setTargetHeading(int index, int targetHeading) {
        this.targetHeadings.set(index, targetHeading);
    }

    /**
     * Returns the turn rate.
     *
     * @param index the entity index
     * @return the turn rate in direction steps per frame
     */
    public int getTurnRate(int index) {
        return this.turnRates.get(index);
    }

    /**
     * Sets the turn rate.
     *
     * @param index    the entity index
     * @param turnRate the turn rate
     */
    public void setTurnRate(int index, int turnRate) {
        this.turnRates.set(index, turnRate);
    }

    /**
     * Returns the direction the object moves in.
     *
     * @param index the entity index
     * @return the direction the object moves in
     */
    public int getMovementDirection(int index) {
        return this.movementDirections.get(index);
    }

    /**
     * Sets the direction the object moves in.
     *
     * @param index             the entity index
     * @param movementDirection the direction
     */
    public void setMovementDirection(int index, int movementDirection) {
        this.movementDirections.set(index, movementDirection);
    }

    /**
     * Returns the direction toward the current waypoint.
     *
     * @param index the entity index
     * @return the direction toward the current waypoint
     */
    public int getDesiredMovementDirection(int index) {
        return this.desiredMovementDirections.get(index);
    }

    /**
     * Sets the direction toward the current waypoint.
     *
     * @param index                    the entity index
     * @param desiredMovementDirection the direction
     */
    public void setDesiredMovementDirection(int index, int desiredMovementDirection) {
        this.desiredMovementDirections.set(index, desiredMovementDirection);
    }

    /**
     * Returns the top speed.
     *
     * @param index the entity index
     * @return the top speed, fixed-point with eight fraction bits
     */
    public int getTopSpeed(int index) {
        return this.topSpeeds.get(index);
    }

    /**
     * Sets the top speed.
     *
     * @param index    the entity index
     * @param topSpeed the top speed, fixed-point with eight fraction bits
     */
    public void setTopSpeed(int index, int topSpeed) {
        this.topSpeeds.set(index, topSpeed);
    }

    /**
     * Returns the current speed.
     *
     * @param index the entity index
     * @return the current speed, fixed-point with eight fraction bits
     */
    public int getCurrentSpeed(int index) {
        return this.currentSpeeds.get(index);
    }

    /**
     * Sets the current speed.
     *
     * @param index        the entity index
     * @param currentSpeed the speed, fixed-point with eight fraction bits
     */
    public void setCurrentSpeed(int index, int currentSpeed) {
        this.currentSpeeds.set(index, currentSpeed);
    }

    /**
     * Returns the speed the motion accelerates to.
     *
     * @param index the entity index
     * @return the speed the motion accelerates to, fixed-point with eight fraction bits
     */
    public int getNextSpeed(int index) {
        return this.nextSpeeds.get(index);
    }

    /**
     * Sets the speed the motion accelerates to.
     *
     * @param index     the entity index
     * @param nextSpeed the speed, fixed-point with eight fraction bits
     */
    public void setNextSpeed(int index, int nextSpeed) {
        this.nextSpeeds.set(index, nextSpeed);
    }

    /**
     * Returns the acceleration per frame.
     *
     * @param index the entity index
     * @return the acceleration per frame, fixed-point with eight fraction bits
     */
    public int getAcceleration(int index) {
        return this.accelerations.get(index);
    }

    /**
     * Sets the acceleration per frame.
     *
     * @param index        the entity index
     * @param acceleration the acceleration, fixed-point with eight fraction bits
     */
    public void setAcceleration(int index, int acceleration) {
        this.accelerations.set(index, acceleration);
    }

    /**
     * Returns the horizontal velocity.
     *
     * @param index the entity index
     * @return the horizontal velocity, fixed-point with eight fraction bits
     */
    public int getVelocityX(int index) {
        return this.velocityXs.get(index);
    }

    /**
     * Sets the horizontal velocity.
     *
     * @param index     the entity index
     * @param velocityX the velocity, fixed-point with eight fraction bits
     */
    public void setVelocityX(int index, int velocityX) {
        this.velocityXs.set(index, velocityX);
    }

    /**
     * Returns the vertical velocity.
     *
     * @param index the entity index
     * @return the vertical velocity, fixed-point with eight fraction bits
     */
    public int getVelocityY(int index) {
        return this.velocityYs.get(index);
    }

    /**
     * Sets the vertical velocity.
     *
     * @param index     the entity index
     * @param velocityY the velocity, fixed-point with eight fraction bits
     */
    public void setVelocityY(int index, int velocityY) {
        this.velocityYs.set(index, velocityY);
    }

    /**
     * Returns the horizontal position with eight fraction bits.
     *
     * @param index the entity index
     * @return the horizontal position, fixed-point with eight fraction bits
     */
    public int getFixedPositionX(int index) {
        return this.fixedPositionXs.get(index);
    }

    /**
     * Sets the horizontal position with eight fraction bits.
     *
     * @param index          the entity index
     * @param fixedPositionX the fixed-point position
     */
    public void setFixedPositionX(int index, int fixedPositionX) {
        this.fixedPositionXs.set(index, fixedPositionX);
    }

    /**
     * Returns the vertical position with eight fraction bits.
     *
     * @param index the entity index
     * @return the vertical position, fixed-point with eight fraction bits
     */
    public int getFixedPositionY(int index) {
        return this.fixedPositionYs.get(index);
    }

    /**
     * Sets the vertical position with eight fraction bits.
     *
     * @param index          the entity index
     * @param fixedPositionY the fixed-point position
     */
    public void setFixedPositionY(int index, int fixedPositionY) {
        this.fixedPositionYs.set(index, fixedPositionY);
    }

    /**
     * Returns the horizontal map position of the movement destination.
     *
     * @param index the entity index
     * @return the horizontal map position of the movement destination
     */
    public int getMovementDestinationX(int index) {
        return this.movementDestinationXs.get(index);
    }

    /**
     * Sets the horizontal map position of the movement destination.
     *
     * @param index                the entity index
     * @param movementDestinationX the position
     */
    public void setMovementDestinationX(int index, int movementDestinationX) {
        this.movementDestinationXs.set(index, movementDestinationX);
    }

    /**
     * Returns the vertical map position of the movement destination.
     *
     * @param index the entity index
     * @return the vertical map position of the movement destination
     */
    public int getMovementDestinationY(int index) {
        return this.movementDestinationYs.get(index);
    }

    /**
     * Sets the vertical map position of the movement destination.
     *
     * @param index                the entity index
     * @param movementDestinationY the position
     */
    public void setMovementDestinationY(int index, int movementDestinationY) {
        this.movementDestinationYs.set(index, movementDestinationY);
    }

    /**
     * Returns the horizontal map position of the current waypoint.
     *
     * @param index the entity index
     * @return the horizontal map position of the current waypoint
     */
    public int getMovementWaypointX(int index) {
        return this.movementWaypointXs.get(index);
    }

    /**
     * Sets the horizontal map position of the current waypoint.
     *
     * @param index             the entity index
     * @param movementWaypointX the position
     */
    public void setMovementWaypointX(int index, int movementWaypointX) {
        this.movementWaypointXs.set(index, movementWaypointX);
    }

    /**
     * Returns the vertical map position of the current waypoint.
     *
     * @param index the entity index
     * @return the vertical map position of the current waypoint
     */
    public int getMovementWaypointY(int index) {
        return this.movementWaypointYs.get(index);
    }

    /**
     * Sets the vertical map position of the current waypoint.
     *
     * @param index             the entity index
     * @param movementWaypointY the position
     */
    public void setMovementWaypointY(int index, int movementWaypointY) {
        this.movementWaypointYs.set(index, movementWaypointY);
    }

    /**
     * Returns the horizontal map position the object turns to when it stands on its waypoint.
     *
     * @param index the entity index
     * @return the horizontal map position the object turns to when it stands on its waypoint
     */
    public int getDirectionTargetX(int index) {
        return this.directionTargetXs.get(index);
    }

    /**
     * Sets the horizontal map position the object turns to when it stands on its waypoint.
     *
     * @param index            the entity index
     * @param directionTargetX the position
     */
    public void setDirectionTargetX(int index, int directionTargetX) {
        this.directionTargetXs.set(index, directionTargetX);
    }

    /**
     * Returns the vertical map position the object turns to when it stands on its waypoint.
     *
     * @param index the entity index
     * @return the vertical map position the object turns to when it stands on its waypoint
     */
    public int getDirectionTargetY(int index) {
        return this.directionTargetYs.get(index);
    }

    /**
     * Sets the vertical map position the object turns to when it stands on its waypoint.
     *
     * @param index            the entity index
     * @param directionTargetY the position
     */
    public void setDirectionTargetY(int index, int directionTargetY) {
        this.directionTargetYs.set(index, directionTargetY);
    }

    /**
     * Resets every motion value of an entity to its initial value: no motion profile, every direction, speed, flag and coordinate {@code 0}.
     *
     * @param index the entity index
     */
    public void reset(int index) {
        this.motionProfiles.reset(index);
        this.movementControls.reset(index);
        this.movementFlags.reset(index);
        this.headings.reset(index);
        this.targetHeadings.reset(index);
        this.turnRates.reset(index);
        this.movementDirections.reset(index);
        this.desiredMovementDirections.reset(index);
        this.topSpeeds.reset(index);
        this.currentSpeeds.reset(index);
        this.nextSpeeds.reset(index);
        this.accelerations.reset(index);
        this.velocityXs.reset(index);
        this.velocityYs.reset(index);
        this.fixedPositionXs.reset(index);
        this.fixedPositionYs.reset(index);
        this.movementDestinationXs.reset(index);
        this.movementDestinationYs.reset(index);
        this.movementWaypointXs.reset(index);
        this.movementWaypointYs.reset(index);
        this.directionTargetXs.reset(index);
        this.directionTargetYs.reset(index);
    }
}
