package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkSection;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkThingy;
import org.fogofwarlabs.sc4j.scr.game.ability.DoodadOrders;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameLoader;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Loads the {@code THG2} records of a map in record order: a record creates a sprite effect, creates a unit or is filtered out.
 */
public final class MapSpriteEffectLoader {
    /**
     * Holds the outcome of one {@code THG2} record: its route, the sprite effect or unit it created and the random state before and after it.
     */
    public static final class Creation {
        private final @NotNull ChkThingy record;
        private final @NotNull GameLoader.InitializationRoute route;

        private final int thingyPoolIndex;
        private final int unitPoolIndex;
        private final int generation;

        private final int randomStateBefore;
        private final int randomStateAfter;
        private final int randomCallsBefore;
        private final int randomCallsAfter;

        private Creation(@NotNull Game game,
                         @NotNull ChkThingy record,
                         @NotNull GameLoader.InitializationRoute route,
                         @Nullable SpriteEffect thingy,
                         @Nullable Unit unit,
                         int randomStateBefore, int randomCallsBefore) {
            this.record = record;
            this.route  = route;

            this.thingyPoolIndex = thingy == null ? -1 : thingy.getPoolIndex();
            this.unitPoolIndex   = unit == null ? 0 : unit.getIndex();
            this.generation      = unit == null ? 0 : game.getUnitSystem().requireUnitPool().getGeneration(this.unitPoolIndex);

            this.randomStateBefore = randomStateBefore;
            this.randomStateAfter  = game.getRandom().getState();
            this.randomCallsBefore = randomCallsBefore;
            this.randomCallsAfter  = game.getRandom().getTotalRandomCounts();
        }

        /**
         * @return the {@code THG2} record, with its position, owner and flags
         */
        public @NotNull ChkThingy getRecord() {
            return this.record;
        }

        /**
         * @return the absolute offset of the record in the CHK data
         */
        public int getSourceOffset() {
            return this.record.getSourceOffset();
        }

        /**
         * @return the route the record took, {@link GameLoader.InitializationRoute#THG2_FILTERED} for a filtered record
         */
        public @NotNull GameLoader.InitializationRoute getRoute() {
            return this.route;
        }

        /**
         * @return the owner BYTE a unit of the record is created for ({@link ChkThingy#getCreationOwner()})
         */
        public int getOwner() {
            return this.record.getCreationOwner();
        }

        /**
         * @return the sprite effect pool slot the record created, or {@code -1} if it created none
         */
        public int getThingyPoolIndex() {
            return this.thingyPoolIndex;
        }

        /**
         * @return the unit pool slot the record created, or {@code 0} if it created none
         */
        public int getUnitPoolIndex() {
            return this.unitPoolIndex;
        }

        /**
         * @return the generation of the created unit's pool slot, or {@code 0} if the record created no unit
         */
        public int getGeneration() {
            return this.generation;
        }

        /**
         * @return the random state before the record
         */
        public int getRandomStateBefore() {
            return this.randomStateBefore;
        }

        /**
         * @return the random state after the record
         */
        public int getRandomStateAfter() {
            return this.randomStateAfter;
        }

        /**
         * @return the game random call count before the record
         */
        public int getRandomCallsBefore() {
            return this.randomCallsBefore;
        }

        /**
         * @return the game random call count after the record
         */
        public int getRandomCallsAfter() {
            return this.randomCallsAfter;
        }
    }

