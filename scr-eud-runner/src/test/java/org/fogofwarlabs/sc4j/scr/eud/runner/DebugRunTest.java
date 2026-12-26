package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class DebugRunTest {
    @Test
    void reportsFirstSharedDifferenceBeforeSync(@TempDir Path dir) throws Exception {
        assumeTrue(System.getenv("EUD_DEBUG_MAP") != null && System.getenv("STARCRAFT_PATH") != null);
        Path map = Path.of(System.getenv("EUD_DEBUG_MAP"));
        var slots = RunnerMain.humanSlots(map);
        var players = List.of(new JsTest.PlayerSpec(slots.get(0), "one"), new JsTest.PlayerSpec(slots.get(1), "two"));
        byte[] data = MpqArchive.open(map).readFile("staredit\\scenario.chk");
        var storage = CascStorage.open(Path.of(System.getenv("STARCRAFT_PATH")), RunnerMain.WORK.getRoot().getCompute());
        try (var gameData = GameData.load(storage)) {
            var hub = new LockstepHub(0, 1);
            var a = new LiveGame(RunnerMain.networkSetup(data, players), 12345, 0);
            var b = new LiveGame(RunnerMain.networkSetup(data, players), 12345, 1);
            a.attachNetwork(hub.transport(0), 3);
            b.attachNetwork(hub.transport(1), 3);
            var first = LiveMapSession.start(gameData, a, map, text -> new int[]{text.length}, true).getGame();
            var second = LiveMapSession.start(gameData, b, map, text -> new int[]{text.length}, true).getGame();
            var games = List.of(first, second);
            var debug = new DebugRun(Files.writeString(dir.resolve("debug.json"), "{}"));
            debug.observe(0, games, m -> {});
            assertFalse(debug.result.containsKey("firstDifference"));
            var player = second.getPlayerTable().getPlayer(slots.get(0));
            player.setMinerals(player.getMinerals() + 5);
            debug.observe(1, games, m -> {});
            debug.observe(2, games, m -> {});
            Map<?,?> diff = (Map<?,?>)debug.result.get("firstDifference");
            assertNotNull(diff);
            assertEquals(1, diff.get("frame"));
            assertEquals(1, ((List<?>)diff.get("peers")).size());
        }
    }
}
