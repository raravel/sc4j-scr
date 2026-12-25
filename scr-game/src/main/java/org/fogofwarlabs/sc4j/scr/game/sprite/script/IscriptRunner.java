package org.fogofwarlabs.sc4j.scr.game.sprite.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationInterpreter;
import org.fogofwarlabs.sc4j.engine.animation.system.ContextStack;
import org.fogofwarlabs.sc4j.engine.animation.system.InstructionBudgetExhaustedException;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction.ScrImageTarget;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.load.ScrIscriptOffsets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the iscript program of a game on the visual state of an image pool ({@link VisualState}) as an engine {@link AnimationInterpreter}: the
 * instructions are {@link AnimationInstruction}s of the program that run with an {@link AnimationContext} of this runner, whose animated entity is
 * the game's {@link ScrImageTarget} and whose call stack is the one return address of the image. The state holds the native iscript values raw:
 * the animation is the raw animation kind, the iscript header the raw program, the program counter the position as a WORD offset of
 * {@code iscript.bin}, the return address the call entry at level {@code 0} (on the stack while the call depth is {@code 1}) and the wait the wait
 * timer. The runner converts the offsets to program positions and back with the offset map of the program ({@link ScrIscriptOffsets}); the
 * contexts of the nesting levels are reused ({@link ContextStack}), so running allocates nothing.
 * <p>
 * An update of an image that runs its program does exactly one of these:
 * <ul>
 *     <li>with a wait timer above {@code 0}, counts it down by one and runs no instruction;</li>
 *     <li>otherwise runs instructions from the stored offset, each going on at the program's next position
 *     ({@link AnimationProgram#getNextPosition}) unless it jumps, until one returns {@link AnimationStep#WAIT} (the timer becomes the
 *     instruction's ticks minus one and the offset the next one) or {@link AnimationStep#END} (the image stops running, the offset is the one
 *     after the instruction).</li>
 * </ul>
 * The instructions act on the image, its sprite and its unit context through the target, so an update that runs instructions needs the target
 * to have entered the image: the game's {@link IscriptExecutor} enters it before every update it starts, in the game's own frame order, and an
 * update of an image the target has not entered fails. An instruction may start a nested update of another image, or of the same one, on the
 * same runner, for example when it creates an image that runs its Init script at once: each nesting level has its own context, and the outer
 * update goes on from its own position when the nested one returns.
 * <p>
 * A bounded update ({@link #update(VisualState, Entity, InstructionBudget)}) takes one instruction from its budget before each instruction and
 * stores the offset of each instruction before running it, so that nested updates see where the image is and a failure leaves the offset at the
 * failing instruction; a used-up budget fails with an {@link InstructionBudgetExhaustedException} before the instruction runs. An update without
 * a budget gives its instructions an unlimited budget that it never takes from and stores the offset only when the program waits or ends.
 * <p>
 * Determinism contract: instructions run in program order and draw random values only from the game's random generator; the runner itself draws
 * nothing. An update that runs more instructions than the instruction limit without pausing, or runs past the end of its program, fails with
 * an {@link IllegalStateException}.
 */
public final class IscriptRunner implements AnimationInterpreter {
    /**
     * The capacity of an image's call stack: its one return address.
     */
    public static final int CALL_STACK_CAPACITY = 1;

    /**
     * The level of the return address on an image's call stack.
     */
    private static final int RETURN_ADDRESS_LEVEL = 0;

    /**
     * The context of one nesting level of a runner: the image being updated at that level, the visual state of its pool and its position in the
     * program.
     */
    private static final class RunnerContext implements AnimationContext, CallStack {
        private final @NotNull IscriptRunner runner;

        private @Nullable VisualState state;
        private @Nullable Entity image;
        private @NotNull InstructionBudget budget;

        private int position;
        private int nextPosition;
        private int waitTicks;

        private RunnerContext(@NotNull IscriptRunner runner) {
            this.runner = runner;

            this.state  = null;
            this.image  = null;
            this.budget = runner.unboundedBudget;

            this.position     = 0;
            this.nextPosition = 0;
            this.waitTicks    = 1;
        }

        private void enter(@NotNull VisualState state, @NotNull Entity image, @NotNull InstructionBudget budget) {
            this.state  = state;
            this.image  = image;
            this.budget = budget;
        }

        private void begin(int position) {
            this.position     = position;
            this.nextPosition = this.runner.program.getNextPosition(position);
            this.waitTicks    = 1;
        }

        private @NotNull VisualState requireState() {
            VisualState entered = this.state;

            if (entered == null) {
                throw Exceptions.newIllegalStateException("No image is being updated.");
            }

            return entered;
        }

        private @NotNull Entity requireImage() {
            Entity entered = this.image;

            if (entered == null) {
                throw Exceptions.newIllegalStateException("No image is being updated.");
            }

            return entered;
        }

        /**
         * @return the animated entity
         */
        @Override
        public @NotNull Animated getAnimated() {
            return this.runner.target;
        }

        /**
         * @return the running program
         */
        @Override
        public @NotNull AnimationProgram getProgram() {
            return this.runner.program;
        }

        /**
         * @return the position of the executing instruction in the program
         */
        @Override
        public int getPosition() {
            return this.position;
        }

        /**
         * Sets the position the program continues at after this instruction.
         *
         * @param position the position, {@code 0} up to the program length minus one
         * @throws IndexOutOfBoundsException if the position is outside the program
         */
        @Override
        public void jump(int position) {
            AnimationProgram running = this.runner.program;

            if (!running.contains(position)) {
                throw Exceptions.newIndexOutOfBoundsException("The jump target {0} lies outside the program {1}.", position, running);
            }

            this.nextPosition = position;
        }

        /**
         * Sets how many updates a {@link AnimationStep#WAIT} pauses the program.
         *
         * @param ticks the number of updates, at least {@code 1}
         * @throws IllegalArgumentException if the ticks are below {@code 1}
         */
        @Override
        public void setWait(int ticks) {
            if (ticks < 1) {
                throw Exceptions.newIllegalArgumentException("A wait lasts at least 1 tick: {0}", ticks);
            }

            this.waitTicks = ticks;
        }

        /**
         * @return the call stack of the animated entity
         */
        @Override
        public @NotNull CallStack getCallStack() {
            return this;
        }

        /**
         * @return the instruction budget of the update, shared with the nested updates the instruction starts
         */
        @Override
        public @NotNull InstructionBudget getInstructionBudget() {
            return this.budget;
        }

        /**
         * @return the random generator of the game
         */
        @Override
        public @NotNull DeterministicRandom getRandom() {
            return this.runner.random;
        }

        /**
         * Finds an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service, or {@code null} if the game has none of the interface
         */
        @Override
        public <S extends AnimationService> @Nullable S find(@NotNull Class<S> type) {
            return this.runner.services.find(type);
        }

        /**
         * Returns an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service
         * @throws IllegalStateException if the game has no service of the interface
         */
        @Override
        public <S extends AnimationService> @NotNull S require(@NotNull Class<S> type) {
            return this.runner.services.require(type);
        }

        /**
         * @return {@code 1}
         */
        @Override
        public int getCapacity() {
            return this.requireState().getCallStackCapacity();
        }

        /**
         * @return the number of return positions on the stack
         */
        @Override
        public int getDepth() {
            return this.requireState().getCallDepth(this.requireImage());
        }

        /**
         * Returns one return position on the stack.
         *
         * @param level the level, {@code 0} (the oldest) up to {@link #getDepth()} minus one
         * @return the return position
         * @throws IndexOutOfBoundsException if the stack holds no position at the level
         */
        @Override
        public int get(int level) {
            if (level < 0 || level >= this.getDepth()) {
                throw Exceptions.newIndexOutOfBoundsException("The call stack of image {0} holds no position at level {1}.",
                                                              this.requireImage().getIndex(), level);
            }

            return this.runner.toPosition(getReturnAddress(this.requireState(), this.requireImage()));
        }

        /**
         * Pushes a return position.
         *
         * @param returnPosition the position a later {@link #pop} returns
         * @throws IllegalStateException if the stack is full
         */
        @Override
        public void push(int returnPosition) {
            if (this.getDepth() == this.getCapacity()) {
                throw Exceptions.newIllegalStateException("The call stack of image {0} is full at position {1} of {2}.",
                                                          this.requireImage().getIndex(), this.position, this.runner.program);
            }

            setReturnAddress(this.requireState(), this.requireImage(), this.runner.offsets.getOffset(returnPosition));
        }

        /**
         * Pops the newest return position.
         *
         * @return the return position
         * @throws IllegalStateException if the stack is empty
         */
        @Override
        public int pop() {
            if (this.getDepth() == 0) {
                throw Exceptions.newIllegalStateException("The call stack of image {0} is empty at position {1} of {2}.",
                                                          this.requireImage().getIndex(), this.position, this.runner.program);
            }

            VisualState state = this.requireState();
            Entity image = this.requireImage();

            state.setCallDepth(image, 0);

            return this.runner.toPosition(getReturnAddress(state, image));
        }

        /**
         * Removes every return position.
         */
        @Override
        public void clear() {
            this.requireState().setCallDepth(this.requireImage(), 0);
        }
    }

    /**
     * Starts an animation of an image at a WORD offset its iscript header entry gives, as the native animation start does: the animation and the
     * program counter are set, the return address and the wait are cleared and the image runs; the iscript header stays. No instruction runs.
     * <p>
     * The state starts the animation raw and keeps the call stack ({@link VisualState#startRaw}), then the return address is cleared, which puts
     * it on the stack.
     *
     * @param state         the visual state of the image's pool
     * @param image         the image
     * @param animationType the animation type
     * @param offset        the WORD offset the header entry gives for the animation
     */
    public static void startAtOffset(@NotNull VisualState state, @NotNull Entity image, int animationType, int offset) {
        state.startRaw(image, state.getRawAnimationSet(image), animationType, state.getRawProgram(image), offset, true);

        setReturnAddress(state, image, 0);
    }

    /**
     * Returns the return address of an image, on its call stack or not.
     *
     * @param state the visual state of the image's pool
     * @param image the image
     * @return the return address
     */
    public static int getReturnAddress(@NotNull VisualState state, @NotNull Entity image) {
        return state.getCallEntry(image, RETURN_ADDRESS_LEVEL);
    }

    /**
     * Sets the return address of an image, which puts it on the image's call stack.
     *
     * @param state         the visual state of the image's pool
     * @param image         the image
     * @param returnAddress the return address
     */
    public static void setReturnAddress(@NotNull VisualState state, @NotNull Entity image, int returnAddress) {
        state.setCallEntry(image, RETURN_ADDRESS_LEVEL, returnAddress);
        state.setCallDepth(image, CALL_STACK_CAPACITY);
    }

    private final @NotNull AnimationProgram program;
    private final @NotNull ScrIscriptOffsets offsets;
    private final @NotNull AnimationLibrary library;

    private final @NotNull ScrImageTarget target;
    private final @NotNull AnimationServices services;
    private final @NotNull DeterministicRandom random;

    private final int instructionLimit;
    private final @NotNull InstructionBudget unboundedBudget;

    private final @NotNull ContextStack<RunnerContext> contexts;

    /**
     * Creates an {@link IscriptRunner} instance.
     *
     * @param program          the iscript program of the game
     * @param offsets          the offset map of the program
     * @param library          the iscript library of the game, whose set indices are the iscript header IDs and whose kinds are the animation types
     * @param target           the image, sprite and unit of the current update, the animated entity of every context
     * @param services         the effect services of the game
     * @param random           the random generator of the game
     * @param instructionLimit the number of instructions one update may run, at least {@code 1}
     * @throws IllegalArgumentException if the instruction limit is below {@code 1}
     */
    public IscriptRunner(@NotNull AnimationProgram program, @NotNull ScrIscriptOffsets offsets, @NotNull AnimationLibrary library,
                         @NotNull ScrImageTarget target, @NotNull AnimationServices services, @NotNull DeterministicRandom random,
                         int instructionLimit) {
        if (instructionLimit < 1) {
            throw Exceptions.newIllegalArgumentException("The instruction limit must be positive: {0}", instructionLimit);
        }

        this.program = program;
        this.offsets = offsets;
        this.library = library;

        this.target   = target;
        this.services = services;
        this.random   = random;

        this.instructionLimit = instructionLimit;
        this.unboundedBudget  = new InstructionBudget(Integer.MAX_VALUE);

        this.contexts = new ContextStack<>(() -> new RunnerContext(this));
    }

    /**
     * @return the number of instructions one update of an entity may run, the nested updates its instructions start included
     */
    @Override
    public int getInstructionLimit() {
        return this.instructionLimit;
    }

    /**
     * @return the iscript program this runner runs
     */
    public @NotNull AnimationProgram getProgram() {
        return this.program;
    }


    /**
     * Starts an animation of a set on an entity; no instruction runs until the next update.
     * <p>
     * The set index is the ID of an iscript header of the library, and the kind an animation type. The header becomes the image's iscript
     * header.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @param set    the animation set of the entity's visual
     * @param kind   the kind
     * @return {@code true} if the animation was started, {@code false} if the set has none of the kind and the state is unchanged
     * @throws IllegalArgumentException if the set or the kind is not registered in the library
     */
    @Override
    public boolean start(@NotNull VisualState state, @NotNull Entity entity, @NotNull AnimationSet set, @NotNull AnimationKind kind) {
        if (!set.contains(kind)) {
            return false;
        }

        int header = this.library.getSets().requireIndex(set);
        int animationType = this.library.getKinds().requireIndex(kind);

        state.setRawProgram(entity, header);
        startAtOffset(state, entity, animationType, this.offsets.getOffset(set.getStartPosition(kind)));

        return true;
    }

    /**
     * Updates one entity once: counts its wait down or runs its program until it waits or ends. An entity whose program does not run is left
     * unchanged.
     * <p>
     * The update runs without a budget. The target enters the image before an update that runs instructions.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws IllegalStateException if the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    @Override
    public boolean update(@NotNull VisualState state, @NotNull Entity entity) {
        return this.run(state, entity, null);
    }

    /**
     * Updates one image as the class description says, taking each instruction from a budget; an image that does not run its program is left
     * as it is and takes nothing from the budget.
     *
     * @param state  the visual state of the image's pool
     * @param image  the image
     * @param budget the budget of this update and of the nested runs its instructions start
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws InstructionBudgetExhaustedException if the budget is used up before an instruction
     * @throws IllegalStateException               if the update reaches the instruction limit or the end of the program, an instruction fails or the update runs instructions on an image the target has not entered
     */
    public boolean update(@NotNull VisualState state, @NotNull Entity image, @NotNull InstructionBudget budget) {
        return this.run(state, image, budget);
    }

    /**
     * Updates one image as the class description says.
     *
     * @param state  the visual state of the image's pool
     * @param image  the image
     * @param budget the budget of a bounded update, or {@code null} for an update without a budget
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     */
    private boolean run(@NotNull VisualState state, @NotNull Entity image, @Nullable InstructionBudget budget) {
        if (!state.isRunning(image) || state.countDown(image)) {
            return true;
        }

        int index = image.getIndex();

        if (!this.target.isCurrentImage(image)) {
            throw Exceptions.newIllegalStateException("The iscript target has not entered the image {0} of this update.", index);
        }

        AnimationProgram running = this.program;
        RunnerContext context = this.contexts.enter();

        context.enter(state, image, budget != null ? budget : this.unboundedBudget);

        try {
            int position = this.toPosition(state.getPosition(image));

            for (int count = 0; count < this.instructionLimit; count++) {
                if (position >= running.getLength()) {
                    throw Exceptions.newIllegalStateException("The image {0} ran past the end of the program {1}.", index, running);
                }

                if (budget != null) {
                    state.setPosition(image, this.offsets.getOffset(position));

                    if (!budget.consume()) {
                        throw InstructionBudgetExhaustedException.create(index, position);
                    }
                }

                context.begin(position);

                AnimationStep step = running.get(position).execute(context);

                position = context.nextPosition;

                if (step == AnimationStep.WAIT) {
                    state.setPosition(image, this.offsets.getOffset(position));
                    state.setWait(image, context.waitTicks - 1);

                    return true;
                }

                if (step == AnimationStep.END) {
                    state.setPosition(image, this.offsets.getOffset(position));
                    state.setRunning(image, false);

                    return false;
                }
            }

            throw Exceptions.newIllegalStateException("The image {0} ran {1} instructions without a pause in the program {2}.",
                                                      index, this.instructionLimit, running);
        } finally {
            this.contexts.exit();
        }
    }

    /**
     * Converts an offset of the state to a program position.
     *
     * @param offset the WORD offset, or {@link ScrIscriptOffsets#OFFSET_COUNT} for the end of the program
     * @return the position; the end of the program for the end offset
     */
    private int toPosition(int offset) {
        return offset < ScrIscriptOffsets.OFFSET_COUNT ? this.offsets.getPosition(offset) : this.program.getLength();
    }
}
