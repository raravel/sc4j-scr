package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.definition.CapacityKindProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the capacity kinds of the SC:R content: the supply, counted per race in half supply units (the units.dat supply values).
 */
public final class ScrCapacityKinds {
    /**
     * The supply, counted per race ({@link CapacityKindProperties#PER_FACTION}): Zerg control, Terran supplies and Protoss psi.
     */
    public static final @NotNull CapacityKind SUPPLY = new CapacityKind(ScrContentIds.of("supply"));

    /**
     * @return the definition of {@link #SUPPLY}: counted per race
     */
    public static @NotNull TypeDefinition<CapacityKind> getSupplyDefinition() {
        return new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true).build();
    }


    private ScrCapacityKinds() {
    }
}
