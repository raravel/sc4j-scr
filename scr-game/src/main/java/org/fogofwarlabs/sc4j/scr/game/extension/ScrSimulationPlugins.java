package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.*;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The simulation plugins of one game ({@link ScrSimulationExtensionUtils#createPlugins}) as the simulation routines reach them: the routines report
 * their events and offer their decisions here, and this object creates the event and decision objects, captures the units they name
 * ({@link SimulationUnit}) and hands them to every plugin in extension order. A game without simulation plugins has no such object, so its
 * routines create no event or decision object.
 * <p>
 * While the plugins decide a decision of one kind, an offer of the same kind is not passed on: the routine continues with its own values.
 * <p>
 * This object is the plugins' part of the game snapshot: it writes and reads the state of every plugin in extension order, and the game can
 * snapshot only while every plugin can ({@link ScrSimulationPlugin}). It mixes into the state hash the state of the plugins that are also a
 * {@link StateHashContributor}, and nothing for the others.
 */
public final class ScrSimulationPlugins implements SnapshotContributor, StateHashContributor {
    private static @NotNull SnapshotContributor requireContributor(@NotNull ScrSimulationPlugin plugin) {
        if (!(plugin instanceof SnapshotContributor contributor)) {
            throw Exceptions.newIllegalStateException("The simulation plugin {0} cannot write or read its state in the game snapshot.", plugin);
        }

        return contributor;
    }


    private final @NotNull Game game;
    private final @NotNull ScrSimulationPlugin @NotNull [] plugins;

    // Whether the plugins are deciding a decision of each kind.
    private boolean decidingWeaponDamage;
    private boolean decidingOrder;
    private boolean decidingTarget;

    /**
     * Creates a {@link ScrSimulationPlugins} instance.
     *
     * @param game    the game
     * @param plugins the plugins in extension order, at least one
     */
    ScrSimulationPlugins(@NotNull Game game, @NotNull ScrSimulationPlugin @NotNull [] plugins) {
        this.game    = game;
        this.plugins = plugins;

        this.decidingWeaponDamage = false;
        this.decidingOrder        = false;
        this.decidingTarget       = false;
    }

    /**
     * @return the plugins in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrSimulationPlugin @NotNull [] getPlugins() {
        return this.plugins;
    }


    /**
     * Calls {@link ScrSimulationPlugin#onFrameStarted()} of every plugin.
     */
    public void startFrame() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            plugin.onFrameStarted();
        }
    }

    /**
     * Asks every plugin whether the game can be saved ({@link ScrSimulationPlugin#allowsSave()}).
     *
     * @return {@code true} if every plugin allows a save, {@code false} otherwise
     */
    public boolean allowsSave() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (!plugin.allowsSave()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Asks every plugin whether the replay of the live game is recorded ({@link ScrSimulationPlugin#allowsReplay()}).
     *
     * @return {@code true} if every plugin allows the replay, {@code false} otherwise
     */
    public boolean allowsReplay() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (!plugin.allowsReplay()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Hands a mod command to every plugin ({@link ScrSimulationPlugin#onModCommand}).
     *
     * @param player the issuing player's record
     * @param data   the command data
     */
    public void runModCommand(@NotNull Player player, byte @NotNull [] data) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            plugin.onModCommand(player, data);
        }
    }


    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (!(plugin instanceof SnapshotContributor contributor) || !contributor.canSnapshot()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Every plugin must be ready ({@link SnapshotContributor#isConcurrentCaptureReady}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (!SnapshotContributor.isConcurrentCaptureReady(plugin)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of plugins, then the state of every plugin in extension order.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if a plugin is not a {@link SnapshotContributor}
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.plugins.length);

        for (ScrSimulationPlugin plugin : this.plugins) {
            requireContributor(plugin).writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
     * @throws IllegalStateException if a plugin is not a {@link SnapshotContributor}
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.plugins.length);

        for (ScrSimulationPlugin plugin : this.plugins) {
            requireContributor(plugin).readSnapshot(reader);
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the state of every plugin that is a {@link StateHashContributor}, in extension order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (plugin instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash, scope);
            }
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks every plugin that is a {@link StateHashContributor}.
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        for (ScrSimulationPlugin plugin : this.plugins) {
            if (plugin instanceof StateHashContributor contributor && contributor.hasMachineState()) {
                return true;
            }
        }

        return false;
    }


    /**
     * Offers the base damage of a weapon hit ({@link WeaponDamageDecision}).
     *
     * @param weapon       the weapons.dat entry, or {@code -1} for damage without a weapon
     * @param source       the attacking unit, or {@code null} for none
     * @param sourcePlayer the attacking player slot
     * @param target       the hit unit
     * @param damage       the base damage with eight fractional bits
     * @return the decision, which the plugins decided unless a weapon damage decision is being decided
     */
    public @NotNull WeaponDamageDecision decideWeaponDamage(int weapon, @Nullable Unit source, int sourcePlayer, @NotNull Unit target, int damage) {
        WeaponDamageDecision decision = new WeaponDamageDecision(weapon, this.captureNullable(source), sourcePlayer, this.capture(target), damage);

        if (this.decidingWeaponDamage) {
            return decision;
        }

        this.decidingWeaponDamage = true;

        try {
            this.decide(decision);
        } finally {
            this.decidingWeaponDamage = false;
        }

        return decision;
    }

    /**
     * Offers an order issued to a unit ({@link OrderDecision}) and reports it ({@link OrderIssuedEvent}) unless it is rejected. The Die order and
     * the orders of a turret are reported without a decision.
     *
     * @param unit               the receiving unit
     * @param orderId            the orders.dat entry
     * @param targetUnit         the target unit, or {@code null} for a position target
     * @param positionX          the target X coordinate
     * @param positionY          the target Y coordinate
     * @param requestedPositionX the X coordinate the order was asked for
     * @param requestedPositionY the Y coordinate the order was asked for
     * @param targetUnitType     the target unit type of a build or placement order
     * @param queued             whether the order is requested as a queued order
     * @return the decision, which the plugins decided unless it offers no decision
     */
    public @NotNull OrderDecision decideOrder(@NotNull Unit unit,
                                              int orderId,
                                              @Nullable Unit targetUnit,
                                              int positionX, int positionY,
                                              int requestedPositionX, int requestedPositionY,
                                              int targetUnitType,
                                              boolean queued) {
        boolean turret = this.isTurret(unit);
        SimulationUnit captured = this.capture(unit);
        OrderDecision decision = new OrderDecision(captured,
                                                   orderId,
                                                   targetUnit,
                                                   positionX, positionY,
                                                   requestedPositionX, requestedPositionY,
                                                   targetUnitType,
                                                   queued,
                                                   false);

        if (!this.decidingOrder && !turret && orderId != ScrOrderIds.DIE) {
            this.offerOrder(decision);
        }

        if (!decision.isRejected() && !turret) {
            this.report(new OrderIssuedEvent(captured,
                                             decision.getOrderId(),
                                             this.captureNullable(decision.getTargetUnit()),
                                             decision.getPositionX(), decision.getPositionY(),
                                             targetUnitType,
                                             queued));
        }

        return decision;
    }

    /**
     * Offers an order a game routine inserts into a unit's queue ({@link OrderDecision#isInserted()}); it reports no event.
     *
     * @param unit           the receiving unit
     * @param orderId        the orders.dat entry
     * @param targetUnit     the target unit, or {@code null} for a position target
     * @param positionX      the target X coordinate
     * @param positionY      the target Y coordinate
     * @param targetUnitType the target unit type, or {@link ScrUnitIds#NONE} for none
     * @return the decision the plugins decided, or {@code null} for the Die order, an order of a turret and while an order is being decided
     */
    public @Nullable OrderDecision decideInsertedOrder(@NotNull Unit unit,
                                                       int orderId,
                                                       @Nullable Unit targetUnit,
                                                       int positionX, int positionY,
                                                       int targetUnitType) {
        if (this.decidingOrder || orderId == ScrOrderIds.DIE || this.isTurret(unit)) {
            return null;
        }

        OrderDecision decision = new OrderDecision(this.capture(unit),
                                                   orderId,
                                                   targetUnit,
                                                   positionX, positionY,
                                                   positionX, positionY,
                                                   targetUnitType,
                                                   false,
                                                   true);

        this.offerOrder(decision);

        return decision;
    }

    private void offerOrder(@NotNull OrderDecision decision) {
        this.decidingOrder = true;

        try {
            this.decide(decision);
        } finally {
            this.decidingOrder = false;
        }
    }

    /**
     * Offers the target an automatic target search found ({@link TargetAcquisitionDecision}) and reports the target the search keeps
     * ({@link TargetAcquiredEvent}).
     *
     * @param unit   the searching unit
     * @param target the found target, or {@code null} for none, which offers no decision
     * @return the target the search finds, or {@code null} for none
     */
    public @Nullable Unit decideAcquiredTarget(@NotNull Unit unit, @Nullable Unit target) {
        if (target == null) {
            return null;
        }

        SimulationUnit captured = this.capture(unit);
        TargetAcquisitionDecision decision = new TargetAcquisitionDecision(captured, target);

        if (!this.decidingTarget) {
            this.decidingTarget = true;

            try {
                this.decide(decision);
            } finally {
                this.decidingTarget = false;
            }
        }

        Unit decided = decision.getTarget();

        if (decided != null) {
            this.report(new TargetAcquiredEvent(captured, this.capture(decided)));
        }

        return decided;
    }


    /**
     * Adjusts the maximum range of a unit's weapon through every plugin ({@link ScrSimulationPlugin#adjustWeaponRange}).
     *
     * @param unit   the attacking unit or turret
     * @param weapon the weapons.dat entry
     * @param range  the range in pixels after the native bonuses
     * @return the adjusted range in pixels
     */
    public int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            range = plugin.adjustWeaponRange(unit, weapon, range);
        }

        return range;
    }

    /**
     * Adjusts a movement speed of a unit through every plugin ({@link ScrSimulationPlugin#adjustMovementSpeed}).
     *
     * @param unit  the unit
     * @param speed the speed after the speed modifiers in {@code 1/256} pixels per frame
     * @return the adjusted speed
     */
    public int adjustMovementSpeed(@NotNull Unit unit, int speed) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            speed = plugin.adjustMovementSpeed(unit, speed);
        }

        return speed;
    }

    /**
     * Adjusts the acceleration of a unit through every plugin ({@link ScrSimulationPlugin#adjustAcceleration}).
     *
     * @param unit         the unit
     * @param acceleration the acceleration after the speed modifiers
     * @return the adjusted acceleration
     */
    public int adjustAcceleration(@NotNull Unit unit, int acceleration) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            acceleration = plugin.adjustAcceleration(unit, acceleration);
        }

        return acceleration;
    }

    /**
     * Adjusts the maximum hit points of a unit through every plugin ({@link ScrSimulationPlugin#adjustMaximumHitPoints}).
     *
     * @param unit             the unit
     * @param maximumHitPoints the {@code units.dat} hit points of the unit's type in {@code 1/256} points
     * @return the adjusted maximum hit points
     */
    public int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            maximumHitPoints = plugin.adjustMaximumHitPoints(unit, maximumHitPoints);
        }

        return maximumHitPoints;
    }


    /**
     * Reports a created unit ({@link UnitCreatedEvent}).
     *
     * @param unit the created unit
     */
    public void reportUnitCreated(@NotNull Unit unit) {
        this.report(new UnitCreatedEvent(this.capture(unit)));
    }

    /**
     * Reports a completed unit ({@link UnitCompletedEvent}).
     *
     * @param unit the completed unit
     */
    public void reportUnitCompleted(@NotNull Unit unit) {
        this.report(new UnitCompletedEvent(this.capture(unit)));
    }

    /**
     * Reports a unit that starts to die ({@link UnitDiedEvent}).
     *
     * @param unit         the dying unit
     * @param killer       the attacking unit of the lethal damage, or {@code null} for none
     * @param killerPlayer the player slot the death is credited to, or {@code -1} for none
     * @param weapon       the weapons.dat entry of the lethal weapon damage, or {@code -1} for none
     */
    public void reportUnitDied(@NotNull Unit unit, @Nullable Unit killer, int killerPlayer, int weapon) {
        this.report(new UnitDiedEvent(this.capture(unit), this.captureNullable(killer), killerPlayer, weapon));
    }

    /**
     * Reports a sprite an image's iscript created ({@link SpriteCreatedEvent}).
     *
     * @param sprite      the created sprite
     * @param sourceImage the image whose iscript created it
     * @param source      the sprite of that image
     */
    public void reportSpriteCreated(@NotNull Sprite sprite, @NotNull SpriteImage sourceImage, @NotNull Sprite source) {
        this.report(new SpriteCreatedEvent(sprite.getPoolIndex(), sprite.getSpriteTypeId(), source.getPoolIndex(), sourceImage.getImageTypeId()));
    }

    /**
     * Reports hit point damage to a unit ({@link UnitDamagedEvent}).
     *
     * @param target       the damaged unit
     * @param source       the attacking unit, or {@code null} for none
     * @param sourcePlayer the attacking player slot, or {@code -1} for none
     * @param weapon       the weapons.dat entry of the weapon, or {@code -1} for none
     * @param damage       the hit point damage with eight fractional bits
     */
    public void reportUnitDamaged(@NotNull Unit target, @Nullable Unit source, int sourcePlayer, int weapon, int damage) {
        this.report(new UnitDamagedEvent(this.capture(target), this.captureNullable(source), sourcePlayer, weapon, damage));
    }

    /**
     * Reports a unit a producer trained ({@link UnitTrainedEvent}).
     *
     * @param unit     the trained unit
     * @param producer the producing unit
     */
    public void reportUnitTrained(@NotNull Unit unit, @NotNull Unit producer) {
        this.report(new UnitTrainedEvent(this.capture(unit), this.capture(producer)));
    }

    /**
     * Reports a finished research ({@link ResearchCompletedEvent}).
     *
     * @param unit       the researching building
     * @param technology the techdata.dat entry
     */
    public void reportResearchCompleted(@NotNull Unit unit, int technology) {
        this.report(new ResearchCompletedEvent(this.capture(unit), technology));
    }

    /**
     * Reports a finished upgrade ({@link UpgradeCompletedEvent}).
     *
     * @param unit    the upgrading building
     * @param upgrade the upgrades.dat entry
     * @param level   the new upgrade level
     */
    public void reportUpgradeCompleted(@NotNull Unit unit, int upgrade, int level) {
        this.report(new UpgradeCompletedEvent(this.capture(unit), upgrade, level));
    }

    /**
     * Reports a cast technology ({@link SpellCastEvent}).
     *
     * @param caster     the casting unit
     * @param technology the techdata.dat entry
     * @param target     the target unit, or {@code null} for none
     * @param positionX  the target X coordinate
     * @param positionY  the target Y coordinate
     */
    public void reportSpellCast(@NotNull Unit caster, int technology, @Nullable Unit target, int positionX, int positionY) {
        this.report(new SpellCastEvent(this.capture(caster), technology, this.captureNullable(target), positionX, positionY));
    }

    /**
     * Reports a created bullet ({@link BulletCreatedEvent}).
     *
     * @param bullet     the bullet
     * @param weapon     the weapons.dat entry
     * @param ownerIndex the owning player slot
     * @param source     the unit that fired
     * @param target     the target unit, or {@code null} for a position target
     * @param targetX    the target X coordinate
     * @param targetY    the target Y coordinate
     */
    public void reportBulletCreated(ProjectilePhase.@NotNull Bullet bullet,
                                    int weapon,
                                    int ownerIndex,
                                    @NotNull Unit source, @Nullable Unit target,
                                    int targetX, int targetY) {
        this.report(new BulletCreatedEvent(bullet, weapon, ownerIndex, this.capture(source), this.captureNullable(target), targetX, targetY));
    }

    /**
     * Reports a bullet hit ({@link BulletHitEvent}).
     *
     * @param bullet     the bullet
     * @param weapon     the weapons.dat entry
     * @param ownerIndex the owning player slot
     * @param source     the unit that fired, or {@code null} if it is gone
     * @param target     the target unit, or {@code null} for a position target
     * @param targetX    the target X coordinate
     * @param targetY    the target Y coordinate
     * @param missed     whether the bullet missed its target unit
     */
    public void reportBulletHit(ProjectilePhase.@NotNull Bullet bullet,
                                int weapon,
                                int ownerIndex,
                                @Nullable Unit source, @Nullable Unit target,
                                int targetX, int targetY,
                                boolean missed) {
        this.report(new BulletHitEvent(bullet,
                                       weapon,
                                       ownerIndex,
                                       this.captureNullable(source), this.captureNullable(target),
                                       targetX, targetY,
                                       missed));
    }

    /**
     * Reports a unit that changes its owner ({@link OwnerChangedEvent}), before the change; a turret is not reported.
     *
     * @param unit  the unit, with its previous owner
     * @param owner the new owner's player slot
     */
    public void reportOwnerChanged(@NotNull Unit unit, int owner) {
        if (!this.isTurret(unit)) {
            this.report(new OwnerChangedEvent(this.capture(unit), unit.getOwnerIndex(), owner));
        }
    }

    /**
     * Reports a loaded unit ({@link UnitLoadedEvent}).
     *
     * @param unit      the loaded unit
     * @param transport the transport or Bunker
     */
    public void reportUnitLoaded(@NotNull Unit unit, @NotNull Unit transport) {
        this.report(new UnitLoadedEvent(this.capture(unit), this.capture(transport)));
    }

    /**
     * Reports a unit that left its transport ({@link UnitUnloadedEvent}).
     *
     * @param unit      the unloaded unit
     * @param transport the transport or Bunker
     */
    public void reportUnitUnloaded(@NotNull Unit unit, @NotNull Unit transport) {
        this.report(new UnitUnloadedEvent(this.capture(unit), this.capture(transport)));
    }

    /**
     * Reports a player who left ({@link PlayerLeftEvent}).
     *
     * @param playerIndex the player slot
     * @param reason      the signed departure reason
     */
    public void reportPlayerLeft(int playerIndex, int reason) {
        this.report(new PlayerLeftEvent(playerIndex, reason));
    }

    /**
     * Reports a player's result ({@link PlayerResultEvent}).
     *
     * @param playerIndex  the player slot
     * @param victoryState the victory state BYTE
     */
    public void reportPlayerResult(int playerIndex, int victoryState) {
        this.report(new PlayerResultEvent(playerIndex, victoryState));
    }

    private void report(@NotNull SimulationEvent event) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            plugin.onEvent(event);
        }
    }

    private void decide(@NotNull SimulationDecision decision) {
        for (ScrSimulationPlugin plugin : this.plugins) {
            plugin.decide(decision);
        }
    }

    private @NotNull SimulationUnit capture(@NotNull Unit unit) {
        int handle = this.game.getUnitSystem().requireUnitPool().getHandle(unit.getIndex());

        return new SimulationUnit(unit, handle, unit.getUnitId(), unit.getOwnerIndex());
    }

    private @Nullable SimulationUnit captureNullable(@Nullable Unit unit) {
        return unit == null ? null : this.capture(unit);
    }

    /**
     * @param unit the unit
     * @return {@code true} if the unit is a turret, which follows its unit, {@code false} otherwise
     */
    private boolean isTurret(@NotNull Unit unit) {
        return (this.game.requireGameData().getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.SUBUNIT) != 0;
    }

    /**
     * Closes every plugin ({@link ScrSimulationPlugin#close()}) in reverse extension order. A plugin whose close fails does not keep the later
     * plugins from closing.
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    public void close() {
        RuntimeException failure = null;

        for (int index = this.plugins.length - 1; index >= 0; index--) {
            try {
                this.plugins[index].close();
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }
}
