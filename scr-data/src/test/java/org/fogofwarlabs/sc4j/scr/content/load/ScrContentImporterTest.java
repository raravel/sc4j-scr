package org.fogofwarlabs.sc4j.scr.content.load;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.content.table.ScrContentProperties;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatBindingUtils;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.type.ScrFlingyTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrImageTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrSpriteTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrWeaponTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.WeaponTargetFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/**
 * Checks that the SC:R content importer registers every DAT entry at its native index with its DAT values.
 */
final class ScrContentImporterTest {
    private static final int MARINE = 0;
    private static final int GAUSS_RIFLE = 0;
    private static final int ARMOR_UPGRADE = 1;

    private static final int MARINE_HIT_POINTS = 40 << 8;
    private static final int MARINE_MINERALS = 50;
    private static final int MARINE_GAS = 7;
    private static final int MARINE_FLINGY = 9;
    private static final int GAUSS_RIFLE_DAMAGE = 6;
    private static final int GAUSS_RIFLE_RANGE = 128;
    private static final int INFESTED_TYPE = 110;
    private static final int INFESTED_VALUE = 50;
    private static final int TERRAN_UPGRADE_RACE = 1;
    private static final int ALL_RACES = 4;
    private static final int OUTSIDE_FLINGY = 255;

    private static final int SELECTION_SPRITE = 200;
    private static final int SELECTION_CIRCLE = 4;
    private static final int HEALTH_BAR = 22;

    private static final int INNER_SPLASH_RADIUS = 20;
    private static final int UPGRADE_MINERALS = 100;
    private static final int UPGRADE_MINERAL_FACTOR = 75;
    private static final int UPGRADE_TIME = 4000;

    private static final int ADDED_DRAW_FUNCTION = 9;
    private static final int ADDED_SELECTION_CIRCLE = 3;
    private static final int ADDED_TOP_SPEED = 1234;
    private static final int ADDED_DAMAGE = 12;
    private static final int ADDED_SPLASH_RADIUS = 40;
    private static final int OVERLAY_X = -7;
    private static final int OVERLAY_Y = 53;

    private static final int NAMED_IMAGE = 3;
    private static final @NotNull String IMAGE_GRP = "zerg\\avenger.grp";
    private static final @NotNull String IMAGE_SHEET = "grp/unit/zerg/avenger.grp";

    /**
     * The animation library of the empty DAT tables: one set without animations, which every image entry {@code 0} names.
     */
    private static final @NotNull AnimationLibrary ANIMATIONS = new AnimationLibrary(
            List.of(), List.of(), List.of(new AnimationSet.Builder(ScrContentIds.of("empty")).build())
    );

    private static @NotNull DatTable createTable(@NotNull DatSchema schema) throws IOException {
        return schema.parse(new byte[schema.getExpectedSize()]);
    }

    /**
     * Creates an {@code images.tbl} of strings: the string count, the offset of each string and the strings, each ending with a
     * zero byte.
     */
    private static @NotNull TblFile createImageNames(@NotNull String @NotNull ... names) throws IOException {
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        int offset = Short.BYTES + names.length * Short.BYTES;

        file.write(names.length);
        file.write(names.length >>> Byte.SIZE);

        for (String name : names) {
            byte[] bytes = name.getBytes(StandardCharsets.ISO_8859_1);

            file.write(offset);
            file.write(offset >>> Byte.SIZE);
            strings.writeBytes(bytes);
            strings.write(0);

            offset += bytes.length + 1;
        }

        file.writeBytes(strings.toByteArray());

        return TblFile.parse(file.toByteArray());
    }

    private static @NotNull ContentDefinition importContent(@NotNull DatTable units, @NotNull DatTable weapons, @NotNull DatTable upgrades) throws IOException {
        ContentRegistry registry = new ContentRegistry();

        new ScrContentImporter(units, weapons, createTable(FlingyDat.createSchema()), createTable(SpritesDat.createSchema()),
                               createTable(ImagesDat.createSchema()), createOrders(), upgrades, createTable(TechdataDat.createSchema()),
                               createTable(SfxdataDat.createSchema()), ANIMATIONS, createImageNames(),
                               new ScrAddedUnitTypes(), new ScrAddedGraphics(ANIMATIONS.getSets().getCount()))
                .register(registry);

        return registry.build();
    }

