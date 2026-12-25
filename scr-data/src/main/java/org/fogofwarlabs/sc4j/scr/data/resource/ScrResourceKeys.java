package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Creates the resource keys of the {@link ScrResourceProvider}. A key is a prefix naming how the resource is imported,
 * followed by a CASC path or a name:
 * <ul>
 *     <li>{@value #IMAGE_PREFIX}{@code <imageId>}: the SD sprite sheet of an added image with mod frames ({@link ScrModGraphics}); an added
 *     image without frames names its base image's GRP key through {@code VisualProperties.SPRITE_SHEET};</li>
 *     <li>{@value #GRP_PREFIX}{@code <path>}: the sprite sheet of a GRP file;</li>
 *     <li>{@value #PCX_PREFIX}{@code <path>}: the one-frame sprite sheet of an indexed PCX picture;</li>
 *     <li>{@value #PALETTE_PREFIX}{@code <path>}: the palette of a {@code .wpe} file;</li>
 *     <li>{@value #TILESET_PREFIX}{@code <name>}: the megatile pictures of {@code tileset/<name>};</li>
 *     <li>{@value #TABLE_PREFIX}{@code <path>}: the strings of a {@code .tbl} file;</li>
 *     <li>{@value #FONT_PREFIX}{@code <name>}: the game font {@code font/<name>.fnt};</li>
 *     <li>{@value #DIALOG_PREFIX}{@code <name>}: the interface file {@code SD/rez/<name>.ui.json};</li>
 *     <li>{@value #FILE_PREFIX}{@code <path>}: the contents of a file of the storage;</li>
 *     <li>{@value #ASSET_PREFIX}{@code <quality>/<skin>/<locale>/<path>}: the contents of an asset of a graphics mode ({@code SD}, {@code HD} or
 *     {@code HD2}), skin ({@value #STANDARD_SKIN} for the default assets) and locale ({@value #UNLOCALIZED} for the unlocalized candidates
 *     only), its first locally available candidate;</li>
 *     <li>{@value #TEXTURE_PREFIX}{@code <quality>/<skin>/<imageId>}: the HD texture sheet of an image in a graphics mode
 *     ({@code HD} or {@code HD2}) and skin ({@value #STANDARD_SKIN} for the default anims);</li>
 *     <li>{@value #SKIN_PREFIX}{@code <quality>/<skin>}: the HD skin of a graphics mode ({@code HD} or {@code HD2}), {@value #STANDARD_SKIN} for
 *     the default anims.</li>
 * </ul>
 * A file or asset path that is not a valid key, such as one with parentheses, is held as the hexadecimal digits of its UTF-8 bytes after
 * {@value #ENCODED_FILE_PREFIX} or after {@value #ENCODED_ASSET_PREFIX}{@code <quality>/<skin>/<locale>/}.
 */
public final class ScrResourceKeys {
    /**
     * The prefix of an image key.
     */
    public static final @NotNull String IMAGE_PREFIX = "image/";
    /**
     * The prefix of a GRP sprite sheet key.
     */
    public static final @NotNull String GRP_PREFIX = "grp/";
    /**
     * The prefix of a PCX sprite sheet key.
     */
    public static final @NotNull String PCX_PREFIX = "pcx/";
    /**
     * The prefix of a palette key.
     */
    public static final @NotNull String PALETTE_PREFIX = "palette/";
    /**
     * The prefix of a tileset key.
     */
    public static final @NotNull String TILESET_PREFIX = "tileset/";
    /**
     * The prefix of a string table key.
     */
    public static final @NotNull String TABLE_PREFIX = "tbl/";
    /**
     * The prefix of a font key.
     */
    public static final @NotNull String FONT_PREFIX = "font/";
    /**
     * The prefix of a dialog key.
     */
    public static final @NotNull String DIALOG_PREFIX = "dialog/";
    /**
     * The prefix of a file key.
     */
    public static final @NotNull String FILE_PREFIX = "file/";
    /**
     * The prefix of a file key whose path is held as hexadecimal digits.
     */
    public static final @NotNull String ENCODED_FILE_PREFIX = "encoded-file/";
    /**
     * The prefix of an asset key.
     */
    public static final @NotNull String ASSET_PREFIX = "asset/";
    /**
     * The prefix of an asset key whose path is held as hexadecimal digits.
     */
    public static final @NotNull String ENCODED_ASSET_PREFIX = "encoded-asset/";
    /**
     * The prefix of an HD texture sheet key.
     */
    public static final @NotNull String TEXTURE_PREFIX = "texture/";
    /**
     * The prefix of an HD skin key.
     */
    public static final @NotNull String SKIN_PREFIX = "skin/";

    /**
     * The skin segment of a texture sheet, skin or asset key without a skin.
     */
    public static final @NotNull String STANDARD_SKIN = "standard";
    /**
     * The locale segment of an asset key that resolves the unlocalized candidates only.
     */
    public static final @NotNull String UNLOCALIZED = "unlocalized";

    /**
     * The folder of the files that the {@code images.tbl} strings name.
     */
    private static final @NotNull String IMAGE_FILE_FOLDER = "unit/";
    /**
     * The folder of the tileset files.
     */
    private static final @NotNull String TILESET_FOLDER = "tileset/";
    /**
     * The extension of a tileset's palette file.
     */
    private static final @NotNull String PALETTE_EXTENSION = ".wpe";
    /**
     * The folder separator of a native path that an asset key and an image file path replace with {@link ResourceKey#SEGMENT_SEPARATOR}.
     */
    private static final char WINDOWS_SEPARATOR = '\\';

    /**
     * Creates the key of an added image.
     *
     * @param imageId the {@code images.dat} entry of the added image
     * @return the key
     */
    public static @NotNull ResourceKey ofImage(int imageId) {
        return ResourceKey.of(IMAGE_PREFIX + imageId);
    }

    /**
     * Creates the key of a GRP file.
     *
     * @param path the CASC path, such as {@code unit/cmdicons/cmdicons.grp}
     * @return the key
     */
    public static @NotNull ResourceKey ofGrp(@NotNull String path) {
        return ResourceKey.of(GRP_PREFIX + path);
    }

    /**
     * Creates the key of an indexed PCX picture.
     *
     * @param path the CASC path, such as {@code game/tunit.pcx}
     * @return the key
     */
    public static @NotNull ResourceKey ofPcx(@NotNull String path) {
        return ResourceKey.of(PCX_PREFIX + path);
    }

    /**
     * Creates the key of a {@code .wpe} palette.
     *
     * @param path the CASC path, such as {@code tileset/jungle.wpe}
     * @return the key
     */
    public static @NotNull ResourceKey ofPalette(@NotNull String path) {
        return ResourceKey.of(PALETTE_PREFIX + path);
    }

    /**
     * Creates the key of the {@code .wpe} palette of a tileset, {@code tileset/<name>.wpe}.
     *
     * @param tileset the tileset index from {@code 0} through {@code 7}
     * @return the key
     * @throws IllegalArgumentException if the tileset index is unsupported
     */
    public static @NotNull ResourceKey ofTilesetPalette(int tileset) {
        return ofPalette(getTilesetPalettePath(tileset));
    }

    /**
     * Creates the key of a tileset's megatile pictures.
     *
     * @param name the tileset file name, such as {@code jungle}
     * @return the key
     */
    public static @NotNull ResourceKey ofTileset(@NotNull String name) {
        return ResourceKey.of(TILESET_PREFIX + name);
    }

    /**
     * Creates the key of a string table.
     *
     * @param path the CASC path, such as {@code arr/images.tbl}
     * @return the key
     */
    public static @NotNull ResourceKey ofTable(@NotNull String path) {
        return ResourceKey.of(TABLE_PREFIX + path);
    }

    /**
     * Creates the key of a game font.
     *
     * @param name the font name, such as {@code font10}
     * @return the key
     */
    public static @NotNull ResourceKey ofFont(@NotNull String name) {
        return ResourceKey.of(FONT_PREFIX + name);
    }

    /**
     * Creates the key of an interface file.
     *
     * @param name the file name without {@code .ui.json}, such as {@code gluMain}
     * @return the key
     */
    public static @NotNull ResourceKey ofDialog(@NotNull String name) {
        return ResourceKey.of(DIALOG_PREFIX + name);
    }

    /**
     * Creates the key of a file of the storage; a path that is not a valid key is held as hexadecimal digits ({@value #ENCODED_FILE_PREFIX}).
     *
     * @param path the CASC path, such as {@code tileset/jungle.cv5}
     * @return the key
     * @throws IllegalArgumentException if the path is empty
     */
    public static @NotNull ResourceKey ofFile(@NotNull String path) {
        return ofPath(FILE_PREFIX, ENCODED_FILE_PREFIX, path);
    }

    /**
     * Creates the key of an unlocalized asset of a graphics mode and skin ({@value #UNLOCALIZED}).
     *
     * @param quality the graphics mode
     * @param skin    the skin folder name, or {@code null} for the default assets; ignored for {@link AssetResolver.AssetSet#SD}
     * @param path    the asset path below the graphics mode folder, such as {@code cursor/arrow.dds.grp}
     * @return the key
     * @throws IllegalArgumentException if the path is empty
     */
    public static @NotNull ResourceKey ofAsset(AssetResolver.@NotNull AssetSet quality, @Nullable String skin, @NotNull String path) {
        return ofAsset(quality, skin, null, path);
    }

    /**
     * Creates the key of an asset of a graphics mode, skin and locale; a path that is not a valid key is held as hexadecimal digits
     * ({@value #ENCODED_ASSET_PREFIX}).
     *
     * @param quality the graphics mode
     * @param skin    the skin folder name, or {@code null} for the default assets; ignored for {@link AssetResolver.AssetSet#SD}
     * @param locale  the locale whose candidates come first ({@link AssetResolver#resolveLocalized}), such as {@code koKR}, or {@code null} for the unlocalized candidates only
     * @param path    the asset path below the graphics mode folder, such as {@code cursor/arrow.dds.grp}
     * @return the key
     * @throws IllegalArgumentException if the skin or the locale is not a valid key segment or the path is empty
     */
    public static @NotNull ResourceKey ofAsset(AssetResolver.@NotNull AssetSet quality, @Nullable String skin, @Nullable String locale,
                                               @NotNull String path) {
        String skinSegment = skin == null || !quality.isHd() ? STANDARD_SKIN : skin;
        String head = quality.name() + ResourceKey.SEGMENT_SEPARATOR + skinSegment + ResourceKey.SEGMENT_SEPARATOR +
                      (locale == null ? UNLOCALIZED : locale) + ResourceKey.SEGMENT_SEPARATOR;

        return ofPath(ASSET_PREFIX + head, ENCODED_ASSET_PREFIX + head, path.replace(WINDOWS_SEPARATOR, ResourceKey.SEGMENT_SEPARATOR));
    }

    /**
     * Creates the key of the HD texture sheet of an image.
     *
     * @param quality the graphics mode, {@link AssetResolver.AssetSet#HD} or {@link AssetResolver.AssetSet#HD2}
     * @param skin    the skin folder name, or {@code null} for the default anims
     * @param imageId the {@code images.dat} entry
     * @return the key
     */
    public static @NotNull ResourceKey ofTexture(AssetResolver.@NotNull AssetSet quality, @Nullable String skin, int imageId) {
        return ResourceKey.of(TEXTURE_PREFIX + quality.name() + ResourceKey.SEGMENT_SEPARATOR + (skin == null ? STANDARD_SKIN : skin) +
                              ResourceKey.SEGMENT_SEPARATOR + imageId);
    }

    /**
     * Creates the key of an HD skin.
     *
     * @param quality the graphics mode, {@link AssetResolver.AssetSet#HD} or {@link AssetResolver.AssetSet#HD2}
     * @param skin    the skin folder name, or {@code null} for the default anims
     * @return the key
     */
    public static @NotNull ResourceKey ofSkin(AssetResolver.@NotNull AssetSet quality, @Nullable String skin) {
        return ResourceKey.of(SKIN_PREFIX + quality.name() + ResourceKey.SEGMENT_SEPARATOR + (skin == null ? STANDARD_SKIN : skin));
    }

    /**
     * Returns the CASC path of the {@code .wpe} palette of a tileset, {@code tileset/<name>.wpe}.
     *
     * @param tileset the tileset index from {@code 0} through {@code 7}
     * @return the CASC path, such as {@code tileset/jungle.wpe}
     * @throws IllegalArgumentException if the tileset index is unsupported
     */
    public static @NotNull String getTilesetPalettePath(int tileset) {
        return TILESET_FOLDER + TerrainTileset.getTilesetName(tileset) + PALETTE_EXTENSION;
    }

    /**
     * Converts an {@code images.tbl} string to the CASC path of the file it names: the string below {@code unit/}, its folders separated by
     * {@link ResourceKey#SEGMENT_SEPARATOR}.
     *
     * @param imageName the {@code images.tbl} string, such as {@code terran\marine.grp}
     * @return the CASC path, such as {@code unit/terran/marine.grp}
     */
    public static @NotNull String toImageFilePath(@NotNull String imageName) {
        return IMAGE_FILE_FOLDER + imageName.replace(WINDOWS_SEPARATOR, ResourceKey.SEGMENT_SEPARATOR);
    }

    /**
     * Converts the hexadecimal digits of an encoded file or asset key back to its path.
     *
     * @param digits the digits after the prefix of an encoded key
     * @return the path, or {@code null} if the digits are not an even number of hexadecimal digits
     */
    static @Nullable String decodePath(@NotNull String digits) {
        try {
            return new String(HexFormat.of().parseHex(digits), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * Creates the key of a path: the prefix and the path when they form a valid key, otherwise the encoded prefix and the hexadecimal digits of
     * the path's UTF-8 bytes.
     *
     * @param prefix        the prefix of a key that holds the path itself
     * @param encodedPrefix the prefix of a key that holds the path as hexadecimal digits
     * @param path          the path
     * @return the key
     * @throws IllegalArgumentException if the path is empty or a prefix is not a valid key start
     */
    private static @NotNull ResourceKey ofPath(@NotNull String prefix, @NotNull String encodedPrefix, @NotNull String path) {
        try {
            return ResourceKey.of(prefix + path);
        } catch (IllegalArgumentException exception) {
            return ResourceKey.of(encodedPrefix + HexFormat.of().formatHex(path.getBytes(StandardCharsets.UTF_8)));
        }
    }

    private ScrResourceKeys() {
    }
}
