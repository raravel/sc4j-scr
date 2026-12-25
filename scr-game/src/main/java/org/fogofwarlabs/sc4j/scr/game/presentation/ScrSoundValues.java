package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;

/**
 * Holds the native values of one sound an SC:R game raised, taken when the game raised it ({@link UnitSounds}): its sound id and its voice. The
 * client's sound player reads them from the sound ({@link SoundEffect#findValues}). A sound id names an entry of the sound table; the ids from
 * {@value SfxdataDat#SOUND_COUNT} up name sounds of the game plugins ({@link ScrGamePlugin#findSoundFile}). The voice, which the speech channel
 * rule compares, is the type of the source unit when the sound was raised, or {@link ScrUnitIds#NONE} for a source that is no unit.
 */
public final class ScrSoundValues {
    private final int soundId;
    private final int voice;

    /**
     * Creates a {@link ScrSoundValues} instance.
     *
     * @param soundId the sound id
     * @param voice   the type of the source unit when the sound was raised, or {@link ScrUnitIds#NONE} for a source that is no unit
     */
    public ScrSoundValues(int soundId, int voice) {
        this.soundId = soundId;
        this.voice   = voice;
    }

    /**
     * @return the sound id: an entry of the sound table, or a sound of a game plugin past it
     */
    public int getSoundId() {
        return this.soundId;
    }

    /**
     * @return the voice: the type of the source unit when the sound was raised, or {@link ScrUnitIds#NONE} for a source that is no unit
     */
    public int getVoice() {
        return this.voice;
    }
}
