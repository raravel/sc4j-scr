package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.scr.content.ScrSounds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.data.type.constant.SoundIds;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks which unit, sprite and position sounds play for the local view and how the game's sound effects hold them until they are cleared.
 */
@RequiresInstallation
final class UnitSoundsTest {
    /**
     * The sound the tests play.
     */
    private static final int SOUND = SoundIds.NYDUS_CANAL_TRANSIT;
    /**
     * The sound id that plays nothing at a sprite's position.
     */
    private static final int SILENT_SOUND = 0;
    /**
     * The first sound id past the sound table, a sound of a game plugin.
     */
    private static final int PLUGIN_SOUND = SfxdataDat.SOUND_COUNT;

    /**
     * The vision bit of the player who owns the units.
     */
    private static final int OWNER_BIT = 1 << TwoUnitGameScenario.PLAYER;
    /**
     * The vision bit of the other player.
     */
    private static final int OTHER_BIT = 1 << TwoUnitGameScenario.OTHER_PLAYER;

    /**
     * A position on the test map, on tile {@code (3, 2)}.
     */
    private static final int POSITION_X = 100;
    /**
     * The vertical coordinate of {@link #POSITION_X}.
     */
    private static final int POSITION_Y = 70;
    /**
     * The horizontal tile of {@link #POSITION_X}.
     */
    private static final int TILE_X = 3;
    /**
     * The vertical tile of {@link #POSITION_Y}.
     */
    private static final int TILE_Y = 2;
    /**
     * A horizontal position past the right edge of the {@code 32} tile wide test map.
     */
    private static final int OUTSIDE_POSITION_X = 32 * 32;

    /**
     * The sprite type of the sprite that raises a position sound, which the sound does not depend on.
     */
    private static final int SPRITE_TYPE = 0;
    /**
     * The number of sounds held in order.
     */
    private static final int HELD_SOUND_COUNT = 100;

    private static @Nullable GameData gameData;

    /**
     * An animated entity that only names its entity.
     */
    private static final class EntityAnimated implements Animated {
        private final @NotNull Entity entity;

        private EntityAnimated(@NotNull Entity entity) {
            this.entity = entity;
        }

        /**
         * @return the animated entity
         */
        @Override
        public @NotNull Entity getEntity() {
            return this.entity;
        }

        /**
         * @return the visual type the entity shows, or {@code null} for none
         */
        @Override
        public @Nullable VisualType getVisualType() {
            return null;
        }

        /**
         * @return the frame the entity's visual shows
         */
        @Override
        public int getFrame() {
            return 0;
        }

