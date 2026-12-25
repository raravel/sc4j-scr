package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Holds the save ID, the random state and the saving machine's room slot and record slot, used to match a saved game.
 */
public final class SaveGameInformation {
    /**
     * The offset of the room slot DWORD in the game structure.
     */
    private static final int ROOM_SLOT_OFFSET = 0xC0;

    /**
     * Creates a {@link SaveGameInformation} instance from saved-game file contents.
     *
     * @param fileData the file contents
     * @return the created {@link SaveGameInformation} instance
     * @throws IOException if the saved-game file cannot be parsed
     */
    public static @NotNull SaveGameInformation read(byte @NotNull [] fileData) throws IOException {
        return read(SaveGameFile.parse(fileData));
    }

    /**
     * Creates a {@link SaveGameInformation} instance from a saved game.
     *
     * @param file the saved game
     * @return the created {@link SaveGameInformation} instance
     */
    public static @NotNull SaveGameInformation read(@NotNull SaveGameFile file) {
        int roomSlot = ByteBuffer.wrap(file.getGameStructure()).order(ByteOrder.LITTLE_ENDIAN).getInt(ROOM_SLOT_OFFSET);

        return new SaveGameInformation(file.getSaveGameId(), file.getRandomState(), roomSlot, file.getRecordSlot());
    }


    private final int saveGameId;
    private final int randomState;

    private final int roomSlot;
    private final int recordSlot;

    /**
     * Creates a {@link SaveGameInformation} instance.
     *
     * @param saveGameId  the save ID, the Save Game command's time DWORD
     * @param randomState the random generator state when the game was saved
     * @param roomSlot    the saving machine's room slot, or {@link PlayerSlots#NO_SLOT}
     * @param recordSlot  the saving machine's own record slot, or {@link PlayerSlots#NO_SLOT}
     */
    public SaveGameInformation(int saveGameId, int randomState, int roomSlot, int recordSlot) {
        this.saveGameId  = saveGameId;
        this.randomState = randomState;

        this.roomSlot   = roomSlot;
        this.recordSlot = recordSlot;
    }

    /**
     * @return the save ID, the Save Game command's time DWORD
     */
    public int getSaveGameId() {
        return this.saveGameId;
    }

    /**
     * @return the random generator state when the game was saved
     */
    public int getRandomState() {
        return this.randomState;
    }

    /**
     * @return the saving machine's room slot, or {@link PlayerSlots#NO_SLOT}
     */
    public int getRoomSlot() {
        return this.roomSlot;
    }

    /**
     * @return the saving machine's own record slot, or {@link PlayerSlots#NO_SLOT}
     */
    public int getRecordSlot() {
        return this.recordSlot;
    }
}
