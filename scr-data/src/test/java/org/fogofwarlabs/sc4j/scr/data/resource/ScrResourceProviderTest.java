package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormatRegistry;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogFormat;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * Checks the installed resources {@link ScrResourceProvider} loads and contains: sprite and texture sheets, tilesets, fonts, dialogs and files.
 */
@RequiresInstallation
final class ScrResourceProviderTest {
    private static final @NotNull String @NotNull [] TILESETS = {
            "badlands", "platform", "install", "ashworld", "jungle", "desert", "ice", "twilight"
    };
    private static final @NotNull String @NotNull [] FONTS = {
            "font8", "font10", "font14", "font16", "font16x"
    };
    private static final @NotNull String @NotNull [] CONSOLE_DIALOGS = {
            "statbtnt", "statdata", "statres", "statport", "minimap", "stat_f10", "allyfltr", "msgfltr"
    };

    /**
     * The Marine image.
     */
    private static final int MARINE_IMAGE = 239;
    /**
     * The number of the Marine's HD anim file.
     */
    private static final @NotNull String MARINE_IMAGE_FILE = "239";
    private static final @NotNull String MARINE_GRP = "unit/terran/marine.grp";
    private static final @NotNull String CARBOT_SKIN = "Carbot";
    private static final @NotNull String UNKNOWN_SKIN = "NoSuchSkin";

    private static final @NotNull String JUNGLE_TILESET = "jungle";
    private static final @NotNull String MISSION_TABLE = "arr/mapdata.tbl";
    private static final @NotNull String IMAGES_DAT = "arr/images.dat";
    private static final @NotNull String ARROW_CURSOR = "cursor/arrow.dds.grp";

    private static final @NotNull String ASSET_LOCALE = "enUS";
    private static final @NotNull String KOREAN_LOCALE = "koKR";

    private static void assertSameControls(@NotNull List<ControlDefinition> expected, @NotNull List<ControlDefinition> actual, @NotNull String name) {
        Assertions.assertEquals(expected.size(), actual.size(), name);

        for (int index = 0; index < expected.size(); index++) {
            ControlDefinition stored = expected.get(index);
            ControlDefinition provided = actual.get(index);

            Assertions.assertEquals(stored.getId(), provided.getId(), name);
            Assertions.assertSame(stored.getKind(), provided.getKind(), name);
            Assertions.assertEquals(stored.getX(), provided.getX(), name);
            Assertions.assertEquals(stored.getY(), provided.getY(), name);
            Assertions.assertEquals(stored.getWidth(), provided.getWidth(), name);
            Assertions.assertEquals(stored.getHeight(), provided.getHeight(), name);
            Assertions.assertEquals(stored.getText(), provided.getText(), name);
            assertSameControls(stored.getChildren(), provided.getChildren(), name);
        }
    }

    private static void assertSheet(@NotNull GrpFile file, @NotNull SpriteSheet sheet, @NotNull String path) throws IOException {
        Assertions.assertEquals(file.getFrameCount(), sheet.getFrameCount(), path);
        Assertions.assertEquals(file.getWidth(), sheet.getWidth(), path);
        Assertions.assertEquals(file.getHeight(), sheet.getHeight(), path);

        for (int frameIndex = 0; frameIndex < file.getFrameCount(); frameIndex++) {
            GrpFile.Frame frame = file.decodeFrame(frameIndex);
            SpriteFrame stored = sheet.getFrame(frameIndex);

            Assertions.assertEquals(frame.getXOffset(), stored.getX(), path);
            Assertions.assertEquals(frame.getYOffset(), stored.getY(), path);
            Assertions.assertEquals(frame.getFrameWidth(), stored.getWidth(), path);
            Assertions.assertEquals(frame.getFrameHeight(), stored.getHeight(), path);

            for (int pixel = 0; pixel < frame.getPixels().length; pixel++) {
                int column = pixel % frame.getWidth() - stored.getX();
                int row = pixel / frame.getWidth() - stored.getY();
                boolean inside = column >= 0 && row >= 0 && column < stored.getWidth() && row < stored.getHeight();
                int value = inside ? sheet.getColor().getValue(stored.getPixelOffset() + row * stored.getWidth() + column) : 0;

                Assertions.assertEquals(frame.getPixels()[pixel] & 0xFF, value, path);
                Assertions.assertEquals(frame.getCoverage()[pixel] != 0, value != 0, path);
            }
        }
    }


    @Test
    void grp_sheets_match_the_decoded_frames_of_every_unit_grp() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            int grpFiles = 0;

