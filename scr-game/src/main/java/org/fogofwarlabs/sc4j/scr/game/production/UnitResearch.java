package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.data.format.dat.TechdataDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UpgradesDat;
import org.fogofwarlabs.sc4j.scr.data.type.ScrTechTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUpgradeTypeView;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTechnology;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.presentation.NotificationEvents;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Starts, advances, completes and cancels building technology research and upgrades.
 * <p>
 * A building stores its technology in {@link Unit#getResearchType()}, its upgrade in {@link Unit#getUpgradeType()}, the shared remaining time and
 * the target upgrade level.
 * <p>
 * The native Tech, Upgrade, Cancel Tech and Cancel Upgrade commands act on the single selected unit of the request's player through the player
 * actions ({@link PlayerActions#research}, {@link PlayerActions#upgrade}, {@link PlayerActions#cancelResearch}) with the command's request: the
 * player actions test the owner, and the research system's form of the command tests the requirements ({@link ScrRequirementSystem}) and starts
 * or cancels the research ({@link ScrResearchSystem}).
 * <p>
 * The research and upgrade state of the native unit union is registered as unit pool columns ({@link #RESEARCH_COLUMNS}):
 * the research type, the upgrade type, the research or upgrade time and the upgrade level. The columns keep their values
 * when a slot is reused, as the union fields do; unit creation and the unit reset methods set them.
 */
public final class UnitResearch {
    /**
     * The research type BYTE ({@link Unit#getResearchType()}).
     */
    public static final @NotNull ColumnKey<IntColumn> RESEARCH_TYPE_COLUMN = ColumnKey.ofInt("researchType", 0, ColumnReset.KEEP);
    /**
     * The upgrade type BYTE ({@link Unit#getUpgradeType()}).
     */
    public static final @NotNull ColumnKey<IntColumn> UPGRADE_TYPE_COLUMN = ColumnKey.ofInt("upgradeType", 0, ColumnReset.KEEP);
    /**
     * The research or upgrade time WORD ({@link Unit#getUpgradeResearchTime()}).
     */
    public static final @NotNull ColumnKey<IntColumn> RESEARCH_TIME_COLUMN = ColumnKey.ofInt("upgradeResearchTime", 0, ColumnReset.KEEP);
    /**
     * The upgrade level BYTE ({@link Unit#getUpgradeLevel()}).
     */
    public static final @NotNull ColumnKey<IntColumn> UPGRADE_LEVEL_COLUMN = ColumnKey.ofInt("upgradeLevel", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the research and upgrade state, in registration order.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> RESEARCH_COLUMNS = List.of(
            RESEARCH_TYPE_COLUMN,
            UPGRADE_TYPE_COLUMN,
            RESEARCH_TIME_COLUMN,
            UPGRADE_LEVEL_COLUMN
    );

    /**
     * The research type value of a building that researches nothing (the {@code techdata.dat} count).
     */
    public static final int NO_TECHNOLOGY = TechdataDat.TECH_COUNT;
    /**
     * The upgrade type value of a building that upgrades nothing (the {@code upgrades.dat} count).
     */
    public static final int NO_UPGRADE = UpgradesDat.UPGRADE_COUNT;

    /**
     * The mask of the WORD an upgrade research time is truncated to.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The share of the cost a destroyed building refunds: {@code 3/4}.
     */
    private static final int DESTROYED_REFUND_NUMERATOR = 3;
    private static final int DESTROYED_REFUND_DENOMINATOR = 4;
    /**
     * The {@code 2} creation lists of the unit pool: the placed list, then the hidden list.
     */
    private static final int CREATION_LIST_COUNT = 2;

    private final @NotNull Game game;

    /**
     * Creates a {@link UnitResearch} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitResearch(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Stops a building's research, refunding all of its cost or {@code 3/4} when the building was destroyed.
     *
     * @param unit             the researching building
     * @param destroyed        whether the cancellation comes from the building's destruction
     * @param instructionLimit the animation budget
     * @throws UnsupportedOperationException if player technology storage is absent
     * @throws NullPointerException          if the world was built without game data
     */
    public void cancelResearch(@NotNull Unit unit, boolean destroyed, int instructionLimit) {
        int technology = unit.getResearchType();

        if (technology == NO_TECHNOLOGY) {
            return;
        }

        unit.setResearchType(NO_TECHNOLOGY);
        unit.setUpgradeResearchTime(0);
        this.game.getPlayerTable().requirePlayerTechnology().setResearching(unit.getOwnerIndex(), technology, false);

        ScrTechTypeView technologies = this.game.requireGameData().getTechTypes();

        this.refund(unit, technologies.getMineralCost(technology), technologies.getGasCost(technology), destroyed, instructionLimit);
    }

    /**
     * Stops a building's upgrade, refunding the current level cost or {@code 3/4} when the building was destroyed.
     *
     * @param unit             the upgrading building
     * @param destroyed        whether the cancellation comes from the building's destruction
     * @param instructionLimit the animation budget
     * @throws UnsupportedOperationException if player upgrade storage is absent
     * @throws NullPointerException          if the world was built without game data
     */
    public void cancelUpgrade(@NotNull Unit unit, boolean destroyed, int instructionLimit) {
        int upgrade = unit.getUpgradeType();

        if (upgrade == NO_UPGRADE) {
            return;
        }

        unit.setUpgradeType(NO_UPGRADE);
        unit.setUpgradeResearchTime(0);
        unit.setUpgradeLevel(0);

        PlayerUpgrades upgrades = this.game.getPlayerTable().requirePlayerUpgrades();

        upgrades.setUpgrading(unit.getOwnerIndex(), upgrade, false);

        int level = upgrades.getLevel(unit.getOwnerIndex(), upgrade);
        ScrUpgradeTypeView types = this.game.requireGameData().getUpgradeTypes();

        this.refund(unit,
                    types.getMineralCost(upgrade) + types.getMineralCostFactor(upgrade) * level,
                    types.getGasCost(upgrade) + types.getGasCostFactor(upgrade) * level,
                    destroyed,
                    instructionLimit);
    }


    /**
     * Applies the Tech command: starts the research of a tech at the single selected unit of the request's player. An id outside
     * {@code techdata.dat}, which the requirement script refuses first, starts nothing.
     *
     * @param request    the request of the command
     * @param technology the {@code techdata.dat} id
     * @return {@code true} if research started, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent or no frame runs
     */
    public boolean research(@NotNull ActionRequest request, int technology) {
        ScrCommandType.requireExecution(request);

        Unit unit = this.findSingleSelectedUnit(request);
        TechType tech = ScrNativeIds.techOf(technology);

        return unit != null && tech != null && this.game.getEngineGame().getPlayerActions().research(request, unit, tech).isAllowed();
    }

    /**
     * Applies the Upgrade command: starts the next level of an upgrade at the single selected unit of the request's player. An id outside
     * {@code upgrades.dat}, which the requirement script refuses first, starts nothing.
     *
     * @param request the request of the command
     * @param upgrade the {@code upgrades.dat} id
     * @return {@code true} if the upgrade started, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent or no frame runs
     */
    public boolean upgrade(@NotNull ActionRequest request, int upgrade) {
        ScrCommandType.requireExecution(request);

        Unit unit = this.findSingleSelectedUnit(request);
        UpgradeType type = ScrNativeIds.upgradeOf(upgrade);

        return unit != null && type != null && this.game.getEngineGame().getPlayerActions().upgrade(request, unit, type).isAllowed();
    }

    /**
     * Applies the Cancel Tech and Cancel Upgrade commands: cancels the tech or the upgrade, as the request's command says, of the single selected
     * unit of the request's player with a full refund.
     *
     * @param request the request of the command
     * @return {@code true} if the research or upgrade was cancelled, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent or no frame runs
     */
    public boolean cancelSelected(@NotNull ActionRequest request) {
        ScrCommandType.requireExecution(request);

        Unit unit = this.findSingleSelectedUnit(request);

        return unit != null && this.game.getEngineGame().getPlayerActions().cancelResearch(request, unit).isAllowed();
    }

    /**
     * Advances a building's research each frame and records the technology when the time elapses. A technology the owner has already researched
     * and Operation Cwal complete the research at once.
     *
     * @param unit             the researching building
     * @param instructionLimit the animation and order activation budget
     * @throws UnsupportedOperationException if player technology storage is absent
     * @throws IllegalStateException         if the unit has no sprite
     */
    public void updateResearch(@NotNull Unit unit, int instructionLimit) {
        int technology = unit.getResearchType();

        if (technology != NO_TECHNOLOGY) {
            int remaining = unit.getUpgradeResearchTime();

            unit.setUpgradeResearchTime(remaining - 1);

            PlayerTechnology technologies = this.game.getPlayerTable().requirePlayerTechnology();

            if (remaining != 0 && !technologies.isResearched(unit.getOwnerIndex(), technology) && !this.game.isOperationCwal()) {
                return;
            }

            this.game.getInterfaceLink().getNotificationEvents().raise(NotificationEvents.Kind.RESEARCH_COMPLETE, unit);
            technologies.setResearched(unit.getOwnerIndex(), technology, true);

            ScrSimulationPlugins simulation = this.game.getSimulationPlugins();

            if (simulation != null) {
                simulation.reportResearchCompleted(unit, technology);
            }
        }

        unit.setResearchType(NO_TECHNOLOGY);

        if (technology != NO_TECHNOLOGY) {
            this.game.getPlayerTable().requirePlayerTechnology().setResearching(unit.getOwnerIndex(), technology, false);
        }

        this.game.getIscriptExecutor().runSpriteAnimation(unit.requireSprite(), unit, IscriptExecutor.ANIMATION_WORKING_TO_IDLE, 1, instructionLimit);
        this.finishOrder(unit, instructionLimit);
    }

    /**
     * Advances a building's upgrade each frame and raises the player's level when the time elapses. A level the owner already has and Operation Cwal
     * complete the upgrade at once.
     *
     * @param unit             the upgrading building
     * @param instructionLimit the animation, speed refresh and order activation budget
     * @throws UnsupportedOperationException if player upgrade storage is absent
     * @throws IllegalStateException         if the unit has no sprite
     */
    public void updateUpgrade(@NotNull Unit unit, int instructionLimit) {
        int upgrade = unit.getUpgradeType();

        if (UnitQueries.isGroundedBuilding(unit) && upgrade != NO_UPGRADE) {
            PlayerUpgrades upgrades = this.game.getPlayerTable().requirePlayerUpgrades();
            int owner = unit.getOwnerIndex();
            boolean alreadyUpgraded = upgrades.getLevel(owner, upgrade) >= unit.getUpgradeLevel();
            int remaining = unit.getUpgradeResearchTime();

            unit.setUpgradeResearchTime(remaining - 1);

            if (remaining != 0 && !alreadyUpgraded && !this.game.isOperationCwal()) {
                return;
            }

            this.game.getInterfaceLink().getNotificationEvents().raise(NotificationEvents.Kind.UPGRADE_COMPLETE, unit);

            if (!alreadyUpgraded && upgrades.getMaximumLevel(owner, upgrade) >= unit.getUpgradeLevel()) {
                upgrades.setLevel(owner, upgrade, unit.getUpgradeLevel());
                this.applyToPlayerUnits(owner, instructionLimit);

                ScrSimulationPlugins simulation = this.game.getSimulationPlugins();

                if (simulation != null) {
                    simulation.reportUpgradeCompleted(unit, upgrade, unit.getUpgradeLevel());
                }
            }
        }

        unit.setUpgradeType(NO_UPGRADE);
        unit.setUpgradeLevel(0);

        if (upgrade != NO_UPGRADE) {
            this.game.getPlayerTable().requirePlayerUpgrades().setUpgrading(unit.getOwnerIndex(), upgrade, false);
        }

        this.game.getIscriptExecutor().runSpriteAnimation(unit.requireSprite(), unit, IscriptExecutor.ANIMATION_WORKING_TO_IDLE, 1, instructionLimit);
        this.finishOrder(unit, instructionLimit);
    }

    /**
     * Finishes the research or upgrade order: a building with a computer record continues with the {@link ScrOrderIds#COMPUTER_AI} order; others
     * finish the order.
     *
     * @param unit             the building
     * @param instructionLimit the order activation budget
     */
    private void finishOrder(@NotNull Unit unit, int instructionLimit) {
        if (unit.getComputerRecord() != null) {
            this.game.getOrders().issueUntargeted(unit, ScrOrderIds.COMPUTER_AI, instructionLimit);
        } else {
            this.game.getOrders().finishOrder(unit, instructionLimit);
        }
    }

    /**
     * Starts research, shared by the research command and the computer players: the technology cost test with its error display, then the research
     * type, the time, the spend, the researching bit and the working animation.
     *
     * @param unit             the researching building
     * @param technology       the {@code techdata.dat} ID
     * @param instructionLimit the animation budget
     * @return {@code true} if the research started, {@code false} otherwise
     * @throws UnsupportedOperationException if player technology storage is absent
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the unit has no sprite
     */
    public boolean startResearch(@NotNull Unit unit, int technology, int instructionLimit) {
        if (technology >= NO_TECHNOLOGY) {
            return false;
        }

        CostTests costs = this.game.getCostTests();

        if (!costs.testTechnology(this.game, unit.getOwnerIndex(), technology, true)) {
            return false;
        }

        unit.setResearchType(technology);
        unit.setUpgradeResearchTime(this.game.requireGameData().getTechTypes().getResearchTime(technology));
        costs.spend(this.game, unit.getOwnerIndex());
        this.game.getPlayerTable().requirePlayerTechnology().setResearching(unit.getOwnerIndex(), technology, true);
        this.game.getIscriptExecutor().runSpriteAnimation(unit.requireSprite(), unit, IscriptExecutor.ANIMATION_IS_WORKING, 1, instructionLimit);

        return true;
    }

    /**
     * Starts the next upgrade level, shared by the upgrade command and the computer players: the upgrade cost test with its error display, then the
     * upgrade type, the time and target level (WORD arithmetic), the spend, the upgrading bit and the working animation.
     *
     * @param unit             the upgrading building
     * @param upgrade          the {@code upgrades.dat} ID
     * @param instructionLimit the animation budget
     * @return {@code true} if the upgrade started, {@code false} otherwise
     * @throws UnsupportedOperationException if player upgrade storage is absent
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the unit has no sprite
     */
    public boolean startUpgrade(@NotNull Unit unit, int upgrade, int instructionLimit) {
        if (upgrade >= NO_UPGRADE) {
            return false;
        }

        int owner = unit.getOwnerIndex();
        CostTests costs = this.game.getCostTests();

        if (!costs.testUpgrade(this.game, owner, upgrade, true)) {
            return false;
        }

        PlayerUpgrades upgrades = this.game.getPlayerTable().requirePlayerUpgrades();
        int level = upgrades.getLevel(owner, upgrade);
        ScrUpgradeTypeView types = this.game.requireGameData().getUpgradeTypes();

        unit.setUpgradeType(upgrade);
        unit.setUpgradeResearchTime((types.getResearchTime(upgrade) + types.getResearchTimeFactor(upgrade) * level) & WORD_MASK);
        unit.setUpgradeLevel(level + 1);
        costs.spend(this.game, owner);
        upgrades.setUpgrading(owner, upgrade, true);
        this.game.getIscriptExecutor().runSpriteAnimation(unit.requireSprite(), unit, IscriptExecutor.ANIMATION_IS_WORKING, 1, instructionLimit);

        return true;
    }

    /**
     * Refreshes the upgrade-dependent flags of every unit of a player, in the order of the unit pool's creation lists.
     *
     * @param owner            the player
     * @param instructionLimit the animation budget of the speed refresh
     * @throws UnsupportedOperationException if the unit pool is not initialized
     */
    public void applyToPlayerUnits(int owner, int instructionLimit) {
        UnitPool pool = this.game.getUnitSystem().requireUnitPool();

        for (int visibility = 0; visibility < CREATION_LIST_COUNT; visibility++) {
            for (int index = pool.getFirstCreatedIndex(visibility == 0); index != 0; index = pool.getNextCreatedIndex(index)) {
                Unit unit = pool.getUnit(index);

                if (unit.getOwnerIndex() == owner) {
                    this.game.getUnitSpeed().updateUpgradeFlags(unit, instructionLimit);
                }
            }
        }
    }

    /**
     * Finds the single selected unit of the request's player: the unit of a selection of one unit.
     *
     * @param request the request of the command
     * @return the selected unit, or {@code null} if the selection is empty or holds more than one unit
     */
    private @Nullable Unit findSingleSelectedUnit(@NotNull ActionRequest request) {
        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        Unit unit = selection.getSelectedUnit(owner, 0);

        return unit != null && selection.getSelectedUnit(owner, 1) == null ? unit : null;
    }

    private void refund(@NotNull Unit unit, int mineralCost, int gasCost, boolean destroyed, int instructionLimit) {
        Player player = this.game.getPlayerTable().requirePlayer(unit.getOwnerIndex());

        if (destroyed) {
            player.setMinerals(player.getMinerals() + mineralCost * DESTROYED_REFUND_NUMERATOR / DESTROYED_REFUND_DENOMINATOR);
            player.setGas(player.getGas() + gasCost * DESTROYED_REFUND_NUMERATOR / DESTROYED_REFUND_DENOMINATOR);
        } else {
            player.setMinerals(player.getMinerals() + mineralCost);
            player.setGas(player.getGas() + gasCost);
            this.game.getIscriptExecutor().runSpriteAnimation(unit.requireSprite(),
                                                              unit,
                                                              IscriptExecutor.ANIMATION_WORKING_TO_IDLE,
                                                              1,
                                                              instructionLimit);
        }
    }
}
