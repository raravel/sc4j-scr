package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Callable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.LambdaFunction;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A map test written in JavaScript ({@code NAME.test.js}), which runs in the game's SC:R Enhanced script runtime.
 * <p>
 * The file is the script package's one module beside the runner's main script, which hands its top-level {@code test} function to the
 * runner; its hooks ({@code onStart}, {@code onFrame}, {@code onUnitDied}, ...) run as in any script. The script starts in the game's first
 * frame; then the runner calls {@code test(t)} between frames and steps the generator it returns: each {@code yield} of {@code t.wait},
 * {@code t.until}, {@code t.key} or {@code t.click} lets frames pass, everything else acts at once on the state reached so far, as a
 * {@code .mtest} line does. A plain function runs once; a file without {@code test} only runs its hooks for the run's frames.
 * <p>
 * {@code t} holds the runner's input and checks:
 * <ul>
 * <li>{@code yield t.wait(N)}; {@code yield t.until(() => condition, MAXFRAMES)}, which resumes with the frames waited, or fails the test
 * and ends it after MAXFRAMES;</li>
 * <li>{@code yield t.key(NAME, FRAMES = 8)}, {@code t.keyDown(NAME)}, {@code t.keyUp(NAME)};</li>
 * <li>{@code yield t.click(X, Y, BUTTON = 'left', FRAMES = 8)}, {@code t.press(X, Y, BUTTON)}, {@code t.release(BUTTON)},
 * {@code t.view(X, Y)}, {@code t.chat(TEXT)}, all at a map pixel; {@code yield t.clickScreen(X, Y, BUTTON = 'left', FRAMES = 8)} and
 * {@code t.mouse(X, Y)} at a pixel of the 640x480 game screen, without moving the screen;</li>
 * <li>{@code t.shot(NAME)}; the reads {@code t.deaths(PLAYER 1-12, UNIT)}, {@code t.memory(ADDRESS)}, {@code t.units()}, {@code t.text()}
 * and {@code t.frame()};</li>
 * <li>{@code t.expect(VALUE)} and {@code t.require(VALUE)} with {@code toBe}, {@code atLeast}, {@code atMost}, {@code above},
 * {@code below}, {@code toContain} and {@code not.toBe}, {@code not.toContain}; a failed {@code expect} is recorded and the test goes on, a
 * failed {@code require} ends it;</li>
 * <li>{@code t.players()}, the number of human players, and {@code t.player(K)}, player K's input ({@code key}, {@code keyDown},
 * {@code keyUp}, {@code click}, {@code press}, {@code release}, {@code mouse}, {@code clickScreen}, {@code view}, {@code chat},
 * {@code shot}), reads ({@code text}, {@code deaths}, {@code memory}, {@code units}) and departure ({@code leave}, {@code drop});
 * the input and reads of {@code t} itself are player 1's.</li>
 * </ul>
 * <p>
 * A multiplayer test ({@code // @players N} or {@code // @players P1:alice, P3:bob}) runs one game per human player, each with its own
 * script runtime, as every player's machine runs the map's script: the test file is evaluated in each, so its hooks run on every machine. The
 * copy in player 1's game leads: its {@code t} calls act and its checks are recorded. The copy in every other game is stepped right after it,
 * at the same frame, and its {@code t} calls act on nothing but return what player 1's copy got, call by call, so it takes the same branches
 * and makes the same game API changes. A copy whose calls differ from player 1's is a {@code diverged} problem and ends the test.
 * <p>
 * {@code t.player(K).leave()} makes player K leave the game and {@code .drop()} drops it, as on a LAN: the others take the departure once
 * they received every turn K sent, and K's game stops there. When the leading copy's player is gone, the copy of the first player still in
 * the game leads from the next call on; it made the same calls, so the test goes on unchanged. A departed player's input and reads are a
 * {@code player_left} problem, also through {@code t} itself once player 1 left.
 */
final class JsTest {
    /**
     * The extension of a JavaScript map test.
     */
    static final @NotNull String EXTENSION = ".js";
    /**
     * The runner's main script of the package, which loads the test file.
     */
    static final @NotNull String MAIN_SCRIPT = "eud-runner.js";
    /**
     * The global through which the main script hands over the test function.
     */
    static final @NotNull String HOST_GLOBAL = "__eudRunner";
    static final @NotNull String EXPORT_NAME = "__eudTest";
    static final int MAXIMUM_UNTIL_FRAMES = MtestScript.MAXIMUM_WAIT_FRAMES;
    /**
     * The fewest and most human players of a multiplayer test.
     */
    static final int MINIMUM_PLAYERS = 2;
    static final int MAXIMUM_PLAYERS = 8;
    private static final int MAXIMUM_SOURCE_CHARS = 200;
    private static final int MAXIMUM_ACTUAL_ITEMS = 50;
    private static final @NotNull Pattern FILE_NAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.-]{0,80}\\.js");
    private static final @NotNull Pattern SHOT_NAME = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    private static final @NotNull Pattern CHAT_CALL = Pattern.compile("\\.\\s*chat\\s*\\(");
    private static final @NotNull Pattern PLAYER_LINE = Pattern.compile("(?m)^[ \\t]*//[ \\t]*@player[ \\t]+([^\\r\\n]*?)[ \\t]*$");
    private static final @NotNull Pattern PLAYERS_LINE = Pattern.compile("(?m)^[ \\t]*//[ \\t]*@players\\b([^\\r\\n]*)$");
    private static final @NotNull Pattern PLAYER_SLOT = Pattern.compile("[Pp]([1-8])(?:[ \\t]*:[ \\t]*(.*))?");
    private static final @NotNull String PLAYERS_USAGE = "// @players N (2 to 8: the map's first N human slots) or // @players P1:NAME, P3:NAME " +
                                                         "(2 to 8 human slots of the map, names of 1 to 24 bytes of UTF-8)";
    /**
     * The longest player name in UTF-8 bytes, as the game's name field holds it.
     */
    static final int MAXIMUM_PLAYER_NAME_BYTES = 24;

    /**
     * What the runner does for the test. A {@code player} is the 1-based index into the test's players, {@code 1} in a single-player run.
     */
    interface Host {
        /**
         * Lets frames pass in every player's game.
         *
         * @return why the run stopped early, or {@code null}
         */
        @Nullable String advance(int frames);

        @Nullable String holdKey(int player, int virtualKey, int frames);

        void keyDown(int player, int virtualKey);

        void keyUp(int player, int virtualKey);

        @Nullable String click(int player, int x, int y, int button, int frames);

        @Nullable String clickScreen(int player, int x, int y, int button, int frames);

        void mouse(int player, int x, int y);

        void press(int player, int x, int y, int button);

        void release(int player, int button);

        void view(int player, int x, int y);

        /**
         * @return {@code false} if the game is not a network game, whose chat box writes no line
         */
        boolean chat(int player, @NotNull String text);

        @NotNull Map<String, Object> shot(int player, int line, @NotNull String name);

        int frame();

        /**
         * @return the reads of a player's game
         */
        @NotNull GameReads reads(int player);

        /**
         * @return whether the player is still in the game
         */
        boolean present(int player);

        /**
         * Makes a player leave the game ({@code drop}: be dropped by the others).
         */
        void leave(int player, boolean drop);

        /**
         * @return the message lines of a player's game
         */
        @NotNull List<String> text(int player);
    }

    /**
     * A human player a test declares.
     *
     * @param slot the map player slot 0..7 ({@code P1} is {@code 0}), or {@code -1} for the next human slot of the map
     * @param name the player's name
     */
    record PlayerSpec(int slot, @NotNull String name) {
    }

    /**
     * The players line of a test.
     *
     * @param line    the line number
     * @param players the declared players, in their order
     */
    record PlayerList(int line, @NotNull List<PlayerSpec> players) {
    }

    /**
     * A step of the test that lets frames pass; it acts when the test yields it.
     */
    private sealed interface Token permits Wait, Until, Key, Click {
        int line();

        @NotNull String call();

        /**
         * @return what identifies the step, which every copy of the test must make alike
         */
        @NotNull String signature();
    }

    private record Wait(int line, int frames) implements Token {
        @Override
        public @NotNull String call() {
            return "t.wait";
        }

        @Override
        public @NotNull String signature() {
            return "t.wait(" + this.frames + ")@" + this.line;
        }
    }

    private record Until(int line, @NotNull Function condition, int frames) implements Token {
        @Override
        public @NotNull String call() {
            return "t.until";
        }

        @Override
        public @NotNull String signature() {
            return "t.until(" + this.frames + ")@" + this.line;
        }
    }

    private record Key(int line, @NotNull String prefix, int player, int virtualKey, int frames) implements Token {
        @Override
        public @NotNull String call() {
            return this.prefix + "key";
        }

        @Override
        public @NotNull String signature() {
            return "p" + this.player + ".key(" + this.virtualKey + "," + this.frames + ")@" + this.line;
        }
    }

    private record Click(int line, @NotNull String prefix, int player, int x, int y, int button, int frames, boolean screen)
            implements Token {
        @Override
        public @NotNull String call() {
            return this.prefix + (this.screen ? "clickScreen" : "click");
        }

        @Override
        public @NotNull String signature() {
            return "p" + this.player + "." + (this.screen ? "clickScreen(" : "click(") + this.x + "," + this.y + "," + this.button + "," +
                   this.frames + ")@" + this.line;
        }
    }

    /**
     * A comparison of a matcher.
     */
    private interface Comparison {
        boolean holds(@Nullable Object actual, @Nullable Object expected);
    }

    /**
     * What a {@code t} call does in the leading copy.
     */
    private interface Action {
        @Nullable Object perform();
    }

    /**
     * A {@code t} call of the leading copy in the running step: what identifies it and what it returned or threw.
     */
    private record Call(@NotNull String signature, @Nullable Object value, @Nullable String error) {
    }

    /**
     * What a step's call is, for the comparison of the copies after it.
     */
    private enum StepKind {
        START, STEP, UNTIL
    }

    /**
     * The test as one game's script runtime holds it: its functions, its generator and its {@code t}.
     */
    private final class Copy {
        private final int index;
        private final @NotNull Map<Scriptable, Token> tokens = new IdentityHashMap<>();
        private final @NotNull Map<Scriptable, Integer> textReads = new IdentityHashMap<>();
        private final @NotNull Map<Integer, Scriptable> handles = new HashMap<>();
        private @Nullable Scriptable global;
        private @Nullable Scriptable testObject;
        private @Nullable Function test;
        private @Nullable Function startCall;
        private @Nullable Function stepCall;
        private @Nullable Function untilCall;
        private @Nullable Scriptable generator;
        private @Nullable Function next;
        private @Nullable Object resume;
        private boolean stepDone;
        private @Nullable Object stepValue;
        private @Nullable Token yielded;
        private @Nullable Function condition;
        private boolean conditionHolds;
        private boolean stepping;
        private int replayed;

        private Copy(int index) {
            this.index = index;
        }

        /**
         * @return whether this copy leads: it runs in the game of the first player still in the game (player 1's until it leaves), and
         * its {@code t} calls act
         */
        private boolean leads() {
            return this.index == JsTest.this.leaderIndex;
        }

        /**
         * @return the runtime of the game this copy runs in, or {@code null} if the game got no script
         */
        private @Nullable JsScriptExtension.Attachment attachment() {
            return JsScriptExtension.attachment(this.index);
        }
    }

    private final @NotNull String fileName;
    private final @NotNull String text;
    private final @NotNull List<String> lines;

    // Synchronized: a hang's report reads them from the watchdog thread.
    private final @NotNull List<Map<String, Object>> expects = Collections.synchronizedList(new ArrayList<>());
    private final @NotNull List<Map<String, Object>> shots = Collections.synchronizedList(new ArrayList<>());
    private final @NotNull List<Map<String, Object>> problems = Collections.synchronizedList(new ArrayList<>());
    private final @NotNull Set<String> shotNames = new HashSet<>();
    private final @NotNull List<Copy> copies = new ArrayList<>();
    private final @NotNull List<Call> calls = new ArrayList<>();

    /**
     * The frame step the test yielded last: where it waits when the run stops.
     */
    private volatile @Nullable Token current;
    private @Nullable Host host;
    private int playerCount = 1;
    /**
     * The index of the leading copy, the first player still in the game at the last call into the copies.
     */
    private int leaderIndex;
    private volatile boolean finished;
    private volatile boolean ended;
    private volatile boolean noTest;
    private volatile boolean diverged;
    private volatile @Nullable String error;
    /**
     * The hook error lines of the leading copies before the current one led; each copy counts only while it leads, since every copy's
     * hooks write the same lines while the games agree.
     */
    private int earlierHookErrors;
    /**
     * The error lines of the current leading copy's game when it began to lead, and the ones its own test calls wrote since.
     */
    private int leadErrorsAtStart;
    private int leadOwnErrors;
    /**
     * Each copy's game's error lines at the end of the last call into the copies; a player leaves only inside such a call, so no frame
     * passed between it and the departure.
     */
    private int @NotNull [] callEndErrors = new int[0];
    /**
     * Whether every player left the game, which ends the test as the game's end.
     */
    private volatile boolean everyoneLeft;

    private JsTest(@NotNull String fileName, @NotNull String text) {
        this.fileName = fileName;
        this.text     = text;
        this.lines    = text.lines().toList();
    }

    /**
     * Reads a test file.
     *
     * @param file the {@code .js} file
     * @return the test
     * @throws IOException if the file cannot be read
     * @throws IllegalArgumentException if its name cannot be a script name
     */
    static @NotNull JsTest load(@NotNull Path file) throws IOException {
        String name = file.getFileName().toString();

        if (!FILE_NAME.matcher(name).matches() || name.equalsIgnoreCase(MAIN_SCRIPT)) {
            throw new IllegalArgumentException("The test file name " + name + " is not A-Z a-z 0-9 _ . - ending in .js.");
        }

        String text = Files.readString(file, StandardCharsets.UTF_8);

        return new JsTest(name, text.startsWith("﻿") ? text.substring(1) : text);
    }

    /**
     * @return whether the file calls a {@code chat}, which needs a network game
     */
    boolean usesChat() {
        return CHAT_CALL.matcher(this.text).find();
    }

    /**
     * The name of the human player: the first {@code // @player NAME} line of the file, which a map that runs test commands only for some
     * names needs, or {@link RunnerMain#DEFAULT_PLAYER_NAME}. A name that is empty, over {@value #MAXIMUM_PLAYER_NAME_BYTES} bytes of UTF-8
     * or holds a control character is a problem, and the test does not run.
     *
     * @return the name
     */
    @NotNull String playerName() {
        this.problems.removeIf(problem -> "bad_player".equals(problem.get("code")));

        Matcher matcher = PLAYER_LINE.matcher(this.text);

        if (!matcher.find()) {
            return RunnerMain.DEFAULT_PLAYER_NAME;
        }

        String name = matcher.group(1);

        if (!isPlayerName(name)) {
            this.problems.add(RunnerMain.ordered("line", this.lineOf(matcher.start()), "code", "bad_player", "detail", name, "usage",
                                                 "// @player NAME (1 to " + MAXIMUM_PLAYER_NAME_BYTES + " bytes of UTF-8)"));
            return RunnerMain.DEFAULT_PLAYER_NAME;
        }

        return name;
    }

    /**
     * The human players of a multiplayer test: the first {@code // @players} line of the file, either {@code N} (the map's first N human
     * slots, named {@code tester1} to {@code testerN}) or a comma-separated list of map slots {@code P1} to {@code P8}, each with an optional
     * {@code :NAME} ({@code tester<K>} for the K-th when none is given). A count outside {@value #MINIMUM_PLAYERS} to
     * {@value #MAXIMUM_PLAYERS}, a slot or a name given twice, or a bad name is a {@code bad_players} problem; a {@code // @player} line beside
     * it is a {@code bad_player} problem. Either way the test does not run. Whether the slots are human slots of the map is checked by
     * {@link #resolvePlayers}.
     *
     * @return the players, or {@code null} for a test without the line (a single-player test) or with a problem in it
     */
    @Nullable PlayerList players() {
        this.problems.removeIf(problem -> "bad_players".equals(problem.get("code")) ||
                                          "bad_player".equals(problem.get("code")) && problem.get("players") != null);

        Matcher matcher = PLAYERS_LINE.matcher(this.text);

        if (!matcher.find()) {
            return null;
        }

        int line = this.lineOf(matcher.start());
        String value = matcher.group(1).strip();
        Matcher single = PLAYER_LINE.matcher(this.text);

        if (single.find()) {
            Map<String, Object> problem = RunnerMain.ordered("line", this.lineOf(single.start()), "code", "bad_player", "detail",
                                                             "// @player and // @players are not given together", "usage",
                                                             "// @players P1:NAME, P2:NAME names the players of a multiplayer test");

            problem.put("players", true);
            this.problems.add(problem);
            return null;
        }

        List<PlayerSpec> players = new ArrayList<>();

        if (value.matches("[0-9]{1,3}")) {
            int count = Integer.parseInt(value);

            if (count < MINIMUM_PLAYERS || count > MAXIMUM_PLAYERS) {
                return this.badPlayers(line, value);
            }

            for (int index = 1; index <= count; index++) {
                players.add(new PlayerSpec(-1, RunnerMain.DEFAULT_PLAYER_NAME + index));
            }

            return new PlayerList(line, players);
        }

        Set<Integer> slots = new HashSet<>();
        Set<String> names = new HashSet<>();
        String[] parts = value.split(",", -1);

        for (String part : parts) {
            Matcher slot = PLAYER_SLOT.matcher(part.strip());

            if (!slot.matches()) {
                return this.badPlayers(line, value);
            }

            int number = Integer.parseInt(slot.group(1)) - 1;
            String name = slot.group(2) != null ? slot.group(2).strip() : RunnerMain.DEFAULT_PLAYER_NAME + (players.size() + 1);

            if (!isPlayerName(name) || !slots.add(number) || !names.add(name)) {
                return this.badPlayers(line, value);
            }

            players.add(new PlayerSpec(number, name));
        }

        if (players.size() < MINIMUM_PLAYERS || players.size() > MAXIMUM_PLAYERS) {
            return this.badPlayers(line, value);
        }

        return new PlayerList(line, players);
    }

    /**
     * Places the declared players in the map's human slots: a {@code PK} in slot K, then each {@code N}-counted player in the first human
     * slot left. A slot that is not a human slot of the map, or more players than the map has human slots, is a {@code bad_players}
     * problem.
     *
     * @param list       the declared players
     * @param humanSlots the map's human slots ({@code OWNR} {@code 6}), in slot order
     * @return the players with their slots, or {@code null} after a problem
     */
    @Nullable List<PlayerSpec> resolvePlayers(@NotNull PlayerList list, @NotNull List<Integer> humanSlots) {
        List<PlayerSpec> resolved = new ArrayList<>();
        List<Integer> free = new ArrayList<>(humanSlots);

        for (PlayerSpec player : list.players()) {
            if (player.slot() >= 0) {
                if (!humanSlots.contains(player.slot())) {
                    this.badPlayers(list.line(), "P" + (player.slot() + 1) + " is not a human slot of the map (its human slots: " +
                                                 slotNames(humanSlots) + ")");
                    return null;
                }

                free.remove(Integer.valueOf(player.slot()));
            }
        }

        for (PlayerSpec player : list.players()) {
            if (player.slot() >= 0) {
                resolved.add(player);
            } else if (free.isEmpty()) {
                this.badPlayers(list.line(), list.players().size() + " players, but the map has " + humanSlots.size() + " human slots (" +
                                             slotNames(humanSlots) + ")");
                return null;
            } else {
                resolved.add(new PlayerSpec(free.removeFirst(), player.name()));
            }
        }

        return resolved;
    }

    private static @NotNull String slotNames(@NotNull List<Integer> slots) {
        List<String> names = new ArrayList<>();

        for (int slot : slots) {
            names.add("P" + (slot + 1));
        }

        return names.isEmpty() ? "none" : String.join(", ", names);
    }

    private @Nullable PlayerList badPlayers(int line, @NotNull String detail) {
        this.problems.add(RunnerMain.ordered("line", line, "code", "bad_players", "detail", detail, "usage", PLAYERS_USAGE));

        return null;
    }

    private static boolean isPlayerName(@NotNull String name) {
        return !name.isEmpty() && name.getBytes(StandardCharsets.UTF_8).length <= MAXIMUM_PLAYER_NAME_BYTES &&
               name.chars().noneMatch(character -> character < 0x20 || character == 0x7F);
    }

    private int lineOf(int offset) {
        return (int) this.text.substring(0, offset).chars().filter(character -> character == '\n').count() + 1;
    }

    /**
     * Sets the number of human players the run plays, before the games are made.
     *
     * @param count the number of players, {@code 1} for a single-player run
     */
    void setPlayerCount(int count) {
        this.playerCount = count;
    }

    /**
     * @return the problems found so far
     */
    @NotNull List<Map<String, Object>> problems() {
        synchronized (this.problems) {
            return List.copyOf(this.problems);
        }
    }

    /**
     * Writes the script package of the test into a new temporary folder: the manifest, the runner's main script and the test file with one
     * line added at its end, which exports its {@code test} function.
     *
     * @return the folder
     * @throws IOException if it cannot be written
     */
    @NotNull Path writePackage() throws IOException {
        Path folder = Files.createTempDirectory("eud-test-");

        try {
            this.writeFiles(folder);
        } catch (IOException | RuntimeException exception) {
            deletePackage(folder);
            throw exception;
        }

        return folder;
    }

    private void writeFiles(@NotNull Path folder) throws IOException {
        String main = "// eud-runner: loads the map test and hands its test function to the runner.\n" +
                      HOST_GLOBAL + ".register(require('./" + this.fileName + "')." + EXPORT_NAME + ");\n";
        String exported = this.text + (this.text.endsWith("\n") ? "" : "\n") +
                          ";module.exports." + EXPORT_NAME + " = typeof test === 'function' ? test : undefined;\n";

        Files.createDirectories(folder.resolve("resources"));
        Files.writeString(folder.resolve("manifest.json"), "{\"name\":\"map-test\",\"main\":\"" + MAIN_SCRIPT + "\",\"api\":\"1\"}",
                          StandardCharsets.UTF_8);
        Files.writeString(folder.resolve(MAIN_SCRIPT), main, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve(this.fileName), exported, StandardCharsets.UTF_8);
    }

    /**
     * Removes a folder {@link #writePackage} wrote.
     */
    static void deletePackage(@NotNull Path folder) {
        try (Stream<Path> entries = Files.walk(folder)) {
            for (Path entry : entries.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        } catch (IOException ignored) {
            // A temporary folder left behind is harmless.
        }
    }

    /**
     * Makes what adds the runner's globals to one game's script global scope: the main script's {@link #HOST_GLOBAL}, and the test's
     * {@code t}. Each call makes the copy of the test of the next game made, in the order of the players.
     *
     * @return the globals of the next game's runtime
     */
    @NotNull BiConsumer<Context, Scriptable> globals() {
        Copy copy = new Copy(this.copies.size());

        this.copies.add(copy);

        return (context, scope) -> {
            Scriptable runner = context.newObject(scope);

            copy.global = scope;
            define(scope, runner, "register", 1, (callContext, callScope, thisObject, arguments) -> {
                if (arguments.length > 0 && arguments[0] instanceof Function function) {
                    copy.test = function;
                }

                return Undefined.instance;
            });
            ScriptableObject.defineProperty((ScriptableObject) scope, HOST_GLOBAL, runner, ScriptableObject.DONTENUM | ScriptableObject.READONLY);
            copy.testObject = this.createTestObject(context, scope, copy);
            copy.startCall  = new LambdaFunction(scope, "test", 0, (cx, s, self, arguments) -> {
                Function function = Objects.requireNonNull(copy.test);
                Object made = function.call(cx, s, s, new Object[]{copy.testObject});

                if (made instanceof Scriptable generator && ScriptableObject.getProperty(generator, "next") instanceof Function next) {
                    copy.generator = generator;
                    copy.next      = next;
                }

                return Undefined.instance;
            });
            copy.stepCall   = new LambdaFunction(scope, "test", 0, (cx, s, self, arguments) -> {
                // A generator's next is no interpreted function, which would start the top call itself.
                Object result = org.mozilla.javascript.ScriptRuntime.doTopCall(Objects.requireNonNull(copy.next), cx, s, copy.generator,
                                                                               new Object[]{copy.resume}, false);

                if (!(result instanceof Scriptable record)) {
                    throw Context.reportRuntimeError("The generator of test(t) gave no step.");
                }

                copy.stepDone  = Context.toBoolean(ScriptableObject.getProperty(record, "done"));
                copy.stepValue = ScriptableObject.getProperty(record, "value");

                return Undefined.instance;
            });
            copy.untilCall  = new LambdaFunction(scope, "t.until", 0, (cx, s, self, arguments) -> {
                copy.conditionHolds = Context.toBoolean(Objects.requireNonNull(copy.condition).call(cx, s, s, new Object[0]));

                return Undefined.instance;
            });
        };
    }

    /**
     * Runs the test.
     *
     * @param host         the runner
     * @param hooksFrames  the frames a file without {@code test} runs
     * @return why the run stopped before the test ended, or {@code null}
     */
    @Nullable String run(@NotNull Host host, int hooksFrames) {
        this.host = host;

        // The script starts in the game's first frame, which also loads the test file.
        String stopped = host.advance(1);

        if (stopped != null) {
            return stopped;
        }

        JsScriptExtension.Attachment attachment = this.copies.isEmpty() ? null : this.copies.getFirst().attachment();

        if (attachment == null || attachment.runtime().isStopped()) {
            this.error = attachment == null ? "The script was not attached to the game." : this.lastError();
            return null;
        }

        for (Copy copy : this.copies) {
            JsScriptExtension.Attachment other = copy.attachment();

            if (other == null || other.runtime().isStopped()) {
                this.error = "The script of player " + (copy.index + 1) + "'s game " +
                             (other == null ? "was not attached." : "stopped: " + other.lastError());
                return null;
            }
        }

        Copy leader = this.copies.getFirst();

        if (leader.test == null) {
            this.noTest   = true;
            stopped       = host.advance(Math.max(0, hooksFrames - 1));
            this.finished = stopped == null;
            return stopped;
        }

        if (!this.callAll("test", StepKind.START)) {
            return this.failedCall();
        }

        if (this.leader().generator == null) {
            this.finished = this.checkYielded(null);
            return null;
        }

        for (Copy copy : this.copies) {
            copy.resume = Undefined.instance;
        }

        while (true) {
            if (!this.callAll("test", StepKind.STEP)) {
                return this.failedCall();
            }

            Copy lead = this.leader();
            Object yielded = lead.stepValue;
            Token token = lead.yielded;

            if (!this.checkYielded(token)) {
                return null;
            }

            if (lead.stepDone) {
                this.finished = true;
                return null;
            }

            if (token == null) {
                this.problems.add(RunnerMain.ordered("line", 0, "code", "bad_yield", "detail", describe(yielded), "usage",
                                                     "yield t.wait(N), t.until(fn, N), t.key(NAME, N), t.click(X, Y, BUTTON, N) or t.clickScreen(X, Y, BUTTON, N)"));
                return null;
            }

            for (Copy copy : this.copies) {
                copy.resume = Undefined.instance;
            }

            this.current = token;

            int stepPlayer = token instanceof Key key ? key.player() : token instanceof Click click ? click.player() : 0;

            if (stepPlayer > 0 && !host.present(stepPlayer)) {
                this.playerLeft(token.line(), stepPlayer);
                this.error = "player " + stepPlayer + " left the game; its input is not possible";
                return null;
            }

            stopped = switch (token) {
                case Wait wait -> host.advance(wait.frames());
                case Key key -> host.holdKey(key.player(), key.virtualKey(), key.frames());
                case Click click -> click.screen() ? host.clickScreen(click.player(), click.x(), click.y(), click.button(), click.frames())
                                                   : host.click(click.player(), click.x(), click.y(), click.button(), click.frames());
                case Until until -> {
                    int waited = 0;

                    while (true) {
                        for (Copy copy : this.copies) {
                            copy.condition = copy.yielded instanceof Until own ? own.condition() : null;
                        }

                        if (!this.callAll("t.until", StepKind.UNTIL)) {
                            yield this.failedCall();
                        }

                        if (this.leader().conditionHolds) {
                            for (Copy copy : this.copies) {
                                copy.resume = waited;
                            }

                            yield null;
                        }

                        if (waited >= until.frames()) {
                            this.expects.add(RunnerMain.ordered("line", until.line(), "expect", this.source(until.line()), "ok", false,
                                                                "timedOut", true, "frames", until.frames(), "frame", host.frame()));
                            this.ended = true;
                            yield null;
                        }

                        String advanced = host.advance(1);

                        if (advanced != null) {
                            yield advanced;
                        }

                        waited++;
                    }
                }
            };

            if (stopped != null || this.ended || this.error != null || this.diverged) {
                return stopped;
            }

            JsScriptExtension.Attachment leading = this.leader().attachment();

            if (leading == null || leading.runtime().isStopped()) {
                this.error = this.lastError();
                return null;
            }
        }
    }

    /**
     * @return the index of the leading copy, the player whose game's script runtime the report shows
     */
    int leaderIndex() {
        return this.leaderIndex;
    }

    /**
     * @return the hook error lines the current leading copy's game wrote while it led
     */
    private int leadHookErrors() {
        return Math.max(0, errorsOf(this.leader()) - this.leadErrorsAtStart - this.leadOwnErrors);
    }

    private static int errorsOf(@NotNull Copy copy) {
        JsScriptExtension.Attachment attachment = copy.attachment();

        return attachment != null ? attachment.errors() : 0;
    }

    /**
     * @return the leading copy of the last call into the copies
     */
    private @NotNull Copy leader() {
        return this.copies.get(this.leaderIndex);
    }

    /**
     * Records that the test used the input or reads of a player who left the game.
     */
    private void playerLeft(int line, int player) {
        this.problems.add(RunnerMain.ordered("line", line, "code", "player_left", "detail", "player " + player + " left the game at " +
                                             "an earlier step", "usage", "after a player leaves, drive and read the players still in " +
                                             "the game with t.player(K); t itself is player 1"));
    }

    /**
     * Ends a call that acts on a player who left the game.
     */
    private void requirePresent(int player, @NotNull String call) {
        if (!this.host().present(player)) {
            this.playerLeft(this.line(), player);
            throw Context.reportRuntimeError(call + ": player " + player + " left the game.");
        }
    }

    /**
     * Calls into every copy of the test, player 1's first, with {@code t} usable: the start of {@code test(t)}, a step of its generator or the
     * condition of a {@code t.until}. The other copies replay player 1's {@code t} calls; one that does not, or that ends its call otherwise,
     * diverged.
     *
     * @return {@code true} if player 1's call returned and no copy diverged
     */
    private boolean callAll(@NotNull String name, @NotNull StepKind kind) {
        // The copies of departed players are no longer called; the first copy still in the game leads.
        List<Copy> present = new ArrayList<>();

        for (Copy copy : this.copies) {
            if (this.host == null || this.host.present(copy.index + 1)) {
                present.add(copy);
            }
        }

        if (present.isEmpty()) {
            this.everyoneLeft = true;
            return false;
        }

        Copy leader = present.getFirst();

        this.followLeader(leader.index);
        this.calls.clear();

        boolean completed = this.call(leader, name, kind);

        for (int index = 1; index < present.size() && !this.diverged; index++) {
            Copy copy = present.get(index);

            copy.replayed = 0;

            boolean own = this.call(copy, name, kind);

            if (this.diverged) {
                break;
            }

            if (own != completed) {
                this.diverge(copy, completed ? "its call of " + name + " failed: " + this.lastError(copy) : "its call of " + name + " returned");
            } else if (copy.replayed != this.calls.size()) {
                this.diverge(copy, "it made " + copy.replayed + " t calls where the leading copy made " + this.calls.size() + " (next: " +
                                   this.calls.get(copy.replayed).signature() + ")");
            } else if (kind == StepKind.START && (copy.generator == null) != (leader.generator == null)) {
                this.diverge(copy, "test(t) " + (copy.generator == null ? "made no generator" : "made a generator"));
            } else if (kind == StepKind.STEP && completed && (copy.stepDone != leader.stepDone || !Objects.equals(signature(copy.yielded),
                                                                                                                   signature(leader.yielded)))) {
                this.diverge(copy, "it yielded " + (copy.stepDone ? "the end" : describeToken(copy.yielded)) + " where the leading copy yielded " +
                                   (leader.stepDone ? "the end" : describeToken(leader.yielded)));
            } else if (kind == StepKind.UNTIL && completed && copy.conditionHolds != leader.conditionHolds) {
                this.diverge(copy, "its t.until condition gave " + copy.conditionHolds + " where the leading copy's gave " + leader.conditionHolds);
            }
        }

        int[] errors = new int[this.copies.size()];

        for (Copy copy : this.copies) {
            errors[copy.index] = errorsOf(copy);
        }

        this.callEndErrors = errors;

        return completed && !this.diverged;
    }

    /**
     * Makes a copy the leading one when the leading player left: closes the old leader's count of hook errors and starts the new one's at
     * what its game had written when the departure happened.
     */
    private void followLeader(int index) {
        if (index == this.leaderIndex) {
            return;
        }

        this.earlierHookErrors += this.leadHookErrors();
        this.leaderIndex        = index;
        this.leadErrorsAtStart  = index < this.callEndErrors.length ? this.callEndErrors[index] : 0;
        this.leadOwnErrors      = 0;
    }

    /**
     * Calls into one copy of the test, through one of the runner's functions, which read the script values inside the call.
     *
     * @return {@code true} if the call returned
     */
    private boolean call(@NotNull Copy copy, @NotNull String name, @NotNull StepKind kind) {
        JsScriptExtension.Attachment attachment = Objects.requireNonNull(copy.attachment());
        Function function = Objects.requireNonNull(switch (kind) {
            case START -> copy.startCall;
            case STEP -> copy.stepCall;
            case UNTIL -> copy.untilCall;
        });
        int errorsBefore = attachment.errors();

        copy.stepping = true;

        try {
            boolean completed = attachment.runtime().callShared(name, function, null, new Object[0]).completed();

            if (kind == StepKind.STEP) {
                Object value = copy.stepValue;

                copy.yielded = completed && value instanceof Scriptable object ? copy.tokens.remove(object) : null;
            }

            return completed;
        } finally {
            copy.stepping = false;

            if (copy.leads()) {
                // The error lines the test's own call wrote; the rest of the script's are the hooks'.
                this.leadOwnErrors += attachment.errors() - errorsBefore;
            } else {
                // The steps a copy made but did not yield are player 1's copy's to report.
                copy.tokens.clear();
            }
        }
    }

    /**
     * Ends the test after a call that threw or stopped the script; a failed {@code require} is a test failure, not an error.
     */
    private @Nullable String failedCall() {
        if (this.everyoneLeft) {
            return "game_ended";
        }

        if (!this.ended && !this.diverged) {
            this.error = this.lastError();
        }

        return null;
    }

    private @NotNull String lastError() {
        return this.lastError(this.leader());
    }

    private @NotNull String lastError(@NotNull Copy copy) {
        JsScriptExtension.Attachment attachment = copy.attachment();
        String last = attachment != null ? attachment.lastError() : null;

        return last != null ? last : "The test call failed.";
    }

    /**
     * Reports that a copy of the test did not do what player 1's did, which ends the test.
     *
     * @return the error that ends the copy's call
     */
    private @NotNull EvaluatorException diverge(@NotNull Copy copy, @NotNull String detail) {
        if (!this.diverged) {
            this.diverged = true;

            Token waiting = this.current;

            this.problems.add(RunnerMain.ordered("line", waiting != null ? waiting.line() : 0, "code", "diverged", "detail",
                                                 "player " + (copy.index + 1) + "'s copy of the test: " + detail, "usage",
                                                 "every player's copy of the test must make the same t calls and game changes; " +
                                                 "base its branches on t reads, not on what differs between machines"));
        }

        return Context.reportRuntimeError("The test diverged from the leading copy: " + detail);
    }

    /**
     * Runs a {@code t} call: in player 1's copy it acts and is recorded; in another copy it returns what the same call of player 1's copy
     * returned (or throws what it threw), and a call that is not the one player 1's copy made next diverges.
     *
     * @param signature what identifies the call
     * @param action    what the call does in player 1's copy
     * @return the call's value
     */
    private @Nullable Object act(@NotNull Copy copy, @NotNull String signature, @NotNull Action action) {
        if (copy.leads()) {
            try {
                Object value = action.perform();

                this.calls.add(new Call(signature, value, null));

                return value;
            } catch (RhinoException exception) {
                this.calls.add(new Call(signature, null, exception.details()));
                throw exception;
            } catch (RuntimeException exception) {
                this.calls.add(new Call(signature, null, exception.getClass().getSimpleName() + ": " + exception.getMessage()));
                throw exception;
            }
        }

        if (copy.replayed >= this.calls.size()) {
            throw this.diverge(copy, "it made " + signature + " where the leading copy made no further t call");
        }

        Call call = this.calls.get(copy.replayed);

        if (!call.signature().equals(signature)) {
            throw this.diverge(copy, "it made " + signature + " where the leading copy made " + call.signature());
        }

        copy.replayed++;

        if (call.error() != null) {
            throw Context.reportRuntimeError(call.error());
        }

        return call.value();
    }

    /**
     * Reports the frame-passing steps the test made but did not yield.
     *
     * @return {@code true} if there were none
     */
    private boolean checkYielded(@Nullable Token yielded) {
        Map<Scriptable, Token> tokens = this.leader().tokens;

        if (tokens.isEmpty()) {
            return true;
        }

        for (Token token : tokens.values()) {
            if (token != yielded) {
                this.problems.add(RunnerMain.ordered("line", token.line(), "code", "not_yielded", "detail", this.source(token.line()), "usage",
                                                     "yield " + token.call() + "(...): frames pass only when the test yields it"));
            }
        }

        tokens.clear();

        return false;
    }

    /**
     * The test's section of the report.
     *
     * @param runtimeVerdict the status the runtime decides, or {@code null} when the test decides
     * @param scriptErrors   the error lines of the whole script, the hooks' included
     */
    @NotNull Map<String, Object> section(@Nullable String runtimeVerdict) {
        boolean anyFailed;

        synchronized (this.expects) {
            anyFailed = this.expects.stream().anyMatch(result -> !Boolean.TRUE.equals(result.get("ok")));
        }

        Host running = this.host;

        // A run that stopped before the next call still counts the hook errors of the player who leads after a departure.
        if (running != null && !this.copies.isEmpty()) {
            for (Copy copy : this.copies) {
                if (running.present(copy.index + 1)) {
                    this.followLeader(copy.index);
                    break;
                }
            }
        }

        int hookErrors = this.copies.isEmpty() ? 0 : this.earlierHookErrors + this.leadHookErrors();
        String status;

        if (runtimeVerdict != null) {
            status = runtimeVerdict;
        } else if (!this.problems.isEmpty() || this.error != null) {
            status = "error";
        } else if (this.ended) {
            status = "failed";
        } else if (!this.finished) {
            status = "incomplete";
        } else {
            status = anyFailed || hookErrors > 0 ? "failed" : "passed";
        }

        Map<String, Object> section;

        synchronized (this.expects) {
            section = RunnerMain.ordered("status", status, "expects", List.copyOf(this.expects));
        }

        if (this.noTest) {
            // A file without a top-level test function only ran its hooks: a misspelt test(t) checks nothing.
            section.put("noTest", true);
        }

        synchronized (this.problems) {
            if (!this.problems.isEmpty()) {
                section.put("problems", List.copyOf(this.problems));
            }
        }

        if (this.error != null) {
            section.put("error", this.error);
        }

        Token waiting = this.current;

        if (!this.finished && !this.ended && this.error == null && !this.diverged && waiting != null) {
            section.put("stoppedAt", RunnerMain.ordered("line", waiting.line(), "step", this.source(waiting.line())));
        }

        if (hookErrors > 0) {
            section.put("scriptErrors", hookErrors);
        }

        synchronized (this.shots) {
            if (!this.shots.isEmpty()) {
                section.put("shots", List.copyOf(this.shots));
            }
        }

        return section;
    }


    private @NotNull Scriptable createTestObject(@NotNull Context context, @NotNull Scriptable scope, @NotNull Copy copy) {
        Scriptable t = context.newObject(scope);

        this.definePlayerActions(scope, t, copy, 1, "t.");
        define(scope, t, "wait", 1, (cx, s, self, arguments) -> {
            int frames = integer(arguments, 0, "t.wait(frames)", 1, MtestScript.MAXIMUM_WAIT_FRAMES, null);

            return this.token(cx, copy, new Wait(this.line(), frames));
        });
        define(scope, t, "until", 2, (cx, s, self, arguments) -> {
            this.requireStep(copy, "t.until");

            if (arguments.length < 1 || !(arguments[0] instanceof Function condition)) {
                throw Context.reportRuntimeError("t.until(condition, maxFrames): condition is not a function.");
            }

            int frames = integer(arguments, 1, "t.until(condition, maxFrames)", 1, MAXIMUM_UNTIL_FRAMES, null);

            return this.token(cx, copy, new Until(this.line(), condition, frames));
        });
        define(scope, t, "frame", 0, (cx, s, self, arguments) -> {
            this.requireStep(copy, "t.frame");

            return this.act(copy, "t.frame()@" + this.line(), () -> this.host().frame());
        });
        define(scope, t, "players", 0, (cx, s, self, arguments) -> this.playerCount);
        define(scope, t, "player", 1, (cx, s, self, arguments) -> {
            int player = integer(arguments, 0, "t.player(index 1-" + this.playerCount + ")", 1, this.playerCount, null);

            return copy.handles.computeIfAbsent(player, index -> {
                Scriptable handle = cx.newObject(scope);

                this.definePlayerActions(scope, handle, copy, index, "t.player(" + index + ").");
                return handle;
            });
        });
        define(scope, t, "expect", 1, (cx, s, self, arguments) -> this.matcher(cx, scope, copy, arguments.length > 0 ? arguments[0] : null,
                                                                                false));
        define(scope, t, "require", 1, (cx, s, self, arguments) -> this.matcher(cx, scope, copy, arguments.length > 0 ? arguments[0] : null,
                                                                                 true));

        return t;
    }

    /**
     * Defines one player's input and message lines on {@code t} (player 1) or on a {@code t.player(K)} handle.
     */
    private void definePlayerActions(@NotNull Scriptable scope, @NotNull Scriptable owner, @NotNull Copy copy, int player,
                                     @NotNull String prefix) {
        String tag = "p" + player + ".";

        define(scope, owner, "key", 2, (cx, s, self, arguments) -> {
            String usage = prefix + "key(name, frames)";
            int key = key(arguments, usage);
            int frames = integer(arguments, 1, usage, 1, MtestScript.MAXIMUM_HOLD_FRAMES, MtestScript.DEFAULT_HOLD_FRAMES);

            return this.token(cx, copy, new Key(this.line(), prefix, player, key, frames));
        });
        define(scope, owner, "keyDown", 1, (cx, s, self, arguments) -> {
            int key = key(arguments, prefix + "keyDown(name)");

            this.requireStep(copy, prefix + "keyDown");
            this.act(copy, tag + "keyDown(" + key + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "keyDown");
                this.host().keyDown(player, key);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "keyUp", 1, (cx, s, self, arguments) -> {
            int key = key(arguments, prefix + "keyUp(name)");

            this.requireStep(copy, prefix + "keyUp");
            this.act(copy, tag + "keyUp(" + key + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "keyUp");
                this.host().keyUp(player, key);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "click", 4, (cx, s, self, arguments) -> {
            String usage = prefix + "click(x, y, button, frames)";
            int x = integer(arguments, 0, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);
            int y = integer(arguments, 1, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);
            int button = button(arguments, 2, usage);
            int frames = integer(arguments, 3, usage, 1, MtestScript.MAXIMUM_HOLD_FRAMES, MtestScript.DEFAULT_HOLD_FRAMES);

            return this.token(cx, copy, new Click(this.line(), prefix, player, x, y, button, frames, false));
        });
        define(scope, owner, "clickScreen", 4, (cx, s, self, arguments) -> {
            String usage = prefix + "clickScreen(x, y, button, frames)";
            int x = integer(arguments, 0, usage, 0, LiveMapSession.VIEWPORT_WIDTH - 1, null);
            int y = integer(arguments, 1, usage, 0, LiveMapSession.VIEWPORT_HEIGHT - 1, null);
            int button = button(arguments, 2, usage);
            int frames = integer(arguments, 3, usage, 1, MtestScript.MAXIMUM_HOLD_FRAMES, MtestScript.DEFAULT_HOLD_FRAMES);

            return this.token(cx, copy, new Click(this.line(), prefix, player, x, y, button, frames, true));
        });
        define(scope, owner, "mouse", 2, (cx, s, self, arguments) -> {
            String usage = prefix + "mouse(x, y)";
            int x = integer(arguments, 0, usage, 0, LiveMapSession.VIEWPORT_WIDTH - 1, null);
            int y = integer(arguments, 1, usage, 0, LiveMapSession.VIEWPORT_HEIGHT - 1, null);

            this.requireStep(copy, prefix + "mouse");
            this.act(copy, tag + "mouse(" + x + "," + y + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "mouse");
                this.host().mouse(player, x, y);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "press", 3, (cx, s, self, arguments) -> {
            String usage = prefix + "press(x, y, button)";
            int x = integer(arguments, 0, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);
            int y = integer(arguments, 1, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);
            int button = button(arguments, 2, usage);

            this.requireStep(copy, prefix + "press");
            this.act(copy, tag + "press(" + x + "," + y + "," + button + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "press");
                this.host().press(player, x, y, button);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "release", 1, (cx, s, self, arguments) -> {
            int button = button(arguments, 0, prefix + "release(button)");

            this.requireStep(copy, prefix + "release");
            this.act(copy, tag + "release(" + button + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "release");
                this.host().release(player, button);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "view", 2, (cx, s, self, arguments) -> {
            String usage = prefix + "view(x, y)";
            int x = integer(arguments, 0, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);
            int y = integer(arguments, 1, usage, 0, MtestScript.MAXIMUM_COORDINATE, null);

            this.requireStep(copy, prefix + "view");
            this.act(copy, tag + "view(" + x + "," + y + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "view");
                this.host().view(player, x, y);
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "chat", 1, (cx, s, self, arguments) -> {
            String chat = arguments.length > 0 && arguments[0] instanceof CharSequence sequence ? sequence.toString() : null;

            if (chat == null || chat.isEmpty() || chat.getBytes(StandardCharsets.UTF_8).length > MtestScript.MAXIMUM_CHAT_BYTES ||
                chat.chars().anyMatch(character -> character < 0x20 || character == 0x7F)) {
                throw Context.reportRuntimeError(prefix + "chat(text): text is 1 to " + MtestScript.MAXIMUM_CHAT_BYTES +
                                                 " bytes of UTF-8 without control characters.");
            }

            this.requireStep(copy, prefix + "chat");
            this.act(copy, tag + "chat(" + chat + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "chat");
                if (!this.host().chat(player, chat)) {
                    throw Context.reportRuntimeError(prefix + "chat(text) needs a network game; the runner plays a test that calls .chat( as one.");
                }

                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "shot", 1, (cx, s, self, arguments) -> {
            int line = this.line();
            String name = arguments.length > 0 && !(arguments[0] instanceof Undefined) ? Context.toString(arguments[0]) : "line" + line;

            this.requireStep(copy, prefix + "shot");
            this.act(copy, tag + "shot(" + name + ")@" + line, () -> {
                this.requirePresent(player, prefix + "shot");
                if (!SHOT_NAME.matcher(name).matches()) {
                    throw Context.reportRuntimeError(prefix + "shot(name): name is 1 to 40 of A-Z a-z 0-9 _ -.");
                }

                if (this.shots.size() >= MtestScript.MAXIMUM_SHOTS) {
                    throw Context.reportRuntimeError(prefix + "shot(name): a test takes at most " + MtestScript.MAXIMUM_SHOTS + " shots.");
                }

                if (!this.shotNames.add(player + ":" + name.toLowerCase(Locale.ROOT))) {
                    throw Context.reportRuntimeError(prefix + "shot(name): the name " + name + " is taken.");
                }

                this.shots.add(this.host().shot(player, line, name));
                return null;
            });
            return Undefined.instance;
        });
        define(scope, owner, "deaths", 2, (cx, s, self, arguments) -> {
            String usage = prefix + "deaths(player 1-12, unit 0-227)";
            int target = integer(arguments, 0, usage, 1, 12, null);
            int unit = integer(arguments, 1, usage, 0, 227, null);

            this.requireStep(copy, prefix + "deaths");

            return this.act(copy, tag + "deaths(" + target + "," + unit + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "deaths");
                return this.host().reads(player).deaths(target - 1, unit);
            });
        });
        define(scope, owner, "memory", 1, (cx, s, self, arguments) -> {
            String usage = prefix + "memory(address)";
            long address = number(arguments, 0, usage, 0, 0xFFFF_FFFFL);

            if (address % 4 != 0) {
                throw Context.reportRuntimeError(usage + ": the address is not 4-byte aligned.");
            }

            this.requireStep(copy, prefix + "memory");

            return this.act(copy, tag + "memory(" + address + ")@" + this.line(), () -> {
                this.requirePresent(player, prefix + "memory");
                return (double) this.host().reads(player).memory((int) address);
            });
        });
        define(scope, owner, "units", 0, (cx, s, self, arguments) -> {
            this.requireStep(copy, prefix + "units");

            return this.act(copy, tag + "units()@" + this.line(), () -> {
                this.requirePresent(player, prefix + "units");
                return this.host().reads(player).liveUnits();
            });
        });

        for (boolean drop : new boolean[]{false, true}) {
            String call = drop ? "drop" : "leave";

            define(scope, owner, call, 0, (cx, s, self, arguments) -> {
                this.requireStep(copy, prefix + call);
                this.act(copy, tag + call + "()@" + this.line(), () -> {
                    if (this.playerCount < MINIMUM_PLAYERS) {
                        throw Context.reportRuntimeError(prefix + call + "() needs a multiplayer test (// @players N).");
                    }

                    this.requirePresent(player, prefix + call);
                    this.host().leave(player, drop);
                    return null;
                });
                return Undefined.instance;
            });
        }

        define(scope, owner, "text", 0, (cx, s, self, arguments) -> {
            this.requireStep(copy, prefix + "text");

            @SuppressWarnings("unchecked")
            List<String> lines = (List<String>) Objects.requireNonNull(this.act(copy, tag + "text()@" + this.line(), () -> {
                this.requirePresent(player, prefix + "text");
                return List.copyOf(this.host().text(player));
            }));
            Scriptable array = cx.newArray(scope, lines.toArray());

            copy.textReads.put(array, player);

            return array;
        });
    }

    private @NotNull Scriptable matcher(@NotNull Context context, @NotNull Scriptable scope, @NotNull Copy copy, @Nullable Object actual,
                                        boolean require) {
        this.requireStep(copy, require ? "t.require" : "t.expect");

        Scriptable matcher = context.newObject(scope);
        Scriptable not = context.newObject(scope);
        Comparison same = (left, right) -> org.mozilla.javascript.ScriptRuntime.shallowEq(left, right);
        Comparison contains = JsTest::contains;
        Integer player = actual instanceof Scriptable object ? copy.textReads.get(object) : null;

        this.defineComparison(scope, copy, matcher, "toBe", actual, player, false, require, same);
        this.defineComparison(scope, copy, matcher, "atLeast", actual, player, false, require,
                              (left, right) -> Context.toNumber(left) >= Context.toNumber(right));
        this.defineComparison(scope, copy, matcher, "atMost", actual, player, false, require,
                              (left, right) -> Context.toNumber(left) <= Context.toNumber(right));
        this.defineComparison(scope, copy, matcher, "above", actual, player, false, require,
                              (left, right) -> Context.toNumber(left) > Context.toNumber(right));
        this.defineComparison(scope, copy, matcher, "below", actual, player, false, require,
                              (left, right) -> Context.toNumber(left) < Context.toNumber(right));
        this.defineComparison(scope, copy, matcher, "toContain", actual, player, false, require, contains);
        this.defineComparison(scope, copy, not, "toBe", actual, player, true, require, same);
        this.defineComparison(scope, copy, not, "toContain", actual, player, true, require, contains);
        ScriptableObject.putProperty(matcher, "not", not);

        return matcher;
    }

    private void defineComparison(@NotNull Scriptable scope, @NotNull Copy copy, @NotNull Scriptable owner, @NotNull String name,
                                  @Nullable Object actual, @Nullable Integer player, boolean negated, boolean require,
                                  @NotNull Comparison comparison) {
        define(scope, owner, name, 1, (cx, s, self, arguments) -> {
            String call = require ? "t.require" : "t.expect";

            this.requireStep(copy, call);

            Object expected = arguments.length > 0 ? arguments[0] : Undefined.instance;
            boolean ok = comparison.holds(actual, expected) != negated;
            int line = this.line();

            return this.act(copy, call + "." + (negated ? "not." : "") + name + "(" + ok + ")@" + line, () -> {
                Map<String, Object> result = RunnerMain.ordered("line", line, "expect", this.source(line), "ok", ok, "actual", toJava(actual),
                                                                "frame", this.host().frame());

                if (player != null && this.playerCount > 1) {
                    result.put("player", player);
                }

                this.expects.add(result);

                if (!ok && require) {
                    this.ended = true;
                    throw Context.reportRuntimeError("t.require failed: " + this.source(line));
                }

                return ok;
            });
        });
    }

    private static boolean contains(@Nullable Object actual, @Nullable Object expected) {
        String part = Context.toString(expected);

        if (actual instanceof NativeArray array) {
            for (Object item : array) {
                if (Context.toString(item).contains(part)) {
                    return true;
                }
            }

            return false;
        }

        return actual instanceof CharSequence sequence && sequence.toString().contains(part);
    }

    private @NotNull Scriptable token(@NotNull Context context, @NotNull Copy copy, @NotNull Token token) {
        this.requireStep(copy, token.call());
        this.act(copy, token.signature(), () -> null);

        Scriptable object = context.newObject(Objects.requireNonNull(copy.global));

        ScriptableObject.putProperty(object, "step", token.call());
        copy.tokens.put(object, token);

        return object;
    }

    private void requireStep(@NotNull Copy copy, @NotNull String call) {
        if (!copy.stepping) {
            throw Context.reportRuntimeError(call + " works only inside test(t) and the condition of t.until, not in a hook.");
        }
    }

    /**
     * @return the runner, inside an acting call of player 1's copy
     */
    private @NotNull Host host() {
        Host current = this.host;

        if (current == null) {
            throw Context.reportRuntimeError("t works only inside test(t) and the condition of t.until, not in a hook.");
        }

        return current;
    }

    /**
     * @return the line of the test file the running call is on
     */
    private int line() {
        // An error made for the running call takes its position from the script stack.
        return Context.reportRuntimeError("position").lineNumber();
    }

    private @NotNull String source(int line) {
        if (line < 1 || line > this.lines.size()) {
            return "";
        }

        String source = this.lines.get(line - 1).strip();

        return source.length() > MAXIMUM_SOURCE_CHARS ? source.substring(0, MAXIMUM_SOURCE_CHARS) + "…" : source;
    }

    private static @Nullable String signature(@Nullable Token token) {
        return token != null ? token.signature() : null;
    }

    private static @NotNull String describeToken(@Nullable Token token) {
        return token != null ? token.signature() : "no step";
    }

    private static void define(@NotNull Scriptable scope, @NotNull Scriptable owner, @NotNull String name, int length, @NotNull Callable body) {
        ScriptableObject.putProperty(owner, name, new LambdaFunction(scope, name, length, body));
    }

    private static int integer(@Nullable Object @NotNull [] arguments, int index, @NotNull String usage, int minimum, int maximum,
                               @Nullable Integer fallback) {
        if ((index >= arguments.length || arguments[index] instanceof Undefined) && fallback != null) {
            return fallback;
        }

        return (int) number(arguments, index, usage, minimum, maximum);
    }

    private static long number(@Nullable Object @NotNull [] arguments, int index, @NotNull String usage, long minimum, long maximum) {
        if (index >= arguments.length || !(arguments[index] instanceof Number value)) {
            throw Context.reportRuntimeError(usage + ": argument " + (index + 1) + " is not a number.");
        }

        double number = value.doubleValue();

        if (number != Math.rint(number) || number < minimum || number > maximum) {
            throw Context.reportRuntimeError(usage + ": argument " + (index + 1) + " is not a whole number in " + minimum + ".." + maximum + ".");
        }

        return (long) number;
    }

    private static int key(@Nullable Object @NotNull [] arguments, @NotNull String usage) {
        if (arguments.length == 0 || !(arguments[0] instanceof CharSequence name)) {
            throw Context.reportRuntimeError(usage + ": name is not a string.");
        }

        try {
            return MtestScript.parseKey(name.toString(), usage);
        } catch (MtestScript.LineException exception) {
            throw Context.reportRuntimeError(usage + ": unknown key " + name + " (A-Z, 0-9, F1-F12, KP_0-KP_9, SPACE, ENTER, ESCAPE, TAB, " +
                                             "BACKSPACE, SHIFT, CTRL, ALT, LEFT, UP, RIGHT, DOWN, INSERT, DELETE, HOME, END, PAGEUP, PAGEDOWN).");
        }
    }

    private static int button(@Nullable Object @NotNull [] arguments, int index, @NotNull String usage) {
        if (index >= arguments.length || arguments[index] instanceof Undefined) {
            return MtestScript.LEFT_BUTTON;
        }

        return switch (Context.toString(arguments[index]).toLowerCase(Locale.ROOT)) {
            case "left" -> MtestScript.LEFT_BUTTON;
            case "right" -> MtestScript.RIGHT_BUTTON;
            case "middle" -> MtestScript.MIDDLE_BUTTON;
            default -> throw Context.reportRuntimeError(usage + ": button is 'left', 'right' or 'middle'.");
        };
    }

    /**
     * @return a script value as a report value
     */
    static @Nullable Object toJava(@Nullable Object value) {
        if (value == null || value instanceof Undefined) {
            return null;
        }

        if (value instanceof Boolean || value instanceof CharSequence) {
            return value instanceof CharSequence sequence ? sequence.toString() : value;
        }

        if (value instanceof Number number) {
            double real = number.doubleValue();

            return real == Math.rint(real) && Math.abs(real) < 1e15 ? (Object) (long) real : (Object) real;
        }

        if (value instanceof NativeArray array) {
            List<Object> items = new ArrayList<>();

            for (Object item : array) {
                if (items.size() >= MAXIMUM_ACTUAL_ITEMS) {
                    break;
                }

                items.add(toJava(item));
            }

            return items;
        }

        return Context.toString(value);
    }

    private static @NotNull String describe(@Nullable Object value) {
        Object java = toJava(value);

        return "yielded " + (java == null ? "undefined" : java.toString());
    }
}
