package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitPolicy;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageAnimation;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageSheet;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.scr.game.session.NativeWaitPolicy;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The per-game state of a {@link ScrGameExtension}. A plugin reads the game and keeps presentation state of its own; it changes no simulation
 * state, so the state hash, saved games, replays and network games are the same with or without it. Its methods run on the thread that runs and draws
 * the game.
 * <p>
 * A plugin whose state follows the game, the same on every machine, such as state it keeps from the game's EUD writes, writes and reads it with
 * the shared part of the game snapshot by also being a {@link SnapshotContributor} ({@link ScrGamePluginSystem}), so a restore, a replay seek and
 * a rollback leave it the state of the restored frame; the state hash covers none of it. That part holds no state of this machine alone. A plugin
 * whose state depends on this machine, such as state it keeps from local input or the local view, writes and reads that state in the snapshot's
 * local section by also being a {@link LocalSnapshotContributor}: a restore on this machine brings it back, a restore of the shared part only
 * leaves it as it is, and a snapshot that goes to another machine leaves it out.
 * <p>
 * A plugin reads exactly what it wrote, into the plugin its extension created for the game the snapshot is restored into, after the rest of the
 * game: a restore that creates the game's EUD address space has called {@link #onAddressSpaceCreated} before, and the memory holds its restored
 * bytes. Every other plugin keeps its state over a restore, and a contributor whose state has no snapshot form
 * ({@link SnapshotContributor#canSnapshot()}) makes the game unable to snapshot.
 * <p>
 * A plugin turns local input into simulation input only through mod commands: it sees the local keyboard, mouse, chat lines and command card
 * buttons ({@link #onKeyInput}, {@link #onMouseInput}, {@link #onChatInput}, {@link #onButtonInput}) and queues mod commands of the local player
 * through the game's submitter ({@link InterfaceLink#getModCommandSubmitter()}), which a live session supplies after the plugin is created; the
 * game's simulation plugins receive them at the same frame on every machine.
 * <p>
 * It reads the local camera and centers the local view through the game's local view
 * ({@link InterfaceLink#getLocalView()}): the screen position of the last frame ({@link LocalView#getScreenX()}, {@link LocalView#getScreenY()})
 * and the centering of the network game's Center View trigger action ({@link LocalView#centerScreen}), which the client applies after the input
 * method or the frame that called it. It reads the game screen the client last drew, its size, scale, graphics and font measure, through the
 * game's local display ({@link InterfaceLink#getLocalDisplay()}), and blocks kinds of the local player's camera input
 * ({@link #isCameraInputBlocked}).
 */
public interface ScrGamePlugin {
    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     *
     * @param memory the read-only view of the address space
     */
    default void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
    }

    /**
     * Called when the local player presses or releases a key in a running game, live or replayed, before the game's own keys see the press: the
     * command card hotkeys, the control group and screen position keys, the speed keys and Escape. The plugins see an input in extension order
     * until one consumes it. The client delivers a press only while the game takes play keys: not while the chat box is open, a game menu or
     * dialog is open, or the triggers pause the game; while the triggers pause the game it delivers to the plugins that take keys then
     * ({@link #isKeyInputTakenWhileTriggerPaused}). It does not deliver the keys that open the chat box (Enter) and the game menu (F10), the
     * presses that run an interface accelerator (the menus and their dialogs, the sound, music and graphics toggles, the chat history), nor the
     * repeats of a held key.
     * <p>
     * A release is delivered when its press was, also if the chat box opened in between; a release reaches no game key, so its consumption has no
     * effect.
     *
     * @param input the key input
     * @return {@code true} if the plugin consumed the press, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onKeyInput(@NotNull ScrKeyInput input) {
        return false;
    }

    /**
     * Called when the local player presses or releases a mouse button over the map of a running game, live or replayed, before the game's own
     * handling: selection, orders, targeting and placement. The plugins see an input in extension order until one consumes it. The client delivers
     * a press over the map view only: not over the console, its minimap and dialogs, the replay controls or a game menu. A release is delivered when
     * its press was, wherever the pointer is; it reaches the game when its press did, whatever the plugin returns for it.
     *
     * @param input the mouse input
     * @return {@code true} if the plugin consumed the press, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onMouseInput(@NotNull ScrMouseInput input) {
        return false;
    }

    /**
     * Called when the local player submits a chat line in a running live game, before the game's own handling of the line: the cheat codes, then
     * the chat to the chosen recipients. The plugins see a line in extension order until one consumes it. The client does not deliver the empty
     * lines nor the lines of its own commands ({@code /} lines).
     *
     * @param text the typed line
     * @return {@code true} if the plugin consumed the line, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onChatInput(@NotNull String text) {
        return false;
    }

    /**
     * Called when the local player presses an enabled command card button in a running live game, by a mouse click or a hotkey, before the
     * button's action runs; and when the local player targets a map point or unit with a plugin target button, instead of an order. The plugins
     * see an input in extension order until one consumes it.
     * <p>
     * A consumed press runs no action: no command, no targeting or placement mode, no card change. A consumed target leaves the targeting mode
     * waiting for another target, as a refused target of an order does. A press of a plugin button runs nothing itself, and the targeting mode
     * of a plugin target button ends at a target that no plugin consumed.
     *
     * @param input the button input
     * @return {@code true} if the plugin consumed the input, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onButtonInput(@NotNull ScrButtonInput input) {
        return false;
    }

    /**
     * Tells whether the plugin blocks a kind of the local player's camera input, which then does not move the camera; the trigger camera moves
     * and the plugin's own moves ({@link LocalView#moveScreen}) still do. The client asks at every interface tick and at every input of the
     * kind, live and in replays; an input is blocked while any plugin of the game blocks it. The player's own scroll settings stay as they are.
     *
     * @param input the kind of camera input
     * @return {@code true} if the plugin blocks the input, {@code false} otherwise
     */
    default boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        return false;
    }

    /**
     * Tells whether the plugin takes key input while the triggers pause the game (the Pause Game action), when no game menu, dialog or chat box
     * is open. The client asks at every such press and delivers it ({@link #onKeyInput}) to the plugins that take it, in extension order until
     * one consumes it; it does not deliver the keys of the popup accelerators that stay with the client (the sound, music and graphics toggles,
     * the window mode and the edit keys) nor the keys that open the chat box (Enter) and the game menu (F10). A press that no plugin consumes
     * goes on to the popup accelerators. Its release goes to the same plugins.
     *
     * @return {@code true} if the plugin takes key input while the triggers pause the game, {@code false} otherwise
     */
    default boolean isKeyInputTakenWhileTriggerPaused() {
        return false;
    }

    /**
     * Tells whether the client moves the pointer to the middle of the game screen when the triggers resume the game (the Unpause Game action).
     * The client asks at every such resume; the pointer stays where it is while any plugin of the game returns {@code false}. The cursor and the
     * accelerators the resume restores are the same either way.
     *
     * @return {@code true} if the pointer moves to the middle of the game screen at the resume, {@code false} if it stays
     */
    default boolean isPointerRecentredAtUnpause() {
        return true;
    }

    /**
     * Called on the local machine after each game frame the client plays, live or replayed, at every playback speed and for a single step of a
     * paused replay; not for the frames a replay seek runs. The local view and interface state are those the client supplied for the frame, and
     * the client applies a camera move of the plugin ({@link LocalView#moveScreen}) before it draws the frame.
     *
     * @param frame the number of the frame that ran, the game's current frame
     */
    default void onFramePlayed(int frame) {
    }

    /**
     * Finds the graphics a sprite image draws instead of its installed GRP: indexed frames that the image's frame index selects, decoded when drawn.
     * Selection circles, health bars and the selection tests keep the installed graphics.
     *
     * @param image an image of a drawn sprite
     * @return the frames the image draws, or {@code null} for its installed graphics
     */
    default @Nullable ScrImageSheet findImageSheet(@NotNull SpriteImage image) {
        return null;
    }

    /**
     * Finds the HD graphics a sprite image draws instead of its installed anim, in the HD and HD2 graphics; the SD graphics keep
     * {@link #findImageSheet}. Selection circles, health bars and the selection tests keep the installed graphics.
     *
     * @param image an image of a drawn sprite
     * @return the anims the image draws, or {@code null} for its installed anim
     */
    default @Nullable ScrImageAnimation findImageAnimation(@NotNull SpriteImage image) {
        return null;
    }

    /**
     * Finds the image type whose installed graphics a sprite image draws instead of its own, in every graphics: its GRP, its anims, their frame
     * placement and lights. A sheet or anim of the image itself ({@link #findImageSheet}, {@link #findImageAnimation}) is drawn instead.
     *
     * @param image an image of a drawn sprite
     * @return the image type, or {@code -1} for the image's own
     */
    default int findImageTypeId(@NotNull SpriteImage image) {
        return -1;
    }

    /**
     * Finds the frame a sprite image draws instead of its own drawn frame, in its installed graphics or in its sheet ({@link #findImageSheet}).
     *
     * @param image an image of a drawn sprite
     * @return the frame index, or {@code -1} for the image's own frame
     */
    default int findImageFrame(@NotNull SpriteImage image) {
        return -1;
    }

    /**
     * Finds the draw function a sprite image draws with instead of its own ({@link SpriteImage#getModifier()}).
     *
     * @param image an image of a drawn sprite
     * @return the draw function, or {@code -1} for the image's own
     */
    default int findImageDrawFunction(@NotNull SpriteImage image) {
        return -1;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one: {@value TerrainTileset#TILE_SIZE} by
     * {@value TerrainTileset#TILE_SIZE} palette indices, rows from the top. The same array is returned while the picture is unchanged.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the palette indices, or {@code null} for the installed picture
     */
    default byte @Nullable [] findTerrainTile(int megatile) {
        return null;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one in the HD and HD2 graphics: a picture of any size, stretched over
     * the tile with linear filtering and drawn with its alpha over the installed HD tile, in place of the picture of {@link #findTerrainTile}. The
     * SD graphics keep {@link #findTerrainTile}. The same instance is returned while the picture is unchanged.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the picture, or {@code null} for the picture of {@link #findTerrainTile} or the installed one
     */
    default @Nullable Picture findTerrainTilePicture(int megatile) {
        return null;
    }

    /**
     * Finds the fog level the world view draws explored tiles that are not visible at, in place of the native level, half of the visible level
     * ({@link GameContext#getVisibleFogLevel()}): {@code 0} draws them black as unexplored tiles, and the visible level draws them as visible
     * tiles. Only the world view changes: the tile flags, the vision, the minimap and the game state stay the same. The client reads the level
     * each drawn frame.
     *
     * @return the level, {@code 0} to {@code 255}, or {@code -1} for the native level
     */
    default int findExploredFogLevel() {
        return -1;
    }

    /**
     * Finds the picture the plugin draws over the game screen and its console.
     *
     * @return the overlay, or {@code null} for none
     */
    default @Nullable ScrScreenOverlay findScreenOverlay() {
        return null;
    }

    /**
     * @return {@code true} if the console is not drawn, {@code false} if it is
     */
    default boolean isConsoleHidden() {
        return false;
    }

    /**
     * Tells whether the console covers no rows of the game screen, which makes the play view the whole game screen height: the selection box,
     * the captured pointer, the camera's scroll range and jumps and the Center View centering reach the bottom edge, and the art of a hidden
     * console takes no press. The client asks every frame; by default the play view is the whole height while the console is hidden
     * ({@link #isConsoleHidden}) or the plugin's placement hides the console art ({@link ScrConsolePlacement#isArtHidden}).
     *
     * @return {@code true} if the play view is the whole game screen height, {@code false} for the play view above the console
     */
    default boolean isPlayViewFullHeight() {
        if (this.isConsoleHidden()) {
            return true;
        }

        ScrConsolePlacement placement = this.findConsolePlacement();

        return placement != null && placement.isArtHidden();
    }

    /**
     * Finds the resource icons the console draws instead of its installed ones: an indexed sheet whose frames the resource icon frames select,
     * {@code 0} minerals, {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss. Each frame is drawn at
     * its offset in the frame box from the icon's place. The same sheet is returned while the icons are unchanged.
     *
     * @return the indexed sheet, or {@code null} for the installed icons
     */
    default @Nullable SpriteSheet findResourceIcons() {
        return null;
    }

    /**
     * Finds how the plugin places the console: moved dialogs, the shown console pixels and the dialog pictures.
     *
     * @return the placement, or {@code null} for the installed console
     */
    default @Nullable ScrConsolePlacement findConsolePlacement() {
        return null;
    }

    /**
     * Finds the picture the console draws instead of an installed art file of the shown race console: stretched over the installed file's place
     * and size. The console is hit where a drawn frame picture ({@link ScrConsoleArt#CONSOLE} with the SD graphics, the three pieces with the HD
     * and HD2 graphics) is not transparent. A replaced frame picture of the shown graphics is drawn whole even when a placement shows only some
     * console pixels ({@link ScrConsolePlacement#isMasked}); the placement still limits the dialogs. The same picture is returned while the art
     * is unchanged.
     *
     * @param art the art file
     * @return the picture, or {@code null} for the installed file
     */
    default @Nullable Picture findConsoleArt(@NotNull ScrConsoleArt art) {
        return null;
    }

    /**
     * Finds the picture the console draws for a resource icon instead of its installed icon and of the frame of {@link #findResourceIcons}: fitted
     * into the installed icon's box. The same picture is returned while the icon is unchanged. The icon frames are {@code 0} minerals,
     * {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss.
     *
     * @param icon the resource icon frame
     * @return the picture, or {@code null} for the other icons
     */
    default @Nullable Picture findResourceIconPicture(int icon) {
        return null;
    }

    /**
     * Finds the sound file a played game sound plays instead of its sound table entry ({@link UnitSounds}): a WAVE or Ogg Vorbis file on the
     * map sound channels, at the volume of its position. The sound ids from {@value SfxdataDat#SOUND_COUNT} up have no table entry and are free
     * for plugins; they fade to silence outside the screen. The same array is returned while the sound is unchanged.
     *
     * @param soundId the sound id of a played game sound
     * @return the sound file, or {@code null} for the sound table entry
     */
    default byte @Nullable [] findSoundFile(int soundId) {
        return null;
    }

    /**
     * Finds the shapes, texts and pictures the plugin draws over the game in the frame being drawn. The client draws the list of every plugin, in
     * extension order, at the real resolution: the {@link ScrDrawList.Space#WORLD} commands above the units and below the console, the
     * {@link ScrDrawList.Space#MINIMAP} commands above the minimap, and the {@link ScrDrawList.Space#SCREEN} commands above the console, below
     * the game menus; the {@link ScrDrawList.Space#GROUND} commands above the terrain and below the units, at the resolution of the world view.
     * The client reads the list while it draws and keeps nothing of it but the uploaded pictures, so the plugin may refill the same list for
     * the next frame.
     *
     * @return the list, or {@code null} for none
     */
    default @Nullable ScrDrawList findDrawList() {
        return null;
    }

    /**
     * Finds the game message an executed pause or resume shows instead of the native one ({@code strPAUSED_sd} or {@code strRESUMED_s}): a pause
     * and resume of a Pause or Resume command, and a resume by the game's pause rule ({@link PauseNotice#isAutomatic()}). The plugins are asked in
     * extension order until one returns a text.
     *
     * @param notice     the executed pause or resume
     * @param playerName the name of the player whose command executed, empty for an observer and a resume by the rule
     * @param target     the text language of the client
     * @return the message, or {@code null} for the native one
     */
    default @Nullable String findPauseNoticeText(@NotNull PauseNotice notice, @NotNull String playerName, @NotNull Locale target) {
        return null;
    }

    /**
     * Finds the policy of the network game's waiting dialog countdown instead of the transport's own policy (the native policy
     * {@link NativeWaitPolicy} on a LAN game). A live network game asks once, when its session starts, and sets the policy of the first plugin in
     * extension order that returns one on its transport's waiting state ({@link WaitingState#setWaitPolicy}). The policy changes only the local
     * countdown, nothing in the turns.
     *
     * @return the policy, or {@code null} for the transport's own policy
     */
    default @Nullable WaitPolicy findWaitPolicy() {
        return null;
    }

    /**
     * Finds the line the waiting-for-players dialog shows for an awaited player instead of the native line, the player's name. The client asks
     * for every shown line while the dialog is open; the plugins are asked in extension order until one returns a text.
     *
     * @param name            the player's name
     * @param connectionState the state of the connection to the player
     * @param target          the text language of the client
     * @return the line, or {@code null} for the player's name
     */
    default @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull ConnectionState connectionState, @NotNull Locale target) {
        return null;
    }

    /**
     * Called when the local player presses a control of the waiting-for-players dialog ({@code timeout}) other than its Drop Players button, for
     * example a button a mod adds to the dialog through its resources. The plugins see a press in extension order until one consumes it.
     *
     * @param control   the control ID
     * @param requester the network actions of the local player
     * @return {@code true} if the plugin consumed the press, which then reaches no later plugin, {@code false} otherwise
     */
    default boolean onWaitDialogPress(int control, @NotNull ScrNetworkRequester requester) {
        return false;
    }
}
