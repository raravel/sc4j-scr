package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the file, asset, image and tileset palette key names of {@link ScrResourceKeys}.
 */
final class ScrResourceKeysTest {
    private static final @NotNull String CURSOR = "cursor/arrow.dds.grp";
    private static final @NotNull String CARBOT_SKIN = "Carbot";
    private static final @NotNull String KOREAN = "koKR";
    private static final int JUNGLE_TILESET = 4;

    @Test
    void of_file_should_hold_a_path_that_is_not_a_valid_key_as_hexadecimal_digits() {
        String path = "webui/dist/lib/fonts/Nimbus(BlizzardGlobal).ttf";
        ResourceKey key = ScrResourceKeys.ofFile(path);

        Assertions.assertEquals(ScrResourceKeys.FILE_PREFIX + "tileset/jungle.cv5", ScrResourceKeys.ofFile("tileset/jungle.cv5").getName());
        Assertions.assertTrue(key.getName().startsWith(ScrResourceKeys.ENCODED_FILE_PREFIX), key.getName());
        Assertions.assertEquals(path, ScrResourceKeys.decodePath(key.getName().substring(ScrResourceKeys.ENCODED_FILE_PREFIX.length())));
        Assertions.assertNull(ScrResourceKeys.decodePath("4"));
        Assertions.assertNull(ScrResourceKeys.decodePath("zz"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScrResourceKeys.ofFile(""));
    }

    @Test
    void of_asset_should_name_the_quality_skin_and_locale_of_the_asset() {
        String encodedPath = "glue/title (1).dds";
        ResourceKey encoded = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD2, null, KOREAN, encodedPath);
        String encodedHead = ScrResourceKeys.ENCODED_ASSET_PREFIX + "HD2/" + ScrResourceKeys.STANDARD_SKIN + "/" + KOREAN + "/";
        String unlocalizedName = ScrResourceKeys.ASSET_PREFIX + "SD/" + ScrResourceKeys.STANDARD_SKIN + "/" +
                                 ScrResourceKeys.UNLOCALIZED + "/" + CURSOR;

        Assertions.assertEquals(unlocalizedName, ScrResourceKeys.ofAsset(AssetResolver.AssetSet.SD, CARBOT_SKIN, "cursor\\arrow.dds.grp").getName());
        Assertions.assertEquals(ScrResourceKeys.ASSET_PREFIX + "HD/" + CARBOT_SKIN + "/" + KOREAN + "/" + CURSOR,
                                ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD, CARBOT_SKIN, KOREAN, CURSOR).getName());
        Assertions.assertTrue(encoded.getName().startsWith(encodedHead), encoded.getName());
        Assertions.assertEquals(encodedPath, ScrResourceKeys.decodePath(encoded.getName().substring(encodedHead.length())));
    }

    @Test
    void to_image_file_path_should_place_the_image_name_below_the_unit_folder() {
        Assertions.assertEquals("unit/terran/marine.grp", ScrResourceKeys.toImageFilePath("terran\\marine.grp"));
        Assertions.assertEquals("unit/thingy/tbangs.lo", ScrResourceKeys.toImageFilePath("thingy/tbangs.lo"));
    }

    @Test
    void get_tileset_palette_path_should_name_the_wpe_file_that_the_tileset_palette_key_holds() {
        Assertions.assertEquals("tileset/jungle.wpe", ScrResourceKeys.getTilesetPalettePath(JUNGLE_TILESET));
        Assertions.assertEquals("tileset/twilight.wpe", ScrResourceKeys.getTilesetPalettePath(TerrainTileset.TILESET_COUNT - 1));
        Assertions.assertEquals(ScrResourceKeys.ofPalette("tileset/jungle.wpe"), ScrResourceKeys.ofTilesetPalette(JUNGLE_TILESET));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScrResourceKeys.getTilesetPalettePath(TerrainTileset.TILESET_COUNT));
    }
}
