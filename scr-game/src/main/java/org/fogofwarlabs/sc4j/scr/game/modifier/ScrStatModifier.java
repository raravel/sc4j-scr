package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;

/**
 * Applies one SC:R upgrade effect to a stat of a game. The effect works on the native values ({@link #applyNative}): the player DWORD of the
 * owner, the units.dat entry of the unit type and the weapons.dat entry of the weapon, any of which may lie past its table (values EUD wrote),
 * where the SC:R storages read the bytes the native layout addresses. A game's effects and their route through the engine rules are its
 * {@link ScrStatModifiers}.
 */
public abstract class ScrStatModifier {
    /**
     * Creates a {@link ScrStatModifier} instance.
     */
    protected ScrStatModifier() {
        // The subclasses hold the game they read.
    }

    /**
     * Applies this modifier to a value, on the native values.
     *
     * @param player          the player DWORD of the owner, its slot index or any value EUD wrote
     * @param unitTypeIndex   the units.dat entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the weapons.dat entry of the weapon for a weapon stat, otherwise {@link TypeRegistry#NO_INDEX}
     * @param value           the value before this modifier
     * @return the value after this modifier
     */
    public abstract int applyNative(int player, int unitTypeIndex, int weaponTypeIndex, int value);
}
