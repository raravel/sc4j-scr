package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that SC:R stat values go through the engine rules, also for queries without a subject and for the modifiers of an added type.
 */
@RequiresInstallation
final class ScrStatModifiersTest {
    private static final int PLAYER = 0;
    private static final int TILESET = 0;

    /**
     * The sight range and the weapon damage the modifiers start from.
     */
    private static final int SIGHT_RANGE = 7;
    private static final int DAMAGE = 6;

    private static @NotNull Game createGame(@NotNull GameData data) {
        Game game = Game.create(data, new GameMap(1, 1, TILESET, new int[1]), 0);
        PlayerUpgrades upgrades = PlayerProgressTestUtils.createPlayerUpgrades(true);

        upgrades.setLevel(PLAYER, ScrUpgradeIds.OCULAR_IMPLANTS, 1);
        upgrades.setLevel(PLAYER, ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS, 1);
        game.getPlayerTable().setPlayerUpgrades(upgrades);

        return game;
    }


    @Test
    void valid_players_and_types_get_the_native_effect_values_through_the_engine_rules() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ScrStatModifiers modifiers = game.getStatModifiers();
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            UnitType ghost = ScrUnits.get(ScrUnitIds.TERRAN_GHOST);
            UnitType marine = ScrUnits.get(ScrUnitIds.TERRAN_MARINE);
            WeaponType gaussRifle = ScrWeapons.get(ScrWeaponIds.GAUSS_RIFLE);
            StatQuery<UnitType> ghostQuery = new StatQuery<UnitType>(game.getEngineGame()).set(player, ghost, ghost, null);
            StatQuery<WeaponType> rifleQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, gaussRifle, marine, null);
            int ghostType = ScrUnitIds.TERRAN_GHOST;
            int marineType = ScrUnitIds.TERRAN_MARINE;
            int rifle = ScrWeaponIds.GAUSS_RIFLE;
            int sight = modifiers.applyNative(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE);
            int damage = modifiers.applyNative(Stat.WEAPON_DAMAGE, PLAYER, marineType, rifle, DAMAGE);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertNotEquals(DAMAGE, damage);
            Assertions.assertEquals(sight, game.applyModifiers(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE));
            Assertions.assertEquals(damage, game.applyModifiers(Stat.WEAPON_DAMAGE, PLAYER, marineType, rifle, DAMAGE));
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, ghostQuery, SIGHT_RANGE));
            Assertions.assertEquals(damage, rules.apply(Stat.WEAPON_DAMAGE, rifleQuery, DAMAGE));
        }
    }

    @Test
    void queries_without_subject_get_the_effects_of_their_unit_type_and_no_weapon_damage_bonus() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            UnitType ghost = ScrUnits.get(ScrUnitIds.TERRAN_GHOST);
            UnitType marine = ScrUnits.get(ScrUnitIds.TERRAN_MARINE);
            UnitType zergling = ScrUnits.get(ScrUnitIds.ZERG_ZERGLING);
            StatQuery<UnitType> ghostQuery = new StatQuery<UnitType>(game.getEngineGame()).set(player, null, ghost, null);
            StatQuery<WeaponType> marineQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, null, marine, null);
            StatQuery<WeaponType> zerglingQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, null, zergling, null);
            int ghostType = ScrUnitIds.TERRAN_GHOST;
            int sight = game.getStatModifiers().applyNative(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE);

            game.getPlayerTable().requirePlayerUpgrades().setLevel(PLAYER, ScrUpgradeIds.ADRENAL_GLANDS, 1);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, ghostQuery, SIGHT_RANGE));
            Assertions.assertEquals(1, rules.apply(Stat.WEAPON_COOLDOWN, zerglingQuery, 0));
            Assertions.assertEquals(DAMAGE, rules.apply(Stat.WEAPON_DAMAGE, marineQuery, DAMAGE));
        }
    }

    @Test
    void apply_should_ask_a_weapon_stat_without_weapon_for_the_unit_type_with_no_subject() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            StatQuery<WeaponType> zerglingQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, null, ScrUnits.ZERG_ZERGLING, null);
            int zergling = ScrUnitIds.ZERG_ZERGLING;

            Assertions.assertEquals(0, game.applyModifiers(Stat.WEAPON_COOLDOWN, PLAYER, zergling, TypeRegistry.NO_INDEX, 0));

            game.getPlayerTable().requirePlayerUpgrades().setLevel(PLAYER, ScrUpgradeIds.ADRENAL_GLANDS, 1);

            Assertions.assertEquals(1, rules.apply(Stat.WEAPON_COOLDOWN, zerglingQuery, 0));
            Assertions.assertEquals(1, game.applyModifiers(Stat.WEAPON_COOLDOWN, PLAYER, zergling, TypeRegistry.NO_INDEX, 0));
            Assertions.assertEquals(0, game.applyModifiers(Stat.WEAPON_COOLDOWN, PLAYER, TypeRegistry.NO_INDEX, TypeRegistry.NO_INDEX, 0),
                                    "neither weapon nor unit type");
        }
    }

    @Test
    void engine_modifiers_of_an_added_type_apply_the_effect_of_its_own_entry() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            UnitType ghostCopy = new UnitType(ScrContentIds.of("Ghost copy"));
            int ghostCopyId = data.getAddedUnitTypes().add(new ScrAddedUnitType.Builder(ghostCopy, "Ghost copy", ScrUnits.TERRAN_GHOST,
                                                                                        data.getUnits()).build());
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            StatQuery<UnitType> query = new StatQuery<UnitType>(game.getEngineGame()).set(player, ghostCopy, ghostCopy, null);
            int sight = game.getStatModifiers().applyNative(Stat.SIGHT_RANGE, PLAYER, ghostCopyId, TypeRegistry.NO_INDEX, SIGHT_RANGE);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, query, SIGHT_RANGE));
            Assertions.assertEquals(sight, game.applyModifiers(Stat.SIGHT_RANGE, PLAYER, ghostCopyId, TypeRegistry.NO_INDEX, SIGHT_RANGE));
        }
    }
}
