package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.game.presentation.ScrSoundValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays the sounds of an SC:R game on the client through its {@link ClientSoundPlayback} ({@link ClientSoundPlayback#playEvent}), as the
 * {@link SoundPlayer} of the engine {@link SoundEffectListener}, which hands it each sound of the game at the client's play step.
 * <p>
 * A sound plays by the native values the game took when it raised it ({@link ScrSoundValues}): its sound id, an entry of the sound table or a
 * sound past it that a game plugin gives, and its voice, which the speech channel rule compares.
 * <p>
 * The client mutes the player for the frames it presents without sound ({@link #setAudible}), such as the frames of an unpaced fast forward;
 * the frames it does not present play no sound by the tick effect journal ({@link TickEffects#setPresenting}).
 */
public final class ScrSoundPlayer implements SoundPlayer {
    private final @NotNull ClientSoundPlayback playback;

    private final @NotNull ScrGameView gameView;
    private final @NotNull ScrPresentation presentation;
    private final @NotNull ClientCamera camera;

    private boolean audible;

    /**
     * Creates a {@link ScrSoundPlayer} instance that plays the sounds it gets.
     *
     * @param playback     the sound playback of the client
     * @param gameView     the game view, whose plugins give sound files
     * @param presentation the presentation state of the game
     * @param camera       the camera used to resolve sound positions
     */
    public ScrSoundPlayer(@NotNull ClientSoundPlayback playback,
                          @NotNull ScrGameView gameView, @NotNull ScrPresentation presentation, @NotNull ClientCamera camera) {
        this.playback = playback;

        this.gameView     = gameView;
        this.presentation = presentation;
        this.camera       = camera;

        this.audible = true;
    }

    /**
     * Sets whether the player plays the sounds it gets, for the frames the client presents without sound.
     *
     * @param audible whether the sounds play
     */
    public void setAudible(boolean audible) {
        this.audible = audible;
    }


    /**
     * Plays a sound a tick raised.
     * <p>
     * Plays nothing while the player is muted. Otherwise plays the sound at its world position by the native values the game took when it raised
     * it: its sound id and its voice.
     *
     * @param effect the sound
     * @return the playback of the sound, or {@code null} if the sound did not start or cannot be stopped
     * @throws IllegalStateException if the sound has no native values
     * @throws NullPointerException  if the game was built without game data
     */
    @Override
    public @Nullable SoundPlayback play(@NotNull SoundEffect effect) {
        if (!this.audible) {
            return null;
        }

        ScrSoundValues values = effect.requireValues(ScrSoundValues.class);

        return this.playback.playEvent(this.gameView, this.presentation, this.camera,
                                       values.getSoundId(), values.getVoice(), effect.getX(), effect.getY());
    }
}
