package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;

/**
 * A kind of the local player's camera input that a game plugin can block ({@link ScrGamePlugin#isCameraInputBlocked}). A blocked input does not
 * move the camera; the trigger camera moves, the plugins' own moves ({@link LocalView#moveScreen}) and zooms ({@link ScrCameraZoom#setZoom}) and
 * the camera placement at the game start still do.
 */
public enum ScrCameraInput {
    /**
     * The edge scroll, the pointer at an edge of the game screen, and the client's drag panning.
     */
    EDGE_SCROLL,
    /**
     * The key scroll: the held arrow, keypad, Home, End, Page Up and Page Down keys.
     */
    KEY_SCROLL,
    /**
     * The minimap camera moves: a press or a drag on the minimap that moves the screen. Minimap orders, targets and pings still work.
     */
    MINIMAP,
    /**
     * The camera jumps of keys and clicks: the stored screen positions, the last alert, the centering on the active unit, the centering on a
     * control group and the portrait click. Storing screen positions and recalling control groups still work.
     */
    HOTKEYS,
    /**
     * The client's zoom: the wheel zoom, the zoom commands and the zoom reset key.
     */
    ZOOM
}
