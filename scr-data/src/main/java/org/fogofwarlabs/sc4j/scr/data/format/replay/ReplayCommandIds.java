package org.fogofwarlabs.sc4j.scr.data.format.replay;

/**
 * Names the replay command type IDs ({@link ReplayCommand#getTypeId()}).
 * <p>
 * The {@code _121} IDs are the 1.21 forms of their commands, which carry four-byte unit handles.
 */
public final class ReplayCommandIds {
    /**
     * The Keep Alive command.
     */
    public static final int KEEP_ALIVE = 0x05;
    /**
     * The Save Game command.
     */
    public static final int SAVE_GAME = 0x06;
    /**
     * The Load Game command.
     */
    public static final int LOAD_GAME = 0x07;
    /**
     * The Restart Game command.
     */
    public static final int RESTART_GAME = 0x08;
    /**
     * The Select command: selects units.
     */
    public static final int SELECT = 0x09;
    /**
     * The Shift Select command: adds units to the selection.
     */
    public static final int SELECT_ADD = 0x0A;
    /**
     * The Shift Deselect command: removes units from the selection.
     */
    public static final int SELECT_REMOVE = 0x0B;
    /**
     * The Build command.
     */
    public static final int BUILD = 0x0C;
    /**
     * The Shared Vision command.
     */
    public static final int VISION = 0x0D;
    /**
     * The Alliance command.
     */
    public static final int ALLIANCE = 0x0E;
    /**
     * The Game Speed command.
     */
    public static final int GAME_SPEED = 0x0F;
    /**
     * The Pause command.
     */
    public static final int PAUSE = 0x10;
    /**
     * The Resume command.
     */
    public static final int RESUME = 0x11;
    /**
     * The Cheat command.
     */
    public static final int CHEAT = 0x12;
    /**
     * The Hotkey command: sets or recalls a control group.
     */
    public static final int HOTKEY = 0x13;
    /**
     * The Right Click command.
     */
    public static final int RIGHT_CLICK = 0x14;
    /**
     * The Targeted Order command.
     */
    public static final int TARGETED_ORDER = 0x15;
    /**
     * The Cancel Construction command.
     */
    public static final int CANCEL_BUILD = 0x18;
    /**
     * The Cancel Morph command.
     */
    public static final int CANCEL_MORPH = 0x19;
    /**
     * The Stop command.
     */
    public static final int STOP = 0x1A;
    /**
     * The Carrier Stop command.
     */
    public static final int CARRIER_STOP = 0x1B;
    /**
     * The Reaver Stop command.
     */
    public static final int REAVER_STOP = 0x1C;
    /**
     * The Order Nothing command.
     */
    public static final int ORDER_NOTHING = 0x1D;
    /**
     * The Return Cargo command.
     */
    public static final int RETURN_CARGO = 0x1E;
    /**
     * The Train command.
     */
    public static final int TRAIN = 0x1F;
    /**
     * The Cancel Train command.
     */
    public static final int CANCEL_TRAIN = 0x20;
    /**
     * The Cloak command.
     */
    public static final int CLOAK = 0x21;
    /**
     * The Decloak command.
     */
    public static final int DECLOAK = 0x22;
    /**
     * The Unit Morph command.
     */
    public static final int UNIT_MORPH = 0x23;
    /**
     * The Unsiege command.
     */
    public static final int UNSIEGE = 0x25;
    /**
     * The Siege command.
     */
    public static final int SIEGE = 0x26;
    /**
     * The Train Fighter command: trains an interceptor or a scarab.
     */
    public static final int TRAIN_FIGHTER = 0x27;
    /**
     * The Unload All command.
     */
    public static final int UNLOAD_ALL = 0x28;
    /**
     * The Unload command.
     */
    public static final int UNLOAD = 0x29;
    /**
     * The Archon Warp command.
     */
    public static final int MERGE_ARCHON = 0x2A;
    /**
     * The Hold Position command.
     */
    public static final int HOLD_POSITION = 0x2B;
    /**
     * The Burrow command.
     */
    public static final int BURROW = 0x2C;
    /**
     * The Unburrow command.
     */
    public static final int UNBURROW = 0x2D;
    /**
     * The Cancel Nuke command.
     */
    public static final int CANCEL_NUKE = 0x2E;
    /**
     * The Lift Off command.
     */
    public static final int LIFT_OFF = 0x2F;
    /**
     * The Research command.
     */
    public static final int TECH = 0x30;
    /**
     * The Cancel Research command.
     */
    public static final int CANCEL_TECH = 0x31;
    /**
     * The Upgrade command.
     */
    public static final int UPGRADE = 0x32;
    /**
     * The Cancel Upgrade command.
     */
    public static final int CANCEL_UPGRADE = 0x33;
    /**
     * The Cancel Add-on command.
     */
    public static final int CANCEL_ADDON = 0x34;
    /**
     * The Building Morph command.
     */
    public static final int BUILDING_MORPH = 0x35;
    /**
     * The Stim Pack command.
     */
    public static final int STIM = 0x36;
    /**
     * The Sync command.
     */
    public static final int SYNC = 0x37;
    /**
     * The Voice Enable command.
     */
    public static final int VOICE_ENABLE = 0x38;
    /**
     * The Voice Disable command.
     */
    public static final int VOICE_DISABLE = 0x39;
    /**
     * The Voice Squelch command.
     */
    public static final int VOICE_SQUELCH = 0x3A;
    /**
     * The Voice Unsquelch command.
     */
    public static final int VOICE_UNSQUELCH = 0x3B;
    /**
     * The Start Game command.
     */
    public static final int START_GAME = 0x3C;
    /**
     * The Download Percentage command.
     */
    public static final int DOWNLOAD_PERCENTAGE = 0x3D;
    /**
     * The Change Game Slot command.
     */
    public static final int CHANGE_GAME_SLOT = 0x3E;
    /**
     * The New Net Player command.
     */
    public static final int NEW_NET_PLAYER = 0x3F;
    /**
     * The Joined Game command.
     */
    public static final int JOINED_GAME = 0x40;
    /**
     * The Change Race command.
     */
    public static final int CHANGE_RACE = 0x41;
    /**
     * The Team Game Team command.
     */
    public static final int TEAM_GAME_TEAM = 0x42;
    /**
     * The Use Map Settings Team command.
     */
    public static final int UMS_TEAM = 0x43;
    /**
     * The Melee Team command.
     */
    public static final int MELEE_TEAM = 0x44;
    /**
     * The Swap Players command.
     */
    public static final int SWAP_PLAYERS = 0x45;
    /**
     * The Saved Data command.
     */
    public static final int SAVED_DATA = 0x48;
    /**
     * The Briefing Start command.
     */
    public static final int BRIEFING_START = 0x54;
    /**
     * The Latency command.
     */
    public static final int LATENCY = 0x55;
    /**
     * The Replay Speed command.
     */
    public static final int REPLAY_SPEED = 0x56;
    /**
     * The Leave Game command.
     */
    public static final int LEAVE_GAME = 0x57;
    /**
     * The Minimap Ping command.
     */
    public static final int MINIMAP_PING = 0x58;
    /**
     * The Dark Archon Meld command.
     */
    public static final int MERGE_DARK_ARCHON = 0x5A;
    /**
     * The Make Game Public command.
     */
    public static final int MAKE_GAME_PUBLIC = 0x5B;
    /**
     * The Chat command.
     */
    public static final int CHAT = 0x5C;
    /**
     * The Replay Seek command.
     */
    public static final int REPLAY_SEEK = 0x5D;
    /**
     * The Turn Rate command.
     */
    public static final int TURN_RATE = 0x5F;
    /**
     * The Right Click command with 1.21 unit handles.
     */
    public static final int RIGHT_CLICK_121 = 0x60;
    /**
     * The Targeted Order command with 1.21 unit handles.
     */
    public static final int TARGETED_ORDER_121 = 0x61;
    /**
     * The Unload command with a 1.21 unit handle.
     */
    public static final int UNLOAD_121 = 0x62;
    /**
     * The Select command with 1.21 unit handles.
     */
    public static final int SELECT_121 = 0x63;
    /**
     * The Shift Select command with 1.21 unit handles.
     */
    public static final int SELECT_ADD_121 = 0x64;
    /**
     * The Shift Deselect command with 1.21 unit handles.
     */
    public static final int SELECT_REMOVE_121 = 0x65;
    /**
     * The Dynamic Turn Rate command.
     */
    public static final int DYNAMIC_TURN_RATE = 0x66;
    /**
     * The SC4J mod command ({@link ReplayModCommand}): data for the simulation plugins of a mod, a length byte and up to
     * {@value ReplayModCommand#MAXIMUM_DATA_LENGTH} data bytes. StarCraft: Remastered has no command of this type.
     */
    public static final int MOD_COMMAND = 0x80;

    private ReplayCommandIds() {
    }
}
