package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;

/**
 * Names why a game ended before its own end: the session runs no further frame of that game.
 */
public enum GameEnd {
    /**
     * A trigger accessed an EUD address the game does not serve ({@link ScrTriggerContext#hasEudFailure()}): the frame of
     * the access completes and the game takes no further frame; the viewer ends the session once its error notice closes.
     */
    EUD_FAILURE,
    /**
     * A Restart Game command ran outside a network session ({@link Game#end(GameEnd)}): the commands and the turn step of its game
     * loop complete, and the frame does not run. Replay playback ends at that frame.
     */
    RESTART,
    /**
     * The local participant left the network session of the game (its own leave, or a drop by the others): the turn step whose receive
     * found the departure runs no command, and the game takes no further frame.
     */
    LEFT_NETWORK
}
