package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.combat.ScrShieldLayer;
import org.fogofwarlabs.sc4j.scr.game.movement.*;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainRegions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds one game unit: its identity, position and vitals, status, movement, orders, production, resources, transport
 * and hangar state, status effects and its links to other game objects.
 * <p>
 * The SC:R unit is the engine {@link org.fogofwarlabs.sc4j.engine.entity.Unit} of its slot, so the engine systems and hooks take it as
 * an engine unit. The position is the engine position. The native owner BYTE and unit type WORD are the stores that EUD and the native
 * tables address ({@link #getOwnerIndex()}, {@link #getUnitId()}); each of their setters also sets the engine owner and type, the
 * game's player of the owner BYTE ({@link UnitPool#getPlayer(int)}) and the SC:R identity of the unit type WORD, so the engine fields
 * always name the native values.
 * <p>
 * A {@link Unit} is one persistent slot of its {@link UnitPool}: the slot outlives the individual units, and a partial initialization keeps the
 * fields it does not touch. Width-specific setters retain the low BYTE or WORD; coordinates are signed and speeds use fixed-point integer arithmetic.
 * Allocation, generation and recycling belong to the owning {@link UnitPool}, over the engine unit pool of the game ({@link UnitPoolLayout})
 * whose slots are the units: the slot index is the entity index ({@link #getIndex()}) and the generation is kept by the pool. The unit type, the
 * owner, the status and path collision flags, the vitals, the order, combat, status, build, movement and cargo state, the flingy motion, the spare
 * fields and the skin, the links to other units and to the sprites, sprite effects and orders of the game, the computer player's record, the
 * scalar fields of the native union and the status timers are columns of that pool ({@link UnitPool#getColumns()}): the holders
 * {@link UnitBaseState}, {@link UnitVitals}, {@link UnitOrderState}, {@link UnitCombatState}, {@link UnitStatusState}, {@link UnitBuildState},
 * {@link UnitMovementState}, {@link UnitCargoState}, {@link FlingyMotion}, {@link UnitSpareState}, {@link UnitLinks}, {@link UnitObjectLinks},
 * {@link ComputerUnitRecord} and {@link UnitStatusTimers} and the SC:R systems of the native union define them, and the local interface bytes (the
 * alert mark and the local event bytes) are columns of the pool that follow the local player ({@link UnitInterfaceState}). The accessors
 * read and write the columns; a link to a unit holds the slot index of the linked unit, so a unit links only units of its own pool, a link to a
 * sprite, sprite effect or order holds its entity index in the pool of its kind the unit pool is bound to, and the computer record holds its kind
 * and index in the record pools the unit pool is bound to ({@link ComputerUnitRecord#encodeReference}). The order type follows the primary order
 * column ({@link #getOrderType()}).
 */
public final class Unit extends org.fogofwarlabs.sc4j.engine.entity.Unit implements FlingyEntity {
    /**
     * The number of build queue slots; the queue index wraps around at this count.
     */
    public static final int BUILD_QUEUE_SLOTS = 5;
    /**
     * The number of loaded-unit handle slots of a transport or Bunker.
     */
    public static final int LOADED_UNIT_SLOTS = 8;
    /**
     * The number of Acid Spore timer slots.
     */
    public static final int ACID_SPORE_SLOTS = 9;
    /**
     * The number of hangar lists of a Carrier or Reaver: inside and outside ({@link #getFirstHangarUnit(boolean)}).
     */
    public static final int HANGAR_LIST_COUNT = 2;
    /**
     * The user action flag a finished order sets when it activates the next queued order; the end of a no-break iscript
     * section activates the queue again while it is set.
     */
    public static final int USER_ACTION_ORDER_DONE = 0x1;
    /**
     * The user action flag of a unit that received a player command; the movement clears it when it starts the next path
     * (delaying an iscript-controlled unit by a random number of frames) or makes the unit immovable.
     */
    public static final int USER_ACTION_COMMANDED = 0x2;
    /**
     * The user action flag of a unit killed without a visible death: the death routine hides it first.
     */
    public static final int USER_ACTION_HIDE_ON_DEATH = 0x4;
    /**
     * The main order timer, the low byte of the cooldown timers ({@link #getCooldownTimers()}).
     */
    public static final int ORDER_TIMER_MASK = 0xFF;
    /**
     * Adding this to the hit points, which have eight fraction bits, before the shift by {@code 8} rounds them up to whole points.
     */
    public static final int HIT_POINT_ROUNDING = 0xFF;
    /**
     * The position of the ground weapon cooldown byte in the cooldown timers ({@link #getCooldownTimers()}).
     */
    public static final int GROUND_COOLDOWN_SHIFT = 8;
    /**
     * The ground weapon cooldown byte of the cooldown timers.
     */
    public static final int GROUND_COOLDOWN_MASK = 0xFF << GROUND_COOLDOWN_SHIFT;
    /**
     * The position of the air weapon cooldown byte in the cooldown timers.
     */
    public static final int AIR_COOLDOWN_SHIFT = 16;
    /**
     * The air weapon cooldown byte of the cooldown timers.
     */
    public static final int AIR_COOLDOWN_MASK = 0xFF << AIR_COOLDOWN_SHIFT;
    /**
     * The position of the spell cooldown byte in the cooldown timers.
     */
    public static final int SPELL_COOLDOWN_SHIFT = 24;
    /**
     * The spell cooldown byte of the cooldown timers.
     */
    public static final int SPELL_COOLDOWN_MASK = 0xFF << SPELL_COOLDOWN_SHIFT;
    /**
     * The order signal bit ({@link #getOrderSignal()}) the iscript sets when the scripted action of the order ends: a
     * Scarab or Spider Mine explosion, a door, trap or warp animation, a turret attack.
     */
    public static final int ORDER_SIGNAL_ACTION_DONE = 0x1;
    /**
     * The order signal bit the iscript sets when a spell cast or a missile launch ends.
     */
    public static final int ORDER_SIGNAL_CAST_DONE = 0x2;
    /**
     * The order signal bit the iscript sets when a cloak, burrow, morph or merge animation ends.
     */
    public static final int ORDER_SIGNAL_ANIMATION_DONE = 0x4;
    /**
     * The order signal bit the iscript sets when the lift-off or landing animation of a building ends.
     */
    public static final int ORDER_SIGNAL_LIFT_DONE = 0x10;
    /**
     * The number of extension bits of each loaded-unit handle slot ({@link #getLoadedUnitHandleExtensionBits()}).
     */
    public static final int LOADED_HANDLE_EXTENSION_BITS = 2;
    /**
     * The extension bits of one loaded-unit handle slot, before the shift to its slot; they become handle bits {@code 16} and {@code 17}.
     */
    public static final int LOADED_HANDLE_EXTENSION_MASK = 0x3;
    /**
     * The detection flags of a cloaked unit that no player has detected yet: only the high marker bit is set.
     */
    public static final int DETECTION_FLAGS_UNDETECTED = 0x80000000;
    /**
     * The primary order state ({@link #getPrimaryOrderState()}) of a unit whose Die order has run: the unit is dead,
     * plays its death animation or waits for removal, and commands, selections and searches skip it.
     */
    public static final int DIE_STATE_DESTROYED = 1;

    /**
     * The first build queue slot ({@link #getBuildQueueUnitType(int)}).
     */
    public static final int FIRST_QUEUE_SLOT = 0;
    /**
     * The second build queue slot.
     */
    public static final int SECOND_QUEUE_SLOT = 1;
    /**
     * The third build queue slot.
     */
    public static final int THIRD_QUEUE_SLOT = 2;
    /**
     * The fourth build queue slot.
     */
    public static final int FOURTH_QUEUE_SLOT = 3;
    /**
     * The fifth build queue slot.
     */
    public static final int FIFTH_QUEUE_SLOT = 4;

    /**
     * The larva placement side whose count shares the resource amount WORD.
     */
    public static final int LARVA_SIDE_LEFT = 0;
    /**
     * The upper larva placement side.
     */
    public static final int LARVA_SIDE_UPPER = 1;
    /**
     * The right larva placement side.
     */
    public static final int LARVA_SIDE_RIGHT = 2;
    /**
     * The lower larva placement side.
     */
    public static final int LARVA_SIDE_LOWER = 3;

    /**
     * The bit position of the rank increase byte in the classic event bytes ({@link #getClassicEventBytes()}).
     */
    private static final int RANK_INCREASE_SHIFT = 16;
    /**
     * The masks of a BYTE and a WORD field.
     */
    private static final int BYTE_MASK = 0xFF;
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The multiplier of the state hash.
     */
    private static final int STATE_HASH_MULTIPLIER = 31;
    /**
     * The high byte of a WORD.
     */
    private static final int HIGH_BYTE_MASK = 0xFF00;
    /**
     * The lowest speed of any other unit with a speed modifier.
     */
    private static final int MINIMUM_UPGRADED_SPEED = 0x355;

    /**
     * Returns the SC:R unit an engine system or hook was given: the SC:R mod pools its units itself, so every engine unit of an SC:R game is one.
     *
     * @param unit the engine unit
     * @return the same unit as an SC:R unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    public static @NotNull Unit of(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        if (!(unit instanceof Unit scrUnit)) {
            throw Exceptions.newIllegalArgumentException("Not an SC:R unit: {0}", unit);
        }

        return scrUnit;
    }


    private final @NotNull UnitPool pool;

    /**
     * Creates a {@link Unit} instance for one persistent slot of its pool, or for the pool's stand-in unit ({@link UnitPool#acquireScratch()}).
     *
     * @param pool  the owning pool, which creates every slot
     * @param index the positive slot index assigned by the owning pool, or {@code 0} for the stand-in unit
     * @throws IllegalArgumentException if the slot index is negative
     */
    Unit(@NotNull UnitPool pool, int index) {
        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("Unit pool index must not be negative: {0}", index);
        }

        super(index);

        this.pool = pool;
    }

    /**
     * @return the slot's generation BYTE, which the owning {@link UnitPool} advances and replaces
     */
    int getGeneration() {
        return this.pool.getGeneration(this.getIndex());
    }

    /**
     * Sets the slot's generation BYTE.
     *
     * @param value the generation, truncated to a BYTE
     */
    void setGeneration(int value) {
        this.pool.setGeneration(this.getIndex(), value);
    }

    /**
     * @return the native unit type WORD, the {@code units.dat} entry of the unit type or any value EUD wrote
     */
    public int getUnitId() {
        return this.pool.getUnitTypes().get(this.getIndex());
    }

    /**
     * Sets the native unit type WORD. A unit in the engine unit lifecycle changes its engine type there ({@link UnitPool#changeType}): to the
     * content type of the value, a {@code units.dat} entry or a unit type added after them, or to no type for a value without one, which the
     * unit keeps as its native type WORD. A unit outside the lifecycle gets the engine type of its value when the pool announces it
     * ({@link UnitPool#commitInitializedUnit}).
     *
     * @param value the unit type, truncated to a WORD
     */
    public void setUnitId(int value) {
        int unitId = value & WORD_MASK;

        this.pool.getUnitTypes().set(this.getIndex(), unitId);

        if (this.isInGame()) {
            this.pool.changeType(this, unitId);
        }
    }

    /**
     * @return the native owner BYTE: the player slot of the owner, or any value EUD wrote
     */
    public int getOwnerIndex() {
        return this.pool.getOwners().get(this.getIndex());
    }

    /**
     * Sets the native owner BYTE. A unit in the engine unit lifecycle changes its engine owner there ({@link UnitPool#transferOwner}) to the
     * game's player of the slot, or to no player for a BYTE the game has no player for ({@link UnitPool#getPlayer(int)}); a unit outside the
     * lifecycle gets its engine owner when the pool announces it ({@link UnitPool#commitInitializedUnit}).
     *
     * @param value the owner player slot, truncated to a BYTE
     */
    public void setOwnerIndex(int value) {
        int owner = value & BYTE_MASK;

        this.pool.getOwners().set(this.getIndex(), owner);

        if (this.isInGame()) {
            this.pool.transferOwner(this, this.pool.getPlayer(owner));
        }
    }

    /**
     * @return the unit type before the last morph or transformation
     */
    public int getPreviousUnitType() {
        return this.pool.getPreviousUnitTypes().get(this.getIndex());
    }

    /**
     * Sets the unit type before the last morph or transformation.
     *
     * @param value the previous unit type ID
     */
    public void setPreviousUnitType(int value) {
        this.pool.getPreviousUnitTypes().set(this.getIndex(), value);
    }

    /**
     * @return the unit's sprite, or {@code null} if it has none
     */
    public @Nullable Sprite getSpriteOrNull() {
        return this.readObjectLink(this.pool.getSprites(), this.pool.getSpriteLinkTargets());
    }

    /**
     * Returns the sprite of a unit that must have one.
     *
     * @return the unit's sprite
     * @throws IllegalStateException if the unit has no sprite
     */
    public @NotNull Sprite requireSprite() {
        Sprite sprite = this.getSpriteOrNull();

        if (sprite == null) {
            throw Exceptions.newIllegalStateException("Unit {0} has no sprite.", this.getIndex());
        }

        return sprite;
    }

    /**
     * Sets the unit's sprite.
     *
     * @param sprite the sprite, or {@code null}
     * @throws IllegalStateException    if the sprite is not {@code null} and the unit pool is not bound to a sprite pool
     * @throws IllegalArgumentException if the sprite is not in the sprite pool the unit pool is bound to
     */
    public void setSprite(@Nullable Sprite sprite) {
        this.writeObjectLink(this.pool.getSprites(), this.pool.getSpriteLinkTargets(), sprite);
    }

    /**
     * Reads a link of this unit to another unit of its pool: the unit of the slot that the link column holds for this unit ({@link UnitLinks}).
     *
     * @param links the link column
     * @return the unit of the linked slot, or {@code null} for none
     */
    private @Nullable Unit readLink(@NotNull IntColumn links) {
        return this.pool.findSlot(links.get(this.getIndex()));
    }

    /**
     * Writes a link of this unit to another unit as the slot index of that unit, {@code 0} for none ({@link UnitLinks}).
     *
     * @param links the link column
     * @param unit  the linked unit, or {@code null} for none
     * @throws IllegalArgumentException if the linked unit belongs to another pool
     */
    private void writeLink(@NotNull IntColumn links, @Nullable Unit unit) {
        if (unit != null && unit.pool != this.pool) {
            throw Exceptions.newIllegalArgumentException("Unit {0} of another pool cannot be linked to unit {1}.", unit.getIndex(), this.getIndex());
        }

        links.set(this.getIndex(), unit == null ? 0 : unit.getIndex());
    }

    /**
     * Reads a link of this unit to an object of another kind: the object of the slot that the link column holds for this unit
     * ({@link UnitObjectLinks}).
     *
     * @param <E>     the entity type of the linked objects
     * @param links   the link column
     * @param targets the pool the links resolve through
     * @return the object of the linked slot, or {@code null} for none
     * @throws IllegalStateException if the link names an object and the unit pool is not bound to a pool of its kind
     */
    private <E extends Entity> @Nullable E readObjectLink(@NotNull IntColumn links, @NotNull LinkTargetPool<E> targets) {
        return targets.find(links.get(this.getIndex()));
    }

    /**
     * Writes a link of this unit to an object of another kind as the entity index of that object, {@link UnitObjectLinks#NONE} for none.
     *
     * @param <E>     the entity type of the linked objects
     * @param links   the link column
     * @param targets the pool the links resolve through
     * @param object  the linked object, or {@code null} for none
     * @throws IllegalStateException    if the object is not {@code null} and the unit pool is not bound to a pool of its kind
     * @throws IllegalArgumentException if the object is not in the pool the unit pool is bound to
     */
    private <E extends Entity> void writeObjectLink(@NotNull IntColumn links, @NotNull LinkTargetPool<E> targets, @Nullable E object) {
        links.set(this.getIndex(), targets.indexOf(object));
    }

    /**
     * @return the subunit (for example a turret), or {@code null}
     */
    public @Nullable Unit getSubunit() {
        return this.readLink(this.pool.getSubunits());
    }

    /**
     * Sets the subunit.
     *
     * @param subunit the subunit, or {@code null}
     * @throws IllegalArgumentException if the subunit belongs to another pool
     */
    public void setSubunit(@Nullable Unit subunit) {
        this.writeLink(this.pool.getSubunits(), subunit);
    }

    /**
     * @return the parent unit of a subunit, or {@code null}
     */
    public @Nullable Unit getParentUnit() {
        return this.readLink(this.pool.getParentUnits());
    }

    /**
     * Returns the parent unit of a unit that must have one, such as the Bunker of a unit inside it.
     *
     * @return the parent unit
     * @throws IllegalStateException if the unit has no parent unit
     */
    public @NotNull Unit requireParentUnit() {
        Unit parentUnit = this.getParentUnit();

        if (parentUnit == null) {
            throw Exceptions.newIllegalStateException("Unit {0} has no parent unit.", this.getIndex());
        }

        return parentUnit;
    }

    /**
     * Sets the parent unit of a subunit.
     *
     * @param parentUnit the parent unit, or {@code null}
     * @throws IllegalArgumentException if the parent unit belongs to another pool
     */
    public void setParentUnit(@Nullable Unit parentUnit) {
        this.writeLink(this.pool.getParentUnits(), parentUnit);
    }


    /**
     * Sets the x coordinate of the engine position.
     *
     * @param value the x coordinate in pixels, truncated to a signed WORD
     */
    public void setPositionX(int value) {
        this.setPosition((short) value, this.getPositionY());
    }

    /**
     * Sets the y coordinate of the engine position.
     *
     * @param value the y coordinate in pixels, truncated to a signed WORD
     */
    public void setPositionY(int value) {
        this.setPosition(this.getPositionX(), (short) value);
    }

    /**
     * @return the flingy motion columns of the entity's pool
     */
    @Override
    public @NotNull FlingyMotion getFlingyMotion() {
        return this.pool.getFlingyMotion();
    }

    /**
     * Sets the movement control, narrowed to its native BYTE.
     *
     * @param movementControl the movement control, truncated to eight bits
     */
    @Override
    public void setMovementControl(int movementControl) {
        FlingyEntity.super.setMovementControl(movementControl & BYTE_MASK);
    }

    /**
     * Sets the movement flags, narrowed to its native BYTE.
     *
     * @param movementFlags the movement flags, truncated to eight bits
     */
    @Override
    public void setMovementFlags(int movementFlags) {
        FlingyEntity.super.setMovementFlags(movementFlags & BYTE_MASK);
    }

    /**
     * Sets the direction the object faces, narrowed to its native BYTE.
     *
     * @param heading the direction the object faces, truncated to eight bits
     */
    @Override
    public void setHeading(int heading) {
        FlingyEntity.super.setHeading(heading & BYTE_MASK);
    }

    /**
     * Sets the direction the object turns to, narrowed to its native BYTE.
     *
     * @param targetHeading the direction the object turns to, truncated to eight bits
     */
    @Override
    public void setTargetHeading(int targetHeading) {
        FlingyEntity.super.setTargetHeading(targetHeading & BYTE_MASK);
    }

    /**
     * Sets the turn rate, narrowed to its native BYTE.
     *
     * @param turnRate the turn rate, truncated to eight bits
     */
    @Override
    public void setTurnRate(int turnRate) {
        FlingyEntity.super.setTurnRate(turnRate & BYTE_MASK);
    }

    /**
     * Sets the direction the object moves in, narrowed to its native BYTE.
     *
     * @param movementDirection the direction the object moves in, truncated to eight bits
     */
    @Override
    public void setMovementDirection(int movementDirection) {
        FlingyEntity.super.setMovementDirection(movementDirection & BYTE_MASK);
    }

    /**
     * Sets the direction toward the current waypoint, narrowed to its native BYTE.
     *
     * @param desiredMovementDirection the direction toward the current waypoint, truncated to eight bits
     */
    @Override
    public void setDesiredMovementDirection(int desiredMovementDirection) {
        FlingyEntity.super.setDesiredMovementDirection(desiredMovementDirection & BYTE_MASK);
    }

    /**
     * Sets the acceleration per frame, narrowed to its native WORD.
     *
     * @param acceleration the acceleration, fixed-point with eight fraction bits, truncated to sixteen bits
     */
    @Override
    public void setAcceleration(int acceleration) {
        FlingyEntity.super.setAcceleration(acceleration & WORD_MASK);
    }

    /**
     * Sets the horizontal map position of the movement destination, narrowed to its native WORD.
     *
     * @param movementDestinationX the horizontal map position of the movement destination, truncated to sixteen bits
     */
    @Override
    public void setMovementDestinationX(int movementDestinationX) {
        FlingyEntity.super.setMovementDestinationX(movementDestinationX & WORD_MASK);
    }

    /**
     * Sets the vertical map position of the movement destination, narrowed to its native WORD.
     *
     * @param movementDestinationY the vertical map position of the movement destination, truncated to sixteen bits
     */
    @Override
    public void setMovementDestinationY(int movementDestinationY) {
        FlingyEntity.super.setMovementDestinationY(movementDestinationY & WORD_MASK);
    }

    /**
     * Sets the horizontal map position of the current waypoint, narrowed to its native WORD.
     *
     * @param movementWaypointX the horizontal map position of the current waypoint, truncated to sixteen bits
     */
    @Override
    public void setMovementWaypointX(int movementWaypointX) {
        FlingyEntity.super.setMovementWaypointX(movementWaypointX & WORD_MASK);
    }

    /**
     * Sets the vertical map position of the current waypoint, narrowed to its native WORD.
     *
     * @param movementWaypointY the vertical map position of the current waypoint, truncated to sixteen bits
     */
    @Override
    public void setMovementWaypointY(int movementWaypointY) {
        FlingyEntity.super.setMovementWaypointY(movementWaypointY & WORD_MASK);
    }

    /**
     * Sets the horizontal map position the object turns to when it stands on its waypoint, narrowed to its native WORD.
     *
     * @param directionTargetX the horizontal map position the object turns to when it stands on its waypoint, truncated to sixteen bits
     */
    @Override
    public void setDirectionTargetX(int directionTargetX) {
        FlingyEntity.super.setDirectionTargetX(directionTargetX & WORD_MASK);
    }

    /**
     * Sets the vertical map position the object turns to when it stands on its waypoint, narrowed to its native WORD.
     *
     * @param directionTargetY the vertical map position the object turns to when it stands on its waypoint, truncated to sixteen bits
     */
    @Override
    public void setDirectionTargetY(int directionTargetY) {
        FlingyEntity.super.setDirectionTargetY(directionTargetY & WORD_MASK);
    }

    /**
     * @return the order type of the primary order, or {@code null} for an order byte outside {@code orders.dat}
     */
    public @Nullable OrderType getOrderType() {
        return ScrNativeIds.orderOf(this.getPrimaryOrder());
    }

    /**
     * @return the horizontal map position of the order target
     */
    public int getOrderTargetX() {
        return this.pool.getOrderTargetXs().get(this.getIndex());
    }

    /**
     * @return the vertical map position of the order target
     */
    public int getOrderTargetY() {
        return this.pool.getOrderTargetYs().get(this.getIndex());
    }

    /**
     * Sets the horizontal map position of the order target, narrowed to its native WORD.
     *
     * @param orderTargetX the horizontal map position of the order target, truncated to sixteen bits
     */
    public void setOrderTargetX(int orderTargetX) {
        this.pool.getOrderTargetXs().set(this.getIndex(), orderTargetX & WORD_MASK);
    }

    /**
     * Sets the vertical map position of the order target, narrowed to its native WORD.
     *
     * @param orderTargetY the vertical map position of the order target, truncated to sixteen bits
     */
    public void setOrderTargetY(int orderTargetY) {
        this.pool.getOrderTargetYs().set(this.getIndex(), orderTargetY & WORD_MASK);
    }

    /**
     * @return the hit points DWORD in units of {@code 1/256}
     */
    public int getHitPoints() {
        return this.pool.getHitPoints().get(this.getIndex());
    }

    /**
     * Sets the hit points.
     *
     * @param hitPoints the hit points in units of {@code 1/256}
     */
    public void setHitPoints(int hitPoints) {
        this.pool.getHitPoints().set(this.getIndex(), hitPoints);
    }

    /**
     * @return the shield points DWORD in units of {@code 1/256}, the points of the shield damage layer ({@link ScrShieldLayer})
     */
    public int getShieldPoints() {
        return this.pool.getShieldPoints().get(this.getIndex());
    }

    /**
     * Sets the shield points DWORD, keeping all {@code 32} bits.
     *
     * @param shieldPoints the shield points in units of {@code 1/256}
     */
    public void setShieldPoints(int shieldPoints) {
        this.pool.getShieldPoints().set(this.getIndex(), shieldPoints);
    }

    /**
     * @return the unsigned 16-bit energy value in units of {@code 1/256}, from {@code 0} through {@code 65535}
     */
    public int getEnergy() {
        return this.pool.getEnergies().get(this.getIndex());
    }

    /**
     * Sets the low {@code 16} bits as energy in units of {@code 1/256} without clamping to the unit's maximum.
     * <p>
     * This assignment does not redraw images, spend energy or run ability effects.
     *
     * @param value the energy value narrowed to an unsigned 16-bit word
     */
    public void setEnergy(int value) {
        this.pool.getEnergies().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * Returns the previous hit points WORD: {@code 1} from the storage initializer, the previous hit points (at least {@code 1}) once the unit
     * morphs, which a canceled Zerg building restores to its Drone.
     *
     * @return the previous hit points
     */
    public int getPreviousVisibleHitPoints() {
        return this.pool.getPreviousVisibleHitPoints().get(this.getIndex());
    }

    /**
     * Sets the previous hit points.
     *
     * @param value the previous hit points, truncated to a WORD
     */
    public void setPreviousVisibleHitPoints(int value) {
        this.pool.getPreviousVisibleHitPoints().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the number of damage overlays shown on the unit
     */
    public int getDamageOverlayCount() {
        return this.pool.getDamageOverlayCounts().get(this.getIndex());
    }

    /**
     * Sets the number of damage overlays shown on the unit.
     *
     * @param value the overlay count, truncated to a BYTE
     */
    public void setDamageOverlayCount(int value) {
        this.pool.getDamageOverlayCounts().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the unsigned 16-bit removal timer, {@code 0} when the unit is not timed
     */
    public int getRemainingLifetime() {
        return this.pool.getRemainingLifetimes().get(this.getIndex());
    }

    /**
     * Sets the removal timer.
     *
     * @param value the remaining frames, truncated to a WORD
     */
    public void setRemainingLifetime(int value) {
        this.pool.getRemainingLifetimes().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the kill count integer; left out of the SC:R unit hash ({@link #computeStateHash(long)})
     */
    public int getKillCount() {
        return this.pool.getKillCounts().get(this.getIndex());
    }

    /**
     * Sets the kill count.
     *
     * @param value the kill count integer, kept without narrowing
     */
    public void setKillCount(int value) {
        this.pool.getKillCounts().set(this.getIndex(), value);
    }

    /**
     * @return the player that last attacked the unit
     */
    public int getLastAttackingPlayer() {
        return this.pool.getLastAttackingPlayers().get(this.getIndex());
    }

    /**
     * Sets the player that last attacked the unit.
     *
     * @param value the player ID, truncated to a BYTE
     */
    public void setLastAttackingPlayer(int value) {
        this.pool.getLastAttackingPlayers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the wireframe randomizer that permutes the damage colors of the wireframe parts
     */
    public int getWireframeRandomizer() {
        return this.pool.getWireframeRandomizers().get(this.getIndex());
    }

    /**
     * Sets the wireframe randomizer.
     *
     * @param value the randomizer, truncated to a BYTE
     */
    public void setWireframeRandomizer(int value) {
        this.pool.getWireframeRandomizers().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the unit status flags ({@link UnitStatusFlags}), distinct from the CHK flags
     */
    public int getStatus() {
        return this.pool.getStatuses().get(this.getIndex());
    }

    /**
     * Sets all {@code 32} status flag bits without validating their combination.
     * <p>
     * This assignment does not update movement, visibility or accounting, and does not retire the unit. A unit under construction in the engine
     * unit lifecycle whose status gains {@link UnitStatusFlags#COMPLETED} is completed there ({@link UnitPool#completeConstruction}); a complete
     * unit whose status loses it, a morph or a rebuilt structure, is under construction there again ({@link UnitPool#restartConstruction}).
     *
     * @param value the complete status flag word
     */
    public void setStatus(int value) {
        this.pool.getStatuses().set(this.getIndex(), value);

        boolean completed = (value & UnitStatusFlags.COMPLETED) != 0;
        UnitLifecycleState state = this.getLifecycleState();

        if (completed && state == UnitLifecycleState.UNDER_CONSTRUCTION) {
            this.pool.completeConstruction(this);
        } else if (!completed && state == UnitLifecycleState.COMPLETE) {
            this.pool.restartConstruction(this);
        }
    }

    /**
     * @return the user action flags (for example {@link #USER_ACTION_HIDE_ON_DEATH})
     */
    public int getUserActionFlags() {
        return this.pool.getUserActionFlags().get(this.getIndex());
    }

    /**
     * Sets the user action flags.
     *
     * @param value the flags, truncated to a BYTE
     */
    public void setUserActionFlags(int value) {
        this.pool.getUserActionFlags().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the number of queued orders shown with a highlighted target
     */
    public int getHighlightedOrderCount() {
        return this.pool.getHighlightedOrderCounts().get(this.getIndex());
    }

    /**
     * Sets the number of queued orders shown with a highlighted target.
     *
     * @param value the count, truncated to a BYTE
     */
    public void setHighlightedOrderCount(int value) {
        this.pool.getHighlightedOrderCounts().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the unsigned button-set ID, including the synthetic construction sets {@code 231} and {@code 232}
     */
    public int getCurrentButtonSet() {
        return this.pool.getCurrentButtonSets().get(this.getIndex());
    }

    /**
     * Sets the current command-panel button set without changing the unit type.
     *
     * @param value the button-set ID, truncated to a WORD
     */
    public void setCurrentButtonSet(int value) {
        this.pool.getCurrentButtonSets().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the frames elapsed in the current status timer cycle
     */
    public int getStatusCycleElapsed() {
        return this.pool.getStatusCycleElapsedFrames().get(this.getIndex());
    }

    /**
     * Sets the frames elapsed in the current status timer cycle.
     *
     * @param value the elapsed frames, truncated to a BYTE
     */
    public void setStatusCycleElapsed(int value) {
        this.pool.getStatusCycleElapsedFrames().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the frames until the next visibility update of the unit
     */
    public int getVisibilityUpdateCountdown() {
        return this.pool.getVisibilityUpdateCountdowns().get(this.getIndex());
    }

    /**
     * Sets the frames until the next visibility update of the unit.
     *
     * @param value the countdown, truncated to a BYTE
     */
    public void setVisibilityUpdateCountdown(int value) {
        this.pool.getVisibilityUpdateCountdowns().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the players that detect this cloaked unit; the minimap draws a cloaked unit only for them
     */
    public int getDetectionFlags() {
        return this.pool.getDetectionFlags().get(this.getIndex());
    }

    /**
     * Sets the players that detect this cloaked unit.
     *
     * @param value the player bit set
     */
    public void setDetectionFlags(int value) {
        this.pool.getDetectionFlags().set(this.getIndex(), value);
    }

    /**
     * @return the cloaking counter
     */
    public int getCloakCounter() {
        return this.pool.getCloakCounters().get(this.getIndex());
    }

    /**
     * Sets the cloaking counter.
     *
     * @param value the counter, truncated to a BYTE
     */
    public void setCloakCounter(int value) {
        this.pool.getCloakCounters().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the players whose Parasite is on the unit
     */
    public int getParasiteFlags() {
        return this.pool.getParasiteFlags().get(this.getIndex());
    }

    /**
     * Sets the players whose Parasite is on the unit.
     *
     * @param value the player bit set, truncated to a BYTE
     */
    public void setParasiteFlags(int value) {
        this.pool.getParasiteFlags().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the blindness state, shown as "Blind"
     */
    public int getBlindnessState() {
        return this.pool.getBlindnessStates().get(this.getIndex());
    }

    /**
     * Sets the blindness state.
     *
     * @param value the state, truncated to a BYTE
     */
    public void setBlindnessState(int value) {
        this.pool.getBlindnessStates().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the flingy type that drives the unit's movement
     */
    public int getFlingyType() {
        return this.pool.getFlingyTypes().get(this.getIndex());
    }

    /**
     * Sets the flingy type, and the engine motion profile of the entry ({@link #getMotionProfile()}, {@code null} outside {@code flingy.dat}).
     *
     * @param value the flingy type ID, truncated to a WORD
     */
    public void setFlingyType(int value) {
        this.pool.getFlingyTypes().set(this.getIndex(), value & WORD_MASK);

        this.setMotionProfileEntry(this.getFlingyType());
    }

    /**
     * @return the movement state byte
     */
    public int getMovementState() {
        return this.pool.getMovementStates().get(this.getIndex());
    }

    /**
     * Sets the movement state.
     *
     * @param value the movement state, truncated to a BYTE
     */
    public void setMovementState(int value) {
        this.pool.getMovementStates().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the unsigned speed increase byte (nonzero under a speed bonus)
     */
    public int getSpeedIncreaseByte() {
        return this.pool.getSpeedIncreaseBytes().get(this.getIndex());
    }

    /**
     * Sets the speed increase byte.
     *
     * @param value the byte, truncated to a BYTE
     */
    public void setSpeedIncreaseByte(int value) {
        this.pool.getSpeedIncreaseBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the unsigned speed decrease byte (nonzero under a slowing effect)
     */
    public int getSpeedDecreaseByte() {
        return this.pool.getSpeedDecreaseBytes().get(this.getIndex());
    }

    /**
     * Sets the speed decrease byte.
     *
     * @param value the byte, truncated to a BYTE
     */
    public void setSpeedDecreaseByte(int value) {
        this.pool.getSpeedDecreaseBytes().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the unit the movement follows, or {@code null}
     */
    public @Nullable Unit getMovementTargetUnit() {
        return this.readLink(this.pool.getMovementTargetUnits());
    }

    /**
     * Sets the unit the movement follows.
     *
     * @param movementTargetUnit the unit, or {@code null}
     * @throws IllegalArgumentException if the followed unit belongs to another pool
     */
    public void setMovementTargetUnit(@Nullable Unit movementTargetUnit) {
        this.writeLink(this.pool.getMovementTargetUnits(), movementTargetUnit);
    }

    /**
     * @return the frames until the movement destination is refreshed
     */
    public int getMovementDestinationCountdown() {
        return this.pool.getMovementDestinationCountdowns().get(this.getIndex());
    }

    /**
     * Sets the frames until the movement destination is refreshed.
     *
     * @param value the countdown, truncated to a BYTE
     */
    public void setMovementDestinationCountdown(int value) {
        this.pool.getMovementDestinationCountdowns().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the zero-based persistent path index, or {@code -1} for no path
     */
    public int getPathIndex() {
        return this.pool.getPathIndices().get(this.getIndex());
    }

    /**
     * Sets the path of the unit.
     *
     * @param pathIndex the zero-based path index, or {@code -1}
     */
    public void setPathIndex(int pathIndex) {
        this.pool.getPathIndices().set(this.getIndex(), pathIndex);
    }

    /**
     * @return the frames until the path is recalculated
     */
    public int getPathRecalculationCountdown() {
        return this.pool.getPathRecalculationCountdowns().get(this.getIndex());
    }

    /**
     * Sets the frames until the path is recalculated.
     *
     * @param value the countdown, truncated to a BYTE
     */
    public void setPathRecalculationCountdown(int value) {
        this.pool.getPathRecalculationCountdowns().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the path collision flags byte
     */
    public int getPathCollisionFlags() {
        return this.pool.getPathCollisionFlags().get(this.getIndex());
    }

    /**
     * Sets the path collision flags.
     *
     * @param value the flags, truncated to a BYTE
     */
    public void setPathCollisionFlags(int value) {
        this.pool.getPathCollisionFlags().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the left edge of the terrain collision box
     */
    public int getTerrainCollisionLeft() {
        return this.pool.getTerrainCollisionLefts().get(this.getIndex());
    }

    /**
     * Sets the left edge of the terrain collision box.
     *
     * @param value the edge, truncated to a WORD
     */
    public void setTerrainCollisionLeft(int value) {
        this.pool.getTerrainCollisionLefts().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the top edge of the terrain collision box
     */
    public int getTerrainCollisionTop() {
        return this.pool.getTerrainCollisionTops().get(this.getIndex());
    }

    /**
     * Sets the top edge of the terrain collision box.
     *
     * @param value the edge, truncated to a WORD
     */
    public void setTerrainCollisionTop(int value) {
        this.pool.getTerrainCollisionTops().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the right edge of the terrain collision box
     */
    public int getTerrainCollisionRight() {
        return this.pool.getTerrainCollisionRights().get(this.getIndex());
    }

    /**
     * Sets the right edge of the terrain collision box.
     *
     * @param value the edge, truncated to a WORD
     */
    public void setTerrainCollisionRight(int value) {
        this.pool.getTerrainCollisionRights().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the bottom edge of the terrain collision box
     */
    public int getTerrainCollisionBottom() {
        return this.pool.getTerrainCollisionBottoms().get(this.getIndex());
    }

    /**
     * Sets the bottom edge of the terrain collision box.
     *
     * @param value the edge, truncated to a WORD
     */
    public void setTerrainCollisionBottom(int value) {
        this.pool.getTerrainCollisionBottoms().set(this.getIndex(), value & WORD_MASK);
    }


    /**
     * @return the flyer repulsion flags: the countdown to the next turn (bits {@code 0-2}), bit {@code 3} and the adjustment index (bits {@code 4-7})
     */
    public int getRepulsionFlags() {
        return this.pool.getRepulsionFlags().get(this.getIndex());
    }

    /**
     * Sets the flyer repulsion flags.
     *
     * @param value the flags, truncated to a BYTE
     */
    public void setRepulsionFlags(int value) {
        this.pool.getRepulsionFlags().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the flyer repulsion direction, an eight-bit direction
     */
    public int getRepulsionDirection() {
        return this.pool.getRepulsionDirections().get(this.getIndex());
    }

    /**
     * Sets the flyer repulsion direction.
     *
     * @param value the direction, truncated to a BYTE
     */
    public void setRepulsionDirection(int value) {
        this.pool.getRepulsionDirections().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the horizontal cell of the flyer repulsion grid the unit is counted in
     */
    public int getRepulsionCellX() {
        return this.pool.getRepulsionCellXs().get(this.getIndex());
    }

    /**
     * Sets the horizontal cell of the flyer repulsion grid.
     *
     * @param value the cell, truncated to a BYTE
     */
    public void setRepulsionCellX(int value) {
        this.pool.getRepulsionCellXs().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the vertical cell of the flyer repulsion grid the unit is counted in
     */
    public int getRepulsionCellY() {
        return this.pool.getRepulsionCellYs().get(this.getIndex());
    }

    /**
     * Sets the vertical cell of the flyer repulsion grid.
     *
     * @param value the cell, truncated to a BYTE
     */
    public void setRepulsionCellY(int value) {
        this.pool.getRepulsionCellYs().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the index of the left edge of the unit in the horizontal sorted edge list of the unit finder
     */
    public int getMinimumHorizontalEdgeIndex() {
        return this.pool.getMinimumHorizontalEdgeIndices().get(this.getIndex());
    }

    /**
     * Sets the index of the left edge of the unit in the horizontal sorted edge list.
     *
     * @param minimumHorizontalEdgeIndex the edge index
     */
    public void setMinimumHorizontalEdgeIndex(int minimumHorizontalEdgeIndex) {
        this.pool.getMinimumHorizontalEdgeIndices().set(this.getIndex(), minimumHorizontalEdgeIndex);
    }

    /**
     * @return the index of the right edge of the unit in the horizontal sorted edge list of the unit finder
     */
    public int getMaximumHorizontalEdgeIndex() {
        return this.pool.getMaximumHorizontalEdgeIndices().get(this.getIndex());
    }

    /**
     * Sets the index of the right edge of the unit in the horizontal sorted edge list.
     *
     * @param maximumHorizontalEdgeIndex the edge index
     */
    public void setMaximumHorizontalEdgeIndex(int maximumHorizontalEdgeIndex) {
        this.pool.getMaximumHorizontalEdgeIndices().set(this.getIndex(), maximumHorizontalEdgeIndex);
    }

    /**
     * @return the index of the top edge of the unit in the vertical sorted edge list of the unit finder
     */
    public int getMinimumVerticalEdgeIndex() {
        return this.pool.getMinimumVerticalEdgeIndices().get(this.getIndex());
    }

    /**
     * Sets the index of the top edge of the unit in the vertical sorted edge list.
     *
     * @param minimumVerticalEdgeIndex the edge index
     */
    public void setMinimumVerticalEdgeIndex(int minimumVerticalEdgeIndex) {
        this.pool.getMinimumVerticalEdgeIndices().set(this.getIndex(), minimumVerticalEdgeIndex);
    }

    /**
     * @return the index of the bottom edge of the unit in the vertical sorted edge list of the unit finder
     */
    public int getMaximumVerticalEdgeIndex() {
        return this.pool.getMaximumVerticalEdgeIndices().get(this.getIndex());
    }

    /**
     * Sets the index of the bottom edge of the unit in the vertical sorted edge list.
     *
     * @param maximumVerticalEdgeIndex the edge index
     */
    public void setMaximumVerticalEdgeIndex(int maximumVerticalEdgeIndex) {
        this.pool.getMaximumVerticalEdgeIndices().set(this.getIndex(), maximumVerticalEdgeIndex);
    }

    /**
     * Returns the index of the leading edge of the unit in one sorted edge list.
     *
     * @param horizontal {@code true} for the horizontal list, {@code false} for the vertical list
     * @return the index of the left or top edge
     */
    public int getMinimumEdgeIndex(boolean horizontal) {
        return horizontal ? this.getMinimumHorizontalEdgeIndex() : this.getMinimumVerticalEdgeIndex();
    }

    /**
     * Returns the index of the trailing edge of the unit in one sorted edge list.
     *
     * @param horizontal {@code true} for the horizontal list, {@code false} for the vertical list
     * @return the index of the right or bottom edge
     */
    public int getMaximumEdgeIndex(boolean horizontal) {
        return horizontal ? this.getMaximumHorizontalEdgeIndex() : this.getMaximumVerticalEdgeIndex();
    }


    /**
     * @return the {@code orders.dat} ID of the primary order
     */
    public int getPrimaryOrder() {
        return this.pool.getPrimaryOrders().get(this.getIndex());
    }

    /**
     * Sets the primary order; the order type follows it ({@link #getOrderType()}, {@code null} outside {@code orders.dat}).
     *
     * @param value the {@code orders.dat} ID, truncated to a BYTE
     */
    public void setPrimaryOrder(int value) {
        this.pool.getPrimaryOrders().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the state byte of the primary order
     */
    public int getPrimaryOrderState() {
        return this.pool.getPrimaryOrderStates().get(this.getIndex());
    }

    /**
     * Sets the state of the primary order.
     *
     * @param value the state, truncated to a BYTE
     */
    public void setPrimaryOrderState(int value) {
        this.pool.getPrimaryOrderStates().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the frames until the primary order runs again
     */
    public int getPrimaryOrderCountdown() {
        return this.pool.getPrimaryOrderCountdowns().get(this.getIndex());
    }

    /**
     * Sets the frames until the primary order runs again.
     *
     * @param value the countdown, truncated to a BYTE
     */
    public void setPrimaryOrderCountdown(int value) {
        this.pool.getPrimaryOrderCountdowns().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the {@code orders.dat} ID of the secondary order
     */
    public int getSecondaryOrder() {
        return this.pool.getSecondaryOrders().get(this.getIndex());
    }

    /**
     * Sets the secondary order and clears the secondary-order position DWORD.
     *
     * @param value the order ID in the low eight bits
     */
    public void setSecondaryOrder(int value) {
        this.pool.getSecondaryOrders().set(this.getIndex(), value & BYTE_MASK);
        this.pool.getSecondaryOrderPositions().set(this.getIndex(), 0);
    }

    /**
     * Sets only the secondary-order BYTE, as an EUD write and a saved game load do; the secondary-order position stays.
     *
     * @param value the order ID in the low eight bits
     */
    public void setSecondaryOrderByte(int value) {
        this.pool.getSecondaryOrders().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the state byte of the secondary order
     */
    public int getSecondaryOrderState() {
        return this.pool.getSecondaryOrderStates().get(this.getIndex());
    }

    /**
     * Sets the state of the secondary order.
     *
     * @param value the state, truncated to a BYTE
     */
    public void setSecondaryOrderState(int value) {
        this.pool.getSecondaryOrderStates().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the secondary-order position DWORD, cleared by {@link #setSecondaryOrder(int)}
     */
    public int getSecondaryOrderPosition() {
        return this.pool.getSecondaryOrderPositions().get(this.getIndex());
    }

    /**
     * Sets the secondary-order position DWORD.
     *
     * @param value the DWORD
     */
    public void setSecondaryOrderPosition(int value) {
        this.pool.getSecondaryOrderPositions().set(this.getIndex(), value);
    }

    /**
     * Returns the four classic event bytes. The unit initializer clears them, so they hold {@code 0} unless an EUD write stored a value; the
     * third byte is the rank increase ({@link #getRankIncrease()}).
     *
     * @return the classic event bytes
     */
    public int getClassicEventBytes() {
        return this.pool.getClassicEventBytes().get(this.getIndex());
    }

    /**
     * Sets the four classic event bytes.
     *
     * @param value the bytes as a little-endian DWORD
     */
    public void setClassicEventBytes(int value) {
        this.pool.getClassicEventBytes().set(this.getIndex(), value);
    }

    /**
     * Returns the rank increase, which the rank adds to the {@code units.dat} Sublabel.
     * <p>
     * Only the unit initializer (clears it), the EUD write and the classic-layout unit load write the byte; no game rule,
     * trigger action or map section sets it.
     *
     * @return the unsigned rank increase byte
     */
    public int getRankIncrease() {
        return this.getClassicEventBytes() >>> RANK_INCREASE_SHIFT & BYTE_MASK;
    }

    /**
     * @return the classic-layout unused byte
     */
    public int getClassicUnusedByte() {
        return this.pool.getClassicUnusedBytes().get(this.getIndex());
    }

    /**
     * Sets the classic unused byte.
     *
     * @param value the byte, truncated to a BYTE
     */
    public void setClassicUnusedByte(int value) {
        this.pool.getClassicUnusedBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * Returns the under-attack area mark: the local attack alert sets it to {@code 100} on every unit near an alerted one and suppresses a new alert
     * of a marked unit; each interface tick ({@code 100} ms) decrements it on every unit. The unit initializer clears it. It is local
     * interface state, a column of the machine's scope ({@link UnitInterfaceState#ALERT_MARK_COLUMN}).
     *
     * @return the mark, {@code 0} when unmarked
     */
    public int getAlertMark() {
        return this.pool.getAlertMarks().get(this.getIndex());
    }

    /**
     * Sets the under-attack area mark.
     *
     * @param value the mark in the low eight bits
     */
    public void setAlertMark(int value) {
        this.pool.getAlertMarks().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the order signal flags
     */
    public int getOrderSignal() {
        return this.pool.getOrderSignals().get(this.getIndex());
    }

    /**
     * Sets the order signal flags.
     *
     * @param orderSignal the order signal flags, truncated to a BYTE
     */
    public void setOrderSignal(int orderSignal) {
        this.pool.getOrderSignals().set(this.getIndex(), orderSignal & BYTE_MASK);
    }

    /**
     * @return the unit type of the order target (for example the building to construct), or {@code 228} for none
     */
    public int getOrderTargetUnitType() {
        return this.pool.getOrderTargetUnitTypes().get(this.getIndex());
    }

    /**
     * Sets the unit type of the order target.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setOrderTargetUnitType(int value) {
        this.pool.getOrderTargetUnitTypes().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the target unit of the current order, or {@code null} for a point target
     */
    public @Nullable Unit getOrderTargetUnit() {
        return this.readLink(this.pool.getOrderTargetUnits());
    }

    /**
     * Sets the target unit of the current order.
     *
     * @param orderTargetUnit the target unit, or {@code null} for a point target
     * @throws IllegalArgumentException if the target unit belongs to another pool
     */
    public void setOrderTargetUnit(@Nullable Unit orderTargetUnit) {
        this.writeLink(this.pool.getOrderTargetUnits(), orderTargetUnit);
    }

    /**
     * @return {@code true} if the current order has a target unit, {@code false} otherwise
     */
    public boolean hasOrderTarget() {
        return this.pool.getOrderTargetUnits().get(this.getIndex()) != 0;
    }

    /**
     * Returns the target unit of a current order that must have one, such as a spell its caster reached.
     *
     * @return the target unit of the current order
     * @throws IllegalStateException if the current order has a point target
     */
    public @NotNull Unit requireOrderTargetUnit() {
        Unit target = this.getOrderTargetUnit();

        if (target == null) {
            throw Exceptions.newIllegalStateException("Unit {0} has no order target unit.", this.getIndex());
        }

        return target;
    }

    /**
     * @return the first order of the queue, the one that follows the current order, or {@code null} if the queue is empty
     */
    public OrderPool.@Nullable Order getFirstOrder() {
        return this.readObjectLink(this.pool.getFirstOrders(), this.pool.getOrderLinkTargets());
    }

    /**
     * Sets the first order of the queue.
     *
     * @param firstOrder the first order, or {@code null} for an empty queue
     * @throws IllegalStateException    if the order is not {@code null} and the unit pool is not bound to an order pool
     * @throws IllegalArgumentException if the order is not in the order pool the unit pool is bound to
     */
    public void setFirstOrder(OrderPool.@Nullable Order firstOrder) {
        this.writeObjectLink(this.pool.getFirstOrders(), this.pool.getOrderLinkTargets(), firstOrder);
    }

    /**
     * @return the last order of the queue, or {@code null} if the queue is empty
     */
    public OrderPool.@Nullable Order getLastOrder() {
        return this.readObjectLink(this.pool.getLastOrders(), this.pool.getOrderLinkTargets());
    }

    /**
     * Sets the last order of the queue.
     *
     * @param lastOrder the last order, or {@code null} for an empty queue
     * @throws IllegalStateException    if the order is not {@code null} and the unit pool is not bound to an order pool
     * @throws IllegalArgumentException if the order is not in the order pool the unit pool is bound to
     */
    public void setLastOrder(OrderPool.@Nullable Order lastOrder) {
        this.writeObjectLink(this.pool.getLastOrders(), this.pool.getOrderLinkTargets(), lastOrder);
    }

    /**
     * Resets the order target and the queue: target position {@code (0, 0)}, no target unit and an empty queue. The order type follows the
     * primary order ({@link #getOrderType()}).
     */
    public void resetOrders() {
        this.setOrderTargetX(0);
        this.setOrderTargetY(0);

        this.setOrderTargetUnit(null);
        this.setFirstOrder(null);
        this.setLastOrder(null);
    }

    /**
     * @return the horizontal rally position, {@code 0} when unset
     */
    public int getRallyPositionX() {
        return this.pool.getRallyPositionXs().get(this.getIndex());
    }

    /**
     * Sets the horizontal rally position.
     *
     * @param value the position, truncated to a WORD
     */
    public void setRallyPositionX(int value) {
        this.pool.getRallyPositionXs().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the vertical rally position, {@code 0} when unset
     */
    public int getRallyPositionY() {
        return this.pool.getRallyPositionYs().get(this.getIndex());
    }

    /**
     * Sets the vertical rally position.
     *
     * @param value the position, truncated to a WORD
     */
    public void setRallyPositionY(int value) {
        this.pool.getRallyPositionYs().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the rally target unit, or {@code null}
     */
    public @Nullable Unit getRallyTargetUnit() {
        return this.readLink(this.pool.getRallyTargetUnits());
    }

    /**
     * Sets the rally target unit.
     *
     * @param value the rally target unit, or {@code null}
     * @throws IllegalArgumentException if the rally target unit belongs to another pool
     */
    public void setRallyTargetUnit(@Nullable Unit value) {
        this.writeLink(this.pool.getRallyTargetUnits(), value);
    }

    /**
     * Returns the computer player's record of this unit, which the unit references by its kind and index ({@link ComputerUnitRecord#UNIT_COLUMN})
     * in the record pools its pool is bound to.
     *
     * @return the computer player's record of this unit, or {@code null} if no computer player tracks it
     * @throws IllegalStateException     if the unit references a record and its pool is not bound to record pools
     * @throws IndexOutOfBoundsException if the reference names no record of the pools
     */
    public @Nullable ComputerUnitRecord getComputerRecord() {
        return this.pool.getComputerRecordLinkTargets().find(this.pool.getComputerRecords().get(this.getIndex()));
    }

    /**
     * Returns the computer player's record of a unit that must have one, such as a guard away from its post.
     *
     * @return the computer player's record of this unit
     * @throws IllegalStateException     if no computer player tracks the unit or its pool is not bound to record pools
     * @throws IndexOutOfBoundsException if the reference names no record of the pools
     */
    public @NotNull ComputerUnitRecord requireComputerRecord() {
        ComputerUnitRecord record = this.getComputerRecord();

        if (record == null) {
            throw Exceptions.newIllegalStateException("Unit {0} has no computer record.", this.getIndex());
        }

        return record;
    }

    /**
     * Sets the computer player's record of this unit, a record of the record pools its pool is bound to.
     *
     * @param record the record, or {@code null}
     * @throws IllegalStateException    if the record is not {@code null} and the pool of the unit is not bound to record pools
     * @throws IllegalArgumentException if the record is not in the record pools the pool of the unit is bound to
     */
    public void setComputerRecord(@Nullable ComputerUnitRecord record) {
        this.pool.getComputerRecords().set(this.getIndex(), this.pool.getComputerRecordLinkTargets().referenceOf(record));
    }

    /**
     * @return the saved skin WORD
     */
    public int getSkin() {
        return this.pool.getSkins().get(this.getIndex());
    }

    /**
     * Sets the saved skin WORD.
     *
     * @param skin the skin, truncated to a WORD
     */
    public void setSkin(int skin) {
        this.pool.getSkins().set(this.getIndex(), skin & WORD_MASK);
    }

    /**
     * Returns the local event bytes of the classic unit, which the interface of the saving machine sets and the simulation never reads: a loaded
     * unit keeps the saved bytes, which the next save writes again. They are a local column of the pool
     * ({@link UnitInterfaceState#LOCAL_EVENT_BYTES_COLUMN}).
     *
     * @return the local event bytes of the classic unit as a little-endian WORD
     */
    public int getLocalEventBytes() {
        return this.pool.getLocalEventBytes().get(this.getIndex());
    }

    /**
     * Sets the local event bytes of the classic unit.
     *
     * @param localEventBytes the bytes as a little-endian WORD
     */
    public void setLocalEventBytes(int localEventBytes) {
        this.pool.getLocalEventBytes().set(this.getIndex(), localEventBytes & WORD_MASK);
    }


    /**
     * @return the four timer bytes: the main order timer ({@link #ORDER_TIMER_MASK}), the ground and air weapon cooldowns and the spell cooldown
     */
    public int getCooldownTimers() {
        return this.pool.getCooldownTimers().get(this.getIndex());
    }

    /**
     * Sets the four timer bytes.
     *
     * @param value the timer bytes as a little-endian DWORD
     */
    public void setCooldownTimers(int value) {
        this.pool.getCooldownTimers().set(this.getIndex(), value);
    }

    /**
     * @return the main order timer, the low byte of the cooldown timers
     */
    public int getOrderTimer() {
        return this.getCooldownTimers() & ORDER_TIMER_MASK;
    }

    /**
     * Sets the main order timer, the low byte of the cooldown timers, and keeps the other timer bytes.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setOrderTimer(int value) {
        this.setCooldownTimers(this.getCooldownTimers() & ~ORDER_TIMER_MASK | value & ORDER_TIMER_MASK);
    }

    /**
     * @return {@code true} if an automatic target is assigned, {@code false} otherwise
     */
    public boolean hasAutomaticTarget() {
        return this.pool.getAutomaticTargetUnits().get(this.getIndex()) != 0;
    }

    /**
     * @return the automatic attack target, or {@code null}
     */
    public @Nullable Unit getAutomaticTargetUnit() {
        return this.readLink(this.pool.getAutomaticTargetUnits());
    }

    /**
     * Sets the automatic attack target.
     *
     * @param target the automatic target, or {@code null} to clear it
     * @throws IllegalArgumentException if the automatic target belongs to another pool
     */
    public void setAutomaticTargetUnit(@Nullable Unit target) {
        this.writeLink(this.pool.getAutomaticTargetUnits(), target);
    }

    /**
     * @return the air strength of the unit for the computer players
     */
    public int getAirStrength() {
        return this.pool.getAirStrengths().get(this.getIndex());
    }

    /**
     * Sets the air strength.
     *
     * @param value the strength, truncated to a WORD
     */
    public void setAirStrength(int value) {
        this.pool.getAirStrengths().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the ground strength of the unit for the computer players
     */
    public int getGroundStrength() {
        return this.pool.getGroundStrengths().get(this.getIndex());
    }

    /**
     * Sets the ground strength.
     *
     * @param value the strength, truncated to a WORD
     */
    public void setGroundStrength(int value) {
        this.pool.getGroundStrengths().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the next offset index used by this unit's attack-position bullets
     */
    public int getNextHitNearTargetIndex() {
        return this.pool.getNextHitNearTargetIndices().get(this.getIndex());
    }

    /**
     * Sets the next attack-position bullet offset index.
     *
     * @param index the index
     */
    public void setNextHitNearTargetIndex(int index) {
        this.pool.getNextHitNearTargetIndices().set(this.getIndex(), index);
    }

    /**
     * @return the computer spell target bits
     */
    public int getSpellTargetFlags() {
        return this.pool.getSpellTargetFlags().get(this.getIndex());
    }

    /**
     * Sets the computer spell target bits.
     *
     * @param value the bits, truncated to a BYTE
     */
    public void setSpellTargetFlags(int value) {
        this.pool.getSpellTargetFlags().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the queue slot of the current production entry
     */
    public int getBuildQueueIndex() {
        return this.pool.getBuildQueueIndices().get(this.getIndex());
    }

    /**
     * Sets the queue slot of the current production entry.
     *
     * @param value the slot, truncated to a BYTE
     */
    public void setBuildQueueIndex(int value) {
        this.pool.getBuildQueueIndices().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * Returns the unit type of one build queue slot.
     *
     * @param index the queue slot from {@code 0} through {@code 4}
     * @return the queued {@code units.dat} type, or {@code 228} for an empty slot
     * @throws IllegalArgumentException if the index is outside {@code 0..4}
     */
    public int getBuildQueueUnitType(int index) {
        if (index < 0 || index >= BUILD_QUEUE_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Build queue index must be between zero and four: {0}", index);
        }

        return this.pool.getBuildQueueTypes().get(this.getIndex(), index);
    }

    /**
     * Sets the unit type of one build queue slot.
     *
     * @param index    the queue slot from {@code 0} through {@code 4}
     * @param unitType the unit type ID, truncated to a WORD
     * @throws IllegalArgumentException if the index is outside {@code 0..4}
     */
    public void setBuildQueueUnitType(int index, int unitType) {
        if (index < 0 || index >= BUILD_QUEUE_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Build queue index must be between zero and four: {0}", index);
        }

        this.pool.getBuildQueueTypes().set(this.getIndex(), index, unitType & WORD_MASK);
    }

    /**
     * @return the unit type of the first build queue slot
     */
    public int getFirstBuildQueueType() {
        return this.pool.getBuildQueueTypes().get(this.getIndex(), FIRST_QUEUE_SLOT);
    }

    /**
     * Sets the unit type of the first build queue slot.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setFirstBuildQueueType(int value) {
        this.pool.getBuildQueueTypes().set(this.getIndex(), FIRST_QUEUE_SLOT, value & WORD_MASK);
    }

    /**
     * @return the unit type of the second build queue slot
     */
    public int getSecondBuildQueueType() {
        return this.pool.getBuildQueueTypes().get(this.getIndex(), SECOND_QUEUE_SLOT);
    }

    /**
     * Sets the unit type of the second build queue slot.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setSecondBuildQueueType(int value) {
        this.pool.getBuildQueueTypes().set(this.getIndex(), SECOND_QUEUE_SLOT, value & WORD_MASK);
    }

    /**
     * @return the unit type of the third build queue slot
     */
    public int getThirdBuildQueueType() {
        return this.pool.getBuildQueueTypes().get(this.getIndex(), THIRD_QUEUE_SLOT);
    }

    /**
     * Sets the unit type of the third build queue slot.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setThirdBuildQueueType(int value) {
        this.pool.getBuildQueueTypes().set(this.getIndex(), THIRD_QUEUE_SLOT, value & WORD_MASK);
    }

    /**
     * @return the unit type of the fourth build queue slot
     */
    public int getFourthBuildQueueType() {
        return this.pool.getBuildQueueTypes().get(this.getIndex(), FOURTH_QUEUE_SLOT);
    }

    /**
     * Sets the unit type of the fourth build queue slot.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setFourthBuildQueueType(int value) {
        this.pool.getBuildQueueTypes().set(this.getIndex(), FOURTH_QUEUE_SLOT, value & WORD_MASK);
    }

    /**
     * @return the unit type of the fifth build queue slot
     */
    public int getFifthBuildQueueType() {
        return this.pool.getBuildQueueTypes().get(this.getIndex(), FIFTH_QUEUE_SLOT);
    }

    /**
     * Sets the unit type of the fifth build queue slot.
     *
     * @param value the unit type ID, truncated to a WORD
     */
    public void setFifthBuildQueueType(int value) {
        this.pool.getBuildQueueTypes().set(this.getIndex(), FIFTH_QUEUE_SLOT, value & WORD_MASK);
    }

    /**
     * @return {@code true} if a current build target is assigned, {@code false} otherwise
     */
    public boolean hasCurrentBuildUnit() {
        return this.pool.getCurrentBuildUnits().get(this.getIndex()) != 0;
    }

    /**
     * @return the unit this unit is constructing or training, or {@code null}
     */
    public @Nullable Unit getCurrentBuildUnit() {
        return this.readLink(this.pool.getCurrentBuildUnits());
    }

    /**
     * Sets the unit currently being built.
     *
     * @param target the current build target, or {@code null}
     * @throws IllegalArgumentException if the current build target belongs to another pool
     */
    public void setCurrentBuildUnit(@Nullable Unit target) {
        this.writeLink(this.pool.getCurrentBuildUnits(), target);
    }

    /**
     * @return the remaining construction or training time in frames
     */
    public int getRemainingBuildTime() {
        return this.pool.getRemainingBuildTimes().get(this.getIndex());
    }

    /**
     * Sets the remaining construction or training time.
     *
     * @param value the frames, truncated to a WORD
     */
    public void setRemainingBuildTime(int value) {
        this.pool.getRemainingBuildTimes().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the hit points added per construction frame
     */
    public int getConstructionHitPointIncrement() {
        return this.pool.getConstructionHitPointIncrements().get(this.getIndex());
    }

    /**
     * Sets the hit points added per construction frame.
     *
     * @param value the increment, truncated to a WORD
     */
    public void setConstructionHitPointIncrement(int value) {
        this.pool.getConstructionHitPointIncrements().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the shield points added per construction frame
     */
    public int getConstructionShieldIncrement() {
        return this.pool.getConstructionShieldIncrements().get(this.getIndex());
    }

    /**
     * Sets the shield points added per construction frame.
     *
     * @param value the increment, truncated to a WORD
     */
    public void setConstructionShieldIncrement(int value) {
        this.pool.getConstructionShieldIncrements().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the technology being researched, or {@code 44} when none
     */
    public int getResearchType() {
        return this.pool.getResearchTypes().get(this.getIndex());
    }

    /**
     * Sets the technology being researched.
     *
     * @param value the technology ID, truncated to a BYTE
     */
    public void setResearchType(int value) {
        this.pool.getResearchTypes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the upgrade being researched, or {@code 61} when none
     */
    public int getUpgradeType() {
        return this.pool.getUpgradeTypes().get(this.getIndex());
    }

    /**
     * Sets the upgrade being researched.
     *
     * @param value the upgrade ID, truncated to a BYTE
     */
    public void setUpgradeType(int value) {
        this.pool.getUpgradeTypes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining research or upgrade time in frames
     */
    public int getUpgradeResearchTime() {
        return this.pool.getUpgradeResearchTimes().get(this.getIndex());
    }

    /**
     * Sets the remaining research or upgrade time.
     *
     * @param value the frames, truncated to a WORD
     */
    public void setUpgradeResearchTime(int value) {
        this.pool.getUpgradeResearchTimes().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the level of the upgrade being researched
     */
    public int getUpgradeLevel() {
        return this.pool.getUpgradeLevels().get(this.getIndex());
    }

    /**
     * Sets the level of the upgrade being researched.
     *
     * @param value the level, truncated to a BYTE
     */
    public void setUpgradeLevel(int value) {
        this.pool.getUpgradeLevels().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the attached Terran add-on of this building, or {@code null}
     */
    public @Nullable Unit getAddon() {
        return this.readLink(this.pool.getAddons());
    }

    /**
     * Sets the attached Terran add-on of this building.
     *
     * @param addon the attached add-on, or {@code null}
     * @throws IllegalArgumentException if the add-on belongs to another pool
     */
    public void setAddon(@Nullable Unit addon) {
        this.writeLink(this.pool.getAddons(), addon);
    }

    /**
     * @return the add-on type requested by PlaceAddon, or {@code 228} for none
     */
    public int getAddonBuildType() {
        return this.pool.getAddonBuildTypes().get(this.getIndex());
    }

    /**
     * Sets the add-on type requested by PlaceAddon.
     *
     * @param addonBuildType the requested add-on type, or {@code 228} for none
     */
    public void setAddonBuildType(int addonBuildType) {
        this.pool.getAddonBuildTypes().set(this.getIndex(), addonBuildType);
    }

    /**
     * @return {@code true} if this flying building has reserved its landing footprint, {@code false} otherwise
     */
    public boolean isLanding() {
        return this.getLandingByte() != 0;
    }

    /**
     * Sets whether this flying building has reserved its landing footprint.
     *
     * @param landing whether the landing footprint is reserved
     */
    public void setLanding(boolean landing) {
        this.setLandingByte(landing ? 1 : 0);
    }

    /**
     * @return the raw landing byte of a building
     */
    public int getLandingByte() {
        return this.pool.getLandingBytes().get(this.getIndex());
    }

    /**
     * Sets the raw landing byte of a building.
     *
     * @param value the byte in the low eight bits
     */
    public void setLandingByte(int value) {
        this.pool.getLandingBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the worker's unsigned WORD of remaining frames before the next repair charge
     */
    public int getRepairTimer() {
        return this.pool.getRepairTimers().get(this.getIndex());
    }

    /**
     * Sets the worker's remaining repair frames before the next repair charge.
     *
     * @param repairTimer the remaining repair frames, truncated to a WORD
     */
    public void setRepairTimer(int repairTimer) {
        this.pool.getRepairTimers().set(this.getIndex(), repairTimer & WORD_MASK);
    }

    /**
     * @return the Medic healing state of the unit, nonzero while it is being healed
     */
    public int getHealingState() {
        return this.pool.getHealingStates().get(this.getIndex());
    }

    /**
     * Sets the Medic healing state.
     *
     * @param value the state, truncated to a BYTE
     */
    public void setHealingState(int value) {
        this.pool.getHealingStates().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the frames until the next Larva spawns
     */
    public int getLarvaSpawnCountdown() {
        return this.pool.getLarvaSpawnCountdowns().get(this.getIndex());
    }

    /**
     * Sets the frames until the next Larva spawns.
     *
     * @param value the countdown, truncated to a BYTE
     */
    public void setLarvaSpawnCountdown(int value) {
        this.pool.getLarvaSpawnCountdowns().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * Returns the signed count of one Larva placement side.
     * <p>
     * Side {@code 0} uses the same WORD as {@link #getResources()}.
     *
     * @param side the side index: left {@code 0}, upper {@code 1}, right {@code 2}, lower {@code 3}
     * @return the signed 16-bit count, including negative values
     * @throws IllegalArgumentException if the side is outside {@code 0..3}
     */
    public int getLarvaSideCount(int side) {
        int count = switch (side) {
            case LARVA_SIDE_LEFT -> this.getResources();
            case LARVA_SIDE_UPPER -> this.getSecondLarvaSideCount();
            case LARVA_SIDE_RIGHT -> this.getThirdLarvaSideCount();
            case LARVA_SIDE_LOWER -> this.getFourthLarvaSideCount();
            default -> throw Exceptions.newIllegalArgumentException("{0}", "Larva placement requires a side index from 0 through 3.");
        };

        return (short) count;
    }

    /**
     * @return the upper Larva side count WORD
     */
    public int getSecondLarvaSideCount() {
        return this.pool.getSecondLarvaSideCounts().get(this.getIndex());
    }

    /**
     * Sets the upper Larva side count.
     *
     * @param value the count, truncated to a WORD
     */
    public void setSecondLarvaSideCount(int value) {
        this.pool.getSecondLarvaSideCounts().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the right Larva side count WORD
     */
    public int getThirdLarvaSideCount() {
        return this.pool.getThirdLarvaSideCounts().get(this.getIndex());
    }

    /**
     * Sets the right Larva side count.
     *
     * @param value the count, truncated to a WORD
     */
    public void setThirdLarvaSideCount(int value) {
        this.pool.getThirdLarvaSideCounts().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the lower Larva side count WORD
     */
    public int getFourthLarvaSideCount() {
        return this.pool.getFourthLarvaSideCounts().get(this.getIndex());
    }

    /**
     * Sets the lower Larva side count.
     *
     * @param value the count, truncated to a WORD
     */
    public void setFourthLarvaSideCount(int value) {
        this.pool.getFourthLarvaSideCounts().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the resource animation, which shares the low byte of the second Larva side count WORD
     */
    public int getResourceAnimation() {
        return this.getSecondLarvaSideCount() & BYTE_MASK;
    }

    /**
     * Sets the resource animation in the low byte of the second Larva side count WORD, keeping its high byte.
     *
     * @param value the animation, truncated to a BYTE
     */
    public void setResourceAnimation(int value) {
        this.setSecondLarvaSideCount((this.getSecondLarvaSideCount() & HIGH_BYTE_MASK) | (value & BYTE_MASK));
    }

    /**
     * @return the frames until the next creep spread step
     */
    public int getCreepTimer() {
        return this.pool.getCreepTimers().get(this.getIndex());
    }

    /**
     * Sets the frames until the next creep spread step.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setCreepTimer(int value) {
        this.pool.getCreepTimers().set(this.getIndex(), value & BYTE_MASK);
    }


    /**
     * @return the resource amount
     */
    public int getResources() {
        return this.pool.getResourceAmounts().get(this.getIndex());
    }

    /**
     * Sets the resource amount.
     *
     * @param resources the resource amount, truncated to a WORD
     */
    public void setResources(int resources) {
        this.pool.getResourceAmounts().set(this.getIndex(), resources & WORD_MASK);
    }

    /**
     * @return the resource area of the resource
     */
    public int getResourceAreaIndex() {
        return this.pool.getResourceAreaIndices().get(this.getIndex());
    }

    /**
     * Sets the resource area of the resource.
     *
     * @param value the resource area index, truncated to a BYTE
     */
    public void setResourceAreaIndex(int value) {
        this.pool.getResourceAreaIndices().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return {@code true} if a computer town has claimed this resource, {@code false} otherwise
     */
    public boolean isResourceClaimedByComputer() {
        return this.getResourceClaimByte() != 0;
    }

    /**
     * Sets whether a computer town has claimed this resource.
     *
     * @param claimed whether the resource is claimed
     */
    public void setResourceClaimedByComputer(boolean claimed) {
        this.setResourceClaimByte(claimed ? 1 : 0);
    }

    /**
     * @return the raw resource byte that marks a computer town's claim
     */
    public int getResourceClaimByte() {
        return this.pool.getResourceClaimBytes().get(this.getIndex());
    }

    /**
     * Sets the raw resource byte that marks a computer town's claim.
     *
     * @param value the byte in the low eight bits
     */
    public void setResourceClaimByte(int value) {
        this.pool.getResourceClaimBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return {@code true} if a worker gathers from this resource, {@code false} otherwise
     */
    public boolean isResourceBeingGathered() {
        return this.getResourceBeingGatheredByte() != 0;
    }

    /**
     * Sets whether a worker gathers from this resource.
     *
     * @param value whether the resource is being gathered
     */
    public void setResourceBeingGathered(boolean value) {
        this.setResourceBeingGatheredByte(value ? 1 : 0);
    }

    /**
     * @return the raw resource byte that is nonzero while a worker gathers
     */
    public int getResourceBeingGatheredByte() {
        return this.pool.getResourceBeingGatheredBytes().get(this.getIndex());
    }

    /**
     * Sets the raw resource byte that is nonzero while a worker gathers.
     *
     * @param value the byte in the low eight bits
     */
    public void setResourceBeingGatheredByte(int value) {
        this.pool.getResourceBeingGatheredBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the first worker of the resource's gathering queue, or {@code null}
     */
    public @Nullable Unit getFirstGatheringWorker() {
        return this.readLink(this.pool.getFirstGatheringWorkers());
    }

    /**
     * Sets the first worker of the resource's gathering queue.
     *
     * @param worker the worker, or {@code null}
     * @throws IllegalArgumentException if the worker belongs to another pool
     */
    public void setFirstGatheringWorker(@Nullable Unit worker) {
        this.writeLink(this.pool.getFirstGatheringWorkers(), worker);
    }

    /**
     * @return the last worker of the resource's gathering queue, or {@code null}
     */
    public @Nullable Unit getLastGatheringWorker() {
        return this.readLink(this.pool.getLastGatheringWorkers());
    }

    /**
     * Sets the last worker of the resource's gathering queue.
     *
     * @param worker the worker, or {@code null}
     * @throws IllegalArgumentException if the worker belongs to another pool
     */
    public void setLastGatheringWorker(@Nullable Unit worker) {
        this.writeLink(this.pool.getLastGatheringWorkers(), worker);
    }

    /**
     * @return the previous worker in the gathering queue, or {@code null}
     */
    public @Nullable Unit getPreviousGatheringWorker() {
        return this.readLink(this.pool.getPreviousGatheringWorkers());
    }

    /**
     * Sets the previous worker in the gathering queue.
     *
     * @param worker the worker, or {@code null}
     * @throws IllegalArgumentException if the worker belongs to another pool
     */
    public void setPreviousGatheringWorker(@Nullable Unit worker) {
        this.writeLink(this.pool.getPreviousGatheringWorkers(), worker);
    }

    /**
     * @return the next worker in the gathering queue, or {@code null}
     */
    public @Nullable Unit getNextGatheringWorker() {
        return this.readLink(this.pool.getNextGatheringWorkers());
    }

    /**
     * Sets the next worker in the gathering queue.
     *
     * @param worker the worker, or {@code null}
     * @throws IllegalArgumentException if the worker belongs to another pool
     */
    public void setNextGatheringWorker(@Nullable Unit worker) {
        this.writeLink(this.pool.getNextGatheringWorkers(), worker);
    }

    /**
     * @return the horizontal position of the worker's target resource
     */
    public int getTargetResourceX() {
        return this.pool.getTargetResourceXs().get(this.getIndex());
    }

    /**
     * @return the vertical position of the worker's target resource
     */
    public int getTargetResourceY() {
        return this.pool.getTargetResourceYs().get(this.getIndex());
    }

    /**
     * @return the worker's target resource, or {@code null}
     */
    public @Nullable Unit getTargetResourceUnit() {
        return this.readLink(this.pool.getTargetResourceUnits());
    }

    /**
     * Sets the worker's target resource and its position.
     *
     * @param target    the target resource, or {@code null}
     * @param positionX the horizontal position
     * @param positionY the vertical position
     * @throws IllegalArgumentException if the target resource belongs to another pool
     */
    public void setTargetResource(@Nullable Unit target, int positionX, int positionY) {
        this.writeLink(this.pool.getTargetResourceUnits(), target);
        this.pool.getTargetResourceXs().set(this.getIndex(), positionX);
        this.pool.getTargetResourceYs().set(this.getIndex(), positionY);
    }

    /**
     * @return the resource the worker gathers from, or {@code null}
     */
    public @Nullable Unit getGatherTarget() {
        return this.readLink(this.pool.getGatherTargets());
    }

    /**
     * Sets the resource the worker gathers from.
     *
     * @param target the resource, or {@code null}
     * @throws IllegalArgumentException if the resource belongs to another pool
     */
    public void setGatherTarget(@Nullable Unit target) {
        this.writeLink(this.pool.getGatherTargets(), target);
    }

    /**
     * @return {@code true} if the worker gathers, {@code false} otherwise
     */
    public boolean isGatheringResource() {
        return this.getGatheringResourceByte() != 0;
    }

    /**
     * Sets whether the worker gathers.
     *
     * @param value whether the worker gathers
     */
    public void setGatheringResource(boolean value) {
        this.setGatheringResourceByte(value ? 1 : 0);
    }

    /**
     * @return the raw worker byte that is nonzero while the worker gathers
     */
    public int getGatheringResourceByte() {
        return this.pool.getGatheringResourceBytes().get(this.getIndex());
    }

    /**
     * Sets the raw worker byte that is nonzero while the worker gathers.
     *
     * @param value the byte in the low eight bits
     */
    public void setGatheringResourceByte(int value) {
        this.pool.getGatheringResourceBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the resource amount the worker carries
     */
    public int getCarriedResourceAmount() {
        return this.pool.getCarriedResourceAmounts().get(this.getIndex());
    }

    /**
     * Sets the resource amount the worker carries.
     *
     * @param amount the amount
     */
    public void setCarriedResourceAmount(int amount) {
        this.pool.getCarriedResourceAmounts().set(this.getIndex(), amount);
    }

    /**
     * @return the carried resource flags: {@code 1} gas, {@code 2} minerals
     */
    public int getCarryingFlags() {
        return this.pool.getCarryingFlags().get(this.getIndex());
    }

    /**
     * Sets the carried resource flags.
     *
     * @param value the flags, truncated to a BYTE
     */
    public void setCarryingFlags(int value) {
        this.pool.getCarryingFlags().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return {@code true} if the worker carries a powerup, {@code false} otherwise
     */
    public boolean hasCarriedPowerup() {
        return this.pool.getCarriedPowerups().get(this.getIndex()) != 0;
    }

    /**
     * @return the powerup the worker carries, or {@code null}
     */
    public @Nullable Unit getCarriedPowerup() {
        return this.readLink(this.pool.getCarriedPowerups());
    }

    /**
     * Sets the powerup the worker carries.
     *
     * @param powerup the powerup, or {@code null}
     * @throws IllegalArgumentException if the powerup belongs to another pool
     */
    public void setCarriedPowerup(@Nullable Unit powerup) {
        this.writeLink(this.pool.getCarriedPowerups(), powerup);
    }

    /**
     * @return the worker carrying this powerup, or {@code null}
     */
    public @Nullable Unit getPowerupCarrier() {
        return this.readLink(this.pool.getPowerupCarriers());
    }

    /**
     * Sets the worker carrying this powerup.
     *
     * @param carrier the worker, or {@code null}
     * @throws IllegalArgumentException if the worker belongs to another pool
     */
    public void setPowerupCarrier(@Nullable Unit carrier) {
        this.writeLink(this.pool.getPowerupCarriers(), carrier);
    }


    /**
     * Returns the base handle of one loaded unit slot.
     *
     * @param position the transport slot from {@code 0} through {@code 7}
     * @return the unsigned base handle WORD, before capacity-dependent extension bits
     * @throws IndexOutOfBoundsException if the position is outside {@code 0..7}
     */
    public int getLoadedUnitHandle(int position) {
        return this.pool.getLoadedUnitHandles().get(this.getIndex(), Objects.checkIndex(position, LOADED_UNIT_SLOTS));
    }

    /**
     * Sets the base handle of a transport slot.
     *
     * @param position the transport slot from {@code 0} through {@code 7}
     * @param handle   the base handle narrowed to one WORD
     * @throws IndexOutOfBoundsException if the position is outside {@code 0..7}
     */
    public void setLoadedUnitHandle(int position, int handle) {
        this.pool.getLoadedUnitHandles().set(this.getIndex(), Objects.checkIndex(position, LOADED_UNIT_SLOTS), handle & WORD_MASK);
    }

    /**
     * @return the capacity-dependent extension bits of the loaded unit handles, two bits per slot
     */
    public int getLoadedUnitHandleExtensionBits() {
        return this.pool.getLoadedUnitHandleExtensionBits().get(this.getIndex());
    }

    /**
     * Sets the extension bits of the loaded unit handles.
     *
     * @param value the bits, truncated to a WORD
     */
    public void setLoadedUnitHandleExtensionBits(int value) {
        this.pool.getLoadedUnitHandleExtensionBits().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the remaining Spider Mine count
     */
    public int getSpiderMineCount() {
        return this.pool.getSpiderMineCounts().get(this.getIndex());
    }

    /**
     * Sets the remaining Spider Mine count.
     *
     * @param count the count, truncated to a BYTE
     */
    public void setSpiderMineCount(int count) {
        this.pool.getSpiderMineCounts().set(this.getIndex(), count & BYTE_MASK);
    }

    /**
     * @return the Carrier or Reaver of this Interceptor or Scarab, or {@code null}
     */
    public @Nullable Unit getHangarParent() {
        return this.readLink(this.pool.getHangarParents());
    }

    /**
     * Sets the Carrier or Reaver of this Interceptor or Scarab.
     *
     * @param parent the parent, or {@code null}
     * @throws IllegalArgumentException if the parent belongs to another pool
     */
    public void setHangarParent(@Nullable Unit parent) {
        this.writeLink(this.pool.getHangarParents(), parent);
    }

    /**
     * Returns the first unit of one hangar list.
     *
     * @param outside whether to read the list of units outside the hangar
     * @return the first Interceptor or Scarab inside or outside the hangar, or {@code null}
     */
    public @Nullable Unit getFirstHangarUnit(boolean outside) {
        return this.readLink(outside ? this.pool.getFirstOutsideHangarUnits() : this.pool.getFirstInsideHangarUnits());
    }

    /**
     * Sets the first Interceptor or Scarab inside or outside the hangar.
     *
     * @param outside whether to set the list of units outside the hangar
     * @param unit    the first unit, or {@code null}
     * @throws IllegalArgumentException if the first unit belongs to another pool
     */
    public void setFirstHangarUnit(boolean outside, @Nullable Unit unit) {
        this.writeLink(outside ? this.pool.getFirstOutsideHangarUnits() : this.pool.getFirstInsideHangarUnits(), unit);
    }

    /**
     * Returns the number of units of one hangar list.
     *
     * @param outside whether to count units outside the hangar
     * @return the number of Interceptors or Scarabs inside or outside
     */
    public int getHangarCount(boolean outside) {
        return outside ? this.pool.getOutsideHangarCounts().get(this.getIndex()) : this.pool.getInsideHangarCounts().get(this.getIndex());
    }

    /**
     * Sets the number of Interceptors or Scarabs inside or outside the hangar.
     *
     * @param outside whether to set the count of units outside the hangar
     * @param count   the count, truncated to a BYTE
     */
    public void setHangarCount(boolean outside, int count) {
        if (outside) {
            this.pool.getOutsideHangarCounts().set(this.getIndex(), count & BYTE_MASK);
        } else {
            this.pool.getInsideHangarCounts().set(this.getIndex(), count & BYTE_MASK);
        }
    }

    /**
     * @return the previous unit in the hangar list, or {@code null}
     */
    public @Nullable Unit getPreviousHangarUnit() {
        return this.readLink(this.pool.getPreviousHangarUnits());
    }

    /**
     * Sets the previous unit in the hangar list.
     *
     * @param unit the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setPreviousHangarUnit(@Nullable Unit unit) {
        this.writeLink(this.pool.getPreviousHangarUnits(), unit);
    }

    /**
     * @return the next unit in the hangar list, or {@code null}
     */
    public @Nullable Unit getNextHangarUnit() {
        return this.readLink(this.pool.getNextHangarUnits());
    }

    /**
     * Sets the next unit in the hangar list.
     *
     * @param unit the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setNextHangarUnit(@Nullable Unit unit) {
        this.writeLink(this.pool.getNextHangarUnits(), unit);
    }

    /**
     * @return {@code true} if this Interceptor or Scarab is outside its hangar, {@code false} otherwise
     */
    public boolean isHangarOutside() {
        return this.getHangarOutsideByte() != 0;
    }

    /**
     * Sets whether this Interceptor or Scarab is outside its hangar.
     *
     * @param outside whether the unit is outside
     */
    public void setHangarOutside(boolean outside) {
        this.setHangarOutsideByte(outside ? 1 : 0);
    }

    /**
     * @return the raw outside byte of an Interceptor or Scarab
     */
    public int getHangarOutsideByte() {
        return this.pool.getHangarOutsideBytes().get(this.getIndex());
    }

    /**
     * Sets the raw outside byte of an Interceptor or Scarab.
     *
     * @param value the byte in the low eight bits
     */
    public void setHangarOutsideByte(int value) {
        this.pool.getHangarOutsideBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the stored spare byte of a Carrier or Reaver
     */
    public int getHangarSpareByte() {
        return this.pool.getHangarSpareBytes().get(this.getIndex());
    }

    /**
     * Sets the stored spare byte of a Carrier or Reaver.
     *
     * @param value the byte in the low eight bits
     */
    public void setHangarSpareByte(int value) {
        this.pool.getHangarSpareBytes().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the stored spare WORD after the unit type
     */
    public int getSpareWord() {
        return this.pool.getSpareWords().get(this.getIndex());
    }

    /**
     * Sets the stored spare WORD after the unit type.
     *
     * @param value the WORD in the low sixteen bits
     */
    public void setSpareWord(int value) {
        this.pool.getSpareWords().set(this.getIndex(), value & WORD_MASK);
    }


    /**
     * @return the unsigned Defensive Matrix hit points WORD
     */
    public int getDefensiveMatrixHealth() {
        return this.pool.getDefensiveMatrixHealths().get(this.getIndex());
    }

    /**
     * Sets the Defensive Matrix hit points.
     *
     * @param value the hit points, truncated to a WORD
     */
    public void setDefensiveMatrixHealth(int value) {
        this.pool.getDefensiveMatrixHealths().set(this.getIndex(), value & WORD_MASK);
    }

    /**
     * @return the remaining Defensive Matrix time
     */
    public int getDefensiveMatrixTimer() {
        return this.pool.getDefensiveMatrixTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Defensive Matrix time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setDefensiveMatrixTimer(int value) {
        this.pool.getDefensiveMatrixTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining Lockdown time
     */
    public int getLockdownTimer() {
        return this.pool.getLockdownTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Lockdown time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setLockdownTimer(int value) {
        this.pool.getLockdownTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining Irradiate time
     */
    public int getIrradiateTimer() {
        return this.pool.getIrradiateTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Irradiate time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setIrradiateTimer(int value) {
        this.pool.getIrradiateTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the unit that irradiated this unit, or {@code null}
     */
    public @Nullable Unit getIrradiatedBy() {
        return this.readLink(this.pool.getIrradiatingUnits());
    }

    /**
     * Sets the unit that irradiated this unit.
     *
     * @param unit the caster, or {@code null}
     * @throws IllegalArgumentException if the caster belongs to another pool
     */
    public void setIrradiatedBy(@Nullable Unit unit) {
        this.writeLink(this.pool.getIrradiatingUnits(), unit);
    }

    /**
     * @return the player credited with irradiation damage
     */
    public int getIrradiateOwner() {
        return this.pool.getIrradiateOwners().get(this.getIndex());
    }

    /**
     * Sets the player credited with irradiation damage.
     *
     * @param owner the player ID
     */
    public void setIrradiateOwner(int owner) {
        this.pool.getIrradiateOwners().set(this.getIndex(), owner);
    }

    /**
     * @return the remaining Stasis Field time
     */
    public int getStasisTimer() {
        return this.pool.getStasisTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Stasis Field time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setStasisTimer(int value) {
        this.pool.getStasisTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining Plague time
     */
    public int getPlagueTimer() {
        return this.pool.getPlagueTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Plague time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setPlagueTimer(int value) {
        this.pool.getPlagueTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining Psionic Storm time
     */
    public int getStormTimer() {
        return this.pool.getStormTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Psionic Storm time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setStormTimer(int value) {
        this.pool.getStormTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the remaining Maelstrom time
     */
    public int getMaelstromTimer() {
        return this.pool.getMaelstromTimers().get(this.getIndex());
    }

    /**
     * Sets the remaining Maelstrom time.
     *
     * @param value the timer, truncated to a BYTE
     */
    public void setMaelstromTimer(int value) {
        this.pool.getMaelstromTimers().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * @return the Acid Spore count, shown as "Acid Spores (n)"
     */
    public int getAcidSporeCount() {
        return this.pool.getAcidSporeCounts().get(this.getIndex());
    }

    /**
     * Sets the Acid Spore count.
     *
     * @param value the count, truncated to a BYTE
     */
    public void setAcidSporeCount(int value) {
        this.pool.getAcidSporeCounts().set(this.getIndex(), value & BYTE_MASK);
    }

    /**
     * Returns the timer of one Acid Spore slot.
     *
     * @param index the Acid Spore slot from {@code 0} through {@code 8}
     * @return the unsigned timer byte
     * @throws IndexOutOfBoundsException if the index is outside {@code 0..8}
     */
    public int getAcidSporeTimer(int index) {
        return this.pool.getAcidSporeTimers().get(this.getIndex(), Objects.checkIndex(index, ACID_SPORE_SLOTS));
    }

    /**
     * Sets the timer of an Acid Spore slot.
     *
     * @param index the Acid Spore slot from {@code 0} through {@code 8}
     * @param value the timer narrowed to one byte
     * @throws IndexOutOfBoundsException if the index is outside {@code 0..8}
     */
    public void setAcidSporeTimer(int index, int value) {
        this.pool.getAcidSporeTimers().set(this.getIndex(), Objects.checkIndex(index, ACID_SPORE_SLOTS), value & BYTE_MASK);
    }


    /**
     * @return the previous unit in the cloaked unit list, or {@code null}
     */
    public @Nullable Unit getPreviousCloakedUnit() {
        return this.readLink(this.pool.getPreviousCloakedUnits());
    }

    /**
     * Sets the previous unit in the cloaked unit list.
     *
     * @param unit the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setPreviousCloakedUnit(@Nullable Unit unit) {
        this.writeLink(this.pool.getPreviousCloakedUnits(), unit);
    }

    /**
     * @return the next unit in the cloaked unit list, or {@code null}
     */
    public @Nullable Unit getNextCloakedUnit() {
        return this.readLink(this.pool.getNextCloakedUnits());
    }

    /**
     * Sets the next unit in the cloaked unit list.
     *
     * @param unit the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setNextCloakedUnit(@Nullable Unit unit) {
        this.writeLink(this.pool.getNextCloakedUnits(), unit);
    }

    /**
     * @return {@code true} if the unit is in the cloaked unit list, {@code false} otherwise
     */
    public boolean isCloakedLinked() {
        return this.pool.getCloakedLinkedFlags().get(this.getIndex());
    }

    /**
     * Sets whether the unit is in the cloaked unit list.
     *
     * @param linked whether the unit is linked
     */
    public void setCloakedLinked(boolean linked) {
        this.pool.getCloakedLinkedFlags().set(this.getIndex(), linked);
    }

    /**
     * @return the previous unit in the psi provider list, or {@code null}
     */
    public @Nullable Unit getPreviousPsiProvider() {
        return this.readLink(this.pool.getPreviousPsiProviders());
    }

    /**
     * Sets the previous unit in the psi provider list.
     *
     * @param value the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setPreviousPsiProvider(@Nullable Unit value) {
        this.writeLink(this.pool.getPreviousPsiProviders(), value);
    }

    /**
     * @return the next unit in the psi provider list, or {@code null}
     */
    public @Nullable Unit getNextPsiProvider() {
        return this.readLink(this.pool.getNextPsiProviders());
    }

    /**
     * Sets the next unit in the psi provider list.
     *
     * @param value the unit, or {@code null}
     * @throws IllegalArgumentException if the unit belongs to another pool
     */
    public void setNextPsiProvider(@Nullable Unit value) {
        this.writeLink(this.pool.getNextPsiProviders(), value);
    }

    /**
     * @return the pylon's psi field sprite (kept hidden by the simulation), or {@code null} if the unit provides none
     */
    public @Nullable Sprite getPsiFieldSprite() {
        return this.readObjectLink(this.pool.getPsiFieldSprites(), this.pool.getSpriteLinkTargets());
    }

    /**
     * Sets the pylon's psi field sprite.
     *
     * @param value the sprite, or {@code null}
     * @throws IllegalStateException    if the sprite is not {@code null} and the unit pool is not bound to a sprite pool
     * @throws IllegalArgumentException if the sprite is not in the sprite pool the unit pool is bound to
     */
    public void setPsiFieldSprite(@Nullable Sprite value) {
        this.writeObjectLink(this.pool.getPsiFieldSprites(), this.pool.getSpriteLinkTargets(), value);
    }

    /**
     * @return the Nuclear Missile stored in this Nuclear Silo, or {@code null}
     */
    public @Nullable Unit getSiloNuke() {
        return this.readLink(this.pool.getSiloNukes());
    }

    /**
     * Sets the Nuclear Missile stored in this Nuclear Silo.
     *
     * @param nuke the missile, or {@code null}
     * @throws IllegalArgumentException if the missile belongs to another pool
     */
    public void setSiloNuke(@Nullable Unit nuke) {
        this.writeLink(this.pool.getSiloNukes(), nuke);
    }

    /**
     * @return {@code true} if this Nuclear Silo's missile is completed and ready to launch, {@code false} otherwise
     */
    public boolean isSiloReady() {
        return this.getSiloReadyDword() != 0;
    }

    /**
     * Sets whether this Nuclear Silo's missile is ready to launch.
     *
     * @param ready whether the missile is ready
     */
    public void setSiloReady(boolean ready) {
        this.setSiloReadyDword(ready ? 1 : 0);
    }

    /**
     * @return the raw ready DWORD of a Nuclear Silo
     */
    public int getSiloReadyDword() {
        return this.pool.getSiloReadyDwords().get(this.getIndex());
    }

    /**
     * Sets the raw ready DWORD of a Nuclear Silo.
     *
     * @param value the DWORD
     */
    public void setSiloReadyDword(int value) {
        this.pool.getSiloReadyDwords().set(this.getIndex(), value);
    }

    /**
     * @return the nuclear target dot of this Ghost, or {@code null}
     */
    public @Nullable SpriteEffect getNukeDot() {
        return this.readObjectLink(this.pool.getNukeDots(), this.pool.getSpriteEffectLinkTargets());
    }

    /**
     * Sets the nuclear target dot of this Ghost.
     *
     * @param dot the target dot, or {@code null}
     * @throws IllegalStateException    if the target dot is not {@code null} and the unit pool is not bound to a sprite effect pool
     * @throws IllegalArgumentException if the target dot is not in the sprite effect pool the unit pool is bound to
     */
    public void setNukeDot(@Nullable SpriteEffect dot) {
        this.writeObjectLink(this.pool.getNukeDots(), this.pool.getSpriteEffectLinkTargets(), dot);
    }

    /**
     * @return the other end of this Nydus Canal, or {@code null}
     */
    public @Nullable Unit getNydusExit() {
        return this.readLink(this.pool.getNydusExits());
    }

    /**
     * Sets the other end of this Nydus Canal.
     *
     * @param exit the exit, or {@code null}
     * @throws IllegalArgumentException if the exit belongs to another pool
     */
    public void setNydusExit(@Nullable Unit exit) {
        this.writeLink(this.pool.getNydusExits(), exit);
    }


    /**
     * Clears the starting-attack movement flag ({@link FlingyMovementFlags#STARTING_ATTACK}), as the normal-mode {@code gotorepeatattk} branch does.
     */
    public void clearRepeatAttackMovementFlag() {
        this.setMovementFlags(this.getMovementFlags() & ~FlingyMovementFlags.STARTING_ATTACK);
    }

    /**
     * Sets the ready-to-attack status flag ({@link UnitStatusFlags#READY_TO_ATTACK}) of the unit and of its subunit.
     */
    public void markReadyToAttack() {
        this.setStatus(this.getStatus() | UnitStatusFlags.READY_TO_ATTACK);

        Unit subunit = this.getSubunit();

        if (subunit != null) {
            subunit.setStatus(subunit.getStatus() | UnitStatusFlags.READY_TO_ATTACK);
        }
    }

    /**
     * @return {@code true} if the unit's Die order has run ({@link ScrOrderIds#DIE} in the state {@link #DIE_STATE_DESTROYED}), {@code false} otherwise
     */
    public boolean isDestroyed() {
        return this.getPrimaryOrder() == ScrOrderIds.DIE && this.getPrimaryOrderState() == DIE_STATE_DESTROYED;
    }

    /**
     * Returns the net speed modifier of the unit: one each for a speed increase and for the speed upgrade, minus one for a speed decrease.
     *
     * @return the net speed modifier, from {@code -1} through {@code 2}
     */
    public int getSpeedModifier() {
        return (this.getSpeedIncreaseByte() != 0 ? 1 : 0) + ((this.getStatus() & UnitStatusFlags.SPEED_UPGRADE) != 0 ? 1 : 0) -
               (this.getSpeedDecreaseByte() != 0 ? 1 : 0);
    }

    /**
     * Calculates the speed after the unit's speed modifiers ({@link #getSpeedModifier}) without changing unit state.
     * <p>
     * A net speed bonus sets a type with an upgraded top speed ({@link ScrUnitTypeView#getUpgradedTopSpeed}) to it and raises any other speed by
     * half, to at least the minimum upgraded speed; a net slowing halves the speed.
     *
     * @param units the unit type table
     * @param speed the input speed DWORD in units with eight fraction bits
     * @return the modified DWORD speed, preserving unsigned shifts and overflow
     */
    public int calculateModifiedMovementSpeed(@NotNull ScrUnitTypeView units, int speed) {
        int modifier = this.getSpeedModifier();

        if (modifier > 0) {
            int upgradedSpeed = units.getUpgradedTopSpeed(this.getUnitId() & WORD_MASK);

            if (upgradedSpeed != 0) {
                speed = upgradedSpeed;
            } else {
                speed += speed >>> 1;

                if (Integer.compareUnsigned(speed, MINIMUM_UPGRADED_SPEED) < 0) {
                    speed = MINIMUM_UPGRADED_SPEED;
                }
            }
        } else if (modifier < 0) {
            speed >>>= 1;
        }

        return speed;
    }

    /**
     * Stores the next speed of an iscript movement; a changed speed also updates the current speed and the velocity along the movement
     * direction.
     *
     * @param speed the DWORD speed after the speed modifiers ({@link UnitSpeed#calculateModifiedSpeed}), in
     *              units with eight fraction bits
     */
    public void applyIscriptMovementSpeed(int speed) {
        this.setNextSpeed(speed);

        if (this.getCurrentSpeed() != speed) {
            long velocity = FlingyMotionUtils.calculateDirectionVector(this.getMovementDirection(), speed);

            this.setCurrentSpeed(speed);
            this.setVelocityX((int) velocity);
            this.setVelocityY((int) (velocity >>> FlingyMotionUtils.DIRECTION_VECTOR_VERTICAL_SHIFT));
        }
    }

    /**
     * Turns the unit to the given direction at once: sets the heading, target heading and movement direction, rescales
     * the velocity, points the direction target at the sprite position and turns the sprite.
     *
     * @param game      the game supplying the special image offsets
     * @param direction the direction DWORD, stored and indexed as an unsigned byte
     * @throws UnsupportedOperationException if the unit has no sprite
     */
    public void resetDirection(@NotNull Game game, int direction) {
        int directionByte = direction & BYTE_MASK;

        this.setTargetHeading(directionByte);
        this.setHeading(directionByte);
        this.setMovementDirection(directionByte);

        long velocity = FlingyMotionUtils.calculateDirectionVector(directionByte, this.getCurrentSpeed());

        this.setVelocityX((int) velocity);
        this.setVelocityY((int) (velocity >>> FlingyMotionUtils.DIRECTION_VECTOR_VERTICAL_SHIFT));

        Sprite sprite = this.getSpriteOrNull();

        if (sprite == null) {
            throw Exceptions.newUnsupportedOperationException("{0}", "Native direction reset requires the unit's sprite.");
        }

        int vertical = (short) sprite.getY();
        int horizontal = (short) sprite.getX();

        if ((short) this.getDirectionTargetX() != horizontal || (short) this.getDirectionTargetY() != vertical) {
            this.setDirectionTargetX(horizontal);
            this.setDirectionTargetY(vertical);
        }

        IscriptExecutor.applySpriteDirection(game, sprite, direction);
    }

    /**
     * Tests whether the sprite position and destination share a terrain component.
     *
     * @param regions   the terrain regions
     * @param positionX the destination horizontal coordinate
     * @param positionY the destination vertical coordinate
     * @return {@code true} if the positions share a component, {@code false} otherwise
     * @throws UnsupportedOperationException if the unit has no sprite
     */
    public boolean sharesTerrainComponent(@NotNull TerrainRegions regions, int positionX, int positionY) {
        Sprite sprite = this.getSpriteOrNull();

        if (sprite == null) {
            throw Exceptions.newUnsupportedOperationException("{0}", "Terrain component lookup requires a sprite.");
        }

        return regions.sharesComponent((short) sprite.getX(), (short) sprite.getY(), positionX, positionY);
    }

    /**
     * Resets the role state that only a new unit clears and a morph keeps: the resource amount with its Larva side and resource animation aliases,
     * the resource area, the computer claim, the gathering byte and worker queue of a resource, the gather target and queue links of a worker, the
     * powerup carrier, the Nuclear Silo missile, the nuke dot and the Nydus exit.
     */
    public void resetResourceAndLinkState() {
        this.setFirstGatheringWorker(null);
        this.setLastGatheringWorker(null);
        this.setPreviousGatheringWorker(null);
        this.setNextGatheringWorker(null);
        this.setGatherTarget(null);
        this.setPowerupCarrier(null);
        this.setSiloNuke(null);
        this.setNukeDot(null);
        this.setNydusExit(null);

        this.setSiloReadyDword(0);
        this.setResources(0);
        this.setResourceAreaIndex(0);
        this.setResourceClaimByte(0);
        this.setResourceBeingGatheredByte(0);
        this.setSecondLarvaSideCount(0);
        this.setThirdLarvaSideCount(0);
        this.setFourthLarvaSideCount(0);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It
     * never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
     * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after
     * every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only the fields of this entity.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Mixes this part of the simulation state into the hash: the position, the owner, the type
     * ({@link ContentType#hashOf}), the lifecycle state and the release time.
     * <p>
     * After them, mixes the SC:R unit hash of {@link #computeStateHash(long)}, started from {@code 0}.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        super.contributeStateHash(hash, scope);

        hash.mixLong(this.computeStateHash(0L));
    }

    /**
     * Mixes the simulation fields and links of the unit into a state hash. A sprite link mixes only whether it names a sprite, as the sprite pool is
     * of the machine's scope. The unit pool columns of the machine's scope stay out ({@link StateScope#MACHINE}): the button set, the wireframe
     * randomizer, the secondary-order position and the classic event bytes; the full state hash holds them through the unit pool.
     *
     * @param hash the preceding state hash
     * @return the hash including the unit state
     */
    public long computeStateHash(long hash) {
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getPreviousPsiProviders().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getNextPsiProviders().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + (this.pool.getPsiFieldSprites().get(this.getIndex()) == UnitObjectLinks.NONE ? 0 : 1);
        hash = STATE_HASH_MULTIPLIER * hash + this.getUnitId();
        hash = STATE_HASH_MULTIPLIER * hash + this.getOwnerIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPositionX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPositionY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getHitPoints();
        hash = STATE_HASH_MULTIPLIER * hash + this.getShieldPoints();
        hash = STATE_HASH_MULTIPLIER * hash + this.getResources();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTargetResourceX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTargetResourceY();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getTargetResourceUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getResourceBeingGatheredByte();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getGatherTargets().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getGatheringResourceByte();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCarriedResourceAmount();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getFirstGatheringWorkers().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getLastGatheringWorkers().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getPreviousGatheringWorkers().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getNextGatheringWorkers().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getHeading();
        hash = STATE_HASH_MULTIPLIER * hash + this.getNextSpeed();
        hash = STATE_HASH_MULTIPLIER * hash + this.getOrderSignal();
        hash = STATE_HASH_MULTIPLIER * hash + this.getStatus();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSpeedIncreaseByte();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSpeedDecreaseByte();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementDirection();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDesiredMovementDirection();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTopSpeed();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCurrentSpeed();
        hash = STATE_HASH_MULTIPLIER * hash + this.getVelocityX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getVelocityY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementDestinationX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementDestinationY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementWaypointX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementWaypointY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDirectionTargetX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDirectionTargetY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTurnRate();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTargetHeading();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFlingyType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementControl();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFixedPositionX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFixedPositionY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getAcceleration();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPrimaryOrder();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPrimaryOrderState();
        hash = STATE_HASH_MULTIPLIER * hash + this.getOrderTargetUnitType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCooldownTimers();
        hash = STATE_HASH_MULTIPLIER * hash + this.getOrderTargetX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getOrderTargetY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPrimaryOrderCountdown();
        hash = STATE_HASH_MULTIPLIER * hash + this.getVisibilityUpdateCountdown();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementState();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFirstBuildQueueType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSecondBuildQueueType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getThirdBuildQueueType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFourthBuildQueueType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFifthBuildQueueType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getEnergy();
        hash = STATE_HASH_MULTIPLIER * hash + this.getBuildQueueIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSecondaryOrder();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDamageOverlayCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getConstructionHitPointIncrement();
        hash = STATE_HASH_MULTIPLIER * hash + this.getConstructionShieldIncrement();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRemainingBuildTime();
        hash = STATE_HASH_MULTIPLIER * hash + this.getResearchType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getUpgradeType();
        hash = STATE_HASH_MULTIPLIER * hash + this.getLarvaSpawnCountdown();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSecondLarvaSideCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getThirdLarvaSideCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getFourthLarvaSideCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSecondaryOrderState();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMovementDestinationCountdown();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPathRecalculationCountdown();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPathCollisionFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTerrainCollisionLeft();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTerrainCollisionTop();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTerrainCollisionRight();
        hash = STATE_HASH_MULTIPLIER * hash + this.getTerrainCollisionBottom();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRemainingLifetime();
        hash = STATE_HASH_MULTIPLIER * hash + (short) this.getDefensiveMatrixHealth();
        hash = STATE_HASH_MULTIPLIER * hash + this.getResourceAreaIndex();
        hash = STATE_HASH_MULTIPLIER * hash + (short) this.getLoadedUnitHandleExtensionBits();
        hash = STATE_HASH_MULTIPLIER * hash + this.getStatusCycleElapsed();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCreepTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCarryingFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getLastAttackingPlayer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getCloakCounter();
        hash = STATE_HASH_MULTIPLIER * hash + this.getParasiteFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getBlindnessState();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPreviousVisibleHitPoints();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPreviousUnitType();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getRallyTargetUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getRallyPositionX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRallyPositionY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDetectionFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRepulsionFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRepulsionDirection();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRepulsionCellX();
        hash = STATE_HASH_MULTIPLIER * hash + this.getRepulsionCellY();
        hash = STATE_HASH_MULTIPLIER * hash + this.getHighlightedOrderCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getUserActionFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSpellTargetFlags();
        hash = STATE_HASH_MULTIPLIER * hash + this.getHealingState();
        hash = STATE_HASH_MULTIPLIER * hash + this.getDefensiveMatrixTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getLockdownTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getIrradiateTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getStasisTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPlagueTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getStormTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getIrradiatingUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getIrradiateOwner();
        hash = STATE_HASH_MULTIPLIER * hash + this.getNextHitNearTargetIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getSiloNukes().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getSiloReadyDword();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getNydusExits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + (this.pool.getNukeDots().get(this.getIndex()) + 1);
        hash = STATE_HASH_MULTIPLIER * hash + this.getMaelstromTimer();
        hash = STATE_HASH_MULTIPLIER * hash + this.getAcidSporeCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.getAirStrength();
        hash = STATE_HASH_MULTIPLIER * hash + this.getGroundStrength();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMinimumHorizontalEdgeIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMaximumHorizontalEdgeIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMinimumVerticalEdgeIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getMaximumVerticalEdgeIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getPathIndex();
        hash = STATE_HASH_MULTIPLIER * hash + this.getSpiderMineCount();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getFirstInsideHangarUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getFirstOutsideHangarUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getInsideHangarCounts().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getOutsideHangarCounts().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getHangarParents().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getNextHangarUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.getHangarOutsideByte();
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getNextCloakedUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + (this.isCloakedLinked() ? 1 : 0);

        for (int position = 0; position < LOADED_UNIT_SLOTS; position++) {
            hash = STATE_HASH_MULTIPLIER * hash + (short) this.getLoadedUnitHandle(position);
        }

        for (int index = 0; index < ACID_SPORE_SLOTS; index++) {
            hash = STATE_HASH_MULTIPLIER * hash + this.getAcidSporeTimer(index);
        }

        hash = STATE_HASH_MULTIPLIER * hash + (this.pool.getSprites().get(this.getIndex()) == UnitObjectLinks.NONE ? 0 : 1);
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getSubunits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getOrderTargetUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getParentUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getMovementTargetUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getFirstOrders().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getLastOrders().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getAutomaticTargetUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getCurrentBuildUnits().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getCarriedPowerups().get(this.getIndex());
        hash = STATE_HASH_MULTIPLIER * hash + this.pool.getPowerupCarriers().get(this.getIndex());

        ComputerUnitRecord computerRecord = this.getComputerRecord();

        if (computerRecord != null) {
            hash = computerRecord.computeStateHash(hash);
        }

        return hash;
    }

    /**
     * Zeroes the position, the native unit field that is not a unit pool column. {@link UnitPool#clear()} zeroes every slot before a saved game's
     * units are restored and resets the unit pool columns of the slot to their defaults, so a cleared slot also has type, owner, status and path
     * collision flags {@code 0}, no flingy motion, skin {@code 0}, no links to other units, sprites, sprite effects or orders, no computer record,
     * no path ({@code -1}) and no local interface bytes. {@link UnitInitializer#prepareStandIn} zeroes the stand-in unit.
     */
    void clearStorage() {
        this.setPosition(0, 0);
    }

    /**
     * Resets the worker, Vulture, hangar and building role state before assigning the unit type, for a new unit and for a morph alike. The resource
     * and link state stays ({@link #resetResourceAndLinkState()}).
     */
    void resetRoleState() {
        this.writeLink(this.pool.getTargetResourceUnits(), null);
        this.setFirstHangarUnit(false, null);
        this.setFirstHangarUnit(true, null);
        this.setHangarParent(null);
        this.setPreviousHangarUnit(null);
        this.setNextHangarUnit(null);
        this.setCarriedPowerup(null);
        this.setAddon(null);

        this.pool.getTargetResourceXs().set(this.getIndex(), 0);
        this.pool.getTargetResourceYs().set(this.getIndex(), 0);
        this.setGatheringResourceByte(0);
        this.setCarriedResourceAmount(0);
        this.setSpiderMineCount(0);
        this.pool.getInsideHangarCounts().set(this.getIndex(), 0);
        this.pool.getOutsideHangarCounts().set(this.getIndex(), 0);
        this.setHangarOutsideByte(0);
        this.setHangarSpareByte(0);
        this.setRepairTimer(0);
        this.setResearchType(0);
        this.setUpgradeType(0);
        this.setUpgradeResearchTime(0);
        this.setUpgradeLevel(0);
        this.setAddonBuildType(0);
        this.setLandingByte(0);
        this.setLarvaSpawnCountdown(0);
        this.setCreepTimer(0);
    }

    /**
     * Resets the remaining lifetime, the Defensive Matrix hit points, the eight status durations (Defensive Matrix, speed increase and decrease,
     * Lockdown, Irradiate, Stasis Field, Plague, Psionic Storm) and the irradiation source.
     * <p>
     * Acid Spore and Maelstrom are reset with the other status effects ({@link #resetStatusEffectsAndLoadedUnitExtensions()}).
     */
    void resetLifetimeAndStatusDurations() {
        this.setRemainingLifetime(0);

        this.setDefensiveMatrixHealth(0);
        this.setDefensiveMatrixTimer(0);

        this.setSpeedIncreaseByte(0);
        this.setSpeedDecreaseByte(0);

        this.setLockdownTimer(0);
        this.setIrradiateTimer(0);
        this.setStasisTimer(0);
        this.setPlagueTimer(0);
        this.setStormTimer(0);

        this.setIrradiatedBy(null);
        this.setIrradiateOwner(0);
    }

    /**
     * Resets the lingering status effects and the extension bits of the loaded unit handles, keeping the base handles.
     */
    void resetStatusEffectsAndLoadedUnitExtensions() {
        this.setParasiteFlags(0);
        this.setStatusCycleElapsed(0);
        this.setBlindnessState(0);

        this.setMaelstromTimer(0);
        this.setAcidSporeCount(0);

        for (int index = 0; index < ACID_SPORE_SLOTS; index++) {
            this.setAcidSporeTimer(index, 0);
        }

        this.setLoadedUnitHandleExtensionBits(0);
    }
}