    /**
     * Loads the records of one {@code THG2} section in record order.
     * <p>
     * A failed sprite effect allocation does not stop the section. Exceptions of the unit creation and its post-creation effect pass through.
     *
     * @param creation         the unit creation inputs
     * @param game             the initialized game, with the startup sprite effect created
     * @param section          the {@code THG2} section
     * @param records          the decoded records of this section only
     * @param settings         the game settings
     * @param expansionEnabled whether the expansion is enabled
     * @param instructionLimit the instruction limit of each animation program run
     * @return the outcome of every record, filtered and failed ones included; the list cannot be modified
     * @throws IllegalArgumentException      if the section is not a complete {@code THG2} section or the records are not the complete records of this section
     * @throws UnsupportedOperationException if a sprite record comes before the startup sprite effect exists or a unit owner has no player record
     */
    public static @NotNull List<Creation> load(@NotNull UnitCreationContext creation, @NotNull Game game,
                                               @NotNull ChkSection section,
                                               @NotNull List<ChkThingy> records,
                                               @NotNull GameSettings settings,
                                               boolean expansionEnabled,
                                               int instructionLimit) {
        if (!section.getName().equals(ChkFile.THINGY_SECTION) || !section.hasCompletePayload() ||
            section.getDeclaredSize() % ChkThingy.ENTRY_SIZE != 0 || records.size() != section.getDeclaredSize() / ChkThingy.ENTRY_SIZE) {
            throw Exceptions.newIllegalArgumentException("Native THG2 processing requires the complete original section records.");
        }

        for (int recordIndex = 0; recordIndex < records.size(); recordIndex++) {
            if (records.get(recordIndex).getSourceOffset() != section.getPayloadOffset() + recordIndex * ChkThingy.ENTRY_SIZE) {
                throw Exceptions.newIllegalArgumentException("The THG2 records do not belong to this ordered section occurrence.");
            }
        }

        List<Creation> creations = new ArrayList<>(records.size());

        for (ChkThingy record : records) {
            int randomStateBefore = game.getRandom().getState();
            int randomCallsBefore = game.getRandom().getTotalRandomCounts();
            SpriteEffect thingy = null;
            Unit unit = null;
            GameLoader.InitializationRoute route;

            if (record.isSprite()) {
                if (game.getSpriteSystem().getStartupSpriteEffect() == null) {
                    throw Exceptions.newUnsupportedOperationException(
                            "Native THG2 sprite creation requires the completed startup sprite effect allocation."
                    );
                }

                route  = GameLoader.InitializationRoute.THG2_SPRITE_CONSTRUCTOR;
                thingy = game.getIscriptExecutor().createSpriteEffect(record.getTypeId(),
                                                                      record.getHorizontal(), record.getVertical(),
                                                                      record.getOwner(),
                                                                      instructionLimit);
            } else if (record.requestsUnitCreation(settings.usesMapSettings())) {
                route = GameLoader.InitializationRoute.THG2_UNIT_WRAPPER;

                int owner = record.getCreationOwner();
                Player player = game.getPlayerTable().getPlayer(owner < PlayerTable.PLAYER_SLOTS ? owner : PlayerTable.NEUTRAL_PLAYER_ID);

                if (player == null) {
                    throw Exceptions.newUnsupportedOperationException("Native THG2 unit completion requires its decoded owner record.");
                }

                unit = PreplacedUnitLoaderUtils.create(creation, game,
                                                       record.getTypeId(),
                                                       record.getHorizontal(), record.getVertical(),
                                                       owner, player.getType(),
                                                       expansionEnabled,
                                                       instructionLimit);

                if (unit != null && record.hasPostCreationEffect()) {
                    applyPostCreationEffect(game, unit, instructionLimit);
                }
            } else {
                route = GameLoader.InitializationRoute.THG2_FILTERED;
            }

            creations.add(new Creation(game, record, route, thingy, unit, randomStateBefore, randomCallsBefore));
        }

        return List.copyOf(creations);
    }

    /**
     * Applies the {@code THG2} post-creation effect: disables the created doodad unit ({@link DoodadOrders#disableAtCreation}).
     *
     * @param game             the game
     * @param unit             the created unit
     * @param instructionLimit the instruction limit of each animation program run
     */
    static void applyPostCreationEffect(@NotNull Game game, @NotNull Unit unit, int instructionLimit) {
        game.getDoodadOrders().disableAtCreation(unit, instructionLimit);
    }

    private MapSpriteEffectLoader() {
    }
}
