package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.render.DisplayColors;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.catalog.ReleaseState;
import org.fogofwarlabs.sc4j.catalog.ReleaseStatus;
import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.MasterFade;
import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraControl;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.console.ProfileCommands;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.ScreenPointer;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.host.DisplayMode;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.ui.UiKey;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ColorBoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.video.VideoClipDecoder;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.profile.ProfileReport;
import org.fogofwarlabs.sc4j.engine.replay.ReplayAutosave;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationWatchdog;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.audio.*;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.client.cursor.GameCursor;
import org.fogofwarlabs.sc4j.scr.client.cursor.PointerSpeed;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorPresenter;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorResolver;
import org.fogofwarlabs.sc4j.scr.client.debug.*;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueFolders;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.CampaignEpisodes;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.CreateGameScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueLoadPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.client.glue.score.ScoreScreen;
import org.fogofwarlabs.sc4j.scr.client.loading.ClientDataLoadTask;
import org.fogofwarlabs.sc4j.scr.client.loading.HdImageSetLoadTask;
import org.fogofwarlabs.sc4j.scr.client.loading.HdTerrainLoadTask;
import org.fogofwarlabs.sc4j.scr.client.loading.TextTablesLoadTask;
import org.fogofwarlabs.sc4j.scr.client.ui.command.*;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.console.*;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.*;
import org.fogofwarlabs.sc4j.scr.client.ui.input.*;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.*;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ApmAlert;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ApmTracker;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.fogofwarlabs.sc4j.scr.client.ui.portrait.PortraitPlayer;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ForceNamesUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownTextUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.client.world.*;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonSetTable;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandDescription;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.session.*;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TransmissionPortraitTimer;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerPlayerResults;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRacesUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanGameChat;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.render.ClassicSceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.OverlayPass;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdAnimations;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntBinaryOperator;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Runs the SC:R client: its menus, rendering resources, game sessions and replay controls. It presents the presentation effects of the running
 * game's frames as the game's presentation sink ({@link ClientSession#setPresentationSink}).
 */
public final class Main implements PresentationSink {
    private static final @NotNull Logger LOGGER = Logger.of(Main.class);

    /**
     * The unit types with a {@code units.dat} ready sound (types {@code 0..105}).
     */
    private static final int READY_SOUND_TYPES = 106;

    private static final int LEFT_MOUSE_BUTTON_MASK = 0x02;
    private static final int RIGHT_MOUSE_BUTTON_MASK = 0x08;
    private static final int MIDDLE_MOUSE_BUTTON_MASK = 0x20;

    /**
     * The native key state of a held key.
     */
    private static final byte KEY_DOWN = 1;
    /**
     * The native key state of a released key.
     */
    private static final byte KEY_UP = 0;

    private static final int ATTACK_UNIT_BLINK_COUNT = 20;
    private static final int ATTACK_UNIT_BLINK_COLOR = 174;
    private static final int ATTACK_AREA_BLINK_COUNT = 8;
    private static final int ATTACK_AREA_BLINK_COLOR = 0x10;

    private static final int OPAQUE_ARGB = 0xFF000000;

    /**
     * The Zerg race byte of {@link MeleeGameSetup}.
     */
    private static final int ZERG_RACE = 0;
    /**
     * The Terran race byte of {@link MeleeGameSetup}.
     */
    private static final int TERRAN_RACE = 1;
    /**
     * The Protoss race byte of {@link MeleeGameSetup}.
     */
    private static final int PROTOSS_RACE = 2;

    /**
     * The gain of a silent mixer group.
     */
    private static final float SILENT_GAIN = 0.0f;

    /**
     * The blink count of a talking alert.
     */
    private static final int ALERT_BLINK_COUNT = 8;
    /**
     * The colour index of notification alerts.
     */
    private static final int NOTIFICATION_COLOR_INDEX = 0x11;

    /**
     * The score screen's local player after a replay without a human record.
     */
    private static final int REPLAY_VIEWER_SCORE_PLAYER = -1;
    /**
     * The complete unsigned-byte ID space of replay players.
     */
    private static final int REPLAY_PLAYER_ID_COUNT = 256;

    /**
     * The unsupported-region failure message key.
     */
    private static final @NotNull String EUD_UNSUPPORTED_TEXT = "strERROR_NOT_SUPPORTED_EUD_MAP";
    /**
     * The fully unsupported-region failure message key.
     */
    private static final @NotNull String EUD_UNSUPPORTED_AT_ALL_TEXT = "strERROR_NOT_SUPPORTED_AT_ALL_EUD_MAP";
    /**
     * The second-string format of a region failure box.
     */
    private static final @NotNull String EUD_ERROR_FORMAT = "EUD ERROR: 0x%08X";

    /**
     * The targeting prompt key.
     */
    private static final @NotNull String TARGET_PROMPT_KEY = "strTARGET";
    /**
     * The placement prompt key.
     */
    private static final @NotNull String LOCATION_PROMPT_KEY = "strLOCATION";

    /**
     * The window-mode toggle debounce interval.
     */
    private static final long WINDOW_MODE_DEBOUNCE_MILLISECONDS = 1000;
    /**
     * The window-mode toggle time before the first toggle, far enough in the past that the debounce never holds it.
     */
    private static final long NO_WINDOW_MODE_TIME = Long.MIN_VALUE / 2;

    /**
     * The game-frame cooldown after an off-screen attack alert.
     */
    private static final int ATTACK_ALERT_COOLDOWN_FRAMES = 100;
    /**
     * The margin in map pixels around the visible camera rectangle for attack alerts.
     */
    private static final int ATTACK_ALERT_CAMERA_MARGIN = 64;

    /**
     * The tolerance for treating camera zoom as the reference zoom.
     */
    private static final float ZOOM_TOLERANCE = 1e-4f;

    /**
     * The network pause-message key.
     */
    private static final @NotNull String PAUSED_TEXT = "strPAUSED_sd";
    /**
     * The network resume-message key.
     */
    private static final @NotNull String RESUMED_TEXT = "strRESUMED_s";

    /**
     * The list control of the message history dialog ({@code chathist.ui.json}).
     */
    private static final int CHAT_HISTORY_LIST = 1;

    /**
     * No staged latency.
     */
    private static final int NO_LATENCY = -1;
    /**
     * The default turns in transit for new and saved LAN games.
     */
    private static final int DEFAULT_NETWORK_TURNS_IN_TRANSIT = 3;

    /**
     * The build identity of a client started without the SC4J runtime.
     */
    private static final @NotNull String UNKNOWN_BUILD = "unknown (client started without the SC4J runtime)";

    /**
     * The network latency-message keys in latency order.
     */
    private static final @NotNull List<String> LATENCY_MESSAGES = List.of("strFIRSTLATENCY_s", "strFIRSTLATENCY_s-1", "strFIRSTLATENCY_s-2");

    /**
     * The numbered game-tip text table.
     */
    private static final @NotNull String TIPS_TABLE = "tips_txt.json";

    /**
     * The window title, the same in every mode.
     */
    private static final @NotNull String WINDOW_TITLE = "SC4J";

    private static final long ASSET_WARNING_NANOSECONDS = 7_000L * 1_000_000L;

    private static final long PLAYBACK_BUDGET_NANOSECONDS = 30_000_000L;

    /**
     * What a due frame of the playback did ({@link #runDueFrame}): it ran and playback goes on, a network game waits for a player's turn, or the
     * playback stops.
     */
    private static final int FRAME_RAN = 0;
    private static final int FRAME_WAITING = 1;
    private static final int FRAME_STOPPED = 2;

    /**
     * The names of the speed settings {@code 0..6} in the replay status lines.
     */
    private static final @NotNull String @NotNull [] REPLAY_SPEED_NAMES = {"Slowest", "Slower", "Slow", "Normal", "Fast", "Faster", "Fastest"};

    /**
     * Milliseconds in one game-clock or host-clock second.
     */
    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * The per-update asynchronous loading budget.
     */
    private static final long LOADING_BUDGET_NANOSECONDS = 12_000_000L;

    /**
     * The lifetime of a displayed status message.
     */
    private static final long STATUS_DURATION_NANOSECONDS = 3_000_000_000L;

    private static final int TEXT_COLOR = 0xDAE3ECFF;
    private static final int MUTED_COLOR = 0x91A0B5FF;
    private static final int ACCENT_COLOR = 0x59D4B4FF;
    private static final int WARNING_COLOR = 0xECC77BFF;

    /**
     * Opaque black in the renderer packed RGBA layout.
     */
    private static final int PILLARBOX_COLOR = 0x000000FF;

    /**
     * The screen-coordinate inset at each horizontal end of the replay timeline.
     */
    private static final int TIMELINE_HORIZONTAL_INSET = 8;
    /**
     * The combined horizontal insets removed from the replay timeline width.
     */
    private static final int TIMELINE_HORIZONTAL_INSETS = TIMELINE_HORIZONTAL_INSET * 2;
    /**
     * The screen-coordinate height of the replay timeline background and progress fill.
     */
    private static final int TIMELINE_STRIP_HEIGHT = 8;

    /**
     * The maximum selected handles displayed individually in the command status line.
     */
    private static final int COMMAND_STATUS_HANDLE_LIMIT = 4;

    private static final int END_NONE = 0;
    static final int END_BOX = 1;

    /**
     * The auto-close timer ID used by a defeat box.
     */
    private static final int OUTCOME_CLOSE_TIMER = 0;
    /**
     * Whether a network game the local player left ({@link GameEnd#LEFT_NETWORK}) shows the victory box instead of the defeat box; either
     * shows the disconnected text, and its default button goes on to the score screen.
     */
    private static final boolean DISCONNECTED_BOX_VICTORY = false;

    private static final int NO_FRAME_LIMIT = 0;

    /**
     * How long a command reply stays in the message area.
     */
    private static final int COMMAND_REPLY_MILLISECONDS = 20_000;

    /**
     * The maximum byte length retained for the next scenario name.
     */
    private static final int NEXT_SCENARIO_LENGTH = 31;

    private static final int MINIMUM_WINDOW_WIDTH = 960;
    private static final int MINIMUM_WINDOW_HEIGHT = 640;

    private static final int UPLOAD_WINDOW_WIDTH = 1;
    private static final int UPLOAD_WINDOW_HEIGHT = 1;

    /**
     * The longest elapsed time in milliseconds one pass measures from the scene time; a longer pause between passes counts as this.
     */
    private static final long MAXIMUM_PASS_MILLISECONDS = 100;
    /**
     * The most interface ticks one pass runs; a longer pause between passes drops the remaining ticks.
     */
    private static final int MAXIMUM_INTERFACE_TICKS = 4;

    /**
     * The colour target of the window's target, which holds the drawn frame.
     */
    private static final int WINDOW_COLOR_TARGET = 0;

    private static final int LAUNCH_COMMAND_READY_FRAME = 5;

    /**
     * The number of digit keys, {@code 0..9}.
     */
    private static final int DIGIT_KEY_COUNT = 10;
    /**
     * The virtual key of the digit {@code 9}, the last digit key after {@link VirtualKeys#DIGIT_0}.
     */
    private static final int LAST_DIGIT_VIRTUAL_KEY = VirtualKeys.DIGIT_0 + DIGIT_KEY_COUNT - 1;
    /**
     * The last virtual key of the asynchronous key range that starts at {@link VirtualKeys#DIGIT_0}.
     */
    private static final int LAST_ASYNC_VIRTUAL_KEY = 0x3B;

    private static final int PRINTABLE_CHARACTER_MINIMUM = 32;
    private static final int DELETE_CHARACTER = 127;
    private static final int ASCII_CHARACTER_LIMIT = 0x80;

    private static final int MESSAGE_TEXT_WIDTH_RESERVE = 20;

    private static final float HALF_TILE_SIZE = TerrainTileset.TILE_SIZE / 2.0f;

    /**
     * The divisor that halves a length to its center.
     */
    private static final int CENTER_DIVISOR = 2;
    /**
     * The divisor that halves a length to its center in floating point.
     */
    private static final float CENTER_FLOAT_DIVISOR = 2.0f;
    /**
     * The fraction of a length at its center.
     */
    private static final float CENTER_FRACTION = 0.5f;
    /**
     * The diameter of a circle in radii.
     */
    private static final int DIAMETER_PER_RADIUS = 2;

    /**
     * The packed colour that draws a texture unchanged.
     */
    private static final int OPAQUE_WHITE_COLOR = 0xFFFFFFFF;

    private static final int INITIALIZATION_PANEL_INSET = 24;
    private static final int INITIALIZATION_PANEL_HORIZONTAL_INSETS = 48;
    private static final int INITIALIZATION_PANEL_HEIGHT = 156;
    private static final int INITIALIZATION_PANEL_COLOR = 0x141B26EE;
    private static final int INITIALIZATION_TEXT_LEFT = 42;
    private static final int INITIALIZATION_TITLE_TOP = 46;
    private static final float INITIALIZATION_TITLE_SCALE = 1.8f;
    private static final int INITIALIZATION_TEXT_HORIZONTAL_INSETS = 84;
    private static final int INITIALIZATION_CHARACTER_WIDTH = 9;
    private static final int INITIALIZATION_STATUS_LINE_LIMIT = 3;
    private static final float INITIALIZATION_BODY_TOP = 82.0f;
    private static final int INITIALIZATION_BODY_LINE_HEIGHT = 22;
    private static final float INITIALIZATION_BODY_SCALE = 1.4f;

    private static final int INSPECTION_MINIMUM_RADIUS = 8;
    private static final int INSPECTION_WORLD_RADIUS = 18;
    private static final int INSPECTION_OUTLINE_THICKNESS = 2;

    private static final int NO_REPLAY_TEXT_LEFT = 42;
    private static final int NO_REPLAY_TEXT_TOP = 64;
    private static final float NO_REPLAY_TEXT_SCALE = 1.5f;

    private static final int LOADING_BAR_MAXIMUM_WIDTH = 480;
    private static final int LOADING_BAR_HORIZONTAL_INSETS = 84;
    private static final int LOADING_CAPTION_GAP = 34;
    private static final float LOADING_CAPTION_SCALE = 1.5f;
    private static final int LOADING_BAR_HEIGHT = 10;
    private static final int LOADING_BAR_COLOR = 0x2A3442FF;

    private static final int GAMMA_RAMP_BLUE_CHANNEL_INDEX = 2;

    private static final int HD2_ASSET_SCALE = 2;
    private static final int HD_ASSET_SCALE = 4;

    private static final int PERCENT_SCALE = 100;

    private static final int DRAG_OUTLINE_THICKNESS = 1;
    private static final int DRAG_OUTLINE_COLOR = 0x10FC18FF;

    private static final int PLACEMENT_VALID_COLOR = 0x1AFF1A40;
    private static final int PLACEMENT_INVALID_COLOR = 0xFF1A1A40;

    /**
     * The bits of a replay ping's sender index that choose the colour of a sender outside the game's players.
     */
    private static final int PING_SENDER_MASK = 0xFF;

    private static final int START_SCREEN_X_INDEX = 0;
    private static final int START_SCREEN_Y_INDEX = 1;

    /**
     * The number of camera slots (F2, F3, F4).
     */
    private static final int CAMERA_SLOT_COUNT = 3;
    /**
     * The alignment of a centered camera position in pixels.
     */
    private static final int VIEW_SNAP = 8;
    private static final int SMOOTH_CENTER_VIEW_FLAG = 1;

    private static final int OBJECTIVES_TEXT_CONTROL = 2;

    private static final int GOOD_FRAME_RATE_THRESHOLD = 55;
    private static final int WARNING_FRAME_RATE_THRESHOLD = 30;

    private static final int STATUS_TEXT_HEIGHT = 15;
    private static final int STATUS_HORIZONTAL_PADDING = 20;
    private static final int STATUS_PANEL_TOP = 40;
    private static final int STATUS_PANEL_HEIGHT = 24;
    private static final int STATUS_PANEL_COLOR = 0x0B1018E0;
    private static final int STATUS_TEXT_HORIZONTAL_INSET = 10;
    private static final int STATUS_TEXT_TOP = 44;
    private static final int STATUS_TEXT_COLOR = 0xE6ECF2FF;

    private static final int DEBUG_PANEL_CONSOLE_BOTTOM_GAP = 6;
    private static final int DEBUG_PANEL_WINDOW_BOTTOM_GAP = 8;
    private static final int DEBUG_PANEL_HORIZONTAL_INSET = 8;
    private static final int DEBUG_PANEL_TOP = 36;

    private static final int TIMELINE_STRIP_TOP = 6;
    private static final int TIMELINE_BACKGROUND_COLOR = 0x0A0F16C0;
    private static final int TIMELINE_PROGRESS_COLOR = 0x4F8FB0FF;
    private static final int TIMELINE_MARKER_HORIZONTAL_INSET = 1;
    private static final int TIMELINE_MARKER_TOP = 3;
    private static final int TIMELINE_MARKER_WIDTH = 3;
    private static final int TIMELINE_MARKER_HEIGHT = 14;
    private static final int TIMELINE_MARKER_COLOR = 0xE0B050FF;
    private static final int TIMELINE_CLICK_HEIGHT = 18;

    /**
     * Creates the client of a run in the mod's files: relative launch paths resolve in the mod's storage folder, the client folders (maps,
     * replays, saves, characters) are the mod's ({@link InstallLayout}), and the client starts from the run's options and keeps the menus'
     * choices in them. The engine client shell runs the client ({@link ScrClientScene}). The log is the runtime's: the client opens no log file
     * of its own.
     *
     * @param platform      the client platform the client runs on
     * @param run           the run of the client
     * @param layout        the client's folders in the mod's files
     * @param installation  the mod's opened installation, which the client reads and the mod closes
     * @param beaconLink    the run's Beacon.Link, or {@code null} if the run offers none
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     * @param launchOptions the values of the launch options ({@link ScrLaunchOptions#SCHEMA})
     * @param replay        the replay of the launch request, or {@code null} for none
     * @param inputScripted whether an input script of the launch request feeds the client's input
     * @return the created {@link Main} instance
     */
    static @NotNull Main create(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull InstallLayout layout,
                                @NotNull ScrInstallation installation, @Nullable BeaconLink beaconLink, @NotNull ScrTextPresenter textPresenter,
                                @NotNull String build, @NotNull SettingValues launchOptions, @Nullable Path replay, boolean inputScripted) {
        ConsoleOutputUtils.install();

        OptionStore store = new OptionStore(run.getOptions(), run.getContext().getSettings());
        ClientOptions options = ClientOptions.create(launchOptions, replay, inputScripted, layout, store);
        List<String> arguments = SettingArgumentsUtils.toArguments(ScrLaunchOptions.SCHEMA, launchOptions.toSavedValues());

        Logging.setLevel(options.getLogLevel());
        LOGGER.info("CLIENT START: {0} replay {1}", String.join(" ", arguments), replay);

        return new Main(platform, options, installation, new BeaconLinkAccess(beaconLink, run.getIdentity()), textPresenter, build);
    }

    /**
     * Starts a LAN game whose lobby counted down: the lobby's table resolves with the host's seed, the local player plays its own record, and the
     * game takes over the lobby's turn stream with three own turns in transit.
     * <p>
     * The game of an engine room ({@link EngineRoomClient}) starts instead on the room's network game ({@link #startSessionGame}).
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the lobby
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @return the started session
     * @throws IOException if the LAN game has no lobby or map, or the game cannot be loaded
     */
    private static @NotNull ClientSession startNetworkGame(@NotNull ClientContext clientContext,
                                                           @NotNull GlueGameRequest request,
                                                           @NotNull Path gameDirectory,
                                                           @Nullable String locale, @NotNull String build) throws IOException {
        if (request.getRoomClient() instanceof EngineRoomClient<?> engineClient) {
            return startSessionGame(clientContext, request, engineClient, gameDirectory, locale, build);
        }

        LanClient lanClient = request.getLanClient();
        Path mapPath = request.getPath();
        LanLobby lobby = lanClient == null ? null : lanClient.getLobby();
        ProviderSession providerSession = lanClient == null ? null : lanClient.getSession();

        if (mapPath == null || lobby == null || providerSession == null) {
            throw Exceptions.newIOException("The LAN game has no lobby or map.");
        }

        SavedGame saved = lanClient.getSavedGame();

        if (saved != null) {
            ClientSession started = ClientSession.startNetworkSavedGame(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                                        saved.getFile(), lobby.createSavedGamePlayers(),
                                                                        providerSession.getGameName(), lobby.getTurnRate(),
                                                                        providerSession.getLocalId(),
                                                                        lanClient.createTurnTransport(),
                                                                        DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                                        locale);

            attachChats(started, lanClient, request.getCommunityChat());
            started.setGameFlags(lanClient.getGameFlags());
            setDesyncDumpTarget(started, clientContext, mapPath, build);

            return started;
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = lobby.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), request.getSpeed(), request.isExpansion());

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((lanClient.getGameFlags() & CreateGameScreen.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("LAN GAME SETUP: local player " + providerSession.getLocalId() + ", seed 0x" + Integer.toHexString(lobby.getSeed()) +
                    ", speed " + request.getSpeed() + ", options " + HexFormat.of().formatHex(providerSession.getGameData()));

        CommandFeed feed = CommandFeed.fromProperty(clientContext.getInstallLayout());
        ClientSession started = ClientSession.startNetwork(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, feed != null ? feed.getSeed() : lobby.getSeed(),
                                                           providerSession.getLocalId(),
                                                           lanClient.createTurnTransport(),
                                                           DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                           locale);

        attachChats(started, lanClient, request.getCommunityChat());
        started.setGameFlags(lanClient.getGameFlags());
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        if (feed != null) {
            feed.attach(started);
        }

        return started;
    }

    /**
     * Starts the game of an engine room whose network game started: the room's resolution gives the setup, the seed and the native network ids
     * of the participants, and the game runs on the room's network game ({@link ClientSession#startSession}). The original unit limits follow
     * the room's game flags.
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the room
     * @param client        the room client whose network game started
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @param <A>           the type of the network's addresses
     * @return the started session
     * @throws IOException if the room's game has not started or has no map, or the game cannot be loaded
     */
    private static <A> @NotNull ClientSession startSessionGame(@NotNull ClientContext clientContext,
                                                               @NotNull GlueGameRequest request,
                                                               @NotNull EngineRoomClient<A> client,
                                                               @NotNull Path gameDirectory,
                                                               @Nullable String locale, @NotNull String build) throws IOException {
        Path mapPath = request.getPath();
        ScrRoomResolution resolution;
        NativePeerIds peerIds;

        synchronized (client) {
            ScrGameStartSource<A> source = client.getStartSource();

            resolution = source == null ? null : source.getResolution();
            peerIds    = resolution == null ? null : source.createPeerIds();
        }

        if (mapPath == null || resolution == null || peerIds == null) {
            throw Exceptions.newIOException("The room's game has not started or has no map.");
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = resolution.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), peerIds.getLocalPeer(),
                                                          ScrRoomClient.DEFAULT_TURN_RATE, request.isExpansion());
        int gameFlags = ScrLobbyOptions.read(resolution.getRoom().getOptions()).getGameFlags();

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((gameFlags & ScrRoomClient.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("SESSION GAME SETUP: local player " + peerIds.getLocalPlayerId() + ", seed 0x" + Integer.toHexString(resolution.getSeed()) +
                    ", speed " + setup.getSpeed() + ", flags " + gameFlags);

        ClientSession started = ClientSession.startSession(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, resolution.getSeed(),
                                                           client, peerIds,
                                                           locale);
        GameCommunityChat communityChat = request.getCommunityChat();

        if (communityChat != null) {
            started.attachCommunityChat(communityChat);
        }

        started.setGameFlags(gameFlags);
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        return started;
    }

    /**
     * Attaches the game's chat to the LAN client and, for a game over Beacon.Link with the channel chat, the community.
     *
     * @param started       the started session
     * @param lanClient     the LAN client of the game
     * @param communityChat the community part of the game, or {@code null}
     */
    private static void attachChats(@NotNull ClientSession started, @NotNull LanClient lanClient, @Nullable GameCommunityChat communityChat) {
        started.attachNetworkChat(lanClient, new LanGameChat(lanClient));

        if (communityChat != null) {
            started.attachCommunityChat(communityChat);
        }
    }

    private static void setDesyncDumpTarget(@NotNull ClientSession started, @NotNull ClientContext clientContext, @NotNull Path mapPath,
                                            @NotNull String build) {
        LiveGame liveGame = started.getLiveGame();
        Path mapName = mapPath.getFileName();
        Path folder = clientContext.getInstallLayout().getDesyncDirectory();

        if (liveGame != null) {
            liveGame.getDesyncReport().setTarget(started.getWork(), folder, mapName == null ? "" : mapName.toString(), build);
        }
    }

    /**
     * Returns the launch option name of a race byte.
     *
     * @param race a race byte of {@link MeleeGameSetup}
     * @return its launch option name
     */
    private static @NotNull String getRaceName(int race) {
        return switch (race) {
            case ZERG_RACE -> "zerg";
            case TERRAN_RACE -> "terran";
            case PROTOSS_RACE -> "protoss";
            default -> "random";
        };
    }

    /**
     * Returns the path that names the session of a glue game: the map or the saved game, or {@code campaign-<mission>} for a campaign mission.
     *
     * @param request the glue's game
     * @return the session path
     */
    private static @NotNull Path getSessionPath(@NotNull GlueGameRequest request) {
        Path path = request.getPath();

        return path != null ? path : Path.of("campaign-" + request.getCampaignMission());
    }

    /**
     * Closes a resource of the client teardown when it was created.
     *
     * @param resource the resource, or {@code null} when it was never created
     * @throws Exception if the resource cannot be closed
     */
    private static void closeResource(@Nullable AutoCloseable resource) throws Exception {
        if (resource != null) {
            resource.close();
        }
    }

    /**
     * Converts a {@code WindowMode} of the graphics settings to the host window's display mode.
     *
     * @param windowMode {@link GraphicsSettings#WINDOWED}, {@link GraphicsSettings#WINDOWED_FULLSCREEN} or {@link GraphicsSettings#FULLSCREEN}
     * @return the display mode
     */
    private static @NotNull DisplayMode toDisplayMode(int windowMode) {
        return switch (windowMode) {
            case GraphicsSettings.WINDOWED -> DisplayMode.WINDOWED;
            case GraphicsSettings.FULLSCREEN -> DisplayMode.FULLSCREEN;
            default -> DisplayMode.BORDERLESS;
        };
    }

    private static void addHudLine(@NotNull List<String> lines, @NotNull List<Integer> colors, @NotNull String line, int color) {
        lines.add(line);
        colors.add(color);
    }

    /**
     * Finds the game message of an executed pause or resume that a game's plugins show instead of the native one
     * ({@link ScrGamePlugin#findPauseNoticeText}).
     *
     * @param plugins the game's plugins
     * @param notice  the executed pause or resume
     * @param name    the name of the player whose command executed, empty for none
     * @param target  the text language of the client
     * @return the first plugin's message in extension order, or {@code null} for the native one
     */
    static @Nullable String findPauseNoticeText(@NotNull ScrGamePlugin @NotNull [] plugins, @NotNull PauseNotice notice, @NotNull String name,
                                                @NotNull Locale target) {
        for (ScrGamePlugin plugin : plugins) {
            String text = plugin.findPauseNoticeText(notice, name, target);

            if (text != null) {
                return text;
            }
        }

        return null;
    }

    /**
     * Tells whether the pointer moves to the middle of the game screen when the triggers resume the game: unless a plugin of the game keeps it
     * where it is ({@link ScrGamePlugin#isPointerRecentredAtUnpause}).
     *
     * @param plugins the game's plugins
     * @return {@code true} if every plugin lets the pointer move, {@code false} otherwise
     */
    static boolean isPointerRecentredAtUnpause(@NotNull ScrGamePlugin @NotNull [] plugins) {
        for (ScrGamePlugin plugin : plugins) {
            if (!plugin.isPointerRecentredAtUnpause()) {
                return false;
            }
        }

        return true;
    }

    /**
     * The client platform the run opens its host, window, audio and video on.
     */
    private final @NotNull ClientPlatform platform;

    /**
     * The engine client the client runs on ({@link #open}), or {@code null} before it is open.
     */
    private @Nullable SceneClient sceneClient;
    /**
     * The number of open scenes of the client ({@link ScrClientScene}): the client opens with the first ({@link #openScene}) and ends with the
     * last ({@link #closeScene}).
     */
    private int openScenes;

    /**
     * The client window of the engine client, or {@code null} before the client is open.
     */
    private @Nullable HostWindow hostWindow;
    /**
     * The input method bound to the client window ({@link InputMethod#install}), or {@code null} before the client is open.
     */
    private @Nullable InputMethod inputMethod;

    /**
     * The system clipboard of the client window; without the window it holds nothing.
     */
    private final @NotNull TextClipboard clipboard;

    /**
     * The graphics context of the HD image upload thread, sharing the window's objects, or {@code null} without one.
     */
    private @Nullable SharedGraphicsContext uploadContext;

    private @Nullable WorldRenderer renderer;

    /**
     * The frames the frame loop has drawn, the scene time of the previous pass in milliseconds, which the next pass measures its elapsed time
     * from, and whether a replay load or a loading step of the last pass ran after its scene time was taken, so the next pass measures from its
     * own scene time.
     */
    private int renderedFrames;
    private long previousPassTime;
    private boolean passClockStale;

    private @Nullable String statusMessage;
    private long statusDeadline;

    private @Nullable List<DebugPanel.Section> debugSections;

    /**
     * The running session; the stall watchdog's thread reads it ({@link LiveReplayWriter#saveStalled}).
     */
    volatile @Nullable ClientSession session;

    /**
     * The game the glue asked for; {@link #loadReplay} starts it instead of reading {@link #pendingReplay}.
     */
    private @Nullable GlueGameRequest glueRequest;

    /**
     * The game the running session was started for by the glue, or {@code null} for a launch option game.
     */
    private @Nullable GlueGameRequest sessionGlueRequest;
    /**
     * Whether the running glue game uses the original unit limits (the extended unit limits option is off), which disable Save Replay.
     */
    private boolean sessionClassicLimits;

    private @Nullable String errorMessage;

    private @Nullable String assetWarning;
    private long assetWarningTime;
    private @Nullable String reportedAssetWarning;

    float pointerHorizontal;
    float pointerVertical;
    /**
     * Whether the pointer holds a position the window or an input script reported (none before the first).
     */
    private boolean pointerKnown;

    boolean playing;

    /**
     * The writer of the live games' replays: at the end, from the stall watchdog's thread, under a chosen name.
     */
    private final @NotNull LiveReplayWriter replayWriter;
    /**
     * The watchdog of the sessions' frames, which checks on the client's work scope from the open on, or {@code null} before the open;
     * a stalled frame writes the running game's replay.
     */
    private @Nullable SimulationWatchdog simulationWatchdog;

    @Nullable GameMenu gameMenu;

    /**
     * The network waiting dialog, created with the game menu.
     */
    @Nullable NetworkWaitDialog networkWaitDialog;
    /**
     * The network actions of the local player of a live network game, which its game's interface link offers to the plugins.
     */
    private final @NotNull ScrNetworkRequester networkRequester;

    int endPhase;
    private boolean outcomeVictory;
    private @Nullable OutcomeBox outcomeBox;
    /**
     * Whether Continue Playing closed the outcome box for the rest of this game.
     */
    private boolean outcomeDone;

    /**
     * The game frame a launch {@code /wait} holds the remaining commands until.
     */
    private long pendingCommandFrame;

    private @Nullable Path pendingShot;
    /**
     * The frame file of {@code /graphics <quality> <file>}: the first loading frame is captured.
     */
    private @Nullable Path pendingLoadingShot;

    /**
     * The supplied local-interface mouse-button word.
     */
    private int mouseButtonsWord;
    /**
     * The mouse position supplied to the local view this frame, in game-surface pixels.
     */
    private int suppliedMouseX;
    private int suppliedMouseY;

    /**
     * The supplied local-interface chat mode.
     */
    private int chatModeByte;
    private boolean chatWasOpen;

    private @Nullable ViewJumps viewJumps;

    /**
     * The gamma ramp of {@link #appliedGamma} that {@link #applyGamma()} hands the window, or {@code null} before the first frame.
     */
    private short @Nullable [] gammaRamp;

    private boolean blankCursorSet;
    /**
     * The platform pointer of the window: it shows the game cursor where the cursor is not drawn into the frame, and the blank pointer of a
     * captured game view; created on first use.
     */
    private @Nullable CursorSurface cursorSurface;

    /**
     * Whether the music is ducked for the trigger's unit speech mute.
     */
    private boolean musicDucked;

    private @Nullable String liveStopMessage;

    /**
     * Whether the session ends once the open fatal notice closes: a network game that a simulation failure stopped (it left already), or a game
     * that an EUD failure ended.
     */
    private boolean sessionEndsWithNotice;

    private @Nullable UnitSpeech unitSpeech;
    private UnitSpeech.@Nullable Output unitSpeechOutput;

    private long alertCooldownEnd;

    private @Nullable ApmTracker apmTracker;
    /**
     * The running local-player action counter.
     */
    private @Nullable ApmTracker liveApmTracker;
    private @Nullable ClientSession liveApmSession;
    private @Nullable ClientSession apmSession;

    private boolean automaticPlaybackStarted;

    private boolean seekSequenceEnded;

    /**
     * The mod's opened installation, which the mod closes, or {@code null} when the client opens its own from the game directory.
     */
    private final @Nullable ScrInstallation installation;
    /**
     * The installation the client opened itself from the game directory with its client resources, which it closes at its end, or {@code null}
     * before then and with the mod's installation.
     */
    private @Nullable ScrInstallation openedInstallation;

    /**
     * The Beacon.Link sessions of the multiplayer screens: the run's Beacon.Link at the nodes of the runtime's command line.
     */
    private final @NotNull BeaconLinkAccess beaconLink;
    /**
     * How the client shows map texts and the texts of other players in the message area and the chat logs.
     */
    private final @NotNull ScrTextPresenter textPresenter;
    /**
     * The run's build identity, which the desync dumps of network games name.
     */
    private final @NotNull String build;

    /**
     * The client resources for the whole run ({@link ClientContext}), opened on first use.
     */
    @Nullable ClientContext clientContext;

    @Nullable ConsoleView consoleView;
    @Nullable ConsoleModel consoleModel;

    @Nullable WorldInterface worldInterface;
    private @Nullable ScrCursorResolver cursorResolver;
    /**
     * The presenter of the game screen's cursor, whose context the client places as the animated cursor ({@link #placeGameCursor}).
     */
    private final @NotNull ScrCursorPresenter cursorPresenter;

    private boolean systemCursorHidden;

    /**
     * The sound names of the session ({@code rez/sfx.json}), or {@code null} before one is loaded.
     */
    private @Nullable SoundTable soundTable;

    /**
     * The interface scroll ticks this pass runs, and whether a game started during the blocking load of the last pass, which stamped its
     * interface clock at the scene time from before the load ({@link ClientSession#stampInterfaceClock}).
     */
    private int interfaceTicksDue;
    private boolean interfaceClockStale;

    /**
     * The SD interface layer being drawn ({@link #drawSdInterface}), or {@code null}.
     */
    private @Nullable RenderTarget sdInterfaceTarget;
    private int sdInterfaceWidth;
    private int sdInterfaceHeight;
    /**
     * Whether this frame's interface went into the SD interface layer.
     */
    private boolean sdInterfaceDrawn;

    boolean debugView;
    private int debugVisionPlayer;

    /**
     * The SC:R sections of the engine client's frame profile, created when the client opens ({@link #open}).
     */
    private @Nullable ClientProfile clientProfile;

    /**
     * The progress of the HD preload shown by a loading frame, or a negative value when none is shown.
     */
    private float loadingProgress;
    /**
     * The client's loading service: startup, graphics changes (F5, glue included) and game start run their tasks here.
     */
    private final @NotNull LoadingService loading;

    private final @NotNull DebugPanel debugPanel;

    /**
     * The status texts over every screen: the frame rate and turns per second.
     */
    private final @NotNull StatusOverlay statusOverlay;

    /**
     * Whether the status overlay of the frame being presented is already drawn.
     */
    private boolean overlayComposed;
    /**
     * Whether the frame being presented is already composed: the status overlay and the cursor drawn over it.
     */
    private boolean frameComposed;

    final @NotNull GameClientState gameClientState;

    /**
     * The next launch command of a live game ({@code --command}), or {@code -1} when none is pending.
     */
    private int pendingLiveCommand;

    private final @NotNull DeveloperTextLayer developerTexts;

    /**
     * The timer of the shown transmission and the mark of the transmission that the last trigger showed ({@link #showTransmission}), or
     * {@code null} before the first.
     */
    final @NotNull TransmissionPortraitTimer transmissionTimer;
    private @Nullable Object transmission;

    /**
     * The client's screen geometry in game, the only source of the game view, the interface placement and the camera limits.
     */
    final @NotNull GameViewport gameViewport;

    /**
     * The fullscreen mode used when returning from windowed mode.
     */
    private int fullscreenMode;
    private int appliedGamma;

    /**
     * The target of the client's camera, replay, console and preview commands.
     */
    private final @NotNull ClientCommandTarget commandTarget;

    /**
     * The camera driver of the game screen, which also steps the Center View scroll of the triggers.
     */
    final @NotNull ScrCameraDriver cameraDriver;
    /**
     * The pointer the native scroll reads ({@link #createScrollPointer}), the game screen's pointer.
     */
    private final @NotNull ScreenPointer scrollPointer;

    private @NotNull PointerMode pointerMode;
    /**
     * The pointer clip last set on the window ({@link #updatePointerClip}), or {@code null} for none.
     */
    private @Nullable PointerClip pointerClip;
    /**
     * Whether the window had the focus at the last placed game cursor ({@link #placeGameCursor}); always {@code false} in hidden and
     * input-script runs.
     */
    private boolean windowFocused;

    private final @NotNull List<PlayingSound> triggerSounds;
    /**
     * The sound effect gain last seen by {@link #updateSound}; {@code -1} before the first frame.
     */
    private float appliedEffectsGain;

    /**
     * The native key states of the virtual keys, which the recorder of the client-wide input writes ({@link #recordInput}).
     */
    private final byte @NotNull [] keyStates;

    /**
     * The textures of the drawn screen overlay and of the console dialog pictures ({@link #drawScreenOverlay}), and the palette of this frame.
     */
    private final @NotNull ScreenOverlayTexture screenOverlay;
    private final @NotNull ScreenOverlayTexture consoleSurfaces;
    private final int @NotNull [] screenOverlayCycled;

    /**
     * The painter of the plugins' draw lists ({@link #preparePluginPainter}), made with the interface renderer, and the minimap placement of
     * this frame.
     */
    private @Nullable PluginDrawPainter pluginPainter;
    private final float @NotNull [] minimapPlacement;

    private int seekSequenceIndex;

    private final @NotNull DebugOverlay debugOverlay;

    final @NotNull ClientOptions options;

    /**
     * The out-of-game menus, shown while no session runs ({@code org.fogofwarlabs.sc4j.scr.client.glue}).
     */
    private final @NotNull GlueState glueState;

    private final int @NotNull [] framebufferWidthResult;
    private final int @NotNull [] framebufferHeightResult;
    final int @NotNull [] windowWidthResult;
    final int @NotNull [] windowHeightResult;

    /**
     * The running game accelerator handler.
     */
    final @NotNull GameAcceleratorHandler acceleratorHandler;

    /**
     * The client-wide input handlers of the engine client ({@link SceneClient#addInputHandler}), added when the client opens and removed when it
     * closes: the recorder of the pointer, the buttons and the native key states ({@link #recordInput}), the client-wide hotkeys
     * ({@link #handleClientKey}) and the steps of the active client state that the native order puts before the dialogs
     * ({@link #routeLeadingInput}).
     */
    private final @NotNull InputHandler inputRecorder;
    private final @NotNull InputHandler clientKeys;
    private final @NotNull InputHandler leadingInput;

    /**
     * The input event of the engine client the recorder took last, in framebuffer pixels, until the active client state handles it: the open
     * dialog the layer stack hands the event to, or else the scene, routes it once ({@link #takePendingInput}).
     */
    private @Nullable InputEvent pendingInput;
    /**
     * Whether the client hands an event again at its own pointer ({@link #routeAtPointer}), which the recorder lets pass as it is.
     */
    private boolean pointerRouting;

    /**
     * The game state the multiplayer game menu pages read ({@link GameMenu#refresh}).
     */
    private final GameMenu.@NotNull Context menuContext;

    /**
     * The message history, replaced for every running game, and the shown texts of the running game's chat lines, the chat listener of its
     * message lines ({@link #presentText}), {@code null} before the game's console is installed.
     */
    private @NotNull ChatHistory chatHistory;
    private @Nullable GameChatTexts chatTexts;

    /**
     * The window-activation master fade.
     */
    private final @NotNull MasterFade masterFade;
    /**
     * The configured pointer speed while the window is active.
     */
    private final @NotNull PointerSpeed pointerSpeed;

    /**
     * The latency staged by the options popup and sent when it closes; {@code -1} for none.
     */
    private int pendingLatency;

    private @NotNull ApmAlert apmAlert;
    private int apmAlertFrame;

    /**
     * The StarCraft Tips page's state of the running game ({@code tipnum}, {@code tip}), or {@code null} before it opens.
     */
    private @Nullable GameTips gameTips;
    /**
     * The Keystroke Help page's list while the page is open, else {@code null}.
     */
    private @Nullable ListBox keystrokeHelpList;

    /**
     * The game speed option last applied to a running single-player game ({@link #applyGameSpeedOption()}).
     */
    private int appliedGameSpeedOption;

    private @Nullable Path pendingReplay;
    /**
     * The loading caption of a pending replay on the frame {@link #beginPass} presents for it before the load ({@link #renderCaption}), else
     * {@code null}.
     */
    private @Nullable String loadingCaption;

    int framebufferWidth;
    int framebufferHeight;

    int viewWidth;
    int viewHeight;
    /**
     * The window's interface surface: the view size in framebuffer pixels at the display scale of the window's monitor.
     */
    private @NotNull UiSurface viewSurface;

    /**
     * The world pass of a running session: the SC:R world layers over the scene backend of the selected skin, then the map placements of a
     * preview.
     */
    private final @NotNull ScrWorldPass worldPass;
    private final @NotNull PlacementPreviewLayer placementLayer;

    final @NotNull ReplayPlayback playback;

    /**
     * The frames the running paced pass ran and what its last frame did ({@link #runPacedFrame}).
     */
    private int pacedFrames;
    private int pacedResult;

    /**
     * The draw throttle of a live game with a short override frame ({@link ClientSession#isDrawThrottled()}): passes between two client frames
     * run only input and simulation, and the frame profile's frame of a client frame covers the passes before it. The user's frame rate limit
     * lengthens its draw interval when the limit's period is longer.
     */
    private final @NotNull PresentThrottle presentThrottle;
    /**
     * The frame rate limit of the graphics options last written into the display's frame limits ({@link #applyDisplayPacing}), {@code 0} while
     * the options set none.
     */
    private int appliedFrameRateLimit;

    private final @NotNull WorldSkin worldSkin;

    int consolePlayer;
    boolean consoleReplayControls;

    private final boolean pointerFixed;

    private long windowModeTime;

    /**
     * The client's slash commands with those of the shown game screen, created again whenever a game screen closes
     * ({@link #resetCommandRegistry}).
     */
    private @NotNull ConsoleCommandRegistry commands;

    /**
     * Creates a {@link Main} instance.
     *
     * @param platform     the client platform the run opens its host, window, audio and video on
     * @param options      the configured launch and live client settings
     * @param installation the mod's opened installation, or {@code null} to open one from the game directory
     */
    Main(@NotNull ClientPlatform platform, @NotNull ClientOptions options, @Nullable ScrInstallation installation) {
        this(platform, options, installation, BeaconLinkAccess.NONE, ScrTextPresenter.UNCHANGED, UNKNOWN_BUILD);
    }

    /**
     * Creates a {@link Main} instance with the run's Beacon.Link, its text presenter and its build identity.
     *
     * @param platform      the client platform the run opens its host, window, audio and video on
     * @param options       the configured launch and live client settings
     * @param installation  the mod's opened installation, or {@code null} to open one from the game directory
     * @param beaconLink    the access to the run's Beacon.Link ({@link BeaconLinkAccess#NONE} if the run offers none)
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     */
    Main(@NotNull ClientPlatform platform, @NotNull ClientOptions options, @Nullable ScrInstallation installation,
         @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter, @NotNull String build) {
        this.platform = platform;

        this.sceneClient = null;
        this.openScenes  = 0;

        this.hostWindow  = null;
        this.inputMethod = null;
        this.clipboard   = new WindowClipboard(() -> this.hostWindow);

        this.uploadContext = null;

        this.renderer = null;

        this.renderedFrames   = 0;
        this.previousPassTime = 0;
        this.passClockStale   = false;

        this.statusMessage  = null;
        this.statusDeadline = 0;

        this.debugSections = null;

        this.session = null;

        this.glueRequest = null;

        this.sessionGlueRequest   = null;
        this.sessionClassicLimits = false;

        this.errorMessage = null;

        this.assetWarning         = null;
        this.assetWarningTime     = 0;
        this.reportedAssetWarning = null;

        this.pointerHorizontal = 0;
        this.pointerVertical   = 0;
        this.pointerKnown      = false;

        this.playing = false;

        this.replayWriter       = new LiveReplayWriter(options);
        this.simulationWatchdog = null;

        this.gameMenu = null;

        this.networkWaitDialog = null;
        this.networkRequester  = new GameNetworkRequester(this::applyNetworkMenuResult, this::dropWaitingPlayers);

        this.endPhase       = 0;
        this.outcomeVictory = false;
        this.outcomeBox     = null;
        this.outcomeDone    = false;

        this.pendingCommandFrame = 0;

        this.pendingShot        = null;
        this.pendingLoadingShot = null;

        this.mouseButtonsWord = 0;
        this.suppliedMouseX   = 0;
        this.suppliedMouseY   = 0;

        this.chatModeByte = 0;
        this.chatWasOpen  = false;

        this.viewJumps = null;

        this.gammaRamp = null;

        this.blankCursorSet = false;
        this.cursorSurface  = null;

        this.musicDucked = false;

        this.liveStopMessage = null;

        this.sessionEndsWithNotice = false;

        this.unitSpeech       = null;
        this.unitSpeechOutput = null;

        this.alertCooldownEnd = 0;

        this.apmTracker     = null;
        this.liveApmTracker = null;
        this.liveApmSession = null;
        this.apmSession     = null;

        this.automaticPlaybackStarted = false;

        this.seekSequenceEnded = false;

        this.installation       = installation;
        this.openedInstallation = null;

        this.beaconLink    = beaconLink;
        this.textPresenter = textPresenter;
        this.build         = build;

        this.clientContext = null;

        this.consoleView  = null;
        this.consoleModel = null;

        this.worldInterface  = null;
        this.cursorResolver  = null;
        this.cursorPresenter = new ScrCursorPresenter();

        this.systemCursorHidden = false;

        this.soundTable = null;

        this.interfaceTicksDue   = 0;
        this.interfaceClockStale = false;

        this.sdInterfaceTarget = null;
        this.sdInterfaceWidth  = 0;
        this.sdInterfaceHeight = 0;
        this.sdInterfaceDrawn  = false;

        this.debugView         = false;
        this.debugVisionPlayer = 0;

        this.clientProfile = null;

        this.loadingProgress = -1;
        this.loading         = new LoadingService();

        this.debugPanel = new DebugPanel();

        this.statusOverlay = new StatusOverlay();

        this.overlayComposed = false;
        this.frameComposed   = false;

        this.gameClientState = new GameClientState(this, ScrClientExtensionUtils.allowsChatCaretKeys());

        this.pendingLiveCommand = -1;

        this.developerTexts = new DeveloperTextLayer();

        this.transmissionTimer = new TransmissionPortraitTimer();
        this.transmission      = null;

        this.gameViewport = new GameViewport();

        this.fullscreenMode = GraphicsSettings.WINDOWED_FULLSCREEN;
        this.appliedGamma   = GraphicsSettings.DEFAULT_GAMMA;

        this.commandTarget = new ClientCommandTarget(this);

        this.cameraDriver  = new ScrCameraDriver(this.gameViewport, new ScrScrollStepTable(this::readLocalInterface), this.createCameraDriverHost(),
                                                 this.commandTarget);
        this.scrollPointer = this.createScrollPointer();

        this.pointerMode   = PointerMode.NORMAL;
        this.pointerClip   = null;
        this.windowFocused = false;

        this.triggerSounds      = new ArrayList<>();
        this.appliedEffectsGain = -1;

        this.keyStates = new byte[LocalKeyStates.SIZE];

        this.screenOverlay       = new ScreenOverlayTexture(PaletteAnimation.COLOR_COUNT);
        this.consoleSurfaces     = new ScreenOverlayTexture(PaletteAnimation.COLOR_COUNT);
        this.screenOverlayCycled = new int[PaletteAnimation.COLOR_COUNT];

        this.pluginPainter    = null;
        this.minimapPlacement = new float[ConsoleView.MINIMAP_PLACEMENT_VALUES];

        this.seekSequenceIndex = -1;

        this.debugOverlay = new DebugOverlay();

        this.options = options;

        this.glueState = new GlueState(options, new GlueState.GraphicsSelection() {
            /**
             * @return the selected HD quality, or {@code null} for the SD graphics
             */
            @Override
            public HdRenderAssets.@Nullable Quality getQuality() {
                return Main.this.worldSkin.getQuality();
            }

            /**
             * @return the HD quality the graphics device takes ({@link GraphicsChoice#selectHdQuality})
             */
            @Override
            public HdRenderAssets.@NotNull Quality getDeviceQuality() {
                return GraphicsChoice.selectHdQuality(Main.this.requireHostWindow().getGraphicsDevice().getCapabilities().getVideoMemory());
            }

            /**
             * Selects the graphics at once: the image set of an HD quality loads once and stays with the client.
             *
             * @param quality the HD quality, or {@code null} for the SD graphics
             */
            @Override
            public void select(HdRenderAssets.@Nullable Quality quality) {
                Main.this.selectGraphicsQuality(quality);
            }
        });

        this.framebufferWidthResult  = new int[1];
        this.framebufferHeightResult = new int[1];
        this.windowWidthResult       = new int[1];
        this.windowHeightResult      = new int[1];

        this.glueState.setOptionAvailability(this::isOptionAvailable);
        // The Network tab's latency radio: the running game's latency (a staged choice shows at once), sent at the close.
        this.glueState.setLatencyAccess(this::getShownLatency, latency -> this.pendingLatency = latency);

        this.acceleratorHandler = new GameAcceleratorHandler(this);

        this.inputRecorder = this::recordInput;
        this.clientKeys    = this::handleClientKey;
        this.leadingInput  = this::routeLeadingInput;

        this.pendingInput   = null;
        this.pointerRouting = false;

        this.menuContext = this.createMenuContext();

        this.chatHistory = new ChatHistory();
        this.chatTexts   = null;

        this.masterFade   = new MasterFade();
        this.pointerSpeed = new PointerSpeed(platform.getExtras().findPointerSpeed());

        this.pendingLatency = NO_LATENCY;

        this.apmAlert      = new ApmAlert();
        this.apmAlertFrame = -1;

        // Without a stored Mouse Sensitivity the default follows the system pointer speed (not written to the file).
        if (this.options.getInterfaceSettings().getMouseSensitivity() == InterfaceSettings.SYSTEM_SENSITIVITY) {
            this.options.getInterfaceSettings().setMouseSensitivity(this.pointerSpeed.getDefaultSensitivity());
        }

        this.gameTips          = null;
        this.keystrokeHelpList = null;

        this.appliedGameSpeedOption = options.getGameSpeed();

        // A LAN game of the launch options starts from the lobby the menus host (GlueState), not as a direct game.
        ClientOptions.Melee melee = options.getMelee();

        this.pendingReplay  = melee == null ? options.getReplayPath() : melee.isLan() ? null : melee.getMap();
        this.loadingCaption = null;

        this.framebufferWidth  = options.getWindowWidth();
        this.framebufferHeight = options.getWindowHeight();

        this.viewWidth   = options.getWindowWidth();
        this.viewHeight  = options.getWindowHeight();
        this.viewSurface = UiSurface.of(options.getWindowWidth(), options.getWindowHeight(), DisplayScale.ONE);

        ScrWorldPass.Context worldContext = new ScrWorldPass.Context() {
            /**
             * @return the running game's view
             */
            @Override
            public @NotNull ScrGameView getView() {
                return Main.this.requireSession().getView();
            }

            /**
             * @return {@code true} if the game plays (its sprites are drawn), {@code false} for a map preview
             */
            @Override
            public boolean isPlaybackRequested() {
                return Main.this.requireSession().isPlaybackRequested();
            }

            /**
             * Prepares the read-only interface overlay the scene layer draws with the sprites (selection, placement, markers).
             *
             * @return the overlay, or {@code null} when the client has none
             */
            @Override
            public @Nullable WorldOverlayState prepareOverlay() {
                return Main.this.worldInterface;
            }

            /**
             * Reads the display colour of a player slot.
             *
             * @param owner the player slot
             * @return the colour index of the slot's player, else the slot itself
             */
            @Override
            public int getPlayerColor(int owner) {
                return Main.this.getPlayerColor(owner);
            }

            /**
             * Reads the colour a player slot is shown in under the client's player colour mode.
             *
             * @param player the player slot
             * @return the packed {@code 0xRRGGBBAA} colour
             */
            @Override
            public int getShownColor(int player) {
                return Main.this.requireSession().getShownColor(player);
            }

            /**
             * Copies the unit colour rows the player slots are shown with under the client's player colour mode, the rows the SD graphics remap
             * their units with.
             *
             * @param rows the array receiving the eight palette indices of every player slot, left unchanged without player colour rows
             * @throws IOException if the rows cannot be read
             */
            @Override
            public void copyShownRows(byte @NotNull [] rows) throws IOException {
                Main.this.requireSession().copyShownRows(rows);
            }

            /**
             * Shows a rendering warning.
             *
             * @param warning the warning text
             */
            @Override
            public void setAssetWarning(@NotNull String warning) {
                Main.this.setAssetWarning(warning);
            }

            /**
             * Draws the commands of the plugins' draw lists in {@link ScrDrawList.Space#GROUND} into the world view's target
             * ({@link SceneRenderer#drawExternal}).
             *
             * @param target   the render target of the world view
             * @param width    the target width in pixels
             * @param height   the target height in pixels
             * @param renderer the world renderer of the pass, whose camera, scale and view place the map in the target
             */
            @Override
            public void paintGround(@NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer) {
                Main.this.drawGroundLists(target, width, height, renderer);
            }
        };

        this.placementLayer = new PlacementPreviewLayer(() -> this.session, this.gameClientState.getInspection(), worldContext);
        this.worldPass      = new ScrWorldPass(worldContext, List.of(this.placementLayer));

        this.playback = new ReplayPlayback(options.getSpeedIndex());

        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.presentThrottle       = new PresentThrottle(GameSpeed.THROTTLED_DRAW_INTERVAL);
        this.appliedFrameRateLimit = NO_FRAME_LIMIT;

        this.placementLayer.setPass(this.worldPass);

        // The quality of HD graphics of the options is selected again when the client opens and its graphics device is known (open).
        this.worldSkin = new WorldSkin(options.getInitialSceneQuality());

        this.consolePlayer         = Math.max(0, options.getConsolePlayer());
        this.consoleReplayControls = options.getConsolePlayer() < 0 || options.isConsoleReplayControls();

        this.pointerFixed = !Float.isNaN(options.getPointerX());

        this.windowModeTime = NO_WINDOW_MODE_TIME;

        this.commands = this.createCommandRegistry();

        if (options.getDebugLayers() != null) {
            for (DebugOverlay.Layer layer : DebugOverlay.Layer.values()) {
                this.debugOverlay.setEnabled(layer, false);
            }

            this.debugView = true;

            for (String layer : options.getDebugLayers().split(",")) {
                String name = layer.trim().toLowerCase(Locale.ROOT);

                if (name.startsWith("lights")) {
                    LightingView view = LightingView.find(name.contains("=") ? name.substring(name.indexOf('=') + 1) : LightingView.LIGHTS.getName());

                    this.worldSkin.setLightingDebugView(view == null ? -1 : view.getRendererIndex());
                } else if (!name.isEmpty() && !name.equals("info")) {
                    this.debugOverlay.setEnabled(DebugOverlay.Layer.valueOf(name.toUpperCase(Locale.ROOT)), true);
                }
            }
        }

        if (this.pointerFixed) {
            this.pointerHorizontal = options.getPointerX();
            this.pointerVertical   = options.getPointerY();
        }
    }

    /**
     * @return {@code true} if a game runs or the next pass loads one ({@link #pendingReplay}), {@code false} otherwise
     */
    boolean isGamePending() {
        return this.session != null || this.pendingReplay != null;
    }

    /**
     * Returns the selected scene backend. Both backends receive the same extraction of the game state; the HD backend is created on first use
     * for the loaded map and falls back to the SD backend with a warning when its assets fail; the SD backend draws while the HD terrain
     * preloads.
     *
     * @return the selected scene backend
     */
    private @NotNull SceneRenderer getSceneRenderer() {
        ClientContext client = this.clientContext;

        if (client == null) {
            throw Exceptions.newIllegalStateException("The client resources are not open.");
        }

        ClassicSceneRenderer classic = this.worldSkin.prepareClassicScene(this.requireRenderer(), client.getResources(),
                                                                          this.requireSession().getView().getMap().getTileset());

        if (this.worldSkin.getQuality() == null) {
            return classic;
        }

        if (this.worldSkin.getHdScene() == null) {
            try {
                this.openHdScene();
            } catch (IOException | RuntimeException exception) {
                this.setAssetWarning("HD renderer unavailable: " + exception.getMessage());
                this.worldSkin.setQuality(null);

                return classic;
            }
        }

        HdSceneRenderer hdScene = this.worldSkin.getHdScene();

        if (hdScene == null || hdScene.isPreloading()) {
            return classic;
        }

        return this.worldSkin.prepareHdScene(this.options.getGraphicsSettings().isSmoothTurning(),
                                             this.options.getGraphicsSettings().isEnvironmentEffects(),
                                             this.getSceneTime());
    }

    /**
     * Returns the interface text locale: the session locale resolved once from {@code --locale} (validated against the installed locales, else
     * the installed {@code .build.info} text locale, else {@code enUS}; see {@link GameLocaleUtils}). It also drives the session's speech.
     *
     * @return the interface text locale
     */
    private @NotNull String getTextLocale() {
        if (this.session != null) {
            return this.requireSession().getLocale();
        }

        return this.options.getLocale() != null ? this.options.getLocale() : GameLocaleUtils.readInstalledLocale(this.options.getGameDirectory());
    }

    boolean isConsoleShown() {
        return this.consolePlayer >= 0 && this.consoleView != null && this.session != null && this.requireSession().isPlaybackRequested() &&
               this.requireSession().getView().getUnitSystem().getUnitPool() != null;
    }

    /**
     * Tells whether the pointer is on the map view: inside the game view's columns and not on the console art, which the game screen's HUD
     * takes through its console plate ({@link ScrConsolePlate}). Without a game screen there is no HUD and no map view, so nothing acts through
     * the drawn console on the map.
     *
     * @return {@code true} if the game screen is built and the pointer is on the map view and not on the console, {@code false} otherwise
     */
    boolean isOnMapView() {
        if (!this.isConsoleShown() || this.pointerHorizontal >= this.viewWidth || this.pointerVertical >= this.viewHeight) {
            return false;
        }

        if (this.pointerHorizontal < this.gameViewport.getGameLeft() || this.pointerHorizontal >= this.gameViewport.getGameRight()) {
            return false;
        }

        GameScreen screen = this.getGameScreen();

        if (screen == null) {
            return false;
        }

        HudPart plate = screen.getHud().getConsolePlate();

        return plate == null || !plate.getWidget().isAt(this.pointerHorizontal, this.pointerVertical);
    }

    private boolean isLiveSession() {
        return this.session != null && this.requireSession().isLive();
    }

    /**
     * @return {@code true} if the game menu or outcome phase holds a game popup open, {@code false} otherwise
     */
    boolean isGamePopupOpen() {
        return this.gameMenu != null && this.gameMenu.isOpen() || this.endPhase != END_NONE;
    }

    /**
     * @return {@code true} if the menus' popup (the options popup of the game menu) is open over the game, {@code false} otherwise
     */
    boolean isGluePopupOverGame() {
        return this.glueState.isOverGame() && this.glueState.isPopupOpen();
    }

    /**
     * Returns whether a game dialog is open over the game: a game popup ({@link #isGamePopupOpen}), the menus' popup ({@link #isGluePopupOverGame}),
     * a console dialog ({@link ConsoleView#isDialogOpen}) or the network waiting dialog ({@link #isNetworkWaitDialogOpen}).
     *
     * @return {@code true} if a game dialog is open over the game, {@code false} otherwise
     */
    boolean isGameDialogOpen() {
        return this.isGamePopupOpen() || this.isGluePopupOverGame() || this.consoleView != null && this.consoleView.isDialogOpen() ||
               this.isNetworkWaitDialogOpen();
    }

    /**
     * @return {@code true} if a live single-player game is held by a game dialog ({@link #isGameDialogOpen}), {@code false} otherwise
     */
    boolean isSinglePlayerPaused() {
        return this.session != null && this.requireSession().isLive() && !this.requireSession().isNetworkGame() && this.isGameDialogOpen();
    }

    /**
     * @return {@code true} if the network waiting dialog has an open page, {@code false} otherwise
     */
    boolean isNetworkWaitDialogOpen() {
        return this.networkWaitDialog != null && this.networkWaitDialog.getOpenDialog() != null;
    }

    /**
     * @return {@code true} if the running game has muted unit speech, {@code false} otherwise
     */
    private boolean isUnitSpeechMuted() {
        return this.requireSession().getPresentation().getInterfaceLink().getLocalInterface().getUnitSpeechMuted() != 0;
    }

    /**
     * Sets the camera to the requested map top-left position, subject to its bounds.
     *
     * @param x the map column of the new top-left corner
     * @param y the map row of the new top-left corner
     */
    private void setCameraTopLeft(int x, int y) {
        if (this.session == null) {
            return;
        }

        this.createPlayViewCamera(this.requireSession()).moveTo(x, y);
    }

    /**
     * Creates the play view camera of a session: its camera as the game screen's camera, its range ending at the play view rows.
     *
     * @param session the session
     * @return the created {@link GameScreenCamera} instance
     */
    private @NotNull GameScreenCamera createPlayViewCamera(@NotNull ClientSession session) {
        return GameScreenCamera.ofPlayView(session.getCamera(), this.gameViewport);
    }

    /**
     * Reads the local interface of the running game, whose scroll step table EUD writes may change while the game runs.
     *
     * @return the local interface
     */
    private @NotNull LocalInterfaceState readLocalInterface() {
        return this.requireSession().getPresentation().getInterfaceLink().getLocalInterface();
    }

    /**
     * Creates the {@link ScrCameraDriver.Host} instance that the camera driver reads the running game through.
     *
     * @return the created {@link ScrCameraDriver.Host} instance
     */
    private ScrCameraDriver.@NotNull Host createCameraDriverHost() {
        return new ScrCameraDriver.Host() {
            /**
             * @return the camera of the running game
             */
            @Override
            public @NotNull ClientCamera getClientCamera() {
                return Main.this.requireSession().getCamera();
            }

            /**
             * @return {@code true} if the scroll pauses and the edge direction clears: no console layout or a confined pointer, {@code false} otherwise
             */
            @Override
            public boolean isScrollPaused() {
                ConsoleLayout layout = Main.this.consoleView == null ? null : Main.this.consoleView.getLayout();

                return layout == null || Main.this.gameClientState.isPointerConfined();
            }

            /**
             * Tests whether a game dialog is open over the game: a menu page, a popup, a console dialog or the network waiting dialog
             * ({@link Main#isGameDialogOpen}). An open dialog pauses the edge and key scroll but not a Center View scroll.
             *
             * @return {@code true} if a game dialog is open over the game, {@code false} otherwise
             */
            @Override
            public boolean isGameDialogOpen() {
                return Main.this.isGameDialogOpen();
            }

            /**
             * @return {@code true} if the Center View scroll holds its steps: a game dialog holds a live single-player game ({@link Main#isSinglePlayerPaused}), {@code false} otherwise
             */
            @Override
            public boolean isCenterViewPaused() {
                return Main.this.isSinglePlayerPaused();
            }

            /**
             * @param key a scroll key
             * @return {@code true} if the key scrolls: the window holds it down and the game lets it scroll (Home only in a live game, none the chat line holds), {@code false} otherwise
             */
            @Override
            public boolean isScrollKeyDown(@NotNull Key key) {
                return (Main.this.requireSession().isLive() || key != Key.HOME) && Main.this.isWindowKeyDown(key) &&
                       !Main.this.gameClientState.getChatPrompt().isHoldingKey(key);
            }

            /**
             * @param input a kind of the local player's camera input
             * @return {@code true} if the game blocks the input, so that it does not move the camera: the running game's plugins block it ({@link ScrGameView#isCameraInputBlocked}), {@code false} otherwise
             */
            @Override
            public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
                return Main.this.isCameraInputBlocked(input);
            }

            /**
             * @return the step table row of the key scroll: the key scroll speed of the options
             */
            @Override
            public int getKeyScrollSpeed() {
                return Main.this.options.getInterfaceSettings().getKeyScroll();
            }

            /**
             * @return the step table row of the edge scroll: the mouse scroll speed of the options
             */
            @Override
            public int getEdgeScrollSpeed() {
                return Main.this.options.getInterfaceSettings().getMouseScroll();
            }
        };
    }

    /**
     * Creates a {@link ScreenPointer} instance that gives the game screen ({@link GameScreen#getPointer}) the pointer the native scroll reads:
     * the client's pointer while it is in the window ({@link #isScrollPointerInWindow}), else no pointer ({@link ScrCameraDriver#NO_POINTER}).
     * The game screen is laid out in window pixels ({@link #layOutGameScreen}), the units of the client's pointer.
     *
     * @return the created {@link ScreenPointer} instance
     */
    private @NotNull ScreenPointer createScrollPointer() {
        return new ScreenPointer() {
            /**
             * @return the logical column of the pointer, negative without pointer
             */
            @Override
            public float getPointerX() {
                return Main.this.isScrollPointerInWindow() ? Main.this.pointerHorizontal : ScrCameraDriver.NO_POINTER;
            }

            /**
             * @return the logical row of the pointer
             */
            @Override
            public float getPointerY() {
                return Main.this.isScrollPointerInWindow() ? Main.this.pointerVertical : ScrCameraDriver.NO_POINTER;
            }
        };
    }

    /**
     * @return {@code true} if the applied display mode is fullscreen, {@code false} otherwise
     */
    private boolean isFullScreen() {
        DisplayMode mode = this.hostWindow == null ? null : this.hostWindow.getDisplayMode();

        return mode != null && mode != DisplayMode.WINDOWED;
    }

    /**
     * Returns the staged or current network latency, or the no-latency sentinel outside a live network game.
     *
     * @return the shown latency, or {@link #NO_LATENCY} outside a live network game
     */
    private int getShownLatency() {
        ClientSession current = this.session;

        if (current == null || !current.isLive() || !current.isNetworkGame()) {
            return NO_LATENCY;
        }

        return this.pendingLatency != NO_LATENCY ? this.pendingLatency : current.getLatency();
    }

    private boolean isOptionAvailable(@NotNull SettingKey<?> key) {
        if (key.equals(ScrOptions.GAME_SPEED)) {
            return this.session == null || this.requireSession().isLive() && !this.requireSession().isNetworkGame();
        }

        if (key.equals(ScrOptions.MOUSE_CONFINE)) {
            return !this.isFullScreen();
        }

        if (key.equals(ScrOptions.CINEMATIC_SUBTITLES) || key.equals(ScrOptions.ORIGINAL_UNIT_VOICES) || key.equals(ScrOptions.ORIGINAL_CAMPAIGN)) {
            return this.session == null;
        }

        // Disable Hardware Cursor while Mouse Scaling is enabled.
        if (key.equals(ScrOptions.HARDWARE_CURSOR)) {
            return !this.options.getInterfaceSettings().isMouseScaling();
        }

        return true;
    }

    /**
     * @return the glue's open popups over the game, bottom first, as modal dialog layers (none without a popup)
     */
    @NotNull List<ScrDialog> getGluePopupLayers() {
        return this.glueState.isOverGame() ? this.glueState.getPopupLayers() : List.of();
    }

    /**
     * Returns the open in-game popup of live play: the victory / defeat box, else the game menu page.
     *
     * @return the open in-game popup, or {@code null} when none is open
     */
    @Nullable ScrDialog getOpenGamePopup() {
        if (this.session == null || this.consoleView == null) {
            return null;
        }

        if (this.endPhase == END_BOX) {
            return this.outcomeBox == null ? null : this.outcomeBox.getDialog();
        }

        GameMenu menu = this.gameMenu;

        return menu == null ? null : menu.getDialog();
    }

    /**
     * Decodes the bounded next-scenario map string, or returns {@code null} when none is present.
     *
     * @return the next-scenario name, or {@code null} when none is present
     */
    private @Nullable String getNextScenario() {
        ScrTriggerContext context = this.requireSession().getView().getTriggerContext();
        MapStringSection strings = this.requireSession().getPresentation().getInterfaceLink().getMessageLines().getMapStringSection();

        if (context == null || strings == null || context.getNextScenarioString() == 0) {
            return null;
        }

        byte[] name = strings.getStringBytes(context.getNextScenarioString());

        if (name == null) {
            return null;
        }

        return LegacyTextUtils.decode(name, 0, Math.min(name.length, NEXT_SCENARIO_LENGTH));
    }

    /**
     * Resolves the four score-row force names when the current settings and interface permit them.
     *
     * @return the four force names, or {@code null} when the settings or the interface do not permit them
     */
    private @NotNull String @Nullable [] getScoreForceNames() {
        ClientSession current = this.requireSession();
        GameSettings settings = current.getView().getGameSettings();
        boolean teamGame = settings instanceof ReplaySettings replay && replay.getTeamsEnabled() != 0;

        if (settings == null || this.consoleView == null ||
            !teamGame && (settings.getVictoryCondition() != 0 || settings.getCreateInitialUnits() != 0 || settings.getTournamentMode() != 0)) {
            return null;
        }

        String[] forces = new String[PlayerTable.FORCE_COUNT];

        for (int force = 0; force < forces.length; force++) {
            forces[force] = ForceNamesUtils.resolveForceName(this.consoleView::getNetworkText, teamGame, current.getForceName(force), force + 1);
        }

        return forces;
    }

    /**
     * Collects the scenario's force names, which the score screen shows as map texts.
     *
     * @return the scenario's nonempty force names
     */
    private @NotNull Set<@NotNull String> getMapForceNames() {
        Set<String> names = new HashSet<>();

        for (int force = 0; force < PlayerTable.FORCE_COUNT; force++) {
            String name = this.requireSession().getForceName(force);

            if (name != null && !name.isEmpty()) {
                names.add(name);
            }
        }

        return names;
    }

    /**
     * @return {@code true} if the replay trigger-local player has the victory state, {@code false} otherwise
     */
    private boolean isReplayLocalPlayerVictorious() {
        int local = this.requireSession().getTriggerLocalPlayer();

        if (local < 0 || local >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return false;
        }

        Player record = this.requireSession().getView().getPlayerTable().getPlayer(local);

        return record != null && record.getVictoryState() == TriggerPlayerResults.VICTORY;
    }

    /**
     * Returns the live local player or the replay trigger-local player, using the viewer sentinel when absent.
     *
     * @return the score screen's local player, or {@link #REPLAY_VIEWER_SCORE_PLAYER} when absent
     */
    private int getScoreLocalPlayer() {
        if (this.requireSession().isLive()) {
            return this.requireSession().getLocalPlayer();
        }

        int local = this.requireSession().getTriggerLocalPlayer();

        return local >= 0 && local < PlayerTable.PLAYABLE_PLAYER_SLOTS ? local : REPLAY_VIEWER_SCORE_PLAYER;
    }

    /**
     * Returns the active placement or targeting prompt key, or {@code null} outside those modes.
     *
     * @return the prompt key, or {@code null} outside those modes
     */
    private @Nullable String getModePromptKey() {
        if (this.worldInterface != null && this.worldInterface.getPlacementType() >= 0) {
            return LOCATION_PROMPT_KEY;
        }

        if (this.consoleModel != null && this.consoleModel.getMode().isTargeting()) {
            return TARGET_PROMPT_KEY;
        }

        return null;
    }

    private int getPlayerColor(int owner) {
        Player player = owner >= 0 && owner < PlayerTable.PLAYER_SLOTS ? this.requireSession().getView().getPlayerTable().getPlayer(owner) : null;

        return player != null ? player.getColor() : owner;
    }

    /**
     * @return the session status, or {@code Stopped at frame N.} when a running replay ends at the rendered-frame limit
     */
    private @NotNull String getExitStatus() {
        if (this.requireSession().isPlaybackRequested() && this.requireSession().canStep()) {
            return "Stopped at frame " + this.requireSession().getLastCompletedFrame() + ".";
        }

        return this.requireSession().getStatus();
    }

    /**
     * Sets a rendering warning in the footer; like chat, it ages out after seven seconds unless it is raised again.
     *
     * @param warning the warning text
     */
    void setAssetWarning(@NotNull String warning) {
        this.assetWarning     = warning;
        this.assetWarningTime = System.nanoTime();
    }

    private @NotNull String getPlaybackDetail() {
        if (this.requireSession().getFailureBoundary() == null) {
            return "";
        }

        return "Stopped in " + this.requireSession().getRuntimePhase() + " at state frame " + this.requireSession().getView().getCurrentFrame() + ".";
    }

    private @NotNull String getPlaybackLine() {
        long completed = this.requireSession().getLastCompletedFrame();
        long total = this.requireSession().getReplay().getHeader().getFrames();
        String boundary = this.requireSession().getFailureBoundary();

        if (boundary != null) {
            return "Failed after frame " + completed + " of " + total + "; boundary " + boundary;
        }

        if (this.requireSession().isFinished()) {
            return "Finished at frame " + completed + " of " + total + ".";
        }

        if (completed < 0) {
            return "Replay starting.";
        }

        return (this.playing ? "Playing" : "Paused") + " at frame " + completed + " of " + total + ", speed " + this.getReplaySpeedLabel() + ".";
    }

    /**
     * @return the replay's speed setting and factor as a label such as {@code Fastest x4}
     */
    private @NotNull String getReplaySpeedLabel() {
        GameSpeed timing = this.requireSession().getFrameTiming();

        return REPLAY_SPEED_NAMES[timing.getSpeedIndex()] + (timing.getFactor() > 1 ? " x" + timing.getFactor() : "");
    }

    /**
     * @return the platform pointer of the window, created on first use
     * @throws IllegalStateException if the window does not exist yet
     */
    private @NotNull CursorSurface getCursorSurface() {
        CursorSurface surface = this.cursorSurface;

        if (surface == null) {
            surface            = this.requireSceneClient().getCursor();
            this.cursorSurface = surface;
        }

        return surface;
    }

    /**
     * Returns the client state that owns the window's input: the one the current scene picks ({@link ScrClientScene#getInputState}), or the
     * one over a game without a scene ({@link #getGameInputState}).
     *
     * @return the client state that owns the window's input
     */
    private @NotNull ClientState getInputState() {
        ScrClientScene scene = this.findScene();

        return scene != null ? scene.getInputState() : this.getGameInputState();
    }

    /**
     * Returns the client state that owns the window's input over a game: the glue while its popup (the options popup, a modal dialog) is open
     * over the game, otherwise the game.
     *
     * @return the client state that owns the window's input over a game
     */
    @NotNull ClientState getGameInputState() {
        return this.isGluePopupOverGame() ? this.glueState : this.gameClientState;
    }

    /**
     * @return the current scene of the engine client, or {@code null} before the client is open or without a scene of the client
     */
    private @Nullable ScrClientScene findScene() {
        SceneClient client = this.sceneClient;
        ClientScene current = client != null ? client.getScenes().getScene() : null;

        return current instanceof ScrClientScene scene ? scene : null;
    }

    /**
     * @return the game scene the window shows, also under the loading scene ({@link ScrClientScene#getShownScene}), else {@code null}
     */
    @Nullable GameScene findGameScene() {
        ScrClientScene scene = this.findScene();

        return scene != null && scene.getShownScene() instanceof GameScene shown ? shown : null;
    }

    /**
     * @return the glue asset set of the selected graphics
     */
    private @NotNull String getGlueQualityPrefix() {
        HdRenderAssets.Quality quality = this.worldSkin.getQuality();

        return quality == null ? GlueCanvas.SD_PREFIX : quality == HdRenderAssets.Quality.HD2 ? GlueCanvas.HD2_PREFIX : GlueCanvas.HD_PREFIX;
    }

    /**
     * @return what the client's loading loads for the loading panel: the HD quality being loaded, or {@code null}
     */
    private @Nullable String getLoadingCaption() {
        HdRenderAssets.Quality quality = this.worldSkin.getQuality();

        return quality == null ? null : quality.name();
    }

    /**
     * @return the client's interface renderer, or {@code null} before the client resources are opened
     */
    private @Nullable InterfaceRenderer getInterfaceRenderer() {
        return this.clientContext == null ? null : this.clientContext.getInterfaceRenderer();
    }

    private @NotNull String getPlayerName(int slot) {
        List<ReplayHeader.ReplayPlayer> players = this.requireSession().getReplay().getHeader().getPlayers();

        if (slot >= 0 && slot < players.size() && !players.get(slot).getName().isEmpty()) {
            return players.get(slot).getName();
        }

        return "Player " + (slot + 1);
    }


    /**
     * Opens a scene of the client ({@link ScrClientScene}); the first scene opens the client on the engine client ({@link #open}).
     *
     * @param client the engine client
     * @throws IOException if the world renderer cannot be created
     */
    void openScene(@NotNull SceneClient client) throws IOException {
        if (this.openScenes == 0) {
            this.open(client);
        }

        this.openScenes++;
    }

    /**
     * @return {@code true} if one scene of the client is open, whose close ends the client, {@code false} otherwise
     */
    boolean isLastScene() {
        return this.openScenes == 1;
    }

    /**
     * Closes a scene of the client; the last scene ends the client ({@link #close}).
     */
    void closeScene() {
        this.openScenes--;

        if (this.openScenes == 0) {
            this.close();
        }
    }

    /**
     * Opens the client on the engine client: takes its window, its graphics device and its pointer, selects the starting graphics quality by
     * the device's video memory ({@link ClientOptions#getSceneQuality}), creates the world renderer, the shared upload context and the SC:R
     * sections of the frame profile ({@link ClientProfile}), registers the frame profile command in the slash commands ({@link ProfileCommands}),
     * binds the window's input method to the edit controls ({@link InputMethod#install}) and adds the client-wide input handlers
     * ({@link #inputRecorder}, {@link #clientKeys}, {@link #leadingInput}); compositions and dropped files arrive as input events. The client's
     * scenes run the passes and render the frames ({@link ScrClientScene}); the engine client shell presents them.
     *
     * @param client the engine client
     * @throws IOException if the world renderer cannot be created
     */
    private void open(@NotNull SceneClient client) throws IOException {
        // Set the archive locale before opening maps. The configured language takes effect on the next startup; languages other than enUS, deDE,
        // esES, frFR and itIT use enUS for map archives.
        MpqArchive.setLocale(MpqArchive.toStormLocale(this.getTextLocale()));

        SimulationWatchdog watchdog = new SimulationWatchdog(client.getWork());

        watchdog.setStallListener(() -> this.replayWriter.saveStalled(this.session));

        this.simulationWatchdog = watchdog;

        HostWindow mainWindow = client.getDisplay().getWindow();
        GraphicsDevice device = mainWindow.getGraphicsDevice();
        long videoMemory = device.getCapabilities().getVideoMemory();

        this.sceneClient = client;
        this.hostWindow  = mainWindow;

        this.worldSkin.setQuality(this.options.getSceneQuality(videoMemory));

        this.applyDisplayPacing();

        // A graphics context that shares the window's objects: the HD image set uploads its load there on a thread of its own, overlapping
        // the render thread's work (null if it cannot be created: uploads stay here).
        this.uploadContext = device.createSharedContext();
        this.renderer      = new WorldRenderer(device);
        this.clientProfile = new ClientProfile(client.getProfile(), client.getUpdateSection(), client.getDrawSection(), this.worldPass,
                                               this.worldSkin::getHdScene);

        new ProfileCommands(client.getProfile()).register(this.commands);

        this.updateDimensions();
        this.installTextInput();
        this.applyWindowMode();
        this.placeOpeningPointer();

        client.addInputHandler(this.inputRecorder);
        client.addInputHandler(this.clientKeys);
        client.addInputHandler(this.leadingInput);

        LOGGER.debug("GRAPHICS: " + device.getCapabilities().getDescription() + ", video memory " +
                     (videoMemory >> HdImageSet.MEBIBYTE_SHIFT) + " MiB");

        this.renderedFrames   = 0;
        this.previousPassTime = client.getTime();
    }

    /**
     * Begins the pass of one client frame, which the current scene then runs ({@link ScrClientScene#update}): stamps the clocks, takes the
     * interface ticks the pass runs, applies the window, display, pacing and graphics options and starts the game a pending replay names. The
     * pending replay shows its loading caption on a frame of its own ({@link SceneClient#presentFrame}) before it loads. A replay load or a
     * loading step runs after the scene time of its pass was taken, so neither that pass nor the next one takes time: the next pass restarts the
     * pass clock at its own scene time, as it restamps the interface clock of a game the load started.
     *
     * @param time the scene time in milliseconds
     * @throws IOException if the loading caption cannot be drawn or a bounded replay load fails
     */
    void beginPass(long time) throws IOException {
        this.requireClientProfile().follow(this.session);

        ClientSession started = this.session;

        if (this.interfaceClockStale && started != null && started.isPlaybackRequested()) {
            started.stampInterfaceClock();
        }

        if (this.passClockStale) {
            this.previousPassTime = time;
        }

        this.interfaceClockStale = false;
        this.passClockStale      = false;

        this.interfaceTicksDue = this.session == null
                                 ? 0
                                 : this.requireSession().getPresentation().getInterfaceLink().getLocalInterface()
                                       .advanceInterfaceTicks((int) this.getSceneTime(), MAXIMUM_INTERFACE_TICKS);

        this.applyWindowMode();

        // A live game with a short override frame draws at the throttle's interval, never more often than the user's frame rate limit, and never
        // waits for the display or the host's pacing.
        this.presentThrottle.setFrameRateLimit(this.options.getEffectiveFrameRateLimit());
        this.presentThrottle.setActive(this.session != null && this.requireSession().isDrawThrottled(), this.getSceneTime());

        this.applyDisplayPacing();
        this.applyGameSpeedOption();

        this.updateDimensions();
        // The screen geometry of this pass, before input reads it (edge scroll, minimap, camera jumps).
        this.updateGameViewport();

        this.applyGamma();
        this.requireRenderer().setShadowStacking(this.options.getGraphicsSettings().isShadowStacking());
        this.renderer.setSdFilterMode(this.options.getGraphicsSettings().getSdFilterMode());

        if (this.pendingReplay != null) {
            Path replayPath = this.pendingReplay;

            // A frame of its own shows the loading caption before the load.
            this.loadingCaption = "Loading " + replayPath.getFileName();
            this.requireSceneClient().presentFrame();

            this.loadingCaption = null;
            this.pendingReplay  = null;

            // Queues the image set load of a game started before the selected graphics loaded (--ums, --replay); it runs on the loading
            // screen after the map loads below, with the images the game data's mods add.
            this.ensureImageSet();
            this.loadReplay(replayPath);

            this.interfaceClockStale = true;
            this.passClockStale      = true;

            if (this.options.getSeekFrame() >= 0 && this.session != null && this.requireSession().isPlaybackRequested()) {
                this.playback.requestSeek(this.options.getSeekFrame());
                this.seekSequenceIndex = 0;
            }

            if (this.options.isPlayRequested() && this.session != null && this.requireSession().canStep()) {
                this.playing                  = true;
                this.automaticPlaybackStarted = true;
            }
        }
    }

    /**
     * Runs the client's steps of a pass without loading: the session pass of a running game ({@link #updateInput}: its camera, screen parts
     * and playback), the sound and the pointer speed, for the scene time since the previous pass, at most {@link #MAXIMUM_PASS_MILLISECONDS}.
     * A pass whose frame is not drawn (a live game under its draw throttle before the next client frame, a graphics load the pass started) skips
     * the frame ({@link SceneClient#skipFrame}): the engine client neither draws nor presents it and runs the next frame at once.
     *
     * @param time the scene time in milliseconds
     * @return {@code true} if the engine client draws the frame of the pass, {@code false} if the pass skipped it or the window has no framebuffer
     */
    boolean updateClient(long time) {
        long elapsed = this.passClockStale ? 0 : Math.min(time - this.previousPassTime, MAXIMUM_PASS_MILLISECONDS);

        this.updateInput(elapsed);
        this.updateSound();
        this.updatePointerSpeed();

        this.previousPassTime = time;

        if (!this.hasFramebuffer()) {
            return false;
        }

        if (this.loading.isLoading()) {
            // A graphics change during this pass's input (F5, the options, /graphics) started a load: the next pass draws its first loading
            // frame instead of building the HD scene on a set still loading.
            this.requireSceneClient().skipFrame();

            return false;
        }

        if (!this.presentThrottle.takePresentDue(this.getSceneTime())) {
            this.requireSceneClient().skipFrame();

            return false;
        }

        return true;
    }

    /**
     * Renders the loading caption of a pending replay into the window's target on the frame {@link #beginPass} presents for it before the load,
     * completed with the status overlay and the cursor ({@link #completeFrame}).
     *
     * @return {@code true} if the frame shows the caption, {@code false} without one
     */
    boolean renderCaption() {
        String caption = this.loadingCaption;

        if (caption == null) {
            return false;
        }

        this.drawFrame(caption);
        this.completeFrame();

        return true;
    }

    /**
     * @return {@code true} if the window's framebuffer has a size to draw into, {@code false} otherwise
     */
    boolean hasFramebuffer() {
        return this.framebufferWidth > 0 && this.framebufferHeight > 0;
    }

    /**
     * Renders the frame of a scene into the window's target with the screenshots due on it, advances the command-line seek sequence and
     * completes the frame with the status overlay and the cursor ({@link #completeFrame}); the engine client presents it afterwards.
     *
     * @param shown the scene whose frame shows ({@link ScrClientScene#drawFrame})
     * @return {@code true} for the frame that ends the run, {@code false} otherwise
     * @throws IOException if a screenshot cannot be written
     */
    boolean renderFrame(@NotNull ScrClientScene shown) throws IOException {
        shown.drawFrame();
        this.renderedFrames++;

        if (this.pendingShot != null) {
            this.captureScreenshot(this.pendingShot);
            this.pendingShot = null;
        }

        this.advanceSeekSequence();

        boolean lastFrame = this.options.getFrameLimit() > 0 && this.renderedFrames >= this.options.getFrameLimit() ||
                            this.automaticPlaybackStarted && !this.playing && this.playback.getSeekTarget() < 0 ||
                            this.seekSequenceEnded && !this.options.isPlayRequested();

        if (lastFrame && this.options.getScreenshotPath() != null) {
            this.captureScreenshot(this.resolveScreenshotPath(this.options.getScreenshotPath()));
        }

        this.completeFrame();

        return lastFrame;
    }

    /**
     * Hands an input event of the scene to the client: the pending event of the client-wide input ({@link #recordInput}) goes to the active
     * client state ({@link #routePendingInput}). An event of the window's composition goes to the chat prompt, the scene's text input
     * ({@link InputMethod#handleComposition}). A composition event the chat prompt does not take and an event the client routed already are not
     * used.
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} if the client used the event, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event) {
        if (event.isCompositionEvent()) {
            return InputMethod.handleComposition(event);
        }

        return this.routePendingInput();
    }

    /**
     * Returns whether the chat prompt is open and takes typed text: the scene and the open dialogs without a text input control of their own then
     * take the composition of the input method for it ({@link ScrDialog.InputProcedure#isTakingText}).
     *
     * @return {@code true} if the chat prompt is open and takes typed text, {@code false} otherwise
     */
    boolean isTakingText() {
        return InputMethod.isTakingText() && this.gameClientState.getChatPrompt().isOpen();
    }

    /**
     * Tells whether the input method bound to the client window shows a composition in the text input that takes text
     * ({@link InputMethod#isComposing}).
     *
     * @return {@code true} if a composition is shown, {@code false} otherwise and before the client is open
     */
    boolean isComposing() {
        InputMethod method = this.inputMethod;

        return method != null && method.isComposing();
    }

    /**
     * Finishes a run whose frame loop ended normally: saves the live game's replay, reports the automatic playback's end and the smoke result, and
     * captures the final screenshot of a screenshot run.
     *
     * @param shown the scene the window shows, whose frame the final screenshot captures ({@link ScrClientScene#drawFrame})
     * @throws IOException if a screenshot cannot be written or a smoke run could not load unit images
     */
    void finishRun(@NotNull ScrClientScene shown) throws IOException {
        this.replayWriter.saveAtEnd(this.session);

        ClientSession finished = this.session;

        if (this.automaticPlaybackStarted && finished != null) {
            if (finished.isFinished() || finished.getFailureBoundary() != null) {
                LOGGER.info("PLAYBACK END: completed frame " + finished.getLastCompletedFrame() + ", status " + finished.getStatus());
            } else {
                LOGGER.info("PLAYBACK STOPPED: Stopped at frame " + finished.getLastCompletedFrame() + " of " +
                            finished.getReplay().getHeader().getFrames() + " by the rendered-frame limit.");
            }

            LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(finished.getView().getRandomState()) +
                         ", calls " + finished.getView().getRandomCallCount() +
                         "; original runtime state not collected.");
        }

        if (this.options.getFrameLimit() > 0) {
            if (!this.placementLayer.getUnavailableUnitTypes().isEmpty()) {
                throw Exceptions.newIOException("Smoke render could not load unit images for types {0}",
                                                String.valueOf(this.placementLayer.getUnavailableUnitTypes()));
            }

            LOGGER.info("SMOKE OK: " + this.renderedFrames + " frames rendered" +
                        (this.session == null ? ", no replay loaded" : ", " + this.getExitStatus()));
        } else if (this.options.getScreenshotPath() != null) {
            shown.drawFrame();
            this.captureScreenshot(this.resolveScreenshotPath(this.options.getScreenshotPath()));
        }
    }

    /**
     * Ends a run, also after a failure: restores the pointer speed, saves the live game's replay and releases the client resources in reverse
     * order, the simulation watchdog last; the window and its pointer belong to the engine client.
     */
    private void close() {
        try {
            this.pointerSpeed.restore();
        } catch (RuntimeException exception) {
            LOGGER.warning("POINTER SPEED NOT RESTORED: " + exception.getMessage());
        }

        // An exception out of the frame loop ends the running game too: write its replay before the session goes.
        try {
            this.replayWriter.saveAtEnd(this.session);
        } catch (RuntimeException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception);
        }

        // A failing step is logged and the later steps still run: the GL objects go before the windows and the host.
        IgnoreException.execute(
                this::removeInputHandlers,
                this::endProfile,
                this.glueState::close,
                this.loading::cancel,
                this::closeImageSet,
                this.worldSkin::closeClassicScene,
                this::closeConsole,
                () -> closeResource(this.clientContext),
                () -> closeResource(this.openedInstallation),
                () -> closeResource(this.renderer),
                () -> closeResource(this.uploadContext),
                () -> closeResource(this.session),
                () -> closeResource(this.simulationWatchdog)
        );
    }

    /**
     * Reports each completed command-line seek, captures a screenshot when the screenshot path contains {@code %d}, and requests the next target,
     * which may lie before the current frame.
     *
     * @throws IOException if a screenshot cannot be written
     */
    private void advanceSeekSequence() throws IOException {
        if (this.seekSequenceIndex < 0 || this.session == null || this.playback.getSeekTarget() >= 0) {
            return;
        }

        long[] targets = this.options.getSeekFrames();
        long completed = this.requireSession().getLastCompletedFrame();

        LOGGER.info("SEEK DONE: target " + targets[this.seekSequenceIndex] + ", completed frame " + completed +
                    ", RNG state " + Integer.toUnsignedString(this.requireSession().getView().getRandomState()) +
                    ", calls " + this.requireSession().getView().getRandomCallCount() + ", status " + this.requireSession().getStatus());

        for (String command : this.options.getCommands()) {
            LOGGER.info("COMMAND: " + command + " -> " + this.runPromptCommand(command));
        }

        Path screenshot = this.options.getScreenshotPath();

        if (screenshot != null && screenshot.getFileName().toString().contains("%d")) {
            this.captureScreenshot(this.resolveScreenshotPath(screenshot));
        }

        this.seekSequenceIndex++;

        if (this.seekSequenceIndex < targets.length) {
            this.playback.requestSeek(targets[this.seekSequenceIndex]);
        } else {
            this.seekSequenceIndex = -1;
            this.seekSequenceEnded = true;
        }
    }

    /**
     * Resolves a command-line screenshot path for the last completed replay frame.
     *
     * @param path the command-line screenshot path, whose file name may contain {@code %d}
     * @return the path with {@code %d} replaced by the last completed replay frame
     */
    private @NotNull Path resolveScreenshotPath(@NotNull Path path) {
        String name = path.getFileName().toString();

        if (!name.contains("%d")) {
            return path;
        }

        long frame = this.session == null ? -1 : this.requireSession().getLastCompletedFrame();

        return path.resolveSibling(name.replace("%d", Long.toString(frame)));
    }

    /**
     * Removes the client-wide input handlers from the engine client.
     */
    private void removeInputHandlers() {
        SceneClient client = this.sceneClient;

        if (client != null) {
            client.removeInputHandler(this.inputRecorder);
            client.removeInputHandler(this.clientKeys);
            client.removeInputHandler(this.leadingInput);
        }
    }

    /**
     * Ends the profile session of the running game, if the client opened.
     */
    private void endProfile() {
        ClientProfile current = this.clientProfile;

        if (current != null) {
            current.end();
        }
    }

    private void installTextInput() {
        this.inputMethod = InputMethod.install(this.requireHostWindow().getTextInputMethod(), new InputMethod.Sink() {
            /**
             * Sends a keyboard event.
             *
             * @param event the key press or release
             */
            @Override
            public void onKeyEvent(@NotNull InputEvent event) {
                Main.this.routeComposedInput(event);
            }

            /**
             * Sends a typed code point.
             *
             * @param codePoint the typed code point
             */
            @Override
            public void onCharacterTyped(int codePoint) {
                Main.this.routeComposedInput(InputEvent.createCharacterTyped(codePoint));
            }
        });
    }

    /**
     * Records the input state of an event of the engine client before the layers and the scene see it, as a client-wide input handler
     * ({@link SceneClient#addInputHandler}): the pointer position of a pointer move, the held-button bits of a button and the native key state of a
     * key press or release, in framebuffer pixels, which the client's screens work in. The event becomes the pending event, which the open dialog
     * the layer stack hands it to, or else the scene, routes to the active client state ({@link #takePendingInput}). A fixed pointer does not
     * follow the window's pointer moves, and a button the window reports away from the client's pointer (a fixed pointer, or a pointer a script
     * moved) goes on at the client's pointer ({@link #routeAtPointer}); an event the client hands at its pointer passes as it is. Every other
     * event goes on to the client-wide hotkeys, the layers and the scene.
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} for a window pointer move under a fixed pointer and for a button handed on at the client's pointer, {@code false} otherwise
     */
    private boolean recordInput(@NotNull InputEvent event) {
        InputEvent routed = this.toFramebufferEvent(event);

        if (!this.pointerRouting) {
            switch (routed.getType()) {
                case POINTER_MOVED -> {
                    if (this.pointerFixed) {
                        return true;
                    }

                    this.recordPointer(routed.getX(), routed.getY());
                }
                case BUTTON_PRESSED, BUTTON_RELEASED -> {
                    this.recordButton(routed);

                    if (routed.getX() != this.pointerHorizontal || routed.getY() != this.pointerVertical) {
                        this.routeAtPointer(routed.createAt(this.pointerHorizontal, this.pointerVertical));

                        return true;
                    }
                }
                case KEY_PRESSED, KEY_RELEASED -> this.recordKey(routed);
                default -> {
                }
            }
        }

        this.pendingInput = routed;

        return false;
    }

    /**
     * Hands an event to the engine client again at the client's pointer, through the client-wide input handlers, the layers and the scene; the
     * recorder lets it pass as it is. Without an engine client the active client state takes it. A route that runs while the client routes
     * another event (a step that moves the pointer) leaves that event pending as it found it.
     *
     * @param event the event, its pointer position in framebuffer pixels
     */
    private void routeAtPointer(@NotNull InputEvent event) {
        SceneClient client = this.sceneClient;

        if (client == null) {
            this.getInputState().onInput(event);

            return;
        }

        InputEvent pending = this.pendingInput;
        boolean routing = this.pointerRouting;

        this.pointerRouting = true;

        try {
            client.handleInput(event);
        } finally {
            this.pointerRouting = routing;
            this.pendingInput   = pending;
        }
    }

    /**
     * Takes the client-wide hotkeys of an event of the engine client before the layers and the scene, as a client-wide input handler
     * ({@link SceneClient#addInputHandler}): the display keys and the popup accelerators ({@link #handleDisplayKey}).
     *
     * @param event the event
     * @return {@code true} if the event is a hotkey that ran, {@code false} otherwise
     */
    private boolean handleClientKey(@NotNull InputEvent event) {
        if (!this.handleDisplayKey(event)) {
            return false;
        }

        this.pendingInput = null;

        return true;
    }

    /**
     * Runs the steps of the active client state that the native order puts before the dialogs on the pending event, as a client-wide input
     * handler after the client-wide hotkeys ({@link ClientState#handleLeadingInput}); a pointer event that goes on to the layers finds the open
     * dialogs at their anchors ({@link ClientContext#moveDialogsToAnchors}).
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} if a step took the event, {@code false} otherwise
     */
    private boolean routeLeadingInput(@NotNull InputEvent event) {
        InputEvent pending = this.pendingInput;
        InputEvent routed = pending == null ? null : this.toStateEvent(pending);

        if (routed != null && this.getInputState().handleLeadingInput(routed)) {
            this.pendingInput = null;

            return true;
        }

        ClientContext context = this.clientContext;

        if (context != null && event.hasPosition()) {
            context.moveDialogsToAnchors();
        }

        return false;
    }

    /**
     * Runs the native procedures for an event the layer stack hands an open dialog, as the input procedure of the dialogs
     * ({@link ClientContext#setDialogInput}): an event of the window's composition goes to the chat prompt ({@link InputMethod#handleComposition});
     * the pending event goes to the active client state with the dialog ({@link ClientState#handleDialogInput}), and a pointer move hovers the
     * dialog's control ({@link ClientState#hoverDialog}). An open dialog takes every event the stack hands it but a composition event.
     *
     * @param dialog the dialog the layer stack hands the event to
     * @param event  the event, its pointer position in the dialog's space
     * @return {@code true} if the event is no composition event or the chat prompt took the composition, {@code false} otherwise
     */
    private boolean routeDialogInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
        if (event.isCompositionEvent()) {
            return InputMethod.handleComposition(event);
        }

        ClientState state = this.getInputState();
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            state.handleDialogInput(routed, dialog, event);
        }

        if (event.getType() == InputEvent.Type.POINTER_MOVED) {
            state.hoverDialog(dialog, event);
        }

        return true;
    }

    /**
     * Runs the native procedures for a pointer move while an open dialog holds a press and the hover goes on to another layer, as the input
     * procedure of the dialogs: the pending move goes to the active client state with the dialog ({@link ClientState#handleDialogInput}), which
     * drags the pressed control; the hover stays as the stack set it.
     *
     * @param dialog the dialog that holds the press
     * @param event  the pointer move, its position in the dialog's space
     */
    private void routeHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            this.getInputState().handleDialogInput(routed, dialog, event);
        }
    }

    /**
     * Routes the pending event of the client-wide input ({@link #recordInput}) to the active client state once, as no layer took it
     * ({@link #takePendingInput}).
     *
     * @return {@code true} if an event was pending, {@code false} if the client routed it already
     */
    private boolean routePendingInput() {
        boolean pending = this.pendingInput != null;
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            this.getInputState().onInput(routed);
        }

        return pending;
    }

    /**
     * Takes the pending event of the client-wide input ({@link #recordInput}) once, as the active client state sees it
     * ({@link #toStateEvent}); the first dropped file becomes the next game to load (a replay or a map).
     *
     * @return the event, or {@code null} if the client routed it already, for dropped files and for a button event that names no button
     */
    private @Nullable InputEvent takePendingInput() {
        InputEvent event = this.pendingInput;

        this.pendingInput = null;

        if (event == null) {
            return null;
        }

        if (event.getType() == InputEvent.Type.FILES_DROPPED) {
            this.dropFiles(event.getFiles());

            return null;
        }

        return this.toStateEvent(event);
    }

    /**
     * Gives an event of the client-wide input as the active client state sees it: a pointer move and a button at the recorded pointer position,
     * a button press with the double press of the window's detector, and every other event as it is.
     *
     * @param event the event, its pointer position in framebuffer pixels
     * @return the event, or {@code null} for dropped files, which go to no client state, and for a button event that names no button
     */
    private @Nullable InputEvent toStateEvent(@NotNull InputEvent event) {
        PointerButton button = event.getButton();

        return switch (event.getType()) {
            case POINTER_MOVED -> InputEvent.createPointerMoved(this.pointerHorizontal, this.pointerVertical);
            case BUTTON_PRESSED -> button == null
                                   ? null
                                   : InputEvent.createButtonPressed(button, event.getModifiers(), this.pointerHorizontal, this.pointerVertical,
                                                                    event.isDoublePress());
            case BUTTON_RELEASED -> button == null
                                    ? null
                                    : InputEvent.createButtonReleased(button, event.getModifiers(), this.pointerHorizontal, this.pointerVertical);
            case FILES_DROPPED -> null;
            default -> event;
        };
    }

    /**
     * Routes a key or a typed character of the input method's composition ({@link InputMethod.Sink}) the way the window's keys go past the
     * layers: its native key state, the client-wide hotkeys, the steps before the dialogs, then the active client state.
     *
     * @param event the key event or typed character
     */
    private void routeComposedInput(@NotNull InputEvent event) {
        this.recordInput(event);

        if (!this.handleClientKey(event) && !this.routeLeadingInput(event)) {
            this.routePendingInput();
        }
    }

    /**
     * Converts the pointer position of a pointer or wheel event from the logical units of the client's surface to framebuffer pixels; other
     * events, and every event while the surface is pixel-exact or not yet placed, keep their position.
     *
     * @param event an event of the engine client, its pointer position in the logical units of the client's surface
     * @return the event with its pointer position in framebuffer pixels, which the client's screens work in
     */
    private @NotNull InputEvent toFramebufferEvent(@NotNull InputEvent event) {
        SceneClient client = this.sceneClient;
        UiSurface surface = client == null ? null : client.getSurface();

        if (surface == null || surface.isPixelExact() || !event.isPointerEvent() && event.getType() != InputEvent.Type.WHEEL_SCROLLED) {
            return event;
        }

        float scaleX = surface.getFramebufferWidth() / (float) surface.getWidth();
        float scaleY = surface.getFramebufferHeight() / (float) surface.getHeight();

        return event.createAt(event.getX() * scaleX, event.getY() * scaleY);
    }

    /**
     * Takes the global display keys of a window or scripted key before the active client state: Alt+Enter, F5 in the glue, the status toggles
     * and the game popup's accelerators.
     *
     * @param event the event
     * @return {@code true} if the event is a display key that ran, {@code false} otherwise
     */
    private boolean handleDisplayKey(@NotNull InputEvent event) {
        if (!event.isKeyEvent()) {
            return false;
        }

        Key key = event.getKey();
        InputEvent.Type type = event.getType();
        int modifiers = event.getModifiers();
        int held = modifiers & (KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask());

        if (type == InputEvent.Type.KEY_PRESSED && (key == Key.ENTER || key == Key.KEYPAD_ENTER) && held == KeyModifier.ALT.getMask()) {
            this.toggleWindowMode();

            return true;
        }

        ScrClientScene scene = this.findScene();

        if (scene != null && scene.isShowingMenus() && type == InputEvent.Type.KEY_PRESSED && key == Key.F5 && held == 0) {
            this.toggleGraphics();

            return true;
        }

        // The status toggles work on every screen, ahead of the screen's own keys: in a session with the game's active accelerator table (the popup
        // table has no Ctrl+Alt+T), else with the play table.
        GameAccelerators.Mode mode = this.session == null ? GameAccelerators.Mode.PLAY : this.acceleratorHandler.getMode();
        int toggle = type == InputEvent.Type.KEY_RELEASED
                     ? GameAccelerators.NONE
                     : StatusOverlay.findToggle(mode, key, modifiers, type == InputEvent.Type.KEY_REPEATED);

        if (toggle == GameAccelerators.SHOW_FPS) {
            this.toggleShowFrameRate();

            return true;
        }

        if (toggle == GameAccelerators.SHOW_TURN_RATE) {
            this.toggleShowTurnRate();

            return true;
        }

        // The menus' popup over a game is a game popup: the popup table's accelerators run before it sees the key (its edit operations go to the
        // popup's focused edit).
        return this.isGluePopupOverGame() && type != InputEvent.Type.KEY_RELEASED &&
               this.acceleratorHandler.handle(key, modifiers, type == InputEvent.Type.KEY_REPEATED);
    }

    /**
     * Records the pointer position the window has when the client opens, unless a fixed pointer owns it; later positions come with the
     * pointer moves of the client-wide input ({@link #recordInput}).
     */
    private void placeOpeningPointer() {
        if (this.pointerFixed || this.options.isHidden()) {
            return;
        }

        HostWindow window = this.requireHostWindow();
        float x = (float) (window.getPointerX() * this.framebufferWidth / Math.max(1, this.windowWidthResult[0]));
        float y = (float) (window.getPointerY() * this.framebufferHeight / Math.max(1, this.windowHeightResult[0]));

        this.recordPointer(x, y);
    }

    /**
     * Records a pointer position of the window or of the local view, in framebuffer pixels.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    private void recordPointer(float x, float y) {
        this.pointerKnown      = true;
        this.pointerHorizontal = x;
        this.pointerVertical   = y;
    }

    /**
     * Records a pointer move of the local view and routes it at the client's pointer ({@link #routeAtPointer}), in framebuffer pixels.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    private void dispatchPointer(float x, float y) {
        this.recordPointer(x, y);
        this.routeAtPointer(InputEvent.createPointerMoved(x, y));
    }

    /**
     * Records the held-button bits of a window button.
     *
     * @param event the button event
     */
    private void recordButton(@NotNull InputEvent event) {
        PointerButton button = event.getButton();

        if (button == null) {
            return;
        }

        int mask = switch (button) {
            case LEFT -> LEFT_MOUSE_BUTTON_MASK;
            case RIGHT -> RIGHT_MOUSE_BUTTON_MASK;
            case MIDDLE -> MIDDLE_MOUSE_BUTTON_MASK;
            default -> 0;
        };

        if (event.getType() == InputEvent.Type.BUTTON_PRESSED) {
            this.mouseButtonsWord |= mask;
        } else {
            this.mouseButtonsWord &= ~mask;
        }
    }

    /**
     * Records the native key state of a key press or release.
     *
     * @param event the key press or release
     */
    private void recordKey(@NotNull InputEvent event) {
        int virtualKey = VirtualKeys.of(event.getKey());

        if (virtualKey >= 0 && virtualKey < LocalKeyStates.SIZE) {
            this.keyStates[virtualKey] = event.getType() == InputEvent.Type.KEY_PRESSED ? KEY_DOWN : KEY_UP;
        }
    }

    /**
     * Makes the first dropped file the next game to load, a replay or a map.
     *
     * @param files the dropped files in the platform's order
     */
    private void dropFiles(@NotNull List<@NotNull Path> files) {
        if (!files.isEmpty()) {
            this.pendingReplay = files.getFirst();
        }
    }

    private void updateDimensions() {
        HostWindow window = this.requireHostWindow();

        this.framebufferWidthResult[0]  = window.getFramebufferWidth();
        this.framebufferHeightResult[0] = window.getFramebufferHeight();
        this.windowWidthResult[0]       = window.getWidth();
        this.windowHeightResult[0]      = window.getHeight();
        this.framebufferWidth           = this.framebufferWidthResult[0];
        this.framebufferHeight          = this.framebufferHeightResult[0];

        this.updateViewSize();
    }

    /**
     * Updates the glue a client frame of a scene shows at the scene time. While no session runs and no game loads, the glue's screens show,
     * opened on first use, at the screen the last game resumes at ({@link GlueState#leaveGame}), which makes their scene current; a game or exit
     * the glue asks for is taken. Once a session exists the one glue stays open with its empty screen over the game ({@link #updateGlueOverGame}).
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame of the loading scene ({@link LoadingScene})
     */
    void updateGlue(long time, boolean loadingShown) {
        if (this.session != null) {
            this.updateGlueOverGame(time, loadingShown);

            return;
        }

        // While a game loads the glue stays open; a failed start returns to it.
        if (this.pendingReplay != null) {
            return;
        }

        this.openGlueOnFirstUse();

        if (!this.glueState.isOpen()) {
            return;
        }

        this.glueState.leaveGame();

        boolean inside = this.showGlueCursor();
        GlueGameRequest request = this.glueState.update(time, this.pointerHorizontal, this.pointerVertical, inside, this.loading.isLoading());

        if (this.glueState.isExitRequested()) {
            this.requestWindowClose();
        }

        if (request != null) {
            // A replay loads as any replay; for the other games loadReplay starts the request, and the pending path only names the session (the map,
            // or the mission index).
            this.glueRequest        = request.getKind() == GlueGameRequest.Kind.REPLAY ? null : request;
            this.pendingReplay      = getSessionPath(request);
            this.sessionGlueRequest = request;
        }
    }

    /**
     * Updates the glue over a running game: a loading frame opens it there, the glue enters the game, which makes the game scene current
     * ({@link GlueScenes#showGame}), and the glue updates while it shows its popup (the options popup of the game menu, a modal dialog) or the
     * loading panel over the game.
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame, which shows the loading panel
     */
    private void updateGlueOverGame(long time, boolean loadingShown) {
        if (loadingShown) {
            this.openGlueOverGame();
        } else {
            this.glueState.enterGame();
        }

        if (!this.glueState.isOverGame() || !loadingShown && !this.glueState.isPopupOpen()) {
            return;
        }

        boolean inside = this.pointerHorizontal >= 0 && this.pointerVertical >= 0 && this.pointerHorizontal < this.framebufferWidth &&
                         this.pointerVertical < this.framebufferHeight;

        this.glueState.update(time, this.pointerHorizontal, this.pointerVertical, inside, loadingShown);
    }

    /**
     * Draws the glue's current screen and its popups over the whole framebuffer, with the loading panel while the client's loading runs.
     */
    void drawGlue() {
        boolean sdFrame = this.getGlueQualityPrefix().equals(GlueCanvas.SD_PREFIX);
        RenderTarget target = null;

        if (sdFrame) {
            target = this.requireRenderer().beginSdFrame(this.framebufferWidth, this.framebufferHeight);
            this.glueState.setTarget(target);
        }

        this.glueState.draw(this.getGlueQualityPrefix(),
                            this.viewSurface,
                            this.getSceneTime(),
                            this.loading.isLoading(), this.getLoadingCaption(), this.loading.getProgress());

        if (target != null) {
            this.glueState.setTarget(null);
            this.composeOverlay(target);
            this.requireRenderer().presentSd();
        }
    }

    /**
     * Opens the one glue over a running game when it is not open yet (a game of the launch options starts without the menus), with its empty screen
     * over the game.
     *
     * @return {@code true} if the glue is open, {@code false} otherwise
     */
    private boolean openGlueOverGame() {
        this.openGlueOnFirstUse();

        if (!this.glueState.isOpen()) {
            return false;
        }

        this.glueState.enterGame();

        return true;
    }

    /**
     * Opens the one glue when it is neither open nor unavailable, over the game while a session runs; a failure leaves it closed and shows a
     * warning.
     */
    private void openGlueOnFirstUse() {
        if (!this.glueState.isOpen() && !this.glueState.isUnavailable()) {
            try {
                this.glueState.open(this.requireClientContext(), this.getTextLocale(),
                                    new GlueScenes(this, this.glueState, this.requireSceneClient().getScenes()),
                                    this.session != null);
            } catch (IOException | RuntimeException exception) {
                this.setAssetWarning("Menus unavailable: " + exception.getMessage());
            }
        }
    }

    /**
     * Draws the glue over the game frame while it shows something there: its popup (the options popup of the game menu, a modal dialog) or
     * the loading panel.
     *
     * @param loadingShown whether the client's loading runs (the loading panel shows)
     */
    private void drawGlueOverGame(boolean loadingShown) {
        if (this.session == null || !this.glueState.isOverGame() || !loadingShown && !this.glueState.isPopupOpen()) {
            return;
        }

        RenderTarget sdTarget = this.sdInterfaceTarget;

        if (sdTarget != null) {
            // The SD target: the glue keeps window coordinates, mapped onto the target.
            this.glueState.setTarget(sdTarget);
        }

        this.glueState.draw(this.getGlueQualityPrefix(),
                            this.viewSurface,
                            this.getSceneTime(),
                            loadingShown, this.getLoadingCaption(), this.loading.getProgress());

        if (sdTarget != null) {
            this.glueState.setTarget(null);
        }
    }

    /**
     * Draws the interface of an SD frame into the renderer's SD interface layer ({@link WorldRenderer#beginSdInterface()}): the console with its
     * popups and the cursor placement, then the glue over the game, then the status overlay.
     */
    private void drawSdInterface() {
        RenderTarget target = this.requireRenderer().beginSdInterface();

        this.sdInterfaceTarget = target;
        this.sdInterfaceWidth  = this.requireRenderer().getSdInterfaceWidth();
        this.sdInterfaceHeight = this.requireRenderer().getSdInterfaceHeight();

        try {
            this.drawConsole();
            this.drawGlueOverGame(false);
            this.composeOverlay(target);
        } finally {
            this.sdInterfaceTarget = null;
            this.sdInterfaceDrawn  = true;
        }
    }

    /**
     * @return the client resources, opened on first use
     * @throws IOException if the data directory holds no data pack, or the storage, the interface renderer or the fonts cannot be loaded
     */
    private @NotNull ClientContext requireClientContext() throws IOException {
        if (this.clientContext == null) {
            SceneClient client = this.requireSceneClient();
            GraphicsDevice device = this.requireHostWindow().getGraphicsDevice();
            ScrInstallation opened = this.installation != null
                                     ? this.installation
                                     : ScrInstallation.open(this.options.requireGameDirectory(), client.getWork().getCompute());
            ClientAudio audio = this.createClientAudio(client);

            // The run's release check; a run without one (a tool run) knows no latest release.
            ReleaseStatus found = client.getRun().getServices().findReleaseStatus();
            ReleaseStatus release = found != null ? found : ReleaseStatus.of(Sc4jVersion.CURRENT, ReleaseState.UNKNOWN, null);

            try {
                this.clientContext = ClientContext.open(this.platform, client.getWork(), device,
                                                        this.options.getInstallLayout(), opened, this.getTextLocale(),
                                                        client.getLayers(), client::getSurface,
                                                        audio,
                                                        this.beaconLink, this.textPresenter,
                                                        release);
            } catch (IOException | RuntimeException exception) {
                if (opened != this.installation) {
                    opened.close();
                }

                throw exception;
            }

            if (opened != this.installation) {
                this.openedInstallation = opened;
            }

            // The sound effects bus takes its volume's gain now, before any sound plays, and follows it until the engine client closes.
            client.bindVolume(audio.getEffectsBus(), audio.getEffectsVolume());

            this.clientContext.setWindow(this.hostWindow);
            this.clientContext.setDialogInput(new ScrDialog.InputProcedure() {
                /**
                 * Handles an input event the layer stack hands a dialog: a pointer, key or character event, a wheel movement, dropped files no
                 * control takes, or the composition of the input method while the client's own text route takes text.
                 *
                 * @param dialog the dialog the stack hands the event to
                 * @param event  the event, pointer positions in the dialog's space
                 * @return {@code true} if the procedure used the event, {@code false} to leave it to what lies under the dialog
                 */
                @Override
                public boolean handleInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
                    return Main.this.routeDialogInput(dialog, event);
                }

                /**
                 * Handles a pointer move while a dialog holds a press and the hover goes on to another layer
                 * ({@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}): the move drags the pressed control,
                 * and the dialog's hover stays as the stack set it.
                 *
                 * @param dialog the dialog that holds the press
                 * @param event  the pointer move, its position in the dialog's space
                 */
                @Override
                public void handleHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
                    Main.this.routeHeldMove(dialog, event);
                }

                /**
                 * Returns whether the client's own text route takes typed text, so that a dialog without a text input control of its own lets
                 * the input method compose text and hands the composition to the procedure.
                 *
                 * @return {@code true} if the client's text route takes typed text, {@code false} otherwise
                 */
                @Override
                public boolean isTakingText() {
                    return Main.this.isTakingText();
                }
            });

            // The localized text tables are client data, loaded once at the start (and again for another locale).
            this.loading.enqueue(new TextTablesLoadTask(this.clientContext, this.getTextLocale()));
            this.loading.enqueue(new ClientDataLoadTask(this.clientContext));
        }

        return this.clientContext;
    }

    /**
     * Creates a {@link ClientAudio} instance on the engine client's mixer with the music and sound effects volumes of the client's options
     * ({@link ClientOptions#getOptionStore()}).
     *
     * @param client the engine client
     * @return the created {@link ClientAudio} instance
     */
    private @NotNull ClientAudio createClientAudio(@NotNull SceneClient client) {
        return new ClientAudio(client.getAudio(), this.platform.getSoundDecoder(), this.options.getOptionStore().getOptions());
    }

    /**
     * Shows the game arrow (the shared {@link GameCursor}) of the menus over the window and hides the system cursor there; a capture or blank cursor
     * left by a game is released first, so the pointer shows after every return to the menus.
     *
     * @return {@code true} if the pointer is over the window, {@code false} otherwise
     */
    private boolean showGlueCursor() {
        boolean inside = (this.pointerFixed || this.isInputScripted() || this.requireHostWindow().isPointerInside()) &&
                         this.pointerHorizontal >= 0 && this.pointerVertical >= 0 && this.pointerHorizontal < this.framebufferWidth &&
                         this.pointerVertical < this.framebufferHeight;
        boolean hardware = this.clientContext != null && this.updateCursorSurface(this.clientContext.getCursor());
        PointerMode mode = inside && !this.options.isHidden() && !hardware ? PointerMode.HIDDEN : PointerMode.NORMAL;

        if (mode != this.pointerMode) {
            this.requireHostWindow().setPointerMode(mode);
            this.pointerMode = mode;
        }

        if (this.blankCursorSet) {
            this.getCursorSurface().showDefault();
            this.blankCursorSet = false;
        }

        this.systemCursorHidden = mode == PointerMode.HIDDEN;

        return inside;
    }

    /**
     * Gives the game cursor the platform pointer ({@link HostWindow#createCursorSurface}) when the cursor is not drawn into the frame: hidden
     * runs, screenshots and scripted or fixed pointers keep the drawn cursor, as does a platform that refuses custom cursors. The pointer's pictures
     * are sized for the window: the interface's {@code 480} rows fill its height in SD and HD alike.
     *
     * @param cursor the shared game cursor
     * @return {@code true} if the platform pointer shows the cursor, {@code false} otherwise
     */
    private boolean updateCursorSurface(@NotNull GameCursor cursor) {
        InterfaceSettings interfaceSettings = this.options.getInterfaceSettings();
        boolean drawn = this.options.isHidden() || this.pointerFixed || this.isInputScripted() || this.options.getScreenshotPath() != null ||
                        !interfaceSettings.isHardwareCursor() || interfaceSettings.isMouseScaling();

        boolean hardware = !drawn && this.getCursorSurface().isAvailable();

        cursor.setSurface(hardware ? this.cursorSurface : null);
        // The cursor is drawn at the 640-wide interface's scale (GameViewport.placeInterface).
        cursor.setSurfaceScale(GameViewport.placeInterface(InterfaceTransform.ORIGINAL_WIDTH, this.viewSurface).getScale());

        return hardware;
    }

    /**
     * Updates the view size and the window's interface surface from the framebuffer and the display scale: the scale of the window's monitor,
     * or {@code --content-scale} for a hidden window.
     */
    private void updateViewSize() {
        int width = Math.max(1, this.framebufferWidth);
        int height = Math.max(1, this.framebufferHeight);
        float contentScale = this.options.isHidden() ? this.options.getContentScale() : this.requireHostWindow().getContentScale();
        DisplayScale scale = DisplayScale.of(contentScale, 1);

        if (width == this.viewWidth && height == this.viewHeight && scale.equals(this.viewSurface.getScale())) {
            return;
        }

        this.viewWidth   = width;
        this.viewHeight  = height;
        this.viewSurface = UiSurface.of(width, height, scale);

        if (this.session != null) {
            ClientCamera camera = this.requireSession().getCamera();
            boolean nativeZoom = Math.abs(camera.getZoom() - camera.getNativeZoom()) < ZOOM_TOLERANCE;

            this.updateGameViewport();

            if (nativeZoom) {
                camera.setNativeZoom();
            }
        }
    }

    /**
     * Updates the running game's camera, the screen's parts, the playback and the console for the elapsed time of the pass.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void updateInput(long elapsedMilliseconds) {
        if (this.session == null) {
            return;
        }

        double elapsedSeconds = elapsedMilliseconds / (double) MILLISECONDS_PER_SECOND;
        ClientCamera camera = this.requireSession().getCamera();
        GameScreen screen = this.getGameScreen();

        // The client's animated zoom (wheel zoom, /zoom) advances on the scene time before the scroll reads the camera.
        camera.advanceZoom(elapsedSeconds);

        float startX = camera.getX();
        float startY = camera.getY();

        // The screen's parts move the camera by the native scroll and the Center View scroll once per interface tick, at the screen's pointer,
        // and cycle the display palette. Without a game screen the camera does not scroll.
        if (screen != null) {
            screen.updateParts(elapsedMilliseconds, this.interfaceTicksDue);
        }

        if (this.interfaceTicksDue > 0) {
            LOGGER.debug(() -> "CAMERA SCROLL: " + startX + "," + startY + " -> " + camera.getX() + "," + camera.getY() +
                               " ticks " + this.interfaceTicksDue +
                               " edge " + this.cameraDriver.getScrollEdgeX() + "," + this.cameraDriver.getScrollEdgeY() +
                               " pointer " + this.pointerHorizontal + "," + this.pointerVertical +
                               " inWindow " + this.isScrollPointerInWindow() +
                               " view " + this.viewWidth + "x" + this.viewHeight);
        }

        this.advancePlayback(elapsedMilliseconds);
        this.sendStagedLatency();

        // The interface loop pumps the client's timer list once per pass; in game this is the console's step, which then updates the console for
        // the state after the pass's frames. A timer that ends the game (the defeat box's close shows the score screen) leaves no console.
        if (this.isConsoleShown()) {
            this.requireConsoleView().pumpTimers();
        }

        if (this.isConsoleShown()) {
            this.updateConsole();
        }
    }

    private void advancePlayback(long elapsedMilliseconds) {
        // A session game's network game answers the other machines between the frames, also after the local leave.
        this.requireSession().updateNetworkGame();

        if (this.sessionEndsWithNotice && !this.glueState.isPopupOpen()) {
            // The fatal notice of a stopped network game or of an EUD failure closed: the session ends.
            this.sessionEndsWithNotice = false;
            this.returnToGlue(GlueResume.createAfterFatalNotice(this.sessionGlueRequest));

            return;
        }

        ScrTriggerContext triggers = this.requireSession().getView().getTriggerContext();

        if (this.requireSession().getEnd() == GameEnd.EUD_FAILURE && !this.sessionEndsWithNotice && triggers != null) {
            // A step that did not present its trigger events (a seek, a preview step) ended the game: its notice shows now.
            this.showEudFailureNotice(false, ~triggers.getEudFailureAddress());
        }

        if (this.requireSession().getEnd() == GameEnd.RESTART && this.requireSession().isLive()) {
            this.restartLiveGame();

            return;
        }

        if (this.requireSession().getEnd() == GameEnd.RESTART) {
            // A Restart Game command ended the replay: its scenario reload from the replay file fails, so the main menu shows the
            // scenario load error.
            this.returnToGlue(GlueResume.createAfterFatalNotice(this.sessionGlueRequest));
            this.glueState.showReplayLoadError();

            return;
        }

        if (this.requireSession().getEnd() == GameEnd.LEFT_NETWORK) {
            // The local player is no longer in the network session (the waiting dialog's drop left it): the game runs no further frame, and
            // the disconnected box leads to the score screen.
            this.openDisconnectedBox();
            this.playback.resetClock();

            return;
        }

        if (this.pendingLiveCommand >= 0 && this.consoleView != null &&
            this.consoleView.getLayout() != null && this.requireSession().getLastCompletedFrame() > LAUNCH_COMMAND_READY_FRAME) {
            // Runs one launch command per client frame, on the interface refreshed after the previous one. A launch-only "/wait N" holds the
            // remaining commands for N game frames.
            List<String> launchCommands = this.options.getCommands();
            long frame = this.requireSession().getLastCompletedFrame();

            if (frame >= this.pendingCommandFrame) {
                if (this.pendingLiveCommand < launchCommands.size()) {
                    String command = launchCommands.get(this.pendingLiveCommand++);
                    long waitFrames = ClientOptions.getLaunchWaitFrames(command);

                    if (waitFrames >= 0) {
                        this.pendingCommandFrame = frame + waitFrames;
                    } else {
                        LOGGER.info("COMMAND: " + command + " -> " + this.runPromptCommand(command));
                    }
                } else {
                    this.pendingLiveCommand = -1;
                }
            }
        }

        LocalKeyStates keys = this.requireSession().getPresentation().getInterfaceLink().getLocalKeyStates();

        keys.setStates(this.keyStates.clone());

        for (int virtualKey = VirtualKeys.DIGIT_0; virtualKey <= LAST_ASYNC_VIRTUAL_KEY; virtualKey++) {
            keys.setAsyncPressed(virtualKey,
                                 virtualKey <= LAST_DIGIT_VIRTUAL_KEY && this.isWindowKeyDown(Key.ofDigit(virtualKey - VirtualKeys.DIGIT_0)));
        }

        this.pollHotkeyPress();

        if (this.unitSpeech != null) {
            this.unitSpeech.tick(this.getSceneTime(), this.requireSession().getPresentation().getLocalInterfaceEffects());
        }

        if (this.transmissionTimer.expire((int) this.getSceneTime())) {
            this.requireSession().completeTransmission();
        }

        this.playback.setPacer(this.requireSession().getPacer());

        long seekTarget = this.playback.getSeekTarget();

        if (seekTarget >= 0) {
            // The replay player runs the seek's frames within its seek budget per update; a seek back runs forward from the restored snapshot.
            if (this.playback.takeSeekStart()) {
                try {
                    this.startSeek(seekTarget);
                } catch (IOException | RuntimeException exception) {
                    this.errorMessage = "Seek restart failed: " + exception.getMessage();
                    this.requireSession().cancelSeek();
                    this.playback.finishSeek();

                    return;
                }
            }

            this.requireSession().updateSeek();

            if (!this.requireSession().isSeeking()) {
                this.playback.finishSeek();
            }

            return;
        }

        if (!this.requireSession().isLive()) {
            this.requireSession().setReplayPaused(!this.playing);
        }

        boolean replayPopupOpen = !this.requireSession().isLive() && (this.isGamePopupOpen() || this.isGluePopupOverGame());

        if (!this.playing && !this.requireSession().isLive() && !replayPopupOpen) {
            this.runPausedReplayLoops(elapsedMilliseconds);

            return;
        }

        if (!this.playing || this.isSinglePlayerPaused() || replayPopupOpen) {
            this.playback.resetClock();

            return;
        }

        this.receiveChat();

        boolean live = this.requireSession().isLive();
        boolean unlimited = this.playback.isUnlimited();
        long deadline = System.nanoTime() + PLAYBACK_BUDGET_NANOSECONDS;

        if (live && this.requireSession().isSessionGame()) {
            this.runSessionFrames(elapsedMilliseconds, unlimited, deadline);
        } else if (!this.playback.hasPacer()) {
            this.stopGameWithoutPacer();
        } else if (unlimited) {
            this.runUnpacedFrames(false, deadline);
        } else if (live) {
            this.runLiveFrames(elapsedMilliseconds, deadline);
        } else {
            this.runPacedFrames(elapsedMilliseconds, deadline);
        }
    }

    /**
     * Runs the frames of a session game due through its network game's pacer ({@link ClientSession#runSessionFrames}), each with its
     * presentation ({@link #runPacedFrame}), silent while unpaced. A frame that waits for a player's turn keeps its time, so the game catches up
     * once the turn arrived.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param unpaced             whether the frames run without host-clock pacing (the unlimited playback speed)
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runSessionFrames(long elapsedMilliseconds, boolean unpaced, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.requireSession().runSessionFrames(elapsedMilliseconds, unpaced, () -> this.runPacedFrame(!unpaced, deadline));
    }

    /**
     * Ends the playback of a game without a replay player, whose start or restart failed: its step runs no frame, stops the playback and
     * shows why ({@link #runDueFrame}).
     *
     * @throws IllegalStateException if the game can still step: a running game always has the pacer of its replay player
     */
    private void stopGameWithoutPacer() {
        if (this.requireSession().canStep()) {
            throw Exceptions.newIllegalStateException("The running game has no pacer.");
        }

        this.runDueFrame(true);
    }

    /**
     * Runs the frames of replay playback due at the playback speed through the pacer of the replay player ({@link ReplayPlayback#runDueFrames}),
     * each with its presentation ({@link #runPacedFrame}), until the pacer has run the due frames, a frame cannot run or the playback budget is
     * spent (after at least one frame).
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runPacedFrames(long elapsedMilliseconds, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runDueFrames(elapsedMilliseconds, this.requireSession().getFrameDuration(), () -> this.runPacedFrame(true, deadline));

        if (this.pacedResult == FRAME_WAITING) {
            this.playback.resetClock();
        }
    }

    /**
     * Runs the frames of a live game due by its native frame schedule through the pacer of the game's replay player
     * ({@link ReplayPlayback#runLiveFrames}), each with its presentation ({@link #runPacedFrame}); a session game runs the same schedule through its
     * network game ({@link #runSessionFrames}). A frame that waits for a player's turn keeps the time of itself and of the later due frames, so the
     * game catches up once the turn arrived; a spent playback budget keeps the time of the frames it did not run.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runLiveFrames(long elapsedMilliseconds, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runLiveFrames(elapsedMilliseconds, this.requireSession().getLivePacing(), () -> this.runPacedFrame(true, deadline));
    }

    /**
     * Runs frames without host-clock pacing (the unlimited playback speed) through the pacer of the game's replay player
     * ({@link ReplayPlayback#runUnpacedFrames}), each with its presentation ({@link #runPacedFrame}), until a frame cannot run or the playback
     * budget is spent (after at least one frame).
     *
     * @param audible  whether the frames' sound events are played
     * @param deadline the host time in nanoseconds when the playback budget is spent
     */
    private void runUnpacedFrames(boolean audible, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runUnpacedFrames(() -> this.runPacedFrame(audible, deadline));

        if (this.pacedResult == FRAME_WAITING) {
            this.playback.resetClock();
        }
    }

    /**
     * Runs one frame of a paced pass ({@link #runDueFrame}) unless the playback budget is spent after the pass's first frame.
     *
     * @param audible  whether the frame's sound events are played
     * @param deadline the host time in nanoseconds when the playback budget is spent
     * @return {@code true} if the frame ran and the pass goes on, {@code false} if the pass stops
     */
    private boolean runPacedFrame(boolean audible, long deadline) {
        if (this.pacedFrames > 0 && System.nanoTime() >= deadline) {
            return false;
        }

        this.pacedFrames++;
        this.pacedResult = this.runDueFrame(audible);

        return this.pacedResult == FRAME_RAN;
    }

    /**
     * Runs one due frame of the session ({@link ClientSession#stepFrame}), whose step presents the loop it ran through this presentation sink,
     * then presents a live game's saved game commands; a staged saved-game load stops the running pass. A frame that ends or stops the playback
     * shows why (the replay's victory box, the stop message of a live game).
     *
     * @param audible whether the frame's sound events are played
     * @return what the frame did: {@link #FRAME_RAN}, {@link #FRAME_WAITING} or {@link #FRAME_STOPPED}
     */
    private int runDueFrame(boolean audible) {
        // A network game goes on under the victory or defeat box: the turns keep flowing until the player leaves (the session's close sends the
        // Storm leave).
        if (this.requireSession().isLive() && this.requireSession().getLiveOutcome() != 0 && !this.requireSession().isNetworkGame()) {
            this.playing = false;

            return FRAME_STOPPED;
        }

        this.supplyLocalView();

        boolean stepped = this.requireSession().stepFrame(audible);

        if (this.requireSession().isLive() && this.updateSavedGameCommands()) {
            return FRAME_STOPPED;
        }

        if (!stepped && this.requireSession().isWaitingForTurns()) {
            // A network game waits for a player's turn: no frame ran; retry on the next update.
            return FRAME_WAITING;
        }

        if (!stepped) {
            this.playing = false;
            this.playback.resetClock();

            if (!this.requireSession().isLive() && this.requireSession().isFinished()) {
                this.openReplayFinishedBox();
            }

            if (this.requireSession().isLive() && this.requireSession().getLiveOutcome() == 0 && !this.requireSession().isEnded()) {
                // The simulation stopped (for example an unimplemented trigger): the game shows why.
                String boundary = this.requireSession().getFailureBoundary();

                this.liveStopMessage = "Game stopped: " + (boundary != null ? boundary : this.requireSession().getStatus());
                LOGGER.info("LIVE STOPPED: " + this.liveStopMessage);
                // The game ends here: its replay holds every command executed up to the stop, as at a normal end.
                this.replayWriter.saveAtEnd(this.session);

                if (this.requireSession().isNetworkGame()) {
                    this.requireSession().leaveNetwork();
                    this.sessionEndsWithNotice = true;

                    if (this.clientContext != null && this.openGlueOverGame()) {
                        this.glueState.showFatal(this.liveStopMessage, null, this.clientContext.getGameFonts());
                    }
                }
            }

            return FRAME_STOPPED;
        }

        // A recorded Pause command paused the replay's playback (ReplayCommandExecutor.PlaybackControl).
        if (!this.playing) {
            this.playback.resetClock();

            return FRAME_STOPPED;
        }

        return FRAME_RAN;
    }

    /**
     * Runs the game loops of a paused replay that are due at the playback speed, without frames, through the update of the replay player
     * ({@link ClientSession#updatePausedReplay}) paced by its pacer ({@link ReplayPlayback#runPausedLoops}): their turn steps run the viewer's
     * controls, which may continue the playback. Before each loop the gate gives the player the viewer's pause, as the start of each update does,
     * so a loop that continued the playback ends the update; the gate also stops it once the playback budget is spent. Unpaced playback runs one
     * loop per update; a replay without a replay player, whose start failed, runs none.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void runPausedReplayLoops(long elapsedMilliseconds) {
        if (!this.requireSession().hasFrameTiming() || !this.playback.hasPacer()) {
            this.playback.resetClock();

            return;
        }

        ClientSession current = this.requireSession();
        long deadline = System.nanoTime() + PLAYBACK_BUDGET_NANOSECONDS;
        BooleanSupplier tickGate = () -> {
            current.setReplayPaused(!this.playing);

            return System.nanoTime() < deadline;
        };

        this.playback.runPausedLoops(elapsedMilliseconds, current.getFrameDuration(), elapsed -> current.updatePausedReplay(elapsed, tickGate));
    }

    /**
     * Opens the victory box of a finished replay ({@link OutcomeBox#openReplayFinished}) once: its Exit Replay ends the replay with code {@code 7}
     * and the score screen follows, as Exit Replay of the game menu does.
     */
    private void openReplayFinishedBox() {
        if (this.endPhase != END_NONE || this.outcomeDone || this.consoleView == null || this.consoleView.getGluText() == null) {
            return;
        }

        GluText glue = this.consoleView.getGluText();

        try {
            this.outcomeBox = OutcomeBox.openReplayFinished(this.requireSession().getResources(), glue::get);
        } catch (IOException exception) {
            this.setAssetWarning("Outcome box: " + exception.getMessage());

            return;
        }

        this.outcomeVictory = true;
        this.endPhase       = END_BOX;
        this.stopTriggerSounds();

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }
    }

    /**
     * Loads a replay, a map of the launch options or the game the glue asked for into a new session and renderer, which replace the running ones. A
     * failed load closes what it created and shows the load error; it fails only a run with a frame limit.
     *
     * @param replayPath the replay or map to load, or the path that names the glue's game
     * @throws IOException           if the load fails in a run with a frame limit
     * @throws IllegalStateException if the client is not open yet
     */
    private void loadReplay(@NotNull Path replayPath) throws IOException {
        SimulationWatchdog watchdog = this.requireSimulationWatchdog();
        ClientSession loadedSession = null;
        WorldRenderer loadedRenderer = null;

        this.playing      = false;
        this.errorMessage = null;
        this.assetWarning = null;
        this.placementLayer.clearUnavailableUnitTypes();

        GlueGameRequest request = this.glueRequest;

        this.glueRequest = null;

        try {
            ClientOptions.Melee melee = this.options.getMelee();

            if (request != null) {
                loadedSession = this.startGlueGame(request);
            } else if (melee != null && melee.getCampaign() != null && replayPath.equals(melee.getMap())) {
                loadedSession = ClientSession.startCampaign(this.requireClientContext().getWork(),
                                                            this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                            melee.getCampaign(), melee.getName(), melee.getSpeed(),
                                                            this.options.getLocale());
            } else if (melee != null && replayPath.equals(melee.getMap())) {
                MeleeGameSetup setup = melee.isUsingMapSettings()
                                       ? MeleeGameSetup.loadUseMapSettings(melee.getMap(),
                                                                           melee.getName(), melee.getRace(), melee.getSlot(),
                                                                           melee.getSpeed(),
                                                                           this.options.isMapCompatibility())
                                       : MeleeGameSetup.load(melee.getMap(),
                                                             melee.getName(), melee.getRace(),
                                                             melee.getComputers(),
                                                             melee.getSlot(),
                                                             melee.getSpeed(),
                                                             this.options.isMapCompatibility());

                loadedSession = ClientSession.startMelee(this.requireClientContext().getWork(),
                                                         this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                         melee.getMap(), setup,
                                                         this.options.getLocale());
            } else {
                loadedSession = ClientSession.load(this.requireClientContext().getWork(),
                                                   this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                   replayPath,
                                                   this.options.getLocale());
            }

            loadedSession.setAudioSet(this.options.getAudioSet());
            loadedSession.setOriginalUnitVoices(this.options.getSoundSettings().isOriginalUnitVoices());

            if (loadedSession.isLive() && loadedSession.getSaveDirectory() == null) {
                String player = request != null ? request.getPlayerName() : melee != null ? melee.getName() : "";

                if (!player.isEmpty()) {
                    GlueFolders folders = GlueFolders.of(this.options.getInstallLayout());
                    ClientPlayer clientPlayer = this.requireClientContext().getPlayer();
                    Path saveDirectory = loadedSession.isNetworkGame() ? folders.getNetworkSaveDirectory() : folders.getSaveDirectory(clientPlayer);

                    loadedSession.setSaveDirectory(saveDirectory);
                }
            }

            this.gameViewport.setSurface(this.viewSurface);
            loadedSession.getCamera().setViewport(this.gameViewport);

            // A replay starts on the start screen of the native scale's screen size.
            float startZoom = loadedSession.getCamera().getNativeZoom();

            loadedSession.setScreenSize(this.gameViewport.getViewTileWidth(startZoom), this.gameViewport.getViewTileHeight(startZoom));
            loadedSession.setInteractiveReplay(!this.options.isHidden());
            loadedSession.setReplaySpeedSetting(this.options.getGameSpeed());

            if (!this.options.isInspectMap()) {
                // The game writes its message lines from the first frame: the client's text tables (reloaded when the session locale differs) and the
                // display layout are installed before the start.
                ClientContext client = this.requireClientContext();

                loadedSession.setTextTables(client.getTextTables(loadedSession.getLocale()));
                loadedSession.setMusicRotation(client.getMusicRotation());
                // A game that replaces a running one (a restart) keeps cheat flags of that game, else of the last game that ended.
                loadedSession.setPreviousCheatFlags(this.session != null ? this.session.getView().getCheatFlags() : client.getCheatFlags());
                loadedSession.setPlayerColorMode(client.getPlayerColorMode());
                loadedSession.setAudio(client.getAudio());

                HostTickClock tickClock = this.platform.getExtras().findTickClock();

                loadedSession.setHostTickClock(tickClock != null ? tickClock : new MonotonicHostTickClock());
                loadedSession.setInterfaceClock(this::getSceneTime);
                loadedSession.setSoundDecoder(this.platform.getSoundDecoder());
                loadedSession.setMessageLayout(MessageAreaUtils.createTextLayout(client.getGameFonts().getFont(InterfaceFonts.NORMAL),
                                                                                 () -> ConsoleLayout.INTERFACE_WIDTH - MESSAGE_TEXT_WIDTH_RESERVE));

                loadedSession.startReplay();

                if (loadedSession.isSavedGame()) {
                    this.showSavedScreen(loadedSession);
                }
            }

            for (int previewStep = 0; previewStep < this.options.getPreviewSteps(); previewStep++) {
                if (!loadedSession.stepFrame()) {
                    break;
                }
            }

            if (this.options.getPreviewSteps() > 0) {
                LOGGER.debug("REPLAY STATE: completed frame " + loadedSession.getLastCompletedFrame() +
                             ", state frame " + loadedSession.getView().getCurrentFrame() +
                             ", turn marker count " + loadedSession.getView().getCommandDispatchMarkerCount() +
                             ", status " + loadedSession.getStatus());
                LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(loadedSession.getView().getRandomState()) +
                             ", enabled " + loadedSession.getView().getRandomEnabled() +
                             ", calls " + loadedSession.getView().getRandomCallCount() +
                             "; original runtime state not collected.");
            }

            if (this.options.getFocusUnit() >= loadedSession.getPlacements().size()) {
                throw Exceptions.newIOException("Focus unit index {0} exceeds the loaded unit count {1}",
                                                this.options.getFocusUnit(), loadedSession.getPlacements().size());
            }

            GameMap map = loadedSession.getView().getMap();
            IntUnaryOperator tileIds = loadedSession.getView().createTileReader();
            int[] tiles = new int[map.getWidth() * map.getHeight()];

            for (int tileIndex = 0; tileIndex < tiles.length; tileIndex++) {
                tiles[tileIndex] = tileIds.applyAsInt(tileIndex);
            }

            loadedRenderer = new WorldRenderer(this.requireHostWindow().getGraphicsDevice());
            loadedRenderer.loadMap(this.requireClientContext().getResources(),
                                   loadedSession.getGameData().getGameDefinition().getContentDefinition(),
                                   map.getTileset(), map.getWidth(), map.getHeight(), tiles);

            int loadedFrameCount = 0;

            this.gameViewport.setSurface(this.viewSurface);
            loadedSession.getCamera().setViewport(this.gameViewport);

            if (this.options.getFocusUnit() >= 0) {
                ChkUnit focusUnit = loadedSession.getPlacements().get(this.options.getFocusUnit());
                ClientCamera camera = loadedSession.getCamera();

                camera.zoomAt(1 / camera.getZoom(), this.viewWidth / CENTER_FLOAT_DIVISOR, this.viewHeight / CENTER_FLOAT_DIVISOR);
                camera.centerOn(focusUnit.getX(), focusUnit.getY());

                ChkUnit inspectedUnit = loadedSession.selectPlacementForInspection(this.options.getFocusUnit());

                loadedFrameCount = loadedRenderer.getUnitFrameCount(inspectedUnit.getUnitId());

                if (this.options.getUnitFrame() >= loadedFrameCount) {
                    throw Exceptions.newIOException("GRP frame {0} exceeds the selected unit frame count {1}",
                                                    this.options.getUnitFrame(), loadedFrameCount);
                }

                LOGGER.debug("FOCUS UNIT: index " + this.options.getFocusUnit() + ", type " + inspectedUnit.getUnitId() +
                             ", owner " + inspectedUnit.getOwner() + ", position " + inspectedUnit.getX() + "," + inspectedUnit.getY() +
                             ", manual GRP frame " + this.options.getUnitFrame() + "/" + loadedFrameCount +
                             ", mirrored " + this.options.isMirrorUnit());
            }

            ClientSession previousSession = this.session;
            WorldRenderer previousRenderer = this.renderer;

            if (previousSession != null) {
                // A previous live game that ended without writing its replay writes it now, before its session closes.
                this.replayWriter.saveAtEnd(this.session);

                this.stopTriggerSounds();
            }

            // The loaded session and renderer are installed before the previous ones close.
            this.session  = loadedSession;
            this.renderer = loadedRenderer;

            loadedSession.setPresentationSink(this);
            loadedSession.setResyncListener(this::redrawMessages);

            this.replayWriter.startSession();
            loadedSession.setSimulationWatchdog(watchdog);

            // The HD image set stays resident (ClientContext); only the scene of the previous map closes. A failing close is logged and the later
            // ones still run.
            IgnoreException.execute(
                    this.worldSkin::closeHdScene,
                    this.worldSkin::closeClassicScene,
                    () -> closeResource(previousRenderer),
                    () -> {
                        if (previousSession != null) {
                            this.closeFinishedSession(previousSession);
                        }
                    }
            );

            this.startGameMusic(loadedSession);
            this.resetGameInterfaceState();

            if (loadedSession.isLive()) {
                // Live play: the console shows the local player's view and sends commands; the game runs at once.
                this.consolePlayer         = loadedSession.getLocalPlayer();
                this.consoleReplayControls = false;
                this.playing               = true;
            } else {
                this.consolePlayer         = Math.max(0, this.options.getConsolePlayer());
                this.consoleReplayControls = this.options.getConsolePlayer() < 0 || this.options.isConsoleReplayControls();
            }

            this.openConsole(loadedSession, map.getTileset());

            UnitInspection inspection = this.gameClientState.getInspection();

            inspection.load(this.options.getUnitFrame(), loadedFrameCount, this.options.isMirrorUnit(), this.options.getImageAnimation());

            ImageScriptPreview preview = this.options.getImageAnimation() >= 0 && inspection.startPreview(this.session)
                                         ? inspection.getPreview()
                                         : null;

            if (preview != null) {
                this.playing = false;

                for (int invocationIndex = 0; invocationIndex < this.options.getImageSteps() &&
                                              preview.getStopReason() == null && !preview.isEnded(); invocationIndex++) {
                    preview.step();
                }

                LOGGER.debug("IMAGE PREVIEW: script " + preview.getScriptId() +
                             ", animation " + preview.getImage().getAnimationType() +
                             ", frame " + preview.getImage().getDrawnFrameIndex() +
                             ", wait " + preview.getImage().getWait() +
                             ", images " + preview.getSprite().getImages().size() +
                             ", calls " + preview.getInvocationCount() +
                             ", status " + (preview.getStopReason() != null ? preview.getStopReason() : preview.isEnded() ? "ended" : "ready") +
                             ", world frame " + this.requireSession().getView().getCurrentFrame());
            }

            if (this.options.getFocusUnit() < 0) {
                this.fitMap();
            }

            if (this.requireSession().isLive()) {
                this.centerOnStartLocation();
                this.pendingLiveCommand = 0;
            }

            ClientCamera loadedCamera = this.requireSession().getCamera();

            if (!Float.isNaN(this.options.getZoom())) {
                loadedCamera.zoomAt(this.options.getZoom() / loadedCamera.getZoom(),
                                    this.viewWidth / CENTER_FLOAT_DIVISOR, this.viewHeight / CENTER_FLOAT_DIVISOR);
            } else if (!this.requireSession().isLive() && this.options.getFocusUnit() < 0) {
                loadedCamera.setNativeZoom();

                int[] start = this.requireSession().placeStartScreen(this.gameViewport.getViewTileWidth(loadedCamera.getZoom()),
                                                                     this.gameViewport.getViewTileHeight(loadedCamera.getZoom()));

                if (start != null) {
                    this.setCameraTopLeft(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
                }
            }

            if (!Float.isNaN(this.options.getCameraX())) {
                loadedCamera.centerOn(this.options.getCameraX(), this.options.getCameraY());
            }

            LOGGER.info((this.requireSession().isLive() ? "MAP LOADED: " : "REPLAY LOADED: ") + replayPath + " | " + map.getWidth() + "x" +
                        map.getHeight() + " tiles | " + this.requireSession().getPlacements().size() + " map placements");
            LOGGER.debug("INITIALIZATION INPUTS: " + this.requireSession().getInitializationRequests().size() +
                         " THG2/UNIT records; " + this.requireSession().getStatus());
        } catch (IOException | RuntimeException exception) {
            if (loadedRenderer != null && loadedRenderer != this.renderer) {
                loadedRenderer.close();
            }

            if (loadedSession != null && loadedSession != this.session) {
                loadedSession.close();
            }

            this.errorMessage = "Load failed: " + exception.getMessage();
            LOGGER.error(this.errorMessage);

            this.glueState.showReplayLoadError();

            if (this.options.getFrameLimit() > 0) {
                throw Exceptions.newIOException(exception, this.errorMessage);
            }
        }
    }

    /**
     * Starts a campaign mission or custom game the glue asked for.
     *
     * @param request the game the glue asked for
     * @return the started session
     * @throws IOException if the request has no map or file, the data directory holds no data pack, the client resources cannot be opened or the game cannot be loaded
     */
    private @NotNull ClientSession startGlueGame(@NotNull GlueGameRequest request) throws IOException {
        Path map = request.getPath();

        this.sessionClassicLimits = false;

        switch (request.getKind()) {
            case MELEE, USE_MAP_SETTINGS -> {
                if (map == null) {
                    throw Exceptions.newIOException("The custom game has no map.");
                }

                String race = getRaceName(request.getRace());
                StringBuilder computers = new StringBuilder();

                for (int computer : request.getComputerRaces()) {
                    computers.append(computers.isEmpty() ? "" : ",").append(getRaceName(computer));
                }

                MeleeGameSetup setup = request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS
                                       ? MeleeGameSetup.loadUseMapSettings(map,
                                                                           request.getPlayerName(), race, 0,
                                                                           this.options.getGameSpeed(),
                                                                           this.options.isMapCompatibility())
                                       : MeleeGameSetup.load(map,
                                                             request.getPlayerName(), race,
                                                             computers.toString(),
                                                             0,
                                                             this.options.getGameSpeed(),
                                                             this.options.isMapCompatibility());

                GameTemplate template = request.getTemplate();

                if (request.getKind() == GlueGameRequest.Kind.MELEE && template != null) {
                    setup.setTemplate(template);
                } else if (request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS) {
                    setup.setHumanSlotComputers(request.getComputerRaces());
                }

                setup.setClassicLimits(!this.options.isExtendedUnitLimits());
                this.sessionClassicLimits = setup.isClassicLimits();

                return ClientSession.startMelee(this.requireClientContext().getWork(),
                                                this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                map, setup,
                                                this.options.getLocale());
            }
            case NETWORK -> {
                Path gameDirectory = this.options.requireGameDirectory();
                ClientContext context = this.requireClientContext();

                return startNetworkGame(context, request, gameDirectory, this.options.getLocale(), this.build);
            }
            case SAVED_GAME -> {
                if (map == null) {
                    throw Exceptions.newIOException("The saved game has no file.");
                }

                return ClientSession.startSavedGame(this.requireClientContext().getWork(),
                                                    this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                    map,
                                                    this.options.getLocale());
            }
            default -> {
                return ClientSession.startCampaign(this.requireClientContext().getWork(),
                                                   this.options.requireGameDirectory(), this.requireClientContext().getInstallation(),
                                                   Integer.toString(request.getCampaignMission()),
                                                   request.getPlayerName(),
                                                   this.options.getGameSpeed(),
                                                   this.options.getLocale());
            }
        }
    }

    /**
     * Opens the file dialog that chooses the next replay ({@code /replay open}).
     *
     * @return {@code true} if the dialog was shown, {@code false} otherwise
     */
    boolean chooseReplay() {
        if (this.options.isHidden()) {
            return false;
        }

        FileDialog dialog = new FileDialog((Frame) null, "Open StarCraft replay", FileDialog.LOAD);

        try {
            dialog.setFile("*.rep");

            Path replays = this.options.getInstallLayout().getReplayDirectory();

            if (Files.isDirectory(replays)) {
                dialog.setDirectory(replays.toString());
            }

            dialog.setVisible(true);

            if (dialog.getFile() != null) {
                this.pendingReplay = Path.of(dialog.getDirectory(), dialog.getFile());
            }
        } finally {
            dialog.dispose();
        }

        return true;
    }

    /**
     * Restarts the session from its first frame, paused ({@code /replay restart}).
     *
     * @return {@code true} if the session restarted, {@code false} otherwise
     */
    boolean resetSession() {
        this.playing = false;

        if (this.session == null) {
            return false;
        }

        try {
            this.restartAtStartScreen();
            this.gameClientState.getInspection().clear();
            this.errorMessage = null;

            return true;
        } catch (IOException | RuntimeException exception) {
            this.errorMessage = "Reset failed: " + exception.getMessage();

            return false;
        }
    }

    /**
     * Restarts the session ({@link ClientSession#reset}) with the displayed game screen size ({@link ClientSession#setScreenSize}): a restarted
     * replay starts on the start screen of that size, which the camera then shows at its current scale.
     *
     * @throws IOException if the embedded map cannot be loaded
     */
    private void restartAtStartScreen() throws IOException {
        ClientCamera camera = this.requireSession().getCamera();
        int screenWidth = this.gameViewport.getViewTileWidth(camera.getZoom());
        int screenHeight = this.gameViewport.getViewTileHeight(camera.getZoom());

        this.requireSession().setScreenSize(screenWidth, screenHeight);
        this.requireSession().reset();

        if (!this.requireSession().isPlaybackRequested()) {
            return;
        }

        this.showStartScreen(screenWidth, screenHeight);
    }

    /**
     * Starts the seek of the replay to a frame ({@link ClientSession#requestSeek}). A seek back restores the game from a snapshot, or restarts a
     * replay whose game cannot snapshot and runs forward from its start, and goes on unpaused, with the loaded palette; the camera stays where it
     * is. A seek back after a game loop that failed in the simulation's tick runner restores a snapshot before the failed loop, which ends the
     * failure ({@link ClientSession#canSeekBackPastFailure()}). A seek back after any other failure that stopped the playback (a failed restore or
     * start) restarts the session on the start screen first ({@link #restartAtStartScreen}), and the seek runs forward from the replay's start.
     *
     * @param seekTarget the frame to reach
     * @throws IOException if the restarted replay does not start
     */
    private void startSeek(long seekTarget) throws IOException {
        ClientSession current = this.requireSession();
        boolean back = seekTarget < current.getLastCompletedFrame();

        if (back && current.hasPlaybackFailure() && !current.canSeekBackPastFailure()) {
            this.restartAtStartScreen();
        }

        current.requestSeek(seekTarget);

        // A seek back that did not fail goes on unpaused.
        if (back && !current.hasPlaybackFailure() && this.renderer != null) {
            this.renderer.setPaletteGrayscale(false);
        }
    }

    /**
     * Shows the game start's screen of the started game ({@link ClientSession#placeStartScreen}) with the camera at its current scale.
     *
     * @param screenWidth  the displayed game screen width in map pixels
     * @param screenHeight the displayed game screen height in map pixels
     */
    private void showStartScreen(int screenWidth, int screenHeight) {
        int[] start = this.requireSession().placeStartScreen(screenWidth, screenHeight);

        if (start != null) {
            this.setCameraTopLeft(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
        }
    }

    /**
     * Starts the live camera at the native scale on the game start's screen of the local player
     * ({@link ClientSession#placeStartScreen}), which keeps the whole-tile snap.
     */
    private void centerOnStartLocation() {
        ClientCamera camera = this.requireSession().getCamera();

        camera.setNativeZoom();

        int[] start = this.requireSession().placeStartScreen(this.gameViewport.getViewTileWidth(camera.getZoom()),
                                                             this.gameViewport.getViewTileHeight(camera.getZoom()));

        if (start == null) {
            return;
        }

        this.setCameraTopLeft(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
        LOGGER.info("LIVE START: player " + this.requireSession().getLocalPlayer() + ", start screen " + start[START_SCREEN_X_INDEX] + "," +
                    start[START_SCREEN_Y_INDEX] + ", camera " + Math.round(camera.screenToWorldX(this.gameViewport.getGameLeft())) + "," +
                    Math.round(camera.getY()) + " viewport " + camera.getViewportWidth() + "x" + camera.getViewportHeight());
    }

    void fitMap() {
        if (this.session != null) {
            ClientCamera camera = this.requireSession().getCamera();
            GameMap map = this.requireSession().getView().getMap();
            float scale = Math.min(this.viewWidth / (map.getWidth() * (float) TerrainTileset.TILE_SIZE),
                                   this.viewHeight / (map.getHeight() * (float) TerrainTileset.TILE_SIZE));

            camera.zoomAt(scale / camera.getZoom(), this.viewWidth / CENTER_FLOAT_DIVISOR, this.viewHeight / CENTER_FLOAT_DIVISOR);
            camera.centerOn(map.getWidth() * HALF_TILE_SIZE, map.getHeight() * HALF_TILE_SIZE);
        }
    }

    /**
     * Draws the game frame into the window's target: the world of the running game with its console, the glue over the game while it shows
     * something there, and the developer texts; a loading frame shows the loading message in place of the world.
     *
     * @param loadingMessage the loading message of a loading frame, or {@code null} for the game frame
     */
    void drawFrame(@Nullable String loadingMessage) {
        if (this.session != null && loadingMessage == null) {
            this.session.bindDisplayColors();
        }
        try {
            this.drawGameFrame(loadingMessage);
        } finally {
            DisplayColors.clear();
        }
    }

    private void drawGameFrame(@Nullable String loadingMessage) {
        if (!this.hasFramebuffer()) {
            return;
        }

        this.updateViewSize();

        ClientCamera camera = this.session == null ? null : this.requireSession().getCamera();
        // The frame and the world draw on the view transform of the client camera: its screen area, position and zoom after the viewport update.
        ViewTransform viewport = camera == null ? null : camera.getCamera().getTransform();
        HdRenderAssets.Quality quality = this.worldSkin.getQuality();

        this.requireRenderer().setRenderScaleLimit(quality == null ? 1 : quality.getScale());
        // SD graphics draw the interface into their target before the present (drawSdInterface).
        this.renderer.setSdInterfaceDeferred(true);
        this.updateGameViewport();
        this.renderer.beginFrame(this.framebufferWidth, this.framebufferHeight,
                                 this.gameViewport.getWindowWidth(), this.gameViewport.getWindowHeight(),
                                 viewport == null ? 0 : viewport.getCameraX(), viewport == null ? 0 : viewport.getCameraY(),
                                 viewport == null ? 1 : viewport.getZoom());

        ClientProfile profile = this.requireClientProfile();

        if (camera != null && loadingMessage == null) {
            ChkUnit selectedUnit = this.requireSession().getSelectedPlacement();
            SceneRenderer scene = this.getSceneRenderer();

            profile.getWorld().begin();

            try {
                try {
                    this.worldPass.draw(scene, this.renderer, camera.getCamera().getTransform());
                } catch (IOException exception) {
                    this.setAssetWarning("World: " + exception.getMessage());
                }

                this.renderer.finishWorld();
            } finally {
                profile.getWorld().end();
            }

            profile.getOverlay().begin();

            if (this.renderer.isSdPresentPending()) {
                this.drawSdInterface();
                this.renderer.presentSd();
            }

            this.drawPillarbox();

            if (this.requireSession().isPlaybackRequested() && this.requireSession().getView().getUnitSystem().getUnitPool() == null) {
                this.renderer.fillRectangle(INITIALIZATION_PANEL_INSET, INITIALIZATION_PANEL_INSET,
                                            Math.max(1, this.viewWidth - INITIALIZATION_PANEL_HORIZONTAL_INSETS), INITIALIZATION_PANEL_HEIGHT,
                                            INITIALIZATION_PANEL_COLOR);
                this.developerTexts.queue("REPLAY INITIALIZATION FAILED",
                                          INITIALIZATION_TEXT_LEFT, INITIALIZATION_TITLE_TOP,
                                          INITIALIZATION_TITLE_SCALE, WARNING_COLOR);

                String statusText = this.requireSession().getStatus();
                int availableTextWidth = this.viewWidth - INITIALIZATION_TEXT_HORIZONTAL_INSETS;
                int lineLength = Math.max(1, availableTextWidth / INITIALIZATION_CHARACTER_WIDTH);
                int characterLimit = lineLength * INITIALIZATION_STATUS_LINE_LIMIT;
                StringBuilder visibleStatusText = new StringBuilder(Math.min(statusText.length(), characterLimit));

                for (int characterIndex = 0; characterIndex < statusText.length() && visibleStatusText.length() < characterLimit; characterIndex++) {
                    char character = statusText.charAt(characterIndex);

                    if (character == '\n' || character == '\r' || character == '\t') {
                        visibleStatusText.append(' ');
                    } else if (character >= PRINTABLE_CHARACTER_MINIMUM && character != DELETE_CHARACTER) {
                        // The renderer draws non-ASCII characters from the installed multilingual font.
                        visibleStatusText.append(character);
                    }
                }

                String remainingStatusText = visibleStatusText.toString();

                for (int lineIndex = 0; !remainingStatusText.isEmpty() && lineIndex < INITIALIZATION_STATUS_LINE_LIMIT; lineIndex++) {
                    int splitPosition = Math.min(lineLength, remainingStatusText.length());

                    if (splitPosition < remainingStatusText.length()) {
                        int separatorPosition = remainingStatusText.lastIndexOf(' ', splitPosition);

                        if (separatorPosition > lineLength / CENTER_DIVISOR) {
                            splitPosition = separatorPosition;
                        }
                    }

                    this.developerTexts.queue(remainingStatusText.substring(0, splitPosition),
                                              INITIALIZATION_TEXT_LEFT, INITIALIZATION_BODY_TOP + lineIndex * INITIALIZATION_BODY_LINE_HEIGHT,
                                              INITIALIZATION_BODY_SCALE, TEXT_COLOR);
                    remainingStatusText = remainingStatusText.substring(splitPosition).stripLeading();
                }
            }

            if (selectedUnit != null) {
                float horizontal = camera.worldToScreenX(selectedUnit.getX());
                float vertical = camera.worldToScreenY(selectedUnit.getY());
                float radius = Math.max(INSPECTION_MINIMUM_RADIUS, INSPECTION_WORLD_RADIUS * camera.getZoom());

                this.renderer.fillRectangle(horizontal - radius, vertical - radius,
                                            radius * DIAMETER_PER_RADIUS, INSPECTION_OUTLINE_THICKNESS,
                                            ACCENT_COLOR);
                this.renderer.fillRectangle(horizontal - radius, vertical + radius - INSPECTION_OUTLINE_THICKNESS,
                                            radius * DIAMETER_PER_RADIUS, INSPECTION_OUTLINE_THICKNESS,
                                            ACCENT_COLOR);
                this.renderer.fillRectangle(horizontal - radius, vertical - radius,
                                            INSPECTION_OUTLINE_THICKNESS, radius * DIAMETER_PER_RADIUS,
                                            ACCENT_COLOR);
                this.renderer.fillRectangle(horizontal + radius - INSPECTION_OUTLINE_THICKNESS, vertical - radius,
                                            INSPECTION_OUTLINE_THICKNESS, radius * DIAMETER_PER_RADIUS,
                                            ACCENT_COLOR);
            }
        } else {
            profile.getOverlay().begin();

            // Without a replay the view is empty; the debug box says how to open one.
            if (loadingMessage == null) {
                this.developerTexts.queue("Drop a .rep file here, or press Enter and type /replay open.",
                                          NO_REPLAY_TEXT_LEFT, NO_REPLAY_TEXT_TOP,
                                          NO_REPLAY_TEXT_SCALE, TEXT_COLOR);
            } else if (this.loadingProgress >= 0) {
                float barWidth = Math.min(LOADING_BAR_MAXIMUM_WIDTH, this.viewWidth - LOADING_BAR_HORIZONTAL_INSETS);
                float left = (this.viewWidth - barWidth) / CENTER_DIVISOR;
                float top = this.viewHeight / CENTER_FLOAT_DIVISOR;

                this.developerTexts.queue(loadingMessage, left, top - LOADING_CAPTION_GAP, LOADING_CAPTION_SCALE, TEXT_COLOR);
                this.renderer.fillRectangle(left, top, barWidth, LOADING_BAR_HEIGHT, LOADING_BAR_COLOR);
                this.renderer.fillRectangle(left, top, barWidth * Math.min(1, this.loadingProgress), LOADING_BAR_HEIGHT, ACCENT_COLOR);
            }
        }

        profile.getOverlay().end();
        profile.getHud().begin();

        this.updateWarnings();

        if (this.debugView || this.session == null || !this.requireSession().isPlaybackRequested()) {
            this.drawDebugHud(loadingMessage);
        }

        this.renderer.endFrame();
        this.developerTexts.draw(this.getInterfaceRenderer(), this.framebufferWidth, this.framebufferHeight);

        profile.getHud().end();
        profile.getConsole().begin();

        if (!this.sdInterfaceDrawn) {
            this.drawConsole();
        }

        this.drawDebugPanel();

        // A loading frame shows the loading panel (the task may have finished within this frame: it then shows 100%).
        if (!this.sdInterfaceDrawn) {
            this.drawGlueOverGame(loadingMessage != null);
        }

        this.sdInterfaceDrawn = false;

        profile.getConsole().end();
    }

    /**
     * Applies fullscreen display gamma while focused and restores the saved monitor ramp otherwise, through the platform's gamma control
     * ({@link GammaControl#apply}); a platform without one changes no gamma. The ramp is built again only when the gamma option changes.
     */
    private void applyGamma() {
        GammaControl control = this.platform.getExtras().findGammaControl(this.requireHostWindow());

        if (control == null) {
            return;
        }

        int gamma = this.options.getGraphicsSettings().getGamma();
        short[] ramp = this.gammaRamp;

        if (ramp == null || gamma != this.appliedGamma) {
            ramp = new short[GammaControl.RAMP_SIZE * GammaControl.RAMP_CHANNEL_COUNT];

            for (int index = 0; index < GammaControl.RAMP_SIZE; index++) {
                short value = (short) GraphicsSettings.getGammaRampValue(gamma, index);

                ramp[index]                                                          = value;
                ramp[GammaControl.RAMP_SIZE + index]                                 = value;
                ramp[GammaControl.RAMP_SIZE * GAMMA_RAMP_BLUE_CHANNEL_INDEX + index] = value;
            }

            this.gammaRamp    = ramp;
            this.appliedGamma = gamma;
        }

        control.apply(ramp);
    }

    /**
     * Applies the display pacing of the graphics options ({@link GraphicsSettings}) through the engine client's display, at window creation
     * and on every pass after. The options' VSync is the display's saved vertical sync (adaptive falls back to on where the display cannot
     * tear). The frame limits of the menus and of a game are the display's saved limits of the frame contexts, which the scene's frame context
     * chooses between ({@link ClientScene#getFrameContext}); their defaults are the mod's native limits (the manifest's engine defaults). A
     * change of the frame rate limit of the options ({@code FPSLimit}) writes it into both, and turning it off returns both to their defaults.
     * Only presentation is paced: the simulation advances from host time. The {@code --vsync} and {@code --max-fps} options apply to the run
     * only, as the display's overrides; {@code --max-fps 0} paces at the default limit of the shown frame context, as the options' limit turned
     * off does. While VSync paces the frames, an override lifts the frame limit. A hidden client and a throttled live game turn VSync off by an
     * override until they end, and the throttle keeps the frame limit itself ({@link #presentThrottle}) by an override of no limit; the options
     * keep their values.
     */
    private void applyDisplayPacing() {
        ClientDisplay display = this.requireSceneClient().getDisplay();
        GraphicsSettings graphics = this.options.getGraphicsSettings();
        VsyncMode vsync = graphics.getVsyncMode();
        int limit = graphics.getEffectiveFrameRateLimit();
        GraphicsSettings.Vsync runVsync = this.options.getVsyncOverride();
        VsyncMode runVsyncMode = runVsync == null ? null : runVsync.getMode();
        VsyncMode pacingVsync = runVsyncMode == null ? vsync : runVsyncMode;
        VsyncMode vsyncOverride = this.options.isHidden() || this.presentThrottle.isActive() ? VsyncMode.OFF : runVsyncMode;
        Integer frameLimitOverride = pacingVsync != VsyncMode.OFF || this.presentThrottle.isActive()
                                     ? Integer.valueOf(NO_FRAME_LIMIT)
                                     : this.options.findFrameLimitOverride(this.findDefaultFrameLimit(display.getFrameContext()));

        if (display.getVsync() != vsync) {
            display.setVsync(vsync);
        }

        if (limit != this.appliedFrameRateLimit) {
            this.applyFrameRateLimit(display, FrameContext.MENU, limit);
            this.applyFrameRateLimit(display, FrameContext.GAME, limit);

            this.appliedFrameRateLimit = limit;
        }

        if (!Objects.equals(display.getVsyncOverride(), vsyncOverride)) {
            display.setVsyncOverride(vsyncOverride);
        }

        if (!Objects.equals(display.getFrameLimitOverride(), frameLimitOverride)) {
            display.setFrameLimitOverride(frameLimitOverride);
        }
    }

    /**
     * Writes the frame rate limit of the graphics options into the display's saved frame limit of a frame context, or returns the limit to its
     * default when the options set none.
     *
     * @param display the engine client's display
     * @param context the frame context
     * @param limit   the frame rate limit of the options, {@code 0} for none
     */
    private void applyFrameRateLimit(@NotNull ClientDisplay display, @NotNull FrameContext context, int limit) {
        int frameLimit = limit > 0 ? limit : this.findDefaultFrameLimit(context);

        if (display.getFrameLimit(context) != frameLimit) {
            display.setFrameLimit(context, frameLimit);
        }
    }

    /**
     * Finds the default frame limit of a frame context: the mod's native limit (the manifest's engine default).
     *
     * @param context the frame context
     * @return the default frame limit, {@code 0} for none
     */
    private int findDefaultFrameLimit(@NotNull FrameContext context) {
        SettingValues settings = this.requireSceneClient().getRun().getContext().getSettings();
        SettingDefinition<Integer> definition = settings.getSchema().findDefinition(context.getFrameLimitKey());
        Integer defaultLimit = definition == null ? null : definition.getDefaultValue();

        return defaultLimit == null ? NO_FRAME_LIMIT : defaultLimit;
    }

    /**
     * @return the SC:R sections of the frame profile
     * @throws IllegalStateException if the client is not open yet
     */
    private @NotNull ClientProfile requireClientProfile() {
        ClientProfile current = this.clientProfile;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client is not open.");
        }

        return current;
    }

    /**
     * @return the engine client the client runs on
     * @throws IllegalStateException if the client is not open yet
     */
    private @NotNull SceneClient requireSceneClient() {
        SceneClient current = this.sceneClient;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client is not open.");
        }

        return current;
    }

    /**
     * Returns the scene time of the current frame ({@link SceneClient#getTime}), which the client's interface clocks read: the interface ticks,
     * the timers, the animations and the message deadlines.
     *
     * @return the scene time in milliseconds
     * @throws IllegalStateException if the client is not open yet
     */
    long getSceneTime() {
        return this.requireSceneClient().getTime();
    }

    /**
     * @return the watchdog of the sessions' frames
     * @throws IllegalStateException if the client is not open yet
     */
    private @NotNull SimulationWatchdog requireSimulationWatchdog() {
        SimulationWatchdog current = this.simulationWatchdog;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The simulation watchdog does not exist before the client opens.");
        }

        return current;
    }

    /**
     * @return the host's client window
     * @throws IllegalStateException if the window does not exist yet
     */
    private @NotNull HostWindow requireHostWindow() {
        HostWindow current = this.hostWindow;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client window does not exist.");
        }

        return current;
    }

    /**
     * @return the world renderer
     * @throws IllegalStateException if the world renderer does not exist yet
     */
    private @NotNull WorldRenderer requireRenderer() {
        WorldRenderer current = this.renderer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The world renderer does not exist.");
        }

        return current;
    }

    /**
     * @return the client's interface renderer
     * @throws IllegalStateException if the client resources are not open
     */
    private @NotNull InterfaceRenderer requireInterfaceRenderer() {
        InterfaceRenderer current = this.getInterfaceRenderer();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client resources are not open.");
        }

        return current;
    }

    /**
     * @return the running session
     * @throws IllegalStateException if no session runs
     */
    @NotNull ClientSession requireSession() {
        ClientSession current = this.session;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No session runs.");
        }

        return current;
    }

    /**
     * @return the console view of the running game
     * @throws IllegalStateException if no game console exists
     */
    @NotNull ConsoleView requireConsoleView() {
        ConsoleView current = this.consoleView;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game console exists.");
        }

        return current;
    }

    /**
     * @return the console model of the running game
     * @throws IllegalStateException if no game console exists
     */
    @NotNull ConsoleModel requireConsoleModel() {
        ConsoleModel current = this.consoleModel;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game console exists.");
        }

        return current;
    }

    /**
     * @return the world interface of the running game
     * @throws IllegalStateException if no world interface exists
     */
    @NotNull WorldInterface requireWorldInterface() {
        WorldInterface current = this.worldInterface;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No world interface exists.");
        }

        return current;
    }

    /**
     * @return the system clipboard of the client window; without the window it holds nothing
     */
    @NotNull TextClipboard getClipboard() {
        return this.clipboard;
    }

    /**
     * @return {@code true} if the client window exists and has the input focus, {@code false} otherwise
     */
    boolean isWindowFocused() {
        HostWindow current = this.hostWindow;

        return current != null && current.isFocused();
    }

    /**
     * Tests whether a key is down: held in the client window or by the engine client's input script ({@link SceneClient#isKeyDown}).
     *
     * @param key the key
     * @return {@code true} if the client window or the input script holds the key down, {@code false} otherwise
     */
    boolean isWindowKeyDown(@NotNull Key key) {
        SceneClient current = this.sceneClient;

        return current != null && current.isKeyDown(key);
    }

    /**
     * @return {@code true} if an input script of the engine client feeds the input ({@link SceneClient#isInputScripted}), {@code false} otherwise
     */
    private boolean isInputScripted() {
        SceneClient current = this.sceneClient;

        return current != null && current.isInputScripted();
    }

    /**
     * Moves the window's pointer to a framebuffer point; nothing moves without the window or while it does not have the input focus.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void moveWindowPointer(float x, float y) {
        HostWindow current = this.hostWindow;

        if (current != null) {
            current.setPointerPosition(x * this.windowWidthResult[0] / Math.max(1f, this.framebufferWidth),
                                       y * this.windowHeightResult[0] / Math.max(1f, this.framebufferHeight));
        }
    }

    /**
     * Sets the window's pointer clip when it changes, as the native cursor clip ({@code ClipCursor}): the captured pointer stays in the game
     * screen (the view rectangle of the shown mode and aspect) and, during a minimap drag, in the minimap.
     *
     * @param clip the clip in framebuffer pixels, or {@code null} for none
     */
    private void updatePointerClip(@Nullable PointerClip clip) {
        HostWindow current = this.hostWindow;

        if (current == null || Objects.equals(clip, this.pointerClip)) {
            return;
        }

        current.setPointerClip(clip);
        this.pointerClip = clip;
    }

    /**
     * Asks the client window to close, as its close button does; nothing happens without the window.
     */
    private void requestWindowClose() {
        HostWindow current = this.hostWindow;

        if (current != null) {
            current.requestClose();
        }
    }

    /**
     * Opens the HD scene of the selected quality for the session's map, loading the quality's image set first when it is not loaded, and queues
     * the preload of its terrain ({@link HdTerrainLoadTask}), which reads the tiles of the game's terrain ({@link ScrGameView#createTileReader}).
     *
     * @throws IOException if the HD images or the tileset's HD assets are unavailable
     */
    private void openHdScene() throws IOException {
        ScrGameView view = this.requireSession().getView();
        IntUnaryOperator tileIds = view.createTileReader();
        HdImageSet images = this.ensureImageSet();

        if (images == null) {
            throw Exceptions.newIOException("HD images are unavailable.");
        }

        // Images missing from the preload (a failed read) stream in; screenshot runs wait for every image.
        HdSceneRenderer scene = this.worldSkin.openHdScene(this.requireRenderer(),
                                                           this.requireClientContext().getHdTilesetAssets(view.getMap().getTileset()), images,
                                                           tileIds, this.options.isHdLighting(), this.options.getScreenshotPath() == null);

        this.loading.enqueue(new HdTerrainLoadTask(this.worldSkin, scene));
    }

    /**
     * Prepares the shared loading mechanism for a pass: makes sure the image set of the selected graphics is loaded (at startup and after a
     * graphics change) and creates the HD scene of a new game (its map terrain loads with it). While a task runs, the loading scene shows the
     * loading frame ({@link LoadingScene}) instead of the glue or the game, whose input and simulation wait.
     *
     * @return {@code true} if a loading task runs, {@code false} otherwise or while the window's framebuffer has no size
     */
    boolean prepareLoading() {
        if (!this.hasFramebuffer()) {
            return false;
        }

        this.ensureImageSet();

        if (!this.loading.isLoading() && this.session != null && this.worldSkin.isHdScenePending()) {
            try {
                this.openHdScene();
            } catch (IOException | RuntimeException exception) {
                this.setAssetWarning("HD renderer unavailable: " + exception.getMessage());
                this.worldSkin.setQuality(null);
            }
        }

        return this.loading.isLoading();
    }

    /**
     * Advances the running loading task within the loading budget of a pass. The step runs after the scene time of its pass was taken, so the
     * next pass restarts the pass clock at its own scene time.
     */
    void advanceLoading() {
        this.loading.advance(LOADING_BUDGET_NANOSECONDS);

        this.passClockStale = true;
    }

    /**
     * Renders a loading frame of a scene into the window's target with the screenshots due on it (the first loading frame after
     * {@code /graphics <quality> <file>} and an input script's next shot), completed with the status overlay and the cursor
     * ({@link #completeFrame}).
     *
     * @param covered the scene the loading covers, whose loading frame shows ({@link ScrClientScene#drawLoadingFrame})
     */
    void renderLoadingFrame(@NotNull ScrClientScene covered) {
        covered.drawLoadingFrame();

        if (this.pendingLoadingShot != null) {
            // The first loading frame after /graphics <quality> <file>.
            try {
                this.captureScreenshot(this.pendingLoadingShot);
            } catch (IOException exception) {
                this.setAssetWarning("Screenshot: " + exception.getMessage());
            }

            this.pendingLoadingShot = null;
        }

        if (this.pendingShot != null) {
            // An input script's shot is the next client frame, a loading frame included.
            try {
                this.captureScreenshot(this.pendingShot);
            } catch (IOException exception) {
                this.setAssetWarning("Screenshot: " + exception.getMessage());
            }

            this.pendingShot = null;
        }

        this.completeFrame();
    }

    /**
     * Draws the loading frame of the game scene: the glue's loading panel over the game frame while a game runs, else the loading bar.
     */
    void drawLoadingScreen() {
        if (this.session != null && this.glueState.isOverGame()) {
            // The one loading panel of the glue (LoadingPanel) over the game frame.
            this.drawFrame(this.loading.getTitle() == null ? "Loading" : this.loading.getTitle());

            return;
        }

        this.loadingProgress = this.loading.getProgress();

        String title = this.loading.getTitle();

        this.drawFrame((title == null ? "Loading" : title) + " " + Math.round(this.loadingProgress * PERCENT_SCALE) + "%");
        this.loadingProgress = -1;
    }

    /**
     * Closes the current HD scene and starts loading the selected image quality before drawing it.
     *
     * @param quality the HD quality, or {@code null} for the SD graphics
     */
    private void selectGraphicsQuality(HdRenderAssets.@Nullable Quality quality) {
        this.worldSkin.setQuality(quality);

        LOGGER.debug("RENDERER: " + (quality == null ? "SD" : quality.name()));
        this.ensureImageSet();
    }

    /**
     * Returns the image set of the selected quality, creating it and starting its load when the quality or the lighting path changed; the SD
     * graphics release it.
     *
     * @return the image set, or {@code null} for the SD graphics or when the HD anims are unavailable
     */
    private @Nullable HdImageSet ensureImageSet() {
        HdRenderAssets.Quality quality = this.worldSkin.getQuality();
        ClientContext client = this.clientContext;

        if (quality == null) {
            if (client != null && client.getHdImages() != null) {
                this.loading.cancel();
                this.closeImageSet();
            }

            return null;
        }

        HdImageSet images = client == null ? null : client.getHdImages();

        if (images != null && images.getQuality() == quality && images.isLighting() == this.options.isHdLighting()) {
            return images;
        }

        this.loading.cancel();
        this.closeImageSet();

        try {
            // The client's one storage and one image set (ClientContext), both kept for the whole run.
            ClientContext context = this.requireClientContext();

            images = new HdImageSet(context.getWork(), HdAnimations.load(context.getResources(), quality, this.options.getHdSkin()),
                                    this.options.isHdLighting(), this.requireHostWindow().getGraphicsDevice(), this.uploadContext);
            context.setHdImages(images);
        } catch (IOException | RuntimeException exception) {
            this.setAssetWarning("HD renderer unavailable: " + exception.getMessage());
            this.worldSkin.setQuality(null);

            return null;
        }

        // Queued behind the client data that opening the client context queued; only the loads above were cancelled.
        this.loading.enqueue(new HdImageSetLoadTask(images));

        return images;
    }

    private void closeImageSet() {
        this.worldSkin.closeHdScene();

        if (this.clientContext != null) {
            this.clientContext.setHdImages(null);
        }
    }

    /**
     * Toggles SD and HD graphics, persisted as the options popup's HD graphics are.
     */
    void toggleGraphics() {
        this.glueState.toggleGraphics();
    }

    /**
     * Creates the console view for a loaded session; its textures follow the map tileset palette.
     *
     * @param loadedSession the loaded session
     * @param tileset       the map tileset whose palette the textures follow
     */
    private void openConsole(@NotNull ClientSession loadedSession, int tileset) {
        this.closeConsole();

        try {
            ClientContext client = this.requireClientContext();
            // The client data (text tables, sound table, portrait and panel tables) loaded at the client start: a game start reads only its
            // map and tileset.
            TextTables text = client.getTextTables(this.getTextLocale());

            this.consoleView = new ConsoleView(client.getResources(),
                                               client.getInterfaceRenderer(),
                                               client.getGameFonts(),
                                               client.getCursor(),
                                               text.getStatText(),
                                               client.getTimers(),
                                               this::getSceneTime,
                                               client.getSheetFrameRecords(),
                                               client::getTilesetAssets,
                                               client.getPlayerColorMode());
            this.consoleView.setGluText(text.getGluText());
            this.consoleView.setTextLocale(this.getTextLocale());
            this.consoleView.setHotkeyProfile(HotkeyProfile.selectForGame(this.options.getHotkeyProfile(), loadedSession.getGameFlags()),
                                              this.options.getHotkeys());
            this.consoleView.setSkin(this.options.getHdSkin());
            this.consoleView.setControlText(text.getControl());
            this.consoleView.setNetworkText(text.getNetwork());

            // The sound names of sfx.json, for the sounds played by name in games and replays alike.
            this.soundTable = client.getSoundTable();

            try {
                this.consoleView.setObserverProduction(client.getObserverProduction());
            } catch (IOException | RuntimeException exception) {
                this.setAssetWarning("Production panel unavailable: " + exception.getMessage());
            }

            try {
                this.consoleView.setPortraitPlayer(
                        new PortraitPlayer(client.getWork(), loadedSession.getResources(), client.getPortraitTables(),
                                           VideoClipDecoder.of(this.platform.getVideoDecoder()))
                );
            } catch (IOException | RuntimeException | LinkageError exception) {
                this.setAssetWarning("Portraits unavailable: " + exception.getMessage());
            }

            this.consoleView.setHdVariant(this.options.getInterfaceSettings().isConsoleSplit()
                                          ? HdConsoleLayout.Variant.WIDE
                                          : HdConsoleLayout.Variant.CENTERED);
            this.consoleView.loadTileset(tileset);
        } catch (IOException | RuntimeException exception) {
            this.closeConsole();
            this.setAssetWarning("Console: " + exception.getMessage());
        }
    }

    private void closeConsole() {
        this.updatePointerClip(null);

        if (this.systemCursorHidden || this.pointerMode != PointerMode.NORMAL) {
            this.requireHostWindow().setPointerMode(PointerMode.NORMAL);

            if (this.cursorSurface != null) {
                this.cursorSurface.hide();
            }

            this.pointerMode        = PointerMode.NORMAL;
            this.blankCursorSet     = false;
            this.systemCursorHidden = false;
        }

        this.gameClientState.closeDialogs();
        this.closeGameScreen();

        if (this.consoleView != null) {
            this.consoleView.close();
        }

        if (this.pluginPainter != null) {
            this.pluginPainter.close();
        }

        this.pluginPainter = null;

        this.consoleView    = null;
        this.consoleModel   = null;
        this.worldInterface = null;
        this.cursorResolver = null;
    }

    /**
     * Returns the game screen of the shown game session, which the game scene the window shows holds ({@link GameScene#getScreen}).
     *
     * @return the game screen, or {@code null} while none is built for it
     */
    @Nullable GameScreen getGameScreen() {
        GameScene scene = this.findGameScene();

        return scene != null ? scene.getScreen() : null;
    }

    /**
     * Creates the game screen of the shown game for the game scene ({@link GameScene}): the session's camera with the native scroll
     * ({@link ScrCameraDriver}), the native selection ({@link ScrScreenSelection}), the world interface's issuer, the colour cycle of the
     * display palette as the only world layer ({@link #createColorCycleLayer}; the client's world pass draws the world), the console panels as
     * HUD parts at the console's dialogs while the console shows ({@link #createHud}), the engine notices, the client's input route, the native
     * scroll's pointer ({@link #createScrollPointer}), the world interface's cursor resolver and the client's cursor presenter
     * ({@link ScrCursorPresenter}).
     *
     * @param shown       the shown session
     * @param gameSession the engine game session of the shown session
     * @param world       the world interface of the shown game state
     * @param console     the shown console, whose panels the HUD's parts show, or {@code null} while the console does not show
     * @return the created {@link GameScreen} instance
     * @throws IOException if the text tables cannot be read
     */
    @NotNull GameScreen createGameScreen(@NotNull ClientSession shown, @NotNull GameSession gameSession, @NotNull WorldInterface world,
                                         @Nullable ConsoleView console) throws IOException {
        ClientContext client = this.requireClientContext();
        SceneClient scene = this.requireSceneClient();
        ScrGameView view = shown.getView();
        ClientCamera camera = shown.getCamera();
        InterfaceSelection selection = this.requireConsoleModel().getSelection();
        ScrContentNames names = new ScrContentNames(view, client.getTextTables(this.getTextLocale()).getStatText());
        ScrCursorResolver resolver = this.cursorResolver;
        GameScreen created = new GameScreen.Builder(gameSession, view, scene.getCanvas(), scene.getLayers(),
                                                    client.getGameFonts().getFont(InterfaceFonts.NORMAL), camera.getCamera().getProjection(), names,
                                                    GameLocaleUtils.toLocale(shown.getLocale()))
                .setCamera(camera.getCamera())
                .setCameraDriver(context -> this.cameraDriver)
                .setSelection(context -> new ScrScreenSelection(world, selection, camera, this.gameClientState::cancelSelectionBox))
                .setIssuer(context -> world.getIssuer())
                .setWorldView(context -> new WorldView(List.of(this.createColorCycleLayer(shown))))
                .setHud(context -> this.createHud(context, shown, console, view))
                .setInput(this.gameClientState::createInputRoute)
                .setPointer(this.scrollPointer)
                .build();

        if (resolver != null) {
            created.setCursorResolver(resolver);
        }

        created.setCursor(this.cursorPresenter);

        return created;
    }

    /**
     * Creates the HUD of the game screen: the console plate, the resource display, the minimap, the selection display, the command display, the
     * replay controls of a replay and the message display over the areas where the console draws them, placed at the console's dialogs by
     * {@link ScrHudLayout}, and over them the replay side bar and the cover of a game popup ({@link ScrHudLayer}). The queue region that hosts
     * the replay controls draws no box: the console draws the replay pane. While the console does not show, the HUD holds only the cover of a
     * game popup.
     *
     * @param context the context of the screen being built
     * @param session the shown session
     * @param console the console that draws the panels, or {@code null} while the console does not show
     * @param view    the game view of the shown game
     * @return the created {@link HudLayer} instance
     */
    private @NotNull HudLayer createHud(GameScreen.@NotNull PartContext context, @NotNull ClientSession session,
                                        @Nullable ConsoleView console, @NotNull ScrGameView view) {
        Theme theme = Theme.builder().set(Widget.FONT, context.getFont()).set(HudStyles.QUEUE_PANEL, ColorBoxStyle.NONE).build();
        ScrGamePopupCover popupCover = new ScrGamePopupCover(this::isGamePopupOpen);

        if (console == null) {
            return new ScrHudLayer(theme, context.getTexts(), null, popupCover);
        }

        ScrSideBarArea sideBar = new ScrSideBarArea(console, this.gameClientState::performSideBarAction);
        HudLayer created = new ScrHudLayer(theme, context.getTexts(), sideBar, popupCover);

        created.setHudLayout(new ScrHudLayout(this.gameViewport, console, this::isConsoleShown, this::isConsoleDrawn));
        created.setConsolePlate(new ScrConsolePlate(console::isConsoleHit));
        created.setResourceDisplay(new ScrResourceDisplay());
        created.setMinimapDisplay(new ScrMinimapDisplay(console, view.getMapWidth(), view.getMapHeight()));
        created.setSelectionDisplay(new ScrSelectionDisplay());
        created.setCommandDisplay(new ScrCommandDisplay());
        created.setMessageDisplay(new ScrMessageDisplay(console));

        if (!session.isLive()) {
            created.setReplayControls(new ScrReplayControls(session::getReplayPlayer));
        }

        return created;
    }

    /**
     * Creates a {@link ScrColorCycleLayer} instance that cycles the display palette of the shown session's game: on the session's host clock,
     * under the ColorCycle option, the host window's minimized state and the game's pause, its colours shown by the world renderer.
     *
     * @param session the shown session
     * @return the created {@link ScrColorCycleLayer} instance
     */
    private @NotNull ScrColorCycleLayer createColorCycleLayer(@NotNull ClientSession session) {
        int[] colors = new int[PaletteAnimation.COLOR_COUNT];

        return new ScrColorCycleLayer(session.getHostTickClock(), new ScrColorCycleLayer.Context() {
            /**
             * @return the display palette of the shown game, or {@code null} while no palette cycles
             */
            @Override
            public @Nullable PaletteAnimation findCyclingPalette() {
                return session.findCyclingPalette();
            }

            /**
             * @return {@code true} if the ColorCycle option is on, {@code false} otherwise
             */
            @Override
            public boolean isColorCycling() {
                return Main.this.options.getInterfaceSettings().isColorCycling();
            }

            /**
             * @return {@code true} if the host window is minimized, {@code false} otherwise
             */
            @Override
            public boolean isMinimized() {
                return Main.this.requireHostWindow().isMinimized();
            }

            /**
             * @return {@code true} if a trigger phase gate pauses the game, {@code false} otherwise
             */
            @Override
            public boolean isGamePaused() {
                return session.isGamePaused();
            }

            /**
             * Shows the current colours of the cycled palette.
             */
            @Override
            public void showPaletteColors() {
                WorldRenderer shownRenderer = Main.this.renderer;

                if (shownRenderer != null && session.copyDisplayPalette(colors)) {
                    shownRenderer.setPaletteColors(colors);
                }
            }
        });
    }

    /**
     * Lays the game screen out on the window, for the camera's view insets and the HUD parts' bounds, while the window has a size.
     */
    private void layOutGameScreen() {
        GameScreen screen = this.getGameScreen();
        int width = this.gameViewport.getWindowWidth();
        int height = this.gameViewport.getWindowHeight();

        if (screen != null && width > 0 && height > 0) {
            screen.layOut(width, height);
        }
    }

    /**
     * @return {@code true} if the console is drawn: shown, and not hidden by the game's plugins, {@code false} otherwise
     */
    boolean isConsoleDrawn() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return !gameView.hasPlugins() || !gameView.isConsoleHidden();
    }

    /**
     * @return {@code true} if the console is shown and the game's plugins hide its text box, the whole console or the text box dialog ({@link ScrGameView#isDialogHidden}), {@code false} otherwise
     */
    boolean isTextBoxHidden() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return gameView.hasPlugins() && gameView.isDialogHidden(ScrConsolePlacement.Dialog.TEXT_BOX);
    }

    /**
     * @return {@code true} if the console is shown and the game's plugins make the play view the whole game screen height ({@link ScrGameView#isPlayViewFullHeight}), {@code false} otherwise
     */
    private boolean isPlayViewFullHeight() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return gameView.hasPlugins() && gameView.isPlayViewFullHeight();
    }

    /**
     * @param input a kind of the local player's camera input
     * @return {@code true} if a game runs whose plugins block the input ({@link ScrGameView#isCameraInputBlocked}), {@code false} otherwise
     */
    boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        return this.session != null && this.requireSession().getView().isCameraInputBlocked(input);
    }

    /**
     * Finds the minimap of the drawn console at a window point ({@link ConsoleView#getMinimapGeometry}): while the console is not drawn, no
     * minimap takes the pointer.
     *
     * @param screenX the window x
     * @param screenY the window y
     * @return the minimap geometry, or {@code null} while the console is not drawn or shows no minimap
     */
    int @Nullable [] findMinimapGeometry(float screenX, float screenY) {
        ConsoleView console = this.consoleView;

        return console != null && this.isConsoleDrawn() ? console.getMinimapGeometry(screenX, screenY) : null;
    }

    /**
     * Closes the game screen of the game scene the window shows ({@link GameScene#closeScreen}), which stops hearing the simulation and closes
     * its HUD parts.
     */
    private void closeGameScreen() {
        GameScene scene = this.findGameScene();

        if (scene != null) {
            scene.closeScreen();
        }
    }

    /**
     * Updates game and interface geometry from the window, graphics mode, console and replay view: the play view is the whole height in the
     * replay view and while the game's plugins make it so ({@link #isPlayViewFullHeight}).
     */
    void updateGameViewport() {
        boolean replayView = this.consoleReplayControls && this.session != null && !this.requireSession().isLive();

        this.gameViewport.setSurface(this.viewSurface);
        this.gameViewport.setInterface(this.worldSkin.getQuality() != null && !this.options.getGraphicsSettings().isOriginalAspectRatio(),
                                       this.session != null && this.isConsoleShown(), replayView || this.isPlayViewFullHeight());

        if (this.session != null) {
            ClientCamera camera = this.requireSession().getCamera();

            if (camera.getViewport() != this.gameViewport) {
                camera.setViewport(this.gameViewport);
            } else {
                camera.applyViewport();
            }
        }
    }

    /**
     * Covers the world outside the {@code 4:3} game screen.
     */
    private void drawPillarbox() {
        // The HD renderer uses the widescreen HD console pieces; the SD renderer the SD console at 4:3.
        if (this.consoleView != null) {
            HdRenderAssets.Quality quality = this.worldSkin.getQuality();

            this.consoleView.setHdScale(quality == null ? 0 : quality == HdRenderAssets.Quality.HD2 ? HD2_ASSET_SCALE : HD_ASSET_SCALE);
            this.consoleView.setOriginalAspectRatio(this.options.getGraphicsSettings().isOriginalAspectRatio());
        }

        // The camera clamps against the game screen, so the map edges can scroll to the pillarbox edges.
        this.updateGameViewport();

        float left = this.gameViewport.getGameLeft();
        float right = this.gameViewport.getGameRight();

        if (left > 0) {
            this.requireRenderer().fillRectangle(0, 0, left, this.viewHeight, PILLARBOX_COLOR);
        }

        if (right < this.viewWidth) {
            this.requireRenderer().fillRectangle(right, 0, this.viewWidth - right, this.viewHeight, PILLARBOX_COLOR);
        }
    }

    /**
     * Creates the console model and its world interaction for the current game state; replay playback reports interface commands instead of
     * executing them.
     */
    void ensureConsoleModel() {
        ScrGameView state = this.requireSession().getView();

        if (this.consoleModel != null && this.consoleModel.getView() == state) {
            return;
        }

        // The camera jumps of keys and clicks leave the camera where it is while the game's plugins block them.
        CameraControl jumpCamera = new LockableCameraControl(this.createPlayViewCamera(this.requireSession()),
                                                             () -> state.isCameraInputBlocked(ScrCameraInput.HOTKEYS));

        this.consoleModel = new ConsoleModel(state, this.requireSession().getPresentation());
        this.viewJumps    = new ViewJumps(jumpCamera,
                                          new LocalViewAlertPosition(this.requireSession().getPresentation().getInterfaceLink().getLocalView()),
                                          CAMERA_SLOT_COUNT, VIEW_SNAP);

        if (!this.requireSession().getPresentation().getInterfaceLink().getLocalView().isAlertKnown()) {
            this.viewJumps.startAlert();
        }

        // The game's plugins read and set the zoom of the shown game's camera.
        this.requireSession().getPresentation().getInterfaceLink().setCameraZoom(new ClientCameraZoom(this.requireSession().getCamera()));

        Locale textTarget = GameLocaleUtils.toLocale(this.requireSession().getLocale());
        boolean livePlay = this.requireSession().isLive();
        IntPredicate humanSenders = sender -> {
            Player player = state.getPlayerTable().getPlayer(sender);

            return player != null && player.getType() == PlayerTypes.HUMAN;
        };

        state.setTextPresenter(this.textPresenter, textTarget);

        if (livePlay) {
            this.chatHistory = new ChatHistory();
        }

        // The chat of the other human players and the whispers they and players outside the game send show as the presenter chooses, in
        // the chat history and the message area alike.
        GameChatTexts chatTexts = new GameChatTexts(this.textPresenter, textTarget, livePlay ? ScrChatSurface.GAME : ScrChatSurface.REPLAY,
                                                    humanSenders, livePlay ? this.chatHistory : null);

        this.consoleModel.getPresentation().getInterfaceLink().getMessageLines().setChatListener(chatTexts);
        this.chatTexts = chatTexts;

        if (this.consoleView != null) {
            this.consoleView.installMessageLines(this.consoleModel.getPresentation(), this.textPresenter, textTarget, chatTexts);
        }

        // The interface issues the native command types of a dispatcher of its own, which only write the payloads and never execute.
        CommandRegistry<ScrCommandType<?>> commandTypes = new ReplayCommandExecutor().getCommandTypes();

        if (livePlay) {
            // Live play: commands go into the session's turn buffer and execute on the next frame.
            ClientSession live = this.requireSession();
            CommandSink liveSink = new EncodedCommandSink((player, typeId, payload) -> {
                if (!live.submitLocalCommand(player, typeId, payload)) {
                    LOGGER.debug("UI COMMAND: 0x" + Integer.toHexString(typeId) + " is not recorded in live play");
                }
            });

            this.worldInterface = new WorldInterface(this.consoleModel, liveSink, commandTypes, true, this::getSceneTime);
            this.cursorResolver = this.createCursorResolver(this.worldInterface);

            this.worldInterface.setViewJumps(this.viewJumps);
            live.getPresentation().getInterfaceLink().setLocalSelection(this.worldInterface);
            live.setLocalInterfaceMode(this.worldInterface);
            live.getPresentation().getInterfaceLink().setNetworkRequester(live.isNetworkGame() ? this.networkRequester : null);
            this.consoleModel.setOwnLocalSelection(live.getLocalPlayer());
            this.worldInterface.setAltKey(() -> this.isWindowKeyDown(Key.LEFT_ALT) || this.isWindowKeyDown(Key.RIGHT_ALT));
            this.installUnitSpeech(live);
            this.worldInterface.getCommandInput().setFeedbackOutput((statTextId, soundName, race) ->
                                                                            this.showCommandFeedback(live, statTextId, soundName, race));

            try {
                this.gameMenu          = new GameMenu(live.getResources(),
                                                      live.isNetworkGame() ? GameMenu.Mode.MULTIPLAYER : GameMenu.Mode.SINGLE_PLAYER,
                                                      this.consoleView == null ? key -> "" : this.consoleView::getControlString);
                this.networkWaitDialog = live.isNetworkGame() ? new NetworkWaitDialog(live.getResources()) : null;
            } catch (IOException exception) {
                this.setAssetWarning("Game menu: " + exception.getMessage());
            }

            this.endPhase = END_NONE;
            this.gameTips = null;
            this.openStartupTips();

            return;
        }

        CommandSink replaySink = new EncodedCommandSink((player, typeId, payload) -> {
            StringBuilder bytes = new StringBuilder();

            for (byte value : payload) {
                bytes.append(String.format(Locale.ROOT, " %02X", Byte.toUnsignedInt(value)));
            }

            String message = String.format(Locale.ROOT, "UI command 0x%02X of player %d not executed during replay playback:%s",
                                           typeId, player, bytes);

            LOGGER.debug("UI COMMAND: " + message);
            this.setAssetWarning(message);
        });

        this.worldInterface = new WorldInterface(this.consoleModel, replaySink, commandTypes, false, this::getSceneTime);
        this.cursorResolver = this.createCursorResolver(this.worldInterface);

        this.worldInterface.setViewJumps(this.viewJumps);
        // The replay viewer's selection is the local array EUD reads see; hatching adds nothing (no commands).
        this.requireSession().getPresentation().getInterfaceLink().setLocalSelection(this.worldInterface);
        this.requireSession().setLocalInterfaceMode(this.worldInterface);
        this.worldInterface.getCommandInput().setReplayControls(new CommandInput.ReplayControls() {
            /**
             * Toggles replay playback.
             */
            @Override
            public void playOrPause() {
                if (Main.this.session != null) {
                    Main.this.requireSession().playOrPauseReplay();
                }
            }

            /**
             * Decreases replay speed.
             */
            @Override
            public void decreaseSpeed() {
                if (Main.this.session != null) {
                    Main.this.requireSession().decreaseReplaySpeed();
                }
            }

            /**
             * Increases replay speed.
             */
            @Override
            public void increaseSpeed() {
                if (Main.this.session != null) {
                    Main.this.requireSession().increaseReplaySpeed();
                }
            }
        });

        try {
            this.gameMenu = new GameMenu(this.requireSession().getResources(), GameMenu.Mode.REPLAY,
                                         this.consoleView == null ? key -> "" : this.consoleView::getControlString);
        } catch (IOException exception) {
            this.setAssetWarning("Game menu: " + exception.getMessage());
        }

        this.endPhase = END_NONE;
        this.requireSession().setReplayPlaybackControl(new ReplayCommandExecutor.PlaybackControl() {
            /**
             * @return {@code true} if the viewer's playback is paused, {@code false} otherwise
             */
            @Override
            public boolean isPlaybackPaused() {
                return !Main.this.playing;
            }

            /**
             * Sets whether the viewer's playback is paused.
             *
             * @param paused whether playback pauses
             */
            @Override
            public void setPlaybackPaused(boolean paused) {
                Main.this.playing = !paused && Main.this.session != null && Main.this.requireSession().canStep();
            }

            /**
             * Seeks the viewer's playback to a frame: a frame before the current one restores the game from a snapshot first, or restarts a
             * replay whose game cannot snapshot.
             *
             * @param targetFrame the frame to reach, the replay's frame count at most
             */
            @Override
            public void seekReplay(int targetFrame) {
                if (Main.this.session != null) {
                    Main.this.playback.requestSeek(Integer.toUnsignedLong(targetFrame));
                }
            }
        });
    }

    /**
     * Updates the console of the shown game for the state after the pass's frames: the console model of the shown game state
     * ({@link #ensureConsoleModel}) from the recorded selection, the buttons of the game screen's command display, the console's options, the
     * replay state, the observer inputs, the expired markers and the APM display. The console's draw only prepares, lays out and draws
     * ({@link #drawConsole}).
     *
     * @throws IllegalStateException if no session runs or no game console exists
     */
    void updateConsole() {
        this.ensureConsoleModel();

        // The options popup changes the Mini-Map Position and the portraits at once.
        InterfaceSettings interfaceSettings = this.options.getInterfaceSettings();
        ConsoleView console = this.requireConsoleView();

        console.setHdVariant(interfaceSettings.isConsoleSplit() ? HdConsoleLayout.Variant.WIDE : HdConsoleLayout.Variant.CENTERED);
        console.setPortraitMode(interfaceSettings.getUnitPortraits());

        try {
            CommandCard.Perspective perspective = this.consoleReplayControls ? CommandCard.Perspective.NATIVE_REPLAY : CommandCard.Perspective.PLAYER;
            GameSpeed timing = this.requireSession().getFrameTiming();

            this.requireConsoleModel().update(this.consolePlayer, perspective, !this.playing, timing.getSpeedIndex(), timing.getFactor());

            GameScreen screen = this.getGameScreen();
            CommandDisplay commands = screen != null ? screen.getHud().getCommandDisplay() : null;

            this.requireWorldInterface().getCommandButtons().update(console.getHotkeyProfile(), console::isCommandSlotShown, commands);

            // Hide tooltips while the game menu is open.
            console.setSideBarTooltipsHidden(this.isGamePopupOpen());

            if (perspective == CommandCard.Perspective.NATIVE_REPLAY) {
                this.updateObserverStatistics();
            }

            ReplayHeader header = this.requireSession().getReplay().getHeader();

            console.setReplayState(Math.max(0, this.requireSession().getLastCompletedFrame()), header.getFrames(), header.getSpeed(),
                                   timing.getSpeedIndex(), timing.getFactor(), !this.playing, this.playback.getSeekTarget());
            this.requireWorldInterface().expireMarkers(this.requireSession().getView().getCurrentFrame(), WorldInterface.MARKER_LIFETIME);

            console.setWindowed(!this.isFullScreen());
            console.setMultiplayerButtons(this.requireSession().hasMultiplayerMinimapButtons());
            console.setMultiplayerGame(this.requireSession().isLive() && this.requireSession().isNetworkGame());
            console.setShowTimer(interfaceSettings.isGameTimer());

            this.updateApmDisplay(perspective == CommandCard.Perspective.NATIVE_REPLAY);
        } catch (RuntimeException exception) {
            this.setAssetWarning("Console: " + exception);
        }
    }

    /**
     * Draws the console of the shown game over the world view from the console model of the pass's update ({@link #updateConsole}): prepares and
     * lays out the console and the game screen's HUD, draws them with the plugins' draw lists, the prompt and the game popups, and places the
     * game cursor.
     */
    private void drawConsole() {
        ConsoleView console = this.consoleView;
        ConsoleModel model = this.consoleModel;
        WorldInterface world = this.worldInterface;

        if (!this.isConsoleShown() || this.getInterfaceRenderer() == null || console == null || model == null || world == null) {
            return;
        }

        try {
            ClientCamera camera = this.requireSession().getCamera();
            ScrGameView gameView = this.requireSession().getView();
            boolean plugins = gameView.hasPlugins();
            PluginDrawPainter pluginPainter = plugins ? this.preparePluginPainter() : null;

            this.beginConsoleTarget();

            if (pluginPainter != null) {
                pluginPainter.setSpace(camera.worldToScreenX(0), camera.worldToScreenY(0), camera.getZoom(), camera.getZoom());
                gameView.paintDrawLists(ScrDrawList.Space.WORLD, pluginPainter);
            }

            if (this.debugView) {
                this.debugOverlay.draw(this.requireSession().getView(), this.getInterfaceRenderer(), new DebugOverlay.View() {
                    /**
                     * @return the screen pixels per map pixel
                     */
                    @Override
                    public float getZoom() {
                        return camera.getZoom();
                    }

                    /**
                     * Converts a horizontal map position to a screen column.
                     *
                     * @param mapX the horizontal map position
                     * @return the screen column
                     */
                    @Override
                    public float toScreenX(float mapX) {
                        return camera.worldToScreenX(mapX);
                    }

                    /**
                     * Converts a vertical map position to a screen row.
                     *
                     * @param mapY the vertical map position
                     * @return the screen row
                     */
                    @Override
                    public float toScreenY(float mapY) {
                        return camera.worldToScreenY(mapY);
                    }
                }, this.viewWidth, this.viewHeight, this.debugVisionPlayer);
            }

            if (world.isDragSelecting()) {
                float left = camera.worldToScreenX(world.getDragLeft());
                float top = camera.worldToScreenY(world.getDragTop());

                this.getInterfaceRenderer().drawRectangle(left, top,
                                                          camera.worldToScreenX(world.getDragRight()) - left,
                                                          camera.worldToScreenY(world.getDragBottom()) - top,
                                                          DRAG_OUTLINE_THICKNESS, DisplayColors.filter(0xB3CA58, DRAG_OUTLINE_COLOR));
            }

            this.drawPlacementGrid(camera);

            ScrConsolePlacement placement = plugins ? gameView.findConsolePlacement() : null;

            if (plugins) {
                this.drawScreenOverlay(gameView.findScreenOverlay(), this.screenOverlay);
            }

            if (this.isConsoleDrawn()) {
                SpriteSheet resourceIcons = plugins ? gameView.findResourceIcons() : null;
                boolean iconPalette = resourceIcons != null && this.requireSession().copyDisplayPalette(this.screenOverlayCycled);

                console.setPlacement(placement);
                console.setResourceIcons(iconPalette ? resourceIcons : null, this.screenOverlayCycled);
                console.setTargetResumer(this::beginConsoleTarget);

                // The console loads its dialogs, the screen's HUD layout places them and its parts, and the console draws.
                console.prepare(model, this.gameViewport);
                this.layOutGameScreen();
                console.draw(model, this.gameViewport, camera);

                if (placement != null) {
                    this.drawScreenOverlay(placement.getSurfaces(), this.consoleSurfaces);
                }

                if (pluginPainter != null && console.placeMinimap(this.minimapPlacement)) {
                    this.drawMinimapLists(gameView, pluginPainter);
                }
            } else {
                this.layOutGameScreen();
            }

            if (pluginPainter != null) {
                float scale = this.gameViewport.getScale();

                pluginPainter.setSpace(this.gameViewport.toScreenX(0), this.gameViewport.toScreenY(0), scale, scale);
                gameView.paintDrawLists(ScrDrawList.Space.SCREEN, pluginPainter);
            }

            this.drawPrompt();
            this.drawGamePopups();
            this.placeGameCursor();
            this.getInterfaceRenderer().end();
        } catch (IOException | RuntimeException exception) {
            this.setAssetWarning("Console: " + exception);
        }
    }

    /**
     * Prepares the painter of the plugins' draw lists for this frame, made again when the interface renderer changed, and supplies the game screen
     * of the frame to the game's local display: the interface size, the real pixels per interface unit (those of the SD interface layer while one
     * is drawn), the graphics, the font measure and the console rectangles (none while a plugin hides the console). The painter shows the texts
     * through the text presenter.
     *
     * @return the painter, or {@code null} without an interface renderer
     */
    private @Nullable PluginDrawPainter preparePluginPainter() {
        InterfaceRenderer interfaceRenderer = this.getInterfaceRenderer();

        if (interfaceRenderer == null || this.clientContext == null) {
            return null;
        }

        PluginDrawPainter painter = this.pluginPainter;

        if (painter == null || !painter.isFor(interfaceRenderer)) {
            if (painter != null) {
                painter.close();
            }

            painter            = new PluginDrawPainter(interfaceRenderer, this.clientContext.getGameFonts());
            this.pluginPainter = painter;
        }

        LocalDisplay display = this.requireSession().getPresentation().getInterfaceLink().getLocalDisplay();
        float pixels = this.sdInterfaceTarget != null ? (float) this.sdInterfaceHeight / Math.max(1, this.framebufferHeight) : 1;
        float scale = this.gameViewport.getScale() * pixels;
        HdRenderAssets.Quality quality = this.worldSkin.getQuality();

        if (scale > 0) {
            display.setScreen(this.gameViewport.getInterfaceWidth(), GameViewport.INTERFACE_HEIGHT, scale,
                              quality == null
                              ? AssetResolver.AssetSet.SD
                              : quality == HdRenderAssets.Quality.HD2 ? AssetResolver.AssetSet.HD2 : AssetResolver.AssetSet.HD);
        }

        painter.setTextPresenter(this.textPresenter, GameLocaleUtils.toLocale(this.requireSession().getLocale()));
        display.setTextMeasure(painter);
        display.setConsoleRectangles(this.consoleView != null && !this.requireSession().getView().isConsoleHidden() ? this.consoleView : null);

        return painter;
    }

    /**
     * Draws the ground commands of the plugins' draw lists ({@link ScrDrawList.Space#GROUND}) into the world view's target with the interface
     * renderer, limited to the view, at the camera of the world renderer.
     *
     * @param target   the render target of the world view
     * @param width    the target width in pixels
     * @param height   the target height in pixels
     * @param renderer the world renderer of the pass
     */
    private void drawGroundLists(@NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer) {
        InterfaceRenderer interfaceRenderer = this.getInterfaceRenderer();
        PluginDrawPainter painter = this.preparePluginPainter();

        if (interfaceRenderer == null || painter == null) {
            return;
        }

        float scale = renderer.getScale();

        interfaceRenderer.begin(target, width, height, 0, 0, renderer.getViewWidth(), renderer.getViewHeight());
        painter.setSpace(-renderer.getCameraX() * scale, -renderer.getCameraY() * scale, scale, scale);

        try {
            this.requireSession().getView().paintDrawLists(ScrDrawList.Space.GROUND, painter);
        } finally {
            interfaceRenderer.end();
        }
    }

    /**
     * Draws the minimap commands of the plugins' draw lists on the minimap placed in {@link #minimapPlacement}, limited to the minimap bitmap,
     * then lifts that limit, back to the game screen clip of the console drawing ({@link #beginConsoleTarget}).
     *
     * @param gameView the game view
     * @param painter  the painter
     */
    private void drawMinimapLists(@NotNull ScrGameView gameView, @NotNull PluginDrawPainter painter) {
        InterfaceRenderer interfaceRenderer = this.getInterfaceRenderer();

        if (interfaceRenderer == null) {
            return;
        }

        float left = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_LEFT_INDEX];
        float top = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_TOP_INDEX];
        float scale = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_SCALE_INDEX];
        int clipLeft = (int) Math.floor(left);
        int clipTop = (int) Math.floor(top);
        int clipRight = (int) Math.ceil(left + gameView.getMap().getWidth() * TerrainTileset.TILE_SIZE * scale);
        int clipBottom = (int) Math.ceil(top + gameView.getMap().getHeight() * TerrainTileset.TILE_SIZE * scale);

        interfaceRenderer.setClip(clipLeft, clipTop, clipRight - clipLeft, clipBottom - clipTop);
        painter.setSpace(left, top, scale, this.gameViewport.getScale());

        try {
            gameView.paintDrawLists(ScrDrawList.Space.MINIMAP, painter);
        } finally {
            interfaceRenderer.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, GlueCanvas.NO_CLIP_SIZE);
        }
    }

    /**
     * Begins the interface drawing of the console: into the SD interface layer while one is drawn, else over the window, limited to the game screen
     * for the whole drawing, so that a lifted clip returns to the game screen.
     */
    private void beginConsoleTarget() {
        RenderTarget sdTarget = this.sdInterfaceTarget;
        int clipLeft = Math.round(this.gameViewport.getGameLeft());
        int clipWidth = Math.round(this.gameViewport.getGameWidth());

        if (sdTarget != null) {
            this.getInterfaceRenderer().begin(sdTarget, this.framebufferWidth, this.framebufferHeight, clipLeft, 0, clipWidth, this.viewHeight);
        } else {
            this.getInterfaceRenderer().begin(this.framebufferWidth, this.framebufferHeight, clipLeft, 0, clipWidth, this.viewHeight);
        }
    }

    /**
     * Draws a screen overlay of a plugin: the overlay scaled to the view height and centered in the game screen, each shown pixel in the display
     * palette, the others transparent.
     *
     * @param overlay the overlay, or {@code null} for none
     * @param texture the texture that shows the overlay
     */
    private void drawScreenOverlay(@Nullable ScrScreenOverlay overlay, @NotNull ScreenOverlayTexture texture) {
        InterfaceRenderer interfaceRenderer = this.getInterfaceRenderer();

        if (overlay == null || overlay.getShownCount() == 0 || interfaceRenderer == null ||
            !this.requireSession().copyDisplayPalette(this.screenOverlayCycled)) {
            return;
        }

        Texture drawn = texture.update(interfaceRenderer, overlay, this.screenOverlayCycled);
        float scale = (float) this.viewHeight / overlay.getHeight();
        float drawnWidth = overlay.getWidth() * scale;
        float left = this.gameViewport.getGameLeft() + (this.gameViewport.getGameWidth() - drawnWidth) / CENTER_FLOAT_DIVISOR;

        interfaceRenderer.drawTexture(drawn, left, 0, drawnWidth, this.viewHeight, OPAQUE_WHITE_COLOR);
    }

    /**
     * Places the game cursor of the frame while the pointer is over the game view and hides the system cursor there; the console area shows the
     * arrow. The cursor shows the context the game scene gives the client's presenter ({@link GameScene#showCursor},
     * {@link ScrCursorPresenter}). The present draws the placed cursor ({@link #composeFrame}).
     */
    private void placeGameCursor() {
        // The window's focus loss ends the running drag; hidden runs have no window focus.
        boolean focused = !this.options.isHidden() && this.isWindowFocused();

        if (this.windowFocused && !focused) {
            this.gameClientState.cancelPointerCapture();
        }

        this.windowFocused = focused;

        // The game's pointer follows what moved under it: the dialogs' hover, the running drag and the map pointer.
        if (this.getInputState() == this.gameClientState) {
            this.routeAtPointer(InputEvent.createPointerMoved(this.pointerHorizontal, this.pointerVertical));
        }

        boolean inView = (this.pointerFixed || this.isInputScripted() || this.requireHostWindow().isPointerInside()) &&
                         this.pointerHorizontal >= 0 && this.pointerVertical >= 0 && this.pointerHorizontal < this.viewWidth &&
                         this.pointerVertical < this.viewHeight;

        boolean grab = !this.options.isNoGrab() && !this.options.isHidden() && this.session != null && this.isWindowFocused();
        // With the platform pointer (CursorSurface) the cursor pictures are set on the window and stay visible.
        boolean hardware = this.clientContext != null && this.updateCursorSurface(this.clientContext.getCursor());
        PointerMode mode = grab ? PointerMode.CAPTURED : inView && !hardware ? PointerMode.HIDDEN : PointerMode.NORMAL;

        if (mode != this.pointerMode) {
            this.requireHostWindow().setPointerMode(mode);
            this.pointerMode = mode;
        }

        // The confinement clips the captured pointer to the game screen, not the window: the bars beside a 4:3 frame are outside it.
        this.updatePointerClip(grab ? this.gameClientState.getPointerClip(this.gameViewport.getScreenClip()) : null);

        if (hardware) {
            this.blankCursorSet = false;
        } else if (grab && inView != this.blankCursorSet) {
            if (inView) {
                this.getCursorSurface().hide();
            } else {
                this.getCursorSurface().showDefault();
            }

            this.blankCursorSet = inView;
        } else if (!grab && this.blankCursorSet) {
            this.getCursorSurface().showDefault();
            this.blankCursorSet = false;
        }

        this.systemCursorHidden = inView && !hardware;

        if (!inView) {
            return;
        }

        GameScene scene = this.findGameScene();

        if (this.worldInterface == null || scene == null || !scene.showCursor(this.cursorPresenter, this.cursorResolver)) {
            this.clientContext.getCursor().hide();

            return;
        }

        this.requireConsoleView().placeCursor(this.cursorPresenter.getContext(), this.pointerHorizontal, this.pointerVertical, this.getSceneTime());
    }

    /**
     * Creates a {@link ScrCursorResolver} instance of the game screen over a world interface: the pointer is over the map view or the minimap of
     * the shown console, and the camera scroll gives the scroll edge.
     *
     * @param world the world interface
     * @return the created {@link ScrCursorResolver} instance
     */
    private @NotNull ScrCursorResolver createCursorResolver(@NotNull WorldInterface world) {
        return new ScrCursorResolver(world, new ScrCursorResolver.PointerState() {
            /**
             * @return {@code true} if a trigger pauses the game, {@code false} otherwise
             */
            @Override
            public boolean isTriggerPaused() {
                return Main.this.session != null && Main.this.requireSession().isTriggerPaused();
            }

            /**
             * @return the edge scroll context of the edge the camera scrolls toward, or {@code null} if it scrolls toward no edge
             */
            @Override
            public @Nullable CursorContext findScrollContext() {
                return CursorContext.ofScroll(Main.this.cameraDriver.getScrollEdgeX(), Main.this.cameraDriver.getScrollEdgeY());
            }

            /**
             * @return {@code true} if the pointer is over the map view, {@code false} otherwise
             */
            @Override
            public boolean isOverMap() {
                return Main.this.isOnMapView();
            }

            /**
             * @return {@code true} if the pointer is over the minimap, {@code false} otherwise
             */
            @Override
            public boolean isOverMinimap() {
                return ConsoleView.isInsideMinimap(Main.this.findMinimapGeometry(Main.this.pointerHorizontal, Main.this.pointerVertical));
            }
        });
    }

    /**
     * @return the registry of the client's slash commands ({@link #createCommandRegistry})
     */
    @NotNull ConsoleCommandRegistry getCommandRegistry() {
        return this.commands;
    }

    /**
     * Creates the registry of the client's slash commands again ({@link #createCommandRegistry}), without the commands a closed game screen
     * registered in it.
     */
    void resetCommandRegistry() {
        this.commands = this.createCommandRegistry();
    }

    /**
     * Runs one command line through the command registry ({@link #createCommandRegistry}).
     *
     * @param line the typed line
     * @return the message describing the effect
     */
    @NotNull String runPromptCommand(@NotNull String line) {
        return this.commands.run(line);
    }

    /**
     * Runs a typed command line and shows its reply as the game's system messages do: every line through the shared message lines
     * ({@code MessageLines.writeGameMessage}, the game message colour) for {@link #COMMAND_REPLY_MILLISECONDS}. A reply longer than the message area
     * shows a page at a time ({@link ConsoleCommandRegistry#runPaged}, {@code /more} shows the next); without a game the reply is only logged.
     *
     * @param line the typed line
     */
    void runTypedCommand(@NotNull String line) {
        List<String> reply = this.commands.runPaged(line);

        LOGGER.info("COMMAND: " + line + " -> " + String.join(" | ", reply));

        // An unknown command is dropped: never sent, nothing shown.
        if (reply.equals(List.of(ConsoleCommandRegistry.UNKNOWN_COMMAND)) || this.session == null) {
            return;
        }

        for (String replyLine : reply) {
            this.requireSession().getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(replyLine.getBytes(StandardCharsets.UTF_8),
                                                                                                          COMMAND_REPLY_MILLISECONDS);
        }
    }

    /**
     * Creates a {@link ConsoleCommandRegistry} instance for debug, replay, console, preview, capture and LAN cheat commands, and the frame profile
     * command ({@link ProfileCommands}) once the client opened; the camera commands come with each game screen
     * ({@link ScrCameraDriver#registerCommands}).
     *
     * @return the created {@link ConsoleCommandRegistry} instance
     */
    private @NotNull ConsoleCommandRegistry createCommandRegistry() {
        ConsoleCommandRegistry registry = DebugCommands.createRegistry();
        SceneClient client = this.sceneClient;

        DebugCommands.register(registry, this.createDebugTarget());
        ReplayCommands.register(registry, this.commandTarget);
        ConsoleCommands.register(registry, this.commandTarget);
        PreviewCommands.register(registry, this.commandTarget);

        if (client != null) {
            new ProfileCommands(client.getProfile()).register(registry);
        }

        ConsoleCommand graphics = ConsoleCommand.of("/graphics", "sd|hd2|hd [file.png]", "select the graphics at an exact resolution")
                                                .describe("The image set of the chosen graphics loads. F5 and the options toggle SD " +
                                                          "and HD; their HD resolution follows the video memory. A PNG file name captures " +
                                                          "the first loading frame there, for screenshot sequences.");

        for (GraphicsChoice choice : GraphicsChoice.values()) {
            graphics.subcommand(choice.getName(), "[file.png]", choice.getDescription(), arguments -> {
                if (arguments.length > 0) {
                    this.pendingLoadingShot = this.options.getInstallLayout().resolveUserPath(Path.of(arguments[0]));
                }

                this.glueState.selectGraphics(choice);

                return "Graphics " + choice.getName() + ".";
            });
        }

        registry.register(graphics.availability("everywhere; the choice is local.").example("/graphics hd2"));
        registry.register(ConsoleCommand.of("/shot", "<file.png>", "capture the next rendered frame to a PNG file")
                                        .otherwise("<file.png>", "write the next rendered frame to that file (screenshot sequences)", arguments -> {
                                            this.pendingShot = this.options.getInstallLayout().resolveUserPath(Path.of(arguments[0]));

                                            return "Shot " + arguments[0] + " at " + this.getSceneTime() + " ms.";
                                        })
                                        .availability("everywhere a frame renders.")
                                        .example("/shot shots/view.png"));
        registry.register(ConsoleCommand.of("/cheat", "", "allow or forbid cheat codes in a LAN game without other humans")
                                        .whenEmpty("toggle the cheat codes; the switch starts off in every network game, where typed " +
                                                   "codes are otherwise chat", arguments -> {
                                            if (!this.isLiveSession() || !this.requireSession().isNetworkGame()) {
                                                return "Use /cheat in a LAN game; single player always allows cheats.";
                                            }

                                            if (this.requireSession().hasOtherHuman()) {
                                                return "Cheats are not available with other players.";
                                            }

                                            boolean allowed = this.requireSession().toggleLocalCheats();
                                            String text = this.consoleView == null
                                                          ? ""
                                                          : this.consoleView.getNetworkText(allowed ? "strCHEATON" : "strCHEATOFF");

                                            return text.isEmpty() ? allowed ? "Cheats enabled." : "Cheats disabled." : text;
                                        })
                                        .availability("a LAN game without other human players; single player always allows cheats.")
                                        .example("/cheat"));
        registry.register(ConsoleCommand.of("/uihotkey", "<letter>", "press a command card hotkey (screenshot sequences)")
                                        .otherwise("<letter>", "press the command card button whose hotkey is that letter, for " +
                                                               "screenshots of targeting and placement", arguments -> {
                                            if (!this.isLiveSession() || !arguments[0].matches("[a-zA-Z]")) {
                                                return "Use /uihotkey <letter> in a live game.";
                                            }

                                            char letter = Character.toLowerCase(arguments[0].charAt(0));

                                            return this.pressCommandHotkey(Key.ofLetter(letter), 0)
                                                   ? "Hotkey " + letter + "."
                                                   : "Hotkey " + letter + " ignored.";
                                        })
                                        .availability("live games with the game console.")
                                        .example("/uihotkey b"));

        return registry;
    }

    /**
     * Creates a {@link DebugCommands.Target} instance that the debug commands drive the client's debug view through.
     *
     * @return the created {@link DebugCommands.Target} instance
     */
    private DebugCommands.@NotNull Target createDebugTarget() {
        return new DebugCommands.Target() {
            /**
             * Sets whether the development panel and debug overlays are shown.
             *
             * @param shown whether the debug view (development panel and overlays) is shown
             */
            @Override
            public void setDebugView(boolean shown) {
                Main.this.debugView = shown;
            }

            /**
             * @return {@code true} if the debug view is shown, {@code false} otherwise
             */
            @Override
            public boolean isDebugView() {
                return Main.this.debugView;
            }

            /**
             * @return the overlay whose layers the commands switch
             */
            @Override
            public @NotNull DebugOverlay getOverlay() {
                return Main.this.debugOverlay;
            }

            /**
             * @return the selected HD lighting debug view
             */
            @Override
            public @NotNull LightingView getLightingView() {
                return LightingView.values()[Math.max(Main.this.worldSkin.getLightingDebugView(), 0)];
            }

            /**
             * Sets the selected HD lighting debug view.
             *
             * @param view the view
             * @return the message describing the effect
             */
            @Override
            public @NotNull String setLightingView(@NotNull LightingView view) {
                return Main.this.selectLightingView(view);
            }

            /**
             * Sets the player whose vision the vision layer shows.
             *
             * @param player the player whose vision the vision layer shows
             */
            @Override
            public void setVisionPlayer(int player) {
                Main.this.debugVisionPlayer = player;
            }

            /**
             * @return {@code true} if the session is a network game, whose lockstep simulation the frame tools must not move, {@code false} otherwise
             */
            @Override
            public boolean isNetworkGame() {
                return Main.this.session != null && Main.this.requireSession().isNetworkGame();
            }

            /**
             * @return {@code true} if a replay plays, the only session {@code /seek} can move, {@code false} otherwise
             */
            @Override
            public boolean isReplay() {
                return Main.this.session != null && Main.this.requireSession().isPlaybackRequested();
            }

            /**
             * @return the last completed game frame
             */
            @Override
            public long getFrame() {
                return Main.this.session == null ? 0 : Main.this.requireSession().getLastCompletedFrame();
            }

            /**
             * Shows the next page of the debug panel.
             *
             * @return the page now shown
             */
            @Override
            public DebugPanel.@NotNull Page showNextDebugPage() {
                Main.this.debugPanel.cyclePage();

                return Main.this.debugPanel.getPage();
            }

            /**
             * Pauses and runs one game frame.
             */
            @Override
            public void step() {
                Main.this.playing = false;

                if (Main.this.session != null) {
                    Main.this.requireSession().stepFrame();
                }
            }

            /**
             * Requests a seek of the replay.
             *
             * @param frame the game frame to seek to
             * @return the requested frame after clamping it to the replay
             */
            @Override
            public long seek(long frame) {
                long target = Math.clamp(frame, 0, Main.this.requireSession().getReplay().getHeader().getFrames());

                Main.this.playback.requestSeek(target);

                return target;
            }
        };
    }

    /**
     * Updates the live local-player APM display and its alert once per game frame. Replay views hide this display, and while the game's plugins
     * hide the APM ({@link ScrGameView#isReadoutHidden}) it shows nothing and gives no alert, as with the option off.
     *
     * @param replayView whether a replay view is shown
     */
    private void updateApmDisplay(boolean replayView) {
        InterfaceSettings settings = this.options.getInterfaceSettings();
        LiveGame live = this.requireSession().getLiveGame();
        boolean hidden = this.requireSession().getView().isReadoutHidden(ScrConsolePlacement.Readout.APM);

        if (replayView || live == null || !settings.isActionsPerMinuteShown() || hidden) {
            this.requireConsoleView().setApmDisplay(false, 0, ApmAlert.NORMAL_CODE);

            return;
        }

        if (this.liveApmTracker == null || this.liveApmSession != this.session) {
            this.liveApmTracker = new ApmTracker(live.getHistory(), this.createCommandIssuerSlots());
            this.liveApmSession = this.session;
            this.apmAlert       = new ApmAlert();
            this.apmAlertFrame  = -1;
        }

        int frame = this.requireSession().getView().getCurrentFrame();
        int speed = Math.clamp(this.requireSession().getReplay().getHeader().getSpeed(), 0, GameSpeed.FASTEST);
        int[] actionsPerMinute = this.liveApmTracker.update(frame, GameSpeed.getBaseDuration(speed));
        int local = live.getLocalSlot();
        int shown = local >= 0 && local < actionsPerMinute.length ? actionsPerMinute[local] : 0;

        this.requireConsoleView().setApmDisplay(true, shown,
                                                ApmAlert.getColorCode(shown,
                                                                      settings.isActionsPerMinuteAlertEnabled(),
                                                                      settings.isActionsPerMinuteAlertColorEnabled(),
                                                                      settings.getActionsPerMinuteAlertThreshold()));

        if (frame == this.apmAlertFrame) {
            return;
        }

        this.apmAlertFrame = frame;

        if (!this.apmAlert.tick(this.liveApmTracker.getClock(), shown,
                                settings.isActionsPerMinuteAlertEnabled(),
                                settings.isActionsPerMinuteAlertColorEnabled(),
                                settings.isActionsPerMinuteAlertSoundEnabled(),
                                settings.getActionsPerMinuteAlertThreshold())) {
            return;
        }

        SoundTable sounds = this.soundTable;
        int sound = sounds == null ? 0 : sounds.getSoundId(ApmAlert.SOUND);

        if (sound != 0) {
            this.requireSession().playInterfaceSound(sound, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    /**
     * Updates the replay statistics panel from the game with its player names (by slot) and each slot's APM from the replay commands.
     */
    private void updateObserverStatistics() {
        ReplayHeader header = this.requireSession().getReplay().getHeader();

        if (this.apmTracker == null || this.apmSession != this.session) {
            this.apmTracker = new ApmTracker(this.requireSession().getReplay().getCommands(), this.createCommandIssuerSlots());
            this.apmSession = this.session;
        }

        String[] names = new String[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int index = 0; index < header.getPlayers().size() && index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            if (header.getPlayers().get(index).getType() != PlayerTypes.NONE) {
                names[index] = this.requireSession().getReplay().getPlayerNames().get(index);
            }
        }

        ScrGameView view = this.requireSession().getView();
        int[] apm = this.apmTracker.update(view.getCurrentFrame(), GameSpeed.getBaseDuration(Math.clamp(header.getSpeed(), 0, GameSpeed.FASTEST)));

        this.requireConsoleView().updateObserverStatistics(view, names, apm);
    }

    /**
     * Opens the replay vision dialog with the replay's human and computer players (slots {@code 0..7}).
     */
    void openVisionDialog() {
        if (this.consoleView == null || this.session == null || !this.requireSession().isPlaybackRequested()) {
            return;
        }

        List<VisionDialog.Row> rows = new ArrayList<>();
        GluText glueText = this.consoleView.getGluText();
        String[] tags = {"tag_zerg", "tag_terran", "tag_protoss"};

        for (ReplayHeader.ReplayPlayer player : this.requireSession().getReplay().getHeader().getPlayers()) {
            if (player.getSlotId() >= PlayerTable.PLAYABLE_PLAYER_SLOTS || player.getType() == PlayerTypes.NONE || player.getName().isEmpty()) {
                continue;
            }

            Player record = this.requireSession().getView().getPlayerTable().getPlayer(player.getSlotId());
            int race = record != null ? record.getRace() : player.getRace();
            String tag = glueText == null ? "" : glueText.get(race >= 0 && race < ScrRaceIds.PLAYABLE_COUNT ? tags[race] : "tag_random");

            rows.add(new VisionDialog.Row(player.getSlotId(), "[" + tag + "] " + player.getName(),
                                          this.consoleView.getPlayerColor(this.requireSession().getView().getPlayerTable(), player.getSlotId())));
        }

        List<VisionDialog.Row> shuffled = ShuffleUtils.shuffle(rows, (int) this.requireSession().getReplay().getHeader().getRandomSeed(),
                                                               this.requireSession().getPresentation().getRuntimeRandom());

        this.consoleView.getVisionDialog().open(shuffled, this.requireSession().getView().getLocalVision());
    }

    /**
     * Opens diplomacy rows for the active network players, using game-seeded order and the team and computer restrictions. An observer, which
     * holds no player record, has no diplomacy.
     */
    void openAllianceDialog() {
        ClientSession current = this.session;

        if (current == null || !current.isNetworkGame() || current.isLocalObserver() || this.consoleView == null) {
            return;
        }

        int local = current.getLocalPlayer();
        boolean allies = current.areAlliancesAllowed();
        boolean team = current.isTeamGame();
        List<VisionDialog.Row> players = new ArrayList<>();

        for (int slot : current.getActivePlayers()) {
            players.add(new VisionDialog.Row(slot, current.getPlayerName(slot),
                                             this.consoleView.getPlayerColor(current.getView().getPlayerTable(), slot)));
        }

        List<AllianceDialog.Row> rows = new ArrayList<>();

        for (VisionDialog.Row player : ShuffleUtils.shuffle(players, current.getGameSeed(), current.getPresentation().getRuntimeRandom())) {
            int slot = player.getPlayer();
            boolean boxes = team ? current.getPlayerForce(slot) != current.getPlayerForce(local) : slot != local;
            boolean computer = current.getPlayerType(slot) == PlayerTypes.COMPUTER;
            boolean visionAllowed = current.getPresentation().getPlayerDeparture().canShareVision(local, slot);

            rows.add(new AllianceDialog.Row(player, boxes, allies && !computer, !computer && visionAllowed));
        }

        this.consoleView.getAllianceDialog().open(rows, current.getLocalAlliances(), current.getLocalSharedVision(), local, allies);
    }

    /**
     * Opens network messaging recipients in reverse shuffled order, excluding computers and the local player.
     */
    void openMessagingDialog() {
        ClientSession current = this.session;

        if (current == null || !current.isNetworkGame() || this.consoleView == null) {
            return;
        }

        int local = current.getLocalPlayer();
        List<VisionDialog.Row> players = new ArrayList<>();
        boolean team = current.isTeamGame();

        for (int slot : current.getActivePlayers()) {
            players.add(new VisionDialog.Row(slot, current.getPlayerName(slot)));
        }

        List<VisionDialog.Row> listed = new ArrayList<>();
        List<VisionDialog.Row> shuffled = ShuffleUtils.shuffle(players, current.getGameSeed(), current.getPresentation().getRuntimeRandom());

        for (int index = shuffled.size() - 1; index >= 0; index--) {
            int slot = shuffled.get(index).getPlayer();

            if (current.getPlayerType(slot) == PlayerTypes.COMPUTER || slot == local) {
                continue;
            }

            if (team) {
                int force = current.getPlayerForce(slot);

                listed.add(new VisionDialog.Row(force, current.getForceDisplayName(force)));
            } else {
                listed.add(shuffled.get(index));
            }
        }

        this.consoleView.getMessagingDialog().open(current.getChatRecipient(), listed, current.areAlliancesAllowed(), current.isLocalObserver());
    }

    /**
     * Draws the selected placement footprint and any parent footprint, and supplies the view used for placement snapping.
     *
     * @param camera the session camera
     * @throws NullPointerException if the world was built without game data
     */
    private void drawPlacementGrid(@NotNull ClientCamera camera) {
        PlacementPreview placement = this.requireWorldInterface().getPlacementPreview();

        this.worldInterface.setView((int) Math.floor(camera.screenToWorldX(this.gameViewport.getGameLeft())), (int) Math.floor(camera.getY()),
                                    this.gameViewport.getViewTileWidth(camera.getZoom()), this.gameViewport.getViewTileHeight(camera.getZoom()));

        if (!placement.isVisible()) {
            return;
        }

        ScrUnitTypeView units = this.requireSession().getView().requireGameData().getUnitTypes();

        this.drawPlacementTiles(camera,
                                placement.getTileX() * TerrainTileset.TILE_SIZE, placement.getTileY() * TerrainTileset.TILE_SIZE,
                                units.getPlacementWidth(placement.getType()) / TerrainTileset.TILE_SIZE,
                                units.getPlacementHeight(placement.getType()) / TerrainTileset.TILE_SIZE,
                                placement::getTileCode);

        int parent = placement.getParentType();

        if (parent >= 0) {
            this.drawPlacementTiles(camera,
                                    placement.getParentPixelX(), placement.getParentPixelY(),
                                    units.getPlacementWidth(parent) / TerrainTileset.TILE_SIZE,
                                    units.getPlacementHeight(parent) / TerrainTileset.TILE_SIZE,
                                    placement::getParentTileCode);
        }
    }

    private void drawPlacementTiles(@NotNull ClientCamera camera, int left, int top, int columns, int rows, @NotNull IntBinaryOperator codes) {
        float size = TerrainTileset.TILE_SIZE * camera.getZoom();

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int color = codes.applyAsInt(row, column) == 0 ? PLACEMENT_VALID_COLOR : PLACEMENT_INVALID_COLOR;

                this.requireInterfaceRenderer().fillRectangle(camera.worldToScreenX(left + column * TerrainTileset.TILE_SIZE),
                                                              camera.worldToScreenY(top + row * TerrainTileset.TILE_SIZE),
                                                              size, size, color);
            }
        }
    }

    /**
     * Skips the running transmissions and waits of the local triggers ({@link ScrTriggerContext#skipTransmissions}): a local input between
     * frames, not recorded. Each {@link TriggerEvents#TRANSMISSION_SKIP} event hides the talking portrait; the transmission timer ends.
     */
    private void skipTransmissions() {
        ScrTriggerContext context = this.requireSession().getView().getTriggerContext();

        // A replay without a human player has no trigger local player (slot 8): there are no local triggers to skip.
        if (context == null || context.getLocalPlayer() < 0 || context.getLocalPlayer() >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return;
        }

        LiveGame live = this.requireSession().getLiveGame();

        context.skipTransmissions(live == null ? 0 : live.getSetup().getCampaignMission());

        TriggerEvents events = context.getEvents();

        for (int index = 0; index < events.getCount(); index++) {
            if (events.getKind(index) == TriggerEvents.TRANSMISSION_SKIP) {
                this.transmissionTimer.cancel();
                this.stopTriggerSounds();

                if (this.consoleView != null) {
                    this.consoleView.endTransmission();
                }
            }
        }
    }

    /**
     * Plays the sound of a trigger ({@link TriggerEvents#WAV}).
     * <p>
     * Plays an available map WAV or transmission sound at full volume while sound effects are audible. Missing paths or files are silent.
     *
     * @param path the sound file path
     * @return the handle that stops the sound
     */
    @Override
    public @NotNull Handle playTriggerSound(byte @NotNull [] path) {
        if (!this.options.getSoundSettings().isSoundEffectsAudible() || path.length == 0) {
            return Handle.NONE;
        }

        ClientSession current = this.requireSession();
        byte[] data = current.readMapFile(path);

        if (data == null) {
            return Handle.NONE;
        }

        PlayingSound sound = current.playMapSound(data, ClientAudio.MAXIMUM_VOLUME);

        if (sound == null) {
            return Handle.NONE;
        }

        // Finished sounds leave the list, so it holds at most the sounds the map sound channels play.
        this.triggerSounds.removeIf(playing -> !playing.isPlaying());
        this.triggerSounds.add(sound);

        return () -> {
            if (this.triggerSounds.remove(sound)) {
                current.stopMapSound(sound);
            }
        };
    }

    /**
     * Shows the talking portrait of a transmission ({@link TriggerEvents#TRANSMISSION}).
     * <p>
     * Arms the transmission timer and shows the portrait; a speaking unit with a position pings the minimap there and stores the alert.
     *
     * @param unitType             the unit type of the portrait
     * @param positionX            the horizontal position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param positionY            the vertical position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param durationMilliseconds the duration of the transmission
     * @return the handle that ends the transmission while no later transmission replaced it
     */
    @Override
    public @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds) {
        Object transmission = new Object();

        this.transmission = transmission;
        this.transmissionTimer.arm((int) this.getSceneTime(), durationMilliseconds);

        if (this.consoleView != null) {
            this.consoleView.showTransmission(unitType, durationMilliseconds, this.getSceneTime());

            if (positionX != TriggerEvents.NO_POSITION) {
                this.addMinimapPing(positionX, positionY, MinimapPingKind.ALERT);

                if (this.viewJumps != null) {
                    this.viewJumps.storeAlert(positionX, positionY);
                }
            }
        }

        return () -> {
            if (this.transmission != transmission) {
                return;
            }

            this.transmissionTimer.cancel();

            if (this.consoleView != null) {
                this.consoleView.endTransmission();
            }
        };
    }

    /**
     * Applies the window's master fade as the engine client's audio fade (the master gain is the engine sound volume times the fade), stops the
     * trigger and game sounds when the sound effects turn silent, and applies the unit-speech ducking and the game subtitles. The sound effects
     * bus and the music follow the volumes of the client audio themselves ({@link ClientAudio}).
     */
    private void updateSound() {
        SoundSettings sound = this.options.getSoundSettings();
        ClientSession game = this.session;
        boolean active = this.isWindowFocused();
        float effects = sound.getSoundEffectsGain();

        this.requireSceneClient().setAudioFade(this.masterFade.update(this.getSceneTime(), active, sound.isSoundInBackground()));

        if (effects != this.appliedEffectsGain) {
            this.appliedEffectsGain = effects;

            if (effects == SILENT_GAIN && game != null) {
                this.stopTriggerSounds();
                game.stopSoundEffects();
            }
        }

        if (game != null) {
            game.setSoundEffectsEnabled(sound.isSoundEffectsAudible());
            game.setGameSubtitles(sound.isGameSubtitles());
        }

        if (this.clientContext == null) {
            return;
        }

        Music music = this.clientContext.getMusic();
        boolean muted = game != null && game.getPresentation().getInterfaceLink().getLocalInterface().getUnitSpeechMuted() != 0;

        if (muted != this.musicDucked) {
            this.musicDucked = muted;
            music.setDucked(muted);
        }

        music.update(this.getSceneTime(), game != null && game.isPlaybackRequested(),
                     game == null ? Music.NONE : game.getReplay().getHeader().getCampaignMission());
    }

    /**
     * Applies the configured pointer speed while the visible window is active and reports rejected changes.
     */
    private void updatePointerSpeed() {
        InterfaceSettings settings = this.options.getInterfaceSettings();
        boolean active = !this.options.isHidden() && this.isWindowFocused();

        try {
            this.pointerSpeed.update(active, settings.isMouseSensitivityEnabled(), Math.max(0, settings.getMouseSensitivity()));
        } catch (RuntimeException exception) {
            this.setAssetWarning("Pointer speed: " + exception.getMessage());
        }
    }

    /**
     * Starts the running game music: the music race of the game start ({@link ClientSession#getMusicRace}), plus the client's
     * music rotation outside campaigns (both set by the game start).
     *
     * @param game the running session
     */
    private void startGameMusic(@NotNull ClientSession game) {
        if (this.clientContext == null) {
            return;
        }

        Music music = this.clientContext.getMusic();

        music.setAudioSet(this.options.getAudioSet());
        music.fadeOut();

        if (!game.isPlaybackRequested()) {
            return;
        }

        music.start(Music.getGameTrack(game.getMusicRace(), game.getReplay().getHeader().getCampaignMission(),
                                       this.clientContext.getMusicRotation().getRotation()));
    }

    /**
     * Stops the tracked trigger sounds and clears their handles.
     */
    private void stopTriggerSounds() {
        if (this.session != null) {
            for (PlayingSound sound : this.triggerSounds) {
                this.requireSession().stopMapSound(sound);
            }
        }

        this.triggerSounds.clear();
    }

    /**
     * Presents a command error.
     * <p>
     * Presents an error that every player sees, or in a live game an error of the local player, unless the error names a text key.
     *
     * @param event the error
     * @param unit  the unit of the error, or {@code null} for an error without an allocated unit or without a unit pool
     */
    @Override
    public void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        ClientSession live = this.requireSession();
        boolean everyPlayer = event.getPlayer() == CommandErrorEvents.EVERY_PLAYER;

        if (!everyPlayer && (!live.isLive() || event.getPlayer() != live.getLocalPlayer())) {
            return;
        }

        if (event.getTextKey() == null) {
            this.presentCommandError(live, event, unit);
        }
    }

    /**
     * Presents a command error, using positioned unit speech and alert positions when the event carries a usable unit; the unit speaks only
     * while its pool slot still holds it.
     *
     * @param live  the session
     * @param event the command error
     * @param unit  the unit of the event, or {@code null} for none
     */
    private void presentCommandError(@NotNull ClientSession live, @NotNull CommandErrorEvents.Event event, @Nullable PresentedUnit unit) {
        String soundName = switch (event.getSound()) {
            case SUPPLY_LIMIT, ERROR -> "SND_Z_ERROR";
            case INSUFFICIENT_SUPPLY -> "SND_Z_NEED_POWER";
            case INSUFFICIENT_MINERALS -> "SND_Z_NEED_MINERALS";
            case INSUFFICIENT_GAS -> "SND_Z_NEED_GAS";
            case BLOCKED_BUILD_LOCATION -> "SND_Z_CANT_BUILD_THERE";
            case INVALID_BUILD_LOCATION -> "SND_Z_BUILD_INTERRUPTED";
            case GAS_DEPLETED -> "SND_GAS_DEPLETED";
            case ERROR_MESSAGE -> "SND_T_ERROR";
            // NONE is text only; kinds without a mapping play nothing.
            default -> "";
        };
        int race = switch (event.getRace()) {
            case CommandErrorEvents.CONSOLE_RACE -> this.consoleModel == null ? 0 : this.consoleModel.getRace();
            case CommandErrorEvents.NO_RACE -> 0;
            default -> event.getRace();
        };

        boolean positioned = event.getSound() != CommandErrorEvents.Sound.ERROR && event.getSound() != CommandErrorEvents.Sound.ERROR_MESSAGE &&
                             event.getSound() != CommandErrorEvents.Sound.NONE;

        if (unit == null || !positioned) {
            this.showCommandFeedback(live, event.getTextId(), soundName, race);

            return;
        }

        if (this.consoleView != null) {
            this.consoleView.showStatus(this.consoleView.getText().getString(event.getTextId()));
        }

        UnitSpeech speech = this.unitSpeech;
        UnitSpeech.Output output = this.unitSpeechOutput;
        Unit speaker = unit.findUnit();
        int sound = speech == null ? 0 : speech.getSoundId(soundName);

        if (sound != 0 && output != null && output.play(sound + race, speaker, true) && speaker != null) {
            output.talk(speaker, speech.getTalkDurationMilliseconds(output, sound + race));
        }

        if (this.viewJumps != null) {
            this.viewJumps.storeAlert(unit.getPositionX(), unit.getPositionY());
        }
    }

    /**
     * Presents a unit notification.
     * <p>
     * Presents a notification of a live game's local player whose unit was allocated when its frame raised it.
     *
     * @param event the notification
     * @param unit  the unit of the notification, or {@code null} when its slot is no longer allocated or the game has no unit pool
     */
    @Override
    public void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        ClientSession live = this.requireSession();

        if (!live.isLive() || unit == null || event.getOwner() != live.getLocalPlayer()) {
            return;
        }

        this.presentNotification(live, event.getKind(), unit);
    }

    /**
     * Plays a unit notification of the local player and updates the talking portrait and alert indicators; the unit speaks only while its pool
     * slot still holds it.
     *
     * @param live the session
     * @param kind the notification
     * @param unit the unit of the notification
     * @throws NullPointerException if the world was built without game data
     */
    private void presentNotification(@NotNull ClientSession live, NotificationEvents.@NotNull Kind kind, @NotNull PresentedUnit unit) {
        UnitSpeech speech = this.unitSpeech;
        UnitSpeech.Output output = this.unitSpeechOutput;
        SoundSettings sound = this.options.getSoundSettings();

        if (speech == null || output == null) {
            return;
        }

        ScrUnitTypeView units = live.getView().requireGameData().getUnitTypes();
        Unit speaker = unit.findUnit();
        int type = unit.getType();
        int race = UnitRacesUtils.getDisplayRace(units, type);
        int talkSound;

        switch (kind) {
            case UNIT_READY -> {
                if (this.isUnitSpeechMuted() || type == ScrUnitIds.PROTOSS_INTERCEPTOR || type == ScrUnitIds.PROTOSS_SCARAB) {
                    return;
                }

                talkSound = type < READY_SOUND_TYPES ? units.getReadySound(type) : 0;

                if (talkSound == 0) {
                    return;
                }

                output.play(talkSound, speaker, sound.isUnitSpeech());
            }
            case WORK_DONE -> {
                if (this.isUnitSpeechMuted()) {
                    return;
                }

                if (race == ZERG_RACE) {
                    talkSound = speech.getSoundId("SND_Z_WORK_DONE");
                    output.play(talkSound, speaker, sound.isUnitSpeech());
                } else if (race == TERRAN_RACE) {
                    boolean worker = type == ScrUnitIds.TERRAN_SCV;

                    talkSound = speech.getSoundId(worker ? "SND_T_WORK_DONE" : "SND_T_ADDON_COMPLETE");
                    output.play(talkSound, speaker, sound.isUnitSpeech());
                } else {
                    talkSound = speech.getSoundId("SND_Z_WORK_DONE");
                }
            }
            case RESEARCH_COMPLETE, UPGRADE_COMPLETE -> {
                String name = kind == NotificationEvents.Kind.RESEARCH_COMPLETE ? "SND_Z_RESEARCH_COMPLETE" : "SND_Z_UPGRADE_COMPLETE";

                talkSound = speech.getSoundId(name) + race;
                output.play(talkSound, null, true);
            }
            case ADDON_DETACHED -> {
                talkSound = speech.getSoundId("SND_T_DETACH_ADDON");
                output.play(talkSound, speaker, sound.isBuildingSounds());
            }
            case LANDING_INTERRUPTED -> {
                talkSound = speech.getSoundId("SND_Z_LANDING_INTERRUPTED") + race;
                output.play(talkSound, speaker, true);
            }
            default -> {
                return;
            }
        }

        this.talkWithAlert(unit, speaker, speech.getTalkDurationMilliseconds(output, talkSound));
    }

    /**
     * Updates a talking portrait and its camera alert, blink and minimap ping unless a transmission is armed.
     *
     * @param unit                 the unit of the notice, whose pool slot and position the alert shows
     * @param speaker              the talking unit, or {@code null} once the unit's pool slot holds another unit
     * @param durationMilliseconds the talking duration
     */
    private void talkWithAlert(@NotNull PresentedUnit unit, @Nullable Unit speaker, long durationMilliseconds) {
        if (this.transmissionTimer.isArmed() || this.consoleView == null) {
            return;
        }

        if (this.unitSpeechOutput != null && speaker != null) {
            this.unitSpeechOutput.talk(speaker, durationMilliseconds);
        }

        if (this.viewJumps != null) {
            this.viewJumps.storeAlert(unit.getPositionX(), unit.getPositionY());
        }

        this.consoleView.blinkUnit(unit.getPoolIndex(), ALERT_BLINK_COUNT, NOTIFICATION_COLOR_INDEX);
        this.addMinimapPing(unit.getPositionX(), unit.getPositionY(), MinimapPingKind.ALERT);
    }

    private void showCommandFeedback(@NotNull ClientSession live, int statTextId, @NotNull String soundName, int race) {
        if (this.consoleView != null && statTextId != CommandInput.NO_TEXT) {
            this.consoleView.showStatus(this.consoleView.getText().getString(statTextId));
        }

        SoundTable sounds = this.soundTable;
        int sound = sounds == null ? 0 : sounds.getSoundId(soundName);

        if (sound != 0) {
            live.playInterfaceSound(sound + race, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    /**
     * Presents a minimap ping command.
     * <p>
     * Displays an in-bounds ping of any replay sender in the sender's colour ({@link #PING_SENDER_MASK} for a sender outside the game's players),
     * or of an allied live sender as an alert ping of the local player's own or an ally ping.
     *
     * @param player    the player who pinged
     * @param positionX the horizontal map position
     * @param positionY the vertical map position
     */
    @Override
    public void presentMinimapPing(int player, int positionX, int positionY) {
        if (this.consoleView == null) {
            return;
        }

        ScrGameView state = this.requireSession().getView();
        GameMap map = state.getMap();

        if (positionX >= map.getWidth() * TerrainTileset.TILE_SIZE || positionY >= map.getHeight() * TerrainTileset.TILE_SIZE) {
            return;
        }

        if (this.consoleReplayControls) {
            org.fogofwarlabs.sc4j.engine.player.Player sender = state.findPlayer(player);

            // A sender outside the game's players shows the colour of its index's low byte.
            if (sender == null) {
                sender = new org.fogofwarlabs.sc4j.engine.player.Player(player & PING_SENDER_MASK);
            }

            this.addMinimapPing(positionX, positionY, sender);

            return;
        }

        PlayerRelations relations = state.getPlayerTable().getPlayerRelations();
        int local = this.consolePlayer;

        // An observer holds no player record, so no player is its ally.
        if (relations == null || local >= PlayerTable.PLAYER_SLOTS || relations.getAlliance(player, local) == 0) {
            return;
        }

        this.addMinimapPing(positionX, positionY, player == local ? MinimapPingKind.ALERT : ConsoleView.ALLY_PING);
    }

    /**
     * Starts a ping of a kind at a map position on the minimap role of the game screen's HUD
     * ({@link MinimapDisplay#addPing(int, int, MinimapPingKind)}), while the game scene has a game screen.
     *
     * @param x    the map x in pixels
     * @param y    the map y in pixels
     * @param kind the kind of the ping, which chooses its colour
     */
    private void addMinimapPing(int x, int y, @NotNull MinimapPingKind kind) {
        MinimapDisplay minimap = this.findMinimapDisplay();

        if (minimap != null) {
            minimap.addPing(x, y, kind);
        }
    }

    /**
     * Starts a ping in a player's colour at a map position on the minimap role of the game screen's HUD
     * ({@link MinimapDisplay#addPing(int, int, org.fogofwarlabs.sc4j.engine.player.Player)}), while the game scene has a game screen.
     *
     * @param x      the map x in pixels
     * @param y      the map y in pixels
     * @param player the player whose colour the ping shows
     */
    private void addMinimapPing(int x, int y, @NotNull org.fogofwarlabs.sc4j.engine.player.Player player) {
        MinimapDisplay minimap = this.findMinimapDisplay();

        if (minimap != null) {
            minimap.addPing(x, y, player);
        }
    }

    /**
     * @return the minimap role of the HUD of the game scene's game screen ({@link GameScene#findMinimapDisplay}), or {@code null} without one
     */
    private @Nullable MinimapDisplay findMinimapDisplay() {
        GameScene scene = this.findGameScene();

        return scene != null ? scene.findMinimapDisplay() : null;
    }

    /**
     * Presents a trigger event other than a sound ({@link #playTriggerSound}) or a transmission ({@link #showTransmission}).
     * <p>
     * Presents one trigger event for the local player: camera moves, minimap pings, the EUD failure notice and the pointer move to the middle
     * of the game screen at a resume of the triggers ({@link #isPointerRecentredAtUnpause}); other kinds do nothing.
     *
     * @param kind   the event kind ({@link TriggerEvents})
     * @param first  the first value
     * @param second the second value
     * @param third  the third value
     * @param fourth the fourth value
     */
    @Override
    public void presentTriggerEvent(int kind, int first, int second, int third, int fourth) {
        switch (kind) {
            case TriggerEvents.CENTER_VIEW -> {
                if (third == SMOOTH_CENTER_VIEW_FLAG) {
                    // The local view holds the game screen size supplied before the step (supplyLocalView).
                    LocalView view = this.requireSession().getPresentation().getInterfaceLink().getLocalView();
                    GameMap map = this.requireSession().getView().getMap();
                    int x = view.calculateScrollTargetX(first, map.getWidth() * TerrainTileset.TILE_SIZE);
                    int y = view.calculateScrollTargetY(second, map.getHeight() * TerrainTileset.TILE_SIZE);
                    ClientSession live = this.requireSession();

                    this.cameraDriver.startCenterView(x, y, live::completeCenterView);
                } else {
                    ClientCamera camera = this.requireSession().getCamera();
                    float offset = ((this.gameViewport.getGameLeft() + this.gameViewport.getGameRight()) / CENTER_DIVISOR -
                                    this.viewWidth / CENTER_FLOAT_DIVISOR) / camera.getZoom();

                    camera.centerOn(first - offset, second);
                }
            }
            case TriggerEvents.CENTER_VIEW_FINISH -> this.cameraDriver.finishCenterView();
            case TriggerEvents.MINIMAP_PING -> this.addMinimapPing(first, second, MinimapPingKind.ALERT);
            case TriggerEvents.EUD_FAILURE_NOTICE -> this.showEudFailureNotice(first != 0, second);
            case TriggerEvents.GAME_PAUSE -> {
                if (first == 0 && isPointerRecentredAtUnpause(this.requireSession().getView().getPlugins())) {
                    this.moveMouseToSurface(this.gameViewport.getInterfaceWidth() / CENTER_DIVISOR, GameViewport.INTERFACE_HEIGHT / CENTER_DIVISOR);
                }
            }
            default -> {
            }
        }
    }

    /**
     * Cancels placement and targeting, closes game popups, and shows the EUD failure notice and code. The failure ended the game, so the session ends
     * once the notice closes.
     *
     * @param unsupportedAtAll whether the failed region carries the unsupported-region flag
     * @param code             the failure value displayed by the notice
     */
    private void showEudFailureNotice(boolean unsupportedAtAll, int code) {
        this.sessionEndsWithNotice = true;

        if (this.worldInterface != null) {
            this.worldInterface.cancelMode();
        }

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        if (this.clientContext != null && this.openGlueOverGame()) {
            this.glueState.showFatal(unsupportedAtAll ? EUD_UNSUPPORTED_AT_ALL_TEXT : EUD_UNSUPPORTED_TEXT, String.format(EUD_ERROR_FORMAT, code),
                                     this.clientContext.getGameFonts());
        }
    }

    /**
     * Connects the unit responses of a live game: selection and acknowledgement sounds through the session's interface sound output, and the talking
     * portrait of the speaking unit.
     *
     * @param live the live session
     */
    private void installUnitSpeech(@NotNull ClientSession live) {
        if (this.soundTable == null) {
            this.unitSpeech = null;

            return;
        }

        this.unitSpeech = new UnitSpeech(this.soundTable, this.options.getSoundSettings());

        UnitSpeech speech = this.unitSpeech;
        UnitSpeech.Output output = new UnitSpeech.Output() {
            /**
             * @param sound the sound index
             * @return the decoded length in milliseconds, {@code 0} if unknown
             */
            @Override
            public int getLength(int sound) {
                return live.getSoundLength(sound);
            }

            /**
             * Requests an interface sound when enabled.
             *
             * @param sound   the sound index
             * @param unit    the speaking unit, or {@code null}
             * @param enabled whether the caller enables this response
             * @return {@code true} if the sound started, {@code false} otherwise
             */
            @Override
            public boolean play(int sound, @Nullable Unit unit, boolean enabled) {
                return enabled && live.playInterfaceSound(sound, unit == null ? -1 : unit.getUnitId(), ClientAudio.MAXIMUM_VOLUME);
            }

            /**
             * Requests a talking portrait for the unit.
             *
             * @param unit                 the speaking unit
             * @param durationMilliseconds the talk duration in milliseconds
             */
            @Override
            public void talk(@NotNull Unit unit, long durationMilliseconds) {
                if (Main.this.consoleView != null) {
                    Main.this.consoleView.showTransmission(unit.getUnitId(), durationMilliseconds, Main.this.getSceneTime());
                }
            }

            /**
             * Explodes a critter after repeated selection clicks in a single-player game.
             *
             * @param unit the critter
             */
            @Override
            public void explodeCritter(@NotNull Unit unit) {
                LOGGER.debug("UI CRITTER: " + live.killCritterFromInterface(unit.getIndex()));
            }
        };

        this.requireWorldInterface().setResponses(new WorldInterface.Responses() {
            /**
             * Responds to a new selection made by a click, a box or a type selection (with sound).
             *
             * @param selection the resulting selection in order
             */
            @Override
            public void respondToSelection(@NotNull List<Unit> selection) {
                speech.requestSelectionResponse(live.getView(), live.getPresentation(),
                                                UnitSpeech.findSelectionSpeaker(live.getView(), selection),
                                                live.getLocalPlayer(),
                                                false, !live.isNetworkGame(),
                                                output);
            }

            /**
             * Responds to an order given to the active unit: a right click, a targeted order or Return Cargo.
             *
             * @param active the active unit
             */
            @Override
            public void respondToOrderAcknowledgement(@NotNull Unit active) {
                speech.requestOrderAcknowledgment(live.getView(), live.getPresentation(), active, live.getLocalPlayer(), false, output);
            }
        });

        this.unitSpeechOutput = output;
    }

    /**
     * Presents an under-attack alert.
     * <p>
     * Presents an alert of a live game's local player ({@link #presentAttackAlert(int, PresentedUnit, int, int)}).
     *
     * @param owner     the owner of the damaged unit
     * @param poolIndex the pool slot of the damaged unit
     * @param unit      the damaged unit, also one that a later hit of the tick killed, or {@code null} when the game has no unit pool
     * @param positionX the horizontal map position of the alert
     * @param positionY the vertical map position of the alert
     */
    @Override
    public void presentAttackAlert(int owner, int poolIndex, @Nullable PresentedUnit unit, int positionX, int positionY) {
        ClientSession live = this.requireSession();

        if (live.isLive() && owner == live.getLocalPlayer()) {
            this.presentAttackAlert(poolIndex, unit, positionX, positionY);
        }
    }

    /**
     * Shows a local under-attack indicator and applies the cooldown, screen margin and nearby-unit alert marks: the alert marks an alert writes
     * keep a later alert of the same area silent. The damaged unit's alert mark and speech count while its pool slot holds no other unit, also
     * after a later hit of the alert's frame killed it.
     *
     * @param poolIndex the pool slot of the damaged unit
     * @param damaged   the damaged unit, or {@code null} when the game has no unit pool
     * @param x         the horizontal map position of the alert
     * @param y         the vertical map position of the alert
     */
    private void presentAttackAlert(int poolIndex, @Nullable PresentedUnit damaged, int x, int y) {
        if (this.consoleView == null) {
            return;
        }

        long frame = this.requireSession().getLastCompletedFrame();

        this.consoleView.blinkUnit(poolIndex, ATTACK_UNIT_BLINK_COUNT, ATTACK_UNIT_BLINK_COLOR);

        UnitSpeech speech = this.unitSpeech;
        Unit unit = damaged == null ? null : damaged.findUnit();

        if ((speech != null ? speech.isAlertCoolingDown() : frame < this.alertCooldownEnd) || unit != null && unit.getAlertMark() != 0) {
            return;
        }

        ClientCamera camera = this.requireSession().getCamera();
        float left = camera.screenToWorldX(this.gameViewport.getGameLeft()) - ATTACK_ALERT_CAMERA_MARGIN;
        float right = camera.screenToWorldX(this.gameViewport.getGameRight()) + ATTACK_ALERT_CAMERA_MARGIN;
        float top = camera.getY() - ATTACK_ALERT_CAMERA_MARGIN;
        float bottom = camera.screenToWorldY(this.viewHeight) + ATTACK_ALERT_CAMERA_MARGIN;

        if (x >= left && x < right && y >= top && y < bottom) {
            return;
        }

        this.alertCooldownEnd = frame + ATTACK_ALERT_COOLDOWN_FRAMES;
        this.requireSession().getPresentation().getLocalInterfaceEffects().markAttackAlertArea(x, y);

        this.addMinimapPing(x, y, ConsoleView.ATTACK_ALERT_PING);
        this.consoleView.blinkUnit(poolIndex, ATTACK_AREA_BLINK_COUNT, ATTACK_AREA_BLINK_COLOR);

        if (this.viewJumps != null) {
            this.viewJumps.storeAlert(x, y);
        }

        if (speech != null && this.unitSpeechOutput != null && unit != null) {
            speech.requestAttackAlert(unit, this.consoleModel == null ? 0 : this.consoleModel.getRace(), this.unitSpeechOutput);
        }
    }

    /**
     * Handles a key for the in-game popups of live play: F10 opens or closes the game menu; Esc takes the page's default "Previous" /
     * "Return to Game" button; a letter presses the button whose hotkey it is. Enter or Esc takes the default button of the victory / defeat box
     * and OK on the score screen.
     *
     * @param key the key
     * @return {@code true} if the key was consumed, {@code false} otherwise
     */
    boolean handleGameMenuKey(@NotNull Key key) {
        if (this.session == null) {
            return false;
        }

        if (this.endPhase == END_BOX) {
            // The box's procedure takes -3 (Esc) and -2 (Enter, the OK button) (ScrDialog.escape / enter chain).
            OutcomeBox box = this.outcomeBox;

            if (box != null && key == Key.ESCAPE) {
                box.getDialog().escape(this::pressOutcomeBox);
            } else if (box != null && (key == Key.ENTER || key == Key.KEYPAD_ENTER)) {
                box.getDialog().enter(this::pressOutcomeBox);
            }

            return true;
        }

        GameMenu menu = this.gameMenu;

        if (menu == null) {
            return false;
        }

        if (key == Key.F10) {
            menu.toggle();

            if (menu.isOpen()) {
                this.stopTriggerSounds();
            }

            return true;
        }

        // The menu accelerators (Alt+M, Alt+H / F11, Ctrl/Alt+X, Ctrl/Alt+Q, Alt+O) are table entries of the GameAcceleratorHandler.
        if (!menu.isOpen()) {
            return false;
        }

        if (key == Key.ESCAPE) {
            this.applyMenuResult(menu.escape());
        } else if (key == Key.ENTER || key == Key.KEYPAD_ENTER) {
            this.applyMenuResult(menu.enter());
        } else {
            this.pressPopupListKey(key);
        }

        return true;
    }

    /**
     * Applies a typed character to the open game-menu page after its character-domain checks.
     *
     * @param codePoint the typed character
     * @return {@code true} if the open game-menu page accepted the character domain, {@code false} otherwise
     */
    boolean pressGameMenuCharacter(int codePoint) {
        GameMenu menu = this.gameMenu;

        if (this.session == null || menu == null || !menu.isOpen() || this.endPhase == END_BOX ||
            this.consoleView == null || !Character.isBmpCodePoint(codePoint)) {
            return false;
        }

        char key = codePoint < ASCII_CHARACTER_LIMIT ? Character.toLowerCase((char) codePoint) : (char) codePoint;

        this.applyMenuResult(menu.pressHotkey(key, this.consoleView::getControlString));

        return true;
    }

    void applyMenuResult(GameMenu.@NotNull Result result) {
        switch (result) {
            case QUIT_MISSION -> {
                if (this.session != null && !this.requireSession().isLive()) {
                    this.outcomeVictory = this.isReplayLocalPlayerVictorious();
                }

                if (this.session != null && (this.requireSession().isNetworkGame() || !this.requireSession().isLive())) {
                    this.showScoreScreen();
                } else {
                    this.endWithoutScore();
                }
            }
            case RESTART_MISSION -> {
                if (this.session != null && this.requireSession().isLive()) {
                    this.requireSession().requestRestartGame();
                }
            }
            case EXIT_PROGRAM -> this.endLiveGame();
            case OPTIONS -> this.openOptionsOverGame();
            // Pause or resume through the turn buffer; the menu page stays open.
            case PAUSE_GAME -> {
                if (this.session != null) {
                    this.requireSession().requestPause();
                }
            }
            case RESUME_GAME -> {
                if (this.session != null) {
                    this.requireSession().requestResume();
                }
            }
            case KEYSTROKE_HELP -> this.fillKeystrokeHelp();
            case TIPS -> this.showTips(false);
            case NEXT_TIP -> this.stepTip(1);
            case PREVIOUS_TIP -> this.stepTip(-1);
            case SAVE_GAME -> this.openSaveGameDialog(true);
            case LOAD_GAME -> this.openLoadGameDialog(true);
            case TIPS_AT_STARTUP -> {
                ScrDialog dialog = this.gameMenu == null ? null : this.gameMenu.getDialog();
                ScrControl box = dialog == null ? null : dialog.findControl(GameMenu.TIPS_AT_STARTUP_BOX);
                GameTips tips = this.gameTips;

                if (dialog != null && tips != null) {
                    tips.setShowAtStartup(box != null && box.isChecked());
                    this.glueState.storeTips(tips.getNumber(), tips.isShowAtStartup());
                }
            }
            default -> {
            }
        }
    }

    /**
     * Loads the localized keystroke-help rows and installs their popup list.
     */
    private void fillKeystrokeHelp() {
        GameMenu menu = this.gameMenu;
        ScrDialog dialog = menu == null ? null : menu.getDialog();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), KeystrokeHelp.LIST);

        if (control == null || this.session == null || this.consoleView == null) {
            return;
        }

        GluText table;

        try {
            table = GluText.load(this.requireSession().getResources(), this.getTextLocale(), KeystrokeHelp.TABLE);
        } catch (IOException exception) {
            this.setAssetWarning("Keystroke help: " + exception.getMessage());

            return;
        }

        // Replace the message-history list so only one list popup remains open.
        this.chatHistory.close();

        ListBox list = this.consoleView.openPopupList(dialog, control);

        list.setItems(new KeystrokeHelp(table).getRows());
        this.keystrokeHelpList = list;
    }

    /**
     * Opens startup tips for eligible unsaved single-player live games when the option is enabled, over the shown console, which draws the game
     * popups.
     */
    private void openStartupTips() {
        ClientSession current = this.session;
        GameMenu menu = this.gameMenu;

        if (current == null || !current.isLive() || current.isNetworkGame() || current.isSavedGame() || menu == null ||
            !this.options.getInterfaceSettings().isTipsShown() || !this.isConsoleShown()) {
            return;
        }

        menu.openPage(GameMenu.Page.TIPS);
        this.showTips(true);
    }

    /**
     * Opens the applicable game tip and updates its startup checkbox.
     *
     * @param missionStart whether the tips open at the mission start
     */
    private void showTips(boolean missionStart) {
        if (this.session == null) {
            return;
        }

        GameTips tips = this.gameTips;

        if (tips == null) {
            InterfaceSettings settings = this.options.getInterfaceSettings();

            tips          = new GameTips(this.requireSession().getReplay().getHeader().getEngine() != 0, settings.getTipNumber(),
                                         settings.isTipsShown());
            this.gameTips = tips;
        }

        int number = tips.open(missionStart, this.requireSession().getReplay().getHeader().getCampaignMission());
        ScrDialog dialog = this.gameMenu == null ? null : this.gameMenu.getDialog();
        ScrControl box = dialog == null ? null : dialog.findControl(GameMenu.TIPS_AT_STARTUP_BOX);

        if (box != null) {
            box.setChecked(tips.isShowAtStartup());
        }

        this.setTipText(number);
    }

    /**
     * Displays the next or previous game tip.
     *
     * @param delta the tip step, positive for the next tip and negative for the previous one
     */
    private void stepTip(int delta) {
        GameTips tips = this.gameTips;

        if (tips != null) {
            this.setTipText(tips.step(delta));
        }
    }

    /**
     * Sets the numbered tip, selects a fitting font and persists its number and startup choice.
     *
     * @param number the tip number
     */
    private void setTipText(int number) {
        GameMenu menu = this.gameMenu;
        ScrDialog dialog = menu == null ? null : menu.getDialog();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), GameMenu.TIP_TEXT);

        if (control == null || this.session == null || this.consoleView == null) {
            return;
        }

        String text;

        try {
            text = GluText.load(this.requireSession().getResources(), this.getTextLocale(), TIPS_TABLE).getByNumber(number);
        } catch (IOException exception) {
            this.setAssetWarning("Tips: " + exception.getMessage());
            text = "";
        }

        ScrControl tip = dialog.requireControl(control);

        tip.setReplacedText(text);

        boolean fits = this.consoleView.isPopupTextFitting(control, text, InterfaceFonts.BIG);

        tip.setFontSlot(fits ? InterfaceFonts.BIG : InterfaceFonts.NORMAL);

        GameTips tips = this.gameTips;

        if (tips != null) {
            this.glueState.storeTips(tips.getNumber(), tips.isShowAtStartup());
        }
    }

    /**
     * Creates a {@link GameMenu.Context} instance that reads the running live game.
     *
     * @return the created {@link GameMenu.Context} instance
     */
    private GameMenu.@NotNull Context createMenuContext() {
        return new GameMenu.Context() {
            /**
             * @return {@code true} if the game is paused, {@code false} otherwise
             */
            @Override
            public boolean isPaused() {
                return Main.this.session != null && Main.this.requireSession().isGamePaused();
            }

            /**
             * @return {@code true} if the local player's record is a human (type {@code 2}), {@code false} otherwise
             */
            @Override
            public boolean isLocalPlayerHuman() {
                LiveGame live = this.getLiveGame();

                return live != null && !live.isLocalObserver();
            }

            /**
             * @return {@code true} if the local player is the first active player of the game, {@code false} otherwise
             */
            @Override
            public boolean isLocalPlayerFirst() {
                LiveGame live = this.getLiveGame();

                return live != null && live.isLocalPlayerFirst();
            }

            /**
             * @return {@code true} if the local player is an observer, {@code false} otherwise
             */
            @Override
            public boolean isLocalPlayerObserver() {
                LiveGame live = this.getLiveGame();

                return live != null && live.isLocalObserver();
            }

            /**
             * @return {@code true} if the local player's outcome is victory ({@code 3}), {@code false} otherwise
             */
            @Override
            public boolean isLocalPlayerVictorious() {
                LiveGame live = this.getLiveGame();

                return live != null && live.getLocalOutcome() == TriggerPlayerResults.VICTORY;
            }

            /**
             * @return {@code true} if the game page permits Save Game, {@code false} otherwise
             */
            @Override
            public boolean isSaveGameShown() {
                return Main.this.session != null && Main.this.requireSession().isSaveGameShown();
            }

            /**
             * @return {@code true} if the game's pause rule lets the local player pause, {@code false} otherwise
             */
            @Override
            public boolean canLocalPlayerPause() {
                LiveGame live = this.getLiveGame();

                return live != null && live.canPause(live.getLocalPlayer());
            }

            private @Nullable LiveGame getLiveGame() {
                return Main.this.session == null ? null : Main.this.requireSession().getLiveGame();
            }
        };
    }

    /**
     * @return the network actions of the local player of a live network game, which the waiting dialog's controls run
     */
    @NotNull ScrNetworkRequester getNetworkRequester() {
        return this.networkRequester;
    }

    /**
     * Applies a game menu result of the network requester ({@link ScrNetworkRequester#leaveGame()}) to a running live network game.
     *
     * @param result the game menu result
     */
    private void applyNetworkMenuResult(GameMenu.@NotNull Result result) {
        if (this.session != null && this.requireSession().isLive() && this.requireSession().isNetworkGame()) {
            this.applyMenuResult(result);
        }
    }

    /**
     * Presses the waiting dialog's Drop Players for the running game ({@link ClientSession#dropWaitingPlayers()}).
     */
    private void dropWaitingPlayers() {
        if (this.session != null) {
            this.requireSession().dropWaitingPlayers();
        }
    }

    /**
     * Sends a staged network latency after popups close.
     */
    private void sendStagedLatency() {
        if (this.session == null || this.pendingLatency == NO_LATENCY || !this.getGluePopupLayers().isEmpty()) {
            return;
        }

        if (this.requireSession().isLive() && this.requireSession().isNetworkGame()) {
            this.requireSession().requestLatency(this.pendingLatency);
        }

        this.pendingLatency = NO_LATENCY;
    }

    /**
     * Presents a latency setting.
     * <p>
     * An executed Latency command names its sender ({@code strFIRSTLATENCY_s}, {@code _s-1}, {@code _s-2}) in a game message, unless it was silent.
     *
     * @param notice the latency setting
     */
    @Override
    public void presentLatencyNotice(@NotNull LatencyNotice notice) {
        if (this.consoleView == null) {
            return;
        }

        String name = notice.getSlot() < 0 ? "" : this.getPlayerName(notice.getSlot());
        String format = this.consoleView.getNetworkText(LATENCY_MESSAGES.get(notice.getLatency()));
        String text = String.format(Locale.ROOT, format, name);

        this.requireSession().getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(text.getBytes(StandardCharsets.UTF_8), 0);
    }

    /**
     * Presents a pause or resume.
     * <p>
     * Applies the pause palette and names the player in a game message, in the text a game plugin gives or the native one.
     *
     * @param notice the pause or resume
     */
    @Override
    public void presentPauseNotice(@NotNull PauseNotice notice) {
        if (this.renderer != null) {
            this.renderer.setPaletteGrayscale(notice.isPaused());
        }

        if (this.consoleView == null) {
            return;
        }

        String name = notice.getSlot() < 0 ? "" : this.getPlayerName(notice.getSlot());
        String text = findPauseNoticeText(this.requireSession().getView().getPlugins(), notice, name,
                                          GameLocaleUtils.toLocale(this.requireSession().getLocale()));

        if (text == null) {
            text = notice.isPaused() ? String.format(Locale.ROOT, this.consoleView.getNetworkText(PAUSED_TEXT), name, notice.getPausesLeft())
                                     : String.format(Locale.ROOT, this.consoleView.getNetworkText(RESUMED_TEXT), name);
        }

        this.requireSession().getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(text.getBytes(StandardCharsets.UTF_8), 0);
    }

    /**
     * Opens the running network game chat history in its popup list.
     */
    void openChatHistory() {
        ClientSession current = this.session;
        GameMenu menu = this.gameMenu;

        if (current == null || !current.isLive() || !current.isNetworkGame() || menu == null || this.consoleView == null ||
            this.endPhase != END_NONE) {
            return;
        }

        menu.openPage(GameMenu.Page.CHAT_HISTORY);

        ScrDialog dialog = menu.getDialog();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), CHAT_HISTORY_LIST);

        if (control == null) {
            return;
        }

        ListBox list = this.consoleView.openPopupList(dialog, control);

        this.keystrokeHelpList = null;
        this.chatHistory.open(list, text -> this.requireConsoleView().measurePopupText(control, text), this.consoleView.getPopupListRows(list));
    }

    /**
     * Routes a supported navigation key to the active history or help list.
     *
     * @param key the key
     */
    private void pressPopupListKey(@NotNull Key key) {
        ListBox list = this.chatHistory.getList() != null ? this.chatHistory.getList() : this.keystrokeHelpList;

        if (list == null || this.consoleView == null) {
            return;
        }

        UiKey move = switch (key) {
            case PAGE_UP, PAGE_DOWN, END, HOME, UP, DOWN -> UiKey.find(key);
            default -> null;
        };

        if (move != null) {
            this.consoleView.pressPopupListKey(list, move);
        }
    }

    /**
     * Scrolls the open chat-history list using a wheel notch.
     *
     * @param down whether the notch scrolls down
     * @return {@code true} if the open chat-history list was scrolled, {@code false} otherwise
     */
    boolean scrollChatHistory(boolean down) {
        ListBox list = this.chatHistory.getList();

        if (list == null || this.consoleView == null) {
            return false;
        }

        this.consoleView.scrollPopupList(list, true, down);

        return true;
    }

    /**
     * Opens a game-menu page directly and stops the running trigger sounds.
     *
     * @param page the game-menu page
     */
    void openGameMenuPage(GameMenu.@NotNull Page page) {
        GameMenu menu = this.gameMenu;

        if (this.session == null || menu == null || this.endPhase != END_NONE) {
            return;
        }

        menu.openPage(page);
        this.stopTriggerSounds();
    }

    /**
     * Opens an eligible live save dialog over the game and reopens its menu after cancellation when requested.
     *
     * @param fromMenu whether the game menu opened the dialog
     */
    void openSaveGameDialog(boolean fromMenu) {
        ClientSession game = this.session;
        Path directory = game == null ? null : game.getSaveDirectory();

        if (game == null || directory == null || this.endPhase != END_NONE || !game.canOpenSaveDialog(this.getSceneTime())) {
            return;
        }

        String extension = game.getSaveGameKind().getExtension();

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        if (!this.openGlueOverGame()) {
            return;
        }

        this.glueState.showSaveGame(new GlueSavePopup.Target() {
            /**
             * @return the folder the dialog lists and writes into
             */
            @Override
            public @NotNull Path getDirectory() {
                return directory;
            }

            /**
             * @return the file name extension with its dot
             */
            @Override
            public @NotNull String getExtension() {
                return extension;
            }

            /**
             * @return {@code true} if the dialog saves the score screen's replay, {@code false} otherwise
             */
            @Override
            public boolean isReplay() {
                return false;
            }

            /**
             * Saves under a name: writes the replay into {@link #getDirectory()}, or sends the Save Game command whose execution writes the game.
             *
             * @param name the name the dialog read from its name box: the bytes cut to a saved game name buffer, without trailing spaces and without terminator
             * @return {@code true} if the save was written or sent, {@code false} otherwise
             */
            @Override
            public boolean save(byte @NotNull [] name) {
                game.requestSaveGame(name, Main.this.getSceneTime());

                return true;
            }
        }, this.consoleModel == null ? 0 : this.consoleModel.getRace(), saved -> this.returnToGameMenu(fromMenu && !saved));
    }

    /**
     * Opens an eligible saved-game load dialog over the game and reopens its menu after cancellation when requested.
     *
     * @param fromMenu whether the game menu opened the dialog
     */
    void openLoadGameDialog(boolean fromMenu) {
        ClientSession game = this.session;
        Path directory = game == null ? null : game.getSaveDirectory();

        if (game == null || directory == null || this.endPhase != END_NONE || !game.canOpenLoadDialog()) {
            return;
        }

        String extension = game.getSaveGameKind().getExtension();

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        if (!this.openGlueOverGame()) {
            return;
        }

        this.glueState.showLoadGame(new GlueLoadPopup.Source() {
            /**
             * @return the folder the dialog lists
             */
            @Override
            public @NotNull Path getDirectory() {
                return directory;
            }

            /**
             * @return the file name extension with its dot
             */
            @Override
            public @NotNull String getExtension() {
                return extension;
            }

            /**
             * Loads a saved game: sends the Load Game command in a game, or starts the game from the glue.
             *
             * @param file the picked file, in {@link #getDirectory()}
             */
            @Override
            public void load(@NotNull Path file) {
                game.requestLoadGame(file);
            }
        }, this.consoleModel == null ? 0 : this.consoleModel.getRace(), loaded -> this.returnToGameMenu(fromMenu && !loaded));
    }

    /**
     * Pans a restored session to its saved screen position.
     *
     * @param restored the restored session
     */
    private void showSavedScreen(@NotNull ClientSession restored) {
        LocalView view = restored.getPresentation().getInterfaceLink().getLocalView();

        this.createPlayViewCamera(restored).moveTo(view.getScreenX(), view.getScreenY());
    }

    /**
     * Presents save failures and stages a requested saved-game load after saving the current live replay.
     *
     * @return {@code true} if a saved-game load was staged, {@code false} otherwise
     */
    private boolean updateSavedGameCommands() {
        ClientSession game = this.session;

        if (game == null) {
            return false;
        }

        String failure = game.takeSaveFailure();

        if (failure != null && this.consoleView != null) {
            game.getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(
                    this.consoleView.getNetworkText(failure).getBytes(StandardCharsets.UTF_8), 0
            );
        }

        Path load = game.takeRequestedLoad();

        if (load == null) {
            return false;
        }

        GlueGameRequest played = this.sessionGlueRequest;
        String player = played != null ? played.getPlayerName() : game.getLiveGame() == null ? "" : game.getLiveGame().getSetup().getHumanName();
        boolean expansion = game.getLiveGame() != null && game.getLiveGame().getSetup().isExpansion();
        int mission = game.getLiveGame() == null ? 0 : game.getLiveGame().getSetup().getCampaignMission();

        LOGGER.info("LOAD GAME: " + load);

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        this.stopTriggerSounds();
        this.replayWriter.saveAtEnd(this.session);

        GlueGameRequest request = GlueGameRequest.createSavedGame(load, player, expansion, mission);

        this.glueRequest        = request;
        this.sessionGlueRequest = request;
        this.pendingReplay      = load;
        this.playing            = false;

        return true;
    }

    /**
     * Starts the live game that a Restart Game command ended again with the same request: the glue's game, or the game of the launch options.
     * The ended game's replay is saved first; a game without either request ends as Quit Mission does.
     */
    private void restartLiveGame() {
        GlueGameRequest played = this.sessionGlueRequest;
        ClientOptions.Melee melee = this.options.getMelee();
        Path restarted = played != null ? getSessionPath(played) : melee != null ? melee.getMap() : null;

        if (restarted == null) {
            this.endWithoutScore();

            return;
        }

        LOGGER.info("RESTART GAME: " + restarted);

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        this.stopTriggerSounds();
        this.replayWriter.saveAtEnd(this.session);

        this.glueRequest   = played;
        this.pendingReplay = restarted;
        this.playing       = false;
    }

    /**
     * Reopens the game page when requested and the running game still allows it.
     *
     * @param reopen whether the game page is requested
     */
    private void returnToGameMenu(boolean reopen) {
        if (reopen && this.session != null && this.gameMenu != null && this.endPhase == END_NONE) {
            this.gameMenu.openPage(GameMenu.Page.GAME);
        }
    }

    /**
     * Closes the game menu and opens the glue options popup over the running game.
     */
    void openOptionsOverGame() {
        if (this.session == null || this.endPhase != END_NONE) {
            return;
        }

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        if (this.openGlueOverGame()) {
            this.glueState.showOptions();
        }
    }

    /**
     * Applies an edit operation of the popup accelerator table to the focused edit of the open popup: the menus' popup over the game; the in-game
     * popups (game menu pages, outcome box) have no edit.
     *
     * @param operation the edit operation
     */
    void applyPopupEditOperation(@NotNull TextEditOperation operation) {
        if (this.isGluePopupOverGame()) {
            this.glueState.applyEditOperation(operation);
        }
    }

    /**
     * Toggles the persisted pointer-confinement setting while the window is not fullscreen.
     */
    void toggleMouseConfine() {
        if (this.isFullScreen()) {
            return;
        }

        LOGGER.debug("UI MOUSE CONFINE: " + (this.glueState.toggleMouseConfine() ? "on" : "off"));
    }

    /**
     * Toggles the persisted display of turns per second during a network game.
     */
    void toggleShowTurnRate() {
        if (this.session == null || !this.requireSession().isNetworkGame()) {
            return;
        }

        LOGGER.debug("UI SHOW TURN RATE: " + (this.glueState.toggleShowTurnRate() ? "on" : "off"));
    }

    /**
     * Toggles the persisted frame-rate display.
     */
    void toggleShowFrameRate() {
        LOGGER.debug("UI SHOW FPS: " + (this.glueState.toggleShowFrameRate() ? "on" : "off"));
    }

    /**
     * Toggles the persisted music setting.
     */
    void toggleMusicSetting() {
        LOGGER.debug("UI MUSIC: " + (this.glueState.toggleMusicEnabled() ? "on" : "off"));
    }

    /**
     * Toggles the persisted sound-effect setting.
     */
    void toggleSoundEffectsSetting() {
        LOGGER.debug("UI SOUND EFFECTS: " + (this.glueState.toggleSoundEffectsEnabled() ? "on" : "off"));
    }

    /**
     * Resets the camera zoom around the center of the game view, unless the game's plugins block the zoom ({@link #isCameraInputBlocked}).
     */
    void resetZoom() {
        if (this.session == null || this.isCameraInputBlocked(ScrCameraInput.ZOOM)) {
            return;
        }

        ClientCamera camera = this.requireSession().getCamera();

        camera.zoomAt(1f / camera.getZoom(),
                      (this.gameViewport.getGameLeft() + this.gameViewport.getGameRight()) * CENTER_FRACTION, this.viewHeight * CENTER_FRACTION);
    }

    /**
     * Toggles the leaderboard player rows.
     */
    void toggleLeaderboardPlayers() {
        if (this.consoleView != null) {
            this.consoleView.toggleLeaderboardPlayers();
        }
    }

    /**
     * Stores the view position in a camera slot.
     *
     * @param slot the slot from {@code 0} through {@code 2}
     */
    void storeView(int slot) {
        if (this.viewJumps != null) {
            this.viewJumps.saveSlot(slot);
        }
    }

    /**
     * Jumps to the view stored in the requested camera-jump slot.
     *
     * @param slot the camera-jump slot
     */
    void recallView(int slot) {
        if (this.viewJumps != null) {
            this.viewJumps.jumpToSlot(slot);
        }
    }

    /**
     * Applies a changed configured speed to a live single-player game.
     */
    private void applyGameSpeedOption() {
        int speed = this.options.getGameSpeed();

        if (speed == this.appliedGameSpeedOption) {
            return;
        }

        this.appliedGameSpeedOption = speed;

        if (this.session != null && this.requireSession().isLive() && !this.requireSession().isNetworkGame()) {
            this.requireSession().applyGameSpeedSetting(speed);
        }
    }

    /**
     * Presents the outcome screen of the local player, once the tick that made it due is confirmed.
     * <p>
     * The live game retains the first outcome ({@link LiveGame#retainOutcome}), whose box opens once ({@link #updateOutcome()}).
     *
     * @param outcome the outcome screen ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN})
     */
    @Override
    public void presentOutcome(int outcome) {
        LiveGame live = this.requireSession().getLiveGame();

        if (live == null) {
            return;
        }

        live.retainOutcome(outcome);
        this.updateOutcome();
    }

    /**
     * Opens a known live outcome once and arms the defeat-box close timer when needed.
     */
    private void updateOutcome() {
        ClientSession current = this.session;

        if (current == null || !current.isLive() || this.endPhase != END_NONE || this.outcomeDone || current.getLiveOutcome() == 0) {
            return;
        }

        int outcome = current.getLiveOutcome();
        boolean draw = outcome == TriggerPlayerResults.DRAW;

        this.openOutcomeBox(current, outcome == TriggerPlayerResults.VICTORY || draw, draw, false);
    }

    /**
     * Opens the outcome box of a network game the local player left ({@link GameEnd#LEFT_NETWORK}) once, with the disconnected text, unless an
     * outcome box is open already.
     */
    private void openDisconnectedBox() {
        ClientSession current = this.session;

        if (current == null || !current.isLive() || this.endPhase != END_NONE) {
            return;
        }

        LOGGER.info("LIVE LEFT NETWORK: " + current.getLocalDeparture());
        this.openOutcomeBox(current, DISCONNECTED_BOX_VICTORY, false, true);
    }

    /**
     * Opens the victory or defeat box of a live game and arms the defeat-box close timer.
     *
     * @param current      the live session
     * @param victory      whether to open the victory box instead of the defeat box
     * @param draw         whether the local result is a draw
     * @param disconnected whether the game ended because the local player is no longer in the network session
     */
    private void openOutcomeBox(@NotNull ClientSession current, boolean victory, boolean draw, boolean disconnected) {
        this.outcomeVictory = victory;

        try {
            this.outcomeBox = OutcomeBox.open(current.getResources(),
                                              victory, draw,
                                              current.isNetworkGame(), disconnected,
                                              this.consoleView == null ? key -> "" : this.consoleView::getControlString);
        } catch (IOException exception) {
            this.setAssetWarning("Outcome box: " + exception.getMessage());
            this.outcomeBox = null;
        }

        this.endPhase = END_BOX;

        if (!this.outcomeVictory && this.outcomeBox != null) {
            OutcomeBox box = this.outcomeBox;
            ClientContext client = this.clientContext;

            if (client != null) {
                client.getTimers().arm(box, OUTCOME_CLOSE_TIMER, OutcomeBox.DEFEAT_CLOSE_MILLISECONDS, (int) this.getSceneTime(), now -> {
                    client.getTimers().killAll(box);

                    if (this.endPhase == END_BOX && this.outcomeBox == box) {
                        this.showScoreScreen();
                    }
                });
            }
        }

        this.stopTriggerSounds();

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }
    }

    /**
     * Runs a released control of the victory or defeat box ({@link OutcomeBox#press}).
     *
     * @param control the released control
     * @return {@code true} if the box took the control, {@code false} otherwise
     */
    boolean pressOutcomeBox(int control) {
        OutcomeBox box = this.outcomeBox;

        if (box == null || this.endPhase != END_BOX) {
            return false;
        }

        switch (box.press(control)) {
            case END_GAME -> this.showScoreScreen();
            case CONTINUE_PLAYING -> {
                if (this.consoleView != null && this.session != null) {
                    this.requireSession().getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(
                            this.consoleView.getNetworkText(OutcomeBox.CONTINUE_WARNING).getBytes(StandardCharsets.UTF_8), 0
                    );
                }

                if (this.clientContext != null) {
                    this.clientContext.getTimers().killAll(box);
                }

                this.outcomeBox  = null;
                this.outcomeDone = true;
                this.endPhase    = END_NONE;
            }
            default -> {
                return false;
            }
        }

        return true;
    }

    /**
     * Saves and closes a single-player game and returns to the glue without a score screen.
     */
    private void endWithoutScore() {
        this.endWithoutScore(null);
    }

    /**
     * Saves and closes a single-player game and returns to the glue without a score screen, at the ready room of a campaign mission when one was
     * chosen.
     *
     * @param chosenMission the campaign mission the glue opens ({@link GlueResume#withChosenMission}), or {@code null} for none
     */
    private void endWithoutScore(CampaignEpisodes.@Nullable Entry chosenMission) {
        if (this.session == null) {
            return;
        }

        if (this.options.isHidden() && !this.isInputScripted()) {
            this.endLiveGame();

            return;
        }

        this.stopTriggerSounds();
        this.replayWriter.saveAtEnd(this.session);
        this.returnToGlue(GlueResume.createAfterGame(this.sessionGlueRequest, false).withChosenMission(chosenMission));
    }

    /**
     * Applies a typed single-player line that is no cheat while {@link GameCheats#OPHELIA} is set: a line that chooses a campaign mission
     * ({@link CampaignEpisodes#findTypedMission}) ends the game without a score screen, and the glue opens the mission's ready room.
     *
     * @param line the typed line
     */
    void chooseTypedMission(@NotNull String line) {
        CampaignEpisodes.Entry mission = CampaignEpisodes.findTypedMission(line);

        if (mission != null) {
            this.endWithoutScore(mission);
        }
    }

    /**
     * Applies the music-only cheat in a game of a Zerg console: unless the Radio Free Zerg track is the current track, the cheat-on message and
     * that track; otherwise the cheat-off message and the first Zerg track.
     */
    void switchRadioFreeZerg() {
        if (this.clientContext == null || this.session == null || this.consoleModel == null || this.consoleModel.getRace() != ScrRaceIds.ZERG) {
            return;
        }

        Music music = this.clientContext.getMusic();
        boolean radio = music.getTrack() != Music.RADIO_FREE_ZERG_TRACK;

        this.requireSession().getPresentation().getInterfaceLink().getMessageLines().writeCheatChange(MessageLines.NO_SENDER_SLOT, radio);
        music.play(radio ? Music.RADIO_FREE_ZERG_TRACK : Music.FIRST_ZERG_TRACK);
    }

    /**
     * Collects score data, saves the replay and closes the session before returning to the glue score flow.
     */
    void showScoreScreen() {
        if (this.session == null) {
            return;
        }

        // A hidden smoke run ends with its game; a scripted hidden run goes on to the score screen as a player would.
        if (this.options.isHidden() && !this.isInputScripted()) {
            this.endLiveGame();

            return;
        }

        String[] names = new String[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        List<ReplayHeader.ReplayPlayer> headerPlayers = this.requireSession().getReplay().getHeader().getPlayers();

        for (int index = 0; index < headerPlayers.size() && index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            names[index] = this.requireSession().getReplay().getPlayerNames().get(index);
        }

        GluText glueText = this.consoleView == null ? null : this.consoleView.getGluText();
        int lastFrame = (int) Math.max(0, this.requireSession().getLastCompletedFrame());
        long seconds = Integer.toUnsignedLong(TimerTextUtils.calculateElapsedSeconds(lastFrame, GameSpeed.FASTEST_DURATION));

        boolean victory = this.outcomeVictory;
        boolean multiplayer = this.requireSession().isNetworkGame();

        String computerName = multiplayer && this.consoleView != null ? this.consoleView.getNetworkText("strCOMPUTER")
                                                                      : glueText == null ? "Computer" : glueText.get("slotCOMPUTER");
        String[] scoreNames = names.clone();

        if (!multiplayer) {
            for (int slot = 0; slot < scoreNames.length; slot++) {
                Player record = this.requireSession().getView().getPlayerTable().getPlayer(slot);

                if (record != null && (record.getType() == PlayerTypes.COMPUTER || record.getType() == PlayerTypes.COMPUTER_LEFT)) {
                    scoreNames[slot] = computerName;
                }
            }
        }

        ScoreScreen score = new ScoreScreen(this.requireSession().getView(),
                                            scoreNames,
                                            computerName,
                                            multiplayer,
                                            this.getScoreForceNames(),
                                            this.getScoreLocalPlayer(),
                                            victory,
                                            this.consoleModel == null ? TERRAN_RACE : this.consoleModel.getRace(),
                                            seconds);

        score.setActionsPerMinute(this.computeScoreActionsPerMinute(seconds * MILLISECONDS_PER_SECOND));
        score.setMapForceNames(this.getMapForceNames());

        boolean replayRecorded = !this.requireSession().isLive() || this.requireSession().isReplayRecorded();

        score.setReplaySavingAllowed(!this.replayWriter.isCampaignGame() && !this.sessionClassicLimits && replayRecorded);
        this.sessionClassicLimits = false;
        this.stopTriggerSounds();
        this.replayWriter.saveAtEnd(this.session);

        // A live game whose replay is not recorded has no replay to watch or copy.
        Path written = !replayRecorded ? null
                                       : this.requireSession().isLive() ? this.replayWriter.getLastWritten() : this.requireSession().getReplayPath();

        if (multiplayer && !this.replayWriter.isCampaignGame() && written != null && Files.isRegularFile(written)) {
            score.setWatchedReplay(written);
        }

        this.returnToGlue(GlueResume.createAfterGame(this.sessionGlueRequest, victory)
                                    .withScore(score, new GlueResume.ReplaySaver() {
                                        /**
                                         * Returns the folder the dialog lists and writes into.
                                         * <p>
                                         * A replay saver returns the replay folder the Save Replay dialog lists and writes into.
                                         *
                                         * @return the folder the dialog lists and writes into
                                         */
                                        @Override
                                        public @NotNull Path getDirectory() {
                                            return Main.this.replayWriter.getReplayDirectory();
                                        }

                                        /**
                                         * Saves under a name: writes the replay into {@link #getDirectory()}, or sends the Save Game command whose
                                         * execution writes the game.
                                         * <p>
                                         * A replay saver writes the game's replay into {@link #getDirectory()}.
                                         *
                                         * @param name the name the dialog read from its name box: the bytes cut to a saved game name buffer, without trailing spaces and without terminator
                                         * @return {@code true} if the save was written or sent, {@code false} otherwise
                                         */
                                        @Override
                                        public boolean save(byte @NotNull [] name) {
                                            String fileName = FileNameUtils.readFileName(name);

                                            if (fileName == null) {
                                                return false;
                                            }

                                            Path target = this.getDirectory().resolve(fileName + this.getExtension());

                                            return ReplayAutosave.saveCopy(written, target);
                                        }
                                    })
                                    .withNextScenario(multiplayer ? null : this.getNextScenario()));
    }

    /**
     * Returns the APM of each slot for the score screen from the recorded commands of the live game.
     *
     * @param elapsedMilliseconds the game time
     * @return the APM of each slot
     */
    private int @NotNull [] computeScoreActionsPerMinute(long elapsedMilliseconds) {
        return ScoreScreen.computeActionsPerMinute(this.requireSession().getReplay().getCommands(), this.createCommandIssuerSlots(),
                                                   elapsedMilliseconds);
    }

    /**
     * Creates the slot of every command issuer byte of the session's game: the record index its commands act in
     * ({@link ReplayCommandIssuer#resolve}), {@code -1} for an issuer that resolves to no record.
     *
     * @return the record slot of every issuer byte, {@code -1} for an issuer that resolves to no record
     */
    private int @NotNull [] createCommandIssuerSlots() {
        int[] slots = new int[REPLAY_PLAYER_ID_COUNT];

        for (int issuer = 0; issuer < REPLAY_PLAYER_ID_COUNT; issuer++) {
            ReplayCommandIssuer resolution = this.requireSession().resolveCommandIssuer(issuer);

            slots[issuer] = resolution.getStatus() == ReplayCommandIssuer.Status.RESOLVED ? resolution.getRecordIndex() : -1;
        }

        return slots;
    }

    /**
     * Draws the live game's popups: the game menu page, the victory / defeat box, or the score screen.
     *
     * @throws IOException if a popup image cannot be loaded
     */
    private void drawGamePopups() throws IOException {
        if (this.session == null || this.consoleView == null) {
            return;
        }

        GameMenu menu = this.gameMenu;

        if (menu != null) {
            menu.refresh(this.menuContext, this.consoleView::getControlString);
        }

        if (this.chatHistory.getList() != null && (menu == null || menu.getPage() != GameMenu.Page.CHAT_HISTORY)) {
            this.chatHistory.close();
            this.consoleView.closePopupList();
        }

        this.chatHistory.update();

        if (this.keystrokeHelpList != null && (menu == null || menu.getPage() != GameMenu.Page.KEYSTROKE_HELP)) {
            this.keystrokeHelpList = null;
            this.consoleView.closePopupList();
        }

        if (this.endPhase != END_BOX && menu != null && menu.getPage() == GameMenu.Page.OBJECTIVES && menu.getDialog() != null) {
            // Objectives text (control 2): the local player's mission objectives map string.
            ScrTriggerContext context = this.requireSession().getView().getTriggerContext();
            int index = context == null ? 0 : context.getMissionObjectivesStringIndex(this.requireSession().getLocalPlayer());

            ScrControl objectives = menu.getDialog().findControl(OBJECTIVES_TEXT_CONTROL);

            if (objectives != null) {
                String text = ShownTextUtils.presentMapText(this.textPresenter, this.requireSession().getMapString(index),
                                                            GameLocaleUtils.toLocale(this.requireSession().getLocale()));

                objectives.setReplacedText(StatText.stripColors(text));
            }
        }

        ScrDialog dialog = this.getOpenGamePopup();

        if (dialog != null) {
            this.consoleView.drawPopup(dialog);
        }

        NetworkWaitDialog wait = this.networkWaitDialog;

        if (wait != null) {
            List<String> waitingLines = NetworkWaitDialog.describePlayers(this.requireSession().getNetworkWaitingPlayers(),
                                                                          this.requireSession().getView().getPlugins(),
                                                                          GameLocaleUtils.toLocale(this.requireSession().getLocale()));

            wait.update(this.requireSession().getNetworkWaitCountdown(), this.requireSession().canDropNetworkWaitingPlayers(), waitingLines,
                        this.requireSession().getPresentation().getInterfaceLink().getLocalInterface(),
                        (int) this.getSceneTime());

            if (wait.getOpenDialog() != null) {
                this.consoleView.drawPopup(wait.getOpenDialog());
            }
        }
    }

    /**
     * Debounces a change between windowed mode and the last applied fullscreen mode.
     */
    private void toggleWindowMode() {
        long now = this.getSceneTime();

        if (now - this.windowModeTime < WINDOW_MODE_DEBOUNCE_MILLISECONDS || this.options.isHidden()) {
            return;
        }

        this.windowModeTime = now;
        this.glueState.setWindowMode(this.isFullScreen() ? GraphicsSettings.WINDOWED : this.fullscreenMode);
    }

    /**
     * Applies a changed display mode while retaining the previous window bounds ({@link HostWindow#setDisplayMode}) and selected fullscreen mode.
     */
    private void applyWindowMode() {
        int mode = this.options.isHidden() ? GraphicsSettings.WINDOWED : this.options.getGraphicsSettings().getWindowMode();
        DisplayMode displayMode = toDisplayMode(mode);
        HostWindow current = this.requireHostWindow();

        if (displayMode == current.getDisplayMode()) {
            return;
        }

        if (mode != GraphicsSettings.WINDOWED) {
            this.fullscreenMode = mode;
        }

        SceneClient client = this.sceneClient;

        if (client != null) {
            client.getDisplay().setDisplayMode(displayMode);
        }
    }

    /**
     * Handles the live keys that are no accelerator table entry ({@link GameAcceleratorHandler} runs those first): Esc cancels targeting and
     * placement or skips transmissions, Space jumps to the last alert; the replay viewer's keys are ignored.
     *
     * @param key the key
     * @return {@code true} if the key was consumed, {@code false} otherwise
     */
    boolean handleLiveKey(@NotNull Key key) {
        if (this.session == null || !this.requireSession().isLive()) {
            return false;
        }

        return switch (key) {
            case ESCAPE -> {
                this.pressEscape();

                yield true;
            }

            case SPACE -> {
                if (this.viewJumps != null) {
                    this.viewJumps.jumpToAlert();
                }

                yield true;
            }

            // The key live play shares with the viewer: Tab (minimap terrain / colour mode).
            case TAB -> false;
            // Every other key ends here in live play.
            default -> true;
        };
    }

    /**
     * Cancels targeting or placement; otherwise skips the current transmissions.
     */
    void pressEscape() {
        boolean targetingOrPlacing = this.worldInterface != null &&
                                     (this.worldInterface.getPlacementType() >= 0 ||
                                      this.consoleModel != null && this.consoleModel.getMode().isTargeting());

        if (targetingOrPlacing) {
            this.worldInterface.cancelMode();
        } else {
            this.skipTransmissions();
        }
    }

    /**
     * Resets the interface state of the client that belongs to one game, at the session start, as the game's interface initialization does: nothing
     * of the previous game (a scroll, a timer, a mode, a menu) carries into the next.
     */
    private void resetGameInterfaceState() {
        this.transmissionTimer.cancel();

        // The Center View scroll belongs to the game's interface: a scroll of the previous game does not carry into this one.
        this.cameraDriver.reset();

        this.unitSpeech       = null;
        this.unitSpeechOutput = null;
        this.alertCooldownEnd = 0;
        this.triggerSounds.clear();

        this.chatModeByte = 0;
        this.chatWasOpen  = false;

        // The previous game's menu and outcome box.
        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        this.gameMenu          = null;
        this.networkWaitDialog = null;
        this.outcomeBox        = null;
        this.outcomeDone       = false;
        this.outcomeVictory    = false;
        this.endPhase          = END_NONE;
        this.liveStopMessage   = null;
        this.gameClientState.resetGameInterface();
    }

    /**
     * Closes the running session and its interface; the glue draws the window again.
     */
    private void closeSessionForGlue() {
        // Every way back to the glue ends the game; a game that ended without its score (a stop, a fatal box) still writes its replay once.
        this.replayWriter.saveAtEnd(this.session);

        if (this.gameMenu != null) {
            this.gameMenu.close();
        }

        this.gameMenu          = null;
        this.networkWaitDialog = null;
        this.outcomeBox        = null;
        this.endPhase          = END_NONE;
        this.playing           = false;
        this.closeConsole();

        ClientSession finishedSession = this.session;

        if (finishedSession != null) {
            this.closeFinishedSession(finishedSession);
        }

        this.session = null;

        if (this.clientContext != null) {
            this.clientContext.getMusic().fadeOut();
        }
    }

    /**
     * Closes the running session after handing its random state to the client's global random.
     *
     * @param finishedSession the running session
     */
    private void closeFinishedSession(@NotNull ClientSession finishedSession) {
        if (this.clientContext != null) {
            this.clientContext.getGlobalRandom().setState(finishedSession.getView().getRandomState());
            this.clientContext.setCheatFlags(finishedSession.getView().getCheatFlags());
        }

        finishedSession.close();
    }

    /**
     * Hands the glue the state it resumes with and closes the running session; the glue draws the window again.
     *
     * @param resume the glue state after the game
     */
    private void returnToGlue(@NotNull GlueResume resume) {
        this.glueState.setResume(resume);
        this.sessionGlueRequest = null;
        this.closeSessionForGlue();
    }

    private void endLiveGame() {
        this.stopTriggerSounds();
        this.replayWriter.saveAtEnd(this.session);
        this.requestWindowClose();
    }

    /**
     * Draws the mode prompt or the open chat box above the console, while the console is drawn ({@link #isConsoleDrawn}).
     */
    private void drawPrompt() {
        ChatPrompt prompt = this.gameClientState.getChatPrompt();
        EditText line = prompt.getText();
        String modePrompt = this.getModePromptKey();

        if (line == null && this.chatModeByte == 0 && modePrompt != null && this.session != null && this.requireSession().isLive() &&
            this.isConsoleDrawn()) {
            // Targeting / placement: the text-box dialog's status control 6, shown while the chat box is closed.
            try {
                this.requireConsoleView().drawModePrompt(modePrompt);
            } catch (IOException exception) {
                this.setAssetWarning("Mode prompt: " + exception.getMessage());
            }
        }

        if (line != null && this.session != null && this.isConsoleDrawn()) {
            try {
                // The caret string 04 A6 01 at the caret, blinking with the 500 ms edit timer.
                this.requireConsoleView().drawChatBox(line, prompt.getScrollMode(), this.getSceneTime());
            } catch (IOException exception) {
                this.setAssetWarning("Chat box: " + exception.getMessage());
            }
        }
    }

    /**
     * Formats a recipient or observer label and installs it for the opened chat mode.
     *
     * @param mode the opened chat mode
     */
    void showChatLabel(int mode) {
        if (this.consoleView == null) {
            return;
        }

        try {
            String label = null;

            if (mode == ChatPrompt.MODE_RECIPIENT && this.session != null && this.requireSession().isNetworkGame()) {
                this.requireSession().formatChatLabel(this.consoleView.getChatRecipientFormat());
                label = this.requireSession().getChatLabel();
            } else if (mode == ChatPrompt.MODE_OBSERVERS && this.clientContext != null) {
                TextTables text = this.clientContext.getTextTables(this.getTextLocale());

                label = text.getControl().get("textbox-6").replace("{name}", text.getGluText().get("lobbyScreen_observers"));
            }

            this.consoleView.setChatLabel(mode, label);
        } catch (IOException exception) {
            this.setAssetWarning("Chat box: " + exception.getMessage());
        }
    }

    /**
     * Receives pending network chat and plays the transmission sound when new message lines requested it.
     */
    private void receiveChat() {
        ClientSession current = this.session;

        if (current == null) {
            return;
        }

        if (current.isNetworkGame()) {
            current.receiveNetworkChat();
        }

        int sounds = current.getPresentation().getInterfaceLink().getMessageLines().takeTransmissionSounds();
        SoundTable table = this.soundTable;
        int sound = table == null || sounds == 0 ? 0 : table.getSoundId("SND_TRANSMISSION");

        if (sound != 0) {
            current.playInterfaceSound(sound, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    /**
     * Presses the command-card button of a typed character that no key press matches: punctuation, a digit or a non-ASCII character, as the
     * hotkey of the character ({@link CommandCardButtons#findHotkey}); Shift queues.
     *
     * @param codePoint the typed character
     * @return {@code true} if a command button took it, {@code false} otherwise
     */
    boolean pressCommandCharacter(int codePoint) {
        if (!this.isConsoleShown() || this.worldInterface == null || !Character.isBmpCodePoint(codePoint) || codePoint < ' ' ||
            codePoint >= 'A' && codePoint <= 'Z' || codePoint >= 'a' && codePoint <= 'z') {
            return false;
        }

        Hotkey hotkey = CommandCardButtons.findHotkey((char) codePoint);
        boolean shift = this.isWindowKeyDown(Key.LEFT_SHIFT) || this.isWindowKeyDown(Key.RIGHT_SHIFT);

        return hotkey != null && this.pressCommandHotkey(hotkey, shift);
    }

    /**
     * Presses the command-card button of a pressed key: the button whose hotkey is the key, Escape or a letter; a key with Control or Alt
     * presses none, and Shift queues.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a command button took the key, {@code false} otherwise
     */
    boolean pressCommandHotkey(@NotNull Key key, int modifiers) {
        if (!this.isConsoleShown() || this.worldInterface == null || key == Key.UNKNOWN) {
            return false;
        }

        return this.pressCommandHotkey(Hotkey.of(key, modifiers), KeyModifier.SHIFT.isIn(modifiers));
    }

    /**
     * Presses the command-card button of a hotkey, the first enabled slot that has it ({@link CommandCardButtons#findSlot}), while the command
     * buttons show.
     *
     * @param hotkey the pressed key or the typed character, with the held modifiers
     * @param queued whether the command is queued (Shift)
     * @return {@code true} if a command button took the hotkey, {@code false} otherwise
     */
    private boolean pressCommandHotkey(@NotNull Hotkey hotkey, boolean queued) {
        ConsoleLayout layout = this.requireConsoleView().getLayout();

        if (layout != null && !this.consoleView.isConsoleDialogShown(layout.getCommandButtons())) {
            return false;
        }

        int slot = this.requireWorldInterface().getCommandButtons().findSlot(hotkey);

        if (slot == CommandCardButtons.NO_SLOT) {
            return false;
        }

        // The hotkey presses the button like a mouse press; the command runs at the release 20 ms later (HotkeyPress), or at once when the key is
        // pressed again while the button is still pressed.
        HotkeyPress press = this.consoleView.getHotkeyPress();
        int activated = press.press(this.requireConsoleModel().getCommandCard()::getPressCancellations, slot, queued, this.getSceneTime());

        LOGGER.debug("UI HOTKEY: " + hotkey + " PRESSED " + slot);

        if (activated >= 0) {
            boolean releasedQueued = press.isReleasedQueued();
            CommandInput.Result commandResult = this.worldInterface.getCommandInput().pressSlot(activated, releasedQueued, true);

            LOGGER.debug("UI HOTKEY RELEASE: slot " + activated + " " + commandResult);
        }

        return true;
    }

    /**
     * Presents a notification of the message lines.
     * <p>
     * Delivers it to the chat listener ({@link GameChatTexts}) and to the message area of the console ({@link ConsoleView#getMessageTextListener}).
     *
     * @param report the notification with the values of its write
     */
    @Override
    public void presentText(@NotNull TextReport report) {
        report.deliver(this.chatTexts, this.consoleView == null ? null : this.consoleView.getMessageTextListener());
    }

    /**
     * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
     * building type ({@link LocalInterfaceMode#recheckPlacement}).
     */
    @Override
    public void recheckPlacement() {
        if (this.worldInterface != null) {
            this.worldInterface.recheckPlacement();
        }
    }

    /**
     * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
     */
    @Override
    public void leavePlacement() {
        if (this.worldInterface != null) {
            this.worldInterface.leavePlacement();
        }
    }

    /**
     * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
     */
    @Override
    public void leaveModes() {
        if (this.worldInterface != null) {
            this.worldInterface.leaveModes();
        }
    }

    /**
     * Draws the message area again from the line memory of the game's message lines after a change of the game that was not presented, a
     * restore or a seek ({@link ClientSession#setResyncListener}).
     */
    private void redrawMessages() {
        if (this.consoleView != null) {
            this.consoleView.redrawMessages();
        }
    }

    /**
     * Presents a completed frame.
     * <p>
     * Tells the game's plugins that the client played the frame ({@link ScrGamePlugin#onFramePlayed}).
     *
     * @param frame the frame
     */
    @Override
    public void framePlayed(int frame) {
        ScrGameView view = this.requireSession().getView();

        for (ScrGamePlugin plugin : view.getPlugins()) {
            plugin.onFramePlayed(frame);
        }
    }

    /**
     * Supplies the pointer position in interface units, the units of the screen space of the plugins' draw lists, to the running game.
     */
    void supplyInterfacePointer() {
        if (this.session == null) {
            return;
        }

        LocalDisplay display = this.requireSession().getPresentation().getInterfaceLink().getLocalDisplay();

        display.setPointer(this.gameViewport.toInterfaceX(this.pointerHorizontal), this.gameViewport.toInterfaceY(this.pointerVertical));
    }

    /**
     * Supplies camera geometry, interface pointer coordinates and the displayed local-interface state to the running game.
     */
    private void supplyLocalView() {
        if (this.session == null) {
            return;
        }

        this.supplyInterfacePointer();

        ClientCamera camera = this.requireSession().getCamera();
        int viewX = Math.round(camera.screenToWorldX(this.gameViewport.getGameLeft()));
        int viewY = Math.round(camera.getY());

        boolean surface = this.consoleView != null && this.consoleView.getLayout() != null;
        int mouseX = (int) Math.floor(surface ? this.gameViewport.toSurfaceX(this.pointerHorizontal) : this.pointerHorizontal);
        int mouseY = (int) Math.floor(surface ? this.gameViewport.toSurfaceY(this.pointerVertical) : this.pointerVertical);

        if (Math.abs(camera.getZoom() - camera.getNativeZoom()) >= ZOOM_TOLERANCE) {
            mouseX = (int) Math.floor(camera.screenToWorldX(this.pointerHorizontal)) - viewX;
            mouseY = (int) Math.floor(camera.screenToWorldY(this.pointerVertical)) - viewY;
        }

        this.suppliedMouseX = mouseX;
        this.suppliedMouseY = mouseY;

        LocalView localView = this.requireSession().getPresentation().getInterfaceLink().getLocalView();
        int screenHeight = this.gameViewport.getViewTileHeight(camera.getZoom());
        int playViewRows = this.isPlayViewFullHeight() ? screenHeight : LocalView.calculatePlayViewRows(screenHeight);

        localView.setView(viewX, viewY, mouseX, mouseY);
        // The game screen size at the current zoom, which the single-player Center View scroll target also reads (presentTriggerEvent), and the
        // play view rows the Center View centers in, the whole height while the console covers none.
        localView.setScreenGeometry(this.gameViewport.getViewTileWidth(camera.getZoom()), screenHeight, playViewRows,
                                    Math.round(camera.getMaximumScreenX()), Math.round(camera.getMaximumScreenY()));

        ChatPrompt chatPrompt = this.gameClientState.getChatPrompt();
        boolean chatOpen = chatPrompt.isOpen();

        if (chatOpen != this.chatWasOpen) {
            this.chatWasOpen  = chatOpen;
            this.chatModeByte = chatPrompt.getMode();
        }

        LocalInterfaceState local = this.requireSession().getPresentation().getInterfaceLink().getLocalInterface();

        local.setMouseButtons(this.mouseButtonsWord);
        local.setChatMode(this.chatModeByte);
        local.setGluePalette(this.glueState.getGluePalette());
        local.setDisplayedButtonSet(this.consoleModel == null ? ButtonSetTable.NO_SET : this.consoleModel.getCommandCard().getDisplayedSet());
    }

    /**
     * Applies the EUD interface and view writes made between frames, such as by the input of the game's plugins, for the next render
     * ({@link #applyInterfaceWrite}, {@link #moveView}); the writes of a frame come as presentation effects of the frame.
     */
    void applyLocalViewWrite() {
        if (this.session == null) {
            return;
        }

        LocalInterfaceState local = this.requireSession().getPresentation().getInterfaceLink().getLocalInterface();

        if (local.takeWritten()) {
            this.applyInterfaceWrite(local.getMouseButtons(), local.getChatMode(), local.getGluePalette(), local.getDisplayedButtonSet());
        }

        LocalView view = this.requireSession().getPresentation().getInterfaceLink().getLocalView();

        if (view.takeWritten()) {
            this.moveView(view.getScreenX(), view.getScreenY(), view.getMouseX(), view.getMouseY());
        }
    }

    /**
     * Applies a write of the simulation to the local interface values that the client supplies before every tick.
     * <p>
     * The written values replace the mouse button word, the chat mode, the glue palette and the displayed button set the client supplies.
     *
     * @param mouseButtons       the mouse button state
     * @param chatMode           the chat mode
     * @param gluePalette        the glue palette
     * @param displayedButtonSet the displayed button set
     */
    @Override
    public void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet) {
        this.mouseButtonsWord = mouseButtons;
        this.chatModeByte     = chatMode;
        this.glueState.setGluePalette(gluePalette);

        if (this.consoleModel != null) {
            this.consoleModel.getCommandCard().setDisplayedSet(displayedButtonSet);
        }
    }

    /**
     * Moves the local view after a write of the simulation to it.
     * <p>
     * Moves the play view camera to the written screen position and, when the written mouse position differs from the supplied one, the pointer
     * through the current layout.
     *
     * @param screenX the horizontal screen position
     * @param screenY the vertical screen position
     * @param mouseX  the horizontal mouse position
     * @param mouseY  the vertical mouse position
     */
    @Override
    public void moveView(int screenX, int screenY, int mouseX, int mouseY) {
        LOGGER.debug(() -> "CAMERA EUD WRITE: screen " + screenX + "," + screenY + " at frame " +
                           this.requireSession().getView().getCurrentFrame());
        this.createPlayViewCamera(this.requireSession()).moveTo(screenX, screenY);

        if (mouseX != this.suppliedMouseX || mouseY != this.suppliedMouseY) {
            this.moveMouseToSurface(mouseX, mouseY);
        }
    }

    /**
     * Routes written surface coordinates through the current layout and moves the focused visible window pointer.
     *
     * @param surfaceX the written surface column
     * @param surfaceY the written surface row
     */
    private void moveMouseToSurface(int surfaceX, int surfaceY) {
        ConsoleLayout layout = this.consoleView == null ? null : this.consoleView.getLayout();
        float x = layout != null ? layout.toScreenX(surfaceX) : surfaceX;
        float y = layout != null ? layout.toScreenY(surfaceY) : surfaceY;

        LOGGER.debug(() -> "MOUSE EUD WRITE: surface " + surfaceX + "," + surfaceY + " -> framebuffer " + x + "," + y);
        this.dispatchPointer(x, y);

        if (!this.pointerFixed && !this.options.isHidden() && this.isWindowFocused()) {
            this.moveWindowPointer(x, y);
        }
    }

    /**
     * Polls the command hotkey release and activates a released slot.
     */
    private void pollHotkeyPress() {
        if (this.consoleView == null || this.worldInterface == null) {
            return;
        }

        HotkeyPress press = this.consoleView.getHotkeyPress();
        int released = this.consoleModel == null ? -1 : press.poll(this.consoleModel.getCommandCard()::getPressCancellations, this.getSceneTime());

        if (released >= 0) {
            boolean releasedQueued = press.isReleasedQueued();
            CommandInput.Result commandResult = this.worldInterface.getCommandInput().pressSlot(released, releasedQueued, true);

            LOGGER.debug("UI HOTKEY RELEASE: slot " + released + " " + commandResult);
        }
    }

    /**
     * Tests whether the native scroll reads the pointer: a position was reported and lies inside the client area while the window has the focus.
     * An input script drives the pointer of a hidden window, which never has the focus; a cursor outside the client area (an unconfined cursor off
     * the window) does not scroll.
     *
     * @return {@code true} if the pointer is in the window, {@code false} otherwise
     */
    private boolean isScrollPointerInWindow() {
        return (this.pointerFixed || this.pointerKnown) &&
               (this.pointerFixed || this.isInputScripted() || this.isWindowFocused()) &&
               this.pointerHorizontal >= 0 && this.pointerVertical >= 0 &&
               this.pointerHorizontal < this.viewWidth && this.pointerVertical < this.viewHeight;
    }

    /**
     * Selects an HD lighting debug view ({@code /debug lighting <view>}, {@code --debug lights=<view>}).
     *
     * @param view the view
     * @return the message describing the effect
     */
    private @NotNull String selectLightingView(@NotNull LightingView view) {
        this.worldSkin.setLightingDebugView(view.getRendererIndex());

        String message = "Lighting view: " + view.getName();

        if (this.worldSkin.getQuality() == null) {
            message += " (no effect in SD graphics; /graphics hd2 switches)";
        } else if (!this.options.isHdLighting()) {
            message += " (no effect: HD lighting is off, --hd-lighting on)";
        }

        this.showStatus(message);

        return message + ".";
    }

    /**
     * Shows a short status line at the top of the game screen for three seconds.
     *
     * @param message the message
     */
    private void showStatus(@NotNull String message) {
        this.statusMessage  = message;
        this.statusDeadline = System.nanoTime() + STATUS_DURATION_NANOSECONDS;
    }

    /**
     * Prepares the sections of the development panel ({@link DebugPanel}) that {@link #drawDebugPanel} draws over the console layer.
     * <p>
     * The Selection and Orders sections show the console's active unit, the unit whose status panel and command card the console shows.
     *
     * @param loadingMessage the loading message, or {@code null} outside a load
     */
    private void drawDebugHud(@Nullable String loadingMessage) {
        List<DebugPanel.Section> sections = new ArrayList<>();
        DebugPanel.Section performance = new DebugPanel.Section(DebugPanel.Page.PERFORMANCE, "Performance");

        sections.add(performance);

        float framesPerSecond = this.statusOverlay.getFramesPerSecond();

        performance.add("FPS", String.format(Locale.ROOT, "%.0f", framesPerSecond),
                        framesPerSecond >= GOOD_FRAME_RATE_THRESHOLD ? DebugPanel.GOOD_COLOR
                                                                     : framesPerSecond >= WARNING_FRAME_RATE_THRESHOLD ? DebugPanel.WARNING_COLOR
                                                                                                                       : DebugPanel.ERROR_COLOR);

        ClientProfile profile = this.requireClientProfile();
        ProfileReport report = profile.getProfile().getLastReport();

        performance.add("Frame", String.format(Locale.ROOT, "%.1f ms", profile.getRecentFrameMilliseconds()));
        performance.add("Sections", profile.describeRecentSections());

        if (report != null) {
            List<String> lines = report.formatLines();

            for (int index = 0; index < lines.size(); index++) {
                performance.add(index == 0 ? "Last report" : "", lines.get(index), DebugPanel.MUTED_COLOR);
            }
        }

        HdRenderAssets.Quality quality = this.worldSkin.getQuality();
        String rendererName = quality == null ? "SD" : quality.name() + (this.options.isHdLighting() ? " lit" : " forward");
        int lightingView = Math.max(this.worldSkin.getLightingDebugView(), 0);

        performance.add("Renderer", rendererName + " (F5 next)");
        performance.add("Lighting", (quality == null ? "SD (none)" : this.options.isHdLighting() ? "on" : "off") + ", view " +
                                    HdSceneRenderer.LIGHTING_DEBUG_VIEWS[lightingView] + " (/debug lighting next)");

        GraphicsSettings.Vsync runVsync = this.options.getVsyncOverride();
        GraphicsSettings.Vsync vsync = runVsync == null ? this.options.getGraphicsSettings().getVsync() : runVsync;
        int frameRateLimit = this.options.getEffectiveFrameRateLimit();

        performance.add("Pacing",
                        "vsync " + (this.options.isHidden() ? "off (hidden)" : vsync.name().toLowerCase(Locale.ROOT)) +
                        ", limit " + (frameRateLimit == 0 ? "none" : frameRateLimit + " fps"),
                        DebugPanel.MUTED_COLOR);

        HdSceneRenderer hdScene = this.worldSkin.getHdScene();

        if (hdScene != null) {
            performance.add("HD textures", (hdScene.getTextureBytes() >> HdImageSet.MEBIBYTE_SHIFT) + " MB", DebugPanel.MUTED_COLOR);
        }

        if (this.session == null) {
            DebugPanel.Section game = new DebugPanel.Section(DebugPanel.Page.GAME, "Game state");

            game.add("Status", loadingMessage != null ? loadingMessage : "No replay loaded. Type /replay open or drop a file.",
                     DebugPanel.WARNING_COLOR);
            sections.add(game);
        } else {
            ScrGameView state = this.requireSession().getView();
            ReplayHeader header = this.requireSession().getReplay().getHeader();
            ClientCamera camera = this.requireSession().getCamera();
            DebugPanel.Section view = new DebugPanel.Section(DebugPanel.Page.CAMERA, "Camera / map");

            view.add("Map", header.getMap() + "  " + state.getMap().getWidth() + "x" + state.getMap().getHeight() + "  tileset " +
                            state.getMap().getTileset());
            view.add("Camera",
                     Math.round(camera.getX()) + ", " + Math.round(camera.getY()) + "  zoom " +
                     Math.round(camera.getZoom() * PERCENT_SCALE) + "%");
            view.add("View", camera.getViewportWidth() + " x " + camera.getViewportHeight() + " px");
            sections.add(view);

            DebugPanel.Section selection = new DebugPanel.Section(DebugPanel.Page.SELECTION, "Selection");
            DebugPanel.Section orders = new DebugPanel.Section(DebugPanel.Page.ORDERS, "Orders / paths");
            InterfaceSelection consoleSelection = this.consoleModel != null ? this.consoleModel.getSelection() : null;
            int selected = consoleSelection != null ? consoleSelection.getCount() : 0;
            Unit unit = consoleSelection != null ? consoleSelection.getActiveUnit() : null;

            selection.add("Selected", selected + (selected == 1 ? " unit" : " units"));
            orders.add("Layers", this.debugOverlay.getEnabledLayers().toString().toLowerCase(Locale.ROOT), DebugPanel.MUTED_COLOR);

            if (unit != null) {
                DebugUnitRowUtils.addSelectionRows(selection, unit);
                DebugUnitRowUtils.addOrderRows(orders, unit);
            }

            sections.add(selection);
            sections.add(orders);

            DebugPanel.Section game = new DebugPanel.Section(DebugPanel.Page.GAME, "Game state");
            long completed = Math.max(0, this.requireSession().getLastCompletedFrame());

            game.add("Frame", this.requireSession().getLastCompletedFrame() + " / " + header.getFrames() + "  " +
                              TimerTextUtils.formatGameTime((int) completed) + " / " + TimerTextUtils.formatGameTime((int) header.getFrames()));
            game.add("RNG", Integer.toUnsignedString(state.getRandomState()) + "  calls " + state.getRandomCallCount());
            game.add("Seed", Long.toUnsignedString(header.getRandomSeed()));

            String objectCount = this.requireSession().isPlaybackRequested()
                                 ? state.getUnitSystem().getUnitPool() == null
                                   ? "units not constructed"
                                   : "units " + state.getUnitSystem().getUnitPool().getAllocatedCount()
                                 : "placements " + this.requireSession().getPlacements().size();

            game.add("Speed",
                     (this.requireSession().hasFrameTiming()
                      ? this.getReplaySpeedLabel() + " (" + this.requireSession().getFrameDuration() + " ms)  "
                      : "  ") +
                     objectCount);
            game.add("Status", this.requireSession().isPlaybackRequested() ? this.getPlaybackLine() : this.requireSession().getStatus(),
                     DebugPanel.WARNING_COLOR);

            String detail = this.requireSession().isPlaybackRequested() ? this.getPlaybackDetail() : "";

            if (!detail.isEmpty()) {
                game.add("", detail, DebugPanel.WARNING_COLOR);
            }

            List<String> lines = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();

            if (this.requireSession().isPlaybackRequested()) {
                this.collectCommandLines(lines, colors);
            } else if (this.gameClientState.getInspection().getPreview() != null) {
                this.collectImageLines(lines, colors);
            } else {
                this.collectPlacementLines(lines, colors);
            }

            for (int index = 0; index < lines.size(); index++) {
                game.add(index == 0 ? "Next" : "", lines.get(index), colors.get(index));
            }

            sections.add(game);
        }

        if (this.errorMessage != null) {
            performance.add("Error", this.errorMessage, DebugPanel.ERROR_COLOR);
        }

        if (this.assetWarning != null) {
            performance.add("Warning", this.assetWarning, DebugPanel.WARNING_COLOR);
        }

        this.debugSections = sections;
        this.drawTimelineStrip();
    }

    /**
     * Draws the debug panel prepared by {@link #drawDebugHud} over the console layer, left in the game screen and above the console.
     */
    private void drawDebugPanel() {
        List<DebugPanel.Section> sections = this.debugSections;

        this.debugSections = null;

        if (this.getInterfaceRenderer() != null && this.statusMessage != null) {
            if (System.nanoTime() - this.statusDeadline > 0) {
                this.statusMessage = null;
            } else {
                float width = this.getInterfaceRenderer().measureText(this.statusMessage, STATUS_TEXT_HEIGHT) + STATUS_HORIZONTAL_PADDING;
                float left = (this.gameViewport.getGameLeft() + this.gameViewport.getGameRight() - width) / CENTER_DIVISOR;

                this.getInterfaceRenderer().begin(this.framebufferWidth, this.framebufferHeight);
                this.getInterfaceRenderer().fillRectangle(left, STATUS_PANEL_TOP, width, STATUS_PANEL_HEIGHT, STATUS_PANEL_COLOR);
                this.getInterfaceRenderer().drawText(this.statusMessage,
                                                     left + STATUS_TEXT_HORIZONTAL_INSET, STATUS_TEXT_TOP,
                                                     STATUS_TEXT_HEIGHT, STATUS_TEXT_COLOR);
                this.getInterfaceRenderer().end();
            }
        }

        if (sections == null || this.getInterfaceRenderer() == null) {
            return;
        }

        ConsoleLayout layout = this.isConsoleShown() ? this.requireConsoleView().getLayout() : null;
        float bottom = layout != null
                       ? layout.toScreenY(layout.getConsoleTop()) - DEBUG_PANEL_CONSOLE_BOTTOM_GAP
                       : this.viewHeight - DEBUG_PANEL_WINDOW_BOTTOM_GAP;

        this.getInterfaceRenderer().begin(this.framebufferWidth, this.framebufferHeight);
        this.debugPanel.draw(this.getInterfaceRenderer(),
                             sections,
                             "Enter /help lists the commands \u00b7 /help debug explains this view \u00b7 F5 graphics",
                             this.gameViewport.getGameLeft() + DEBUG_PANEL_HORIZONTAL_INSET, DEBUG_PANEL_TOP,
                             bottom);
        this.getInterfaceRenderer().end();
    }

    /**
     * Describes the next recorded command.
     *
     * @param lines  the lines to append to
     * @param colors the line colours to append to
     */
    private void collectCommandLines(@NotNull List<String> lines, @NotNull List<Integer> colors) {
        ReplayCommand command = this.requireSession().getPendingCommand();
        ReplayCommandIssuer issuer = this.requireSession().getPendingCommandIssuer();

        if (command == null || issuer == null) {
            addHudLine(lines, colors, "Next command: none; turn markers " + this.requireSession().getView().getCommandDispatchMarkerCount(),
                       MUTED_COLOR);

            return;
        }

        String issuerText = issuer.getStatus() == ReplayCommandIssuer.Status.RESOLVED
                            ? "record " + issuer.getRecordIndex() + " -> player " + Integer.toUnsignedString(issuer.getCommandPlayerIndex())
                            : issuer.getStatus() == ReplayCommandIssuer.Status.UNRESOLVED_EXTENDED_RECORDS ? "issuer: extended records unknown"
                                                                                                           : "issuer: player records unknown";

        addHudLine(lines, colors, "Next command frame " + command.getFrame() + " opcode 0x" + Integer.toHexString(command.getTypeId()) +
                                  " issuer " + Integer.toUnsignedString(command.getPlayerId()) + " (" + issuerText + ")", TEXT_COLOR);

        ReplaySelectionCommand selection = this.requireSession().getPendingSelection();
        ReplayTargetCommand target = this.requireSession().getPendingTarget();

        if (selection != null) {
            StringBuilder handles = new StringBuilder();

            for (int index = 0; index < Math.min(COMMAND_STATUS_HANDLE_LIMIT, selection.getHandleCount()); index++) {
                handles.append(String.format(Locale.ROOT,
                                             selection.getHandleWidthBytes() == Short.BYTES ? " 0x%04X" : " 0x%08X",
                                             selection.getHandle(index)));
            }

            if (selection.getHandleCount() > COMMAND_STATUS_HANDLE_LIMIT) {
                handles.append(" +").append(selection.getHandleCount() - COMMAND_STATUS_HANDLE_LIMIT);
            }

            addHudLine(lines, colors, selection.getOperation().name() + " " + selection.getHandleCount() + " x " +
                                      selection.getHandleWidthBytes() * Byte.SIZE + "-bit:" + handles, ACCENT_COLOR);
        } else if (target != null) {
            addHudLine(lines, colors, target.getOperation().name() + " at " + target.getX() + "," + target.getY() +
                                      String.format(Locale.ROOT, target.getHandleWidthBytes() == Short.BYTES ? " handle 0x%04X" : " handle 0x%08X",
                                                    target.getTargetHandle()) + " type " + target.getUnitTypeId() + " flags " +
                                      target.getQueueFlags() + (target.getOrderId() < 0 ? "" : " order " + target.getOrderId()),
                       ACCENT_COLOR);
        } else if (this.requireSession().getPendingCommandError() != null) {
            addHudLine(lines, colors, "Command payload invalid: " + this.requireSession().getPendingCommandError(), WARNING_COLOR);
        } else {
            ReplayCommandDescription description = ReplayCommandDescription.describe(command);

            addHudLine(lines, colors, description.getName() + " (" + command.getPayload().length + " bytes)", ACCENT_COLOR);

            for (String detail : description.getDetails()) {
                addHudLine(lines, colors, "  " + detail, TEXT_COLOR);
            }
        }
    }

    /**
     * Describes the selected map placement in map inspection.
     *
     * @param lines  the lines to append to
     * @param colors the line colours to append to
     */
    private void collectPlacementLines(@NotNull List<String> lines, @NotNull List<Integer> colors) {
        ChkUnit selectedUnit = this.requireSession().getSelectedPlacement();

        if (selectedUnit == null) {
            addHudLine(lines, colors, "Click a unit on the map to inspect its map input values.", MUTED_COLOR);

            return;
        }

        ScrGameView state = this.requireSession().getView();

        addHudLine(lines, colors, "Placement type " + selectedUnit.getUnitId() + " serial " + selectedUnit.getSerial() + " owner " +
                                  selectedUnit.getOwner() + " at " + selectedUnit.getX() + "," + selectedUnit.getY(), TEXT_COLOR);
        addHudLine(lines, colors, String.format(Locale.ROOT, "Input health %d%% shields %d%% resources %d", selectedUnit.getHitPointsPercent(),
                                                selectedUnit.getShieldPointsPercent(), selectedUnit.getResourceAmount()), TEXT_COLOR);

        UnitInspection inspection = this.gameClientState.getInspection();

        addHudLine(lines, colors,
                   "GRP frame " + inspection.getFrame() + " / " + inspection.getFrameCount() +
                   (inspection.isFlipped() ? " mirrored" : "") + "  [ ] frame  M mirror  I image script",
                   ACCENT_COLOR);

        GameMap map = state.getMap();
        int tileHorizontal = selectedUnit.getX() / TerrainTileset.TILE_SIZE;
        int tileVertical = selectedUnit.getY() / TerrainTileset.TILE_SIZE;

        if (map.hasTileFlags() && tileHorizontal >= 0 && tileHorizontal < map.getWidth() && tileVertical >= 0 && tileVertical < map.getHeight()) {
            addHudLine(lines, colors,
                       String.format(Locale.ROOT, "Initial terrain 0x%08X", map.getTileFlags(tileHorizontal, tileVertical)), MUTED_COLOR);
        }
    }

    /**
     * Describes the manual iscript preview.
     *
     * @param lines  the lines to append to
     * @param colors the line colours to append to
     */
    private void collectImageLines(@NotNull List<String> lines, @NotNull List<Integer> colors) {
        UnitInspection inspection = this.gameClientState.getInspection();
        ImageScriptPreview preview = inspection.getPreview();

        if (preview == null) {
            return;
        }

        SpriteImage image = preview.getImage();

        addHudLine(lines, colors, "Image " + image.getImageTypeId() + " script " + preview.getScriptId() + " animation " +
                                  image.getAnimationType() + " request " + inspection.getRequestedAnimation(), ACCENT_COLOR);
        addHudLine(lines, colors, "Frame " + image.getDrawnFrameIndex() + " wait " + image.getWait() + " offset " + image.getProgramCounter() +
                                  " calls " + preview.getInvocationCount(), TEXT_COLOR);
        addHudLine(lines, colors, "I restart  T invoke  J/K choose  Enter request  Backspace GRP view", MUTED_COLOR);

        String status = preview.getStopReason();

        if (status != null) {
            addHudLine(lines, colors, status, WARNING_COLOR);
        } else if (preview.isEnded()) {
            addHudLine(lines, colors, "Image ended. World state unchanged.", WARNING_COLOR);
        }
    }

    /**
     * Draws the replay progress across the top of the view; a click there seeks ({@link #seekOnTimeline()}).
     */
    private void drawTimelineStrip() {
        if (this.session == null || !this.requireSession().isPlaybackRequested()) {
            return;
        }

        float width = this.viewWidth - TIMELINE_HORIZONTAL_INSETS;
        long total = Math.max(1, this.requireSession().getReplay().getHeader().getFrames());
        long completed = Math.max(0, this.requireSession().getLastCompletedFrame());

        this.requireRenderer().fillRectangle(TIMELINE_HORIZONTAL_INSET, TIMELINE_STRIP_TOP, width, TIMELINE_STRIP_HEIGHT,
                                             TIMELINE_BACKGROUND_COLOR);
        this.renderer.fillRectangle(TIMELINE_HORIZONTAL_INSET, TIMELINE_STRIP_TOP,
                                    width * Math.min(1f, completed / (float) total), TIMELINE_STRIP_HEIGHT,
                                    TIMELINE_PROGRESS_COLOR);

        long seekTarget = this.playback.getSeekTarget();

        if (seekTarget >= 0) {
            this.renderer.fillRectangle(
                    TIMELINE_HORIZONTAL_INSET + width * Math.min(1f, seekTarget / (float) total) - TIMELINE_MARKER_HORIZONTAL_INSET,
                    TIMELINE_MARKER_TOP,
                    TIMELINE_MARKER_WIDTH, TIMELINE_MARKER_HEIGHT,
                    TIMELINE_MARKER_COLOR
            );
        }
    }

    /**
     * Seeks to the clicked position of the progress strip.
     *
     * @return {@code true} if the pointer was on the strip, {@code false} otherwise
     */
    boolean seekOnTimeline() {
        if (this.session == null || !this.requireSession().isPlaybackRequested() || this.pointerVertical > TIMELINE_CLICK_HEIGHT) {
            return false;
        }

        double fraction = Math.clamp((this.pointerHorizontal - TIMELINE_HORIZONTAL_INSET) / (this.viewWidth - TIMELINE_HORIZONTAL_INSETS), 0, 1);

        this.playback.requestSeek(Math.round(fraction * this.requireSession().getReplay().getHeader().getFrames()));

        return true;
    }

    /**
     * Ages out the rendering warning and reports each distinct warning once on the console.
     */
    private void updateWarnings() {
        if (this.assetWarning != null && System.nanoTime() - this.assetWarningTime >= ASSET_WARNING_NANOSECONDS) {
            this.assetWarning = null;
        }

        if (this.assetWarning != null && !this.assetWarning.equals(this.reportedAssetWarning)) {
            // Reports each distinct rendering warning once on the console.
            LOGGER.warning("RENDER WARNING: " + this.assetWarning);
            this.reportedAssetWarning = this.assetWarning;
        }
    }

    /**
     * Completes the drawn frame of every screen before the engine client presents it: composes it ({@link #composeFrame}) and counts the
     * present for the frame rate.
     */
    private void completeFrame() {
        this.composeFrame();
        this.statusOverlay.recordPresent(System.nanoTime());

        this.overlayComposed = false;
        this.frameComposed   = false;
    }

    /**
     * Composes the drawn frame once per present, the same over every screen: the status overlay ({@link #composeOverlay}, over the window
     * unless it is drawn already), then the placed cursor over the window.
     */
    private void composeFrame() {
        ClientContext client = this.clientContext;

        if (this.frameComposed || client == null) {
            return;
        }

        InterfaceRenderer interfaceRenderer = client.getInterfaceRenderer();

        this.frameComposed = true;

        this.composeOverlay(null);

        interfaceRenderer.begin(this.framebufferWidth, this.framebufferHeight);

        try {
            client.getCursor().drawPlaced();
        } catch (IOException | RuntimeException exception) {
            this.setAssetWarning("Cursor: " + exception.getMessage());
        }

        interfaceRenderer.end();
    }

    /**
     * Draws the status overlay once per present. With SD graphics it is drawn into the SD compose target before its present and resampled with
     * the screens; otherwise over the window. The overlay uses the small font of the game's font set while a session runs, else of the menus'
     * set, and the interface placement of the screen: the menus' canvas outside a session while the menus are open, else the game screen's
     * ({@link GameViewport}). Turns per second show only in a network game.
     *
     * @param target the render target, or {@code null} for the window
     */
    private void composeOverlay(@Nullable RenderTarget target) {
        ClientContext client = this.clientContext;

        if (this.overlayComposed || client == null) {
            return;
        }

        InterfaceSettings settings = this.options.getInterfaceSettings();
        LiveGame live = this.session == null ? null : this.requireSession().getLiveGame();
        GluText glueText = this.consoleView == null ? null : this.consoleView.getGluText();
        InterfaceFonts fonts = this.session == null ? client.getGlueFonts() : client.getGameFonts();
        GlueCanvas canvas = this.session == null ? this.glueState.getCanvas() : null;
        InterfaceRenderer interfaceRenderer = client.getInterfaceRenderer();

        this.overlayComposed = true;

        if (live != null && live.isNetworkGame()) {
            String latency = glueText == null ? "" : glueText.get(StatusOverlay.getLatencyKey(this.requireSession().getLatency()));
            String scan = glueText == null || !live.isTurnRateScanning() ? "" : glueText.get(StatusOverlay.getScanKey());

            this.statusOverlay.update(settings, true, live.getTurnRate(), latency, scan);
        } else {
            this.statusOverlay.update(settings, false, 0, "", "");
        }

        if (target != null) {
            interfaceRenderer.begin(target, this.framebufferWidth, this.framebufferHeight);
        } else {
            interfaceRenderer.begin(this.framebufferWidth, this.framebufferHeight);
        }

        this.statusOverlay.draw(interfaceRenderer, canvas != null ? canvas : this.gameViewport, fonts.getFont(InterfaceFonts.SMALL));
        interfaceRenderer.end();
    }

    /**
     * Saves the drawn frame as it is presented, composed with the status overlay and the cursor, to a PNG file.
     *
     * @param path the PNG file
     * @throws IOException if the file cannot be written
     */
    private void captureScreenshot(@NotNull Path path) throws IOException {
        this.composeFrame();

        ByteBuffer pixels = ByteBuffer.allocateDirect(
                Math.multiplyExact(Math.multiplyExact(this.framebufferWidth, this.framebufferHeight), OverlayPass.RGBA_BYTES)
        );

        RenderTarget target = this.requireRenderer().getDevice().getWindowTarget();

        target.readPixels(WINDOW_COLOR_TARGET, 0, 0, this.framebufferWidth, this.framebufferHeight, pixels);

        BufferedImage image = new BufferedImage(this.framebufferWidth, this.framebufferHeight, BufferedImage.TYPE_INT_ARGB);

        for (int vertical = 0; vertical < this.framebufferHeight; vertical++) {
            for (int horizontal = 0; horizontal < this.framebufferWidth; horizontal++) {
                int offset = (vertical * this.framebufferWidth + horizontal) * OverlayPass.RGBA_BYTES;
                int color = OPAQUE_ARGB | Byte.toUnsignedInt(pixels.get(offset)) << Short.SIZE |
                            Byte.toUnsignedInt(pixels.get(offset + OverlayPass.RGBA_GREEN)) << Byte.SIZE |
                            Byte.toUnsignedInt(pixels.get(offset + OverlayPass.RGBA_BLUE));

                image.setRGB(horizontal, vertical, color);
            }
        }

        Path parent = path.toAbsolutePath().getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }

        ImageIO.write(image, "png", path.toFile());
        LOGGER.info("SCREENSHOT: " + path.toAbsolutePath());
    }
}
