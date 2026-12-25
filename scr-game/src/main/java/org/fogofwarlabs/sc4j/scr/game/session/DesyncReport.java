package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.fogofwarlabs.sc4j.engine.session.StateHashHistory;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

/**
 * Writes the desync dump of a live network game: at the first Sync mismatch of a game over a network turn stream, or at the first desync of a
 * session game, one plain-text file of the local simulation state goes to the target folder ({@link #setTarget}), formatted and written by a
 * durable task on the blocking lane of the game's work scope, which the scope's close waits for. Without a target no dump is written.
 * <p>
 * A dump starts with a header of the build, the map, the local player and every player record. The file name holds the date and time, the map
 * and the local player.
 */
public final class DesyncReport {
    private static final @NotNull DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final @NotNull String FILE_EXTENSION = ".txt";
    private static final char FILE_NAME_REPLACEMENT = '_';
    private static final char EXTENSION_SEPARATOR = '.';
    private static final @NotNull String TASK_LABEL = "desync-dump";

    private static final @NotNull String CURRENT_SECTION = "current";
    /**
     * The title of the dump section with the parts of the full state hash, which may differ between machines by design.
     */
    private static final @NotNull String FULL_PARTS_TITLE = "full state hash parts, may differ per machine by design";

    private static final @NotNull Logger LOGGER = Logger.of(DesyncReport.class);

    /**
     * Converts a name to a file name part: characters a file name must not hold and control characters become {@code _}.
     *
     * @param name the name
     * @return the file name part
     */
    private static @NotNull String toFileNamePart(@NotNull String name) {
        StringBuilder part = new StringBuilder(name.length());

        for (int index = 0; index < name.length(); index++) {
            char character = name.charAt(index);

            boolean replaced = Character.isISOControl(character) || FileNameUtils.BAD_CHARACTERS.indexOf(character) >= 0;

            part.append(replaced ? FILE_NAME_REPLACEMENT : character);
        }

        return part.toString();
    }

    private static @NotNull String stripExtension(@NotNull String fileName) {
        int separator = fileName.lastIndexOf(EXTENSION_SEPARATOR);

        return separator > 0 ? fileName.substring(0, separator) : fileName;
    }

    /**
     * Appends the lines of this machine's kept state hashes to a desync dump, then the hash of every part of each hash from the last one before
     * the mismatched tick on, or of the last hash for a mismatch without tick.
     *
     * @param text         the dump text
     * @param checks       this machine's kept state hashes, oldest first
     * @param mismatchTick the mismatched tick, or {@link SyncMismatch#NO_TICK}
     */
    private static void appendHashChecks(@NotNull StringBuilder text, @NotNull List<StateHashHistory.@NotNull Entry> checks, int mismatchTick) {
        for (StateHashHistory.Entry check : checks) {
            SyncState.appendLine(text, "hash check tick %d hash %016x%s", check.getTick(), check.getHash(),
                                 check.getTick() == mismatchTick ? " mismatch" : "");
        }

        int partsStart = mismatchTick == SyncMismatch.NO_TICK ? Math.max(checks.size() - 1, 0) : 0;

        while (partsStart + 1 < checks.size() && checks.get(partsStart + 1).getTick() < mismatchTick) {
            partsStart++;
        }

        for (int index = partsStart; index < checks.size(); index++) {
            StateHashHistory.Entry check = checks.get(index);
            StateHashBreakdown parts = check.getBreakdown();

            if (parts != null) {
                appendHashParts(text, String.format("hash parts tick %d", check.getTick()), parts);
            }
        }
    }

    /**
     * Appends the lines of a state hash breakdown to a desync dump: its state hash, then one line per part.
     *
     * @param text  the dump text
     * @param label the label at the start of each line
     * @param parts the breakdown
     */
    private static void appendHashParts(@NotNull StringBuilder text, @NotNull String label, @NotNull StateHashBreakdown parts) {
        SyncState.appendLine(text, "%s state hash %016x", label, parts.getStateHash());

        for (StateHashBreakdown.Part part : parts.getParts()) {
            SyncState.appendLine(text, "%s %s %016x", label, part.getName(), part.getHash());
        }
    }

