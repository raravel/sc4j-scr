package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.jetbrains.annotations.NotNull;

/**
 * Gives a volume whose gain never changes; its listeners hear nothing.
 */
public final class FixedVolume implements VolumeSource {
    /**
     * The full volume, gain {@code 1}.
     */
    public static final @NotNull FixedVolume FULL = new FixedVolume(1.0f);

    /**
     * Creates a {@link ClientAudio} instance of a test on a mixer and a decoder, with the full music and sound effects volumes.
     *
     * @param mixer   the test's mixer
     * @param decoder the decoder of the sound files
     * @return the created {@link ClientAudio} instance
     */
    public static @NotNull ClientAudio createFullAudio(@NotNull AudioMixer mixer, @NotNull SoundDecoder decoder) {
        return new ClientAudio(mixer, decoder, FULL, FULL);
    }

    private final float gain;

    /**
     * Creates a {@link FixedVolume} instance.
     *
     * @param gain the gain from {@code 0} (silent) to {@code 1} (full)
     */
    public FixedVolume(float gain) {
        this.gain = gain;
    }

    /**
     * @return the gain of the volume from {@code 0} (silent) to {@code 1} (full)
     */
    @Override
    public float getGain() {
        return this.gain;
    }


    /**
     * Adds a listener of the gain's changes, called after the listeners added before it.
     * <p>
     * Does nothing: the gain never changes.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull Listener listener) {
    }

    /**
     * Removes a listener of the gain's changes.
     * <p>
     * Does nothing.
     *
     * @param listener the listener
     */
    @Override
    public void removeListener(@NotNull Listener listener) {
    }
}
