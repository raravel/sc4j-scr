package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptSimulationPlugin;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptTrailer;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Attaches SC:R Enhanced's script runtime to the games of a run whose {@code --js} names a script folder ({@link #arm}). The game finds
 * the extension through {@code META-INF/services} when it attaches its SC:R system; without {@link #arm} it creates no plugin, so a run
 * without {@code --js} plays exactly as before. The script package comes from the folder, never from the map file, which stays the bytes the
 * build wrote.
 * <p>
 * Each game of the run (one per player of a multiplayer run, as on every player's machine) gets its own runtime: {@link #prepare} before the
 * game is made lets the next game the extension sees take the armed package, with the globals of that game's runtime. The games are kept in
 * the order they were made ({@link #attachment}); the first is player 1's.
 * <p>
 * The script's log messages and errors (an uncaught error, a call over the instruction budget, an unknown hook) are kept with the frame they
 * came in, at most {@value #MAXIMUM_LINES} lines of at most {@value #MAXIMUM_MESSAGE_CHARS} characters per game; the rest are counted.
 */
public final class JsScriptExtension implements ScrSimulationExtension {
    static final int MAXIMUM_LINES = 400;
    static final int MAXIMUM_MESSAGE_CHARS = 1000;

    private static @Nullable ScriptTrailer armed;
    private static boolean prepared;
    private static @Nullable BiConsumer<Context, Scriptable> preparedGlobals;
    private static @NotNull List<Object> warnings = List.of();
    private static final @NotNull List<Attachment> ATTACHED = new ArrayList<>();

    /**
     * The runtime of one game and its log.
     */
    static final class Attachment {
        private final @NotNull Game game;
        private final @NotNull List<Map<String, Object>> lines = new ArrayList<>();
        private @Nullable ScriptSimulationPlugin plugin;
        private int omitted;
        private int errors;
        private @Nullable String lastErrorBeyondLines;

        private Attachment(@NotNull Game game) {
            this.game = game;
        }

        /**
         * @return the game the runtime runs in
         */
        @NotNull Game game() {
            return this.game;
        }

        /**
         * @return the runtime of the attached script
         */
        @NotNull ScriptRuntime runtime() {
            synchronized (JsScriptExtension.class) {
                return requirePlugin().getRuntime();
            }
        }

        private @NotNull ScriptSimulationPlugin requirePlugin() {
            ScriptSimulationPlugin current = this.plugin;

            if (current == null) {
                throw new IllegalStateException("The plugin is made with its attachment.");
            }

            return current;
        }

        /**
         * @return the error lines written so far
         */
        int errors() {
            synchronized (JsScriptExtension.class) {
                return this.errors;
            }
        }

        /**
         * @return the message of the newest error line, or {@code null}
         */
        @Nullable String lastError() {
            synchronized (JsScriptExtension.class) {
                // An error past the kept lines is newer than any of them.
                if (this.lastErrorBeyondLines != null) {
                    return this.lastErrorBeyondLines;
                }

                for (int index = this.lines.size() - 1; index >= 0; index--) {
                    if ("error".equals(this.lines.get(index).get("level"))) {
                        return (String) this.lines.get(index).get("message");
                    }
                }

                return null;
            }
        }

        private void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
            synchronized (JsScriptExtension.class) {
                String text = message.length() > MAXIMUM_MESSAGE_CHARS ? message.substring(0, MAXIMUM_MESSAGE_CHARS) + "…" : message;

                if (level == LogLevel.ERROR) {
                    this.errors++;
                }

                if (this.lines.size() >= MAXIMUM_LINES) {
                    this.omitted++;

                    if (level == LogLevel.ERROR) {
                        this.lastErrorBeyondLines = text;
                    }

                    return;
                }

                this.lines.add(RunnerMain.ordered("frame", this.game.getCurrentFrame(), "level", level.name().toLowerCase(), "module",
                                                  moduleName, "message", text));
            }
        }
    }

    /**
     * Lets the games prepared from now on ({@link #prepare}) run the script package of {@code trailer}.
     *
     * @param trailer  the script package of the test folder, with its resources
     * @param findings the warnings of the folder's check
     */
    static synchronized void arm(@NotNull ScriptTrailer trailer, @NotNull List<Object> findings) {
        armed    = trailer;
        warnings = List.copyOf(findings);
    }

    /**
     * Lets the next game this extension sees run the armed script package; does nothing when none is armed.
     *
     * @param globals adds the host's globals to that game's script global scope, or {@code null}
     */
    static synchronized void prepare(@Nullable BiConsumer<Context, Scriptable> globals) {
        prepared        = armed != null;
        preparedGlobals = globals;
    }

    /**
     * @return whether a package is armed
     */
    static synchronized boolean isArmed() {
        return armed != null;
    }

    /**
     * @param index the game's place in the order the games were made, {@code 0} for player 1's
     * @return the attachment, or {@code null} if fewer games got the script
     */
    static synchronized @Nullable Attachment attachment(int index) {
        return index < ATTACHED.size() ? ATTACHED.get(index) : null;
    }

    /**
     * @param game a game of the run
     * @return the attachment of the game, or {@code null} if it got no script
     */
    static synchronized @Nullable Attachment attachmentOf(@NotNull Game game) {
        for (Attachment attachment : ATTACHED) {
            if (attachment.game == game) {
                return attachment;
            }
        }

        return null;
    }

    @Override
    public @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        synchronized (JsScriptExtension.class) {
            ScriptTrailer trailer = armed;

            if (trailer == null || !prepared) {
                return null;
            }

            prepared = false;

            Attachment attachment = new Attachment(game);

            ATTACHED.add(attachment);
            attachment.plugin = new ScriptSimulationPlugin(game, trailer.getScripts(), trailer.getResources(), attachment::write,
                                                           preparedGlobals);
            preparedGlobals   = null;

            return attachment.plugin;
        }
    }

    /**
     * @param lead the index of the game whose runtime leads the report: player 1's, or the first player still in the game once it left
     * @return the report section of the run's script: whether it was attached, ran without errors or was stopped, and its log; the runtime of
     * the leading game, with the error counts of the other players' games when there are several
     */
    static synchronized @NotNull Map<String, Object> report(int lead) {
        Attachment first = lead >= 0 && lead < ATTACHED.size() ? ATTACHED.get(lead) : null;
        String status;
        int errors = first != null ? first.errors : 0;

        if (first == null || first.plugin == null) {
            status = "not_attached";
        } else if (first.plugin.getRuntime().isStopped()) {
            status = "stopped";
        } else {
            status = errors > 0 ? "errors" : "ok";
        }

        Map<String, Object> section = RunnerMain.ordered("status", status, "errors", errors, "log",
                                                         first != null ? List.copyOf(first.lines) : List.of());

        if (!warnings.isEmpty()) {
            section.put("findings", warnings);
        }

        if (first != null && first.omitted > 0) {
            section.put("omittedLines", first.omitted);
        }

        if (ATTACHED.size() > 1) {
            List<Object> others = new ArrayList<>();

            section.put("player", lead + 1);

            for (int index = 0; index < ATTACHED.size(); index++) {
                if (index == lead) {
                    continue;
                }

                Attachment other = ATTACHED.get(index);

                others.add(RunnerMain.ordered("player", index + 1, "errors", other.errors, "stopped",
                                              other.plugin != null && other.plugin.getRuntime().isStopped()));
            }

            section.put("otherPlayers", others);
        }

        return section;
    }
}
