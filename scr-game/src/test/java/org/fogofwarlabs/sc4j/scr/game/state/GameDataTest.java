package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.content.load.ScrContentImporter;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatBindingUtils;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UnitsDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.WeaponsDat;
import org.fogofwarlabs.sc4j.scr.data.format.image.ImageFileWriterUtils;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.constant.ImageIds;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Checks the loading of the installed game data and its game copies, game files, content registration and state snapshot.
 */
@RequiresInstallation
final class GameDataTest {
    /**
     * The number of units whose target acquisition range the loading changes.
     */
    private static final int CHANGED_RANGE_COUNT = 45;

    private static final int BYTE_MASK = 0xFF;

    /**
     * The elements past a field's end that the overrun check reads.
     */
    private static final int OVERRUN_ELEMENTS = 8;

    private static final int GAME_COPY_HIT_POINT_INCREASE = 256;
    private static final int SCENARIO_COPY_HIT_POINT_INCREASE = 512;

    /**
     * The canvas side of the frames a game file gives an image, and the position the game file gives a special overlay.
     */
    private static final int GAME_FILE_CANVAS = 8;
    private static final byte GAME_FILE_OVERLAY_X = 9;
    private static final byte GAME_FILE_OVERLAY_Y = -7;

    /**
     * The byte offset of the frame count in a special overlay file.
     */
    private static final int OVERLAY_FRAME_COUNT_OFFSET = 0;
    /**
     * The byte offset of the position count in a special overlay file.
     */
    private static final int OVERLAY_POSITION_COUNT_OFFSET = 4;
    /**
     * The byte offset of the frame offset DWORDs in a special overlay file.
     */
    private static final int OVERLAY_FRAME_OFFSETS_OFFSET = 8;
    /**
     * The bytes of one overlay position: the horizontal offset byte followed by the vertical offset byte.
     */
    private static final int OVERLAY_POSITION_SIZE = 2;
    /**
     * The frames and positions past the counts of a special overlay file that the overlay read check reads.
     */
    private static final int PAST_COUNT_READS = 2;
    /**
     * An image whose {@code images.dat} Special Overlay is {@code 0}: it has no special overlay file.
     */
    private static final int IMAGE_WITHOUT_SPECIAL_OVERLAY = 956;

    /**
     * The image whose damage-overlay count the snapshot checks write, and the written count: an odd count, which no installed damage overlay
     * gives.
     */
    private static final int WRITTEN_OVERLAY_IMAGE = 0;
    private static final int WRITTEN_OVERLAY_COUNT = 45;

    private static final @NotNull String TARGET_ACQUISITION_RANGE = "Target Acquisition Range";

    private static final @NotNull String HASH_ALGORITHM = "SHA-256";
    /**
     * The digests of the damage overlay counts of every image and of the initialized target acquisition ranges of every unit.
     */
    private static final @NotNull String DAMAGE_OVERLAY_COUNTS_HASH = "be5b5dce5c4c05a59e05dfba0e08eed8336709e570a4e9f3ec030dd7a6ddba4f";
    private static final @NotNull String TARGET_ACQUISITION_RANGES_HASH = "8612a62ef04f60071841e1a6a44146eb590ba5020bfb616064f90168f85a254e";

    private static void assertPropertyColumns(@NotNull ScrDatKind kind, @NotNull DatTable installed, @NotNull TypeTable<?> table) {
        for (String field : kind.getPropertyFields()) {
            IntColumn column = (IntColumn) table.getColumn(kind.getProperty(field));

            for (int element = 0; element < installed.getCount(field); element++) {
                Assertions.assertEquals(installed.get(field, element), column.get(element + kind.getFirstType(field)),
                                        kind + " " + field + "[" + element + "]");
            }
        }
    }