    private final MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records;
    private final int @NotNull [] commandSlots;
    private final int localPlayerId;
    private final int localPlayer;
    private final @NotNull String localName;

    private @Nullable WorkScope work;
    private @Nullable Path folder;
    private @NotNull String mapName;
    private @NotNull String build;

    /**
     * Creates a {@link DesyncReport} instance without a target.
     *
     * @param records       the game's player records by room slot
     * @param commandSlots  the command slot of each room slot
     * @param localPlayerId the local player's network player ID
     * @param localPlayer   the local player's command slot
     * @param localName     the local player's name
     */
    DesyncReport(MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records, int @NotNull [] commandSlots,
                 int localPlayerId, int localPlayer, @NotNull String localName) {
        this.records       = records;
        this.commandSlots  = commandSlots;
        this.localPlayerId = localPlayerId;
        this.localPlayer   = localPlayer;
        this.localName     = localName;

        this.work    = null;
        this.folder  = null;
        this.mapName = "";
        this.build   = "";
    }

    /**
     * Sets where the game writes its desync dump: the folder of the dump file, written as a durable task on the blocking lane of the game's work
     * scope.
     *
     * @param work    the game's work scope
     * @param folder  the folder of the dump files
     * @param mapName the map named in the file header and file name
     * @param build   the build identity named in the file header
     */
    public void setTarget(@NotNull WorkScope work, @NotNull Path folder, @NotNull String mapName, @NotNull String build) {
        this.work    = work;
        this.folder  = folder;
        this.mapName = mapName;
        this.build   = build;
    }


    /**
     * Writes the desync dump of a Sync mismatch of a game over a network turn stream: the compared record, the state it hashed and the current
     * state ({@link DesyncDump}). The state is copied now, and the file is formatted and written by a task of the game's work scope, which logs
     * its path. Without a target nothing is copied or written.
     *
     * @param ring       the game's Sync records
     * @param state      the game state
     * @param mismatch   the mismatch, whose received payload is the sent turn that starts with the Sync command
     * @param frame      the frame about to execute
     * @param senderSlot the sender's command slot
     * @param failure    the description of the mismatch
     */
    void writeSyncMismatch(@NotNull SyncRing ring, @NotNull Game state,
                           @NotNull SyncMismatch mismatch, int frame, int senderSlot, @NotNull String failure) {
        WorkScope currentWork = this.work;
        Path currentFolder = this.folder;

        if (currentWork == null || currentFolder == null) {
            return;
        }

        byte[] turn = mismatch.getReceivedPayload();
        DesyncDump dump = ring.createDump(turn, state);
        StringBuilder header = this.createHeader();

        SyncState.appendLine(header, "mismatch frame %d player id %d slot %d sent %s local %s", frame, mismatch.getPeer().getNumber(), senderSlot,
                             HexFormat.of().formatHex(turn, 0, OutgoingTurnBuffer.SYNC_COMMAND_LENGTH), failure);

        String text = header.toString();

        this.startWrite(currentWork, currentFolder, LiveGame.LAN_LOG_LABEL, () -> dump.format(text));
    }

