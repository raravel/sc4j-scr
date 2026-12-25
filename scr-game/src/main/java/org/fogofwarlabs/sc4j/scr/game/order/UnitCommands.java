package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.*;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitBuildingFlight;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitTransport;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitGroupMovement;
import org.fogofwarlabs.sc4j.scr.game.production.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.resource.CarryingFlags;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.fogofwarlabs.sc4j.scr.game.visibility.UnitBurrowing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;

/**
 * Applies the player commands that order the selected units: building placement, Stop, Hold Position, Nothing, Return Cargo, Siege Mode and Tank
 * Mode, Burrow and Unburrow, Unload All, the Carrier and Reaver stops, lift-off, rally points, explicit orders and the context-dependent right
 * click with its default order.
 * <p>
 * Every command but the building placement and the right click gives the selected units of the request's player their orders through the player
 * actions ({@link PlayerActions#issueGroupOrder}) with the command's request and the command's state ({@link CommandState}), in selection order:
 * the command's resolver tests each unit by the command's rules and chooses the unit's order from the group order, and the order system gives the
 * order in the command's form ({@link #giveCommandOrder}). The right click changes the rally point and the subunit order of a selected unit before
 * its owner is tested, so it orders its units itself.
 * <p>
 * The rules of each command for one unit ({@link #checkStop}, {@link #checkHoldPosition}, {@link #checkNothing}, {@link #checkReturnCargo},
 * {@link #checkSiege}, {@link #checkBurrow}, {@link #checkUnburrow}, {@link #checkUnloadAll}, {@link #checkStopHangar}, {@link #checkLiftOff},
 * {@link #checkExplicitOrder}) are the ones the order validator applies to a preview of the command ({@link ScrOrderValidator}); the commands
 * take no preview request.
 */
public final class UnitCommands {
    /**
     * The mask of an unsigned WORD: the horizontal component of a packed group destination.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The shift of the vertical component of a packed group destination.
     */
    private static final int POSITION_VERTICAL_SHIFT = Short.SIZE;

    /**
     * The RightClickAction order state of a unit that has not started moving to the fog target position.
     */
    private static final int RIGHT_CLICK_STATE_START = 0;
    /**
     * The RightClickAction order state of a unit moving to the fog target position.
     */
    private static final int RIGHT_CLICK_STATE_MOVING = 1;

    /**
     * The instruction limit of each iscript run of a rally command.
     */
    private static final int RALLY_INSTRUCTION_LIMIT = 1;

    /**
     * The form in which a selection command gives a unit the order it chose for it ({@link #giveCommandOrder}).
     */
    enum CommandForm {
        /**
         * The untargeted order, appended after the unit's orders for a queued command.
         */
        UNTARGETED,
        /**
         * The order of the explicit order command at the command target, or the rally point of a rally producer.
         */
        EXPLICIT,
        /**
         * Unburrowing, which a Lurker takes uninterruptible and which completes the unit's order at once ({@link UnitBurrowing#unburrowUnit}).
         */
        UNBURROW,
        /**
         * The lift-off at the command position, followed by the return-to-idle order above it ({@link UnitBuildingFlight#liftOff}).
         */
        LIFT_OFF
    }

    /**
     * The state of one selection command, which the player actions hand to the command's resolver and to the order system with the group order
     * ({@link GroupOrder#findState}). The command sets the form of its orders, the requested target unit type, whether the requested order can be
     * obstructed and the instruction limit of each iscript run when it starts; while it runs, the state keeps the formation of the group, the
     * rally target that the first rally producer of a rally on no unit sets, and whether a unit accepted the command. The requested order, the
     * command position, the target unit and the player are the group order's. {@link UnitCommands} keeps one instance and starts it again for
     * each command.
     */
    static final class CommandState {
        private @NotNull CommandForm form;
        private int targetUnitType;
        private boolean canBeObstructed;
        private int instructionLimit;

        private @Nullable UnitGroupMovement groupMovement;
        private @Nullable Unit rallyTarget;
        private boolean accepted;

        /**
         * Creates a {@link CommandState} instance of no command.
         */
        CommandState() {
            this.form             = CommandForm.UNTARGETED;
            this.targetUnitType   = ScrUnitIds.NONE;
            this.canBeObstructed  = false;
            this.instructionLimit = 0;

            this.groupMovement = null;
            this.rallyTarget   = null;
            this.accepted      = false;
        }

        /**
         * @return the form in which the command gives its units their orders
         */
        @NotNull CommandForm getForm() {
            return this.form;
        }

        /**
         * @return the requested target unit type of the explicit order command, {@link ScrUnitIds#NONE} for none
         */
        int getTargetUnitType() {
            return this.targetUnitType;
        }

        /**
         * @return {@code true} if the requested order can be obstructed, so the group's destinations move off blocked terrain, {@code false} otherwise
         */
        boolean canBeObstructed() {
            return this.canBeObstructed;
        }

        /**
         * @return the instruction limit of each iscript run of the command
         */
        int getInstructionLimit() {
            return this.instructionLimit;
        }

        /**
         * @return the formation of the group, or {@code null} until a unit of the command takes a point order
         */
        @Nullable UnitGroupMovement getGroupMovement() {
            return this.groupMovement;
        }

        /**
         * Sets the formation of the group, which the first unit that takes a point order creates.
         *
         * @param groupMovement the formation
         */
        void setGroupMovement(@NotNull UnitGroupMovement groupMovement) {
            this.groupMovement = groupMovement;
        }

        /**
         * @return the first rally producer of a rally on no unit, which every later unit of the command rallies to, or {@code null} until one sets its rally point
         */
        @Nullable Unit getRallyTarget() {
            return this.rallyTarget;
        }

        /**
         * Sets the first rally producer of a rally on no unit as the rally target of the command.
         *
         * @param rallyTarget the rally producer
         */
        void setRallyTarget(@NotNull Unit rallyTarget) {
            this.rallyTarget = rallyTarget;
        }

        /**
         * @return {@code true} if a unit accepted the command, {@code false} otherwise
         */
        boolean isAccepted() {
            return this.accepted;
        }


        /**
         * Records that a unit accepted the command.
         */
        void markAccepted() {
            this.accepted = true;
        }

        /**
         * Starts the state of a command: sets what the command requests and clears what the previous command kept.
         *
         * @param form             the form in which the command gives its units their orders
         * @param targetUnitType   the requested target unit type, {@link ScrUnitIds#NONE} for none
         * @param canBeObstructed  whether the requested order can be obstructed
         * @param instructionLimit the instruction limit of each iscript run
         */
        void start(@NotNull CommandForm form, int targetUnitType, boolean canBeObstructed, int instructionLimit) {
            this.form             = form;
            this.targetUnitType   = targetUnitType;
            this.canBeObstructed  = canBeObstructed;
            this.instructionLimit = instructionLimit;

            this.groupMovement = null;
            this.rallyTarget   = null;
            this.accepted      = false;
        }

        /**
         * Ends the command: drops the formation and the rally target.
         */
        void finish() {
            this.groupMovement = null;
            this.rallyTarget   = null;
        }
    }

    /**
     * The selected units of one player as a list in selection order, read live like the native command loops: the units before the first empty
     * selection position.
     */
    private static final class SelectedUnits extends AbstractList<Unit> {
        private @Nullable UnitSelection selection;
        private int player;

        /**
         * Creates a {@link SelectedUnits} instance that reads no selection.
         */
        SelectedUnits() {
            this.selection = null;
            this.player    = 0;
        }

        /**
         * Returns a selected unit.
         *
         * @param index the selection position
         * @return the unit at the position
         * @throws IndexOutOfBoundsException if no unit is selected at the position
         */
        @Override
        public @NotNull Unit get(int index) {
            Unit unit = index >= 0 && index < UnitSelection.MAXIMUM_SELECTED ? this.requireSelection().getSelectedUnit(this.player, index) : null;

            if (unit == null) {
                throw Exceptions.newIndexOutOfBoundsException("No unit is selected at position {0}.", index);
            }

            return unit;
        }

        /**
         * @return the number of units before the first empty selection position
         */
        @Override
        public int size() {
            UnitSelection current = this.requireSelection();
            int count = 0;

            while (count < UnitSelection.MAXIMUM_SELECTED && current.getSelectedUnit(this.player, count) != null) {
                count++;
            }

            return count;
        }


        /**
         * Reads the selection of a player.
         *
         * @param selection the selection storage
         * @param player    the player whose selection is read
         * @return this instance for chaining
         */
        @NotNull SelectedUnits select(@NotNull UnitSelection selection, int player) {
            this.selection = selection;
            this.player    = player;

            return this;
        }

        /**
         * Stops reading the selection.
         */
        void release() {
            this.selection = null;
            this.player    = 0;
        }

        private @NotNull UnitSelection requireSelection() {
            UnitSelection current = this.selection;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The selected units are read outside a selection command.");
            }

