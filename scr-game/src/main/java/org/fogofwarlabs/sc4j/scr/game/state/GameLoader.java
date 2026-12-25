package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkSection;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkThingy;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.game.map.MapSettingsLoaderUtils;
import org.fogofwarlabs.sc4j.scr.game.map.MapSpriteEffectLoader;
import org.fogofwarlabs.sc4j.scr.game.map.MapUnitLoader;
import org.fogofwarlabs.sc4j.scr.game.map.StartingUnitLoader;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.StartLocation;
import org.fogofwarlabs.sc4j.scr.game.terrain.Foliage;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Creates the map objects of a game from its settings and the CHK sections in file order, and lists the records of a map as an
 * initialization ledger.
 * <p>
 * It reads no replay format; replay decoding happens before it.
 */
public final class GameLoader {
    /**
     * The Start Location unit type ({@link ScrUnitIds#SPECIAL_START_LOCATION}).
     */
    public static final int START_LOCATION_UNIT_ID = 214;

    /**
     * Names how map creation routes one CHK record; it does not tell whether the construction succeeds.
     */
    public enum InitializationRoute {
        /**
         * A {@code THG2} record constructed as a sprite.
         */
        THG2_SPRITE_CONSTRUCTOR,
        /**
         * A {@code THG2} record constructed as a unit.
         */
        THG2_UNIT_WRAPPER,
        /**
         * A {@code THG2} record skipped by the creation filter.
         */
        THG2_FILTERED,
        /**
         * A {@code UNIT} record.
         */
        UNIT_RECORD
    }

    /**
     * Holds one CHK record of the map creation input, in creation order, and its route.
     * <p>
     * It holds no construction results, pool slots, generations or random states, and it does not route a {@code UNIT} record to a
     * constructor.
     */
    public static final class InitializationRequest {
        private final @NotNull InitializationRoute route;

        private final int sectionHeaderOffset;
        private final int recordOffset;

        private final int typeId;
        private final int owner;
        private final int horizontal;
        private final int vertical;
        private final int flags;

        private InitializationRequest(@NotNull InitializationRoute route,
                                      int sectionHeaderOffset, int recordOffset,
                                      int typeId, int owner,
                                      int horizontal, int vertical,
                                      int flags) {
            this.route = route;

            this.sectionHeaderOffset = sectionHeaderOffset;
            this.recordOffset        = recordOffset;

            this.typeId     = typeId;
            this.owner      = owner;
            this.horizontal = horizontal;
            this.vertical   = vertical;
            this.flags      = flags;
        }

        /**
         * @return the route of the record
         */
        public @NotNull InitializationRoute getRoute() {
            return this.route;
        }

        /**
         * @return the offset of the section header in the supplied CHK data
         */
        public int getSectionHeaderOffset() {
            return this.sectionHeaderOffset;
        }

        /**
         * @return the offset of the record in the supplied CHK data
         */
        public int getRecordOffset() {
            return this.recordOffset;
        }

        /**
         * @return the source type WORD
         */
        public int getTypeId() {
            return this.typeId;
        }

        /**
         * @return the owner the {@code THG2} routing passes, or the unmodified {@code UNIT} owner byte
         */
        public int getOwner() {
            return this.owner;
        }

        /**
         * @return the unsigned source horizontal position WORD
         */
        public int getHorizontal() {
            return this.horizontal;
        }

        /**
         * @return the unsigned source vertical position WORD
         */
        public int getVertical() {
            return this.vertical;
        }

        /**
         * @return the unmodified {@code THG2} flags WORD or {@code UNIT} state flags WORD
         */
        public int getFlags() {
            return this.flags;
        }
    }

