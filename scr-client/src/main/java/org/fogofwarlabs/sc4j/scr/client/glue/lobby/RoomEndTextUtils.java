package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueContext;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the notice of a room that ended for the local player, which the lobby and the ready room show before they return to the multiplayer
 * home: the host left, the room's lobby error, or the room's timeout made the local player leave.
 */
public final class RoomEndTextUtils {
    private static final @NotNull String HOST_LEFT_KEY = "chatHOSTLEFT";
    private static final @NotNull String BOOTED_KEY = "chatBOOTED";

    /**
     * Finds the notice of a room that ended for the local player.
     *
     * @param glueContext the glue context, whose glue texts hold the notices
     * @param room        the room
     * @return the notice, or {@code null} while the room has not ended
     */
    public static @Nullable String findText(@NotNull GlueContext glueContext, @NotNull ScrGameRoom room) {
        String key = findKey(room.hasHostLeft(), room.getLobbyError(), room.isTimedOut() && room.hasLeft());

        return key == null ? null : glueContext.getGluText().get(key);
    }

    /**
     * Finds the glue text key of the notice of a room that ended for the local player.
     *
     * @param hostLeft whether the host left or was dropped
     * @param error    the room's lobby error, or {@code null} for none
     * @param timedOut whether the room's timeout made the local player leave
     * @return the key, or {@code null} while the room has not ended
     */
    static @Nullable String findKey(boolean hostLeft, @Nullable ScrGameRoom.LobbyError error, boolean timedOut) {
        if (hostLeft) {
            return HOST_LEFT_KEY;
        }

        if (error != null) {
            return switch (error) {
                case BOOTED -> BOOTED_KEY;
                case BANNED -> "chatBANNED";
                case SLOT_CLOSED -> "chatSLOTCLOSED";
                case HOST_LEFT -> HOST_LEFT_KEY;
                case UNJOINABLE -> "chatUNJOINABLE";
                case INVALID_SAVE -> "chatINVALIDSAVE";
                case FILE_ERROR -> "chatFDERROR";
                case VERSION_MISMATCH -> "chatVERSIONMISMATCH";
                case INVALID_SPAWN -> "chatINVALIDSPAWN";
                case INVALID_MAP -> "chatINVALIDMAP";
            };
        }

        return timedOut ? BOOTED_KEY : null;
    }

    private RoomEndTextUtils() {
    }
}