    /**
     * Writes the desync dump of a session game's desync: this machine's kept state hashes, the hash of every part of each from the last one before
     * the mismatched tick on, the parts of the current shared state hash with the parts the systems name
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeDetailedSharedStateHashBreakdown()}), the parts of the current full state hash
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeDetailedStateHashBreakdown()}), then the current state. The state and the hashes are
     * copied now, and the file is formatted and written by a task of the game's work scope, which logs its path. Without a target nothing is
     * copied or written.
     *
     * @param state       the game state
     * @param hashes      this machine's kept state hashes of the session
     * @param mismatch    the detected mismatch
     * @param currentTick the tick about to run
     * @param playerId    the network player ID of the peer whose state differs
     */
    void writeSessionDesync(@NotNull Game state, @NotNull StateHashHistory hashes, @NotNull SyncMismatch mismatch, int currentTick, int playerId) {
        WorkScope currentWork = this.work;
        Path currentFolder = this.folder;

        if (currentWork == null || currentFolder == null) {
            return;
        }

        SyncState current = new SyncState();

        current.captureCurrent(state, SyncChecksumUtils.createCheckedSpriteTypes(state));

        StateHashBreakdown currentParts = state.getEngineGame().computeDetailedSharedStateHashBreakdown();
        StateHashBreakdown currentFullParts = state.getEngineGame().computeDetailedStateHashBreakdown();
        int partsTick = state.getEngineGame().getClock().getTick();
        List<StateHashHistory.Entry> checks = hashes.getEntries();

        StringBuilder header = this.createHeader();

        SyncState.appendLine(header, "desync tick %d frame %d player id %d %s", currentTick, state.getCurrentFrame(), playerId,
                             mismatch.getDescription());

        String text = header.toString();

        this.startWrite(currentWork, currentFolder, LiveGame.SESSION_LOG_LABEL, () -> {
            StringBuilder dump = new StringBuilder(text);

            dump.append('\n');
            appendHashChecks(dump, checks, mismatch.getTick());
            appendHashParts(dump, String.format("current hash parts tick %d", partsTick), currentParts);

            dump.append('\n').append(FULL_PARTS_TITLE).append('\n');
            appendHashParts(dump, String.format("current full hash parts tick %d", partsTick), currentFullParts);

            dump.append('\n');
            current.write(dump, CURRENT_SECTION);

            return dump.toString();
        });
    }

    /**
     * Creates the header lines of a desync dump: the build, the map, the local player and every player record.
     *
     * @return the header lines
     */
    private @NotNull StringBuilder createHeader() {
        StringBuilder header = new StringBuilder();

        SyncState.appendLine(header, "SC4J desync dump");
        SyncState.appendLine(header, "build %s", this.build);
        SyncState.appendLine(header, "map %s", this.mapName);
        SyncState.appendLine(header, "local player id %d slot %d \"%s\"", this.localPlayerId, this.localPlayer, this.localName);

        for (int roomSlot = 0; roomSlot < PlayerTable.PLAYABLE_PLAYER_SLOTS; roomSlot++) {
            MeleeGameSetup.PlayerRecord record = this.records[roomSlot];

            if (record.getType() != PlayerTypes.NONE) {
                SyncState.appendLine(header, "player id %d slot %d type %d race %d team %d \"%s\"",
                                     record.getPlayerId(), this.commandSlots[roomSlot], record.getType(), record.getRace(), record.getTeam(),
                                     record.getName());
            }
        }

        return header;
    }

    /**
     * Formats and writes a desync dump file by a durable task on the blocking lane of the game's work scope; the task logs the file's path. The
     * file name holds the date and time, the map and the local player.
     *
     * @param work   the game's work scope
     * @param folder the folder of the dump files
     * @param label  the log label of the game's network
     * @param text   the formatter of the file text, called on the task's thread
     */
    private void startWrite(@NotNull WorkScope work, @NotNull Path folder, @NotNull String label, @NotNull Supplier<@NotNull String> text) {
        String fileName = FILE_TIME.format(LocalDateTime.now()) + '_' + toFileNamePart(stripExtension(this.mapName)) + '_' +
                          toFileNamePart(this.localName) + FILE_EXTENSION;
        Path file = folder.resolve(fileName);

        work.getBlocking().executeDurable(TASK_LABEL, () -> {
            try {
                AtomicFileUtils.write(file, text.get().getBytes(StandardCharsets.UTF_8));
                LOGGER.info("{0} DESYNC DUMP: {1}", label, file);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("{0} DESYNC DUMP FAILED: {1}: {2}", label, file, exception.toString());
            }
        });
    }
}
