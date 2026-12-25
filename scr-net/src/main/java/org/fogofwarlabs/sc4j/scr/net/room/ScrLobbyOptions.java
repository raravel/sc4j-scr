package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameOption;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.scr.content.ScrRaces;
import org.jetbrains.annotations.NotNull;

import java.util.HexFormat;
import java.util.List;

/**
 * Holds the setup inputs of an SC:R game room that are not slots, carried in the engine room's game options ({@link GameOptions}): the game
 * options of the game type ({@link RoomGameOptions}), the game speed, the game name and the game flags. The game name selects the speed
 * override and is the same on every machine. The races are the factions of the room's slots ({@link ScrRoomTable}).
 */
public final class ScrLobbyOptions {
    /**
     * The game speed of a room that names none: Fastest.
     */
    public static final int DEFAULT_SPEED = 6;

    /**
     * The game options of the game type: the {@value RoomGameOptions#SIZE} bytes of {@link RoomGameOptions#encode()} in hex.
     */
    public static final @NotNull GameOption<String> GAME_OPTIONS = GameOption.of("scr.gameOptions", String.class,
                                                                                 HexFormat.of().formatHex(RoomGameOptions.MELEE.encode()));
    /**
     * The game speed, {@code 0..6}.
     */
    public static final @NotNull GameOption<Integer> SPEED = GameOption.of("scr.speed", Integer.class, DEFAULT_SPEED);
    /**
     * The game name.
     */
    public static final @NotNull GameOption<String> GAME_NAME = GameOption.of("scr.gameName", String.class, "");
    /**
     * The game flags ({@link ScrRoomClient#ORIGINAL_LIMITS_FLAG}).
     */
    public static final @NotNull GameOption<Integer> GAME_FLAGS = GameOption.of("scr.gameFlags", Integer.class, 0);

    /**
     * The options of a room's setup, in the order every machine's setup codec writes them.
     */
    public static final @NotNull List<@NotNull GameOption<?>> OPTIONS = List.of(GAME_OPTIONS, SPEED, GAME_NAME, GAME_FLAGS);
    /**
     * The factions a room's slot may name: the races in native race order.
     */
    public static final @NotNull List<@NotNull Faction> FACTIONS = ScrRaces.getTypes();

    /**
     * Creates a {@link GameSetupCodec} instance of the SC:R rooms: the races as factions and the room's options.
     *
     * @return the created {@link GameSetupCodec} instance
     */
    public static @NotNull GameSetupCodec createSetupCodec() {
        return new GameSetupCodec(FACTIONS, OPTIONS);
    }

    /**
     * Creates a {@link ScrLobbyOptions} instance from a room's game options.
     *
     * @param options the room's game options
     * @return the created {@link ScrLobbyOptions} instance
     * @throws IllegalArgumentException if the game options of the game type are not {@value RoomGameOptions#SIZE} bytes in hex
     */
    public static @NotNull ScrLobbyOptions read(@NotNull GameOptions options) {
        RoomGameOptions gameOptions = RoomGameOptions.parse(HexFormat.of().parseHex(options.get(GAME_OPTIONS)));

        return new ScrLobbyOptions(gameOptions, options.get(SPEED), options.get(GAME_NAME), options.get(GAME_FLAGS));
    }


    private final @NotNull RoomGameOptions gameOptions;
    private final int speed;

    private final @NotNull String gameName;
    private final int gameFlags;

    /**
     * Creates a {@link ScrLobbyOptions} instance.
     *
     * @param gameOptions the game options of the game type
     * @param speed       the game speed, {@code 0..6}
     * @param gameName    the game name
     * @param gameFlags   the game flags
     */
    public ScrLobbyOptions(@NotNull RoomGameOptions gameOptions, int speed, @NotNull String gameName, int gameFlags) {
        this.gameOptions = gameOptions;
        this.speed       = speed;

        this.gameName  = gameName;
        this.gameFlags = gameFlags;
    }

    /**
     * @return the game options of the game type
     */
    public @NotNull RoomGameOptions getGameOptions() {
        return this.gameOptions;
    }

    /**
     * @return the game speed, {@code 0..6}
     */
    public int getSpeed() {
        return this.speed;
    }

    /**
     * @return the game name
     */
    public @NotNull String getGameName() {
        return this.gameName;
    }

    /**
     * @return the game flags
     */
    public int getGameFlags() {
        return this.gameFlags;
    }


    /**
     * Creates the room's game options of these inputs.
     *
     * @return the created {@link GameOptions} instance
     */
    public @NotNull GameOptions createOptions() {
        return new GameOptions.Builder().set(GAME_OPTIONS, HexFormat.of().formatHex(this.gameOptions.encode()))
                                        .set(SPEED, this.speed)
                                        .set(GAME_NAME, this.gameName)
                                        .set(GAME_FLAGS, this.gameFlags)
                                        .build();
    }
}
