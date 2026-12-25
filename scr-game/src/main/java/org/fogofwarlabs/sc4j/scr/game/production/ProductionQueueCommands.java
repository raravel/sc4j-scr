package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the recorded command that cancels a production queue entry.
 * <p>
 * The command cancels at the single selected unit of the issuer through {@link PlayerActions#cancel}, which tests the owner and calls
 * {@link ScrProductionSystem#cancel(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit, int)}.
 */
public final class ProductionQueueCommands {
    private final @NotNull Game game;

    /**
     * Creates a {@link ProductionQueueCommands} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public ProductionQueueCommands(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Applies the Cancel Train command: cancels a production entry of the single selected unit of the request's player.
     *
     * @param request the request of the command
     * @param slot    the recorded unsigned WORD slot
     * @return {@code true} if an entry was cancelled, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if selection storage is absent or no frame runs
     */
    public boolean cancelEntry(@NotNull ActionRequest request, int slot) {
        ScrCommandType.requireExecution(request);

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        Unit unit = selection.getSelectedUnit(owner, 0);

        if (unit == null || selection.getSelectedUnit(owner, 1) != null) {
            return false;
        }

        return this.game.getEngineGame().getPlayerActions().cancel(request, unit, slot).isAllowed();
    }
}
