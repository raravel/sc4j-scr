package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Verifies the cloak views and draw functions of seen and unseen cloaked images, the seen decloak fade of own units and their turrets, and the
 * fog level of explored tiles of {@link WorldSceneExtraction}.
 */
final class WorldSceneExtractionTest {
    /**
     * The cloak views of a sprite: none, seen through detection and unseen.
     */
    private static final int CLOAK_VIEW_NONE = 0;
    private static final int CLOAK_VIEW_VISIBLE = 1;
    private static final int CLOAK_VIEW_HIDDEN = 2;
    /**
     * The default fog level of visible tiles and its native explored level, half of it.
     */
    private static final int DEFAULT_VISIBLE_LEVEL = 31;
    private static final int NATIVE_EXPLORED_LEVEL = 15;
    /**
     * The level a plugin gives for no level of its own.
     */
    private static final int NO_PLUGIN_LEVEL = -1;
    private static final int PLUGIN_LEVEL = 200;

    /**
     * The cloak status flags of a unit: it requires a detector while it cloaks or is cloaked, and it is cloaked until its decloak ends.
     */
    private static final int CLOAK_STATUS = UnitStatusFlags.REQUIRES_DETECTOR | UnitStatusFlags.CLOAKED;
    /**
     * The views of the owner of the test units and of a player that does not detect them.
     */
    private static final int OWNER_VIEW_MASK = 1 << RunningGameScenario.HUMAN;
    private static final int OTHER_VIEW_MASK = 1 << RunningGameScenario.COMPUTER;

    /**
     * The position of the test units and the position the Arbiter moves to, out of its cloaking field.
     */
    private static final int UNIT_X = 3560;
    private static final int UNIT_Y = 2160;
    private static final int AWAY_Y = 1520;
    /**
     * The frame limits of the waits for a cloak, a meld and the end of a decloak.
     */
    private static final int CLOAK_FRAME_LIMIT = 100;
    private static final int MELD_FRAME_LIMIT = 200;
    private static final int DECLOAK_FRAME_LIMIT = 100;

    private static void stepFrame(@NotNull ReplayRuntime runtime) {
        Assertions.assertTrue(runtime.step(GameSpeed.FASTEST_DURATION));
    }

