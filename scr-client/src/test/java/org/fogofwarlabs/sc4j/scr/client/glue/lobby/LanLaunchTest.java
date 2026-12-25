package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

/**
 * Verifies that a launched LAN game asks a hosted melee room for the local race and the computer slots, answers the create game errors of a
 * failed host, and hosts the game type of its map on its own port.
 */
final class LanLaunchTest {
    private static final int CLOCK_BASE = 10_000_000;
    private static final int STEP_LIMIT = 5_000;
    private static final int PLAYER_LIMIT = 8;

    private static final int HOST_SLOT = 0;
    private static final int FIRST_OPEN_SLOT = 1;
    private static final int SECOND_OPEN_SLOT = 2;
    private static final int LAST_OPEN_SLOT = 3;
    private static final int HOST_PLAYER = 0;
    private static final int NO_PLAYER = -1;
    private static final int MELEE_FORCE = 0;

    private static final int TILESET = 1;
    private static final int MAP_SIZE = 128;
    private static final int FORCE_FLAGS_SIZE = 8;
    private static final @NotNull String TEMPLATE = "060606060000000000000000";
    /**
     * The native lobby data of message {@code 0x69} after its id: the custom colour flag, eight map colour bytes, eight colour locks, then the eight
     * slot colours.
     */
    private static final int LOBBY_DATA_SIZE = 153;
    private static final int LOBBY_DATA_COLORS = 17;
    /**
     * The native player block of a lobby's local player.
     */
    private static final int PLAYER_BLOCK_SIZE = 350;

    /**
     * A network without other machines whose game port cannot be opened, as when another program holds it.
     */
    private static final class NoGamePortNetwork implements NetworkProvider {
        @Override
        public @NotNull List<ListedGame> getGames() {
            return List.of();
        }

        @Override
        public @Nullable ListedGame getConnectedGame() {
            return null;
        }

        @Override
        public ProviderSession.@Nullable JoinState getConnectionFailure() {
            return null;
        }

        @Override
        public boolean isReadyToStart() {
            return false;
        }

        @Override
        public @Nullable LinkFailure getFailure() {
            return null;
        }

        @Override
        public void setPresence(@NotNull LanRecord record) {
        }

        @Override
        public void setGame(@NotNull LanRecord record, int port) {
        }

        @Override
        public void withdraw(@NotNull String name) {
        }

        @Override
        public @NotNull GameProxySocket openGameSocket(int port) throws IOException {
            throw Exceptions.newIOException("The game port is taken.");
        }

        @Override
        public void connect(@NotNull ListedGame game) {
        }

        @Override
        public void update() {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Creates a melee lobby setup: the host in slot {@code 0}, slots {@code 1..3} open, the other player slots unused, two open observer slots.
     *
     * @return the created lobby setup
     */
    private static @NotNull LanLobby.Setup createMeleeSetup() {
        MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[LobbyTable.RECORDS];

        records[HOST_SLOT] = new MeleeGameSetup.PlayerRecord(HOST_PLAYER, PlayerTypes.HUMAN, ScrRaceIds.RANDOM, MELEE_FORCE, "host");

        for (int slot = FIRST_OPEN_SLOT; slot <= LAST_OPEN_SLOT; slot++) {
            records[slot] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, ScrRaceIds.RANDOM, MELEE_FORCE, "");
        }

        for (int slot = LAST_OPEN_SLOT + 1; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            records[slot] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, PlayerTypes.NONE, 0, 0, "");
        }

