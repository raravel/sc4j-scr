package org.fogofwarlabs.sc4j.scr.data.type;

import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

/**
 * Holds the {@code upgrades.dat} data of every upgrade, indexed by its {@code int} id (the constants of {@link ScrUpgradeIds}).
 * <p>
 * Each accessor reads one value of a column ({@link DatColumn}) that a loader supplies. A game's columns are its own DAT memory, held by its engine
 * content: values keep the width and sign of the column, and EUD and map-setting writes to the columns are visible. An id outside a column has no
 * bound check: it reads the DAT memory around the column through the loader's {@link ColumnOverrunReader}. Reads allocate nothing.
 */
public final class ScrUpgradeTypeView {
    /**
     * Names the columns a loader supplies to {@link ScrUpgradeTypeView#ScrUpgradeTypeView(Function, String, ColumnOverrunReader)}.
     */
    public enum Column {
        /**
         * The column of {@link ScrUpgradeTypeView#getMineralCost(int)}.
         */
        MINERAL_COST,
        /**
         * The column of {@link ScrUpgradeTypeView#getMineralCostFactor(int)}.
         */
        MINERAL_COST_FACTOR,
        /**
         * The column of {@link ScrUpgradeTypeView#getGasCost(int)}.
         */
        GAS_COST,
        /**
         * The column of {@link ScrUpgradeTypeView#getGasCostFactor(int)}.
         */
        GAS_COST_FACTOR,
        /**
         * The column of {@link ScrUpgradeTypeView#getResearchTime(int)}.
         */
        RESEARCH_TIME,
        /**
         * The column of {@link ScrUpgradeTypeView#getResearchTimeFactor(int)}.
         */
        RESEARCH_TIME_FACTOR,
        /**
         * The column of {@link ScrUpgradeTypeView#getRequirementIndex(int)}.
         */
        REQUIREMENT_INDEX,
        /**
         * The column of {@link ScrUpgradeTypeView#getIcon(int)}.
         */
        ICON,
        /**
         * The column of {@link ScrUpgradeTypeView#getLabel(int)}.
         */
        LABEL,
        /**
         * The column of {@link ScrUpgradeTypeView#getRace(int)}.
         */
        RACE,
        /**
         * The column of {@link ScrUpgradeTypeView#getMaximumLevel(int)}.
         */
        MAXIMUM_LEVEL,
        /**
         * The column of {@link ScrUpgradeTypeView#getBroodWarFlag(int)}.
         */
        BROOD_WAR_FLAG
    }

    private final @NotNull DatColumn mineralCost;
    private final @NotNull DatColumn mineralCostFactor;
    private final @NotNull DatColumn gasCost;
    private final @NotNull DatColumn gasCostFactor;
    private final @NotNull DatColumn researchTime;
    private final @NotNull DatColumn researchTimeFactor;

    private final @NotNull DatColumn requirementIndex;

    private final @NotNull DatColumn icon;
    private final @NotNull DatColumn label;
    private final @NotNull DatColumn race;

    private final @NotNull DatColumn maximumLevel;
    private final @NotNull DatColumn broodWarFlag;

    private final @NotNull RequirementIndexColumn requirementIndices;

    private final @NotNull ColumnOverrunReader<Column> overrunReader;

    /**
     * Creates a {@link ScrUpgradeTypeView} instance over the columns of a loader.
     *
     * @param columns              the column of each {@link Column}, shared and not copied
     * @param requirementIndexName the loader's name of the column, shown in requirement diagnostics
     * @param overrunReader        the reader of an element outside a column
     */
    public ScrUpgradeTypeView(@NotNull Function<Column, @NotNull DatColumn> columns,
                              @NotNull String requirementIndexName,
                              @NotNull ColumnOverrunReader<Column> overrunReader) {
        this.mineralCost        = columns.apply(Column.MINERAL_COST);
        this.mineralCostFactor  = columns.apply(Column.MINERAL_COST_FACTOR);
        this.gasCost            = columns.apply(Column.GAS_COST);
        this.gasCostFactor      = columns.apply(Column.GAS_COST_FACTOR);
        this.researchTime       = columns.apply(Column.RESEARCH_TIME);
        this.researchTimeFactor = columns.apply(Column.RESEARCH_TIME_FACTOR);

        this.requirementIndex = columns.apply(Column.REQUIREMENT_INDEX);

        this.icon  = columns.apply(Column.ICON);
        this.label = columns.apply(Column.LABEL);
        this.race  = columns.apply(Column.RACE);

        this.maximumLevel = columns.apply(Column.MAXIMUM_LEVEL);
        this.broodWarFlag = columns.apply(Column.BROOD_WAR_FLAG);

        this.requirementIndices = new RequirementIndexColumn(requirementIndexName, this.requirementIndex);

        this.overrunReader = overrunReader;
    }

    /**
     * @return the number of entries
     */
    public int getCount() {
        return this.mineralCost.getLength();
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the mineral cost of the first level
     */
    public int getMineralCost(int upgradeId) {
        DatColumn values = this.mineralCost;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.MINERAL_COST, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the mineral cost added per level
     */
    public int getMineralCostFactor(int upgradeId) {
        DatColumn values = this.mineralCostFactor;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.MINERAL_COST_FACTOR, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the vespene gas cost of the first level
     */
    public int getGasCost(int upgradeId) {
        DatColumn values = this.gasCost;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.GAS_COST, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the vespene gas cost added per level
     */
    public int getGasCostFactor(int upgradeId) {
        DatColumn values = this.gasCostFactor;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.GAS_COST_FACTOR, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the research time of the first level in frames
     */
    public int getResearchTime(int upgradeId) {
        DatColumn values = this.researchTime;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.RESEARCH_TIME, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the research time added per level in frames
     */
    public int getResearchTimeFactor(int upgradeId) {
        DatColumn values = this.researchTimeFactor;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.RESEARCH_TIME_FACTOR, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the position of the upgrade in the upgrade requirement script, {@code 0xFFFF} until built
     */
    public int getRequirementIndex(int upgradeId) {
        DatColumn values = this.requirementIndex;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.REQUIREMENT_INDEX, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the icon frame
     */
    public int getIcon(int upgradeId) {
        DatColumn values = this.icon;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.ICON, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the stat_txt.tbl string of the upgrade name
     */
    public int getLabel(int upgradeId) {
        DatColumn values = this.label;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.LABEL, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the race
     */
    public int getRace(int upgradeId) {
        DatColumn values = this.race;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.RACE, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return the maximum level
     */
    public int getMaximumLevel(int upgradeId) {
        DatColumn values = this.maximumLevel;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.MAXIMUM_LEVEL, upgradeId);
    }

    /**
     * @param upgradeId the upgrades.dat entry
     * @return non-zero if the upgrade belongs to Brood War
     */
    public int getBroodWarFlag(int upgradeId) {
        DatColumn values = this.broodWarFlag;

        return upgradeId >= 0 && upgradeId < values.getLength()
               ? values.get(upgradeId)
               : this.overrunReader.read(Column.BROOD_WAR_FLAG, upgradeId);
    }

    /**
     * @return the writable {@link #getRequirementIndex(int)} column, which the requirement tests build at run time
     */
    public @NotNull RequirementIndexColumn getRequirementIndices() {
        return this.requirementIndices;
    }
}
