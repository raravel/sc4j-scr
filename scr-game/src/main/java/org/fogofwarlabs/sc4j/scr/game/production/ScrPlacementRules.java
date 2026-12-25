package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.AttachedFootprint;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainGrid;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the engine the placement rules of an SC:R game ({@link PlacementRules}): the native placement test of the game ({@link UnitPlacement})
 * on the tile grid of 32 map pixels, with the {@code units.dat} placement box as the footprint. The construction system returns them
 * ({@link ScrConstructionSystem#getPlacementRules()}); a client creates them with the remembered images of its view, so its placement footprint
 * gets the verdicts of the native placement preview, and its placement preview shows the native result of the same test with its tile codes
 * ({@link #evaluateSite}).
 * <p>
 * A check for a viewer judges the site as the placement preview judges it for that player: fogged tiles from the remembered state and the
 * remembered images the rules were created with, fogged units and the units the builder's owner does not detect not counted. A check without
 * viewer judges the site as the build command judges it for the builder's owner, and a check without viewer and builder is the game's own test
 * for the neutral player, for whom every tile counts as explored and visible and no psi field powers a site.
 * <p>
 * The builder takes part in the native test: it is no unit in the way of its own site, the occupied tiles under a grounded building that builds
 * do not block it, and a ground builder that cannot reach the site gets {@link #UNREACHABLE}. An add-on that a builder places is checked with
 * the footprint of the builder's type at the add-on's {@code units.dat} offset, its attached footprint ({@link #findAttachedFootprint}): first the
 * add-on's footprint, then the builder's, for a viewer always and else only when the add-on's footprint is valid; the site's verdict is the
 * builder's footprint's once the add-on's footprint is valid.
 * <p>
 * The native blocked code (unbuildable terrain, an occupied tile or a unit in the way) and an undetected unit give
 * {@link PlacementVerdict#BLOCKED}, a footprint off the map {@link PlacementVerdict#NOT_BUILDABLE}, and another native rule the refusal of that
 * rule, such as {@link #NO_CREEP} or {@link #NEAR_RESOURCES}.
 * <p>
 * The rules keep the result of their last check for a viewer: the site and cell checks and the native result of one footprint for one builder and
 * viewer at one game frame run the native test once, and the cells of an add-on's attached footprint read the builder's footprint of that test.
 * A check without viewer runs the test every time, since the game can change between two of its checks in one frame. Each test creates its
 * result and runs the game's unit finder, which advances the finder's query stamp.
 */
public final class ScrPlacementRules implements PlacementRules {
    /**
     * A resource depot's site lies within {@code 3} tiles of a mineral field or a geyser ({@link PlacementResult#NEAR_RESOURCES}).
     */
    public static final @NotNull PlacementVerdict NEAR_RESOURCES = PlacementVerdict.ofRefusal("scr:near-resources");
    /**
     * A tile of a site that needs creep lacks it ({@link PlacementResult#NO_CREEP}).
     */
    public static final @NotNull PlacementVerdict NO_CREEP = PlacementVerdict.ofRefusal("scr:no-creep");
    /**
     * A site that needs power lies outside the owner's psi fields ({@link PlacementResult#NO_POWER}).
     */
    public static final @NotNull PlacementVerdict NO_POWER = PlacementVerdict.ofRefusal("scr:no-power");
    /**
     * The builder cannot reach the site ({@link PlacementResult#UNREACHABLE}).
     */
    public static final @NotNull PlacementVerdict UNREACHABLE = PlacementVerdict.ofRefusal("scr:unreachable");
    /**
     * No Vespene Geyser lies under a gas building's site ({@link PlacementResult#NO_GEYSER}).
     */
    public static final @NotNull PlacementVerdict NO_GEYSER = PlacementVerdict.ofRefusal("scr:no-geyser");
    /**
     * A tile of a Nydus exit's site is not visible ({@link PlacementResult#NOT_VISIBLE}).
     */
    public static final @NotNull PlacementVerdict NOT_VISIBLE = PlacementVerdict.ofRefusal("scr:not-visible");
    /**
     * A tile of the site is unexplored ({@link PlacementResult#UNEXPLORED}).
     */
    public static final @NotNull PlacementVerdict UNEXPLORED = PlacementVerdict.ofRefusal("scr:unexplored");

    /**
     * The divisor of a placement box size that gives the distance from the box's center to its first edge.
     */
    private static final int FOOTPRINT_CENTER_DIVISOR = 2;

    /**
     * Returns the engine verdict of a native placement code: {@link PlacementVerdict#PLACEABLE} for a valid placement,
     * {@link PlacementVerdict#BLOCKED} for unbuildable terrain, an occupied tile or a unit on the site, the refusal of a native rule
     * ({@link #NEAR_RESOURCES}, {@link #NO_CREEP}, {@link #NO_POWER}, {@link #UNREACHABLE}, {@link #NO_GEYSER}, {@link #NOT_VISIBLE},
     * {@link #UNEXPLORED}) and {@link PlacementVerdict#NOT_BUILDABLE} for a footprint off the map and any other code.
     *
     * @param code the native placement code ({@link PlacementResult#getCode()} or a tile's code)
     * @return the engine verdict of the code
     */
    static @NotNull PlacementVerdict toVerdict(int code) {
        return switch (code) {
            case PlacementResult.VALID -> PlacementVerdict.PLACEABLE;
            case PlacementResult.UNDETECTED, PlacementResult.BLOCKED -> PlacementVerdict.BLOCKED;
            case PlacementResult.NEAR_RESOURCES -> NEAR_RESOURCES;
            case PlacementResult.NO_CREEP -> NO_CREEP;
            case PlacementResult.NO_POWER -> NO_POWER;
            case PlacementResult.UNREACHABLE -> UNREACHABLE;
            case PlacementResult.NO_GEYSER -> NO_GEYSER;
            case PlacementResult.NOT_VISIBLE -> NOT_VISIBLE;
            case PlacementResult.UNEXPLORED -> UNEXPLORED;
            default -> PlacementVerdict.NOT_BUILDABLE;
        };
    }

    /**
     * Returns the first tile of a footprint along one axis: the tile that holds the site's center less half the placement box.
     *
     * @param center        the coordinate of the site's center
     * @param placementSize the placement width or height of the building in pixels
     * @return the tile coordinate of the footprint's left or top edge
     */
    static int toFootprintTile(int center, int placementSize) {
        return Math.floorDiv(center - placementSize / FOOTPRINT_CENTER_DIVISOR, TerrainTileset.TILE_SIZE);
    }

    /**
     * Returns the center of a footprint along one axis, as the build command places a building on it.
     *
     * @param tile          the tile of the footprint's left or top edge
     * @param placementSize the placement width or height of the building in pixels
     * @return the pixel coordinate of the footprint center
     */
    public static int toFootprintCenter(int tile, int placementSize) {
        return tile * TerrainTileset.TILE_SIZE + placementSize / FOOTPRINT_CENTER_DIVISOR;
    }

    /**
     * Returns the offset of the center of an add-on's builder footprint from the center of the add-on's footprint along one axis, as the native
     * add-on check places the builder's footprint ({@link UnitPlacement#toAddonParentTile}); the offset is the same at every add-on tile.
     *
     * @param parentSize  the placement width or height of the builder's type in pixels
     * @param addonSize   the placement width or height of the add-on in pixels
     * @param addonOffset the add-on's {@code units.dat} horizontal or vertical offset in pixels
     * @return the offset in pixels
     */
    private static int toParentOffset(int parentSize, int addonSize, int addonOffset) {
        return toFootprintCenter(UnitPlacement.toAddonParentTile(0, addonOffset), parentSize) - toFootprintCenter(0, addonSize);
    }


    private final @NotNull Game game;
    private final PlacementResult.@Nullable Memory memory;

    private @Nullable PlacementResult result;
    private @Nullable Unit resultBuilder;
    private int resultUnitType;
    private int resultTileX;
    private int resultTileY;
    private int resultViewer;
    private int resultFrame;

    /**
     * Creates a {@link ScrPlacementRules} instance.
     *
     * @param game   the game whose native placement test decides the placements
     * @param memory the remembered images that a check for a viewer judges fogged tiles by, or {@code null} for none
     */
    public ScrPlacementRules(@NotNull Game game, PlacementResult.@Nullable Memory memory) {
        this.game   = game;
        this.memory = memory;

        this.result         = null;
        this.resultBuilder  = null;
        this.resultUnitType = 0;
        this.resultTileX    = 0;
        this.resultTileY    = 0;
        this.resultViewer   = 0;
        this.resultFrame    = 0;
    }

    /**
     * Returns the width of a building's footprint.
     *
     * @param type the building type
     * @return the width in world units
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The width of the type's {@code units.dat} placement box.
     */
    @Override
    public int getFootprintWidth(@NotNull UnitType type) {
        return this.getUnitTypes().getPlacementWidth(this.toUnitType(type));
    }

    /**
     * Returns the height of a building's footprint.
     *
     * @param type the building type
     * @return the height in world units
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The height of the type's {@code units.dat} placement box.
     */
    @Override
    public int getFootprintHeight(@NotNull UnitType type) {
        return this.getUnitTypes().getPlacementHeight(this.toUnitType(type));
    }

    /**
     * Returns the distance between two neighbouring sites of a building type that a site search tries.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     * @implSpec One tile: sites line up on the tile grid.
     */
    @Override
    public int getSiteStep(@NotNull UnitType type) {
        return TerrainTileset.TILE_SIZE;
    }

    /**
     * Checks whether a unit keeps a building from being placed over it.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     * @throws NullPointerException if the world was built without game data
     * @implSpec The units the native unit pass counts: a shown unit of the game's unit pool that does not fly and is no Dark Swarm or Disruption
     *         Web; a grounded building blocks through the occupied tiles under it.
     */
    @Override
    public boolean isPlacementBlocker(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        UnitPool pool = this.game.getUnitSystem().getUnitPool();

        if (pool == null || !pool.isAllocated(unit.getIndex())) {
            return false;
        }

        Unit candidate = pool.getUnit(unit.getIndex());

        if (candidate != unit || (candidate.getStatus() & UnitStatusFlags.FLYING) != 0) {
            return false;
        }

        int baseType = this.getUnitTypes().getBaseType(candidate.getUnitId());
        Sprite sprite = candidate.getSpriteOrNull();

        return baseType != ScrUnitIds.SPELL_DARK_SWARM && baseType != ScrUnitIds.SPELL_DISRUPTION_WEB &&
               (sprite == null || (sprite.getFlags() & Sprite.FLAG_HIDDEN) == 0);
    }

    /**
     * Returns the grid whose cells a building's footprint covers and on which sites line up, such as the terrain's tile grid. A client snaps
     * its placement footprint to the grid and checks each covered cell ({@link #checkCell}).
     *
     * @return the grid
     * @implSpec The tile grid of the engine game's terrain, else, for a game without an engine map model, the tile grid of its SC:R terrain
     *         ({@link ScrTerrainGrid#getTileGrid()}).
     */
    @Override
    public @NotNull GridTopology findSiteGrid() {
        GameTerrain terrain = this.game.getEngineGame().findTerrain();

        return terrain != null ? terrain.getTileGrid() : this.game.getTerrain().getTileGrid();
    }

    /**
     * Finds the second footprint that comes with a building's site ({@link AttachedFootprint}), which may depend on the builder.
     * <p>
     * The default returns {@code null}: no site has an attached footprint.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @return the attached footprint, or {@code null} if the site has none
     * @throws IllegalArgumentException if the type is not a unit type of the game or the builder is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The footprint of the builder's type for an add-on that a builder places: its first tile lies the add-on's {@code units.dat}
     *         offset in whole tiles left of and above the add-on's first tile, as the native add-on check places it. A site without builder, a
     *         building that is no add-on and a builder whose type the game content lacks have none.
     */
    @Override
    public @Nullable AttachedFootprint findAttachedFootprint(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type) {
        int addonType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();

        if (builder == null || (units.getFlags(addonType) & UnitTypeFlags.ADDON) == 0) {
            return null;
        }

        int parentType = Unit.of(builder).getUnitId();
        UnitType parent = UnitTypeIdUtils.findUnitType(this.game.getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND), parentType);

        if (parent == null) {
            return null;
        }

        int offsetX = toParentOffset(units.getPlacementWidth(parentType), units.getPlacementWidth(addonType),
                                     units.getAddonHorizontalOffset(addonType));
        int offsetY = toParentOffset(units.getPlacementHeight(parentType), units.getPlacementHeight(addonType),
                                     units.getAddonVerticalOffset(addonType));

        return new AttachedFootprint(parent, offsetX, offsetY);
    }

    /**
     * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on it
     * that the viewer sees, the builder only when it stays where it stands.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for the build command's view of the builder's owner (every unit without builder)
     * @return the verdict of the site
     * @throws IllegalArgumentException if the type is not a unit type of the game or the builder is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The overall code of the native placement test, with the builder, of the footprint whose first tile holds the site's center less
     *         half the placement box; for an add-on with a builder, the overall code of the native add-on check.
     */
    @Override
    public @NotNull PlacementVerdict checkSite(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type, int x, int y,
                                               @Nullable Player viewer) {
        return toVerdict(this.evaluate(builder, type, x, y, viewer).getCode());
    }

    /**
     * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain and the
     * units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands. The site takes the
     * building when it takes the footprint and every covered cell is placeable.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param column  the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row     the row of the cell on the site grid
     * @param viewer  the player whose view counts, or {@code null} for the build command's view of the builder's owner (every unit without builder)
     * @return the verdict of the cell
     * @throws IllegalArgumentException if the type is not a unit type of the game or the builder is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The tile's code of the native placement test of the footprint with the builder, as the placement preview colours the tile; the
     *         cells of an add-on's attached footprint take the tile codes of the builder's footprint of the add-on check.
     */
    @Override
    public @NotNull PlacementVerdict checkCell(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type, int x, int y,
                                               int column, int row,
                                               @Nullable Player viewer) {
        PlacementResult evaluated = this.evaluate(builder, type, x, y, viewer);
        int footprintColumn = column - evaluated.getTileX();
        int footprintRow = row - evaluated.getTileY();

        if (footprintColumn < 0 || footprintRow < 0 || footprintColumn >= evaluated.getTileWidth() || footprintRow >= evaluated.getTileHeight()) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        return toVerdict(evaluated.getTileCode(footprintColumn, footprintRow));
    }

    /**
     * Returns the native placement test of a footprint with a builder as a viewer knows the site: the result that the site and cell checks for the
     * viewer read ({@link #checkSite}, {@link #checkCell}), with the native code of the footprint and of each tile and, for an add-on that a
     * builder places, the builder's footprint ({@link PlacementResult#getParent()}). The kept result of the same footprint, builder, viewer and
     * game frame is returned without a new test, and so is the builder's footprint of a kept add-on check.
     *
     * @param builder  the unit that places the building, or {@code null} for a site without builder
     * @param unitType the building's {@code units.dat} type
     * @param tileX    the tile column of the footprint's left edge
     * @param tileY    the tile row of the footprint's top edge
     * @param viewer   the player whose view counts
     * @return the result of the native placement test
     * @throws NullPointerException if the world was built without game data
     */
    public @NotNull PlacementResult evaluateSite(@Nullable Unit builder, int unitType, int tileX, int tileY, int viewer) {
        int frame = this.game.getCurrentFrame();
        PlacementResult kept = this.result;

        if (kept != null && builder == this.resultBuilder && viewer == this.resultViewer && frame == this.resultFrame) {
            if (unitType == this.resultUnitType && tileX == this.resultTileX && tileY == this.resultTileY) {
                return kept;
            }

            PlacementResult parent = kept.getParent();

            if (parent != null && builder != null && unitType == builder.getUnitId() && tileX == parent.getTileX() && tileY == parent.getTileY()) {
                return parent;
            }
        }

        PlacementResult evaluated = this.evaluateFootprint(builder, viewer, unitType, tileX, tileY, true, this.memory);

        this.result         = evaluated;
        this.resultBuilder  = builder;
        this.resultUnitType = unitType;
        this.resultTileX    = tileX;
        this.resultTileY    = tileY;
        this.resultViewer   = viewer;
        this.resultFrame    = frame;

        return evaluated;
    }


    /**
     * Runs the native placement test of the footprint around a site's center with the builder: as the placement preview runs it for a viewer
     * ({@link #evaluateSite}), as the build command runs it for the builder's owner without viewer and as the game runs it for the neutral player
     * without viewer and builder.
     */
    private @NotNull PlacementResult evaluate(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type, int x, int y,
                                              @Nullable Player viewer) {
        Unit placing = builder != null ? Unit.of(builder) : null;
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int tileX = toFootprintTile(x, units.getPlacementWidth(unitType));
        int tileY = toFootprintTile(y, units.getPlacementHeight(unitType));

        if (viewer == null) {
            int owner = placing != null ? placing.getOwnerIndex() : PlayerTable.NEUTRAL_PLAYER_ID;

            return this.evaluateFootprint(placing, owner, unitType, tileX, tileY, false, null);
        }

        return this.evaluateSite(placing, unitType, tileX, tileY, viewer.getIndex());
    }

    /**
     * Runs the native placement test of a footprint: the add-on check for an add-on with a builder, else the building check; the undetected units
     * and the units on fogged tiles take no part, as in the placement preview and the build command.
     */
    private @NotNull PlacementResult evaluateFootprint(@Nullable Unit builder, int owner, int unitType, int tileX, int tileY,
                                                       boolean rememberedState, PlacementResult.@Nullable Memory remembered) {
        UnitPlacement placement = this.game.getUnitPlacement();

        if (builder != null && (this.getUnitTypes().getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            return placement.evaluateAddon(builder, owner, unitType, tileX, tileY, rememberedState, false, false, remembered);
        }

        return placement.evaluateBuilding(builder, owner, unitType, tileX, tileY, rememberedState, false, false, remembered);
    }

    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdUtils.toUnitTypeId(this.game.getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.game.requireGameData().getUnitTypes();
    }
}
