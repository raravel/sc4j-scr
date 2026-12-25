package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds the unit tags of the units.dat special ability flags: one tag per flag bit. The building, worker, resource depot, resource container
 * and detector bits are the engine tags ({@link UnitTag#STRUCTURE}, {@link UnitTag#WORKER}, {@link UnitTag#RESOURCE_DEPOT},
 * {@link UnitTag#RESOURCE_CONTAINER}, {@link UnitTag#DETECTOR}); every other bit is an SC:R tag, registered after the engine tags in bit order
 * ({@link #getTypes()}).
 */
public final class ScrUnitTags {
    /**
     * The number of special ability flag bits, one tag each.
     */
    public static final int FLAG_COUNT = Integer.SIZE;

    private static final @NotNull UnitTag @NotNull [] FLAG_TAGS = new UnitTag[FLAG_COUNT];
    private static final @NotNull List<@NotNull UnitTag> SCR_TAGS = new ArrayList<>();

    /**
     * The add-on flag ({@code 0x2}).
     */
    public static final @NotNull UnitTag ADDON = create(1, "addon");
    /**
     * The flyer flag ({@code 0x4}).
     */
    public static final @NotNull UnitTag FLYER = create(2, "flyer");
    /**
     * The subunit flag ({@code 0x10}).
     */
    public static final @NotNull UnitTag SUBUNIT = create(4, "subunit");
    /**
     * The flying building flag ({@code 0x20}).
     */
    public static final @NotNull UnitTag FLYING_BUILDING = create(5, "flying building");
    /**
     * The hero flag ({@code 0x40}).
     */
    public static final @NotNull UnitTag HERO = create(6, "hero");
    /**
     * The hit point regeneration flag ({@code 0x80}).
     */
    public static final @NotNull UnitTag REGENERATES_HIT_POINTS = create(7, "regenerates hit points");
    /**
     * The flag {@code 0x100}.
     */
    public static final @NotNull UnitTag FLAG_100 = create(8, "flag 100");
    /**
     * The cloakable flag ({@code 0x200}).
     */
    public static final @NotNull UnitTag CLOAKABLE = create(9, "cloakable");
    /**
     * The two units in one egg flag ({@code 0x400}).
     */
    public static final @NotNull UnitTag TWO_UNITS_IN_ONE_EGG = create(10, "two units in one egg");
    /**
     * The power-up flag ({@code 0x800}).
     */
    public static final @NotNull UnitTag POWERUP = create(11, "powerup");
    /**
     * The robotic flag ({@code 0x4000}).
     */
    public static final @NotNull UnitTag ROBOTIC = create(14, "robotic");
    /**
     * The organic flag ({@code 0x10000}).
     */
    public static final @NotNull UnitTag ORGANIC = create(16, "organic");
    /**
     * The requires creep flag ({@code 0x20000}).
     */
    public static final @NotNull UnitTag REQUIRES_CREEP = create(17, "requires creep");
    /**
     * The flag {@code 0x40000}.
     */
    public static final @NotNull UnitTag FLAG_40000 = create(18, "flag 40000");
    /**
     * The requires psionic matrix flag ({@code 0x80000}).
     */
    public static final @NotNull UnitTag REQUIRES_PSIONIC_MATRIX = create(19, "requires psionic matrix");
    /**
     * The burrowable flag ({@code 0x100000}).
     */
    public static final @NotNull UnitTag BURROWABLE = create(20, "burrowable");
    /**
     * The spellcaster flag ({@code 0x200000}).
     */
    public static final @NotNull UnitTag SPELLCASTER = create(21, "spellcaster");
    /**
     * The permanent cloak flag ({@code 0x400000}).
     */
    public static final @NotNull UnitTag PERMANENT_CLOAK = create(22, "permanent cloak");
    /**
     * The flag {@code 0x800000}.
     */
    public static final @NotNull UnitTag FLAG_800000 = create(23, "flag 800000");
    /**
     * The ignore supply check flag ({@code 0x1000000}).
     */
    public static final @NotNull UnitTag IGNORE_SUPPLY_CHECK = create(24, "ignore supply check");
    /**
     * The medium overlays flag ({@code 0x2000000}).
     */
    public static final @NotNull UnitTag MEDIUM_OVERLAYS = create(25, "medium overlays");
    /**
     * The large overlays flag ({@code 0x4000000}).
     */
    public static final @NotNull UnitTag LARGE_OVERLAYS = create(26, "large overlays");
    /**
     * The can move flag ({@code 0x8000000}).
     */
    public static final @NotNull UnitTag CAN_MOVE = create(27, "can move");
    /**
     * The can turn flag ({@code 0x10000000}).
     */
    public static final @NotNull UnitTag CAN_TURN = create(28, "can turn");
    /**
     * The invincible flag ({@code 0x20000000}).
     */
    public static final @NotNull UnitTag INVINCIBLE = create(29, "invincible");
    /**
     * The mechanical flag ({@code 0x40000000}).
     */
    public static final @NotNull UnitTag MECHANICAL = create(30, "mechanical");
    /**
     * The flag {@code 0x80000000}.
     */
    public static final @NotNull UnitTag FLAG_80000000 = create(31, "flag 80000000");

    private static final @NotNull List<@NotNull UnitTag> TYPE_LIST;

    static {
        FLAG_TAGS[0]  = UnitTag.STRUCTURE;
        FLAG_TAGS[3]  = UnitTag.WORKER;
        FLAG_TAGS[12] = UnitTag.RESOURCE_DEPOT;
        FLAG_TAGS[13] = UnitTag.RESOURCE_CONTAINER;
        FLAG_TAGS[15] = UnitTag.DETECTOR;

        TYPE_LIST = List.copyOf(SCR_TAGS);
    }

    /**
     * Returns the tag of a special ability flag bit.
     *
     * @param bit the bit number, from {@code 0} to {@code FLAG_COUNT - 1}
     * @return the engine or SC:R tag of the bit
     */
    public static @NotNull UnitTag getTag(int bit) {
        return FLAG_TAGS[bit];
    }

    /**
     * Returns the tags of a special ability flag word: the tag of every set bit.
     *
     * @param flags the special ability flags
     * @return the tags in bit order
     */
    public static @NotNull Set<@NotNull UnitTag> getTags(int flags) {
        Set<UnitTag> tags = new LinkedHashSet<>();

        for (int bit = 0; bit < FLAG_COUNT; bit++) {
            if ((flags & 1 << bit) != 0) {
                tags.add(FLAG_TAGS[bit]);
            }
        }

        return tags;
    }

    /**
     * @return every SC:R tag in bit order, as the mod registers them after the engine tags
     */
    public static @NotNull List<@NotNull UnitTag> getTypes() {
        return TYPE_LIST;
    }

    private static @NotNull UnitTag create(int bit, @NotNull String identityName) {
        UnitTag tag = new UnitTag(ScrContentIds.of(identityName));

        FLAG_TAGS[bit] = tag;

        SCR_TAGS.add(tag);

        return tag;
    }


    private ScrUnitTags() {
    }
}
