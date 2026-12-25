package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.scr.content.ScrContentIds;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Raises the sounds the simulation plays at a unit or at a map position and holds the sounds raised since they were last dropped: the sound
 * effects of an SC:R game, which the game registers as its system ({@link SoundEffects#KEY}), where the engine {@link SoundEffectListener} takes
 * them after each tick.
 * <p>
 * A unit sound and a sprite's sound at a position ({@link #playAt}) play only where the local view sees them; a sound at a position without a
 * source ({@link #playAtPosition}) and a sound without position ({@link #playWithoutPosition}) always play. Each held sound keeps the entity
 * that raised it, if it has one (the {@link Unit} of a unit sound, the {@link Sprite} of a sprite's sound at a position), its sound type, its
 * position and its native values, taken when it is raised ({@link ScrSoundValues}): its sound id and its voice, the type of a source unit then.
 * A sound id of the sound table has the sound type of its entry ({@link ScrNativeIds#soundOf}); any other id, a sound of a game plugin, has a
 * sound type of its own in the game, the same for every sound of that id. The client applies channel, volume and timing rules.
 * Callers choose random sounds through the synchronized random source; this system draws no random number. The held sounds are output of the
 * tick, not game state: they are neither hashed nor snapshotted.
 * <p>
 * Lifecycle: the replay session drops the held sounds before each loop's commands ({@link ReplaySession#prepare}), the sound listener after each
 * tick and setup tick it submits them, and the image preview ({@link ImageScriptPreview}) before each of its steps.
 */
public final class UnitSounds implements SoundEffects {
    /**
     * The sound race index for a unit type without a race group flag.
     */
    public static final int RACE_NONE = 3;

    /**
     * The sound race index of a Zerg unit type.
     */
    private static final int RACE_ZERG = 0;
    /**
     * The sound race index of a Terran unit type.
     */
    private static final int RACE_TERRAN = 1;
    /**
     * The sound race index of a Protoss unit type.
     */
    private static final int RACE_PROTOSS = 2;

    /**
     * The mask of a position WORD.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The sound id that plays nothing at a map position.
     */
    private static final int SILENT_SOUND = 0;

    /**
     * The initial capacity of the held sounds.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * The name of the sound type of a game plugin's sound, before its id.
     */
    private static final @NotNull String PLUGIN_SOUND_NAME = "plugin sound ";

    /**
     * One held sound: the entity that raised it, if it has one, its sound type, its position and its native values.
     */
    private static final class HeldSound {
        private final @Nullable Entity source;
        private final @NotNull SoundType sound;

        private final int positionX;
        private final int positionY;

        private final @NotNull ScrSoundValues values;

        /**
         * Creates a {@link HeldSound} instance.
         *
         * @param source    the entity that raised the sound, or {@code null} for a sound without a source
         * @param sound     the sound type
         * @param positionX the horizontal position of the sound
         * @param positionY the vertical position of the sound
         * @param values    the native values taken when the sound was raised
         */
        private HeldSound(@Nullable Entity source, @NotNull SoundType sound, int positionX, int positionY, @NotNull ScrSoundValues values) {
            this.source = source;
            this.sound  = sound;

            this.positionX = positionX;
            this.positionY = positionY;

            this.values = values;
        }
    }


    /**
     * Creates a {@link SoundType} instance for a game plugin's sound.
     *
     * @param soundId the sound id past the sound table
     * @return the created {@link SoundType} instance
     */
    private static @NotNull SoundType createPluginSound(@NotNull Integer soundId) {
        return new SoundType(ScrContentIds.of(PLUGIN_SOUND_NAME + soundId));
    }


    private final @NotNull Game game;

    private final @NotNull FrameEventBuffer<HeldSound> sounds;

    private final @NotNull Map<Integer, SoundType> pluginSounds;

    /**
     * Creates a {@link UnitSounds} instance for one game, without held sounds.
     *
     * @param game the game this system belongs to
     */
    public UnitSounds(@NotNull Game game) {
        this.game = game;

        this.sounds = FrameEventBuffer.createAppending(INITIAL_CAPACITY);

        this.pluginSounds = new HashMap<>();
    }

    /**
     * @param unit the unit
     * @return the sound race index of the first StarEdit group flag in Zerg, Terran, Protoss order, or {@link #RACE_NONE}
     * @throws NullPointerException if the world was built without game data
     */
    public int getRace(@NotNull Unit unit) {
        int flags = this.game.requireGameData().getUnitTypes().getGroupFlags(unit.getUnitId());

        if ((flags & UnitGroupFlags.ZERG) != 0) {
            return RACE_ZERG;
        }

        if ((flags & UnitGroupFlags.TERRAN) != 0) {
            return RACE_TERRAN;
        }

        return (flags & UnitGroupFlags.PROTOSS) != 0 ? RACE_PROTOSS : RACE_NONE;
    }

    /**
     * @return the number of sounds held
     */
    @Override
    public int getCount() {
        return this.sounds.getCount();
    }

    /**
     * Returns the entity a held sound plays at.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the entity, or {@code null} for a sound without a source
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @Nullable Entity getSource(int index) {
        return this.sounds.get(index).source;
    }

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @NotNull SoundType getSound(int index) {
        return this.sounds.get(index).sound;
    }

    /**
     * Returns the world x of a held sound in world units, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public int getX(int index) {
        return this.sounds.get(index).positionX;
    }

    /**
     * Returns the world y of a held sound in world units, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public int getY(int index) {
        return this.sounds.get(index).positionY;
    }

    /**
     * Returns the values the game took in the tick that raised a held sound ({@link SoundEffect#findValues}).
     * <p>
     * The values hold the sound id and the voice.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the values
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @NotNull ScrSoundValues getValues(int index) {
        return this.sounds.get(index).values;
    }


    /**
     * Plays a sound at a unit the local view sees: in a replay or observer view a player of the replay vision mask sees its sprite, in a game the
     * local player owns it or a player of the comparison mask sees its sprite. A unit without a sprite plays at the map origin. The unit is the
     * sound's source, and its type the voice of a speech sound.
     *
     * @param soundId the sound id
     * @param unit    the source unit
     */
    public void play(int soundId, @NotNull Unit unit) {
        Sprite sprite = unit.getSpriteOrNull();

        if (sprite != null && !this.isSeen(unit, sprite)) {
            return;
        }

        this.add(soundId, unit, sprite == null ? 0 : sprite.getX(), sprite == null ? 0 : sprite.getY());
    }

    /**
     * Plays a sound at a map position inside the map that the local view does not hide ({@link LocalVision#isTileHidden}). Sound {@code 0} plays
     * nothing. The sound has no voice: its source is the sprite that raised it, not a unit.
     *
     * @param soundId   the sound id
     * @param source    the sprite that raised the sound
     * @param positionX the horizontal position WORD in map pixels
     * @param positionY the vertical position WORD in map pixels
     */
    public void playAt(int soundId, @NotNull Sprite source, int positionX, int positionY) {
        GameMap map = this.game.getMap();

        if (soundId == SILENT_SOUND ||
            (positionX & WORD_MASK) >= map.getWidth() * TerrainTileset.TILE_SIZE ||
            (positionY & WORD_MASK) >= map.getHeight() * TerrainTileset.TILE_SIZE) {
            return;
        }

        if (map.hasTileFlags() && this.game.getLocalVision().isTileHidden(map.getTileFlagsAtPosition(positionX, positionY))) {
            return;
        }

        this.add(soundId, source, positionX, positionY);
    }

    /**
     * Plays a sound at a map position without a source, whatever the local view sees: any sound id, {@code 0} included, at any position, outside
     * the map included. The sound has no voice.
     *
     * @param soundId   the sound id
     * @param positionX the horizontal position in map pixels
     * @param positionY the vertical position in map pixels
     */
    public void playAtPosition(int soundId, int positionX, int positionY) {
        this.add(soundId, null, positionX, positionY);
    }

    /**
     * Plays a sound without position, at the map origin, whatever the local view sees. The type of a source unit is the voice of the sound.
     *
     * @param soundId the sound id
     * @param source  the entity that raised the sound
     */
    public void playWithoutPosition(int soundId, @NotNull Entity source) {
        this.add(soundId, source, 0, 0);
    }

    /**
     * Plays a sound at an animated entity.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     * @throws IllegalArgumentException if the game's content did not register the sound type, or the entity is no unit, sprite or image
     * @throws IllegalStateException    if the entity is an image without sprite
     */
    @Override
    public void playSound(@NotNull Animated animated, @NotNull SoundType sound) {
        int soundId = ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), sound);
        Entity entity = animated.getEntity();

        if (entity instanceof Unit unit) {
            this.play(soundId, unit);

            return;
        }

        Sprite sprite;

        if (entity instanceof Sprite source) {
            sprite = source;
        } else if (entity instanceof SpriteImage image) {
            sprite = image.requireSprite();
        } else {
            throw Exceptions.newIllegalArgumentException("The entity {0} has no sprite to play a sound at.", entity);
        }

        this.playAt(soundId, sprite, sprite.getX(), sprite.getY());
    }

    /**
     * Drops every held sound.
     */
    @Override
    public void clear() {
        this.sounds.clear();
    }

    /**
     * Holds a sound with the native values taken now: its sound id and the type of a source unit as its voice.
     *
     * @param soundId   the sound id
     * @param source    the entity that raised the sound, or {@code null} for a sound without a source
     * @param positionX the horizontal position of the sound
     * @param positionY the vertical position of the sound
     */
    private void add(int soundId, @Nullable Entity source, int positionX, int positionY) {
        int voice = source instanceof Unit unit ? unit.getUnitId() : ScrUnitIds.NONE;

        this.sounds.add(new HeldSound(source, this.getSoundType(soundId), positionX, positionY, new ScrSoundValues(soundId, voice)));
    }

    /**
     * Returns the sound type of a sound id: the type of its sound table entry, or the game's own type of a game plugin's sound past the table.
     *
     * @param soundId the sound id
     * @return the sound type
     */
    private @NotNull SoundType getSoundType(int soundId) {
        SoundType entry = ScrNativeIds.soundOf(soundId);

        return entry != null ? entry : this.pluginSounds.computeIfAbsent(soundId, UnitSounds::createPluginSound);
    }

    private boolean isSeen(@NotNull Unit unit, @NotNull Sprite sprite) {
        LocalVision vision = this.game.getLocalVision();
        int visibility = sprite.getVisibilityFlags() & LocalVision.ALL_PLAYERS;

        if (vision.isReplayOrObserver()) {
            return (visibility & vision.getReplayMask()) != 0;
        }

        UnitCreationContext context = this.game.getUnitSystem().getUnitCreationContext();

        if (context != null && unit.getOwnerIndex() == context.getLocalPlayer()) {
            return true;
        }

        return (visibility & vision.getComparisonMask()) != 0;
    }
}
