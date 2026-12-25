package org.fogofwarlabs.screcorder.sample.unit;

/**
 * Contains logical unit state. Hit points, shields and energy retain their native fixed-point representation.
 * <p>
 * The class-dependent unit union is decoded by unit type: {@link #UNION_WORDS} keeps its four raw words
 * (resource amount, resource flags, town hall or larva side words), {@link #UNION_UNIT} replaces a unit pointer
 * (worker gather target, nydus exit, silo nuke) by its logical pool slot, and {@link #UNION_SPRITE} records only
 * whether a pointer outside the unit pool (ghost nuke dot, pylon psi field sprite) is set.
 */
public final class UnitState {
    /**
     * The union holds four raw words.
     */
    public static final int UNION_WORDS = 0;

    /**
     * The union holds a unit pointer, stored as a logical pool slot ({@code 0} for none).
     */
    public static final int UNION_UNIT = 1;

    /**
     * The union holds a pointer outside the unit pool, stored as presence ({@code 0} or {@code 1}).
     */
    public static final int UNION_SPRITE = 2;

    /**
     * The value of a {@link #UNION_UNIT} union whose pointer does not address a pool slot (all ones).
     */
    public static final long UNRESOLVED_UNIT = -1;

    private final int id;
    private final int generation;
    private final int type;
    private final int owner;

    private final int positionX;
    private final int positionY;
    private final int exactPositionX;
    private final int exactPositionY;

    private final int hitPoints;
    private final int shields;
    private final int energy;

    private final int order;
    private final int orderState;
    private final int orderTimer;

    private final int orderTargetId;
    private final int orderTargetX;
    private final int orderTargetY;

    private final int secondaryOrder;

    private final int movementState;
    private final int movementFlags;
    private final int heading;
    private final int currentSpeed;

    private final long status;

    private final int unionKind;
    private final long unionValue;
    private final int carryingFlags;
    private final int remainingBuildTime;

    /**
     * Creates a {@link UnitState} instance.
     *
     * @param id                 the one-based unit pool slot
     * @param generation         the generation of the pool slot
     * @param type               the unit type id
     * @param owner              the owner player slot
     * @param positionX          the horizontal position in map pixels
     * @param positionY          the vertical position in map pixels
     * @param exactPositionX     the exact horizontal position
     * @param exactPositionY     the exact vertical position
     * @param hitPoints          the hit points
     * @param shields            the shields
     * @param energy             the energy
     * @param order              the {@code orders.dat} index of the order
     * @param orderState         the order state
     * @param orderTimer         the order timer
     * @param orderTargetId      the logical pool slot of the order target, or {@code 0} for none
     * @param orderTargetX       the signed horizontal position of the order target
     * @param orderTargetY       the signed vertical position of the order target
     * @param secondaryOrder     the {@code orders.dat} index of the secondary order
     * @param movementState      the movement state
     * @param movementFlags      the movement flags
     * @param heading            the facing direction
     * @param currentSpeed       the current speed
     * @param status             the unsigned status flags
     * @param unionKind          the union decoding: {@link #UNION_WORDS}, {@link #UNION_UNIT} or {@link #UNION_SPRITE}
     * @param unionValue         the decoded union value
     * @param carryingFlags      the carrying flags
     * @param remainingBuildTime the remaining build time
     */
    public UnitState(int id, int generation, int type, int owner,
                     int positionX, int positionY, int exactPositionX, int exactPositionY,
                     int hitPoints, int shields, int energy,
                     int order, int orderState, int orderTimer,
                     int orderTargetId, int orderTargetX, int orderTargetY,
                     int secondaryOrder,
                     int movementState, int movementFlags, int heading, int currentSpeed,
                     long status,
                     int unionKind, long unionValue, int carryingFlags, int remainingBuildTime) {
        this.id         = id;
        this.generation = generation;
        this.type       = type;
        this.owner      = owner;

        this.positionX      = positionX;
        this.positionY      = positionY;
        this.exactPositionX = exactPositionX;
        this.exactPositionY = exactPositionY;

        this.hitPoints = hitPoints;
        this.shields   = shields;
        this.energy    = energy;

        this.order      = order;
        this.orderState = orderState;
        this.orderTimer = orderTimer;

        this.orderTargetId = orderTargetId;
        this.orderTargetX  = orderTargetX;
        this.orderTargetY  = orderTargetY;

        this.secondaryOrder = secondaryOrder;

        this.movementState = movementState;
        this.movementFlags = movementFlags;
        this.heading       = heading;
        this.currentSpeed  = currentSpeed;

        this.status = status;

        this.unionKind          = unionKind;
        this.unionValue         = unionValue;
        this.carryingFlags      = carryingFlags;
        this.remainingBuildTime = remainingBuildTime;
    }