    private static @NotNull DatTable createOrders() throws IOException {
        DatTable orders = createTable(OrdersDat.createSchema());

        for (int order = 0; order < OrdersDat.ORDER_COUNT; order++) {
            orders.set(OrdersDat.WEAPON, order, ScrWeapons.NATIVE_NONE);
            orders.set(OrdersDat.TECHNOLOGY, order, ScrTechs.NATIVE_NONE);
        }

        return orders;
    }

    private static @NotNull IntColumn getNativeColumn(@NotNull GameContent game, @NotNull ScrDatKind kind, @NotNull String field) {
        return (IntColumn) game.getTable(kind.getContentKind()).getColumn(kind.getProperty(field));
    }

    @Test
    void register_should_register_every_kind_at_its_native_index() throws IOException {
        ContentDefinition content = importContent(createTable(UnitsDat.createSchema()), createTable(WeaponsDat.createSchema()),
                                                  createTable(UpgradesDat.createSchema()));
        GameContent game = GameContent.create(content, ScrContentImporter.PLAYER_COUNT);

        Assertions.assertEquals(ScrUnits.getTypes(), content.getTypes(UnitType.KIND).getTypes());
        Assertions.assertEquals(ScrWeapons.getTypes(), content.getTypes(WeaponType.KIND).getTypes());
        Assertions.assertEquals(ScrFlingies.getTypes(), content.getTypes(MotionProfile.KIND).getTypes());
        Assertions.assertEquals(ScrSprites.getTypes(), content.getTypes(ScrSpriteType.KIND).getTypes());
        Assertions.assertEquals(ScrImages.getTypes(), content.getTypes(VisualType.KIND).getTypes());
        Assertions.assertEquals(ScrUpgrades.getTypes(), content.getTypes(UpgradeType.KIND).getTypes());
        Assertions.assertEquals(ScrTechs.getTypes(), content.getTypes(TechType.KIND).getTypes());
        Assertions.assertEquals(ScrOrders.getTypes(), content.getTypes(OrderType.KIND).getTypes());
        Assertions.assertEquals(ScrSounds.getTypes(), content.getTypes(SoundType.KIND).getTypes());
        Assertions.assertEquals(ScrRaces.getTypes(), content.getTypes(Faction.KIND).getTypes());
        Assertions.assertEquals(ScrResources.getTypes(), content.getTypes(ResourceKind.KIND).getTypes());
        Assertions.assertEquals(List.of(ScrCapacityKinds.SUPPLY), content.getTypes(CapacityKind.KIND).getTypes());

        for (int nativeId = 0; nativeId < ScrUnits.COUNT; nativeId++) {
            Assertions.assertEquals(nativeId, content.getTypes(UnitType.KIND).indexOf(ScrUnits.get(nativeId)));
        }

        Assertions.assertEquals(ScrWeapons.NATIVE_NONE, getNativeColumn(game, ScrDatKind.ORDERS, OrdersDat.WEAPON).get(0));
    }

