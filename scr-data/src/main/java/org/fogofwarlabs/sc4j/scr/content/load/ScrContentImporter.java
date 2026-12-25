package org.fogofwarlabs.sc4j.scr.content.load;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.content.table.ScrContentProperties;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDerivedValueUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonSetOffers;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Registers the SC:R content from the installed DAT tables: the SC:R sprite kind, the SC:R properties of every kind ({@link ScrDatKind}) and
 * of the unit traits ({@link ScrUnitTraits}), the SC:R unit tags, the supply capacity kind, the resource and damage kinds, the races, the
 * iscript animation library and every type of the nine DAT tables with its definition.
 * <p>
 * Every kind is registered in native order, so the index of each type is its DAT entry; the registration fails if an identity would get
 * another index. A definition holds the engine values and the native value of every SC:R property, taken at registration, so every game of
 * the content starts from the same values. A type reference whose DAT value is the native "none" entry is registered as no type; any other
 * value outside its table fails the registration. An image names its sprite sheet ({@link VisualProperties#SPRITE_SHEET}): the GRP key
 * ({@link ScrResourceKeys#ofGrp}) of its {@code images.tbl} string, or no sheet when it names no string or no valid key.
 * <p>
 * The added unit types of a mod ({@link ScrAddedUnitTypes}) are registered right after the native unit types, in their order, with the
 * values of their registration; their engine index is their SC:R id minus {@link ScrAddedUnitTypes#CONTENT_INDEX_SHIFT}. The added images,
 * sprites and flingy entries of a mod ({@link ScrAddedGraphics}) are registered right after the native entries of their kind, with the
 * values of their registration; their engine index is their id. An added image names its own key ({@link ScrResourceKeys#ofImage}) as its
 * sprite sheet when the mod gives its frames, and the sheet of its base image otherwise. Without added types and entries the content is the
 * native one.
 */
public final class ScrContentImporter {
    /**
     * The number of player slots of the per-player tables.
     */
    public static final int PLAYER_COUNT = 12;

    /**
     * The value of a reference kind without a native "none" entry.
     */
    private static final int NO_NATIVE_NONE = Integer.MIN_VALUE;

    /**
     * Registers the SC:R properties: those of each DAT table in table order, each in its field order, then the unit trait properties.
     *
     * @param content the open content registry
     */
    private static void registerProperties(@NotNull ContentRegistry content) {
        for (ScrDatKind kind : ScrDatKind.values()) {
            for (String field : kind.getPropertyFields()) {
                content.addProperty(kind.getContentKind(), kind.getProperty(field));
            }
        }

        for (ScrUnitTypeView.TraitColumn column : ScrUnitTypeView.TraitColumn.values()) {
            content.addProperty(UnitType.KIND, ScrUnitTraits.getProperty(column));
        }
    }

    private static void requireNativeOrder(@NotNull ContentRegistry content, @NotNull ContentType type, int nativeId) {
        int index = content.getTypes(type.getKind()).indexOf(type);

        if (index != nativeId) {
            throw Exceptions.newIllegalArgumentException("The type {0} is registered at {1}, not at its native entry {2}.", type, index, nativeId);
        }
    }

    /**
     * Returns the identity a DAT reference names.
     *
     * @param <T>        the identity type
     * @param types      the identities of the referenced kind in native order
     * @param nativeNone the native "none" entry of the kind, or {@link #NO_NATIVE_NONE}
     * @param value      the DAT value
     * @param field      the DAT field, for the failure message
     * @param type       the entry that holds the reference, for the failure message
     * @return the identity, or {@code null} for the "none" entry
     * @throws IllegalArgumentException if the value is outside the referenced table
     */
    private static <T extends ContentType> @Nullable T resolveReference(@NotNull List<@NotNull T> types, int nativeNone, int value,
                                                                        @NotNull String field, int type) {
        if (value == nativeNone) {
            return null;
        }

        if (value < 0 || value >= types.size()) {
            throw Exceptions.newIllegalArgumentException("The {0} of entry {1} refers to {2}, outside its table.", field, type, value);
        }

        return types.get(value);
    }

    private static @Nullable OrderType resolveUnitOrder(@NotNull ToIntFunction<String> values, @NotNull String field, int type) {
        return resolveReference(ScrOrders.getTypes(), ScrOrders.NATIVE_NONE, values.applyAsInt(field), field, type);
    }

    private static @NotNull ResourceCost createCost(int minerals, int gas) {
        return new ResourceCost.Builder().add(ScrResources.MINERALS, minerals).add(ScrResources.GAS, gas).build();
    }

    /**
     * Reads the value of a type from a DAT field whose first element may belong to a later type.
     *
     * @param kind  the DAT table kind
     * @param table the DAT table
     * @param field the field
     * @param type  the type
     * @return the value, or {@code 0} for a type before the first or after the last element of the field
     */
    private static int read(@NotNull ScrDatKind kind, @NotNull DatTable table, @NotNull String field, int type) {
        int element = type - kind.getFirstType(field);

        return element >= 0 && element < table.getCount(field) ? table.get(field, element) : 0;
    }

    /**
     * Returns the values of a native entry of a DAT table, field by field.
     *
     * @param kind  the DAT table kind
     * @param table the DAT table
     * @param type  the native entry
     * @return the value of each field of the entry, {@code 0} where the field has no element of the entry
     */
    private static @NotNull ToIntFunction<String> getNativeValues(@NotNull ScrDatKind kind, @NotNull DatTable table, int type) {
        return field -> read(kind, table, field, type);
    }

    /**
     * Sets the native value of every {@code int} SC:R property of a kind in a definition; the typed reference properties
     * ({@link ScrContentProperties}) are set by the definition of their kind.
     *
     * @param <T>        the identity type of the kind
     * @param definition the definition builder
     * @param kind       the DAT table kind
     * @param values     the value of each field of the type
     */
    private static <T extends ContentType> void setNativeValues(TypeDefinition.@NotNull Builder<T> definition,
                                                                @NotNull ScrDatKind kind, @NotNull ToIntFunction<String> values) {
        for (String field : kind.getPropertyFields()) {
            TypeProperty<?> property = kind.getProperty(field);

            if (property instanceof IntProperty intProperty) {
                definition.set(intProperty, values.applyAsInt(field));
            }
        }
    }

    /**
     * Sets the offer lists of a unit type ({@link UnitProperties#TRAINS}, {@link UnitProperties#BUILDS}, {@link UnitProperties#RESEARCHES},
     * {@link UnitProperties#UPGRADES}) from what the default buttons of its button set offer ({@link ButtonSetOffers}).
     *
     * @param definition the definition builder of the type
     * @param set        the button set of the type: its {@code units.dat} entry, or for an added type the entry whose buttons it shows
     */
    private static void setOffers(TypeDefinition.@NotNull Builder<UnitType> definition, int set) {
        ButtonSetOffers offers = ButtonSetOffers.of(set);

        definition.set(UnitProperties.TRAINS, offers.getTrains())
                  .set(UnitProperties.BUILDS, offers.getBuilds())
                  .set(UnitProperties.RESEARCHES, offers.getResearches())
                  .set(UnitProperties.UPGRADES, offers.getUpgrades());
    }


    private final @NotNull DatTable units;
    private final @NotNull DatTable weapons;
    private final @NotNull DatTable flingy;
    private final @NotNull DatTable sprites;
    private final @NotNull DatTable images;
    private final @NotNull DatTable orders;
    private final @NotNull DatTable upgrades;
    private final @NotNull DatTable techdata;
    private final @NotNull DatTable sfxdata;

    private final @NotNull AnimationLibrary animations;
    private final @NotNull TblFile imageNames;

    private final @NotNull ScrAddedUnitTypes addedUnits;
    private final @NotNull ScrAddedGraphics addedGraphics;

    private final @NotNull List<@NotNull VisualType> imageTypes;
    private final @NotNull List<@NotNull ScrSpriteType> spriteTypes;
    private final @NotNull List<@NotNull MotionProfile> flingyTypes;
    private final @NotNull List<@NotNull WeaponType> weaponTypes;

    /**
     * Creates a {@link ScrContentImporter} instance over the installed DAT tables, which the registration reads and does not change.
     *
     * @param units         the unit type table ({@code units.dat})
     * @param weapons       the weapon type table ({@code weapons.dat})
     * @param flingy        the flingy type table ({@code flingy.dat})
     * @param sprites       the sprite type table ({@code sprites.dat})
     * @param images        the image type table ({@code images.dat})
     * @param orders        the order type table ({@code orders.dat})
     * @param upgrades      the upgrade type table ({@code upgrades.dat})
     * @param techdata      the tech type table ({@code techdata.dat})
     * @param sfxdata       the sound type table ({@code sfxdata.dat})
     * @param animations    the animation library of the iscript with the added scripts, whose sets the image types name
     * @param imageNames    the image file names ({@code images.tbl}), whose GRP paths name the sprite sheets of the image types
     * @param addedUnits    the added unit types registered after the native ones, closed by the registration
     * @param addedGraphics the added images, sprites and flingy entries registered after the native ones, closed by the registration
     */
    public ScrContentImporter(@NotNull DatTable units,
                              @NotNull DatTable weapons,
                              @NotNull DatTable flingy,
                              @NotNull DatTable sprites,
                              @NotNull DatTable images,
                              @NotNull DatTable orders,
                              @NotNull DatTable upgrades,
                              @NotNull DatTable techdata,
                              @NotNull DatTable sfxdata,
                              @NotNull AnimationLibrary animations,
                              @NotNull TblFile imageNames,
                              @NotNull ScrAddedUnitTypes addedUnits,
                              @NotNull ScrAddedGraphics addedGraphics) {
        this.units    = units;
        this.weapons  = weapons;
        this.flingy   = flingy;
        this.sprites  = sprites;
        this.images   = images;
        this.orders   = orders;
        this.upgrades = upgrades;
        this.techdata = techdata;
        this.sfxdata  = sfxdata;

        this.animations = animations;
        this.imageNames = imageNames;

        this.addedUnits    = addedUnits;
        this.addedGraphics = addedGraphics;

        this.imageTypes  = new ArrayList<>(ScrImages.getTypes());
        this.spriteTypes = new ArrayList<>(ScrSprites.getTypes());
        this.flingyTypes = new ArrayList<>(ScrFlingies.getTypes());
        this.weaponTypes = new ArrayList<>(ScrWeapons.getTypes());

        for (ScrAddedImage image : addedGraphics.getImages()) {
            this.imageTypes.add(image.getType());
        }

        for (ScrAddedSprite sprite : addedGraphics.getSprites()) {
            this.spriteTypes.add(sprite.getType());
        }

        for (ScrAddedFlingy entry : addedGraphics.getFlingies()) {
            this.flingyTypes.add(entry.getType());
        }

        for (ScrAddedWeapon weapon : addedUnits.getWeapons()) {
            this.weaponTypes.add(weapon.getType());
        }
    }

    /**
     * Registers the content: the SC:R sprite kind and properties, the unit tags, the supply, the resource and damage kinds, the races, the
     * animation library, then sounds, images, sprites, flingy entries, upgrades, techs, weapons, orders and units (the native ones, then the added
     * ones), each type with its definition. The added unit types and graphics are closed first.
     *
     * @param content the open content registry
     * @throws IllegalArgumentException if a DAT reference lies outside its table or an identity is registered at another index
     * @throws IllegalStateException    if the registration is closed
     */
    public void register(@NotNull ContentRegistry content) {
        this.addedUnits.freeze();
        this.addedGraphics.freeze();

        content.addKind(ScrSpriteType.KIND);

        registerProperties(content);

        for (UnitTag tag : ScrUnitTags.getTypes()) {
            content.register(tag);
        }

        content.register(ScrCapacityKinds.SUPPLY, ScrCapacityKinds.getSupplyDefinition());

        for (int index = 0; index < ScrResources.getTypes().size(); index++) {
            requireNativeOrder(content, content.register(ScrResources.getTypes().get(index)), index);
        }

        for (int index = 0; index < ScrDamageKinds.getTypes().size(); index++) {
            requireNativeOrder(content, content.register(ScrDamageKinds.getTypes().get(index)), index);
        }

        content.setAnimations(this.animations);

        this.registerRaces(content);
        this.registerSounds(content);
        this.registerImages(content);
        this.registerSprites(content);
        this.registerFlingies(content);
        this.registerUpgrades(content);
        this.registerTechs(content);
        this.registerWeapons(content);
        this.registerOrders(content);
        this.registerUnits(content);
    }

    private void registerRaces(@NotNull ContentRegistry content) {
        for (int nativeId = 0; nativeId < ScrRaces.COUNT; nativeId++) {
            requireNativeOrder(content, content.register(ScrRaces.get(nativeId), ScrRaces.getDefinition(nativeId)), nativeId);
        }
    }

    private void registerSounds(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrSounds.COUNT; type++) {
            TypeDefinition.Builder<SoundType> definition = new TypeDefinition.Builder<>(SoundType.KIND);

            setNativeValues(definition, ScrDatKind.SOUNDS, getNativeValues(ScrDatKind.SOUNDS, this.sfxdata, type));

            requireNativeOrder(content, content.register(ScrSounds.get(type), definition.build()), type);
        }
    }

    private void registerImages(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrImages.COUNT; type++) {
            TypeDefinition<VisualType> definition = this.createImageDefinition(getNativeValues(ScrDatKind.IMAGES, this.images, type), type,
                                                                               this.findSpriteSheet(type));

            requireNativeOrder(content, content.register(ScrImages.get(type), definition), type);
        }

        List<ScrAddedImage> added = this.addedGraphics.getImages();

        for (int index = 0; index < added.size(); index++) {
            ScrAddedImage image = added.get(index);
            int id = ScrAddedGraphics.FIRST_IMAGE_ID + index;
            TypeDefinition<VisualType> definition = this.createImageDefinition(image::getValue, id, this.findSpriteSheet(id));

            requireNativeOrder(content, content.register(image.getType(), definition), id);
        }
    }

    /**
     * Creates the definition of an image from its {@code images.dat} values.
     *
     * @param values      the value of each {@code images.dat} field of the image
     * @param type        the image id, for the failure messages
     * @param spriteSheet the sprite sheet of the image ({@link #findSpriteSheet})
     * @return the created {@link TypeDefinition} instance
     * @throws IllegalArgumentException if the script lies outside the animation library
     */
    private @NotNull TypeDefinition<VisualType> createImageDefinition(@NotNull ToIntFunction<String> values, int type, @NotNull String spriteSheet) {
        TypeDefinition.Builder<VisualType> definition = new TypeDefinition.Builder<>(VisualType.KIND);

        definition.set(VisualProperties.SPRITE_SHEET, spriteSheet);
        definition.set(VisualProperties.ANIMATION_SET, this.resolveAnimationSet(values.applyAsInt(ImagesDat.ISCRIPT), type));

        setNativeValues(definition, ScrDatKind.IMAGES, values);

        return definition.build();
    }

    private @NotNull AnimationSet resolveAnimationSet(int setIndex, int type) {
        AnimationSet set = this.animations.getSets().resolve(setIndex);

        if (set == null) {
            throw Exceptions.newIllegalArgumentException("The {0} of entry {1} refers to {2}, outside the animation library.",
                                                         ImagesDat.ISCRIPT, type, setIndex);
        }

        return set;
    }

    /**
     * Finds the sprite sheet of an image: the key of an added image whose mod gives its frames, the sheet of the base image of another added
     * image, and the GRP key of the {@code images.tbl} string of a native image.
     *
     * @param image the image id
     * @return the name of the sprite sheet key, or the empty name when the image names no string or no valid key
     */
    private @NotNull String findSpriteSheet(int image) {
        if (this.addedGraphics.containsImage(image)) {
            ScrAddedImage added = this.addedGraphics.getImage(image);

            return added.getGraphics() != null ? ScrResourceKeys.ofImage(image).getName() : this.findSpriteSheet(added.getBaseImage());
        }

        if (image < 0 || image >= ScrImages.COUNT) {
            return VisualProperties.SPRITE_SHEET.getDefaultValue();
        }

        int stringIndex = read(ScrDatKind.IMAGES, this.images, ImagesDat.GRAPHICS_FILE, image) - 1;

        if (stringIndex < 0 || stringIndex >= this.imageNames.getStringCount()) {
            return VisualProperties.SPRITE_SHEET.getDefaultValue();
        }

        String path = ScrResourceKeys.toImageFilePath(this.imageNames.getString(stringIndex));

        try {
            return ScrResourceKeys.ofGrp(path).getName();
        } catch (IllegalArgumentException exception) {
            return VisualProperties.SPRITE_SHEET.getDefaultValue();
        }
    }

    private void registerSprites(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrSprites.COUNT; type++) {
            TypeDefinition<ScrSpriteType> definition = this.createSpriteDefinition(getNativeValues(ScrDatKind.SPRITES, this.sprites, type), type);

            requireNativeOrder(content, content.register(ScrSprites.get(type), definition), type);
        }

        List<ScrAddedSprite> added = this.addedGraphics.getSprites();

        for (int index = 0; index < added.size(); index++) {
            ScrAddedSprite sprite = added.get(index);
            int id = ScrAddedGraphics.FIRST_SPRITE_ID + index;

            requireNativeOrder(content, content.register(sprite.getType(), this.createSpriteDefinition(sprite::getValue, id)), id);
        }
    }

    /**
     * Creates the definition of a sprite from its {@code sprites.dat} values.
     *
     * @param values the value of each {@code sprites.dat} field of the sprite
     * @param type   the sprite id, for the failure messages
     * @return the created {@link TypeDefinition} instance
     * @throws IllegalArgumentException if the image lies outside its table
     */
    private @NotNull TypeDefinition<ScrSpriteType> createSpriteDefinition(@NotNull ToIntFunction<String> values, int type) {
        TypeDefinition.Builder<ScrSpriteType> definition = new TypeDefinition.Builder<>(ScrSpriteType.KIND);
        VisualType image = resolveReference(this.imageTypes, NO_NATIVE_NONE, values.applyAsInt(SpritesDat.IMAGE), SpritesDat.IMAGE, type);

        definition.set(ScrContentProperties.SPRITE_IMAGE, image);

        setNativeValues(definition, ScrDatKind.SPRITES, values);

        return definition.build();
    }

    private void registerFlingies(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrFlingies.COUNT; type++) {
            TypeDefinition<MotionProfile> definition = this.createFlingyDefinition(getNativeValues(ScrDatKind.FLINGY, this.flingy, type), type, type);

            requireNativeOrder(content, content.register(ScrFlingies.get(type), definition), type);
        }

        List<ScrAddedFlingy> added = this.addedGraphics.getFlingies();

        for (int index = 0; index < added.size(); index++) {
            ScrAddedFlingy flingy = added.get(index);
            int id = ScrAddedGraphics.FIRST_FLINGY_ID + index;
            TypeDefinition<MotionProfile> definition = this.createFlingyDefinition(flingy::getValue, id, flingy.getBaseFlingy());

            requireNativeOrder(content, content.register(flingy.getType(), definition), id);
        }
    }

    /**
     * Creates the definition of a flingy entry from its {@code flingy.dat} values.
     *
     * @param values     the value of each {@code flingy.dat} field of the entry
     * @param type       the flingy id, for the failure messages
     * @param traitsType the native flingy entry whose traits the entry has: the entry itself, or the base of an added entry
     * @return the created {@link TypeDefinition} instance
     * @throws IllegalArgumentException if the sprite lies outside its table
     */
    private @NotNull TypeDefinition<MotionProfile> createFlingyDefinition(@NotNull ToIntFunction<String> values, int type, int traitsType) {
        TypeDefinition.Builder<MotionProfile> definition = new TypeDefinition.Builder<>(MotionProfile.KIND);
        ScrSpriteType sprite = resolveReference(this.spriteTypes, NO_NATIVE_NONE, values.applyAsInt(FlingyDat.SPRITE), FlingyDat.SPRITE, type);

        definition.set(MotionProperties.TOP_SPEED, values.applyAsInt(FlingyDat.TOP_SPEED))
                  .set(MotionProperties.ACCELERATION, values.applyAsInt(FlingyDat.ACCELERATION))
                  .set(MotionProperties.STOPPING_DISTANCE, values.applyAsInt(FlingyDat.HALT_DISTANCE))
                  .set(MotionProperties.TURN_RATE, values.applyAsInt(FlingyDat.TURN_RATE))
                  .set(MotionProperties.ACCELERATING_TURN, ScrFlingyTraits.isAcceleratingTurn(traitsType))
                  .set(ScrContentProperties.FLINGY_SPRITE, sprite);

        setNativeValues(definition, ScrDatKind.FLINGY, values);

        return definition.build();
    }

    private void registerUpgrades(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrUpgrades.COUNT; type++) {
            ToIntFunction<String> values = getNativeValues(ScrDatKind.UPGRADES, this.upgrades, type);
            LevelCost cost = ScrDerivedValueUtils.getUpgradeCost(values.applyAsInt(UpgradesDat.MINERAL_COST),
                                                                 values.applyAsInt(UpgradesDat.MINERAL_COST_FACTOR),
                                                                 values.applyAsInt(UpgradesDat.GAS_COST),
                                                                 values.applyAsInt(UpgradesDat.GAS_COST_FACTOR));
            LevelCurve time = ScrDerivedValueUtils.getUpgradeTime(values.applyAsInt(UpgradesDat.RESEARCH_TIME),
                                                                  values.applyAsInt(UpgradesDat.RESEARCH_TIME_FACTOR));
            TypeDefinition.Builder<UpgradeType> definition = new TypeDefinition.Builder<>(UpgradeType.KIND);

            definition.set(UpgradeProperties.FACTION, ScrNativeIds.raceOf(values.applyAsInt(UpgradesDat.RACE)))
                      .set(UpgradeProperties.COST, cost)
                      .set(UpgradeProperties.TIME, time)
                      .set(UpgradeProperties.MAXIMUM_LEVEL, values.applyAsInt(UpgradesDat.MAXIMUM_LEVEL));

            setNativeValues(definition, ScrDatKind.UPGRADES, values);

            requireNativeOrder(content, content.register(ScrUpgrades.get(type), definition.build()), type);
        }
    }

    private void registerTechs(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrTechs.COUNT; type++) {
            ToIntFunction<String> values = getNativeValues(ScrDatKind.TECHDATA, this.techdata, type);
            TypeDefinition.Builder<TechType> definition = new TypeDefinition.Builder<>(TechType.KIND);

            definition.set(TechProperties.FACTION, ScrNativeIds.raceOf(values.applyAsInt(TechdataDat.RACE)))
                      .set(TechProperties.COST, createCost(values.applyAsInt(TechdataDat.MINERAL_COST), values.applyAsInt(TechdataDat.GAS_COST)))
                      .set(TechProperties.RESEARCH_TIME, values.applyAsInt(TechdataDat.RESEARCH_TIME));

            setNativeValues(definition, ScrDatKind.TECHDATA, values);

            requireNativeOrder(content, content.register(ScrTechs.get(type), definition.build()), type);
        }
    }

    private void registerWeapons(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrWeapons.COUNT; type++) {
            TypeDefinition<WeaponType> definition = this.createWeaponDefinition(getNativeValues(ScrDatKind.WEAPONS, this.weapons, type), type);

            requireNativeOrder(content, content.register(ScrWeapons.get(type), definition), type);
        }

        List<ScrAddedWeapon> added = this.addedUnits.getWeapons();

        for (int index = 0; index < added.size(); index++) {
            ScrAddedWeapon weapon = added.get(index);
            int id = ScrAddedUnitTypes.FIRST_WEAPON_ID + index;
            TypeDefinition<WeaponType> definition = this.createWeaponDefinition(weapon::getValue, id);

            requireNativeOrder(content, content.register(weapon.getType(), definition), id - ScrAddedUnitTypes.WEAPON_CONTENT_INDEX_SHIFT);
        }
    }

    /**
     * Creates the definition of a weapon from its {@code weapons.dat} values: the engine values, the target filter of its target flags and
     * the splash rings of its three radii.
     *
     * @param values the value of each {@code weapons.dat} field of the weapon
     * @param type   the {@code weapons.dat} id, for the failure messages
     * @return the created {@link TypeDefinition} instance
     * @throws IllegalArgumentException if a reference lies outside its table
     */
    private @NotNull TypeDefinition<WeaponType> createWeaponDefinition(@NotNull ToIntFunction<String> values, int type) {
        DamageKind damageKind = resolveReference(ScrDamageKinds.getTypes(), NO_NATIVE_NONE, values.applyAsInt(WeaponsDat.DAMAGE_TYPE),
                                                 WeaponsDat.DAMAGE_TYPE, type);
        MotionProfile projectile = resolveReference(this.flingyTypes, NO_NATIVE_NONE, values.applyAsInt(WeaponsDat.FLINGY_TYPE),
                                                    WeaponsDat.FLINGY_TYPE, type);
        SplashProfile splash = ScrDerivedValueUtils.getSplash(values.applyAsInt(WeaponsDat.INNER_SPLASH_RADIUS),
                                                              values.applyAsInt(WeaponsDat.MEDIUM_SPLASH_RADIUS),
                                                              values.applyAsInt(WeaponsDat.OUTER_SPLASH_RADIUS));
        TypeDefinition.Builder<WeaponType> definition = new TypeDefinition.Builder<>(WeaponType.KIND);

        resolveReference(ScrUpgrades.getTypes(), ScrUpgrades.NATIVE_NONE, values.applyAsInt(WeaponsDat.DAMAGE_UPGRADE),
                         WeaponsDat.DAMAGE_UPGRADE, type);

        definition.set(WeaponProperties.DAMAGE, values.applyAsInt(WeaponsDat.DAMAGE_AMOUNT))
                  .set(WeaponProperties.DAMAGE_FACTOR, values.applyAsInt(WeaponsDat.DAMAGE_FACTOR))
                  .set(WeaponProperties.DAMAGE_KIND, damageKind)
                  .set(WeaponProperties.COOLDOWN, values.applyAsInt(WeaponsDat.COOLDOWN))
                  .set(WeaponProperties.MINIMUM_RANGE, values.applyAsInt(WeaponsDat.MINIMUM_RANGE))
                  .set(WeaponProperties.MAXIMUM_RANGE, values.applyAsInt(WeaponsDat.MAXIMUM_RANGE))
                  .set(WeaponProperties.TARGETS, ScrDerivedValueUtils.getWeaponTargets(values.applyAsInt(WeaponsDat.TARGET_FLAGS)))
                  .set(WeaponProperties.PROJECTILE, projectile)
                  .set(WeaponProperties.SPLASH, splash);

        setNativeValues(definition, ScrDatKind.WEAPONS, values);

        return definition.build();
    }

    /**
     * Returns the weapon a {@code units.dat} weapon value names: none, a native weapon or an added one ({@link ScrAddedUnitTypes#FIRST_WEAPON_ID}).
     *
     * @param value the weapon value
     * @param field the {@code units.dat} field, for the failure message
     * @param type  the unit type that holds the reference, for the failure message
     * @return the weapon, or {@code null} for none
     * @throws IllegalArgumentException if the value names no weapon
     */
    private @Nullable WeaponType resolveWeapon(int value, @NotNull String field, int type) {
        int index = ScrDerivedValueUtils.getWeaponIndex(value);

        return index == TypeRegistry.NO_INDEX ? null : resolveReference(this.weaponTypes, NO_NATIVE_NONE, index, field, type);
    }

    private void registerOrders(@NotNull ContentRegistry content) {
        for (int type = 0; type < ScrOrders.COUNT; type++) {
            ToIntFunction<String> values = getNativeValues(ScrDatKind.ORDERS, this.orders, type);
            TypeDefinition.Builder<OrderType> definition = new TypeDefinition.Builder<>(OrderType.KIND);

            resolveReference(ScrWeapons.getTypes(), ScrWeapons.NATIVE_NONE, values.applyAsInt(OrdersDat.WEAPON), OrdersDat.WEAPON, type);
            resolveReference(ScrTechs.getTypes(), ScrTechs.NATIVE_NONE, values.applyAsInt(OrdersDat.TECHNOLOGY), OrdersDat.TECHNOLOGY, type);

            definition.set(OrderProperties.INTERRUPTIBLE, ScrDerivedValueUtils.isSet(values.applyAsInt(OrdersDat.CAN_BE_INTERRUPTED)))
                      .set(OrderProperties.QUEUEABLE, ScrDerivedValueUtils.isSet(values.applyAsInt(OrdersDat.CAN_BE_QUEUED)));

            setNativeValues(definition, ScrDatKind.ORDERS, values);

            requireNativeOrder(content, content.register(ScrOrders.get(type), definition.build()), type);
        }
    }

    private void registerUnits(@NotNull ContentRegistry content) {
        ScrUnitTypeView.TraitColumn[] traitColumns = ScrUnitTypeView.TraitColumn.values();
        int[][] traitValues = new int[traitColumns.length][];

        for (ScrUnitTypeView.TraitColumn column : traitColumns) {
            traitValues[column.ordinal()] = ScrUnitTraits.createValues(column);
        }

        for (int type = 0; type < ScrUnits.COUNT; type++) {
            TypeDefinition.Builder<UnitType> definition = this.createUnitDefinition(getNativeValues(ScrDatKind.UNITS, this.units, type), type);

            for (ScrUnitTypeView.TraitColumn column : traitColumns) {
                definition.set(ScrUnitTraits.getProperty(column), traitValues[column.ordinal()][type]);
            }

            setOffers(definition, type);

            requireNativeOrder(content, content.register(ScrUnits.get(type), definition.build()), type);
        }

        for (ScrAddedUnitType added : this.addedUnits.getTypes()) {
            int id = this.addedUnits.getId(added.getType());
            TypeDefinition.Builder<UnitType> definition = this.createUnitDefinition(added::getValue, id);

            for (ScrUnitTypeView.TraitColumn column : ScrUnitTypeView.TraitColumn.values()) {
                definition.set(ScrUnitTraits.getProperty(column), added.getTrait(column));
            }

            setOffers(definition, ScrUnits.getNativeId(added.getButtonSetType()));

            requireNativeOrder(content, content.register(added.getType(), definition.build()), ScrAddedUnitTypes.toContentIndex(id));
        }
    }

    /**
     * Creates the definition builder of a unit type from its {@code units.dat} values: the engine values (the weapon mounts of its ground and
     * air weapon, the unit tags and movement layer of its special ability flags, the faction of its group flags, the footprint of its
     * placement size) and the native value of every SC:R property.
     *
     * @param values the value of each {@code units.dat} field of the type
     * @param type   the SC:R unit type id, for the failure messages
     * @return the created builder, without the trait values
     * @throws IllegalArgumentException if a reference lies outside its table
     */
    private TypeDefinition.@NotNull Builder<UnitType> createUnitDefinition(@NotNull ToIntFunction<String> values, int type) {
        int flags = values.applyAsInt(UnitsDat.FLAGS);
        WeaponType groundWeapon = this.resolveWeapon(values.applyAsInt(UnitsDat.GROUND_WEAPON), UnitsDat.GROUND_WEAPON, type);
        WeaponType airWeapon = this.resolveWeapon(values.applyAsInt(UnitsDat.AIR_WEAPON), UnitsDat.AIR_WEAPON, type);
        MotionProfile motionProfile = resolveReference(this.flingyTypes, NO_NATIVE_NONE, values.applyAsInt(UnitsDat.FLINGY_TYPE),
                                                       UnitsDat.FLINGY_TYPE, type);
        CollisionShape collision = CollisionShape.box(values.applyAsInt(UnitsDat.DIMENSION_LEFT), values.applyAsInt(UnitsDat.DIMENSION_UP),
                                                      values.applyAsInt(UnitsDat.DIMENSION_RIGHT), values.applyAsInt(UnitsDat.DIMENSION_DOWN));
        TypeDefinition.Builder<UnitType> definition = new TypeDefinition.Builder<>(UnitType.KIND);

        resolveReference(ScrUpgrades.getTypes(), ScrUpgrades.NATIVE_NONE, values.applyAsInt(UnitsDat.ARMOR_UPGRADE), UnitsDat.ARMOR_UPGRADE, type);
        resolveUnitOrder(values, UnitsDat.COMPUTER_IDLE_ORDER, type);

        definition.set(UnitProperties.FACTION, ScrNativeIds.raceOf(ScrDerivedValueUtils.getUnitRace(values.applyAsInt(UnitsDat.GROUP_FLAGS))))
                  .set(UnitProperties.MOTION_PROFILE, motionProfile)
                  .set(UnitProperties.MOVEMENT_LAYER, ScrDerivedValueUtils.getMovementLayer(flags))
                  .set(UnitProperties.HIT_POINTS, values.applyAsInt(UnitsDat.HIT_POINTS))
                  .set(UnitProperties.ARMOR, values.applyAsInt(UnitsDat.ARMOR))
                  .set(UnitProperties.SIGHT_RANGE, values.applyAsInt(UnitsDat.SIGHT_RANGE))
                  .set(UnitProperties.TARGET_ACQUISITION_RANGE, values.applyAsInt(UnitsDat.TARGET_ACQUISITION_RANGE))
                  .set(UnitProperties.WEAPONS, ScrDerivedValueUtils.getWeaponMounts(groundWeapon, airWeapon))
                  .set(UnitProperties.COST, createCost(values.applyAsInt(UnitsDat.MINERAL_COST), values.applyAsInt(UnitsDat.GAS_COST)))
                  .set(UnitProperties.BUILD_TIME, values.applyAsInt(UnitsDat.BUILD_TIME))
                  .set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(ScrCapacityKinds.SUPPLY, values.applyAsInt(UnitsDat.SUPPLY_PROVIDED)))
                  .set(UnitProperties.CAPACITY_USED, TypeAmounts.of(ScrCapacityKinds.SUPPLY, values.applyAsInt(UnitsDat.SUPPLY_REQUIRED)))
                  .set(UnitProperties.FOOTPRINT, ScrDerivedValueUtils.getFootprint(values.applyAsInt(UnitsDat.PLACEMENT_WIDTH),
                                                                                   values.applyAsInt(UnitsDat.PLACEMENT_HEIGHT)))
                  .set(UnitProperties.COLLISION, collision)
                  .set(UnitProperties.TAGS, ScrUnitTags.getTags(flags))
                  .set(UnitProperties.IDLE_ORDER, resolveUnitOrder(values, UnitsDat.HUMAN_IDLE_ORDER, type));

        setNativeValues(definition, ScrDatKind.UNITS, values);

        return definition;
    }
}