    /**
     * @return the one-based unit pool slot
     */
    public int getId() {
        return this.id;
    }

    /**
     * @return the generation of the pool slot
     */
    public int getGeneration() {
        return this.generation;
    }

    /**
     * @return the unit type id
     */
    public int getType() {
        return this.type;
    }

    /**
     * @return the owner player slot
     */
    public int getOwner() {
        return this.owner;
    }

    /**
     * @return the horizontal position in map pixels
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the vertical position in map pixels
     */
    public int getPositionY() {
        return this.positionY;
    }

    /**
     * @return the exact horizontal position
     */
    public int getExactPositionX() {
        return this.exactPositionX;
    }

    /**
     * @return the exact vertical position
     */
    public int getExactPositionY() {
        return this.exactPositionY;
    }

    /**
     * @return the hit points
     */
    public int getHitPoints() {
        return this.hitPoints;
    }

    /**
     * @return the shields
     */
    public int getShields() {
        return this.shields;
    }

    /**
     * @return the energy
     */
    public int getEnergy() {
        return this.energy;
    }

    /**
     * @return the {@code orders.dat} index of the order
     */
    public int getOrder() {
        return this.order;
    }

    /**
     * @return the order state
     */
    public int getOrderState() {
        return this.orderState;
    }

    /**
     * @return the order timer
     */
    public int getOrderTimer() {
        return this.orderTimer;
    }

    /**
     * @return the logical pool slot of the order target, or {@code 0} for none
     */
    public int getOrderTargetId() {
        return this.orderTargetId;
    }

    /**
     * @return the signed horizontal position of the order target
     */
    public int getOrderTargetX() {
        return this.orderTargetX;
    }

    /**
     * @return the signed vertical position of the order target
     */
    public int getOrderTargetY() {
        return this.orderTargetY;
    }

    /**
     * @return the {@code orders.dat} index of the secondary order
     */
    public int getSecondaryOrder() {
        return this.secondaryOrder;
    }

    /**
     * @return the movement state
     */
    public int getMovementState() {
        return this.movementState;
    }

    /**
     * @return the movement flags
     */
    public int getMovementFlags() {
        return this.movementFlags;
    }

    /**
     * @return the facing direction
     */
    public int getHeading() {
        return this.heading;
    }

    /**
     * @return the current speed
     */
    public int getCurrentSpeed() {
        return this.currentSpeed;
    }

    /**
     * @return the unsigned status flags
     */
    public long getStatus() {
        return this.status;
    }

    /**
     * @return {@link #UNION_WORDS}, {@link #UNION_UNIT} or {@link #UNION_SPRITE}
     */
    public int getUnionKind() {
        return this.unionKind;
    }

    /**
     * @return the four union words, the logical slot of the union unit ({@link #UNRESOLVED_UNIT} if unresolved), or the union sprite presence
     */
    public long getUnionValue() {
        return this.unionValue;
    }

    /**
     * @return the carrying flags
     */
    public int getCarryingFlags() {
        return this.carryingFlags;
    }

    /**
     * @return the remaining build time
     */
    public int getRemainingBuildTime() {
        return this.remainingBuildTime;
    }
}
