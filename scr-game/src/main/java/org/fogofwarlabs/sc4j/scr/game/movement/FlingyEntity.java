package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an SC:R entity that the flingy motion moves, a unit or a bullet: its position is the engine position of the entity and its
 * motion state is the row of its entity index in the flingy motion columns of its pool ({@link FlingyMotion}). The accessors read and write
 * the motion state; an entity whose native fields are narrower overrides the setters and narrows the value.
 */
public interface FlingyEntity {
    /**
     * @return the horizontal map position
     */
    int getPositionX();

    /**
     * @return the vertical map position
     */
    int getPositionY();

    /**
     * Sets the map position.
     *
     * @param positionX the horizontal map position
     * @param positionY the vertical map position
     */
    void setPosition(int positionX, int positionY);

    /**
     * @return the entity index, the row of the entity in the flingy motion columns of its pool
     */
    int getIndex();

    /**
     * @return the flingy motion columns of the entity's pool
     */
    @NotNull FlingyMotion getFlingyMotion();

    /**
     * @return the motion profile that drives the object's motion, or {@code null} for none
     */
    default @Nullable MotionProfile getMotionProfile() {
        return this.getFlingyMotion().getMotionProfile(this.getIndex());
    }

    /**
     * Sets the motion profile that drives the object's motion to the profile of a {@code flingy.dat} entry.
     *
     * @param entry the {@code flingy.dat} entry; any other value sets no motion profile
     */
    default void setMotionProfileEntry(int entry) {
        this.getFlingyMotion().setMotionProfileEntry(this.getIndex(), entry);
    }

    /**
     * @return the movement control of the motion
     */
    default int getMovementControl() {
        return this.getFlingyMotion().getMovementControl(this.getIndex());
    }

    /**
     * Sets the movement control.
     *
     * @param movementControl the movement control
     */
    default void setMovementControl(int movementControl) {
        this.getFlingyMotion().setMovementControl(this.getIndex(), movementControl);
    }

    /**
     * @return the movement flags ({@link FlingyMovementFlags})
     */
    default int getMovementFlags() {
        return this.getFlingyMotion().getMovementFlags(this.getIndex());
    }

    /**
     * Sets the movement flags.
     *
     * @param movementFlags the movement flags
     */
    default void setMovementFlags(int movementFlags) {
        this.getFlingyMotion().setMovementFlags(this.getIndex(), movementFlags);
    }

    /**
     * @return the direction the object faces, in direction steps clockwise from up
     */
    default int getHeading() {
        return this.getFlingyMotion().getHeading(this.getIndex());
    }

    /**
     * Sets the direction the object faces.
     *
     * @param heading the direction
     */
    default void setHeading(int heading) {
        this.getFlingyMotion().setHeading(this.getIndex(), heading);
    }

    /**
     * @return the direction the object turns to
     */
    default int getTargetHeading() {
        return this.getFlingyMotion().getTargetHeading(this.getIndex());
    }

    /**
     * Sets the direction the object turns to.
     *
     * @param targetHeading the direction
     */
    default void setTargetHeading(int targetHeading) {
        this.getFlingyMotion().setTargetHeading(this.getIndex(), targetHeading);
    }

    /**
     * @return the turn rate in direction steps per frame
     */
    default int getTurnRate() {
        return this.getFlingyMotion().getTurnRate(this.getIndex());
    }

    /**
     * Sets the turn rate.
     *
     * @param turnRate the turn rate
     */
    default void setTurnRate(int turnRate) {
        this.getFlingyMotion().setTurnRate(this.getIndex(), turnRate);
    }

    /**
     * @return the direction the object moves in
     */
    default int getMovementDirection() {
        return this.getFlingyMotion().getMovementDirection(this.getIndex());
    }

    /**
     * Sets the direction the object moves in.
     *
     * @param movementDirection the direction
     */
    default void setMovementDirection(int movementDirection) {
        this.getFlingyMotion().setMovementDirection(this.getIndex(), movementDirection);
    }

    /**
     * @return the direction toward the current waypoint
     */
    default int getDesiredMovementDirection() {
        return this.getFlingyMotion().getDesiredMovementDirection(this.getIndex());
    }

    /**
     * Sets the direction toward the current waypoint.
     *
     * @param desiredMovementDirection the direction
     */
    default void setDesiredMovementDirection(int desiredMovementDirection) {
        this.getFlingyMotion().setDesiredMovementDirection(this.getIndex(), desiredMovementDirection);
    }

    /**
     * @return the top speed, fixed-point with eight fraction bits
     */
    default int getTopSpeed() {
        return this.getFlingyMotion().getTopSpeed(this.getIndex());
    }

    /**
     * Sets the top speed.
     *
     * @param topSpeed the top speed, fixed-point with eight fraction bits
     */
    default void setTopSpeed(int topSpeed) {
        this.getFlingyMotion().setTopSpeed(this.getIndex(), topSpeed);
    }

    /**
     * @return the current speed, fixed-point with eight fraction bits
     */
    default int getCurrentSpeed() {
        return this.getFlingyMotion().getCurrentSpeed(this.getIndex());
    }

    /**
     * Sets the current speed.
     *
     * @param currentSpeed the speed, fixed-point with eight fraction bits
     */
    default void setCurrentSpeed(int currentSpeed) {
        this.getFlingyMotion().setCurrentSpeed(this.getIndex(), currentSpeed);
    }

    /**
     * @return the speed the motion accelerates to, fixed-point with eight fraction bits
     */
    default int getNextSpeed() {
        return this.getFlingyMotion().getNextSpeed(this.getIndex());
    }

