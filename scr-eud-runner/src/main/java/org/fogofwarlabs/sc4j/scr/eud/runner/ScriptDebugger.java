package org.fogofwarlabs.sc4j.scr.eud.runner;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntSupplier;
import org.mozilla.javascript.*;
import org.mozilla.javascript.debug.*;

final class ScriptDebugger implements Debugger {
    private final DebugRun run;
    private final IntSupplier frame;
    private final Runnable heartbeat;
    private final Deque<Frame> stack = new ArrayDeque<>();
    private final List<Object> events = new ArrayList<>();
    private final Set<Integer> breaks = new HashSet<>();
    private boolean step;
    private int sequence;

    ScriptDebugger(DebugRun run, IntSupplier frame, Runnable heartbeat) {
        this.run = run;
        this.frame = frame;
        this.heartbeat = heartbeat;
        run.result.put("lines", events);
        for (Object n : run.list("breakpoints")) breaks.add(((Number)n).intValue());
        step = Boolean.TRUE.equals(run.config.get("step"));
    }

    public void handleCompilationDone(Context cx, DebuggableScript script, String source) {}

    public DebugFrame getFrame(Context cx, DebuggableScript script) {
        return script.getSourceName() != null && script.getSourceName().contains(".test.js") ? new Frame(script) : null;
    }

    private final class Frame implements DebugFrame {
        final DebuggableScript script;
        Scriptable scope;
        int line;

        Frame(DebuggableScript script) { this.script = script; }

        public void onEnter(Context cx, Scriptable activation, Scriptable self, Object[] arguments) {
            scope = activation;
            stack.remove(this);
            stack.push(this);
        }

        public void onExit(Context cx, boolean thrown, Object result) { stack.remove(this); }
        public void onExceptionThrown(Context cx, Throwable error) {}
        public void onDebuggerStatement(Context cx) { step = true; }

        private String label() {
            return Objects.toString(script.getFunctionName(), "") + ":" + line;
        }

        public void onLineChange(Context cx, int current) {
            line = current;
            if (scope == null || !script.isFunction()) return;
            boolean pause = step || breaks.contains(line);
            if (!pause && events.size() >= 128) return;
            Map<String,Object> locals = new LinkedHashMap<>();
            Set<String> names = new LinkedHashSet<>();
            for (Object name : run.list("watch")) names.add((String)name);
            for (int i = 0; i < Math.min(script.getParamAndVarCount(), 20); i++) names.add(script.getParamOrVarName(i));
            for (String name : names) {
                Object value = Scriptable.NOT_FOUND;
                for (Scriptable cursor = scope; cursor != null && cursor.getParentScope() != null; cursor = cursor.getParentScope()) {
                    value = cursor.get(name, cursor);
                    if (value != Scriptable.NOT_FOUND) break;
                }
                if (value instanceof Number n && Double.isFinite(n.doubleValue()) || value instanceof Boolean) locals.put(name, value);
                else if (value instanceof CharSequence s) locals.put(name, s.subSequence(0, Math.min(s.length(), 160)).toString());
                else locals.put(name, value == Scriptable.NOT_FOUND ? "<unavailable>" : value == null ? "null" :
                    value instanceof Scriptable obj ? "[" + obj.getClassName() + "]" : "undefined");
            }
            Map<String,Object> event = Map.of("id", ++sequence, "frame", frame.getAsInt(), "line", line,
                "file", script.getSourceName(), "locals", locals, "stack", stack.stream().limit(16).map(Frame::label).toList(), "breakpoint", pause);
            if (events.size() < 128) events.add(event);
            else if (pause) events.set(127, event);
            if (pause && Boolean.TRUE.equals(run.config.get("interactive"))) waitForCommand(event);
        }
    }

    private void waitForCommand(Map<String,Object> event) {
        Path paused = run.folder.resolve("paused.json");
        Path control = run.folder.resolve("resume-" + sequence);
        try {
            Path tmp = run.folder.resolve("paused.tmp");
            Files.writeString(tmp, Json.write(event));
            Files.move(tmp, paused, StandardCopyOption.REPLACE_EXISTING);
            while (!Files.exists(control)) {
                heartbeat.run();
                Thread.sleep(60);
            }
            String cmd = Files.readString(control).trim();
            step = cmd.equals("step");
            if (cmd.equals("finish")) breaks.clear();
            Files.deleteIfExists(paused);
            Files.deleteIfExists(control);
        } catch (IOException | InterruptedException error) {
            throw new IllegalStateException(error);
        }
    }
}
