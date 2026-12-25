package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.scr.content.ScrCapacityKinds;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.production.SupplyCheck;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRacesUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R economy as the engine {@link EconomySystem}: a view over the native stores, which stay where EUD and saved games address them.
 * The amounts are the minerals ({@link ScrResources#MINERALS}) and gas ({@link ScrResources#GAS}) of the SC:R {@link Player} of the slot; the
 * only capacity kind is the supply ({@link ScrCapacityKinds#SUPPLY}, per faction): the supply of a faction is the half-supply counter
 * {@code race * 12 + player} of the {@link UnitAccounting}, by the native race of the faction. Any other capacity kind has no capacity.
 * <p>
 * The view holds no value of its own and is no state hash contributor: the SC:R game mixes the stores. A cost is all or nothing: both amounts are
 * tested before either is taken. The SC:R production keeps its own cost tests ({@code CostTests}), which store the tested costs per player.
 */
public final class ScrEconomySystem implements EconomySystem {
    private @Nullable Game game;

    /**
     * Creates a {@link ScrEconomySystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrEconomySystem() {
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
     * Returns the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     * @throws IllegalArgumentException if the kind is no SC:R resource kind
     * @throws IllegalStateException    if the system is not attached or the slot has no SC:R player
     */
    @Override
    public int getAmount(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull ResourceKind resourceKind) {
        Player slot = this.requirePlayer(player);

        if (resourceKind == ScrResources.MINERALS) {
            return slot.getMinerals();
        }

        if (resourceKind == ScrResources.GAS) {
            return slot.getGas();
        }

        throw Exceptions.newIllegalArgumentException("Not an SC:R resource kind: {0}", resourceKind);
    }

    /**
     * Sets the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @param amount       the amount
     * @throws IllegalArgumentException if the kind is no SC:R resource kind
     * @throws IllegalStateException    if the system is not attached or the slot has no SC:R player
     */
    @Override
    public void setAmount(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull ResourceKind resourceKind, int amount) {
        Player slot = this.requirePlayer(player);

        if (resourceKind == ScrResources.MINERALS) {
            slot.setMinerals(amount);
        } else if (resourceKind == ScrResources.GAS) {
            slot.setGas(amount);
        } else {
            throw Exceptions.newIllegalArgumentException("Not an SC:R resource kind: {0}", resourceKind);
        }
    }

    /**
     * Checks whether a player holds every amount of a cost.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the player can pay the cost, {@code false} otherwise
     * @throws IllegalArgumentException if the cost names a kind that is no SC:R resource kind
     * @throws IllegalStateException    if the system is not attached or the slot has no SC:R player
     */
    @Override
    public boolean canAfford(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull ResourceCost cost) {
        for (int entry = 0; entry < cost.getCount(); entry++) {
            if (this.getAmount(player, cost.getKind(entry)) < cost.getAmount(entry)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Takes a cost from a player if the player can pay all of it.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the cost was taken, {@code false} if nothing changed
     * @throws IllegalArgumentException if the cost names a kind that is no SC:R resource kind
     * @throws IllegalStateException    if the system is not attached or the slot has no SC:R player
     */
    @Override
    public boolean spend(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull ResourceCost cost) {
        if (!this.canAfford(player, cost)) {
            return false;
        }

        for (int entry = 0; entry < cost.getCount(); entry++) {
            ResourceKind kind = cost.getKind(entry);

            this.setAmount(player, kind, this.getAmount(player, kind) - cost.getAmount(entry));
        }

        return true;
    }

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     *
     * @param player the player
     * @param cost   the cost
     * @throws IllegalArgumentException if the cost names a kind that is no SC:R resource kind
     * @throws IllegalStateException    if the system is not attached or the slot has no SC:R player
     */
    @Override
    public void refund(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull ResourceCost cost) {
        for (int entry = 0; entry < cost.getCount(); entry++) {
            ResourceKind kind = cost.getKind(entry);

            this.setAmount(player, kind, this.getAmount(player, kind) + cost.getAmount(entry));
        }
    }

    /**
     * Returns the capacity of a kind the units of a player provide.
     * <p>
     * Counts only the supply, in the half-supply counter of the faction's race.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the provided capacity, {@code 0} for a kind that counts per faction without a faction
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public int getCapacityProvided(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        if (kind != ScrCapacityKinds.SUPPLY || faction == null) {
            return 0;
        }

        return this.requireGame().getPlayerTable().requireUnitAccounting().getSupplyProvided(this.getCounterIndex(player, faction));
    }

    /**
     * Returns the capacity of a kind the units of a player use.
     * <p>
     * Counts only the supply, in the half-supply counter of the faction's race.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the used capacity, {@code 0} for a kind that counts per faction without a faction
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public int getCapacityUsed(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        if (kind != ScrCapacityKinds.SUPPLY || faction == null) {
            return 0;
        }

        return this.requireGame().getPlayerTable().requireUnitAccounting().getSupplyUsed(this.getCounterIndex(player, faction));
    }

    /**
     * Changes the capacity of a kind the units of a player provide.
     * <p>
     * Changes only the supply, in the half-supply counter of the faction's race.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a provider is lost
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public void addCapacityProvided(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player,
                                    @NotNull CapacityKind kind, @Nullable Faction faction,
                                    int change) {
        if (kind == ScrCapacityKinds.SUPPLY && faction != null) {
            this.requireGame().getPlayerTable().requireUnitAccounting().addSupplyProvided(this.getCounterIndex(player, faction), change);
        }
    }

    /**
     * Changes the capacity of a kind the units of a player use.
     * <p>
     * Changes only the supply, in the half-supply counter of the faction's race.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a unit is lost
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public void addCapacityUsed(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player,
                                @NotNull CapacityKind kind, @Nullable Faction faction,
                                int change) {
        if (kind == ScrCapacityKinds.SUPPLY && faction != null) {
            this.requireGame().getPlayerTable().requireUnitAccounting().addSupplyUsed(this.getCounterIndex(player, faction), change);
        }
    }

    /**
     * Changes the capacity of every kind a number of units of a type provide to a player ({@code UnitProperties.CAPACITY_PROVIDED}), in the
     * capacity of the type's faction for a kind that counts per faction.
     * <p>
     * Changes only the supply, in the counter of the type's supply race. A type without a supply race changes nothing.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public void addCapacityProvided(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull UnitType type, int count) {
        Game game = this.requireGame();
        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        int unitType = this.toUnitType(type);
        int race = UnitRacesUtils.getSupplyRace(units, unitType);

        if (race != UnitRacesUtils.NEUTRAL) {
            game.getPlayerTable().requireUnitAccounting().addSupplyProvided(race * PlayerTable.PLAYER_SLOTS + player.getIndex(),
                                                                            units.getSupplyProvided(unitType) * count);
        }
    }

    /**
     * Changes the capacity of every kind a number of units of a type use for a player ({@code UnitProperties.CAPACITY_USED}), in the capacity
     * of the type's faction for a kind that counts per faction.
     * <p>
     * Changes only the supply, in the counter of the type's supply race. A type without a supply race changes nothing.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if the unit accounting does not exist yet
     */
    @Override
    public void addCapacityUsed(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull UnitType type, int count) {
        Game game = this.requireGame();
        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        int unitType = this.toUnitType(type);
        int race = UnitRacesUtils.getSupplyRace(units, unitType);

        if (race != UnitRacesUtils.NEUTRAL) {
            game.getPlayerTable().requireUnitAccounting().addSupplyUsed(race * PlayerTable.PLAYER_SLOTS + player.getIndex(),
                                                                        units.getSupplyRequired(unitType) * count);
        }
    }

    /**
     * Checks whether a player has the free capacity of every kind one more unit of a type uses.
     *
     * @param player the player
     * @param type   the unit type
     * @return {@code true} if one more unit stays within the provided capacity of every kind, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean hasCapacityFor(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull UnitType type) {
        return this.requireGame().getSupplyCheck().check(this.toUnitType(type), player.getIndex()) == SupplyCheck.PASSED;
    }

    private int getCounterIndex(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull Faction faction) {
        return ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), faction) * PlayerTable.PLAYER_SLOTS +
               player.getIndex();
    }

    /**
     * Returns the SC:R unit type ID of a unit type: its content index for a native type, the added type ID for an added one.
     *
     * @param type the unit type
     * @return the SC:R unit type ID
     */
    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdUtils.toUnitTypeId(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R economy system is not attached.");
        }

        return attached;
    }

    private @NotNull Player requirePlayer(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player) {
        Player slot = this.requireGame().getPlayerTable().getPlayer(player.getIndex());

        if (slot == null) {
            throw Exceptions.newIllegalStateException("The SC:R player slot {0} is empty.", player.getIndex());
        }

        return slot;
    }
}
