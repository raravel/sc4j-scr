package org.fogofwarlabs.sc4j.scr.game.presentation;

/**
 * Exposes the local interface's cursor modes, building placement and targeting, to the simulation: game changes that the local player's
 * placement or targeting can no longer follow end them. Every call leaves the modes silently, without an error text or sound; a game without a
 * local interface uses {@link #NONE}.
 */
public interface LocalInterfaceMode {
    /**
     * The modes of a game without a local interface: every call does nothing.
     */
    LocalInterfaceMode NONE = new LocalInterfaceMode() {
    };

    /**
     * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
     * building type. Nothing happens outside placement.
     * <p>
     * The default implementation does nothing.
     */
    default void recheckPlacement() {
    }

    /**
     * Leaves building placement. Nothing happens outside placement.
     * <p>
     * The default implementation does nothing.
     */
    default void leavePlacement() {
    }

    /**
     * Leaves building placement and targeting.
     * <p>
     * The default implementation does nothing.
     */
    default void leaveModes() {
    }
}