    /**
     * Creates the initialization ledger of a map: the {@code THG2} records, then the {@code UNIT} records.
     * <p>
     * Repeated sections of one name keep their file order. Creating the ledger runs no constructor, adds no unit, assigns no pool slot,
     * draws no random value and lists no starting unit.
     *
     * @param settings the game settings, which tell whether the game uses map settings
     * @param mapFile  the CHK file of the map
     * @return the unmodifiable records in creation order, with their routes and source offsets
     * @throws IllegalStateException if a record payload cannot be read with its original record size
     */
    public static @NotNull List<InitializationRequest> createInitializationLedger(@NotNull GameSettings settings, @NotNull ChkFile mapFile) {
        List<InitializationRequest> requests = new ArrayList<>();
        List<ChkThingy> thingies = mapFile.getThingies();
        int thingyIndex = 0;
        boolean useMapSettings = settings.usesMapSettings();

        for (ChkSection section : mapFile.getSections(ChkFile.THINGY_SECTION)) {
            for (int recordOffset = 0; recordOffset < section.getDeclaredSize(); recordOffset += ChkThingy.ENTRY_SIZE) {
                ChkThingy thingy = thingies.get(thingyIndex++);
                InitializationRoute route = thingy.isSprite()
                                            ? InitializationRoute.THG2_SPRITE_CONSTRUCTOR
                                            : thingy.requestsUnitCreation(useMapSettings)
                                              ? InitializationRoute.THG2_UNIT_WRAPPER
                                              : InitializationRoute.THG2_FILTERED;

                requests.add(new InitializationRequest(route,
                                                       section.getHeaderOffset(), thingy.getSourceOffset(),
                                                       thingy.getTypeId(), thingy.getCreationOwner(),
                                                       thingy.getHorizontal(), thingy.getVertical(),
                                                       thingy.getFlags()));
            }
        }

        List<ChkUnit> units = mapFile.getUnits();
        int unitIndex = 0;

        for (ChkSection section : mapFile.getSections(ChkFile.UNIT_SECTION)) {
            for (int recordOffset = 0; recordOffset < section.getDeclaredSize(); recordOffset += ChkUnit.ENTRY_SIZE) {
                ChkUnit unit = units.get(unitIndex++);

                requests.add(new InitializationRequest(InitializationRoute.UNIT_RECORD,
                                                       section.getHeaderOffset(), section.getPayloadOffset() + recordOffset,
                                                       unit.getUnitId(), unit.getOwner(),
                                                       unit.getX(), unit.getY(),
                                                       unit.getStateFlags()));
            }
        }

        return List.copyOf(requests);
    }

