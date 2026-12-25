package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays a melee game on the native LAN path, used as the lockstep reference of a game played on another network.
 * <p>
 * The clients' provider sessions ({@link InMemoryLanScenario}) host and join a LAN room on the map, and the host starts the game. Every client
 * then runs its game setup and seed over its turn stream ({@link LanTurnTransport}) and submits its scheduled commands before the turn exchange
 * of their frames.
 * Each client's command history and the engine game's shared state hash of every frame it ran are kept.
 */
public final class LanReferenceGame {
    /**
     * The turns every client keeps in transit, as a LAN client does.
     */
    private static final int TURNS_IN_TRANSIT = 3;
    private static final int FRAME_MILLISECONDS = 42;

    private static final int VIEWPORT_WIDTH = 640;
    private static final int VIEWPORT_HEIGHT = 480;

    private static final int INSTRUCTION_LIMIT = 100_000;
    private static final int ITERATION_LIMIT = 400_000;

    private static final int HOST = 0;

    /**
     * The longest time of the lobby (the joiners take the map from their folder) and of the countdown.
     */
    private static final int LOBBY_LIMIT_MILLISECONDS = 20_000;
    private static final int START_LIMIT_MILLISECONDS = 20_000;

    /**
     * A command a client submits before the turn exchange of a frame.
     */
    public static final class Command {
        private final long frame;
        private final int typeId;
        private final byte @NotNull [] payload;

        /**
         * Creates a {@link Command} instance.
         *
         * @param frame   the frame before whose turn exchange the command is submitted
         * @param typeId  the command type byte
         * @param payload the command's payload
         */
        public Command(long frame, int typeId, byte @NotNull [] payload) {
            this.frame   = frame;
            this.typeId  = typeId;
            this.payload = payload;
        }
    }

    /**
     * Plays a melee game of every setup on the native LAN path to a frame: client {@code 0} hosts, the others join with the map in their folder.
     *
     * @param gameData  the installed game resources
     * @param mapPath   the installed map
     * @param setups    the game setup of every client, the host's first
     * @param seed      the game seed of every client
     * @param playerIds the network player ID every client must hold, the local player of its setup
     * @param commands  the commands every client submits, in frame order
     * @param frames    the frame every client's game runs to
     * @return the played {@link LanReferenceGame} instance
     * @throws IOException if the map cannot be read
     */
    public static @NotNull LanReferenceGame play(@NotNull GameData gameData, @NotNull Path mapPath, @NotNull List<@NotNull MeleeGameSetup> setups,
                                                 int seed, int @NotNull [] playerIds, @NotNull List<@NotNull List<@NotNull Command>> commands,
                                                 int frames) throws IOException {
        int players = setups.size();
        byte[] mapFile = Files.readAllBytes(mapPath);
        String mapName = mapPath.getFileName().toString();
        ChkFile scenario = ChkFile.parseTolerant(MpqArchive.open(mapPath).readFile(ChkFile.ARCHIVE_ENTRY));
        RoomGameOptions options = RoomGameOptions.MELEE;
        InMemoryLanScenario network = new InMemoryLanScenario(players);
        LanLobby.Setup setup = LanLobby.Setup.create(scenario, options, "host", mapName, mapFile.length,
                                                     LanMapTransfer.calculateChecksum(mapFile, mapFile.length));

        network.host(setup, options.encode(), mapPath);

        for (int joiner = 1; joiner < players; joiner++) {
            network.join(joiner, mapPath.getParent(), null);
        }

        network.runUntil(LOBBY_LIMIT_MILLISECONDS, lan -> {
            LanLobby host = lan.lobbies[HOST];

            return host != null && host.isMapTransferComplete();
        });

        LanLobby host = network.lobbies[HOST];

        Assertions.assertNotNull(host);
        Assertions.assertTrue(host.startGame(), "the LAN host starts the game");

        network.runUntil(START_LIMIT_MILLISECONDS, lan -> {
            for (LanLobby lobby : lan.lobbies) {
                if (lobby == null || lobby.getState() != ScrGameRoom.State.GAME) {
                    return false;
                }
            }

            return true;
        });

        LanReferenceGame game = new LanReferenceGame(players);

        for (int index = 0; index < players; index++) {
            int playerId = network.sessions[index].getLocalId();

            Assertions.assertEquals(playerIds[index], playerId, "LAN client " + index + " holds the player id of its setup");

            LiveGame live = new LiveGame(setups.get(index), seed, playerId);

            live.attachNetwork(new LanTurnTransport(network.sessions[index], network::deliver), TURNS_IN_TRANSIT);

            ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), scenario, gameData, live.getLocalPlayer(), true,
                                                                 VIEWPORT_WIDTH, VIEWPORT_HEIGHT, INSTRUCTION_LIMIT);

