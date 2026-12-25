package org.fogofwarlabs.sc4j.scr.data.type.button;

import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.scr.content.ScrTechs;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgrades;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds what the default buttons of a set offer to make ({@link ButtonSetTable}), the offer lists of the engine command card and computer players:
 * the unit types a unit trains or morphs into in place ({@link ButtonAction#TRAIN}, {@link ButtonAction#TRAIN_HANGAR_UNIT},
 * {@link ButtonAction#UNIT_MORPH}, {@link ButtonAction#BUILDING_MORPH}), the types it places ({@link ButtonAction#TERRAN_BUILD},
 * {@link ButtonAction#ZERG_BUILD}, {@link ButtonAction#PROTOSS_BUILD}, {@link ButtonAction#BUILD_ADDON}), the techs it researches
 * ({@link ButtonAction#RESEARCH}) and the upgrades it researches the levels of ({@link ButtonAction#UPGRADE}).
 * <p>
 * The buttons of the set come first, then those of the sets its {@link ButtonAction#CHANGE_BUTTONS} buttons open (a worker's structure menus), in
 * button order; each type is listed once, and a value outside its table is left out.
 */
public final class ButtonSetOffers {
    /**
     * Creates a {@link ButtonSetOffers} instance of the offers of a set of the default table and of the sets its buttons open.
     *
     * @param set the button set from {@code 0} through {@link ButtonSetTable#SET_COUNT} minus one
     * @return the created {@link ButtonSetOffers} instance
     * @throws IndexOutOfBoundsException if the set is outside the table
     */
    public static @NotNull ButtonSetOffers of(int set) {
        ButtonSetOffers offers = new ButtonSetOffers();
        List<Integer> sets = new ArrayList<>();

        sets.add(set);

        for (int index = 0; index < sets.size(); index++) {
            for (ButtonDefinition button : ButtonSetTable.getButtons(sets.get(index))) {
                int value = button.getActionValue();

                if (button.getAction() == ButtonAction.CHANGE_BUTTONS && value < ButtonSetTable.SET_COUNT && !sets.contains(value)) {
                    sets.add(value);
                } else {
                    offers.add(button.getAction(), value);
                }
            }
        }

        return offers;
    }

    private static <T> void addOnce(@NotNull List<@NotNull T> list, @Nullable T value) {
        if (value != null && !list.contains(value)) {
            list.add(value);
        }
    }


    private final @NotNull List<@NotNull UnitType> trains;
    private final @NotNull List<@NotNull UnitType> builds;
    private final @NotNull List<@NotNull TechType> researches;
    private final @NotNull List<@NotNull UpgradeType> upgrades;

    private ButtonSetOffers() {
        this.trains     = new ArrayList<>();
        this.builds     = new ArrayList<>();
        this.researches = new ArrayList<>();
        this.upgrades   = new ArrayList<>();
    }

    /**
     * @return the unit types the set trains or morphs into in place
     */
    public @NotNull List<@NotNull UnitType> getTrains() {
        return List.copyOf(this.trains);
    }

    /**
     * @return the unit types the set places: structures and add-ons
     */
    public @NotNull List<@NotNull UnitType> getBuilds() {
        return List.copyOf(this.builds);
    }

    /**
     * @return the techs the set researches
     */
    public @NotNull List<@NotNull TechType> getResearches() {
        return List.copyOf(this.researches);
    }

    /**
     * @return the upgrades the set researches the levels of
     */
    public @NotNull List<@NotNull UpgradeType> getUpgrades() {
        return List.copyOf(this.upgrades);
    }


    private void add(@NotNull ButtonAction action, int value) {
        switch (action) {
            case TRAIN, TRAIN_HANGAR_UNIT, UNIT_MORPH, BUILDING_MORPH -> addOnce(this.trains, value < ScrUnits.COUNT ? ScrUnits.get(value) : null);
            case TERRAN_BUILD, ZERG_BUILD, PROTOSS_BUILD, BUILD_ADDON -> addOnce(this.builds, value < ScrUnits.COUNT ? ScrUnits.get(value) : null);
            case RESEARCH -> addOnce(this.researches, value < ScrTechs.COUNT ? ScrTechs.get(value) : null);
            case UPGRADE -> addOnce(this.upgrades, value < ScrUpgrades.COUNT ? ScrUpgrades.get(value) : null);
            default -> {
            }
        }
    }
}