    /**
     * Sets the speed the motion accelerates to.
     *
     * @param nextSpeed the speed, fixed-point with eight fraction bits
     */
    default void setNextSpeed(int nextSpeed) {
        this.getFlingyMotion().setNextSpeed(this.getIndex(), nextSpeed);
    }

    /**
     * @return the acceleration per frame, fixed-point with eight fraction bits
     */
    default int getAcceleration() {
        return this.getFlingyMotion().getAcceleration(this.getIndex());
    }

    /**
     * Sets the acceleration per frame.
     *
     * @param acceleration the acceleration, fixed-point with eight fraction bits
     */
    default void setAcceleration(int acceleration) {
        this.getFlingyMotion().setAcceleration(this.getIndex(), acceleration);
    }

    /**
     * @return the horizontal velocity, fixed-point with eight fraction bits
     */
    default int getVelocityX() {
        return this.getFlingyMotion().getVelocityX(this.getIndex());
    }

    /**
     * Sets the horizontal velocity.
     *
     * @param velocityX the velocity, fixed-point with eight fraction bits
     */
    default void setVelocityX(int velocityX) {
        this.getFlingyMotion().setVelocityX(this.getIndex(), velocityX);
    }

    /**
     * @return the vertical velocity, fixed-point with eight fraction bits
     */
    default int getVelocityY() {
        return this.getFlingyMotion().getVelocityY(this.getIndex());
    }

    /**
     * Sets the vertical velocity.
     *
     * @param velocityY the velocity, fixed-point with eight fraction bits
     */
    default void setVelocityY(int velocityY) {
        this.getFlingyMotion().setVelocityY(this.getIndex(), velocityY);
    }

    /**
     * @return the horizontal position, fixed-point with eight fraction bits
     */
    default int getFixedPositionX() {
        return this.getFlingyMotion().getFixedPositionX(this.getIndex());
    }

    /**
     * Sets the horizontal position with eight fraction bits.
     *
     * @param fixedPositionX the fixed-point position
     */
    default void setFixedPositionX(int fixedPositionX) {
        this.getFlingyMotion().setFixedPositionX(this.getIndex(), fixedPositionX);
    }

    /**
     * @return the vertical position, fixed-point with eight fraction bits
     */
    default int getFixedPositionY() {
        return this.getFlingyMotion().getFixedPositionY(this.getIndex());
    }

    /**
     * Sets the vertical position with eight fraction bits.
     *
     * @param fixedPositionY the fixed-point position
     */
    default void setFixedPositionY(int fixedPositionY) {
        this.getFlingyMotion().setFixedPositionY(this.getIndex(), fixedPositionY);
    }

    /**
     * @return the horizontal map position of the movement destination
     */
    default int getMovementDestinationX() {
        return this.getFlingyMotion().getMovementDestinationX(this.getIndex());
    }

    /**
     * Sets the horizontal map position of the movement destination.
     *
     * @param movementDestinationX the position
     */
    default void setMovementDestinationX(int movementDestinationX) {
        this.getFlingyMotion().setMovementDestinationX(this.getIndex(), movementDestinationX);
    }

    /**
     * @return the vertical map position of the movement destination
     */
    default int getMovementDestinationY() {
        return this.getFlingyMotion().getMovementDestinationY(this.getIndex());
    }

    /**
     * Sets the vertical map position of the movement destination.
     *
     * @param movementDestinationY the position
     */
    default void setMovementDestinationY(int movementDestinationY) {
        this.getFlingyMotion().setMovementDestinationY(this.getIndex(), movementDestinationY);
    }

    /**
     * @return the horizontal map position of the current waypoint
     */
    default int getMovementWaypointX() {
        return this.getFlingyMotion().getMovementWaypointX(this.getIndex());
    }

    /**
     * Sets the horizontal map position of the current waypoint.
     *
     * @param movementWaypointX the position
     */
    default void setMovementWaypointX(int movementWaypointX) {
        this.getFlingyMotion().setMovementWaypointX(this.getIndex(), movementWaypointX);
    }

    /**
     * @return the vertical map position of the current waypoint
     */
    default int getMovementWaypointY() {
        return this.getFlingyMotion().getMovementWaypointY(this.getIndex());
    }

    /**
     * Sets the vertical map position of the current waypoint.
     *
     * @param movementWaypointY the position
     */
    default void setMovementWaypointY(int movementWaypointY) {
        this.getFlingyMotion().setMovementWaypointY(this.getIndex(), movementWaypointY);
    }

    /**
     * @return the horizontal map position the object turns to when it stands on its waypoint
     */
    default int getDirectionTargetX() {
        return this.getFlingyMotion().getDirectionTargetX(this.getIndex());
    }

    /**
     * Sets the horizontal map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetX the position
     */
    default void setDirectionTargetX(int directionTargetX) {
        this.getFlingyMotion().setDirectionTargetX(this.getIndex(), directionTargetX);
    }

    /**
     * @return the vertical map position the object turns to when it stands on its waypoint
     */
    default int getDirectionTargetY() {
        return this.getFlingyMotion().getDirectionTargetY(this.getIndex());
    }

    /**
     * Sets the vertical map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetY the position
     */
    default void setDirectionTargetY(int directionTargetY) {
        this.getFlingyMotion().setDirectionTargetY(this.getIndex(), directionTargetY);
    }

    /**
     * Resets every motion field to its initial value: no motion profile, every direction, speed, flag and coordinate {@code 0}.
     */
    default void resetMotion() {
        this.getFlingyMotion().reset(this.getIndex());
    }
}
