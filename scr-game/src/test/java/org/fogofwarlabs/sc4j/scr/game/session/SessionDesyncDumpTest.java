package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Verifies the desync dump of a rollback session game: the dumps of both peers hold the hash parts of the mismatched tick, which differ exactly
 * in the part that holds the changed value, and the equal hash parts of the check before it, while the shared parts leave out the trigger
 * context, which the parts of the full state hash hold with the EUD address space regions that follow the machine.
 */
@RequiresInstallation
final class SessionDesyncDumpTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "desync";
    private static final int SEED = 0xC0F1;
    private static final int @NotNull [] PLAYER_IDS = {0, 1};

    /**
     * The peer whose simulation gets {@value #CHANGED_MINERALS} more minerals for its own player at tick {@value #CHANGE_TICK}.
     */
    private static final int CHANGED_PEER = 1;
    private static final int CHANGE_TICK = 100;
    private static final int CHANGED_MINERALS = 8;
    private static final int LAST_TICK = 160;

    private static final long DUMP_WAIT_MILLISECONDS = 30_000;
    private static final long DUMP_POLL_MILLISECONDS = 50;

    private static final @NotNull String BUILD = "test build";
    private static final @NotNull String DUMP_MAP_NAME = "desync.scm";
    private static final @NotNull String DUMP_EXTENSION = ".txt";
    private static final @NotNull String STATE_HASH_PART = "state hash";
    private static final @NotNull String PLAYERS_PART = "system scr-players";
    private static final @NotNull String TRIGGER_CONTEXT_PART = "system scr-trigger-context";
    /**
     * The start of the name of a console area table, a region of the EUD address space that follows the machine, in the full hash parts.
     */
    private static final @NotNull String CONSOLE_AREA_TABLE_PART = TRIGGER_CONTEXT_PART + " machine region ";
    private static final @NotNull String CONSOLE_AREA_TABLE_KIND = " ClassicStorageRegion ";
    private static final @NotNull String FULL_PARTS_PREFIX = "current full hash parts tick ";

    private static final @NotNull Pattern MISMATCH_CHECK = Pattern.compile("^hash check tick (\\d+) hash [0-9a-f]{16} mismatch$", Pattern.MULTILINE);

    private static @NotNull List<@NotNull Path> listDumps(@NotNull Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }

        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().endsWith(DUMP_EXTENSION)).toList();
        }
    }

    private static int readMismatchTick(@NotNull String dump) {
        Matcher matcher = MISMATCH_CHECK.matcher(dump);

        Assertions.assertTrue(matcher.find(), "the dump marks the mismatched check");

        return Integer.parseInt(matcher.group(1));
    }

    /**
     * Reads the hash parts of a check from a dump, by part name.
     *
     * @param dump the dump text
     * @param tick the tick of the check
     * @return the hash value text of each part of the check, by part name
     */
    private static @NotNull Map<@NotNull String, @NotNull String> readParts(@NotNull String dump, int tick) {
        String prefix = "hash parts tick " + tick + " ";
        Map<String, String> parts = new LinkedHashMap<>();

        for (String line : dump.lines().filter(line -> line.startsWith(prefix)).toList()) {
            int separator = line.lastIndexOf(' ');

            parts.put(line.substring(prefix.length(), separator), line.substring(separator + 1));
        }

        return parts;
    }

    @Test
    void desync_dumps_of_both_peers_differ_only_in_the_hash_part_of_the_changed_value(@TempDir @NotNull Path folder) throws Exception {
        List<String> dumps = new ArrayList<>();

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
            SessionMapGameScenario scenario = SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, InputMode.ROLLBACK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                LiveGame live = scenario.getLiveGame(peer);
                Path peerFolder = Files.createDirectories(folder.resolve(Integer.toString(peer)));
                ScrTriggerContext triggers = scenario.getGame(peer).getTriggerContext();

                Assertions.assertNotNull(triggers);

                triggers.setExtendedDeathsOperations(ClassicAddressSpace.create(triggers, scenario.getGame(peer)));

                live.getDesyncReport().setTarget(TestWorkUtils.getScope(), peerFolder, DUMP_MAP_NAME, BUILD);
                live.getSessionHashes().attach(scenario.getRuntime(peer).getSimulation(), scenario.getSession(peer).getHashExchange());
            }

            scenario.runTicks(CHANGE_TICK);

            Player own = scenario.getGame(CHANGED_PEER).getPlayerTable().getPlayer(scenario.getLiveGame(CHANGED_PEER).getLocalPlayer());

            Assertions.assertNotNull(own);

            own.setMinerals(own.getMinerals() + CHANGED_MINERALS);

            scenario.runTicks(LAST_TICK);

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                Path peerFolder = folder.resolve(Integer.toString(peer));
                long deadline = System.currentTimeMillis() + DUMP_WAIT_MILLISECONDS;

                Assertions.assertTrue(scenario.getLiveGame(peer).getSyncMismatches() > 0, "peer " + peer);

                // Each peer writes its dump on a background thread.
                while (listDumps(peerFolder).isEmpty() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(DUMP_POLL_MILLISECONDS);
                }

                List<Path> files = listDumps(peerFolder);

                Assertions.assertEquals(1, files.size(), () -> "dumps " + files);

                dumps.add(Files.readString(files.getFirst(), StandardCharsets.UTF_8));
            }
        }

        int tick = readMismatchTick(dumps.getFirst());
        Map<String, String> firstParts = readParts(dumps.getFirst(), tick);
        Map<String, String> secondParts = readParts(dumps.getLast(), tick);
        Map<String, String> earlierParts = readParts(dumps.getFirst(), tick - SessionRules.DEFAULT_HASH_INTERVAL);
        List<String> different = new ArrayList<>();

        Assertions.assertEquals(tick, readMismatchTick(dumps.getLast()));
        Assertions.assertEquals(firstParts.keySet(), secondParts.keySet());

        for (String name : firstParts.keySet()) {
            if (!firstParts.get(name).equals(secondParts.get(name))) {
                different.add(name);
            }
        }

        Assertions.assertEquals(List.of(STATE_HASH_PART, PLAYERS_PART), different);
        Assertions.assertFalse(firstParts.containsKey(TRIGGER_CONTEXT_PART), "the shared parts leave out the trigger context");

        String fullPart = " " + TRIGGER_CONTEXT_PART + " ";
        String consolePart = " " + CONSOLE_AREA_TABLE_PART;

        for (String dump : dumps) {
            List<String> fullLines = dump.lines().filter(line -> line.startsWith(FULL_PARTS_PREFIX)).toList();

            Assertions.assertTrue(fullLines.stream().anyMatch(line -> line.contains(fullPart)),
                                  "the dump holds the trigger context in the full hash parts");
            Assertions.assertTrue(fullLines.stream().anyMatch(line -> line.contains(consolePart) && line.contains(CONSOLE_AREA_TABLE_KIND)),
                                  "the full hash parts name the console area tables, which follow the machine");
        }

        Assertions.assertFalse(earlierParts.isEmpty(), "the dump holds the hash parts of the check before the mismatch");
        Assertions.assertEquals(earlierParts, readParts(dumps.getLast(), tick - SessionRules.DEFAULT_HASH_INTERVAL));
    }
}
