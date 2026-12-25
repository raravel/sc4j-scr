package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the links of a unit to other units of its pool as unit pool columns ({@link #COLUMNS}): each holds the slot index of the linked unit,
 * {@code 0} for none, so a link names a slot as a native unit pointer does and reads the slot's current unit after the linked unit was freed or
 * replaced. The links are the psi provider list, the resource and gathering links, the rally, irradiation, Nuclear Silo and Nydus links, the
 * hangar and cloaked unit lists, the subunit and parent, the order, movement, automatic and build targets, the powerup links and the add-on.
 * Every column keeps its value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is
 * initialized; {@link Unit} reads and writes the columns through its accessors.
 */
public final class UnitLinks {
    /**
     * The slot index of the previous psi provider ({@link Unit#getPreviousPsiProvider()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_PSI_PROVIDER_COLUMN = ColumnKey.ofInt("previousPsiProvider", 0, ColumnReset.KEEP);
    /**
     * The slot index of the next psi provider ({@link Unit#getNextPsiProvider()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NEXT_PSI_PROVIDER_COLUMN = ColumnKey.ofInt("nextPsiProvider", 0, ColumnReset.KEEP);
    /**
     * The slot index of the worker's target resource ({@link Unit#getTargetResourceUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> TARGET_RESOURCE_UNIT_COLUMN = ColumnKey.ofInt("targetResourceUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the resource the worker gathers from ({@link Unit#getGatherTarget()}).
     */
    public static final @NotNull ColumnKey<IntColumn> GATHER_TARGET_COLUMN = ColumnKey.ofInt("gatherTarget", 0, ColumnReset.KEEP);
    /**
     * The slot index of the first worker of the resource's gathering queue ({@link Unit#getFirstGatheringWorker()}).
     */
    public static final @NotNull ColumnKey<IntColumn> FIRST_GATHERING_WORKER_COLUMN = ColumnKey.ofInt("firstGatheringWorker", 0, ColumnReset.KEEP);
    /**
     * The slot index of the last worker of the resource's gathering queue ({@link Unit#getLastGatheringWorker()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LAST_GATHERING_WORKER_COLUMN = ColumnKey.ofInt("lastGatheringWorker", 0, ColumnReset.KEEP);
    /**
     * The slot index of the previous worker in the gathering queue ({@link Unit#getPreviousGatheringWorker()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_GATHERING_WORKER_COLUMN = ColumnKey.ofInt("previousGatheringWorker", 0,
                                                                                                         ColumnReset.KEEP);
    /**
     * The slot index of the next worker in the gathering queue ({@link Unit#getNextGatheringWorker()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NEXT_GATHERING_WORKER_COLUMN = ColumnKey.ofInt("nextGatheringWorker", 0, ColumnReset.KEEP);
    /**
     * The slot index of the rally target unit ({@link Unit#getRallyTargetUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_TARGET_UNIT_COLUMN = ColumnKey.ofInt("rallyTargetUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the unit that irradiated the unit ({@link Unit#getIrradiatedBy()}).
     */
    public static final @NotNull ColumnKey<IntColumn> IRRADIATED_BY_COLUMN = ColumnKey.ofInt("irradiatedBy", 0, ColumnReset.KEEP);
    /**
     * The slot index of the Nuclear Missile stored in the Nuclear Silo ({@link Unit#getSiloNuke()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SILO_NUKE_COLUMN = ColumnKey.ofInt("siloNuke", 0, ColumnReset.KEEP);
    /**
     * The slot index of the other end of the Nydus Canal ({@link Unit#getNydusExit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NYDUS_EXIT_COLUMN = ColumnKey.ofInt("nydusExit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the first Interceptor or Scarab inside the hangar ({@link Unit#getFirstHangarUnit(boolean)}).
     */
    public static final @NotNull ColumnKey<IntColumn> FIRST_INSIDE_HANGAR_UNIT_COLUMN = ColumnKey.ofInt("firstInsideHangarUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the first Interceptor or Scarab outside the hangar ({@link Unit#getFirstHangarUnit(boolean)}).
     */
    public static final @NotNull ColumnKey<IntColumn> FIRST_OUTSIDE_HANGAR_UNIT_COLUMN = ColumnKey.ofInt("firstOutsideHangarUnit", 0,
                                                                                                         ColumnReset.KEEP);
    /**
     * The slot index of the Carrier or Reaver of the Interceptor or Scarab ({@link Unit#getHangarParent()}).
     */
    public static final @NotNull ColumnKey<IntColumn> HANGAR_PARENT_COLUMN = ColumnKey.ofInt("hangarParent", 0, ColumnReset.KEEP);
    /**
     * The slot index of the next unit in the hangar list ({@link Unit#getNextHangarUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NEXT_HANGAR_UNIT_COLUMN = ColumnKey.ofInt("nextHangarUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the next unit in the cloaked unit list ({@link Unit#getNextCloakedUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NEXT_CLOAKED_UNIT_COLUMN = ColumnKey.ofInt("nextCloakedUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the subunit ({@link Unit#getSubunit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SUBUNIT_COLUMN = ColumnKey.ofInt("subunit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the target unit of the current order ({@link Unit#getOrderTargetUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_UNIT_COLUMN = ColumnKey.ofInt("orderTargetUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the parent unit of a subunit ({@link Unit#getParentUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PARENT_UNIT_COLUMN = ColumnKey.ofInt("parentUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the unit the movement follows ({@link Unit#getMovementTargetUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> MOVEMENT_TARGET_UNIT_COLUMN = ColumnKey.ofInt("movementTargetUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the automatic attack target ({@link Unit#getAutomaticTargetUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> AUTOMATIC_TARGET_UNIT_COLUMN = ColumnKey.ofInt("automaticTargetUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the unit the unit is constructing or training ({@link Unit#getCurrentBuildUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CURRENT_BUILD_UNIT_COLUMN = ColumnKey.ofInt("currentBuildUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the powerup the worker carries ({@link Unit#getCarriedPowerup()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CARRIED_POWERUP_COLUMN = ColumnKey.ofInt("carriedPowerup", 0, ColumnReset.KEEP);
    /**
     * The slot index of the worker carrying the powerup ({@link Unit#getPowerupCarrier()}).
     */
    public static final @NotNull ColumnKey<IntColumn> POWERUP_CARRIER_COLUMN = ColumnKey.ofInt("powerupCarrier", 0, ColumnReset.KEEP);
    /**
     * The slot index of the attached Terran add-on of the building ({@link Unit#getAddon()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ADDON_COLUMN = ColumnKey.ofInt("addon", 0, ColumnReset.KEEP);
    /**
     * The slot index of the previous unit in the hangar list ({@link Unit#getPreviousHangarUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_HANGAR_UNIT_COLUMN = ColumnKey.ofInt("previousHangarUnit", 0, ColumnReset.KEEP);
    /**
     * The slot index of the previous unit in the cloaked unit list ({@link Unit#getPreviousCloakedUnit()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PREVIOUS_CLOAKED_UNIT_COLUMN = ColumnKey.ofInt("previousCloakedUnit", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the links, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}), then the links that
     * hash leaves out: the add-on and the previous units of the hangar and cloaked unit lists.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            PREVIOUS_PSI_PROVIDER_COLUMN, NEXT_PSI_PROVIDER_COLUMN,
            TARGET_RESOURCE_UNIT_COLUMN, GATHER_TARGET_COLUMN,
            FIRST_GATHERING_WORKER_COLUMN, LAST_GATHERING_WORKER_COLUMN, PREVIOUS_GATHERING_WORKER_COLUMN, NEXT_GATHERING_WORKER_COLUMN,
            RALLY_TARGET_UNIT_COLUMN, IRRADIATED_BY_COLUMN, SILO_NUKE_COLUMN, NYDUS_EXIT_COLUMN,
            FIRST_INSIDE_HANGAR_UNIT_COLUMN, FIRST_OUTSIDE_HANGAR_UNIT_COLUMN, HANGAR_PARENT_COLUMN, NEXT_HANGAR_UNIT_COLUMN,
            NEXT_CLOAKED_UNIT_COLUMN,
            SUBUNIT_COLUMN, ORDER_TARGET_UNIT_COLUMN, PARENT_UNIT_COLUMN, MOVEMENT_TARGET_UNIT_COLUMN, AUTOMATIC_TARGET_UNIT_COLUMN,
            CURRENT_BUILD_UNIT_COLUMN, CARRIED_POWERUP_COLUMN, POWERUP_CARRIER_COLUMN,
            ADDON_COLUMN, PREVIOUS_HANGAR_UNIT_COLUMN, PREVIOUS_CLOAKED_UNIT_COLUMN
    );

    private UnitLinks() {
    }
}
