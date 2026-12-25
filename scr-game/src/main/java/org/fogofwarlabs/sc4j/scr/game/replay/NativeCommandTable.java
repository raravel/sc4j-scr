package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the native command types of one command dispatcher ({@link ReplayCommandExecutor}): an {@link ScrCommandType} for every command type
 * byte the native dispatcher has a case for, with its payload codec ({@link ReplayCommandCodecs}, the one codec of the type) and its case,
 * registered in an engine {@link CommandRegistry} by type byte, and the SC4J mod command ({@link ReplayCommandIds#MOD_COMMAND}), which hands
 * its data to the game's simulation plugins. A type byte without a type is not dispatched.
 */
final class NativeCommandTable {
    /**
     * The number of command type bytes.
     */
    static final int TYPE_COUNT = 1 << Byte.SIZE;

    private static <C> void register(@NotNull CommandRegistry<ScrCommandType<?>> registry,
                                     @NotNull ReplayCommandCodec<C> codec,
                                     ScrCommandType.@NotNull Dispatch dispatch,
                                     ScrCommandType.@NotNull Action<C> action,
                                     int @NotNull ... ids) {
        for (int id : ids) {
            requireOwnCodec(codec, id);
            registry.register(new ScrCommandType<>(id, codec, dispatch, action));
        }
    }

    private static <C> void registerWithRequest(@NotNull CommandRegistry<ScrCommandType<?>> registry,
                                                @NotNull ReplayCommandCodec<C> codec,
                                                ScrCommandType.@NotNull Dispatch dispatch,
                                                ScrCommandType.@NotNull RequestAction<C> action,
                                                int @NotNull ... ids) {
        for (int id : ids) {
            requireOwnCodec(codec, id);
            registry.register(ScrCommandType.ofRequest(id, codec, dispatch, action));
        }
    }

    private static <C> void registerWithIssuer(@NotNull CommandRegistry<ScrCommandType<?>> registry,
                                               @NotNull ReplayCommandCodec<C> codec,
                                               ScrCommandType.@NotNull Dispatch dispatch,
                                               ScrCommandType.@NotNull IssuerAction<C> action,
                                               int id) {
        requireOwnCodec(codec, id);
        registry.register(new ScrCommandType<>(id, codec, dispatch, action));
    }

    private static void requireOwnCodec(@NotNull ReplayCommandCodec<?> codec, int id) {
        if (ReplayCommandCodecs.find(id) != codec) {
            throw Exceptions.newIllegalStateException("The command type {0} is registered with another codec than its own.", id);
        }
    }


    private final @NotNull ReplayCommandExecutor executor;
    private final int instructionLimit;

    /**
     * Creates a {@link NativeCommandTable} instance for one dispatcher.
     *
     * @param executor         the dispatcher whose playback the session cases use
     * @param instructionLimit the instruction budget of each iscript run of the dispatcher
     */
    NativeCommandTable(@NotNull ReplayCommandExecutor executor, int instructionLimit) {
        this.executor         = executor;
        this.instructionLimit = instructionLimit;
    }

    /**
     * Creates the command types.
     *
     * @return the created registry, frozen, with {@link #TYPE_COUNT} ids
     */
    @NotNull CommandRegistry<ScrCommandType<?>> createTypes() {
        CommandRegistry<ScrCommandType<?>> registry = new CommandRegistry<>(TYPE_COUNT);

        this.registerSession(registry);
        this.registerPlayer(registry);
        this.registerProduction(registry);
        this.registerUnits(registry);
        this.registerSelection(registry);

        registry.freeze();

        return registry;
    }

    private void registerSession(@NotNull CommandRegistry<ScrCommandType<?>> registry) {
        ReplayCommandCodec<ReplayRawCommand> raw = ReplayRawCommand.CODEC;

        register(registry, raw, ScrCommandType.Dispatch.MARKER, (game, commandPlayer, command) -> {
        }, ReplayCommandIds.KEEP_ALIVE, ReplayCommandIds.SYNC);
        register(registry,
                 raw,
                 ScrCommandType.Dispatch.SESSION,
                 (game, commandPlayer, command) -> ReplayCommandExecutor.restartGame(game),
                 ReplayCommandIds.RESTART_GAME);
        register(registry,
                 ReplayValueCommand.DWORD,
                 ScrCommandType.Dispatch.SESSION,
                 (game, commandPlayer, command) -> this.executor.seekReplay(game, command.getValue()),
                 ReplayCommandIds.REPLAY_SEEK);
        // The dispatcher consumes these session commands without a simulation effect.
        register(registry, raw, ScrCommandType.Dispatch.SESSION, (game, commandPlayer, command) -> {
                 }, ReplayCommandIds.SAVE_GAME, ReplayCommandIds.LOAD_GAME, ReplayCommandIds.LATENCY, ReplayCommandIds.REPLAY_SPEED,
                 ReplayCommandIds.TURN_RATE, ReplayCommandIds.DYNAMIC_TURN_RATE);

        register(registry,
                 raw,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> this.executor.pauseOrResume(game, commandPlayer, true),
                 ReplayCommandIds.PAUSE);
        register(registry,
                 raw,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> this.executor.pauseOrResume(game, commandPlayer, false),
                 ReplayCommandIds.RESUME);
        register(registry,
                 ReplayChatCommand.CODEC,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> game.getInterfaceLink().getMessageLines().writeChat(command.getSender(), command.copyText()),
                 ReplayCommandIds.CHAT);
        register(registry, ReplayValueCommand.BYTE, ScrCommandType.Dispatch.SELECTION, (game, commandPlayer, command) -> {
            if (command.getValue() < GameSpeed.SPEED_COUNT) {
                game.setRequestedGameSpeed(command.getValue());
            }
        }, ReplayCommandIds.GAME_SPEED);
        register(registry,
                 ReplayValueCommand.DWORD,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> game.getGameCheats().apply(command.getValue(), commandPlayer, this.instructionLimit),
                 ReplayCommandIds.CHEAT);
        // The minimap ping has no simulation-state effect.
        register(registry, ReplayPositionCommand.CODEC, ScrCommandType.Dispatch.SELECTION, (game, commandPlayer, command) -> {
        }, ReplayCommandIds.MINIMAP_PING);
        // The plugins receive the issuing record, not its command player (a team's leader); a game without simulation plugins runs the mod
        // command without an effect.
        registerWithIssuer(registry, ReplayModCommand.CODEC, ScrCommandType.Dispatch.SESSION, (game, issuer, commandPlayer, command) -> {
            ScrSimulationPlugins simulation = game.getSimulationPlugins();

            if (simulation != null) {
                simulation.runModCommand(issuer, command.copyData());
            }
        }, ReplayCommandIds.MOD_COMMAND);
    }

    private void registerPlayer(@NotNull CommandRegistry<ScrCommandType<?>> registry) {
        register(registry,
                 ReplayValueCommand.WORD,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> game.getPlayerDeparture().setSharedVision(commandPlayer, command.getValue()),
                 ReplayCommandIds.VISION);
        register(registry,
                 ReplayValueCommand.DWORD,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> game.getPlayerDeparture().setAlliances(commandPlayer, command.getValue()),
                 ReplayCommandIds.ALLIANCE);
        // The departure reason is the signed payload byte.
        register(registry,
                 ReplayValueCommand.BYTE,
                 ScrCommandType.Dispatch.SELECTION,
                 (game, commandPlayer, command) -> game.getPlayerDeparture().leave(commandPlayer, (byte) command.getValue(), this.instructionLimit),
                 ReplayCommandIds.LEAVE_GAME);
    }

    private void registerProduction(@NotNull CommandRegistry<ScrCommandType<?>> registry) {
        ReplayCommandCodec<ReplayRawCommand> raw = ReplayRawCommand.CODEC;
        ScrCommandType.Dispatch dispatch = ScrCommandType.Dispatch.SELECTION;

        registerWithRequest(registry, ReplayBuildCommand.CODEC, dispatch, (game, request, command) -> {
            game.getUnitCommands().build(request, command.getOrder(), command.getUnitType(), command.getTileX(), command.getTileY(),
                                         this.instructionLimit);
        }, ReplayCommandIds.BUILD);
        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitConstruction().cancelSelected(request, false),
                            ReplayCommandIds.CANCEL_BUILD);
        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitConstruction().cancelSelected(request, true),
                            ReplayCommandIds.CANCEL_MORPH);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitResearch().research(request, command.getValue()),
                            ReplayCommandIds.TECH);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitResearch().upgrade(request, command.getValue()),
                            ReplayCommandIds.UPGRADE);
        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitResearch().cancelSelected(request),
                            ReplayCommandIds.CANCEL_TECH, ReplayCommandIds.CANCEL_UPGRADE);
        registerWithRequest(registry,
                            ReplayValueCommand.WORD,
                            dispatch,
                            (game, request, command) -> game.getProductionQueueCommands().cancelEntry(request, command.getValue()),
                            ReplayCommandIds.CANCEL_TRAIN);
        registerWithRequest(registry,
                            ReplayValueCommand.WORD,
                            dispatch,
                            (game, request, command) -> game.getUnitProduction().train(request, command.getValue()),
                            ReplayCommandIds.TRAIN);
        registerWithRequest(registry,
                            ReplayValueCommand.WORD,
                            dispatch,
                            (game, request, command) -> game.getUnitProduction().morph(request, command.getValue()),
                            ReplayCommandIds.UNIT_MORPH, ReplayCommandIds.BUILDING_MORPH);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitAddons().cancelSelected(commandPlayer, this.instructionLimit),
                 ReplayCommandIds.CANCEL_ADDON);
        registerWithRequest(registry,
                            ReplayPositionCommand.CODEC,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().liftOff(request, command.getX(), command.getY(),
                                                                                       this.instructionLimit),
                            ReplayCommandIds.LIFT_OFF);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitHangar().trainFighter(commandPlayer),
                 ReplayCommandIds.TRAIN_FIGHTER);
    }

    private void registerUnits(@NotNull CommandRegistry<ScrCommandType<?>> registry) {
        ReplayCommandCodec<ReplayRawCommand> raw = ReplayRawCommand.CODEC;
        ScrCommandType.Dispatch dispatch = ScrCommandType.Dispatch.SELECTION;

        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().orderNothing(request, this.instructionLimit),
                            ReplayCommandIds.ORDER_NOTHING);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getArchonOrders().merge(commandPlayer, false, this.instructionLimit),
                 ReplayCommandIds.MERGE_ARCHON);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getArchonOrders().merge(commandPlayer, true, this.instructionLimit),
                 ReplayCommandIds.MERGE_DARK_ARCHON);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitTechnology().cancelNuke(commandPlayer),
                 ReplayCommandIds.CANCEL_NUKE);
        register(registry,
                 ReplayValueCommand.BYTE,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitTechnology().cloak(commandPlayer, true),
                 ReplayCommandIds.CLOAK);
        register(registry,
                 ReplayValueCommand.BYTE,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitTechnology().cloak(commandPlayer, false),
                 ReplayCommandIds.DECLOAK);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().siege(request, true, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.SIEGE);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().siege(request, false, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.UNSIEGE);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().burrow(request, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.BURROW);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().unburrow(request, this.instructionLimit),
                            ReplayCommandIds.UNBURROW);
        register(registry,
                 raw,
                 dispatch,
                 (game, commandPlayer, command) -> game.getUnitTechnology().stimPack(commandPlayer, this.instructionLimit),
                 ReplayCommandIds.STIM);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().unloadAll(request, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.UNLOAD_ALL);

        ScrCommandType.Action<ReplayValueCommand> unload = (game, commandPlayer, command) ->
                game.getUnitTransport().unload(commandPlayer,
                                               game.getUnitSystem().requireUnitPool().resolveHandle(command.getValue()),
                                               this.instructionLimit);

        register(registry, ReplayValueCommand.WORD, dispatch, unload, ReplayCommandIds.UNLOAD);
        register(registry, ReplayValueCommand.DWORD, dispatch, unload, ReplayCommandIds.UNLOAD_121);
        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().stopHangar(request, ScrOrderIds.CARRIER_STOP, this.instructionLimit),
                            ReplayCommandIds.CARRIER_STOP);
        registerWithRequest(registry,
                            raw,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().stopHangar(request, ScrOrderIds.REAVER_STOP, this.instructionLimit),
                            ReplayCommandIds.REAVER_STOP);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().returnCargo(request, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.RETURN_CARGO);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().holdPosition(request, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.HOLD_POSITION);
        registerWithRequest(registry,
                            ReplayValueCommand.BYTE,
                            dispatch,
                            (game, request, command) -> game.getUnitCommands().stop(request, command.isSet(), this.instructionLimit),
                            ReplayCommandIds.STOP);

        ScrCommandType.RequestAction<ReplayTargetCommand> order = (game, request, command) ->
                game.getUnitCommands().order(request,
                                             command.getOrderId(),
                                             command.getX(), command.getY(),
                                             game.getUnitSystem().requireUnitPool().resolveHandle((int) command.getTargetHandle()),
                                             command.getUnitTypeId(),
                                             command.getQueueFlags() != 0,
                                             this.instructionLimit);

        ScrCommandType.Action<ReplayTargetCommand> rightClick = (game, commandPlayer, command) ->
                game.getUnitCommands().rightClick(commandPlayer,
                                                  command.getX(), command.getY(),
                                                  game.getUnitSystem().requireUnitPool().resolveHandle((int) command.getTargetHandle()),
                                                  command.getUnitTypeId(),
                                                  command.getQueueFlags() != 0,
                                                  this.instructionLimit);

        registerWithRequest(registry, ReplayCommandCodecs.TARGETED_ORDER, dispatch, order, ReplayCommandIds.TARGETED_ORDER);
        registerWithRequest(registry, ReplayCommandCodecs.TARGETED_ORDER_121, dispatch, order, ReplayCommandIds.TARGETED_ORDER_121);
        register(registry, ReplayCommandCodecs.RIGHT_CLICK, dispatch, rightClick, ReplayCommandIds.RIGHT_CLICK);
        register(registry, ReplayCommandCodecs.RIGHT_CLICK_121, dispatch, rightClick, ReplayCommandIds.RIGHT_CLICK_121);
    }

    private void registerSelection(@NotNull CommandRegistry<ScrCommandType<?>> registry) {
        register(registry, ReplayHotkeyCommand.CODEC, ScrCommandType.Dispatch.SELECTION, (game, commandPlayer, command) -> {
            UnitSelection selection = game.requireSelection();

            selection.executeControlGroup(game, commandPlayer, command.getGroup(), command.getOperation());
        }, ReplayCommandIds.HOTKEY);

        List<ReplayCommandCodec<ReplaySelectionCommand>> codecs = List.of(ReplayCommandCodecs.SELECT, ReplayCommandCodecs.SELECT_ADD,
                                                                          ReplayCommandCodecs.SELECT_REMOVE, ReplayCommandCodecs.SELECT_121,
                                                                          ReplayCommandCodecs.SELECT_ADD_121, ReplayCommandCodecs.SELECT_REMOVE_121);
        int[] ids = {ReplayCommandIds.SELECT, ReplayCommandIds.SELECT_ADD, ReplayCommandIds.SELECT_REMOVE,
                     ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_ADD_121, ReplayCommandIds.SELECT_REMOVE_121};

        for (int index = 0; index < ids.length; index++) {
            register(registry, codecs.get(index), ScrCommandType.Dispatch.SELECTION, (game, commandPlayer, command) -> {
                UnitSelection selection = game.requireSelection();

                selection.execute(game, command, commandPlayer);
            }, ids[index]);
        }
    }
}
