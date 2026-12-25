package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSteps;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.order.UnitOrderEligibility;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R construction as the engine {@link ConstructionSystem}: the native build orders of the workers, picked by the worker's base type
 * (Place Building for an SCV, Drone Start Build for a Drone, Place Protoss Building for a Probe), and Place Add-on for a building that takes an
 * add-on, with the native placement test of the game ({@link UnitPlacement}) as the site check and {@link ScrPlacementRules} as the placement
 * rules. The system holds no state and contributes nothing to the state hash.
 * <p>
 * A unit may construct a type when it has an order that places the type: the build order of its base type for a type that is no add-on, Place
 * Add-on for an add-on and a {@code units.dat} building as the unit. Then, in this order: the production requirements of the type
 * ({@link ScrRequirementSystem#checkBuild}) and the requirement script of the order, the native test of a Drone that is building or landing
 * uninterruptibly, the supply ({@link SupplyCheck}) and the minerals and gas of the owner. These are the tests of the native build command
 * ({@link UnitOrderEligibility#canPlace}, {@link UnitConstruction#place}) without their side effects. A site is snapped to the tile grid as the
 * build command snaps it: its footprint starts at the tile that holds the site's center less half the {@code units.dat} placement box; a first
 * tile outside the map is an invalid target, and the site's verdict is the placement code of the unit's footprint
 * ({@link UnitPlacement#getPlacementCode}). An add-on's site is the add-on's footprint and then the footprint of the unit's type whose first tile
 * lies the add-on's {@code units.dat} offset in whole tiles before it, as the build command checks both. An order is the native placement of the
 * order ({@link UnitConstruction#place}) at the footprint's center, for an add-on at the center of the unit's footprint: it resets the unit's
 * build queue and pushes the type, or records the add-on type of a building; the cost is spent when the building is placed.
 * <p>
 * A worker's construction type is the queued type of its build order (Drone Start Build, Drone Build, Drone Land, Place Building, Place
 * Protoss Building) or the type of the building an SCV constructs (Constructing Building, whose target is the building); a building's is the
 * add-on type of its Place Add-on order or the type of the add-on it constructs (the Build Add-on secondary order, whose current build unit is
 * the add-on). A building is under construction while its type is a {@code units.dat} building and it lacks the completed status; its remaining
 * time is its native remaining build time, out of the type's build time. A cancellation is the native one
 * ({@link UnitConstruction#cancelBuildingUnit}); the native Cancel Build and Cancel Morph commands reach it through the player actions with their
 * request ({@link #cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}).
 * <p>
 * The build orders place, construct and complete the buildings in the unit phase of the SC:R frame sequence, so this system is not a tick phase of
 * the game and carries out no steps of the engine's standard build order ({@link #findSteps()} is {@code null}).
 */
public final class ScrConstructionSystem implements ConstructionSystem {
    /**
     * The order value of a unit that places a building type by no order.
     */
    private static final int NO_ORDER = -1;

    /**
     * Returns the SC:R construction system of an engine game.
     *
     * @param game the engine game of an SC:R game
     * @return the construction system
     * @throws IllegalStateException if the game's construction system is not the SC:R one
     */
    public static @NotNull ScrConstructionSystem of(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        if (!(game.getSystem(ConstructionSystem.KEY) instanceof ScrConstructionSystem construction)) {
            throw Exceptions.newIllegalStateException("The game has no SC:R construction system.");
        }

        return construction;
    }


    /**
     * Returns the native build order of a worker's base type.
     *
     * @param baseType the base type of the worker
     * @return the build order, or {@link #NO_ORDER} for a type that constructs no building
     */
    private static int getBuildOrder(int baseType) {
        return switch (baseType) {
            case ScrUnitIds.TERRAN_SCV -> ScrOrderIds.PLACE_BUILDING;
            case ScrUnitIds.ZERG_DRONE -> ScrOrderIds.DRONE_START_BUILD;
            case ScrUnitIds.PROTOSS_PROBE -> ScrOrderIds.PLACE_PROTOSS_BUILDING;
            default -> NO_ORDER;
        };
    }

    /**
     * Checks whether an order of a worker walks to place its queued building.
     *
     * @param orderId the primary order of the worker
     * @return {@code true} for Drone Start Build, Drone Build, Drone Land, Place Building and Place Protoss Building, {@code false} otherwise
     */
    private static boolean isPlacingOrder(int orderId) {
        return switch (orderId) {
            case ScrOrderIds.DRONE_START_BUILD, ScrOrderIds.DRONE_BUILD, ScrOrderIds.DRONE_LAND, ScrOrderIds.PLACE_BUILDING,
                 ScrOrderIds.PLACE_PROTOSS_BUILDING -> true;
            default -> false;
        };
    }


    private @Nullable Game game;
    private @Nullable ScrPlacementRules placementRules;

    /**
     * Creates a {@link ScrConstructionSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrConstructionSystem() {
        this.game           = null;
        this.placementRules = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        Game scrGame = game.getSystem(Game.SYSTEM_KEY);

        this.game           = scrGame;
        this.placementRules = new ScrPlacementRules(scrGame, null);
    }

    /**
     * @return the rules of where buildings may stand
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull PlacementRules getPlacementRules() {
        ScrPlacementRules rules = this.placementRules;

        if (rules == null) {
            throw Exceptions.newIllegalStateException("The SC:R construction system is not attached.");
        }

        return rules;
    }

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     * @throws IllegalArgumentException if the worker is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable UnitType getConstructionType(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        Unit unit = Unit.of(worker);
        int order = unit.getPrimaryOrder();
        Unit building = unit.getOrderTargetUnit();
        Unit addon = unit.getCurrentBuildUnit();
        int unitType;

        if (isPlacingOrder(order)) {
            unitType = UnitQueries.getQueuedType(unit);
        } else if (order == ScrOrderIds.CONSTRUCTING_BUILDING && building != null) {
            unitType = building.getUnitId();
        } else if (order == ScrOrderIds.PLACE_ADDON) {
            unitType = unit.getAddonBuildType();
        } else if (unit.getSecondaryOrder() == ScrOrderIds.BUILD_ADDON && addon != null) {
            unitType = addon.getUnitId();
        } else {
            return null;
        }

        return UnitTypeIdUtils.findUnitType(this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND), unitType);
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     * @throws IllegalArgumentException if the worker is not an SC:R unit
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit getConstructedBuilding(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        Unit unit = Unit.of(worker);

        if (unit.getSecondaryOrder() == ScrOrderIds.BUILD_ADDON) {
            return unit.getCurrentBuildUnit();
        }

        return unit.getPrimaryOrder() == ScrOrderIds.CONSTRUCTING_BUILDING ? unit.getOrderTargetUnit() : null;
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     * @throws IllegalArgumentException if the building is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getConstructionRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        return this.isUnderConstruction(unit) ? unit.getRemainingBuildTime() : 0;
    }

    /**
     * Returns the total ticks of the construction of a building.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     * @throws IllegalArgumentException if the building is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getConstructionTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        return this.isUnderConstruction(unit) ? this.getUnitTypes().getBuildTime(unit.getUnitId()) : 0;
    }

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return the cost
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return this.requireGame().getEngineGame().getSystem(ProductionSystem.KEY).getCost(type);
    }

    /**
     * Checks whether an order to construct checks the site ({@link #orderConstruction}). If so, the order applies
     * {@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType, int, int)}; otherwise it checks the worker and the type,
     * and the site is checked when the building is placed.
     * <p>
     * The default returns {@code false}: the site is checked when the worker places the building.
     *
     * @return {@code true}
     */
    @Override
    public boolean isSiteCheckedOnOrder() {
        return true;
    }


    /**
     * Checks whether a worker may construct a building type for its owner, wherever its site is, by the rules {@link #orderConstruction} applies.
     * <p>
     * Checks in this order: an order of the unit that places the type, the requirements, the Drone's own order, the supply, the minerals and
     * the gas. A unit without an order that places the type gets {@link ActionVerdict#UNSUPPORTED}, a failed requirement script its
     * requirement result, a Drone that is building or landing uninterruptibly {@link ActionVerdict#BUSY}, and a missing supply, minerals or gas
     * the verdict of what is missing.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, else why not
     * @throws IllegalArgumentException if the worker is not an SC:R unit or the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type) {
        Game attached = this.requireGame();
        Unit unit = Unit.of(worker);
        int baseType = attached.getBaseType(unit);
        int unitType = this.toUnitType(type);
        int order = this.getPlacingOrder(unit, unitType);
        ScrUnitTypeView units = this.getUnitTypes();

        if (order == NO_ORDER || unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int owner = unit.getOwnerIndex();
        int requirement = attached.getRequirements().checkBuild(unit, unitType, owner);

        if (requirement == 0) {
            requirement = attached.getRequirements().checkOrder(unit, order, owner);
        }

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (baseType == ScrUnitIds.ZERG_DRONE &&
            (unit.getPrimaryOrder() == ScrOrderIds.DRONE_BUILD ||
             unit.getPrimaryOrder() == ScrOrderIds.DRONE_LAND &&
             (unit.getStatus() & (UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE | UnitStatusFlags.ISCRIPT_NO_BREAK)) != 0)) {
            return ActionVerdict.BUSY;
        }

        if (attached.getSupplyCheck().check(unitType, owner) != SupplyCheck.PASSED) {
            return ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
        }

        Player player = attached.getPlayerTable().getPlayer(owner);

        if (player != null && player.getMinerals() < units.getMineralCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player != null && player.getGas() < units.getGasCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a worker may construct a building type at a site:
     * {@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}, then the site by the placement rules with the worker as
     * builder, as the placement of the building checks it ({@link ConstructionSteps}).
     * <p>
     * The site is the snapped footprint, checked by the native placement test as the native build command checks it; an add-on's site is
     * checked with the footprint of the unit's type at the add-on's offset after it.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     * @throws IllegalArgumentException if the worker is not an SC:R unit or the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        ActionVerdict verdict = this.checkConstruction(worker, type);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        Game attached = this.requireGame();
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int tileX = ScrPlacementRules.toFootprintTile(x, units.getPlacementWidth(unitType));
        int tileY = ScrPlacementRules.toFootprintTile(y, units.getPlacementHeight(unitType));

        if (Integer.compareUnsigned(tileX, attached.getMap().getWidth()) >= 0 || Integer.compareUnsigned(tileY, attached.getMap().getHeight()) >= 0) {
            return ActionVerdict.INVALID_TARGET;
        }

        int code = this.getSitePlacementCode(Unit.of(worker), unitType, tileX, tileY);

        return ActionVerdict.ofSite(ScrPlacementRules.toVerdict(code));
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     * <p>
     * The worker's position must be at most the reach away from the snapped footprint on both axes.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public boolean isNearSite(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int width = units.getPlacementWidth(unitType);
        int height = units.getPlacementHeight(unitType);
        int left = ScrPlacementRules.toFootprintTile(x, width) * TerrainTileset.TILE_SIZE;
        int top = ScrPlacementRules.toFootprintTile(y, height) * TerrainTileset.TILE_SIZE;
        int right = left + width - 1;
        int bottom = top + height - 1;
        int distanceX = Math.max(0, Math.max(left - worker.getPositionX(), worker.getPositionX() - right));
        int distanceY = Math.max(0, Math.max(top - worker.getPositionY(), worker.getPositionY() - bottom));

        return distanceX <= reach && distanceY <= reach;
    }

    /**
     * Orders a worker to construct a building at a site after checking it
     * ({@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType)}, with the site if {@link #isSiteCheckedOnOrder()}). The
     * worker goes there and places the building; the cost is spent at the placement. The build order is issued with the request and the
     * building type as target operand. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * The build order is the order the request asks for or, without one, the order the system chooses. The system gives the worker that order
     * or refuses it.
     * <p>
     * Without a requested order, the worker and the site are checked as the native build command checks them, and the unit's own build order
     * is placed on the snapped footprint ({@link UnitConstruction#place}); an add-on uses the footprint of the unit's type at the add-on's
     * offset. A request without command may ask only for the unit's own build order; any other order is refused
     * ({@link ActionVerdict#UNSUPPORTED}) and nothing changes. A preview of a command's request gets these checks whatever order it asks for.
     * <p>
     * An executing request that a command carries gives the construction in the command's form
     * ({@link #orderConstruction(Unit, int, int, int, int, int)}) with the requested order, without the checks of the worker.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the system chooses
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException      if the worker is not an SC:R unit, the type is not a unit type of the game or the order type is not registered in the game content
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs or the requested order of a command's request is not a construction order
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker,
                                                    @NotNull UnitType type, int x, int y, @Nullable OrderType orderType) {
        Game attached = this.requireGame();
        Unit unit = Unit.of(worker);
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int tileX = ScrPlacementRules.toFootprintTile(x, units.getPlacementWidth(unitType));
        int tileY = ScrPlacementRules.toFootprintTile(y, units.getPlacementHeight(unitType));
        boolean command = request.findCommand() != null;

        if (orderType != null && command && !request.isPreview()) {
            int orderId = ScrNativeIds.toNative(attached.getEngineGame().getContent().getDefinition(), orderType);

            return this.orderConstruction(unit, orderId, unitType, tileX, tileY, attached.requireFrame().getInstructionLimit());
        }

        int order = this.getPlacingOrder(unit, unitType);

        if (orderType != null && !command && ScrNativeIds.toNative(attached.getEngineGame().getContent().getDefinition(), orderType) != order) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.checkConstruction(worker, type, x, y);

        if (!verdict.isAllowed() || request.isPreview()) {
            return verdict;
        }

        int positionX = this.toOrderPositionX(unit, unitType, tileX);
        int positionY = this.toOrderPositionY(unit, unitType, tileY);
        boolean placed = attached.getUnitConstruction().place(unit,
                                                              order,
                                                              unitType,
                                                              positionX, positionY,
                                                              attached.requireFrame().getInstructionLimit());

        return placed ? ActionVerdict.ALLOWED : ActionVerdict.BUSY;
    }

    /**
     * Orders a worker to construct a building type at a site in the form of the native build command, after the command tested the worker with
     * the command's order ({@link UnitOrderEligibility#canPlace}): the construction of a command's request with the command's order
     * ({@link #orderConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType, int, int, OrderType)}) and a build command
     * that the engine cannot order, for a type without engine type, take this form.
     * <p>
     * The site is checked as {@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType, int, int)} checks it, and the first
     * failing placement code shows its text on the status line of the worker's owner. Then the native placement gives the worker the command's
     * order on the footprint, for an add-on on the footprint of the worker's type at the add-on's offset ({@link UnitConstruction#place}); it
     * tests a busy Drone and the cost and shows the cost's text.
     *
     * @param worker           the worker
     * @param orderId          the construction order of the command
     * @param unitType         the building type
     * @param tileX            the horizontal tile coordinate of the footprint's left edge
     * @param tileY            the vertical tile coordinate of the footprint's top edge
     * @param instructionLimit the order animation budget of the command
     * @return {@link ActionVerdict#ALLOWED} if the worker took the order, the verdict of a refused site, or {@link ActionVerdict#BUSY} if the native placement refused the worker or the cost
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is not a construction order
     */
    public @NotNull ActionVerdict orderConstruction(@NotNull Unit worker, int orderId, int unitType, int tileX, int tileY, int instructionLimit) {
        Game attached = this.requireGame();
        int code = this.getSitePlacementCode(worker, unitType, tileX, tileY);

        if (code != PlacementResult.VALID) {
            attached.getInterfaceLink().getCommandErrorEvents().raiseStatusText(worker.getOwnerIndex(), PlacementResult.getMessageId(code));

            return ActionVerdict.ofSite(ScrPlacementRules.toVerdict(code));
        }

        int positionX = this.toOrderPositionX(worker, unitType, tileX);
        int positionY = this.toOrderPositionY(worker, unitType, tileY);
        boolean placed = attached.getUnitConstruction().place(worker, orderId, unitType, positionX, positionY, instructionLimit);

        return placed ? ActionVerdict.ALLOWED : ActionVerdict.BUSY;
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     * <p>
     * A Terran or Protoss building refunds {@code 3/4} of its cost, a Drone-built Zerg building refunds {@code 3/4} and restores its Drone, and a
     * Zerg building morph reverts to its previous building.
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     * @throws IllegalArgumentException      if the building is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancelConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        return this.isUnderConstruction(unit) && this.cancelUnit(unit);
    }

    /**
     * Cancels the construction of a building for the request of an action ({@link PlayerActions#cancel} for
     * a building under construction), which has checked that the request's player owns the building. A preview request
     * ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose construction rules depend on the command that carries
     * the request overrides this method.
     * <p>
     * The default answers a preview by whether the building is under construction
     * ({@link UnitLifecycleState#UNDER_CONSTRUCTION}) and cancels the construction of an executing request
     * ({@link #cancelConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit)}).
     * <p>
     * A request of the native Cancel Build or Cancel Morph command cancels in the command's form: the native cancellation of the unit, also of
     * an Egg or a Cocoon ({@link UnitConstruction#cancelBuildingUnit}), or its tests for a preview
     * ({@link UnitConstruction#canCancelBuildingUnit}). The cancellation refuses a complete unit. Cancel Train cancels nothing at a unit
     * without the completed status. A request without native command is handled as by the default.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param building the building
     * @return {@link ActionVerdict#ALLOWED} if the construction was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs, else why not
     * @throws IllegalArgumentException      if the building is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached, or the order pool is missing for a unit that is not a grounded building
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict cancelConstruction(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.CANCEL_BUILD, ReplayCommandIds.CANCEL_MORPH -> this.cancelUnit(request, Unit.of(building));
            case ReplayCommandIds.CANCEL_TRAIN -> ActionVerdict.NOT_COMPLETE;
            default -> ConstructionSystem.super.cancelConstruction(request, building);
        };
    }


    /**
     * Cancels a unit in the form of the native Cancel Build and Cancel Morph commands
     * ({@link #cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}); a preview only checks.
     */
    private @NotNull ActionVerdict cancelUnit(@NotNull ActionRequest request, @NotNull Unit unit) {
        boolean cancelled = request.isPreview() ? this.requireGame().getUnitConstruction().canCancelBuildingUnit(unit) : this.cancelUnit(unit);

        return cancelled ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }

    /**
     * Cancels a unit by the native cancellation ({@link UnitConstruction#cancelBuildingUnit}) with the instruction limit of the current frame.
     */
    private boolean cancelUnit(@NotNull Unit unit) {
        Game attached = this.requireGame();

        return attached.getUnitConstruction().cancelBuildingUnit(unit, attached.requireFrame().getInstructionLimit());
    }

    /**
     * Returns the native order with which a unit places a building type: Place Add-on for an add-on and a {@code units.dat} building as the unit,
     * else the build order of the unit's base type for a type that is no add-on; {@link #NO_ORDER} if the unit places the type by no order.
     */
    private int getPlacingOrder(@NotNull Unit unit, int unitType) {
        ScrUnitTypeView units = this.getUnitTypes();

        if ((units.getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            return (units.getFlags(unit.getUnitId()) & UnitTypeFlags.BUILDING) != 0 ? ScrOrderIds.PLACE_ADDON : NO_ORDER;
        }

        return getBuildOrder(this.requireGame().getBaseType(unit));
    }

    /**
     * Returns the x coordinate at which a unit's order places a building type on the snapped footprint whose first column is given: the
     * footprint's center, for an add-on the center of the unit's footprint at the add-on's offset ({@link UnitPlacement#toAddonParentTile}).
     */
    private int toOrderPositionX(@NotNull Unit unit, int unitType, int tileX) {
        ScrUnitTypeView units = this.getUnitTypes();

        if ((units.getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            int parentX = UnitPlacement.toAddonParentTile(tileX, units.getAddonHorizontalOffset(unitType));

            return ScrPlacementRules.toFootprintCenter(parentX, units.getPlacementWidth(unit.getUnitId()));
        }

        return ScrPlacementRules.toFootprintCenter(tileX, units.getPlacementWidth(unitType));
    }

    /**
     * Returns the y coordinate at which a unit's order places a building type on the snapped footprint whose first row is given: the footprint's
     * center, for an add-on the center of the unit's footprint at the add-on's offset ({@link UnitPlacement#toAddonParentTile}).
     */
    private int toOrderPositionY(@NotNull Unit unit, int unitType, int tileY) {
        ScrUnitTypeView units = this.getUnitTypes();

        if ((units.getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            int parentY = UnitPlacement.toAddonParentTile(tileY, units.getAddonVerticalOffset(unitType));

            return ScrPlacementRules.toFootprintCenter(parentY, units.getPlacementHeight(unit.getUnitId()));
        }

        return ScrPlacementRules.toFootprintCenter(tileY, units.getPlacementHeight(unitType));
    }

    /**
     * Returns the placement code of a building site as the native build command checks it: the code of the type's footprint on the snapped tiles
     * and, for an add-on whose footprint permits it, the code of the unit's footprint at the add-on's offset ({@link #toOrderPositionX},
     * {@link #toOrderPositionY}).
     */
    private int getSitePlacementCode(@NotNull Unit unit, int unitType, int tileX, int tileY) {
        ScrUnitTypeView units = this.getUnitTypes();
        int code = this.getPlacementCode(unit,
                                         unitType,
                                         ScrPlacementRules.toFootprintCenter(tileX, units.getPlacementWidth(unitType)),
                                         ScrPlacementRules.toFootprintCenter(tileY, units.getPlacementHeight(unitType)));

        if (code == PlacementResult.VALID && (units.getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            code = this.getPlacementCode(unit,
                                         unit.getUnitId(),
                                         this.toOrderPositionX(unit, unitType, tileX),
                                         this.toOrderPositionY(unit, unitType, tileY));
        }

        return code;
    }

    /**
     * Returns the placement code of a footprint as the native build command checks it: the first failing code, with the unit as the builder and
     * its owner as the owner, undetected units and the units on fogged tiles not counted.
     */
    private int getPlacementCode(@NotNull Unit unit, int unitType, int positionX, int positionY) {
        return this.requireGame().getUnitPlacement().getPlacementCode(unit, unit, unit.getOwnerIndex(), unitType, positionX, positionY, false, false);
    }

    /**
     * Checks whether a unit is a building under construction: a {@code units.dat} building without the completed status.
     */
    private boolean isUnderConstruction(@NotNull Unit unit) {
        return (this.getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.BUILDING) != 0 && (unit.getStatus() & UnitStatusFlags.COMPLETED) == 0;
    }

    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdUtils.toUnitTypeId(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.requireGame().requireGameData().getUnitTypes();
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R construction system is not attached.");
        }

        return attached;
    }
}
