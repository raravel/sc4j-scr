package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the immutable file definition of a trigger record, shared by independent player executions.
 * <p>
 * Operand interpretation depends on condition or action type; names describe their common use rather than validating
 * every opcode. Unknown extensions and the mask markers of the actions retain their exact file bits, so every byte of a record is decoded.
 * <p>
 * The definition is the engine {@link TriggerRecords} of the record as the trigger walk reads it: the conditions up to the first enabled No
 * Condition and the actions up to the first enabled No Action, where a disabled condition holds and a disabled action finishes without running.
 * Its conditions are engine conditions and its actions engine actions, which run on the SC:R trigger context and running triggers only.
 */
public final class TriggerDefinition implements TriggerRecords {
    /**
     * The mask of the low BYTE.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The multiplier that combines the fields of {@link #computeStateHash(int)}.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Retains the condition operands. Comparison, resource type and unit type are interpreted only by the supported
     * condition branch; the extension remains an opaque unsigned file WORD.
     * <p>
     * A condition is an engine trigger condition that runs on the SC:R trigger context only ({@link ScrTriggerContext}).
     */
    public static final class Condition implements TriggerCondition {
        private final int location;
        private final int playerSelector;
        private final int amount;
        private final int unitType;
        private final int comparison;
        private final int type;
        private final int resourceType;
        private final int flags;
        private final int extension;

        Condition(int location, int playerSelector, int amount, int unitType, int comparison, int type, int resourceType, int flags, int extension) {
            this.location       = location;
            this.playerSelector = playerSelector;
            this.amount         = amount;
            this.unitType       = unitType;
            this.comparison     = comparison;
            this.type           = type;
            this.resourceType   = resourceType;
            this.flags          = flags;
            this.extension      = extension;
        }

        int getLocation() {
            return this.location;
        }

        int getPlayerSelector() {
            return this.playerSelector;
        }

        int getAmount() {
            return this.amount;
        }

        int getUnitType() {
            return this.unitType;
        }

        int getComparison() {
            return this.comparison;
        }

        int getType() {
            return this.type;
        }

        int getResourceType() {
            return this.resourceType;
        }

        int getFlags() {
            return this.flags;
        }

        int getExtension() {
            return this.extension;
        }

        /**
         * @return {@code true} if the extension WORD holds the marker {@code 'S','C'} that makes an extended Deaths read masked by the location DWORD, {@code false} otherwise
         */
        boolean isMasked() {
            return this.extension == TriggerRecordCodec.MASK_MARKER;
        }

        /**
         * Tests the condition for the player whose triggers run.
         * <p>
         * A disabled condition holds without a test, as the trigger walk skips it. Otherwise runs the condition type's handler of the context's
         * condition registry over the condition's fields; a type past the registry does not hold. The condition count of the records ends before
         * the first enabled No Condition ({@link TriggerDefinition#getConditionCount()}).
         *
         * @param context the context of the evaluation
         * @return {@code true} if the condition holds, {@code false} otherwise
         * @throws IllegalArgumentException if the context is not the SC:R trigger context
         */
        @Override
        public boolean test(@NotNull TriggerContext context) {
            if (!(context instanceof ScrTriggerContext scrContext)) {
                throw Exceptions.newIllegalArgumentException("A CHK trigger condition runs on the SC:R trigger context, not {0}.", context);
            }

            if ((this.flags & TriggerFlags.CONDITION_DISABLED) != 0) {
                return true;
            }

            return TriggerConditions.testCondition(scrContext,
                                                   this.type,
                                                   this.location,
                                                   this.playerSelector,
                                                   this.amount,
                                                   this.unitType,
                                                   this.comparison,
                                                   this.resourceType,
                                                   this.isMasked() ? this.location : -1);
        }
    }