            runtime.setSourceFile(GameSourceFile.create(mapPath, mapFile));
            live.setSyncSource(runtime.getGame(), () -> 0);
            runtime.start(0);

            Assertions.assertNull(runtime.getFailure());

            ReplaySession session = runtime.getSession();

            Assertions.assertNotNull(session);

            live.attachReplaySession(session);
            game.lives.add(live);
            game.runtimes.add(runtime);
        }

        game.run(network, commands, frames);

        return game;
    }


    private final @NotNull List<@NotNull LiveGame> lives;
    private final @NotNull List<@NotNull ReplayRuntime> runtimes;
    private final @NotNull List<@NotNull Map<@NotNull Long, @NotNull Long>> sharedHashes;

    private LanReferenceGame(int players) {
        this.lives        = new ArrayList<>();
        this.runtimes     = new ArrayList<>();
        this.sharedHashes = new ArrayList<>();

        for (int index = 0; index < players; index++) {
            this.sharedHashes.add(new HashMap<>());
        }
    }

    /**
     * @param client the client
     * @return the client's recorded commands
     */
    public @NotNull List<@NotNull ReplayCommand> getHistory(int client) {
        return this.lives.get(client).getHistory();
    }

    /**
     * @param client the client
     * @return the client's game
     */
    public @NotNull Game getGame(int client) {
        return this.runtimes.get(client).getGame();
    }

    /**
     * @param client the client
     * @return the engine game's shared state hash after every frame the client ran, by the frame
     */
    public @NotNull Map<@NotNull Long, @NotNull Long> getSharedHashes(int client) {
        return this.sharedHashes.get(client);
    }

    /**
     * Runs every client's game to the frame, one millisecond of the network a round: a client submits its commands of the frame it is about to
     * run, then runs the frame once its turn exchange lets it.
     *
     * @param network  the clients' network
     * @param commands the commands every client submits, in frame order
     * @param frames   the frame every client's game runs to
     */
    private void run(@NotNull InMemoryLanScenario network, @NotNull List<@NotNull List<@NotNull Command>> commands, int frames) {
        int[] submitted = new int[this.lives.size()];

        for (int iteration = 0; iteration < ITERATION_LIMIT; iteration++) {
            boolean done = true;

            network.now++;

            for (int index = 0; index < this.lives.size(); index++) {
                LiveGame live = this.lives.get(index);
                ReplayRuntime runtime = this.runtimes.get(index);
                Game game = runtime.getGame();
                List<Command> scheduled = commands.get(index);
                long frame = game.getCurrentFrame();

                if (frame >= frames) {
                    continue;
                }

                done = false;

                while (submitted[index] < scheduled.size() && scheduled.get(submitted[index]).frame <= frame) {
                    Command command = scheduled.get(submitted[index]++);

                    Assertions.assertEquals(frame, command.frame, "LAN client " + index + " submits its command at its frame");
                    Assertions.assertTrue(live.submit(command.typeId, command.payload));
                }

                if (!live.exchangeTurn(frame)) {
                    continue;
                }

                runtime.step(FRAME_MILLISECONDS);

                Assertions.assertNull(runtime.getFailure(), () -> "frame " + game.getCurrentFrame() + ": " + runtime.getFailure());

                this.sharedHashes.get(index).put((long) game.getCurrentFrame(), game.getEngineGame().computeSharedStateHash());
            }

            if (done) {
                return;
            }
        }

        Assertions.fail("the LAN games reach frame " + frames);
    }
}