        /**
         * Shows a frame on the entity's visual. Changes nothing else and draws no random value.
         *
         * @param frame the frame number of the visual
         */
        @Override
        public void showFrame(int frame) {
        }
    }

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            gameData.close();
        }
    }

    private static @NotNull Unit getUnit(@NotNull Game game) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        return pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
    }

    private static @NotNull UnitCreationContext createContext(int localPlayer) {
        return new UnitCreationContext(false, false, false, false, localPlayer);
    }


    @Test
    void a_unit_sound_plays_when_the_local_player_sees_or_owns_the_unit() {
        Game game = TwoUnitGameScenario.createGame(gameData, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_DRONE);
        Unit unit = getUnit(game);
        Sprite sprite = unit.requireSprite();
        UnitSounds sounds = game.getUnitSounds();

        game.getLocalVision().setComparisonMask(OTHER_BIT);
        game.getUnitSystem().setUnitCreationContext(createContext(TwoUnitGameScenario.OTHER_PLAYER));
        sprite.setVisibilityFlags(OWNER_BIT);
        sounds.play(SOUND, unit);

        Assertions.assertEquals(0, sounds.getCount());

        sprite.setVisibilityFlags(OWNER_BIT | OTHER_BIT);
        sounds.play(SOUND, unit);

        Assertions.assertEquals(1, sounds.getCount());
        Assertions.assertEquals(sprite.getX(), sounds.getX(0));
        Assertions.assertSame(unit, sounds.getSource(0));
        Assertions.assertEquals(unit.getUnitId(), sounds.getValues(0).getVoice());

        sounds.clear();
        game.getLocalVision().setComparisonMask(OWNER_BIT);
        game.getUnitSystem().setUnitCreationContext(createContext(TwoUnitGameScenario.PLAYER));
        sprite.setVisibilityFlags(0);
        sounds.play(SOUND, unit);

        Assertions.assertEquals(1, sounds.getCount());
    }

    @Test
    void a_position_sound_plays_on_a_tile_the_local_player_sees_inside_the_map() {
        Game game = TwoUnitGameScenario.createGame(gameData);
        UnitSounds sounds = game.getUnitSounds();
        Sprite source = SpriteScenario.createSprite(SPRITE_TYPE, POSITION_X, POSITION_Y, 0);

        game.getLocalVision().setComparisonMask(OTHER_BIT);
        game.getMap().setTileVisibility(TILE_X, TILE_Y, OTHER_BIT);
        sounds.playAt(SOUND, source, POSITION_X, POSITION_Y);

        Assertions.assertEquals(0, sounds.getCount());

        game.getMap().setTileVisibility(TILE_X, TILE_Y, OWNER_BIT);
        sounds.playAt(SOUND, source, POSITION_X, POSITION_Y);
        sounds.playAt(SOUND, source, OUTSIDE_POSITION_X, POSITION_Y);

        Assertions.assertEquals(1, sounds.getCount());
        Assertions.assertEquals(POSITION_X, sounds.getX(0));
        Assertions.assertEquals(POSITION_Y, sounds.getY(0));
        Assertions.assertSame(source, sounds.getSource(0));
        Assertions.assertEquals(ScrUnitIds.NONE, sounds.getValues(0).getVoice());
    }

    @Test
    void play_at_position_should_hold_any_sound_without_a_source_on_hidden_tiles_and_outside_the_map() {
        Game game = TwoUnitGameScenario.createGame(gameData);
        UnitSounds sounds = game.getUnitSounds();

        game.getLocalVision().setComparisonMask(OTHER_BIT);
        game.getMap().setTileVisibility(TILE_X, TILE_Y, OTHER_BIT);
        sounds.playAtPosition(SOUND, POSITION_X, POSITION_Y);
        sounds.playAtPosition(SILENT_SOUND, OUTSIDE_POSITION_X, POSITION_Y);

        Assertions.assertEquals(2, sounds.getCount());
        Assertions.assertNull(sounds.getSource(0));
        Assertions.assertSame(ScrSounds.NYDUS_CANAL_TRANSIT, sounds.getSound(0));
        Assertions.assertEquals(POSITION_X, sounds.getX(0));
        Assertions.assertEquals(POSITION_Y, sounds.getY(0));
        Assertions.assertEquals(SOUND, sounds.getValues(0).getSoundId());
        Assertions.assertEquals(ScrUnitIds.NONE, sounds.getValues(0).getVoice());
        Assertions.assertNull(sounds.getSource(1));
        Assertions.assertEquals(SILENT_SOUND, sounds.getValues(1).getSoundId());
        Assertions.assertEquals(OUTSIDE_POSITION_X, sounds.getX(1));
    }

    @Test
    void held_sounds_keep_their_order_type_and_native_values_until_cleared() {
        Game game = TwoUnitGameScenario.createGame(gameData);
        UnitSounds sounds = game.getUnitSounds();
        Sprite source = SpriteScenario.createSprite(SPRITE_TYPE, POSITION_X, POSITION_Y, 0);

        for (int soundId = 0; soundId < HELD_SOUND_COUNT; soundId++) {
            sounds.playWithoutPosition(soundId, source);
        }

        Assertions.assertEquals(HELD_SOUND_COUNT, sounds.getCount());

        for (int index = 0; index < HELD_SOUND_COUNT; index++) {
            Assertions.assertEquals(index, sounds.getValues(index).getSoundId());
            Assertions.assertSame(ScrSounds.get(index), sounds.getSound(index));
            Assertions.assertSame(source, sounds.getSource(index));
            Assertions.assertEquals(ScrUnitIds.NONE, sounds.getValues(index).getVoice());
            Assertions.assertEquals(0, sounds.getX(index));
            Assertions.assertEquals(0, sounds.getY(index));
        }

        sounds.clear();

        Assertions.assertEquals(0, sounds.getCount());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> sounds.getValues(0));
    }

    @Test
    void a_plugin_sound_has_a_sound_type_of_its_own_for_each_id() {
        Game game = TwoUnitGameScenario.createGame(gameData);
        UnitSounds sounds = game.getUnitSounds();
        Sprite source = SpriteScenario.createSprite(SPRITE_TYPE, POSITION_X, POSITION_Y, 0);

        sounds.playWithoutPosition(PLUGIN_SOUND, source);
        sounds.playWithoutPosition(PLUGIN_SOUND + 1, source);
        sounds.playWithoutPosition(PLUGIN_SOUND, source);

        SoundType first = sounds.getSound(0);

        Assertions.assertSame(first, sounds.getSound(2));
        Assertions.assertNotSame(first, sounds.getSound(1));
        Assertions.assertFalse(ScrSounds.getTypes().contains(first));
        Assertions.assertEquals(PLUGIN_SOUND, sounds.getValues(0).getSoundId());
        Assertions.assertEquals(PLUGIN_SOUND + 1, sounds.getValues(1).getSoundId());
    }

    @Test
    void the_game_registers_its_unit_sounds_as_its_sound_effects() {
        Game game = TwoUnitGameScenario.createGame(gameData);

        Assertions.assertSame(game.getUnitSounds(), game.getEngineGame().getSystem(SoundEffects.KEY));
    }

    @Test
    void play_sound_should_play_by_the_rule_of_the_animated_unit_or_sprite() {
        Game game = TwoUnitGameScenario.createGame(gameData, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_DRONE);
        Unit unit = getUnit(game);
        UnitSounds sounds = game.getUnitSounds();
        Sprite source = SpriteScenario.createSprite(SPRITE_TYPE, POSITION_X, POSITION_Y, 0);

        game.getLocalVision().setComparisonMask(OTHER_BIT);
        game.getUnitSystem().setUnitCreationContext(createContext(TwoUnitGameScenario.PLAYER));
        game.getMap().setTileVisibility(TILE_X, TILE_Y, OWNER_BIT);
        sounds.playSound(new EntityAnimated(unit), ScrSounds.NYDUS_CANAL_TRANSIT);
        sounds.playSound(new EntityAnimated(source), ScrSounds.NYDUS_CANAL_TRANSIT);

        Assertions.assertEquals(2, sounds.getCount());
        Assertions.assertSame(unit, sounds.getSource(0));
        Assertions.assertEquals(SOUND, sounds.getValues(0).getSoundId());
        Assertions.assertEquals(unit.getUnitId(), sounds.getValues(0).getVoice());
        Assertions.assertSame(source, sounds.getSource(1));
        Assertions.assertSame(ScrSounds.NYDUS_CANAL_TRANSIT, sounds.getSound(1));
        Assertions.assertEquals(POSITION_X, sounds.getX(1));
        Assertions.assertEquals(POSITION_Y, sounds.getY(1));

        Entity other = new org.fogofwarlabs.sc4j.engine.entity.Unit(TwoUnitGameScenario.CASTER_INDEX);

        Assertions.assertThrows(IllegalArgumentException.class, () -> sounds.playSound(new EntityAnimated(other), ScrSounds.NYDUS_CANAL_TRANSIT));
    }
}
