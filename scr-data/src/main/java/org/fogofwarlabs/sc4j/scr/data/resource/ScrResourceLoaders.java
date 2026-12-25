package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.ResourceLoader;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TextureSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the loaders of the native file formats: each reads one resource from the files of any store, the CASC storage of the installation or the
 * loose files of a mod overlay. A path names the file of the resource; a loader whose resource spans several files takes the common path
 * without extension.
 */
public final class ScrResourceLoaders {
    /**
     * The file suffix of a tileset's megatile references, read after the common path of {@link #TILE_GRAPHICS}.
     */
    static final @NotNull String TILE_REFERENCES_SUFFIX = ".vx4ex";
    /**
     * The file suffix of a tileset's minitile graphics, read after the common path of {@link #TILE_GRAPHICS}.
     */
    static final @NotNull String TILE_MINITILES_SUFFIX = ".vr4";
    /**
     * The file suffix of a game font, read after the common path of {@link #FONT}.
     */
    static final @NotNull String FONT_SUFFIX = ".fnt";
    /**
     * The file suffix of a game font's distance-field atlas, read after the common path of {@link #FONT}.
     */
    static final @NotNull String FONT_ATLAS_SUFFIX = ".DDS";

    /**
     * Reads the sprite sheet of a GRP file.
     */
    public static final @NotNull ResourceLoader<SpriteSheet> GRP_SHEET = (files, path) -> GrpSheetUtils.createSheet(GrpFile.parse(files.read(path)));
    /**
     * Reads the one-frame sprite sheet of an indexed PCX picture.
     */
    public static final @NotNull ResourceLoader<SpriteSheet> PCX_SHEET = (files, path) -> PcxSheetUtils.createSheet(files.read(path));
    /**
     * Reads the texture sheet of a single-entry HD anim file, its layers as block-compressed textures.
     */
    public static final @NotNull ResourceLoader<TextureSheet> ANIM_SHEET = (files, path) -> AnimTextureUtils.createSheet(
            AnimFile.parse(files.read(path))
    );
    /**
     * Reads the {@code 256} opaque colours of a {@code .wpe} file.
     */
    public static final @NotNull ResourceLoader<Palette> PALETTE = (files, path) -> TilesetGraphicsUtils.createPalette(files.read(path));
    /**
     * Reads the megatiles of a tileset composed from its minitiles: the files {@code <path>.vx4ex} and {@code <path>.vr4}.
     */
    public static final @NotNull ResourceLoader<TileGraphics> TILE_GRAPHICS = (files, path) -> TilesetGraphicsUtils.createTileGraphics(
            files.read(path + TILE_REFERENCES_SUFFIX), files.read(path + TILE_MINITILES_SUFFIX)
    );
    /**
     * Reads the strings of a {@code .tbl} file, each byte one ISO-8859-1 character.
     */
    public static final @NotNull ResourceLoader<StringTable> STRING_TABLE = (files, path) -> {
        TblFile file = TblFile.parse(files.read(path));
        List<String> strings = new ArrayList<>(file.getStringCount());

        for (int index = 0; index < file.getStringCount(); index++) {
            strings.add(file.getString(index));
        }

        return new StringTable(strings);
    };
    /**
     * Reads a game font and its distance-field atlas: the files {@code <path>.fnt} and {@code <path>.DDS}; the font's name is the last
     * segment of the path.
     */
    public static final @NotNull ResourceLoader<FontFace> FONT = (files, path) -> FontFaceUtils.createFont(
            path.substring(path.lastIndexOf('/') + 1), files.read(path + FONT_SUFFIX), DdsFile.parse(files.read(path + FONT_ATLAS_SUFFIX))
    );

    private ScrResourceLoaders() {
    }
}
