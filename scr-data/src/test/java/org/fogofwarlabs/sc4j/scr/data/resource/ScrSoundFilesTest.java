package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.data.type.ScrSoundTypeView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Checks the installed sound files that {@link ScrSoundFiles} reads for the sound types, with and without an audio set resolver.
 */
@RequiresInstallation
final class ScrSoundFilesTest {
    /**
     * The sound whose classic and remastered files differ ({@code Misc\Buzz.wav}).
     */
    private static final int BUZZ_SOUND = 2;
    private static final @NotNull String LOCALE = "enUS";
    private static final @NotNull String RIFF_TAG = "RIFF";
    private static final @NotNull String SOUND_TYPES_FILE = "arr/sfxdata.dat";

    /**
     * Reads the installed sound types.
     *
     * @param storage the installed storage
     * @return the sound types
     * @throws IOException if the sound type table cannot be read
     */
    private static @NotNull ScrSoundTypeView readSoundTypes(@NotNull CascStorage storage) throws IOException {
        return SfxdataDat.createTypeTable(SfxdataDat.createSchema().parse(storage.readFile(SOUND_TYPES_FILE)));
    }


    @Test
    void read_should_read_the_file_of_the_sound_type_through_the_resolver_of_the_audio_set() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            ScrSoundTypeView sounds = readSoundTypes(storage);
            ScrSoundFiles files = new ScrSoundFiles(resources);

            byte[] plain = files.read(sounds, BUZZ_SOUND);

            Assertions.assertEquals(RIFF_TAG, new String(plain, 0, RIFF_TAG.length(), StandardCharsets.US_ASCII));

            files.setPaths(resources.createSoundPaths(LOCALE, SoundPathResolver.AudioSet.CLASSIC));

            byte[] classic = files.read(sounds, BUZZ_SOUND);

            files.setPaths(resources.createSoundPaths(LOCALE, SoundPathResolver.AudioSet.REMASTERED));

            byte[] remastered = files.read(sounds, BUZZ_SOUND);

            Assertions.assertFalse(Arrays.equals(classic, remastered), "Classic and remastered Misc\\Buzz.wav are different files.");
        }
    }

    @Test
    void read_should_refuse_an_id_outside_the_sound_types() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrSoundTypeView sounds = readSoundTypes(storage);
            ScrSoundFiles files = new ScrSoundFiles(ScrResourceProvider.borrow(storage));

            Assertions.assertThrows(IOException.class, () -> files.read(sounds, -1));
            Assertions.assertThrows(IOException.class, () -> files.read(sounds, SfxdataDat.SOUND_COUNT));
        }
    }
}
