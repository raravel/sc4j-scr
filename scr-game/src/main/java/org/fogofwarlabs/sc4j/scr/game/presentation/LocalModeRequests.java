package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the requests that the simulation makes to the local interface's cursor modes inside its ticks, in order; they reach the local interface
 * as effects of their tick ({@link PresentationEffects}). These are the cursor modes of a game whose effects are presented
 * ({@link InterfaceLink#setEffectsPresented}). They are presentation only: neither the state hash nor the state snapshot covers them.
 */
public final class LocalModeRequests implements LocalInterfaceMode {
    /**
     * The requests to the cursor modes.
     */
    public enum Request {
        /**
         * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order
         * ({@link LocalInterfaceMode#recheckPlacement}).
         */
        RECHECK_PLACEMENT,
        /**
         * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
         */
        LEAVE_PLACEMENT,
        /**
         * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
         */
        LEAVE_MODES
    }


    private final @NotNull List<@NotNull Request> requests;

    /**
     * Creates a {@link LocalModeRequests} instance without requests.
     */
    public LocalModeRequests() {
        this.requests = new ArrayList<>();
    }

    /**
     * @return the number of held requests
     */
    public int getCount() {
        return this.requests.size();
    }

    /**
     * @param index the request position
     * @return the request
     * @throws IndexOutOfBoundsException if the index is negative or not below {@link #getCount()}
     */
    public @NotNull Request get(int index) {
        return this.requests.get(index);
    }


    /**
     * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
     * building type. Nothing happens outside placement.
     * <p>
     * Holds a {@link Request#RECHECK_PLACEMENT} request.
     */
    @Override
    public void recheckPlacement() {
        this.requests.add(Request.RECHECK_PLACEMENT);
    }

    /**
     * Leaves building placement. Nothing happens outside placement.
     * <p>
     * Holds a {@link Request#LEAVE_PLACEMENT} request.
     */
    @Override
    public void leavePlacement() {
        this.requests.add(Request.LEAVE_PLACEMENT);
    }

    /**
     * Leaves building placement and targeting.
     * <p>
     * Holds a {@link Request#LEAVE_MODES} request.
     */
    @Override
    public void leaveModes() {
        this.requests.add(Request.LEAVE_MODES);
    }

    /**
     * Clears the held requests.
     */
    public void clear() {
        this.requests.clear();
    }
}
