package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * The multiplayer client the lobby screens drive: the network's game list, hosting and joining a game, the room of the hosted or joined game
 * ({@link ScrGameRoom}), its ready room and the game's network thread. The client's own monitor is the lock its network thread and the
 * game's turn transport hold.
 * <p>
 * The lobby screens call it on their thread. Once {@link #startNetworkThread()} ran, a caller holds the client's monitor.
 */
public interface ScrRoomClient extends AutoCloseable {
    /**
     * The most latency bars of a room slot.
     */
    int MAXIMUM_LATENCY_BARS = 5;
    /**
     * Game flags bit {@code 2}: the original unit limits.
     */
    int ORIGINAL_LIMITS_FLAG = 4;
    /**
     * The turns per second a host chooses from ({@code net_turn_rate}), in the order the create game page lists them.
     */
    @NotNull List<@NotNull Integer> TURN_RATES = List.of(8, 10, 12, 14, 16, 20, 24);
    /**
     * The turns per second of a hosted game while the host chooses none ({@link #setTurnRate}).
     */
    int DEFAULT_TURN_RATE = 24;
    /**
     * The {@link #setTurnRate} value that chooses the dynamic turn rate, which the create game page lists first.
     */
    int DYNAMIC_TURN_RATE = 0;
    /**
     * Game flags bit {@code 5}: the dynamic turn rate.
     */
    int DYNAMIC_TURN_RATE_FLAG = LiveGame.DYNAMIC_TURN_RATE_FLAG;

    /**
     * The state of the joined or created game.
     */
    enum State {
        /**
         * Browsing the game list.
         */
        BROWSING,
        /**
         * Joining a game: waiting for the host's answer.
         */
        JOINING,
        /**
         * In a lobby.
         */
        LOBBY,
        /**
         * The join failed: see {@link #getJoinFailure()}.
         */
        FAILED
    }

    /**
     * The map of a hosted game: the file and the values the game list advertises and the joiners check.
     */
    final class HostedMap {
        /**
         * The message digest algorithm of the advertised map MD5.
         */
        private static final @NotNull String MD5_ALGORITHM = "MD5";

        /**
         * Creates a {@link HostedMap} instance with the map file's advertised values.
         *
         * @param path     the map file
         * @param scenario the parsed scenario
         * @param name     the scenario name
         * @return the created {@link HostedMap} instance
         * @throws IOException if the file cannot be read
         */
        public static @NotNull HostedMap read(@NotNull Path path, @NotNull ChkFile scenario, @NotNull String name) throws IOException {
            byte[] contents = Files.readAllBytes(path);
            long checksum = Integer.toUnsignedLong(LanMapTransfer.calculateChecksum(contents, contents.length));
            String md5;

            try {
                md5 = HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance(MD5_ALGORITHM).digest(contents));
            } catch (NoSuchAlgorithmException exception) {
                throw Exceptions.newIOException(exception, "{0}", exception);
            }

            return new HostedMap(path, scenario, contents.length, checksum, md5, name);
        }


        private final @NotNull Path path;
        private final @NotNull ChkFile scenario;

        private final long fileSize;
        private final long crc;
        private final @NotNull String md5;

        private final @NotNull String name;

        /**
         * Creates a {@link HostedMap} instance.
         *
         * @param path     the map file
         * @param scenario the scenario
         * @param fileSize the file size
         * @param crc      the file checksum ({@code map_crc}: the complement of the file's CRC-32)
         * @param md5      the file MD5 in upper case hex ({@code map_md5})
         * @param name     the scenario name
         */
        public HostedMap(@NotNull Path path, @NotNull ChkFile scenario, long fileSize, long crc, @NotNull String md5, @NotNull String name) {
            this.path     = path;
            this.scenario = scenario;

            this.fileSize = fileSize;
            this.crc      = crc;
            this.md5      = md5;

            this.name = name;
        }

        /**
         * @return the map file
         */
        public @NotNull Path getPath() {
            return this.path;
        }

        /**
         * @return the scenario
         */
        public @NotNull ChkFile getScenario() {
            return this.scenario;
        }

        /**
         * @return the file size
         */
        public long getFileSize() {
            return this.fileSize;
        }

        /**
         * @return the file checksum ({@code map_crc}: the complement of the file's CRC-32)
         */
        public long getCrc() {
            return this.crc;
        }

        /**
         * @return the file MD5 in upper case hex ({@code map_md5})
         */
        public @NotNull String getMd5() {
            return this.md5;
        }

        /**
         * @return the scenario name
         */
        public @NotNull String getName() {
            return this.name;
        }
    }

    /**
     * @return the local player's name
     */
    @NotNull String getPlayerName();

    /**
     * @return the network the client lists, hosts and joins games on
     */
    @NotNull NetworkProvider getNetwork();

    /**
     * @return the games on the client's network
     */
    @NotNull List<ListedGame> getGames();

    /**
     * @return the state
     */
    @NotNull State getState();

    /**
     * @return why the join failed ({@link ProviderSession.JoinState#REJECTED} or {@link ProviderSession.JoinState#TIMED_OUT}), or {@code null} without a failed join
     */
    ProviderSession.@Nullable JoinState getJoinFailure();

    /**
     * @return the room of the hosted or joined game, or {@code null} outside a room
     */
    @Nullable ScrGameRoom getRoom();

    /**
     * @return {@code true} if the local player hosts the game, {@code false} otherwise
     */
    boolean isHost();

    /**
     * Sets the game flags of the next hosted game (bit {@code 0} custom hotkeys disabled, bit {@code 2} the original unit limits), which its
     * advertisement carries.
     *
     * @param gameFlags the flags
     */
    void setGameFlags(int gameFlags);

    /**
     * Sets the turns per second of the next hosted game ({@code net_turn_rate}): its advertisement and its room carry them, and every
     * machine's game runs its lockstep turns at them. {@link #DYNAMIC_TURN_RATE} hosts the provider's default turns per second
     * ({@link ProviderSession#DEFAULT_TURNS_PER_SECOND}) and adds {@link #DYNAMIC_TURN_RATE_FLAG} to the advertised game flags.
     *
     * @param turnRate the turns per second, one of {@link #TURN_RATES}, or {@link #DYNAMIC_TURN_RATE}
     * @throws IllegalArgumentException if the value is neither one of {@link #TURN_RATES} nor {@link #DYNAMIC_TURN_RATE}
     */
    void setTurnRate(int turnRate);

    /**
     * Tells whether the host chooses the turns per second of its games ({@link #setTurnRate}).
     *
     * @return {@code true} if the host chooses them, {@code false} if the games run at a rate of their own
     */
    default boolean isTurnRateChosen() {
        return true;
    }

    /**
     * Returns the latency bars of a room slot's player in this client's game.
     *
     * @param player the player id, or {@code -1} for a slot without a player
     * @return the number of bars, {@code 0}..{@link #MAXIMUM_LATENCY_BARS}
     */
    int getLatencyBars(int player);

    /**
     * @return the hosted game's advertisement, or for a joiner the listed game's, or {@code null}
     */
    @Nullable GameInformation getGameInformation();

    /**
     * @return {@code true} if the joined or hosted game uses the Use Map Settings template, whose game start opens the ready room, {@code false} otherwise
     */
    boolean isUseMapSettings();

    /**
     * Returns the game's map file: the host's chosen file, the map of a saved game's own file, or the joiner's copy once the room's map
     * transfer holds it.
     *
     * @return the map file, or {@code null} before the room's map transfer holds it
     */
    @Nullable Path getMapPath();

    /**
     * Sets the kind of the files a joiner searches its map folders for when an advertisement names a saved game. Takes effect for the next join.
     *
     * @param kind the kind of the client's multiplayer saved games
     */
    void setSaveGameKind(@NotNull SaveGameKind kind);

    /**
     * @return the saved game the hosted or joined room loads, or {@code null} for a new game
     */
    @Nullable SavedGame getSavedGame();

    /**
     * @return {@code true} if the last join failed because no saved game of the advertised save ID was found, {@code false} otherwise
     */
    boolean isSavedGameMissing();

    /**
     * @return the game speed of the created or joined game, {@code 0}..{@code 6} (Fastest without one)
     */
    int getSpeed();


    /**
     * Creates the room from the map and options, opens the game, and publishes the game advertisement and the host's presence.
     *
     * @param gameName the advertised game name
     * @param map      the map
     * @param options  the game options
     * @param speed    the game speed, {@code 0}..{@code 6}
     * @throws IOException if the game port cannot be opened
     */
    void host(@NotNull String gameName, @NotNull HostedMap map, @NotNull RoomGameOptions options, int speed) throws IOException;

    /**
     * Creates a game as host on another UDP port (two clients on one computer; the advertisement names the port).
     *
     * @param gameName the game name
     * @param map      the map
     * @param options  the game options
     * @param speed    the game speed, {@code 0}..{@code 6}
     * @param port     the game port
     * @throws IOException if the game port cannot be opened
     */
    void host(@NotNull String gameName, @NotNull HostedMap map, @NotNull RoomGameOptions options, int speed, int port) throws IOException;

    /**
     * Hosts a multiplayer saved game using its saved lobby and advertised save ID. Each machine uses the map in its own saved file; the host
     * does not start a map transfer.
     *
     * @param gameName the advertised game name
     * @param saved    the saved game
     * @param port     the game port
     * @throws IOException if the game port cannot be opened
     */
    void hostSaved(@NotNull String gameName, @NotNull SavedGame saved, int port) throws IOException;

    /**
     * Joins a listed game; {@link #update()} then follows the join until the room opens or the join fails.
     *
     * @param game the listed game
     * @throws IOException if the game port cannot be opened
     */
    void join(@NotNull ListedGame game) throws IOException;

    /**
     * Joins a listed game from another local UDP port (two clients on one computer).
     *
     * @param game the listed game
     * @param port the local game port
     * @throws IOException if the port cannot be opened
     */
    void join(@NotNull ListedGame game, int port) throws IOException;

    /**
     * Runs the network once: follows a join, runs the room until its game starts, and keeps the hosted game's advertisement following the
     * room.
     */
    void update();

    /**
     * Opens the ready room's turn phase after the room's game start.
     */
    void beginBriefing();

    /**
     * Presses the ready room's Start.
     */
    void readyBriefing();

    /**
     * Runs the network and one turn step of the ready room.
     *
     * @return {@code true} if every player is ready and the game starts, {@code false} otherwise
     */
    boolean updateBriefing();

    /**
     * Keeps the network running on its own thread while the game loads and runs; the thread holds this client's lock.
     */
    void startNetworkThread();

    /**
     * Leaves the room or game and withdraws the hosted game; the network stays open.
     */
    void leave();

    /**
     * Closes the client: leaves the room or game, withdraws the hosted game, stops the network thread and closes the network the client owns
     * ({@link ScrRoomClients#open}).
     */
    @Override
    void close();
}
