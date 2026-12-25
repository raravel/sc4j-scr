package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Tests one SC:R trigger condition type over the operands of one condition record ({@link TriggerConditionOperands}). A condition is
 * registered by its type in the condition table of a {@link ScrTriggerContext}; the condition loop tests every enabled condition of a
 * trigger in record order and stops at the first that does not hold. One instance may serve several types that share their test.
 */
@FunctionalInterface
public interface ScrTriggerCondition {
    /**
     * Tests the condition.
     *
     * @param context   the trigger context of the game
     * @param condition the operands of the condition record
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    boolean test(@NotNull ScrTriggerContext context, @NotNull TriggerConditionOperands condition);
}
