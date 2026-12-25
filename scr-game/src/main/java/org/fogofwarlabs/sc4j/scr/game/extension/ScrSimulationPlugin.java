package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.NativePauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The per-game state of a {@link ScrSimulationExtension}. A plugin reads and changes the game through the {@link Game} it was created for; its
 * methods other than {@link #close()} run on the thread that runs the game, inside the routines that call them, in the same order on every machine
 * and in every replay of the game. A plugin keeps the simulation deterministic: it draws no numbers from the game's random generator and keeps
 * its own generator, seeded from the game's seed, for its own draws. Its state reaches a saved game only through the parts a saved-game layout
 * adds ({@link SaveLayout#createModParts}); a plugin whose game must not be saved says so ({@link #allowsSave()}), and a plugin whose game's
 * replay must not be recorded says so as well ({@link #allowsReplay()}).
 * <p>
 * A plugin with state between frames writes and reads it with the game snapshot by also being a {@link SnapshotContributor}; a plugin without
 * such state still implements {@link SnapshotContributor} and writes and reads nothing. Every other plugin, and a contributor whose state has no
 * snapshot form in its game ({@link SnapshotContributor#canSnapshot()}), makes the game unable to snapshot ({@link Game#canSnapshot()}): the
 * game runs forward only, its replays seek back by a restart and nothing restores it without the plugin's state. A plugin reads exactly what it
 * wrote, into the plugin its extension created for the game the snapshot is restored into. It reads within the SC:R game system's part of the
 * snapshot ({@link Game#readSnapshot}): after the entity pools, and before the systems registered after the SC:R game system, the trigger
 * context and its EUD address space included, are restored; so it reads only its own state there and looks at no other part of the game. The
 * state hash covers the state of a plugin that is also a {@link StateHashContributor}, which mixes the state that is the same on every machine, as
 * the last part of the game's shared state hash ({@link ScrGamePluginSystem#contributeStateHash}); it covers no state of any other plugin.
 * <p>
 * Decisions ({@link #decide}) run inside the routine that offers them, which continues with the values the plugin leaves in the decision
 * object; a plugin changes only the decision object there. Events ({@link #onEvent}) are reported while their routine runs, so a plugin that
 * changes the game in answer to an event keeps the event and acts on it later, at the next frame start ({@link #onFrameStarted}).
 * <p>
 * Adjustments ({@link #adjustWeaponRange}, {@link #adjustMovementSpeed}, {@link #adjustAcceleration}, {@link #adjustMaximumHitPoints}) run
 * inside the routines that compute a unit's value, often several times a frame, and the interface also reads the maximum hit points for its
 * display. A plugin answers them from its own state, without changing the game or allocating; the plugins adjust in extension order, each on
 * the value the previous one returned.
 */
public interface ScrSimulationPlugin {
    /**
     * Called once per frame when the frame's trigger step runs, before the triggers, with the random generator enabled as for the triggers; the
     * trigger step also runs while the game is paused.
     */
    default void onFrameStarted() {
    }

    /**
     * Called when something happens in the simulation, from inside the routine where it happens.
     *
     * @param event the event; its kind is its class
     */
    default void onEvent(@NotNull SimulationEvent event) {
    }

    /**
     * Called at a decision point of a simulation routine, which continues with the values the plugins leave in the decision; the plugins decide
     * in extension order, each on the values the previous one left.
     *
     * @param decision the decision; its kind is its class
     */
    default void decide(@NotNull SimulationDecision decision) {
    }

    /**
     * Adjusts the maximum range of a unit's weapon after the native bonuses (the Bunker, the range upgrades and the heroes), wherever the
     * simulation reads the range: the attack range tests, the target searches and the spell ranges of weapons.
     *
     * @param unit   the attacking unit or turret
     * @param weapon the weapons.dat entry
     * @param range  the range in pixels
     * @return the range in pixels, compared unsigned
     */
    default int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
        return range;
    }

    /**
     * Adjusts a movement speed of a unit after its speed modifiers (the speed upgrades, Stim Packs and Ensnare): the {@code flingy.dat} top speed
     * when the unit's movement fields are recalculated, and the speed each iscript {@code move} instruction gives a unit that its iscript moves,
     * which also makes the top speed sampled from its Walking animation.
     *
     * @param unit  the unit
     * @param speed the speed in {@code 1/256} pixels per frame
     * @return the speed in {@code 1/256} pixels per frame
     */
    default int adjustMovementSpeed(@NotNull Unit unit, int speed) {
        return speed;
    }

    /**
     * Adjusts the acceleration of a unit after its speed modifiers, when the unit's movement fields are recalculated.
     *
     * @param unit         the unit
     * @param acceleration the {@code flingy.dat} acceleration after the speed modifiers
     * @return the acceleration, a WORD
     */
    default int adjustAcceleration(@NotNull Unit unit, int acceleration) {
        return acceleration;
    }

    /**
     * Adjusts the maximum hit points of a unit, wherever the game reads the maximum of a unit: the hit point limit, completion, repair,
     * construction, the percentages of the triggers and the display.
     *
     * @param unit             the unit
     * @param maximumHitPoints the {@code units.dat} hit points of the unit's type in {@code 1/256} points
     * @return the maximum hit points in {@code 1/256} points
     */
    default int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
        return maximumHitPoints;
    }

    /**
     * Called when a mod command of a player runs, at its place in the command stream of the frame. The player is the record the command's issuer
     * resolved to, the issuing player's own record also in a team game, where the other commands of every member act for the team's leader. A
     * live game queues the mod commands of the local player through the game's mod command submitter
     * ({@link InterfaceLink#getModCommandSubmitter()}).
     *
     * @param player the issuing player's record
     * @param data   the command data, which every plugin of the game receives; the plugin does not change it
     */
    default void onModCommand(@NotNull Player player, byte @NotNull [] data) {
    }

    /**
     * Tells whether the game can be saved while this plugin runs it; a game is saved only when every plugin allows it
     * ({@link Game#isSaveAllowed()}), so a plugin whose state a saved game would lose returns {@code false}. A plugin's state can go into a saved
     * game through the parts a saved-game layout adds ({@link SaveLayout#createModParts}). The SC:R mod asks when it offers a save, when it sends
     * a save command, when it writes a saved game and when it loads one ({@link SaveGameUtils#read}).
     *
     * @return {@code true} if the game can be saved, {@code false} otherwise
     */
    default boolean allowsSave() {
        return true;
    }

    /**
     * Tells whether the replay of the live game is recorded while this plugin runs it; a replay is recorded only when every plugin allows it
     * ({@link Game#isReplayAllowed()}), so a plugin whose game a replay would not play back returns {@code false}. The SC:R mod asks when it
     * writes the replay of a live game.
     *
     * @return {@code true} if the replay is recorded, {@code false} otherwise
     */
    default boolean allowsReplay() {
        return true;
    }

    /**
     * Finds the rule that decides the Pause and Resume commands of the game instead of the native rule ({@link NativePauseRule}). A live game
     * asks once, when its session starts; the rule of the first plugin in extension order that returns one decides, before the rules the
     * extensions create without a plugin ({@link ScrSimulationExtension#createPauseRule}). Its decisions take part in the simulation as the
     * plugin's own ({@link PauseRule}).
     *
     * @return the rule, or {@code null} for the native rule
     */
    default @Nullable PauseRule findPauseRule() {
        return null;
    }

    /**
     * Called at most once, when the owner of the game is done with it ({@link Game#closeSimulationPlugins()}): the client replaced the game with
     * another one, dropped it or closed; an engine replay player replaced the game by a restart or was closed ({@link ReplayPlayer#close()}); or
     * the creation of the game failed after the plugin was created. The plugin releases what it holds; no other method is called afterwards. An
     * owner that never closes the game, such as an engine replay player that is never closed, never calls it.
     * <p>
     * Called outside the simulation, on the thread of the game's owner, after the game's last frame; not in the same order on every machine. The
     * plugin changes no game state here.
     */
    default void close() {
    }
}
