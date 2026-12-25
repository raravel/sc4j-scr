package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.FileMapReceiver;
import org.fogofwarlabs.sc4j.net.transfer.FileTransferSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Verifies the maps of an SC:R game room: a map file larger than a byte array is referenced and found by digests read in blocks, a map is found
 * by its size and digest among other files of the map folders, the host opens a map's file for the transfer, and a joiner receives a map into
 * a file of up to the largest map length and keeps it only when its scenario parses.
 */
final class ScrLobbyMapsTest {
    private static final @NotNull String MAP_FILE_NAME = "melee.chk";
    private static final @NotNull String BROKEN_FILE_NAME = "broken.scx";
    private static final @NotNull String LARGE_FILE_NAME = "large.scx";
    private static final @NotNull String REPLAY_FILE_NAME = "LastReplay.rep";
    private static final @NotNull String REPLAY_FOLDER = "Replays";
    private static final @NotNull String MAP_FOLDER = "maps";
    /**
     * The size of a map file larger than a byte array holds, written sparse.
     */
    private static final long LARGE_MAP_SIZE = Integer.MAX_VALUE + (1L << 20);
    private static final long MAXIMUM_MAP_LENGTH = 1L << 20;

    private static @NotNull ScrLobbyMaps createMaps(@NotNull Path folder) {
        return new ScrLobbyMaps(new MapFolders(List.of(folder), folder), MAXIMUM_MAP_LENGTH);
    }

    private static byte @NotNull [] createScenario() {
        return ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES, ScrRoomTestUtils.MELEE_FORCES);
    }

    /**
     * Receives the contents of a map into the receiver a joiner creates and keeps it.
     */
    private static void receive(@NotNull ScrLobbyMaps maps, @NotNull MapReference map, byte @NotNull [] contents) throws IOException {
        try (FileMapReceiver receiver = maps.createReceiver(map)) {
            Assertions.assertEquals(MAXIMUM_MAP_LENGTH, receiver.getMaximumLength());

            receiver.write(ByteBuffer.wrap(contents));
            receiver.keep();
        }
    }

    @Test
    void a_map_file_larger_than_a_byte_array_is_referenced_and_found_by_its_digest(@TempDir @NotNull Path folder) throws IOException {
        Path file = folder.resolve(LARGE_FILE_NAME);

        try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
                                                                StandardOpenOption.SPARSE)) {
            channel.position(LARGE_MAP_SIZE - 1);
            channel.write(ByteBuffer.wrap(new byte[1]));
        }

        MapReference map = ScrLobbyMaps.createReference(file);
        ScrLobbyMaps maps = createMaps(folder);

        Assertions.assertEquals(LARGE_FILE_NAME, map.getName());
        Assertions.assertEquals(file, maps.findFile(map));
    }

    @Test
    void a_joiner_finds_a_map_by_its_size_and_digest_among_the_replays(@TempDir @NotNull Path folder) throws IOException {
        byte[] scenario = createScenario();
        Path replays = Files.createDirectories(folder.resolve(REPLAY_FOLDER));
        Path replay = Files.write(replays.resolve(REPLAY_FILE_NAME), new byte[scenario.length + 1]);
        Path file = Files.write(Files.createDirectories(folder.resolve(MAP_FOLDER)).resolve(MAP_FILE_NAME), scenario);
        MapReference map = ScrLobbyMaps.createReference(file);
        ScrLobbyMaps maps = createMaps(folder);

        Assertions.assertEquals(scenario.length, map.getSize());
        Assertions.assertEquals(file, maps.findFile(map));
        Assertions.assertNull(maps.findFile(new MapReference(MAP_FILE_NAME, Files.size(replay), map.getDigest())),
                              "a file of the reference's size is a copy only with the reference's digest");
    }

    @Test
    void the_host_sends_a_map_from_its_file(@TempDir @NotNull Path folder) throws IOException {
        byte[] scenario = createScenario();
        Path file = Files.write(folder.resolve(MAP_FILE_NAME), scenario);
        MapReference map = ScrLobbyMaps.createReference(file);
        ScrLobbyMaps maps = createMaps(folder);

        Assertions.assertTrue(MapReference.create(MAP_FILE_NAME, scenario).isSameMap(map));
        Assertions.assertTrue(maps.hasMap(map));
        Assertions.assertArrayEquals(scenario, maps.readScenarioData(map));

        try (FileTransferSource source = maps.openMap(map)) {
            Assertions.assertNotNull(source);
            Assertions.assertEquals(scenario.length, source.getSize());

            ByteBuffer contents = ByteBuffer.allocate(scenario.length);

            source.read(0L, contents);

            Assertions.assertArrayEquals(scenario, contents.array());
        }
    }

    @Test
    void a_joiner_keeps_a_received_map_whose_scenario_parses(@TempDir @NotNull Path folder) throws IOException {
        byte[] scenario = createScenario();
        MapReference map = MapReference.create(MAP_FILE_NAME, scenario);
        ScrLobbyMaps maps = createMaps(folder);

        Assertions.assertEquals(MAXIMUM_MAP_LENGTH, maps.getMaximumMapLength());
        Assertions.assertFalse(maps.hasMap(map));

        receive(maps, map, scenario);

        Path file = maps.findFile(map);

        Assertions.assertNotNull(file);
        Assertions.assertEquals(MAP_FILE_NAME, file.getFileName().toString());
        Assertions.assertArrayEquals(scenario, maps.readScenarioData(map));
    }

    @Test
    void a_joiner_refuses_a_received_map_without_a_scenario(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = "no map archive".getBytes(StandardCharsets.US_ASCII);
        MapReference map = MapReference.create(BROKEN_FILE_NAME, contents);
        ScrLobbyMaps maps = createMaps(folder);

        Assertions.assertThrows(IOException.class, () -> receive(maps, map, contents));
        Assertions.assertFalse(maps.hasMap(map));
        Assertions.assertFalse(Files.exists(folder.resolve(BROKEN_FILE_NAME)));
    }
}
