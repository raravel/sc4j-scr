package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Executes one SC:R trigger action type for a running trigger ({@link ScrRunningTrigger}) and one action record
 * ({@link TriggerDefinition.Action}). An action is registered by its type in the action table of a {@link ScrTriggerContext} and runs through
 * {@link TriggerDefinition.Action#execute}, which the action loop calls for every enabled action of a running trigger. When the action is not
 * done, the action loop keeps the action cursor and the trigger resumes at that action. One instance may serve several types that share their
 * behavior.
 */
@FunctionalInterface
public interface ScrTriggerAction {
    /**
     * Executes the action.
     *
     * @param context the trigger context of the game
     * @param trigger the running trigger
     * @param action  the action record
     * @return {@code true} if the action is done, {@code false} if the trigger waits at it
     */
    boolean execute(@NotNull ScrTriggerContext context, @NotNull ScrRunningTrigger trigger, TriggerDefinition.@NotNull Action action);
}