            for (String path : storage.getFileNames()) {
                if (path.startsWith("unit/") && path.endsWith(".grp") && !path.endsWith(".dds.grp") && storage.isLocallyAvailable(path)) {
                    assertSheet(GrpFile.parse(storage.readFile(path)), provider.load(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofGrp(path)), path);
                    grpFiles++;
                }
            }

            Assertions.assertTrue(grpFiles > 500, "GRP files " + grpFiles);
            Assertions.assertThrows(ResourceNotFoundException.class,
                                    () -> provider.load(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofImage(ImagesDat.IMAGE_COUNT)));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofImage(0)));
        }
    }

    @Test
    void files_read_the_storage_and_assets_the_first_available_candidate_of_their_quality() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            RawFile images = provider.load(ResourceTypes.FILE, ScrResourceKeys.ofFile(IMAGES_DAT));
            RawFile cursor = provider.load(ResourceTypes.FILE, ScrResourceKeys.ofAsset(AssetResolver.AssetSet.SD, null, ARROW_CURSOR));
            ResourceKey missingAsset = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD, null, "cursor/none.dds");
            AssetResolver resolver = new AssetResolver(storage, AssetResolver.AssetSet.SD, "", ASSET_LOCALE);

            Assertions.assertEquals(ByteBuffer.wrap(storage.readFile(IMAGES_DAT)), images.getContentBuffer());
            Assertions.assertArrayEquals(storage.readFile(IMAGES_DAT), provider.readFile(IMAGES_DAT));
            Assertions.assertEquals(IMAGES_DAT, images.getLocation());
            Assertions.assertEquals(ByteBuffer.wrap(resolver.read(ARROW_CURSOR)), cursor.getContentBuffer());
            Assertions.assertEquals(resolver.resolve(ARROW_CURSOR), cursor.getLocation());
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(ResourceTypes.FILE, ScrResourceKeys.ofFile("arr/none.dat")));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(ResourceTypes.FILE, missingAsset));
        }
    }

    @Test
    void file_reads_and_checks_match_the_raw_files_without_reading_missing_ones() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            ResourceKey cursor = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.SD, null, ARROW_CURSOR);
            ResourceKey localizedCursor = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.SD, null, KOREAN_LOCALE, ARROW_CURSOR);
            ResourceKey missingFile = ScrResourceKeys.ofFile("arr/none.dat");
            ResourceKey missingAsset = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD, null, "cursor/none.dds");
            AssetResolver localized = new AssetResolver(storage, AssetResolver.AssetSet.SD, "", KOREAN_LOCALE);
            String encodedPath = storage.getFileNames().stream()
                                        .filter(path -> path.indexOf('(') >= 0 && storage.isLocallyAvailable(path))
                                        .findFirst()
                                        .orElseThrow();
            ResourceKey encodedFile = ScrResourceKeys.ofFile(encodedPath);

            Assertions.assertTrue(provider.containsFile(IMAGES_DAT));
            Assertions.assertTrue(provider.containsFile(cursor));
            Assertions.assertFalse(provider.containsFile(missingFile));
            Assertions.assertFalse(provider.containsFile(missingAsset));
            Assertions.assertFalse(provider.containsFile(ScrResourceKeys.ofImage(0)));
            Assertions.assertEquals(ByteBuffer.wrap(provider.readFile(cursor)), provider.load(ResourceTypes.FILE, cursor).getContentBuffer());
            Assertions.assertArrayEquals(provider.readFile(cursor), provider.findFile(cursor));
            Assertions.assertArrayEquals(localized.readLocalized(ARROW_CURSOR), provider.readFile(localizedCursor));
            Assertions.assertArrayEquals(storage.readFile(encodedPath), provider.readFile(encodedFile), encodedPath);
            Assertions.assertEquals(encodedPath, provider.load(ResourceTypes.FILE, encodedFile).getLocation());
            Assertions.assertNull(provider.findFile(missingFile));
            Assertions.assertNull(provider.findFile(missingAsset));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.readFile(missingFile));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.readFile(missingAsset));
        }
    }

    @Test
    void contains_should_answer_from_the_index_for_the_keys_that_load_has() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            ResourceKey unknownSkinTexture = ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, UNKNOWN_SKIN, MARINE_IMAGE);

            Assertions.assertTrue(provider.contains(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofGrp(MARINE_GRP)));
            Assertions.assertTrue(provider.contains(ResourceTypes.TEXTURE_SHEET,
                                                    ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, null, MARINE_IMAGE)));
            Assertions.assertTrue(provider.contains(ResourceTypes.TEXTURE_SHEET,
                                                    ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD2, null, MARINE_IMAGE)));
            Assertions.assertTrue(provider.contains(ResourceTypes.TEXTURE_SHEET,
                                                    ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, CARBOT_SKIN, MARINE_IMAGE)));
            Assertions.assertTrue(provider.contains(ResourceTypes.PALETTE, ScrResourceKeys.ofPalette("tileset/" + JUNGLE_TILESET + ".wpe")));
            Assertions.assertTrue(provider.contains(ResourceTypes.TILE_GRAPHICS, ScrResourceKeys.ofTileset(JUNGLE_TILESET)));
            Assertions.assertTrue(provider.contains(ResourceTypes.STRING_TABLE, ScrResourceKeys.ofTable(MISSION_TABLE)));
            Assertions.assertTrue(provider.contains(ResourceTypes.FONT, ScrResourceKeys.ofFont(FONTS[0])));
            Assertions.assertTrue(provider.contains(ResourceTypes.FILE, ScrResourceKeys.ofFile(IMAGES_DAT)));
            Assertions.assertTrue(provider.contains(ResourceTypes.FILE, ScrResourceKeys.ofAsset(AssetResolver.AssetSet.SD, null, ARROW_CURSOR)));
            Assertions.assertTrue(provider.contains(ResourceTypes.FILE, ScrResourceKeys.ofDialog(CONSOLE_DIALOGS[0])));
            Assertions.assertTrue(provider.contains(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, null)));
            Assertions.assertTrue(provider.contains(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, CARBOT_SKIN)));

            Assertions.assertFalse(provider.contains(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofImage(0)));
            Assertions.assertFalse(provider.contains(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofGrp("unit/terran/none.grp")));
            Assertions.assertFalse(provider.contains(ResourceTypes.TEXTURE_SHEET,
                                                     ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, null, ImagesDat.IMAGE_COUNT + 1)));
            Assertions.assertFalse(provider.contains(ResourceTypes.TEXTURE_SHEET, unknownSkinTexture));
            Assertions.assertFalse(provider.contains(ResourceTypes.TEXTURE_SHEET, ScrResourceKeys.ofImage(MARINE_IMAGE)));
            Assertions.assertFalse(provider.contains(ResourceTypes.PALETTE, ScrResourceKeys.ofPalette("tileset/none.wpe")));
            Assertions.assertFalse(provider.contains(ResourceTypes.TILE_GRAPHICS, ScrResourceKeys.ofTileset("none")));
            Assertions.assertFalse(provider.contains(ResourceTypes.STRING_TABLE, ScrResourceKeys.ofTable("arr/none.tbl")));
            Assertions.assertFalse(provider.contains(ResourceTypes.FONT, ScrResourceKeys.ofFont("none")));
            Assertions.assertFalse(provider.contains(ResourceTypes.FILE, ScrResourceKeys.ofDialog("noSuchDialog")));
            Assertions.assertFalse(provider.contains(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.SD, null)));
            Assertions.assertFalse(provider.contains(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, UNKNOWN_SKIN)));
            Assertions.assertFalse(provider.contains(ResourceTypes.SOUND, ScrResourceKeys.ofFile(IMAGES_DAT)));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(ResourceTypes.TEXTURE_SHEET, unknownSkinTexture));
            Assertions.assertThrows(ResourceNotFoundException.class,
                                    () -> provider.load(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, UNKNOWN_SKIN)));
        }
    }

    @Test
    void tilesets_fonts_and_dialogs_import() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            int dialogs = 0;

            for (String tileset : TILESETS) {
                TileGraphics graphics = provider.load(ResourceTypes.TILE_GRAPHICS, ScrResourceKeys.ofTileset(tileset));

                Assertions.assertEquals(storage.readFile("tileset/" + tileset + ".vx4ex").length / 64, graphics.getTileCount(), tileset);

                Palette palette = provider.load(ResourceTypes.PALETTE, ScrResourceKeys.ofPalette("tileset/" + tileset + ".wpe"));

                Assertions.assertEquals(256, palette.getSize(), tileset);
            }

            for (String font : FONTS) {
                FontFace face = provider.load(ResourceTypes.FONT, ScrResourceKeys.ofFont(font));
                FontGlyph letter = face.findGlyph('A');

                Assertions.assertNotNull(letter, font);
                Assertions.assertTrue(letter.getWidth() > 0 && face.getLineHeight() >= letter.getHeight(), font);
                Assertions.assertNotNull(face.findGlyph('\t'), font);
            }

            DialogFormatRegistry formats = DialogFormatRegistry.createStandard();
            ControlKindRegistry kinds = ScrControlKinds.createRegistry();

            formats.register(new ScrDialogFormat());

            for (String path : storage.getFileNames()) {
                if (path.startsWith("SD/rez/") && path.endsWith(".ui.json") && storage.isLocallyAvailable(path)) {
                    String name = path.substring("SD/rez/".length(), path.length() - ".ui.json".length());
                    RawFile file = provider.load(ResourceTypes.FILE, ResourceKey.of(ScrResourceKeys.DIALOG_PREFIX + name));
                    DialogDefinition definition = formats.read(file, name, kinds);

                    Assertions.assertNotNull(definition.getName(), path);

                    dialogs++;
                }
            }

            DialogDefinition main = formats.read(provider.load(ResourceTypes.FILE, ScrResourceKeys.ofDialog("gluMain")), "gluMain", kinds);

            Assertions.assertTrue(dialogs > 100, "dialogs " + dialogs);
            Assertions.assertFalse(main.getControls().isEmpty());
            Assertions.assertTrue(main.getControls().stream().anyMatch(control -> ScrDialogControlUtils.hasFlag(control, "WS_VISIBLE")));
            Assertions.assertThrows(ResourceNotFoundException.class,
                                    () -> provider.load(ResourceTypes.FILE, ScrResourceKeys.ofDialog("noSuchDialog")));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(ResourceTypes.SOUND, ScrResourceKeys.ofDialog("gluMain")));
        }
    }

    @Test
    void read_dialog_should_return_the_same_definition_as_the_format_reads_from_the_storage() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);

            for (String name : CONSOLE_DIALOGS) {
                String path = ScrDialogImportUtils.getPath(name);
                RawFile file = RawFile.ofOwnedContents(path, storage.readFile(path));
                DialogDefinition stored = new ScrDialogFormat().read(file, name, ScrControlKinds.createRegistry());
                DialogDefinition provided = provider.readDialog(name);

                Assertions.assertEquals(stored.getName(), provided.getName(), name);
                Assertions.assertEquals(stored.getWidth(), provided.getWidth(), name);
                Assertions.assertEquals(stored.getHeight(), provided.getHeight(), name);
                assertSameControls(stored.getControls(), provided.getControls(), name);
            }
        }
    }

    @Test
    void texture_sheets_hold_the_compressed_layers_of_the_hd_anims_of_each_quality_and_skin() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider provider = ScrResourceProvider.borrow(storage);
            TextureSheet hd = provider.load(ResourceTypes.TEXTURE_SHEET, ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, null, MARINE_IMAGE));
            TextureSheet half = provider.load(ResourceTypes.TEXTURE_SHEET, ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD2, null, MARINE_IMAGE));
            TextureSheet skinned = provider.load(ResourceTypes.TEXTURE_SHEET,
                                                 ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, CARBOT_SKIN, MARINE_IMAGE));
            CompressedTexture diffuse = hd.findLayer("diffuse");
            AnimFile file = AnimFile.parse(storage.readFile("anim/main_" + MARINE_IMAGE_FILE + ".anim"));
            DdsFile expected = file.getEntry(0).getLayerTexture(file.findLayer("diffuse"));

            Assertions.assertNotNull(diffuse);
            Assertions.assertNotNull(expected);
            Assertions.assertEquals(1, hd.getUnitsPerTexel());
            Assertions.assertEquals(2, half.getUnitsPerTexel());
            Assertions.assertEquals(file.getEntry(0).getFrameCount(), hd.getFrameCount());
            Assertions.assertEquals(file.getEntry(0).getFrameX(1), hd.getFrame(1).getTextureX());
            Assertions.assertEquals(CompressionFormat.BC3, diffuse.getFormat());
            Assertions.assertTrue(hd.getLayerNames().contains("teamcolor"));
            Assertions.assertNotNull(skinned.findLayer("diffuse"));

            ByteBuffer blocks = ByteBuffer.allocate(diffuse.getLevelSize(0));

            diffuse.copyLevel(0, blocks);

            Assertions.assertArrayEquals(expected.decodeRgba(),
                                         DdsFile.decodeBlocks(DdsFile.Format.DXT5, diffuse.getWidth(), diffuse.getHeight(), blocks.array(), 0));
            Assertions.assertSame(provider.load(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, null)),
                                  provider.load(ScrResourceTypes.SKIN, ScrResourceKeys.ofSkin(AssetResolver.AssetSet.HD, null)));
            Assertions.assertThrows(ResourceNotFoundException.class,
                                    () -> provider.load(ResourceTypes.TEXTURE_SHEET,
                                                        ScrResourceKeys.ofTexture(AssetResolver.AssetSet.HD, null, ImagesDat.IMAGE_COUNT + 1)));
            Assertions.assertThrows(ResourceNotFoundException.class,
                                    () -> provider.load(ResourceTypes.TEXTURE_SHEET, ScrResourceKeys.ofImage(MARINE_IMAGE)));
        }
    }
}
