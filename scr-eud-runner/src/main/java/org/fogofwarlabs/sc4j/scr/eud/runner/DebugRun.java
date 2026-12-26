package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptContextFactory;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

final class DebugRun {
    final Map<String, Object> result = new LinkedHashMap<>();
    final Map<?, ?> config;
    final List<Object> inputs = new ArrayList<>();
    final List<Object> timeline = new ArrayList<>();
    final List<Object> branches = new ArrayList<>();
    final List<Integer> addresses;
    final Path folder;
    private boolean branching;
    private int stride = 1;
    private Map<String, Object> divergence;

    DebugRun(Path path) throws IOException {
        folder = path.getParent();
        config = (Map<?, ?>) JsonReader.parse(Files.readAllBytes(path));
        addresses = list("memory").stream().limit(16).map(v -> ((Number)v).intValue()).toList();
        result.put("timeline", timeline);
        result.put("inputs", inputs);
        result.put("branches", branches);
    }

    List<?> list(String key) {
        return config.get(key) instanceof List<?> values ? values : List.of();
    }

    void attach(IntSupplier frame, Runnable heartbeat) {
        ScriptContextFactory.DEBUGGER.set(new ScriptDebugger(this, frame, heartbeat));
    }

    JsTest.Host record(JsTest.Host host) {
        return (JsTest.Host) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{JsTest.Host.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "holdKey", "keyDown", "keyUp", "click", "clickScreen", "mouse", "press", "release", "view", "chat", "leave" -> {
                    if (inputs.size() >= 8192) throw new IllegalArgumentException("Too many recorded inputs");
                    inputs.add(Map.of("frame", host.frame(), "action", method.getName(), "args", List.of(args)));
                }
            }
            try {
                return method.invoke(host, args);
            } catch (InvocationTargetException error) {
                throw error.getCause();
            }
        });
    }

    private Map<String, Object> state(Game game, int frame) {
        GameReads reads = new GameReads(game);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("frame", frame);
        row.put("hash", Long.toHexString(game.getEngineGame().computeSharedStateHash()));
        row.put("units", reads.liveUnits());
        Map<String, Object> memory = new LinkedHashMap<>();
        for (int address : addresses) memory.put("0x" + Integer.toHexString(address), reads.memory(address));
        row.put("memory", memory);
        var triggers = game.getTriggerContext();
        if (triggers != null) {
            row.put("cycle", triggers.getCycleCountdown());
            row.put("wait", triggers.getWaitCountdown());
            row.put("timers", java.util.stream.IntStream.range(0, 8).map(triggers::getWaitTimer).boxed().toList());
        }
        return row;
    }

    void observe(int frame, List<Game> games, Consumer<Map<String,Object>> trace) {
        if (!branching && frame % stride == 0) {
            if (timeline.size() >= 256) {
                stride *= 2;
                for (int i = timeline.size() - 1; i >= 0; i -= 2) timeline.remove(i);
            }
            timeline.add(state(games.getFirst(), frame));
        }
        if (games.size() < 2 || divergence != null) return;
        long hash = games.getFirst().getEngineGame().computeSharedStateHash();
        for (int i = 1; i < games.size(); i++) {
            if (games.get(i).getEngineGame().computeSharedStateHash() != hash) {
                divergence = differences(games, frame);
                trace.accept(divergence);
                result.put("firstDifference", divergence);
                break;
            }
        }
    }

    private Map<String, Object> differences(List<Game> games, int frame) {
        Map<String,Object> diff = new LinkedHashMap<>();
        diff.put("frame", frame);
        diff.put("states", games.stream().map(g -> state(g, frame)).toList());
        diff.put("minerals", games.stream().map(g -> java.util.stream.IntStream.range(0, 8)
            .map(i -> {
                var player = g.getPlayerTable().getPlayer(i);
                return player == null ? 0 : player.getMinerals();
            }).boxed().toList()).toList());
        List<Object> peers = new ArrayList<>();
        var base = games.getFirst().getEngineGame().computeDetailedSharedStateHashBreakdown();
        GameReads first = new GameReads(games.getFirst());
        for (int i = 1; i < games.size(); i++) {
            var other = games.get(i);
            GameReads reads = new GameReads(other);
            List<Object> changes = new ArrayList<>();
            for (int slot = 0; slot < GameReads.UNIT_ENTRIES && changes.size() < 24; slot++) {
                int start = GameReads.UNIT_TABLE_ADDRESS + slot * GameReads.UNIT_ENTRY_SIZE;
                if (reads.memory(start + 12) == 0 && first.memory(start + 12) == 0) continue;
                for (int offset : new int[]{8, 12, 40, 76, 100, 160}) {
                    long a = first.memory(start + offset), b = reads.memory(start + offset);
                    if (a != b) changes.add(Map.of("slot", slot, "offset", offset, "p1", a, "other", b));
                }
            }
            List<Object> deaths = new ArrayList<>();
            for (int u = 0; u < 228 && deaths.size() < 24; u++) {
                for (int p = 0; p < 12; p++) {
                    int a = first.deaths(p, u), b = reads.deaths(p, u);
                    if (a != b) deaths.add(Map.of("player", p + 1, "unit", u, "p1", a, "other", b));
                }
            }
            peers.add(Map.of("player", i + 1, "units", changes, "deaths", deaths,
                "parts", base.findDifferentParts(other.getEngineGame().computeDetailedSharedStateHashBreakdown())));
        }
        diff.put("peers", peers);
        return diff;
    }

    void diagnose(Map<String,Object> runtime, List<Game> games, int frame, Consumer<Map<String,Object>> trace) {
        if (divergence == null) {
            divergence = differences(games, frame);
            trace.accept(divergence);
        }
        runtime.put("firstDifference", divergence);
    }

    private static int number(List<?> args, int index) {
        return Math.toIntExact(((Number)args.get(index)).longValue());
    }

    private String replay(JsTest.Host host, int until) {
        for (Object item : list("inputs")) {
            Map<?,?> event = (Map<?,?>)item;
            int frame = ((Number)event.get("frame")).intValue();
            if (frame > until) break;
            if (frame < host.frame()) throw new IllegalArgumentException("Overlapping replay input at " + frame);
            String stop = host.advance(frame - host.frame());
            if (stop != null) return stop;
            List<?> args = (List<?>)event.get("args");
            int p = number(args, 0);
            String action = (String)event.get("action");
            switch (action) {
                case "keyDown" -> host.keyDown(p, number(args, 1));
                case "keyUp" -> host.keyUp(p, number(args, 1));
                case "holdKey" -> stop = host.holdKey(p, number(args, 1), Math.min(until-frame, number(args, 2)));
                case "mouse" -> host.mouse(p, number(args, 1), number(args, 2));
                case "view" -> host.view(p, number(args, 1), number(args, 2));
                case "press" -> host.press(p, number(args, 1), number(args, 2), number(args, 3));
                case "release" -> host.release(p, number(args, 1));
                case "click" -> stop = host.click(p, number(args, 1), number(args, 2), number(args, 3), Math.min(until-frame, number(args, 4)));
                case "clickScreen" -> {
                    if (frame == until) return null;
                    stop = host.clickScreen(p, number(args, 1), number(args, 2), number(args, 3), Math.min(until-frame-1, number(args, 4)));
                }
                case "chat" -> host.chat(p, (String)args.get(1));
                case "leave" -> host.leave(p, (Boolean)args.get(1));
                default -> throw new IllegalArgumentException("Invalid replay input");
            }
            if (stop != null) return stop;
        }
        return host.advance(until - host.frame());
    }

    String explore(JsTest.Host host, int frames, List<Game> games, java.util.function.Supplier<Runnable> save) throws IOException {
        int at = config.get("checkpoint") instanceof Number n ? n.intValue() : frames;
        if (at < 0 || at > frames) throw new IllegalArgumentException("Checkpoint outside run");
        String stop = replay(host, at);
        if (stop != null) return stop;
        Game game = games.getFirst();
        result.put("checkpoint", state(game, at));
        if (at == frames && list("keys").isEmpty()) return null;
        var engine = game.getEngineGame();
        if (games.size() != 1 || !engine.canSnapshot()) {
            result.put("snapshotUnavailable", "Use a single player map without a script plugin");
            return host.advance(frames - at);
        }
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        Runnable reset = save.get();
        snapshot.capture(engine, true);
        result.put("snapshotBytes", snapshot.getSize() + snapshot.getLocalSize());
        stop = host.advance(frames - at);
        if (stop != null && !stop.equals("game_ended")) return stop;
        result.put("baseline", state(game, host.frame()));
        branching = true;
        for (Object key : list("keys").stream().limit(8).toList()) {
            snapshot.restore(engine, true);
            reset.run();
            if (!state(game, host.frame()).equals(result.get("checkpoint"))) throw new IOException("Restored state differs from checkpoint");
            int code = ((Number)key).intValue();
            if (code < 0 || code > 255) throw new IllegalArgumentException("Invalid key");
            String end = code == 0 ? host.advance(frames - at) : host.holdKey(1, code, frames - at);
            Map<String,Object> branch = state(game, host.frame());
            branch.put("key", code);
            branch.put("text", new GameReads(game).messageLines());
            branch.put("stop", end);
            branches.add(branch);
            if (end != null && !end.equals("game_ended")) return end;
        }
        snapshot.restore(engine, true);
        reset.run();
        result.put("rewound", state(game, host.frame()));
        return stop;
    }

    void finish(int frame, List<Game> games) {
        result.put("final", state(games.getFirst(), frame));
        result.put("players", games.size());
    }
}
