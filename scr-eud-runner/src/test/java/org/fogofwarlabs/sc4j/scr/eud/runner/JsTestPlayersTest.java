package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class JsTestPlayersTest {
    @TempDir
    Path folder;

    private JsTest load(String text) throws IOException {
        Path file = this.folder.resolve("a.test.js");

        Files.writeString(file, text, StandardCharsets.UTF_8);

        return JsTest.load(file);
    }

    private static String onlyProblemCode(JsTest test) {
        List<Map<String, Object>> problems = test.problems();

        assertEquals(1, problems.size(), problems.toString());

        return (String) problems.getFirst().get("code");
    }

    @Test
    void withoutAPlayersLineTheTestIsSinglePlayer() throws IOException {
        JsTest test = this.load("// @player Raravel\nfunction* test(t) { yield t.wait(1); }\n");

        assertNull(test.players());
        assertEquals(List.of(), test.problems());
    }

    @Test
    void aCountTakesTheFirstHumanSlotsWithDefaultNames() throws IOException {
        JsTest test = this.load("// two players\n// @players 3\nfunction* test(t) {}\n");
        JsTest.PlayerList list = test.players();

        assertNotNull(list);
        assertEquals(2, list.line());
        assertEquals(List.of(new JsTest.PlayerSpec(-1, "tester1"), new JsTest.PlayerSpec(-1, "tester2"), new JsTest.PlayerSpec(-1, "tester3")),
                     list.players());
        assertEquals(List.of(new JsTest.PlayerSpec(0, "tester1"), new JsTest.PlayerSpec(2, "tester2"), new JsTest.PlayerSpec(5, "tester3")),
                     test.resolvePlayers(list, List.of(0, 2, 5, 6)));
        assertEquals(List.of(), test.problems());
    }

    @Test
    void slotsNameTheirPlayers() throws IOException {
        JsTest test = this.load("//@players P3:bob, p1 : alice,P2\nfunction* test(t) {}\n");
        JsTest.PlayerList list = test.players();

        assertNotNull(list);
        assertEquals(List.of(new JsTest.PlayerSpec(2, "bob"), new JsTest.PlayerSpec(0, "alice"), new JsTest.PlayerSpec(1, "tester3")),
                     list.players());
        assertEquals(list.players(), test.resolvePlayers(list, List.of(0, 1, 2)));
    }

    @Test
    void countsOutsideTwoToEightAreProblems() throws IOException {
        for (String count : List.of("1", "9", "0", "")) {
            JsTest test = this.load("// @players " + count + "\nfunction* test(t) {}\n");

            assertNull(test.players(), count);
            assertEquals("bad_players", onlyProblemCode(test), count);
        }
    }

    @Test
    void repeatedSlotsNamesAndBadNamesAreProblems() throws IOException {
        for (String value : List.of("P1, P1", "P1:a, P2:a", "P1:abcdefghijklmnopqrstuvwxy, P2", "P1, P9", "P1, X2")) {
            JsTest test = this.load("// @players " + value + "\nfunction* test(t) {}\n");

            assertNull(test.players(), value);
            assertEquals("bad_players", onlyProblemCode(test), value);
        }
    }

    @Test
    void playerAndPlayersTogetherAreABadPlayerProblem() throws IOException {
        JsTest test = this.load("// @player alice\n// @players 2\nfunction* test(t) {}\n");

        assertEquals("alice", test.playerName());
        assertNull(test.players());
        assertEquals("bad_player", onlyProblemCode(test));
        assertEquals(1, test.problems().getFirst().get("line"));
    }

    @Test
    void aSlotThatIsNoHumanSlotOfTheMapIsAProblem() throws IOException {
        JsTest test = this.load("// @players P1, P4\nfunction* test(t) {}\n");
        JsTest.PlayerList list = test.players();

        assertNotNull(list);
        assertNull(test.resolvePlayers(list, List.of(0, 1, 2)));
        assertEquals("bad_players", onlyProblemCode(test));
    }

    @Test
    void moreCountedPlayersThanHumanSlotsIsAProblem() throws IOException {
        JsTest test = this.load("// @players 4\nfunction* test(t) {}\n");
        JsTest.PlayerList list = test.players();

        assertNotNull(list);
        assertNull(test.resolvePlayers(list, List.of(0, 1, 2)));
        assertEquals("bad_players", onlyProblemCode(test));
    }
}
