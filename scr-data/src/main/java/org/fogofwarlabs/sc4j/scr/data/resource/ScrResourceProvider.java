package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TextureSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedGraphics;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedImage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogFormat;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Provides the resources of a StarCraft: Remastered installation as model objects. It reads the CASC storage and imports GRP, PCX,
 * {@code .wpe}, tileset, {@code .tbl}, font and interface files and the HD anims through the SC:R loaders ({@link ScrResourceLoaders});
 * {@link ScrResourceKeys} names the keys.
 * <p>
 * It offers the engine types {@link ResourceTypes#SPRITE_SHEET}, {@link ResourceTypes#TEXTURE_SHEET}, {@link ResourceTypes#PALETTE},
 * {@link ResourceTypes#TILE_GRAPHICS}, {@link ResourceTypes#STRING_TABLE}, {@link ResourceTypes#FONT} and {@link ResourceTypes#FILE} (interface
 * files read by {@link ScrDialogFormat}, storage files and assets of a quality, skin and locale), and the SC:R type
 * {@link ScrResourceTypes#SKIN}; sounds are not offered. A texture sheet or asset key names the quality (SD, HD or HD2) and the skin (such as
 * Carbot); the provider keeps the {@link ScrSkin} of a texture sheet key. {@link #contains} answers from the storage index and the added
 * graphics without reading the resource. Read contents are handed to a {@link RawFile} without a copy.
 * <p>
 * The SC:R loaders read raw files without a {@link RawFile} ({@link #readFile(ResourceKey)}), parse them once per storage
 * ({@link #readParsed}), test them without reading ({@link #containsFile}), read interface files as dialog definitions
 * ({@link #readDialog(String)}) and find sounds through a resolver over the storage ({@link #createSoundPaths}).
 * <p>
 * A provider reads an open storage that its owner closes. Loader threads may share the provider: the loads are synchronized, except the
 * texture sheet, storage file and asset loads, which run in parallel on the thread-safe storage. Imported objects are kept by key and returned
 * again, except texture sheets, storage files and assets.
 */
public final class ScrResourceProvider implements ResourceProvider {
    /**
     * The folder of the tileset files.
     */
    private static final @NotNull String TILESET_FOLDER = "tileset/";
    /**
     * The folder of the game fonts.
     */
    private static final @NotNull String FONT_FOLDER = "font/";

    /**
     * The locale of the asset resolver of an unlocalized asset key, whose unlocalized candidates do not use it.
     */
    private static final @NotNull String ASSET_LOCALE = "enUS";
    /**
     * The skin folder of an asset key that names a skin ends with this separator.
     */
    private static final @NotNull String SKIN_FOLDER_SUFFIX = "/";

    /**
     * The segments of a texture sheet key after its prefix: quality, skin and image.
     */
    private static final int TEXTURE_KEY_SEGMENTS = 3;
    /**
     * The segments of a skin key after its prefix: quality and skin.
     */
    private static final int SKIN_KEY_SEGMENTS = 2;
    /**
     * The segments of an asset key before its path: quality, skin and locale.
     */
    private static final int ASSET_KEY_SEGMENTS = 3;
    /**
     * The segment of an asset key that holds its locale.
     */
    private static final int ASSET_LOCALE_SEGMENT = 2;
    /**
     * The image of a skin key, which names none.
     */
    private static final int NO_IMAGE = -1;

    /**
     * Loads the resource of one type under a key.
     *
     * @param <T> the model type
     */
    @FunctionalInterface
    private interface KeyLoader<T> {
        /**
         * Loads a resource.
         *
         * @param key the key of the resource
         * @return the resource
         * @throws ResourceNotFoundException if the provider has no resource of the type under the key
         * @throws IOException               if the resource cannot be read
         */
        @NotNull T load(@NotNull ResourceKey key) throws IOException;
    }

    /**
     * Checks whether the provider has the resource of one type under a key, without reading the resource.
     */
    @FunctionalInterface
    private interface KeyCheck {
        /**
         * Checks whether the provider has a resource.
         *
         * @param key the key of the resource
         * @return {@code true} if the provider has a resource of the type under the key, {@code false} otherwise
         * @throws IOException if a list the check reads cannot be read
         */
        boolean contains(@NotNull ResourceKey key) throws IOException;
    }

    /**
     * Holds the quality and skin that a texture sheet key ({@link ScrResourceKeys#ofTexture}) or a skin key ({@link ScrResourceKeys#ofSkin})
     * names, and the image of a texture sheet key.
     */
    private static final class SkinnedKey {
        /**
         * Reads a texture sheet or skin key.
         *
         * @param key          the key
         * @param prefix       the prefix of the key kind
         * @param segmentCount the segments of the key kind after its prefix: quality, skin and, for a texture sheet key, image
         * @return the read key, or {@code null} if the key has another prefix or segment count, or names no HD quality or no image number
         */
        private static @Nullable SkinnedKey parse(@NotNull ResourceKey key, @NotNull String prefix, int segmentCount) {
            String path = findPath(key, prefix);

            if (path == null) {
                return null;
            }

            String[] segments = path.split(String.valueOf(ResourceKey.SEGMENT_SEPARATOR));
            AssetResolver.AssetSet quality;
            int imageId;

            try {
                quality = AssetResolver.AssetSet.valueOf(segments[0]);
                imageId = segments.length == TEXTURE_KEY_SEGMENTS ? Integer.parseInt(segments[TEXTURE_KEY_SEGMENTS - 1]) : NO_IMAGE;
            } catch (IllegalArgumentException exception) {
                return null;
            }

            return segments.length == segmentCount && quality.isHd() ? new SkinnedKey(quality, toSkinName(segments[1]), imageId) : null;
        }


        private final AssetResolver.@NotNull AssetSet quality;
        private final @Nullable String skin;
        private final int imageId;

        private SkinnedKey(AssetResolver.@NotNull AssetSet quality, @Nullable String skin, int imageId) {
            this.quality = quality;
            this.skin    = skin;
            this.imageId = imageId;
        }
    }

    /**
     * Reads the files of the storage for the load of one resource: a missing file is a missing resource of its type and key.
     */
    private static final class KeyFiles implements ResourceFiles {
        private final @NotNull CascStorage storage;
        private final @NotNull ResourceType<?> type;
        private final @NotNull ResourceKey key;

        private KeyFiles(@NotNull CascStorage storage, @NotNull ResourceType<?> type, @NotNull ResourceKey key) {
            this.storage = storage;
            this.type    = type;
            this.key     = key;
        }

        /**
         * @return the location of the files, for diagnostics
         */
        @Override
        public @NotNull String getLocation() {
            return this.storage.getInstallRoot().toString();
        }

        /**
         * Reads one file.
         *
         * @param path the path of the file
         * @return the file contents
         * @throws IOException               if the path is invalid, there is no such file or it cannot be read
         * @throws ResourceNotFoundException if the storage has no such file
         */
        @Override
        public byte @NotNull [] read(@NotNull String path) throws IOException {
            if (!this.storage.hasFile(path)) {
                throw ResourceNotFoundException.create(this.type, this.key);
            }

            return this.storage.readFile(path);
        }
    }

    /**
     * Creates a {@link ScrResourceProvider} instance on a borrowed open storage.
     *
     * @param storage the open storage; its owner closes it after the provider
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider borrow(@NotNull CascStorage storage) {
        return new ScrResourceProvider(storage);
    }

    /**
     * Creates a {@link ScrResourceProvider} instance over an open storage that it does not own, which also reads the frames of the added images
     * of a game ({@link #setAddedGraphics}).
     *
     * @param storage       the open storage, closed by its owner
     * @param addedGraphics the added graphics of the game whose images the provider loads
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider borrow(@NotNull CascStorage storage, @NotNull ScrAddedGraphics addedGraphics) {
        ScrResourceProvider provider = borrow(storage);

        provider.setAddedGraphics(addedGraphics);

        return provider;
    }

    /**
     * Finds the path of a key: its name after a prefix.
     *
     * @param key    the key
     * @param prefix the prefix of the key kind
     * @return the name after the prefix, or {@code null} if the key has another prefix or nothing after it
     */
    private static @Nullable String findPath(@NotNull ResourceKey key, @NotNull String prefix) {
        String name = key.getName();

        return name.startsWith(prefix) && name.length() > prefix.length() ? name.substring(prefix.length()) : null;
    }

    /**
     * Finds the path of a key, which must have one ({@link #findPath}).
     *
     * @param key    the key
     * @param prefix the prefix of the key kind
     * @param type   the resource type the key is loaded as, for the missing resource
     * @return the name after the prefix
     * @throws ResourceNotFoundException if the key has another prefix or nothing after it
     */
    private static @NotNull String requirePath(@NotNull ResourceKey key, @NotNull String prefix, @NotNull ResourceType<?> type) throws ResourceNotFoundException {
        String path = findPath(key, prefix);

        if (path == null) {
            throw ResourceNotFoundException.create(type, key);
        }

        return path;
    }

    private static @Nullable String toSkinName(@NotNull String segment) {
        return ScrResourceKeys.STANDARD_SKIN.equals(segment) ? null : segment;
    }


    private final @NotNull CascStorage storage;

    private @NotNull ScrAddedGraphics addedGraphics;

    private final @NotNull Map<@NotNull ResourceType<?>, @NotNull KeyLoader<?>> loaders;
    private final @NotNull Map<@NotNull ResourceType<?>, @NotNull KeyCheck> checks;

    private final @NotNull Map<ResourceKey, SpriteSheet> spriteSheets;
    private final @NotNull Map<ResourceKey, Palette> palettes;
    private final @NotNull Map<ResourceKey, TileGraphics> tileGraphics;
    private final @NotNull Map<ResourceKey, StringTable> stringTables;
    private final @NotNull Map<ResourceKey, FontFace> fonts;
    private final @NotNull Map<ResourceKey, RawFile> files;
    private final @NotNull Map<ResourceKey, ScrSkin> skins;

    private ScrResourceProvider(@NotNull CascStorage storage) {
        this.storage = storage;

        this.addedGraphics = new ScrAddedGraphics(0);

        this.loaders = Map.of(ResourceTypes.SPRITE_SHEET, this::loadSpriteSheet,
                              ResourceTypes.TEXTURE_SHEET, this::loadTextureSheet,
                              ResourceTypes.PALETTE, this::loadPalette,
                              ResourceTypes.TILE_GRAPHICS, this::loadTileGraphics,
                              ResourceTypes.STRING_TABLE, this::loadStringTable,
                              ResourceTypes.FONT, this::loadFont,
                              ResourceTypes.FILE, this::loadFile,
                              ScrResourceTypes.SKIN, this::loadSkin);
        this.checks  = Map.of(ResourceTypes.SPRITE_SHEET, this::containsSpriteSheet,
                              ResourceTypes.TEXTURE_SHEET, this::containsTextureSheet,
                              ResourceTypes.PALETTE, this::containsPalette,
                              ResourceTypes.TILE_GRAPHICS, this::containsTileGraphics,
                              ResourceTypes.STRING_TABLE, this::containsStringTable,
                              ResourceTypes.FONT, this::containsFont,
                              ResourceTypes.FILE, this::containsFile,
                              ScrResourceTypes.SKIN, this::containsSkin);

        this.spriteSheets = new HashMap<>();
        this.palettes     = new HashMap<>();
        this.tileGraphics = new HashMap<>();
        this.stringTables = new HashMap<>();
        this.fonts        = new HashMap<>();
        this.files        = new HashMap<>();
        this.skins        = new HashMap<>();
    }

    /**
     * @return the added graphics whose images the provider loads; without a game, a registration without entries
     */
    public synchronized @NotNull ScrAddedGraphics getAddedGraphics() {
        return this.addedGraphics;
    }

    /**
     * Sets the added graphics whose images the provider loads: an image key ({@link ScrResourceKeys#ofImage}) of an added image reads the SD
     * GRP of the mod files ({@link ScrModGraphics}), and a texture key ({@link ScrResourceKeys#ofTexture}) the anim file of the quality, or the
     * base image's installed anim when the mod gives none.
     *
     * @param addedGraphics the added graphics, shared and read when an image is loaded
     */
    public synchronized void setAddedGraphics(@NotNull ScrAddedGraphics addedGraphics) {
        this.addedGraphics = addedGraphics;
    }


    /**
     * Loads a resource.
     *
     * @param <T>  the model type
     * @param type the resource type
     * @param key  the key of the resource
     * @return the resource
     * @throws ResourceNotFoundException if the provider has no resource of the type under the key, or does not offer the type
     * @throws IOException               if the resource cannot be read
     */
    @Override
    public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
        KeyLoader<?> loader = this.loaders.get(type);

        if (loader == null) {
            throw ResourceNotFoundException.create(type, key);
        }

        return type.cast(loader.load(key));
    }

    /**
     * Tells whether the provider has a resource, for a reader whose resource is optional. The provider answers from the storage index and the
     * added graphics without loading the resource.
     *
     * @param type the resource type
     * @param key  the key of the resource
     * @return {@code true} if the provider has a resource of the type under the key, {@code false} if it has none or does not offer the type
     * @throws IOException if {@code images.rel} is missing, or {@code images.rel} or a skin list is malformed
     */
    @Override
    public boolean contains(@NotNull ResourceType<?> type, @NotNull ResourceKey key) throws IOException {
        KeyCheck check = this.checks.get(type);

        return check != null && check.contains(key);
    }

    /**
     * Checks whether the storage has a file, without reading it: the raw file ({@link ResourceTypes#FILE}) under its file key
     * ({@link ScrResourceKeys#ofFile}).
     *
     * @param path the CASC path, such as {@code TileSet/foliage.bin}
     * @return {@code true} if the storage has a file at the path, {@code false} otherwise
     */
    public boolean containsFile(@NotNull String path) {
        return this.containsFile(ScrResourceKeys.ofFile(path));
    }

    /**
     * Checks whether the provider has a raw file ({@link ResourceTypes#FILE}) under a key, without reading it.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return {@code true} if the provider has a file under the key, {@code false} otherwise
     */
    public boolean containsFile(@NotNull ResourceKey key) {
        return this.findFilePath(key) != null;
    }

    /**
     * Reads the contents of the raw file ({@link ResourceTypes#FILE}) under a key when the provider has one, in one storage read.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return the file contents, or {@code null} if the provider has no file under the key
     * @throws IOException if the file cannot be read
     */
    public byte @Nullable [] findFile(@NotNull ResourceKey key) throws IOException {
        String path = this.findFilePath(key);

        return path == null ? null : this.storage.readFile(path);
    }

    /**
     * Reads the contents of a file of the storage: the raw file ({@link ResourceTypes#FILE}) under its file key ({@link ScrResourceKeys#ofFile}),
     * in one storage read.
     *
     * @param path the CASC path, such as {@code tileset/jungle.cv5}
     * @return the file contents
     * @throws ResourceNotFoundException if the storage has no file at the path
     * @throws IOException               if the file cannot be read
     */
    public byte @NotNull [] readFile(@NotNull String path) throws IOException {
        return this.readFile(ScrResourceKeys.ofFile(path));
    }

    /**
     * Reads the contents of the raw file ({@link ResourceTypes#FILE}) under a key in one storage read: the same contents as {@link #load}, as an
     * array the caller owns instead of a {@link RawFile}.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return the file contents
     * @throws ResourceNotFoundException if the provider has no file under the key
     * @throws IOException               if the file cannot be read
     */
    public byte @NotNull [] readFile(@NotNull ResourceKey key) throws IOException {
        return this.storage.readFile(this.requireFilePath(key));
    }

    /**
     * Reads the raw file ({@link ResourceTypes#FILE}) under a key and parses it once per storage ({@link CascStorage#readParsed}): later calls
     * whose key names the same file return the same instance of the type. The returned value must not be modified.
     *
     * @param <T>    the parsed type
     * @param key    the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @param type   the parsed type, part of the cache key
     * @param parser parses the contents on the first call
     * @return the shared parsed value
     * @throws ResourceNotFoundException if the provider has no file under the key
     * @throws IOException               if the file cannot be read or parsed
     */
    public <T> @NotNull T readParsed(@NotNull ResourceKey key, @NotNull Class<T> type, CascStorage.@NotNull Parser<T> parser) throws IOException {
        return this.storage.readParsed(this.requireFilePath(key), type, parser);
    }

    /**
     * Reads an interface file of {@code SD/rez} ({@link ResourceTypes#FILE} under its dialog key, {@link ScrResourceKeys#ofDialog}) and creates
     * its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}); the file may name the SC:R control kinds
     * ({@link ScrControlKinds}).
     *
     * @param name the file name without {@code .ui.json}, for example {@code gluMain}
     * @return the dialog definition
     * @throws ResourceNotFoundException if the storage has no interface file of the name
     * @throws IOException               if the file or the overlay cannot be read or is malformed
     */
    public @NotNull DialogDefinition readDialog(@NotNull String name) throws IOException {
        return this.readDialog(name, ScrControlKinds.createRegistry());
    }

    /**
     * Reads an interface file of {@code SD/rez} ({@link ResourceTypes#FILE} under its dialog key, {@link ScrResourceKeys#ofDialog}) and creates
     * its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}).
     *
     * @param name  the file name without {@code .ui.json}, for example {@code gluMain}
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws ResourceNotFoundException if the storage has no interface file of the name
     * @throws IOException               if the file or the overlay cannot be read or is malformed
     */
    public @NotNull DialogDefinition readDialog(@NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        return new ScrDialogFormat().read(this.load(ResourceTypes.FILE, ScrResourceKeys.ofDialog(name)), name, kinds);
    }

    /**
     * Creates a {@link SoundPathResolver} instance of a locale and audio set over the storage of the provider, which finds the sounds of the
     * installation and reads them, or the sounds of a map archive.
     *
     * @param locale   the game locale ({@link GameLocaleUtils#select}), for example {@code koKR}
     * @param audioSet the preferred audio set
     * @return the created {@link SoundPathResolver} instance
     */
    public @NotNull SoundPathResolver createSoundPaths(@NotNull String locale, SoundPathResolver.@NotNull AudioSet audioSet) {
        return new SoundPathResolver(this.storage, locale, audioSet);
    }

    /**
     * Selects the locale of the texts and speech the provider reads ({@link GameLocaleUtils#select}): the requested locale when the storage has
     * its texts, else the installed text locale, else {@value GameLocaleUtils#FALLBACK}.
     *
     * @param requested     the requested locale such as {@code koKR} (any letter case), or {@code null} for the installed locale
     * @param gameDirectory the installation directory holding {@code .build.info}
     * @return a locale of the storage in its storage spelling, or {@value GameLocaleUtils#FALLBACK}
     */
    public @NotNull String selectLocale(@Nullable String requested, @NotNull Path gameDirectory) {
        return GameLocaleUtils.select(requested, gameDirectory, this.storage);
    }

    /**
     * Loads a sprite sheet: an added image ({@link ScrResourceKeys#ofImage}, its mod frames), a GRP file or an indexed PCX picture. A native
     * image names its GRP file through its {@code VisualProperties.SPRITE_SHEET} value, and so does an added image without mod frames.
     *
     * @param key the key of the sprite sheet
     * @return the sprite sheet
     * @throws ResourceNotFoundException if the key has another prefix, names no added image with mod frames or no file of the storage
     * @throws IOException               if the sprite sheet cannot be read
     */
    private synchronized @NotNull SpriteSheet loadSpriteSheet(@NotNull ResourceKey key) throws IOException {
        SpriteSheet sheet = this.spriteSheets.get(key);

        if (sheet != null) {
            return sheet;
        }

        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.IMAGE_PREFIX)) {
            ScrModGraphics graphics = this.findAddedGraphics(key);

            if (graphics == null) {
                throw ResourceNotFoundException.create(ResourceTypes.SPRITE_SHEET, key);
            }

            sheet = graphics.loadSheet();
        } else if (name.startsWith(ScrResourceKeys.GRP_PREFIX)) {
            sheet = ScrResourceLoaders.GRP_SHEET.load(this.createFiles(ResourceTypes.SPRITE_SHEET, key),
                                                      requirePath(key, ScrResourceKeys.GRP_PREFIX, ResourceTypes.SPRITE_SHEET));
        } else {
            sheet = ScrResourceLoaders.PCX_SHEET.load(this.createFiles(ResourceTypes.SPRITE_SHEET, key),
                                                      requirePath(key, ScrResourceKeys.PCX_PREFIX, ResourceTypes.SPRITE_SHEET));
        }

        this.spriteSheets.put(key, sheet);

        return sheet;
    }

    private boolean containsSpriteSheet(@NotNull ResourceKey key) {
        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.IMAGE_PREFIX)) {
            return this.findAddedGraphics(key) != null;
        }

        String prefix = name.startsWith(ScrResourceKeys.GRP_PREFIX) ? ScrResourceKeys.GRP_PREFIX : ScrResourceKeys.PCX_PREFIX;

        return this.containsStorageFile(findPath(key, prefix));
    }

    /**
     * Finds the mod frames of the added image of an image key ({@link ScrResourceKeys#ofImage}).
     *
     * @param key the image key
     * @return the mod frames, or {@code null} if the name after the prefix is not a number or names no added image with mod frames
     */
    private @Nullable ScrModGraphics findAddedGraphics(@NotNull ResourceKey key) {
        int imageId;

        try {
            imageId = Integer.parseInt(key.getName().substring(ScrResourceKeys.IMAGE_PREFIX.length()));
        } catch (NumberFormatException exception) {
            return null;
        }

        ScrAddedGraphics added = this.getAddedGraphics();

        return added.containsImage(imageId) ? added.getImage(imageId).getGraphics() : null;
    }

    /**
     * Loads a texture sheet: the HD anim of an image in a quality and skin ({@link ScrResourceKeys#ofTexture}), its layers as
     * block-compressed textures.
     *
     * @param key the key of the texture sheet
     * @return the texture sheet, a new one per call
     * @throws ResourceNotFoundException if the key is not a texture sheet key, names a skin the storage does not have, or the installation has no anim for the image
     * @throws IOException               if the lists of the skin or the anim cannot be read, or the anim is not a single-entry HD anim
     */
    private @NotNull TextureSheet loadTextureSheet(@NotNull ResourceKey key) throws IOException {
        SkinnedKey texture = SkinnedKey.parse(key, ScrResourceKeys.TEXTURE_PREFIX, TEXTURE_KEY_SEGMENTS);

        if (texture == null) {
            throw ResourceNotFoundException.create(ResourceTypes.TEXTURE_SHEET, key);
        }

        ScrAddedGraphics added = this.getAddedGraphics();

        if (added.containsImage(texture.imageId)) {
            ScrAddedImage image = added.getImage(texture.imageId);
            AnimFile animation = image.getGraphics() == null ? null : image.getGraphics().readAnimation(texture.quality);

            return animation == null
                   ? this.loadTextureSheet(ScrResourceKeys.ofTexture(texture.quality, texture.skin, image.getBaseImage()))
                   : AnimTextureUtils.createSheet(animation);
        }

        String path = this.findAnimationPath(texture);

        if (path == null) {
            throw ResourceNotFoundException.create(ResourceTypes.TEXTURE_SHEET, key);
        }

        try {
            return ScrResourceLoaders.ANIM_SHEET.load(this.createFiles(ResourceTypes.TEXTURE_SHEET, key), path);
        } catch (ResourceNotFoundException exception) {
            throw exception;
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", path, exception.getMessage());
        }
    }

    private boolean containsTextureSheet(@NotNull ResourceKey key) throws IOException {
        SkinnedKey texture = SkinnedKey.parse(key, ScrResourceKeys.TEXTURE_PREFIX, TEXTURE_KEY_SEGMENTS);

        if (texture == null) {
            return false;
        }

        ScrAddedGraphics added = this.getAddedGraphics();

        if (added.containsImage(texture.imageId)) {
            ScrAddedImage image = added.getImage(texture.imageId);
            ScrModGraphics graphics = image.getGraphics();

            return graphics != null && graphics.getAnimationPath(texture.quality) != null ||
                   this.containsTextureSheet(ScrResourceKeys.ofTexture(texture.quality, texture.skin, image.getBaseImage()));
        }

        return this.findAnimationPath(texture) != null;
    }

    /**
     * Finds the installed anim of a texture sheet key that names no added image: the anim of the image in the key's skin, when the storage has
     * the skin.
     *
     * @param texture the texture sheet key
     * @return the storage path of the anim, or {@code null} if the storage has no such skin or no anim for the image
     * @throws IOException if {@code images.rel} is missing, or {@code images.rel} or the skin list is malformed
     */
    private @Nullable String findAnimationPath(@NotNull SkinnedKey texture) throws IOException {
        ScrSkin skin = this.findSkin(texture.quality, texture.skin);

        return skin == null ? null : skin.findAnimationPath(this.storage, texture.imageId);
    }

    /**
     * Loads the HD skin of a quality and skin name ({@link ScrResourceKeys#ofSkin}), read once and kept ({@link #findSkin}).
     *
     * @param key the key of the skin
     * @return the skin
     * @throws ResourceNotFoundException if the key is not a skin key of an HD quality or the storage has no {@code skin.json} of the named skin
     * @throws IOException               if {@code images.rel} is missing, or {@code images.rel} or the skin list is malformed
     */
    private @NotNull ScrSkin loadSkin(@NotNull ResourceKey key) throws IOException {
        SkinnedKey skinKey = SkinnedKey.parse(key, ScrResourceKeys.SKIN_PREFIX, SKIN_KEY_SEGMENTS);
        ScrSkin skin = skinKey == null ? null : this.findSkin(skinKey.quality, skinKey.skin);

        if (skin == null) {
            throw ResourceNotFoundException.create(ScrResourceTypes.SKIN, key);
        }

        return skin;
    }

    /**
     * Finds the HD skin of a quality and skin name, read once and kept under its skin key ({@link ScrResourceKeys#ofSkin}).
     *
     * @param quality the HD quality
     * @param name    the skin folder name, or {@code null} for the default anims
     * @return the skin, or {@code null} if the storage has no {@code skin.json} of the named skin
     * @throws IOException if {@code images.rel} is missing, or {@code images.rel} or the skin list is malformed
     */
    private synchronized @Nullable ScrSkin findSkin(AssetResolver.@NotNull AssetSet quality, @Nullable String name) throws IOException {
        ResourceKey key = ScrResourceKeys.ofSkin(quality, name);
        ScrSkin skin = this.skins.get(key);

        if (skin != null) {
            return skin;
        }

        String listPath = name == null ? null : ScrSkin.findListPath(this.storage, quality, name);

        if (name != null && listPath == null) {
            return null;
        }

        skin = ScrSkin.create(this.storage, quality, name, listPath);
        this.skins.put(key, skin);

        return skin;
    }

    private boolean containsSkin(@NotNull ResourceKey key) {
        SkinnedKey skin = SkinnedKey.parse(key, ScrResourceKeys.SKIN_PREFIX, SKIN_KEY_SEGMENTS);

        return skin != null && ScrSkin.exists(this.storage, skin.quality, skin.skin);
    }

    /**
     * Loads a palette: the {@code 256} opaque colours of a {@code .wpe} file.
     *
     * @param key the key of the palette ({@link ScrResourceKeys#ofPalette})
     * @return the palette
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the palette cannot be read
     */
    private synchronized @NotNull Palette loadPalette(@NotNull ResourceKey key) throws IOException {
        Palette palette = this.palettes.get(key);

        if (palette == null) {
            palette = ScrResourceLoaders.PALETTE.load(this.createFiles(ResourceTypes.PALETTE, key),
                                                      requirePath(key, ScrResourceKeys.PALETTE_PREFIX, ResourceTypes.PALETTE));
            this.palettes.put(key, palette);
        }

        return palette;
    }

    private boolean containsPalette(@NotNull ResourceKey key) {
        return this.containsStorageFile(findPath(key, ScrResourceKeys.PALETTE_PREFIX));
    }

    /**
     * Loads the graphics of a tileset: its megatiles composed from its minitiles.
     *
     * @param key the key of the tileset ({@link ScrResourceKeys#ofTileset})
     * @return the tile graphics
     * @throws ResourceNotFoundException if the key has another prefix or names no tileset of the storage
     * @throws IOException               if the tile graphics cannot be read
     */
    private synchronized @NotNull TileGraphics loadTileGraphics(@NotNull ResourceKey key) throws IOException {
        TileGraphics graphics = this.tileGraphics.get(key);

        if (graphics == null) {
            String path = TILESET_FOLDER + requirePath(key, ScrResourceKeys.TILESET_PREFIX, ResourceTypes.TILE_GRAPHICS);

            graphics = ScrResourceLoaders.TILE_GRAPHICS.load(this.createFiles(ResourceTypes.TILE_GRAPHICS, key), path);
            this.tileGraphics.put(key, graphics);
        }

        return graphics;
    }

    private boolean containsTileGraphics(@NotNull ResourceKey key) {
        String name = findPath(key, ScrResourceKeys.TILESET_PREFIX);

        if (name == null) {
            return false;
        }

        String path = TILESET_FOLDER + name;

        return this.storage.hasFile(path + ScrResourceLoaders.TILE_REFERENCES_SUFFIX) &&
               this.storage.hasFile(path + ScrResourceLoaders.TILE_MINITILES_SUFFIX);
    }

    /**
     * Loads a string table: the strings of a {@code .tbl} file, each byte one ISO-8859-1 character.
     *
     * @param key the key of the string table ({@link ScrResourceKeys#ofTable})
     * @return the string table
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the string table cannot be read
     */
    private synchronized @NotNull StringTable loadStringTable(@NotNull ResourceKey key) throws IOException {
        StringTable table = this.stringTables.get(key);

        if (table == null) {
            table = ScrResourceLoaders.STRING_TABLE.load(this.createFiles(ResourceTypes.STRING_TABLE, key),
                                                         requirePath(key, ScrResourceKeys.TABLE_PREFIX, ResourceTypes.STRING_TABLE));
            this.stringTables.put(key, table);
        }

        return table;
    }

    private boolean containsStringTable(@NotNull ResourceKey key) {
        return this.containsStorageFile(findPath(key, ScrResourceKeys.TABLE_PREFIX));
    }

    /**
     * Loads a font face: a game font and its distance-field atlas.
     *
     * @param key the key of the font ({@link ScrResourceKeys#ofFont})
     * @return the font face
     * @throws ResourceNotFoundException if the key has another prefix or names no font of the storage
     * @throws IOException               if the font cannot be read
     */
    private synchronized @NotNull FontFace loadFont(@NotNull ResourceKey key) throws IOException {
        FontFace font = this.fonts.get(key);

        if (font == null) {
            font = ScrResourceLoaders.FONT.load(this.createFiles(ResourceTypes.FONT, key),
                                                FONT_FOLDER + requirePath(key, ScrResourceKeys.FONT_PREFIX, ResourceTypes.FONT));
            this.fonts.put(key, font);
        }

        return font;
    }

    private boolean containsFont(@NotNull ResourceKey key) {
        String name = findPath(key, ScrResourceKeys.FONT_PREFIX);

        if (name == null) {
            return false;
        }

        String path = FONT_FOLDER + name;

        return this.storage.hasFile(path + ScrResourceLoaders.FONT_SUFFIX) && this.storage.hasFile(path + ScrResourceLoaders.FONT_ATLAS_SUFFIX);
    }

    /**
     * Loads a raw file: a file of the storage ({@link ScrResourceKeys#ofFile}), an asset of a quality, skin and locale
     * ({@link ScrResourceKeys#ofAsset}) or an interface file of {@code SD/rez} ({@link ScrResourceKeys#ofDialog}). The location of an interface
     * file ends with {@value ScrDialogFormat#FILE_SUFFIX}, which selects {@link ScrDialogFormat} in a dialog format registry. Only the interface
     * files are kept.
     *
     * @param key the key of the file
     * @return the file
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the file cannot be read
     */
    private @NotNull RawFile loadFile(@NotNull ResourceKey key) throws IOException {
        if (key.getName().startsWith(ScrResourceKeys.DIALOG_PREFIX)) {
            return this.loadDialog(key);
        }

        String path = this.requireFilePath(key);

        return RawFile.ofOwnedContents(path, this.storage.readFile(path));
    }

    /**
     * Finds the storage path of a raw file: the path of a file key, the first locally available candidate of an asset key
     * ({@link #resolveAsset}) or the interface file of a dialog key.
     *
     * @param key the key of the file
     * @return the storage path, or {@code null} if the key names no raw file or the storage has no file at its path
     */
    private @Nullable String findFilePath(@NotNull ResourceKey key) {
        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.ASSET_PREFIX)) {
            return this.resolveAsset(name.substring(ScrResourceKeys.ASSET_PREFIX.length()), false);
        }

        if (name.startsWith(ScrResourceKeys.ENCODED_ASSET_PREFIX)) {
            return this.resolveAsset(name.substring(ScrResourceKeys.ENCODED_ASSET_PREFIX.length()), true);
        }

        String path;

        if (name.startsWith(ScrResourceKeys.FILE_PREFIX)) {
            path = name.substring(ScrResourceKeys.FILE_PREFIX.length());
        } else if (name.startsWith(ScrResourceKeys.ENCODED_FILE_PREFIX)) {
            path = ScrResourceKeys.decodePath(name.substring(ScrResourceKeys.ENCODED_FILE_PREFIX.length()));
        } else if (name.startsWith(ScrResourceKeys.DIALOG_PREFIX)) {
            path = ScrDialogImportUtils.getPath(name.substring(ScrResourceKeys.DIALOG_PREFIX.length()));
        } else {
            return null;
        }

        return path != null && this.storage.hasFile(path) ? path : null;
    }

    /**
     * Finds the storage path of a raw file, which must exist ({@link #findFilePath}).
     *
     * @param key the key of the file
     * @return the storage path
     * @throws ResourceNotFoundException if the key names no raw file or the storage has no file at its path
     */
    private @NotNull String requireFilePath(@NotNull ResourceKey key) throws ResourceNotFoundException {
        String path = this.findFilePath(key);

        if (path == null) {
            throw ResourceNotFoundException.create(ResourceTypes.FILE, key);
        }

        return path;
    }

    /**
     * Resolves an asset key ({@link ScrResourceKeys#ofAsset}) to the first locally available candidate of its path: of its locale, of
     * {@code enUS}, then unlocalized ({@link AssetResolver#resolveLocalized}), or the unlocalized ones only for {@value ScrResourceKeys#UNLOCALIZED}
     * ({@link AssetResolver#resolve}).
     *
     * @param segments the name of the key after its prefix: quality, skin, locale and path
     * @param encoded  whether the path is held as hexadecimal digits ({@value ScrResourceKeys#ENCODED_ASSET_PREFIX})
     * @return the storage path, or {@code null} if the name is not an asset name or no candidate of its path is locally available
     */
    private @Nullable String resolveAsset(@NotNull String segments, boolean encoded) {
        String[] parts = segments.split(String.valueOf(ResourceKey.SEGMENT_SEPARATOR), ASSET_KEY_SEGMENTS + 1);
        AssetResolver.AssetSet quality;

        try {
            quality = AssetResolver.AssetSet.valueOf(parts[0]);
        } catch (IllegalArgumentException exception) {
            return null;
        }

        if (parts.length != ASSET_KEY_SEGMENTS + 1) {
            return null;
        }

        String path = encoded ? ScrResourceKeys.decodePath(parts[ASSET_KEY_SEGMENTS]) : parts[ASSET_KEY_SEGMENTS];

        if (path == null) {
            return null;
        }

        String skin = toSkinName(parts[1]);
        String locale = parts[ASSET_LOCALE_SEGMENT];
        boolean localized = !ScrResourceKeys.UNLOCALIZED.equals(locale);
        AssetResolver resolver = new AssetResolver(this.storage, quality, skin == null ? "" : skin + SKIN_FOLDER_SUFFIX,
                                                   localized ? locale : ASSET_LOCALE);

        return localized ? resolver.resolveLocalized(path) : resolver.resolve(path);
    }

    /**
     * Loads an interface file of {@code SD/rez} ({@link ScrResourceKeys#ofDialog}), read once and kept.
     *
     * @param key the key of the interface file
     * @return the interface file
     * @throws ResourceNotFoundException if the key is not a dialog key or names no interface file of the storage
     * @throws IOException               if the file cannot be read
     */
    private synchronized @NotNull RawFile loadDialog(@NotNull ResourceKey key) throws IOException {
        RawFile file = this.files.get(key);

        if (file == null) {
            String path = ScrDialogImportUtils.getPath(requirePath(key, ScrResourceKeys.DIALOG_PREFIX, ResourceTypes.FILE));

            file = RawFile.ofOwnedContents(path, this.createFiles(ResourceTypes.FILE, key).read(path));
            this.files.put(key, file);
        }

        return file;
    }

    private boolean containsStorageFile(@Nullable String path) {
        return path != null && this.storage.hasFile(path);
    }

    private @NotNull ResourceFiles createFiles(@NotNull ResourceType<?> type, @NotNull ResourceKey key) {
        return new KeyFiles(this.storage, type, key);
    }
}
