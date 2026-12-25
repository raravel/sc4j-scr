/**
 * The SC:R upgrade effects as stat modifiers of a game: each modifier reads the game's upgrade storage, so a level outside the upgrade tables reads
 * the game-context byte the native layout addresses. The SC:R game creates them when it attaches
 * ({@link org.fogofwarlabs.sc4j.scr.game.modifier.ScrStatModifiers}), which routes the simulation's values of valid players and types through the
 * engine rules and applies the effects on the native values otherwise; engine stat modifiers apply them to the engine rule queries
 * ({@link org.fogofwarlabs.sc4j.scr.game.modifier.ScrStatModifierUtils}).
 */
package org.fogofwarlabs.sc4j.scr.game.modifier;
