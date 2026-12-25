package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies which notice key a room that ended for the local player shows.
 */
final class RoomEndTextUtilsTest {
    @Test
    void find_key_should_return_the_notice_key_of_a_room_that_ended() {
        Assertions.assertNull(RoomEndTextUtils.findKey(false, null, false));
        Assertions.assertEquals("chatHOSTLEFT", RoomEndTextUtils.findKey(true, ScrGameRoom.LobbyError.BOOTED, true));
        Assertions.assertEquals("chatUNJOINABLE", RoomEndTextUtils.findKey(false, ScrGameRoom.LobbyError.UNJOINABLE, false));
        Assertions.assertEquals("chatBOOTED", RoomEndTextUtils.findKey(false, ScrGameRoom.LobbyError.BOOTED, false));
        Assertions.assertEquals("chatBOOTED", RoomEndTextUtils.findKey(false, null, true));
    }
}
