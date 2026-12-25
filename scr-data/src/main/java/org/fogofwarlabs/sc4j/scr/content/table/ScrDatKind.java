package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.ScrSpriteType;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.type.ScrSpriteTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Names the nine DAT tables of the SC:R content and where the content stores each of their fields: a field is held either by an engine
 * property of the content kind of its table or by one SC:R property of that kind, never by both. A field whose native value carries more
 * than an engine property (a flag word, a race byte, a boolean byte, a pixel size) or that the engine has no property for keeps the native
 * value in its SC:R property; an engine property derived from it then holds the derived value.
 * <p>
 * Element {@code e} of a field is the value of type {@code e + getFirstType(field)}: most fields start at type {@code 0}, the infestation and
 * add-on fields of units.dat and the selection fields of sprites.dat start later. The SC:R properties of a kind are registered in the field
 * order of its DAT file, after the engine properties of the kind.
 * <p>
 * The requirement index fields of units.dat, orders.dat, techdata.dat and upgrades.dat are machine columns ({@link StateScope#MACHINE}): a
 * requirement test builds the index of its table when it first reads it, also a test of the local player's buttons, so each machine builds it
 * at its own time. The fields that only the display, the sounds, the scores or EUD read are machine columns too: labels, icons, portraits,
 * sounds, map string indexes, the unused and Brood War fields, the build and destroy scores, the selection circle and health bar fields of
 * sprites.dat, the colour shift of images.dat and every field of sfxdata.dat. The shared state hash leaves the machine columns out; the full
 * state hash and the snapshot hold them.
 */
public enum ScrDatKind {
    /**
     * {@code units.dat}, the unit types.
     */
    UNITS(UnitType.KIND, UnitsDat.createSchema(), UnitsDat.UNIT_COUNT,
          Set.of(UnitsDat.FLINGY_TYPE, UnitsDat.HIT_POINTS, UnitsDat.HUMAN_IDLE_ORDER,
                 UnitsDat.TARGET_ACQUISITION_RANGE, UnitsDat.SIGHT_RANGE, UnitsDat.ARMOR,
                 UnitsDat.DIMENSION_LEFT, UnitsDat.DIMENSION_UP, UnitsDat.DIMENSION_RIGHT, UnitsDat.DIMENSION_DOWN,
                 UnitsDat.MINERAL_COST, UnitsDat.GAS_COST, UnitsDat.BUILD_TIME,
                 UnitsDat.SUPPLY_PROVIDED, UnitsDat.SUPPLY_REQUIRED),
          Map.of(UnitsDat.INFESTED_TYPE, ScrUnitTypeView.FIRST_INFESTATION_TYPE,
                 UnitsDat.ADDON_HORIZONTAL_OFFSET, ScrUnitTypeView.FIRST_INFESTATION_TYPE,
                 UnitsDat.ADDON_VERTICAL_OFFSET, ScrUnitTypeView.FIRST_INFESTATION_TYPE),
          Map.of(),
          Set.of(UnitsDat.SUBLABEL, UnitsDat.READY_SOUND, UnitsDat.WHAT_SOUND_START, UnitsDat.WHAT_SOUND_END, UnitsDat.ANNOYED_SOUND_START,
                 UnitsDat.ANNOYED_SOUND_END, UnitsDat.YES_SOUND_START, UnitsDat.YES_SOUND_END, UnitsDat.PORTRAIT, UnitsDat.REQUIREMENT_INDEX,
                 UnitsDat.BUILD_SCORE, UnitsDat.DESTROY_SCORE, UnitsDat.MAP_STRING_INDEX, UnitsDat.BROOD_WAR_FLAG)),
    /**
     * {@code weapons.dat}, the weapon types.
     */
    WEAPONS(WeaponType.KIND, WeaponsDat.createSchema(), WeaponsDat.WEAPON_COUNT,
            Set.of(WeaponsDat.FLINGY_TYPE, WeaponsDat.MINIMUM_RANGE, WeaponsDat.MAXIMUM_RANGE, WeaponsDat.DAMAGE_TYPE, WeaponsDat.DAMAGE_AMOUNT,
                   WeaponsDat.COOLDOWN, WeaponsDat.DAMAGE_FACTOR),
            Map.of(),
            Map.of(),
            Set.of(WeaponsDat.LABEL, WeaponsDat.TARGET_ERROR_MESSAGE, WeaponsDat.ICON)),
    /**
     * {@code flingy.dat}, the motion profiles.
     */
    FLINGY(MotionProfile.KIND, FlingyDat.createSchema(), FlingyDat.FLINGY_COUNT,
           Set.of(FlingyDat.TOP_SPEED, FlingyDat.ACCELERATION, FlingyDat.HALT_DISTANCE, FlingyDat.TURN_RATE),
           Map.of(),
           Map.of(FlingyDat.SPRITE, ScrContentProperties.FLINGY_SPRITE),
           Set.of(FlingyDat.UNUSED)),
    /**
     * {@code sprites.dat}, the SC:R sprite types.
     */
    SPRITES(ScrSpriteType.KIND, SpritesDat.createSchema(), SpritesDat.SPRITE_COUNT,
            Set.of(),
            Map.of(SpritesDat.HEALTH_BAR_WIDTH, ScrSpriteTypeView.FIRST_SELECTABLE_SPRITE,
                   SpritesDat.SELECTION_CIRCLE, ScrSpriteTypeView.FIRST_SELECTABLE_SPRITE,
                   SpritesDat.SELECTION_CIRCLE_OFFSET, ScrSpriteTypeView.FIRST_SELECTABLE_SPRITE),
            Map.of(SpritesDat.IMAGE, ScrContentProperties.SPRITE_IMAGE),
            Set.of(SpritesDat.HEALTH_BAR_WIDTH, SpritesDat.UNUSED, SpritesDat.SELECTION_CIRCLE, SpritesDat.SELECTION_CIRCLE_OFFSET)),
    /**
     * {@code images.dat}, the visual types.
     */
    IMAGES(VisualType.KIND, ImagesDat.createSchema(), ImagesDat.IMAGE_COUNT,
           Set.of(ImagesDat.ISCRIPT),
           Map.of(),
           Map.of(),
           Set.of(ImagesDat.COLOR_SHIFT)),
    /**
     * {@code upgrades.dat}, the upgrade types.
     */
    UPGRADES(UpgradeType.KIND, UpgradesDat.createSchema(), UpgradesDat.UPGRADE_COUNT,
             Set.of(UpgradesDat.MAXIMUM_LEVEL),
             Map.of(),
             Map.of(),
             Set.of(UpgradesDat.REQUIREMENT_INDEX, UpgradesDat.ICON, UpgradesDat.LABEL, UpgradesDat.BROOD_WAR_FLAG)),
    /**
     * {@code techdata.dat}, the tech types.
     */
    TECHDATA(TechType.KIND, TechdataDat.createSchema(), TechdataDat.TECH_COUNT,
             Set.of(TechdataDat.MINERAL_COST, TechdataDat.GAS_COST, TechdataDat.RESEARCH_TIME),
             Map.of(),
             Map.of(),
             Set.of(TechdataDat.RESEARCH_REQUIREMENT_INDEX, TechdataDat.USE_REQUIREMENT_INDEX, TechdataDat.ICON, TechdataDat.LABEL,
                    TechdataDat.RESEARCHED_FLAG, TechdataDat.BROOD_WAR_FLAG)),
    /**
     * {@code orders.dat}, the order types.
     */
    ORDERS(OrderType.KIND, OrdersDat.createSchema(), OrdersDat.ORDER_COUNT,
           Set.of(),
           Map.of(),
           Map.of(),
           Set.of(OrdersDat.LABEL, OrdersDat.UNUSED1, OrdersDat.UNUSED2, OrdersDat.UNUSED3, OrdersDat.UNUSED4, OrdersDat.REQUIREMENT_INDEX)),
    /**
     * {@code sfxdata.dat}, the sound types.
     */
    SOUNDS(SoundType.KIND, SfxdataDat.createSchema(), SfxdataDat.SOUND_COUNT,
           Set.of(),
           Map.of(),
           Map.of(),
           Set.of(SfxdataDat.FILE, SfxdataDat.PRIORITY, SfxdataDat.FLAGS, SfxdataDat.PORTRAIT_DURATION, SfxdataDat.VOLUME));

    /**
     * The prefix of the SC:R property names: {@code scr.<field>}, the field name in lower camel case.
     */
    private static final @NotNull String PROPERTY_NAME_PREFIX = "scr.";

    /**
     * Creates the name of the SC:R property of a DAT field: {@link #PROPERTY_NAME_PREFIX} and the ASCII letters and digits of the field name in
     * lower camel case.
     *
     * @param fieldName the field name
     * @return the property name
     */
    private static @NotNull String createPropertyName(@NotNull String fieldName) {
        StringBuilder name = new StringBuilder(PROPERTY_NAME_PREFIX);
        boolean wordStart = false;

        for (int index = 0; index < fieldName.length(); index++) {
            char character = fieldName.charAt(index);

            if (character > Byte.MAX_VALUE || !Character.isLetterOrDigit(character)) {
                wordStart = name.length() > PROPERTY_NAME_PREFIX.length();

                continue;
            }

            if (name.length() == PROPERTY_NAME_PREFIX.length()) {
                name.append(Character.toLowerCase(character));
            } else {
                name.append(wordStart ? Character.toUpperCase(character) : character);
            }

            wordStart = false;
        }

        return name.toString();
    }


    private final @NotNull ContentKind<?> contentKind;

    private final @NotNull List<@NotNull String> fields;
    private final int typeCount;
    private final @NotNull Map<String, Integer> firstTypes;

    private final @NotNull Map<String, @NotNull TypeProperty<?>> properties;

    ScrDatKind(@NotNull ContentKind<?> contentKind, @NotNull DatSchema schema, int typeCount, @NotNull Set<String> engineFields,
               @NotNull Map<String, Integer> firstTypes, @NotNull Map<String, @NotNull TypeProperty<?>> typedProperties,
               @NotNull Set<String> machineFields) {
        Map<String, TypeProperty<?>> properties = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();

        for (DatSchema.Field field : schema.getFields()) {
            String fieldName = field.getName();

            names.add(fieldName);

            if (engineFields.contains(fieldName)) {
                continue;
            }

            TypeProperty<?> typedProperty = typedProperties.get(fieldName);
            StateScope scope = machineFields.contains(fieldName) ? StateScope.MACHINE : StateScope.SHARED;

            properties.put(fieldName, typedProperty != null ? typedProperty : new IntProperty(createPropertyName(fieldName), 0, scope));
        }

        this.contentKind = contentKind;

        this.fields     = List.copyOf(names);
        this.typeCount  = typeCount;
        this.firstTypes = firstTypes;

        this.properties = properties;
    }

    /**
     * @return the content kind whose types are the entries of this DAT table
     */
    public @NotNull ContentKind<?> getContentKind() {
        return this.contentKind;
    }

    /**
     * @return every field of this DAT table, in DAT field order
     */
    public @NotNull List<@NotNull String> getFields() {
        return this.fields;
    }

    /**
     * @return the number of native entries of the table: the native types of the kind
     */
    public int getTypeCount() {
        return this.typeCount;
    }

    /**
     * @param fieldName a field of this DAT table
     * @return the type of the first element of the field
     */
    public int getFirstType(@NotNull String fieldName) {
        return this.firstTypes.getOrDefault(fieldName, 0);
    }

    /**
     * @return the fields held by SC:R properties, in DAT field order: the order their properties are registered in
     */
    public @NotNull List<@NotNull String> getPropertyFields() {
        return new ArrayList<>(this.properties.keySet());
    }

    /**
     * Returns the SC:R property of a field: an {@link IntProperty} of the native value, or one of the typed {@link ScrContentProperties} for a
     * reference to a kind without a native "none" entry, whose index is the native entry.
     *
     * @param fieldName a field of this DAT table held by an SC:R property
     * @return the property, the same instance for every content
     * @throws IllegalArgumentException if an engine property holds the field or the table has no such field
     */
    public @NotNull TypeProperty<?> getProperty(@NotNull String fieldName) {
        TypeProperty<?> property = this.properties.get(fieldName);

        if (property == null) {
            throw Exceptions.newIllegalArgumentException("The field {0} of {1} has no SC:R property.", fieldName, this);
        }

        return property;
    }
}