    private static void assertSameTable(@NotNull ScrDatKind kind, @NotNull DatTable installed, @NotNull DatTable copy) {
        for (String field : kind.getFields()) {
            int count = installed.getCount(field);

            for (int element = 0; element < count; element++) {
                Assertions.assertEquals(installed.get(field, element), copy.get(field, element), kind + " " + field + "[" + element + "]");
            }

            for (int element : new int[]{-1, count, count + 1, count + OVERRUN_ELEMENTS}) {
                Integer expected = readNativeElementOrNull(installed, field, element);

                if (expected != null) {
                    Assertions.assertEquals(expected, readNativeElementOrNull(copy, field, element), kind + " " + field + " overrun " + element);
                }
            }
        }

        for (int block = 0; block < installed.getBlockCount(); block++) {
            for (int offset = 0; offset < installed.getBlockSize(block); offset++) {
                Assertions.assertEquals(installed.readBlockByte(block, offset), copy.readBlockByte(block, offset),
                                        kind + " block " + block + "+" + offset);
            }
        }
    }

    private static @Nullable Integer readNativeElementOrNull(@NotNull DatTable table, @NotNull String field, int element) {
        try {
            return table.readNativeElement(field, element);
        } catch (UnsupportedOperationException | IndexOutOfBoundsException exception) {
            return null;
        }
    }

    /**
     * Writes the installed values of every DAT table into a content through tables bound over it, field by field.
     *
     * @param installed the installed game data whose tables are read
     * @param content   the content to write the values into
     */
    private static void writeInstalledValues(@NotNull GameData installed, @NotNull GameContent content) {
        DatTable[] tables = {
                installed.getUnits(), installed.getWeapons(), installed.getFlingy(), installed.getSprites(), installed.getImages(),
                installed.getUpgrades(), installed.getTechdata(), installed.getOrders(), installed.getSfxdata()
        };
        ScrDatKind[] kinds = {
                ScrDatKind.UNITS, ScrDatKind.WEAPONS, ScrDatKind.FLINGY, ScrDatKind.SPRITES, ScrDatKind.IMAGES,
                ScrDatKind.UPGRADES, ScrDatKind.TECHDATA, ScrDatKind.ORDERS, ScrDatKind.SOUNDS
        };

        for (int index = 0; index < tables.length; index++) {
            ScrDatBindingUtils.bind(kinds[index], content, tables[index]).copyValuesFrom(tables[index]);
        }
    }

    private static long hash(@NotNull GameContent content) {
        StateHash hash = new StateHash();

        content.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }


    @Test
    void image_damage_overlay_counts_match_native_table_hash() throws IOException, NoSuchAlgorithmException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            byte[] nativeCounts = new byte[ImagesDat.IMAGE_COUNT];

            for (int imageIndex = 0; imageIndex < nativeCounts.length; imageIndex++) {
                nativeCounts[imageIndex] = (byte) gameData.getImageDamageOverlayCount(imageIndex);

                Assertions.assertEquals(nativeCounts[imageIndex] & BYTE_MASK, gameData.getImageDamageOverlayCount(imageIndex));
            }

