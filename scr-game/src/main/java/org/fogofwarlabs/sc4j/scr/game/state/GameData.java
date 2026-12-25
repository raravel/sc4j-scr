package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.content.load.ScrContentImporter;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatBindingUtils;
import org.fogofwarlabs.sc4j.scr.content.table.ScrDatKind;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.PcxIndexedImage;
import org.fogofwarlabs.sc4j.scr.data.format.iscript.IscriptFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.FoliageDefinition;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.type.*;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrContentExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.movement.ScrFlingyProperties;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.presentation.ObserverOverlay;
import org.fogofwarlabs.sc4j.scr.game.presentation.SoundPreloadListUtils;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.load.ScrIscriptImporter;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.load.ScrIscriptOffsets;
import org.fogofwarlabs.sc4j.scr.game.terrain.Foliage;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.NativeCodeConstants;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Holds the loaded game data: the DAT tables with their typed tables, the iscript, the string tables and the installed resources the simulation
 * and the presentation read.
 * <p>
 * Loaded once from the CASC storage ({@link #load}) and shared by all simulations. Its DAT tables are what the content of its game definition is
 * imported from ({@link #registerContent}). A game works on its own copy ({@link #createGameCopy(GameContent)}): DAT tables with the installed
 * fields and native memory layout over the game's engine content, the only store of the game's DAT values. EUD, map settings, saved games and
 * the typed tables read and write that content. The copy shares the storage, scripts, images and resource caches with the installed data.
 * <p>
 * The state snapshot holds the DAT values of a game copy through its engine content, and the values the copy keeps outside it through
 * {@link #writeSnapshot}.
 */
public final class GameData implements AutoCloseable, SnapshotContributor {
    /**
     * The installation directory of the game executable, relative to the install root.
     */
    public static final @NotNull String EXECUTABLE_DIRECTORY = "x86_64";
    /**
     * The file name of the game executable in {@link #EXECUTABLE_DIRECTORY}.
     */
    public static final @NotNull String EXECUTABLE_FILE_NAME = "StarCraft.exe";

    /**
     * The file name prefixes of the eight tilesets, in tileset index order.
     */
    private static final @NotNull String @NotNull [] TILESET_NAMES = {
            "badlands",
            "platform",
            "install",
            "ashworld",
            "jungle",
            "desert",
            "ice",
            "twilight"
    };
    /**
     * The overlay tables of an image, attack through shield ({@link ScrImageTypeView#OVERLAY_ATTACK} and following).
     */
    private static final int OVERLAY_TABLE_COUNT = ScrImageTypeView.OVERLAY_SHIELD + 1;
    /**
     * The size of the overlay resource header; the frame offset DWORDs follow it.
     */
    private static final int OVERLAY_HEADER_SIZE = 8;
    /**
     * The size of one frame offset of an overlay resource.
     */
    private static final int OVERLAY_FRAME_OFFSET_SIZE = 4;
    /**
     * The size of one position of an overlay frame: a signed horizontal and a signed vertical byte.
     */
    private static final int OVERLAY_POSITION_SIZE = 2;
    /**
     * Little-endian DWORD access to a resource at any byte offset.
     */
    private static final @NotNull VarHandle LITTLE_ENDIAN_DWORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    /**
     * The damage-overlay positions of the first frame that the damage-overlay byte counts.
     */
    private static final int DAMAGE_OVERLAY_POSITIONS = 22;
    /**
     * The coordinate of an absent damage-overlay position.
     */
    private static final int ABSENT_OVERLAY_COORDINATE = 127;
    /**
     * The amount the damage-overlay byte counts for each present damage-overlay position.
     */
    private static final int DAMAGE_OVERLAY_COUNT_PER_POSITION = 2;
    /**
     * The mask of a BYTE value.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The mask of a WORD value.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Creates a {@link GameData} instance by opening the storage and loading its tables.
     * <p>
     * Closes the opened storage if loading fails. The returned instance owns the storage and closes it when closed.
     *
     * @param gameRoot the game installation directory accepted by {@link CascStorage#open}
     * @param compute  the compute lane that inflates the chunks of large storage files in parallel
     * @return the created {@link GameData} instance
     * @throws IOException if the storage cannot be opened or a table cannot be loaded
     */
    public static @NotNull GameData loadFrom(@NotNull Path gameRoot, @NotNull ComputeLane compute) throws IOException {
        CascStorage storage = CascStorage.open(gameRoot, compute);

        try {
            return load(storage);
        } catch (IOException | RuntimeException | Error exception) {
            try {
                storage.close();
            } catch (RuntimeException | Error closeFailure) {
                exception.addSuppressed(closeFailure);
            }

            throw exception;
        }
    }

    /**
     * Creates a {@link GameData} instance by loading the tables from the given storage.
     * <p>
     * The content extensions of the running mod ({@link ScrContentExtensionUtils#extendInstalledData}) extend the loaded data before it is
     * returned. The caller keeps the storage if loading fails; the returned instance owns the storage and closes it when closed.
     *
     * @param storage the CASC storage
     * @return the created {@link GameData} instance
     * @throws IOException if a table cannot be loaded, or a file a content extension reads cannot be read
     */
    public static @NotNull GameData load(@NotNull CascStorage storage) throws IOException {
        DatTable units = UnitsDat.createSchema().parse(storage.readFile("arr/units.dat"));
        DatTable weapons = WeaponsDat.createSchema().parse(storage.readFile("arr/weapons.dat"));

        UnitsDat.initializeTargetAcquisitionRanges(units, weapons);

        GameData gameData = new GameData(storage,
                                         units,
                                         weapons,
                                         storage.readParsed("arr/flingy.dat", DatTable.class, FlingyDat.createSchema()::parse),
                                         storage.readParsed("arr/sprites.dat", DatTable.class, SpritesDat.createSchema()::parse),
                                         storage.readParsed("arr/images.dat", DatTable.class, ImagesDat.createSchema()::parse),
                                         OrdersDat.createSchema().parse(storage.readFile("arr/orders.dat")),
                                         UpgradesDat.createSchema().parse(storage.readFile("arr/upgrades.dat")),
                                         TechdataDat.createSchema().parse(storage.readFile("arr/techdata.dat")),
                                         SfxdataDat.createSchema().parse(storage.readFile("arr/sfxdata.dat")),
                                         IscriptFile.parse(storage.readFile("scripts/iscript.bin")),
                                         storage.readParsed("arr/images.tbl", TblFile.class, TblFile::parse));

        ScrRequirementSystem.buildInstalledIndices(gameData);
        ScrContentExtensionUtils.extendInstalledData(gameData);

        return gameData;
    }

    private final @NotNull CascStorage storage;
    /**
     * The installed data this game copy is made from, or {@code null} for the installed data itself.
     */
    private final @Nullable GameData installed;

    /**
     * The definition of the games of the installed data: the run's definition ({@link #setGameDefinition}), or the one built on first use
     * ({@link #getGameDefinition()}); always {@code null} in a game copy.
     */
    private @Nullable GameDefinition gameDefinition;
    /**
     * Whether the content of the installed data is registered in a game definition ({@link #registerContent}).
     */
    private boolean contentRegistered;

    /**
     * The unit types a mod adds after the native ones, open until the content is registered; a game copy shares the installed data's.
     */
    private final @NotNull ScrAddedUnitTypes addedUnitTypes;
    /**
     * The images, sprites, flingy entries and scripts a mod adds after the native ones, open until the content is registered; a game copy
     * shares the installed data's.
     */
    private final @NotNull ScrAddedGraphics addedGraphics;

    private final @NotNull DatTable units;
    private final @NotNull DatTable weapons;
    private final @NotNull DatTable flingy;
    private final @NotNull DatTable sprites;
    private final @NotNull DatTable images;
    private final @NotNull DatTable orders;
    private final @NotNull DatTable upgrades;
    private final @NotNull DatTable techdata;
    private final @NotNull DatTable sfxdata;

    private final @NotNull ScrUnitTypeView unitTypes;
    private final @NotNull ScrWeaponTypeView weaponTypes;
    private final @NotNull ScrFlingyTypeView flingyTypes;
    private final @NotNull ScrSpriteTypeView spriteTypes;
    private final @NotNull ScrImageTypeView imageTypes;
    private final @NotNull ScrOrderTypeView orderTypes;
    private final @NotNull ScrUpgradeTypeView upgradeTypes;
    private final @NotNull ScrTechTypeView techTypes;
    private final @NotNull ScrSoundTypeView soundTypes;

    private final @NotNull ScrFlingyProperties flingyProperties;

    /**
     * The iscript of the games: the installed file, replaced once by the file with the added scripts when the game definition is built.
     */
    private @NotNull IscriptFile iscript;
    /**
     * The iscript rebuilt as instructions, shared by the game copies; replaced with {@link #iscript}.
     */
    private @NotNull ScrIscriptOffsets iscriptOffsets;
    private @NotNull AnimationLibrary iscriptLibrary;
    private @NotNull AnimationProgram iscriptProgram;

    private final @NotNull TblFile imagesTbl;
    private final @NotNull Map<Integer, GrpFile> grpCache;

    /**
     * The files of this game copy that win over the installed and mod files of the same path ({@link #putGameFile}), by path; empty in the
     * installed data.
     */
    private final @NotNull Map<String, byte[]> gameFiles;
    /**
     * The GRPs of {@link #gameFiles} parsed so far, by path.
     */
    private final @NotNull Map<String, GrpFile> gameGrps;

    /**
     * The type-7 code constants, snapshot records and Storm archive records of the installed executable
     * ({@code x86_64/StarCraft.exe} next to the storage), read once; unknown when the executable is missing or another
     * version.
     */
    private final @NotNull NativeCodeConstants codeConstants;

    private final int @NotNull [] imageDamageOverlayCounts;
    /**
     * The installed data whose damage-overlay bytes a game's copy starts from, or {@code null} for the installed data
     * itself.
     */
    private final @Nullable GameData imageDamageOverlayBase;

    /**
     * The overlay resources by image and overlay table, loaded on first use.
     */
    private final byte @NotNull [] @Nullable [] imageOverlayResources;
    /**
     * The overlay resources read by path ({@link #readOverlayResource}), loaded on first use.
     */
    private final @NotNull Map<String, byte[]> overlayResourceFiles;

    private final @Nullable TerrainTileset @NotNull [] terrainTilesets;
    /**
     * The race sound preload lists ({@link SoundPreloadListUtils}), built once from {@code rez/sfx.json} and shared by the game
     * copies; element {@code 0} holds the three lists once built.
     */
    private final byte @NotNull [] @Nullable [] @NotNull [] soundPreloadLists;
    /**
     * The unit finder search counter of the client process, shared by every game copy: it starts at zero with the installed data and no game
     * start resets it.
     */
    private final @NotNull SearchCounter unitFinderSearchCounter;

    /**
     * The player color tables ({@link #getPlayerColorTables()}).
     */
    private int @Nullable [] @NotNull [] playerColorTables;

    private byte @Nullable [] foliageDefinitions;
    private byte @Nullable [] foliageAnimation;
    private final byte @NotNull [] @Nullable [] foliageDistributions;
    private final byte @NotNull [] @Nullable [] foliageTerrainGroups;

    /**
     * Creates a {@link GameData} instance over the installed data.
     *
     * @param storage   the CASC storage, owned by the created instance
     * @param units     the unit type table ({@code units.dat})
     * @param weapons   the weapon type table ({@code weapons.dat})
     * @param flingy    the flingy type table ({@code flingy.dat})
     * @param sprites   the sprite type table ({@code sprites.dat})
     * @param images    the image type table ({@code images.dat})
     * @param orders    the order type table ({@code orders.dat})
     * @param upgrades  the upgrade type table ({@code upgrades.dat})
     * @param techdata  the technology type table ({@code techdata.dat})
     * @param sfxdata   the sound type table ({@code sfxdata.dat})
     * @param iscript   the animation scripts ({@code iscript.bin})
     * @param imagesTbl the image file names ({@code images.tbl})
     */
    private GameData(@NotNull CascStorage storage,
                     @NotNull DatTable units,
                     @NotNull DatTable weapons,
                     @NotNull DatTable flingy,
                     @NotNull DatTable sprites,
                     @NotNull DatTable images,
                     @NotNull DatTable orders,
                     @NotNull DatTable upgrades,
                     @NotNull DatTable techdata,
                     @NotNull DatTable sfxdata,
                     @NotNull IscriptFile iscript,
                     @NotNull TblFile imagesTbl) {
        this.storage   = storage;
        this.installed = null;

        this.gameDefinition    = null;
        this.contentRegistered = false;

        this.addedUnitTypes = new ScrAddedUnitTypes();
        this.addedGraphics  = ScrAddedGraphics.create(iscript);

        this.units    = units;
        this.weapons  = weapons;
        this.flingy   = flingy;
        this.sprites  = sprites;
        this.images   = images;
        this.orders   = orders;
        this.upgrades = upgrades;
        this.techdata = techdata;
        this.sfxdata  = sfxdata;

        this.unitTypes    = UnitsDat.createTypeTable(units);
        this.weaponTypes  = WeaponsDat.createTypeTable(weapons);
        this.flingyTypes  = FlingyDat.createTypeTable(flingy);
        this.spriteTypes  = SpritesDat.createTypeTable(sprites);
        this.imageTypes   = ImagesDat.createTypeTable(images);
        this.orderTypes   = OrdersDat.createTypeTable(orders);
        this.upgradeTypes = UpgradesDat.createTypeTable(upgrades);
        this.techTypes    = TechdataDat.createTypeTable(techdata);
        this.soundTypes   = SfxdataDat.createTypeTable(sfxdata);

        this.flingyProperties = new ScrFlingyProperties(this.flingyTypes, null);

        this.iscript        = iscript;
        this.iscriptOffsets = ScrIscriptOffsets.create(iscript);
        this.iscriptLibrary = new ScrIscriptImporter(iscript, this.iscriptOffsets).importLibrary();
        this.iscriptProgram = this.iscriptLibrary.getPrograms().get(ScrIscriptImporter.PROGRAM_ID);

        this.imagesTbl = imagesTbl;
        this.grpCache  = new HashMap<>();

        this.gameFiles = new HashMap<>();
        this.gameGrps  = new HashMap<>();

        this.codeConstants = new NativeCodeConstants();

        this.codeConstants.loadExecutable(storage.getInstallRoot().resolve(EXECUTABLE_DIRECTORY).resolve(EXECUTABLE_FILE_NAME));

        this.imageDamageOverlayCounts = new int[ImagesDat.IMAGE_COUNT];
        this.imageDamageOverlayBase   = null;

        this.imageOverlayResources = new byte[ImagesDat.IMAGE_COUNT * OVERLAY_TABLE_COUNT][];
        this.overlayResourceFiles  = new HashMap<>();

        Arrays.fill(this.imageDamageOverlayCounts, -1);

        this.terrainTilesets         = new TerrainTileset[TILESET_NAMES.length];
        this.soundPreloadLists       = new byte[1][][];
        this.unitFinderSearchCounter = new SearchCounter();

        this.playerColorTables = null;

        this.foliageDefinitions   = null;
        this.foliageAnimation     = null;
        this.foliageDistributions = new byte[TILESET_NAMES.length][];
        this.foliageTerrainGroups = new byte[TILESET_NAMES.length][];
    }

    /**
     * Creates a {@link GameData} instance for one game: DAT tables over the game's engine content, sharing the storage, scripts, images and resource
     * caches of the base data. A copy of the installed data keeps the content's values, which its definition imported from the installed tables; a
     * copy of a game copy starts with the values of that game's tables.
     *
     * @param base    the data the copy is made from
     * @param content the engine content of the game, the store of the copy's DAT values
     */
    private GameData(@NotNull GameData base, @NotNull GameContent content) {
        GameData installedData = base.installed == null ? base : base.installed;

        this.storage   = base.storage;
        this.installed = installedData;

        this.gameDefinition    = null;
        this.contentRegistered = false;

        this.addedUnitTypes = installedData.addedUnitTypes;
        this.addedGraphics  = installedData.addedGraphics;

        this.units    = ScrDatBindingUtils.bind(ScrDatKind.UNITS, content, installedData.units);
        this.weapons  = ScrDatBindingUtils.bind(ScrDatKind.WEAPONS, content, installedData.weapons);
        this.flingy   = ScrDatBindingUtils.bind(ScrDatKind.FLINGY, content, installedData.flingy);
        this.sprites  = ScrDatBindingUtils.bind(ScrDatKind.SPRITES, content, installedData.sprites);
        this.images   = ScrDatBindingUtils.bind(ScrDatKind.IMAGES, content, installedData.images);
        this.orders   = ScrDatBindingUtils.bind(ScrDatKind.ORDERS, content, installedData.orders);
        this.upgrades = ScrDatBindingUtils.bind(ScrDatKind.UPGRADES, content, installedData.upgrades);
        this.techdata = ScrDatBindingUtils.bind(ScrDatKind.TECHDATA, content, installedData.techdata);
        this.sfxdata  = ScrDatBindingUtils.bind(ScrDatKind.SOUNDS, content, installedData.sfxdata);

        if (base.installed != null) {
            this.units.copyValuesFrom(base.units);
            this.weapons.copyValuesFrom(base.weapons);
            this.flingy.copyValuesFrom(base.flingy);
            this.sprites.copyValuesFrom(base.sprites);
            this.images.copyValuesFrom(base.images);
            this.orders.copyValuesFrom(base.orders);
            this.upgrades.copyValuesFrom(base.upgrades);
            this.techdata.copyValuesFrom(base.techdata);
            this.sfxdata.copyValuesFrom(base.sfxdata);
        }

        this.unitTypes    = UnitsDat.createTypeTable(this.units, ScrDatBindingUtils.bindTraitColumns(content),
                                                     ScrDatBindingUtils.bindAddedColumns(ScrDatKind.UNITS, content),
                                                     ScrDatBindingUtils.bindAddedTraitColumns(content), installedData.addedUnitTypes::getBaseId);
        this.weaponTypes  = WeaponsDat.createTypeTable(this.weapons, ScrDatBindingUtils.bindAddedColumns(ScrDatKind.WEAPONS, content));
        this.flingyTypes  = FlingyDat.createTypeTable(this.flingy, ScrDatBindingUtils.bindAddedColumns(ScrDatKind.FLINGY, content));
        this.spriteTypes  = SpritesDat.createTypeTable(this.sprites, ScrDatBindingUtils.bindAddedColumns(ScrDatKind.SPRITES, content));
        this.imageTypes   = ImagesDat.createTypeTable(this.images, ScrDatBindingUtils.bindAddedColumns(ScrDatKind.IMAGES, content));
        this.orderTypes   = OrdersDat.createTypeTable(this.orders);
        this.upgradeTypes = UpgradesDat.createTypeTable(this.upgrades);
        this.techTypes    = TechdataDat.createTypeTable(this.techdata);
        this.soundTypes   = SfxdataDat.createTypeTable(this.sfxdata);

        this.flingyProperties = new ScrFlingyProperties(this.flingyTypes, content.getTable(MotionProfile.KIND));

        this.iscript        = base.iscript;
        this.iscriptOffsets = base.iscriptOffsets;
        this.iscriptLibrary = base.iscriptLibrary;
        this.iscriptProgram = base.iscriptProgram;

        this.imagesTbl = base.imagesTbl;
        this.grpCache  = base.grpCache;

        this.gameFiles = new HashMap<>();
        this.gameGrps  = new HashMap<>();

        this.codeConstants = base.codeConstants;

        // A game's own table for EUD writes, read through to the installed bytes until written.
        this.imageDamageOverlayCounts = new int[ImagesDat.IMAGE_COUNT];
        this.imageDamageOverlayBase   = base.imageDamageOverlayBase == null ? base : base.imageDamageOverlayBase;

        this.imageOverlayResources = base.imageOverlayResources;
        this.overlayResourceFiles  = base.overlayResourceFiles;

        Arrays.fill(this.imageDamageOverlayCounts, -1);

        this.terrainTilesets         = base.terrainTilesets;
        this.soundPreloadLists       = base.soundPreloadLists;
        this.unitFinderSearchCounter = base.unitFinderSearchCounter;

        this.playerColorTables = null;

        this.foliageDefinitions   = null;
        this.foliageAnimation     = null;
        this.foliageDistributions = new byte[TILESET_NAMES.length][];
        this.foliageTerrainGroups = new byte[TILESET_NAMES.length][];
    }

    /**
     * @return the unit type table as read from {@code units.dat}, by column
     */
    public @NotNull DatTable getUnits() {
        return this.units;
    }

    /**
     * @return the weapon type table as read from {@code weapons.dat}, by column
     */
    public @NotNull DatTable getWeapons() {
        return this.weapons;
    }

    /**
     * @return the flingy type table as read from {@code flingy.dat}, by column
     */
    public @NotNull DatTable getFlingy() {
        return this.flingy;
    }

    /**
     * @return the sprite type table as read from {@code sprites.dat}, by column
     */
    public @NotNull DatTable getSprites() {
        return this.sprites;
    }

    /**
     * @return the image type table as read from {@code images.dat}, by column
     */
    public @NotNull DatTable getImages() {
        return this.images;
    }

    /**
     * @return the order type table as read from {@code orders.dat}, by column
     */
    public @NotNull DatTable getOrders() {
        return this.orders;
    }

    /**
     * @return the upgrade type table as read from {@code upgrades.dat}, by column
     */
    public @NotNull DatTable getUpgrades() {
        return this.upgrades;
    }

    /**
     * @return the technology type table as read from {@code techdata.dat}, by column
     */
    public @NotNull DatTable getTechdata() {
        return this.techdata;
    }

    /**
     * @return the sound type table as read from {@code sfxdata.dat}, by column
     */
    public @NotNull DatTable getSfxdata() {
        return this.sfxdata;
    }

    /**
     * Returns the unit types a mod adds after the native {@code units.dat} entries. The registration is open until the content is registered
     * ({@link #registerContent}, {@link #getGameDefinition()}), so a mod adds its types right after loading the data; a game copy returns the
     * installed data's types. A game copy's unit type table ({@link #getUnitTypes()}) reads them from the ids {@link ScrAddedUnitTypes#FIRST_ID} on.
     *
     * @return the added unit types
     */
    public @NotNull ScrAddedUnitTypes getAddedUnitTypes() {
        return this.addedUnitTypes;
    }

    /**
     * Returns the images, sprites, flingy entries and iscript scripts a mod adds after the native ones. The registration is open until the content
     * is registered ({@link #registerContent}, {@link #getGameDefinition()}), so a mod adds its entries right after loading the data, as it adds
     * its unit types; a game copy returns the installed data's entries. A game copy's image, sprite and flingy tables read them from the first
     * added id on, and the iscript of the games ({@link #getIscript()}) holds the added scripts once the content is registered.
     *
     * @return the added graphics
     */
    public @NotNull ScrAddedGraphics getAddedGraphics() {
        return this.addedGraphics;
    }

    /**
     * Returns the native unit type whose per-type rules apply to a type: the type itself for every id that is not an added unit type, the base
     * type an added unit type copies its values from ({@link ScrAddedUnitType#getBaseType()}) for an added type. A routine that switches over the
     * native unit types switches over this type, so an added unit is handled as a unit of its base type.
     *
     * @param unitType the unit type
     * @return the native unit type of the per-type rules
     */
    public int getBaseType(int unitType) {
        return this.addedUnitTypes.contains(unitType) ? this.addedUnitTypes.getBaseId(unitType) : unitType;
    }

    /**
     * Returns the native unit type whose per-type rules apply to a unit: the base type ({@link #getBaseType(int)}) of its type. The values of
     * the unit type table stay the unit's own.
     *
     * @param unit the unit
     * @return the native unit type of the per-type rules
     */
    public int getBaseType(@NotNull Unit unit) {
        return this.getBaseType(unit.getUnitId());
    }

    /**
     * Returns the button set a unit of a type shows as its own: the type itself for a native type, the native type an added unit type names
     * ({@link ScrAddedUnitType#getButtonSetType()}) for an added type, whose id would otherwise name a native
     * special button set.
     *
     * @param unitType the unit type
     * @return the button set
     */
    public int getButtonSet(int unitType) {
        return this.addedUnitTypes.contains(unitType) ? ScrUnits.getNativeId(this.addedUnitTypes.get(unitType).getButtonSetType()) : unitType;
    }

    /**
     * Returns the unit type whose wireframe the status panel and whose command icon the train button and the observer production list show for a
     * type: the type itself for a native type, the native type an added unit type names
     * ({@link ScrAddedUnitType#getWireframeType()}) for an added type.
     *
     * @param unitType the unit type
     * @return the wireframe type
     */
    public int getWireframeType(int unitType) {
        return this.addedUnitTypes.contains(unitType) ? ScrUnits.getNativeId(this.addedUnitTypes.get(unitType).getWireframeType()) : unitType;
    }

    /**
     * Returns the frame of the wireframe sheets the status panel shows for a unit type: its wireframe type ({@link #getWireframeType}), or the
     * own added wireframe of an added type that names one ({@link ScrAddedUnitType#getWireframe()}).
     *
     * @param unitType the unit type
     * @return the wireframe frame
     */
    public int getWireframe(int unitType) {
        if (this.addedUnitTypes.contains(unitType)) {
            int wireframe = this.addedUnitTypes.get(unitType).getWireframe();

            if (wireframe != ScrAddedUnitType.NO_INTERFACE_FRAME) {
                return wireframe;
            }
        }

        return this.getWireframeType(unitType);
    }

    /**
     * Returns the frame of the command icon sheet that the train button and the production queue show for a unit type: its wireframe type
     * ({@link #getWireframeType}), or the own added command icon of an added type that names one
     * ({@link ScrAddedUnitType#getCommandIcon()}).
     *
     * @param unitType the unit type
     * @return the command icon frame
     */
    public int getCommandIcon(int unitType) {
        if (this.addedUnitTypes.contains(unitType)) {
            int commandIcon = this.addedUnitTypes.get(unitType).getCommandIcon();

            if (commandIcon != ScrAddedUnitType.NO_INTERFACE_FRAME) {
                return commandIcon;
            }
        }

        return this.getWireframeType(unitType);
    }

    /**
     * Returns the name the interface shows for an added unit type.
     *
     * @param unitType the unit type
     * @return the name of the added type, or {@code null} for every other type
     */
    public @Nullable String getAddedUnitName(int unitType) {
        return this.addedUnitTypes.contains(unitType) ? this.addedUnitTypes.get(unitType).getName() : null;
    }

    /**
     * @return the unit type table, typed over {@link #getUnits()}
     */
    public @NotNull ScrUnitTypeView getUnitTypes() {
        return this.unitTypes;
    }

    /**
     * @return the weapon type table, typed over {@link #getWeapons()}
     */
    public @NotNull ScrWeaponTypeView getWeaponTypes() {
        return this.weaponTypes;
    }

    /**
     * @return the flingy type table, typed over {@link #getFlingy()}
     */
    public @NotNull ScrFlingyTypeView getFlingyTypes() {
        return this.flingyTypes;
    }

    /**
     * @return the flingy type values for the engine motion algorithm, over {@link #getFlingyTypes()} and a game copy's accelerating turn column
     */
    public @NotNull ScrFlingyProperties getFlingyProperties() {
        return this.flingyProperties;
    }

    /**
     * @return the sprite type table, typed over {@link #getSprites()}
     */
    public @NotNull ScrSpriteTypeView getSpriteTypes() {
        return this.spriteTypes;
    }

    /**
     * @return the image type table, typed over {@link #getImages()}
     */
    public @NotNull ScrImageTypeView getImageTypes() {
        return this.imageTypes;
    }

    /**
     * @return the order type table, typed over {@link #getOrders()}
     */
    public @NotNull ScrOrderTypeView getOrderTypes() {
        return this.orderTypes;
    }

    /**
     * @return the upgrade type table, typed over {@link #getUpgrades()}
     */
    public @NotNull ScrUpgradeTypeView getUpgradeTypes() {
        return this.upgradeTypes;
    }

    /**
     * @return the technology type table, typed over {@link #getTechdata()}
     */
    public @NotNull ScrTechTypeView getTechTypes() {
        return this.techTypes;
    }

    /**
     * @return the sound type table, typed over {@link #getSfxdata()}
     */
    public @NotNull ScrSoundTypeView getSoundTypes() {
        return this.soundTypes;
    }

    /**
     * @return the animation scripts ({@code iscript.bin})
     */
    public @NotNull IscriptFile getIscript() {
        return this.iscript;
    }

    /**
     * @return the map between the iscript offsets and the positions of the iscript program
     */
    public @NotNull ScrIscriptOffsets getIscriptOffsets() {
        return this.iscriptOffsets;
    }

    /**
     * Returns the iscript as an animation library: one program with a position for every iscript offset ({@link #getIscriptOffsets()}), the 28
     * animation kinds and one animation set per script ID.
     *
     * @return the iscript animation library
     */
    public @NotNull AnimationLibrary getIscriptLibrary() {
        return this.iscriptLibrary;
    }

    /**
     * @return the image file names ({@code images.tbl}), the GRP and overlay paths the {@code images.dat} entries name
     */
    public @NotNull TblFile getImageNames() {
        return this.imagesTbl;
    }

    /**
     * @return the one program of the iscript library
     */
    public @NotNull AnimationProgram getIscriptProgram() {
        return this.iscriptProgram;
    }

    /**
     * @return the code constants of the installed executable ({@link NativeCodeConstants#isKnown()} tells whether it was read)
     */
    public @NotNull NativeCodeConstants getCodeConstants() {
        return this.codeConstants;
    }

    /**
     * Returns the definition of the games of the installed data: the SC:R simulation ({@link Game#register}) and the content of the data
     * ({@link #registerContent}). It is the run's definition when one is set ({@link #setGameDefinition}); otherwise the installed data builds
     * one on first use, after its requirement indices are built. Its game copies return the same instance.
     *
     * @return the game definition
     * @throws IllegalStateException if the content is registered in a definition that is not set yet, or the added scripts cannot be assembled
     */
    public @NotNull GameDefinition getGameDefinition() {
        GameData source = this.installed;

        if (source != null) {
            return source.getGameDefinition();
        }

        synchronized (this) {
            GameDefinition definition = this.gameDefinition;

            if (definition == null) {
                if (this.contentRegistered) {
                    throw Exceptions.newIllegalStateException("The content is registered in a game definition that is not set yet.");
                }

                definition          = Game.createDefinition(this);
                this.gameDefinition = definition;
            }

            return definition;
        }
    }

    /**
     * Registers the content of the installed data in an open game definition: the content imported from the installed DAT tables, the added
     * unit types ({@link #getAddedUnitTypes()}) and the added graphics ({@link #getAddedGraphics()}), both closed by the registration, and the
     * SC:R per-player and damage layer content ({@link Game#registerContent}). The installed data first replaces its iscript with the one
     * holding the added scripts. Its games use the definition built from the builder once it is set ({@link #setGameDefinition}).
     *
     * @param definition the open definition of the run, with the SC:R simulation registered ({@link Game#register})
     * @throws IllegalStateException if this is a game copy, the content is registered already, or the added scripts cannot be assembled
     */
    public synchronized void registerContent(GameDefinition.@NotNull Builder definition) {
        if (this.installed != null) {
            throw Exceptions.newIllegalStateException("A game copy registers no content.");
        }

        if (this.contentRegistered) {
            throw Exceptions.newIllegalStateException("The content is registered already.");
        }

        this.applyAddedScripts();

        Game.registerContent(this, definition.getContent());

        this.contentRegistered = true;
    }

    /**
     * Sets the definition of the games of the installed data: the run's definition built from the builder the content was registered in
     * ({@link #registerContent}). Setting the same definition again changes nothing.
     *
     * @param definition the built definition of the run
     * @throws IllegalStateException    if this is a game copy, or the content is not registered or the games use another definition
     * @throws IllegalArgumentException if the definition does not hold the animations of the registered content
     */
    public synchronized void setGameDefinition(@NotNull GameDefinition definition) {
        if (this.installed != null) {
            throw Exceptions.newIllegalStateException("A game copy takes the installed data's definition.");
        }

        GameDefinition current = this.gameDefinition;

        if (current == definition) {
            return;
        }

        if (current != null || !this.contentRegistered) {
            throw Exceptions.newIllegalStateException("The definition is not built from the registered content of the data.");
        }

        if (definition.getContentDefinition().getAnimations() != this.iscriptLibrary) {
            throw Exceptions.newIllegalArgumentException("The definition does not hold the animations of the registered content.");
        }

        this.gameDefinition = definition;
    }

    /**
     * Replaces the iscript of the installed data with the one holding the added scripts ({@link ScrAddedGraphics#createIscript}); without added
     * scripts the installed iscript stays.
     *
     * @throws IllegalStateException if the added scripts cannot be assembled
     */
    private void applyAddedScripts() {
        if (this.addedGraphics.getScripts().isEmpty()) {
            return;
        }

        IscriptFile scripts;

        try {
            scripts = this.addedGraphics.createIscript(this.iscript);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The added iscript scripts cannot be assembled.");
        }

        this.iscript        = scripts;
        this.iscriptOffsets = ScrIscriptOffsets.create(scripts);
        this.iscriptLibrary = new ScrIscriptImporter(scripts, this.iscriptOffsets).importLibrary();
        this.iscriptProgram = this.iscriptLibrary.getPrograms().get(ScrIscriptImporter.PROGRAM_ID);
    }

    /**
     * @return the unit finder search counter of the process that loaded this data, shared by its game copies
     */
    public @NotNull SearchCounter getUnitFinderSearchCounter() {
        return this.unitFinderSearchCounter;
    }

    /**
     * Creates a {@link GameData} instance with the DAT memory of one game outside a running game: DAT tables over a new engine content of the
     * game definition ({@link #getGameDefinition()}), which start with this instance's values and which EUD, map settings and saved games can
     * write. This instance is not modified. A game creates its own copy over its engine content ({@link #createGameCopy(GameContent)}).
     *
     * @return the created {@link GameData} instance
     */
    public @NotNull GameData createGameCopy() {
        return new GameData(this, GameContent.create(this.getGameDefinition().getContentDefinition(), ScrContentImporter.PLAYER_COUNT));
    }

    /**
     * Creates a {@link GameData} instance with the DAT memory of one game: DAT tables over the game's engine content, which start with this
     * instance's values. A copy of the installed data takes them from the content, whose definition holds the installed values; a copy of a game
     * copy writes that game's values into the content. Storage, scripts, images and resource caches are shared with this instance, and this
     * instance is not modified. Only the instance created by {@link #load(CascStorage)} owns the storage and may be closed.
     *
     * @param content the engine content of the game, created from {@link #getGameDefinition()}
     * @return the created {@link GameData} instance
     * @throws IllegalArgumentException if the content was created from another definition
     */
    public @NotNull GameData createGameCopy(@NotNull GameContent content) {
        if (content.getDefinition() != this.getGameDefinition().getContentDefinition()) {
            throw Exceptions.newIllegalArgumentException("The content was not created from the definition of this game data.");
        }

        return new GameData(this, content);
    }

    /**
     * Returns the first {@code images.dat} entry that names the same graphics file as the supplied image. Saved image records
     * use this first matching entry.
     *
     * @param imageTypeId the {@code images.dat} index
     * @return the index of the first {@code images.dat} entry with the same GRP file
     */
    public int getImageGraphicsEntry(int imageTypeId) {
        int graphicsFile = this.imageTypes.getGraphicsFile(imageTypeId);

        for (int entryIndex = 0; entryIndex < imageTypeId; entryIndex++) {
            if (this.imageTypes.getGraphicsFile(entryIndex) == graphicsFile) {
                return entryIndex;
            }
        }

        return imageTypeId;
    }

    /**
     * Reads an installed file whose bytes a game structure keeps unchanged, as the EUD emulation's copies of the
     * wireframe GRP files or the trigger records of a victory condition ({@link VictoryCondition#getTriggerFile}).
     *
     * @param path the storage path
     * @return the file bytes
     * @throws IOException if the file cannot be read
     */
    public byte @NotNull [] readInstalledFile(@NotNull String path) throws IOException {
        return this.storage.readFile(path);
    }

    /**
     * Returns the player color remapping tables the game keeps per player in the game context: the eight
     * {@code game/tunit.pcx} indices of each of its sixteen colors and the {@code game/tminimap.pcx} index of each.
     *
     * @return {@code [color][0..7]} unit remapping indices, then {@code [color][8]} the minimap index
     * @throws IOException if either table cannot be read
     */
    public synchronized int @NotNull [] @NotNull [] getPlayerColorTables() throws IOException {
        if (this.playerColorTables == null) {
            PcxIndexedImage unitImage = PcxIndexedImage.decode(this.storage.readFile("game/tunit.pcx"));
            PcxIndexedImage minimapImage = PcxIndexedImage.decode(this.storage.readFile("game/tminimap.pcx"));
            int colorCount = minimapImage.getWidth();
            int[][] tables = new int[colorCount][PlayerColorRows.UNIT_ROW + 1];

            for (int color = 0; color < colorCount; color++) {
                for (int rowIndex = 0; rowIndex < PlayerColorRows.UNIT_ROW; rowIndex++) {
                    tables[color][rowIndex] = unitImage.getPixel(color * PlayerColorRows.UNIT_ROW + rowIndex, 0);
                }

                tables[color][PlayerColorRows.UNIT_ROW] = minimapImage.getPixel(color, 0);
            }

            this.playerColorTables = tables;
        }

        return this.playerColorTables;
    }

    /**
     * Loads and caches the terrain flag tables of a map tileset.
     *
     * @param tileset the tileset index from {@code 0} through {@code 7}
     * @return the shared terrain tables
     * @throws IOException if the tileset is unsupported or its files cannot be read
     */
    public @NotNull TerrainTileset getTerrainTileset(int tileset) throws IOException {
        if (tileset < 0 || tileset >= this.terrainTilesets.length) {
            throw Exceptions.newIOException("Unsupported terrain tileset index: {0}", tileset);
        }

        TerrainTileset terrain = this.terrainTilesets[tileset];

        if (terrain == null) {
            terrain                       = TerrainTileset.load(this.storage, tileset);
            this.terrainTilesets[tileset] = terrain;
        }

        return terrain;
    }

    /**
     * Creates a {@link Foliage} instance for a map, before the map units are created and the foliage grid is populated.
     * <p>
     * Reads the foliage definitions ({@code 60}-byte records), the foliage animation and the distribution and terrain groups of the tileset
     * once and keeps them; the definition counts must match.
     *
     * @param mapWidth the unsigned WORD map width
     * @param tileset  the map tileset index
     * @return the created {@link Foliage} instance, enabled, with a cleared grid
     * @throws IOException if the tileset is unsupported, a file cannot be read, or the data has an unsupported size or content
     */
    public @NotNull Foliage createFoliage(int mapWidth, int tileset) throws IOException {
        if (tileset < 0 || tileset >= TILESET_NAMES.length) {
            throw Exceptions.newIOException("Unsupported foliage tileset index: {0}", tileset);
        }

        if (this.foliageDefinitions == null) {
            byte[] definitions = this.storage.readFile("tileset/foliage.bin");

            if (definitions.length < FoliageDefinition.RECORD_SIZE || definitions.length % FoliageDefinition.RECORD_SIZE != 0) {
                throw Exceptions.newIOException("Unsupported foliage definition extent.");
            }

            this.foliageDefinitions = definitions;
        }

        if (this.foliageAnimation == null) {
            this.foliageAnimation = this.storage.readFile("tileset/foliage.anim");
        }

        if (this.foliageDistributions[tileset] == null) {
            byte[] distribution = this.storage.readFile("tileset/" + TILESET_NAMES[tileset] + ".fol");
            byte[] terrainGroups = this.storage.readFile("tileset/" + TILESET_NAMES[tileset] + ".cv5");

            this.foliageDistributions[tileset] = distribution;
            this.foliageTerrainGroups[tileset] = terrainGroups;
        }

        Foliage foliage = new Foliage(mapWidth, this.foliageDefinitions);

        try {
            foliage.loadPopulationData(this.foliageDistributions[tileset], this.foliageAnimation, this.foliageTerrainGroups[tileset]);
        } catch (IllegalArgumentException | UnsupportedOperationException exception) {
            throw Exceptions.newIOException(exception, "Unsupported native foliage population data.");
        }

        return foliage;
    }

    /**
     * Returns the GRP path referenced by the given {@code images.dat} entry.
     *
     * @param imageTypeId the {@code images.dat} index
     * @return the CASC path, including the {@code unit/} root
     * @throws IOException if the image string index is invalid or does not reference a GRP
     */
    public @NotNull String getGrpPath(int imageTypeId) throws IOException {
        int stringIndex = this.imageTypes.getGraphicsFile(imageTypeId) - 1;

        if (stringIndex < 0 || stringIndex >= this.imagesTbl.getStringCount()) {
            throw Exceptions.newIOException("The images.tbl index is out of bounds for image {0}: {1}", imageTypeId, stringIndex);
        }

        String relativePath = this.imagesTbl.getString(stringIndex).replace('\\', '/');

        if (!relativePath.toLowerCase(Locale.ROOT).endsWith(".grp")) {
            throw Exceptions.newIOException("The image does not reference a GRP file: {0}", relativePath);
        }

        return "unit/" + relativePath;
    }

    /**
     * Loads and caches the GRP referenced by the given {@code images.dat} entry. An added image ({@link #getAddedGraphics()}) reads the SD frames
     * of its mod files, or the installed GRP of its base image when the mod gives none. A file this game was given at the image's frames path
     * ({@link #putGameFile}, {@link #getFramesPath}) wins over both.
     *
     * @param imageTypeId the {@code images.dat} index or added image id
     * @return the parsed GRP file
     * @throws IOException if the path cannot be resolved or the GRP cannot be decoded
     */
    public @NotNull GrpFile getGrpFile(int imageTypeId) throws IOException {
        if (!this.gameFiles.isEmpty()) {
            String path = this.getFramesPath(imageTypeId);
            byte[] contents = this.gameFiles.get(path);

            if (contents != null) {
                GrpFile frames = this.gameGrps.get(path);

                if (frames == null) {
                    frames = GrpFile.parse(contents);
                    this.gameGrps.put(path, frames);
                }

                return frames;
            }
        }

        GrpFile grpFile = this.grpCache.get(imageTypeId);

        if (grpFile != null) {
            return grpFile;
        }

        if (this.addedGraphics.containsImage(imageTypeId)) {
            ScrAddedImage added = this.addedGraphics.getImage(imageTypeId);

            grpFile = added.getGraphics() == null ? this.getGrpFile(added.getBaseImage()) : added.getGraphics().loadFrames();
        } else {
            grpFile = GrpFile.parse(this.storage.readFile(this.getGrpPath(imageTypeId)));
        }

        this.grpCache.put(imageTypeId, grpFile);

        return grpFile;
    }

    /**
     * Returns the path of the frames an image reads ({@link #getGrpFile}): the GRP path of a native image ({@link #getGrpPath}), the frames path
     * of the mod files of an added image, or the frames path of its base image when the mod gives none.
     *
     * @param imageTypeId the {@code images.dat} index or added image id
     * @return the storage path or mod file path
     * @throws IOException if the image string index is invalid or does not reference a GRP
     */
    public @NotNull String getFramesPath(int imageTypeId) throws IOException {
        if (this.addedGraphics.containsImage(imageTypeId)) {
            ScrAddedImage added = this.addedGraphics.getImage(imageTypeId);

            return added.getGraphics() == null ? this.getFramesPath(added.getBaseImage()) : added.getGraphics().getFramesPath();
        }

        return this.getGrpPath(imageTypeId);
    }

    /**
     * Gives this game a file that wins over the installed file or the mod file of the same path in the game's reads of image frames
     * ({@link #getGrpFile}, by {@link #getFramesPath}) and of overlay positions ({@link #getImageOverlayOffset},
     * {@link #getImageDamageOverlayCount}); a later file of the path replaces it. An image created before keeps the frames it was created with,
     * so the file is given before the game creates an image that reads it. The other games of the installed data read their own files.
     *
     * @param path     the storage path ({@code unit/...}) or mod file path
     * @param contents the file contents, kept and not changed afterwards
     * @throws IllegalStateException if this is the installed data
     */
    public void putGameFile(@NotNull String path, byte @NotNull [] contents) {
        if (this.installed == null) {
            throw Exceptions.newIllegalStateException("The installed data takes no file of a game.");
        }

        this.gameFiles.put(path, contents);
        this.gameGrps.remove(path);
    }

    /**
     * Sets a damage-overlay byte of this game, as an EUD write to its damage-overlay table does.
     *
     * @param imageTypeId the {@code images.dat} index
     * @param value       the byte, kept in its low eight bits
     */
    public void setImageDamageOverlayCount(int imageTypeId, int value) {
        this.imageDamageOverlayCounts[imageTypeId] = value & BYTE_MASK;
    }

    /**
     * Loads and caches the damage-overlay byte of an image.
     * <p>
     * The byte counts the first {@code 22} coordinate pairs of the first damage-overlay frame that differ from
     * {@code (127, 127)}, then stores twice that count. A zero {@code images.dat} reference represents an absent resource and
     * yields zero. A file this game was given at the damage overlay's path ({@link #putGameFile}) wins over the installed one. An added image
     * of a game counts the damage overlay its game's {@code images.dat} values name.
     *
     * @param imageTypeId the {@code images.dat} index or added image id
     * @return twice the number of present damage-overlay positions, from {@code 0} through {@code 44}
     * @throws IOException if the referenced table string or coordinate data is invalid
     */
    public int getImageDamageOverlayCount(int imageTypeId) throws IOException {
        if (this.addedGraphics.containsImage(imageTypeId)) {
            return this.installed == null ? this.getImageDamageOverlayCount(this.addedGraphics.getOverlayImage(imageTypeId))
                                          : this.countDamageOverlay(imageTypeId);
        }

        int count = this.imageDamageOverlayCounts[imageTypeId];

        if (count >= 0) {
            return count;
        }

        if (this.imageDamageOverlayBase != null && !this.hasGameOverlay(imageTypeId, ScrImageTypeView.OVERLAY_DAMAGE)) {
            return this.imageDamageOverlayBase.getImageDamageOverlayCount(imageTypeId);
        }

        count = this.countDamageOverlay(imageTypeId);

        this.imageDamageOverlayCounts[imageTypeId] = count;

        return count;
    }

    /**
     * Checks whether this game was given the file of an overlay resource of an image ({@link #putGameFile}).
     *
     * @throws IOException if the referenced table string is invalid
     */
    private boolean hasGameOverlay(int imageTypeId, int overlayType) throws IOException {
        return !this.gameFiles.isEmpty() && this.imageTypes.getOverlay(imageTypeId, overlayType) != 0 &&
               this.gameFiles.containsKey(this.getOverlayPath(imageTypeId, overlayType));
    }

    /**
     * Counts the damage-overlay byte of an image from the damage overlay its {@code images.dat} values name.
     *
     * @return twice the number of present damage-overlay positions, {@code 0} for an image without a damage overlay
     * @throws IOException if the referenced table string or coordinate data is invalid
     */
    private int countDamageOverlay(int imageTypeId) throws IOException {
        if (this.imageTypes.getDamageOverlay(imageTypeId) == 0) {
            return 0;
        }

        String path = this.getOverlayPath(imageTypeId, ScrImageTypeView.OVERLAY_DAMAGE);
        byte[] contents = this.readOverlayResource(path);

        if (contents.length < OVERLAY_HEADER_SIZE + OVERLAY_FRAME_OFFSET_SIZE) {
            throw Exceptions.newIOException("Damage-overlay data lacks its first frame offset: {0}", path);
        }

        long frameOffset = Integer.toUnsignedLong(ByteBuffer.wrap(contents).order(ByteOrder.LITTLE_ENDIAN).getInt(OVERLAY_HEADER_SIZE));

        if (frameOffset + DAMAGE_OVERLAY_POSITIONS * OVERLAY_POSITION_SIZE > contents.length) {
            throw Exceptions.newIOException("Damage-overlay data lacks 22 first-frame positions: {0}", path);
        }

        int count = 0;

        for (int positionIndex = 0; positionIndex < DAMAGE_OVERLAY_POSITIONS; positionIndex++) {
            int offset = (int) frameOffset + positionIndex * OVERLAY_POSITION_SIZE;

            if (contents[offset] != ABSENT_OVERLAY_COORDINATE || contents[offset + 1] != ABSENT_OVERLAY_COORDINATE) {
                count += DAMAGE_OVERLAY_COUNT_PER_POSITION;
            }
        }

        return count;
    }

    /**
     * Returns the storage path of an overlay resource of an image, after its {@code images.dat} values.
     *
     * @throws IOException if the image has no resource for the overlay table or its string index is invalid
     */
    private @NotNull String getOverlayPath(int imageTypeId, int overlayType) throws IOException {
        int stringIndex = this.imageTypes.getOverlay(imageTypeId, overlayType) - 1;

        if (stringIndex < 0) {
            throw Exceptions.newIOException("Image {0} has no overlay table {1}.", imageTypeId, overlayType);
        }

        if (stringIndex >= this.imagesTbl.getStringCount()) {
            throw Exceptions.newIOException("Invalid image-overlay string index for image {0}: {1}", imageTypeId, stringIndex);
        }

        return "unit/" + this.imagesTbl.getString(stringIndex).replace('\\', '/');
    }

    /**
     * Reads an overlay resource by path: a file this game was given ({@link #putGameFile}), else the installed file, read once and kept.
     *
     * @throws IOException if the file cannot be read
     */
    private byte @NotNull [] readOverlayResource(@NotNull String path) throws IOException {
        byte[] contents = this.gameFiles.get(path);

        if (contents != null) {
            return contents;
        }

        contents = this.overlayResourceFiles.get(path);

        if (contents == null) {
            contents = this.storage.readFile(path);
            this.overlayResourceFiles.put(path, contents);
        }

        return contents;
    }

    /**
     * Returns a race sound preload list of the sound initialization ({@link SoundPreloadListUtils}), built on first use.
     *
     * @param race the race, Zerg {@code 0}, Terran {@code 1} or Protoss {@code 2}
     * @return the little-endian WORD bytes of the list, shared; callers copy them before writing
     * @throws IOException if {@code rez/sfx.json} cannot be read
     */
    public byte @NotNull [] getSoundPreloadList(int race) throws IOException {
        synchronized (this.soundPreloadLists) {
            if (this.soundPreloadLists[0] == null) {
                this.soundPreloadLists[0] = SoundPreloadListUtils.build(this.storage.readFile("rez/sfx.json"));
            }

            return this.soundPreloadLists[0][race];
        }
    }

    /**
     * Reads one signed coordinate pair from the cached Special Overlay resource.
     * <p>
     * Horizontal image mirroring is applied by the caller.
     *
     * @param imageTypeId  the {@code images.dat} index
     * @param frameIndex   the actual image frame index
     * @param overlayIndex the coordinate pair within that frame
     * @return the horizontal signed WORD in the low half and vertical signed WORD in the high half
     * @throws IOException if the image has no Special Overlay resource or the read lies past the resource
     */
    public int getImageSpecialOverlayOffset(int imageTypeId, int frameIndex, int overlayIndex) throws IOException {
        return this.getImageOverlayOffset(imageTypeId, ScrImageTypeView.OVERLAY_SPECIAL, frameIndex, overlayIndex);
    }

    /**
     * Reads one signed coordinate pair from an image overlay resource.
     * <p>
     * The frame offset DWORD and the coordinate pair are read wherever they lie in the resource: neither the frame count nor the position count of
     * the resource bounds the frame or the position. A file this game was given at the resource's path ({@link #putGameFile}) wins over the
     * installed one. An added image of a game without own offsets of the table reads the resource its game's {@code images.dat} values name.
     *
     * @param imageTypeId  the {@code images.dat} index or added image id
     * @param overlayType  the overlay table index from attack {@code 0} through shield {@code 5}
     * @param frameIndex   the actual image frame index
     * @param overlayIndex the coordinate pair within that frame
     * @return the horizontal signed WORD in the low half and vertical signed WORD in the high half
     * @throws IllegalArgumentException if the overlay table index is unsupported
     * @throws IOException              if the image has no resource for the overlay table or the read lies past the resource
     */
    public int getImageOverlayOffset(int imageTypeId, int overlayType, int frameIndex, int overlayIndex) throws IOException {
        if (overlayType < ScrImageTypeView.OVERLAY_ATTACK || overlayType > ScrImageTypeView.OVERLAY_SHIELD) {
            throw Exceptions.newIllegalArgumentException("Unsupported overlay table: {0}", overlayType);
        }

        if (this.addedGraphics.containsImage(imageTypeId)) {
            ScrAddedImage added = this.addedGraphics.getImage(imageTypeId);

            if (added.hasOverlayOffsets(overlayType)) {
                try {
                    return added.getOverlayOffset(overlayType, frameIndex, overlayIndex);
                } catch (IllegalArgumentException exception) {
                    throw Exceptions.newIOException(exception, "Added image {0} has no overlay position {1} of frame {2}.",
                                                    imageTypeId, overlayIndex, frameIndex);
                }
            }

            if (this.installed == null) {
                return this.getImageOverlayOffset(added.getBaseImage(), overlayType, frameIndex, overlayIndex);
            }
        }

        byte[] contents;

        if (this.addedGraphics.containsImage(imageTypeId) || this.hasGameOverlay(imageTypeId, overlayType)) {
            contents = this.readOverlayResource(this.getOverlayPath(imageTypeId, overlayType));
        } else {
            int resourceIndex = imageTypeId * OVERLAY_TABLE_COUNT + overlayType;

            contents = this.imageOverlayResources[resourceIndex];

            if (contents == null) {
                contents                                  = this.storage.readFile(this.getOverlayPath(imageTypeId, overlayType));
                this.imageOverlayResources[resourceIndex] = contents;
            }
        }

        long frameOffsetPosition = OVERLAY_HEADER_SIZE + (long) frameIndex * OVERLAY_FRAME_OFFSET_SIZE;

        if (frameIndex < 0 || frameOffsetPosition + OVERLAY_FRAME_OFFSET_SIZE > contents.length) {
            throw Exceptions.newIOException("Image-overlay read of image {0}, frame {1} lies past the resource.", imageTypeId, frameIndex);
        }

        int frameOffset = (int) LITTLE_ENDIAN_DWORD.get(contents, (int) frameOffsetPosition);
        long position = Integer.toUnsignedLong(frameOffset + overlayIndex * OVERLAY_POSITION_SIZE);

        if (position + OVERLAY_POSITION_SIZE > contents.length) {
            throw Exceptions.newIOException("Image-overlay read of image {0}, frame {1}, position {2} lies past the resource.",
                                            imageTypeId, frameIndex, overlayIndex);
        }

        return (contents[(int) position] & WORD_MASK) | contents[(int) position + 1] << Short.SIZE;
    }

    /**
     * Reads the subscriber node of the SD observer overlay resource ({@code SD/rez/BroadcastObserver.ui.json}).
     *
     * @return the parsed observer overlay
     * @throws IOException                   if the resource cannot be read
     * @throws UnsupportedOperationException if the resource differs from the expected one
     */
    public @NotNull ObserverOverlay loadObserverOverlay() throws IOException {
        return ObserverOverlay.parse(this.storage.readFile("SD/rez/BroadcastObserver.ui.json"));
    }

    /**
     * Reads one of the two installed AI script files.
     *
     * @param expansionScripts {@code true} to read {@code bwscript.bin}, {@code false} to read {@code aiscript.bin}
     * @return the file bytes
     * @throws IOException if the installed file cannot be read
     */
    public byte @NotNull [] readComputerScripts(boolean expansionScripts) throws IOException {
        return this.storage.readFile(expansionScripts ? "scripts/bwscript.bin" : "scripts/aiscript.bin");
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the damage-overlay table of this game copy holds a value of its own, then the table if it does. The DAT tables and the
     * files this game was given ({@link #putGameFile}) are not written.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if this is the installed data
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        if (this.installed == null) {
            throw Exceptions.newIllegalStateException("The installed data holds no state of a game.");
        }

        boolean ownCounts = false;

        for (int count : this.imageDamageOverlayCounts) {
            if (count >= 0) {
                ownCounts = true;

                break;
            }
        }

        writer.writeBoolean(ownCounts);

        if (ownCounts) {
            writer.writeInts(this.imageDamageOverlayCounts);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
     * @throws IllegalStateException if this is the installed data
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (this.installed == null) {
            throw Exceptions.newIllegalStateException("The installed data holds no state of a game.");
        }

        if (!reader.readBoolean()) {
            Arrays.fill(this.imageDamageOverlayCounts, -1);

            return;
        }

        reader.readInts(this.imageDamageOverlayCounts);

        for (int count : this.imageDamageOverlayCounts) {
            if (count < -1 || count > BYTE_MASK) {
                throw Exceptions.newIOException("Invalid damage-overlay value {0} in the state snapshot.", count);
            }
        }
    }

    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Clears the shared GRP cache and closes the owned CASC storage.
     */
    @Override
    public void close() {
        this.grpCache.clear();
        this.storage.close();
    }
}
