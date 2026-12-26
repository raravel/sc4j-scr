package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerDeparture;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptCheckUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptFinding;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptStorageUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptTrailer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Runs a map headless as a use-map-settings game, optionally driven by a {@code .mtest} script or a JavaScript test, and writes one JSON
 * report.
 * <p>
 * {@code eud-runner --data <SC:R folder> --map <scx|scm> --out <report.json> [--script <file.mtest>] [--frames N] [--slot N]
 * [--frame-timeout-ms N] [--time-limit-ms N] [--epmap <output.epmap>] [--profile] [--shots-dir <folder>] [--lan] [--players N]
 * [--desync-dir <folder>]}
 * <p>
 * The game is a single-player one unless {@code --lan} is given: then it is a network game the player is alone in, as a LAN game created
 * and started without a second player ({@link LoopbackTransport}). The two differ where the client does: a network game is a multiplayer
 * session to the map (the multiplayer BYTE {@code 0x57F0B4}, the timeouts of a game speed, Restart Game), it keeps
 * {@value #LAN_TURNS_IN_TRANSIT} turns in transit, so a command runs later than in a single-player game, its turns start with the Sync
 * command of the game's Sync records, and its chat box writes the sender's line to the message lines, which a single-player game's never
 * does.
 * <p>
 * A multiplayer run ({@code --players N}, or a JavaScript test's {@code // @players} line) is a LAN game of 2 to 8 humans, each in a game of
 * its own, as on each player's machine: the games share the installed game data, exchange their turns through a {@link LockstepHub} and are
 * stepped one after the other on one thread; a frame of the run is one frame of every game. Each game checks the Sync records the others
 * send; at the first mismatch the run stops as {@code desync} with the dump files the games write.
 * <p>
 * A script's {@code shot} lines write {@code <shots-dir>/<name>.png} ({@code p<K>-<name>.png} in a multiplayer run): the classic 640x480 screen
 * the player sees at that point of the run ({@link ShotRenderer}). The window and OpenGL context are made at the first shot only; a shot that
 * cannot be drawn is reported with its reason and never changes the run.
 * <p>
 * With the trace file of a {@code [main] debug} build, a failed or hung run reports the epScript statements that were running.
 * {@code --profile} counts the trigger records and actions of each frame (player 1's game) and, with the trace file, attributes the actions
 * to statements.
 * <p>
 * The report is written to {@code --out} (never stdout, which the engine's logging may share). Exit status 0 means a report was written,
 * 2 a usage error.
 */
public final class RunnerMain {
    static final org.fogofwarlabs.sc4j.base.work.WorkService WORK =
        org.fogofwarlabs.sc4j.base.work.WorkService.create(org.fogofwarlabs.sc4j.base.work.WorkSettings.createDefault());
    /**
     * The local turns a {@code --lan} game keeps in transit: what the client's LAN game keeps ({@code Main.DEFAULT_NETWORK_TURNS_IN_TRANSIT}).
     */
    static final int LAN_TURNS_IN_TRANSIT = 3;
    /**
     * The height of a terrain tile, which a Sync record's camera row counts in.
     */
    private static final int SYNC_ROW_HEIGHT = 32;
    /**
     * The report format version.
     */
    static final int REPORT_VERSION = 1;
    static final int DEFAULT_FRAMES = 2400;
    static final long DEFAULT_FRAME_TIMEOUT_MILLIS = 10_000;
    static final long DEFAULT_TIME_LIMIT_MILLIS = 120_000;
    /**
     * Frames in a row that do not advance before the game counts as ended.
     */
    private static final int STALL_LIMIT = 50;
    /**
     * The name of the human player unless a JavaScript test names one ({@code // @player NAME}).
     */
    static final @NotNull String DEFAULT_PLAYER_NAME = "tester";
    private static final int TRACE_LINES = 6;
    private static final int SEED = 12345;
    /**
     * How long a desync waits for the games' dump files, which a background thread writes.
     */
    private static final long DESYNC_DUMP_WAIT_MILLIS = 3000;
    private static final @NotNull String DESYNC_HEADER = "mismatch frame";

    private final @NotNull Options options;
    private final @Nullable MtestScript script;
    private final @Nullable JsTest jsTest;
    /**
     * The human players of a multiplayer run, in their order, or {@code null} for a run with one human.
     */
    private final @Nullable List<JsTest.PlayerSpec> players;
    private final long startNanos = System.nanoTime();
    private final List<Map<String, Object>> expects = Collections.synchronizedList(new ArrayList<>());
    private final List<Map<String, Object>> shots = Collections.synchronizedList(new ArrayList<>());
    private final List<String> interfaceErrors = Collections.synchronizedList(new ArrayList<>());
    private final List<Seat> seats = new ArrayList<>();
    private volatile int frame;
    private DebugRun debug;
    private volatile long lastProgressNanos;
    private volatile boolean simulating;
    /**
     * Whether a shot is being drawn: the frame watchdog waits, as the draw has its own bound ({@link ShotRenderer}).
     */
    private volatile boolean rendering;
    private volatile long loadMillis;
    /**
     * Player 1's game.
     */
    private volatile @Nullable Game game;
    private volatile @Nullable List<Game> games;
    private @Nullable Path epmap;
    private @Nullable Profiler profiler;
    private @Nullable ShotRenderer shotRenderer;
    private @Nullable CascStorage shotStorage;
    private @Nullable ScrResourceProvider shotResources;
    private @Nullable String shotLocale;
    private @Nullable Path desyncFolder;
    /**
     * The turn exchange of a multiplayer run, or {@code null}.
     */
    private @Nullable LockstepHub hub;
    private @Nullable Map<String, Object> desync;

    /**
     * One human player of the run: the game on its machine and the input it is given.
     */
    private static final class Seat {
        /**
         * The player's index in the run, {@code 0} for player 1.
         */
        private final int index;
        private final @NotNull LiveMapSession session;
        private final @NotNull ViewCamera camera;
        private final @NotNull Set<Integer> heldKeys = new HashSet<>();
        private @Nullable ClientInterface clientInterface;
        private @Nullable TraceReader trace;
        private int mouseButtons;
        private int mouseX = 10;
        private int mouseY = 10;
        /**
         * The frame at which the player left the game, {@code -1} while it plays.
         */
        private int leftFrame = -1;
        /**
         * How the player left: {@code leave} or {@code drop}.
         */
        private @Nullable String leftReason;

        private Seat(int index, @NotNull LiveMapSession session, @NotNull ViewCamera camera) {
            this.index   = index;
            this.session = session;
            this.camera  = camera;
        }

        private @NotNull Game game() {
            return this.session.getGame();
        }

        /**
         * @return whether the player is still in the game; a departed player's game is no longer stepped
         */
        private boolean present() {
            return this.leftFrame < 0;
        }
    }

    /**
     * The command line.
     *
     * @param data               the SC:R installation
     * @param map                the map file
     * @param out                the report file
     * @param script             the script, or {@code null}
     * @param frames             the frames of a run without a script
     * @param slot               the human lobby slot
     * @param frameTimeoutMillis the wall time one frame may take before the run counts as hung
     * @param timeLimitMillis    the wall time of the whole run
     * @param epmap              the trace file of a debug build, or {@code null}
     * @param profile            whether trigger work is counted
     * @param shotsDir           the folder of the shot pictures, or {@code null}
     * @param js                 the Enhanced Script folder that runs in the game, or {@code null}
     * @param lan                whether the game is a network game with one human instead of a single-player game
     * @param playerName         the name of the human player
     * @param players            the human players {@code --players} asks for, {@code 0} without it
     * @param desyncDir          the folder of the desync dump files, or {@code null} for a temporary one
     */
    record Options(@NotNull Path data, @NotNull Path map, @NotNull Path out, @Nullable Path script, int frames, int slot,
                   long frameTimeoutMillis, long timeLimitMillis, @Nullable Path epmap, boolean profile, @Nullable Path shotsDir,
                   @Nullable Path js, boolean lan, @NotNull String playerName, int players, @Nullable Path desyncDir) {
    }

    private RunnerMain(@NotNull Options options, @Nullable MtestScript script, @Nullable JsTest jsTest,
                       @Nullable List<JsTest.PlayerSpec> players) {
        this.options = options;
        this.script  = script;
        this.jsTest  = jsTest;
        this.players = players;
    }

    /**
     * Runs the command line.
     *
     * @param arguments the arguments
     * @throws Exception if the report cannot be written
     */
    public static void main(String @NotNull [] arguments) throws Exception {
        if (arguments.length > 0 && arguments[0].equals("--convert-mtest")) {
            convertMtest(arguments);
            return;
        }

        Options options;

        try {
            options = parseOptions(arguments);
        } catch (IllegalArgumentException exception) {
            exitWithUsage(exception.getMessage());
            return;
        }

        MtestScript script = null;
        JsTest jsTest = null;
        Path jsPackage = null;
        List<JsTest.PlayerSpec> players = null;

        if (options.players() > 0) {
            if (options.script() != null) {
                exitWithUsage("--players is for a run without a script; a JavaScript test names its players with // @players.");
                return;
            }

            if (options.slot() != 0) {
                exitWithUsage("--players takes the map's first human slots; --slot is not given with it.");
                return;
            }

            List<Integer> humanSlots;

            try {
                humanSlots = humanSlots(options.map());
            } catch (IOException | RuntimeException exception) {
                writeSkipped(options, ordered("status", "skipped", "reason", "map_error", "error",
                                              exception.getClass().getSimpleName() + ": " + exception.getMessage()), null);
                return;
            }

            int count = Math.min(options.players(), humanSlots.size());

            if (count >= JsTest.MINIMUM_PLAYERS) {
                players = new ArrayList<>();

                for (int index = 0; index < count; index++) {
                    players.add(new JsTest.PlayerSpec(humanSlots.get(index), DEFAULT_PLAYER_NAME + (index + 1)));
                }
            } else if (count == 1) {
                // The map has one human slot: the run is the single-player one, which the report names.
                players = List.of(new JsTest.PlayerSpec(humanSlots.getFirst(), DEFAULT_PLAYER_NAME));
            }
        }

        if (options.script() != null && options.script().getFileName().toString().endsWith(JsTest.EXTENSION)) {
            if (options.js() != null) {
                exitWithUsage("A .js test is its own script; --js is not given with it.");
                return;
            }

            try {
                jsTest = JsTest.load(options.script());
            } catch (IllegalArgumentException exception) {
                exitWithUsage(exception.getMessage());
                return;
            }

            String playerName = jsTest.playerName();
            JsTest.PlayerList declared = jsTest.problems().isEmpty() ? jsTest.players() : null;

            if (declared != null) {
                try {
                    players = jsTest.resolvePlayers(declared, humanSlots(options.map()));
                } catch (IOException | RuntimeException exception) {
                    writeSkipped(options, ordered("status", "skipped", "reason", "map_error", "error",
                                                  exception.getClass().getSimpleName() + ": " + exception.getMessage()), null);
                    return;
                }
            }

            if (!jsTest.problems().isEmpty()) {
                writeSkipped(options, ordered("status", "skipped", "reason", "js_error"),
                             ordered("status", "error", "problems", jsTest.problems()));
                return;
            }

            jsTest.setPlayerCount(players != null ? players.size() : 1);

            try {
                jsPackage = jsTest.writePackage();
            } catch (IOException exception) {
                writeSkipped(options, ordered("status", "skipped", "reason", "js_error"),
                             ordered("status", "error", "error", "The test package was not written: " + exception.getMessage()));
                return;
            }

            options = new Options(options.data(), options.map(), options.out(), options.script(), options.frames(), options.slot(),
                                  options.frameTimeoutMillis(), options.timeLimitMillis(), options.epmap(), options.profile(),
                                  options.shotsDir(), jsPackage, options.lan() || jsTest.usesChat(), playerName, options.players(),
                                  options.desyncDir());
        } else if (options.script() != null) {
            script = MtestScript.parse(Files.readAllLines(options.script(), StandardCharsets.UTF_8));

            if (script.getProblems().isEmpty() && !script.getShots().isEmpty() && options.shotsDir() == null) {
                exitWithUsage("The script has shot lines; --shots-dir is required.");
                return;
            }

            if (!script.getProblems().isEmpty()) {
                List<Object> problems = new ArrayList<>();

                for (MtestScript.Problem problem : script.getProblems()) {
                    problems.add(ordered("line", problem.line(), "code", problem.code(), "detail", problem.detail(), "usage", problem.usage()));
                }

                writeSkipped(options, ordered("status", "skipped", "reason", "script_error"), ordered("status", "error", "problems", problems));
                return;
            }
        }

        if (options.js() != null) {
            boolean armed;

            try {
                armed = armScript(options, jsTest);
            } finally {
                if (jsPackage != null) {
                    JsTest.deletePackage(jsPackage);
                }
            }

            if (!armed) {
                System.exit(0);
                return;
            }
        }

        if (System.getProperty("eud.debug") != null && jsTest == null) {
            DebugRun replay = new DebugRun(Path.of(System.getProperty("eud.debug")));
            if (replay.config.get("setup") instanceof Map<?,?> setup) {
                options = new Options(options.data(), options.map(), options.out(), options.script(), options.frames(), options.slot(),
                    options.frameTimeoutMillis(), options.timeLimitMillis(), options.epmap(), options.profile(), options.shotsDir(),
                    options.js(), Boolean.TRUE.equals(setup.get("lan")), (String)setup.get("name"), options.players(), options.desyncDir());
                if (setup.get("seats") instanceof List<?> seats && !seats.isEmpty()) {
                    var slots = humanSlots(options.map());
                    players = new ArrayList<>();
                    for (Object item : seats) {
                        Map<?,?> seat = (Map<?,?>)item;
                        int slot = ((Number)seat.get("slot")).intValue();
                        if (!slots.contains(slot)) throw new IOException("Replay slot no longer available: " + slot);
                        players.add(new JsTest.PlayerSpec(slot, (String)seat.get("name")));
                    }
                }
            }
        }
        RunnerMain runner = new RunnerMain(options, script, jsTest, players);

        runner.epmap = options.epmap();
        runner.run();
    }

    /**
     * Writes the report of a run that plays no game, and ends the process.
     */
    private static void writeSkipped(@NotNull Options options, @NotNull Map<String, Object> runtime, @Nullable Map<String, Object> script)
            throws IOException {
        Map<String, Object> report = baseReport();

        report.put("runtime", runtime);

        if (script != null) {
            report.put("script", script);
        }

        writeReport(options.out(), report);
        System.exit(0);
    }

    /**
     * @param map the map file
     * @return the map's human slots ({@code OWNR} {@link LobbyResolution#TYPE_OPEN}), 0..7 in slot order
     * @throws IOException if the map cannot be read
     */
    static @NotNull List<Integer> humanSlots(@NotNull Path map) throws IOException {
        byte[] mapData = MpqArchive.open(map).readFile("staredit\\scenario.chk");
        byte[] owners = ChkFile.parseTolerant(mapData).getSection(ChkFile.OWNER_SECTION);
        List<Integer> slots = new ArrayList<>();

        for (int slot = 0; owners != null && slot < JsTest.MAXIMUM_PLAYERS && slot < owners.length; slot++) {
            if (Byte.toUnsignedInt(owners[slot]) == LobbyResolution.TYPE_OPEN) {
                slots.add(slot);
            }
        }

        return slots;
    }

    /**
     * Creates the lobby of a LAN use-map-settings game whose humans are the given players, the way {@link MeleeGameSetup} lays out a
     * single-player use-map-settings lobby: the map's computer slots play as computers, its other human slots stay open, and each player
     * takes its slot with network id = its index.
     *
     * @param mapData the map's scenario bytes
     * @param players the human players, each with its slot
     * @return the lobby
     * @throws IOException if the map data is not a valid scenario
     */
    static @NotNull MeleeGameSetup networkSetup(byte @NotNull [] mapData, @NotNull List<JsTest.PlayerSpec> players) throws IOException {
        MeleeGameSetup probe = MeleeGameSetup.createUseMapSettings(mapData, players.getFirst().name(), ScrRaceIds.TERRAN, 0, 6);
        ChkFile map = probe.getMap();
        byte[] owners = map.requireSection(ChkFile.OWNER_SECTION);
        byte[] sides = map.getSection(ChkFile.RACE_SECTION);
        byte[] forceData = map.getSection(ChkFile.FORCE_SECTION);
        int slotCount = 12;
        int playable = 8;
        int forceCount = 4;
        int forceFlagsOffset = 16;
        LobbyResolution.Table table = new LobbyResolution.Table();

        for (int slot = 0; slot < slotCount; slot++) {
            table.templateType[slot] = slot < owners.length ? Byte.toUnsignedInt(owners[slot]) : 0;
            table.templateRace[slot] = sides != null && slot < sides.length ? Byte.toUnsignedInt(sides[slot]) : 0;
            table.savedType[slot]    = table.templateType[slot];
        }

        for (int slot = 0; slot < playable; slot++) {
            int force = forceData != null && forceData.length >= playable ? Byte.toUnsignedInt(forceData[slot]) : 0;
            int templateRace = table.templateRace[slot];

            table.type[slot]         = table.templateType[slot];
            table.race[slot]         = templateRace;
            table.team[slot]         = force + 1;
            table.templateTeam[slot] = force + 1;

            if (table.templateType[slot] == LobbyResolution.TYPE_COMPUTER) {
                table.race[slot] = templateRace == ScrRaceIds.USER_SELECTABLE ? ScrRaceIds.RANDOM : templateRace;
                table.name[slot] = "Computer";
            }
        }

        for (int index = 0; index < players.size(); index++) {
            JsTest.PlayerSpec player = players.get(index);
            int slot = player.slot();

            table.playerId[slot] = index;
            table.type[slot]     = MeleeGameSetup.TYPE_HUMAN;
            table.race[slot]     = table.templateRace[slot] == ScrRaceIds.USER_SELECTABLE ? ScrRaceIds.TERRAN : table.templateRace[slot];
            table.name[slot]     = player.name();
        }

        System.arraycopy(probe.getUseMapSettingsMeleeUnitPlayers(), 0, table.selectableRace, 0, playable);

        for (int force = 0; force < forceCount; force++) {
            table.forceFlags[force] = forceData != null && forceData.length >= forceFlagsOffset + forceCount
                                      ? Byte.toUnsignedInt(forceData[forceFlagsOffset + force]) : 0;
        }

        table.tileset = map.getTileset();

        GameTemplate template = GameTemplate.USE_MAP_SETTINGS;

        return MeleeGameSetup.createNetwork(mapData, players.getFirst().name(), table,
                                            new LobbyResolution.Options(true, true, 0, template.getOption(GameTemplate.START_POSITIONS) != 0,
                                                                        template.getOption(GameTemplate.TOURNAMENT) != 0),
                                            template, 6, true);
    }

    /**
     * Checks the Enhanced Script folder of {@code --js} and arms {@link JsScriptExtension} with its package. The package is joined to a copy
     * of the map's bytes in memory, the way the script tool's {@code pack} writes it, and read back as a map trailer; the map file is not
     * changed and the game loads it as the build wrote it. A folder with check errors, or one that cannot be packed, writes a report that
     * names every finding and runs no game.
     *
     * @param options the command line
     * @param jsTest  the JavaScript test whose package the folder is, or {@code null} for a plain {@code --js} folder
     * @return {@code true} if the script is armed, {@code false} if the report of a script that cannot run was written
     * @throws IOException if the report cannot be written
     */
    private static boolean armScript(@NotNull Options options, @Nullable JsTest jsTest) throws IOException {
        Path folder = options.js();
        List<Object> findings = new ArrayList<>();
        int errors;

        try {
            List<ScriptFinding> checked = ScriptCheckUtils.check(folder);

            for (ScriptFinding finding : checked) {
                findings.add(ordered("file", finding.getFile(), "line", finding.getLine(), "severity", finding.getSeverity().getLabel(),
                                     "message", finding.getMessage()));
            }

            errors = ScriptCheckUtils.countErrors(checked);

            if (errors == 0) {
                String name = options.map().getFileName().toString();
                ScriptPackage scriptPackage = ScriptPackage.readFolder(folder);
                byte[] packed = ScriptStorageUtils.writePackage(Files.readAllBytes(options.map()), name, scriptPackage);
                ScriptTrailer trailer = ScriptStorageUtils.readTrailer(packed, name);

                if (trailer == null) {
                    throw new IOException("The script package of " + folder + " was not written.");
                }

                JsScriptExtension.arm(trailer, findings);

                return true;
            }
        } catch (IOException | RuntimeException exception) {
            findings.add(ordered("file", folder.toString(), "line", 0, "severity", "error", "message",
                                 exception.getClass().getSimpleName() + ": " + exception.getMessage()));
        }

        Map<String, Object> report = baseReport();

        report.put("runtime", ordered("status", "skipped", "reason", "js_error"));

        if (jsTest != null) {
            List<Object> problems = new ArrayList<>();

            for (Object finding : findings) {
                Map<?, ?> fields = (Map<?, ?>) finding;

                if ("error".equals(fields.get("severity"))) {
                    problems.add(ordered("line", fields.get("line"), "code", "js_check", "detail", fields.get("file") + ": " + fields.get("message"),
                                         "usage", "JavaScript that Rhino 1.8.1 runs: no class, async/await, spread or import/export"));
                }
            }

            report.put("script", ordered("status", "error", "problems", problems));
        }

        report.put("js", ordered("status", "check_error", "findings", findings));
        writeReport(options.out(), report);

        return false;
    }

    /**
     * {@code --convert-mtest <in.mtest> <out.test.js>}: writes the JavaScript test of a {@code .mtest} script ({@link MtestConverter}); a
     * script with problems is listed on the standard error and nothing is written.
     */
    private static void convertMtest(String @NotNull [] arguments) throws IOException {
        if (arguments.length != 3 || !arguments[2].endsWith(JsTest.EXTENSION)) {
            System.err.println("usage: eud-runner --convert-mtest <in.mtest> <out.test.js>");
            System.exit(2);
            return;
        }

        List<MtestScript.Problem> problems = MtestConverter.convert(Path.of(arguments[1]), Path.of(arguments[2]));

        for (MtestScript.Problem problem : problems) {
            System.err.println("line " + problem.line() + ": " + problem.code() + ": " + problem.detail() + " (" + problem.usage() + ")");
        }

        System.exit(problems.isEmpty() ? 0 : 1);
    }

    private static void exitWithUsage(@NotNull String message) {
        System.err.println("eud-runner: " + message);
        System.err.println("usage: eud-runner --data <SC:R folder> --map <scx|scm> --out <report.json> [--script <file.mtest|NAME.test.js>] " +
                           "[--frames N] [--slot N] [--frame-timeout-ms N] [--time-limit-ms N] [--epmap <output.epmap>] [--profile] " +
                           "[--shots-dir <folder>] [--js <script folder>] [--lan] [--players N (2-8)] [--desync-dir <folder>]");
        System.exit(2);
    }

    /**
     * @return whether the run plays several human players
     */
    private boolean isMultiplayer() {
        return this.players != null && this.players.size() > 1;
    }

    private void run() throws Exception {
        AtomicReference<Map<String, Object>> finished = new AtomicReference<>();
        Thread worker = new Thread(() -> finished.set(this.simulate()), "eud-runner-simulation");

        worker.setDaemon(true);
        worker.start();

        while (worker.isAlive()) {
            worker.join(100);

            long now = System.nanoTime();

            if (worker.isAlive() && this.simulating && !this.rendering &&
                (now - this.lastProgressNanos) / 1_000_000 > this.options.frameTimeoutMillis()) {
                this.writeAbandoned("hang", "No frame finished within " + this.options.frameTimeoutMillis() + " ms.");
                return;
            }

            // A shot's own bound ends its wait (ShotRenderer); the time limit then stops the run at its next frame.
            if (worker.isAlive() && !this.rendering &&
                (now - this.startNanos) / 1_000_000 > this.options.timeLimitMillis() + this.options.frameTimeoutMillis()) {
                this.writeAbandoned("timeout", "The run did not finish within " + this.options.timeLimitMillis() + " ms.");
                return;
            }
        }

        writeReport(this.options.out(), finished.get());
        System.exit(0);
    }

    /**
     * Writes the report of a run whose simulation thread does not return, and ends the process.
     */
    private void writeAbandoned(@NotNull String status, @NotNull String error) throws IOException {
        Map<String, Object> report = baseReport();

        Map<String, Object> runtime = ordered("status", status, "frame", this.frame, "error", error);

        this.putTrace(runtime);
        report.put("runtime", runtime);
        this.putPlayers(report);
        report.put("framesRun", this.frame);
        report.put("framesPlanned", this.plannedFrames());
        this.putScript(report, status.equals("hang") ? "failed" : "incomplete");

        if (this.options.js() != null) {
            report.put("js", JsScriptExtension.report(this.jsTest != null ? this.jsTest.leaderIndex() : 0));
        }
        report.put("loadMs", this.loadMillis);
        report.put("elapsedMs", (System.nanoTime() - this.startNanos) / 1_000_000);
        writeReport(this.options.out(), report);
        Runtime.getRuntime().halt(0);
    }

    private long plannedFrames() {
        // A JavaScript test plans no frame count: it runs until test(t) returns.
        return this.script != null ? this.script.getPlannedFrames() : this.jsTest != null ? 0 : this.options.frames();
    }

    /**
     * Adds the players of the run: {@code players} with each one's index, map slot (1 for {@code P1}) and name, and how many
     * {@code --players} asked for.
     */
    private void putPlayers(@NotNull Map<String, Object> report) {
        if (this.options.players() > 0) {
            report.put("playersRequested", this.options.players());
        }

        if (this.players != null) {
            List<Object> list = new ArrayList<>();

            for (int index = 0; index < this.players.size(); index++) {
                JsTest.PlayerSpec player = this.players.get(index);

                Map<String, Object> entry = ordered("index", index + 1, "slot", player.slot() + 1, "name", player.name());
                Seat seat = index < this.seats.size() ? this.seats.get(index) : null;

                if (seat != null && !seat.present()) {
                    entry.put("left", ordered("frame", seat.leftFrame, "reason", seat.leftReason));
                }

                list.add(entry);
            }

            report.put("players", list);
        }
    }

    private @NotNull Map<String, Object> simulate() {
        Map<String, Object> report = baseReport();
        MessageLayout layout = null;
        MessageLines.TextLayout lineLayout;
        CascStorage[] opened = new CascStorage[1];

        try (GameData gameData = loadGameData(this.options.data(), opened)) {
            if (System.getProperty("eud.debug") != null) {
                this.debug = new DebugRun(Path.of(System.getProperty("eud.debug")));
                report.put("debug", this.debug.result);
                this.debug.result.put("setup", Map.of("lan", this.options.lan(), "name", this.options.playerName(),
                    "seats", this.players == null ? List.of() : this.players.stream()
                        .map(p -> Map.of("slot", p.slot(), "name", p.name())).toList()));
                this.debug.attach(() -> this.frame, () -> this.lastProgressNanos = System.nanoTime());
            }
            CascStorage storage = opened[0];
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage, gameData.getAddedGraphics());
            String locale = GameLocaleUtils.select(null, this.options.data(), storage);

            try {
                layout     = MessageLayout.load(resources, locale);
                lineLayout = layout.getLayout();
            } catch (IOException | RuntimeException | LinkageError error) {
                // Without the client's font metrics the lines are not wrapped; the report says so.
                lineLayout = text -> new int[]{text.length};
                report.put("messageLayoutError", error.getClass().getSimpleName() + ": " + error.getMessage());
            }

            // The renderer is made at the first shot; GL starts there.
            this.shotStorage   = storage;
            this.shotResources = resources;
            this.shotLocale    = locale;

            byte[] mapData = MpqArchive.open(this.options.map()).readFile("staredit\\scenario.chk");

            if (this.isMultiplayer()) {
                this.startMultiplayer(gameData, mapData, lineLayout, this.players);
            } else {
                this.startSingle(gameData, mapData, lineLayout);
            }

            Seat lead = this.seats.getFirst();
            List<Game> started = new ArrayList<>();

            for (Seat seat : this.seats) {
                started.add(seat.game());
            }

            this.game  = lead.game();
            this.games = List.copyOf(started);

            if (this.options.profile()) {
                this.profiler = new Profiler(lead.trace);
                this.profiler.attach(lead.game());
            }
            this.loadMillis        = (System.nanoTime() - this.startNanos) / 1_000_000;
            this.lastProgressNanos = System.nanoTime();
            this.simulating        = true;

            String stoppedBy;
            if (this.debug == null) {
                stoppedBy = this.script != null ? this.runScript(lead)
                    : this.jsTest != null ? this.jsTest.run(this.jsHost(), this.options.frames())
                    : this.advance(this.options.frames());
            } else {
                this.debug.observe(this.frame, this.games, this::putTrace);
                if (this.jsTest != null) {
                    stoppedBy = this.jsTest.run(this.debug.record(this.jsHost()), this.options.frames());
                } else if (this.script != null) {
                    throw new IllegalArgumentException("Debugging requires JavaScript or a frame count");
                } else {
                    stoppedBy = this.debug.explore(this.jsHost(), this.options.frames(), this.games, () -> {
                        var held = new HashSet<>(lead.heldKeys);
                        int x = lead.mouseX;
                        int y = lead.mouseY;
                        int buttons = lead.mouseButtons;
                        int frame = this.frame;
                        int screenX = lead.camera.getScreenX();
                        int screenY = lead.camera.getScreenY();
                        return () -> {
                            lead.heldKeys.clear();
                            lead.heldKeys.addAll(held);
                            lead.mouseButtons = buttons;
                            lead.mouseX = x;
                            lead.mouseY = y;
                            lead.camera.moveTo(screenX, screenY);
                            this.frame = frame;
                        };
                    });
                }
                this.debug.finish(this.frame, this.games);
            }

            this.simulating = false;

            Exception failure = this.failure();

            if (failure != null) {
                Map<String, Object> runtime = failureReport(failure, this.frame);

                this.putTrace(runtime);
                report.put("runtime", runtime);
            } else if ("desync".equals(stoppedBy) && this.desync != null) {
                report.put("runtime", this.desync);
            } else if ("deadlock".equals(stoppedBy)) {
                Map<String, Object> runtime = ordered("status", "hang", "frame", this.frame, "error",
                                                      "The players' games wait for each other's turns (deadlock).");

                this.putTrace(runtime);
                report.put("runtime", runtime);
            } else {
                Map<String, Object> runtime = ordered("status", "ok");

                if (stoppedBy != null) {
                    runtime.put("stoppedBy", stoppedBy);
                    runtime.put("frame", this.frame);
                }

                Seat last = this.leadSeat() != null ? this.leadSeat() : lead;

                if (last.session.getOutcome() != null) {
                    runtime.put("outcome", last.session.getOutcome());
                }

                report.put("runtime", runtime);
            }

            // The installed storage closes with gameData, so the final state is read here.
            if (failure == null || classify(failure).equals("unsupported")) {
                this.putState(report);
            }

            this.closeRenderers(layout);
        } catch (Throwable error) {
            this.simulating = false;
            this.closeRenderers(layout);

            Map<String, Object> runtime = failureReport(error, this.frame);

            this.putTrace(runtime);
            report.put("runtime", runtime);
        }

        this.putPlayers(report);
        report.put("framesRun", this.frame);
        report.put("framesPlanned", this.plannedFrames());

        @SuppressWarnings("unchecked")
        String runtimeStatus = (String) ((Map<String, Object>) report.get("runtime")).get("status");

        this.putScript(report, switch (runtimeStatus) {
            case "unsupported" -> "inconclusive";
            case "failed", "hang", "desync" -> "failed";
            default -> null;
        });

        if (this.profiler != null) {
            report.put("profile", this.profiler.report());
        }

        if (this.options.js() != null) {
            report.put("js", JsScriptExtension.report(this.jsTest != null ? this.jsTest.leaderIndex() : 0));
        }

        if (!this.interfaceErrors.isEmpty()) {
            report.put("interfaceErrors", List.copyOf(this.interfaceErrors));
        }

        report.put("loadMs", this.loadMillis);
        report.put("elapsedMs", (System.nanoTime() - this.startNanos) / 1_000_000);

        return report;
    }

    /**
     * Starts the game of a run with one human: single-player, or with {@code --lan} a network game the player is alone in.
     */
    private void startSingle(@NotNull GameData gameData, byte @NotNull [] mapData, MessageLines.@NotNull TextLayout lineLayout)
            throws IOException {
        MeleeGameSetup setup = MeleeGameSetup.createUseMapSettings(mapData, this.options.playerName(), ScrRaceIds.TERRAN, this.options.slot(), 6);
        LiveGame live = new LiveGame(setup, SEED);

        if (this.options.lan()) {
            // Turns start with the Sync command, as a network game's do: a map that queues its own commands (EUD writes to the
            // outgoing turn) appends them after it.
            live.attachNetwork(new LoopbackTransport(), LAN_TURNS_IN_TRANSIT);
        }

        if (this.jsTest != null) {
            JsScriptExtension.prepare(this.jsTest.globals());
        } else {
            JsScriptExtension.prepare(null);
        }

        LiveMapSession session = LiveMapSession.start(gameData, live, this.options.map(), lineLayout);
        Seat seat = new Seat(0, session, new ViewCamera(session.getGame()));

        seat.camera.placeStartScreen(live.getLocalPlayer());

        if (live.isNetworkGame()) {
            // As the client after the session start: the Sync records take the camera's top tile row for their drawn rows.
            ViewCamera view = seat.camera;

            live.setSyncSource(session.getGame(), () -> Math.max(0, view.getScreenY() / SYNC_ROW_HEIGHT));
        }

        seat.trace = this.epmap != null ? TraceReader.load(this.epmap) : null;
        this.seats.add(seat);
    }

    /**
     * Starts one game per player of a multiplayer run, each a LAN game with the player as its local player, joined by one
     * {@link LockstepHub}. Each game gets its own script runtime and unit finder search counter, as on its own machine.
     */
    private void startMultiplayer(@NotNull GameData gameData, byte @NotNull [] mapData, MessageLines.@NotNull TextLayout lineLayout,
                                  @NotNull List<JsTest.PlayerSpec> players) throws IOException {
        int[] ids = new int[players.size()];

        for (int index = 0; index < ids.length; index++) {
            ids[index] = index;
        }

        LockstepHub hub = new LockstepHub(ids);

        this.hub = hub;

        Path folder = this.options.desyncDir();

        if (folder != null) {
            Files.createDirectories(folder);
        } else {
            folder = Files.createTempDirectory("eud-desync-");
        }

        this.desyncFolder = folder;

        String mapName = this.options.map().getFileName().toString();
        String build = "eud-runner " + RunnerMain.class.getPackage().getImplementationVersion();

        for (int index = 0; index < players.size(); index++) {
            LiveGame live = new LiveGame(networkSetup(mapData, players), SEED, index);

            live.attachNetwork(hub.transport(index), LAN_TURNS_IN_TRANSIT);

            if (this.jsTest != null) {
                JsScriptExtension.prepare(this.jsTest.globals());
            } else {
                JsScriptExtension.prepare(null);
            }

            LiveMapSession session = LiveMapSession.start(gameData, live, this.options.map(), lineLayout, true);
            Seat seat = new Seat(index, session, new ViewCamera(session.getGame()));
            ViewCamera view = seat.camera;

            view.placeStartScreen(live.getLocalPlayer());
            live.setSyncSource(session.getGame(), () -> Math.max(0, view.getScreenY() / SYNC_ROW_HEIGHT));
            live.getDesyncReport().setTarget(WORK.getRoot(), folder, mapName, build);
            seat.trace = this.epmap != null ? TraceReader.load(this.epmap) : null;
            this.seats.add(seat);
        }
    }

    /**
     * @return the first failure of a player's game, or {@code null}
     */
    private @Nullable Exception failure() {
        for (Seat seat : this.seats) {
            Exception failure = seat.session.getFailure();

            if (failure != null) {
                return failure;
            }
        }

        return null;
    }

    /**
     * Opens the installed storage and loads its game data, which owns the storage from then on.
     *
     * @param data   the SC:R installation
     * @param opened receives the opened storage
     * @return the game data
     * @throws IOException if the storage cannot be opened or a table cannot be loaded
     */
    private static @NotNull GameData loadGameData(@NotNull Path data, @Nullable CascStorage @NotNull [] opened) throws IOException {
        CascStorage storage = CascStorage.open(data, WORK.getRoot().getCompute());

        try {
            GameData gameData = GameData.load(storage);

            opened[0] = storage;

            return gameData;
        } catch (IOException | RuntimeException | Error exception) {
            try {
                storage.close();
            } catch (RuntimeException | Error closeFailure) {
                exception.addSuppressed(closeFailure);
            }

            throw exception;
        }
    }

    /**
     * Closes the shot renderer and the message metrics before the storage they read closes.
     */
    private void closeRenderers(@Nullable MessageLayout layout) {
        ShotRenderer renderer = this.shotRenderer;

        if (renderer != null) {
            renderer.close();
        }

        if (layout != null) {
            layout.close();
        }
    }

    /**
     * Adds the running epScript statements of a debug build: {@code where} the innermost, {@code trace} the stack outermost first, of
     * player 1's game, and in a multiplayer run {@code playerTraces} with the other players' games'.
     */
    private void putTrace(@NotNull Map<String, Object> runtime) {
        List<Game> current = this.games;

        if (this.epmap == null || current == null || this.seats.size() != current.size()) {
            return;
        }

        List<Object> others = new ArrayList<>();
        // The first player still in the game is the run's own trace; a departed player's game stopped where it left.
        Seat leading = this.leadSeat();
        int top = leading != null ? leading.index : 0;

        for (int index = 0; index < current.size(); index++) {
            TraceReader reader = this.seats.get(index).trace;
            Map<String, Object> target = index == top ? runtime : ordered("player", index + 1);

            if (index != top && !this.seats.get(index).present()) {
                target.put("left", true);
            }

            if (reader == null) {
                continue;
            }

            try {
                List<String> stack = reader.readStack(current.get(index));

                target.put("where", TraceReader.top(stack));
                target.put("trace", stack);
            } catch (RuntimeException error) {
                target.put("traceError", error.getClass().getSimpleName() + ": " + error.getMessage());
            }

            if (index != top) {
                others.add(target);
            }
        }

        if (!others.isEmpty()) {
            runtime.put("playerTraces", others);
        }
    }

    /**
     * Adds the final message lines (player 1's as {@code screenText}, the others' as {@code playerScreens}) and the live unit count.
     */
    private void putState(@NotNull Map<String, Object> report) {
        try {
            GameReads reads = new GameReads(this.seats.getFirst().game());

            report.put("screenText", reads.messageLines());
            report.put("units", reads.liveUnits());

            if (this.seats.size() > 1) {
                List<Object> screens = new ArrayList<>();

                for (int index = 1; index < this.seats.size(); index++) {
                    screens.add(ordered("player", index + 1, "screenText", new GameReads(this.seats.get(index).game()).messageLines()));
                }

                report.put("playerScreens", screens);
            }
        } catch (RuntimeException error) {
            // A game that stopped may not be readable; the report says why the state is missing.
            report.put("readError", error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    /**
     * Adds the script section: every expect result, then the expects never reached.
     *
     * @param report         the report
     * @param runtimeVerdict the script status the runtime decides, or {@code null} when the expects decide
     */
    private void putScript(@NotNull Map<String, Object> report, @Nullable String runtimeVerdict) {
        if (this.jsTest != null) {
            report.put("script", this.jsTest.section(runtimeVerdict));
            return;
        }

        if (this.script == null) {
            return;
        }

        List<Object> results;
        Set<Integer> reached = new HashSet<>();

        synchronized (this.expects) {
            results = new ArrayList<>(this.expects);

            for (Map<String, Object> result : this.expects) {
                reached.add((Integer) result.get("line"));
            }
        }

        boolean unreached = false;

        for (MtestScript.Step step : this.script.getSteps()) {
            if (step instanceof MtestScript.Expect expect && !reached.contains(expect.line())) {
                results.add(ordered("line", expect.line(), "expect", expect.source(), "ok", false, "notReached", true));
                unreached = true;
            }
        }

        boolean allPassed = results.stream().allMatch(result -> Boolean.TRUE.equals(((Map<?, ?>) result).get("ok")));
        String status = runtimeVerdict != null ? runtimeVerdict : unreached ? "incomplete" : allPassed ? "passed" : "failed";
        Map<String, Object> section = ordered("status", status, "expects", results);

        if (!this.script.getShots().isEmpty()) {
            section.put("shots", this.shotResults());

            ShotRenderer renderer = this.shotRenderer;

            if (renderer != null && !renderer.getWarnings().isEmpty()) {
                section.put("shotWarnings", renderer.getWarnings());
            }
        }

        report.put("script", section);
    }

    /**
     * @return every shot result, then the shots never reached
     */
    private @NotNull List<Object> shotResults() {
        List<Object> results;
        Set<Integer> taken = new HashSet<>();

        synchronized (this.shots) {
            results = new ArrayList<>(this.shots);

            for (Map<String, Object> shot : this.shots) {
                taken.add((Integer) shot.get("line"));
            }
        }

        for (MtestScript.Shot shot : this.script.getShots()) {
            if (!taken.contains(shot.line())) {
                results.add(ordered("line", shot.line(), "name", shot.name(), "notReached", true));
            }
        }

        return results;
    }

    /**
     * Runs the script steps.
     *
     * @return why the run stopped before the script ended, or {@code null}
     */
    private @Nullable String runScript(@NotNull Seat seat) {
        Game game = seat.game();

        for (MtestScript.Step step : this.script.getSteps()) {
            String stopped = switch (step) {
                case MtestScript.Wait wait -> this.advance(wait.frames());
                case MtestScript.KeyStep key -> switch (key.action()) {
                    case HOLD -> this.holdKey(seat, key.virtualKey(), key.frames());
                    case DOWN -> {
                        seat.heldKeys.add(key.virtualKey());
                        yield null;
                    }
                    case UP -> {
                        this.releaseKey(seat, key.virtualKey());
                        yield null;
                    }
                };
                case MtestScript.MouseStep mouse -> switch (mouse.action()) {
                    case CLICK -> this.click(seat, mouse.x(), mouse.y(), mouse.button(), mouse.frames());
                    case PRESS -> {
                        this.press(seat, mouse.x(), mouse.y(), mouse.button());
                        yield null;
                    }
                    case RELEASE -> {
                        this.release(seat, mouse.button());
                        yield null;
                    }
                };
                case MtestScript.View view -> {
                    this.view(seat, view.x(), view.y());
                    yield null;
                }
                case MtestScript.Chat chat -> {
                    this.chat(seat, chat.text());
                    yield null;
                }
                case MtestScript.Expect expect -> {
                    this.expects.add(evaluate(game, expect, this.frame));
                    yield null;
                }
                case MtestScript.Shot shot -> {
                    this.shots.add(this.shoot(seat, shot.line(), shot.name()));
                    yield null;
                }
            };

            if (stopped != null) {
                return stopped;
            }
        }

        return null;
    }

    /**
     * @return the runner's actions for a JavaScript test of this run
     */
    private @NotNull JsTest.Host jsHost() {
        return new JsTest.Host() {
            @Override
            public @Nullable String advance(int frames) {
                return RunnerMain.this.advance(frames);
            }

            @Override
            public @Nullable String holdKey(int player, int virtualKey, int frames) {
                return RunnerMain.this.holdKey(RunnerMain.this.seat(player), virtualKey, frames);
            }

            @Override
            public void keyDown(int player, int virtualKey) {
                RunnerMain.this.seat(player).heldKeys.add(virtualKey);
            }

            @Override
            public void keyUp(int player, int virtualKey) {
                RunnerMain.this.releaseKey(RunnerMain.this.seat(player), virtualKey);
            }

            @Override
            public @Nullable String click(int player, int x, int y, int button, int frames) {
                return RunnerMain.this.click(RunnerMain.this.seat(player), x, y, button, frames);
            }

            @Override
            public @Nullable String clickScreen(int player, int x, int y, int button, int frames) {
                return RunnerMain.this.clickScreen(RunnerMain.this.seat(player), x, y, button, frames);
            }

            @Override
            public void mouse(int player, int x, int y) {
                RunnerMain.this.mouse(RunnerMain.this.seat(player), x, y);
            }

            @Override
            public void press(int player, int x, int y, int button) {
                RunnerMain.this.press(RunnerMain.this.seat(player), x, y, button);
            }

            @Override
            public void release(int player, int button) {
                RunnerMain.this.release(RunnerMain.this.seat(player), button);
            }

            @Override
            public void view(int player, int x, int y) {
                RunnerMain.this.view(RunnerMain.this.seat(player), x, y);
            }

            @Override
            public boolean chat(int player, @NotNull String text) {
                return RunnerMain.this.chat(RunnerMain.this.seat(player), text);
            }

            @Override
            public @NotNull Map<String, Object> shot(int player, int line, @NotNull String name) {
                return RunnerMain.this.shoot(RunnerMain.this.seat(player), line, name);
            }

            @Override
            public int frame() {
                return RunnerMain.this.frame;
            }

            @Override
            public @NotNull GameReads reads(int player) {
                return new GameReads(RunnerMain.this.seat(player).game());
            }

            @Override
            public boolean present(int player) {
                return RunnerMain.this.seat(player).present();
            }

            @Override
            public void leave(int player, boolean drop) {
                RunnerMain.this.leave(RunnerMain.this.seat(player), drop);
            }

            @Override
            public @NotNull List<String> text(int player) {
                return new GameReads(RunnerMain.this.seat(player).game()).messageLines();
            }
        };
    }

    /**
     * @return the first player still in the game, or {@code null} once every player left
     */
    private @Nullable Seat leadSeat() {
        for (Seat seat : this.seats) {
            if (seat.present()) {
                return seat;
            }
        }

        return null;
    }

    /**
     * Makes a player of a multiplayer run leave the game, as its machine would: a departure ({@link LiveGame#leaveNetwork}, reason
     * {@link LiveGame#LEAVE_REASON}) or a drop (the others' drop of a player whose turns stopped, reason {@link PlayerDeparture#DROP_REASON}),
     * without the waiting dialog. The others take its Leave Game command once they received every turn it sent; its own game stops here.
     */
    private void leave(@NotNull Seat seat, boolean drop) {
        LockstepHub exchange = Objects.requireNonNull(this.hub, "A player leaves only a multiplayer run.");

        if (!seat.present()) {
            return;
        }

        // What the player's transport does on a departure (LiveGame#leaveNetwork) or the others' on a drop.
        exchange.depart(seat.index, drop ? PlayerDeparture.DROP_REASON : LiveGame.LEAVE_REASON.getCode());

        seat.heldKeys.clear();
        seat.mouseButtons = 0;
        seat.leftFrame    = this.frame;
        seat.leftReason   = drop ? "drop" : "leave";
    }

    /**
     * @param player the 1-based player index
     * @return the player's seat
     */
    private @NotNull Seat seat(int player) {
        return this.seats.get(player - 1);
    }

    /**
     * Holds a key for some frames, then releases it.
     *
     * @return why the run stopped early, or {@code null}
     */
    private @Nullable String holdKey(@NotNull Seat seat, int virtualKey, int frames) {
        seat.heldKeys.add(virtualKey);

        String result = this.advance(frames);

        this.releaseKey(seat, virtualKey);

        return result;
    }

    /**
     * Holds a mouse button at a map pixel for some frames, then releases it.
     *
     * @return why the run stopped early, or {@code null}
     */
    private @Nullable String click(@NotNull Seat seat, int x, int y, int button, int frames) {
        this.press(seat, x, y, button);

        String result = this.advance(frames);

        this.release(seat, button);

        return result;
    }

    /**
     * Moves the pointer to a pixel of the game screen, lets one frame pass with it resting there (a map that arms a button while the pointer is
     * over it sees the hover before the press, as with a hand), then holds a mouse button for some frames and releases it; the screen does
     * not move.
     *
     * @return why the run stopped early, or {@code null}
     */
    private @Nullable String clickScreen(@NotNull Seat seat, int x, int y, int button, int frames) {
        this.mouse(seat, x, y);

        String result = this.advance(1);

        if (result != null) {
            return result;
        }

        seat.mouseButtons |= button;
        this.pressOnMap(seat, button);

        result = this.advance(frames);

        this.release(seat, button);

        return result;
    }

    /**
     * Moves the pointer to a pixel of the game screen; the screen and the buttons stay as they are.
     */
    private void mouse(@NotNull Seat seat, int x, int y) {
        seat.mouseX = x;
        seat.mouseY = y;
        applyMouse(seat);
    }

    private void press(@NotNull Seat seat, int x, int y, int button) {
        pointAt(seat, x, y);
        seat.mouseButtons |= button;
        this.pressOnMap(seat, button);
    }

    private void release(@NotNull Seat seat, int button) {
        seat.mouseButtons &= ~button;
        applyMouse(seat);
        this.releaseOnMap(seat, button);
    }

    private void view(@NotNull Seat seat, int x, int y) {
        // The pointer keeps its place on the screen; the next frame supplies the moved camera.
        seat.camera.centerOn(x, y);
        applyMouse(seat);
    }

    /**
     * Enters a chat line as the chat box on Enter. A network game's writes the sender's own line at once, in a multiplayer run on every
     * player's machine at the same frame; a single-player game's checks the line as a cheat and writes none. Not recorded for a replay, and
     * no cheat is applied.
     *
     * @return {@code true} if the game is a network game and wrote the line
     */
    private boolean chat(@NotNull Seat seat, @NotNull String text) {
        if (!seat.session.getLive().isNetworkGame()) {
            return false;
        }

        int sender = seat.session.getLive().getLocalPlayer();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        for (Seat other : this.seats) {
            if (other.present()) {
                other.game().getInterfaceLink().getMessageLines().writeChat(sender, bytes);
            }
        }

        return true;
    }

    /**
     * Advances frames with the held input.
     *
     * @return why the run stopped early ({@code failure}, {@code time_limit}, {@code game_ended}, and in a multiplayer run {@code desync}
     * or {@code deadlock}), or {@code null}
     */
    private @Nullable String advance(int frames) {
        int target = this.frame + frames;
        int stalls = 0;

        while (this.frame < target) {
            // The first player still in the game counts the frames; once every player left, the run is over.
            Seat lead = this.leadSeat();

            if (lead == null) {
                return "game_ended";
            }

            if (this.failure() != null) {
                return "failure";
            }

            if ((System.nanoTime() - this.startNanos) / 1_000_000 > this.options.timeLimitMillis()) {
                return "time_limit";
            }

            int before = lead.game().getCurrentFrame();

            if (this.seats.size() == 1) {
                applyInput(lead);
                lead.session.stepFrame();
            } else if (!this.stepEveryGame()) {
                return this.failure() != null ? "failure" : "deadlock";
            }

            int after = lead.game().getCurrentFrame();

            if (after == before) {
                if (this.failure() != null) {
                    return "failure";
                }

                if (++stalls > STALL_LIMIT) {
                    return "game_ended";
                }
            } else {
                stalls = 0;
                this.frame += after - before;

                for (Seat seat : this.seats) {
                    if (!seat.present()) {
                        continue;
                    }

                    // As the client: a screen the game stored and the trigger Center View move the camera before the interface follows.
                    seat.camera.followFrame();

                    if (seat.clientInterface != null) {
                        seat.clientInterface.followFrame();
                    }
                }

                if (this.profiler != null) {
                    this.profiler.endFrame(lead.game(), this.frame);
                }
            }

            this.lastProgressNanos = System.nanoTime();

            if (this.debug != null && after != before) {
                this.debug.observe(this.frame, this.games, this::putTrace);
            }
            if (this.seats.size() > 1 && this.checkSync()) {
                return "desync";
            }

            if (lead.session.getOutcome() != null) {
                return "game_ended";
            }
        }

        return this.failure() != null ? "failure" : null;
    }

    /**
     * Steps every player's game once: each game takes its turn step when every player's turn of it has arrived, so the games are stepped in
     * passes until each one has run.
     *
     * @return {@code false} if a pass ran no game while some still wait (a deadlock) or a game failed
     */
    private boolean stepEveryGame() {
        boolean[] done = new boolean[this.seats.size()];

        while (true) {
            boolean waiting = false;
            boolean ran = false;

            for (int index = 0; index < done.length; index++) {
                Seat seat = this.seats.get(index);

                // A departed player's game is no longer stepped.
                if (done[index] || !seat.present()) {
                    done[index] = true;
                    continue;
                }

                applyInput(seat);

                if (seat.session.stepFrame()) {
                    done[index] = true;
                    ran         = true;
                } else {
                    waiting = true;
                }

                if (seat.session.getFailure() != null) {
                    return false;
                }
            }

            if (!waiting) {
                return true;
            }

            if (!ran) {
                return false;
            }
        }
    }

    /**
     * Supplies a player's held keys and mouse to its game, as the client does before every frame.
     */
    private static void applyInput(@NotNull Seat seat) {
        Game game = seat.game();

        for (int key : seat.heldKeys) {
            game.getInterfaceLink().getLocalKeyStates().setState(key, 1);
            game.getInterfaceLink().getLocalKeyStates().setAsyncPressed(key, true);
        }

        applyMouse(seat);
    }

    /**
     * Checks the games for a Sync mismatch; at the first, records the desync: the frame, the players whose games found it, the dump files
     * they wrote and, with the trace file, every game's running statements.
     *
     * @return {@code true} if a game found a mismatch
     */
    private boolean checkSync() {
        List<Integer> reporting = new ArrayList<>();

        for (Seat seat : this.seats) {
            if (seat.present() && seat.session.getLive().getSyncMismatches() > 0) {
                reporting.add(seat.index + 1);
            }
        }

        if (reporting.isEmpty()) {
            return false;
        }

        Map<String, Object> runtime = ordered("status", "desync", "frame", this.frame, "players", reporting);
        if (this.debug != null) this.debug.diagnose(runtime, this.games, this.frame, this::putTrace);
        List<String> details = new ArrayList<>();
        List<String> dumps = new ArrayList<>();

        this.readDumps(reporting.size(), details, dumps);
        runtime.put("detail", details.isEmpty()
                              ? "player " + reporting.getFirst() + "'s game received a Sync record that does not match its own state"
                              : String.join("; ", details));
        runtime.put("dumps", dumps);
        this.putTrace(runtime);
        this.desync = runtime;

        return true;
    }

    /**
     * Waits a little for the desync dump files the games write on a background thread and reads their mismatch lines.
     */
    private void readDumps(int expected, @NotNull List<String> details, @NotNull List<String> dumps) {
        Path folder = this.desyncFolder;

        if (folder == null) {
            return;
        }

        long deadline = System.nanoTime() + DESYNC_DUMP_WAIT_MILLIS * 1_000_000;
        List<Path> files = List.of();

        while (true) {
            try (Stream<Path> entries = Files.list(folder)) {
                files = entries.filter(path -> path.getFileName().toString().endsWith(".txt")).sorted().toList();
            } catch (IOException ignored) {
                // An unreadable folder leaves the desync without dumps.
            }

            if (files.size() >= expected && files.stream().allMatch(RunnerMain::hasHeader) || System.nanoTime() > deadline) {
                break;
            }

            try {
                Thread.sleep(50);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        for (Path file : files) {
            dumps.add(file.toAbsolutePath().toString());

            try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
                lines.filter(line -> line.contains(DESYNC_HEADER)).findFirst().ifPresent(line -> details.add(line.strip()));
            } catch (IOException | RuntimeException ignored) {
                // The file is named; its header could not be read.
            }
        }
    }

    private static boolean hasHeader(@NotNull Path file) {
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return lines.anyMatch(line -> line.contains(DESYNC_HEADER));
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    /**
     * @return a player's client interface, made on first use
     */
    private static @NotNull ClientInterface requireInterface(@NotNull Seat seat) {
        ClientInterface current = seat.clientInterface;

        if (current == null) {
            current              = new ClientInterface(seat.game(), seat.session.getLive(), seat.session.getFrameTiming(), seat.camera);
            seat.clientInterface = current;
        }

        return current;
    }

    /**
     * Hands a left press at the pointer to the client's world interaction, which selects as the client does.
     */
    private void pressOnMap(@NotNull Seat seat, int button) {
        if (button != MtestScript.LEFT_BUTTON) {
            return;
        }

        try {
            ViewCamera camera = seat.camera;

            requireInterface(seat).pressLeft(camera.getScreenX() + seat.mouseX, camera.getScreenY() + seat.mouseY, seat.mouseX, seat.mouseY);
        } catch (IOException | RuntimeException error) {
            this.interfaceErrors.add("frame " + this.frame + ": " + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    /**
     * Hands a left release at the pointer to the client's world interaction: a click selects the unit under it, a box the units inside.
     */
    private void releaseOnMap(@NotNull Seat seat, int button) {
        ClientInterface current = seat.clientInterface;

        if (button != MtestScript.LEFT_BUTTON || current == null) {
            return;
        }

        try {
            current.releaseLeft(seat.camera.getScreenX() + seat.mouseX, seat.camera.getScreenY() + seat.mouseY);
        } catch (IOException | RuntimeException error) {
            this.interfaceErrors.add("frame " + this.frame + ": " + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    /**
     * Draws a shot of the current frame as a player sees it. The game does not run meanwhile; a shot that cannot be drawn is reported and the
     * run goes on.
     */
    private @NotNull Map<String, Object> shoot(@NotNull Seat seat, int line, @NotNull String name) {
        Path folder = this.options.shotsDir();
        Map<String, Object> result;

        this.rendering = true;

        try {
            if (folder == null) {
                throw new IOException("no --shots-dir");
            }

            ShotRenderer renderer = this.requireShotRenderer();
            Path file = folder.resolve((this.isMultiplayer() ? "p" + (seat.index + 1) + "-" : "") + name + ".png").toAbsolutePath();

            renderer.shoot(requireInterface(seat), file);

            result = ordered("line", line, "name", name, "frame", this.frame, "file", file.toString(), "width", ShotRenderer.WIDTH,
                             "height", ShotRenderer.HEIGHT);
        } catch (IOException | RuntimeException | LinkageError error) {
            String reason = error instanceof IOException ? error.getMessage() : error.getClass().getSimpleName() + ": " + error.getMessage();

            result = ordered("line", line, "name", name, "frame", this.frame, "error", "unavailable: " + reason);
        } finally {
            this.lastProgressNanos = System.nanoTime();
            this.rendering         = false;
        }

        if (this.isMultiplayer()) {
            result.put("player", seat.index + 1);
        }

        return result;
    }

    /**
     * @return the shot renderer, made at the first shot
     * @throws IOException if the run has no installed storage to draw with
     */
    private @NotNull ShotRenderer requireShotRenderer() throws IOException {
        ShotRenderer current = this.shotRenderer;

        if (current == null) {
            if (this.shotStorage == null || this.shotResources == null || this.shotLocale == null) {
                throw new IOException("no renderer");
            }

            current           = new ShotRenderer(this.shotStorage, this.shotResources, this.shotLocale);
            this.shotRenderer = current;
        }

        return current;
    }

    private void releaseKey(@NotNull Seat seat, int key) {
        Game game = seat.game();

        seat.heldKeys.remove(key);
        game.getInterfaceLink().getLocalKeyStates().setState(key, 0);
        game.getInterfaceLink().getLocalKeyStates().setAsyncPressed(key, false);
    }

    /**
     * Moves the screen and the pointer so that the pointer rests on a map pixel: the screen centres on it within the map.
     */
    private static void pointAt(@NotNull Seat seat, int x, int y) {
        ViewCamera camera = seat.camera;

        camera.centerOn(x, y);
        seat.mouseX = x - camera.getScreenX();
        seat.mouseY = y - camera.getScreenY();
        applyMouse(seat);
    }

    /**
     * Supplies the buttons, the pointer and the camera to a player's game, as the client does before every frame.
     */
    private static void applyMouse(@NotNull Seat seat) {
        seat.game().getInterfaceLink().getLocalInterface().setMouseButtons(seat.mouseButtons);
        seat.camera.supply(seat.mouseX, seat.mouseY);
    }

    private static @NotNull Map<String, Object> evaluate(@NotNull Game game, @NotNull MtestScript.Expect expect, int frame) {
        Map<String, Object> result = ordered("line", expect.line(), "expect", expect.source());

        try {
            GameReads reads = new GameReads(game);

            switch (expect.subject()) {
                case DEATHS -> {
                    long actual = reads.deaths(expect.player(), expect.unit());
                    result.put("ok", expect.holds(actual));
                    result.put("actual", actual);
                }
                case MEMORY -> {
                    long actual = reads.memory(expect.address());
                    result.put("ok", expect.holds(actual));
                    result.put("actual", actual);
                }
                case UNITS -> {
                    long actual = reads.liveUnits();
                    result.put("ok", expect.holds(actual));
                    result.put("actual", actual);
                }
                case TEXT -> {
                    List<String> lines = reads.messageLines();
                    result.put("ok", expect.holdsText(lines));
                    result.put("actual", lines);
                }
            }
        } catch (RuntimeException error) {
            result.put("ok", false);
            result.put("readError", error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        result.put("frame", frame);

        return result;
    }

    /**
     * Classifies a failure: an operation the emulator does not support is {@code unsupported} (not a map bug), anything else
     * {@code failed}.
     */
    static @NotNull Map<String, Object> failureReport(@NotNull Throwable failure, int frame) {
        boolean unsupported = classify(failure).equals("unsupported");
        Throwable root = failure;

        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }

        StringWriter trace = new StringWriter();

        root.printStackTrace(new PrintWriter(trace));

        String[] lines = trace.toString().split("\\R");
        List<String> detail = new ArrayList<>();

        for (int index = 1; index < Math.min(lines.length, TRACE_LINES + 1); index++) {
            detail.add(lines[index].strip());
        }

        String error = root.getClass().getSimpleName() + (root.getMessage() != null ? ": " + root.getMessage() : "");

        return unsupported
               ? ordered("status", "unsupported", "frame", frame, "feature", error, "detail", detail)
               : ordered("status", "failed", "frame", frame, "error", error, "detail", detail);
    }

    /**
     * @param failure a failure of the game
     * @return {@code unsupported} when an operation the emulator does not support caused it, else {@code failed}
     */
    static @NotNull String classify(@NotNull Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnsupportedOperationException) {
                return "unsupported";
            }
        }

        return "failed";
    }

    private static @NotNull Map<String, Object> baseReport() {
        return ordered("version", REPORT_VERSION, "runner", "eud-runner " + RunnerMain.class.getPackage().getImplementationVersion());
    }

    static @NotNull Map<String, Object> ordered(Object @NotNull ... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();

        for (int index = 0; index < keysAndValues.length; index += 2) {
            map.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }

        return map;
    }

    private static void writeReport(@NotNull Path out, @NotNull Map<String, Object> report) throws IOException {
        Path temporary = out.resolveSibling(out.getFileName() + ".tmp");

        Files.writeString(temporary, Json.write(report), StandardCharsets.UTF_8);
        Files.move(temporary, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    static @NotNull Options parseOptions(String @NotNull [] arguments) {
        Path data = null;
        Path map = null;
        Path out = null;
        Path script = null;
        Path epmap = null;
        Path shotsDir = null;
        Path js = null;
        Path desyncDir = null;
        boolean profile = false;
        boolean lan = false;
        int frames = DEFAULT_FRAMES;
        int slot = 0;
        int players = 0;
        long frameTimeout = DEFAULT_FRAME_TIMEOUT_MILLIS;
        long timeLimit = DEFAULT_TIME_LIMIT_MILLIS;

        for (int index = 0; index < arguments.length; index++) {
            String name = arguments[index];

            if (name.equals("--profile")) {
                profile = true;
                continue;
            }

            if (name.equals("--lan")) {
                lan = true;
                continue;
            }

            if (index + 1 >= arguments.length) {
                throw new IllegalArgumentException(name + " needs a value.");
            }

            String value = arguments[++index];

            switch (name) {
                case "--data" -> data = Path.of(value);
                case "--map" -> map = Path.of(value);
                case "--out" -> out = Path.of(value);
                case "--script" -> script = Path.of(value);
                case "--epmap" -> epmap = Path.of(value);
                case "--shots-dir" -> shotsDir = Path.of(value);
                case "--js" -> js = Path.of(value);
                case "--desync-dir" -> desyncDir = Path.of(value);
                case "--frames" -> frames = parsePositive(name, value, 1_000_000);
                case "--slot" -> slot = parsePositive(name, value, 11);
                case "--players" -> {
                    players = parsePositive(name, value, JsTest.MAXIMUM_PLAYERS);

                    if (players < JsTest.MINIMUM_PLAYERS) {
                        throw new IllegalArgumentException("--players must be from " + JsTest.MINIMUM_PLAYERS + " to " + JsTest.MAXIMUM_PLAYERS + ".");
                    }
                }
                case "--frame-timeout-ms" -> frameTimeout = parsePositive(name, value, 600_000);
                case "--time-limit-ms" -> timeLimit = parsePositive(name, value, 3_600_000);
                default -> throw new IllegalArgumentException("Unknown option: " + name);
            }
        }

        if (data == null || map == null || out == null) {
            throw new IllegalArgumentException("--data, --map and --out are required.");
        }

        return new Options(data, map, out, script, frames, slot, frameTimeout, timeLimit, epmap, profile, shotsDir, js, lan, DEFAULT_PLAYER_NAME,
                           players, desyncDir);
    }

    private static int parsePositive(@NotNull String name, @NotNull String value, int maximum) {
        try {
            int number = Integer.parseInt(value);

            if (number < 0 || number > maximum) {
                throw new IllegalArgumentException(name + " must be from 0 to " + maximum + ".");
            }

            return number;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be a number.");
        }
    }
}
