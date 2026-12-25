package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrTechTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUpgradeTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R research as the engine {@link ResearchSystem}: the tech and the upgrade a building researches ({@link Unit#getResearchType()},
 * {@link Unit#getUpgradeType()}), their shared remaining time ({@link Unit#getUpgradeResearchTime()}) and the native start and cancel routines
 * ({@link UnitResearch#startResearch}, {@link UnitResearch#startUpgrade}, {@link UnitResearch#cancelResearch(Unit, boolean, int)},
 * {@link UnitResearch#cancelUpgrade(Unit, boolean, int)}), which test and spend or refund the cost themselves. The system holds no state and
 * contributes nothing to the state hash.
 * <p>
 * The checks are the native tests without their side effects: the research or upgrade requirements ({@link ScrRequirementSystem#checkResearch},
 * {@link ScrRequirementSystem#checkUpgrade}), a building that already produces, researches or upgrades, and the minerals and gas of the owner.
 * The level costs and times are the native ones: the base value plus the factor times the levels the owner already has. The operations without an
 * instruction limit run the native routines with the limit of the current frame. The research advances in the unit phase of the SC:R frame
 * sequence, so this system is not a tick phase of the game.
 * <p>
 * The native Tech, Upgrade, Cancel Tech and Cancel Upgrade commands reach this system through the player actions with their request, which the
 * request forms tell apart by the command's type byte ({@link ScrCommandType#findId}): a request of one of them gets the form of the command for
 * the unit, with the instruction limit of the current frame; its preview runs the tests of the form without their side effects, so it gets the
 * verdict of the execution. A request without native command gets the forms of the engine.
 */
public final class ScrResearchSystem implements ResearchSystem {
    private static @NotNull ResourceCost createCost(int minerals, int gas) {
        return new ResourceCost.Builder().add(ScrResources.MINERALS, minerals).add(ScrResources.GAS, gas).build();
    }

    private static boolean isBusy(@NotNull Unit unit) {
        return UnitQueries.isProducing(unit) || unit.getResearchType() != UnitResearch.NO_TECHNOLOGY ||
               unit.getUpgradeType() != UnitResearch.NO_UPGRADE;
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrResearchSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrResearchSystem() {
        this.game = null;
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
     * Checks whether a producer researches a tech or an upgrade.
     *
     * @param producer the producing unit
     * @return {@code true} if the producer researches, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public boolean isResearching(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);

        return unit.getResearchType() != UnitResearch.NO_TECHNOLOGY || unit.getUpgradeType() != UnitResearch.NO_UPGRADE;
    }

    /**
     * Returns the tech a producer researches.
     *
     * @param producer the producing unit
     * @return the tech, or {@code null} if the producer researches no tech
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public @Nullable TechType getResearchedTech(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return ScrNativeIds.techOf(Unit.of(producer).getResearchType());
    }

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return the upgrade, or {@code null} if the producer researches no upgrade
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public @Nullable UpgradeType getResearchedUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return ScrNativeIds.upgradeOf(Unit.of(producer).getUpgradeType());
    }

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} without research
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getResearchRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.isResearching(producer) ? Unit.of(producer).getUpgradeResearchTime() : 0;
    }

    /**
     * Returns the total ticks of a producer's research.
     *
     * @param producer the producing unit
     * @return the ticks of the research, {@code 0} without research
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getResearchTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();

        if (unit.getResearchType() != UnitResearch.NO_TECHNOLOGY) {
            return game.requireGameData().getTechTypes().getResearchTime(unit.getResearchType());
        }

        if (unit.getUpgradeType() != UnitResearch.NO_UPGRADE) {
            ScrUpgradeTypeView upgrades = game.requireGameData().getUpgradeTypes();
            int upgrade = unit.getUpgradeType();

            return upgrades.getResearchTime(upgrade) + upgrades.getResearchTimeFactor(upgrade) * (unit.getUpgradeLevel() - 1);
        }

        return 0;
    }

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return the cost
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull TechType tech) {
        ScrTechTypeView techs = this.requireGame().requireGameData().getTechTypes();
        int technology = this.toNative(tech);

        return createCost(techs.getMineralCost(technology), techs.getGasCost(technology));
    }

    /**
     * Returns what researching one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return the cost
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
        ScrUpgradeTypeView upgrades = this.requireGame().requireGameData().getUpgradeTypes();
        int upgradeId = this.toNative(upgrade);
        int previousLevels = level - 1;

        return createCost(upgrades.getMineralCost(upgradeId) + upgrades.getMineralCostFactor(upgradeId) * previousLevels,
                          upgrades.getGasCost(upgradeId) + upgrades.getGasCostFactor(upgradeId) * previousLevels);
    }


    /**
     * Checks whether a producer may start researching a tech for its owner, by the rules {@link #startResearch} applies.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull TechType tech) {
        Unit unit = Unit.of(producer);
        int technology = this.toNative(tech);
        int requirement = this.requireGame().getRequirements().checkResearch(unit, technology, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (isBusy(unit)) {
            return ActionVerdict.BUSY;
        }

        return this.checkResources(unit, this.getCost(tech));
    }

    /**
     * Checks whether a producer may start the next level of an upgrade for its owner, by the rules {@link #startUpgrade} applies.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();
        int upgradeId = this.toNative(upgrade);
        int owner = unit.getOwnerIndex();
        int requirement = game.getRequirements().checkUpgrade(unit, upgradeId, owner);

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (isBusy(unit)) {
            return ActionVerdict.BUSY;
        }

        int level = game.getPlayerTable().requirePlayerUpgrades().getLevel(owner, upgradeId);

        return this.checkResources(unit, this.getCost(upgrade, level + 1));
    }

    /**
     * Starts researching a tech at a producer after checking it ({@link #checkResearch}) and spending its cost.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started, else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @NotNull ActionVerdict startResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull TechType tech) {
        ActionVerdict verdict = this.checkResearch(producer, tech);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        Game game = this.requireGame();
        boolean started = game.getUnitResearch().startResearch(Unit.of(producer), this.toNative(tech), game.requireFrame().getInstructionLimit());

        return started ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Starts researching a tech at a producer for the request of an action ({@link PlayerActions#research}),
     * which has checked that the request's player owns the producer. A preview request ({@link ActionRequest#isPreview()}) is only checked and
     * changes nothing. A game whose research rules depend on the command that carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkResearch}) and starts the research of an executing request ({@link #startResearch(org.fogofwarlabs.sc4j.engine.entity.Unit, TechType)}).
     * <p>
     * A request of the native Tech command is checked by the research requirements of the producer's owner
     * ({@link ScrRequirementSystem#checkResearch}); a preview then tests the owner's minerals and gas, and an executing one starts the research
     * ({@link UnitResearch#startResearch}) and gives the producer the Research Tech order. A refused start shows the text of the failed test. A
     * request without a native command is handled as the default does.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started (or would start, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict startResearch(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                                @NotNull TechType tech) {
        if (ScrCommandType.findId(request) != ReplayCommandIds.TECH) {
            return ResearchSystem.super.startResearch(request, producer, tech);
        }

        Game game = this.requireGame();
        Unit unit = Unit.of(producer);
        int technology = this.toNative(tech);
        int requirement = game.getRequirements().checkResearch(unit, technology, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (request.isPreview()) {
            return this.checkResources(unit, this.getCost(tech));
        }

        int instructionLimit = game.requireFrame().getInstructionLimit();

        if (!game.getUnitResearch().startResearch(unit, technology, instructionLimit)) {
            return this.checkStartCost(unit, this.getCost(tech));
        }

        game.getOrders().issueUntargeted(unit, ScrOrderIds.RESEARCH_TECH, instructionLimit);

        return ActionVerdict.ALLOWED;
    }

    /**
     * Starts the next level of an upgrade at a producer after checking it ({@link #checkUpgrade}) and spending its cost.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started, else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @NotNull ActionVerdict startUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        ActionVerdict verdict = this.checkUpgrade(producer, upgrade);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        Game game = this.requireGame();
        boolean started = game.getUnitResearch().startUpgrade(Unit.of(producer), this.toNative(upgrade), game.requireFrame().getInstructionLimit());

        return started ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Starts the next level of an upgrade at a producer for the request of an action
     * ({@link PlayerActions#upgrade}), which has checked that the request's player owns the producer. A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose research rules depend on the command that
     * carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkUpgrade}) and starts the upgrade of an executing request ({@link #startUpgrade(org.fogofwarlabs.sc4j.engine.entity.Unit, UpgradeType)}).
     * <p>
     * A request of the native Upgrade command is checked by the upgrade requirements of the producer's owner
     * ({@link ScrRequirementSystem#checkUpgrade}); a preview then tests the owner's minerals and gas for the next level, and an executing one
     * starts the upgrade ({@link UnitResearch#startUpgrade}) and gives the producer the Upgrade order. A refused start shows the text of the
     * failed test. A request without a native command is handled as the default does.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started (or would start, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict startUpgrade(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                               @NotNull UpgradeType upgrade) {
        if (ScrCommandType.findId(request) != ReplayCommandIds.UPGRADE) {
            return ResearchSystem.super.startUpgrade(request, producer, upgrade);
        }

        Game game = this.requireGame();
        Unit unit = Unit.of(producer);
        int upgradeId = this.toNative(upgrade);
        int requirement = game.getRequirements().checkUpgrade(unit, upgradeId, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        int level = game.getPlayerTable().requirePlayerUpgrades().getLevel(unit.getOwnerIndex(), upgradeId);

        if (request.isPreview()) {
            return this.checkResources(unit, this.getCost(upgrade, level + 1));
        }

        int instructionLimit = game.requireFrame().getInstructionLimit();

        if (!game.getUnitResearch().startUpgrade(unit, upgradeId, instructionLimit)) {
            return this.checkStartCost(unit, this.getCost(upgrade, level + 1));
        }

        game.getOrders().issueUntargeted(unit, ScrOrderIds.UPGRADE, instructionLimit);

        return ActionVerdict.ALLOWED;
    }

    /**
     * Cancels the research of a producer.
     * <p>
     * The cost is refunded in full.
     *
     * @param producer the producing unit
     * @return {@code true} if a research was cancelled, {@code false} if the producer researches nothing
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancelResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();
        int instructionLimit = game.requireFrame().getInstructionLimit();

        if (unit.getResearchType() != UnitResearch.NO_TECHNOLOGY) {
            game.getUnitResearch().cancelResearch(unit, false, instructionLimit);

            return true;
        }

        if (unit.getUpgradeType() != UnitResearch.NO_UPGRADE) {
            game.getUnitResearch().cancelUpgrade(unit, false, instructionLimit);

            return true;
        }

        return false;
    }

    /**
     * Cancels the research of a producer, a tech or an upgrade, for the request of an action
     * ({@link PlayerActions#cancelResearch}), which has checked that the request's player owns the producer. A
     * preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose research rules depend on the command
     * that carries the request overrides this method.
     * <p>
     * The default answers a preview by whether the producer researches ({@link #isResearching}) and cancels the research of an executing request
     * ({@link #cancelResearch(org.fogofwarlabs.sc4j.engine.entity.Unit)}).
     * <p>
     * A request of the native Cancel Tech or Cancel Upgrade command cancels only at a completed building: the tech for Cancel Tech, the
     * upgrade for Cancel Upgrade, with a full refund. A request without a native command is handled as the default does.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the research was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs, else why not
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict cancelResearch(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.CANCEL_TECH -> this.cancelTechnology(request, Unit.of(producer));
            case ReplayCommandIds.CANCEL_UPGRADE -> this.cancelUpgrade(request, Unit.of(producer));
            default -> ResearchSystem.super.cancelResearch(request, producer);
        };
    }


    /**
     * Cancels the tech of a producer in the form of the native Cancel Tech command
     * ({@link #cancelResearch(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}); a preview only checks.
     */
    private @NotNull ActionVerdict cancelTechnology(@NotNull ActionRequest request, @NotNull Unit unit) {
        if (!this.isCompletedBuilding(unit) || unit.getResearchType() == UnitResearch.NO_TECHNOLOGY) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (request.isPreview()) {
            return ActionVerdict.ALLOWED;
        }

        Game game = this.requireGame();

        game.getUnitResearch().cancelResearch(unit, false, game.requireFrame().getInstructionLimit());

        return ActionVerdict.ALLOWED;
    }

    /**
     * Cancels the upgrade of a producer in the form of the native Cancel Upgrade command
     * ({@link #cancelResearch(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}); a preview only checks.
     */
    private @NotNull ActionVerdict cancelUpgrade(@NotNull ActionRequest request, @NotNull Unit unit) {
        if (!this.isCompletedBuilding(unit) || unit.getUpgradeType() == UnitResearch.NO_UPGRADE) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (request.isPreview()) {
            return ActionVerdict.ALLOWED;
        }

        Game game = this.requireGame();

        game.getUnitResearch().cancelUpgrade(unit, false, game.requireFrame().getInstructionLimit());

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a unit is a completed {@code units.dat} building.
     */
    private boolean isCompletedBuilding(@NotNull Unit unit) {
        return (this.requireGame().requireGameData().getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.BUILDING) != 0 &&
               (unit.getStatus() & UnitStatusFlags.COMPLETED) != 0;
    }

    /**
     * Returns why the native start of a research refused a producer whose requirement script passed: the missing minerals or gas of a cost.
     */
    private @NotNull ActionVerdict checkStartCost(@NotNull Unit unit, @NotNull ResourceCost cost) {
        ActionVerdict verdict = this.checkResources(unit, cost);

        return verdict.isAllowed() ? ActionVerdict.UNSUPPORTED : verdict;
    }

    /**
     * Checks whether the owner of a producer holds the minerals and gas of a cost.
     *
     * @param unit the producing unit
     * @param cost the cost of minerals and gas
     * @return {@link ActionVerdict#ALLOWED}, or the verdict of the first missing resource
     */
    private @NotNull ActionVerdict checkResources(@NotNull Unit unit, @NotNull ResourceCost cost) {
        Player player = this.requireGame().getPlayerTable().getPlayer(unit.getOwnerIndex());

        if (player == null) {
            return ActionVerdict.ALLOWED;
        }

        if (player.getMinerals() < cost.getAmount(ScrResources.MINERALS)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player.getGas() < cost.getAmount(ScrResources.GAS)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return ActionVerdict.ALLOWED;
    }

    private int toNative(@NotNull ContentType type) {
        return ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R research system is not attached.");
        }

        return attached;
    }
}