            return current;
        }
    }

    /**
     * Checks whether the explicit order command refuses an order for every unit: the orders the game gives its units itself, such as Die, the
     * construction, landing and lift-off steps, the harvest steps, Infest and the flag beacon placement.
     *
     * @param orderId the requested order
     * @return {@code true} if the command refuses the order, {@code false} otherwise
     */
    private static boolean isExcludedOrder(int orderId) {
        return switch (ScrOrderIds.orNone(orderId)) {
            case ScrOrderIds.DIE, ScrOrderIds.INFESTED_COMMAND_CENTER, ScrOrderIds.SPIDER_MINE, ScrOrderIds.DRONE_START_BUILD,
                 ScrOrderIds.INFESTING_COMMAND_CENTER, ScrOrderIds.PLACE_BUILDING, ScrOrderIds.PLACE_PROTOSS_BUILDING,
                 ScrOrderIds.CREATE_PROTOSS_BUILDING, ScrOrderIds.CONSTRUCTING_BUILDING, ScrOrderIds.PLACE_ADDON, ScrOrderIds.BUILD_NYDUS_EXIT,
                 ScrOrderIds.BUILDING_LAND, ScrOrderIds.BUILDING_LIFTOFF, ScrOrderIds.DRONE_LIFT_OFF, ScrOrderIds.HARVEST2, ScrOrderIds.MOVE_TO_GAS,
                 ScrOrderIds.WAIT_FOR_GAS, ScrOrderIds.HARVEST_GAS, ScrOrderIds.MOVE_TO_MINERALS, ScrOrderIds.WAIT_FOR_MINERALS,
                 ScrOrderIds.MINING_MINERALS, ScrOrderIds.GATHERING_INTERRUPTED, ScrOrderIds.GATHER_WAIT_INTERRUPTED, ScrOrderIds.CTFCOP2 -> true;
            default -> false;
        };
    }

    /**
     * Returns the return order of a worker's load: ReturnMinerals before ReturnGas.
     *
     * @param unit the selected unit
     * @return the return order, or {@code -1} for a unit that carries no resource
     */
    private static int getReturnCargoOrder(@NotNull Unit unit) {
        if ((unit.getCarryingFlags() & CarryingFlags.MINERALS) != 0) {
            return ScrOrderIds.RETURN_MINERALS;
        }

        return (unit.getCarryingFlags() & CarryingFlags.GAS) != 0 ? ScrOrderIds.RETURN_GAS : -1;
    }

    /**
     * Returns the player index of a selection command: the player of the group order's request.
     *
     * @param group the group order of the command
     * @return the command player
     */
    private static int getCommandPlayer(@NotNull GroupOrder group) {
        return group.getRequest().getPlayer().getIndex();
    }

    /**
     * Finds the target unit of a selection command: the group order's target unit, else the first rally producer of a rally on no unit once it
     * set its rally point ({@link CommandState#getRallyTarget}).
     *
     * @param group   the group order of the command
     * @param command the state of the command
     * @return the target unit, or {@code null} for none
     */
    private static @Nullable Unit findCommandTarget(@NotNull GroupOrder group, @NotNull CommandState command) {
        Unit target = ScrOrderSystem.toUnit(group.getTarget());

        return target != null ? target : command.getRallyTarget();
    }

    /**
     * Returns the verdict of a requirement script's result ({@link ScrRequirementSystem}).
     *
     * @param requirement the result of the script, {@code 0} if the script accepts
     * @return {@link ActionVerdict#ALLOWED} for {@code 0}, else the requirement result of the failed script
     */
    private static @NotNull ActionVerdict toVerdict(int requirement) {
        return requirement == 0 ? ActionVerdict.ALLOWED : ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
    }


    private final @NotNull Game game;

    private final @NotNull SelectedUnits selectedUnits;
    private final @NotNull MutableOrderTarget groupTarget;
    private final @NotNull CommandState commandState;
    private final @NotNull GroupVerdicts groupVerdicts;

    private final @NotNull OrderResolver stopResolver;
    private final @NotNull OrderResolver holdPositionResolver;
    private final @NotNull OrderResolver nothingResolver;
    private final @NotNull OrderResolver returnCargoResolver;
    private final @NotNull OrderResolver siegeResolver;
    private final @NotNull OrderResolver burrowResolver;
    private final @NotNull OrderResolver unburrowResolver;
    private final @NotNull OrderResolver unloadAllResolver;
    private final @NotNull OrderResolver stopHangarResolver;
    private final @NotNull OrderResolver liftOffResolver;
    private final @NotNull OrderResolver orderResolver;

    /**
     * Creates a {@link UnitCommands} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitCommands(@NotNull Game game) {
        this.game = game;

        this.selectedUnits = new SelectedUnits();
        this.groupTarget   = new MutableOrderTarget();
        this.commandState  = new CommandState();
        this.groupVerdicts = new GroupVerdicts();

        this.stopResolver         = this::resolveStop;
        this.holdPositionResolver = this::resolveHoldPosition;
        this.nothingResolver      = this::resolveNothing;
        this.returnCargoResolver  = this::resolveReturnCargo;
        this.siegeResolver        = this::resolveSiege;
        this.burrowResolver       = this::resolveBurrow;
        this.unburrowResolver     = this::resolveUnburrow;
        this.unloadAllResolver    = this::resolveUnloadAll;
        this.stopHangarResolver   = this::resolveStopHangar;
        this.liftOffResolver      = this::resolveLiftOff;
        this.orderResolver        = this::resolveOrder;
    }

    /**
     * Checks whether a unit is a transport ({@link UnitQueries#isTransport}) that can load a target unit ({@link UnitTransport#canLoad}): a
     * completed, enabled, non-hallucinated transport of the target's owner with room for it (an Overlord only with Ventral Sacs, a building only for
     * a small Terran infantry unit), and a target that is not burrowed.
     *
     * @param transport the transport
     * @param target    the unit to load
     * @return {@code true} if the transport can load the target, {@code false} otherwise
     */
    public boolean canTransport(@NotNull Unit transport, @NotNull Unit target) {
        return this.game.getUnitQueries().isTransport(transport) && this.game.getUnitTransport().canLoad(transport, target);
    }

    /**
     * Validates a building command of the single selected builder of the request's player: landing, Nydus exit and flag beacon orders are issued
     * at the site directly. The other construction orders go through the player actions with the command's request and order at the footprint
     * center of the tiles ({@link PlayerActions#build(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType, int, int, OrderType)}),
     * and the construction system gives them in the command's form with the instruction limit of the current frame
     * ({@link ScrConstructionSystem#orderConstruction(Unit, int, int, int, int, int)}). A building type without engine type, a unit type id
     * without content type, takes the construction in the command's form directly, with the command's instruction limit.
     *
     * @param request          the request of the command, which names the build command ({@link ActionRequest#findCommand()})
     * @param orderId          the construction order
     * @param unitType         the requested building type
     * @param tileX            the unsigned horizontal tile coordinate
     * @param tileY            the unsigned vertical tile coordinate
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if the selected builder accepts the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing or the command's order is not a construction order
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean build(@NotNull ActionRequest request, int orderId, int unitType, int tileX, int tileY, int instructionLimit) {
        ScrCommandType.requireExecution(request);

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        Unit builder = selection.getSelectedUnit(owner, 0);

        if (builder == null || selection.getSelectedUnit(owner, 1) != null || builder.getOwnerIndex() != owner) {
            return false;
        }

        // The tile must lie inside the map before the order is checked.
        if (Integer.compareUnsigned(tileX, this.game.getMap().getWidth()) >= 0 ||
            Integer.compareUnsigned(tileY, this.game.getMap().getHeight()) >= 0) {
            return false;
        }

        if (builder.isDestroyed()) {
            return false;
        }

        if (!this.game.getUnitOrderEligibility().canPlace(builder, orderId, unitType, owner)) {
            // An order outside the construction orders fails the check and only reports the command error.
            return false;
        }

        if (orderId == ScrOrderIds.BUILDING_LAND || orderId == ScrOrderIds.BUILD_NYDUS_EXIT || orderId == ScrOrderIds.CTFCOP2) {
            // A flag beacon placed in time is checked as BuildingLand: the site is checked and the order issued at it.
            this.issueAtCommandSite(builder, owner, orderId, unitType, tileX, tileY, instructionLimit);

            return true;
        }

        TypeRegistry<UnitType> types = this.game.getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND);
        UnitType type = UnitTypeIdUtils.findUnitType(types, unitType);

        if (type == null) {
            ScrConstructionSystem.of(this.game.getEngineGame()).orderConstruction(builder, orderId, unitType, tileX, tileY, instructionLimit);

            return true;
        }

        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int positionX = ScrPlacementRules.toFootprintCenter(tileX, unitTypes.getPlacementWidth(unitType));
        int positionY = ScrPlacementRules.toFootprintCenter(tileY, unitTypes.getPlacementHeight(unitType));

        this.game.getEngineGame().getPlayerActions().build(request, builder, type, positionX, positionY, ScrOrders.get(orderId));

        return true;
    }

    /**
     * Issues Stop to the selected units of the request's player through the player actions ({@link PlayerActions#issueGroupOrder}). Stop runs no
     * requirement script: a unit of another player and a unit Stop refuses ({@link #checkStop}) keep their orders.
     *
     * @param request          the request of the command
     * @param queue            whether to append the command
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean stop(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.STOP, CommandForm.UNTARGETED, queue, instructionLimit, this.stopResolver);
    }

    /**
     * Issues the unit type's hold-position order to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * Carriers, Reavers, Queens, suicide units and Medics use their specialized hold orders.
     *
     * @param request          the request of the command
     * @param queue            whether to append a queueable order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean holdPosition(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.HOLD_POSITION, CommandForm.UNTARGETED, queue, instructionLimit, this.holdPositionResolver);
    }

    /**
     * Issues order {@code Nothing} to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}): the order test decides for each unit and the empty-queue path issues the order.
     *
     * @param request          the request of the command
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit received the order, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean orderNothing(@NotNull ActionRequest request, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.NOTHING, CommandForm.UNTARGETED, false, instructionLimit, this.nothingResolver);
    }

    /**
     * Issues ReturnMinerals or ReturnGas to the selected workers of the request's player that carry resources, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * Minerals take precedence over gas.
     *
     * @param request          the request of the command
     * @param queue            whether to append a queueable order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected worker accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean returnCargo(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.RETURN_MINERALS, CommandForm.UNTARGETED, queue, instructionLimit, this.returnCargoResolver);
    }

    /**
     * Issues Sieging or Unsieging to every selected Siege Tank of the request's player in the other mode that can change it ({@link #checkSiege}),
     * through the player actions ({@link PlayerActions#issueGroupOrder}).
     *
     * @param request          the request of the command
     * @param siege            {@code true} for Siege Mode, {@code false} for Tank Mode
     * @param queue            whether to append the order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected tank accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean siege(@NotNull ActionRequest request, boolean siege, boolean queue, int instructionLimit) {
        OrderType orderType = siege ? ScrOrders.SIEGING : ScrOrders.UNSIEGING;

        return this.giveUntargetedOrder(request, orderType, CommandForm.UNTARGETED, queue, instructionLimit, this.siegeResolver);
    }

    /**
     * Issues Burrowing to every selected unit of the request's player that can burrow ({@link #checkBurrow}), through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     *
     * @param request          the request of the command
     * @param queue            whether to append the order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean burrow(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.BURROWING, CommandForm.UNTARGETED, queue, instructionLimit, this.burrowResolver);
    }

    /**
     * Unburrows every selected unit of the request's player that can ({@link #checkUnburrow}), through the player actions
     * ({@link PlayerActions#issueGroupOrder}): the unit takes Unburrowing in place of its orders, a Lurker uninterruptible, and its order completes
     * at once ({@link UnitBurrowing#unburrowUnit}).
     *
     * @param request          the request of the command
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean unburrow(@NotNull ActionRequest request, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.UNBURROWING, CommandForm.UNBURROW, false, instructionLimit, this.unburrowResolver);
    }

    /**
     * Issues Unload to every selected transport of the request's player that holds units and can receive it ({@link #checkUnloadAll}), through the
     * player actions ({@link PlayerActions#issueGroupOrder}).
     *
     * @param request          the request of the command
     * @param queue            whether to append the order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected transport accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean unloadAll(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.UNLOAD, CommandForm.UNTARGETED, queue, instructionLimit, this.unloadAllResolver);
    }

    /**
     * Issues CarrierStop or ReaverStop to every selected unit of the request's player that can receive it ({@link #checkStopHangar}), through the
     * player actions ({@link PlayerActions#issueGroupOrder}), in place of its orders.
     *
     * @param request          the request of the command
     * @param orderId          {@link ScrOrderIds#CARRIER_STOP} or {@link ScrOrderIds#REAVER_STOP}
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the order is not a hangar stop order or the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean stopHangar(@NotNull ActionRequest request, int orderId, int instructionLimit) {
        if (orderId != ScrOrderIds.CARRIER_STOP && orderId != ScrOrderIds.REAVER_STOP) {
            throw Exceptions.newIllegalArgumentException("A hangar stop requires order {0} or {1}.",
                                                         ScrOrderIds.CARRIER_STOP, ScrOrderIds.REAVER_STOP);
        }

        return this.giveUntargetedOrder(request, ScrOrders.get(orderId), CommandForm.UNTARGETED, false, instructionLimit, this.stopHangarResolver);
    }

    /**
     * Lifts off the single selected building of the request's player at a position inside the map, through the player actions
     * ({@link PlayerActions#issueGroupOrder}): a building that can lift off ({@link #checkLiftOff}) takes BuildingLiftoff at the position in place of
     * its orders, then its return-to-idle order above the position ({@link UnitBuildingFlight#liftOff}).
     *
     * @param request          the request of the command
     * @param positionX        the unsigned horizontal command coordinate
     * @param positionY        the unsigned vertical command coordinate
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if the building accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean liftOff(@NotNull ActionRequest request, int positionX, int positionY, int instructionLimit) {
        ScrCommandType.requireExecution(request);

        if (this.isOutsideMap(positionX, positionY)) {
            return false;
        }

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();

        if (selection.getSelectedUnit(owner, 0) == null || selection.getSelectedUnit(owner, 1) != null) {
            return false;
        }

        this.commandState.start(CommandForm.LIFT_OFF, ScrUnitIds.NONE, false, instructionLimit);
        this.groupTarget.set(positionX, positionY, null).setOperand(null);

        return this.giveGroupOrder(request, selection, ScrOrders.BUILDING_LIFTOFF, false, this.liftOffResolver);
    }

    /**
     * Sets the rally points of the selected rally producers of the request's player through the explicit order command ({@link #order}), without
     * queueing and with the instruction limit {@code 1}.
     *
     * @param request   the request of the command
     * @param orderId   the explicit rally order, {@link ScrOrderIds#RALLY_POINT_UNIT} or {@link ScrOrderIds#RALLY_POINT_TILE}
     * @param positionX the unsigned horizontal coordinate
     * @param positionY the unsigned vertical coordinate
     * @param target    the resolved target, or {@code null}
     * @return {@code true} if a selected rally producer set its rally point, {@code false} otherwise
     * @throws IllegalArgumentException if the order is not a rally order or the request is a preview
     */
    public boolean rally(@NotNull ActionRequest request, int orderId, int positionX, int positionY, @Nullable Unit target) {
        if (orderId != ScrOrderIds.RALLY_POINT_UNIT && orderId != ScrOrderIds.RALLY_POINT_TILE) {
            throw Exceptions.newIllegalArgumentException("Rally requires order 39 or 40.");
        }

        return this.order(request, orderId, positionX, positionY, target, ScrUnitIds.NONE, false, RALLY_INSTRUCTION_LIMIT);
    }

    /**
     * Issues an explicit order to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * A target point outside the map, an excluded order and an order without {@code orders.dat} entry are refused for every unit
     * ({@link #checkCommandTarget}). Each unit is tested for the requested order ({@link #checkExplicitOrder}), then takes the order the command
     * chooses for it: a Medic heal-moves for an attack move or {@code AttackDefault}, and {@code AttackDefault} resolves to the unit and subunit
     * attack-unit or attack-move order. A rally point order sets the rally point of a rally producer; a rally on no unit rallies every later unit
     * to the first producer. Point orders without a target type use the shared group destination; every issued order requests the command
     * position. The command gives an order {@code orders.dat} does not let queue without queueing it.
     *
     * @param request          the request of the command
     * @param orderId          the requested order
     * @param positionX        the unsigned horizontal coordinate
     * @param positionY        the unsigned vertical coordinate
     * @param target           the resolved target, or {@code null}
     * @param targetUnitType   the requested target unit type, or {@link ScrUnitIds#NONE}
     * @param queue            whether to append a queueable order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepted the order or changed its rally target, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws IllegalStateException         if a unit target of a rally point has no sprite
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean order(@NotNull ActionRequest request,
                         int orderId,
                         int positionX, int positionY,
                         @Nullable Unit target,
                         int targetUnitType,
                         boolean queue,
                         int instructionLimit) {
        ScrCommandType.requireExecution(request);

        this.groupTarget.set(positionX, positionY, target);

        if (this.checkCommandTarget(orderId, this.groupTarget) != ActionVerdict.ALLOWED) {
            return false;
        }

        UnitSelection selection = this.game.requireSelection();
        OrderType orderType = ScrNativeIds.orderOf(orderId);

        if (orderType == null) {
            return false;
        }

        TypeRegistry<UnitType> unitTypes = this.game.getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND);
        UnitType operand = target == null ? UnitTypeIdUtils.findUnitType(unitTypes, targetUnitType) : null;
        boolean canBeObstructed = this.game.requireGameData().getOrderTypes().getCanBeObstructed(orderId) != 0;

        this.commandState.start(CommandForm.EXPLICIT, targetUnitType, canBeObstructed, instructionLimit);
        this.groupTarget.setOperand(operand);

        return this.giveGroupOrder(request, selection, orderType, queue, this.orderResolver);
    }

    /**
     * Issues the default movement, gathering and attack orders of the right click to the selected units of a player, by each unit's right-click
     * action and the target.
     * <p>
     * Rally points and subunit attack orders are applied before the owner is tested through the order check, so the subunit of a selected unit of
     * another player also takes the attack order. A position order goes to the group destination and requests the command position.
     *
     * @param owner            the command player
     * @param positionX        the unsigned input horizontal coordinate
     * @param positionY        the unsigned input vertical coordinate
     * @param target           the resolved target, or {@code null}
     * @param targetUnitType   the fog target type, or {@link ScrUnitIds#NONE}
     * @param queue            whether to append rather than replace an eligible order
     * @param instructionLimit the instruction limit of each iscript run
     * @return {@code true} if any selected unit accepts the command, {@code false} otherwise
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target has no sprite
     */
    public boolean rightClick(int owner,
                              int positionX, int positionY,
                              @Nullable Unit target,
                              int targetUnitType,
                              boolean queue,
                              int instructionLimit) {
        if (this.isOutsideMap(positionX, positionY)) {
            return false;
        }

        UnitSelection selection = this.game.requireSelection();

        if (target != null) {
            targetUnitType = ScrUnitIds.NONE;
        } else if (targetUnitType != ScrUnitIds.NONE && this.game.getUnitTargeting().isPositionVisible(owner, positionX, positionY)) {
            target         = this.game.getUnitTargeting().findUnitOfTypeAt(targetUnitType, positionX, positionY);
            targetUnitType = ScrUnitIds.NONE;
        }

        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        boolean accepted = false;
        UnitGroupMovement groupMovement = null;

        for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
            Unit unit = selection.getSelectedUnit(owner, position);

            if (unit == null) {
                break;
            }

            if (unit.isDestroyed()) {
                continue;
            }

            int unitType = unit.getUnitId();
            int action = this.getDefaultAction(unit);

            if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && UnitQueries.isGroundedBuilding(unit)) {
                if (unitTypes.isRallyProducer(unitType)) {
                    if (target != null) {
                        this.game.getUnitRally().setRallyTarget(unit, target);
                    } else {
                        unit.setRallyTargetUnit(null);
                        unit.setRallyPositionX(positionX);
                        unit.setRallyPositionY(positionY);
                    }

                    accepted = true;
                }

                continue;
            }

            if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
                continue;
            }

            int orderId;

            if (target == null) {
                orderId = this.getDefaultPointOrder(unit, action, targetUnitType);
            } else {
                if (target == unit) {
                    continue;
                }

                orderId = this.getDefaultTargetOrder(unit, target, action);
            }

            if (orderId < 0) {
                continue;
            }

            if (orderId == ScrOrderIds.ATTACK_DEFAULT) {
                Unit subunit = unit.getSubunit();

                if (subunit != null) {
                    this.game.getOrders().issue(subunit,
                                                unitTypes.getAttackUnitOrder(subunit.getUnitId()),
                                                target,
                                                positionX, positionY,
                                                ScrUnitIds.NONE,
                                                queue,
                                                instructionLimit);
                }

                orderId = unitTypes.getAttackUnitOrder(unitType);
            }

            if (!this.game.getUnitOrderEligibility().canReceiveOrder(unit, orderId, owner)) {
                continue;
            }

            if (target == null && targetUnitType != ScrUnitIds.NONE) {
                this.game.getOrders().issue(unit, orderId, null, positionX, positionY, targetUnitType, queue, instructionLimit);
            } else if (target == null) {
                if (groupMovement == null) {
                    try {
                        groupMovement = new UnitGroupMovement(this.game, this.selectedUnits.select(selection, owner), positionX, positionY, true);
                    } finally {
                        this.selectedUnits.release();
                    }
                }

                int destination = groupMovement.calculatePosition(this.game, unit, positionX, positionY);

                this.game.getOrders().issue(unit,
                                            orderId,
                                            null,
                                            destination & WORD_MASK, destination >>> POSITION_VERTICAL_SHIFT,
                                            positionX, positionY,
                                            ScrUnitIds.NONE,
                                            queue,
                                            instructionLimit);
            } else {
                this.game.getOrders().issue(unit, orderId, target, positionX, positionY, ScrUnitIds.NONE, queue, instructionLimit);
            }

            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);

            accepted = true;
        }

        return accepted;
    }

    /**
     * Moves to the fog target position, then resolves the requested unit type there once the position is visible and queues the default order for it.
     * A start move that starts a computer transport pickup keeps the start state.
     *
     * @param unit             the unit executing the order
     * @param instructionLimit the instruction limit of each iscript run
     * @throws NullPointerException  if the world was built without game data
     * @throws IllegalStateException if the target has no sprite
     */
    public void updateRightClickAction(@NotNull Unit unit, int instructionLimit) {
        int positionX = (short) unit.getOrderTargetX();
        int positionY = (short) unit.getOrderTargetY();

        if (unit.getPrimaryOrderState() == RIGHT_CLICK_STATE_START) {
            if (this.game.getUnitPointMovement().moveToPoint(unit, positionX, positionY)) {
                unit.setPrimaryOrderState(RIGHT_CLICK_STATE_MOVING);
            }

            return;
        }

        if (unit.getPrimaryOrderState() != RIGHT_CLICK_STATE_MOVING ||
            !this.game.getUnitTargeting().isPositionVisible(unit.getOwnerIndex(), positionX, positionY)) {
            return;
        }

        Unit target = this.game.getUnitTargeting().findUnitOfTypeAt(unit.getOrderTargetUnitType(), positionX, positionY);
        int action = this.getDefaultAction(unit);
        int orderId;

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && UnitQueries.isGroundedBuilding(unit)) {
            orderId = this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId())
                      ? target != null ? ScrOrderIds.RALLY_POINT_UNIT : ScrOrderIds.RALLY_POINT_TILE
                      : -1;
        } else if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
            orderId = -1;
        } else if (target == null) {
            orderId = this.getDefaultPointOrder(unit, action, ScrUnitIds.NONE);
        } else {
            orderId = this.getDefaultTargetOrder(unit, target, action);
        }

        if (orderId < 0) {
            this.game.getUnitPointMovement().stopAndFaceDestination(unit);
            this.game.getOrders().finishOrder(unit, instructionLimit);

            return;
        }

        if (orderId == ScrOrderIds.ATTACK_DEFAULT) {
            orderId = this.game.requireGameData().getUnitTypes().getAttackUnitOrder(unit.getUnitId());
        }

        if (!this.game.getUnitOrderEligibility().canReceiveOrder(unit, orderId, unit.getOwnerIndex())) {
            return;
        }

        if (orderId == ScrOrderIds.RALLY_POINT_UNIT || orderId == ScrOrderIds.RALLY_POINT_TILE) {
            if (this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId())) {
                if (orderId == ScrOrderIds.RALLY_POINT_UNIT) {
                    this.game.getUnitRally().setRallyTarget(unit, target != null ? target : unit);
                } else {
                    unit.setRallyTargetUnit(null);
                    unit.setRallyPositionX(positionX);
                    unit.setRallyPositionY(positionY);
                }
            }

            return;
        }

        if (target != null) {
            this.game.getOrders().queueFront(unit, orderId, target, target.requireSprite().getX(), target.requireSprite().getY(), ScrUnitIds.NONE);
        } else {
            this.game.getOrders().queueFront(unit, orderId, null, positionX, positionY, ScrUnitIds.NONE);
        }

        this.game.getOrders().finishOrder(unit, instructionLimit);
    }


    /**
     * Gives a unit of a selection command's group order the order the command chose for it, in the command's form ({@link CommandForm}): Stop,
     * Hold Position, Nothing, Return Cargo, Siege Mode, Tank Mode, Burrow, Unload All and the hangar stops issue the untargeted order; Unburrow
     * issues Unburrowing in its own form ({@link UnitBurrowing#unburrowUnit}); the lift-off issues BuildingLiftoff at the command position and
     * queues the return-to-idle order above it ({@link UnitBuildingFlight#liftOff}); the explicit order command sets a rally producer's rally point
     * for a rally point order and otherwise issues the order at the command target, a point order without target type at the unit's destination
     * in the group's formation, with the subunit's attack order for {@code AttackDefault}. A unit of the explicit order command is marked as
     * commanded, also a unit that is no rally producer. The order system gives the units of a selection command their orders through it
     * ({@link ScrOrderSystem#issue(GroupOrder, org.fogofwarlabs.sc4j.engine.entity.Unit, OrderType)}).
     *
     * @param group   the group order of the command: the request, the requested order, the command target and whether the orders are queued
     * @param command the state of the command
     * @param unit    the unit, which the command tested when it chose the order
     * @param orderId the order the command chose for the unit
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order or its rally point, {@link ActionVerdict#UNSUPPORTED} for a rally point order to a unit that is no rally producer, {@link ActionVerdict#QUEUE_FULL} if no queued order was left for the unit
     * @throws IllegalStateException         if the group order does not run or a unit target of a rally point has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    @NotNull ActionVerdict giveCommandOrder(@NotNull GroupOrder group, @NotNull CommandState command, @NotNull Unit unit, int orderId) {
        CommandForm form = command.getForm();

        if (form == CommandForm.EXPLICIT && (orderId == ScrOrderIds.RALLY_POINT_UNIT || orderId == ScrOrderIds.RALLY_POINT_TILE)) {
            return this.giveCommandRally(group, command, unit, orderId);
        }

        if (form == CommandForm.UNBURROW) {
            this.game.getUnitBurrowing().unburrowUnit(unit, command.getInstructionLimit());
            command.markAccepted();

            return ActionVerdict.ALLOWED;
        }

        if (form == CommandForm.LIFT_OFF) {
            OrderTarget target = group.getTarget();

            this.game.getUnitBuildingFlight().liftOff(unit, target.getX(), target.getY(), command.getInstructionLimit());
            command.markAccepted();

            return ActionVerdict.ALLOWED;
        }

        ScrOrderSystem orders = this.game.getOrders();
        boolean queued = group.isQueued();
        boolean full = queued && orders.isQueueFull(unit, orderId);
        OrderPool.Order last = unit.getLastOrder();

        if (form == CommandForm.EXPLICIT) {
            this.issueCommandOrder(group, command, unit, orderId);

            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);
        } else {
            orders.issue(unit, orderId, null, 0, 0, ScrUnitIds.NONE, queued, command.getInstructionLimit());
        }

        command.markAccepted();

        return full && unit.getLastOrder() == last ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
    }


    /**
     * Checks the refusals of the explicit order command for every unit: a target point outside the map, then an order the command excludes (Die,
     * the construction, landing and lift-off steps, the harvest steps, Infest and the flag beacon placement).
     *
     * @param orderId the requested order
     * @param target  what the order is aimed at
     * @return {@link ActionVerdict#ALLOWED} if the command tests its units for the order, {@link ActionVerdict#INVALID_TARGET} for a target point outside the map, {@link ActionVerdict#UNSUPPORTED} for an excluded order
     */
    @NotNull ActionVerdict checkCommandTarget(int orderId, @NotNull OrderTarget target) {
        if (target.hasPoint() && this.isOutsideMap(target.getX(), target.getY())) {
            return ActionVerdict.INVALID_TARGET;
        }

        return isExcludedOrder(orderId) ? ActionVerdict.UNSUPPORTED : ActionVerdict.ALLOWED;
    }

    /**
     * Checks a selected unit against the rules of Stop, which runs no requirement script.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit stops, {@link ActionVerdict#NOT_OWNED} for a unit of another player, {@link ActionVerdict#UNSUPPORTED} for a destroyed, disabled or burrowed unit other than a Lurker, {@link ActionVerdict#NOT_COMPLETE} for an incomplete unit, {@link ActionVerdict#BUSY} for a Ghost that tracks a nuke or an Archon that completes its summoning
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkStop(@NotNull Unit unit, int owner) {
        if (unit.getOwnerIndex() != owner) {
            return ActionVerdict.NOT_OWNED;
        }

        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int status = unit.getStatus();
        int unitType = unit.getUnitId();
        int baseType = this.game.getBaseType(unitType);

        if ((status & UnitStatusFlags.COMPLETED) == 0) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (UnitOrderEligibility.isDisabled(unit) || baseType != ScrUnitIds.ZERG_LURKER && (status & UnitStatusFlags.BURROWED) != 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (this.game.requireGameData().getUnitTypes().isGhost(unitType) && unit.getPrimaryOrder() == ScrOrderIds.NUKE_TRACK ||
            (baseType == ScrUnitIds.PROTOSS_ARCHON || baseType == ScrUnitIds.PROTOSS_DARK_ARCHON) &&
            unit.getPrimaryOrder() == ScrOrderIds.COMPLETING_ARCHON_SUMMON) {
            return ActionVerdict.BUSY;
        }

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks a selected unit against the rules of Hold Position: a unit that is not destroyed takes the hold-position order of its base type
     * (Carriers, Reavers, Queens, suicide units and Medics have their own) if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit holds its position, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, else the requirement result of the failed script
     * @throws IllegalArgumentException if the base type is no unit type
     */
    @NotNull ActionVerdict checkHoldPosition(@NotNull Unit unit, int owner) {
        return unit.isDestroyed() ? ActionVerdict.UNSUPPORTED : this.checkRequirement(unit, this.getHoldPositionOrder(unit), owner);
    }

    /**
     * Checks a selected unit against the rules of Nothing: the unit takes it if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit takes Nothing, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkNothing(@NotNull Unit unit, int owner) {
        return this.checkRequirement(unit, ScrOrderIds.NOTHING, owner);
    }

    /**
     * Checks a selected unit against the rules of Return Cargo: a worker that is not destroyed and carries a resource takes the return order of
     * its load, ReturnMinerals before ReturnGas, if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit returns its load, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit or a unit that carries no resource, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkReturnCargo(@NotNull Unit unit, int owner) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int orderId = getReturnCargoOrder(unit);

        return orderId < 0 ? ActionVerdict.UNSUPPORTED : this.checkRequirement(unit, orderId, owner);
    }

    /**
     * Checks a selected unit against the rules of Siege Mode or Tank Mode: a Siege Tank of the command player in the other mode whose order is not
     * the requested one takes Sieging or Unsieging if it may use Tank Siege Mode.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @param siege {@code true} for Siege Mode, {@code false} for Tank Mode
     * @return {@link ActionVerdict#ALLOWED} if the tank changes its mode, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit or a unit that is no tank in the other mode, {@link ActionVerdict#NOT_OWNED} for a unit of another player, {@link ActionVerdict#BUSY} for a tank whose order is the requested one, else the requirement result of the failed technology-use script
     */
    @NotNull ActionVerdict checkSiege(@NotNull Unit unit, int owner, boolean siege) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.getOwnerIndex() != owner) {
            return ActionVerdict.NOT_OWNED;
        }

        int type = unit.getUnitId();
        boolean eligibleType = siege
                               ? type == ScrUnitIds.TERRAN_SIEGE_TANK_TANK_MODE || type == ScrUnitIds.HERO_EDMUND_DUKE_TANK_MODE
                               : type == ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE || type == ScrUnitIds.HERO_EDMUND_DUKE_SIEGE_MODE;

        if (!eligibleType) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.getPrimaryOrder() == (siege ? ScrOrderIds.SIEGING : ScrOrderIds.UNSIEGING)) {
            return ActionVerdict.BUSY;
        }

        return this.checkTechnologyUse(unit, ScrTechIds.TANK_SIEGE_MODE);
    }

    /**
     * Checks a selected unit against the rules of Burrow: a unit of the command player that may use Burrowing takes Burrowing unless it is burrowed
     * or burrowing.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit burrows, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, {@link ActionVerdict#NOT_OWNED} for a unit of another player, {@link ActionVerdict#BUSY} for a burrowed or burrowing unit, else the requirement result of the failed technology-use script
     */
    @NotNull ActionVerdict checkBurrow(@NotNull Unit unit, int owner) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.getOwnerIndex() != owner) {
            return ActionVerdict.NOT_OWNED;
        }

        ActionVerdict verdict = this.checkTechnologyUse(unit, ScrTechIds.BURROWING);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        return (unit.getStatus() & UnitStatusFlags.BURROWED) != 0 || unit.getPrimaryOrder() == ScrOrderIds.BURROWING
               ? ActionVerdict.BUSY
               : ActionVerdict.ALLOWED;
    }

    /**
     * Checks a selected unit against the rules of Unburrow: a unit of the command player that may use Burrowing and whose type can burrow takes
     * Unburrowing if it is burrowing or burrowed; a Lurker always takes it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit unburrows, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, a unit whose type cannot burrow or a unit other than a Lurker that is neither burrowing nor burrowed, {@link ActionVerdict#NOT_OWNED} for a unit of another player, else the requirement result of the failed technology-use script
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkUnburrow(@NotNull Unit unit, int owner) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.getOwnerIndex() != owner) {
            return ActionVerdict.NOT_OWNED;
        }

        ActionVerdict verdict = this.checkTechnologyUse(unit, ScrTechIds.BURROWING);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        if ((this.game.requireGameData().getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.BURROWABLE) == 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        return this.game.getUnitBurrowing().canUnburrow(unit) ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks a selected unit against the rules of Unload All: a transport that holds units takes Unload if the order's requirement script accepts
     * it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the transport unloads, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit or a unit that holds no unit, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkUnloadAll(@NotNull Unit unit, int owner) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.checkRequirement(unit, ScrOrderIds.UNLOAD, owner);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        return this.game.getUnitTransport().hasLoadedUnits(unit) ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks a selected unit against the rules of the Carrier and Reaver stops: a unit that is not destroyed takes the stop order if the order's
     * requirement script accepts it.
     *
     * @param unit    the selected unit
     * @param owner   the command player
     * @param orderId {@link ScrOrderIds#CARRIER_STOP} or {@link ScrOrderIds#REAVER_STOP}
     * @return {@link ActionVerdict#ALLOWED} if the unit stops, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkStopHangar(@NotNull Unit unit, int owner, int orderId) {
        return unit.isDestroyed() ? ActionVerdict.UNSUPPORTED : this.checkRequirement(unit, orderId, owner);
    }

    /**
     * Checks a selected building against the rules of the lift-off: the command refuses a position outside the map before it tests the building,
     * then a building that is not destroyed and neither produces, researches nor upgrades takes BuildingLiftoff if the order's requirement script
     * accepts it. The command lifts off only a single selected building.
     *
     * @param unit   the selected building
     * @param owner  the command player
     * @param target the command position
     * @return {@link ActionVerdict#ALLOWED} if the building lifts off, {@link ActionVerdict#INVALID_TARGET} for a position outside the map, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, {@link ActionVerdict#BUSY} for a building that produces, researches or upgrades, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkLiftOff(@NotNull Unit unit, int owner, @NotNull OrderTarget target) {
        if (target.hasPoint() && this.isOutsideMap(target.getX(), target.getY())) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        return UnitProduction.isBusy(unit) ? ActionVerdict.BUSY : this.checkRequirement(unit, ScrOrderIds.BUILDING_LIFTOFF, owner);
    }

    /**
     * Checks a selected unit against the explicit order command's rules for one unit and the requested order, in the order the command tests
     * them: a destroyed unit takes no order, then the order rules ({@link #checkOrderRules}), and {@code AttackDefault} needs an attack order of
     * the unit type for the target, unless the unit is a Medic. The command tests the requested order before it chooses the unit's order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param owner   the command player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes an order for the requested one, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit or a unit type without attack order for {@code AttackDefault}, else the refusal of the order rules
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkExplicitOrder(@NotNull Unit unit, int orderId, int owner, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.checkOrderRules(unit, orderId, owner, target);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        return this.getCommandOrder(unit, orderId, target) < 0 ? ActionVerdict.UNSUPPORTED : ActionVerdict.ALLOWED;
    }

    /**
     * Checks the native order rules of an order for a unit, in the order the explicit order command tests them: the technology-use script of an
     * order that uses a technology ({@link ScrRequirementSystem#checkTechnologyUse}), otherwise the order's script
     * ({@link ScrRequirementSystem#checkOrder}), for a player; then a unit target that is the unit itself, which is refused unless the order may
     * target its own unit ({@link UnitOrderEligibility#canTargetSelf}); a unit that launches a nuke, which takes no order; and a unit without a
     * right-click action, which takes only the rally point orders, Recharge Shields and the bunker pickup.
     *
     * @param unit    the unit
     * @param orderId the order
     * @param owner   the player the requirement scripts test, which refuse a unit of another player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, the requirement result of a failed script, {@link ActionVerdict#INVALID_TARGET} for a refused own unit target, {@link ActionVerdict#BUSY} for a unit that launches a nuke, {@link ActionVerdict#UNSUPPORTED} for an order a unit without a right-click action does not take
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkOrderRules(@NotNull Unit unit, int orderId, int owner, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        ActionVerdict verdict = toVerdict(this.checkOrderRequirement(unit, orderId, owner));

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        return this.checkOrderState(unit, orderId, target);
    }

    /**
     * Checks a selected unit for the order the right click gives it, as the right click tests it: a destroyed unit and a unit target that is the
     * unit itself take no order, any other unit the order its requirement script accepts.
     *
     * @param unit    the selected unit
     * @param orderId the order the right click gives the unit
     * @param owner   the command player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, {@link ActionVerdict#INVALID_TARGET} for its own unit as the target, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkRightClickOrder(@NotNull Unit unit, int orderId, int owner,
                                                org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        return target == unit ? ActionVerdict.INVALID_TARGET : this.checkRequirement(unit, orderId, owner);
    }


    /**
     * Returns the right-click class of a unit ({@link UnitQueries#getRightClickClass}) as a command applies it: a hallucination that would harvest
     * moves and attacks instead.
     *
     * @param unit the selected unit
     * @return one of the {@code ScrUnitTypeView.RIGHT_CLICK_*} values
     */
    private int getDefaultAction(@NotNull Unit unit) {
        int action = this.game.getUnitQueries().getRightClickClass(unit);

        if ((unit.getStatus() & UnitStatusFlags.HALLUCINATION) != 0 &&
            (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST || action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR)) {
            action = ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK;
        }

        return action;
    }

    /**
     * Checks whether a unit's right-click class ({@link #getDefaultAction}) lets it take an explicit order: a unit without a right-click action
     * takes only the rally point orders, Recharge Shields and the bunker pickup, every other unit takes any order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @return {@code true} if the unit may take the order, {@code false} otherwise
     */
    private boolean canTakeOrderByDefaultAction(@NotNull Unit unit, int orderId) {
        return this.getDefaultAction(unit) != ScrUnitTypeView.RIGHT_CLICK_NONE ||
               orderId == ScrOrderIds.RALLY_POINT_UNIT ||
               orderId == ScrOrderIds.RALLY_POINT_TILE ||
               orderId == ScrOrderIds.RECHARGE_SHIELDS_BATTERY ||
               orderId == ScrOrderIds.PICKUP_BUNKER;
    }

    /**
     * Returns the requirement result of an order for a unit, as the explicit order command tests it: the technology-use script of an order that
     * uses a technology ({@link ScrRequirementSystem#checkTechnologyUse}), otherwise the order's script ({@link ScrRequirementSystem#checkOrder}),
     * for a player. Both refuse a unit of another player.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param owner   the player the scripts test
     * @return {@code 0} if the unit may take the order, otherwise the failure code
     * @throws NullPointerException if the world was built without game data
     */
    private int checkOrderRequirement(@NotNull Unit unit, int orderId, int owner) {
        ScrRequirementSystem requirements = this.game.getRequirements();
        int technology = this.game.requireGameData().getOrderTypes().getTechnology(orderId);

        return technology == ScrTechIds.NONE ? requirements.checkOrder(unit, orderId, owner)
                                             : requirements.checkTechnologyUse(unit, technology, owner);
    }

    /**
     * Checks the explicit order command's rules for one unit after the requirement script, in the order the command tests them: a unit target
     * that is the unit itself is refused unless the order may target its own unit ({@link UnitOrderEligibility#canTargetSelf}), a unit that
     * launches a nuke takes no order, and a unit without a right-click action takes only the orders {@link #canTakeOrderByDefaultAction} names.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, {@link ActionVerdict#INVALID_TARGET} for a refused own unit target, {@link ActionVerdict#BUSY} for a unit that launches a nuke, {@link ActionVerdict#UNSUPPORTED} for an order a unit without a right-click action does not take
     */
    private @NotNull ActionVerdict checkOrderState(@NotNull Unit unit, int orderId, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (target == unit && !this.game.getUnitOrderEligibility().canTargetSelf(unit, orderId)) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (unit.getPrimaryOrder() == ScrOrderIds.NUKE_LAUNCH) {
            return ActionVerdict.BUSY;
        }

        return this.canTakeOrderByDefaultAction(unit, orderId) ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks the requirement script of an order for a player ({@link ScrRequirementSystem#checkOrder}), as Hold Position, Nothing, Return Cargo,
     * Unload All, the Carrier and Reaver stops, the lift-off and the right click test their units.
     *
     * @param unit    the selected unit
     * @param orderId the order
     * @param owner   the command player
     * @return {@link ActionVerdict#ALLOWED} if the script accepts the order, else the requirement result of the failed script
     */
    private @NotNull ActionVerdict checkRequirement(@NotNull Unit unit, int orderId, int owner) {
        return toVerdict(this.game.getRequirements().checkOrder(unit, orderId, owner));
    }

    /**
     * Checks the technology-use script of a technology for the unit's owner ({@link ScrRequirementSystem#checkTechnologyUse}), as Siege Mode, Tank
     * Mode, Burrow and Unburrow test their units.
     *
     * @param unit       the selected unit
     * @param technology the {@code techdata.dat} ID
     * @return {@link ActionVerdict#ALLOWED} if the unit may use the technology, else the requirement result of the failed script
     */
    private @NotNull ActionVerdict checkTechnologyUse(@NotNull Unit unit, int technology) {
        return toVerdict(this.game.getRequirements().checkTechnologyUse(unit, technology, unit.getOwnerIndex()));
    }

    /**
     * Returns the hold-position order of a unit's base type: Carriers, Reavers, Queens, suicide units and Medics have their own.
     *
     * @param unit the selected unit
     * @return the hold-position order
     * @throws IllegalArgumentException if the base type is no unit type
     */
    private int getHoldPositionOrder(@NotNull Unit unit) {
        return switch (ScrUnitIds.requireValidOrAdded(this.game.getBaseType(unit))) {
            case ScrUnitIds.PROTOSS_CARRIER, ScrUnitIds.HERO_GANTRITHOR -> ScrOrderIds.CARRIER_HOLD_POSITION;
            case ScrUnitIds.PROTOSS_REAVER, ScrUnitIds.HERO_WARBRINGER -> ScrOrderIds.REAVER_HOLD_POSITION;
            case ScrUnitIds.ZERG_QUEEN, ScrUnitIds.HERO_MATRIARCH -> ScrOrderIds.QUEEN_HOLD_POSITION;
            case ScrUnitIds.ZERG_SCOURGE, ScrUnitIds.ZERG_INFESTED_TERRAN -> ScrOrderIds.SUICIDE_HOLD_POSITION;
            case ScrUnitIds.TERRAN_MEDIC -> ScrOrderIds.MEDIC_HOLD_POSITION;
            default -> ScrOrderIds.HOLD_POSITION;
        };
    }

    /**
     * Returns the default order of a right click on a position.
     *
     * @param unit           the selected unit
     * @param action         the right-click class of the unit ({@link #getDefaultAction})
     * @param targetUnitType the fog target type, or {@link ScrUnitIds#NONE}
     * @return the default order, or {@code -1} for none
     * @throws NullPointerException if the world was built without game data
     */
    private int getDefaultPointOrder(@NotNull Unit unit, int action, int targetUnitType) {
        if (action == ScrUnitTypeView.RIGHT_CLICK_ATTACK_NO_MOVE) {
            return this.game.requireGameData().getUnitTypes().getReturnToIdleOrder(unit.getUnitId());
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK) {
            int baseType = this.game.getBaseType(unit);

            return (baseType == ScrUnitIds.ZERG_QUEEN || baseType == ScrUnitIds.HERO_MATRIARCH) &&
                   targetUnitType != ScrUnitIds.NONE
                   ? ScrOrderIds.RIGHT_CLICK_ACTION
                   : ScrOrderIds.MOVE;
        }

        if (UnitQueries.isGroundedBuilding(unit)) {
            return -1;
        }

        return targetUnitType != ScrUnitIds.NONE ? ScrOrderIds.RIGHT_CLICK_ACTION : ScrOrderIds.MOVE;
    }

    /**
     * Returns the default order of a right click on a target unit; harvest actions that find no harvest order fall back to the move-and-attack
     * action.
     *
     * @param unit   the selected unit
     * @param target the target unit
     * @param action the right-click class of the unit ({@link #getDefaultAction})
     * @return the default order, or {@code -1} for none
     * @throws UnsupportedOperationException if the action or a building target command is unrepresented
     * @throws NullPointerException          if the world was built without game data
     */
    private int getDefaultTargetOrder(@NotNull Unit unit, @NotNull Unit target, int action) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int targetType = target.getUnitId();

        if (action == ScrUnitTypeView.RIGHT_CLICK_ATTACK_NO_MOVE) {
            if (unitTypes.isBeacon(targetType) || (unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0 ||
                !this.game.getUnitTargeting().isEnemy(unit, target)) {
                return unitTypes.getReturnToIdleOrder(unit.getUnitId());
            }

            return ScrOrderIds.ATTACK_DEFAULT;
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST || action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR) {
            if ((unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0) {
                return ScrOrderIds.MOVE;
            }

            if (unitTypes.isMineralField(targetType)) {
                return (unit.getCarryingFlags() & ~CarryingFlags.RESOURCES) == 0 ? ScrOrderIds.MOVE_TO_MINERALS : ScrOrderIds.MOVE;
            }

            if (targetType == ScrUnitIds.RESOURCE_VESPENE_GEYSER ||
                (unitTypes.isGasStructure(targetType) && (target.getStatus() & UnitStatusFlags.COMPLETED) != 0 &&
                 target.getOwnerIndex() == unit.getOwnerIndex())) {
                return (unit.getCarryingFlags() & ~CarryingFlags.RESOURCES) == 0 ? ScrOrderIds.MOVE_TO_GAS : ScrOrderIds.MOVE;
            }

            if (this.game.getUnitResourceSearch().isActiveDepot(target) && target.getOwnerIndex() == unit.getOwnerIndex()) {
                if ((unit.getCarryingFlags() & CarryingFlags.MINERALS) != 0) {
                    return ScrOrderIds.RETURN_MINERALS;
                }

                if ((unit.getCarryingFlags() & CarryingFlags.GAS) != 0) {
                    return ScrOrderIds.RETURN_GAS;
                }
            }

            if (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR) {
                int constructionOrder = this.game.getUnitTerranConstruction().getDefaultConstructionOrder(unit, target);

                if (constructionOrder > 0) {
                    return constructionOrder;
                }

                if (constructionOrder == 0) {
                    return ScrOrderIds.ENTER_TRANSPORT;
                }
            }

            action = ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK;
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
            return -1;
        }

        if (action != ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK && action != ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK) {
            throw Exceptions.newUnsupportedOperationException("Default target action requires stationary attack eligibility: {0}", action);
        }

        if (UnitQueries.isGroundedBuilding(unit)) {
            if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK) {
                return -1;
            }

            throw Exceptions.newUnsupportedOperationException("Default building target commands require the factory rally branch.");
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK) {
            if (unitTypes.isBeacon(targetType) || (unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0) {
                return ScrOrderIds.MOVE;
            }

            if (this.game.getUnitTargeting().isEnemy(unit, target)) {
                return ScrOrderIds.ATTACK_DEFAULT;
            }
        } else if (this.canTransport(unit, target)) {
            return ScrOrderIds.PICKUP_TRANSPORT;
        }

        if (this.canTransport(target, unit)) {
            return ScrOrderIds.ENTER_TRANSPORT;
        }

        if ((target.getStatus() & UnitStatusFlags.BURROWED) != 0) {
            return ScrOrderIds.MOVE;
        }

        // A Queen right-clicking a damaged Command Center infests it.
        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK &&
            (this.game.getBaseType(unit) == ScrUnitIds.ZERG_QUEEN || this.game.getBaseType(unit) == ScrUnitIds.HERO_MATRIARCH) &&
            (target.getStatus() & UnitStatusFlags.INVINCIBLE) == 0 && this.game.getUnitInfestation().canBeInfested(target)) {
            return ScrOrderIds.CAST_INFESTATION;
        }

        // A Medic heal-moves to a friendly target.
        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && this.game.getBaseType(unit) == ScrUnitIds.TERRAN_MEDIC) {
            return ScrOrderIds.HEAL_MOVE;
        }

        return ScrOrderIds.FOLLOW;
    }

    /**
     * Checks whether a command position lies outside the map.
     *
     * @param positionX the horizontal pixel coordinate
     * @param positionY the vertical pixel coordinate
     * @return {@code true} if the position lies outside the map, {@code false} otherwise
     */
    private boolean isOutsideMap(int positionX, int positionY) {
        return positionX < 0 ||
               positionY < 0 ||
               positionX >= this.game.getMap().getWidth() * TerrainTileset.TILE_SIZE ||
               positionY >= this.game.getMap().getHeight() * TerrainTileset.TILE_SIZE;
    }

    /**
     * Issues a building order that places no building (landing, Nydus exit or flag beacon) at the footprint center of its tile coordinates when the
     * native placement test permits the site, with the builder as the builder and the command player as the owner, undetected units and the units
     * on fogged tiles not counted; a failing placement code shows its text on the command player's status line, without a sound.
     *
     * @param builder          the single selected builder
     * @param owner            the command player
     * @param orderId          the building order
     * @param unitType         the requested building type
     * @param tileX            the unsigned horizontal tile coordinate
     * @param tileY            the unsigned vertical tile coordinate
     * @param instructionLimit the instruction limit of each iscript run
     * @throws NullPointerException if the world was built without game data
     */
    private void issueAtCommandSite(@NotNull Unit builder, int owner, int orderId, int unitType, int tileX, int tileY, int instructionLimit) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int positionX = ScrPlacementRules.toFootprintCenter(tileX, unitTypes.getPlacementWidth(unitType));
        int positionY = ScrPlacementRules.toFootprintCenter(tileY, unitTypes.getPlacementHeight(unitType));
        int code = this.game.getUnitPlacement().getPlacementCode(builder, builder, owner, unitType, positionX, positionY, false, false);

        if (code != PlacementResult.VALID) {
            this.game.getInterfaceLink().getCommandErrorEvents().raiseStatusText(owner, PlacementResult.getMessageId(code));

            return;
        }

        this.game.getOrders().issue(builder, orderId, null, positionX, positionY, ScrUnitIds.NONE, false, instructionLimit);
    }

    /**
     * Gives the selected units of the request's player an untargeted order of a selection command.
     *
     * @param request          the request of the command
     * @param orderType        the requested order
     * @param form             the form in which the command gives its units their orders
     * @param queue            whether to append a queueable order
     * @param instructionLimit the instruction limit of each iscript run
     * @param resolver         the command's test of each unit and its order for the unit
     * @return {@code true} if any selected unit accepted the order, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    private boolean giveUntargetedOrder(@NotNull ActionRequest request, @NotNull OrderType orderType, @NotNull CommandForm form, boolean queue,
                                        int instructionLimit, @NotNull OrderResolver resolver) {
        ScrCommandType.requireExecution(request);

        UnitSelection selection = this.game.requireSelection();

        this.commandState.start(form, ScrUnitIds.NONE, false, instructionLimit);
        this.groupTarget.setNone().setOperand(null);

        return this.giveGroupOrder(request, selection, orderType, queue, resolver);
    }

    /**
     * Runs a selection command over the selected units of the request's player through the player actions
     * ({@link PlayerActions#issueGroupOrder}) with the command's state, in selection order: the resolver tests each unit and chooses its order,
     * and the order system gives the order in the command's form ({@link #giveCommandOrder}).
     *
     * @param request   the request of the command
     * @param selection the selection storage
     * @param orderType the requested order
     * @param queue     whether to append a queueable order
     * @param resolver  the command's test of each unit and its order for the unit
     * @return {@code true} if any selected unit accepted the order, {@code false} otherwise
     */
    private boolean giveGroupOrder(@NotNull ActionRequest request, @NotNull UnitSelection selection, @NotNull OrderType orderType, boolean queue,
                                   @NotNull OrderResolver resolver) {
        try {
            SelectedUnits units = this.selectedUnits.select(selection, request.getPlayer().getIndex());
            PlayerActions actions = this.game.getEngineGame().getPlayerActions();

            actions.issueGroupOrder(request, units, orderType, this.groupTarget, queue, resolver, this.commandState, this.groupVerdicts);

            return this.commandState.isAccepted();
        } finally {
            this.commandState.finish();
            this.selectedUnits.release();
        }
    }

    /**
     * Issues the order the explicit order command chose for a unit at the command target: a point order without a target type goes to the
     * unit's destination in the group's formation, which the command state keeps from the first such unit on and which is measured over the
     * group's units ({@link GroupOrder#getUnits()}), and the subunit of a unit that takes {@code AttackDefault} gets its own attack order at the
     * same target. Every order requests the command position.
     *
     * @param group   the group order of the command
     * @param command the state of the command
     * @param unit    the unit
     * @param orderId the order the command chose for the unit
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target unit has no sprite
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    private void issueCommandOrder(@NotNull GroupOrder group, @NotNull CommandState command, @NotNull Unit unit, int orderId) {
        Unit target = findCommandTarget(group, command);
        int positionX = group.getTarget().getX();
        int positionY = group.getTarget().getY();
        Unit subunit = unit.getSubunit();
        int subunitOrder = ScrOrderIds.NOTHING;

        if (subunit != null && this.getRequestedOrder(group) == ScrOrderIds.ATTACK_DEFAULT &&
            this.game.getBaseType(unit.getUnitId()) != ScrUnitIds.TERRAN_MEDIC) {
            subunitOrder = this.getAttackOrder(subunit, target);
        }

        int orderX = positionX;
        int orderY = positionY;

        if (target == null && command.getTargetUnitType() == ScrUnitIds.NONE) {
            UnitGroupMovement groupMovement = command.getGroupMovement();

            if (groupMovement == null) {
                groupMovement = new UnitGroupMovement(this.game, group.getUnits(), positionX, positionY, command.canBeObstructed());

                command.setGroupMovement(groupMovement);
            }

            int destination = groupMovement.calculatePosition(this.game, unit, positionX, positionY);

            orderX = destination & WORD_MASK;
            orderY = destination >>> POSITION_VERTICAL_SHIFT;
        }

        int orderUnitType = target != null ? ScrUnitIds.NONE : command.getTargetUnitType();
        boolean queued = group.isQueued();
        int instructionLimit = command.getInstructionLimit();

        this.game.getOrders().issue(unit, orderId, target, orderX, orderY, positionX, positionY, orderUnitType, queued, instructionLimit);

        if (subunitOrder != ScrOrderIds.NOTHING) {
            this.game.getOrders().issue(subunit, subunitOrder, target, orderX, orderY, positionX, positionY, orderUnitType, queued, instructionLimit);
        }
    }

    /**
     * Gives a unit of the explicit order command its rally point order: a rally producer sets its rally point, to the command target or, for a
     * rally on no unit, to the first producer, which the command state keeps and every later unit of the command then rallies to; a tile rally
     * sets the command position. Every unit is marked as commanded.
     *
     * @param group   the group order of the command
     * @param command the state of the command
     * @param unit    the unit
     * @param orderId the rally point order, {@link ScrOrderIds#RALLY_POINT_UNIT} or {@link ScrOrderIds#RALLY_POINT_TILE}
     * @return {@link ActionVerdict#ALLOWED} if the unit is a rally producer, {@link ActionVerdict#UNSUPPORTED} otherwise
     * @throws IllegalStateException if a unit target has no sprite
     * @throws NullPointerException  if the world was built without game data
     */
    private @NotNull ActionVerdict giveCommandRally(@NotNull GroupOrder group, @NotNull CommandState command, @NotNull Unit unit, int orderId) {
        boolean rallyProducer = this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId());

        if (rallyProducer) {
            command.markAccepted();

            if (orderId == ScrOrderIds.RALLY_POINT_UNIT) {
                Unit target = findCommandTarget(group, command);

                if (target == null) {
                    target = unit;

                    command.setRallyTarget(unit);
                }

                this.game.getUnitRally().setRallyTarget(unit, target);
            } else {
                unit.setRallyTargetUnit(null);
                unit.setRallyPositionX(group.getTarget().getX());
                unit.setRallyPositionY(group.getTarget().getY());
            }
        }

        unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);

        return rallyProducer ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Returns the {@code orders.dat} entry of the order a selection command requested ({@link GroupOrder#getOrderType()}).
     *
     * @param group the group order of the command
     * @return the requested order
     * @throws IllegalArgumentException if the order type is not registered in the game content
     */
    private int getRequestedOrder(@NotNull GroupOrder group) {
        return ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), group.getOrderType());
    }

    /**
     * Returns the order the explicit order command gives a unit for the requested order: a Medic heal-moves for an attack move or
     * {@code AttackDefault}, and {@code AttackDefault} becomes the unit type's attack-unit order for a unit target, else its attack-move order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param target  the target unit, or {@code null} for a point target
     * @return the order for the unit, or {@code -1} if {@code AttackDefault} finds no attack order of the unit type
     * @throws NullPointerException if the world was built without game data
     */
    private int getCommandOrder(@NotNull Unit unit, int orderId, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (this.game.getBaseType(unit.getUnitId()) == ScrUnitIds.TERRAN_MEDIC &&
            (orderId == ScrOrderIds.ATTACK_MOVE || orderId == ScrOrderIds.ATTACK_DEFAULT)) {
            return ScrOrderIds.HEAL_MOVE;
        }

        if (orderId != ScrOrderIds.ATTACK_DEFAULT) {
            return orderId;
        }

        int attackOrder = this.getAttackOrder(unit, target);

        return attackOrder != ScrOrderIds.NOTHING ? attackOrder : -1;
    }

    /**
     * Returns the attack order of a unit's type for a target: the attack-unit order for a unit target, else the attack-move order.
     *
     * @param unit   the unit
     * @param target the target unit, or {@code null} for a point target
     * @return the attack order, {@link ScrOrderIds#NOTHING} if the unit type has none
     * @throws NullPointerException if the world was built without game data
     */
    private int getAttackOrder(@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();

        return target != null ? unitTypes.getAttackUnitOrder(unit.getUnitId()) : unitTypes.getAttackMoveOrder(unit.getUnitId());
    }

    /**
     * Tests a unit of the Stop command by the rules of Stop ({@link #checkStop}) for the command player.
     *
     * @param group the group order of the command, which requests Stop
     * @param unit  the selected unit
     * @return Stop, or {@code null} if the unit does not stop
     */
    private @Nullable OrderType resolveStop(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkStop(Unit.of(unit), getCommandPlayer(group)) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the Hold Position command by the rules of Hold Position ({@link #checkHoldPosition}) for the command player.
     *
     * @param group the group order of the command, which requests Hold Position
     * @param unit  the selected unit
     * @return the hold-position order of the unit's base type, or {@code null} if the unit takes none
     */
    private @Nullable OrderType resolveHoldPosition(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Unit scrUnit = Unit.of(unit);

        return this.checkHoldPosition(scrUnit, getCommandPlayer(group)) == ActionVerdict.ALLOWED
               ? ScrOrders.get(this.getHoldPositionOrder(scrUnit))
               : null;
    }

    /**
     * Tests a unit of the Nothing command by the rules of Nothing ({@link #checkNothing}) for the command player.
     *
     * @param group the group order of the command, which requests Nothing
     * @param unit  the selected unit
     * @return Nothing, or {@code null} if the unit does not take it
     */
    private @Nullable OrderType resolveNothing(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkNothing(Unit.of(unit), getCommandPlayer(group)) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the Return Cargo command by the rules of Return Cargo ({@link #checkReturnCargo}) for the command player.
     *
     * @param group the group order of the command, which requests ReturnMinerals
     * @param unit  the selected unit
     * @return the return order of the unit's load, or {@code null} if the unit takes none
     */
    private @Nullable OrderType resolveReturnCargo(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Unit scrUnit = Unit.of(unit);

        return this.checkReturnCargo(scrUnit, getCommandPlayer(group)) == ActionVerdict.ALLOWED ? ScrOrders.get(getReturnCargoOrder(scrUnit)) : null;
    }

    /**
     * Tests a unit of the Siege Mode or Tank Mode command by the rules of the requested mode ({@link #checkSiege}) for the command player.
     *
     * @param group the group order of the command, which requests Sieging or Unsieging
     * @param unit  the selected unit
     * @return the requested order, or {@code null} if the unit does not change its mode
     */
    private @Nullable OrderType resolveSiege(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        boolean siege = this.getRequestedOrder(group) == ScrOrderIds.SIEGING;

        return this.checkSiege(Unit.of(unit), getCommandPlayer(group), siege) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the Burrow command by the rules of Burrow ({@link #checkBurrow}) for the command player.
     *
     * @param group the group order of the command, which requests Burrowing
     * @param unit  the selected unit
     * @return Burrowing, or {@code null} if the unit does not burrow
     */
    private @Nullable OrderType resolveBurrow(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkBurrow(Unit.of(unit), getCommandPlayer(group)) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the Unburrow command by the rules of Unburrow ({@link #checkUnburrow}) for the command player.
     *
     * @param group the group order of the command, which requests Unburrowing
     * @param unit  the selected unit
     * @return Unburrowing, or {@code null} if the unit does not unburrow
     */
    private @Nullable OrderType resolveUnburrow(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkUnburrow(Unit.of(unit), getCommandPlayer(group)) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the Unload All command by the rules of Unload All ({@link #checkUnloadAll}) for the command player.
     *
     * @param group the group order of the command, which requests Unload
     * @param unit  the selected unit
     * @return Unload, or {@code null} if the unit does not unload
     */
    private @Nullable OrderType resolveUnloadAll(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkUnloadAll(Unit.of(unit), getCommandPlayer(group)) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of a Carrier or Reaver stop command by the rules of the requested stop order ({@link #checkStopHangar}) for the command player.
     *
     * @param group the group order of the command, which requests CarrierStop or ReaverStop
     * @param unit  the selected unit
     * @return the requested order, or {@code null} if the unit does not stop
     */
    private @Nullable OrderType resolveStopHangar(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        int orderId = this.getRequestedOrder(group);

        return this.checkStopHangar(Unit.of(unit), getCommandPlayer(group), orderId) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests the building of the lift-off command by the rules of the lift-off ({@link #checkLiftOff}) for the command player and the command
     * position.
     *
     * @param group the group order of the command, which requests BuildingLiftoff at the command position
     * @param unit  the selected building
     * @return BuildingLiftoff, or {@code null} if the building does not lift off
     */
    private @Nullable OrderType resolveLiftOff(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.checkLiftOff(Unit.of(unit), getCommandPlayer(group), group.getTarget()) == ActionVerdict.ALLOWED ? group.getOrderType() : null;
    }

    /**
     * Tests a unit of the explicit order command by the command's rules for the requested order ({@link #checkExplicitOrder}) for the command
     * player and the command target ({@link #findCommandTarget}); the unit takes the order the command chooses for it ({@link #getCommandOrder}).
     *
     * @param group the group order of the command, with the command's state
     * @param unit  the selected unit
     * @return the order of the unit, or {@code null} if the unit takes none
     * @throws IllegalStateException if the group order has no command state
     */
    private @Nullable OrderType resolveOrder(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Unit scrUnit = Unit.of(unit);
        int orderId = this.getRequestedOrder(group);
        Unit target = findCommandTarget(group, group.requireState(CommandState.class));

        if (this.checkExplicitOrder(scrUnit, orderId, getCommandPlayer(group), target) != ActionVerdict.ALLOWED) {
            return null;
        }

        return ScrNativeIds.orderOf(this.getCommandOrder(scrUnit, orderId, target));
    }
}
