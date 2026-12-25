package org.fogofwarlabs.sc4j.scr.client.glue.menu;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueContext;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreenRegistry;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.CampaignScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.CinematicScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.EstablishingShotScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.LoadSavedGameScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Registers every glue destination and its intro, credits and ending transitions.
 */
public final class NativeGlueScreensUtils {
    /**
     * The music of Show Credits.
     */
    private static final @NotNull String CREDITS_MUSIC = "terran2";
    /**
     * The music of the ending.
     */
    private static final @NotNull String ENDING_MUSIC = "protoss3";

    /**
     * The epilogue script of the StarCraft ending.
     */
    private static final @NotNull String EPILOGUE = "epilog";
    /**
     * The epilogue script of the Brood War ending.
     */
    private static final @NotNull String EXPANSION_EPILOGUE = "epilogX";

    /**
     * Registers the menu, campaign, multiplayer and cinematic destinations.
     *
     * @param registry the screen registry of the glue
     */
    public static void register(@NotNull GlueScreenRegistry registry) {
        registry.register(GlueNavigator.Destination.MAIN_MENU, context -> new MainMenuScreen());
        registry.register(GlueNavigator.Destination.LOGIN, context -> new LoginScreen(GlueNavigator.Destination.MAIN_MENU));
        registry.register(GlueNavigator.Destination.CAMPAIGN, context -> new CampaignScreen(context.isExpansion()));
        registry.register(GlueNavigator.Destination.CUSTOM_GAME, context -> new CustomGameScreen());
        registry.register(GlueNavigator.Destination.REPLAY_LIST, context -> new ReplayListScreen());
        registry.register(GlueNavigator.Destination.SAVED_GAME_LIST, context -> new LoadSavedGameScreen());
        registry.register(GlueNavigator.Destination.CONNECTION, context -> new ConnectionScreen());
        registry.register(GlueNavigator.Destination.GAME_LIST,
                          context -> context.isBeaconLinkSelected() ? new RoomListScreen() : new GameListScreen());
        registry.register(GlueNavigator.Destination.CREATE_GAME, context -> new CreateGameScreen());
        registry.register(GlueNavigator.Destination.GAME_LOBBY, context -> new GameLobbyScreen());
        registry.register(GlueNavigator.Destination.CHANNEL_CHAT, context -> new ChannelChatScreen());
        registry.register(GlueNavigator.Destination.CREDITS, context -> createCreditsScreen(context, CREDITS_MUSIC));
        registry.register(GlueNavigator.Destination.ENDING,
                          context -> new EstablishingShotScreen(context.isExpansion() ? EXPANSION_EPILOGUE : EPILOGUE,
                                                                ENDING_MUSIC,
                                                                () -> context.getNavigator().replace(createCreditsScreen(context, null))));
        registry.register(GlueNavigator.Destination.HOTKEYS, context -> new HotkeysScreen());
        registry.register(GlueNavigator.Destination.INTRO,
                          context -> new CinematicScreen(List.of(CinematicScreen.BLIZZARD,
                                                                 context.isExpansion() ? CinematicScreen.EXPANSION_INTRO : CinematicScreen.INTRO),
                                                         createMainMenuAction(context)));
    }

    /**
     * Creates a {@link CreditsScreen} instance that returns to the main menu when the credits end.
     *
     * @param context the glue context of the transition
     * @param music   the glue music track the credits start, or {@code null} to keep the current music
     * @return the created {@link CreditsScreen} instance
     */
    private static @NotNull CreditsScreen createCreditsScreen(@NotNull GlueContext context, @Nullable String music) {
        return new CreditsScreen(music, createMainMenuAction(context));
    }

    /**
     * Creates a {@link Runnable} instance that shows {@link GlueNavigator.Destination#MAIN_MENU} after a credits or intro transition.
     *
     * @param context the glue context of the transition
     * @return the created {@link Runnable} instance
     */
    private static @NotNull Runnable createMainMenuAction(@NotNull GlueContext context) {
        return () -> context.getNavigator().show(GlueNavigator.Destination.MAIN_MENU);
    }

    /**
     * Creates a {@link NativeGlueScreensUtils} instance.
     */
    private NativeGlueScreensUtils() {
    }
}
