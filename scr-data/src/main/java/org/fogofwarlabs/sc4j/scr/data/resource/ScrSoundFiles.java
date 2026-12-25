package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.data.type.ScrSoundTypeView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Reads the installed sound files of the sound types. The file name of a sound type is a string of {@code arr/sfxdata.tbl}, which the resource
 * provider loads. The file is read through the sound path resolver of the locale and audio set ({@link #setPaths}), or, without a resolver, as
 * the provider's raw file below the {@code sound} folder.
 */
public final class ScrSoundFiles {
    private static final @NotNull ResourceKey FILE_NAMES = ScrResourceKeys.ofTable("arr/sfxdata.tbl");
    private static final @NotNull String SOUND_FOLDER = "sound/";

    private final @NotNull ResourceProvider resources;

    private @Nullable SoundPathResolver paths;

    /**
     * Creates a {@link ScrSoundFiles} instance that reads the files below the {@code sound} folder until a resolver is set.
     *
     * @param resources the resource provider of the installed data, such as the {@link ScrResourceProvider}
     */
    public ScrSoundFiles(@NotNull ResourceProvider resources) {
        this.resources = resources;

        this.paths = null;
    }

    /**
     * Sets the resolver of the sound files' paths, for example after the locale or the audio set changed.
     *
     * @param paths the resolver, or {@code null} for the files below the {@code sound} folder
     */
    public void setPaths(@Nullable SoundPathResolver paths) {
        this.paths = paths;
    }

    /**
     * Reads the file of a sound type.
     *
     * @param sounds  the sound types, which give the file name index of a sound
     * @param soundId the sound type ID
     * @return the file contents
     * @throws IOException if the ID or its file name index is invalid, or the file cannot be read
     */
    public byte @NotNull [] read(@NotNull ScrSoundTypeView sounds, int soundId) throws IOException {
        if (soundId < 0 || soundId >= SfxdataDat.SOUND_COUNT) {
            throw Exceptions.newIOException("Invalid sound identifier: {0}", soundId);
        }

        StringTable names = this.resources.load(ResourceTypes.STRING_TABLE, FILE_NAMES);
        int nameIndex = sounds.getFile(soundId) - 1;

        if (nameIndex < 0 || nameIndex >= names.getSize()) {
            throw Exceptions.newIOException("Invalid sound filename index: {0}", nameIndex);
        }

        String name = names.get(nameIndex);
        SoundPathResolver resolver = this.paths;

        if (resolver != null) {
            return resolver.read(name);
        }

        ResourceKey file = ScrResourceKeys.ofFile(SOUND_FOLDER + name.replace('\\', '/'));

        return this.resources.load(ResourceTypes.FILE, file).getContents();
    }
}
