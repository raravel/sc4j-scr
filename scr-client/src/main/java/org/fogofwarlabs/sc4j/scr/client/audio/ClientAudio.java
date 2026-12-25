package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.SettingVolume;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioBus;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the SC:R mixer groups on the engine client's {@link AudioMixer} and the volumes the user sets for them: the master bus (every sound;
 * cinematic audio plays on it alone), the music bus and the sound effects bus (game, interface, glue and trigger sounds). Percentage volumes
 * become linear gains within a group. The mixer is the engine client's ({@link SceneClient#getAudio()}), one device for the engine and the
 * client, which the client shell closes; the engine client sets the master gain from its sound volume and the audio fade the client sets
 * ({@link SceneClient#setAudioFade}).
 * <p>
 * The sound effects bus follows its volume once the engine client binds it ({@link SceneClient#bindVolume(AudioBus, VolumeSource)}), the music
 * bus follows its volume through the music player ({@link Music}), both from their gain at the start, before any sound plays.
 */
public final class ClientAudio {
    /**
     * The highest volume of a sound; it plays at gain {@code 1}.
     */
    public static final int MAXIMUM_VOLUME = 100;

    /**
     * Returns the gain a sound of a volume plays at within its group.
     *
     * @param volume the volume from {@code 0} to {@code 100}
     * @return the linear gain {@code volume / 100}
     */
    public static float getGain(int volume) {
        return Math.clamp(volume, 0, MAXIMUM_VOLUME) / (float) MAXIMUM_VOLUME;
    }


    private final @NotNull AudioMixer mixer;
    private final @NotNull SoundDecoder decoder;

    private final @NotNull AudioBus musicBus;
    private final @NotNull AudioBus effectsBus;

    private final @NotNull VolumeSource musicVolume;
    private final @NotNull VolumeSource effectsVolume;

    /**
     * Creates a {@link ClientAudio} instance with the music and sound effect buses on a mixer, which stays its owner's, and the volumes of the
     * client's options: the music volume ({@link ScrOptions#MUSIC_VOLUME}) silenced by the music switch ({@link ScrOptions#MUSIC_ENABLED}),
     * and the sound effects volume ({@link ScrOptions#SOUND_EFFECTS_VOLUME}) silenced by the sound effects switch
     * ({@link ScrOptions#SOUND_EFFECTS_ENABLED}).
     *
     * @param mixer   the mixer: the engine client's, or a test's own
     * @param decoder the decoder of the sound files (WAVE, Ogg Vorbis), the client platform's
     * @param options the client's options, of {@link ScrOptions#SCHEMA}
     * @throws IllegalArgumentException if the options have no volume or switch option of the music or the sound effects
     */
    public ClientAudio(@NotNull AudioMixer mixer, @NotNull SoundDecoder decoder, @NotNull SettingValues options) {
        this(mixer, decoder,
             new SettingVolume(options, ScrOptions.MUSIC_VOLUME, ScrOptions.MUSIC_ENABLED),
             new SettingVolume(options, ScrOptions.SOUND_EFFECTS_VOLUME, ScrOptions.SOUND_EFFECTS_ENABLED));
    }

    /**
     * Creates a {@link ClientAudio} instance with the music and sound effect buses on a mixer, which stays its owner's, and their volumes.
     *
     * @param mixer         the mixer: the engine client's, or a test's own
     * @param decoder       the decoder of the sound files (WAVE, Ogg Vorbis), the client platform's
     * @param musicVolume   the music volume, which the music follows
     * @param effectsVolume the sound effects volume, which the engine client binds the sound effects bus to
     */
    public ClientAudio(@NotNull AudioMixer mixer, @NotNull SoundDecoder decoder,
                       @NotNull VolumeSource musicVolume, @NotNull VolumeSource effectsVolume) {
        this.mixer   = mixer;
        this.decoder = decoder;

        this.musicBus   = mixer.createBus();
        this.effectsBus = mixer.createBus();

        this.musicVolume   = musicVolume;
        this.effectsVolume = effectsVolume;
    }

    /**
     * @return the mixer
     */
    public @NotNull AudioMixer getMixer() {
        return this.mixer;
    }

    /**
     * @return the decoder of the sound files (WAVE, Ogg Vorbis), the client platform's
     */
    public @NotNull SoundDecoder getSoundDecoder() {
        return this.decoder;
    }

    /**
     * @return the master bus: every sound, and alone the cinematic audio; the engine client sets its gain (the sound volume times the audio fade)
     */
    public @NotNull AudioBus getMasterBus() {
        return this.mixer.getMasterBus();
    }

    /**
     * @return the music bus
     */
    public @NotNull AudioBus getMusicBus() {
        return this.musicBus;
    }

    /**
     * @return the sound effects bus: game, interface, glue and trigger sounds
     */
    public @NotNull AudioBus getEffectsBus() {
        return this.effectsBus;
    }

    /**
     * @return the music volume, which the music follows ({@link Music})
     */
    public @NotNull VolumeSource getMusicVolume() {
        return this.musicVolume;
    }

    /**
     * @return the sound effects volume, which the engine client binds the sound effects bus to ({@link SceneClient#bindVolume(AudioBus, VolumeSource)})
     */
    public @NotNull VolumeSource getEffectsVolume() {
        return this.effectsVolume;
    }
}
