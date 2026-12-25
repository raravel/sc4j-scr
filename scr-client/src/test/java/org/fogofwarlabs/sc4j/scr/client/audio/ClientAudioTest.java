package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link ClientAudio} creates its music and sound effects buses on the mixer at full gain, and that its volumes over the client's
 * options follow their own options with the gains of the same {@link SoundSettings}.
 */
final class ClientAudioTest {
    private static final float DELTA = 1e-6f;
    private static final float HALF_GAIN = 0.5f;

    @Test
    void client_audio_creates_its_buses_on_the_mixer_at_full_gain() {
        FixedVolume music = new FixedVolume(HALF_GAIN);
        FixedVolume effects = new FixedVolume(HALF_GAIN);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L))) {
            ClientAudio audio = new ClientAudio(mixer, new LwjglPlatform(VideoDecoder.NONE).getSoundDecoder(), music, effects);

            Assertions.assertSame(mixer.getMasterBus(), audio.getMasterBus());
            Assertions.assertNotSame(audio.getMusicBus(), audio.getEffectsBus());
            Assertions.assertEquals(1.0f, audio.getMusicBus().getGain(), DELTA, "the music player sets the music gain");
            Assertions.assertEquals(1.0f, audio.getEffectsBus().getGain(), DELTA, "the engine client binds the sound effects volume");
            Assertions.assertSame(music, audio.getMusicVolume());
            Assertions.assertSame(effects, audio.getEffectsVolume());
        }
    }

    @Test
    void client_audio_volumes_follow_their_options_with_the_gains_of_sound_settings() throws SettingValuesException {
        int[] volumes = {0, 1, SoundSettings.DEFAULT_MUSIC_VOLUME, SoundSettings.DEFAULT_SOUND_EFFECTS_VOLUME, SoundSettings.MAXIMUM_VOLUME};
        SettingValues options = SettingValues.ofDefaults(ScrOptions.SCHEMA);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L))) {
            ClientAudio audio = new ClientAudio(mixer, new LwjglPlatform(VideoDecoder.NONE).getSoundDecoder(), options);
            VolumeSource music = audio.getMusicVolume();
            VolumeSource effects = audio.getEffectsVolume();

            Assertions.assertEquals(ClientAudio.getGain(SoundSettings.DEFAULT_MUSIC_VOLUME), music.getGain(), DELTA, "default music");
            Assertions.assertEquals(new SoundSettings().getSoundEffectsGain(), effects.getGain(), DELTA, "default sound effects");

            for (int volume : volumes) {
                for (boolean enabled : new boolean[]{true, false}) {
                    SoundSettings settings = new SoundSettings();
                    int musicVolume = SoundSettings.MAXIMUM_VOLUME - volume;
                    String values = "sound effects volume " + volume + ", enabled " + enabled;

                    settings.setSoundEffectsVolume(volume);
                    settings.setSoundEffectsEnabled(enabled);

                    // Sets the music options to other values than the sound effects options.
                    options.set(ScrOptions.MUSIC_VOLUME, musicVolume);
                    options.set(ScrOptions.MUSIC_ENABLED, !enabled);
                    options.set(ScrOptions.SOUND_EFFECTS_VOLUME, volume);
                    options.set(ScrOptions.SOUND_EFFECTS_ENABLED, enabled);

                    Assertions.assertEquals(enabled ? 0.0f : ClientAudio.getGain(musicVolume), music.getGain(), DELTA, values);
                    Assertions.assertEquals(settings.getSoundEffectsGain(), effects.getGain(), DELTA, values);
                    Assertions.assertEquals(settings.isSoundEffectsAudible(), effects.getGain() > 0.0f, values);
                }
            }
        }
    }
}