    /**
     * Creates the map objects after the caller establishes the pools, the random generator and the creation contexts.
     * <p>
     * Every {@code THG2} section runs before every {@code UNIT} section; a Use Map Settings game applies the {@code MASK} sections and the
     * player settings between them. Each {@code UNIT} section replaces the start positions. Then the start locations are set, the foliage is
     * populated and the starting units are created. The game is not ready until the startup, registry and frame steps that follow are done.
     *
     * @param context                the unit creation context
     * @param game                   the game, with its world not initialized and its random generator enabled
     * @param settings               the game settings
     * @param foliageSeed            the setup seed, independent of the current random generator state
     * @param mapFile                the ordered map sections
     * @param expansionEnabled       whether the game is played as Brood War
     * @param restrictPreplacedUnits the preplaced-unit filter
     * @param teamStart              the starting-unit input of a team game, or {@code null}
     * @param cameraPosition         the retained camera tile WORD pair
     * @param viewportWidth          the viewport width in pixels
     * @param viewportHeight         the viewport height in pixels
     * @param instructionLimit       the instruction limit of the iscript runs
     * @throws IllegalStateException if the world is initialized, the random generator is disabled, a startup sprite effect exists or the enabled foliage is missing
     */
    public static void initializeMapObjects(@NotNull UnitCreationContext context, @NotNull Game game,
                                            @NotNull GameSettings settings,
                                            int foliageSeed,
                                            @NotNull ChkFile mapFile,
                                            boolean expansionEnabled,
                                            boolean restrictPreplacedUnits,
                                            StartingUnitLoader.@Nullable TeamStart teamStart,
                                            int @NotNull [] cameraPosition,
                                            int viewportWidth, int viewportHeight,
                                            int instructionLimit) {
        if (game.hasInitializedWorldState() || game.getRandom().getEnabled() == 0 || game.getSpriteSystem().getStartupSpriteEffect() != null) {
            throw Exceptions.newIllegalStateException("Native map creation requires a fresh initialized construction scope.");
        }

        // The game start stores the setup seed as the game seed before it seeds the random generator; the foliage
        // placement reads it later.
        game.getGameContext().setGameSeed(foliageSeed);
        game.getUnitSystem().setUnitCreationContext(context);

        // Every tile starts unseen and unexplored by every player, in every game mode.
        for (int tileIndex = 0, tileCount = game.getMap().getTileFlagCount(); tileIndex < tileCount; tileIndex++) {
            game.getMap().applyMask(tileIndex, MapTileFlags.NOT_VISIBLE);
        }

        game.getIscriptExecutor().initializeSpriteEffects(instructionLimit);

        List<ChkThingy> thingies = mapFile.getThingies();
        List<MapSpriteEffectLoader.Creation> thingyCreations = new ArrayList<>();
        int firstRecord = 0;

        for (ChkSection section : mapFile.getSections(ChkFile.THINGY_SECTION)) {
            int followingRecord = firstRecord + section.getDeclaredSize() / ChkThingy.ENTRY_SIZE;

            thingyCreations.addAll(MapSpriteEffectLoader.load(context, game,
                                                              section,
                                                              thingies.subList(firstRecord, followingRecord),
                                                              settings,
                                                              expansionEnabled,
                                                              instructionLimit));

            firstRecord = followingRecord;
        }

        game.setMapSpriteEffectCreations(thingyCreations);

        if (settings.usesMapSettings()) {
            // Apply MASK and player settings between THG2 and UNIT; bytes past the map have no represented tile.
            for (ChkSection section : mapFile.getSections(ChkFile.MASK_SECTION)) {
                byte[] mask = section.getPayload();
                int count = Math.min(Math.min(mask.length, GameMap.MAXIMUM_TILE_COUNT), game.getMap().getTileFlagCount());

                for (int tileIndex = 0; tileIndex < count; tileIndex++) {
                    game.getMap().applyMask(tileIndex, mask[tileIndex]);
                }
            }

            MapSettingsLoaderUtils.applyPlayerSettings(game, mapFile);
        }

        int[] startPositions = new int[MapUnitLoader.START_POSITIONS_SIZE];
        List<ChkUnit> units = mapFile.getUnits();
        List<MapUnitLoader.Creation> unitCreations = new ArrayList<>();

        firstRecord = 0;

        for (ChkSection section : mapFile.getSections(ChkFile.UNIT_SECTION)) {
            int followingRecord = firstRecord + section.getDeclaredSize() / ChkUnit.ENTRY_SIZE;

            unitCreations.addAll(MapUnitLoader.load(context, game,
                                                    section,
                                                    units.subList(firstRecord, followingRecord),
                                                    settings,
                                                    startPositions,
                                                    cameraPosition,
                                                    viewportWidth, viewportHeight,
                                                    true,
                                                    restrictPreplacedUnits,
                                                    expansionEnabled,
                                                    instructionLimit));

            firstRecord = followingRecord;
        }

        game.setMapUnitCreations(unitCreations);
        game.getPlayerTable().getStartLocations().clear();

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerIndex++) {
            int positionIndex = playerIndex * MapUnitLoader.POSITION_COMPONENT_COUNT;

            game.getPlayerTable().getStartLocations().add(new StartLocation(playerIndex,
                                                                            startPositions[positionIndex], startPositions[positionIndex + 1]));
        }

        if (context.isFoliageEnabled()) {
            Foliage foliage = game.getFoliage();

            if (foliage == null) {
                throw Exceptions.newIllegalStateException("The world creation sets the foliage resource before the map objects.");
            }

            foliage.populate(game.getMap(), foliageSeed);
        }

        game.setStartingUnitCreations(StartingUnitLoader.create(context, game, settings, startPositions, teamStart, instructionLimit));
    }

    private GameLoader() {
    }
}