    private static void stepUntil(@NotNull ReplayRuntime runtime, @NotNull BooleanSupplier condition, int frameLimit) {
        for (int frame = 0; frame < frameLimit && !condition.getAsBoolean(); frame++) {
            stepFrame(runtime);
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the state is reached within " + frameLimit + " frames");
    }

    /**
     * Returns the draw function a view draws an image of a unit's sprite with, through the cloak view the sprite takes, for an image no remap
     * turned into a cloaked variant.
     *
     * @param units    the unit types
     * @param unit     the unit
     * @param image    an image of the unit's sprite
     * @param viewMask the players whose vision the view shows
     * @return the draw function
     */
    private static int getDrawFunction(@NotNull ScrUnitTypeView units, @NotNull Unit unit, @NotNull SpriteImage image, int viewMask) {
        Sprite sprite = unit.requireSprite();
        int cloakView = WorldSceneExtraction.getCloakView(units, unit, viewMask);

        return WorldSceneExtraction.getViewModifier(image.getModifier(), cloakView, (sprite.getFlags() & Sprite.FLAG_BURROWED) != 0, false);
    }

    /**
     * Checks a decloak from its first frame to its end: its owner sees the sprites of the unit and its turret with the seen decloak fade and never
     * with an unseen cloak draw function, and a player that does not detect the unit sees the unseen decloak fade.
     *
     * @param runtime the runtime
     * @param unit    the decloaking unit
     */
    private static void assertSeenDecloak(@NotNull ReplayRuntime runtime, @NotNull Unit unit) {
        ScrUnitTypeView units = runtime.getGame().requireGameData().getUnitTypes();
        Unit turret = unit.getSubunit();
        List<Unit> drawnUnits = turret != null ? List.of(unit, turret) : List.of(unit);
        BooleanSupplier decloaking = () -> drawnUnits.stream().anyMatch(drawnUnit -> (drawnUnit.getStatus() & CLOAK_STATUS) != 0);

        Assertions.assertEquals(UnitStatusFlags.CLOAKED, unit.getStatus() & CLOAK_STATUS, "a decloaking unit is cloaked and requires no detector");
        Assertions.assertEquals(0, unit.getDetectionFlags() & OTHER_VIEW_MASK, "the other player does not detect the unit");

        for (Unit drawnUnit : drawnUnits) {
            SpriteImage mainImage = drawnUnit.requireSprite().requireMainImage();

            Assertions.assertEquals(SpriteImage.MODIFIER_DECLOAKING, mainImage.getModifier());
            Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_DECLOAKING, getDrawFunction(units, drawnUnit, mainImage, OWNER_VIEW_MASK));
            Assertions.assertEquals(SpriteImage.MODIFIER_DECLOAKING, getDrawFunction(units, drawnUnit, mainImage, OTHER_VIEW_MASK));
        }

        for (int frame = 0; frame < DECLOAK_FRAME_LIMIT && decloaking.getAsBoolean(); frame++) {
            for (Unit drawnUnit : drawnUnits) {
                for (SpriteImage image : drawnUnit.requireSprite().getImages()) {
                    int drawFunction = getDrawFunction(units, drawnUnit, image, OWNER_VIEW_MASK);

                    Assertions.assertFalse(drawFunction >= SpriteImage.MODIFIER_CLOAKING && drawFunction <= SpriteImage.MODIFIER_DECLOAKING,
                                           "the owner sees image " + image.getImageTypeId() + " at frame " + runtime.getGame().getCurrentFrame());
                }
            }

            stepFrame(runtime);
        }

        Assertions.assertFalse(decloaking.getAsBoolean(), "the decloak ends");

        for (Unit drawnUnit : drawnUnits) {
            SpriteImage mainImage = drawnUnit.requireSprite().requireMainImage();

            Assertions.assertEquals(SpriteImage.MODIFIER_NORMAL, getDrawFunction(units, drawnUnit, mainImage, OWNER_VIEW_MASK));
        }
    }

