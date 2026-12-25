package org.fogofwarlabs.sc4j.scr.game.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.map.ScrMapModelUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves SC:R harvesting as the engine {@link HarvestSystem}: a view over the unit fields, which stay where EUD and saved games address them.
 * <p>
 * A resource container holds minerals ({@link ScrResources#MINERALS}) if its base type is a mineral field, and gas ({@link ScrResources#GAS}) if it
 * is the Vespene Geyser or a gas structure ({@link #findContainerKind}); its amount is the resource WORD of the unit. A worker carries what its
 * carrying flags name ({@link CarryingFlags}). The container search is the unit finder's nearest search ({@link SpatialIndex#findNearest}), the
 * drop-off is the depot of a returning worker ({@link UnitResourceSearch#findDepot}) and the reach follows the mining and return trips
 * ({@link #isInReach}).
 * <p>
 * SC:R workers gather and deliver through their orders, so the system runs no gathering trips ({@link #findTrips()} is {@code null}). The view
 * holds no game state except the kind of the running container search and is no state hash contributor; the SC:R game mixes the stores.
 */
public final class ScrHarvestSystem implements HarvestSystem {
    /**
     * Returns the kind of resource a unit of a type holds: minerals for the three mineral fields, gas for the Vespene Geyser and the three gas
     * structures. The map model ({@link ScrMapModelUtils}) and the view read the same rule.
     *
     * @param unitType the unit type, the base type of an added type
     * @return the kind, or {@code null} for a type that holds no resources
     */
    public static @Nullable ResourceKind findContainerKind(int unitType) {
        if (unitType >= ScrUnitIds.RESOURCE_MINERAL_FIELD && unitType <= ScrUnitIds.RESOURCE_MINERAL_FIELD_TYPE_3) {
            return ScrResources.MINERALS;
        }

        if (unitType == ScrUnitIds.RESOURCE_VESPENE_GEYSER || unitType == ScrUnitIds.TERRAN_REFINERY || unitType == ScrUnitIds.ZERG_EXTRACTOR ||
            unitType == ScrUnitIds.PROTOSS_ASSIMILATOR) {
            return ScrResources.GAS;
        }

        return null;
    }


    private final @NotNull UnitFilter containerFilter;

    private @Nullable Game game;
    private @Nullable ResourceKind searchedKind;

    /**
     * Creates a {@link ScrHarvestSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrHarvestSystem() {
        this.containerFilter = this::isSearchedContainer;

        this.game         = null;
        this.searchedKind = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Fills a resource container.
     *
     * @param container the container unit
     * @param kind      the kind of resource it holds
     * @param amount    the amount it holds, at least {@code 0}
     * @throws IllegalArgumentException if the unit is not an SC:R unit, the kind is not the one the container holds or the amount is negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setResources(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit container, @NotNull ResourceKind kind, int amount) {
        ResourceKind held = this.getResourceKind(container);

        if (held != kind || amount < 0) {
            throw Exceptions.newIllegalArgumentException("The container {0} cannot hold {1} of {2}.", container.getIndex(), amount, kind);
        }

        Unit.of(container).setResources(amount);
    }

    /**
     * Returns the kind of resource a container holds.
     *
     * @param container the container unit
     * @return the kind, or {@code null} if the unit is no resource container; an emptied container (amount {@code 0}) keeps its kind
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable ResourceKind getResourceKind(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit container) {
        return findContainerKind(this.requireGame().getBaseType(Unit.of(container)));
    }

    /**
     * Returns the amount a container holds.
     *
     * @param container the container unit
     * @return the amount, {@code 0} if the unit is no resource container or is emptied
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getResourceAmount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit container) {
        return this.getResourceKind(container) != null ? Unit.of(container).getResources() : 0;
    }

    /**
     * Returns the kind of resource a worker carries.
     *
     * @param worker the worker unit
     * @return the kind, or {@code null} if the worker carries nothing
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public @Nullable ResourceKind getCarriedKind(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        int flags = Unit.of(worker).getCarryingFlags();

        if ((flags & CarryingFlags.MINERALS) != 0) {
            return ScrResources.MINERALS;
        }

        return (flags & CarryingFlags.GAS) != 0 ? ScrResources.GAS : null;
    }

    /**
     * Returns the amount a worker carries.
     *
     * @param worker the worker unit
     * @return the amount, {@code 0} if the worker carries nothing
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getCarriedAmount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        return this.getCarriedKind(worker) != null ? Unit.of(worker).getCarriedResourceAmount() : 0;
    }

    /**
     * Finds the resource container nearest to a point that holds resources.
     * <p>
     * The search is the nearest search of the SC:R unit finder ({@link SpatialIndex#findNearest}): it measures to the unit bounds and visits
     * the units outward from the point, not in slot order.
     *
     * @param kind  the kind of resource, or {@code null} for any
     * @param x     the x coordinate of the point
     * @param y     the y coordinate of the point
     * @param range the largest distance in world units from the point
     * @return the container, the first the search visits among equally near ones, or {@code null} if none is within the range
     * @throws IllegalStateException if the system is not attached or the unit finder does not exist yet
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range) {
        SpatialIndex index = this.requireGame().getEngineGame().getSystem(SpatialIndex.KEY);

        this.searchedKind = kind;

        return index.findNearest(x, y, range, this.containerFilter);
    }

    /**
     * Finds where a worker delivers what it carries.
     * <p>
     * Finds the nearest active resource depot of the worker's owner that the worker reaches on the ground ({@link UnitResourceSearch#findDepot}).
     *
     * @param worker the worker
     * @return the drop-off, or {@code null} if the worker's owner has none for what it carries
     * @throws IllegalArgumentException      if the unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit spatial index is missing or the unit accounting is not initialized
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findDropOff(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        return this.requireGame().getUnitResourceSearch().findDepot(Unit.of(worker));
    }

    /**
     * Returns the container a worker gathers from.
     *
     * @param worker the worker
     * @return the container, or {@code null} if the worker has none, or its container left the game or holds nothing
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit getGatherTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        Unit container = Unit.of(worker).getGatherTarget();

        return container != null && container.isInGame() && this.getResourceAmount(container) > 0 ? container : null;
    }


    /**
     * Checks whether a worker is close enough to a container or drop-off to gather or deliver.
     * <p>
     * A mineral field is in reach at the mining reach of a worker moving to minerals ({@link UnitHarvesting#isInMiningReach}). A gas container
     * or a drop-off is in reach when the worker moves to it and stands at its movement destination ({@link MovementSystem#isAtDestination}).
     *
     * @param worker the worker
     * @param target the container or drop-off
     * @return {@code true} if the worker reaches the target, {@code false} otherwise
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached or a unit near a mineral field has no sprite
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public boolean isInReach(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit target) {
        Game attached = this.requireGame();
        Unit scrWorker = Unit.of(worker);
        Unit scrTarget = Unit.of(target);

        if (findContainerKind(attached.getBaseType(scrTarget)) == ScrResources.MINERALS) {
            return attached.getUnitHarvesting().isInMiningReach(scrWorker, scrTarget);
        }

        return scrWorker.getMovementTargetUnit() == scrTarget && attached.getEngineGame().getSystem(MovementSystem.KEY).isAtDestination(scrWorker);
    }

    /**
     * Checks whether a unit the container search visits is a container of the searched kind that holds resources.
     *
     * @param candidate the visited unit
     * @return {@code true} if the unit is a container of the searched kind with resources, {@code false} otherwise
     */
    private boolean isSearchedContainer(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit candidate) {
        ResourceKind held = this.getResourceKind(candidate);
        ResourceKind kind = this.searchedKind;

        return held != null && (kind == null || held == kind) && Unit.of(candidate).getResources() > 0;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R harvest system is not attached.");
        }

        return attached;
    }
}