    /**
     * Retains the action operands. The secondary operand can designate a count or another player depending on action type. Location, duration,
     * unit type and modifier are also type-dependent; the extension and the mask marker retain their encoded file values.
     * <p>
     * An action is an engine trigger action that runs on the SC:R trigger context and an SC:R running trigger only ({@link ScrTriggerContext},
     * {@link ScrRunningTrigger}).
     */
    public static final class Action implements TriggerAction {
        private final int location;
        private final int stringIndex;
        private final int soundIndex;
        private final int duration;
        private final int playerSelector;
        private final int secondaryOperand;
        private final int unitType;
        private final int type;
        private final int modifier;
        private final int flags;
        private final int extension;
        private final int marker;

        Action(int location,
               int stringIndex,
               int soundIndex,
               int duration,
               int playerSelector,
               int secondaryOperand,
               int unitType,
               int type,
               int modifier,
               int flags,
               int extension,
               int marker) {
            this.location         = location;
            this.stringIndex      = stringIndex;
            this.soundIndex       = soundIndex;
            this.duration         = duration;
            this.playerSelector   = playerSelector;
            this.secondaryOperand = secondaryOperand;
            this.unitType         = unitType;
            this.type             = type;
            this.modifier         = modifier;
            this.flags            = flags;
            this.extension        = extension;
            this.marker           = marker;
        }

        /**
         * @return the location field (the location number, or the mask of a masked Set Deaths)
         */
        public int getLocation() {
            return this.location;
        }

        /**
         * @return the map string index
         */
        public int getStringIndex() {
            return this.stringIndex;
        }

        /**
         * @return the sound string index
         */
        public int getSoundIndex() {
            return this.soundIndex;
        }

        /**
         * @return the duration field in milliseconds
         */
        public int getDuration() {
            return this.duration;
        }

        /**
         * @return the player selector field
         */
        public int getPlayerSelector() {
            return this.playerSelector;
        }

        /**
         * @return the secondary operand field (amount, second player or unit count)
         */
        public int getSecondaryOperand() {
            return this.secondaryOperand;
        }

        /**
         * @return the unit type field
         */
        public int getUnitType() {
            return this.unitType;
        }

        /**
         * @return the action type
         */
        public int getType() {
            return this.type;
        }

        /**
         * @return the modifier field (number modifier, state or order)
         */
        public int getModifier() {
            return this.modifier;
        }

        /**
         * @return the action flags
         */
        public int getFlags() {
            return this.flags;
        }

        /**
         * @return the extension WORD after the flags
         */
        public int getExtension() {
            return this.extension;
        }

        /**
         * @return the mask marker WORD at the end of the action, whose low byte is the high byte of the extension WORD
         */
        public int getMarker() {
            return this.marker;
        }

        /**
         * @return {@code true} if the mask marker WORD holds the marker {@code 'S','C'} that makes an extended Set Deaths write masked by the location DWORD, {@code false} otherwise
         */
        public boolean isMasked() {
            return this.marker == TriggerRecordCodec.MASK_MARKER;
        }


        /**
         * Runs the action for the player whose triggers run.
         * <p>
         * A disabled action finishes without running, as the trigger walk skips it. Otherwise runs the action type's handler of the context's
         * action registry on the running trigger and the action's fields; a type past the registry finishes at once. The action count of the
         * records ends before the first enabled No Action ({@link TriggerDefinition#getActionCount()}).
         *
         * @param context the context of the evaluation
         * @param trigger the running trigger
         * @return {@code true} if the action finished and the next action runs, {@code false} if the trigger waits at this action
         * @throws IllegalArgumentException if the context is not the SC:R trigger context or the trigger not an SC:R running trigger
         */
        @Override
        public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
            if (!(context instanceof ScrTriggerContext scrContext)) {
                throw Exceptions.newIllegalArgumentException("A CHK trigger action runs on the SC:R trigger context, not {0}.", context);
            }

            if (!(trigger instanceof ScrRunningTrigger running)) {
                throw Exceptions.newIllegalArgumentException("A CHK trigger action runs on an SC:R running trigger, not {0}.", trigger);
            }

            if ((this.flags & TriggerFlags.ACTION_DISABLED) != 0) {
                return true;
            }