    @Test
    void get_view_modifier_should_use_visible_draw_functions_for_seen_cloaked_images() {
        // Modifiers 2..4 become 5..7, and a normal image becomes 6 only while remapped.
        Assertions.assertEquals(5, WorldSceneExtraction.getViewModifier(2, CLOAK_VIEW_VISIBLE, false, false));
        Assertions.assertEquals(6, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_VISIBLE, false, false));
        Assertions.assertEquals(7, WorldSceneExtraction.getViewModifier(4, CLOAK_VIEW_VISIBLE, false, false));
        Assertions.assertEquals(6, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_VISIBLE, false, true));
        Assertions.assertEquals(0, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_VISIBLE, false, false), "an image made after the remap");
        Assertions.assertEquals(10, WorldSceneExtraction.getViewModifier(10, CLOAK_VIEW_VISIBLE, false, false), "shadows keep their draw function");
        // A seen burrowed sprite draws normally.
        Assertions.assertEquals(0, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_VISIBLE, true, false));
    }

    @Test
    void get_view_modifier_should_keep_shared_draw_functions_for_unseen_cloaked_images() {
        // Modifiers 5..7 become 2..4, a remapped normal image draws 3; a burrowed sprite draws 0, 2 and 4 as 3.
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_HIDDEN, false, false));
        Assertions.assertEquals(2, WorldSceneExtraction.getViewModifier(5, CLOAK_VIEW_HIDDEN, false, false));
        Assertions.assertEquals(0, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_HIDDEN, false, false));
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_HIDDEN, false, true));
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_HIDDEN, true, false));
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_NONE, false, false), "units without detection keep their images");
    }

    @Test
    void get_cloak_view_should_cover_cloaked_and_decloaking_units() {
        Assertions.assertEquals(CLOAK_VIEW_NONE, WorldSceneExtraction.getCloakView(0, OWNER_VIEW_MASK, OWNER_VIEW_MASK),
                                "units without a cloak status keep their images");
        Assertions.assertEquals(CLOAK_VIEW_VISIBLE,
                                WorldSceneExtraction.getCloakView(UnitStatusFlags.REQUIRES_DETECTOR, OWNER_VIEW_MASK, OWNER_VIEW_MASK));
        Assertions.assertEquals(CLOAK_VIEW_VISIBLE, WorldSceneExtraction.getCloakView(CLOAK_STATUS, OWNER_VIEW_MASK, OWNER_VIEW_MASK));
        Assertions.assertEquals(CLOAK_VIEW_HIDDEN, WorldSceneExtraction.getCloakView(CLOAK_STATUS, Unit.DETECTION_FLAGS_UNDETECTED, OWNER_VIEW_MASK));
        // A decloaking unit is cloaked only and keeps the view of its detection.
        Assertions.assertEquals(CLOAK_VIEW_VISIBLE, WorldSceneExtraction.getCloakView(UnitStatusFlags.CLOAKED, OWNER_VIEW_MASK, OWNER_VIEW_MASK));
        Assertions.assertEquals(CLOAK_VIEW_HIDDEN, WorldSceneExtraction.getCloakView(UnitStatusFlags.CLOAKED, OWNER_VIEW_MASK, OTHER_VIEW_MASK));
    }

    @Test
    void explored_fog_level_should_be_half_of_the_visible_level_without_a_plugin_level() {
        Assertions.assertEquals(NATIVE_EXPLORED_LEVEL, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, NO_PLUGIN_LEVEL));
        Assertions.assertEquals(0, WorldSceneExtraction.getExploredFogLevel(0, NO_PLUGIN_LEVEL));
        Assertions.assertEquals(0x7F, WorldSceneExtraction.getExploredFogLevel(0xFF, NO_PLUGIN_LEVEL), "the visible level is a BYTE");
    }

    @Test
    void explored_fog_level_should_be_the_plugin_level_when_a_plugin_gives_one() {
        Assertions.assertEquals(0, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, 0), "level 0 draws explored tiles black");
        Assertions.assertEquals(PLUGIN_LEVEL, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, PLUGIN_LEVEL));
        Assertions.assertEquals(DEFAULT_VISIBLE_LEVEL, WorldSceneExtraction.getExploredFogLevel(0, DEFAULT_VISIBLE_LEVEL),
                                "the plugin level does not follow the visible level");
    }

    @Test
    @RequiresInstallation
    void own_unit_leaving_a_cloaking_field_fades_in_seen_for_its_owner() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            Game game = runtime.getGame();
            ScrUnitTypeView units = gameData.getUnitTypes();
            Unit[] created = new Unit[2];

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                created[0] = RunningGameScenario.createUnit(game, ScrUnitIds.PROTOSS_ARBITER, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
                created[1] = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);

                ScrOrderSystem.setSecondaryOrder(created[0], ScrOrderIds.CLOAK_NEARBY_UNITS);
            });

            Unit arbiter = created[0];
            Unit marine = created[1];

            stepUntil(runtime, () -> marine.requireSprite().requireMainImage().getModifier() == SpriteImage.MODIFIER_CLOAKED, CLOAK_FRAME_LIMIT);

            Assertions.assertEquals(CLOAK_STATUS, marine.getStatus() & CLOAK_STATUS);
            Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_CLOAKED,
                                    getDrawFunction(units, marine, marine.requireSprite().requireMainImage(), OWNER_VIEW_MASK));

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Assertions.assertTrue(game.getUnitRelocation().relocate(arbiter, UNIT_X, AWAY_Y));
            });
            stepUntil(runtime, () -> (marine.getStatus() & CLOAK_STATUS) == UnitStatusFlags.CLOAKED, CLOAK_FRAME_LIMIT);

            assertSeenDecloak(runtime, marine);
        }
    }

    @Test
    @RequiresInstallation
    void own_siege_tank_leaving_a_cloaking_field_fades_in_seen_with_its_turret() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            Game game = runtime.getGame();
            ScrUnitTypeView units = gameData.getUnitTypes();
            Unit[] created = new Unit[2];

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                created[0] = RunningGameScenario.createUnit(game, ScrUnitIds.PROTOSS_ARBITER, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
                created[1] = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SIEGE_TANK_TANK_MODE, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);

                ScrOrderSystem.setSecondaryOrder(created[0], ScrOrderIds.CLOAK_NEARBY_UNITS);
            });

            Unit arbiter = created[0];
            Unit tank = created[1];
            Unit turret = tank.getSubunit();

            Assertions.assertNotNull(turret);

            stepUntil(runtime,
                      () -> tank.requireSprite().requireMainImage().getModifier() == SpriteImage.MODIFIER_CLOAKED &&
                            turret.requireSprite().requireMainImage().getModifier() == SpriteImage.MODIFIER_CLOAKED,
                      CLOAK_FRAME_LIMIT);

            // The turret sprite takes the view of the tank.
            Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_CLOAKED,
                                    getDrawFunction(units, tank, tank.requireSprite().requireMainImage(), OWNER_VIEW_MASK));
            Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_CLOAKED,
                                    getDrawFunction(units, turret, turret.requireSprite().requireMainImage(), OWNER_VIEW_MASK));

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Assertions.assertTrue(game.getUnitRelocation().relocate(arbiter, UNIT_X, AWAY_Y));
            });
            stepUntil(runtime, () -> (tank.getStatus() & CLOAK_STATUS) == UnitStatusFlags.CLOAKED, CLOAK_FRAME_LIMIT);

            assertSeenDecloak(runtime, tank);
        }
    }

    @Test
    @RequiresInstallation
    void forming_dark_archon_fades_in_seen_for_its_owner() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            Game game = runtime.getGame();
            ScrUnitTypeView units = gameData.getUnitTypes();
            Unit[] templars = new Unit[2];

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                templars[0] = RunningGameScenario.createUnit(game, ScrUnitIds.PROTOSS_DARK_TEMPLAR, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
                templars[1] = RunningGameScenario.createUnit(game, ScrUnitIds.PROTOSS_DARK_TEMPLAR, UNIT_X, UNIT_Y, RunningGameScenario.HUMAN);
            });

            stepUntil(runtime,
                      () -> templars[0].requireSprite().requireMainImage().getModifier() == SpriteImage.MODIFIER_CLOAKED &&
                            templars[1].requireSprite().requireMainImage().getModifier() == SpriteImage.MODIFIER_CLOAKED,
                      CLOAK_FRAME_LIMIT);

            Assertions.assertEquals(SpriteImage.MODIFIER_DETECTED_CLOAKED,
                                    getDrawFunction(units, templars[0], templars[0].requireSprite().requireMainImage(), OWNER_VIEW_MASK));

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                game.getOrders().issue(templars[0], ScrOrderIds.DARK_ARCHON_MELD, templars[1], 0, 0, ScrUnitIds.NONE, false,
                                       RunningGameScenario.INSTRUCTION_LIMIT);
                game.getOrders().issue(templars[1], ScrOrderIds.DARK_ARCHON_MELD, templars[0], 0, 0, ScrUnitIds.NONE, false,
                                       RunningGameScenario.INSTRUCTION_LIMIT);
            });
            stepUntil(runtime,
                      () -> templars[0].getUnitId() == ScrUnitIds.PROTOSS_DARK_ARCHON || templars[1].getUnitId() == ScrUnitIds.PROTOSS_DARK_ARCHON,
                      MELD_FRAME_LIMIT);

            assertSeenDecloak(runtime, templars[0].getUnitId() == ScrUnitIds.PROTOSS_DARK_ARCHON ? templars[0] : templars[1]);
        }
    }
}
