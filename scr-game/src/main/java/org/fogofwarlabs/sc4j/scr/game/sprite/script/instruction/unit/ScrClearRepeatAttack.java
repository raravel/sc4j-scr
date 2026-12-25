package org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction.unit;

import org.fogofwarlabs.sc4j.engine.animation.AnimationContext;
import org.fogofwarlabs.sc4j.engine.animation.AnimationStep;
import org.fogofwarlabs.sc4j.scr.data.format.iscript.IscriptInstruction;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction.ScrImageTarget;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction.ScrInstruction;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Runs {@code gotorepeatattk}: clears the repeat-attack movement flag of the unit.
 */
public final class ScrClearRepeatAttack extends ScrInstruction {
    /**
     * Creates a {@link ScrClearRepeatAttack} instance.
     *
     * @param decoded the decoded {@code gotorepeatattk} instruction
     */
    public ScrClearRepeatAttack(@NotNull IscriptInstruction decoded) {
        super(decoded);
    }


    /**
     * Runs this instruction for the animated entity of the context.
     *
     * @param context the running animation of one entity
     * @return how the program continues
     */
    @Override
    public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
        ScrImageTarget target = getTarget(context);

        Unit unit = target.getUnit();

        if (unit != null) {
            unit.clearRepeatAttackMovementFlag();
        }

        return AnimationStep.CONTINUE;
    }
}