            Assertions.assertEquals(DAMAGE_OVERLAY_COUNTS_HASH,
                                    HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM).digest(nativeCounts)));
        }
    }

    @Test
    void load_should_initialize_target_acquisition_ranges_to_native_values() throws IOException, NoSuchAlgorithmException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.load(storage)) {
            DatTable rawUnits = UnitsDat.createSchema().parse(storage.readFile("arr/units.dat"));

            Assertions.assertEquals(0, rawUnits.get(TARGET_ACQUISITION_RANGE, 0));
            Assertions.assertEquals(4, gameData.getUnits().get(TARGET_ACQUISITION_RANGE, 0));
            Assertions.assertEquals(5, rawUnits.get(TARGET_ACQUISITION_RANGE, 3));
            Assertions.assertEquals(6, gameData.getUnits().get(TARGET_ACQUISITION_RANGE, 3));
            Assertions.assertEquals(8, rawUnits.get(TARGET_ACQUISITION_RANGE, 23));
            Assertions.assertEquals(7, gameData.getUnits().get(TARGET_ACQUISITION_RANGE, 23));
            Assertions.assertEquals(12, gameData.getUnits().get(TARGET_ACQUISITION_RANGE, 30));

            int changedRanges = 0;
            byte[] initializedRanges = new byte[UnitsDat.UNIT_COUNT];

            for (int unitIndex = 0; unitIndex < UnitsDat.UNIT_COUNT; unitIndex++) {
                initializedRanges[unitIndex] = (byte) gameData.getUnits().get(TARGET_ACQUISITION_RANGE, unitIndex);

                if (rawUnits.get(TARGET_ACQUISITION_RANGE, unitIndex) != gameData.getUnits().get(TARGET_ACQUISITION_RANGE, unitIndex)) {
                    changedRanges++;
                }
            }

            Assertions.assertEquals(CHANGED_RANGE_COUNT, changedRanges);
            Assertions.assertEquals(TARGET_ACQUISITION_RANGES_HASH,
                                    HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM).digest(initializedRanges)));
        }
    }

    @Test
    void grp_lookups_resolve_one_based_image_references_and_cache_files() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.load(storage)) {
            Assertions.assertEquals("unit/zerg/avenger.grp", gameData.getGrpPath(0));
            Assertions.assertEquals("unit/zerg/defiler.grp", gameData.getGrpPath(13));
            Assertions.assertTrue(gameData.getGrpFile(0).getFrameCount() > 0);
            Assertions.assertSame(gameData.getGrpFile(0), gameData.getGrpFile(0));
        }
    }

    @Test
    void get_image_special_overlay_offset_should_read_the_resource_bytes_past_the_frame_and_position_counts() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData gameData = GameData.load(storage)) {
            TblFile names = TblFile.parse(storage.readFile("arr/images.tbl"));
            int resourceIndex = gameData.getImages().get("Special Overlay", ImageIds.VESPENE_GEYSER);
            byte[] specialOverlay = storage.readFile("unit/" + names.getString(resourceIndex - 1).replace('\\', '/'));
            ByteBuffer contents = ByteBuffer.wrap(specialOverlay).order(ByteOrder.LITTLE_ENDIAN);
            int frameCount = contents.getInt(OVERLAY_FRAME_COUNT_OFFSET);
            int positionCount = contents.getInt(OVERLAY_POSITION_COUNT_OFFSET);
            int pastCountReads = 0;

            for (int frameIndex = 0; frameIndex <= frameCount + PAST_COUNT_READS; frameIndex++) {
                for (int positionIndex = 0; positionIndex <= positionCount + PAST_COUNT_READS; positionIndex++) {
                    long frameOffsetPosition = OVERLAY_FRAME_OFFSETS_OFFSET + (long) frameIndex * Integer.BYTES;
                    long position = frameOffsetPosition + Integer.BYTES > specialOverlay.length
                                    ? Long.MAX_VALUE
                                    : Integer.toUnsignedLong(contents.getInt((int) frameOffsetPosition) + positionIndex * OVERLAY_POSITION_SIZE);
                    int frame = frameIndex;
                    int overlay = positionIndex;

                    if (position + OVERLAY_POSITION_SIZE > specialOverlay.length) {
                        Assertions.assertThrows(IOException.class,
                                                () -> gameData.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, frame, overlay));
                        continue;
                    }

                    int coordinate = gameData.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, frameIndex, positionIndex);

                    Assertions.assertEquals(specialOverlay[(int) position], (short) coordinate);
                    Assertions.assertEquals(specialOverlay[(int) position + 1], (short) (coordinate >>> Short.SIZE));

                    if (frameIndex >= frameCount || positionIndex >= positionCount) {
                        pastCountReads++;
                    }
                }
            }

            Assertions.assertTrue(pastCountReads > 0, "A read past the counts stays inside the file.");

            Assertions.assertThrows(IOException.class, () -> gameData.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, -1, 0));
        }
    }

    @Test
    void get_image_special_overlay_offset_of_an_image_without_a_special_overlay_should_fail() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Assertions.assertEquals(0, gameData.getImages().get("Special Overlay", IMAGE_WITHOUT_SPECIAL_OVERLAY));
            Assertions.assertThrows(IOException.class, () -> gameData.getImageSpecialOverlayOffset(IMAGE_WITHOUT_SPECIAL_OVERLAY, 0, 0));
        }
    }

    @Test
    void game_copy_tables_hold_the_installed_values_in_the_native_layout() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameData copy = installed.createGameCopy();

            assertSameTable(ScrDatKind.UNITS, installed.getUnits(), copy.getUnits());
            assertSameTable(ScrDatKind.WEAPONS, installed.getWeapons(), copy.getWeapons());
            assertSameTable(ScrDatKind.FLINGY, installed.getFlingy(), copy.getFlingy());
            assertSameTable(ScrDatKind.SPRITES, installed.getSprites(), copy.getSprites());
            assertSameTable(ScrDatKind.IMAGES, installed.getImages(), copy.getImages());
            assertSameTable(ScrDatKind.UPGRADES, installed.getUpgrades(), copy.getUpgrades());
            assertSameTable(ScrDatKind.TECHDATA, installed.getTechdata(), copy.getTechdata());
            assertSameTable(ScrDatKind.ORDERS, installed.getOrders(), copy.getOrders());
            assertSameTable(ScrDatKind.SOUNDS, installed.getSfxdata(), copy.getSfxdata());
        }
    }

    @Test
    void game_copy_writes_reach_the_game_content_and_its_views() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameContent content = GameContent.create(installed.getGameDefinition().getContentDefinition(), ScrContentImporter.PLAYER_COUNT);
            GameData copy = installed.createGameCopy(content);
            TypeTable<UnitType> units = content.getTable(UnitType.KIND);
            IntProperty groundWeapon = (IntProperty) ScrDatKind.UNITS.getProperty(UnitsDat.GROUND_WEAPON);
            int marine = ScrUnitIds.TERRAN_MARINE;
            int hitPoints = installed.getUnitTypes().getHitPoints(marine);

            copy.getUnits().set(UnitsDat.HIT_POINTS, marine, hitPoints + GAME_COPY_HIT_POINT_INCREASE);
            copy.getUnits().set(UnitsDat.GROUND_WEAPON, marine, ScrWeapons.NATIVE_NONE);
            copy.getUnits().set(UnitsDat.FLAGS, marine, UnitTypeFlags.BUILDING);
            copy.getUnits().set(UnitsDat.GROUP_FLAGS, marine, UnitGroupFlags.ZERG);

            Assertions.assertEquals(hitPoints + GAME_COPY_HIT_POINT_INCREASE, units.get(UnitProperties.HIT_POINTS, ScrUnits.TERRAN_MARINE));
            Assertions.assertEquals(hitPoints + GAME_COPY_HIT_POINT_INCREASE, copy.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(ScrWeapons.NATIVE_NONE, units.get(groundWeapon, ScrUnits.TERRAN_MARINE));
            Assertions.assertEquals(ScrWeapons.NATIVE_NONE, copy.getUnitTypes().getGroundWeapon(marine));
            Assertions.assertTrue(units.has(UnitProperties.TAGS, ScrUnits.TERRAN_MARINE, UnitTag.STRUCTURE));
            Assertions.assertEquals(UnitTypeFlags.BUILDING, copy.getUnitTypes().getFlags(marine));
            Assertions.assertSame(ScrRaces.ZERG, units.get(UnitProperties.FACTION, ScrUnits.TERRAN_MARINE));
            Assertions.assertEquals(hitPoints, installed.getUnitTypes().getHitPoints(marine));
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> installed.createGameCopy(GameContent.create(new ContentRegistry().build(),
                                                                                      ScrContentImporter.PLAYER_COUNT)));
        }
    }

    @Test
    void game_definition_content_starts_with_the_installed_dat_values() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameContent content = GameContent.create(installed.getGameDefinition().getContentDefinition(), ScrContentImporter.PLAYER_COUNT);
            DatTable units = installed.getUnits();
            TypeTable<UnitType> unitTable = content.getTable(UnitType.KIND);

            Assertions.assertSame(installed.getGameDefinition(), installed.createGameCopy().getGameDefinition());

            assertPropertyColumns(ScrDatKind.UNITS, units, content.getTable(ScrDatKind.UNITS.getContentKind()));
            assertPropertyColumns(ScrDatKind.WEAPONS, installed.getWeapons(), content.getTable(ScrDatKind.WEAPONS.getContentKind()));
            assertPropertyColumns(ScrDatKind.FLINGY, installed.getFlingy(), content.getTable(ScrDatKind.FLINGY.getContentKind()));
            assertPropertyColumns(ScrDatKind.SPRITES, installed.getSprites(), content.getTable(ScrDatKind.SPRITES.getContentKind()));
            assertPropertyColumns(ScrDatKind.IMAGES, installed.getImages(), content.getTable(ScrDatKind.IMAGES.getContentKind()));
            assertPropertyColumns(ScrDatKind.UPGRADES, installed.getUpgrades(), content.getTable(ScrDatKind.UPGRADES.getContentKind()));
            assertPropertyColumns(ScrDatKind.TECHDATA, installed.getTechdata(), content.getTable(ScrDatKind.TECHDATA.getContentKind()));
            assertPropertyColumns(ScrDatKind.ORDERS, installed.getOrders(), content.getTable(ScrDatKind.ORDERS.getContentKind()));
            assertPropertyColumns(ScrDatKind.SOUNDS, installed.getSfxdata(), content.getTable(ScrDatKind.SOUNDS.getContentKind()));

            for (int type = 0; type < UnitsDat.UNIT_COUNT; type++) {
                UnitType unitType = ScrUnits.get(type);

                Assertions.assertEquals(units.get(UnitsDat.HIT_POINTS, type), unitTable.get(UnitProperties.HIT_POINTS, unitType));
                Assertions.assertEquals(units.get(UnitsDat.MINERAL_COST, type), unitTable.get(UnitProperties.COST, unitType, ScrResources.MINERALS));
                Assertions.assertEquals(units.get(UnitsDat.GAS_COST, type), unitTable.get(UnitProperties.COST, unitType, ScrResources.GAS));
                Assertions.assertEquals(units.get(UnitsDat.TARGET_ACQUISITION_RANGE, type),
                                        unitTable.get(UnitProperties.TARGET_ACQUISITION_RANGE, unitType));
                Assertions.assertEquals(units.get(UnitsDat.BUILD_TIME, type), unitTable.get(UnitProperties.BUILD_TIME, unitType));
            }
        }
    }

    @Test
    void game_and_scenario_copies_see_only_their_own_table_writes() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData installed = GameData.load(storage)) {
            int marine = ScrUnitIds.TERRAN_MARINE;
            int hitPoints = installed.getUnitTypes().getHitPoints(marine);
            GameData first = installed.createGameCopy();
            GameData second = installed.createGameCopy();

            first.getUnits().set(UnitsDat.HIT_POINTS, marine, hitPoints + GAME_COPY_HIT_POINT_INCREASE);

            Assertions.assertEquals(hitPoints + GAME_COPY_HIT_POINT_INCREASE, first.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(hitPoints, second.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(hitPoints, installed.getUnitTypes().getHitPoints(marine));

            int damage = installed.getWeaponTypes().getDamageAmount(0);
            GameData scenario = installed.createGameCopy();

            scenario.getUnits().set(UnitsDat.HIT_POINTS, marine, hitPoints + SCENARIO_COPY_HIT_POINT_INCREASE);
            scenario.getWeapons().set(WeaponsDat.DAMAGE_AMOUNT, 0, damage + 1);

            Assertions.assertEquals(hitPoints + SCENARIO_COPY_HIT_POINT_INCREASE, scenario.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(damage + 1, scenario.getWeaponTypes().getDamageAmount(0));
            Assertions.assertEquals(hitPoints, installed.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(damage, installed.getWeaponTypes().getDamageAmount(0));
            Assertions.assertEquals(hitPoints + GAME_COPY_HIT_POINT_INCREASE, first.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(damage, first.getWeaponTypes().getDamageAmount(0));
        }
    }

    @Test
    void create_game_copy_should_hold_the_content_that_the_installed_tables_write() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ContentDefinition definition = installed.getGameDefinition().getContentDefinition();
            GameContent copied = GameContent.create(definition, ScrContentImporter.PLAYER_COUNT);
            GameContent written = GameContent.create(definition, ScrContentImporter.PLAYER_COUNT);

            installed.createGameCopy(copied);
            writeInstalledValues(installed, written);

            Assertions.assertEquals(hash(written), hash(copied));
        }
    }

    @Test
    void create_game_copy_should_start_with_the_base_values_when_the_base_is_a_game_copy() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            int marine = ScrUnitIds.TERRAN_MARINE;
            int hitPoints = installed.getUnitTypes().getHitPoints(marine);
            GameData game = installed.createGameCopy();

            game.getUnits().set(UnitsDat.HIT_POINTS, marine, hitPoints + GAME_COPY_HIT_POINT_INCREASE);

            GameData copy = game.createGameCopy();

            Assertions.assertEquals(hitPoints + GAME_COPY_HIT_POINT_INCREASE, copy.getUnitTypes().getHitPoints(marine));
            Assertions.assertEquals(hitPoints, installed.createGameCopy().getUnitTypes().getHitPoints(marine));
        }
    }

    @Test
    void put_game_file_should_give_one_game_copy_its_own_frames_and_overlay_positions() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
             GameData installed = GameData.load(storage)) {
            GameData first = installed.createGameCopy();
            GameData second = installed.createGameCopy();
            int sprite = installed.getFlingyTypes().getSprite(installed.getUnitTypes().getFlingyType(ScrUnitIds.TERRAN_MARINE));
            int marine = installed.getSpriteTypes().getImage(sprite);
            String framesPath = installed.getFramesPath(marine);
            int installedFrames = installed.getGrpFile(marine).getFrameCount();
            byte[] frames = ImageFileWriterUtils.encodeGrp(GAME_FILE_CANVAS, GAME_FILE_CANVAS, List.of(new byte[GAME_FILE_CANVAS * GAME_FILE_CANVAS]));

            Assertions.assertEquals(installed.getGrpPath(marine), framesPath);

            first.putGameFile(framesPath, frames);

            Assertions.assertEquals(1, first.getGrpFile(marine).getFrameCount());
            Assertions.assertEquals(GAME_FILE_CANVAS, first.getGrpFile(marine).getWidth());
            Assertions.assertEquals(installedFrames, second.getGrpFile(marine).getFrameCount(), "another game reads the installed frames");
            Assertions.assertEquals(installedFrames, installed.getGrpFile(marine).getFrameCount());
            Assertions.assertThrows(IllegalStateException.class, () -> installed.putGameFile(framesPath, frames));

            TblFile names = TblFile.parse(storage.readFile("arr/images.tbl"));
            int resourceIndex = installed.getImages().get("Special Overlay", ImageIds.VESPENE_GEYSER);
            String overlayPath = "unit/" + names.getString(resourceIndex - 1).replace('\\', '/');
            byte[] overlay = storage.readFile(overlayPath);
            int frameOffset = ByteBuffer.wrap(overlay).order(ByteOrder.LITTLE_ENDIAN).getInt(OVERLAY_FRAME_OFFSETS_OFFSET);
            int nativeOffset = second.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, 0, 0);

            overlay[frameOffset]     = GAME_FILE_OVERLAY_X;
            overlay[frameOffset + 1] = GAME_FILE_OVERLAY_Y;
            first.putGameFile(overlayPath, overlay);

            int gameOffset = first.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, 0, 0);

            Assertions.assertEquals(GAME_FILE_OVERLAY_X, (short) gameOffset);
            Assertions.assertEquals(GAME_FILE_OVERLAY_Y, (short) (gameOffset >>> Short.SIZE));
            Assertions.assertEquals(nativeOffset, second.getImageSpecialOverlayOffset(ImageIds.VESPENE_GEYSER, 0, 0));
        }
    }

    @Test
    void register_content_should_bind_the_games_to_the_definition_built_from_it() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameDefinition.Builder builder = Game.register(new GameDefinition.Builder());

            installed.registerContent(builder);

            Assertions.assertThrows(IllegalStateException.class, installed::getGameDefinition);
            Assertions.assertThrows(IllegalStateException.class, () -> installed.registerContent(Game.register(new GameDefinition.Builder())));
            Assertions.assertTrue(installed.getAddedGraphics().isFrozen());

            GameDefinition definition = builder.build();
            GameDefinition other = Game.register(new GameDefinition.Builder()).build();

            installed.setGameDefinition(definition);
            installed.setGameDefinition(definition);

            Assertions.assertSame(definition, installed.getGameDefinition());
            Assertions.assertSame(definition, installed.createGameCopy().getGameDefinition());
            Assertions.assertSame(installed.getIscriptLibrary(), definition.getContentDefinition().getAnimations());
            Assertions.assertEquals(ImagesDat.IMAGE_COUNT, definition.getContentDefinition().getTypes(VisualType.KIND).getCount());
            Assertions.assertThrows(IllegalStateException.class, () -> installed.setGameDefinition(other));
        }
    }

    @Test
    void set_game_definition_should_refuse_a_definition_without_the_registered_content() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameDefinition other = Game.register(new GameDefinition.Builder()).build();

            installed.registerContent(Game.register(new GameDefinition.Builder()));

            Assertions.assertThrows(IllegalArgumentException.class, () -> installed.setGameDefinition(other));
        }
    }

    @Test
    void get_game_definition_should_name_a_loadable_sprite_sheet_for_every_installed_image() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            ContentDefinition content = GameData.load(storage).getGameDefinition().getContentDefinition();

            for (int image = 0; image < ImagesDat.IMAGE_COUNT; image++) {
                VisualType type = content.getTypes(VisualType.KIND).get(image);
                String sheetName = content.getDefinition(type).get(VisualProperties.SPRITE_SHEET);

                Assertions.assertNotNull(sheetName, "image " + image);

                SpriteSheet sheet = resources.load(ResourceTypes.SPRITE_SHEET, VisualProperties.getSpriteSheetKey(type, sheetName));

                Assertions.assertTrue(sheet.getFrameCount() > 0, "image " + image);
            }
        }
    }

    @Test
    void read_snapshot_should_restore_the_written_damage_overlay_counts_or_read_through_to_the_installed_data() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            GameData written = installed.createGameCopy();
            GameData target = installed.createGameCopy();
            int installedCount = installed.getImageDamageOverlayCount(WRITTEN_OVERLAY_IMAGE);

            written.setImageDamageOverlayCount(WRITTEN_OVERLAY_IMAGE, WRITTEN_OVERLAY_COUNT);

            SystemSnapshotScenario.copySnapshot(written, target);

            Assertions.assertEquals(WRITTEN_OVERLAY_COUNT, target.getImageDamageOverlayCount(WRITTEN_OVERLAY_IMAGE));

            SystemSnapshotScenario.copySnapshot(installed.createGameCopy(), target);

            Assertions.assertEquals(installedCount, target.getImageDamageOverlayCount(WRITTEN_OVERLAY_IMAGE));
            Assertions.assertThrows(IllegalStateException.class, () -> SystemSnapshotScenario.captureSnapshot(installed));
        }
    }

    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData installed = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(installed, Game::requireGameData, target -> {
                target.getGame().requireGameData().setImageDamageOverlayCount(WRITTEN_OVERLAY_IMAGE, WRITTEN_OVERLAY_COUNT);
            });
        }
    }
}
