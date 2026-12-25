package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the SC:R per-player properties of the unit types, upgrades and techs in the engine per-player tables
 * ({@link org.fogofwarlabs.sc4j.engine.content.table.PlayerTable}): the game-context values the engine per-player properties do not hold.
 * Every column is indexed player-major ({@code player * typeCount + typeIndex}).
 * <p>
 * The engine properties hold the upgrade levels and maximum levels, and the unit counts and completed unit counts
 * ({@link PlayerProperties#UNIT_COUNT}, {@link PlayerProperties#COMPLETED_UNIT_COUNT}); SC:R games keep no lifecycle counts
 * ({@code GameDefinition.Builder#setCountingUnits}). The availability and researched bytes keep any byte value as SC:R properties, and the
 * engine booleans ({@link PlayerProperties#UNIT_AVAILABLE}, {@link PlayerProperties#TECH_AVAILABLE}, {@link PlayerProperties#TECH_RESEARCHED})
 * hold whether each byte is nonzero; {@link PlayerTechnology} and {@link PlayerUnitAvailability} write both in one store.
 * <p>
 * Each byte of a player's upgrading or researching bit set, and of their legacy rows, is the entry {@code player * typeCount + byteIndex} of
 * its column. The death and kill columns are trigger memory of the SC:R mod. A byte column holds the unsigned byte.
 */
public final class PlayerProgressColumns {
    /**
     * The availability byte of each player and unit type ({@code PUNI}); the engine availability holds whether it is nonzero.
     */
    public static final @NotNull IntProperty UNIT_AVAILABLE = new IntProperty("scr.available", PlayerUnitAvailability.ALLOWED);
    /**
     * The death count of each player and unit type. Machine state ({@link StateScope#MACHINE}): it is trigger memory, which a trigger may write
     * from local reads.
     */
    public static final @NotNull IntProperty DEATHS = new IntProperty("scr.deaths", 0, StateScope.MACHINE);
    /**
     * The kill count of each player and unit type. Machine state ({@link StateScope#MACHINE}), like {@link #DEATHS}: a read past the kill
     * table reaches the death table.
     */
    public static final @NotNull IntProperty KILLS = new IntProperty("scr.kills", 0, StateScope.MACHINE);

    /**
     * The bytes of each player's upgrading bit set, one bit per upgrade.
     */
    public static final @NotNull IntProperty UPGRADING = new IntProperty("scr.upgrading");
    /**
     * The bytes of each player's legacy classic upgrading bit set. Machine state ({@link StateScope#MACHINE}): only EUD reads and writes it.
     */
    public static final @NotNull IntProperty LEGACY_UPGRADING = new IntProperty("scr.legacyUpgrading", 0, StateScope.MACHINE);

    /**
     * The availability byte of each player and tech; the engine availability holds whether it is nonzero.
     */
    public static final @NotNull IntProperty TECH_AVAILABLE = new IntProperty("scr.available", PlayerTechnology.AVAILABLE);
    /**
     * The researched byte of each player and tech; the engine researched state holds whether it is nonzero.
     */
    public static final @NotNull IntProperty TECH_RESEARCHED = new IntProperty("scr.researched");
    /**
     * The bytes of each player's researching bit set, one bit per tech.
     */
    public static final @NotNull IntProperty RESEARCHING = new IntProperty("scr.researching");
    /**
     * The bytes of each player's legacy classic researching bit set. Machine state ({@link StateScope#MACHINE}): only EUD reads and writes it.
     */
    public static final @NotNull IntProperty LEGACY_RESEARCHING = new IntProperty("scr.legacyResearching", 0, StateScope.MACHINE);

    /**
     * Registers the per-player properties on an open content registry, after the engine per-player properties; every column starts at the
     * property's default.
     *
     * @param content the content registry
     * @throws IllegalStateException if the registry is closed
     */
    public static void register(@NotNull ContentRegistry content) {
        content.addPlayerProperty(UnitType.KIND, UNIT_AVAILABLE);
        content.addPlayerProperty(UnitType.KIND, DEATHS);
        content.addPlayerProperty(UnitType.KIND, KILLS);

        content.addPlayerProperty(UpgradeType.KIND, UPGRADING);
        content.addPlayerProperty(UpgradeType.KIND, LEGACY_UPGRADING);

        content.addPlayerProperty(TechType.KIND, TECH_AVAILABLE);
        content.addPlayerProperty(TechType.KIND, TECH_RESEARCHED);
        content.addPlayerProperty(TechType.KIND, RESEARCHING);
        content.addPlayerProperty(TechType.KIND, LEGACY_RESEARCHING);
    }


    private PlayerProgressColumns() {
    }
}
