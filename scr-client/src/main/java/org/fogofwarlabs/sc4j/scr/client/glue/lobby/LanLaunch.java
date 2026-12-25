package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

/**
 * A LAN game the launch options host and start without a person in the lobby ({@code --lan} with {@code --melee} or {@code --ums}): the lobby
 * screen hosts the map on {@link #PORT} ({@link #host}), asks the lobby for the setup as the host's controls do ({@link #prepare}) and starts
 * the game once its own start checks pass, with the network start of every LAN game.
 */
public final class LanLaunch {
    /**
     * The UDP port of a launched game; it differs from the game port, which another client on the same machine keeps.
     */
    public static final int PORT = 6118;

    private static final @NotNull Logger LOGGER = Logger.of(LanLaunch.class);

    private final @NotNull Path map;
    private final boolean usingMapSettings;
    private final int race;
    private final int @NotNull [] computerRaces;
    private final int speed;

    /**
     * Creates a {@link LanLaunch} instance.
     *
     * @param map              the map to host
     * @param usingMapSettings whether the game uses the map's settings ({@code --ums}) instead of melee
     * @param race             the local race ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only when the map lets the player choose
     * @param computerRaces    the races of the computer slots of a melee game ({@link MeleeGameSetup#parseRace}), in slot order
     * @param speed            the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     */
    public LanLaunch(@NotNull Path map, boolean usingMapSettings, int race, int @NotNull [] computerRaces, int speed) {
        this.map              = map;
        this.usingMapSettings = usingMapSettings;
        this.race             = race;
        this.computerRaces    = computerRaces.clone();
        this.speed            = speed;
    }

    /**
     * @return the game type of the hosted game: {@link RoomGameOptions#USE_MAP_SETTINGS} or {@link RoomGameOptions#MELEE}
     */
    @NotNull RoomGameOptions getOptions() {
        return this.usingMapSettings ? RoomGameOptions.USE_MAP_SETTINGS : RoomGameOptions.MELEE;
    }


    /**
     * Hosts the launched map as a game of the launch on {@link #PORT}, named after the client's player, as the create game screen hosts a
     * chosen map: a map that cannot be read or has no start slots is refused before the game is created.
     *
     * @param client           the room client that hosts the game
     * @param mapCompatibility whether the map is read with the relaxed {@code 1.16}-era map rules
     * @return the message key of the create game screen's error ({@link CreateGameScreen#INVALID_MAP_KEY} for the map, {@link CreateGameScreen#CREATE_ERROR_KEY} if the game cannot be created), or {@code null} if the game is hosted
     */
    @Nullable String host(@NotNull ScrRoomClient client, boolean mapCompatibility) {
        MapInformation information;

        try {
            information = MapInformation.read(this.map, mapCompatibility);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("LAN LAUNCH MAP UNREADABLE: " + this.map.getFileName() + ": " + exception.getMessage());

            return CreateGameScreen.INVALID_MAP_KEY;
        }

        if (information.getStartSlots() == 0) {
            return CreateGameScreen.INVALID_MAP_KEY;
        }

        try {
            ScrRoomClient.HostedMap hostedMap = ScrRoomClient.HostedMap.read(this.map, information.getMap(), information.getName());

            client.host(client.getPlayerName(), hostedMap, this.getOptions(), this.speed, PORT);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("LAN LAUNCH CREATE FAILED: " + exception.getMessage());

            return CreateGameScreen.CREATE_ERROR_KEY;
        }

        return null;
    }

    /**
     * Asks the lobby for the next part of the setup that it does not hold yet, one request per call as the host's controls send them: the
     * local race, then in a melee game each computer slot in slot order and its race. A request is asked again on the next call until the
     * lobby's room slots show it.
     *
     * @param lobby     the hosted lobby in its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the lobby holds the whole setup, {@code false} if a request was asked
     */
    boolean prepare(@NotNull ScrGameRoom lobby, int localSlot) {
        boolean selectable = !this.usingMapSettings || lobby.isRaceSelectable(localSlot);

        if (selectable && lobby.getRecord(localSlot).getRace() != this.race) {
            lobby.changeRace(localSlot, this.race);

            return false;
        }

        if (this.usingMapSettings) {
            return true;
        }

        int placed = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && placed < this.computerRaces.length; slot++) {
            if (slot == localSlot || !lobby.isComputerSlotAllowed(slot)) {
                continue;
            }

            MeleeGameSetup.PlayerRecord record = lobby.getRecord(slot);

            if (record.getType() == LobbyTable.TYPE_OPEN) {
                lobby.setSlotState(slot, LobbyTable.SLOT_COMPUTER);

                return false;
            }

            if (record.getType() != MeleeGameSetup.TYPE_COMPUTER) {
                continue;
            }

            if (record.getRace() != this.computerRaces[placed]) {
                lobby.changeRace(slot, this.computerRaces[placed]);

                return false;
            }

            placed++;
        }

        return true;
    }
}
