package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.FootprintProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.type.DatColumn;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/**
 * Creates the DAT tables of a game over its engine content: tables with the fields and native memory layout of the installed DAT tables
 * whose columns read and write the engine and SC:R property columns of the content ({@link ScrDatKind}).
 * <p>
 * A column keeps the native value of its field. The human idle order converts {@link TypeRegistry#NO_INDEX} to and from the native "none"
 * entry ({@link ScrNativeIds}); every other reference passes its value through. A cost, capacity or collision field reads and writes one value
 * of the rows of its engine property.
 * <p>
 * A field that an engine value derives from keeps its native value in its SC:R property and writes the derived value on every write
 * ({@link ScrDerivedValueUtils}): the special ability flags write the unit tags and the movement layer, the group flags the unit faction, the
 * placement size the footprint, the race byte the upgrade and tech faction, the order flags the interruptible and queueable values, the ground
 * and air weapons the weapon mounts, the target flags the weapon targets, the splash radii the splash profile, and the upgrade base values and
 * factors the level costs and times. The weapon mounts, targets, splash profiles and upgrade level costs and times are per-game values: a
 * write of one game leaves the other games' values unchanged. The DAT table narrows every write to the field's width and sign.
 */
public final class ScrDatBindingUtils {
    /**
     * Writes the engine value derived from a native value.
     */
    @FunctionalInterface
    private interface DerivedWriter {
        /**
         * Writes the derived value of one type.
         *
         * @param type  the type index
         * @param value the native value
         */
        void write(int type, int value);
    }

    /**
     * Holds a native field in its SC:R property and updates the engine value derived from it on every write.
     */
    private static final class DerivedColumn extends DatColumn {
        private final @NotNull IntColumn nativeValues;
        private final int firstType;
        private final @NotNull DerivedWriter writer;

        /**
         * Creates a {@link DerivedColumn} instance.
         *
         * @param nativeValues the column of the SC:R property, indexed by the type index
         * @param firstType    the type of element {@code 0}
         * @param length       the number of elements of the field
         * @param writer       writes the derived value of a type
         */
        private DerivedColumn(@NotNull IntColumn nativeValues, int firstType, int length, @NotNull DerivedWriter writer) {
            super(length);

            this.nativeValues = nativeValues;
            this.firstType    = firstType;
            this.writer       = writer;
        }

        /**
         * Reads the value of an element.
         *
         * @param element the element, from {@code 0} to {@code getLength() - 1}
         * @return the value
         */
        @Override
        public int get(int element) {
            return this.nativeValues.get(element + this.firstType);
        }

        /**
         * Writes the value of an element.
         *
         * @param element the element, from {@code 0} to {@code getLength() - 1}
         * @param value   the value, already narrowed to the field's width and sign
         */
        @Override
        public void set(int element, int value) {
            this.nativeValues.set(element + this.firstType, value);

            this.writer.write(element + this.firstType, value);
        }
    }

    /**
     * Creates the DAT table of one kind over a content.
     *
     * @param kind    the DAT table kind
     * @param content the engine content of the game
     * @param layout  a DAT table of the kind, whose fields and native memory layout the created table has
     * @return the created {@link DatTable} instance; its values are the content's
     */
    public static @NotNull DatTable bind(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull DatTable layout) {
        return layout.createOver(field -> createColumn(kind, content, field, layout.getCount(field)));
    }

    /**
     * Creates the trait columns of a game's unit type view over the SC:R trait properties of the content's unit type table.
     *
     * @param content the engine content of the game
     * @return the column of each trait, {@link ScrUnitTraits#TYPE_COUNT} elements from type {@code 0}
     */
    public static @NotNull Function<ScrUnitTypeView.TraitColumn, @NotNull DatColumn> bindTraitColumns(@NotNull GameContent content) {
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);

