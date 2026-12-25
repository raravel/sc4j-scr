package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;

/**
 * Requests the pause and the resume of the game menu for the local player of a live game. The Pause and Resume commands go into the outgoing
 * turn and run in the turn on every machine, where the game's pause rule decides them ({@link PauseRule}). With the native rule a Pause command
 * pauses only a running game whose sender may pause: any player in a single-player game, a human player with pauses left in a network game, and the
 * pause uses one of them. A live game supplies its requester when its session starts ({@link InterfaceLink#getPauseRequester()}); a replay has
 * none. The methods run on the thread that runs and draws the game.
 */
public interface ScrPauseRequester {
    /**
     * Queues a Pause command while the game is running.
     */
    void requestPause();

    /**
     * Queues a Resume command while the game is paused.
     */
    void requestResume();
}
