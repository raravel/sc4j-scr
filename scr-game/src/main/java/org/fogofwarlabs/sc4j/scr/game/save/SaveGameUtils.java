package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitPsi;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.pool.*;
import org.fogofwarlabs.sc4j.scr.game.save.section.GameInformationSection;
import org.fogofwarlabs.sc4j.scr.game.save.section.GameStructureSection;
import org.fogofwarlabs.sc4j.scr.game.save.section.TrailerSection;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.sprite.SelectionImages;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Writes a running game to a saved file and restores its state into a started game.
 * <p>
 * The game starts from the saved header and scenario before the saved parts replace its state.
 */
public final class SaveGameUtils {
    /**
     * Writes the state of a running game with the save ID {@code 0}, for a save outside a Save Game command.
     *
     * @param context     the running game
     * @param description the banner
     * @return the saved game
     * @throws IllegalStateException if the game cannot be saved or has no game header, or its layout's parts cannot be created or written
     * @throws UncheckedIOException  if the written file cannot be parsed back
     */
    public static @NotNull SaveGameFile write(@NotNull SaveGameContext context, @NotNull SaveGameDescription description) {
        return write(context, description, 0);
    }

    /**
     * Writes the state of a running game in file order: the banner, the format mark of the game's layout, the game information, the trailer
     * offset, the player records, the game structure, the record slot, the pool parts ({@link #createPoolParts()}), the remaining game parts of
     * the layout ({@link SaveLayout#createWorldParts()}) and the trailer. The layout is the one a simulation extension creates for the game
     * ({@link ScrSimulationExtensionUtils#createSaveLayout}), otherwise the native layout.
     * <p>
     * Writing changes the running game: the completed Pylons leave the provider list and lose their psi field sprites
     * before the pool parts ({@link UnitPsi#releaseProviders}) and are added again, with new sprites and their idle order,
     * after them ({@link UnitPsi#restoreProviders}). Every sprite loses its selection images and their flags before the
     * pool parts ({@link SelectionImages#detachBeforeSave}); after them the local selection and the teammates' selections mark
     * their units again ({@link SelectionImages#restoreAfterSave}), while flashing circles stay off.
     * <p>
     * The parts the layout adds to the trailer ({@link SaveLayout#createModParts}) are created right after the layout, before anything is written
     * or changed, and are written after the trailer's own parts. The native layout adds none, and a layout of the native format mark may add none.
     * When the layout cannot create its parts, the file is written without them and the save then fails, so the game changes as on every save,
     * the same on every machine that saves at one Save Game command.
     * <p>
     * A game whose simulation plugins do not allow a save ({@link Game#isSaveAllowed()}) is refused before anything is written or changed.
     *
     * @param context     the running game
     * @param description the banner
     * @param saveGameId  the Save Game command's time DWORD, the save ID of the game information
     * @return the saved game
     * @throws IllegalStateException if the game cannot be saved or has no game header, or its layout's parts cannot be created or written
     * @throws UncheckedIOException  if the written file cannot be parsed back
     */
    public static @NotNull SaveGameFile write(@NotNull SaveGameContext context, @NotNull SaveGameDescription description, int saveGameId) {
        Game game = context.getGame();

        if (!game.isSaveAllowed()) {
            throw Exceptions.newIllegalStateException("The game cannot be saved: a simulation plugin does not allow it.");
        }

        byte[] header = require(game.getGameContext().getGameHeaderSection(), "game header");
        SaveLayout layout = ScrSimulationExtensionUtils.createSaveLayout(game);
        Map<String, byte[]> modParts = Map.of();
        RuntimeException refusal = null;

        try {
            modParts = layout.createModParts(context);
        } catch (RuntimeException exception) {
            refusal = exception;
        }

        if (!modParts.isEmpty() && layout.getFormatMark() == SaveGameFile.FORMAT_MARK) {
            throw Exceptions.newIllegalStateException("A layout of the native format mark adds the parts {0}.", modParts.keySet());
        }

        for (String tag : modParts.keySet()) {
            if (!TrailerSection.isModPartTag(tag)) {
                throw Exceptions.newIllegalStateException("A layout adds a part under the tag \"{0}\", which cannot tag a part of a layout.", tag);
            }
        }

        SaveFileWriter output = new SaveFileWriter();

        output.writeBytes(description.toBannerBytes());
        output.writeBytes(new byte[]{(byte) SaveGameDescription.END_OF_BANNER});
        output.writeDword(layout.getFormatMark());
        output.writeSection(GameInformationSection.write(game,
                                                         saveGameId,
                                                         countPlayers(header, PlayerTypes.HUMAN),
                                                         countPlayers(header, PlayerTypes.COMPUTER)));

        int trailerOffset = output.getPosition();

        output.writeDword(0);
        output.writeSection(Arrays.copyOfRange(header,
                                               ReplayHeaderBuilder.PLAYERS_OFFSET,
                                               ReplayHeaderBuilder.PLAYERS_OFFSET + SaveGameFile.PLAYERS_SIZE));
        new GameStructureSection().write(context, output);

        LiveGame liveGame = context.getLiveGame();

        output.writeDword(liveGame == null ? 0 : liveGame.getLocalSlot());

        game.getPsi().releaseProviders();
        game.getSelectionImages().detachBeforeSave();

        for (SaveSection part : createPoolParts()) {
            part.write(context, output);
        }

        game.getSelectionImages().restoreAfterSave();
        game.getPsi().restoreProviders(context.getRuntime().getInstructionLimit());

        for (SaveSection part : layout.createWorldParts()) {
            part.write(context, output);
        }

        output.patchDword(trailerOffset, output.getPosition());
        new TrailerSection().write(context, output, modParts);

        if (refusal != null) {
            throw refusal;
        }

        try {
            return SaveGameFile.parse(output.toByteArray());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Replaces the state of a game started from the saved game ({@link SaveGameSession}) with the saved parts: the game structure and the random
     * state the pre-load took, the local relation table rebuilt from the restored relations ({@link SelectionImages#updateLocalRelations}, while
     * the selections are still empty), the leading parts the file's layout added ({@link SaveLayout#readLeadingModParts}), the pool parts and the
     * game parts of the file's layout ({@link SaveGameFile#getLayout()}) in file order, the trailer, then the trailing parts the layout added
     * ({@link SaveLayout#readTrailingModParts}); the completed Pylons then join the provider list ({@link UnitPsi#restoreProviders}). A game
     * whose simulation plugins do not allow a save ({@link Game#isSaveAllowed()}) is not loaded; a plugin's state reaches a saved game only
     * through the parts of a layout.
     *
     * @param file    the saved game
     * @param context the started game
     * @throws UncheckedIOException  if a part is malformed or does not fit the started game
     * @throws IllegalStateException if a simulation plugin of the started game does not allow a save
     */
    public static void read(@NotNull SaveGameFile file, @NotNull SaveGameContext context) {
        Game game = context.getGame();

        if (!game.isSaveAllowed()) {
            throw Exceptions.newIllegalStateException("The saved game cannot be loaded: a simulation plugin does not allow a save.");
        }

        SaveLayout layout = file.getLayout();
        SaveFileReader input = file.openBody();

        GameStructureSection.restore(context, file.getGameStructure());
        game.getRandom().setState(file.getRandomState());
        game.getSelectionImages().updateLocalRelations();
        layout.readLeadingModParts(context, file);

        for (SaveSection part : createPoolParts()) {
            part.read(context, input);
        }

        for (SaveSection part : layout.createWorldParts()) {
            part.read(context, input);
        }

        if (input.getRemaining() != 0) {
            throw SaveFileReader.createFailure("The saved game has {0} bytes before its trailer that no part reads.", input.getRemaining());
        }

        new TrailerSection().read(context, file.openTrailer());
        layout.readTrailingModParts(context, file);

        // The saved Pylons hold no provider links and rejoin the provider list after the trailer.
        game.getPsi().restoreProviders(context.getRuntime().getInstructionLimit());
    }

    /**
     * Returns the smaller of the current pool capacity and its configured saved-array limit.
     * <p>
     * An EUD map can extend a runtime pool beyond the slots represented in the saved array.
     *
     * @param game     the game
     * @param limit    the index of the pool's limit
     * @param capacity the pool's current capacity
     * @return the number of slots the saved game holds
     * @throws IllegalStateException if the game has no pool limits
     */
    public static int getNativeCapacity(@NotNull Game game, int limit, int capacity) {
        return Math.min(capacity, require(game.getGameContext().getLimits(), "pool limits")[limit]);
    }

    /**
     * Requires a game object that a started game always has.
     *
     * @param value the object
     * @param name  the object name for the failure message
     * @param <T>   the object type
     * @return the object
     * @throws IllegalStateException if the object is absent
     */
    public static <T> @NotNull T require(@Nullable T value, @NotNull String name) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The saved game has no {0}.", name);
        }

        return value;
    }

    /**
     * Creates the pool parts after the record slot, in file order: images, sprites, thingies, the flingy record, units,
     * bullets and orders.
     *
     * @return the created pool parts
     */
    private static @NotNull List<SaveSection> createPoolParts() {
        ImagePoolSection images = new ImagePoolSection();

        return List.of(images,
                       new SpritePoolSection(images),
                       new ThingyPoolSection(),
                       new FlingyPoolSection(),
                       new UnitPoolSection(),
                       new BulletPoolSection(),
                       new OrderPoolSection());
    }

    /**
     * Counts the player records {@code 0}..{@code 7} of a player type in a replay header.
     *
     * @param header the replay header
     * @param type   the player type
     * @return the number of records of the type
     */
    private static int countPlayers(byte @NotNull [] header, int type) {
        int count = 0;

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            int record = ReplayHeaderBuilder.PLAYERS_OFFSET + player * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

            if (header[record + ReplayHeaderBuilder.PLAYER_TYPE_OFFSET] == type) {
                count++;
            }
        }

        return count;
    }


    private SaveGameUtils() {
    }
}