        return column -> new ScrPropertyColumn(units.getColumn(ScrUnitTraits.getProperty(column)), 0, ScrUnitTraits.TYPE_COUNT);
    }

    /**
     * Creates the columns of the added entries of a kind over a content: element {@code e} of each field is the added entry {@code e},
     * registered right after the native entries.
     *
     * @param kind    the DAT table kind
     * @param content the engine content of the game
     * @return the column of each field over the added entries
     */
    public static @NotNull Function<String, @NotNull DatColumn> bindAddedColumns(@NotNull ScrDatKind kind, @NotNull GameContent content) {
        int count = content.getTable(kind.getContentKind()).getTypeCount() - kind.getTypeCount();

        return field -> new ScrOffsetColumn(createColumn(kind, content, field, count), kind.getTypeCount() - kind.getFirstType(field), count);
    }

    /**
     * Creates the trait columns of the added unit types over a content: element {@code e} is the added unit type {@code e}.
     *
     * @param content the engine content of the game
     * @return the column of each trait over the added unit types
     */
    public static @NotNull Function<ScrUnitTypeView.TraitColumn, @NotNull DatColumn> bindAddedTraitColumns(@NotNull GameContent content) {
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        int count = units.getTypeCount() - ScrUnits.COUNT;

        return column -> new ScrPropertyColumn(units.getColumn(ScrUnitTraits.getProperty(column)), ScrUnits.COUNT, count);
    }

    private static @NotNull DatColumn createColumn(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull String field, int length) {
        return switch (kind) {
            case UNITS -> createUnitColumn(content, field, length);
            case WEAPONS -> createWeaponColumn(content, field, length);
            case FLINGY -> createFlingyColumn(content, field, length);
            case IMAGES -> createImageColumn(content, field, length);
            case UPGRADES -> createUpgradeColumn(content, field, length);
            case TECHDATA -> createTechColumn(content, field, length);
            case ORDERS -> createOrderColumn(content, field, length);
            case SPRITES, SOUNDS -> createPropertyColumn(kind, content, field, length);
        };
    }

    /**
     * Creates the column of a field held by its SC:R property.
     *
     * @param kind    the DAT table kind
     * @param content the engine content of the game
     * @param field   the field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createPropertyColumn(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull String field, int length) {
        return new ScrPropertyColumn(getNativeColumn(kind, content, field), kind.getFirstType(field), length);
    }

    /**
     * Creates the column of a native field held by its SC:R property whose writes also write a derived engine value.
     *
     * @param kind    the DAT table kind
     * @param content the engine content of the game
     * @param field   the field
     * @param length  the number of elements of the field
     * @param writer  writes the derived value of a type
     * @return the created column
     */
    private static @NotNull DatColumn createDerivedColumn(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull String field, int length,
                                                          @NotNull DerivedWriter writer) {
        return new DerivedColumn(getNativeColumn(kind, content, field), kind.getFirstType(field), length, writer);
    }

    private static @NotNull IntColumn getNativeColumn(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull String field) {
        TypeProperty<?> property = kind.getProperty(field);

        return (IntColumn) content.getTable(kind.getContentKind()).getColumn(property);
    }

    /**
     * Creates the column of a field held by one value of the rows of an engine property with several values per row.
     *
     * @param property the property
     * @param column   the property column
     * @param content  the engine content of the game
     * @param position the value of each row that the field holds
     * @param length   the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createRowColumn(@NotNull TypeProperty<?> property, @NotNull IntColumn column, @NotNull GameContent content,
                                                      int position, int length) {
        return new ScrPropertyColumn(column, property.getWidth(content.getDefinition()), position, 0, length);
    }

    private static @NotNull DatColumn createUnitColumn(@NotNull GameContent content, @NotNull String field, int length) {
        ContentDefinition definition = content.getDefinition();
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);

        return switch (field) {
            case UnitsDat.FLINGY_TYPE -> new ScrPropertyColumn(units.getColumn(UnitProperties.MOTION_PROFILE), 0, length);
            case UnitsDat.HIT_POINTS -> new ScrPropertyColumn(units.getColumn(UnitProperties.HIT_POINTS), 0, length);
            case UnitsDat.TARGET_ACQUISITION_RANGE -> new ScrPropertyColumn(units.getColumn(UnitProperties.TARGET_ACQUISITION_RANGE), 0, length);
            case UnitsDat.SIGHT_RANGE -> new ScrPropertyColumn(units.getColumn(UnitProperties.SIGHT_RANGE), 0, length);
            case UnitsDat.ARMOR -> new ScrPropertyColumn(units.getColumn(UnitProperties.ARMOR), 0, length);
            case UnitsDat.BUILD_TIME -> new ScrPropertyColumn(units.getColumn(UnitProperties.BUILD_TIME), 0, length);
            case UnitsDat.HUMAN_IDLE_ORDER -> {
                IntColumn idleOrders = units.getColumn(UnitProperties.IDLE_ORDER);

                yield new DatColumn(length) {
                    @Override
                    public int get(int element) {
                        return ScrNativeIds.toNativeOrder(idleOrders.get(element));
                    }

                    @Override
                    public void set(int element, int value) {
                        idleOrders.set(element, ScrNativeIds.fromNativeOrder(value));
                    }
                };
            }
            case UnitsDat.DIMENSION_LEFT -> createCollisionColumn(content, CollisionShapeProperty.LEFT_OFFSET, length);
            case UnitsDat.DIMENSION_UP -> createCollisionColumn(content, CollisionShapeProperty.UP_OFFSET, length);
            case UnitsDat.DIMENSION_RIGHT -> createCollisionColumn(content, CollisionShapeProperty.RIGHT_OFFSET, length);
            case UnitsDat.DIMENSION_DOWN -> createCollisionColumn(content, CollisionShapeProperty.DOWN_OFFSET, length);
            case UnitsDat.MINERAL_COST -> createRowColumn(UnitProperties.COST, units.getColumn(UnitProperties.COST), content,
                                                          definition.requireIndex(ScrResources.MINERALS), length);
            case UnitsDat.GAS_COST -> createRowColumn(UnitProperties.COST, units.getColumn(UnitProperties.COST), content,
                                                      definition.requireIndex(ScrResources.GAS), length);
            case UnitsDat.SUPPLY_PROVIDED -> createRowColumn(UnitProperties.CAPACITY_PROVIDED, units.getColumn(UnitProperties.CAPACITY_PROVIDED),
                                                             content, definition.requireIndex(ScrCapacityKinds.SUPPLY), length);
            case UnitsDat.SUPPLY_REQUIRED -> createRowColumn(UnitProperties.CAPACITY_USED, units.getColumn(UnitProperties.CAPACITY_USED), content,
                                                             definition.requireIndex(ScrCapacityKinds.SUPPLY), length);
            case UnitsDat.FLAGS -> createFlagsColumn(content, field, length);
            case UnitsDat.GROUP_FLAGS -> {
                IntColumn factions = units.getColumn(UnitProperties.FACTION);

                yield createDerivedColumn(ScrDatKind.UNITS, content, field, length,
                                          (type, value) -> factions.set(type, getRaceIndex(definition, ScrDerivedValueUtils.getUnitRace(value))));
            }
            case UnitsDat.PLACEMENT_WIDTH -> createFootprintColumn(content, field, FootprintProperty.WIDTH_OFFSET, length);
            case UnitsDat.PLACEMENT_HEIGHT -> createFootprintColumn(content, field, FootprintProperty.HEIGHT_OFFSET, length);
            case UnitsDat.GROUND_WEAPON, UnitsDat.AIR_WEAPON -> createMountColumn(content, field, length);
            default -> createPropertyColumn(ScrDatKind.UNITS, content, field, length);
        };
    }

    /**
     * Creates the column of a unit dimension field: one value of the collision shape of each unit type.
     *
     * @param content  the engine content of the game
     * @param position the value of the collision shape that the field holds
     * @param length   the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createCollisionColumn(@NotNull GameContent content, int position, int length) {
        IntColumn collisions = content.getTable(UnitType.KIND).getColumn(UnitProperties.COLLISION);

        return new ScrPropertyColumn(collisions, CollisionShapeProperty.VALUE_COUNT, position, 0, length);
    }

    /**
     * Creates the column of the special ability flags: the native flags in their SC:R property, the unit tags and the movement layer derived
     * from them.
     *
     * @param content the engine content of the game
     * @param field   the flags field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createFlagsColumn(@NotNull GameContent content, @NotNull String field, int length) {
        ContentDefinition definition = content.getDefinition();
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        IntColumn tags = units.getColumn(UnitProperties.TAGS);
        IntColumn layers = units.getColumn(UnitProperties.MOVEMENT_LAYER);
        int[] tagIndices = getTagIndices(definition);
        int wordCount = TypeSetProperty.getWordCount(definition.getTypes(UnitTag.KIND).getCount());
        int ground = definition.requireIndex(MovementLayer.GROUND);
        int air = definition.requireIndex(MovementLayer.AIR);

        return createDerivedColumn(ScrDatKind.UNITS, content, field, length, (type, value) -> {
            int[] words = ScrDerivedValueUtils.getTagWords(value, tagIndices, wordCount);

            for (int word = 0; word < wordCount; word++) {
                tags.set(type * wordCount + word, words[word]);
            }

            layers.set(type, ScrDerivedValueUtils.isFlyer(value) ? air : ground);
        });
    }

    /**
     * Creates the column of a placement size field: the native size in pixels in its SC:R property, the footprint in cells derived from it.
     *
     * @param content  the engine content of the game
     * @param field    the placement width or height field
     * @param position the value of the footprint that the field derives
     * @param length   the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createFootprintColumn(@NotNull GameContent content, @NotNull String field, int position, int length) {
        IntColumn footprints = content.getTable(UnitType.KIND).getColumn(UnitProperties.FOOTPRINT);

        return createDerivedColumn(ScrDatKind.UNITS, content, field, length, (type, value) -> {
            footprints.set(type * FootprintProperty.VALUE_COUNT + position, ScrDerivedValueUtils.getPlacementCells(value));
        });
    }

    /**
     * Creates the column of a ground or air weapon field: the native weapon in its SC:R property, the weapon mounts of the unit type derived
     * from both weapons. A weapon value that names no weapon of the content adds no mount.
     *
     * @param content the engine content of the game
     * @param field   the ground or air weapon field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createMountColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeRegistry<UnitType> unitTypes = content.getDefinition().getTypes(UnitType.KIND);
        TypeRegistry<WeaponType> weaponTypes = content.getDefinition().getTypes(WeaponType.KIND);
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        IntColumn groundWeapons = getNativeColumn(ScrDatKind.UNITS, content, UnitsDat.GROUND_WEAPON);
        IntColumn airWeapons = getNativeColumn(ScrDatKind.UNITS, content, UnitsDat.AIR_WEAPON);

        return createDerivedColumn(ScrDatKind.UNITS, content, field, length, (type, value) -> {
            WeaponType groundWeapon = findWeapon(weaponTypes, groundWeapons.get(type));
            WeaponType airWeapon = findWeapon(weaponTypes, airWeapons.get(type));

            units.set(UnitProperties.WEAPONS, unitTypes.get(type), ScrDerivedValueUtils.getWeaponMounts(groundWeapon, airWeapon));
        });
    }

    /**
     * Returns the weapon a {@code units.dat} weapon value names ({@link ScrDerivedValueUtils#getWeaponIndex(int)}).
     *
     * @param weaponTypes the weapon types of the content
     * @param value       the weapon value
     * @return the weapon, or {@code null} for none or a value that names no weapon of the content
     */
    private static @Nullable WeaponType findWeapon(@NotNull TypeRegistry<WeaponType> weaponTypes, int value) {
        int index = ScrDerivedValueUtils.getWeaponIndex(value);

        return index >= 0 && index < weaponTypes.getCount() ? weaponTypes.get(index) : null;
    }

    private static @NotNull DatColumn createWeaponColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeTable<WeaponType> weapons = content.getTable(WeaponType.KIND);

        return switch (field) {
            case WeaponsDat.FLINGY_TYPE -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.PROJECTILE), 0, length);
            case WeaponsDat.MINIMUM_RANGE -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.MINIMUM_RANGE), 0, length);
            case WeaponsDat.MAXIMUM_RANGE -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.MAXIMUM_RANGE), 0, length);
            case WeaponsDat.DAMAGE_TYPE -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.DAMAGE_KIND), 0, length);
            case WeaponsDat.DAMAGE_AMOUNT -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.DAMAGE), 0, length);
            case WeaponsDat.COOLDOWN -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.COOLDOWN), 0, length);
            case WeaponsDat.DAMAGE_FACTOR -> new ScrPropertyColumn(weapons.getColumn(WeaponProperties.DAMAGE_FACTOR), 0, length);
            case WeaponsDat.TARGET_FLAGS -> createTargetColumn(content, field, length);
            case WeaponsDat.INNER_SPLASH_RADIUS,
                 WeaponsDat.MEDIUM_SPLASH_RADIUS,
                 WeaponsDat.OUTER_SPLASH_RADIUS -> createSplashColumn(content, field, length);
            default -> createPropertyColumn(ScrDatKind.WEAPONS, content, field, length);
        };
    }

    /**
     * Creates the column of the target flags: the native flags in their SC:R property, the target filter of the weapon derived from them.
     *
     * @param content the engine content of the game
     * @param field   the target flags field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createTargetColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeRegistry<WeaponType> weaponTypes = content.getDefinition().getTypes(WeaponType.KIND);
        TypeTable<WeaponType> weapons = content.getTable(WeaponType.KIND);

        return createDerivedColumn(ScrDatKind.WEAPONS, content, field, length, (type, value) -> {
            weapons.set(WeaponProperties.TARGETS, weaponTypes.get(type), ScrDerivedValueUtils.getWeaponTargets(value));
        });
    }

    /**
     * Creates the column of a splash radius field: the native radius in its SC:R property, the splash profile of the weapon derived from the
     * three radii.
     *
     * @param content the engine content of the game
     * @param field   the inner, medium or outer splash radius field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createSplashColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeRegistry<WeaponType> weaponTypes = content.getDefinition().getTypes(WeaponType.KIND);
        TypeTable<WeaponType> weapons = content.getTable(WeaponType.KIND);
        IntColumn innerRadii = getNativeColumn(ScrDatKind.WEAPONS, content, WeaponsDat.INNER_SPLASH_RADIUS);
        IntColumn mediumRadii = getNativeColumn(ScrDatKind.WEAPONS, content, WeaponsDat.MEDIUM_SPLASH_RADIUS);
        IntColumn outerRadii = getNativeColumn(ScrDatKind.WEAPONS, content, WeaponsDat.OUTER_SPLASH_RADIUS);

        return createDerivedColumn(ScrDatKind.WEAPONS, content, field, length, (type, value) -> {
            SplashProfile splash = ScrDerivedValueUtils.getSplash(innerRadii.get(type), mediumRadii.get(type), outerRadii.get(type));

            weapons.set(WeaponProperties.SPLASH, weaponTypes.get(type), splash);
        });
    }

    private static @NotNull DatColumn createFlingyColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeTable<MotionProfile> flingies = content.getTable(MotionProfile.KIND);

        return switch (field) {
            case FlingyDat.TOP_SPEED -> new ScrPropertyColumn(flingies.getColumn(MotionProperties.TOP_SPEED), 0, length);
            case FlingyDat.ACCELERATION -> new ScrPropertyColumn(flingies.getColumn(MotionProperties.ACCELERATION), 0, length);
            case FlingyDat.HALT_DISTANCE -> new ScrPropertyColumn(flingies.getColumn(MotionProperties.STOPPING_DISTANCE), 0, length);
            case FlingyDat.TURN_RATE -> new ScrPropertyColumn(flingies.getColumn(MotionProperties.TURN_RATE), 0, length);
            default -> createPropertyColumn(ScrDatKind.FLINGY, content, field, length);
        };
    }

    private static @NotNull DatColumn createImageColumn(@NotNull GameContent content, @NotNull String field, int length) {
        if (field.equals(ImagesDat.ISCRIPT)) {
            return new ScrPropertyColumn(content.getTable(VisualType.KIND).getColumn(VisualProperties.ANIMATION_SET), 0, length);
        }

        return createPropertyColumn(ScrDatKind.IMAGES, content, field, length);
    }

    private static @NotNull DatColumn createUpgradeColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeTable<UpgradeType> upgrades = content.getTable(UpgradeType.KIND);

        return switch (field) {
            case UpgradesDat.MAXIMUM_LEVEL -> new ScrPropertyColumn(upgrades.getColumn(UpgradeProperties.MAXIMUM_LEVEL), 0, length);
            case UpgradesDat.RACE -> createRaceColumn(ScrDatKind.UPGRADES, content, field, length, upgrades.getColumn(UpgradeProperties.FACTION));
            case UpgradesDat.MINERAL_COST,
                 UpgradesDat.MINERAL_COST_FACTOR,
                 UpgradesDat.GAS_COST,
                 UpgradesDat.GAS_COST_FACTOR -> createUpgradeCostColumn(content, field, length);
            case UpgradesDat.RESEARCH_TIME, UpgradesDat.RESEARCH_TIME_FACTOR -> createUpgradeTimeColumn(content, field, length);
            default -> createPropertyColumn(ScrDatKind.UPGRADES, content, field, length);
        };
    }

    /**
     * Creates the column of an upgrade cost field: the native value in its SC:R property, the level costs of the upgrade derived from its
     * mineral and gas costs and factors.
     *
     * @param content the engine content of the game
     * @param field   the mineral or gas cost or cost factor field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createUpgradeCostColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeRegistry<UpgradeType> upgradeTypes = content.getDefinition().getTypes(UpgradeType.KIND);
        TypeTable<UpgradeType> upgrades = content.getTable(UpgradeType.KIND);
        IntColumn mineralCosts = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.MINERAL_COST);
        IntColumn mineralCostFactors = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.MINERAL_COST_FACTOR);
        IntColumn gasCosts = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.GAS_COST);
        IntColumn gasCostFactors = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.GAS_COST_FACTOR);

        return createDerivedColumn(ScrDatKind.UPGRADES, content, field, length, (type, value) -> {
            LevelCost cost = ScrDerivedValueUtils.getUpgradeCost(mineralCosts.get(type), mineralCostFactors.get(type),
                                                                 gasCosts.get(type), gasCostFactors.get(type));

            upgrades.set(UpgradeProperties.COST, upgradeTypes.get(type), cost);
        });
    }

    /**
     * Creates the column of an upgrade research time field: the native value in its SC:R property, the research time per level of the upgrade
     * derived from its time and time factor.
     *
     * @param content the engine content of the game
     * @param field   the research time or research time factor field
     * @param length  the number of elements of the field
     * @return the created column
     */
    private static @NotNull DatColumn createUpgradeTimeColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeRegistry<UpgradeType> upgradeTypes = content.getDefinition().getTypes(UpgradeType.KIND);
        TypeTable<UpgradeType> upgrades = content.getTable(UpgradeType.KIND);
        IntColumn researchTimes = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.RESEARCH_TIME);
        IntColumn researchTimeFactors = getNativeColumn(ScrDatKind.UPGRADES, content, UpgradesDat.RESEARCH_TIME_FACTOR);

        return createDerivedColumn(ScrDatKind.UPGRADES, content, field, length, (type, value) -> {
            LevelCurve time = ScrDerivedValueUtils.getUpgradeTime(researchTimes.get(type), researchTimeFactors.get(type));

            upgrades.set(UpgradeProperties.TIME, upgradeTypes.get(type), time);
        });
    }

    private static @NotNull DatColumn createTechColumn(@NotNull GameContent content, @NotNull String field, int length) {
        ContentDefinition definition = content.getDefinition();
        TypeTable<TechType> techs = content.getTable(TechType.KIND);

        return switch (field) {
            case TechdataDat.MINERAL_COST -> createRowColumn(TechProperties.COST, techs.getColumn(TechProperties.COST), content,
                                                             definition.requireIndex(ScrResources.MINERALS), length);
            case TechdataDat.GAS_COST -> createRowColumn(TechProperties.COST, techs.getColumn(TechProperties.COST), content,
                                                         definition.requireIndex(ScrResources.GAS), length);
            case TechdataDat.RESEARCH_TIME -> new ScrPropertyColumn(techs.getColumn(TechProperties.RESEARCH_TIME), 0, length);
            case TechdataDat.RACE -> createRaceColumn(ScrDatKind.TECHDATA, content, field, length, techs.getColumn(TechProperties.FACTION));
            default -> createPropertyColumn(ScrDatKind.TECHDATA, content, field, length);
        };
    }

    /**
     * Creates the column of a native race field whose writes also write the faction of the type.
     *
     * @param kind     the DAT table kind
     * @param content  the engine content of the game
     * @param field    the race field
     * @param length   the number of elements of the field
     * @param factions the faction column of the kind
     * @return the created column
     */
    private static @NotNull DatColumn createRaceColumn(@NotNull ScrDatKind kind, @NotNull GameContent content, @NotNull String field, int length,
                                                       @NotNull IntColumn factions) {
        ContentDefinition definition = content.getDefinition();

        return createDerivedColumn(kind, content, field, length, (type, value) -> factions.set(type, getRaceIndex(definition, value)));
    }

    private static @NotNull DatColumn createOrderColumn(@NotNull GameContent content, @NotNull String field, int length) {
        TypeTable<OrderType> orders = content.getTable(OrderType.KIND);

        return switch (field) {
            case OrdersDat.CAN_BE_INTERRUPTED -> {
                BooleanColumn interruptible = orders.getColumn(OrderProperties.INTERRUPTIBLE);

                yield createDerivedColumn(ScrDatKind.ORDERS, content, field, length,
                                          (type, value) -> interruptible.set(type, ScrDerivedValueUtils.isSet(value)));
            }
            case OrdersDat.CAN_BE_QUEUED -> {
                BooleanColumn queueable = orders.getColumn(OrderProperties.QUEUEABLE);

                yield createDerivedColumn(ScrDatKind.ORDERS, content, field, length,
                                          (type, value) -> queueable.set(type, ScrDerivedValueUtils.isSet(value)));
            }
            default -> createPropertyColumn(ScrDatKind.ORDERS, content, field, length);
        };
    }

    /**
     * Returns the content index of the tag of each special ability flag bit.
     *
     * @param definition the content
     * @return the tag index of each bit
     */
    private static int @NotNull [] getTagIndices(@NotNull ContentDefinition definition) {
        int[] indices = new int[ScrUnitTags.FLAG_COUNT];

        for (int bit = 0; bit < indices.length; bit++) {
            indices[bit] = definition.requireIndex(ScrUnitTags.getTag(bit));
        }

        return indices;
    }

    /**
     * Returns the content index of the faction of a native race number.
     *
     * @param definition the content
     * @param nativeRace the native race number, or any other value for none
     * @return the faction index, or {@link TypeRegistry#NO_INDEX} for a value that is not a playable race
     */
    private static int getRaceIndex(@NotNull ContentDefinition definition, int nativeRace) {
        Faction race = ScrNativeIds.raceOf(nativeRace);

        return race != null ? definition.requireIndex(race) : TypeRegistry.NO_INDEX;
    }


    private ScrDatBindingUtils() {
    }
}