        for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS; index < LobbyTable.RECORDS; index++) {
            records[index] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, LobbyTable.TYPE_OBSERVER_OPEN, 0, 0, "");
        }

        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            lobbyData[LOBBY_DATA_COLORS + slot] = (byte) LobbyTable.COLOR_DEFAULT;
        }

        return new LanLobby.Setup(TILESET,
                                  MAP_SIZE, MAP_SIZE,
                                  HexFormat.of().parseHex(TEMPLATE), HexFormat.of().parseHex(TEMPLATE), HexFormat.of().parseHex(TEMPLATE),
                                  new byte[LobbyTable.RECORDS], new byte[FORCE_FLAGS_SIZE],
                                  lobbyData,
                                  records,
                                  "melee.scm", 1, 1);
    }

    private int now;

    /**
     * Hosts the lobby alone and calls {@link LanLaunch#prepare} on every step of the lobby until it holds the setup.
     *
     * @param launch the launched game
     * @return the lobby
     */
    private @NotNull LanLobby prepare(@NotNull LanLaunch launch) {
        this.now = CLOCK_BASE;

        ProviderSession session = new ProviderSession((address, packet) -> {
        }, () -> this.now);

        session.createGame("game", "statistics", "", PLAYER_LIMIT, 0, 0, 0, launch.getOptions().encode(), "host", "");

        LanLobby lobby = new LanLobby(session, () -> this.now, createMeleeSetup(), "host", new byte[PLAYER_BLOCK_SIZE]);
        boolean prepared = false;

        for (int step = 0; step < STEP_LIMIT && !prepared; step++) {
            this.now++;
            session.update();
            lobby.update();

            prepared = lobby.getState() == ScrGameRoom.State.LOBBY && launch.prepare(lobby, lobby.getPlayerSlot(session.getLocalId()));
        }

        Assertions.assertTrue(prepared, "the lobby holds the setup of the launch");

        return lobby;
    }

    @Test
    void prepare_should_ask_the_lobby_for_the_local_race_and_the_computer_slots_in_slot_order() {
        LanLobby lobby = this.prepare(new LanLaunch(Path.of("melee.scm"), false, ScrRaceIds.ZERG, new int[]{ScrRaceIds.PROTOSS, ScrRaceIds.TERRAN},
                                                    GameSpeed.FASTEST));

        Assertions.assertEquals(ScrRaceIds.ZERG, lobby.getRecord(HOST_SLOT).getRace());
        Assertions.assertEquals(MeleeGameSetup.TYPE_COMPUTER, lobby.getRecord(FIRST_OPEN_SLOT).getType());
        Assertions.assertEquals(ScrRaceIds.PROTOSS, lobby.getRecord(FIRST_OPEN_SLOT).getRace());
        Assertions.assertEquals(MeleeGameSetup.TYPE_COMPUTER, lobby.getRecord(SECOND_OPEN_SLOT).getType());
        Assertions.assertEquals(ScrRaceIds.TERRAN, lobby.getRecord(SECOND_OPEN_SLOT).getRace());
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, lobby.getRecord(LAST_OPEN_SLOT).getType(), "a slot no computer asked for stays open");
        Assertions.assertTrue(GameLobbyScreen.areRacesChosen(lobby::getRecord));
    }

    @Test
    void host_should_answer_the_create_game_errors_of_an_unreadable_map_and_a_game_port_that_cannot_open() throws IOException {
        Path melee = GameTestResources.getPath(GameTestResources.MAP_ARCHIVE_NEW_AVALON);
        LanLaunch absent = new LanLaunch(melee.resolveSibling("absent.scm"), false, ScrRaceIds.TERRAN, new int[0], GameSpeed.FASTEST);
        LanLaunch taken = new LanLaunch(melee, false, ScrRaceIds.TERRAN, new int[0], GameSpeed.FASTEST);

        try (LanClient client = LanClient.open(TestWorkUtils.getScope(), "host", new NoGamePortNetwork(), new MapFolders(List.of(), null))) {
            Assertions.assertEquals(CreateGameScreen.INVALID_MAP_KEY, absent.host(client, true));
            Assertions.assertEquals(CreateGameScreen.CREATE_ERROR_KEY, taken.host(client, true));
            Assertions.assertNull(client.getLobby(), "no game was created");
        }
    }

    @Test
    void launch_should_host_melee_or_use_map_settings_on_a_port_other_than_the_game_port() {
        LanLaunch melee = new LanLaunch(Path.of("melee.scm"), false, ScrRaceIds.TERRAN, new int[0], GameSpeed.FASTEST);
        LanLaunch ums = new LanLaunch(Path.of("ums.scx"), true, ScrRaceIds.TERRAN, new int[0], GameSpeed.FASTEST);

        Assertions.assertSame(RoomGameOptions.MELEE, melee.getOptions());
        Assertions.assertSame(RoomGameOptions.USE_MAP_SETTINGS, ums.getOptions());
        Assertions.assertNotEquals(GameProxySocket.GAME_PORT, LanLaunch.PORT);
    }
}
