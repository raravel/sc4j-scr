package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The game room the lobby screens show and drive: the twelve room slots of a {@link LobbyTable} and their records, the room state, the
 * slot requests of the local player and the host's slot actions, the chat and the player notices.
 * <p>
 * The lobby screens call it on their thread. Once the room client ran its network thread ({@link ScrRoomClient#startNetworkThread()}), a caller
 * holds the room client's monitor.
 */
public interface ScrGameRoom {
    /**
     * The longest chat text with its NUL.
     */
    int CHAT_LIMIT = 0x78;

    /**
     * The state of the room at this machine, in the order the room passes through them.
     */
    enum State {
        /**
         * A joiner from the game creation until it sent its joined-game command: the records of the room slots are ignored.
         */
        JOINING,
        /**
         * A joiner sent its joined-game command and waits for its first record of a room slot.
         */
        JOINED,
        /**
         * The lobby.
         */
        LOBBY,
        /**
         * The start countdown runs.
         */
        COUNTDOWN,
        /**
         * The host queued the saved data {@code 0x48}.
         */
        SAVED_DATA_QUEUED,
        /**
         * Waiting for the saved data {@code 0x48}; no more lobby commands are sent.
         */
        WAITING_FOR_SAVED_DATA,
        /**
         * The game starts.
         */
        GAME
    }

    /**
     * An entry of the lobby error table, which ends the room for this client: a refusal or boot the host sent in message {@code 0x4e}, or an
     * error of this client.
     */
    enum LobbyError {
        /**
         * The host booted the player ({@code chatBOOTED}).
         */
        BOOTED(0),
        /**
         * The host banned the player ({@code chatBANNED}).
         */
        BANNED(1),
        /**
         * The host has no free slot for a joiner ({@code chatSLOTCLOSED}).
         */
        SLOT_CLOSED(2),
        /**
         * The host left ({@code chatHOSTLEFT}).
         */
        HOST_LEFT(3),
        /**
         * A start command outside the lobby state, and the host's refusal of a joined-game command it executes outside the lobby state
         * ({@code chatUNJOINABLE}).
         */
        UNJOINABLE(4),
        /**
         * The joiner's saved game is not the host's ({@code chatINVALIDSAVE}).
         */
        INVALID_SAVE(5),
        /**
         * The map transfer failed ({@code chatFDERROR}).
         */
        FILE_ERROR(6),
        /**
         * The joiner runs another lobby protocol version ({@code chatVERSIONMISMATCH}).
         */
        VERSION_MISMATCH(7),
        /**
         * The joiner's start location is invalid ({@code chatINVALIDSPAWN}).
         */
        INVALID_SPAWN(8),
        /**
         * The joiner's map is invalid ({@code chatINVALIDMAP}).
         */
        INVALID_MAP(9);

        /**
         * Returns the entry of a code of message {@code 0x4e}. A code outside the table is {@link #BOOTED}, which the lobby screens show for it.
         *
         * @param code the code, an unsigned byte
         * @return the entry
         */
        public static @NotNull LobbyError fromCode(int code) {
            for (LobbyError error : values()) {
                if (error.code == code) {
                    return error;
                }
            }

            return BOOTED;
        }


        private final int code;

        LobbyError(int code) {
            this.code = code;
        }

        /**
         * @return the code of the entry in message {@code 0x4e}
         */
        public int getCode() {
            return this.code;
        }
    }

    /**
     * A room chat line.
     */
    final class Chat {
        private final int player;
        private final @NotNull String text;

        /**
         * Creates a {@link Chat} instance.
         *
         * @param player the sending player
         * @param text   the text
         */
        public Chat(int player, @NotNull String text) {
            this.player = player;
            this.text   = text;
        }

        /**
         * @return the sending player
         */
        public int getPlayer() {
            return this.player;
        }

        /**
         * @return the text
         */
        public @NotNull String getText() {
            return this.text;
        }
    }

    /**
     * A notice that another player joined, left or was dropped.
     */
    final class Notice {
        /**
         * What happened to the player.
         */
        public enum Kind {
            /**
             * Another player joined.
             */
            JOINED,
            /**
             * A player left.
             */
            LEFT,
            /**
             * A player was dropped.
             */
            DROPPED
        }


        private final @NotNull Kind kind;
        private final @NotNull String name;

        /**
         * Creates a {@link Notice} instance.
         *
         * @param kind what happened to the player
         * @param name the player's name
         */
        public Notice(@NotNull Kind kind, @NotNull String name) {
            this.kind = kind;
            this.name = name;
        }

        /**
         * @return what happened to the player
         */
        public @NotNull Kind getKind() {
            return this.kind;
        }

        /**
         * @return the player's name
         */
        public @NotNull String getName() {
            return this.name;
        }
    }


    /**
     * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots {@code 0x80..0x83})
     * @return the room slot's record
     */
    @NotNull MeleeGameSetup.PlayerRecord getRecord(int index);

    /**
     * @param player the player id
     * @return the record index of the slot the player holds, {@code -1} when it holds none
     */
    int getPlayerSlot(int player);

    /**
     * @return the record index of the slot the local player holds, {@code -1} when it holds none
     */
    int getLocalPlayerSlot();

    /**
     * @param playerId the player id
     * @return {@code true} if the player is this machine's player, {@code false} otherwise
     */
    boolean isLocalPlayer(int playerId);

    /**
     * @return the room state
     */
    @NotNull State getState();

    /**
     * @return {@code true} if the room timed out, {@code false} otherwise
     */
    boolean isTimedOut();

    /**
     * @return {@code true} if the room's timeout made the local player leave the game, {@code false} otherwise
     */
    boolean hasLeft();

    /**
     * @return {@code true} if the host left or was dropped, {@code false} otherwise
     */
    boolean hasHostLeft();

    /**
     * @return the lobby error that ended the room for this client, or {@code null} while none occurred
     */
    @Nullable LobbyError getLobbyError();

    /**
     * @return the game options of the room
     */
    @NotNull RoomGameOptions getOptions();

    /**
     * @return the saved game this client brings to the room, or {@code null} for a new game
     */
    @Nullable SaveGameInformation getSavedGame();

    /**
     * @param force the force, {@code 0..3}
     * @return the force name the map gives, empty when the map names none or nothing arrived (the caller then uses {@code strFORCE1..4})
     */
    @NotNull String getForceName(int force);

    /**
     * Returns a player's map download percent.
     *
     * @param player the player id
     * @return the player's map download percent, {@code -1} if none arrived
     */
    int getDownloadPercent(int player);

    /**
     * @param slot the slot, {@code 0..7}
     * @return the slot's color; {@link LobbyTable#COLOR_DEFAULT} when none was chosen
     */
    int getColor(int slot);

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map fixes the slot's color, {@code false} otherwise
     */
    boolean isColorLocked(int slot);

    /**
     * Checks whether a slot may take a color ({@link LobbyTable#isColorAvailable}).
     *
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     * @param slot  the slot, {@code 0..7}
     * @return {@code true} if the slot may take the color, {@code false} otherwise
     */
    boolean isColorAvailable(int color, int slot);

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map lets the slot's player choose the race, {@code false} otherwise
     */
    boolean isRaceSelectable(int slot);

    /**
     * Checks whether the host may set a player slot to a computer by the game type and the map ({@link LobbyTable#isComputerSlotAllowed}).
     *
     * @param index the record index
     * @return {@code true} if the slot may hold a computer, {@code false} otherwise
     */
    boolean isComputerSlotAllowed(int index);

    /**
     * Checks the host's map transfer for the room's start.
     *
     * @return {@code true} if every player has the map, {@code false} otherwise
     */
    boolean isMapTransferComplete();


    /**
     * Asks for another race for a slot; the host checks and applies the request.
     *
     * @param slot the slot {@code 0..7}
     * @param race the race byte
     */
    void changeRace(int slot, int race);

    /**
     * Asks for another color for a slot; the host checks and applies the request.
     *
     * @param slot  the slot {@code 0..7}
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     */
    void changeColor(int slot, int color);

    /**
     * Asks to move the local player into a force or team.
     *
     * @param force the force or team, {@code 1..4}
     */
    void requestForce(int force);

    /**
     * Asks to move the local player to the observers.
     */
    void requestObserver();

    /**
     * Sets a slot open, closed or to a computer as the host; a player in the slot is booted first.
     *
     * @param index the record index
     * @param state {@link LobbyTable#SLOT_COMPUTER}, {@link LobbyTable#SLOT_OPEN} or {@link LobbyTable#SLOT_CLOSED}
     * @return {@code true} if the change was queued, {@code false} otherwise
     */
    boolean setSlotState(int index, int state);

    /**
     * Boots or bans the player of a slot as the host; not the host's own slot.
     *
     * @param index the record index
     * @param ban   whether the player is banned
     * @return {@code true} if a player was booted, {@code false} otherwise
     */
    boolean boot(int index, boolean ban);

    /**
     * Swaps two slots as the host.
     *
     * @param from the first record index
     * @param to   the second record index
     */
    void swapSlots(int from, int to);

    /**
     * Starts the game as the host: the room refuses later joins and counts down.
     *
     * @return {@code true} if the host queued the start in the lobby state, {@code false} otherwise
     */
    boolean startGame();


    /**
     * Sends a chat line to every player; a text of more than {@value #CHAT_LIMIT} bytes with its NUL is not sent.
     *
     * @param text the text
     * @return {@code true} if the text fits and was sent, {@code false} otherwise
     */
    boolean sendChat(@NotNull String text);

    /**
     * Returns the next received chat line.
     *
     * @return the next received chat line, or {@code null}
     */
    @Nullable Chat pollChat();

    /**
     * Returns the next room notice.
     *
     * @return the next room notice, or {@code null}
     */
    @Nullable Notice pollNotice();
}