            return this.type >= scrContext.getActionRegistry().getSlotCount() || TriggerActionsUtils.executeAction(scrContext, running, this);
        }
    }

    private final @NotNull Condition @NotNull [] conditions;
    private final @NotNull Action @NotNull [] actions;
    private final byte @NotNull [] ownerSelectors;

    /**
     * The factor and the constant of {@link #computeStateHash}, kept from its first hash; a factor of {@code 0} means none is kept, as the factor
     * is a power of {@code 31}, odd and never {@code 0}.
     */
    private int hashFactor;
    private int hashConstant;

    /**
     * Creates a {@link TriggerDefinition} instance.
     *
     * @param conditions     the conditions of the record
     * @param actions        the actions of the record
     * @param ownerSelectors the owner selector bytes, one per player selector
     */
    TriggerDefinition(@NotNull Condition @NotNull [] conditions, @NotNull Action @NotNull [] actions, byte @NotNull [] ownerSelectors) {
        this.conditions     = conditions;
        this.actions        = actions;
        this.ownerSelectors = ownerSelectors;

        this.hashFactor   = 0;
        this.hashConstant = 0;
    }

    /**
     * @return the number of conditions
     */
    @Override
    public int getConditionCount() {
        for (int index = 0; index < this.conditions.length; index++) {
            Condition condition = this.conditions[index];

            if ((condition.flags & TriggerFlags.CONDITION_DISABLED) == 0 && condition.type == TriggerConditionIds.NO_CONDITION) {
                return index;
            }
        }

        return this.conditions.length;
    }

    /**
     * Returns a condition.
     * <p>
     * Serves each of the {@code 16} conditions of the record, also those from the count on.
     *
     * @param index the condition index, {@code 0} up to {@code 15}
     * @return the condition
     * @throws IndexOutOfBoundsException if the index is out of range
     */
    @Override
    public @NotNull Condition getCondition(int index) {
        return this.conditions[index];
    }

    /**
     * @return the number of actions
     */
    @Override
    public int getActionCount() {
        for (int index = 0; index < this.actions.length; index++) {
            Action action = this.actions[index];

            if ((action.flags & TriggerFlags.ACTION_DISABLED) == 0 && action.type == TriggerActionIds.NO_ACTION) {
                return index;
            }
        }

        return this.actions.length;
    }

    /**
     * Returns an action.
     * <p>
     * Serves each of the {@code 64} actions of the record, also those from the count on.
     *
     * @param index the action index, {@code 0} up to {@code 63}
     * @return the action
     * @throws IndexOutOfBoundsException if the index is out of range
     */
    @Override
    public @NotNull Action getAction(int index) {
        return this.actions[index];
    }

    /**
     * @param index the player selector
     * @return the unsigned owner selector byte
     */
    int getOwnerSelector(int index) {
        return this.ownerSelectors[index] & BYTE_MASK;
    }


    /**
     * Adds every field of the definition to a diagnostic hash, except the started bit of each action's flags ({@link TriggerFlags#ACTION_STARTED}):
     * the execution of the record holds that bit ({@link ScrRunningTrigger#startedActions}), and a definition decoded from an exported record
     * carries the execution's bit.
     * <p>
     * The fields fold into the preceding hash as {@code hash = 31 * hash + field}, so the result is {@code factor * hash + constant} in
     * {@code int} arithmetic. The definition is immutable and keeps both from its first hash.
     *
     * @param hash the preceding hash
     * @return the hash including this definition
     */
    int computeStateHash(int hash) {
        if (this.hashFactor == 0) {
            this.hashConstant = this.foldFields(0);
            this.hashFactor   = this.foldFields(1) - this.hashConstant;
        }

        return this.hashFactor * hash + this.hashConstant;
    }

    /**
     * Folds every hashed field into a preceding hash, one field at a time.
     *
     * @param hash the preceding hash
     * @return the hash including every hashed field
     */
    private int foldFields(int hash) {
        for (Condition condition : this.conditions) {
            hash = HASH_MULTIPLIER * hash + condition.location;
            hash = HASH_MULTIPLIER * hash + condition.playerSelector;
            hash = HASH_MULTIPLIER * hash + condition.amount;
            hash = HASH_MULTIPLIER * hash + condition.unitType;
            hash = HASH_MULTIPLIER * hash + condition.comparison;
            hash = HASH_MULTIPLIER * hash + condition.type;
            hash = HASH_MULTIPLIER * hash + condition.resourceType;
            hash = HASH_MULTIPLIER * hash + condition.flags;
            hash = HASH_MULTIPLIER * hash + condition.extension;
        }

        for (Action action : this.actions) {
            hash = HASH_MULTIPLIER * hash + action.location;
            hash = HASH_MULTIPLIER * hash + action.stringIndex;
            hash = HASH_MULTIPLIER * hash + action.soundIndex;
            hash = HASH_MULTIPLIER * hash + action.duration;
            hash = HASH_MULTIPLIER * hash + action.playerSelector;
            hash = HASH_MULTIPLIER * hash + action.secondaryOperand;
            hash = HASH_MULTIPLIER * hash + action.unitType;
            hash = HASH_MULTIPLIER * hash + action.type;
            hash = HASH_MULTIPLIER * hash + action.modifier;
            hash = HASH_MULTIPLIER * hash + (action.flags & ~TriggerFlags.ACTION_STARTED);
            hash = HASH_MULTIPLIER * hash + action.extension;
            hash = HASH_MULTIPLIER * hash + action.marker;
        }

        for (byte ownerSelector : this.ownerSelectors) {
            hash = HASH_MULTIPLIER * hash + (ownerSelector & BYTE_MASK);
        }

        return hash;
    }

    /**
     * Creates a {@link TriggerDefinition} instance with replacement conditions, actions or owner selectors.
     *
     * @param conditions     the replacement conditions, or {@code null} to keep these
     * @param actions        the replacement actions, or {@code null} to keep these
     * @param ownerSelectors the replacement owner selector bytes, or {@code null} to keep these
     * @return the created {@link TriggerDefinition} instance
     */
    @NotNull TriggerDefinition createReplacement(@NotNull Condition @Nullable [] conditions,
                                                 @NotNull Action @Nullable [] actions,
                                                 byte @Nullable [] ownerSelectors) {
        return new TriggerDefinition(conditions != null ? conditions : this.conditions,
                                     actions != null ? actions : this.actions,
                                     ownerSelectors != null ? ownerSelectors : this.ownerSelectors);
    }

    /**
     * Copies the conditions, to replace some of them in a new definition.
     *
     * @return a copy of the conditions
     */
    @NotNull Condition @NotNull [] copyConditions() {
        return this.conditions.clone();
    }

    /**
     * Copies the actions, to replace some of them in a new definition.
     *
     * @return a copy of the actions
     */
    @NotNull Action @NotNull [] copyActions() {
        return this.actions.clone();
    }

    /**
     * Creates a {@link TriggerDefinition} instance with one condition replaced.
     *
     * @param index     the condition index
     * @param condition the replacement condition
     * @return the created {@link TriggerDefinition} instance
     */
    @NotNull TriggerDefinition withCondition(int index, @NotNull Condition condition) {
        Condition[] replaced = this.conditions.clone();

        replaced[index] = condition;

        return new TriggerDefinition(replaced, this.actions, this.ownerSelectors);
    }

    /**
     * Creates a {@link TriggerDefinition} instance with one action replaced.
     *
     * @param index  the action index
     * @param action the replacement action
     * @return the created {@link TriggerDefinition} instance
     */
    @NotNull TriggerDefinition withAction(int index, @NotNull Action action) {
        Action[] replaced = this.actions.clone();

        replaced[index] = action;

        return new TriggerDefinition(this.conditions, replaced, this.ownerSelectors);
    }

    /**
     * Creates a {@link TriggerDefinition} instance with one owner selector byte replaced.
     *
     * @param index the player selector
     * @param value the owner byte in the low eight bits
     * @return the created {@link TriggerDefinition} instance
     */
    @NotNull TriggerDefinition withOwnerSelector(int index, int value) {
        byte[] replaced = this.ownerSelectors.clone();

        replaced[index] = (byte) value;

        return new TriggerDefinition(this.conditions, this.actions, replaced);
    }
}