    @Test
    void register_should_copy_dat_values_into_engine_and_scr_properties() throws IOException {
        DatTable units = createTable(UnitsDat.createSchema());
        DatTable weapons = createTable(WeaponsDat.createSchema());
        DatTable upgrades = createTable(UpgradesDat.createSchema());

        units.set(UnitsDat.HIT_POINTS, MARINE, MARINE_HIT_POINTS);
        units.set(UnitsDat.MINERAL_COST, MARINE, MARINE_MINERALS);
        units.set(UnitsDat.GAS_COST, MARINE, MARINE_GAS);
        units.set(UnitsDat.FLINGY_TYPE, MARINE, MARINE_FLINGY);
        units.set(UnitsDat.GROUND_WEAPON, MARINE, GAUSS_RIFLE);
        units.set(UnitsDat.AIR_WEAPON, MARINE, ScrWeapons.NATIVE_NONE);
        units.set(UnitsDat.ARMOR_UPGRADE, MARINE, ScrUpgrades.NATIVE_NONE);
        units.set(UnitsDat.GROUP_FLAGS, MARINE, UnitGroupFlags.TERRAN | UnitGroupFlags.MEN);
        units.set(UnitsDat.FLAGS, MARINE, UnitTypeFlags.WORKER | UnitTypeFlags.ORGANIC);
        units.set(UnitsDat.INFESTED_TYPE, INFESTED_TYPE - ScrDatKind.UNITS.getFirstType(UnitsDat.INFESTED_TYPE), INFESTED_VALUE);

        weapons.set(WeaponsDat.DAMAGE_AMOUNT, GAUSS_RIFLE, GAUSS_RIFLE_DAMAGE);
        weapons.set(WeaponsDat.MAXIMUM_RANGE, GAUSS_RIFLE, GAUSS_RIFLE_RANGE);
        weapons.set(WeaponsDat.DAMAGE_UPGRADE, GAUSS_RIFLE, ARMOR_UPGRADE);
        weapons.set(WeaponsDat.TARGET_FLAGS, GAUSS_RIFLE, WeaponTargetFlags.GROUND | WeaponTargetFlags.AIR);

        upgrades.set(UpgradesDat.RACE, ARMOR_UPGRADE, TERRAN_UPGRADE_RACE);
        upgrades.set(UpgradesDat.RACE, 0, ALL_RACES);

        GameContent game = GameContent.create(importContent(units, weapons, upgrades), ScrContentImporter.PLAYER_COUNT);
        TypeTable<UnitType> unitTable = game.getTable(UnitType.KIND);
        TypeTable<WeaponType> weaponTable = game.getTable(WeaponType.KIND);
        UnitType marine = ScrUnits.get(MARINE);
        WeaponType gaussRifle = ScrWeapons.get(GAUSS_RIFLE);
        List<WeaponMount> mounts = unitTable.get(UnitProperties.WEAPONS, marine);
        TargetFilter targets = weaponTable.get(WeaponProperties.TARGETS, gaussRifle);

        Assertions.assertEquals(MARINE_HIT_POINTS, unitTable.get(UnitProperties.HIT_POINTS, marine));
        Assertions.assertEquals(MARINE_MINERALS, unitTable.get(UnitProperties.COST, marine, ScrResources.MINERALS));
        Assertions.assertEquals(MARINE_GAS, unitTable.get(UnitProperties.COST, marine, ScrResources.GAS));
        Assertions.assertSame(ScrFlingies.get(MARINE_FLINGY), unitTable.get(UnitProperties.MOTION_PROFILE, marine));
        Assertions.assertEquals(1, mounts.size());
        Assertions.assertSame(gaussRifle, mounts.getFirst().getWeapon());
        Assertions.assertEquals(GAUSS_RIFLE, getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.GROUND_WEAPON).get(MARINE));
        Assertions.assertEquals(ScrWeapons.NATIVE_NONE, getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.AIR_WEAPON).get(MARINE));
        Assertions.assertEquals(ScrUpgrades.NATIVE_NONE, getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.ARMOR_UPGRADE).get(MARINE));
        Assertions.assertSame(ScrRaces.TERRAN, unitTable.get(UnitProperties.FACTION, marine));
        Assertions.assertTrue(unitTable.has(UnitProperties.TAGS, marine, UnitTag.WORKER));
        Assertions.assertTrue(unitTable.has(UnitProperties.TAGS, marine, ScrUnitTags.ORGANIC));
        Assertions.assertFalse(unitTable.has(UnitProperties.TAGS, marine, UnitTag.STRUCTURE));
        Assertions.assertSame(MovementLayer.GROUND, unitTable.get(UnitProperties.MOVEMENT_LAYER, marine));
        Assertions.assertEquals(UnitGroupFlags.TERRAN | UnitGroupFlags.MEN,
                                getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.GROUP_FLAGS).get(MARINE));
        Assertions.assertEquals(INFESTED_VALUE, getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.INFESTED_TYPE).get(INFESTED_TYPE));
        Assertions.assertEquals(GAUSS_RIFLE_DAMAGE, weaponTable.get(WeaponProperties.DAMAGE, gaussRifle));
        Assertions.assertEquals(GAUSS_RIFLE_RANGE, weaponTable.get(WeaponProperties.MAXIMUM_RANGE, gaussRifle));
        Assertions.assertEquals(ARMOR_UPGRADE, getNativeColumn(game, ScrDatKind.WEAPONS, WeaponsDat.DAMAGE_UPGRADE).get(GAUSS_RIFLE));
        Assertions.assertEquals(Set.of(MovementLayer.AIR, MovementLayer.GROUND), targets.getLayers());
        Assertions.assertFalse(targets.getExcludedTags().contains(UnitTag.STRUCTURE));
        Assertions.assertSame(ScrRaces.TERRAN, game.getTable(UpgradeType.KIND).get(UpgradeProperties.FACTION, ScrUpgrades.get(ARMOR_UPGRADE)));
        Assertions.assertNull(game.getTable(UpgradeType.KIND).get(UpgradeProperties.FACTION, ScrUpgrades.get(0)));
    }

    @Test
    void bound_dat_table_writes_native_values_and_their_derived_engine_values() throws IOException {
        DatTable units = createTable(UnitsDat.createSchema());
        GameContent game = GameContent.create(importContent(units, createTable(WeaponsDat.createSchema()), createTable(UpgradesDat.createSchema())),
                                              ScrContentImporter.PLAYER_COUNT);
        DatTable gameUnits = ScrDatBindingUtils.bind(ScrDatKind.UNITS, game, units);
        TypeTable<UnitType> unitTable = game.getTable(UnitType.KIND);
        UnitType marine = ScrUnits.get(MARINE);

        gameUnits.set(UnitsDat.FLAGS, MARINE, UnitTypeFlags.BUILDING | UnitTypeFlags.FLYER);
        gameUnits.set(UnitsDat.GROUP_FLAGS, MARINE, UnitGroupFlags.PROTOSS);
        gameUnits.set(UnitsDat.HIT_POINTS, MARINE, MARINE_HIT_POINTS);

        Assertions.assertEquals(UnitTypeFlags.BUILDING | UnitTypeFlags.FLYER, gameUnits.get(UnitsDat.FLAGS, MARINE));
        Assertions.assertTrue(unitTable.has(UnitProperties.TAGS, marine, UnitTag.STRUCTURE));
        Assertions.assertTrue(unitTable.has(UnitProperties.TAGS, marine, ScrUnitTags.FLYER));
        Assertions.assertSame(MovementLayer.AIR, unitTable.get(UnitProperties.MOVEMENT_LAYER, marine));
        Assertions.assertSame(ScrRaces.PROTOSS, unitTable.get(UnitProperties.FACTION, marine));
        Assertions.assertEquals(MARINE_HIT_POINTS, unitTable.get(UnitProperties.HIT_POINTS, marine));
    }

    @Test
    void bound_dat_table_writes_mounts_targets_splash_and_upgrade_costs_of_its_game_only() throws IOException {
        DatTable units = createTable(UnitsDat.createSchema());
        DatTable weapons = createTable(WeaponsDat.createSchema());
        DatTable upgrades = createTable(UpgradesDat.createSchema());

        units.set(UnitsDat.GROUND_WEAPON, MARINE, ScrWeapons.NATIVE_NONE);
        units.set(UnitsDat.AIR_WEAPON, MARINE, ScrWeapons.NATIVE_NONE);

        ContentDefinition content = importContent(units, weapons, upgrades);
        GameContent game = GameContent.create(content, ScrContentImporter.PLAYER_COUNT);
        GameContent otherGame = GameContent.create(content, ScrContentImporter.PLAYER_COUNT);
        DatTable gameUnits = ScrDatBindingUtils.bind(ScrDatKind.UNITS, game, units);
        DatTable gameWeapons = ScrDatBindingUtils.bind(ScrDatKind.WEAPONS, game, weapons);
        DatTable gameUpgrades = ScrDatBindingUtils.bind(ScrDatKind.UPGRADES, game, upgrades);
        UnitType marine = ScrUnits.get(MARINE);
        WeaponType gaussRifle = ScrWeapons.get(GAUSS_RIFLE);
        UpgradeType armor = ScrUpgrades.get(ARMOR_UPGRADE);

        gameUnits.set(UnitsDat.AIR_WEAPON, MARINE, GAUSS_RIFLE);
        gameWeapons.set(WeaponsDat.TARGET_FLAGS, GAUSS_RIFLE, WeaponTargetFlags.TERRAIN | WeaponTargetFlags.OWN);
        gameWeapons.set(WeaponsDat.INNER_SPLASH_RADIUS, GAUSS_RIFLE, INNER_SPLASH_RADIUS);
        gameUpgrades.set(UpgradesDat.MINERAL_COST, ARMOR_UPGRADE, UPGRADE_MINERALS);
        gameUpgrades.set(UpgradesDat.MINERAL_COST_FACTOR, ARMOR_UPGRADE, UPGRADE_MINERAL_FACTOR);
        gameUpgrades.set(UpgradesDat.RESEARCH_TIME, ARMOR_UPGRADE, UPGRADE_TIME);

        List<WeaponMount> mounts = game.getTable(UnitType.KIND).get(UnitProperties.WEAPONS, marine);
        TargetFilter targets = game.getTable(WeaponType.KIND).get(WeaponProperties.TARGETS, gaussRifle);
        SplashProfile splash = game.getTable(WeaponType.KIND).get(WeaponProperties.SPLASH, gaussRifle);
        LevelCost cost = game.getTable(UpgradeType.KIND).get(UpgradeProperties.COST, armor);

        Assertions.assertEquals(1, mounts.size());
        Assertions.assertSame(gaussRifle, mounts.getFirst().getWeapon());
        Assertions.assertTrue(targets.isPositionTarget());
        Assertions.assertEquals(Set.of(TargetRelation.OWN), targets.getRelations());
        Assertions.assertEquals(1, splash.getRingCount());
        Assertions.assertEquals(INNER_SPLASH_RADIUS, splash.getRadius(0));
        Assertions.assertEquals(UPGRADE_MINERALS + UPGRADE_MINERAL_FACTOR, cost.getAmount(ScrResources.MINERALS, 2));
        Assertions.assertEquals(UPGRADE_TIME, game.getTable(UpgradeType.KIND).get(UpgradeProperties.TIME, armor).getValue(1));
        Assertions.assertTrue(otherGame.getTable(UnitType.KIND).get(UnitProperties.WEAPONS, marine).isEmpty());
        Assertions.assertFalse(otherGame.getTable(WeaponType.KIND).get(WeaponProperties.TARGETS, gaussRifle).isPositionTarget());
    }

    @Test
    void register_should_copy_partial_fields_at_their_first_type() throws IOException {
        DatTable sprites = createTable(SpritesDat.createSchema());
        int element = SELECTION_SPRITE - ScrDatKind.SPRITES.getFirstType(SpritesDat.SELECTION_CIRCLE);
        ContentRegistry registry = new ContentRegistry();

        sprites.set(SpritesDat.SELECTION_CIRCLE, element, SELECTION_CIRCLE);
        sprites.set(SpritesDat.HEALTH_BAR_WIDTH, element, HEALTH_BAR);

        new ScrContentImporter(createTable(UnitsDat.createSchema()), createTable(WeaponsDat.createSchema()), createTable(FlingyDat.createSchema()),
                               sprites, createTable(ImagesDat.createSchema()), createOrders(), createTable(UpgradesDat.createSchema()),
                               createTable(TechdataDat.createSchema()), createTable(SfxdataDat.createSchema()), ANIMATIONS, createImageNames(),
                               new ScrAddedUnitTypes(), new ScrAddedGraphics(ANIMATIONS.getSets().getCount()))
                .register(registry);

        GameContent game = GameContent.create(registry.build(), ScrContentImporter.PLAYER_COUNT);
        IntColumn selectionCircles = getNativeColumn(game, ScrDatKind.SPRITES, SpritesDat.SELECTION_CIRCLE);
        IntColumn healthBars = getNativeColumn(game, ScrDatKind.SPRITES, SpritesDat.HEALTH_BAR_WIDTH);

        Assertions.assertEquals(SELECTION_CIRCLE, selectionCircles.get(SELECTION_SPRITE));
        Assertions.assertEquals(0, selectionCircles.get(element));
        Assertions.assertEquals(HEALTH_BAR, healthBars.get(SELECTION_SPRITE));
        Assertions.assertEquals(0, healthBars.get(element));
    }

    @Test
    void register_should_reject_a_reference_outside_its_table() throws IOException {
        DatTable units = createTable(UnitsDat.createSchema());

        units.set(UnitsDat.FLINGY_TYPE, MARINE, OUTSIDE_FLINGY);

        Assertions.assertThrows(IllegalArgumentException.class, () -> importContent(units, createTable(WeaponsDat.createSchema()),
                                                                                    createTable(UpgradesDat.createSchema())));
    }

    @Test
    void register_should_name_the_grp_of_an_image_and_of_the_base_image_of_an_added_image_as_the_sprite_sheet() throws IOException {
        DatTable images = createTable(ImagesDat.createSchema());
        ScrAddedGraphics graphics = new ScrAddedGraphics(ANIMATIONS.getSets().getCount());
        VisualType imageType = new VisualType(ScrContentIds.of("added image"));

        images.set(ImagesDat.GRAPHICS_FILE, NAMED_IMAGE, 1);
        graphics.addImage(new ScrAddedImage.Builder(imageType, NAMED_IMAGE, images).build());

        ContentRegistry registry = new ContentRegistry();

        new ScrContentImporter(createTable(UnitsDat.createSchema()), createTable(WeaponsDat.createSchema()), createTable(FlingyDat.createSchema()),
                               createTable(SpritesDat.createSchema()), images, createOrders(), createTable(UpgradesDat.createSchema()),
                               createTable(TechdataDat.createSchema()), createTable(SfxdataDat.createSchema()), ANIMATIONS,
                               createImageNames(IMAGE_GRP), new ScrAddedUnitTypes(), graphics)
                .register(registry);

        ContentDefinition content = registry.build();

        Assertions.assertEquals(IMAGE_SHEET, content.getDefinition(VisualType.KIND, NAMED_IMAGE).get(VisualProperties.SPRITE_SHEET));
        Assertions.assertEquals("", content.getDefinition(VisualType.KIND, 0).get(VisualProperties.SPRITE_SHEET));
        Assertions.assertEquals(IMAGE_SHEET, content.getDefinition(imageType).get(VisualProperties.SPRITE_SHEET));
    }

    @Test
    void register_should_register_added_graphics_after_the_native_entries() throws IOException {
        DatTable flingy = createTable(FlingyDat.createSchema());
        DatTable sprites = createTable(SpritesDat.createSchema());
        DatTable images = createTable(ImagesDat.createSchema());
        ScrAddedGraphics graphics = new ScrAddedGraphics(ANIMATIONS.getSets().getCount());
        VisualType imageType = new VisualType(ScrContentIds.of("added image"));
        ScrSpriteType spriteType = new ScrSpriteType(ScrContentIds.of("added sprite"));
        MotionProfile flingyType = new MotionProfile(ScrContentIds.of("added flingy"));
        int imageId = graphics.addImage(new ScrAddedImage.Builder(imageType, 0, images)
                                                .setValue(ImagesDat.DRAW_FUNCTION, ADDED_DRAW_FUNCTION)
                                                .build());
        int spriteId = graphics.addSprite(new ScrAddedSprite.Builder(spriteType, SELECTION_SPRITE, sprites)
                                                  .setValue(SpritesDat.IMAGE, imageId)
                                                  .setValue(SpritesDat.SELECTION_CIRCLE, ADDED_SELECTION_CIRCLE)
                                                  .build());
        int flingyId = graphics.addFlingy(new ScrAddedFlingy.Builder(flingyType, 0, flingy)
                                                  .setValue(FlingyDat.SPRITE, spriteId)
                                                  .setValue(FlingyDat.TOP_SPEED, ADDED_TOP_SPEED)
                                                  .build());
        ContentRegistry registry = new ContentRegistry();

        new ScrContentImporter(createTable(UnitsDat.createSchema()), createTable(WeaponsDat.createSchema()), flingy, sprites, images, createOrders(),
                               createTable(UpgradesDat.createSchema()), createTable(TechdataDat.createSchema()),
                               createTable(SfxdataDat.createSchema()), ANIMATIONS, createImageNames(), new ScrAddedUnitTypes(), graphics)
                .register(registry);

        ContentDefinition content = registry.build();
        GameContent game = GameContent.create(content, ScrContentImporter.PLAYER_COUNT);
        ScrImageTypeView imageView = ImagesDat.createTypeTable(ScrDatBindingUtils.bind(ScrDatKind.IMAGES, game, images),
                                                               ScrDatBindingUtils.bindAddedColumns(ScrDatKind.IMAGES, game));
        ScrSpriteTypeView spriteView = SpritesDat.createTypeTable(ScrDatBindingUtils.bind(ScrDatKind.SPRITES, game, sprites),
                                                                  ScrDatBindingUtils.bindAddedColumns(ScrDatKind.SPRITES, game));
        ScrFlingyTypeView flingyView = FlingyDat.createTypeTable(ScrDatBindingUtils.bind(ScrDatKind.FLINGY, game, flingy),
                                                                 ScrDatBindingUtils.bindAddedColumns(ScrDatKind.FLINGY, game));

        Assertions.assertEquals(ScrAddedGraphics.FIRST_IMAGE_ID, imageId);
        Assertions.assertEquals(ScrAddedGraphics.FIRST_SPRITE_ID, spriteId);
        Assertions.assertEquals(ScrAddedGraphics.FIRST_FLINGY_ID, flingyId);
        Assertions.assertTrue(graphics.isFrozen());
        Assertions.assertEquals(imageId, content.getTypes(VisualType.KIND).indexOf(imageType));
        Assertions.assertEquals(spriteId, content.getTypes(ScrSpriteType.KIND).indexOf(spriteType));
        Assertions.assertEquals(flingyId, content.getTypes(MotionProfile.KIND).indexOf(flingyType));
        Assertions.assertSame(imageType, game.getTable(ScrSpriteType.KIND).get(ScrContentProperties.SPRITE_IMAGE, spriteType));
        Assertions.assertSame(spriteType, game.getTable(MotionProfile.KIND).get(ScrContentProperties.FLINGY_SPRITE, flingyType));
        Assertions.assertEquals(ADDED_TOP_SPEED, game.getTable(MotionProfile.KIND).get(MotionProperties.TOP_SPEED, flingyType));
        Assertions.assertEquals(ADDED_SELECTION_CIRCLE, getNativeColumn(game, ScrDatKind.SPRITES, SpritesDat.SELECTION_CIRCLE).get(spriteId));
        Assertions.assertEquals(ADDED_DRAW_FUNCTION, imageView.getDrawFunction(imageId));
        Assertions.assertEquals(0, imageView.getDrawFunction(0));
        Assertions.assertEquals(imageId, spriteView.getImage(spriteId));
        Assertions.assertEquals(ADDED_SELECTION_CIRCLE, spriteView.getSelectionCircle(spriteId));
        Assertions.assertEquals(spriteId, flingyView.getSprite(flingyId));
        Assertions.assertEquals(ADDED_TOP_SPEED, flingyView.getTopSpeed(flingyId));
        Assertions.assertThrows(IllegalStateException.class,
                                () -> graphics.addImage(new ScrAddedImage.Builder(new VisualType(ScrContentIds.of("late")), 0, images).build()));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new ScrAddedImage.Builder(new VisualType(ScrContentIds.of("overlay")), 0, images)
                                        .setValue(ImagesDat.ATTACK_OVERLAY, 1));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new ScrAddedSprite.Builder(new ScrSpriteType(ScrContentIds.of("outside")),
                                                                 ScrAddedGraphics.FIRST_SPRITE_ID, sprites));
    }

    @Test
    void register_should_register_added_weapons_after_the_none_weapon() throws IOException {
        DatTable units = createTable(UnitsDat.createSchema());
        DatTable weapons = createTable(WeaponsDat.createSchema());
        ScrAddedUnitTypes added = new ScrAddedUnitTypes();
        WeaponType weaponType = new WeaponType(ScrContentIds.of("added weapon"));
        int weaponId = added.addWeapon(new ScrAddedWeapon.Builder(weaponType, GAUSS_RIFLE, weapons)
                                               .setValue(WeaponsDat.DAMAGE_AMOUNT, ADDED_DAMAGE)
                                               .setValue(WeaponsDat.OUTER_SPLASH_RADIUS, ADDED_SPLASH_RADIUS)
                                               .setValue(WeaponsDat.TARGET_FLAGS, WeaponTargetFlags.AIR | WeaponTargetFlags.GROUND)
                                               .build());
        ContentRegistry registry = new ContentRegistry();

        new ScrContentImporter(units, weapons, createTable(FlingyDat.createSchema()), createTable(SpritesDat.createSchema()),
                               createTable(ImagesDat.createSchema()), createOrders(), createTable(UpgradesDat.createSchema()),
                               createTable(TechdataDat.createSchema()), createTable(SfxdataDat.createSchema()), ANIMATIONS, createImageNames(),
                               added, new ScrAddedGraphics(ANIMATIONS.getSets().getCount()))
                .register(registry);

        ContentDefinition content = registry.build();
        GameContent game = GameContent.create(content, ScrContentImporter.PLAYER_COUNT);
        ScrWeaponTypeView view = WeaponsDat.createTypeTable(ScrDatBindingUtils.bind(ScrDatKind.WEAPONS, game, weapons),
                                                            ScrDatBindingUtils.bindAddedColumns(ScrDatKind.WEAPONS, game));
        DatTable gameUnits = ScrDatBindingUtils.bind(ScrDatKind.UNITS, game, units);

        Assertions.assertEquals(ScrWeapons.NATIVE_NONE + 1, weaponId);
        Assertions.assertEquals(ScrAddedUnitTypes.FIRST_WEAPON_ID, weaponId);
        Assertions.assertEquals(ScrWeapons.COUNT, content.getTypes(WeaponType.KIND).indexOf(weaponType));
        Assertions.assertTrue(added.containsWeapon(weaponId));
        Assertions.assertFalse(added.containsWeapon(ScrWeapons.NATIVE_NONE));
        Assertions.assertEquals(ADDED_DAMAGE, view.getDamageAmount(weaponId));
        Assertions.assertEquals(ADDED_SPLASH_RADIUS, view.getOuterSplashRadius(weaponId));
        Assertions.assertEquals(WeaponTargetFlags.AIR | WeaponTargetFlags.GROUND, view.getTargetFlags(weaponId));
        Assertions.assertEquals(0, view.getDamageAmount(GAUSS_RIFLE));
        Assertions.assertEquals(ADDED_DAMAGE, game.getTable(WeaponType.KIND).get(WeaponProperties.DAMAGE, weaponType));
        Assertions.assertEquals(weaponId, ScrNativeIds.toNativeWeapon(ScrNativeIds.fromNativeWeapon(weaponId)));
        Assertions.assertEquals(TypeRegistry.NO_INDEX, ScrNativeIds.fromNativeWeapon(ScrWeapons.NATIVE_NONE));

        // A unit type that names the added weapon keeps the native weapon id.
        gameUnits.set(UnitsDat.GROUND_WEAPON, MARINE, weaponId);

        Assertions.assertEquals(weaponId, gameUnits.get(UnitsDat.GROUND_WEAPON, MARINE));
        Assertions.assertEquals(weaponId, getNativeColumn(game, ScrDatKind.UNITS, UnitsDat.GROUND_WEAPON).get(MARINE));
        Assertions.assertThrows(IllegalStateException.class,
                                () -> added.addWeapon(new ScrAddedWeapon.Builder(new WeaponType(ScrContentIds.of("late")), 0, weapons).build()));
    }

    @Test
    void added_image_holds_its_own_overlay_offsets() throws IOException {
        DatTable images = createTable(ImagesDat.createSchema());
        ScrAddedImage plain = new ScrAddedImage.Builder(new VisualType(ScrContentIds.of("plain")), 0, images).build();
        ScrAddedImage image = new ScrAddedImage.Builder(new VisualType(ScrContentIds.of("with offsets")), 0, images)
                .setOverlayOffsets(ScrImageTypeView.OVERLAY_ATTACK, new int[][]{{0, 0}, {OVERLAY_X, OVERLAY_Y}})
                .build();
        int packed = image.getOverlayOffset(ScrImageTypeView.OVERLAY_ATTACK, 1, 0);

        Assertions.assertFalse(plain.hasOverlayOffsets(ScrImageTypeView.OVERLAY_ATTACK));
        Assertions.assertTrue(image.hasOverlayOffsets(ScrImageTypeView.OVERLAY_ATTACK));
        Assertions.assertFalse(image.hasOverlayOffsets(ScrImageTypeView.OVERLAY_SPECIAL));
        Assertions.assertEquals(OVERLAY_X, (short) packed);
        Assertions.assertEquals(OVERLAY_Y, packed >> Short.SIZE);
        Assertions.assertThrows(IllegalArgumentException.class, () -> image.getOverlayOffset(ScrImageTypeView.OVERLAY_ATTACK, 2, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> image.getOverlayOffset(ScrImageTypeView.OVERLAY_SPECIAL, 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new ScrAddedImage.Builder(new VisualType(ScrContentIds.of("odd")), 0, images)
                                        .setOverlayOffsets(ScrImageTypeView.OVERLAY_ATTACK, new int[][]{{0, 0}, {1}}));
    }
}
